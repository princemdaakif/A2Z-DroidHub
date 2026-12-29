package com.example

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.feature.automation.AutomationDynamicEventReceiver
import com.example.feature.automation.AutomationEngine
import com.example.feature.automation.AutomationScheduler
import com.example.feature.home.BatteryTrackingWorker
import com.example.feature.store.AppPackageChangedReceiver
import com.example.feature.store.AppUpdateNotificationManager
import com.example.feature.store.UpdateCheckWorker
import com.example.core.compat.AndroidCompatHelpers
import com.example.core.crash.GlobalCrashHandler
import com.example.core.logging.LocalStructuredLogger
import com.example.core.perf.PerformanceMonitor
import com.example.core.security.WebSessionManager
import com.topjohnwu.superuser.Shell
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

/**
 * Ultra-fast, crash-safe startup Application class.
 * Keeps onCreate() strictly minimal — zero blocking I/O, zero yt-dlp/FFmpeg/aria2c init,
 * zero Shizuku binding, and zero main-thread DB/DataStore reads.
 * All background jobs run on Dispatchers.IO with a CoroutineExceptionHandler after first frame.
 */
@HiltAndroidApp
class DroidHubApplication : Application(), Configuration.Provider, coil.ImageLoaderFactory {

    companion object {
        private val shellBuilderInitialized = AtomicBoolean(false)
    }

    @Inject lateinit var workerFactory: Lazy<HiltWorkerFactory>
    @Inject lateinit var preferencesRepository: Lazy<PreferencesRepository>
    @Inject lateinit var recentSearchDao: Lazy<com.example.data.local.RecentSearchDao>
    @Inject lateinit var automationDao: Lazy<com.example.data.local.AutomationDao>
    @Inject lateinit var priceTrackerDao: Lazy<com.example.data.local.PriceTrackerDao>
    @Inject lateinit var updateNotificationManager: Lazy<AppUpdateNotificationManager>
    @Inject lateinit var automationEngine: Lazy<AutomationEngine>
    @Inject lateinit var automationScheduler: Lazy<AutomationScheduler>
    @Inject lateinit var selfUpdateManager: Lazy<com.example.feature.selfupdate.SelfUpdateManager>
    @Inject lateinit var selfUpdatePreferences: Lazy<com.example.feature.selfupdate.SelfUpdatePreferences>
    @Inject lateinit var okHttpClient: Lazy<okhttp3.OkHttpClient>

