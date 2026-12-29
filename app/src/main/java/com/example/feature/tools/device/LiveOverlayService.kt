package com.example.feature.tools.device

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
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.compat.AndroidCompatHelpers
import com.example.data.local.PerformanceSessionDao
import com.example.data.local.PerformanceSessionEntity
import com.example.data.local.PreferencesRepository
import com.example.feature.home.DeviceStatsCollector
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
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject

@Immutable
data class PerfSample(
    val timestampMs: Long,
    val fps: Int,
    val cpuMhz: Int,
    val ramPct: Int,
    val tempC: Float,
    val batteryPct: Int
)

/**
 * Draggable floating hardware overlay (SYSTEM_ALERT_WINDOW + specialUse FGS)
 * showing live CPU clock, RAM %, Battery temp/current, and real Choreographer FPS,
 * plus rolling live graph samples and Room session summary logging.
 */
@AndroidEntryPoint
class LiveOverlayService : Service() {

    @Inject lateinit var collector: DeviceStatsCollector
    @Inject lateinit var preferencesRepository: PreferencesRepository
    @Inject lateinit var sessionDao: PerformanceSessionDao

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private var wm: WindowManager? = null
    private var overlayView: TextView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var pollJob: Job? = null

    private var frameCount = 0
    private var lastFpsTimestampNs = 0L
    private var currentFps = 60

    private var sessionStartMs = 0L
    private var sessionStartBattery = -1
    private var sessionFpsSum = 0L
    private var sessionSampleCount = 0
    private var sessionPeakTemp = 0f
    private var sessionLastBattery = -1

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (lastFpsTimestampNs == 0L) lastFpsTimestampNs = frameTimeNanos
            frameCount++
            val elapsed = frameTimeNanos - lastFpsTimestampNs
            if (elapsed >= 1_000_000_000L) {
                currentFps = ((frameCount * 1_000_000_000L) / elapsed).toInt().coerceIn(1, 240)
                frameCount = 0
                lastFpsTimestampNs = frameTimeNanos
            }
            if (overlayView != null) {
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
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

        if (overlayView == null) {
            sessionStartMs = System.currentTimeMillis()
            sessionStartBattery = -1
            sessionFpsSum = 0L
            sessionSampleCount = 0
            sessionPeakTemp = 0f
            _liveSamples.value = emptyList()
            attachOverlay()
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
        _isRunning.value = true
        startPolling()
        return START_STICKY
    }

    private fun attachOverlay() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val tv = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 11.5f
            setPadding(24, 16, 24, 16)
            background = GradientDrawable().apply {
                setColor(Color.argb(215, 16, 24, 29))
                cornerRadius = 24f
            }
            text = "A2Z Live\nLoading…"
        }

        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 180
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        tv.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    runCatching { wm?.updateViewLayout(tv, params) }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm?.addView(tv, params)
            overlayView = tv
            layoutParams = params
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = serviceScope.launch {
            while (isActive) {
                val settings = preferencesRepository.getSnapshot()
                val snap = withContext(Dispatchers.Default) { collector.collectSnapshot() }
                val peakClock = snap.cpu.coreFrequenciesMhz.maxOrNull() ?: 0
                val ramPct = (snap.ram.usedFraction * 100).toInt()
                val batPct = snap.battery.percentage
                if (sessionStartBattery < 0) sessionStartBattery = batPct
                sessionLastBattery = batPct
                sessionFpsSum += currentFps
                sessionSampleCount++
                sessionPeakTemp = maxOf(sessionPeakTemp, snap.battery.temperatureC)

                val sample = PerfSample(
                    timestampMs = System.currentTimeMillis(),
                    fps = currentFps,
                    cpuMhz = peakClock,
                    ramPct = ramPct,
                    tempC = snap.battery.temperatureC,
                    batteryPct = batPct
                )
                _liveSamples.value = (_liveSamples.value + sample).takeLast(60)

                val text = String.format(
                    Locale.US,
                    "FPS %d · CPU %d MHz\nRAM %d%% · %.1f°C · %d mA",
                    currentFps,
                    peakClock,
                    ramPct,
                    snap.battery.temperatureC,
                    snap.battery.currentMa
                )
                overlayView?.apply {
                    this.text = text
                    this.alpha = settings.overlayAlpha
                    this.textSize = 11.5f * settings.overlayScale
                }
                delay(1000L)
            }
        }
    }

    override fun onDestroy() {
        pollJob?.cancel()
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        overlayView?.let { runCatching { wm?.removeView(it) } }
        overlayView = null
        _isRunning.value = false

        if (sessionStartMs > 0L && sessionSampleCount >= 3) {
            val endMs = System.currentTimeMillis()
            val avgFps = (sessionFpsSum / sessionSampleCount.coerceAtLeast(1)).toInt()
            val drain = (sessionStartBattery - sessionLastBattery).coerceAtLeast(0)
            val peakCpu = _liveSamples.value.maxOfOrNull { it.cpuMhz } ?: 0
            val entity = PerformanceSessionEntity(
                startTimeMs = sessionStartMs,
                endTimeMs = endMs,
                avgFpsEstimate = avgFps,
                peakTempC = sessionPeakTemp,
                batteryUsedPct = drain,
                peakCpuMhz = peakCpu
            )
            CoroutineScope(
                SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
            ).launch {
                runCatching { sessionDao.insert(entity) }
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        AndroidCompatHelpers.ensureNotificationChannelCompat(
            context = this,
            channelId = CHANNEL_ID,
            name = "Live Stats Overlay",
            importance = NotificationManager.IMPORTANCE_LOW
        )
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("A2Z Live Overlay active")
            .setContentText("Showing draggable CPU, RAM, Battery & FPS stats")
            .setOngoing(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "a2z_live_overlay_channel"
        private const val NOTIF_ID = 7201
        private const val ACTION_STOP = "com.example.overlay.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _liveSamples = MutableStateFlow<List<PerfSample>>(emptyList())
        val liveSamples: StateFlow<List<PerfSample>> = _liveSamples.asStateFlow()

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, LiveOverlayService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, LiveOverlayService::class.java).apply { action = ACTION_STOP })
            }
        }
    }
}
