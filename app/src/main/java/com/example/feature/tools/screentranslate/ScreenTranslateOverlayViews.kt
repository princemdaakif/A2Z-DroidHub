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
 * - Starts with a clean empty `#68000000` translucent scrim (ZERO pre-drawn starter box).
 * - Shows a minimal top hint pill: `"Drag over any text or image — auto-translates on release"`
 *   with a compact **`Full Screen`** chip and **`×`** cancel button.
 * - Dragging draws a glowing `#38BDF8` cutout (`PorterDuff.Mode.CLEAR`).
 * - Lifting the finger (`ACTION_UP`) with `>= 48dp x 28dp` IMMEDIATELY triggers the 3-tier scan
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

        val topHintPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#E8111622"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        val hintTv = TextView(context).apply {
            text = "Drag over any text or image — auto-translates on release"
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
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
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
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = (30 * dp).toInt()
            minHeight = (30 * dp).toInt()
            setPadding((9 * dp).toInt(), (3 * dp).toInt(), (9 * dp).toInt(), (3 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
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
 * Clean empty `#68000000` scrim canvas that draws a glowing cyan (`#38BDF8`) transparent cutout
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
        color = Color.parseColor("#68000000")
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
 * Window A: strictly touch-passthrough (`FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE`) full-screen canvas.
 *
 * - **Scanning state (`isScanning = true`, `focusedAreaRect != null`):**
 *   Draws an animated glowing cyan border (`#38BDF8`) + sweeping scan beam strictly around `focusedAreaRect`.
 * - **Result state (`isScanning = false`):**
 *   NEVER covers the entire selected region with a solid slab — draws individual sleek near-solid obsidian
 *   cards (`#F5141822`, `10dp` radius, crisp `1dp` `#3A4358` border, `6dp–8dp` padding) strictly over each
 *   detected text block's bounding box, keeping surrounding flowers/photos completely visible, with centered
 *   auto-fitted `11sp–18sp` `#FFFFFF` text clamped inside `safeClipRect`.
 */
@SuppressLint("ViewConstructor")
internal class TouchPassthroughTranslationCanvasView(
    context: Context,
    initialBlocks: List<CapturedScreenTextBlock>,
    initialSafeClipRect: Rect,
    initialOpacity: Float,
    initialFocusedAreaRect: Rect? = null,
    initialIsScanning: Boolean = false
) : View(context) {

    private var blocks: List<CapturedScreenTextBlock> = initialBlocks
    private var hidden: Boolean = false
    private var safeClipRect: Rect = Rect(initialSafeClipRect)
    private var boxOpacity: Float = initialOpacity.coerceIn(0.92f, 1.0f)
    private var focusedAreaRect: Rect? = initialFocusedAreaRect?.let { Rect(it) }
    private var isScanning: Boolean = initialIsScanning
    private var scanStartMs: Long = SystemClock.uptimeMillis()

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F5141822")
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1f * dp).coerceAtLeast(1f)
        color = Color.parseColor("#3A4358")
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
        isScanning: Boolean = false
    ) {
        this.blocks = blocks
        this.hidden = hidden
        this.safeClipRect = Rect(safeClipRect)
        this.boxOpacity = opacity.coerceIn(0.92f, 1.0f)
        this.focusedAreaRect = focusedAreaRect?.let { Rect(it) }
        val wasScanning = this.isScanning
        this.isScanning = isScanning
        if (isScanning && !wasScanning) {
            scanStartMs = SystemClock.uptimeMillis()
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (hidden) return

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        val areaRect = focusedAreaRect
        if (isScanning && areaRect != null && !areaRect.isEmpty) {
            drawScanningAnimation(canvas, areaRect, offsetX, offsetY)
            if (isAttachedToWindow) {
                postInvalidateOnAnimation()
            }
            return
        }

        if (blocks.isEmpty()) return

        // Near-solid obsidian #F5141822 fill (alpha >= 245) with crisp #3A4358 border
        val alphaInt = max(245, (boxOpacity * 255f).roundToInt()).coerceIn(245, 255)
        boxFillPaint.color = Color.argb(alphaInt, 20, 24, 34)
        boxStrokePaint.color = Color.parseColor("#3A4358")
        boxStrokePaint.strokeWidth = (1f * dp).coerceAtLeast(1f)

        canvas.save()
        canvas.clipRect(
            safeClipRect.left - offsetX,
            safeClipRect.top - offsetY,
            safeClipRect.right - offsetX,
            safeClipRect.bottom - offsetY
        )

        val cornerR = 10f * dp
        val padH = 7f * dp
        val padV = 6f * dp
        val minLeft = (safeClipRect.left - offsetX + 4f * dp).coerceAtLeast(4f * dp)
        val minTop = (safeClipRect.top - offsetY + 4f * dp).coerceAtLeast(4f * dp)
        val maxRight = (safeClipRect.right - offsetX - 4f * dp).coerceAtMost(width - 4f * dp)
        val maxBottom = (safeClipRect.bottom - offsetY - 4f * dp).coerceAtMost(height - 4f * dp)

        for (block in blocks) {
            val textToDraw = block.translatedText.trim().ifBlank { continue }
            val rawLeft = (block.boundsInScreen.left - offsetX - padH * 0.5f).coerceIn(minLeft, maxRight)
            val rawTop = (block.boundsInScreen.top - offsetY - padV * 0.5f).coerceIn(minTop, maxBottom)
            val rawRight = (block.boundsInScreen.right - offsetX + padH * 0.5f).coerceIn(rawLeft, maxRight)
            val minWidth = min(
                maxRight - rawLeft,
                max(block.boundsInScreen.width().toFloat() + padH, 76f * dp)
            )
            val right = max(rawRight, rawLeft + minWidth).coerceAtMost(maxRight)
            val availTextWidth = (right - rawLeft - padH * 2f).toInt().coerceAtLeast((44 * dp).toInt())

            val origBoxHeight = block.boundsInScreen.height().toFloat()
            val maxBoxHeight = (maxBottom - rawTop).coerceAtLeast(origBoxHeight + padV)
            val targetTextHeight = max(origBoxHeight, 22f * dp)

            val maxCandidateSp = when {
                origBoxHeight >= 78f * dp && textToDraw.length <= 42 -> 18f
                origBoxHeight >= 56f * dp -> 16f
                origBoxHeight >= 38f * dp -> 14.5f
                else -> 13f
            }

            var chosenSp = maxCandidateSp
            var staticLayout = buildCenteredLayout(textToDraw, availTextWidth, chosenSp, maxLines = 12)
            while (chosenSp > 11f && (staticLayout.height > targetTextHeight * 1.10f || staticLayout.height + padV * 2f > maxBoxHeight)) {
                chosenSp = (chosenSp - 0.8f).coerceAtLeast(11f)
                staticLayout = buildCenteredLayout(textToDraw, availTextWidth, chosenSp, maxLines = 12)
            }

            val neededHeight = staticLayout.height + padV * 2f
            val bottom = max(block.boundsInScreen.bottom - offsetY + padV * 0.5f, rawTop + neededHeight)
                .coerceAtMost(maxBottom)

            val drawRect = RectF(rawLeft, rawTop, right, bottom)
            canvas.drawRoundRect(drawRect, cornerR, cornerR, boxFillPaint)
            canvas.drawRoundRect(drawRect, cornerR, cornerR, boxStrokePaint)

            val cardInnerHeight = (drawRect.height() - padV * 2f).coerceAtLeast(staticLayout.height.toFloat())
            val verticalCenterOffset = ((cardInnerHeight - staticLayout.height) * 0.5f).coerceAtLeast(0f)

            canvas.save()
            canvas.clipRect(
                drawRect.left + padH * 0.4f,
                drawRect.top + 2f * dp,
                drawRect.right - padH * 0.4f,
                drawRect.bottom - 2f * dp
            )
            canvas.translate(rawLeft + padH, rawTop + padV + verticalCenterOffset)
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

    private fun buildCenteredLayout(text: String, availWidthPx: Int, sizeSp: Float, maxLines: Int): StaticLayout {
        textPaint.textSize = sizeSp * sp
        return StaticLayout.Builder
            .obtain(text, 0, text.length, textPaint, availWidthPx)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }
}

/**
 * Window B1 — Floating Top Status & Control Pill (`topStatusPillView`).
 * Translucent dark obsidian glass capsule (`#E8111622`, `20dp` radius, `#2A3347` border)
 * with a centered overlapping emerald engine badge on its top edge (`Lens AI`, `Online OCR`, or `Offline`),
 * block count + language pair (`UR → EN`) on the left, and **`Hide/Show`**, **`Re-scan`**, **`×`** on the right.
 */
@SuppressLint("ViewConstructor")
internal class TopLensStatusPillView(
    context: Context,
    engineBadgeText: String,
    blockCountText: String,
    langPairText: String,
    isHidden: Boolean,
    isScanning: Boolean,
    onCycleTargetLang: () -> Unit,
    onToggleHide: () -> Unit,
    onRescan: () -> Unit,
    onClose: () -> Unit
) : FrameLayout(context) {

    private val dp = resources.displayMetrics.density
    private val engineBadgeTv: TextView
    private val countTv: TextView
    private val langPairTv: TextView
    private val hideShowTv: TextView
    private val rescanTv: TextView

    init {
        clipChildren = false
        clipToPadding = false
        val topMarginForBadge = (9 * dp).roundToInt()

        val capsuleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (11 * dp).toInt(), (10 * dp).toInt(), (9 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20 * dp
                setColor(Color.parseColor("#E8111622"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#2A3347"))
            }
            elevation = 12 * dp
        }

        // Left: stacked block count + language pair
        val leftCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (12 * dp).toInt() }
            setOnClickListener { onCycleTargetLang() }
        }

        countTv = TextView(context).apply {
            text = blockCountText
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
        }
        leftCol.addView(countTv)

        langPairTv = TextView(context).apply {
            text = langPairText
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        }
        leftCol.addView(langPairTv)
        capsuleRow.addView(leftCol)

        // Right: Hide + Re-scan + ×
        hideShowTv = TextView(context).apply {
            text = if (isHidden) "Show" else "Hide"
            visibility = if (isScanning) View.GONE else View.VISIBLE
            setTextColor(Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#22FBBF24"))
                setStroke((1 * dp).toInt(), Color.parseColor("#44FBBF24"))
            }
            setOnClickListener { onToggleHide() }
        }
        capsuleRow.addView(hideShowTv)

        rescanTv = TextView(context).apply {
            text = "Re-scan"
            visibility = if (isScanning) View.GONE else View.VISIBLE
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#2234D399"))
                setStroke((1 * dp).toInt(), Color.parseColor("#4434D399"))
            }
            setOnClickListener { onRescan() }
        }
        capsuleRow.addView(rescanTv)

        val closeTv = TextView(context).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = (28 * dp).toInt()
            minHeight = (28 * dp).toInt()
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2AF87171"))
            }
            setOnClickListener { onClose() }
        }
        capsuleRow.addView(closeTv)

        addView(
            capsuleRow,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = topMarginForBadge
            }
        )

        // Centered overlapping emerald engine badge on top edge
        engineBadgeTv = TextView(context).apply {
            text = engineBadgeText
            setTextColor(Color.parseColor("#042115"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((9 * dp).toInt(), (2 * dp).toInt(), (9 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#34D399"))
                setStroke((1 * dp).toInt().coerceAtLeast(1), Color.parseColor("#6EE7B7"))
            }
            elevation = 14 * dp
        }
        addView(
            engineBadgeTv,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            }
        )
    }

    fun updateState(
        engineBadgeText: String,
        blockCountText: String,
        langPairText: String,
        isHidden: Boolean,
        isScanning: Boolean
    ) {
        engineBadgeTv.text = engineBadgeText
        countTv.text = blockCountText
        langPairTv.text = langPairText
        hideShowTv.visibility = if (isScanning) View.GONE else View.VISIBLE
        hideShowTv.text = if (isHidden) "Show" else "Hide"
        rescanTv.visibility = if (isScanning) View.GONE else View.VISIBLE
    }
}

