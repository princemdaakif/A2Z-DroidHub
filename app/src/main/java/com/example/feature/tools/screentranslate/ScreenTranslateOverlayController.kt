package com.example.feature.tools.screentranslate

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.example.feature.tools.system.DroidHubAccessibilityService
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class CapturedScreenTextBlock(
    val originalText: String,
    val boundsInScreen: Rect,
    val translatedText: String = originalText
)

/**
 * Same-screen Live Screen Translate overlay controller.
 *
 * Captures visible text blocks from the active screen via:
 * 1) AccessibilityNodeInfo traversal (instant, zero permission dialog, zero app switch)
 * 2) AccessibilityService.takeScreenshot + ML Kit OCR fallback on Android 11+ when the screen is an image/canvas/game
 *
 * Renders translated text boxes directly over the exact bounding rects using `TYPE_ACCESSIBILITY_OVERLAY`
 * plus a compact draggable control pill (Target Language quick-switch, Original/Translated peek, Re-scan, Close)
 * and an optional persistent floating mini translate bubble.
 */
object ScreenTranslateOverlayController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeScanJob: Job? = null
    private var overlayCanvasView: TranslatedBlocksCanvasView? = null
    private var controlBarView: View? = null
    private var floatingBubbleView: View? = null

    private val _isOverlayShowing = MutableStateFlow(false)
    val isOverlayShowing: StateFlow<Boolean> = _isOverlayShowing.asStateFlow()

    private val _isTranslating = MutableStateFlow(false)
    val isTranslating: StateFlow<Boolean> = _isTranslating.asStateFlow()

    private val _lastStatusBanner = MutableStateFlow("Ready to translate any screen in place")
    val lastStatusBanner: StateFlow<String> = _lastStatusBanner.asStateFlow()

    private var currentBlocks: List<CapturedScreenTextBlock> = emptyList()
    private var showingOriginalPeek: Boolean = false
    private var activeEngineBadge: String = "Auto"

    /**
     * Triggered when the user taps the Quick Settings "Screen Translate" tile.
     * Dismisses the notification shade via Accessibility global action (API 31+) and translates
     * the exact current screen in place without launching MainActivity.
     */
    fun triggerLiveTranslateFromTile(): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            dismissOverlaysOnly(service)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching {
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                }
                delay(380L)
            } else {
                delay(220L)
            }
            scanAndTranslateCurrentScreen(service)
        }
        return true
    }

    /**
     * Triggered from the floating translate bubble or in-app "Translate Now" button.
     */
    fun triggerLiveTranslateNow(delayMs: Long = 120L): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            dismissOverlaysOnly(service)
            if (delayMs > 0L) delay(delayMs)
            scanAndTranslateCurrentScreen(service)
        }
        return true
    }

    /**
     * Syncs the optional persistent floating mini translate pill ("文A") based on user preference.
     */
    fun syncFloatingBubble(service: AccessibilityService? = DroidHubAccessibilityService.getActiveInstance()) {
        if (service == null) return
        mainHandler.post {
            val settings = ScreenTranslateEngine.loadSettings(service)
            if (settings.floatingBubbleEnabled) {
                showFloatingBubbleIfNeeded(service)
            } else {
                removeFloatingBubble(service)
            }
        }
    }

    fun onServiceConnected(service: AccessibilityService) {
        ScreenTranslateEngine.loadSettings(service)
        scope.launch { ScreenTranslateEngine.refreshDownloadedModels() }
        syncFloatingBubble(service)
    }

    fun onServiceDestroyed(service: AccessibilityService) {
        activeScanJob?.cancel()
        mainHandler.post {
            dismissOverlaysOnly(service)
            removeFloatingBubble(service)
        }
    }

    fun dismissAllOverlays() {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return
        mainHandler.post {
            dismissOverlaysOnly(service)
        }
    }

    private fun dismissOverlaysOnly(context: Context) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        overlayCanvasView?.let { v ->
            runCatching { wm.removeViewImmediate(v) }
        }
        overlayCanvasView = null
        controlBarView?.let { v ->
            runCatching { wm.removeViewImmediate(v) }
        }
        controlBarView = null
        showingOriginalPeek = false
        _isOverlayShowing.value = false
    }

    private suspend fun scanAndTranslateCurrentScreen(service: AccessibilityService) {
        _isTranslating.value = true
        val settings = ScreenTranslateEngine.loadSettings(service)
        val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
        _lastStatusBanner.value = "Scanning screen text for ${targetLangObj.name}..."

        // Show compact control pill in "Scanning..." state immediately so the user gets instant visual feedback
        showOrUpdateControlBar(
            service = service,
            statusLabel = "Scanning screen...",
            targetLang = targetLangObj,
            blockCount = 0
        )

        // Wait a brief moment so our own scanning pill isn't captured as the only text
        delay(60L)

        // 1. Primary Fast Path: Accessibility window tree traversal
        var rawBlocks = withContext(Dispatchers.Default) {
            collectVisibleTextNodesFromScreen(service)
        }

        // 2. Fallback: Silent Accessibility screenshot + ML Kit OCR (for images, comics, games, WebViews)
        if (rawBlocks.size < 2 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            showOrUpdateControlBar(
                service = service,
                statusLabel = "Running OCR on screen...",
                targetLang = targetLangObj,
                blockCount = 0
            )
            val ocrBlocks = captureScreenshotAndRunOcr(service)
            if (ocrBlocks.isNotEmpty()) {
                rawBlocks = mergeTextBlocks(rawBlocks, ocrBlocks)
            }
        }

        if (rawBlocks.isEmpty()) {
            _isTranslating.value = false
            _lastStatusBanner.value = "No readable text found on this screen"
            showOrUpdateControlBar(
                service = service,
                statusLabel = "No text found • Scroll & tap ↻",
                targetLang = targetLangObj,
                blockCount = 0
            )
            return
        }

        showOrUpdateControlBar(
            service = service,
            statusLabel = "Translating ${rawBlocks.size} items → ${targetLangObj.nativeName}...",
            targetLang = targetLangObj,
            blockCount = rawBlocks.size
        )

        val originals = rawBlocks.map { it.originalText }
        val (translatedList, engineBadge) = ScreenTranslateEngine.translateBatch(
            texts = originals,
            sourceLang = settings.sourceLang,
            targetLang = settings.targetLang,
            mode = settings.mode
        )
        activeEngineBadge = engineBadge

        val translatedBlocks = rawBlocks.mapIndexed { idx, block ->
            val trans = translatedList.getOrNull(idx)?.trim().takeUnless { it.isNullOrBlank() } ?: block.originalText
            block.copy(translatedText = trans)
        }
        currentBlocks = translatedBlocks
        showingOriginalPeek = false
        _isTranslating.value = false
        _isOverlayShowing.value = true
        _lastStatusBanner.value = "Translated ${translatedBlocks.size} blocks to ${targetLangObj.name} ($engineBadge)"

        renderTranslatedBoxesOverlay(
            service = service,
            blocks = translatedBlocks,
            opacity = settings.overlayOpacity
        )
        showOrUpdateControlBar(
            service = service,
            statusLabel = "${translatedBlocks.size} blocks • $engineBadge",
            targetLang = targetLangObj,
            blockCount = translatedBlocks.size
        )
    }

    /**
     * Cycles target language on the fly from the floating control pill (e.g. Hindi -> Tamil -> Urdu -> English)
     * and re-translates the already captured blocks in place without even re-scanning!
     */
    private fun cycleTargetLanguageInPlace(service: AccessibilityService) {
        val currentSettings = ScreenTranslateEngine.loadSettings(service)
        val cycleOrder = listOf("hi", "ta", "ur", "en", "bn", "te", "mr", "ar", "es")
        val curIdx = cycleOrder.indexOfFirst { it.equals(currentSettings.targetLang, ignoreCase = true) }
        val nextCode = cycleOrder[(curIdx + 1) % cycleOrder.size]
        val updated = ScreenTranslateEngine.updateSettings(service) { it.copy(targetLang = nextCode) }
        val nextLang = ScreenTranslateEngine.languageByCode(updated.targetLang)

        if (currentBlocks.isEmpty()) {
            triggerLiveTranslateNow(delayMs = 80L)
            return
        }

        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            _isTranslating.value = true
            showOrUpdateControlBar(
                service = service,
                statusLabel = "Switching → ${nextLang.nativeName}...",
                targetLang = nextLang,
                blockCount = currentBlocks.size
            )
            val originals = currentBlocks.map { it.originalText }
            val (translatedList, badge) = ScreenTranslateEngine.translateBatch(
                texts = originals,
                sourceLang = updated.sourceLang,
                targetLang = updated.targetLang,
                mode = updated.mode
            )
            activeEngineBadge = badge
            currentBlocks = currentBlocks.mapIndexed { idx, block ->
                block.copy(translatedText = translatedList.getOrNull(idx) ?: block.originalText)
            }
            showingOriginalPeek = false
            _isTranslating.value = false
            overlayCanvasView?.updateBlocks(currentBlocks, showOriginal = false)
            showOrUpdateControlBar(
                service = service,
                statusLabel = "${currentBlocks.size} blocks • $badge",
                targetLang = nextLang,
                blockCount = currentBlocks.size
            )
        }
    }

    private fun collectVisibleTextNodesFromScreen(service: AccessibilityService): List<CapturedScreenTextBlock> {
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val minTopPx = (24 * metrics.density).toInt() // skip top status bar clock/battery row
        val maxBottomPx = screenH - (18 * metrics.density).toInt()

        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            val windows = service.windows
            if (!windows.isNullOrEmpty()) {
                windows.forEach { win ->
                    if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION ||
                        win.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER
                    ) {
                        win.root?.let { roots.add(it) }
                    }
                }
            }
        }
        if (roots.isEmpty()) {
            runCatching { service.rootInActiveWindow?.let { roots.add(it) } }
        }

        val collected = mutableListOf<CapturedScreenTextBlock>()
        val seenKeys = HashSet<String>()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || collected.size >= 45) return
            if (!node.isVisibleToUser) return

            val rawText = node.text?.toString()?.trim().orEmpty()
            val candidateText = if (rawText.length >= 2) {
                rawText
            } else {
                ""
            }

            if (candidateText.length in 2..420 && hasTranslatableLetters(candidateText)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                val clamped = Rect(
                    rect.left.coerceIn(4, screenW - 4),
                    rect.top.coerceIn(minTopPx, maxBottomPx),
                    rect.right.coerceIn(4, screenW - 4),
                    rect.bottom.coerceIn(minTopPx, maxBottomPx)
                )
                if (clamped.width() >= (28 * metrics.density).toInt() &&
                    clamped.height() >= (13 * metrics.density).toInt() &&
                    rect.top >= minTopPx &&
                    rect.bottom <= maxBottomPx
                ) {
                    val dedupKey = "${candidateText.lowercase()}|${clamped.left / 24}|${clamped.top / 24}"
                    val overlapsSameText = collected.any { existing ->
                        existing.originalText.equals(candidateText, ignoreCase = true) &&
                            abs(existing.boundsInScreen.top - clamped.top) < 28
                    }
                    if (seenKeys.add(dedupKey) && !overlapsSameText) {
                        collected += CapturedScreenTextBlock(
                            originalText = candidateText,
                            boundsInScreen = clamped
                        )
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                traverse(child, depth + 1)
            }
        }

        roots.forEach { root -> traverse(root, 0) }
        return collected.sortedWith(compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }.thenBy { it.boundsInScreen.left })
    }

    private fun hasTranslatableLetters(text: String): Boolean {
        if (text.all { it.isDigit() || it.isWhitespace() || it in ".,:/-+%$₹@#•·|()[]" }) return false
        var letterCount = 0
        for (ch in text) {
            if (Character.isLetter(ch)) {
                letterCount++
                if (letterCount >= 2) return true
            }
        }
        return false
    }

    private suspend fun captureScreenshotAndRunOcr(service: AccessibilityService): List<CapturedScreenTextBlock> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val bitmap = suspendCancellableCoroutine<Bitmap?> { cont ->
            runCatching {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    service.mainExecutor,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            val bmp = runCatching {
                                val hwBuffer = screenshot.hardwareBuffer
                                val wrapped = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                                val soft = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                                wrapped?.recycle()
                                hwBuffer.close()
                                soft
                            }.getOrNull()
                            if (cont.isActive) cont.resume(bmp)
                        }

                        override fun onFailure(errorCode: Int) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        } ?: return emptyList()

        return try {
            val metrics = service.resources.displayMetrics
            val minTopPx = (24 * metrics.density).toInt()
            val maxBottomPx = metrics.heightPixels - (18 * metrics.density).toInt()
            val image = InputImage.fromBitmap(bitmap, 0)

            val latinBlocks = suspendCancellableCoroutine<List<CapturedScreenTextBlock>> { cont ->
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        recognizer.close()
                        val list = visionText.textBlocks.mapNotNull { tb ->
                            val box = tb.boundingBox ?: return@mapNotNull null
                            val txt = tb.text.trim().replace("\n", " ")
                            if (txt.length >= 2 && hasTranslatableLetters(txt) && box.top >= minTopPx && box.bottom <= maxBottomPx) {
                                CapturedScreenTextBlock(originalText = txt, boundsInScreen = box)
                            } else null
                        }
                        if (cont.isActive) cont.resume(list)
                    }
                    .addOnFailureListener {
                        recognizer.close()
                        if (cont.isActive) cont.resume(emptyList())
                    }
            }

            if (latinBlocks.isNotEmpty()) {
                latinBlocks.take(40)
            } else {
                // Also try Devanagari OCR recognizer if screen has Hindi/Marathi/Sanskrit script inside images
                suspendCancellableCoroutine { cont ->
                    val devRecognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
                    devRecognizer.process(image)
                        .addOnSuccessListener { visionText ->
                            devRecognizer.close()
                            val list = visionText.textBlocks.mapNotNull { tb ->
                                val box = tb.boundingBox ?: return@mapNotNull null
                                val txt = tb.text.trim().replace("\n", " ")
                                if (txt.length >= 2 && hasTranslatableLetters(txt) && box.top >= minTopPx && box.bottom <= maxBottomPx) {
                                    CapturedScreenTextBlock(originalText = txt, boundsInScreen = box)
                                } else null
                            }
                            if (cont.isActive) cont.resume(list.take(40))
                        }
                        .addOnFailureListener {
                            devRecognizer.close()
                            if (cont.isActive) cont.resume(emptyList())
                        }
                }
            }
        } finally {
            runCatching { bitmap.recycle() }
        }
    }

    private fun mergeTextBlocks(
        primary: List<CapturedScreenTextBlock>,
        secondary: List<CapturedScreenTextBlock>
    ): List<CapturedScreenTextBlock> {
        val merged = primary.toMutableList()
        secondary.forEach { cand ->
            val overlaps = merged.any { existing ->
                Rect.intersects(existing.boundsInScreen, cand.boundsInScreen)
            }
            if (!overlaps && merged.size < 45) {
                merged += cand
            }
        }
        return merged
    }

    private fun renderTranslatedBoxesOverlay(
        service: AccessibilityService,
        blocks: List<CapturedScreenTextBlock>,
        opacity: Float
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val existing = overlayCanvasView
        if (existing != null) {
            existing.updateBlocks(blocks, showOriginal = showingOriginalPeek, opacity = opacity)
            return
        }

        val canvasView = TranslatedBlocksCanvasView(
            context = service,
            initialBlocks = blocks,
            initialOpacity = opacity,
            onBlockTapped = { tapped ->
                val cm = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Translated Text", tapped.translatedText))
                Toast.makeText(
                    service,
                    "Copied: ${tapped.translatedText.take(48)}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            wm.addView(canvasView, params)
            overlayCanvasView = canvasView
            // Re-bring control bar above the canvas overlay
            controlBarView?.let { bar ->
                runCatching {
                    wm.removeViewImmediate(bar)
                    wm.addView(bar, bar.layoutParams)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOrUpdateControlBar(
        service: AccessibilityService,
        statusLabel: String,
        targetLang: ScreenTranslateLanguage,
        blockCount: Int
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density

        controlBarView?.let { existing ->
            val statusTv = existing.findViewWithTag<TextView>("status_tv")
            val langChipTv = existing.findViewWithTag<TextView>("lang_chip_tv")
            val peekChipTv = existing.findViewWithTag<TextView>("peek_chip_tv")
            statusTv?.text = statusLabel
            langChipTv?.text = "→ ${targetLang.nativeName} (${targetLang.code.uppercase()})"
            peekChipTv?.visibility = if (blockCount > 0) View.VISIBLE else View.GONE
            peekChipTv?.text = if (showingOriginalPeek) "Translated" else "Original"
            return
        }

        val barLayout = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 26 * dp
                setColor(Color.parseColor("#F211141C"))
                setStroke((1.2f * dp).toInt(), Color.parseColor("#6638BDF8"))
            }
            elevation = 12 * dp
        }

        val badgeTv = TextView(service).apply {
            text = "文A"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, (8 * dp).toInt(), 0)
        }
        barLayout.addView(badgeTv)

        val statusTv = TextView(service).apply {
            tag = "status_tv"
            text = statusLabel
            setTextColor(Color.parseColor("#E5E7EB"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            maxLines = 1
            setPadding(0, 0, (8 * dp).toInt(), 0)
        }
        barLayout.addView(statusTv)

        // Target language quick-switch chip
        val langChipTv = TextView(service).apply {
            tag = "lang_chip_tv"
            text = "→ ${targetLang.nativeName} (${targetLang.code.uppercase()})"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * dp).toInt(), (4 * dp).toInt(), (9 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#2438BDF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5538BDF8"))
            }
            setOnClickListener {
                cycleTargetLanguageInPlace(service)
            }
        }
        barLayout.addView(langChipTv)

        // Original / Translated peek toggle chip
        val peekChipTv = TextView(service).apply {
            tag = "peek_chip_tv"
            text = "Original"
            visibility = if (blockCount > 0) View.VISIBLE else View.GONE
            setTextColor(Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (6 * dp).toInt() }
            layoutParams = lp
            background = GradientDrawable().apply {
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#22FBBF24"))
            }
            setOnClickListener {
                showingOriginalPeek = !showingOriginalPeek
                text = if (showingOriginalPeek) "Translated" else "Original"
                overlayCanvasView?.updateBlocks(
                    blocks = currentBlocks,
                    showOriginal = showingOriginalPeek
                )
            }
        }
        barLayout.addView(peekChipTv)

        // Re-scan button (after scrolling)
        val rescanTv = TextView(service).apply {
            text = "↻"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (2 * dp).toInt(), (8 * dp).toInt(), (2 * dp).toInt())
            setOnClickListener {
                triggerLiveTranslateNow(delayMs = 90L)
            }
        }
        barLayout.addView(rescanTv)

        // Close button (×)
        val closeTv = TextView(service).apply {
            text = "✕"
            setTextColor(Color.parseColor("#F87171"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * dp).toInt(), (2 * dp).toInt(), (4 * dp).toInt(), (2 * dp).toInt())
            setOnClickListener {
                dismissOverlaysOnly(service)
            }
        }
        barLayout.addView(closeTv)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (44 * dp).toInt()
        }

        // Allow dragging the control pill vertically/horizontally
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        barLayout.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = params.x
                    startY = params.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        params.x = startX + dx
                        params.y = (startY + dy).coerceIn((28 * dp).toInt(), service.resources.displayMetrics.heightPixels - (80 * dp).toInt())
                        runCatching { wm.updateViewLayout(v, params) }
                        true
                    } else false
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(barLayout, params)
            controlBarView = barLayout
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingBubbleIfNeeded(service: AccessibilityService) {
        if (floatingBubbleView != null) return
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density

        val bubble = TextView(service).apply {
            text = "文A"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding((11 * dp).toInt(), (9 * dp).toInt(), (11 * dp).toInt(), (9 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E6141824"))
                setStroke((1.5f * dp).toInt(), Color.parseColor("#34D399"))
            }
            elevation = 10 * dp
        }

        val params = WindowManager.LayoutParams(
            (46 * dp).toInt(),
            (46 * dp).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10 * dp).toInt()
            y = (service.resources.displayMetrics.heightPixels * 0.42f).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false

        bubble.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = params.x
                    startY = params.y
                    dragged = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downRawX - ev.rawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        dragged = true
                        params.x = (startX + dx).coerceAtLeast(0)
                        params.y = (startY + dy).coerceIn((40 * dp).toInt(), service.resources.displayMetrics.heightPixels - (90 * dp).toInt())
                        runCatching { wm.updateViewLayout(v, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        if (_isOverlayShowing.value) {
                            dismissOverlaysOnly(service)
                        } else {
                            triggerLiveTranslateNow(delayMs = 90L)
                        }
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(bubble, params)
            floatingBubbleView = bubble
        }
    }

    private fun removeFloatingBubble(context: Context) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        floatingBubbleView?.let { v ->
            runCatching { wm.removeViewImmediate(v) }
        }
        floatingBubbleView = null
    }
}

/**
 * Custom full-screen overlay view that draws translated text badges directly over each original text block's
 * screen coordinates (`Rect`), with tap-to-copy on any block and pass-through/close on empty background tap.
 */
@SuppressLint("ViewConstructor")
private class TranslatedBlocksCanvasView(
    context: Context,
    initialBlocks: List<CapturedScreenTextBlock>,
    initialOpacity: Float,
    private val onBlockTapped: (CapturedScreenTextBlock) -> Unit
) : View(context) {

    private var blocks: List<CapturedScreenTextBlock> = initialBlocks
    private var showOriginal: Boolean = false
    private var boxOpacity: Float = initialOpacity.coerceIn(0.65f, 1.0f)

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dp
        color = Color.parseColor("#5538BDF8")
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F9FAFB")
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }

    fun updateBlocks(
        blocks: List<CapturedScreenTextBlock>,
        showOriginal: Boolean,
        opacity: Float = boxOpacity
    ) {
        this.blocks = blocks
        this.showOriginal = showOriginal
        this.boxOpacity = opacity.coerceIn(0.65f, 1.0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (showOriginal) {
            // In Original Peek mode, draw only a subtle outline around detected regions so original text is 100% visible
            boxStrokePaint.color = Color.parseColor("#55FBBF24")
            for (block in blocks) {
                val r = RectF(block.boundsInScreen)
                canvas.drawRoundRect(r, 6 * dp, 6 * dp, boxStrokePaint)
            }
            return
        }

        val alphaInt = (boxOpacity * 242).toInt().coerceIn(165, 250)
        boxFillPaint.color = Color.argb(alphaInt, 14, 17, 24)
        boxStrokePaint.color = Color.parseColor("#5038BDF8")

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        for (block in blocks) {
            val textToDraw = block.translatedText.ifBlank { block.originalText }
            val padH = 5f * dp
            val padV = 3f * dp
            val rawLeft = (block.boundsInScreen.left - offsetX - padH).coerceAtLeast(4f * dp)
            val rawTop = (block.boundsInScreen.top - offsetY - padV).coerceAtLeast(4f * dp)
            val rawRight = (block.boundsInScreen.right - offsetX + padH).coerceAtMost(width - 4f * dp)
            val minWidth = min(width - rawLeft - 4f * dp, max(block.boundsInScreen.width().toFloat() + padH * 2, 72f * dp))
            val right = max(rawRight, rawLeft + minWidth)
            val availTextWidth = (right - rawLeft - padH * 2).toInt().coerceAtLeast((48 * dp).toInt())

            val boxHeight = block.boundsInScreen.height().toFloat()
            val chosenSp = when {
                boxHeight < 22 * dp -> 11.5f
                boxHeight < 34 * dp -> 13f
                boxHeight < 52 * dp -> 14.5f
                else -> 15.5f
            }
            textPaint.textSize = chosenSp * sp

            val staticLayout = StaticLayout.Builder
                .obtain(textToDraw, 0, textToDraw.length, textPaint, availTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setIncludePad(false)
                .setMaxLines(6)
                .build()

            val neededHeight = staticLayout.height + padV * 2
            val bottom = max(block.boundsInScreen.bottom - offsetY + padV, rawTop + neededHeight)

            val drawRect = RectF(rawLeft, rawTop, right, bottom)
            canvas.drawRoundRect(drawRect, 8 * dp, 8 * dp, boxFillPaint)
            canvas.drawRoundRect(drawRect, 8 * dp, 8 * dp, boxStrokePaint)

            canvas.save()
            canvas.translate(rawLeft + padH, rawTop + padV)
            staticLayout.draw(canvas)
            canvas.restore()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val loc = IntArray(2)
            getLocationOnScreen(loc)
            val screenX = (event.x + loc[0]).toInt()
            val screenY = (event.y + loc[1]).toInt()
            val hit = blocks.firstOrNull { it.boundsInScreen.contains(screenX, screenY) }
            if (hit != null) {
                onBlockTapped(hit)
                return true
            }
        }
        return true
    }
}
