package com.example.feature.audiotoolbox

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class AudioToolboxMonitorService : Service() {

    @Inject lateinit var prefs: AudioToolboxPrefs
    @Inject lateinit var deviceRepo: AudioDeviceInfoRepository

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var receiverRegistered = false
    private var tickJob: Job? = null
    private var lastLowBatteryAlertAddress: String? = null
    private var lastConnectTriggerAtMs: Long = 0L
    private var listeningStartElapsedMs: Long = 0L
    private var lastListeningAlertStep: Int = 0
    private var wasBtAudioConnected: Boolean = false

    private val btReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action ?: return
            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            }
            val deviceName = runCatching { device?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bluetooth Audio"

            when (action) {
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
                    if (state == BluetoothProfile.STATE_CONNECTED) {
                        onBluetoothAudioConnected(deviceName)
                    } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                        onBluetoothAudioDisconnected(deviceName)
                    }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    if (wasBtAudioConnected) {
                        onBluetoothAudioDisconnected(deviceName)
                    }
                }
                "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED" -> {
                    val level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1)
                    val addr = device?.address ?: deviceName
                    if (level in 0..100) {
                        handleBatteryLevelUpdate(deviceName, addr, level)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureChannels()
        registerBtReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopSleepTimerInternal()
                stopSelfSafely()
                return START_NOT_STICKY
            }
            ACTION_START_SLEEP_TIMER -> {
                val mins = intent.getIntExtra(EXTRA_MINUTES, 30).coerceIn(1, 240)
                startSleepTimerInternal(mins)
            }
            ACTION_CANCEL_SLEEP_TIMER -> {
                stopSleepTimerInternal()
            }
        }

        val hasAutomation = prefs.hasAnyBackgroundAutomation()
        if (!hasAutomation && _sleepTimerRemainingMs.value <= 0L) {
            stopSelfSafely()
            return START_NOT_STICKY
        }

        val notification = buildForegroundNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_MONITOR_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            )
        } else {
            startForeground(NOTIF_MONITOR_ID, notification)
        }
        _isRunning.value = true
        startTickerLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        tickJob?.cancel()
        tickJob = null
        unregisterBtReceiver()
        _isRunning.value = false
        _sleepTimerRemainingMs.value = 0L
        _listeningSessionSeconds.value = 0L
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startSleepTimerInternal(minutes: Int) {
        sleepDeadlineElapsedMs = SystemClock.elapsedRealtime() + minutes * 60_000L
        _sleepTimerRemainingMs.value = minutes * 60_000L
        updateForegroundNotification()
    }

    private fun stopSleepTimerInternal() {
        sleepDeadlineElapsedMs = 0L
        _sleepTimerRemainingMs.value = 0L
        updateForegroundNotification()
    }

    private fun startTickerLoop() {
        if (tickJob?.isActive == true) return
        tickJob = serviceScope.launch {
            var lastWidgetUpdateMs = 0L
            var lastWidgetSignature = ""
            while (isActive) {
                val nowElapsed = SystemClock.elapsedRealtime()

                // 1. Sleep timer countdown
                if (sleepDeadlineElapsedMs > 0L) {
                    val remaining = (sleepDeadlineElapsedMs - nowElapsed).coerceAtLeast(0L)
                    _sleepTimerRemainingMs.value = remaining
                    if (remaining == 0L) {
                        sleepDeadlineElapsedMs = 0L
                        executeSleepTimerPause()
                        if (!prefs.hasAnyBackgroundAutomation()) {
                            stopSelfSafely()
                            break
                        }
                    }
                }

                // 2. Listening session tracker & low-battery check
                val cfg = prefs.loadAutomationConfig()
                val info = runCatching { deviceRepo.inspectConnectedDevice() }.getOrNull()
                if (info != null && info.isBluetoothConnected) {
                    wasBtAudioConnected = true
                    if (listeningStartElapsedMs == 0L) {
                        listeningStartElapsedMs = nowElapsed
                        lastListeningAlertStep = 0
                    }
                    val totalSec = ((nowElapsed - listeningStartElapsedMs) / 1000L).coerceAtLeast(0L)
                    _listeningSessionSeconds.value = totalSec

                    if (cfg.listeningReminderEnabled) {
                        val intervalSec = cfg.listeningReminderMinutes.coerceAtLeast(15) * 60L
                        val step = (totalSec / intervalSec).toInt()
                        if (step > 0 && step > lastListeningAlertStep) {
                            lastListeningAlertStep = step
                            postAlertNotification(
                                id = NOTIF_ALERT_BASE + 3,
                                title = "Listening break reminder",
                                body = "You've listened via ${info.deviceName} for ${totalSec / 60} min. Consider resting your ears."
                            )
                        }
                    }

                    val batt = info.batteryPercent
                    if (cfg.lowBatteryAlertEnabled && batt != null) {
                        handleBatteryLevelUpdate(
                            info.deviceName,
                            info.deviceAddress.ifBlank { info.deviceName },
                            batt
                        )
                    }
                } else {
                    if (wasBtAudioConnected && cfg.disconnectAlertEnabled) {
                        onBluetoothAudioDisconnected("Bluetooth audio device")
                    }
                    wasBtAudioConnected = false
                    listeningStartElapsedMs = 0L
                    lastListeningAlertStep = 0
                    _listeningSessionSeconds.value = 0L
                }

                val sleepMinsLeft = if (_sleepTimerRemainingMs.value > 0L) ((_sleepTimerRemainingMs.value / 60_000L) + 1L) else 0L
                val sig = "${info?.isBluetoothConnected}|${info?.deviceName}|${info?.batteryPercent}|$sleepMinsLeft"
                if (sig != lastWidgetSignature || (nowElapsed - lastWidgetUpdateMs) >= 60_000L) {
                    lastWidgetSignature = sig
                    lastWidgetUpdateMs = nowElapsed
                    updateForegroundNotification()
                    AudioToolboxWidgetUpdater.triggerImmediate(applicationContext)
                }

                delay(if (sleepDeadlineElapsedMs > 0L) 1_000L else 10_000L)
            }
        }
    }

    private fun onBluetoothAudioConnected(deviceName: String) {
        val now = System.currentTimeMillis()
        if (now - lastConnectTriggerAtMs < 4_000L) return
        lastConnectTriggerAtMs = now
        wasBtAudioConnected = true
        lastLowBatteryAlertAddress = null
        if (listeningStartElapsedMs == 0L) {
            listeningStartElapsedMs = SystemClock.elapsedRealtime()
            lastListeningAlertStep = 0
        }

        val cfg = prefs.loadAutomationConfig()
        if (cfg.autoVolumeEnabled) {
            val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null && !am.isVolumeFixed) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = ((cfg.autoVolumePercent.coerceIn(10, 100) / 100f) * max)
                    .roundToInt()
                    .coerceIn(0, max)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
            }
        }

        if (cfg.autoOpenAppEnabled && cfg.autoOpenPackageName.isNotBlank()) {
            val launched = deviceRepo.launchPackage(cfg.autoOpenPackageName)
            val appLabel = cfg.autoOpenAppLabel.ifBlank { cfg.autoOpenPackageName }
            val launchIntent = packageManager.getLaunchIntentForPackage(cfg.autoOpenPackageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val pi = launchIntent?.let {
                PendingIntent.getActivity(
                    this,
                    402,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            postAlertNotification(
                id = NOTIF_ALERT_BASE + 4,
                title = "$deviceName connected",
                body = if (launched) {
                    "Auto-set volume & opened $appLabel."
                } else {
                    "Tap to open $appLabel."
                },
                contentIntent = pi
            )
        }
        AudioToolboxWidgetUpdater.triggerImmediate(applicationContext)
    }

    private fun onBluetoothAudioDisconnected(deviceName: String) {
        if (!wasBtAudioConnected) return
        wasBtAudioConnected = false
        listeningStartElapsedMs = 0L
        lastListeningAlertStep = 0
        _listeningSessionSeconds.value = 0L

        val cfg = prefs.loadAutomationConfig()
        if (cfg.disconnectAlertEnabled) {
            postAlertNotification(
                id = NOTIF_ALERT_BASE + 2,
                title = "Bluetooth audio disconnected",
                body = "$deviceName disconnected. Check your earbuds or speaker."
            )
            triggerShortVibrate()
        }
        AudioToolboxWidgetUpdater.triggerImmediate(applicationContext)
    }

    private fun handleBatteryLevelUpdate(deviceName: String, deviceKey: String, level: Int) {
        val cfg = prefs.loadAutomationConfig()
        if (!cfg.lowBatteryAlertEnabled) return
        if (level <= cfg.lowBatteryThresholdPct && lastLowBatteryAlertAddress != "$deviceKey:$level") {
            lastLowBatteryAlertAddress = "$deviceKey:$level"
            postAlertNotification(
                id = NOTIF_ALERT_BASE + 1,
                title = "Low earbud/speaker battery ($level%)",
                body = "$deviceName is down to $level% battery."
            )
        }
    }

    private fun executeSleepTimerPause() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE)
            val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE)
            am.dispatchMediaKeyEvent(down)
            am.dispatchMediaKeyEvent(up)
        }
        runCatching {
            val focusReq = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener {}
                .build()
            am.requestAudioFocus(focusReq)
            serviceScope.launch {
                delay(700L)
                runCatching { am.abandonAudioFocusRequest(focusReq) }
            }
        }
        postAlertNotification(
            id = NOTIF_ALERT_BASE + 5,
            title = "Sleep timer finished",
            body = "Audio playback pause command sent."
        )
    }

    private fun triggerShortVibrate() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                v?.vibrate(VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    private fun registerBtReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED")
        }
        runCatching {
            ContextCompat.registerReceiver(this, btReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun unregisterBtReceiver() {
        if (!receiverRegistered) return
        runCatching { unregisterReceiver(btReceiver) }
        receiverRegistered = false
    }

    private fun ensureChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_MONITOR) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_MONITOR,
                    "Audio Toolbox Automation",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Monitors Bluetooth audio connect, sleep timer & listening alerts"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    "Audio Toolbox Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Low battery, disconnect, and listening time alerts"
                }
            )
        }
    }

    private fun buildForegroundNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/audio_toolbox")
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val openPi = PendingIntent.getActivity(
            this,
            510,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = Intent(this, AudioToolboxMonitorService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPi = PendingIntent.getService(
            this,
            511,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val remMs = _sleepTimerRemainingMs.value
        val content = if (remMs > 0L) {
            val mins = (remMs / 60_000L)
            val secs = ((remMs % 60_000L) / 1000L)
            "Sleep timer: ${mins}m ${secs}s · Bluetooth audio rules active"
        } else {
            "Monitoring Bluetooth earbuds/speaker automations"
        }

        return NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Audio Toolbox Active")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    private fun updateForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        nm.notify(NOTIF_MONITOR_ID, buildForegroundNotification())
    }

    private fun postAlertNotification(
        id: Int,
        title: String,
        body: String,
        contentIntent: PendingIntent? = null
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val fallbackPi = contentIntent ?: PendingIntent.getActivity(
            this,
            id,
            Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/audio_toolbox")
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(fallbackPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { nm.notify(id, notif) }
    }

    private fun stopSelfSafely() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        const val CHANNEL_MONITOR = "audio_toolbox_monitor_ch"
        const val CHANNEL_ALERTS = "audio_toolbox_alerts_ch"
        const val NOTIF_MONITOR_ID = 9410
        const val NOTIF_ALERT_BASE = 9420

        const val ACTION_SYNC_AUTOMATION = "com.example.feature.audiotoolbox.ACTION_SYNC"
        const val ACTION_START_SLEEP_TIMER = "com.example.feature.audiotoolbox.ACTION_START_SLEEP"
        const val ACTION_CANCEL_SLEEP_TIMER = "com.example.feature.audiotoolbox.ACTION_CANCEL_SLEEP"
        const val ACTION_STOP_SERVICE = "com.example.feature.audiotoolbox.ACTION_STOP"
        const val EXTRA_MINUTES = "extra_minutes"

        private var sleepDeadlineElapsedMs: Long = 0L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _sleepTimerRemainingMs = MutableStateFlow(0L)
        val sleepTimerRemainingMs: StateFlow<Long> = _sleepTimerRemainingMs.asStateFlow()

        private val _listeningSessionSeconds = MutableStateFlow(0L)
        val listeningSessionSeconds: StateFlow<Long> = _listeningSessionSeconds.asStateFlow()

        fun syncAutomationService(context: Context, prefs: AudioToolboxPrefs) {
            val shouldRun = prefs.hasAnyBackgroundAutomation() || _sleepTimerRemainingMs.value > 0L
            val intent = Intent(context, AudioToolboxMonitorService::class.java).apply {
                action = if (shouldRun) ACTION_SYNC_AUTOMATION else ACTION_STOP_SERVICE
            }
            if (shouldRun) {
                runCatching { ContextCompat.startForegroundService(context, intent) }
            } else if (_isRunning.value) {
                runCatching { context.startService(intent) }
            }
        }

        fun startSleepTimer(context: Context, minutes: Int) {
            val intent = Intent(context, AudioToolboxMonitorService::class.java).apply {
                action = ACTION_START_SLEEP_TIMER
                putExtra(EXTRA_MINUTES, minutes)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun cancelSleepTimer(context: Context) {
            val intent = Intent(context, AudioToolboxMonitorService::class.java).apply {
                action = ACTION_CANCEL_SLEEP_TIMER
            }
            if (_isRunning.value) {
                runCatching { context.startService(intent) }
            } else {
                _sleepTimerRemainingMs.value = 0L
            }
        }
    }
}
