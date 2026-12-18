package com.example.feature.tools.screentranslate

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.feature.tools.system.DroidHubAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CapturedScreenTextBlock(
    val originalText: String,
    val boundsInScreen: Rect,
    val translatedText: String = originalText,
    val confidence: Float = 100f
)

private data class ActiveAppWindowContext(
    val packageName: String,
    val rootNode: AccessibilityNodeInfo,
    val safeContentRect: Rect,
    val excludedRects: List<Rect>
)

private data class AccessibilityScrapeResult(
    val blocks: List<CapturedScreenTextBlock>,
    val substantialBlockCount: Int,
    val hasLargeMediaOrImageContainer: Boolean,
    val mediaRects: List<Rect> = emptyList()
)

private data class CroppedAreaSessionCache(
    val croppedBitmap: Bitmap,
    val cropRect: Rect,
    val safeContentRect: Rect,
    val excludedRects: List<Rect>,
    val packageName: String?,
    val accessibilityBlocksInRect: List<CapturedScreenTextBlock>,
    val hasImageInsideRect: Boolean,
    val pageContextScript: OcrSourceScript?,
    val lastEngineBadge: String = "Offline",
    val lastOriginalCombined: String = "",
    val lastTranslatedCombined: String = ""
)

/**
 * BroadcastReceiver for the 1-tap "Stop" action in the ongoing "Screen Translate active" notification.
 */
class ScreenTranslateStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        ScreenTranslateOverlayController.stopAndClearAll(context)
    }

    companion object {
        const val ACTION_STOP_SCREEN_TRANSLATE = "com.example.feature.tools.screentranslate.ACTION_STOP_TRANSLATE"
    }
}

/**
 * Google Lens–style in-place Live Screen Translate controller using a strict MULTI-WINDOW passthrough architecture:
 *
 * - **Window A (`translationOverlayView`):**
 *   Full-screen `MATCH_PARENT` x `MATCH_PARENT`, `TYPE_ACCESSIBILITY_OVERLAY`, `PixelFormat.TRANSLUCENT`,
 *   flags `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN` (ZERO touch listeners).
 *   Draws individual near-solid obsidian cards (`#F5141822`) strictly over each detected text block.
 *
 * - **Window B1 (`topStatusPillView`):**
 *   `WRAP_CONTENT` floating top capsule (`Gravity.TOP or Gravity.CENTER_HORIZONTAL`) with an overlapping
 *   emerald engine pill (`Lens AI`, `Online OCR`, or `Offline`), block count + `UR → EN` badge, **`Hide`**, **`Re-scan`**, **`×`**.
 *
 * - **Window B2 (`bottomActionPillView`):**
 *   `WRAP_CONTENT` floating bottom capsule (`Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL`) above the nav bar
 *   with **`Mark New`**, **`Copy`**, and **`×`**.
 */
object ScreenTranslateOverlayController {