/**
 * Window B2 — Floating Bottom Compact Action Pill (`bottomActionPillView`).
 * Anchored neatly above the bottom nav bar (`Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL`),
 * featuring **`Mark New`**, **`Copy`**, and soft red **`×`** close button.
 */
@SuppressLint("ViewConstructor")
internal class BottomLensActionPillView(
    context: Context,
    onMarkNew: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit
) : FrameLayout(context) {

    init {
        val dp = resources.displayMetrics.density
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * dp).toInt(), (7 * dp).toInt(), (10 * dp).toInt(), (7 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 22 * dp
                setColor(Color.parseColor("#E8111622"))
                setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        val markNewBtn = TextView(context).apply {
            text = "Mark New"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener { onMarkNew() }
        }
        bar.addView(markNewBtn)

        val copyBtn = TextView(context).apply {
            text = "Copy"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((14 * dp).toInt(), (7 * dp).toInt(), (14 * dp).toInt(), (7 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (8 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2234D399"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5534D399"))
            }
            setOnClickListener { onCopy() }
        }
        bar.addView(copyBtn)

        val closeBtn = TextView(context).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = (32 * dp).toInt()
            minHeight = (32 * dp).toInt()
            setPadding((9 * dp).toInt(), (3 * dp).toInt(), (9 * dp).toInt(), (3 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2AF87171"))
                setStroke((1 * dp).toInt(), Color.parseColor("#55F87171"))
            }
            setOnClickListener { onClose() }
        }
        bar.addView(closeBtn)

        addView(bar, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }
}

/**
 * Clean non-blocking error bar shown when all translation tiers find 0 readable text blocks:
 * offers **`Mark New`**, **`Retry`**, optional 1-tap **`Setup Lens AI`** (when no Gemini API key is saved), and **`×`**.
 */
@SuppressLint("ViewConstructor")
internal class AreaNoTextErrorCardView(
    context: Context,
    errorText: String,
    showSetupLensAiButton: Boolean,
    onMarkNew: () -> Unit,
    onRetry: () -> Unit,
    onSetupLensAi: () -> Unit,
    onClose: () -> Unit
) : FrameLayout(context) {

    init {
        val dp = resources.displayMetrics.density
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((14 * dp).toInt(), (10 * dp).toInt(), (14 * dp).toInt(), (10 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18 * dp
                setColor(Color.parseColor("#F5141822"))
                setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.parseColor("#FBBF24"))
            }
            elevation = 14 * dp
        }

        val msgTv = TextView(context).apply {
            text = errorText
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, (8 * dp).toInt())
        }
        container.addView(msgTv)

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        if (showSetupLensAiButton) {
            val lensAiBtn = TextView(context).apply {
                text = "Setup Lens AI"
                setTextColor(Color.parseColor("#042115"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 12 * dp
                    setColor(Color.parseColor("#34D399"))
                }
                setOnClickListener { onSetupLensAi() }
            }
            btnRow.addView(lensAiBtn)
        }

        val markNewBtn = TextView(context).apply {
            text = "Mark New"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (10 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#1E2434"))
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
            setOnClickListener { onMarkNew() }
        }
        btnRow.addView(markNewBtn)

        val retryBtn = TextView(context).apply {
            text = "Retry"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener { onRetry() }
        }
        btnRow.addView(retryBtn)

        val closeBtn = TextView(context).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            gravity = Gravity.CENTER
            minWidth = (28 * dp).toInt()
            minHeight = (28 * dp).toInt()
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#2AF87171"))
            }
            setOnClickListener { onClose() }
        }
        btnRow.addView(closeBtn)

        container.addView(btnRow)
        addView(container, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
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
                setColor(Color.parseColor("#FC141822"))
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
