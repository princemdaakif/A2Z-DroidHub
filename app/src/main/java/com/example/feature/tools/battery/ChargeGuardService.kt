package com.example.feature.tools.battery

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.ChargeGuardDao
import com.example.data.local.ChargeGuardEventEntity
import com.example.feature.automation.AutomationEngine
import com.example.feature.tools.system.ChargingAnimationOverlay
import com.example.feature.tools.system.SystemToolsPrefs
import com.example.ui.theme.DroidHubTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

/**
 * Ultra-professional lock-screen Charging HUD & full-screen Charge Guard alarm activity.
 * Displays live charging speed (W), current (mA), voltage (V), temperature (°C), Time to Full,
 * Time to target % (e.g. 80%), interactive target limit pills, Disable button, and Stop/Snooze
 * alarm controls directly over the lock screen.
 */
@AndroidEntryPoint
class ChargeGuardAlarmActivity : ComponentActivity() {

    @Inject lateinit var systemToolsPrefs: SystemToolsPrefs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenWindow()
        ChargeGuardService.cancelHudLaunchNotification(this)

        val initialAlarmMode = intent.getBooleanExtra(EXTRA_ALARM_MODE, true)
        val initialTarget = intent.getIntExtra(EXTRA_TARGET, 80)

        setContent {
            DroidHubTheme {
                val cfg by systemToolsPrefs.chargeGuard.collectAsStateWithLifecycle()
                var alarmMode by remember { mutableStateOf(initialAlarmMode) }
                var snapshot by remember {
                    mutableStateOf(ChargingTelemetryFormatter.readLiveSnapshot(this, cfg.targetPct))
                }
                var peakWatts by remember { mutableFloatStateOf(snapshot.powerWatts) }
                var peakTempC by remember { mutableFloatStateOf(snapshot.temperatureC) }
                var elapsedMs by remember {
                    mutableStateOf(ChargeGuardService.getElapsedChargingMs(this@ChargeGuardAlarmActivity))
                }

                LaunchedEffect(cfg.targetPct) {
                    while (isActive) {
                        val next = ChargingTelemetryFormatter.readLiveSnapshot(this@ChargeGuardAlarmActivity, cfg.targetPct)
                        snapshot = next
                        elapsedMs = ChargeGuardService.getElapsedChargingMs(this@ChargeGuardAlarmActivity)
                        if (next.powerWatts > peakWatts) peakWatts = next.powerWatts
                        if (next.temperatureC > peakTempC) peakTempC = next.temperatureC
                        if (alarmMode && !next.isPlugged) {
                            alarmMode = false
                        }
                        delay(1_000L)
                    }
                }

                ChargingLockScreenHudContent(
                    snapshot = snapshot,
                    targetPct = if (cfg.targetPct in 50..100) cfg.targetPct else initialTarget,
                    alarmEnabled = cfg.enabled,
                    vibrateEnabled = cfg.vibrateEnabled,
                    rootHoldActive = cfg.rootChargeStopEnabled && cfg.verifiedRootNodePath.isNotBlank(),
                    alarmMode = alarmMode,
                    peakWatts = peakWatts,
                    peakTempC = peakTempC,
                    elapsedChargingMs = elapsedMs,
                    onSelectTargetPct = { newTarget ->
                        systemToolsPrefs.updateChargeGuard {
                            it.copy(targetPct = newTarget, enabled = true)
                        }
                        ChargeGuardService.start(this@ChargeGuardAlarmActivity)
                    },
                    onStopAlarm = {
                        ChargeGuardService.sendAction(this@ChargeGuardAlarmActivity, ChargeGuardService.ACTION_STOP_ALARM)
                        alarmMode = false
                        finish()
                    },
                    onSnooze = { mins ->
                        ChargeGuardService.sendSnooze(this@ChargeGuardAlarmActivity, mins)
                        finish()
                    },
                    onOpenChargeGuard = {
                        startActivity(
                            Intent(this@ChargeGuardAlarmActivity, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/charge_guard")
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                        )
                        finish()
                    },
                    onStopForThisCharger = {
                        ChargeGuardService.sendAction(
                            this@ChargeGuardAlarmActivity,
                            ChargeGuardService.ACTION_STOP_FOR_SESSION
                        )
                        Toast.makeText(
                            this@ChargeGuardAlarmActivity,
                            "Stopped for this charger. Will show again next time you plug in.",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    },
                    onDisableHudForever = {
                        ChargeGuardService.sendAction(
                            this@ChargeGuardAlarmActivity,
                            ChargeGuardService.ACTION_DISABLE_CHARGING_HUD
                        )
                        Toast.makeText(
                            this@ChargeGuardAlarmActivity,
                            "Charging HUD & notification disabled permanently",
                            Toast.LENGTH_SHORT
                        ).show()
                        finish()
                    },
                    onClose = { finish() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ChargeGuardService.cancelHudLaunchNotification(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ChargeGuardService.cancelHudLaunchNotification(this)
    }

    private fun configureLockScreenWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        const val EXTRA_LEVEL = "extra_level"
        const val EXTRA_TARGET = "extra_target"
        const val EXTRA_ALARM_MODE = "extra_alarm_mode"
    }
}

/**
 * Foreground service (specialUse) powering:
 * - Rich lock-screen live charging notification (W, mA, V, °C, ETA to Full & target %, Disable button)
 * - Auto lock-screen charging HUD when plugged in while locked (if enabled)
 * - Automatic Charge Guard target % alarm (sound + repeating vibration) with Stop / Snooze
 * - Optional root hardware charge-stop hysteresis
 */
@AndroidEntryPoint
class ChargeGuardService : Service() {

    @Inject lateinit var systemToolsPrefs: SystemToolsPrefs
    @Inject lateinit var chargeGuardDao: ChargeGuardDao
    @Inject lateinit var rootController: ChargeGuardRootController
    @Inject lateinit var automationEngine: AutomationEngine

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )
    private var alarmRepeatJob: Job? = null
    private var liveTickerJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null

    private var wasPlugged = false
    private var sessionReachedTargetAtMs: Long = 0L
    private var sessionMaxLevelPct: Int = 0
    private var alarmActive = false
    private var alarmStoppedForSession = false
    private var snoozeUntilMs: Long = 0L
    private var lowReminderSent = false
    private var rootStoppedCharging = false
    private var reached100AtMs: Long = 0L
    private var sent100Over1hAlert = false
    private var overnightRemindedDay = -1
    private var lastHudLaunchAtMs: Long = 0L

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> handlePowerConnected()
                Intent.ACTION_POWER_DISCONNECTED -> handlePowerDisconnected()
                Intent.ACTION_BATTERY_CHANGED -> handleBatteryChanged(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        ContextCompat.registerReceiver(this, batteryReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_STOP_SERVICE -> {
                stopAlarmPlayback()
                stopLiveTicker()
                cancelHudLaunchNotification(this)
                restoreRootChargingOnStop()
                AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_FOR_SESSION -> {
                setStoppedForSession(this, true)
                stopAlarmPlayback()
                stopLiveTicker()
                cancelHudLaunchNotification(this)
                cancelAlarmNotification()
                cancelMonitorNotification()
                val cfgNow = systemToolsPrefs.getChargeGuardSnapshot()
                if (!cfgNow.enabled) {
                    AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_DISABLE_CHARGING_HUD -> {
                systemToolsPrefs.updateChargeGuard {
                    it.copy(
                        liveChargingNotifEnabled = false,
                        lockScreenHudEnabled = false,
                        autoOpenLockScreenHud = false
                    )
                }
                stopLiveTicker()
                cancelHudLaunchNotification(this)
                cancelMonitorNotification()
                val cfgNow = systemToolsPrefs.getChargeGuardSnapshot()
                if (!cfgNow.enabled) {
                    AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
            ACTION_STOP_ALARM -> {
                stopAlarmPlayback()
                alarmStoppedForSession = true
                cancelAlarmNotification()
                refreshMonitorNotificationNow()
                scope.launch {
                    val cfg = systemToolsPrefs.getChargeGuardSnapshot()
                    chargeGuardDao.insert(
                        ChargeGuardEventEntity(
                            levelPct = sessionMaxLevelPct,
                            targetPct = cfg.targetPct,
                            action = "STOPPED",
                            result = "User stopped alert"
                        )
                    )
                }
            }
            ACTION_SNOOZE -> {
                val mins = intent.getIntExtra(EXTRA_SNOOZE_MIN, 5).coerceIn(1, 30)
                stopAlarmPlayback()
                snoozeUntilMs = System.currentTimeMillis() + mins * 60_000L
                cancelAlarmNotification()
                refreshMonitorNotificationNow()
                scope.launch {
                    val cfg = systemToolsPrefs.getChargeGuardSnapshot()
                    chargeGuardDao.insert(
                        ChargeGuardEventEntity(
                            levelPct = sessionMaxLevelPct,
                            targetPct = cfg.targetPct,
                            action = "SNOOZED",
                            result = "Snoozed for $mins min"
                        )
                    )
                }
            }
            ACTION_POWER_DISCONNECTED_EVENT -> {
                handlePowerDisconnected()
                return START_NOT_STICKY
            }
        }

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val toolsCfg = systemToolsPrefs.getToolsSnapshot()
        val isPowerConnectedAction = action == ACTION_POWER_CONNECTED_EVENT

        if (isPowerConnectedAction) {
            // Reset per-charger session stop so the screen & notification ALWAYS show on a fresh plug-in
            setStoppedForSession(this, false)
            ensureSessionStartMs(this, forceReset = true)
        }

        val shouldStayRunning = cfg.enabled ||
            cfg.liveChargingNotifEnabled ||
            cfg.lockScreenHudEnabled ||
            toolsCfg.chargingAnimEnabled ||
            toolsCfg.smartOvernightReminderEnabled ||
            toolsCfg.smartFullOverOneHourAlert

        if (!shouldStayRunning) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        val snap = ChargingTelemetryFormatter.readLiveSnapshot(this, cfg.targetPct)
        if (!cfg.enabled && !isPowerConnectedAction && !snap.isPlugged && !toolsCfg.smartOvernightReminderEnabled && !toolsCfg.smartFullOverOneHourAlert) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        if (snap.isPlugged || isPowerConnectedAction) {
            ensureSessionStartMs(this, forceReset = false)
        }

        // Always promote foreground immediately on Android 12-16 before launching HUD or async work
        ensureForeground(cfg, snap)

        if (isPowerConnectedAction) {
            handlePowerConnected()
        } else if (snap.isPlugged && cfg.liveChargingNotifEnabled && !isStoppedForSession(this)) {
            startLiveTicker()
        } else {
            stopLiveTicker()
        }
        return if (snap.isPlugged || isPowerConnectedAction || cfg.enabled) START_STICKY else START_NOT_STICKY
    }

    private fun startLiveTicker() {
        if (liveTickerJob?.isActive == true) return
        liveTickerJob = scope.launch {
            while (isActive) {
                delay(2_000L)
                val cfg = systemToolsPrefs.getChargeGuardSnapshot()
                if (isStoppedForSession(this@ChargeGuardService) && !alarmActive) break
                if (!cfg.liveChargingNotifEnabled && !alarmActive) break
                val snap = ChargingTelemetryFormatter.readLiveSnapshot(this@ChargeGuardService, cfg.targetPct)
                if (!snap.isPlugged) break
                postMonitorNotification(cfg, snap)
            }
        }
    }

    private fun stopLiveTicker() {
        liveTickerJob?.cancel()
        liveTickerJob = null
    }

    private fun handlePowerConnected() {
        val now = System.currentTimeMillis()
        // Deduplicate rapid double broadcasts from BatterySessionReceiver + AutomationBootAndSystemReceiver
        val isDuplicateBurst = wasPlugged && (now - lastHudLaunchAtMs in 0..3_500L)
        wasPlugged = true
        if (!isDuplicateBurst) {
            setStoppedForSession(this, false)
            ensureSessionStartMs(this, forceReset = true)
        }
        alarmStoppedForSession = false
        snoozeUntilMs = 0L
        sessionReachedTargetAtMs = 0L
        reached100AtMs = 0L
        sent100Over1hAlert = false
        lowReminderSent = false

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val toolsCfg = systemToolsPrefs.getToolsSnapshot()
        if (toolsCfg.chargingAnimEnabled && !isDuplicateBurst) {
            ChargingAnimationOverlay.showBriefly(this, toolsCfg.chargingAnimStyle, toolsCfg.chargingAnimDurationSec)
        }
        if (cfg.liveChargingNotifEnabled && !isStoppedForSession(this)) {
            startLiveTicker()
            refreshMonitorNotificationNow()
        }
        maybeOpenLockScreenHudOnPlugIn(cfg)
    }

    private fun maybeOpenLockScreenHudOnPlugIn(cfg: com.example.feature.tools.system.ChargeGuardConfig) {
        if (!cfg.lockScreenHudEnabled || !cfg.autoOpenLockScreenHud) return
        if (isStoppedForSession(this)) return
        val now = System.currentTimeMillis()
        if (now - lastHudLaunchAtMs < 4_500L) return
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isLocked = km?.isKeyguardLocked == true
        val isScreenOff = pm?.isInteractive == false
        if (!isLocked && !isScreenOff) return
        lastHudLaunchAtMs = now

        val snap = ChargingTelemetryFormatter.readLiveSnapshot(this, cfg.targetPct)
        wakeScreenBriefly()
        postFullScreenHudLaunchNotification(cfg, snap)

        // Belt-and-suspenders direct launch (succeeds immediately when overlay permission granted / older Android)
        runCatching {
            startActivity(
                Intent(this, ChargeGuardAlarmActivity::class.java).apply {
                    putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, snap.levelPct)
                    putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, cfg.targetPct)
                    putExtra(ChargeGuardAlarmActivity.EXTRA_ALARM_MODE, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeScreenBriefly() {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "a2z:charging_hud_wake"
            )
            wl.setReferenceCounted(false)
            wl.acquire(4_000L)
        }
    }

    private fun postFullScreenHudLaunchNotification(
        cfg: com.example.feature.tools.system.ChargeGuardConfig,
        snap: LiveChargingSnapshot
    ) {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_HUD_LAUNCH,
            name = "Lock-Screen Charging Display",
            importance = NotificationManager.IMPORTANCE_HIGH
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val fullScreenIntent = Intent(this, ChargeGuardAlarmActivity::class.java).apply {
            putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, snap.levelPct)
            putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, cfg.targetPct)
            putExtra(ChargeGuardAlarmActivity.EXTRA_ALARM_MODE, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val fsiPi = PendingIntent.getActivity(
            this, 8530, fullScreenIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopSessionPi = PendingIntent.getService(
            this, 8531,
            Intent(this, ChargeGuardService::class.java).apply { action = ACTION_STOP_FOR_SESSION },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val copy = ChargingTelemetryFormatter.buildNotificationCopy(
            snap = snap,
            targetPct = cfg.targetPct,
            alarmEnabled = cfg.enabled,
            alarmActive = false,
            rootHoldActive = rootStoppedCharging,
            elapsedChargingMs = getElapsedChargingMs(this)
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_HUD_LAUNCH)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(copy.title)
            .setContentText(copy.summaryLine)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setSilent(true)
            .setAutoCancel(true)
            .setTimeoutAfter(8_000L)
            .setFullScreenIntent(fsiPi, true)
            .setContentIntent(fsiPi)
            .addAction(0, "Stop (Now)", stopSessionPi)
            .build()
        runCatching { nm.notify(NOTIF_HUD_LAUNCH_ID, notif) }
    }

    private fun handlePowerDisconnected() {
        val wasTrackingPlugged = wasPlugged
        wasPlugged = false
        setStoppedForSession(this, false)
        clearSessionStartMs(this)
        stopAlarmPlayback()
        stopLiveTicker()
        cancelHudLaunchNotification(this)
        cancelAlarmNotification()

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val now = System.currentTimeMillis()
        val timeAbove = if (sessionReachedTargetAtMs > 0L) (now - sessionReachedTargetAtMs).coerceAtLeast(0L) else 0L
        val endedWithinTarget = sessionMaxLevelPct in 1..cfg.targetPct

        if (wasTrackingPlugged && cfg.enabled) {
            scope.launch {
                chargeGuardDao.insert(
                    ChargeGuardEventEntity(
                        levelPct = sessionMaxLevelPct,
                        targetPct = cfg.targetPct,
                        action = "UNPLUGGED",
                        result = if (endedWithinTarget) "Unplugged at or below ${cfg.targetPct}%" else "Unplugged above target (${sessionMaxLevelPct}%)",
                        timeAboveTargetMs = timeAbove,
                        endedAtOrBelowTarget = endedWithinTarget
                    )
                )
            }
        }

        if (rootStoppedCharging) {
            rootStoppedCharging = false
            restoreRootChargingOnStop()
        }

        sessionReachedTargetAtMs = 0L
        sessionMaxLevelPct = 0
        alarmStoppedForSession = false
        snoozeUntilMs = 0L
        reached100AtMs = 0L
        sent100Over1hAlert = false

        val toolsCfg = systemToolsPrefs.getToolsSnapshot()
        if (!cfg.enabled && !toolsCfg.smartOvernightReminderEnabled && !toolsCfg.smartFullOverOneHourAlert) {
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
        } else {
            refreshMonitorNotificationNow()
        }
    }

    private fun handleBatteryChanged(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level < 0) return
        val pct = (level * 100) / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val isPlugged = plugged != 0
        val isAc = (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0

        if (isPlugged) {
            wasPlugged = true
            ensureSessionStartMs(this, forceReset = false)
            sessionMaxLevelPct = maxOf(sessionMaxLevelPct, pct)
        }

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val toolsCfg = systemToolsPrefs.getToolsSnapshot()

        if (isPlugged && cfg.liveChargingNotifEnabled && !isStoppedForSession(this)) {
            val snap = ChargingTelemetryFormatter.readLiveSnapshot(this, cfg.targetPct, intent)
            postMonitorNotification(cfg, snap)
            startLiveTicker()
        }

        // Smart Charging Reminder: 100% > 1 hour gentle alert & overnight reminder
        if (isPlugged) {
            if (pct >= 100 && toolsCfg.smartFullOverOneHourAlert) {
                if (reached100AtMs == 0L) reached100AtMs = System.currentTimeMillis()
                if (!sent100Over1hAlert && (System.currentTimeMillis() - reached100AtMs) >= 60 * 60_000L) {
                    sent100Over1hAlert = true
                    postGentleNotification(
                        notifId = 8522,
                        title = "Battery at 100% for over an hour",
                        body = "Unplugging now helps keep long-term battery wear lower."
                    )
                }
            }
            if (toolsCfg.smartOvernightReminderEnabled) {
                val cal = Calendar.getInstance()
                val hr = cal.get(Calendar.HOUR_OF_DAY)
                val day = cal.get(Calendar.DAY_OF_YEAR)
                if (hr == toolsCfg.smartOvernightHour && overnightRemindedDay != day) {
                    overnightRemindedDay = day
                    postGentleNotification(
                        notifId = 8523,
                        title = "Overnight charging reminder",
                        body = "Your phone is plugged in (${pct}%). Consider unplugging or enabling Charge Guard at 80%."
                    )
                }
            }
        }

        if (!cfg.enabled) return

        // Optional lower "resume at" reminder to plug in when discharging
        if (!isPlugged && cfg.lowResumeReminderEnabled && pct <= cfg.resumePct && !lowReminderSent) {
            lowReminderSent = true
            postGentleNotification(
                notifId = 8521,
                title = "Time to plug in (${pct}%)",
                body = "Battery reached your ${cfg.resumePct}% resume-charging reminder."
            )
            scope.launch {
                chargeGuardDao.insert(
                    ChargeGuardEventEntity(
                        levelPct = pct,
                        targetPct = cfg.resumePct,
                        action = "LOW_REMINDER",
                        result = "Reminded to plug in at $pct%"
                    )
                )
            }
        } else if (pct > cfg.resumePct + 3) {
            lowReminderSent = false
        }

        if (cfg.acOnly && !isAc) return
        if (cfg.scheduleEnabled && !isWithinSchedule(cfg.scheduleStartHour, cfg.scheduleEndHour, cfg.scheduleDaysCsv)) {
            return
        }

        // Root charge stop / resume hysteresis
        if (cfg.rootChargeStopEnabled && cfg.rootWarningAccepted && cfg.verifiedRootNodePath.isNotBlank() && isPlugged) {
            if (pct >= cfg.targetPct && !rootStoppedCharging) {
                rootStoppedCharging = true
                scope.launch {
                    val ok = rootController.stopCharging(cfg.verifiedRootNodePath, cfg.verifiedDisableValue)
                    chargeGuardDao.insert(
                        ChargeGuardEventEntity(
                            levelPct = pct,
                            targetPct = cfg.targetPct,
                            action = "ROOT_STOPPED",
                            result = if (ok) "Hardware charging paused at $pct%" else "Failed to write verified node"
                        )
                    )
                }
            } else if (pct <= cfg.resumePct && rootStoppedCharging) {
                rootStoppedCharging = false
                scope.launch {
                    val ok = rootController.resumeCharging(
                        cfg.verifiedRootNodePath,
                        cfg.verifiedEnableValue,
                        cfg.verifiedOriginalValue
                    )
                    chargeGuardDao.insert(
                        ChargeGuardEventEntity(
                            levelPct = pct,
                            targetPct = cfg.resumePct,
                            action = "ROOT_RESUMED",
                            result = if (ok) "Hardware charging resumed at $pct%" else "Failed to restore charging node"
                        )
                    )
                }
            }
        }

        // Alert mode trigger when charging and target % reached
        val now = System.currentTimeMillis()
        if (isCharging && isPlugged && pct >= cfg.targetPct) {
            if (sessionReachedTargetAtMs == 0L) {
                sessionReachedTargetAtMs = now
                scope.launch {
                    chargeGuardDao.insert(
                        ChargeGuardEventEntity(
                            levelPct = pct,
                            targetPct = cfg.targetPct,
                            action = "ALERT_TRIGGERED",
                            result = "Reached ${cfg.targetPct}% while charging"
                        )
                    )
                    automationEngine.dispatchTriggerEvent("charge_guard_reached") { trig ->
                        val thr = trig.params["targetPct"]?.toIntOrNull() ?: cfg.targetPct
                        pct >= thr
                    }
                }
            }
            if (!alarmStoppedForSession && now >= snoozeUntilMs && !alarmActive) {
                startRepeatingAlarm(pct, cfg.targetPct, cfg.alarmSoundUri, cfg.alarmVolumePct, cfg.vibrateEnabled)
            }
        }
    }

    private fun startRepeatingAlarm(
        levelPct: Int,
        targetPct: Int,
        soundUriStr: String,
        volumePct: Int,
        vibrate: Boolean
    ) {
        alarmActive = true
        postFullScreenAlarmNotification(levelPct, targetPct)
        alarmRepeatJob?.cancel()
        alarmRepeatJob = scope.launch {
            while (isActive && alarmActive && wasPlugged && !alarmStoppedForSession) {
                playAlarmBurst(soundUriStr, volumePct, vibrate)
                delay(30_000L)
            }
        }
    }

    private fun playAlarmBurst(soundUriStr: String, volumePct: Int, vibrate: Boolean) {
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1)
                val targetVol = ((volumePct.coerceIn(10, 100) / 100f) * max).toInt().coerceIn(1, max)
                am.setStreamVolume(AudioManager.STREAM_ALARM, targetVol, 0)
            }

            stopAudioOnly()
            val uri = soundUriStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

            val playedWithMediaPlayer = runCatching {
                val mp = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    setDataSource(this@ChargeGuardService, uri)
                    isLooping = false
                    prepare()
                    start()
                }
                mediaPlayer = mp
                scope.launch {
                    delay(8_000L)
                    runCatching { if (mp.isPlaying) mp.stop() }
                    runCatching { mp.release() }
                    if (mediaPlayer === mp) mediaPlayer = null
                }
                true
            }.getOrDefault(false)

            if (!playedWithMediaPlayer) {
                val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val rt = RingtoneManager.getRingtone(this, defaultUri)
                if (rt != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        rt.audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    }
                    fallbackRingtone = rt
                    rt.play()
                    scope.launch {
                        delay(8_000L)
                        runCatching { rt.stop() }
                        if (fallbackRingtone === rt) fallbackRingtone = null
                    }
                }
            }
        }
        if (vibrate) {
            runCatching {
                val pattern = longArrayOf(0, 450, 220, 450, 220, 550)
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(pattern, -1)
                }
            }
        }
    }

    private fun stopAudioOnly() {
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
        runCatching { fallbackRingtone?.stop() }
        fallbackRingtone = null
    }

    private fun stopAlarmPlayback() {
        alarmActive = false
        alarmRepeatJob?.cancel()
        alarmRepeatJob = null
        stopAudioOnly()
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vib.cancel()
        }
    }

    private fun restoreRootChargingOnStop() {
        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        if (cfg.verifiedRootNodePath.isNotBlank()) {
            scope.launch {
                rootController.resumeCharging(
                    cfg.verifiedRootNodePath,
                    cfg.verifiedEnableValue,
                    cfg.verifiedOriginalValue
                )
            }
        }
    }

    private fun postFullScreenAlarmNotification(levelPct: Int, targetPct: Int) {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ALARM,
            name = "Charge Guard Alarm",
            importance = NotificationManager.IMPORTANCE_HIGH
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val fullScreenIntent = Intent(this, ChargeGuardAlarmActivity::class.java).apply {
            putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, levelPct)
            putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, targetPct)
            putExtra(ChargeGuardAlarmActivity.EXTRA_ALARM_MODE, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this, 8510, fullScreenIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPi = PendingIntent.getService(
            this, 8511,
            Intent(this, ChargeGuardService::class.java).apply { action = ACTION_STOP_ALARM },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val snooze5Pi = PendingIntent.getService(
            this, 8512,
            Intent(this, ChargeGuardService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(EXTRA_SNOOZE_MIN, 5)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disablePi = PendingIntent.getService(
            this, 8514,
            Intent(this, ChargeGuardService::class.java).apply { action = ACTION_DISABLE_CHARGING_HUD },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val snap = ChargingTelemetryFormatter.readLiveSnapshot(this, targetPct)
        val copy = ChargingTelemetryFormatter.buildNotificationCopy(
            snap = snap.copy(levelPct = levelPct),
            targetPct = targetPct,
            alarmEnabled = true,
            alarmActive = true,
            rootHoldActive = rootStoppedCharging
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(copy.title)
            .setContentText(copy.summaryLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(copy.expandedText))
            .setSubText(copy.subText)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .setOngoing(true)
            .addAction(0, "Stop Alarm", stopPi)
            .addAction(0, "Snooze 5m", snooze5Pi)
            .addAction(0, "Disable", disablePi)
            .build()

        runCatching { nm.notify(NOTIF_ALARM_ID, notif) }
    }

    private fun cancelAlarmNotification() {
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ALARM_ID)
        }
    }

    private fun cancelMonitorNotification() {
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_MONITOR_ID)
        }
    }

    private fun postGentleNotification(notifId: Int, title: String, body: String) {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_REMINDER,
            name = "Charging Reminders",
            importance = NotificationManager.IMPORTANCE_DEFAULT
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pi = PendingIntent.getActivity(
            this, notifId,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/charge_guard")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(notifId, n) }
    }

    private fun buildMonitorNotification(
        cfg: com.example.feature.tools.system.ChargeGuardConfig,
        snap: LiveChargingSnapshot
    ): Notification {
        val openHudPi = PendingIntent.getActivity(
            this, 8502,
            Intent(this, ChargeGuardAlarmActivity::class.java).apply {
                putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, snap.levelPct)
                putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, cfg.targetPct)
                putExtra(ChargeGuardAlarmActivity.EXTRA_ALARM_MODE, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openGuardPi = PendingIntent.getActivity(
            this, 8501,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/charge_guard")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopSessionPi = PendingIntent.getService(
            this, 8504,
            Intent(this, ChargeGuardService::class.java).apply { action = ACTION_STOP_FOR_SESSION },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disablePi = PendingIntent.getService(
            this, 8503,
            Intent(this, ChargeGuardService::class.java).apply { action = ACTION_DISABLE_CHARGING_HUD },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(snap.isPlugged)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(if (snap.isPlugged && cfg.lockScreenHudEnabled) openHudPi else openGuardPi)

        if (snap.isPlugged) {
            val copy = ChargingTelemetryFormatter.buildNotificationCopy(
                snap = snap,
                targetPct = cfg.targetPct,
                alarmEnabled = cfg.enabled,
                alarmActive = alarmActive,
                rootHoldActive = rootStoppedCharging,
                elapsedChargingMs = getElapsedChargingMs(this)
            )
            builder
                .setContentTitle(copy.title)
                .setContentText(copy.summaryLine)
                .setStyle(NotificationCompat.BigTextStyle().bigText(copy.expandedText))
                .setSubText(copy.subText)
                .setProgress(100, snap.levelPct.coerceIn(0, 100), false)
                .addAction(0, "Lock HUD", openHudPi)
                .addAction(0, "Stop", stopSessionPi)
                .addAction(0, "Disable", disablePi)
        } else {
            builder
                .setContentTitle("Charge Guard armed (${cfg.targetPct}%)")
                .setContentText("Watching battery target · plug in for live speed & temp")
                .setSubText("Standby")
                .addAction(0, "Open", openGuardPi)
                .addAction(0, "Disable", disablePi)
        }

        return builder.build()
    }

    private fun refreshMonitorNotificationNow() {
        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        if (!cfg.liveChargingNotifEnabled && !cfg.enabled) return
        val snap = ChargingTelemetryFormatter.readLiveSnapshot(this, cfg.targetPct)
        postMonitorNotification(cfg, snap)
    }

    private fun postMonitorNotification(
        cfg: com.example.feature.tools.system.ChargeGuardConfig,
        snap: LiveChargingSnapshot
    ) {
        if (!cfg.liveChargingNotifEnabled && !cfg.enabled) return
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_MONITOR,
            name = "Live Charging Monitor",
            importance = NotificationManager.IMPORTANCE_LOW
        )
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIF_MONITOR_ID, buildMonitorNotification(cfg, snap)) }
    }

    private fun ensureForeground(
        cfg: com.example.feature.tools.system.ChargeGuardConfig,
        snap: LiveChargingSnapshot
    ) {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_MONITOR,
            name = "Live Charging Monitor",
            importance = NotificationManager.IMPORTANCE_LOW
        )
        val notif = buildMonitorNotification(cfg, snap)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_MONITOR_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_MONITOR_ID, notif)
            }
        }.onFailure { stopSelf() }
    }

    private fun isWithinSchedule(startHour: Int, endHour: Int, daysCsv: String): Boolean {
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_WEEK)
        val allowedDays = daysCsv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
        if (allowedDays.isNotEmpty() && today !in allowedDays) return false
        val hr = cal.get(Calendar.HOUR_OF_DAY)
        return if (startHour <= endHour) hr in startHour..endHour else (hr >= startHour || hr <= endHour)
    }

    override fun onDestroy() {
        stopLiveTicker()
        stopAlarmPlayback()
        runCatching { unregisterReceiver(batteryReceiver) }
        if (rootStoppedCharging) restoreRootChargingOnStop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val RUNTIME_PREFS = "a2z_charge_guard_runtime"
        private const val KEY_SESSION_START_MS = "session_start_ms"
        private const val KEY_STOPPED_FOR_SESSION = "stopped_for_session"
        private const val CHANNEL_MONITOR = "a2z_charge_guard_monitor"
        private const val CHANNEL_HUD_LAUNCH = "a2z_charge_guard_hud_launch"
        private const val CHANNEL_ALARM = "a2z_charge_guard_alarm"
        private const val CHANNEL_REMINDER = "a2z_charge_guard_reminder"
        private const val NOTIF_MONITOR_ID = 8500
        private const val NOTIF_ALARM_ID = 8510
        private const val NOTIF_HUD_LAUNCH_ID = 8530
        const val ACTION_STOP_SERVICE = "com.example.chargeguard.STOP_SERVICE"
        const val ACTION_STOP_FOR_SESSION = "com.example.chargeguard.STOP_FOR_SESSION"
        const val ACTION_STOP_ALARM = "com.example.chargeguard.STOP_ALARM"
        const val ACTION_SNOOZE = "com.example.chargeguard.SNOOZE"
        const val ACTION_DISABLE_CHARGING_HUD = "com.example.chargeguard.DISABLE_HUD"
        const val ACTION_POWER_CONNECTED_EVENT = "com.example.chargeguard.POWER_CONNECTED"
        const val ACTION_POWER_DISCONNECTED_EVENT = "com.example.chargeguard.POWER_DISCONNECTED"
        const val EXTRA_SNOOZE_MIN = "extra_snooze_min"

        fun getSessionStartMs(context: Context): Long =
            context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                .getLong(KEY_SESSION_START_MS, 0L)

        fun getElapsedChargingMs(context: Context): Long {
            val start = getSessionStartMs(context)
            return if (start > 0L) (System.currentTimeMillis() - start).coerceAtLeast(0L) else 0L
        }

        private fun ensureSessionStartMs(context: Context, forceReset: Boolean) {
            val prefs = context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
            if (forceReset || prefs.getLong(KEY_SESSION_START_MS, 0L) <= 0L) {
                prefs.edit().putLong(KEY_SESSION_START_MS, System.currentTimeMillis()).apply()
            }
        }

        private fun clearSessionStartMs(context: Context) {
            context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                .edit().putLong(KEY_SESSION_START_MS, 0L).apply()
        }

        fun isStoppedForSession(context: Context): Boolean =
            context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_STOPPED_FOR_SESSION, false)

        private fun setStoppedForSession(context: Context, stopped: Boolean) {
            context.getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_STOPPED_FOR_SESSION, stopped).apply()
        }

        fun cancelHudLaunchNotification(context: Context) {
            runCatching {
                (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.cancel(NOTIF_HUD_LAUNCH_ID)
            }
        }

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, ChargeGuardService::class.java))
            }
        }

        fun onPowerConnected(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, ChargeGuardService::class.java).apply {
                        action = ACTION_POWER_CONNECTED_EVENT
                    }
                )
            }
        }

        fun onPowerDisconnected(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, ChargeGuardService::class.java).apply {
                        action = ACTION_POWER_DISCONNECTED_EVENT
                    }
                )
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, ChargeGuardService::class.java).apply { action = ACTION_STOP_SERVICE })
            }
        }

        fun sendAction(context: Context, actionName: String) {
            runCatching {
                context.startService(Intent(context, ChargeGuardService::class.java).apply { action = actionName })
            }
        }

        fun sendSnooze(context: Context, minutes: Int) {
            runCatching {
                context.startService(
                    Intent(context, ChargeGuardService::class.java).apply {
                        action = ACTION_SNOOZE
                        putExtra(EXTRA_SNOOZE_MIN, minutes)
                    }
                )
            }
        }
    }
}