    private const val NOTIFICATION_CHANNEL_ID = "screen_translate_active_channel"
    private const val NOTIFICATION_ID = 7409
    private const val SCAN_TIMEOUT_MS = 10_000L

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Main.immediate + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    )
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeScanJob: Job? = null

    // Window A: strictly touch-passthrough full-screen per-block translation canvas (FLAG_NOT_TOUCHABLE)
    private var translationOverlayView: TouchPassthroughTranslationCanvasView? = null

    // Window B1: top floating status & control capsule
    private var topStatusPillView: TopLensStatusPillView? = null

    // Window B2: bottom floating action pill (Mark New, Copy, ×)
    private var bottomActionPillView: BottomLensActionPillView? = null

    // Non-blocking error card when 0 readable text blocks are found
    private var areaErrorCardView: AreaNoTextErrorCardView? = null

    // Interactive drag-to-mark selector overlay (removed immediately before screenshot)
    private var areaSelectorView: AreaSelectorOverlayView? = null

    // Optional clean detail popup
    private var expandPopupView: ExpandTranslationDetailView? = null

    // Optional tiny edge bubble
    private var floatingBubbleView: View? = null

    private var screenOffReceiver: BroadcastReceiver? = null

    private val _isOverlayShowing = MutableStateFlow(false)
    val isOverlayShowing: StateFlow<Boolean> = _isOverlayShowing.asStateFlow()

    private val _isTranslating = MutableStateFlow(false)
    val isTranslating: StateFlow<Boolean> = _isTranslating.asStateFlow()

    private val _lastStatusBanner = MutableStateFlow("Ready to translate any app screen or photo in place")
    val lastStatusBanner: StateFlow<String> = _lastStatusBanner.asStateFlow()

    private var currentBlocks: List<CapturedScreenTextBlock> = emptyList()
    private var activeSelectedAreaRect: Rect? = null
    private var activeSafeContentRect: Rect? = null
    private var cachedAreaSession: CroppedAreaSessionCache? = null
    private var labelsHidden: Boolean = false
    private var activeEngineBadge: String = "Offline"
    private var activeDetectedSourceCode: String? = null
    @Volatile private var activeTranslatedPackage: String? = null

    fun isOverlayActive(): Boolean {
        return _isOverlayShowing.value ||
            _isTranslating.value ||
            translationOverlayView != null ||
            topStatusPillView != null ||
            bottomActionPillView != null ||
            areaErrorCardView != null ||
            areaSelectorView != null ||
            expandPopupView != null
    }

    fun triggerLiveTranslateFromTile(): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        if (isOverlayActive()) {
            stopAndClearAll(service)
            return true
        }
        val settings = ScreenTranslateEngine.loadSettings(service)
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                removeAllOverlayWindowsImmediate(service)
                clearCroppedSessionCache()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                    }
                    delay(300L)
                } else {
                    delay(220L)
                }
                if (settings.defaultTriggerMode == ScreenTranslateTriggerMode.SELECT_AREA) {
                    openAreaSelectorOverlay(service)
                } else {
                    scanAndTranslateCurrentScreen(service, forceFullImageOcr = false)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
        return true
    }

    fun triggerBasedOnDefaultMode(
        delayMs: Long = 90L,
        forceFullScreen: Boolean = false
    ): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        if (isOverlayActive()) {
            stopAndClearAll(service)
            return true
        }
        val settings = ScreenTranslateEngine.loadSettings(service)
        if (!forceFullScreen && settings.defaultTriggerMode == ScreenTranslateTriggerMode.SELECT_AREA) {
            activeScanJob?.cancel()
            activeScanJob = scope.launch {
                try {
                    if (delayMs > 0L) delay(delayMs)
                    openAreaSelectorOverlay(service)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    stopAndClearAll(service)
                }
            }
            return true
        }
        return triggerLiveTranslateNow(delayMs = delayMs, forceFullImageOcr = true)
    }

    fun triggerLiveTranslateNow(
        delayMs: Long = 120L,
        forceFullImageOcr: Boolean = false
    ): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                if (delayMs > 0L) delay(delayMs)
                scanAndTranslateCurrentScreen(service, forceFullImageOcr = forceFullImageOcr)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
        return true
    }

    fun stopAndClearAll(context: Context? = DroidHubAccessibilityService.getActiveInstance()) {
        activeScanJob?.cancel()
        activeScanJob = null
        activeTranslatedPackage = null
        activeSelectedAreaRect = null
        activeSafeContentRect = null
        currentBlocks = emptyList()
        labelsHidden = false
        _isTranslating.value = false
        _isOverlayShowing.value = false
        _lastStatusBanner.value = "Screen translation stopped"
        clearCroppedSessionCache()

        val ctx = context ?: DroidHubAccessibilityService.getActiveInstance()
        if (ctx != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                removeAllOverlayWindowsImmediate(ctx)
                if (ScreenTranslateEngine.loadSettings(ctx).floatingBubbleEnabled) {
                    floatingBubbleView?.visibility = View.VISIBLE
                }
            } else {
                mainHandler.post {
                    removeAllOverlayWindowsImmediate(ctx)
                    if (ScreenTranslateEngine.loadSettings(ctx).floatingBubbleEnabled) {
                        floatingBubbleView?.visibility = View.VISIBLE
                    }
                }
            }
            cancelActiveTranslateNotification(ctx)
            requestTileStateRefresh(ctx)
        }
    }

    fun dismissAllOverlays() {
        stopAndClearAll(DroidHubAccessibilityService.getActiveInstance())
    }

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
        ScreenTranslateOcrManager.refreshInstalledTessPacks(service)
        scope.launch {
            ScreenTranslateEngine.loadLensAiSettings(service)
            ScreenTranslateEngine.refreshDownloadedModels()
            ScreenTranslateOcrManager.preDownloadCoreTessPacks(service)
        }
        registerScreenOffReceiver(service)
        syncFloatingBubble(service)
        requestTileStateRefresh(service)
    }

    fun onServiceInterrupted(service: AccessibilityService) {
        stopAndClearAll(service)
    }

    fun onServiceDestroyed(service: AccessibilityService) {
        unregisterScreenOffReceiver(service)
        stopAndClearAll(service)
        mainHandler.post {
            removeFloatingBubble(service)
        }
    }

    fun onAccessibilityEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        if (event == null) return
        if (!isOverlayActive()) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty()) return

        val ignoredPackages = getIgnoredPackages(service)
        if (pkg in ignoredPackages) return

        val trackedPkg = activeTranslatedPackage
        if (!trackedPkg.isNullOrBlank() && !pkg.equals(trackedPkg, ignoreCase = true)) {
            val currentTopAppPkg = findCurrentActiveAppPackage(service, ignoredPackages)
            if (currentTopAppPkg != null && !currentTopAppPkg.equals(trackedPkg, ignoreCase = true)) {
                stopAndClearAll(service)
            }
        }
    }

    private fun registerScreenOffReceiver(service: AccessibilityService) {
        unregisterScreenOffReceiver(service)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                    stopAndClearAll(service)
                }
            }
        }
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                service.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                service.registerReceiver(receiver, filter)
            }
            screenOffReceiver = receiver
        }
    }

    private fun unregisterScreenOffReceiver(service: AccessibilityService) {
        val receiver = screenOffReceiver ?: return
        screenOffReceiver = null
        runCatching { service.unregisterReceiver(receiver) }
    }

    private fun clearCroppedSessionCache() {
        val cache = cachedAreaSession ?: return
        cachedAreaSession = null
        runCatching {
            if (!cache.croppedBitmap.isRecycled) {
                cache.croppedBitmap.recycle()
            }
        }
    }

    private fun removeAreaSelectorImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        areaSelectorView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        areaSelectorView = null
    }

    private fun removeExpandPopupImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        expandPopupView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        expandPopupView = null
    }

    private fun removeErrorCardImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        areaErrorCardView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        areaErrorCardView = null
    }

    private fun removeAllOverlayWindowsImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        removeAreaSelectorImmediate(context)
        removeExpandPopupImmediate(context)
        removeErrorCardImmediate(context)

        translationOverlayView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        translationOverlayView = null

        topStatusPillView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        topStatusPillView = null

        bottomActionPillView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        bottomActionPillView = null

        labelsHidden = false
        _isOverlayShowing.value = false
    }

    /**
     * Opens the clean `#68000000` drag-to-mark scrim over the active screen.
     */
    private suspend fun openAreaSelectorOverlay(service: AccessibilityService) {
        removeAllOverlayWindowsImmediate(service)
        clearCroppedSessionCache()
        activeSelectedAreaRect = null
        activeDetectedSourceCode = null

        var activeAppContext = resolveActiveAppWindowAndSafeBounds(service)
        if (activeAppContext == null) {
            delay(110L)
            activeAppContext = resolveActiveAppWindowAndSafeBounds(service)
        }

        val metrics = service.resources.displayMetrics
        val dp = metrics.density
        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)
        val safeBounds = activeAppContext?.safeContentRect ?: Rect(
            0,
            statusBarInsetPx,
            metrics.widthPixels,
            (metrics.heightPixels - navBarInsetPx).coerceAtLeast(statusBarInsetPx + (120 * dp).toInt())
        )
        activeSafeContentRect = safeBounds
        activeTranslatedPackage = activeAppContext?.packageName

        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val settings = ScreenTranslateEngine.loadSettings(service)
        val targetLang = ScreenTranslateEngine.languageByCode(settings.targetLang)

        floatingBubbleView?.visibility = View.INVISIBLE

        val selectorView = AreaSelectorOverlayView(
            context = service,
            safeBounds = safeBounds,
            statusBarInsetPx = statusBarInsetPx,
            navBarInsetPx = navBarInsetPx,
            onAutoTranslateArea = { chosenRect ->
                launchTranslateSelectedArea(service, chosenRect)
            },
            onFullScreenFallback = {
                removeAreaSelectorImmediate(service)
                if (ScreenTranslateEngine.loadSettings(service).floatingBubbleEnabled) {
                    floatingBubbleView?.visibility = View.VISIBLE
                }
                triggerLiveTranslateNow(delayMs = 70L, forceFullImageOcr = true)
            },
            onCancel = {
                stopAndClearAll(service)
            }
        )

        val selectorParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            wm.addView(selectorView, selectorParams)
            areaSelectorView = selectorView
            _isOverlayShowing.value = true
            _lastStatusBanner.value = "Drag over any text or image — auto-translates on release"
            postActiveTranslateNotification(service, targetLang)
            requestTileStateRefresh(service)
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    private fun launchTranslateSelectedArea(service: AccessibilityService, rawSelectedRect: Rect) {
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                // Immediately remove selector overlay and wait 70ms for clean frame
                removeAreaSelectorImmediate(service)
                if (ScreenTranslateEngine.loadSettings(service).floatingBubbleEnabled) {
                    floatingBubbleView?.visibility = View.VISIBLE
                }
                delay(70L)
                scanAndTranslateSelectedArea(service, rawSelectedRect)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
    }

    private suspend fun scanAndTranslateSelectedArea(
        service: AccessibilityService,
        rawSelectedRect: Rect
    ) {
        _isTranslating.value = true
        activeDetectedSourceCode = null
        clearCroppedSessionCache()
        removeExpandPopupImmediate(service)
        removeErrorCardImmediate(service)

        val settings = ScreenTranslateEngine.loadSettings(service)
        val lensSettings = ScreenTranslateEngine.loadLensAiSettings(service)
        val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
        val metrics = service.resources.displayMetrics
        val dp = metrics.density

        val activeAppContext = resolveActiveAppWindowAndSafeBounds(service)
        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)
        val safeContentRect = activeAppContext?.safeContentRect ?: Rect(
            0,
            statusBarInsetPx,
            metrics.widthPixels,
            (metrics.heightPixels - navBarInsetPx).coerceAtLeast(statusBarInsetPx + (100 * dp).toInt())
        )
        val excludedRects = activeAppContext?.excludedRects ?: listOfNotNull(
            if (statusBarInsetPx > 0) Rect(0, 0, metrics.widthPixels, statusBarInsetPx) else null,
            if (navBarInsetPx > 0) Rect(0, metrics.heightPixels - navBarInsetPx, metrics.widthPixels, metrics.heightPixels) else null
        )
        activeSafeContentRect = safeContentRect
        activeTranslatedPackage = activeAppContext?.packageName

        val clampedRect = Rect(
            rawSelectedRect.left.coerceIn(safeContentRect.left, (safeContentRect.right - (48 * dp).toInt()).coerceAtLeast(safeContentRect.left)),
            rawSelectedRect.top.coerceIn(safeContentRect.top, (safeContentRect.bottom - (28 * dp).toInt()).coerceAtLeast(safeContentRect.top)),
            rawSelectedRect.right.coerceIn((rawSelectedRect.left + (48 * dp).toInt()).coerceAtMost(safeContentRect.right), safeContentRect.right),
            rawSelectedRect.bottom.coerceIn((rawSelectedRect.top + (28 * dp).toInt()).coerceAtMost(safeContentRect.bottom), safeContentRect.bottom)
        )
        activeSelectedAreaRect = Rect(clampedRect)
        _lastStatusBanner.value = "Scanning selected area..."
        postActiveTranslateNotification(service, targetLangObj)
        requestTileStateRefresh(service)

        try {
            withTimeout(SCAN_TIMEOUT_MS) {
                // Tier 1: Inspect ONLY Accessibility nodes strictly inside clampedRect
                val a11yScrape = if (activeAppContext != null) {
                    withContext(Dispatchers.Default) {
                        collectVisibleTextNodesFromActiveApp(service, activeAppContext)
                    }
                } else {
                    AccessibilityScrapeResult(emptyList(), 0, false, emptyList())
                }

                val blocksInSelectedRect = a11yScrape.blocks.filter { block ->
                    isNodeMostlyInsideRect(block.boundsInScreen, clampedRect)
                }
                val pageContextScript = if (blocksInSelectedRect.isNotEmpty()) {
                    ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
                        texts = blocksInSelectedRect.map { it.originalText },
                        targetLang = settings.targetLang
                    )
                } else null

                val selectedAreaPx = (clampedRect.width().toLong() * clampedRect.height().toLong()).coerceAtLeast(1L)
                val hasImageInsideRect = a11yScrape.mediaRects.any { mediaRect ->
                    val interLeft = max(mediaRect.left, clampedRect.left)
                    val interTop = max(mediaRect.top, clampedRect.top)
                    val interRight = min(mediaRect.right, clampedRect.right)
                    val interBottom = min(mediaRect.bottom, clampedRect.bottom)
                    if (interRight <= interLeft || interBottom <= interTop) false
                    else {
                        val interArea = (interRight - interLeft).toLong() * (interBottom - interTop).toLong()
                        interArea >= (selectedAreaPx * 20L) / 100L
                    }
                }

                // Pure local Accessibility text fast path (zero screenshot needed when pure app text & no overlapping photo)
                val hasSubstantialA11yInRect = blocksInSelectedRect.any { it.originalText.length >= 6 }
                if (!hasImageInsideRect && hasSubstantialA11yInRect && settings.ocrSourceScript == OcrSourceScript.AUTO) {
                    val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                    val session = CroppedAreaSessionCache(
                        croppedBitmap = dummy,
                        cropRect = Rect(clampedRect),
                        safeContentRect = safeContentRect,
                        excludedRects = excludedRects,
                        packageName = activeAppContext?.packageName,
                        accessibilityBlocksInRect = blocksInSelectedRect,
                        hasImageInsideRect = false,
                        pageContextScript = pageContextScript
                    )
                    cachedAreaSession = session
                    runThreeTierTranslationOnCachedArea(
                        service = service,
                        session = session,
                        skipScreenshotUseA11yOnly = true
                    )
                    return@withTimeout
                }

                // Capture clean screenshot BEFORE showing Window A scanning animation
                val croppedBitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    captureCroppedRegionBitmap(service, clampedRect)
                } else null

                val isOnline = ScreenTranslateOcrManager.isNetworkAvailable(service)
                val initialEngineBadge = when {
                    lensSettings.hasGeminiKey && isOnline -> "Lens AI"
                    isOnline -> "Online OCR"
                    else -> "Offline"
                }

                // Show pulsing cyan scanning border on Window A + Window B1 status pill
                renderPassthroughTranslationCanvasWindowA(
                    service = service,
                    blocks = emptyList(),
                    safeContentRect = safeContentRect,
                    opacity = settings.overlayOpacity,
                    focusedAreaRect = clampedRect,
                    isScanning = true
                )
                showOrUpdateTopStatusPillWindowB1(
                    service = service,
                    engineBadge = initialEngineBadge,
                    blockCountText = "Scanning…",
                    sourceCode = "AUTO",
                    targetLang = targetLangObj,
                    isScanning = true
                )

                if (croppedBitmap == null) {
                    if (blocksInSelectedRect.isNotEmpty()) {
                        val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                        val session = CroppedAreaSessionCache(
                            croppedBitmap = dummy,
                            cropRect = Rect(clampedRect),
                            safeContentRect = safeContentRect,
                            excludedRects = excludedRects,
                            packageName = activeAppContext?.packageName,
                            accessibilityBlocksInRect = blocksInSelectedRect,
                            hasImageInsideRect = false,
                            pageContextScript = pageContextScript
                        )
                        cachedAreaSession = session
                        runThreeTierTranslationOnCachedArea(service, session, skipScreenshotUseA11yOnly = true)
                    } else {
                        showAreaErrorState(
                            service = service,
                            areaRect = clampedRect,
                            message = "Screen capture failed — tap Retry"
                        )
                    }
                    return@withTimeout
                }

                val session = CroppedAreaSessionCache(
                    croppedBitmap = croppedBitmap,
                    cropRect = Rect(clampedRect),
                    safeContentRect = safeContentRect,
                    excludedRects = excludedRects,
                    packageName = activeAppContext?.packageName,
                    accessibilityBlocksInRect = blocksInSelectedRect,
                    hasImageInsideRect = hasImageInsideRect,
                    pageContextScript = pageContextScript
                )
                cachedAreaSession = session
                runThreeTierTranslationOnCachedArea(service, session, skipScreenshotUseA11yOnly = false)
            }
        } catch (_: TimeoutCancellationException) {
            showAreaErrorState(
                service = service,
                areaRect = clampedRect,
                message = "Scan timed out — tap Retry"
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            showAreaErrorState(
                service = service,
                areaRect = clampedRect,
                message = "No readable text found"
            )
        }
    }

    private suspend fun runThreeTierTranslationOnCachedArea(
        service: AccessibilityService,
        session: CroppedAreaSessionCache,
        skipScreenshotUseA11yOnly: Boolean
    ) {
        val settings = ScreenTranslateEngine.loadSettings(service)
        val lensSettings = ScreenTranslateEngine.loadLensAiSettings(service)
        val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
        val isOnline = ScreenTranslateOcrManager.isNetworkAvailable(service)

        var resolvedBlocks: List<CapturedScreenTextBlock> = emptyList()
        var resolvedSourceCode = "AUTO"
        var resolvedEngineLabel = "Offline"
        var lastErrorHint: String? = null

        // TIER 1: Pure Accessibility text inside selectedRect (when no image/photo or screenshot unavailable)
        if (skipScreenshotUseA11yOnly && session.accessibilityBlocksInRect.isNotEmpty()) {
            val foreignA11y = withContext(Dispatchers.Default) {
                session.accessibilityBlocksInRect.filterNot { block ->
                    ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(block.originalText, settings.targetLang)
                }
            }
            if (foreignA11y.isNotEmpty()) {
                val hintCode = session.pageContextScript?.languageCodeHint()
                val effSrc = when {
                    !settings.sourceLang.equals("auto", ignoreCase = true) -> settings.sourceLang
                    hintCode != null && !hintCode.equals(settings.targetLang, ignoreCase = true) -> hintCode
                    else -> "auto"
                }
                val batch = ScreenTranslateEngine.translateBatchDetailed(
                    texts = foreignA11y.map { it.originalText },
                    sourceLang = effSrc,
                    targetLang = settings.targetLang,
                    mode = settings.mode
                )
                resolvedBlocks = foreignA11y.mapIndexedNotNull { idx, blk ->
                    val tr = batch.translatedTexts.getOrNull(idx)?.trim().orEmpty()
                    if (tr.isEmpty() || tr.equals(blk.originalText.trim(), ignoreCase = true)) null
                    else blk.copy(translatedText = tr)
                }
                resolvedSourceCode = (batch.detectedSourceLangCode ?: hintCode ?: "AUTO").uppercase()
                resolvedEngineLabel = if (batch.engineBadge.startsWith("Offline")) "Offline" else "Online OCR"
            }
        }

        // TIER 2: Built-in "Lens AI" Vision (Gemini 2.5 Flash multimodal JSON with normalized box_2d)
        if (resolvedBlocks.isEmpty() && !skipScreenshotUseA11yOnly && !session.croppedBitmap.isRecycled &&
            lensSettings.hasGeminiKey && isOnline
        ) {
            showOrUpdateTopStatusPillWindowB1(
                service = service,
                engineBadge = "Lens AI",
                blockCountText = "Reading image…",
                sourceCode = "AUTO",
                targetLang = targetLangObj,
                isScanning = true
            )
            val lensOutcome = ScreenTranslateEngine.translateCroppedImageWithGeminiVision(
                bitmap = session.croppedBitmap,
                selectedRect = session.cropRect,
                targetLangCode = targetLangObj.code,
                targetLangName = targetLangObj.name,
                apiKey = lensSettings.geminiApiKey
            )
            if (lensOutcome.blocks.isNotEmpty()) {
                resolvedBlocks = lensOutcome.blocks
                resolvedSourceCode = lensOutcome.detectedSourceLangCode ?: "AUTO"
                resolvedEngineLabel = "Lens AI"
            } else {
                lastErrorHint = lensOutcome.errorMessage
            }
        }

        // TIER 3A: Keyless Online OCR (`OCR.space Engine 3`) + Translation
        if (resolvedBlocks.isEmpty() && !skipScreenshotUseA11yOnly && !session.croppedBitmap.isRecycled && isOnline) {
            showOrUpdateTopStatusPillWindowB1(
                service = service,
                engineBadge = "Online OCR",
                blockCountText = "Reading text…",
                sourceCode = "AUTO",
                targetLang = targetLangObj,
                isScanning = true
            )
            val ocrSpaceOutcome = ScreenTranslateEngine.recognizeCroppedImageWithOcrSpaceEngine3(
                bitmap = session.croppedBitmap,
                selectedRect = session.cropRect,
                ocrSpaceApiKey = lensSettings.ocrSpaceApiKey
            )
            val foreignOnlineOcr = withContext(Dispatchers.Default) {
                ocrSpaceOutcome.blocks.filterNot { block ->
                    ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(block.originalText, settings.targetLang)
                }
            }
            if (foreignOnlineOcr.isNotEmpty()) {
                val batch = ScreenTranslateEngine.translateBatchDetailed(
                    texts = foreignOnlineOcr.map { it.originalText },
                    sourceLang = if (settings.sourceLang.equals("auto", ignoreCase = true)) "auto" else settings.sourceLang,
                    targetLang = settings.targetLang,
                    mode = if (settings.mode == ScreenTranslateMode.OFFLINE_ONLY) ScreenTranslateMode.AUTO else settings.mode
                )
                resolvedBlocks = foreignOnlineOcr.mapIndexedNotNull { idx, blk ->
                    val tr = batch.translatedTexts.getOrNull(idx)?.trim().orEmpty()
                    if (tr.isEmpty() || tr.equals(blk.originalText.trim(), ignoreCase = true)) null
                    else blk.copy(translatedText = tr)
                }
                val detectedHint = ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
                    texts = foreignOnlineOcr.map { it.originalText },
                    targetLang = settings.targetLang
                )?.languageCodeHint()
                resolvedSourceCode = (batch.detectedSourceLangCode ?: detectedHint ?: "AUTO").uppercase()
                resolvedEngineLabel = "Online OCR"
            } else if (ocrSpaceOutcome.errorMessage != null) {
                lastErrorHint = ocrSpaceOutcome.errorMessage
            }
        }

        // TIER 3B: Flower-Filtered Offline OCR Fallback (HSV flower suppression + ML Kit + Tess 25f confidence)
        if (resolvedBlocks.isEmpty() && !skipScreenshotUseA11yOnly && !session.croppedBitmap.isRecycled) {
            showOrUpdateTopStatusPillWindowB1(
                service = service,
                engineBadge = "Offline",
                blockCountText = "Local OCR…",
                sourceCode = "AUTO",
                targetLang = targetLangObj,
                isScanning = true
            )
            val configuredScript = settings.ocrSourceScript
            val localOcrRes = ScreenTranslateOcrManager.runMultiScriptImageOcr(
                context = service,
                croppedBitmap = session.croppedBitmap,
                cropLeft = session.cropRect.left,
                cropTop = session.cropRect.top,
                safeContentRect = session.cropRect,
                ocrScript = configuredScript,
                sourceLang = settings.sourceLang,
                pageScriptHint = session.pageContextScript,
                isFocusedCrop = true,
                onStageStatus = { stageStatus ->
                    withContext(Dispatchers.Main.immediate) {
                        showOrUpdateTopStatusPillWindowB1(
                            service = service,
                            engineBadge = "Offline",
                            blockCountText = stageStatus,
                            sourceCode = "AUTO",
                            targetLang = targetLangObj,
                            isScanning = true
                        )
                    }
                }
            )
            if (localOcrRes.ocrErrorStatus != null) {
                lastErrorHint = localOcrRes.ocrErrorStatus
            }
            val mergedRaw = if (localOcrRes.blocks.isNotEmpty()) {
                mergeTextBlocksWithIoU(localOcrRes.blocks, session.accessibilityBlocksInRect)
            } else {
                session.accessibilityBlocksInRect
            }
            val foreignLocal = withContext(Dispatchers.Default) {
                mergedRaw.filterNot { block ->
                    ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(block.originalText, settings.targetLang)
                }
            }
            if (foreignLocal.isNotEmpty()) {
                val hintLang = localOcrRes.detectedLangCode
                    ?: (if (configuredScript != OcrSourceScript.AUTO) configuredScript else localOcrRes.detectedContextScript)?.languageCodeHint()
                val effSrc = when {
                    !settings.sourceLang.equals("auto", ignoreCase = true) -> settings.sourceLang
                    !hintLang.isNullOrBlank() && !hintLang.equals(settings.targetLang, ignoreCase = true) -> hintLang
                    else -> "auto"
                }
                val batch = ScreenTranslateEngine.translateBatchDetailed(
                    texts = foreignLocal.map { it.originalText },
                    sourceLang = effSrc,
                    targetLang = settings.targetLang,
                    mode = settings.mode
                )
                resolvedBlocks = foreignLocal.mapIndexedNotNull { idx, blk ->
                    val tr = batch.translatedTexts.getOrNull(idx)?.trim().orEmpty()
                    if (tr.isEmpty() || tr.equals(blk.originalText.trim(), ignoreCase = true)) null
                    else blk.copy(translatedText = tr)
                }
                resolvedSourceCode = (batch.detectedSourceLangCode ?: hintLang ?: "AUTO").uppercase()
                resolvedEngineLabel = "Offline"
            }
        }

        if (resolvedBlocks.isEmpty()) {
            val message = when {
                !lastErrorHint.isNullOrBlank() && !isOnline -> lastErrorHint
                else -> "No readable text found"
            }
            showAreaErrorState(
                service = service,
                areaRect = session.cropRect,
                message = message
            )
            return
        }

        val orderedBlocks = resolvedBlocks.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )

        currentBlocks = orderedBlocks
        labelsHidden = false
        activeEngineBadge = resolvedEngineLabel
        activeDetectedSourceCode = resolvedSourceCode
        _isTranslating.value = false
        _isOverlayShowing.value = true

        val originalCombined = orderedBlocks.joinToString("\n") { it.originalText.trim() }
        val translatedCombined = orderedBlocks.joinToString("\n") { it.translatedText.trim() }
        cachedAreaSession = session.copy(
            lastEngineBadge = resolvedEngineLabel,
            lastOriginalCombined = originalCombined,
            lastTranslatedCombined = translatedCombined
        )

        val blockCountLabel = if (orderedBlocks.size == 1) "1 block" else "${orderedBlocks.size} blocks"
        _lastStatusBanner.value = "$blockCountLabel translated ($resolvedSourceCode → ${targetLangObj.code.uppercase()}) • $resolvedEngineLabel"

        // Window A: individual per-block dark cards ONLY over text bounds (flowers/artwork stay untouched!)
        renderPassthroughTranslationCanvasWindowA(
            service = service,
            blocks = orderedBlocks,
            safeContentRect = session.safeContentRect,
            opacity = settings.overlayOpacity,
            focusedAreaRect = null,
            isScanning = false
        )

        // Window B1: top floating capsule with overlapping emerald engine badge
        showOrUpdateTopStatusPillWindowB1(
            service = service,
            engineBadge = resolvedEngineLabel,
            blockCountText = blockCountLabel,
            sourceCode = resolvedSourceCode,
            targetLang = targetLangObj,
            isScanning = false
        )

        // Window B2: bottom compact pill [Mark New] [Copy] [×]
        showBottomActionPillWindowB2(service = service)

        postActiveTranslateNotification(service, targetLangObj)
        requestTileStateRefresh(service)
    }

    private fun showAreaErrorState(
        service: AccessibilityService,
        areaRect: Rect,
        message: String
    ) {
        _isTranslating.value = false
        _isOverlayShowing.value = true
        currentBlocks = emptyList()

        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        translationOverlayView?.let { runCatching { wm?.removeViewImmediate(it) } }
        translationOverlayView = null
        topStatusPillView?.let { runCatching { wm?.removeViewImmediate(it) } }
        topStatusPillView = null
        bottomActionPillView?.let { runCatching { wm?.removeViewImmediate(it) } }
        bottomActionPillView = null
        removeErrorCardImmediate(service)

        _lastStatusBanner.value = message

        if (wm == null) return
        val hasGeminiKey = ScreenTranslateEngine.lensAiSettingsFlow.value.hasGeminiKey
        val dp = service.resources.displayMetrics.density
        val metrics = service.resources.displayMetrics
        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)

        val errorCard = AreaNoTextErrorCardView(
            context = service,
            errorText = message,
            showSetupLensAiButton = !hasGeminiKey,
            onMarkNew = {
                activeScanJob?.cancel()
                activeScanJob = scope.launch { openAreaSelectorOverlay(service) }
            },
            onRetry = {
                val cached = cachedAreaSession
                if (cached != null && !cached.croppedBitmap.isRecycled && cached.croppedBitmap.width > 1) {
                    activeScanJob?.cancel()
                    activeScanJob = scope.launch {
                        try {
                            removeErrorCardImmediate(service)
                            _isTranslating.value = true
                            val settings = ScreenTranslateEngine.loadSettings(service)
                            val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
                            renderPassthroughTranslationCanvasWindowA(
                                service = service,
                                blocks = emptyList(),
                                safeContentRect = cached.safeContentRect,
                                opacity = settings.overlayOpacity,
                                focusedAreaRect = cached.cropRect,
                                isScanning = true
                            )
                            showOrUpdateTopStatusPillWindowB1(
                                service = service,
                                engineBadge = if (hasGeminiKey) "Lens AI" else "Online OCR",
                                blockCountText = "Retrying…",
                                sourceCode = "AUTO",
                                targetLang = targetLangObj,
                                isScanning = true
                            )
                            withTimeout(SCAN_TIMEOUT_MS) {
                                runThreeTierTranslationOnCachedArea(service, cached, skipScreenshotUseA11yOnly = false)
                            }
                        } catch (_: TimeoutCancellationException) {
                            showAreaErrorState(service, cached.cropRect, "Scan timed out — tap Retry")
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            showAreaErrorState(service, cached.cropRect, "No readable text found")
                        }
                    }
                } else {
                    launchTranslateSelectedArea(service, areaRect)
                }
            },
            onSetupLensAi = {
                openLensAiSettingsInApp(service)
            },
            onClose = {
                stopAndClearAll(service)
            }
        )

        val approxHeight = (88 * dp).toInt()
        val spaceBelow = (metrics.heightPixels - navBarInsetPx) - areaRect.bottom
        val yPos = if (spaceBelow >= approxHeight + (14 * dp).toInt()) {
            (areaRect.bottom + (10 * dp).toInt())
        } else {
            (metrics.heightPixels - navBarInsetPx - approxHeight - (18 * dp).toInt())
                .coerceAtLeast(statusBarInsetPx + (12 * dp).toInt())
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = yPos
        }

        runCatching {
            wm.addView(errorCard, params)
            areaErrorCardView = errorCard
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    private fun openLensAiSettingsInApp(context: Context) {
        stopAndClearAll(context)
        runCatching {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(MainActivity.EXTRA_START_ROUTE, "tool/screen_translate")
            }
            context.startActivity(intent)
        }
    }

    private suspend fun captureCroppedRegionBitmap(
        service: AccessibilityService,
        cropRect: Rect
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        translationOverlayView?.visibility = View.INVISIBLE
        topStatusPillView?.visibility = View.INVISIBLE
        bottomActionPillView?.visibility = View.INVISIBLE
        areaErrorCardView?.visibility = View.INVISIBLE
        floatingBubbleView?.visibility = View.INVISIBLE
        delay(60L)

        val fullBitmap = suspendCancellableCoroutine<Bitmap?> { cont ->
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
        }

        if (ScreenTranslateEngine.loadSettings(service).floatingBubbleEnabled) {
            floatingBubbleView?.visibility = View.VISIBLE
        }

        if (fullBitmap == null) return null
        return try {
            val left = cropRect.left.coerceIn(0, fullBitmap.width - 1)
            val top = cropRect.top.coerceIn(0, fullBitmap.height - 1)
            val width = cropRect.width().coerceIn(1, fullBitmap.width - left)
            val height = cropRect.height().coerceIn(1, fullBitmap.height - top)
            if (width < 24 || height < 18) null
            else Bitmap.createBitmap(fullBitmap, left, top, width, height)
        } finally {
            runCatching {
                if (!fullBitmap.isRecycled) fullBitmap.recycle()
            }
        }
    }

    private fun isNodeMostlyInsideRect(nodeRect: Rect, cropRect: Rect): Boolean {
        if (nodeRect.isEmpty || cropRect.isEmpty) return false
        if (cropRect.contains(nodeRect.centerX(), nodeRect.centerY())) return true
        val interLeft = max(nodeRect.left, cropRect.left)
        val interTop = max(nodeRect.top, cropRect.top)
        val interRight = min(nodeRect.right, cropRect.right)
        val interBottom = min(nodeRect.bottom, cropRect.bottom)
        if (interRight <= interLeft || interBottom <= interTop) return false
        val interArea = (interRight - interLeft).toLong() * (interBottom - interTop).toLong()
        val nodeArea = (nodeRect.width().toLong() * nodeRect.height().toLong()).coerceAtLeast(1L)
        return interArea >= (nodeArea * 45L) / 100L
    }

    /**
     * Full-screen fallback mode (when user selects "Full Screen" or sets Default Trigger Mode = Instant Full Screen).
     * Uses the same 3-tier engine + Window A + Window B1 + Window B2 UI.
     */
    private suspend fun scanAndTranslateCurrentScreen(
        service: AccessibilityService,
        forceFullImageOcr: Boolean
    ) {
        try {
            _isTranslating.value = true
            activeSelectedAreaRect = null
            clearCroppedSessionCache()
            removeExpandPopupImmediate(service)
            removeErrorCardImmediate(service)
            val settings = ScreenTranslateEngine.loadSettings(service)
            val lensSettings = ScreenTranslateEngine.loadLensAiSettings(service)
            val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
            val ocrScript = settings.ocrSourceScript

            delay(60L)

            val activeAppContext = resolveActiveAppWindowAndSafeBounds(service)
            if (activeAppContext == null) {
                _isTranslating.value = false
                removeAllOverlayWindowsImmediate(service)
                cancelActiveTranslateNotification(service)
                requestTileStateRefresh(service)
                _lastStatusBanner.value = "Open an app screen first"
                Toast.makeText(service, "Open an app screen first", Toast.LENGTH_SHORT).show()
                return
            }

            activeSafeContentRect = activeAppContext.safeContentRect
            activeTranslatedPackage = activeAppContext.packageName
            _lastStatusBanner.value = "Scanning screen..."

            val isOnline = ScreenTranslateOcrManager.isNetworkAvailable(service)
            val initialEngineBadge = when {
                lensSettings.hasGeminiKey && isOnline -> "Lens AI"
                isOnline -> "Online OCR"
                else -> "Offline"
            }

            showOrUpdateTopStatusPillWindowB1(
                service = service,
                engineBadge = initialEngineBadge,
                blockCountText = "Scanning…",
                sourceCode = "AUTO",
                targetLang = targetLangObj,
                isScanning = true
            )
            postActiveTranslateNotification(service, targetLangObj)
            requestTileStateRefresh(service)

            val a11yScrape = withContext(Dispatchers.Default) {
                collectVisibleTextNodesFromActiveApp(service, activeAppContext)
            }
            val pageContextScript = if (ocrScript == OcrSourceScript.AUTO && a11yScrape.blocks.isNotEmpty()) {
                ScreenTranslateOcrManager.detectPageContextScript(
                    texts = a11yScrape.blocks.map { it.originalText },
                    targetLang = settings.targetLang
                )
            } else null

            val shouldRunImageOcr = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (
                a11yScrape.substantialBlockCount < 8 ||
                    a11yScrape.hasLargeMediaOrImageContainer ||
                    forceFullImageOcr ||
                    ocrScript != OcrSourceScript.AUTO ||
                    pageContextScript != null
                )

            if (shouldRunImageOcr && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cropped = captureCroppedRegionBitmap(service, activeAppContext.safeContentRect)
                if (cropped != null) {
                    val session = CroppedAreaSessionCache(
                        croppedBitmap = cropped,
                        cropRect = Rect(activeAppContext.safeContentRect),
                        safeContentRect = activeAppContext.safeContentRect,
                        excludedRects = activeAppContext.excludedRects,
                        packageName = activeAppContext.packageName,
                        accessibilityBlocksInRect = a11yScrape.blocks,
                        hasImageInsideRect = a11yScrape.hasLargeMediaOrImageContainer,
                        pageContextScript = pageContextScript
                    )
                    cachedAreaSession = session
                    withTimeout(SCAN_TIMEOUT_MS) {
                        runThreeTierTranslationOnCachedArea(service, session, skipScreenshotUseA11yOnly = false)
                    }
                    return
                }
            }

            // Accessibility-only fallback
            val dummy = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            val session = CroppedAreaSessionCache(
                croppedBitmap = dummy,
                cropRect = Rect(activeAppContext.safeContentRect),
                safeContentRect = activeAppContext.safeContentRect,
                excludedRects = activeAppContext.excludedRects,
                packageName = activeAppContext.packageName,
                accessibilityBlocksInRect = a11yScrape.blocks,
                hasImageInsideRect = false,
                pageContextScript = pageContextScript
            )
            cachedAreaSession = session
            withTimeout(SCAN_TIMEOUT_MS) {
                runThreeTierTranslationOnCachedArea(service, session, skipScreenshotUseA11yOnly = true)
            }
        } catch (_: TimeoutCancellationException) {
            val fallbackRect = activeSafeContentRect ?: Rect(0, 120, 1000, 1800)
            showAreaErrorState(service, fallbackRect, "Scan timed out — tap Retry")
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            stopAndClearAll(service)
        }
    }

    private fun cycleTargetLanguageInPlace(service: AccessibilityService) {
        val currentSettings = ScreenTranslateEngine.loadSettings(service)
        val cycleOrder = listOf("en", "hi", "ta", "ur")
        val curIdx = cycleOrder.indexOfFirst { it.equals(currentSettings.targetLang, ignoreCase = true) }
        val nextCode = cycleOrder[(curIdx + 1) % cycleOrder.size]
        val updated = ScreenTranslateEngine.updateSettings(service) { it.copy(targetLang = nextCode) }
        val nextLang = ScreenTranslateEngine.languageByCode(updated.targetLang)

        val activeAreaSession = cachedAreaSession
        if (currentBlocks.isEmpty()) {
            if (activeAreaSession != null && !activeAreaSession.croppedBitmap.isRecycled && activeAreaSession.croppedBitmap.width > 1) {
                activeScanJob?.cancel()
                activeScanJob = scope.launch {
                    try {
                        _isTranslating.value = true
                        withTimeout(SCAN_TIMEOUT_MS) {
                            runThreeTierTranslationOnCachedArea(service, activeAreaSession, skipScreenshotUseA11yOnly = false)
                        }
                    } catch (_: TimeoutCancellationException) {
                        showAreaErrorState(service, activeAreaSession.cropRect, "Scan timed out — tap Retry")
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        stopAndClearAll(service)
                    }
                }
            } else {
                triggerLiveTranslateNow(delayMs = 80L, forceFullImageOcr = true)
            }
            return
        }

        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                _isTranslating.value = true
                showOrUpdateTopStatusPillWindowB1(
                    service = service,
                    engineBadge = activeEngineBadge,
                    blockCountText = "Translating…",
                    sourceCode = activeDetectedSourceCode ?: "AUTO",
                    targetLang = nextLang,
                    isScanning = true
                )
                val outcome = withTimeout(SCAN_TIMEOUT_MS) {
                    val originals = currentBlocks.map { it.originalText }
                    ScreenTranslateEngine.translateBatchDetailed(
                        texts = originals,
                        sourceLang = updated.sourceLang,
                        targetLang = updated.targetLang,
                        mode = updated.mode
                    )
                }
                val translatedList = outcome.translatedTexts
                val badgeSrc = (outcome.detectedSourceLangCode ?: activeDetectedSourceCode ?: "AUTO").uppercase()
                activeDetectedSourceCode = badgeSrc

                val updatedBlocks = currentBlocks.mapIndexed { idx, block ->
                    val trans = translatedList.getOrNull(idx)?.trim().orEmpty().ifEmpty { block.originalText }
                    block.copy(translatedText = trans)
                }
                currentBlocks = updatedBlocks
                labelsHidden = false
                _isTranslating.value = false

                val safeRect = activeSafeContentRect ?: activeAreaSession?.safeContentRect ?: Rect(0, 0, service.resources.displayMetrics.widthPixels, service.resources.displayMetrics.heightPixels)
                if (activeAreaSession != null) {
                    val originalCombined = updatedBlocks.joinToString("\n") { it.originalText.trim() }
                    val translatedCombined = updatedBlocks.joinToString("\n") { it.translatedText.trim() }
                    cachedAreaSession = activeAreaSession.copy(
                        lastOriginalCombined = originalCombined,
                        lastTranslatedCombined = translatedCombined
                    )
                }

                renderPassthroughTranslationCanvasWindowA(
                    service = service,
                    blocks = updatedBlocks,
                    safeContentRect = safeRect,
                    opacity = updated.overlayOpacity,
                    focusedAreaRect = null,
                    isScanning = false
                )

                val countLabel = if (updatedBlocks.size == 1) "1 block" else "${updatedBlocks.size} blocks"
                showOrUpdateTopStatusPillWindowB1(
                    service = service,
                    engineBadge = activeEngineBadge,
                    blockCountText = countLabel,
                    sourceCode = badgeSrc,
                    targetLang = nextLang,
                    isScanning = false
                )
                showBottomActionPillWindowB2(service = service)
                postActiveTranslateNotification(service, nextLang)
                requestTileStateRefresh(service)
            } catch (_: TimeoutCancellationException) {
                val rect = activeAreaSession?.cropRect ?: activeSafeContentRect ?: Rect(0, 120, 1000, 1800)
                showAreaErrorState(service, rect, "Translation timed out — tap Retry")
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
    }

    private fun rescanActiveSession(service: AccessibilityService) {
        val activeSession = cachedAreaSession
        if (activeSession != null && !activeSession.croppedBitmap.isRecycled && activeSession.croppedBitmap.width > 1) {
            activeScanJob?.cancel()
            activeScanJob = scope.launch {
                try {
                    _isTranslating.value = true
                    val settings = ScreenTranslateEngine.loadSettings(service)
                    val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
                    renderPassthroughTranslationCanvasWindowA(
                        service = service,
                        blocks = emptyList(),
                        safeContentRect = activeSession.safeContentRect,
                        opacity = settings.overlayOpacity,
                        focusedAreaRect = activeSession.cropRect,
                        isScanning = true
                    )
                    showOrUpdateTopStatusPillWindowB1(
                        service = service,
                        engineBadge = activeEngineBadge,
                        blockCountText = "Re-scanning…",
                        sourceCode = activeDetectedSourceCode ?: "AUTO",
                        targetLang = targetLangObj,
                        isScanning = true
                    )
                    withTimeout(SCAN_TIMEOUT_MS) {
                        runThreeTierTranslationOnCachedArea(service, activeSession, skipScreenshotUseA11yOnly = false)
                    }
                } catch (_: TimeoutCancellationException) {
                    showAreaErrorState(service, activeSession.cropRect, "Scan timed out — tap Retry")
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    showAreaErrorState(service, activeSession.cropRect, "No readable text found")
                }
            }
        } else {
            triggerLiveTranslateNow(delayMs = 80L, forceFullImageOcr = true)
        }
    }

    private fun getIgnoredPackages(context: Context): Set<String> {
        val ignored = HashSet<String>()
        ignored += "com.android.systemui"
        ignored += context.packageName

        runCatching {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ).orEmpty()
            val imePkg = defaultIme.substringBefore('/').trim()
            if (imePkg.isNotEmpty()) ignored += imePkg
        }

        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                if (info.packageName.isNotBlank()) {
                    ignored += info.packageName
                }
            }
        }

        ignored += "com.google.android.inputmethod.latin"
        ignored += "com.samsung.android.honeyboard"
        ignored += "com.touchtype.swiftkey"
        ignored += "com.android.inputmethod.latin"
        return ignored
    }

    private fun findCurrentActiveAppPackage(
        service: AccessibilityService,
        ignoredPackages: Set<String>
    ): String? {
        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        for (win in windows) {
            if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                val pkg = runCatching { win.root?.packageName?.toString() }.getOrNull().orEmpty()
                if (pkg.isNotBlank() && pkg !in ignoredPackages) {
                    return pkg
                }
            }
        }
        return null
    }

    private fun resolveActiveAppWindowAndSafeBounds(service: AccessibilityService): ActiveAppWindowContext? {
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val dp = metrics.density
        val ignoredPackages = getIgnoredPackages(service)

        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        val imeBoundsList = mutableListOf<Rect>()
        var notificationShadeOpen = false

        for (win in windows) {
            when (win.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> {
                    val imeRect = Rect()
                    win.getBoundsInScreen(imeRect)
                    if (!imeRect.isEmpty) {
                        imeBoundsList += imeRect
                    }
                }
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    val sysRect = Rect()
                    win.getBoundsInScreen(sysRect)
                    val sysPkg = runCatching { win.root?.packageName?.toString() }.getOrNull().orEmpty()
                    if ((win.isFocused || win.isActive) && sysRect.height() > (screenH * 0.35f).toInt()) {
                        notificationShadeOpen = true
                    } else if (sysPkg == "com.android.systemui" && sysRect.height() > (screenH * 0.45f).toInt()) {
                        notificationShadeOpen = true
                    }
                }
                else -> Unit
            }
        }

        if (notificationShadeOpen) {
            return null
        }

        val appCandidates = windows.filter { win ->
            win.type == AccessibilityWindowInfo.TYPE_APPLICATION
        }

        var chosenWindow: AccessibilityWindowInfo? = null
        var chosenRoot: AccessibilityNodeInfo? = null
        var chosenPkg: String? = null

        val prioritized = appCandidates.sortedByDescending { win ->
            (if (win.isFocused) 4 else 0) + (if (win.isActive) 2 else 0)
        }

        for (win in prioritized) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString()?.trim().orEmpty()
            if (pkg.isBlank() || pkg in ignoredPackages) continue
            chosenWindow = win
            chosenRoot = root
            chosenPkg = pkg
            break
        }

        if (chosenRoot == null) {
            val fallbackRoot = runCatching { service.rootInActiveWindow }.getOrNull()
            val fallbackPkg = fallbackRoot?.packageName?.toString()?.trim().orEmpty()
            val fallbackWindowType = runCatching { fallbackRoot?.window?.type }.getOrNull()
            if (fallbackRoot != null &&
                fallbackPkg.isNotBlank() &&
                fallbackPkg !in ignoredPackages &&
                (fallbackWindowType == null || fallbackWindowType == AccessibilityWindowInfo.TYPE_APPLICATION)
            ) {
                chosenRoot = fallbackRoot
                chosenPkg = fallbackPkg
                chosenWindow = runCatching { fallbackRoot.window }.getOrNull()
            }
        }

        val finalRoot = chosenRoot ?: return null
        val finalPkg = chosenPkg ?: return null

        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)

        val rawAppBounds = Rect(0, 0, screenW, screenH)
        if (chosenWindow != null) {
            val winBounds = Rect()
            chosenWindow.getBoundsInScreen(winBounds)
            if (!winBounds.isEmpty) {
                rawAppBounds.set(winBounds)
            }
        } else {
            val rootBounds = Rect()
            finalRoot.getBoundsInScreen(rootBounds)
            if (!rootBounds.isEmpty) {
                rawAppBounds.set(rootBounds)
            }
        }

        val safeLeft = rawAppBounds.left.coerceIn(0, screenW)
        var safeTop = max(rawAppBounds.top, statusBarInsetPx).coerceIn(0, screenH)
        val safeRight = rawAppBounds.right.coerceIn(0, screenW)
        var safeBottom = min(rawAppBounds.bottom, screenH - navBarInsetPx).coerceIn(0, screenH)

        for (imeRect in imeBoundsList) {
            if (imeRect.bottom >= safeBottom - (40 * dp).toInt() && imeRect.top in (safeTop + (60 * dp).toInt()) until safeBottom) {
                safeBottom = min(safeBottom, imeRect.top)
            } else if (imeRect.top <= safeTop + (40 * dp).toInt() && imeRect.bottom in (safeTop + 1) until (safeBottom - (60 * dp).toInt())) {
                safeTop = max(safeTop, imeRect.bottom)
            }
        }

        val safeContentRect = Rect(safeLeft, safeTop, safeRight, safeBottom)
        if (safeContentRect.width() < (80 * dp).toInt() || safeContentRect.height() < (80 * dp).toInt()) {
            return null
        }

        val excludedRects = mutableListOf<Rect>().apply {
            if (statusBarInsetPx > 0) {
                add(Rect(0, 0, screenW, statusBarInsetPx))
            }
            if (navBarInsetPx > 0) {
                add(Rect(0, screenH - navBarInsetPx, screenW, screenH))
            }
            addAll(imeBoundsList)
        }

        return ActiveAppWindowContext(
            packageName = finalPkg,
            rootNode = finalRoot,
            safeContentRect = safeContentRect,
            excludedRects = excludedRects
        )
    }

    private fun computeSystemBarInsetsPx(context: Context, dp: Float): Pair<Int, Int> {
        var statusTop = (28 * dp).toInt()
        var navBottom = (24 * dp).toInt()

        runCatching {
            val res = context.resources
            val statusId = res.getIdentifier("status_bar_height", "dimen", "android")
            if (statusId > 0) {
                statusTop = max(statusTop, res.getDimensionPixelSize(statusId))
            }
            val navId = res.getIdentifier("navigation_bar_height", "dimen", "android")
            if (navId > 0) {
                navBottom = max(navBottom, res.getDimensionPixelSize(navId))
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                val metrics = wm?.currentWindowMetrics
                val insets = metrics?.windowInsets?.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
                )
                if (insets != null) {
                    statusTop = max(statusTop, insets.top)
                    navBottom = max(navBottom, insets.bottom)
                }
            }
        }

        return statusTop to navBottom
    }

    private fun isRectStrictlyInsideSafeAppArea(
        rect: Rect,
        safeContentRect: Rect,
        excludedRects: List<Rect>
    ): Boolean {
        if (rect.isEmpty) return false
        if (rect.left < safeContentRect.left ||
            rect.top < safeContentRect.top ||
            rect.right > safeContentRect.right ||
            rect.bottom > safeContentRect.bottom
        ) {
            return false
        }
        for (ex in excludedRects) {
            if (Rect.intersects(rect, ex)) {
                return false
            }
        }
        return true
    }

    private fun collectVisibleTextNodesFromActiveApp(
        service: AccessibilityService,
        appContext: ActiveAppWindowContext
    ): AccessibilityScrapeResult {
        val metrics = service.resources.displayMetrics
        val dp = metrics.density
        val ignoredPackages = getIgnoredPackages(service)
        val safeRect = appContext.safeContentRect
        val excludedRects = appContext.excludedRects
        val safeAreaPx = (safeRect.width().toLong() * safeRect.height().toLong()).coerceAtLeast(1L)

        val collected = mutableListOf<CapturedScreenTextBlock>()
        val mediaRects = mutableListOf<Rect>()
        val seenKeys = HashSet<String>()
        var substantialBlockCount = 0
        var hasLargeMediaOrImageContainer = false

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || collected.size >= 45) return
            if (!node.isVisibleToUser) return

            val nodePkg = node.packageName?.toString()?.trim().orEmpty()
            if (nodePkg.isNotEmpty() && (nodePkg in ignoredPackages || !nodePkg.equals(appContext.packageName, ignoreCase = true))) {
                return
            }

            val rect = Rect()
            node.getBoundsInScreen(rect)

            if (!rect.isEmpty) {
                val className = node.className?.toString().orEmpty()
                val contentDesc = node.contentDescription?.toString().orEmpty()
                val isMediaOrImageClass = className.contains("ImageView", ignoreCase = true) ||
                    className.contains("PhotoView", ignoreCase = true) ||
                    className.contains("SubsamplingScaleImageView", ignoreCase = true) ||
                    className.contains("WebView", ignoreCase = true) ||
                    className.contains("SurfaceView", ignoreCase = true) ||
                    className.contains("TextureView", ignoreCase = true) ||
                    className.contains("VideoView", ignoreCase = true) ||
                    className.contains("Canvas", ignoreCase = true) ||
                    contentDesc.contains("photo", ignoreCase = true) ||
                    contentDesc.contains("image", ignoreCase = true)

                if (isMediaOrImageClass) {
                    val clippedW = (min(rect.right, safeRect.right) - max(rect.left, safeRect.left)).coerceAtLeast(0)
                    val clippedH = (min(rect.bottom, safeRect.bottom) - max(rect.top, safeRect.top)).coerceAtLeast(0)
                    if (clippedW >= (48 * dp).toInt() && clippedH >= (48 * dp).toInt()) {
                        mediaRects += Rect(rect)
                    }
                    val nodeArea = clippedW.toLong() * clippedH.toLong()
                    if (nodeArea >= (safeAreaPx * 30L) / 100L) {
                        hasLargeMediaOrImageContainer = true
                    }
                }
            }

            val rawText = node.text?.toString()?.trim().orEmpty()
            if (rawText.length in 2..420 && ScreenTranslateOcrManager.hasMeaningfulLetters(rawText)) {
                if (isRectStrictlyInsideSafeAppArea(rect, safeRect, excludedRects) &&
                    rect.width() >= (28 * dp).toInt() &&
                    rect.height() >= (13 * dp).toInt()
                ) {
                    val dedupKey = "${rawText.lowercase()}|${rect.left / 24}|${rect.top / 24}"
                    val overlapsSameText = collected.any { existing ->
                        existing.originalText.equals(rawText, ignoreCase = true) &&
                            abs(existing.boundsInScreen.top - rect.top) < 28
                    }
                    if (seenKeys.add(dedupKey) && !overlapsSameText) {
                        collected += CapturedScreenTextBlock(
                            originalText = rawText,
                            boundsInScreen = Rect(rect)
                        )
                        val wordCount = rawText.split(Regex("\\s+")).count { it.length >= 2 }
                        if (rawText.length >= 18 || wordCount >= 3) {
                            substantialBlockCount++
                        }
                    }
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
                traverse(child, depth + 1)
            }
        }

        traverse(appContext.rootNode, 0)
        val sorted = collected.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
        return AccessibilityScrapeResult(
            blocks = sorted,
            substantialBlockCount = substantialBlockCount,
            hasLargeMediaOrImageContainer = hasLargeMediaOrImageContainer,
            mediaRects = mediaRects
        )
    }

    private fun mergeTextBlocksWithIoU(
        primaryBlocks: List<CapturedScreenTextBlock>,
        secondaryBlocks: List<CapturedScreenTextBlock>
    ): List<CapturedScreenTextBlock> {
        val merged = primaryBlocks.toMutableList()
        for (cand in secondaryBlocks) {
            val duplicateIdx = merged.indexOfFirst { existing ->
                ScreenTranslateOcrManager.computeIoU(existing.boundsInScreen, cand.boundsInScreen) > 0.50f ||
                    (existing.originalText.equals(cand.originalText, ignoreCase = true) &&
                        abs(existing.boundsInScreen.top - cand.boundsInScreen.top) < 32)
            }
            if (duplicateIdx < 0 && merged.size < 45) {
                merged += cand
            }
        }
        return merged.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
    }

    /**
     * Window A — Touch-Passthrough Translation Canvas (`translationOverlayView`).
     * Full-screen `MATCH_PARENT` x `MATCH_PARENT`, `TYPE_ACCESSIBILITY_OVERLAY`, `PixelFormat.TRANSLUCENT`,
     * strictly `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN` (ZERO touch listeners).
     */
    private fun renderPassthroughTranslationCanvasWindowA(
        service: AccessibilityService,
        blocks: List<CapturedScreenTextBlock>,
        safeContentRect: Rect,
        opacity: Float,
        focusedAreaRect: Rect? = null,
        isScanning: Boolean = false
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val existing = translationOverlayView
        if (existing != null) {
            existing.visibility = View.VISIBLE
            existing.updateBlocks(
                blocks = blocks,
                hidden = labelsHidden,
                safeClipRect = safeContentRect,
                opacity = opacity,
                focusedAreaRect = focusedAreaRect,
                isScanning = isScanning
            )
            return
        }

        val canvasView = TouchPassthroughTranslationCanvasView(
            context = service,
            initialBlocks = blocks,
            initialSafeClipRect = safeContentRect,
            initialOpacity = opacity,
            initialFocusedAreaRect = focusedAreaRect,
            initialIsScanning = isScanning
        )

        val windowAFlags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            windowAFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        runCatching {
            wm.addView(canvasView, params)
            translationOverlayView = canvasView
            topStatusPillView?.let { pill ->
                runCatching {
                    wm.removeViewImmediate(pill)
                    wm.addView(pill, pill.layoutParams)
                }
            }
            bottomActionPillView?.let { bottomPill ->
                runCatching {
                    wm.removeViewImmediate(bottomPill)
                    wm.addView(bottomPill, bottomPill.layoutParams)
                }
            }
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    /**
     * Window B1 — Floating Top Status & Control Pill (`topStatusPillView`).
     */
    private fun showOrUpdateTopStatusPillWindowB1(
        service: AccessibilityService,
        engineBadge: String,
        blockCountText: String,
        sourceCode: String,
        targetLang: ScreenTranslateLanguage,
        isScanning: Boolean
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val langPairText = "${sourceCode.uppercase()} → ${targetLang.code.uppercase()}"

        val existing = topStatusPillView
        if (existing != null) {
            existing.visibility = View.VISIBLE
            existing.updateState(
                engineBadgeText = engineBadge,
                blockCountText = blockCountText,
                langPairText = langPairText,
                isHidden = labelsHidden,
                isScanning = isScanning
            )
            return
        }

        val dp = service.resources.displayMetrics.density
        val (statusBarInsetPx, _) = computeSystemBarInsetsPx(service, dp)

        val pill = TopLensStatusPillView(
            context = service,
            engineBadgeText = engineBadge,
            blockCountText = blockCountText,
            langPairText = langPairText,
            isHidden = labelsHidden,
            isScanning = isScanning,
            onCycleTargetLang = {
                cycleTargetLanguageInPlace(service)
            },
            onToggleHide = {
                labelsHidden = !labelsHidden
                translationOverlayView?.updateBlocks(
                    blocks = currentBlocks,
                    hidden = labelsHidden,
                    isScanning = false
                )
                topStatusPillView?.updateState(
                    engineBadgeText = activeEngineBadge,
                    blockCountText = if (currentBlocks.size == 1) "1 block" else "${currentBlocks.size} blocks",
                    langPairText = "${(activeDetectedSourceCode ?: "AUTO").uppercase()} → ${ScreenTranslateEngine.loadSettings(service).targetLang.uppercase()}",
                    isHidden = labelsHidden,
                    isScanning = false
                )
            },
            onRescan = {
                rescanActiveSession(service)
            },
            onClose = {
                stopAndClearAll(service)
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarInsetPx + (6 * dp).roundToInt()
        }

        runCatching {
            wm.addView(pill, params)
            topStatusPillView = pill
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    /**
     * Window B2 — Floating Bottom Compact Action Pill (`bottomActionPillView`).
     */
    private fun showBottomActionPillWindowB2(service: AccessibilityService) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val existing = bottomActionPillView
        if (existing != null) {
            existing.visibility = View.VISIBLE
            return
        }

        val dp = service.resources.displayMetrics.density
        val (_, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)

        val bottomPill = BottomLensActionPillView(
            context = service,
            onMarkNew = {
                activeScanJob?.cancel()
                activeScanJob = scope.launch {
                    openAreaSelectorOverlay(service)
                }
            },
            onCopy = {
                copyCurrentTranslatedText(service)
            },
            onClose = {
                stopAndClearAll(service)
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = navBarInsetPx + (14 * dp).roundToInt()
        }

        runCatching {
            wm.addView(bottomPill, params)
            bottomActionPillView = bottomPill
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    private fun copyCurrentTranslatedText(service: Context, explicitText: String? = null) {
        val textToCopy = (explicitText
            ?: currentBlocks.joinToString("\n") { it.translatedText.trim() }.takeIf { it.isNotBlank() }
            ?: cachedAreaSession?.lastTranslatedCombined).orEmpty().trim()
        if (textToCopy.isEmpty()) {
            Toast.makeText(service, "No translated text to copy", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val clipboard = service.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Translated Text", textToCopy))
            Toast.makeText(service, "Translation copied to clipboard", Toast.LENGTH_SHORT).show()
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
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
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
                        params.y = (startY + dy).coerceIn(
                            (40 * dp).toInt(),
                            service.resources.displayMetrics.heightPixels - (90 * dp).toInt()
                        )
                        runCatching { wm.updateViewLayout(v, params) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragged) {
                        if (isOverlayActive()) {
                            stopAndClearAll(service)
                        } else {
                            triggerBasedOnDefaultMode(delayMs = 90L)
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

    private fun postActiveTranslateNotification(context: Context, targetLang: ScreenTranslateLanguage) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "Live Screen Translate",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Quick control to stop active screen translation overlay"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }

            val stopIntent = Intent(context, ScreenTranslateStopReceiver::class.java).apply {
                action = ScreenTranslateStopReceiver.ACTION_STOP_SCREEN_TRANSLATE
            }
            val stopPendingIntent = PendingIntent.getBroadcast(
                context,
                7410,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_qs_screen_translate)
                .setContentTitle("Screen Translate active (${targetLang.nativeName})")
                .setContentText("Tap Stop to clear translated screen labels immediately")
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(stopPendingIntent)
                .addAction(
                    R.drawable.ic_qs_screen_translate,
                    "Stop",
                    stopPendingIntent
                )
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun cancelActiveTranslateNotification(context: Context) {
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        }
    }

    private fun requestTileStateRefresh(context: Context) {
        runCatching {
            TileService.requestListeningState(
                context,
                ComponentName(context, ScreenTranslateTileService::class.java)
            )
        }
    }
}
