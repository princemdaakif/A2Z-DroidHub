package com.example

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.WorkManager
import android.bluetooth.BluetoothDevice
import android.net.wifi.WifiManager
import com.example.data.local.PreferencesRepository
import com.example.feature.automation.AutomationDynamicEventReceiver
import com.example.feature.automation.AutomationEngine
import com.example.feature.automation.AutomationScheduler
import com.example.feature.home.BatteryTrackingWorker
import com.example.feature.store.AppPackageChangedReceiver
import com.example.feature.store.AppUpdateNotificationManager
import com.example.feature.store.UpdateCheckWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DroidHubApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var updateNotificationManager: AppUpdateNotificationManager
    @Inject lateinit var automationEngine: AutomationEngine
    @Inject lateinit var automationScheduler: AutomationScheduler

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val packageChangedReceiver = AppPackageChangedReceiver()
    private var automationDynamicReceiver: AutomationDynamicEventReceiver? = null

    @Volatile
    private var lastWifiTriggerMs = 0L

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        com.example.core.crash.GlobalCrashHandler.install(this)
        registerDynamicPackageReceiver()
        registerAutomationDynamicReceiver()
        appScope.launch {
            runCatching { updateNotificationManager.ensureChannel() }
            runCatching { com.example.feature.tools.storage.StorageCleanerWorker.ensureChannel(this@DroidHubApplication) }
            runCatching { automationScheduler.syncAllSchedules() }
            val wm = WorkManager.getInstance(this@DroidHubApplication)
            val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
            val interval = snap?.updateIntervalHours ?: 6
            val wifiOnly = snap?.updateWifiOnly ?: true
            val chargingOnly = snap?.updateChargingOnly ?: false
            runCatching { UpdateCheckWorker.schedule(wm, interval, wifiOnly, chargingOnly) }
            runCatching { BatteryTrackingWorker.schedulePeriodic(wm) }
            runCatching { com.example.feature.downloader.EngineUpdateCheckWorker.scheduleWeekly(this@DroidHubApplication) }
            if (snap?.cleanerWeeklyNotifEnabled != false) {
                runCatching { com.example.feature.tools.storage.StorageCleanerWorker.scheduleWeekly(wm) }
            }
            runCatching {
                com.example.feature.tools.pricetracker.PriceTrackerWorker.schedule(
                    wm,
                    snap?.priceCheckIntervalMinutes ?: 60
                )
            }

            // Check for app updates at app start
            val now = System.currentTimeMillis()
            val lastCheck = snap?.lastUpdateCheckMs ?: 0L
            if ((snap?.updateNotificationsEnabled ?: true) && (now - lastCheck) > 60_000L) {
                runCatching { UpdateCheckWorker.triggerImmediate(wm, wifiOnly = wifiOnly, forceNotify = false) }
            }
        }
        registerWifiConnectUpdateCheck()
    }

    private fun registerAutomationDynamicReceiver() {
        runCatching {
            val receiver = AutomationDynamicEventReceiver(automationEngine).also { automationDynamicReceiver = it }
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
                        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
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
        }
    }
}
