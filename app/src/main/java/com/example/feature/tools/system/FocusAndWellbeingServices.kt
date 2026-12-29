package com.example.feature.tools.system

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.feature.tools.device.LiveOverlayService
import com.example.feature.tools.utilities.ScreenFilterService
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
import java.util.Calendar
import javax.inject.Inject

/**
 * 1) Focus Mode foreground service: countdown timer, DND activation, and optional
 * blocking overlay when the user opens a selected distracting app.
 */
@AndroidEntryPoint
class FocusModeService : Service() {
    @Inject lateinit var prefs: SystemToolsPrefs

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ceHandler)
    private var timerJob: Job? = null
    private var prevInterruptionFilter: Int = NotificationManager.INTERRUPTION_FILTER_ALL
    private var wm: WindowManager? = null
    private var blockOverlay: LinearLayout? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopFocusCleanly()
                return START_NOT_STICKY
            }
            else -> {
                val cfg = prefs.getToolsSnapshot()
                val durationMin = intent?.getIntExtra(EXTRA_MINUTES, cfg.focusDurationMin) ?: cfg.focusDurationMin
                startFocusSession(durationMin.coerceIn(1, 240))
            }
        }
        return START_STICKY
    }

    private fun startFocusSession(minutes: Int) {
        wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        enableDndIfAllowed()
        _isActive.value = true
        _remainingSec.value = minutes * 60

        startForegroundSafe(NOTIF_ID, buildNotif("Focus mode active", "${minutes}m remaining"))

        timerJob?.cancel()
        timerJob = scope.launch {
            var secs = minutes * 60
            while (isActive && secs > 0) {
                _remainingSec.value = secs
                if (secs % 15 == 0) {
                    val m = secs / 60
                    val s = secs % 60
                    updateNotif("Focus mode active", String.format("%02d:%02d remaining", m, s))
                }
                checkBlockedForegroundApp()
                delay(1_000L)
                secs--
            }
            if (isActive) {
                stopFocusCleanly()
            }
        }
    }

    private fun checkBlockedForegroundApp() {
        val blocked = prefs.getToolsSnapshot().focusBlockedPackages
        if (blocked.isEmpty() || !Settings.canDrawOverlays(this)) {
            removeBlockOverlay()
            return
        }
        val fg = queryTopPackage(this) ?: return
        if (fg in blocked && fg != packageName) {
            showBlockOverlay(fg)
        } else {
            removeBlockOverlay()
        }
    }

    private fun showBlockOverlay(blockedPkg: String) {
        if (blockOverlay != null) return
        val appLabel = runCatching {
            val ai = packageManager.getApplicationInfo(blockedPkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(blockedPkg)

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(242, 18, 22, 28))
            setPadding(64, 64, 64, 64)
            addView(TextView(context).apply {
                text = "Focus Mode Active"
                setTextColor(Color.WHITE)
                textSize = 24f
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = "$appLabel is paused during your focus session."
                setTextColor(Color.LTGRAY)
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(0, 24, 0, 48)
            })
            addView(Button(context).apply {
                text = "Back to Home"
                setOnClickListener {
                    removeBlockOverlay()
                    startActivity(Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            })
        }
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
            blockOverlay = container
        }
    }

    private fun removeBlockOverlay() {
        blockOverlay?.let { runCatching { wm?.removeView(it) } }
        blockOverlay = null
    }

    private fun enableDndIfAllowed() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.isNotificationPolicyAccessGranted) {
            prevInterruptionFilter = nm.currentInterruptionFilter
            val filter = if (prefs.getToolsSnapshot().focusAllowStarredCalls) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALARMS
            }
            runCatching { nm.setInterruptionFilter(filter) }
        }
    }

    private fun restoreDnd() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.isNotificationPolicyAccessGranted) {
            runCatching { nm.setInterruptionFilter(prevInterruptionFilter) }
        }
    }

    private fun stopFocusCleanly() {
        timerJob?.cancel()
        removeBlockOverlay()
        restoreDnd()
        _isActive.value = false
        _remainingSec.value = 0
        AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
        stopSelf()
    }

    override fun onDestroy() {
        timerJob?.cancel()
        removeBlockOverlay()
        _isActive.value = false
        _remainingSec.value = 0
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(id: Int, notif: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(id, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(id, notif)
        }
    }

    private fun buildNotif(title: String, body: String): Notification {
        AndroidCompatHelpers.ensureNotificationChannelCompat(this, CHANNEL_ID, "Focus Mode", NotificationManager.IMPORTANCE_LOW)
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, FocusModeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .addAction(0, "End focus", stopPi)
            .build()
    }

    private fun updateNotif(title: String, body: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotif(title, body))
    }

    companion object {
        private const val CHANNEL_ID = "a2z_focus_mode_ch"
        private const val NOTIF_ID = 7401
        private const val ACTION_STOP = "com.example.focus.STOP"
        private const val EXTRA_MINUTES = "minutes"

        private val _isActive = MutableStateFlow(false)
        val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

        private val _remainingSec = MutableStateFlow(0)
        val remainingSec: StateFlow<Int> = _remainingSec.asStateFlow()

        fun start(context: Context, minutes: Int? = null) {
            val intent = Intent(context, FocusModeService::class.java).apply {
                if (minutes != null) putExtra(EXTRA_MINUTES, minutes)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, FocusModeService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}

/**
 * 2) Flip to Silence: accelerometer + proximity face-down detection switches to DND or Silent
 * and restores previous state when picked up.
 */
@AndroidEntryPoint
class FlipToSilenceService : Service(), SensorEventListener {
    @Inject lateinit var prefs: SystemToolsPrefs

    private var sm: SensorManager? = null
    private var isNear = false
    private var isFaceDown = false
    private var silencedByFlip = false
    private var prevRingerMode = AudioManager.RINGER_MODE_NORMAL
    private var prevDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            restoreStateIfNeeded()
            _isRunning.value = false
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        AndroidCompatHelpers.ensureNotificationChannelCompat(this, CHANNEL_ID, "Flip to Silence", NotificationManager.IMPORTANCE_MIN)
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Flip to Silence active")
            .setContentText("Place phone face-down to mute automatically")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        sm?.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
            sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
        _isRunning.value = true
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PROXIMITY -> {
                isNear = event.values[0] < (event.sensor.maximumRange.coerceAtMost(5f))
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val z = event.values[2]
                isFaceDown = z < -8.2f
            }
        }
        val shouldSilence = isFaceDown && isNear
        if (shouldSilence && !silencedByFlip) {
            applySilence()
        } else if (!isFaceDown && silencedByFlip) {
            restoreStateIfNeeded()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun applySilence() {
        val mode = prefs.getToolsSnapshot().flipToSilenceMode
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (mode == "DND" && nm?.isNotificationPolicyAccessGranted == true) {
            prevDndFilter = nm.currentInterruptionFilter
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
            silencedByFlip = true
            _currentlySilenced.value = true
        } else if (am != null) {
            prevRingerMode = am.ringerMode
            runCatching { am.ringerMode = AudioManager.RINGER_MODE_SILENT }
            silencedByFlip = true
            _currentlySilenced.value = true
        }
    }

    private fun restoreStateIfNeeded() {
        if (!silencedByFlip) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (prefs.getToolsSnapshot().flipToSilenceMode == "DND" && nm?.isNotificationPolicyAccessGranted == true) {
            runCatching { nm.setInterruptionFilter(prevDndFilter) }
        } else if (am != null) {
            runCatching { am.ringerMode = prevRingerMode }
        }
        silencedByFlip = false
        _currentlySilenced.value = false
    }

    override fun onDestroy() {
        sm?.unregisterListener(this)
        restoreStateIfNeeded()
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_flip_silence_ch"
        private const val NOTIF_ID = 7402
        private const val ACTION_STOP = "com.example.flip.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _currentlySilenced = MutableStateFlow(false)
        val currentlySilenced: StateFlow<Boolean> = _currentlySilenced.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, FlipToSilenceService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, FlipToSilenceService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}

/**
 * 3) Driving Mode foreground service: turns on DND and keeps a clean distraction-free driving banner active.
 */
@AndroidEntryPoint
class DrivingModeService : Service() {
    private var prevFilter = NotificationManager.INTERRUPTION_FILTER_ALL

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            restoreDnd()
            _isActive.value = false
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.isNotificationPolicyAccessGranted) {
            prevFilter = nm.currentInterruptionFilter
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        }
        AndroidCompatHelpers.ensureNotificationChannelCompat(this, CHANNEL_ID, "Driving Mode", NotificationManager.IMPORTANCE_LOW)
        val stopPi = PendingIntent.getService(
            this, 1, Intent(this, DrivingModeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Driving Mode active")
            .setContentText("Do Not Disturb is active while driving")
            .setOngoing(true)
            .addAction(0, "Exit driving mode", stopPi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        _isActive.value = true
        return START_STICKY
    }

    private fun restoreDnd() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.isNotificationPolicyAccessGranted) {
            runCatching { nm.setInterruptionFilter(prevFilter) }
        }
    }

    override fun onDestroy() {
        restoreDnd()
        _isActive.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_driving_mode_ch"
        private const val NOTIF_ID = 7403
        private const val ACTION_STOP = "com.example.driving.STOP"

        private val _isActive = MutableStateFlow(false)
        val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DrivingModeService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, DrivingModeService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}

/**
 * 4) Wind-down (bedtime) schedule alarm receiver & helper.
 */
object WindDownScheduler {
    const val ACTION_WIND_START = "com.example.winddown.START"
    const val ACTION_WIND_END = "com.example.winddown.END"

    fun syncSchedule(context: Context, cfg: SystemToolsConfig) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val startPi = PendingIntent.getBroadcast(
            context, 8101, Intent(context, WindDownAlarmReceiver::class.java).apply { action = ACTION_WIND_START },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val endPi = PendingIntent.getBroadcast(
            context, 8102, Intent(context, WindDownAlarmReceiver::class.java).apply { action = ACTION_WIND_END },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (!cfg.windDownEnabled) {
            am.cancel(startPi)
            am.cancel(endPi)
            return
        }
        scheduleDaily(am, cfg.windDownStartHour, cfg.windDownStartMin, startPi)
        scheduleDaily(am, cfg.windDownEndHour, cfg.windDownEndMin, endPi)
    }

    private fun scheduleDaily(am: AlarmManager, hour: Int, min: Int, pi: PendingIntent) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, min.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) add(Calendar.DAY_OF_YEAR, 1)
        }
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }
}

class WindDownAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = SystemToolsPrefs(context.applicationContext)
        val cfg = prefs.getToolsSnapshot()
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        when (intent.action) {
            WindDownScheduler.ACTION_WIND_START -> {
                if (Settings.canDrawOverlays(context)) {
                    ScreenFilterService.startOrUpdate(context, warmth = cfg.windDownWarmth, dimAlpha = 0.28f, mode = "WARM")
                }
                if (cfg.windDownEnableDnd && nm?.isNotificationPolicyAccessGranted == true) {
                    runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS) }
                }
                if (Settings.System.canWrite(context)) {
                    val value = ((cfg.windDownBrightnessPct / 100f) * 255f).toInt().coerceIn(8, 255)
                    runCatching {
                        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                        Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, value)
                    }
                }
            }
            WindDownScheduler.ACTION_WIND_END -> {
                ScreenFilterService.stop(context)
                if (nm?.isNotificationPolicyAccessGranted == true) {
                    runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL) }
                }
            }
        }
        WindDownScheduler.syncSchedule(context, cfg)
    }
}

