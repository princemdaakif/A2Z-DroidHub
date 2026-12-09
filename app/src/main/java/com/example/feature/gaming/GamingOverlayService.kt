package com.example.feature.gaming

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.feature.automation.SmartAutomationExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Unified Foreground Service for all 6 Gaming Tools:
 * - Auto Game Mode Booster & Per-Game Refresh Rate Locker foreground monitor
 * - Live TCP Ping Monitor & draggable floating Ping badge
 * - Thermal & Overheat Guard (configurable threshold + alert/auto-dim)
 * - Floating Crosshair overlay (non-touchable, customizable style/color/size/opacity)
 * - OLED black AFK Touch-Lock screen overlay (hold to unlock)
 * - In-Game Edge Quick Sidebar (translucent handle -> glassmorphic mini control panel)
 */
class GamingOverlayService : Service() {

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ceHandler)
    private var wm: WindowManager? = null

    private var pingBadgeView: TextView? = null
    private var pingBadgeLp: WindowManager.LayoutParams? = null
    private var crosshairView: CrosshairCanvasView? = null
    private var afkLockView: View? = null
    private var sidebarHandleView: View? = null
    private var sidebarPanelView: View? = null

    private var monitorJob: Job? = null
    private var pingJob: Job? = null
    private var activeBoostedGame: String? = null
    private var activeLockedHzGame: String? = null
    private var savedBrightness: Int? = null
    private var savedDndFilter: Int? = null
    private var lastOverheatAlertMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        startForegroundSafe()

        scope.launch {
            GamingToolsPrefs.state.collectLatest { cfg ->
                if (!GamingToolsPrefs.needsOverlayOrWatcher(cfg)) {
                    stopSelf()
                    return@collectLatest
                }
                syncOverlays(cfg)
                syncLoops(cfg)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val cfg = GamingToolsPrefs.ensureLoaded(this)
        if (!GamingToolsPrefs.needsOverlayOrWatcher(cfg)) {
            stopSelf()
            return START_NOT_STICKY
        }
        syncOverlays(cfg)
        syncLoops(cfg)
        return START_STICKY
    }

    private fun syncOverlays(cfg: GamingToolsState) {
        val canDraw = Settings.canDrawOverlays(this)
        if (!canDraw) {
            removeAllOverlays()
            return
        }

        // 1. Live Ping Floating Badge
        if (cfg.pingFloatingBadge) showOrUpdatePingBadge() else removePingBadge()

        // 2. Floating Crosshair
        if (cfg.crosshairEnabled) showOrUpdateCrosshair(cfg) else removeCrosshair()

        // 3. AFK Touch Lock
        if (cfg.afkTouchLockActive) showAfkLockOverlay() else removeAfkLockOverlay()

        // 4. In-Game Edge Quick Sidebar
        if (cfg.edgeSidebarEnabled) showEdgeSidebarHandle(cfg) else {
            removeEdgeSidebarHandle()
            removeEdgeSidebarPanel()
        }
    }

    private fun syncLoops(cfg: GamingToolsState) {
        // Ping loop
        if (cfg.pingMonitorEnabled || cfg.pingFloatingBadge || (cfg.edgeSidebarEnabled && cfg.sidebarShowPing)) {
            if (pingJob?.isActive != true) {
                pingJob = scope.launch(Dispatchers.IO) {
                    var totalSent = 0
                    var totalLost = 0
                    val recent = ArrayDeque<Int>(24)
                    while (isActive) {
                        val s = GamingToolsPrefs.ensureLoaded(this@GamingOverlayService)
                        val rtt = GamingToolsActions.measureTcpPingMs(s.pingHost)
                        totalSent++
                        if (rtt < 0) totalLost++
                        if (recent.size >= 24) recent.removeFirst()
                        recent.addLast(if (rtt < 0) 0 else rtt)
                        val lossPct = if (totalSent == 0) 0 else ((totalLost * 100) / totalSent).coerceIn(0, 100)
                        val listCopy = recent.toList()
                        val jitter = GamingToolsActions.computeJitter(listCopy)
                        GamingToolsPrefs.updateTelemetry {
                            it.copy(
                                pingMs = rtt,
                                packetLossPct = lossPct,
                                jitterMs = jitter,
                                pingHistory = listCopy
                            )
                        }
                        withContext(Dispatchers.Main) {
                            updatePingBadgeText(rtt, lossPct)
                        }
                        delay(2_000L)
                    }
                }
            }
        } else {
            pingJob?.cancel()
            pingJob = null
        }

        // Game Mode / Refresh Locker / Thermal loop
        if (cfg.gameModeEnabled || cfg.refreshLockerEnabled || cfg.thermalGuardEnabled || cfg.edgeSidebarEnabled) {
            if (monitorJob?.isActive != true) {
                monitorJob = scope.launch(Dispatchers.IO) {
                    while (isActive) {
                        val s = GamingToolsPrefs.ensureLoaded(this@GamingOverlayService)
                        val temp = GamingToolsActions.readBatteryTempC(this@GamingOverlayService)
                        val overheated = s.thermalGuardEnabled && temp >= s.thermalThresholdC
                        GamingToolsPrefs.updateTelemetry {
                            it.copy(batteryTempC = temp, thermalWarningActive = overheated)
                        }
                        if (overheated && System.currentTimeMillis() - lastOverheatAlertMs > 90_000L) {
                            lastOverheatAlertMs = System.currentTimeMillis()
                            if (s.thermalAlertEnabled) {
                                SmartAutomationExecutor.postAlertNotification(
                                    this@GamingOverlayService,
                                    8510,
                                    "Thermal Guard: ${"%.1f".format(temp)}°C",
                                    "Device exceeded ${"%.0f".format(s.thermalThresholdC)}°C threshold during gaming."
                                )
                            }
                            if (s.thermalAutoDim && Settings.System.canWrite(this@GamingOverlayService)) {
                                runCatching {
                                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                                    Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 95)
                                }
                            }
                        }

                        if (s.gameModeEnabled || s.refreshLockerEnabled) {
                            val fg = queryTopPackage()
                            if (fg != null && fg != packageName) {
                                handleForegroundGame(s, fg)
                            }
                        }
                        delay(2_500L)
                    }
                }
            }
        } else {
            monitorJob?.cancel()
            monitorJob = null
        }
    }

    private suspend fun handleForegroundGame(s: GamingToolsState, fg: String) {
        // Game Mode Booster
        if (s.gameModeEnabled && s.selectedGames.isNotEmpty()) {
            if (fg in s.selectedGames && activeBoostedGame != fg) {
                activeBoostedGame = fg
                saveSystemStateBeforeGame()
                GamingToolsPrefs.updateTelemetry {
                    it.copy(activeGamePkg = fg, sessionStartMs = System.currentTimeMillis())
                }
                GamingToolsActions.boostGameSessionNow(this)
            } else if (fg !in s.selectedGames && activeBoostedGame != null) {
                activeBoostedGame = null
                GamingToolsPrefs.updateTelemetry { it.copy(activeGamePkg = null) }
                if (s.gameRestoreOnExit) restoreSystemStateAfterGame()
            }
        }

        // Per-Game Refresh Rate Locker (Pro/Shizuku)
        if (s.refreshLockerEnabled && s.perGameRefreshHz.isNotEmpty()) {
            val targetHz = s.perGameRefreshHz[fg]
            if (targetHz != null && activeLockedHzGame != fg) {
                activeLockedHzGame = fg
                GamingToolsActions.applyRefreshRatePro(this, targetHz)
            } else if (targetHz == null && activeLockedHzGame != null) {
                activeLockedHzGame = null
                GamingToolsActions.applyRefreshRatePro(this, s.defaultRevertHz)
            }
        }
    }

    private fun saveSystemStateBeforeGame() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm?.isNotificationPolicyAccessGranted == true && savedDndFilter == null) {
            savedDndFilter = nm.currentInterruptionFilter
        }
        if (Settings.System.canWrite(this) && savedBrightness == null) {
            savedBrightness = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 140)
        }
    }

    private fun restoreSystemStateAfterGame() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        savedDndFilter?.let { prev ->
            if (nm?.isNotificationPolicyAccessGranted == true) {
                runCatching { nm.setInterruptionFilter(prev) }
            }
        }
        savedBrightness?.let { prev ->
            if (Settings.System.canWrite(this)) {
                runCatching { Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, prev) }
            }
        }
        savedDndFilter = null
        savedBrightness = null
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // --- 1. Draggable Live Ping Badge ---
    private fun showOrUpdatePingBadge() {
        if (pingBadgeView != null) return
        val tv = TextView(this).apply {
            text = "PING --ms"
            textSize = 11f
            setTextColor(Color.parseColor("#22D3EE"))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#D913141B"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#66818CF8"))
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(14)
            y = dp(90)
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        tv.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; startX = lp.x; startY = lp.y; true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (ev.rawX - downX).toInt()
                    lp.y = startY + (ev.rawY - downY).toInt()
                    runCatching { wm?.updateViewLayout(tv, lp) }
                    true
                }
                else -> false
            }
        }
        runCatching {
            wm?.addView(tv, lp)
            pingBadgeView = tv
            pingBadgeLp = lp
        }
    }

    private fun updatePingBadgeText(rtt: Int, lossPct: Int) {
        val tv = pingBadgeView ?: return
        tv.text = if (rtt < 0) "PING LOSS" else "${rtt}ms • ${lossPct}%"
        val color = when {
            rtt < 0 || rtt >= 120 -> Color.parseColor("#F87171")
            rtt >= 65 -> Color.parseColor("#FBBF24")
            else -> Color.parseColor("#34D399")
        }
        tv.setTextColor(color)
    }

    private fun removePingBadge() {
        pingBadgeView?.let { runCatching { wm?.removeView(it) } }
        pingBadgeView = null
        pingBadgeLp = null
    }

    // --- 2. Floating Crosshair ---
    private fun showOrUpdateCrosshair(cfg: GamingToolsState) {
        val existing = crosshairView
        if (existing != null) {
            existing.updateConfig(cfg)
            return
        }
        val view = CrosshairCanvasView(this, cfg)
        val sizePx = dp(64)
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
        runCatching {
            wm?.addView(view, lp)
            crosshairView = view
        }
    }

    private fun removeCrosshair() {
        crosshairView?.let { runCatching { wm?.removeView(it) } }
        crosshairView = null
    }

    // --- 3. OLED Black AFK Touch Lock ---
    private fun showAfkLockOverlay() {
        if (afkLockView != null) return
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#F5050608"))
        }
        val unlockPill = TextView(this).apply {
            text = "AFK Touch Lock Active\nDouble-tap here to unlock"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(20), dp(12), dp(20), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC171923"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#55818CF8"))
            }
        }
        var lastTap = 0L
        unlockPill.setOnClickListener {
            val now = System.currentTimeMillis()
            if (now - lastTap < 450L) {
                GamingToolsPrefs.update(this) { it.copy(afkTouchLockActive = false) }
            } else {
                lastTap = now
                unlockPill.text = "Tap once more to unlock"
            }
        }
        container.addView(
            unlockPill,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(64) }
        )
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )
        runCatching {
            wm?.addView(container, lp)
            afkLockView = container
        }
    }

    private fun removeAfkLockOverlay() {
        afkLockView?.let { runCatching { wm?.removeView(it) } }
        afkLockView = null
    }

    // --- 4. In-Game Edge Quick Sidebar ---
    private fun showEdgeSidebarHandle(cfg: GamingToolsState) {
        if (sidebarHandleView != null) return
        val handle = View(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#CC6366F1"))
                cornerRadius = dp(8).toFloat()
                setStroke(dp(1), Color.parseColor("#AA22D3EE"))
            }
        }
        val lp = WindowManager.LayoutParams(
            dp(10),
            dp(68),
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (cfg.edgeSidebarRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            y = -dp(40)
        }
        var downY = 0f
        var startY = 0
        var moved = false
        handle.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> { downY = ev.rawY; startY = lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (ev.rawY - downY).toInt()
                    if (abs(dy) > 12) moved = true
                    lp.y = startY + dy
                    runCatching { wm?.updateViewLayout(handle, lp) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleEdgeSidebarPanel(cfg)
                    true
                }
                else -> false
            }
        }
        runCatching {
            wm?.addView(handle, lp)
            sidebarHandleView = handle
        }
    }

    private fun toggleEdgeSidebarPanel(cfg: GamingToolsState) {
        if (sidebarPanelView != null) {
            removeEdgeSidebarPanel()
            return
        }
        val tele = GamingToolsPrefs.telemetry.value
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EB13141B"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#886366F1"))
            }
        }
        val elapsedMin = if (tele.sessionStartMs > 0L) ((System.currentTimeMillis() - tele.sessionStartMs) / 60_000L) else 0L
        val statsText = buildString {
            append("A2Z Game Sidebar\n")
            if (cfg.sidebarShowTemp) append("${"%.1f".format(tele.batteryTempC)}°C  ")
            if (cfg.sidebarShowPing) append(if (tele.pingMs > 0) "${tele.pingMs}ms  " else "--ms  ")
            append("${elapsedMin}m")
        }
        panel.addView(TextView(this).apply {
            text = statsText
            textSize = 11.5f
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, 0, 0, dp(8))
        })

        fun addActionButton(label: String, accentHex: String, onClick: () -> Unit) {
            panel.addView(TextView(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(accentHex))
                    cornerRadius = dp(10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
                setOnClickListener { onClick() }
            })
        }

        addActionButton("Toggle DND", "#336366F1") {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.isNotificationPolicyAccessGranted == true) {
                val isDnd = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                nm.setInterruptionFilter(
                    if (isDnd) NotificationManager.INTERRUPTION_FILTER_ALL
                    else NotificationManager.INTERRUPTION_FILTER_PRIORITY
                )
                Toast.makeText(this, if (isDnd) "DND OFF" else "DND ON", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Grant DND access in DroidHub", Toast.LENGTH_SHORT).show()
            }
        }
        addActionButton("Trim RAM", "#3322D3EE") {
            scope.launch {
                val res = GamingToolsActions.trimRamQuick(this@GamingOverlayService)
                Toast.makeText(this@GamingOverlayService, res, Toast.LENGTH_SHORT).show()
            }
        }
        addActionButton("AFK Touch Lock", "#33A855F7") {
            removeEdgeSidebarPanel()
            GamingToolsPrefs.update(this) { it.copy(afkTouchLockActive = true) }
        }
        addActionButton("Crosshair Toggle", "#3310B981") {
            GamingToolsPrefs.update(this) { it.copy(crosshairEnabled = !it.crosshairEnabled) }
        }
        addActionButton("Close Panel", "#26FFFFFF") {
            removeEdgeSidebarPanel()
        }

        val lp = WindowManager.LayoutParams(
            dp(168),
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (cfg.edgeSidebarRight) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            x = dp(18)
        }
        runCatching {
            wm?.addView(panel, lp)
            sidebarPanelView = panel
        }
    }

    private fun removeEdgeSidebarHandle() {
        sidebarHandleView?.let { runCatching { wm?.removeView(it) } }
        sidebarHandleView = null
    }

    private fun removeEdgeSidebarPanel() {
        sidebarPanelView?.let { runCatching { wm?.removeView(it) } }
        sidebarPanelView = null
    }

    private fun removeAllOverlays() {
        removePingBadge()
        removeCrosshair()
        removeAfkLockOverlay()
        removeEdgeSidebarHandle()
        removeEdgeSidebarPanel()
    }

    private fun queryTopPackage(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val end = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(end - 10_000L, end) }.getOrNull() ?: return null
        val ev = UsageEvents.Event()
        var top: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                ev.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            ) {
                top = ev.packageName
            }
        }
        return top
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Gaming Tools & Overlays", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val pi = PendingIntent.getActivity(
            this, 8501, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_droidhub)
            .setContentTitle("A2Z Gaming Engine active")
            .setContentText("Running enabled gaming overlays & session monitors")
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        removeAllOverlays()
        scope.cancel()
        super.onDestroy()
    }

    private class CrosshairCanvasView(
        context: Context,
        private var cfg: GamingToolsState
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        fun updateConfig(next: GamingToolsState) {
            cfg = next
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val baseColor = runCatching { Color.parseColor(cfg.crosshairColorHex) }.getOrDefault(Color.CYAN)
            val alphaInt = (cfg.crosshairOpacity.coerceIn(0.2f, 1f) * 255).toInt()
            paint.color = baseColor
            paint.alpha = alphaInt
            paint.strokeWidth = 2.5f * resources.displayMetrics.density
            fillPaint.color = baseColor
            fillPaint.alpha = alphaInt

            val cx = width / 2f
            val cy = height / 2f
            val half = (cfg.crosshairSizeDp.coerceIn(12, 48) * resources.displayMetrics.density) / 2f

            when (cfg.crosshairStyle) {
                CrosshairStyle.DOT -> {
                    canvas.drawCircle(cx, cy, (half * 0.25f).coerceAtLeast(4f), fillPaint)
                }
                CrosshairStyle.PLUS -> {
                    canvas.drawLine(cx - half, cy, cx + half, cy, paint)
                    canvas.drawLine(cx, cy - half, cx, cy + half, paint)
                }
                CrosshairStyle.CIRCLE -> {
                    canvas.drawCircle(cx, cy, half * 0.72f, paint)
                    canvas.drawCircle(cx, cy, 3f * resources.displayMetrics.density, fillPaint)
                }
                CrosshairStyle.TACTICAL -> {
                    val gap = half * 0.34f
                    canvas.drawLine(cx - half, cy, cx - gap, cy, paint)
                    canvas.drawLine(cx + gap, cy, cx + half, cy, paint)
                    canvas.drawLine(cx, cy - half, cx, cy - gap, paint)
                    canvas.drawLine(cx, cy + gap, cx, cy + half, paint)
                    canvas.drawCircle(cx, cy, 2.2f * resources.displayMetrics.density, fillPaint)
                }
            }
        }
    }

    companion object {
        private const val CHANNEL_ID = "a2z_gaming_overlay_fgs"
        private const val NOTIF_ID = 8501
        private const val ACTION_STOP = "com.example.gaming.STOP"

        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, GamingOverlayService::class.java))
            }
        }

        fun stopIfIdle(context: Context) {
            runCatching { context.stopService(Intent(context, GamingOverlayService::class.java)) }
        }
    }
}
