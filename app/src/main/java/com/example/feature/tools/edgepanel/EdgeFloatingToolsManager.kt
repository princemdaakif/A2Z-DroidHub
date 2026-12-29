package com.example.feature.tools.edgepanel

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.example.data.local.EdgePanelDao
import com.example.data.local.Note
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.hypot

@Singleton
class EdgeFloatingToolsManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: EdgePanelPreferences,
    private val edgePanelDao: EdgePanelDao
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )

    private var wm: WindowManager? = null
    private val openWindows = linkedMapOf<String, FloatingWindowEntry>()
    private var dropTargetView: View? = null

    private data class FloatingWindowEntry(
        val toolKey: String,
        val view: View,
        val params: WindowManager.LayoutParams,
        var bounds: FloatingToolWindowBounds,
        var onDispose: (() -> Unit)? = null
    )

    fun openToolWindow(toolKey: String) {
        mainHandler.post {
            wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            openWindows[toolKey]?.let { existing ->
                if (existing.bounds.minimized) {
                    val restored = existing.bounds.copy(minimized = false)
                    existing.bounds = restored
                    rebuildWindow(toolKey, restored)
                }
                return@post
            }
            scope.launch {
                val snap = preferences.getSnapshot()
                val bounds = snap.floatingBounds[toolKey] ?: defaultBoundsFor(toolKey)
                withContext(Dispatchers.Main) {
                    showWindowInternal(toolKey, bounds.copy(minimized = false))
                }
            }
        }
    }

    fun closeAll() {
        mainHandler.post {
            openWindows.keys.toList().forEach { removeWindowInternal(it) }
            hideDropTarget()
        }
    }

    private fun defaultBoundsFor(toolKey: String): FloatingToolWindowBounds = when (toolKey) {
        "calculator" -> FloatingToolWindowBounds(xPx = 60, yPx = 180, widthDp = 264, heightDp = 340)
        "notes" -> FloatingToolWindowBounds(xPx = 80, yPx = 220, widthDp = 290, heightDp = 360)
        "timer" -> FloatingToolWindowBounds(xPx = 90, yPx = 250, widthDp = 256, heightDp = 250)
        "stopwatch" -> FloatingToolWindowBounds(xPx = 100, yPx = 280, widthDp = 256, heightDp = 270)
        else -> FloatingToolWindowBounds(xPx = 80, yPx = 240, widthDp = 276, heightDp = 280)
    }

    private fun rebuildWindow(toolKey: String, bounds: FloatingToolWindowBounds) {
        removeWindowInternal(toolKey)
        showWindowInternal(toolKey, bounds)
    }

    private fun removeWindowInternal(toolKey: String) {
        openWindows.remove(toolKey)?.let { entry ->
            entry.onDispose?.invoke()
            runCatching { wm?.removeView(entry.view) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showWindowInternal(toolKey: String, initialBounds: FloatingToolWindowBounds) {
        val windowManager = wm ?: return
        val density = context.resources.displayMetrics.density
        var bounds = initialBounds

        val layoutParams = WindowManager.LayoutParams(
            if (bounds.minimized) (54 * density).toInt() else (bounds.widthDp * density).toInt(),
            if (bounds.minimized) (54 * density).toInt() else (bounds.heightDp * density).toInt(),
            com.example.core.compat.AndroidCompatHelpers.overlayWindowType(),
            if (bounds.minimized || toolKey != "notes") {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            } else {
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
            },
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = bounds.xPx
            y = bounds.yPx
            alpha = bounds.alpha
        }

        if (bounds.minimized) {
            val bubble = TextView(context).apply {
                text = when (toolKey) {
                    "calculator" -> "Calc"
                    "notes" -> "Note"
                    "timer" -> "Tmr"
                    "stopwatch" -> "Lap"
                    else -> "Unit"
                }
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#FF0F766E"))
                    setStroke((2 * density).toInt(), Color.parseColor("#88FFFFFF"))
                }
            }
            attachDragListeners(bubble, bubble, toolKey, layoutParams, { bounds }, { bounds = it }) {
                val restored = bounds.copy(minimized = false)
                scope.launch { preferences.setFloatingBounds(toolKey, restored) }
                rebuildWindow(toolKey, restored)
            }
            runCatching {
                windowManager.addView(bubble, layoutParams)
                openWindows[toolKey] = FloatingWindowEntry(toolKey, bubble, layoutParams, bounds)
            }
            return
        }

        val container = FrameLayout(context)
        val rootCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F0141820"))
                cornerRadius = 18f * density
                setStroke((1 * density).toInt(), Color.parseColor("#33FFFFFF"))
            }
        }
        container.addView(rootCard, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val alphaBarContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding((10 * density).toInt(), 0, (10 * density).toInt(), (4 * density).toInt())
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(context).apply { text = "Opacity"; textSize = 11f; setTextColor(Color.LTGRAY) })
            addView(SeekBar(context).apply {
                max = 65
                progress = ((bounds.alpha - 0.35f) * 100f).toInt().coerceIn(0, 65)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        val a = (0.35f + progress / 100f).coerceIn(0.35f, 1.0f)
                        bounds = bounds.copy(alpha = a)
                        layoutParams.alpha = a
                        runCatching { wm?.updateViewLayout(container, layoutParams) }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {
                        scope.launch { preferences.setFloatingBounds(toolKey, bounds) }
                    }
                })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * density).toInt(), (6 * density).toInt(), (6 * density).toInt(), (6 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF1D2430"))
                cornerRadii = floatArrayOf(18f * density, 18f * density, 18f * density, 18f * density, 0f, 0f, 0f, 0f)
            }
            addView(TextView(context).apply {
                text = when (toolKey) {
                    "calculator" -> "Floating Calculator"
                    "notes" -> "Floating Notes"
                    "timer" -> "Floating Timer"
                    "stopwatch" -> "Floating Stopwatch"
                    else -> "Unit Converter"
                }
                setTextColor(Color.WHITE)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            fun hBtn(txt: String, onClick: () -> Unit) = TextView(context).apply {
                text = txt
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                setOnClickListener { onClick() }
            }
            addView(hBtn("◐") {
                alphaBarContainer.visibility = if (alphaBarContainer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            })
            addView(hBtn("—") {
                val m = bounds.copy(minimized = true)
                scope.launch { preferences.setFloatingBounds(toolKey, m) }
                rebuildWindow(toolKey, m)
            })
            addView(hBtn("✕") { removeWindowInternal(toolKey) })
        }

        rootCard.addView(titleBar)
        rootCard.addView(alphaBarContainer)

        val bodyHost = FrameLayout(context).apply {
            setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (14 * density).toInt())
        }
        val disposer = when (toolKey) {
            "calculator" -> buildCalculatorBody(bodyHost, density)
            "notes" -> buildNotesBody(bodyHost, density)
            "timer" -> buildTimerBody(bodyHost, density)
            "stopwatch" -> buildStopwatchBody(bodyHost, density)
            else -> buildConverterBody(bodyHost, density)
        }
        rootCard.addView(bodyHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val resizeGrip = TextView(context).apply {
            text = "◢"
            textSize = 12f
            setTextColor(Color.parseColor("#AA94A3B8"))
            setPadding((6 * density).toInt(), (6 * density).toInt(), (6 * density).toInt(), (6 * density).toInt())
        }
        container.addView(
            resizeGrip,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
        )

        var startRawX = 0f
        var startRawY = 0f
        var startW = 0
        var startH = 0
        resizeGrip.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startRawX = ev.rawX; startRawY = ev.rawY; startW = bounds.widthDp; startH = bounds.heightDp; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nw = (startW + ((ev.rawX - startRawX) / density).toInt()).coerceIn(210, 380)
                    val nh = (startH + ((ev.rawY - startRawY) / density).toInt()).coerceIn(200, 520)
                    bounds = bounds.copy(widthDp = nw, heightDp = nh)
                    layoutParams.width = (nw * density).toInt()
                    layoutParams.height = (nh * density).toInt()
                    runCatching { wm?.updateViewLayout(container, layoutParams) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scope.launch { preferences.setFloatingBounds(toolKey, bounds) }
                    true
                }
                else -> false
            }
        }

        attachDragListeners(titleBar, container, toolKey, layoutParams, { bounds }, { bounds = it }, null)

        runCatching {
            windowManager.addView(container, layoutParams)
            openWindows[toolKey] = FloatingWindowEntry(toolKey, container, layoutParams, bounds, disposer)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragListeners(
        dragHandle: View,
        rootView: View,
        toolKey: String,
        params: WindowManager.LayoutParams,
        getBounds: () -> FloatingToolWindowBounds,
        updateBounds: (FloatingToolWindowBounds) -> Unit,
        onTapWithoutDrag: (() -> Unit)?
    ) {
        var downRawX = 0f
        var downRawY = 0f
        var initX = 0
        var initY = 0
        var moved = false
        dragHandle.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX; downRawY = ev.rawY; initX = params.x; initY = params.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (!moved && (abs(dx) > 10 || abs(dy) > 10)) {
                        moved = true
                        showDropTarget(false)
                    }
                    if (moved) {
                        params.x = (initX + dx).coerceAtLeast(0)
                        params.y = (initY + dy).coerceAtLeast(0)
                        runCatching { wm?.updateViewLayout(rootView, params) }
                        showDropTarget(isNearDropZone(ev.rawX, ev.rawY))
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    hideDropTarget()
                    if (moved && isNearDropZone(ev.rawX, ev.rawY)) {
                        removeWindowInternal(toolKey)
                    } else if (!moved) {
                        onTapWithoutDrag?.invoke()
                    } else {
                        val updated = getBounds().copy(xPx = params.x, yPx = params.y)
                        updateBounds(updated)
                        scope.launch { preferences.setFloatingBounds(toolKey, updated) }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun isNearDropZone(rawX: Float, rawY: Float): Boolean {
        val dm = context.resources.displayMetrics
        val cx = dm.widthPixels / 2f
        val cy = dm.heightPixels - (84f * dm.density)
        return hypot((rawX - cx).toDouble(), (rawY - cy).toDouble()) < (68f * dm.density)
    }

    private fun showDropTarget(active: Boolean) {
        val windowManager = wm ?: return
        val density = context.resources.displayMetrics.density
        val color = if (active) Color.parseColor("#FFDC2626") else Color.parseColor("#CC1E293B")
        val existing = dropTargetView as? TextView
        if (existing != null) {
            existing.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(color); setStroke((2 * density).toInt(), Color.WHITE)
            }
            return
        }
        val pill = TextView(context).apply {
            text = "✕"; textSize = 18f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(color); setStroke((2 * density).toInt(), Color.WHITE)
            }
        }
        val sz = (56 * density).toInt()
        val lp = WindowManager.LayoutParams(
            sz, sz,
            com.example.core.compat.AndroidCompatHelpers.overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = (56 * density).toInt() }
        runCatching { windowManager.addView(pill, lp); dropTargetView = pill }
    }

    private fun hideDropTarget() {
        dropTargetView?.let { runCatching { wm?.removeView(it) } }
        dropTargetView = null
    }

    private fun buildCalculatorBody(host: FrameLayout, density: Float): () -> Unit {
        var expr = ""
        val display = TextView(context).apply {
            text = "0"; setTextColor(Color.WHITE); textSize = 24f; maxLines = 2
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0B0F17")); cornerRadius = 10f * density }
        }
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(display, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (62 * density).toInt()))
        val keys = listOf("7", "8", "9", "÷", "4", "5", "6", "×", "1", "2", "3", "-", "C", "0", ".", "+", "(", ")", "⌫", "=")
        val grid = GridLayout(context).apply { columnCount = 4; rowCount = 5; setPadding(0, (6 * density).toInt(), 0, 0) }
        keys.forEach { key ->
            val btn = Button(context).apply {
                text = key; textSize = 14f; setTextColor(Color.WHITE); setPadding(0, 0, 0, 0)
                background = GradientDrawable().apply {
                    setColor(
                        when (key) {
                            "=" -> Color.parseColor("#FF0F766E")
                            "C" -> Color.parseColor("#FFB91C1C")
                            else -> if (key in setOf("÷", "×", "-", "+", "⌫")) Color.parseColor("#FF273043") else Color.parseColor("#FF1A212E")
                        }
                    )
                    cornerRadius = 8f * density
                }
                setOnClickListener {
                    when (key) {
                        "C" -> { expr = ""; display.text = "0" }
                        "⌫" -> { if (expr.isNotEmpty()) expr = expr.dropLast(1); display.text = expr.ifBlank { "0" } }
                        "=" -> {
                            val res = EdgePanelDomain.evaluateCalculatorExpression(expr)
                            display.text = res
                            expr = if (res == "Error") "" else res
                        }
                        else -> { expr += key; display.text = expr }
                    }
                }
            }
            grid.addView(btn, GridLayout.LayoutParams().apply {
                width = 0; height = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                rowSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins((2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt(), (2 * density).toInt())
            })
        }
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        host.addView(root)
        return {}
    }

    private fun buildNotesBody(host: FrameLayout, density: Float): () -> Unit {
        val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        var editingId = 0L
        val titleEt = EditText(context).apply {
            hint = "Note title"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); textSize = 13f; setSingleLine(true)
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0B0F17")); cornerRadius = 8f * density }
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        }
        val bodyEt = EditText(context).apply {
            hint = "Write quick offline note..."; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); textSize = 13f; minLines = 3
            gravity = Gravity.TOP or Gravity.START
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0B0F17")); cornerRadius = 8f * density }
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        }
        val listLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun reload() {
            scope.launch {
                val notes = edgePanelDao.getNotes()
                withContext(Dispatchers.Main) {
                    listLayout.removeAllViews()
                    notes.take(8).forEach { n ->
                        listLayout.addView(LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                            setPadding((6 * density).toInt(), (5 * density).toInt(), (4 * density).toInt(), (5 * density).toInt())
                            addView(TextView(context).apply {
                                text = "${n.title.ifBlank { "Untitled" }} · ${n.body.take(36)}"
                                textSize = 12f; setTextColor(Color.LTGRAY); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                                setOnClickListener { editingId = n.id; titleEt.setText(n.title); bodyEt.setText(n.body) }
                            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                            addView(TextView(context).apply {
                                text = "🗑"; textSize = 12f; setPadding((6 * density).toInt(), 0, (4 * density).toInt(), 0)
                                setOnClickListener { scope.launch { edgePanelDao.deleteNote(n.id); reload() } }
                            })
                        })
                    }
                }
            }
        }
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
            addView(Button(context).apply {
                text = "Save note"; textSize = 12f; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#FF0F766E")); cornerRadius = 8f * density }
                setOnClickListener {
                    val t = titleEt.text.toString().trim(); val b = bodyEt.text.toString().trim()
                    if (t.isNotEmpty() || b.isNotEmpty()) {
                        scope.launch {
                            edgePanelDao.upsertNote(Note(id = editingId, title = t.ifBlank { b.lineSequence().firstOrNull().orEmpty().take(24) }, body = b, updatedAtMs = System.currentTimeMillis()))
                            withContext(Dispatchers.Main) { editingId = 0L; titleEt.setText(""); bodyEt.setText("") }
                            reload()
                        }
                    }
                }
            }, LinearLayout.LayoutParams(0, (36 * density).toInt(), 1f))
            addView(View(context), LinearLayout.LayoutParams((6 * density).toInt(), 1))
            addView(Button(context).apply {
                text = "New"; textSize = 12f; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#FF273043")); cornerRadius = 8f * density }
                setOnClickListener { editingId = 0L; titleEt.setText(""); bodyEt.setText("") }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (36 * density).toInt()))
        }
        root.addView(titleEt)
        root.addView(View(context), LinearLayout.LayoutParams(1, (4 * density).toInt()))
        root.addView(bodyEt)
        root.addView(btnRow)
        root.addView(ScrollView(context).apply { addView(listLayout) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        host.addView(root)
        reload()
        return {}
    }

    private fun buildTimerBody(host: FrameLayout, density: Float): () -> Unit {
        var sec = 180; var running = false
        val clockTv = TextView(context).apply {
            text = "03:00"; setTextColor(Color.WHITE); textSize = 32f; typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER
            setPadding(0, (6 * density).toInt(), 0, (6 * density).toInt())
        }
        val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                if (sec > 0) {
                    sec--; clockTv.text = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
                    mainHandler.postDelayed(this, 1000L)
                } else {
                    running = false; clockTv.text = "Done!"; vibrateNotice()
                }
            }
        }
        val presets = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            listOf("1m" to 60, "3m" to 180, "5m" to 300, "+1m" to -60).forEach { (l, s) ->
                addView(Button(context).apply {
                    text = l; textSize = 11f; setTextColor(Color.WHITE)
                    background = GradientDrawable().apply { setColor(Color.parseColor("#FF273043")); cornerRadius = 8f * density }
                    setOnClickListener {
                        if (s < 0) sec += 60 else { running = false; sec = s }
                        clockTv.text = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
                    }
                }, LinearLayout.LayoutParams(0, (34 * density).toInt(), 1f).apply { setMargins(2, 0, 2, 0) })
            }
        }
        val actionBtn = Button(context).apply {
            text = "Start"; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0F766E")); cornerRadius = 10f * density }
            setOnClickListener {
                if (running) { running = false; mainHandler.removeCallbacks(ticker); text = "Resume" }
                else { if (sec <= 0) sec = 60; running = true; text = "Pause"; mainHandler.postDelayed(ticker, 1000L) }
            }
        }
        host.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(clockTv); addView(presets)
            addView(View(context), LinearLayout.LayoutParams(1, (8 * density).toInt()))
            addView(actionBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (40 * density).toInt()))
        })
        return { running = false; mainHandler.removeCallbacks(ticker) }
    }

    private fun buildStopwatchBody(host: FrameLayout, density: Float): () -> Unit {
        var elapsed = 0L; var lastTick = 0L; var running = false
        val laps = mutableListOf<String>()
        val timeTv = TextView(context).apply {
            text = "00:00.0"; setTextColor(Color.WHITE); textSize = 28f; typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER
            setPadding(0, (4 * density).toInt(), 0, (6 * density).toInt())
        }
        val lapsTv = TextView(context).apply { setTextColor(Color.LTGRAY); textSize = 11f; typeface = Typeface.MONOSPACE }
        fun fmt(ms: Long) = String.format(Locale.US, "%02d:%02d.%d", (ms / 1000) / 60, (ms / 1000) % 60, (ms % 1000) / 100)
        val ticker = object : Runnable {
            override fun run() {
                if (!running) return
                val now = SystemClock.elapsedRealtime()
                elapsed += (now - lastTick); lastTick = now; timeTv.text = fmt(elapsed)
                mainHandler.postDelayed(this, 100L)
            }
        }
        lateinit var startBtn: Button
        startBtn = Button(context).apply {
            text = "Start"; textSize = 12f; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0F766E")); cornerRadius = 8f * density }
            setOnClickListener {
                if (running) { running = false; mainHandler.removeCallbacks(ticker); text = "Resume" }
                else { lastTick = SystemClock.elapsedRealtime(); running = true; text = "Pause"; mainHandler.post(ticker) }
            }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(startBtn, LinearLayout.LayoutParams(0, (36 * density).toInt(), 1f).apply { setMargins(2, 0, 2, 0) })
            addView(Button(context).apply {
                text = "Lap"; textSize = 12f; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#FF273043")); cornerRadius = 8f * density }
                setOnClickListener { laps.add(0, "Lap ${laps.size + 1}: ${fmt(elapsed)}"); lapsTv.text = laps.take(5).joinToString("\n") }
            }, LinearLayout.LayoutParams(0, (36 * density).toInt(), 1f).apply { setMargins(2, 0, 2, 0) })
            addView(Button(context).apply {
                text = "Reset"; textSize = 12f; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#FF334155")); cornerRadius = 8f * density }
                setOnClickListener {
                    running = false; mainHandler.removeCallbacks(ticker); elapsed = 0L; laps.clear()
                    timeTv.text = "00:00.0"; lapsTv.text = ""; startBtn.text = "Start"
                }
            }, LinearLayout.LayoutParams(0, (36 * density).toInt(), 1f).apply { setMargins(2, 0, 2, 0) })
        }
        host.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(timeTv); addView(row)
            addView(View(context), LinearLayout.LayoutParams(1, (6 * density).toInt()))
            addView(ScrollView(context).apply { addView(lapsTv) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        })
        return { running = false; mainHandler.removeCallbacks(ticker) }
    }

    private fun buildConverterBody(host: FrameLayout, density: Float): () -> Unit {
        val cats = listOf("Length" to ("m" to "ft"), "Weight" to ("kg" to "lb"), "Temp" to ("°C" to "°F"), "Data" to ("GB" to "MB"))
        var idx = 0
        val inputEt = EditText(context).apply {
            setText("1"); textSize = 14f; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#FF0B0F17")); cornerRadius = 8f * density }
            setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
        }
        val outTv = TextView(context).apply { setTextColor(Color.WHITE); textSize = 15f; typeface = Typeface.DEFAULT_BOLD; setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt()) }
        fun calc() {
            val (c, p) = cats[idx]; val v = inputEt.text.toString().toDoubleOrNull() ?: 0.0
            outTv.text = "$c: $v ${p.first} = ${String.format(Locale.US, "%.3f", EdgePanelDomain.convertUnit(c, v, p.first, p.second))} ${p.second}"
        }
        val catRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            cats.forEachIndexed { i, (name, _) ->
                addView(Button(context).apply {
                    text = name; textSize = 11f; setTextColor(Color.WHITE)
                    background = GradientDrawable().apply { setColor(Color.parseColor("#FF273043")); cornerRadius = 8f * density }
                    setOnClickListener { idx = i; calc() }
                }, LinearLayout.LayoutParams(0, (34 * density).toInt(), 1f).apply { setMargins(2, 0, 2, 0) })
            }
        }
        host.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(catRow); addView(View(context), LinearLayout.LayoutParams(1, (6 * density).toInt()))
            addView(inputEt); addView(outTv)
            addView(Button(context).apply {
                text = "Convert"; setTextColor(Color.WHITE)
                background = GradientDrawable().apply { setColor(Color.parseColor("#FF0F766E")); cornerRadius = 8f * density }
                setOnClickListener { calc() }
            })
        })
        calc()
        return {}
    }

    private fun vibrateNotice() {
        runCatching {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            vib?.vibrate(VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