/**
 * 6) Game Booster foreground service: watches selected games via UsageStatsManager,
 * activates DND and optional LiveOverlayService when a game is in foreground, and restores on exit.
 */
@AndroidEntryPoint
class GameBoosterService : Service() {
    @Inject lateinit var prefs: SystemToolsPrefs

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var pollJob: Job? = null
    private var activeGamePkg: String? = null
    private var prevDndFilter = NotificationManager.INTERRUPTION_FILTER_ALL

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            deactivateGameSession()
            _isRunning.value = false
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        AndroidCompatHelpers.ensureNotificationChannelCompat(this, CHANNEL_ID, "Game Booster", NotificationManager.IMPORTANCE_MIN)
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Game Booster ready")
            .setContentText("Watching selected games for DND & performance overlay")
            .setOngoing(true)
            .build()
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

        _isRunning.value = true
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                val cfg = prefs.getToolsSnapshot()
                val topPkg = queryTopPackage(this@GameBoosterService)
                if (topPkg != null && topPkg in cfg.gamePackages) {
                    if (activeGamePkg != topPkg) {
                        activeGamePkg = topPkg
                        _activeGame.value = topPkg
                        activateGameSession(cfg)
                    }
                } else if (activeGamePkg != null && topPkg != null && topPkg != packageName) {
                    deactivateGameSession()
                }
                delay(2_500L)
            }
        }
        return START_STICKY
    }

    private fun activateGameSession(cfg: SystemToolsConfig) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (cfg.gameBoosterAutoDnd && nm?.isNotificationPolicyAccessGranted == true) {
            prevDndFilter = nm.currentInterruptionFilter
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        }
        if (cfg.gameBoosterShowOverlay && Settings.canDrawOverlays(this)) {
            LiveOverlayService.start(this)
        }
    }

    private fun deactivateGameSession() {
        if (activeGamePkg == null) return
        activeGamePkg = null
        _activeGame.value = null
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm?.isNotificationPolicyAccessGranted == true) {
            runCatching { nm.setInterruptionFilter(prevDndFilter) }
        }
        if (prefs.getToolsSnapshot().gameBoosterShowOverlay) {
            LiveOverlayService.stop(this)
        }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        deactivateGameSession()
        _isRunning.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_game_booster_ch"
        private const val NOTIF_ID = 7406
        private const val ACTION_STOP = "com.example.gamebooster.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _activeGame = MutableStateFlow<String?>(null)
        val activeGame: StateFlow<String?> = _activeGame.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, GameBoosterService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, GameBoosterService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}

internal fun queryTopPackage(context: Context): String? = runCatching {
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
    val end = System.currentTimeMillis()
    val events = usm.queryEvents(end - 20_000L, end)
    val ev = UsageEvents.Event()
    var latest: String? = null
    while (events.hasNextEvent()) {
        events.getNextEvent(ev)
        if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
            latest = ev.packageName
        }
    }
    latest
}.getOrNull()
