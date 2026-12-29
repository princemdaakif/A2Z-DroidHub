package com.example.feature.tools.system

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.dreams.DreamService
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 16) Always-On Clock (Android Screen Saver / DreamService) with digital/minimal/large styles,
 * burn-in pixel shift, battery percentage, notification count, and optional lost-phone owner info.
 */
class AlwaysOnClockDreamService : DreamService() {

    private val handler = Handler(Looper.getMainLooper())
    private var rootLayout: LinearLayout? = null
    private var timeText: TextView? = null
    private var dateText: TextView? = null
    private var statusText: TextView? = null
    private var lostCardText: TextView? = null
    private var shiftIndex = 0

    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 15_000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false
        isFullscreen = true
        isScreenBright = false

        val prefs = SystemToolsPrefs(applicationContext)
        val cfg = prefs.getToolsSnapshot()

        val params = window?.attributes
        if (params != null) {
            params.screenBrightness = (cfg.aodBrightnessPct.coerceIn(5, 80) / 100f)
            window?.attributes = params
        }

        val clockSizeSp = when (cfg.aodClockStyle) {
            "LARGE" -> 76f
            "MINIMAL" -> 42f
            else -> 58f
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(48, 48, 48, 48)
        }

        val tvTime = TextView(this).apply {
            setTextColor(Color.argb(220, 235, 240, 248))
            textSize = clockSizeSp
            gravity = Gravity.CENTER
        }
        val tvDate = TextView(this).apply {
            setTextColor(Color.argb(175, 190, 200, 215))
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 24)
        }
        val tvStatus = TextView(this).apply {
            setTextColor(Color.argb(180, 145, 195, 255))
            textSize = 15f
            gravity = Gravity.CENTER
        }
        val tvLost = TextView(this).apply {
            setTextColor(Color.argb(165, 215, 220, 228))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 32, 0, 0)
        }

        container.addView(tvTime)
        container.addView(tvDate)
        container.addView(tvStatus)
        container.addView(tvLost)

        rootLayout = container
        timeText = tvTime
        dateText = tvDate
        statusText = tvStatus
        lostCardText = tvLost
        setContentView(container)
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        handler.post(tickRunnable)
    }

    override fun onDreamingStopped() {
        handler.removeCallbacks(tickRunnable)
        super.onDreamingStopped()
    }

    private fun updateClock() {
        val prefs = SystemToolsPrefs(applicationContext)
        val cfg = prefs.getToolsSnapshot()
        val now = Date()
        timeText?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        dateText?.text = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)

        val batIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0

        val notifPart = if (cfg.aodShowNotifCount && com.example.core.flavor.PlatformBridge.isNotificationListenerConnected.value) {
            " · ${com.example.core.flavor.PlatformBridge.activeNotificationCount.value} notifications"
        } else ""
        statusText?.text = "Battery $pct%$notifPart"

        val lostInfo = buildString {
            if (cfg.lostPhoneOwnerName.isNotBlank()) append("Owner: ${cfg.lostPhoneOwnerName}")
            if (cfg.lostPhoneBackupNumber.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append("If found call: ${cfg.lostPhoneBackupNumber}")
            }
        }
        lostCardText?.text = lostInfo

        if (cfg.aodBurnInShift) {
            val offsets = listOf(-18f to -14f, 16f to -10f, 12f to 18f, -14f to 16f, 0f to 0f)
            val (dx, dy) = offsets[shiftIndex % offsets.size]
            shiftIndex++
            rootLayout?.translationX = dx
            rootLayout?.translationY = dy
        }
    }
}

/**
 * 17) Charging Animation & Info Overlay: lightweight overlay shown briefly when charger connects.
 */
object ChargingAnimationOverlay {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeView: LinearLayout? = null

    fun showBriefly(context: Context, style: String, durationSec: Int) {
        if (!Settings.canDrawOverlays(context)) return
        val appCtx = context.applicationContext
        mainHandler.post {
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            activeView?.let { runCatching { wm.removeView(it) } }
            activeView = null

            val batIntent = appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
            val voltageMv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            val bm = appCtx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val rawCur = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
            val ma = if (rawCur == Int.MIN_VALUE) 0 else if (abs(rawCur) > 10_000) rawCur / 1000 else rawCur
            val watts = (voltageMv / 1000f) * (abs(ma) / 1000f)

            val accent = when (style) {
                "WAVE" -> Color.rgb(56, 189, 248)
                "MINIMAL" -> Color.rgb(167, 243, 208)
                else -> Color.rgb(74, 222, 128)
            }

            val box = LinearLayout(appCtx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(64, 48, 64, 48)
                background = GradientDrawable().apply {
                    setColor(Color.argb(232, 12, 18, 24))
                    cornerRadius = 48f
                    setStroke(5, accent)
                }
                addView(TextView(appCtx).apply {
                    text = "⚡ $pct%"
                    setTextColor(accent)
                    textSize = 36f
                    gravity = Gravity.CENTER
                })
                addView(TextView(appCtx).apply {
                    text = if (watts > 0.1f) {
                        String.format(Locale.US, "Charging · %.1f W · %d mV", watts, voltageMv)
                    } else {
                        "Charging · $voltageMv mV"
                    }
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setPadding(0, 12, 0, 0)
                })
                alpha = 0f
            }

            @Suppress("DEPRECATION")
            val overlayType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.CENTER }

            runCatching {
                wm.addView(box, params)
                activeView = box
                box.animate().alpha(1f).scaleX(1.03f).scaleY(1.03f).setDuration(350L).start()
            }

            val ms = durationSec.coerceIn(3, 15) * 1000L
            mainHandler.postDelayed({
                activeView?.let { v ->
                    v.animate().alpha(0f).setDuration(300L).withEndAction {
                        runCatching { wm.removeView(v) }
                        if (activeView === v) activeView = null
                    }.start()
                }
            }, ms)
        }
    }
}
