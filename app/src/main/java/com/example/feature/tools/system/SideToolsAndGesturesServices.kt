package com.example.feature.tools.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.core.flavor.PlatformBridge
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 8) Edge Panel: 100% offline thin handle & 5-tab sidebar + floating tools (no Accessibility service).
 */
@AndroidEntryPoint
class EdgePanelService : Service() {
    @Inject lateinit var edgePanelPreferences: com.example.feature.tools.edgepanel.EdgePanelPreferences
    @Inject lateinit var overlayHost: com.example.feature.tools.edgepanel.EdgePanelOverlayHost

    private val serviceScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() +
            kotlinx.coroutines.Dispatchers.IO +
            kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            overlayHost.detachAll()
            _isRunning.value = false
            _isPaused.value = false
            serviceScope.launch {
                edgePanelPreferences.update { it.copy(enabled = false, paused = false) }
            }
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Edge Panel",
            importance = NotificationManager.IMPORTANCE_MIN,
            description = "Controls active, pause/resume, and stop state for A2Z Edge Panel"
        )

        val nowPaused = when (action) {
            ACTION_PAUSE -> true
            ACTION_RESUME -> false
            else -> _isPaused.value
        }

        _isRunning.value = true
        _isPaused.value = nowPaused

        val notif = buildNotification(paused = nowPaused)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        serviceScope.launch {
            edgePanelPreferences.update { it.copy(enabled = true, paused = nowPaused) }
        }

        if (nowPaused) {
            overlayHost.detachAll()
        } else {
            overlayHost.attachOrRefreshHandle()
        }
        return START_STICKY
    }

    private fun buildNotification(paused: Boolean): Notification {
        val openStudioIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/edge_panel")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val contentPi = android.app.PendingIntent.getActivity(
            this,
            7408,
            openStudioIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, EdgePanelService::class.java).apply {
            action = if (paused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePi = android.app.PendingIntent.getService(
            this,
            7409,
            toggleIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, EdgePanelService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = android.app.PendingIntent.getService(
            this,
            7410,
            stopIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle(if (paused) "Edge Panel paused" else "Edge Panel active")
            .setContentText(
                if (paused) "Handle hidden temporarily · tap Resume to show again"
                else "Swipe edge handle for apps, contacts, tools & clipboard"
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPi)
            .addAction(0, if (paused) "Resume" else "Pause", togglePi)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    override fun onDestroy() {
        overlayHost.detachAll()
        _isRunning.value = false
        _isPaused.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_edge_panel_ch"
        private const val NOTIF_ID = 7408
        private const val ACTION_PAUSE = "com.example.edgepanel.PAUSE"
        private const val ACTION_RESUME = "com.example.edgepanel.RESUME"
        private const val ACTION_STOP = "com.example.edgepanel.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isPaused = MutableStateFlow(false)
        val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, EdgePanelService::class.java).apply { action = ACTION_RESUME }
                )
            }
        }

        fun pause(context: Context) {
            runCatching {
                context.startService(Intent(context, EdgePanelService::class.java).apply { action = ACTION_PAUSE })
            }
        }

        fun resume(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, EdgePanelService::class.java).apply { action = ACTION_RESUME }
                )
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, EdgePanelService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}

/**
 * 9) Floating Assistive Button: draggable floating circle expanding into system & tool actions.
 */
@AndroidEntryPoint
class AssistiveButtonService : Service() {
    @Inject lateinit var prefs: SystemToolsPrefs