    private val bgExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (BuildConfig.DEBUG) Log.e("DroidHubApplication", "Background coroutine error", throwable)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + bgExceptionHandler)
    private val packageChangedReceiver = AppPackageChangedReceiver()
    @Volatile
    private var automationDynamicReceiver: AutomationDynamicEventReceiver? = null
    @Volatile
    private var wifiCallbackRegistered = false

    @Volatile
    private var lastWifiTriggerMs = 0L

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory.get())
            .build()

    override fun newImageLoader(): coil.ImageLoader =
        coil.ImageLoader.Builder(this)
            .okHttpClient { okHttpClient.get() }
            .allowHardware(true)
            .crossfade(150)
            .respectCacheHeaders(true)
            .memoryCache {
                coil.memory.MemoryCache.Builder(this)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                coil.disk.DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .build()

    override fun onCreate() {
        PerformanceMonitor.markAppProcessStart()
        super.onCreate()
        if (GlobalCrashHandler.isCrashProcess() || isVpnChildProcess()) {
            return
        }

        // Lightweight crash handler; AppBootstrapInitializer also ensures it before ContentProviders run
        GlobalCrashHandler.install(this)

        // Configure libsu default Shell builder strictly once per process before any Shell usage
        if (shellBuilderInitialized.compareAndSet(false, true)) {
            runCatching {
                Shell.enableVerboseLogging = false
                Shell.setDefaultBuilder(
                    Shell.Builder.create()
                        .setFlags(Shell.FLAG_MOUNT_MASTER)
                        .setTimeout(8)
                )
            }
        }

        appScope.launch {
            // Defer non-critical background initialization so cold-start Dashboard renders immediately on frame 1
            delay(1_200L)
            runCatching { LocalStructuredLogger.init(this@DroidHubApplication) }
            runCatching { WebSessionManager.init(this@DroidHubApplication) }

            val prefsRepo = runCatching { preferencesRepository.get() }.getOrNull()
            // Warm cached GitHub token asynchronously so OkHttp interceptor never blocks
            runCatching { prefsRepo?.getDecryptedGitHubToken() }
            runCatching { prefsRepo?.purgeLegacyHistoryOnce { recentSearchDao.get().clearAll() } }

            val snap = runCatching { prefsRepo?.getSnapshot() }.getOrNull()
            val hasEnabledAutomations = snap?.automationMasterEnabled != false &&
                runCatching { automationDao.get().getAll().any { it.enabled } }.getOrDefault(false)

            registerDynamicPackageReceiver()
            syncAutomationDynamicReceiver(hasEnabledAutomations)
            if (snap?.updateNotificationsEnabled == true) {
                registerWifiConnectUpdateCheck()
            }

            runCatching { updateNotificationManager.get().ensureChannel() }
            runCatching { com.example.feature.tools.storage.StorageCleanerWorker.ensureChannel(this@DroidHubApplication) }
            runCatching { automationScheduler.get().syncAllSchedules() }

            val wm = runCatching { WorkManager.getInstance(this@DroidHubApplication) }.getOrNull() ?: return@launch
            val interval = snap?.updateIntervalHours ?: 6
            val wifiOnly = snap?.updateWifiOnly ?: true
            val chargingOnly = snap?.updateChargingOnly ?: false

            // Schedule background workers ONLY for features that are active / have tracked items
            if (snap?.updateNotificationsEnabled == true) {
                runCatching { UpdateCheckWorker.schedule(wm, interval, wifiOnly, chargingOnly) }
            } else {
                runCatching { UpdateCheckWorker.schedule(wm, 0, wifiOnly, chargingOnly) }
            }

            val wantsBatteryAlerts = snap?.batteryAlertLevelEnabled == true ||
                snap?.batteryAlertFullEnabled == true ||
                snap?.batteryHighTempAlertEnabled == true
            if (wantsBatteryAlerts) {
                runCatching { BatteryTrackingWorker.schedulePeriodic(wm) }
            } else {
                runCatching { BatteryTrackingWorker.cancelPeriodic(wm) }
            }

            if (snap?.cleanerWeeklyNotifEnabled == true) {
                runCatching { com.example.feature.tools.storage.StorageCleanerWorker.scheduleWeekly(wm) }
            } else {
                runCatching { com.example.feature.tools.storage.StorageCleanerWorker.cancelWeekly(wm) }
            }

            val hasTrackedProducts = runCatching { priceTrackerDao.get().getProducts().isNotEmpty() }.getOrDefault(false)
            if (hasTrackedProducts) {
                runCatching {
                    com.example.feature.tools.pricetracker.PriceTrackerWorker.schedule(
                        wm,
                        snap?.priceCheckIntervalMinutes ?: 60,
                        snap?.priceWifiOnly ?: false
                    )
                }
            } else {
                runCatching { com.example.feature.tools.pricetracker.PriceTrackerWorker.cancel(wm) }
            }

            runCatching {
                com.example.feature.tools.wallpapers.WallpaperSyncWorker.schedule(
                    wm,
                    snap?.wallpaperDailySyncEnabled == true,
                    snap?.wallpaperWifiOnly ?: false,
                    snap?.wallpaperAutoChangeHours ?: 24
                )
            }

            // Defer network/update checks even further and respect Battery Saver so UI stays fluid & battery-friendly
            delay(1_500L)
            val batterySaverOn = AndroidCompatHelpers.isBatterySaverActive(this@DroidHubApplication)
            val now = System.currentTimeMillis()
            val lastCheck = snap?.lastUpdateCheckMs ?: 0L
            if (!batterySaverOn && snap?.updateNotificationsEnabled == true && (now - lastCheck) > 60_000L) {
                runCatching { UpdateCheckWorker.triggerImmediate(wm, wifiOnly = wifiOnly, forceNotify = false) }
            }

            runCatching { com.example.feature.selfupdate.SelfUpdateWorker.ensureChannel(this@DroidHubApplication) }
            val selfUpdateSnap = runCatching { selfUpdatePreferences.get().getSnapshot() }.getOrNull()
            if (selfUpdateSnap != null) {
                runCatching {
                    com.example.feature.selfupdate.SelfUpdateWorker.syncSchedule(wm, selfUpdateSnap)
                }
                if (!batterySaverOn && selfUpdateSnap.mode != com.example.feature.selfupdate.SelfUpdateMode.OFF) {
                    runCatching { selfUpdateManager.get().checkIfDueOnAppStart() }
                }
            }
        }
    }

    @Synchronized
    fun syncAutomationDynamicReceiver(hasEnabledRules: Boolean) {
        if (!hasEnabledRules) {
            automationDynamicReceiver?.let { existing ->
                runCatching { unregisterReceiver(existing) }
                automationDynamicReceiver = null
            }
            return
        }
        if (automationDynamicReceiver != null) return
        runCatching {
            val receiver = AutomationDynamicEventReceiver(automationEngine.get()).also {
                automationDynamicReceiver = it
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            }
            ContextCompat.registerReceiver(
                this,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
    }

    private fun registerDynamicPackageReceiver() {
        runCatching {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addDataScheme("package")
            }
            ContextCompat.registerReceiver(
                this,
                packageChangedReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
        }
    }

    private fun registerWifiConnectUpdateCheck() {
        if (wifiCallbackRegistered) return
        runCatching {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val now = System.currentTimeMillis()
                    if (now - lastWifiTriggerMs < 30 * 60_000L) return
                    lastWifiTriggerMs = now
                    appScope.launch {
                        val snap = runCatching { preferencesRepository.get().getSnapshot() }.getOrNull()
                        if (snap?.updateNotificationsEnabled == true) {
                            runCatching {
                                UpdateCheckWorker.triggerImmediate(
                                    WorkManager.getInstance(this@DroidHubApplication),
                                    wifiOnly = true,
                                    forceNotify = false
                                )
                            }
                        }
                    }
                }
            })
            wifiCallbackRegistered = true
        }
    }

    private fun isVpnChildProcess(): Boolean = runCatching {
        val pname = AndroidCompatHelpers.getCurrentProcessName(this)
        pname.endsWith(":openvpn") || pname.contains(":openvpn")
    }.getOrDefault(false)
}
