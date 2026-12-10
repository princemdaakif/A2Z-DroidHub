package com.example.feature.tools.screentranslate

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Instant Mark-and-Release Area Selector (`TYPE_ACCESSIBILITY_OVERLAY`):
 *
 * - Starts with a clean empty `#70000000` translucent dark scrim (ZERO pre-drawn starter box).
 * - Shows a minimal top hint pill: `"Draw a box over any text — auto-translates on release"`
 *   with a **`× Cancel`** button and a tiny **`Full Screen`** chip.
 * - Dragging draws a glowing `#38BDF8` rectangle with a clear `PorterDuff.Mode.CLEAR` cutout.
 * - Lifting the finger (`ACTION_UP`) with `>= 48dp x 28dp` IMMEDIATELY triggers OCR & translation
 *   with ZERO extra taps.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class AreaSelectorOverlayView(
    context: Context,
    safeBounds: Rect,
    statusBarInsetPx: Int,
    navBarInsetPx: Int,
    private val onAutoTranslateArea: (Rect) -> Unit,
    private val onFullScreenFallback: () -> Unit,
    private val onCancel: () -> Unit
) : FrameLayout(context) {

    private val dp = resources.displayMetrics.density
    private val canvasView: InstantMarkCanvasView
    private var backCallback: Any? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

        val topSafeMargin = max(statusBarInsetPx, (26 * dp).roundToInt()) + (8 * dp).roundToInt()
        val bottomSafeMargin = max(navBarInsetPx, (16 * dp).roundToInt())

        val interactiveBounds = Rect(
            safeBounds.left.coerceAtLeast((4 * dp).roundToInt()),
            max(safeBounds.top, topSafeMargin + (54 * dp).roundToInt()),
            safeBounds.right.coerceAtMost(resources.displayMetrics.widthPixels - (4 * dp).roundToInt()),
            min(safeBounds.bottom, resources.displayMetrics.heightPixels - bottomSafeMargin)
        ).let { r ->
            if (r.width() < (96 * dp).roundToInt() || r.height() < (96 * dp).roundToInt()) {
                Rect(safeBounds)
            } else r
        }

        canvasView = InstantMarkCanvasView(
            context = context,
            dragBounds = interactiveBounds,
            onReleasedValidRect = { rect ->
                onAutoTranslateArea(rect)
            }
        )
        addView(canvasView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // Minimal top hint pill: "Draw a box over any text — auto-translates on release" + [Full Screen] + [× Cancel]
        val topHintPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#EC12151E"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        val hintTv = TextView(context).apply {
            text = "Draw a box over any text — auto-translates on release"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply { marginEnd = (8 * dp).toInt() }
        }
        topHintPill.addView(hintTv)

        val fullScreenChip = TextView(context).apply {
            text = "Full Screen"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            setPadding((9 * dp).toInt(), (5 * dp).toInt(), (9 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#1E2434"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#334155"))
            }
            setOnClickListener { onFullScreenFallback() }
        }
        topHintPill.addView(fullScreenChip)

        val cancelBtn = TextView(context).apply {
            text = "× Cancel"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2AF87171"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#77F87171"))
            }
            setOnClickListener { onCancel() }
        }
        topHintPill.addView(cancelBtn)

        val topParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            topMargin = topSafeMargin
            leftMargin = (12 * dp).roundToInt()
            rightMargin = (12 * dp).roundToInt()
        }
        addView(topHintPill, topParams)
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
 * Clean empty `#70000000` scrim canvas that draws a glowing cyan (`#38BDF8`) transparent cutout
 * as the user drags and automatically submits on `ACTION_UP` if `>= 48dp x 28dp`.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class InstantMarkCanvasView(
    context: Context,
    private val dragBounds: Rect,
    private val onReleasedValidRect: (Rect) -> Unit
) : View(context) {

    private val dp = resources.displayMetrics.density
    private val minWidthPx = 48f * dp
    private val minHeightPx = 28f * dp
    private val cornerRadiusPx = 12f * dp

    private val selection = RectF()
    private var isDragging = false
    private var anchorX = 0f
    private var anchorY = 0f
    private val screenLoc = IntArray(2)

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#70000000")
        style = Paint.Style.FILL
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * dp
        color = Color.parseColor("#4438BDF8")
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.2f * dp
        color = Color.parseColor("#38BDF8")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

        if (isDragging && selection.width() > 4f && selection.height() > 4f) {
            canvas.drawRoundRect(selection, cornerRadiusPx, cornerRadiusPx, clearPaint)
        }
        canvas.restoreToCount(saveCount)

        if (isDragging && selection.width() > 4f && selection.height() > 4f) {
            canvas.drawRoundRect(selection, cornerRadiusPx, cornerRadiusPx, outerGlowPaint)
            canvas.drawRoundRect(selection, cornerRadiusPx, cornerRadiusPx, borderPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x.coerceIn(dragBounds.left.toFloat(), dragBounds.right.toFloat())
        val y = event.y.coerceIn(dragBounds.top.toFloat(), dragBounds.bottom.toFloat())

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anchorX = x
                anchorY = y
                isDragging = true
                selection.set(x, y, x + 1f, y + 1f)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    val left = min(anchorX, x).coerceIn(dragBounds.left.toFloat(), dragBounds.right - 2f)
                    val top = min(anchorY, y).coerceIn(dragBounds.top.toFloat(), dragBounds.bottom - 2f)
                    val right = max(anchorX, x).coerceIn(left + 2f, dragBounds.right.toFloat())
                    val bottom = max(anchorY, y).coerceIn(top + 2f, dragBounds.bottom.toFloat())
                    selection.set(left, top, right, bottom)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val valid = isDragging && selection.width() >= minWidthPx && selection.height() >= minHeightPx
                if (valid) {
                    getLocationOnScreen(screenLoc)
                    val ox = screenLoc[0]
                    val oy = screenLoc[1]
                    val screenRect = Rect(
                        (selection.left + ox).roundToInt(),
                        (selection.top + oy).roundToInt(),
                        (selection.right + ox).roundToInt(),
                        (selection.bottom + oy).roundToInt()
                    )
                    isDragging = false
                    selection.setEmpty()
                    invalidate()
                    onReleasedValidRect(screenRect)
                } else {
                    isDragging = false
                    selection.setEmpty()
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                selection.setEmpty()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

/**
 * Window A view: strictly touch-passthrough (`FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE`) full-screen canvas.
 *
 * - **Scanning state (`isScanning = true`, `focusedAreaRect != null`):**
 *   Draws an animated glowing cyan border (`#38BDF8`) + sweeping scan beam strictly inside `focusedAreaRect`.
 * - **Area Result state (`isScanning = false`, `focusedAreaRect != null`):**
 *   Draws a near-solid `#F512151E` obsidian card (`12dp` radius, `#38BDF8` border, `10dp` padding) directly
 *   over `focusedAreaRect` with auto-fitted `13sp–16sp` `#FFFFFF` text (zero bleed-through).
 * - **Full-Screen mode (`focusedAreaRect == null`):**
 *   Draws per-block `#F512151E` obsidian cards with `#2D3548` hairline borders.
 */
@SuppressLint("ViewConstructor")
internal class TouchPassthroughTranslationCanvasView(
    context: Context,
    initialBlocks: List<CapturedScreenTextBlock>,
    initialSafeClipRect: Rect,
    initialOpacity: Float,
    initialFocusedAreaRect: Rect? = null,
    initialFocusedTranslatedText: String? = null,
    initialIsScanning: Boolean = false
) : View(context) {

    private var blocks: List<CapturedScreenTextBlock> = initialBlocks
    private var hidden: Boolean = false
    private var safeClipRect: Rect = Rect(initialSafeClipRect)
    private var boxOpacity: Float = initialOpacity.coerceIn(0.92f, 1.0f)
    private var focusedAreaRect: Rect? = initialFocusedAreaRect?.let { Rect(it) }
    private var focusedTranslatedText: String? = initialFocusedTranslatedText
    private var isScanning: Boolean = initialIsScanning
    private var scanStartMs: Long = SystemClock.uptimeMillis()

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F512151E")
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1f * dp).coerceAtLeast(1f)
        color = Color.parseColor("#2D3548")
    }
    private val focusedAccentStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.6f * dp).coerceAtLeast(2f)
        color = Color.parseColor("#38BDF8")
    }
    private val scanTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1838BDF8")
    }
    private val scanGlowStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4.5f * dp
        color = Color.parseColor("#4438BDF8")
    }
    private val scanBeamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * dp
        color = Color.parseColor("#E038BDF8")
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
        focusedTranslatedText: String? = this.focusedTranslatedText,
        isScanning: Boolean = false
    ) {
        this.blocks = blocks
        this.hidden = hidden
        this.safeClipRect = Rect(safeClipRect)
        this.boxOpacity = opacity.coerceIn(0.92f, 1.0f)
        this.focusedAreaRect = focusedAreaRect?.let { Rect(it) }
        this.focusedTranslatedText = focusedTranslatedText
        val wasScanning = this.isScanning
        this.isScanning = isScanning
        if (isScanning && !wasScanning) {
            scanStartMs = SystemClock.uptimeMillis()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val areaRect = focusedAreaRect
        if (hidden) return

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        if (isScanning && areaRect != null && !areaRect.isEmpty) {
            drawScanningAnimation(canvas, areaRect, offsetX, offsetY)
            if (isAttachedToWindow) {
                postInvalidateOnAnimation()
            }
            return
        }

        val areaText = focusedTranslatedText?.trim().orEmpty()
        if (blocks.isEmpty() && (areaRect == null || areaText.isEmpty())) return

        val alphaInt = max(245, (boxOpacity * 255f).roundToInt()).coerceIn(245, 255)
        boxFillPaint.color = Color.argb(alphaInt, 18, 21, 30)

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
                origBoxHeight >= 64f * dp -> 16f
                origBoxHeight >= 44f * dp -> 15f
                origBoxHeight >= 28f * dp -> 14f
                else -> 13f
            }

            var chosenSp = maxCandidateSp
            var staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 10)
            while (chosenSp > 12f && (staticLayout.height > targetTextHeight * 1.15f || staticLayout.height + padV * 2f > maxBoxHeight)) {
                chosenSp = (chosenSp - 0.8f).coerceAtLeast(12f)
                staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 10)
            }

            val neededHeight = staticLayout.height + padV * 2f
            val bottom = max(block.boundsInScreen.bottom - offsetY + padV, rawTop + neededHeight)
                .coerceAtMost(maxBottom)

            val drawRect = RectF(rawLeft, rawTop, right, bottom)
            canvas.drawRoundRect(drawRect, 12f * dp, 12f * dp, boxFillPaint)
            canvas.drawRoundRect(drawRect, 12f * dp, 12f * dp, boxStrokePaint)

            canvas.save()
            canvas.clipRect(drawRect.left + padH * 0.5f, drawRect.top + 2f * dp, drawRect.right - padH * 0.5f, drawRect.bottom - 2f * dp)
            canvas.translate(rawLeft + padH, rawTop + padV)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawScanningAnimation(
        canvas: Canvas,
        areaRect: Rect,
        offsetX: Float,
        offsetY: Float
    ) {
        val drawRect = RectF(
            areaRect.left - offsetX,
            areaRect.top - offsetY,
            areaRect.right - offsetX,
            areaRect.bottom - offsetY
        )
        val cornerR = 12f * dp

        canvas.drawRoundRect(drawRect, cornerR, cornerR, scanTintPaint)
        canvas.drawRoundRect(drawRect, cornerR, cornerR, scanGlowStrokePaint)
        canvas.drawRoundRect(drawRect, cornerR, cornerR, focusedAccentStrokePaint)

        // Smooth ping-pong vertical scan beam inside drawRect (1.2s sweep cycle)
        val elapsed = (SystemClock.uptimeMillis() - scanStartMs) % 1400L
        val halfCycle = elapsed / 700f
        val progress = if (halfCycle <= 1f) halfCycle else 2f - halfCycle
        val beamY = drawRect.top + progress * drawRect.height()
        val beamBand = min(22f * dp, max(10f * dp, drawRect.height() * 0.25f))

        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(drawRect, cornerR, cornerR, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        scanBeamPaint.shader = LinearGradient(
            0f,
            beamY - beamBand,
            0f,
            beamY + beamBand,
            intArrayOf(
                Color.TRANSPARENT,
                Color.parseColor("#6638BDF8"),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(drawRect.left, beamY - beamBand, drawRect.right, beamY + beamBand, scanBeamPaint)
        canvas.drawLine(drawRect.left + 4f * dp, beamY, drawRect.right - 4f * dp, beamY, scanLinePaint)
        canvas.restore()
    }

    private fun drawFocusedAreaCard(
        canvas: Canvas,
        areaRect: Rect,
        textToDraw: String,
        offsetX: Float,
        offsetY: Float
    ) {
        val pad = 10f * dp
        val minLeft = (safeClipRect.left - offsetX + 4f * dp).coerceAtLeast(4f * dp)
        val minTop = (safeClipRect.top - offsetY + 4f * dp).coerceAtLeast(4f * dp)
        val maxRight = (safeClipRect.right - offsetX - 4f * dp).coerceAtMost(width - 4f * dp)
        val maxBottom = (safeClipRect.bottom - offsetY - 4f * dp).coerceAtMost(height - 4f * dp)

        val left = (areaRect.left - offsetX).coerceIn(minLeft, maxRight - 80f * dp)
        val top = (areaRect.top - offsetY).coerceIn(minTop, maxBottom - 40f * dp)
        val right = max(areaRect.right - offsetX, left + 100f * dp).coerceAtMost(maxRight)
        val baseBottom = max(areaRect.bottom - offsetY, top + 40f * dp).coerceAtMost(maxBottom)

        val availTextWidth = (right - left - pad * 2f).toInt().coerceAtLeast((56 * dp).toInt())
        val availTextHeight = (baseBottom - top - pad * 2f).coerceAtLeast(24f * dp)

        val maxCandidateSp = when {
            availTextHeight >= 110f * dp && textToDraw.length < 140 -> 16f
            availTextHeight >= 60f * dp -> 15f
            else -> 14f
        }

        var chosenSp = maxCandidateSp
        var staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 24)
        while (chosenSp > 13f && staticLayout.height > availTextHeight) {
            chosenSp = (chosenSp - 0.5f).coerceAtLeast(13f)
            staticLayout = buildFittedLayout(textToDraw, availTextWidth, chosenSp, maxLines = 24)
        }

        val expandedBottom = max(baseBottom, (top + staticLayout.height + pad * 2f).coerceAtMost(maxBottom))
        val drawRect = RectF(left, top, right, expandedBottom)
        val cornerR = 12f * dp
        canvas.drawRoundRect(drawRect, cornerR, cornerR, boxFillPaint)
        canvas.drawRoundRect(drawRect, cornerR, cornerR, focusedAccentStrokePaint)

        canvas.save()
        canvas.clipRect(drawRect.left + pad * 0.4f, drawRect.top + pad * 0.4f, drawRect.right - pad * 0.4f, drawRect.bottom - pad * 0.4f)
        canvas.translate(left + pad, top + pad)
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
 * Clean dark obsidian mini-popup shown when the user expands a translation.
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
