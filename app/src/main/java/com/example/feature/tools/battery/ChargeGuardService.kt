package com.example.feature.tools.battery

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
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
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.ChargeGuardDao
import com.example.data.local.ChargeGuardEventEntity
import com.example.feature.automation.AutomationEngine
import com.example.feature.tools.system.ChargingAnimationOverlay
import com.example.feature.tools.system.SystemToolsPrefs
import com.example.ui.theme.DroidHubTheme
import dagger.hilt.android.AndroidEntryPoint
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
import kotlin.math.abs

/**
 * Full-screen alarm activity shown when Charge Guard target % is reached
 * (uses USE_FULL_SCREEN_INTENT on lock screen).
 */
class ChargeGuardAlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }

        val level = intent.getIntExtra(EXTRA_LEVEL, 80)
        val target = intent.getIntExtra(EXTRA_TARGET, 80)

        setContent {
            DroidHubTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(84.dp)
                        )
                        Spacer(Modifier.height(20.dp))
                        Text(
                            text = "Battery reached $target%",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Current level: $level%. Unplug your charger now to protect battery health.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(32.dp))
                        Button(
                            onClick = {
                                ChargeGuardService.sendAction(this@ChargeGuardAlarmActivity, ChargeGuardService.ACTION_STOP_ALARM)
                                finish()
                            },
                            modifier = Modifier.fillMaxWidth().height(54.dp)
                        ) {
                            Text("Stop alarm")
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    ChargeGuardService.sendSnooze(this@ChargeGuardAlarmActivity, 5)
                                    finish()
                                },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Snooze 5 min") }
                            OutlinedButton(
                                onClick = {
                                    ChargeGuardService.sendSnooze(this@ChargeGuardAlarmActivity, 10)
                                    finish()
                                },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) { Text("Snooze 10 min") }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_LEVEL = "extra_level"
        const val EXTRA_TARGET = "extra_target"
    }
}

/**
 * Foreground service (specialUse) listening to ACTION_BATTERY_CHANGED for Charge Guard,
 * Smart Charging Reminders (overnight / >1h at 100%), and optional root charge-stop.
 */
@AndroidEntryPoint
class ChargeGuardService : Service() {

    @Inject lateinit var systemToolsPrefs: SystemToolsPrefs
    @Inject lateinit var chargeGuardDao: ChargeGuardDao
    @Inject lateinit var rootController: ChargeGuardRootController
    @Inject lateinit var automationEngine: AutomationEngine

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var alarmRepeatJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null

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
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopAlarmPlayback()
                restoreRootChargingOnStop()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_ALARM -> {
                stopAlarmPlayback()
                alarmStoppedForSession = true
                cancelAlarmNotification()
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
        }

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val toolsCfg = systemToolsPrefs.getToolsSnapshot()
        if (!cfg.enabled && !toolsCfg.chargingAnimEnabled && !toolsCfg.smartOvernightReminderEnabled && !toolsCfg.smartFullOverOneHourAlert) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureForeground(cfg.targetPct)
        return START_STICKY
    }

    private fun handlePowerConnected() {
        wasPlugged = true
        alarmStoppedForSession = false
        snoozeUntilMs = 0L
        sessionReachedTargetAtMs = 0L
        reached100AtMs = 0L
        sent100Over1hAlert = false
        lowReminderSent = false

        val toolsCfg = systemToolsPrefs.getToolsSnapshot()
        if (toolsCfg.chargingAnimEnabled) {
            ChargingAnimationOverlay.showBriefly(this, toolsCfg.chargingAnimStyle, toolsCfg.chargingAnimDurationSec)
        }
    }

    private fun handlePowerDisconnected() {
        val wasTrackingPlugged = wasPlugged
        wasPlugged = false
        stopAlarmPlayback()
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
            sessionMaxLevelPct = maxOf(sessionMaxLevelPct, pct)
        }

        val cfg = systemToolsPrefs.getChargeGuardSnapshot()
        val toolsCfg = systemToolsPrefs.getToolsSnapshot()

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

        // Check AC-only filter & active schedule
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

        // Alert mode trigger when charging and target reached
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

            mediaPlayer?.release()
            val uri = soundUriStr.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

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
        }
        if (vibrate) {
            runCatching {
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400, 200, 400), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(longArrayOf(0, 400, 200, 400, 200, 400), -1)
                }
            }
        }
    }

    private fun stopAlarmPlayback() {
        alarmActive = false
        alarmRepeatJob?.cancel()
        alarmRepeatJob = null
        runCatching {
            mediaPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        }
        mediaPlayer = null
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
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ALARM, "Charge Guard Alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(true)
                }
            )
        }

        val fullScreenIntent = Intent(this, ChargeGuardAlarmActivity::class.java).apply {
            putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, levelPct)
            putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, targetPct)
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
        val snooze10Pi = PendingIntent.getService(
            this, 8513,
            Intent(this, ChargeGuardService::class.java).apply {
                action = ACTION_SNOOZE
                putExtra(EXTRA_SNOOZE_MIN, 10)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Battery reached $targetPct%. Unplug now.")
            .setContentText("Current level: $levelPct%. Alarm repeats every 30s until unplugged.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPi, true)
            .setOngoing(true)
            .addAction(0, "Stop", stopPi)
            .addAction(0, "Snooze 5m", snooze5Pi)
            .addAction(0, "Snooze 10m", snooze10Pi)
            .build()

        runCatching { nm.notify(NOTIF_ALARM_ID, notif) }
    }

    private fun cancelAlarmNotification() {
        runCatching {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ALARM_ID)
        }
    }

    private fun postGentleNotification(notifId: Int, title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_REMINDER, "Charging Reminders", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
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
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(notifId, n) }
    }

    private fun ensureForeground(targetPct: Int) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_MONITOR, "Charge Guard Monitor", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
        val openPi = PendingIntent.getActivity(
            this, 8501,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/charge_guard")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Charge Guard active")
            .setContentText("Watching battery target ($targetPct%)")
            .setOngoing(true)
            .setContentIntent(openPi)
            .build()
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
        stopAlarmPlayback()
        runCatching { unregisterReceiver(batteryReceiver) }
        if (rootStoppedCharging) restoreRootChargingOnStop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_MONITOR = "a2z_charge_guard_monitor"
        private const val CHANNEL_ALARM = "a2z_charge_guard_alarm"
        private const val CHANNEL_REMINDER = "a2z_charge_guard_reminder"
        private const val NOTIF_MONITOR_ID = 8500
        private const val NOTIF_ALARM_ID = 8510
        const val ACTION_STOP_SERVICE = "com.example.chargeguard.STOP_SERVICE"
        const val ACTION_STOP_ALARM = "com.example.chargeguard.STOP_ALARM"
        const val ACTION_SNOOZE = "com.example.chargeguard.SNOOZE"
        const val EXTRA_SNOOZE_MIN = "extra_snooze_min"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, ChargeGuardService::class.java))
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
