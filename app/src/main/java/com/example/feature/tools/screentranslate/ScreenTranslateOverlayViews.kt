package com.example.feature.tools.screentranslate

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive Google Lens / Smart-Select style crop overlay (`TYPE_ACCESSIBILITY_OVERLAY`) displayed
 * directly over the active foreground app.
 *
 * - Draws a `#88000000` translucent dark scrim with a `PorterDuff.Mode.CLEAR` rounded spotlight cutout.
 * - Supports dragging anywhere to draw a fresh box, dragging any of the 4 corner handles to resize,
 *   or dragging inside the selection box to move it.
 * - Top dark-glassmorphic pill shows `"Drag to select area to translate"` + quick `Source -> Target` chips.
 * - Bottom bar provides **`Translate Area`**, **`Full Screen`**, and **`Cancel (×)`** + hardware Back support.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class AreaSelectorOverlayView(
    context: Context,
    private val safeBounds: Rect,
    statusBarInsetPx: Int,
    navBarInsetPx: Int,
    initialScript: OcrSourceScript,
    initialTargetLang: ScreenTranslateLanguage,
    private val onCycleSourceScript: () -> OcrSourceScript,
    private val onCycleTargetLang: () -> ScreenTranslateLanguage,
    private val onTranslateArea: (Rect) -> Unit,
    private val onFullScreenFallback: () -> Unit,
    private val onCancel: () -> Unit
) : FrameLayout(context) {

    private val dp = resources.displayMetrics.density
    private val canvasView: SpotlightCutoutCanvasView
    private val scriptChipTv: TextView
    private val targetChipTv: TextView
    private val bottomBarContainer: LinearLayout
    private val translateAreaBtn: TextView
    private var backCallback: Any? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

        val topSafeMargin = max(statusBarInsetPx, (28 * dp).roundToInt()) + (10 * dp).roundToInt()
        val bottomSafeMargin = max(navBarInsetPx, (24 * dp).roundToInt()) + (14 * dp).roundToInt()

        // Interactive bounds inside safe area so handles don't collide with system bars or bottom bar
        val interactiveBounds = Rect(
            safeBounds.left.coerceAtLeast((8 * dp).roundToInt()),
            max(safeBounds.top, topSafeMargin + (76 * dp).roundToInt()),
            safeBounds.right.coerceAtMost(resources.displayMetrics.widthPixels - (8 * dp).roundToInt()),
            min(safeBounds.bottom, resources.displayMetrics.heightPixels - bottomSafeMargin - (70 * dp).roundToInt())
        ).let { r ->
            if (r.width() < (100 * dp).roundToInt() || r.height() < (100 * dp).roundToInt()) {
                Rect(safeBounds)
            } else r
        }

        // Starter selection box centered nicely in the middle of the screen; user can drag anywhere to redraw
        val defaultW = (interactiveBounds.width() * 0.78f).roundToInt().coerceAtLeast((140 * dp).roundToInt())
        val defaultH = (interactiveBounds.height() * 0.34f).roundToInt().coerceAtLeast((110 * dp).roundToInt())
        val defaultLeft = interactiveBounds.centerX() - defaultW / 2
        val defaultTop = interactiveBounds.centerY() - defaultH / 2
        val initialBox = RectF(
            defaultLeft.toFloat(),
            defaultTop.toFloat(),
            (defaultLeft + defaultW).toFloat(),
            (defaultTop + defaultH).toFloat()
        )

        canvasView = SpotlightCutoutCanvasView(
            context = context,
            dragBounds = interactiveBounds,
            initialSelection = initialBox,
            onSelectionChanged = { hasValidRect ->
                translateAreaBtn.isEnabled = hasValidRect
                translateAreaBtn.alpha = if (hasValidRect) 1f else 0.45f
            }
        )
        addView(canvasView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Top Floating Instruction + Source -> Target Language Pill
        val topPillCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((14 * dp).toInt(), (9 * dp).toInt(), (14 * dp).toInt(), (9 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20 * dp
                setColor(Color.parseColor("#EB12151E"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        val instructionTv = TextView(context).apply {
            text = "Drag to select area to translate"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        topPillCard.addView(instructionTv)

        val langRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, (6 * dp).toInt(), 0, 0)
        }

        scriptChipTv = TextView(context).apply {
            text = initialScript.pillLabel
            setTextColor(Color.parseColor("#A5B4FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#2A818CF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#66818CF8"))
            }
            setOnClickListener {
                val next = onCycleSourceScript()
                text = next.pillLabel
            }
        }
        langRow.addView(scriptChipTv)

        val arrowTv = TextView(context).apply {
            text = " → "
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
        }
        langRow.addView(arrowTv)

        targetChipTv = TextView(context).apply {
            text = "${initialTargetLang.name} (${initialTargetLang.code.uppercase()})"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#2638BDF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#6638BDF8"))
            }
            setOnClickListener {
                val nextLang = onCycleTargetLang()
                text = "${nextLang.name} (${nextLang.code.uppercase()})"
                // Refresh script chip label in case English -> EN normalization reset it to Auto
                val refreshedSettings = ScreenTranslateEngine.loadSettings(context)
                scriptChipTv.text = refreshedSettings.ocrSourceScript.pillLabel
            }
        }
        langRow.addView(targetChipTv)
        topPillCard.addView(langRow)

        val topParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = topSafeMargin
            leftMargin = (14 * dp).roundToInt()
            rightMargin = (14 * dp).roundToInt()
        }
        addView(topPillCard, topParams)

        // Bottom Floating Action Bar: [Translate Area] [Full Screen] [Cancel ×]
        bottomBarContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * dp
                setColor(Color.parseColor("#F212151E"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#2D3548"))
            }
            elevation = 16 * dp
        }

        translateAreaBtn = TextView(context).apply {
            text = "Translate Area"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#818CF8"))
            ).apply {
                cornerRadius = 18 * dp
            }
            setOnClickListener {
                val rect = canvasView.getSelectionRectInScreen()
                if (rect.width() >= (24 * dp).toInt() && rect.height() >= (18 * dp).toInt()) {
                    onTranslateArea(rect)
                }
            }
        }
        bottomBarContainer.addView(translateAreaBtn)

        val fullScreenBtn = TextView(context).apply {
            text = "Full Screen"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 18 * dp
                setColor(Color.parseColor("#1E2434"))
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
            setOnClickListener {
                onFullScreenFallback()
            }
        }
        bottomBarContainer.addView(fullScreenBtn)

        val cancelBtn = TextView(context).apply {
            text = "Cancel ×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 18 * dp
                setColor(Color.parseColor("#2AF87171"))
                setStroke((1 * dp).toInt(), Color.parseColor("#66F87171"))
            }
            setOnClickListener {
                onCancel()
            }
        }
        bottomBarContainer.addView(cancelBtn)

        val bottomParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = bottomSafeMargin
            leftMargin = (12 * dp).roundToInt()
            rightMargin = (12 * dp).roundToInt()
        }
        addView(bottomBarContainer, bottomParams)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestFocus()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val cb = OnBackInvokedCallback { onCancel() }
                findOnBackInvokedDispatcher()?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                    cb
                )
                backCallback = cb
            }
        }
    }

    override fun onDetachedFromWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cb = backCallback as? OnBackInvokedCallback
            if (cb != null) {
                runCatching { findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(cb) }
            }
            backCallback = null
        }
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event?.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) {
                onCancel()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

/**
 * Interactive spotlight cutout canvas supporting:
 * - Drag anywhere outside the box to draw a brand-new crop rectangle
 * - Drag any of the 4 corner handles to resize smoothly
 * - Drag inside the box to move it
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class SpotlightCutoutCanvasView(
    context: Context,
    private val dragBounds: Rect,
    initialSelection: RectF,
    private val onSelectionChanged: (Boolean) -> Unit
) : View(context) {

    private enum class DragMode {
        NONE,
        DRAW_NEW,
        MOVE_BOX,
        RESIZE_TOP_LEFT,
        RESIZE_TOP_RIGHT,
        RESIZE_BOTTOM_LEFT,
        RESIZE_BOTTOM_RIGHT
    }

    private val dp = resources.displayMetrics.density
    private val minWidthPx = 56f * dp
    private val minHeightPx = 40f * dp
    private val handleHitRadiusPx = 28f * dp
    private val cornerRadiusPx = 12f * dp
    private val handleArmPx = 18f * dp

    private val selection = RectF(initialSelection)
    private var dragMode = DragMode.NONE
    private var anchorX = 0f
    private var anchorY = 0f
    private val startRect = RectF()
    private val screenLoc = IntArray(2)

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#88000000")
        style = Paint.Style.FILL
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * dp
        color = Color.parseColor("#38BDF8")
    }
    private val innerGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * dp
        color = Color.parseColor("#44A5B4FC")
        pathEffect = DashPathEffect(floatArrayOf(6f * dp, 6f * dp), 0f)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f * dp
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#38BDF8")
    }
    private val handleKnobFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#818CF8")
    }
    private val handleKnobStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
        color = Color.WHITE
    }

    fun getSelectionRectInScreen(): Rect {
        getLocationOnScreen(screenLoc)
        val ox = screenLoc[0]
        val oy = screenLoc[1]
        return Rect(
            (selection.left + ox).roundToInt(),
            (selection.top + oy).roundToInt(),
            (selection.right + ox).roundToInt(),
            (selection.bottom + oy).roundToInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

        if (selection.width() > 4f && selection.height() > 4f) {
            canvas.drawRoundRect(selection, cornerRadiusPx, cornerRadiusPx, clearPaint)
        }
        canvas.restoreToCount(saveCount)

        if (selection.width() <= 4f || selection.height() <= 4f) return

        // Crisp rounded cyan border + subtle rule-of-thirds guides
        canvas.drawRoundRect(selection, cornerRadiusPx, cornerRadiusPx, borderPaint)

        if (selection.width() >= 90f * dp && selection.height() >= 70f * dp) {
            val thirdW = selection.width() / 3f
            val thirdH = selection.height() / 3f
            canvas.drawLine(selection.left + thirdW, selection.top + 8f * dp, selection.left + thirdW, selection.bottom - 8f * dp, innerGridPaint)
            canvas.drawLine(selection.left + thirdW * 2f, selection.top + 8f * dp, selection.left + thirdW * 2f, selection.bottom - 8f * dp, innerGridPaint)
            canvas.drawLine(selection.left + 8f * dp, selection.top + thirdH, selection.right - 8f * dp, selection.top + thirdH, innerGridPaint)
            canvas.drawLine(selection.left + 8f * dp, selection.top + thirdH * 2f, selection.right - 8f * dp, selection.top + thirdH * 2f, innerGridPaint)
        }

        // 4 draggable L-bracket corner handles + corner accent knobs
        val l = selection.left
        val t = selection.top
        val r = selection.right
        val b = selection.bottom
        val arm = min(handleArmPx, min(selection.width() * 0.35f, selection.height() * 0.35f))

        // Top-Left
        canvas.drawLine(l, t + arm, l, t, handlePaint)
        canvas.drawLine(l, t, l + arm, t, handlePaint)
        // Top-Right
        canvas.drawLine(r - arm, t, r, t, handlePaint)
        canvas.drawLine(r, t, r, t + arm, handlePaint)
        // Bottom-Left
        canvas.drawLine(l, b - arm, l, b, handlePaint)
        canvas.drawLine(l, b, l + arm, b, handlePaint)
        // Bottom-Right
        canvas.drawLine(r - arm, b, r, b, handlePaint)
        canvas.drawLine(r, b - arm, r, b, handlePaint)

        val knobR = 5.5f * dp
        listOf(l to t, r to t, l to b, r to b).forEach { (cx, cy) ->
            canvas.drawCircle(cx, cy, knobR, handleKnobFillPaint)
            canvas.drawCircle(cx, cy, knobR, handleKnobStrokePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.coerceIn(dragBounds.left.toFloat(), dragBounds.right.toFloat())
        val y = event.y.coerceIn(dragBounds.top.toFloat(), dragBounds.bottom.toFloat())

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anchorX = x
                anchorY = y
                startRect.set(selection)
                dragMode = resolveTouchMode(x, y)
                if (dragMode == DragMode.DRAW_NEW) {
                    selection.set(x, y, x + 1f, y + 1f)
                    onSelectionChanged(false)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - anchorX
                val dy = y - anchorY
                when (dragMode) {
                    DragMode.DRAW_NEW -> {
                        val newLeft = min(anchorX, x).coerceIn(dragBounds.left.toFloat(), dragBounds.right - 2f)
                        val newTop = min(anchorY, y).coerceIn(dragBounds.top.toFloat(), dragBounds.bottom - 2f)
                        val newRight = max(anchorX, x).coerceIn(newLeft + 2f, dragBounds.right.toFloat())
                        val newBottom = max(anchorY, y).coerceIn(newTop + 2f, dragBounds.bottom.toFloat())
                        selection.set(newLeft, newTop, newRight, newBottom)
                    }
                    DragMode.MOVE_BOX -> {
                        val w = startRect.width()
                        val h = startRect.height()
                        val newLeft = (startRect.left + dx).coerceIn(
                            dragBounds.left.toFloat(),
                            (dragBounds.right - w).coerceAtLeast(dragBounds.left.toFloat())
                        )
                        val newTop = (startRect.top + dy).coerceIn(
                            dragBounds.top.toFloat(),
                            (dragBounds.bottom - h).coerceAtLeast(dragBounds.top.toFloat())
                        )
                        selection.set(newLeft, newTop, newLeft + w, newTop + h)
                    }
                    DragMode.RESIZE_TOP_LEFT -> {
                        selection.left = x.coerceIn(dragBounds.left.toFloat(), startRect.right - minWidthPx)
                        selection.top = y.coerceIn(dragBounds.top.toFloat(), startRect.bottom - minHeightPx)
                    }
                    DragMode.RESIZE_TOP_RIGHT -> {
                        selection.right = x.coerceIn(startRect.left + minWidthPx, dragBounds.right.toFloat())
                        selection.top = y.coerceIn(dragBounds.top.toFloat(), startRect.bottom - minHeightPx)
                    }
                    DragMode.RESIZE_BOTTOM_LEFT -> {
                        selection.left = x.coerceIn(dragBounds.left.toFloat(), startRect.right - minWidthPx)
                        selection.bottom = y.coerceIn(startRect.top + minHeightPx, dragBounds.bottom.toFloat())
                    }
                    DragMode.RESIZE_BOTTOM_RIGHT -> {
                        selection.right = x.coerceIn(startRect.left + minWidthPx, dragBounds.right.toFloat())
                        selection.bottom = y.coerceIn(startRect.top + minHeightPx, dragBounds.bottom.toFloat())
                    }
                    DragMode.NONE -> Unit
                }
                onSelectionChanged(selection.width() >= minWidthPx && selection.height() >= minHeightPx)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragMode == DragMode.DRAW_NEW &&
                    (selection.width() < minWidthPx || selection.height() < minHeightPx)
                ) {
                    // Quick tap outside box: center a handy box around tap or keep previous
                    if (startRect.width() >= minWidthPx && startRect.height() >= minHeightPx) {
                        selection.set(startRect)
                    } else {
                        val halfW = (110f * dp)
                        val halfH = (56f * dp)
                        val cx = x.coerceIn(dragBounds.left + halfW, dragBounds.right - halfW)
                        val cy = y.coerceIn(dragBounds.top + halfH, dragBounds.bottom - halfH)
                        selection.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
                    }
                }
                dragMode = DragMode.NONE
                onSelectionChanged(selection.width() >= minWidthPx && selection.height() >= minHeightPx)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resolveTouchMode(x: Float, y: Float): DragMode {
        val corners = listOf(
            DragMode.RESIZE_TOP_LEFT to hypot(x - selection.left, y - selection.top),
            DragMode.RESIZE_TOP_RIGHT to hypot(x - selection.right, y - selection.top),
            DragMode.RESIZE_BOTTOM_LEFT to hypot(x - selection.left, y - selection.bottom),
            DragMode.RESIZE_BOTTOM_RIGHT to hypot(x - selection.right, y - selection.bottom)
        )
        val nearestCorner = corners.minByOrNull { it.second }
        if (nearestCorner != null && nearestCorner.second <= handleHitRadiusPx) {
            return nearestCorner.first
        }
        if (selection.contains(x, y)) {
            return DragMode.MOVE_BOX
        }
        return DragMode.DRAW_NEW
    }
}

/**
 * Window A view: strictly touch-passthrough (`FLAG_NOT_TOUCHABLE`) full-screen canvas.
 *
 * - In **Area Mode** (`focusedAreaRect != null`): renders a cohesive `#FA12151E` obsidian card
 *   (`12dp` corner radius, `#38BDF8` accent border) directly over `focusedAreaRect` so the
 *   entire cropped text/poster is cleanly covered with zero bleed-through.
 * - In **Full-Screen Mode** (`focusedAreaRect == null`): renders per-block `#FA12151E` obsidian cards
 *   with `#2D3548` hairline borders over every foreign text block.
 */
@SuppressLint("ViewConstructor")
internal class TouchPassthroughTranslationCanvasView(
    context: Context,
    initialBlocks: List<CapturedScreenTextBlock>,
    initialSafeClipRect: Rect,
    initialOpacity: Float,
    initialFocusedAreaRect: Rect? = null,
    initialFocusedTranslatedText: String? = null
) : View(context) {

    private var blocks: List<CapturedScreenTextBlock> = initialBlocks
    private var hidden: Boolean = false
    private var safeClipRect: Rect = Rect(initialSafeClipRect)
    private var boxOpacity: Float = initialOpacity.coerceIn(0.92f, 1.0f)
    private var focusedAreaRect: Rect? = initialFocusedAreaRect?.let { Rect(it) }
    private var focusedTranslatedText: String? = initialFocusedTranslatedText

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#FA12151E")
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1f * dp).coerceAtLeast(1f)
        color = Color.parseColor("#2D3548")
    }
    private val focusedAccentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.5f * dp).coerceAtLeast(2f)
        color = Color.parseColor("#38BDF8")
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun updateBlocks(
        blocks: List<CapturedScreenTextBlock>,
        hidden: Boolean,
        safeClipRect: Rect = this.safeClipRect,
        opacity: Float = boxOpacity,
        focusedAreaRect: Rect? = this.focusedAreaRect,
        focusedTranslatedText: String? = this.focusedTranslatedText
    ) {
        this.blocks = blocks
        this.hidden = hidden
        this.safeClipRect = Rect(safeClipRect)
        this.boxOpacity = opacity.coerceIn(0.92f, 1.0f)
        this.focusedAreaRect = focusedAreaRect?.let { Rect(it) }
        this.focusedTranslatedText = focusedTranslatedText
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val areaRect = focusedAreaRect
        val areaText = focusedTranslatedText?.trim().orEmpty()
        if (hidden || (blocks.isEmpty() && (areaRect == null || areaText.isEmpty()))) return

        val alphaInt = max(248, (boxOpacity * 255f).roundToInt()).coerceIn(245, 255)
        boxFillPaint.color = Color.argb(alphaInt, 18, 21, 30)

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        canvas.save()
        canvas.clipRect(
            safeClipRect.left - offsetX,
            safeClipRect.top - offsetY,
            safeClipRect.right - offsetX,
            safeClipRect.bottom - offsetY
        )

        if (areaRect != null && areaText.isNotEmpty()) {
            drawFocusedAreaCard(canvas, areaRect, areaText, offsetX, offsetY)
            canvas.restore()
            return
        }

        boxStrokePaint.color = Color.parseColor("#2D3548")
        boxStrokePaint.strokeWidth = (1f * dp).coerceAtLeast(1f)

        for (block in blocks) {
            val textToDraw = block.translatedText.trim().ifBlank { continue }
            val padH = 8f * dp
            val padV = 5f * dp
            val minLeft = (safeClipRect.left - offsetX + 4f * dp).coerceAtLeast(4f * dp)
            val minTop = (safeClipRect.top - offsetY + 4f * dp).coerceAtLeast(4f * dp)
            val maxRight = (safeClipRect.right - offsetX - 4f * dp).coerceAtMost(width - 4f * dp)
            val maxBottom = (safeClipRect.bottom - offsetY - 4f * dp).coerceAtMost(height - 4f * dp)

            val rawLeft = (block.boundsInScreen.left - offsetX - padH).coerceIn(minLeft, maxRight)
            val rawTop = (block.boundsInScreen.top - offsetY - padV).coerceIn(minTop, maxBottom)
            val rawRight = (block.boundsInScreen.right - offsetX + padH).coerceIn(rawLeft, maxRight)
            val minWidth = min(
                maxRight - rawLeft,
                max(block.boundsInScreen.width().toFloat() + padH * 2f, 80f * dp)
            )
            val right = max(rawRight, rawLeft + minWidth).coerceAtMost(maxRight)
            val availTextWidth = (right - rawLeft - padH * 2f).toInt().coerceAtLeast((48 * dp).toInt())

            val origBoxHeight = block.boundsInScreen.height().toFloat()
            val maxBoxHeight = (maxBottom - rawTop).coerceAtLeast(origBoxHeight + padV * 2f)
            val targetTextHeight = max(origBoxHeight, 20f * dp)

            val maxCandidateSp = when {
                origBoxHeight >= 64f * dp -> 18f
                origBoxHeight >= 44f * dp -> 16f
                origBoxHeight >= 28f * dp -> 14.5f
                else -> 13f
            }

            var chosenSp = maxCandidateSp
            var staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 10)
            while (chosenSp > 11f && (staticLayout.height > targetTextHeight * 1.15f || staticLayout.height + padV * 2f > maxBoxHeight)) {
                chosenSp = (chosenSp - 1f).coerceAtLeast(11f)
                staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 10)
            }

            val neededHeight = staticLayout.height + padV * 2f
            val bottom = max(block.boundsInScreen.bottom - offsetY + padV, rawTop + neededHeight)
                .coerceAtMost(maxBottom)

            val drawRect = RectF(rawLeft, rawTop, right, bottom)
            canvas.drawRoundRect(drawRect, 8f * dp, 8f * dp, boxFillPaint)
            canvas.drawRoundRect(drawRect, 8f * dp, 8f * dp, boxStrokePaint)

            canvas.save()
            canvas.clipRect(drawRect.left + padH * 0.5f, drawRect.top + 2f * dp, drawRect.right - padH * 0.5f, drawRect.bottom - 2f * dp)
            canvas.translate(rawLeft + padH, rawTop + padV)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawFocusedAreaCard(
        canvas: Canvas,
        areaRect: Rect,
        textToDraw: String,
        offsetX: Float,
        offsetY: Float
    ) {
        val padH = 11f * dp
        val padV = 8f * dp
        val minLeft = (safeClipRect.left - offsetX + 4f * dp).coerceAtLeast(4f * dp)
        val minTop = (safeClipRect.top - offsetY + 4f * dp).coerceAtLeast(4f * dp)
        val maxRight = (safeClipRect.right - offsetX - 4f * dp).coerceAtMost(width - 4f * dp)
        val maxBottom = (safeClipRect.bottom - offsetY - 4f * dp).coerceAtMost(height - 4f * dp)

        val left = (areaRect.left - offsetX).coerceIn(minLeft, maxRight - 80f * dp)
        val top = (areaRect.top - offsetY).coerceIn(minTop, maxBottom - 40f * dp)
        val right = max(areaRect.right - offsetX, left + 100f * dp).coerceAtMost(maxRight)
        val baseBottom = max(areaRect.bottom - offsetY, top + 40f * dp).coerceAtMost(maxBottom)

        val availTextWidth = (right - left - padH * 2f).toInt().coerceAtLeast((56 * dp).toInt())
        val availTextHeight = (baseBottom - top - padV * 2f).coerceAtLeast(24f * dp)

        val maxCandidateSp = when {
            availTextHeight >= 140f * dp && textToDraw.length < 90 -> 18f
            availTextHeight >= 90f * dp -> 16f
            availTextHeight >= 50f * dp -> 14.5f
            else -> 13f
        }

        var chosenSp = maxCandidateSp
        var staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 24)
        while (chosenSp > 10.5f && staticLayout.height > availTextHeight) {
            chosenSp = (chosenSp - 0.8f).coerceAtLeast(10.5f)
            staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 24)
        }

        val expandedBottom = max(baseBottom, (top + staticLayout.height + padV * 2f).coerceAtMost(maxBottom))
        val drawRect = RectF(left, top, right, expandedBottom)
        val cornerR = 12f * dp
        canvas.drawRoundRect(drawRect, cornerR, cornerR, boxFillPaint)
        canvas.drawRoundRect(drawRect, cornerR, cornerR, focusedAccentStrokePaint)

        canvas.save()
        canvas.clipRect(drawRect.left + padH * 0.4f, drawRect.top + padV * 0.5f, drawRect.right - padH * 0.4f, drawRect.bottom - padV * 0.5f)
        canvas.translate(left + padH, top + padV)
        staticLayout.draw(canvas)
        canvas.restore()
    }

    private fun buildFittedLayout(text: String, availWidthPx: Int, sizeSp: Float, maxLines: Int): StaticLayout {
        textPaint.textSize = sizeSp * sp
        return StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, availWidthPx)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }
}

