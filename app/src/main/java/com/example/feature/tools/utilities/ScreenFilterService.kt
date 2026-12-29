package com.example.feature.tools.utilities

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.feature.tools.system.SystemToolsPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Foreground service (specialUse) that renders a non-touchable full-screen
 * Eye Comfort (Warm / Sepia / Grayscale tint) + Extra Dim overlay and optional Lost-Phone info strip.
 */
class ScreenFilterService : Service() {

    private var windowManager: WindowManager? = null
    private var filterView: FrameLayout? = null
    private var lostInfoLabel: TextView? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                removeOverlay()
                _isRunning.value = false
                androidx.core.app.ServiceCompat.stopForeground(this, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE, ACTION_START, null -> {
                if (!Settings.canDrawOverlays(this)) {
                    _isRunning.value = false
                    stopSelf()
                    return START_NOT_STICKY
                }
                val warmth = intent?.getFloatExtra(EXTRA_WARMTH, _warmth.value) ?: _warmth.value
                val dimAlpha = intent?.getFloatExtra(EXTRA_DIM, _dimAlpha.value) ?: _dimAlpha.value
                val mode = intent?.getStringExtra(EXTRA_MODE) ?: _mode.value
                _warmth.value = warmth.coerceIn(0f, 0.7f)
                _dimAlpha.value = dimAlpha.coerceIn(0f, 0.75f)
                _mode.value = mode
                ensureForeground(mode)
                attachOrUpdateOverlay(_warmth.value, _dimAlpha.value, mode)
                _isRunning.value = true
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        removeOverlay()
        _isRunning.value = false
        super.onDestroy()
    }

    private fun ensureForeground(mode: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Eye Comfort & Screen Filter", NotificationManager.IMPORTANCE_LOW)
                    .apply { setShowBadge(false) }
            )
        }
        val openPending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopPending = PendingIntent.getService(
            this, 1, Intent(this, ScreenFilterService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val label = when (mode) {
            "SEPIA" -> "Sepia reading filter active"
            "GRAYSCALE" -> "Grayscale dim veil active"
            else -> "Eye comfort & extra dim active"
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("Eye Comfort active")
            .setContentText(label)
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(0, "Turn off", stopPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun attachOrUpdateOverlay(warmth: Float, dimAlpha: Float, mode: String) {
        val color = computeTintColor(warmth, dimAlpha, mode)
        val toolsCfg = SystemToolsPrefs(applicationContext).getToolsSnapshot()
        val lostText = if (toolsCfg.lostPhoneShowOnFilter &&
            (toolsCfg.lostPhoneOwnerName.isNotBlank() || toolsCfg.lostPhoneBackupNumber.isNotBlank())
        ) {
            buildString {
                if (toolsCfg.lostPhoneOwnerName.isNotBlank()) append("Owner: ${toolsCfg.lostPhoneOwnerName}")
                if (toolsCfg.lostPhoneBackupNumber.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append("If found: ${toolsCfg.lostPhoneBackupNumber}")
                }
            }
        } else ""

        val existing = filterView
        if (existing != null) {
            existing.setBackgroundColor(color)
            lostInfoLabel?.apply {
                text = lostText
                visibility = if (lostText.isNotBlank()) View.VISIBLE else View.GONE
            }
            return
        }

        val container = FrameLayout(this).apply {
            setBackgroundColor(color)
            isClickable = false
            isFocusable = false
        }
        val tv = TextView(this).apply {
            text = lostText
            setTextColor(Color.argb(190, 255, 255, 255))
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            textSize = 11f
            setPadding(24, 8, 24, 8)
            visibility = if (lostText.isNotBlank()) View.VISIBLE else View.GONE
        }
        container.addView(
            tv,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = 48 }
        )

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_SYSTEM_OVERLAY
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        runCatching {
            windowManager?.addView(container, params)
            filterView = container
            lostInfoLabel = tv
        }
    }

    private fun removeOverlay() {
        filterView?.let { v -> runCatching { windowManager?.removeView(v) } }
        filterView = null
        lostInfoLabel = null
    }

    private fun computeTintColor(warmth: Float, dimAlpha: Float, mode: String): Int {
        val totalAlpha = (warmth + dimAlpha).coerceIn(0f, 0.85f)
        if (totalAlpha <= 0.01f) return Color.TRANSPARENT
        val a = (totalAlpha * 255).toInt().coerceIn(0, 218)
        return when (mode) {
            "SEPIA" -> {
                val ratio = (warmth / totalAlpha).coerceIn(0f, 1f)
                Color.argb(a, (205 * ratio).toInt(), (150 * ratio).toInt(), (95 * ratio).toInt())
            }
            "GRAYSCALE" -> {
                val ratio = (warmth / totalAlpha).coerceIn(0f, 1f)
                val g = (80 * ratio).toInt()
                Color.argb(a, g, g, g)
            }
            else -> {
                val warmRatio = (warmth / totalAlpha).coerceIn(0f, 1f)
                Color.argb(a, (255 * warmRatio).toInt(), (140 * warmRatio).toInt(), (20 * warmRatio).toInt())
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "screen_filter_channel"
        private const val NOTIF_ID = 4108
        private const val ACTION_START = "com.example.SCREEN_FILTER_START"
        private const val ACTION_UPDATE = "com.example.SCREEN_FILTER_UPDATE"
        private const val ACTION_STOP = "com.example.SCREEN_FILTER_STOP"
        private const val EXTRA_WARMTH = "warmth"
        private const val EXTRA_DIM = "dim"
        private const val EXTRA_MODE = "mode"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _warmth = MutableStateFlow(0.25f)
        val warmth: StateFlow<Float> = _warmth.asStateFlow()

        private val _dimAlpha = MutableStateFlow(0.20f)
        val dimAlpha: StateFlow<Float> = _dimAlpha.asStateFlow()

        private val _mode = MutableStateFlow("WARM")
        val mode: StateFlow<String> = _mode.asStateFlow()

        fun startOrUpdate(context: Context, warmth: Float, dimAlpha: Float, mode: String = _mode.value) {
            val intent = Intent(context, ScreenFilterService::class.java).apply {
                action = if (_isRunning.value) ACTION_UPDATE else ACTION_START
                putExtra(EXTRA_WARMTH, warmth)
                putExtra(EXTRA_DIM, dimAlpha)
                putExtra(EXTRA_MODE, mode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, ScreenFilterService::class.java).apply { action = ACTION_STOP }
                )
            }
        }
    }
}