    private var wm: WindowManager? = null
    private var fabView: TextView? = null
    private var menuView: LinearLayout? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            removeAll()
            _isRunning.value = false
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Floating Assistive Button",
            importance = NotificationManager.IMPORTANCE_MIN
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Assistive Button active")
            .setContentText("Tap floating button for quick actions")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        removeAll()
        attachFab()
        _isRunning.value = true
        return START_STICKY
    }

    private fun attachFab() {
        val cfg = prefs.getToolsSnapshot()
        val density = resources.displayMetrics.density
        val sizePx = (cfg.assistiveButtonSizeDp.coerceIn(40, 72) * density).toInt()
        val fab = TextView(this).apply {
            text = "◎"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            alpha = cfg.assistiveButtonAlpha.coerceIn(0.35f, 1f)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(225, 36, 44, 56))
                setStroke((2 * density).toInt(), Color.argb(200, 120, 175, 255))
            }
        }
        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * density).toInt()
            y = (280 * density).toInt()
        }

        var initX = 0
        var initY = 0
        var downX = 0f
        var downY = 0f
        var moved = false

        fab.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    downX = ev.rawX
                    downY = ev.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downX).toInt()
                    val dy = (ev.rawY - downY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = initX + dx
                    params.y = initY + dy
                    runCatching { wm?.updateViewLayout(fab, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleMenu()
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm?.addView(fab, params)
            fabView = fab
        }
    }

    private fun toggleMenu() {
        if (menuView != null) {
            removeMenu()
            return
        }
        val density = resources.displayMetrics.density
        val a11yReady = PlatformBridge.isAccessibilityConnected.value
        val menu = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt(), (16 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.argb(242, 20, 24, 30))
                cornerRadius = 20f * density
            }
            addView(TextView(context).apply {
                text = if (a11yReady) "Assistive Actions" else "Assistive Actions (Basic)"
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(0, 0, 0, (8 * density).toInt())
            })
            fun addBtn(label: String, onClick: () -> Unit) {
                addView(Button(context).apply {
                    text = label
                    setOnClickListener {
                        removeMenu()
                        onClick()
                    }
                })
            }
            addBtn("Home") {
                if (!PlatformBridge.performGlobalHome()) {
                    startActivity(Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }
            if (a11yReady) {
                addBtn("Back") { PlatformBridge.performGlobalBack() }
                addBtn("Recents") { PlatformBridge.performGlobalRecents() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    addBtn("Lock screen") { PlatformBridge.performGlobalLockScreen() }
                    addBtn("Screenshot") { PlatformBridge.performGlobalTakeScreenshot() }
                }
            }
            addBtn("Volume panel") {
                val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.adjustVolume(AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI)
            }
            addBtn("Open DroidHub") {
                startActivity(Intent(this@AssistiveButtonService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            }
            addBtn("Close menu") { removeMenu() }
        }
        @Suppress("DEPRECATION")
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        runCatching {
            wm?.addView(menu, params)
            menuView = menu
        }
    }

    private fun removeMenu() {
        menuView?.let { runCatching { wm?.removeView(it) } }
        menuView = null
    }

    private fun removeAll() {
        removeMenu()
        fabView?.let { runCatching { wm?.removeView(it) } }
        fabView = null
    }

    override fun onDestroy() {
        removeAll()
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_assistive_btn_ch"
        private const val NOTIF_ID = 7409
        private const val ACTION_STOP = "com.example.assistive.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, AssistiveButtonService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, AssistiveButtonService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}

/**
 * 10) Shake & Back-tap Shortcuts (accelerometer-based; back-tap is approximate).
 */
@AndroidEntryPoint
class GestureShortcutService : Service(), SensorEventListener {
    @Inject lateinit var prefs: SystemToolsPrefs

    private var sm: SensorManager? = null
    private var lastShakeTimeMs = 0L
    private var lastTapSpikeMs = 0L
    private var lastZ = 9.8f
    private var torchOn = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            sm?.unregisterListener(this)
            _isRunning.value = false
            AndroidCompatHelpers.stopForegroundCompat(this, removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Gesture Shortcuts",
            importance = NotificationManager.IMPORTANCE_MIN
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Gesture shortcuts active")
            .setContentText("Listening for shake / back-tap gestures")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        sm = getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sm?.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        _isRunning.value = true
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val cfg = prefs.getToolsSnapshot()
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val now = System.currentTimeMillis()

        // Shake detection
        val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        val shakeThreshold = 3.2f - (cfg.shakeSensitivity.coerceIn(0.1f, 1f) * 1.4f) // 1.8G to 3.0G
        if (cfg.shakeForTorchEnabled && gForce > shakeThreshold && now - lastShakeTimeMs > 1200L) {
            lastShakeTimeMs = now
            _lastDetectedGesture.value = "Shake detected (${String.format("%.1f", gForce)}G)"
            toggleFlashlight()
            return
        }

        // Approximate double back-tap detection on Z axis sharp impulses
        val deltaZ = abs(z - lastZ)
        lastZ = z
        val tapThreshold = 9.0f - (cfg.backTapSensitivity.coerceIn(0.1f, 1f) * 4.5f) // 4.5 to 8.5 m/s^2
        if (cfg.backTapEnabled && deltaZ > tapThreshold && gForce < 2.2f) {
            if (now - lastTapSpikeMs in 130L..550L) {
                lastTapSpikeMs = 0L
                _lastDetectedGesture.value = "Double back-tap detected"
                triggerBackTapAction(cfg.backTapToolId)
            } else {
                lastTapSpikeMs = now
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun toggleFlashlight() {
        runCatching {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
        }
    }

    private fun triggerBackTapAction(toolId: String) {
        if (toolId == "flashlight") {
            toggleFlashlight()
            return
        }
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/$toolId")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        runCatching { startActivity(intent) }
    }

    override fun onDestroy() {
        sm?.unregisterListener(this)
        _isRunning.value = false
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "a2z_gesture_shortcuts_ch"
        private const val NOTIF_ID = 7410
        private const val ACTION_STOP = "com.example.gestures.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastDetectedGesture = MutableStateFlow("Waiting for gesture…")
        val lastDetectedGesture: StateFlow<String> = _lastDetectedGesture.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, GestureShortcutService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.startService(Intent(context, GestureShortcutService::class.java).apply { action = ACTION_STOP }) }
        }
    }
}