/**
 * Clean dark obsidian mini-popup shown when the user taps **Expand** on Window B in Area Result Mode.
 */
@SuppressLint("ViewConstructor")
internal class ExpandTranslationDetailView(
    context: Context,
    originalText: String,
    translatedText: String,
    sourceLabel: String,
    targetLabel: String,
    onCopy: (String) -> Unit,
    onClose: () -> Unit
) : FrameLayout(context) {

    init {
        val dp = resources.displayMetrics.density
        val maxCardWidth = (resources.displayMetrics.widthPixels * 0.90f).roundToInt()
        val maxScrollHeight = (resources.displayMetrics.heightPixels * 0.48f).roundToInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * dp
                setColor(Color.parseColor("#FC12151E"))
                setStroke((1.5f * dp).toInt().coerceAtLeast(2), Color.parseColor("#38BDF8"))
            }
            elevation = 20 * dp
        }

        // Header Row
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            text = "Translation • $sourceLabel → $targetLabel"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerRow.addView(titleTv)

        val closeX = TextView(context).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt())
            setOnClickListener { onClose() }
        }
        headerRow.addView(closeX)
        card.addView(headerRow)

        val scrollView = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * dp).toInt() }
        }
        val scrollInner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (originalText.isNotBlank()) {
            val origLabel = TextView(context).apply {
                text = "DETECTED TEXT"
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                typeface = Typeface.DEFAULT_BOLD
            }
            scrollInner.addView(origLabel)

            val origBody = TextView(context).apply {
                text = originalText
                setTextColor(Color.parseColor("#CBD5E1"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextIsSelectable(true)
                setPadding(0, (3 * dp).toInt(), 0, (10 * dp).toInt())
            }
            scrollInner.addView(origBody)
        }

        val transLabel = TextView(context).apply {
            text = "TRANSLATED"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.DEFAULT_BOLD
        }
        scrollInner.addView(transLabel)

        val transBody = TextView(context).apply {
            text = translatedText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextIsSelectable(true)
            setPadding(0, (3 * dp).toInt(), 0, (4 * dp).toInt())
        }
        scrollInner.addView(transBody)

        scrollView.addView(scrollInner)
        scrollView.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.height > maxScrollHeight) {
                v.layoutParams = (v.layoutParams as LinearLayout.LayoutParams).apply {
                    height = maxScrollHeight
                }
            }
        }
        card.addView(scrollView)

        // Bottom Buttons Row
        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, (12 * dp).toInt(), 0, 0)
        }

        val copyBtn = TextView(context).apply {
            text = "Copy"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener { onCopy(translatedText) }
        }
        btnRow.addView(copyBtn)

        val closeBtn = TextView(context).apply {
            text = "Close"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (8 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#1E2434"))
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
            setOnClickListener { onClose() }
        }
        btnRow.addView(closeBtn)

        card.addView(btnRow)
        addView(card, LayoutParams(maxCardWidth, LayoutParams.WRAP_CONTENT))
    }
}
