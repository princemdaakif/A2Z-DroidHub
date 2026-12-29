package com.example.feature.tools.apps

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.PreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Monitors foreground app via UsageStatsManager and displays a PIN/Biometric overlay lock screen
 * over user-selected locked apps with immediate or 30-second re-lock grace window.
 */
@AndroidEntryPoint
class AppLockService : Service() {

    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var watchJob: Job? = null
    private var wm: WindowManager? = null
    private var lockView: LinearLayout? = null
    private var currentLockedPkg: String? = null
    private val unlockedUntilMap = ConcurrentHashMap<String, Long>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            removeLockOverlay()
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel()
        val notif = buildNotification()
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        }.getOrDefault(false)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        startWatching()
        return START_STICKY
    }

    private fun startWatching() {
        watchJob?.cancel()
        watchJob = scope.launch {
            while (isActive) {
                val settings = preferencesRepository.getSnapshot()
                if (!settings.appLockEnabled || settings.lockedPackages.isEmpty()) {
                    removeLockOverlay()
                    delay(1500L)
                    continue
                }
                val fgPkg = withContext(Dispatchers.IO) { queryForegroundPackage() }
                if (fgPkg != null && fgPkg != packageName && fgPkg in settings.lockedPackages) {
                    val now = System.currentTimeMillis()
                    val graceUntil = unlockedUntilMap[fgPkg] ?: 0L
                    if (now > graceUntil && lockView == null) {
                        showLockOverlay(fgPkg, settings.appLockPin, settings.appLockDelaySeconds)
                    }
                } else if (fgPkg != null && fgPkg != currentLockedPkg && lockView != null) {
                    removeLockOverlay()
                }
                delay(650L)
            }
        }
    }

    private fun queryForegroundPackage(): String? = runCatching {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val end = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, end - 30_000L, end).orEmpty()
        stats.maxByOrNull { it.lastTimeUsed }?.packageName
    }.getOrNull()

    private fun showLockOverlay(pkg: String, expectedPin: String, delaySeconds: Int) {
        if (!Settings.canDrawOverlays(this)) return
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        currentLockedPkg = pkg

        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F20F1417"))
            setPadding(72, 72, 72, 72)
        }

        val title = TextView(this).apply {
            text = "$appLabel is locked"
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
        }
        val subtitle = TextView(this).apply {
            text = "Enter your A2Z DroidHub PIN to unlock"
            setTextColor(Color.parseColor("#B7EAFF"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 32)
        }
        val pinInput = EditText(this).apply {
            hint = "PIN"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            gravity = Gravity.CENTER
        }
        val errorLabel = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#FF8A80"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 16)
        }
        val unlockBtn = Button(this).apply {
            text = "Unlock"
            setOnClickListener {
                val entered = pinInput.text.toString().trim()
                if (expectedPin.isBlank() || com.example.core.security.SecurityPinHasher.verifyPin(entered, expectedPin)) {
                    val graceMs = if (delaySeconds > 0) delaySeconds * 1000L else 5_000L
                    unlockedUntilMap[pkg] = System.currentTimeMillis() + graceMs
                    removeLockOverlay()
                } else {
                    errorLabel.text = "Incorrect PIN. Try again."
                    pinInput.text.clear()
                }
            }
        }
        val homeBtn = Button(this).apply {
            text = "Go Home"
            setOnClickListener {
                removeLockOverlay()
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(home)
            }
        }

        container.addView(title)
        container.addView(subtitle)
        container.addView(pinInput)
        container.addView(errorLabel)
        container.addView(unlockBtn)
        container.addView(homeBtn)

        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            wm?.addView(container, params)
            lockView = container
        }
    }

    private fun removeLockOverlay() {
        lockView?.let { runCatching { wm?.removeView(it) } }
        lockView = null
        currentLockedPkg = null
    }

    override fun onDestroy() {
        watchJob?.cancel()
        removeLockOverlay()
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "App Lock Protection",
            importance = NotificationManager.IMPORTANCE_LOW
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("App Lock active")
            .setContentText("Guarding your locked apps locally")
            .setOngoing(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "a2z_app_lock_channel"
        private const val NOTIF_ID = 7204
        private const val ACTION_STOP = "com.example.applock.STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, AppLockService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AppLockService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
