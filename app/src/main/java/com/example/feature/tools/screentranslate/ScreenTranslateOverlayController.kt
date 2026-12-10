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
import android.text.TextUtils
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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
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
 * Same-screen Live Screen Translate overlay controller using a strict TWO-WINDOW passthrough architecture:
 *
 * 1) Window A (`translationOverlayView`):
 *    - Full-screen `MATCH_PARENT` x `MATCH_PARENT`, `TYPE_ACCESSIBILITY_OVERLAY`, `PixelFormat.TRANSLUCENT`
 *    - Flags: `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN`
 *    - ZERO touch listeners — every tap, scroll, swipe, back gesture, keyboard key, and notification pull-down
 *      passes directly through to the underlying app.
 *
 * 2) Window B (`controlPillView`):
 *    - Compact `WRAP_CONTENT` x `WRAP_CONTENT` pill anchored to `Gravity.TOP or Gravity.END`
 *    - Flags: `FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL` (never `MATCH_PARENT`)
 *    - Provides:
 *      * Live inline status (`"Scanning..."` -> `"Translating..."` -> `"3 blocks"` / `"No foreign text"`)
 *      * Compact **Source Script chip** (`Auto / Urdu-Arabic / Tamil / Hindi / English`)
 *      * **Target Language chip** (`-> EN / HI / TA / UR`)
 *      * **`Hide / Show`**, **`Re-scan`**, and **`×` Close**
 *      * Smart 1-tap prompt when an Arabic/Urdu/Tamil OCR pack is needed for an image screen.
 */
object ScreenTranslateOverlayController {

    private const val NOTIFICATION_CHANNEL_ID = "screen_translate_active_channel"
    private const val NOTIFICATION_ID = 7409

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var activeScanJob: Job? = null

    // Window A: strictly touch-passthrough full-screen translation canvas (FLAG_NOT_TOUCHABLE)
    private var translationOverlayView: TouchPassthroughTranslationCanvasView? = null

    // Window B: tiny WRAP_CONTENT floating control pill (FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL)
    private var controlPillView: View? = null

    // Interactive spotlight area selector overlay (removed immediately before screenshot/OCR)
    private var areaSelectorView: AreaSelectorOverlayView? = null

    // Clean readable detail popup when user taps Expand on Window B
    private var expandPopupView: ExpandTranslationDetailView? = null

    // Optional tiny WRAP_CONTENT edge bubble when enabled in settings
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
    private var cachedAreaSession: CroppedAreaSessionCache? = null
    private var labelsHidden: Boolean = false
    private var activeEngineBadge: String = "Auto"
    private var activeDetectedSourceCode: String? = null
    private var pendingMissingOcrPackCodes: List<String> = emptyList()
    @Volatile private var activeTranslatedPackage: String? = null

    fun isOverlayActive(): Boolean {
        return _isOverlayShowing.value ||
            _isTranslating.value ||
            translationOverlayView != null ||
            controlPillView != null ||
            areaSelectorView != null ||
            expandPopupView != null
    }

    /**
     * Triggered when the user taps the Quick Settings "Screen Translate" tile.
     * - If any translation overlay or selector is already active, immediately clears everything (toggle OFF).
     * - Otherwise collapses the notification shade (`GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE` on API 31+),
     *   waits ~300ms for the shade to clear, and opens the clean empty-scrim Area Selector
     *   (or Full Screen if user switched Default Trigger Mode) without launching MainActivity.
     */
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
                removeTranslationAndPillWindowsImmediate(service)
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

    /**
     * Triggered from the optional floating bubble ("文A") or in-app action button.
     * Respects [ScreenTranslateSettings.defaultTriggerMode] unless [forceFullScreen] is explicitly true.
     */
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

    /**
     * Triggered from the floating control pill Re-scan button, Full Screen fallback, or in-app button.
     */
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

    /**
     * Fail-safe immediate cleanup: cancels any running job, removes Window A (`translationOverlayView`),
     * Window B (`controlPillView`), `areaSelectorView`, and `expandPopupView`, recycles cached cropped bitmap,
     * cancels the ongoing "Stop Translate" notification, and updates the QS tile.
     */
    fun stopAndClearAll(context: Context? = DroidHubAccessibilityService.getActiveInstance()) {
        activeScanJob?.cancel()
        activeScanJob = null
        activeTranslatedPackage = null
        activeSelectedAreaRect = null
        currentBlocks = emptyList()
        pendingMissingOcrPackCodes = emptyList()
        labelsHidden = false
        _isTranslating.value = false
        _isOverlayShowing.value = false
        _lastStatusBanner.value = "Screen translation stopped"
        clearCroppedSessionCache()

        val ctx = context ?: DroidHubAccessibilityService.getActiveInstance()
        if (ctx != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                removeTranslationAndPillWindowsImmediate(ctx)
                if (ScreenTranslateEngine.loadSettings(ctx).floatingBubbleEnabled) {
                    floatingBubbleView?.visibility = View.VISIBLE
                }
            } else {
                mainHandler.post {
                    removeTranslationAndPillWindowsImmediate(ctx)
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

    /**
     * Automatically clears overlays whenever the user switches to a different foreground app.
     */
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

    private fun removeTranslationAndPillWindowsImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager

        removeAreaSelectorImmediate(context)
        removeExpandPopupImmediate(context)

        translationOverlayView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        translationOverlayView = null

        controlPillView?.let { v ->
            runCatching { wm?.removeViewImmediate(v) }
        }
        controlPillView = null

        labelsHidden = false
        _isOverlayShowing.value = false
    }

    /**
     * Opens the clean empty-scrim `AreaSelectorOverlayView` over the active screen.
     * Drawing any box `>= 48dp x 28dp` auto-translates immediately on `ACTION_UP`.
     */
    private suspend fun openAreaSelectorOverlay(service: AccessibilityService) {
        removeTranslationAndPillWindowsImmediate(service)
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
            _lastStatusBanner.value = "Draw a box over any text — auto-translates on release"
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
                // 1. Immediately remove the selector overlay so touches pass straight through & screenshot is clean
                removeAreaSelectorImmediate(service)
                if (ScreenTranslateEngine.loadSettings(service).floatingBubbleEnabled) {
                    floatingBubbleView?.visibility = View.VISIBLE
                }
                delay(60L)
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
        pendingMissingOcrPackCodes = emptyList()
        activeDetectedSourceCode = null
        clearCroppedSessionCache()
        removeExpandPopupImmediate(service)

        val settings = ScreenTranslateEngine.loadSettings(service)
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
            withTimeout(8_000L) {
                // Layer 1 (0ms) + Layer 2 (0ms): inspect visible screen Accessibility text & Unicode scripts
                val a11yScrape = if (activeAppContext != null) {
                    withContext(Dispatchers.Default) {
                        collectVisibleTextNodesFromActiveApp(service, activeAppContext)
                    }
                } else {
                    AccessibilityScrapeResult(emptyList(), 0, false, emptyList())
                }

                val pageContextScript = if (a11yScrape.blocks.isNotEmpty()) {
                    ScreenTranslateOcrManager.detectScriptHintFromPageTexts(
                        texts = a11yScrape.blocks.map { it.originalText },
                        targetLang = settings.targetLang
                    )
                } else null

                val blocksInSelectedRect = a11yScrape.blocks.filter { block ->
                    isNodeMostlyInsideRect(block.boundsInScreen, clampedRect)
                }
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

                // Capture clean screenshot (overlays are hidden/absent so screenshot never captures our UI)
                val croppedBitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    captureCroppedRegionBitmap(service, clampedRect)
                } else null

                // Immediately show animated Window A scanning beam + crisp Window B Cancel × pill
                renderPassthroughTranslationCanvasWindowA(
                    service = service,
                    blocks = emptyList(),
                    safeContentRect = safeContentRect,
                    opacity = settings.overlayOpacity,
                    focusedAreaRect = clampedRect,
                    focusedTranslatedText = null,
                    isScanning = true
                )
                showAreaScanningPillWindowB(
                    service = service,
                    statusText = "Scanning area…",
                    areaRectForAnchor = clampedRect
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
                        runOcrAndTranslateOnCachedArea(service, session, skipOcrUseA11yOnly = true)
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
                runOcrAndTranslateOnCachedArea(service, session, skipOcrUseA11yOnly = false)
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
                message = "No readable text found in this area"
            )
        }
    }

    private fun clearScanningCanvasWindowA(service: AccessibilityService) {
        translationOverlayView?.updateBlocks(
            blocks = emptyList(),
            hidden = true,
            focusedAreaRect = null,
            focusedTranslatedText = null,
            isScanning = false
        )
    }

    private fun showAreaErrorState(
        service: AccessibilityService,
        areaRect: Rect,
        message: String
    ) {
        _isTranslating.value = false
        _isOverlayShowing.value = true
        currentBlocks = emptyList()
        clearScanningCanvasWindowA(service)
        _lastStatusBanner.value = message
        showAreaErrorPillWindowB(
            service = service,
            errorText = message,
            areaRectForAnchor = areaRect
        )
    }

    private suspend fun captureCroppedRegionBitmap(
        service: AccessibilityService,
        cropRect: Rect
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        translationOverlayView?.visibility = View.INVISIBLE
        controlPillView?.visibility = View.INVISIBLE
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

    private suspend fun runOcrAndTranslateOnCachedArea(
        service: AccessibilityService,
        session: CroppedAreaSessionCache,
        skipOcrUseA11yOnly: Boolean
    ) {
        val settings = ScreenTranslateEngine.loadSettings(service)
        val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)

        // Zero-tap Auto detection always leads; only force user's explicit script if they set one in settings
        val configuredScript = settings.ocrSourceScript
        var rawBlocks = session.accessibilityBlocksInRect
        var ocrErrorStatus: String? = null
        var detectedLangFromOcr: String? = null
        var detectedContextScript: OcrSourceScript? = session.pageContextScript

        // Run OCR on cropped bitmap whenever no substantial a11y text is inside selectedRect OR an image overlaps
        val hasSubstantialA11yInRect = session.accessibilityBlocksInRect.any { it.originalText.length >= 16 }
        val shouldRunCroppedOcr = !skipOcrUseA11yOnly && !session.croppedBitmap.isRecycled && (
            !hasSubstantialA11yInRect ||
                session.hasImageInsideRect ||
                configuredScript != OcrSourceScript.AUTO ||
                session.pageContextScript != null
            )

        if (shouldRunCroppedOcr) {
            val ocrRes = ScreenTranslateOcrManager.runMultiScriptImageOcr(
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
                        showAreaScanningPillWindowB(
                            service = service,
                            statusText = stageStatus,
                            areaRectForAnchor = session.cropRect
                        )
                    }
                }
            )
            ocrErrorStatus = ocrRes.ocrErrorStatus
            detectedContextScript = ocrRes.detectedContextScript ?: session.pageContextScript
            detectedLangFromOcr = ocrRes.detectedLangCode

            if (ocrRes.blocks.isNotEmpty()) {
                rawBlocks = if (session.hasImageInsideRect || configuredScript != OcrSourceScript.AUTO || !hasSubstantialA11yInRect) {
                    mergeTextBlocksWithIoU(ocrRes.blocks, session.accessibilityBlocksInRect)
                } else {
                    mergeTextBlocksWithIoU(session.accessibilityBlocksInRect, ocrRes.blocks)
                }
            }
        }

        val foreignBlocks = withContext(Dispatchers.Default) {
            rawBlocks.filterNot { block ->
                ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(
                    text = block.originalText,
                    targetLang = settings.targetLang
                )
            }
        }

        if (foreignBlocks.isEmpty()) {
            val msg = ocrErrorStatus ?: "No readable text found in this area"
            showAreaErrorState(
                service = service,
                areaRect = session.cropRect,
                message = msg
            )
            return
        }

        val orderedBlocks = foreignBlocks.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )

        showAreaScanningPillWindowB(
            service = service,
            statusText = "Translating…",
            areaRectForAnchor = session.cropRect
        )

        val resolvedScriptHint = if (configuredScript != OcrSourceScript.AUTO) configuredScript else detectedContextScript
        val effectiveSourceLang = when {
            !settings.sourceLang.equals("auto", ignoreCase = true) -> settings.sourceLang
            !detectedLangFromOcr.isNullOrBlank() &&
                !detectedLangFromOcr.equals(settings.targetLang, ignoreCase = true) ->
                detectedLangFromOcr
            resolvedScriptHint?.languageCodeHint() != null &&
                !resolvedScriptHint.languageCodeHint().equals(settings.targetLang, ignoreCase = true) ->
                resolvedScriptHint.languageCodeHint()!!
            else -> "auto"
        }

        val originals = orderedBlocks.map { it.originalText }
        val translationOutcome = ScreenTranslateEngine.translateBatchDetailed(
            texts = originals,
            sourceLang = effectiveSourceLang,
            targetLang = settings.targetLang,
            mode = settings.mode
        )
        val translatedList = translationOutcome.translatedTexts
        activeEngineBadge = translationOutcome.engineBadge

        val resolvedSourceCode = (
            translationOutcome.detectedSourceLangCode
                ?: detectedLangFromOcr
                ?: resolvedScriptHint?.languageCodeHint()
                ?: if (!settings.sourceLang.equals("auto", ignoreCase = true)) settings.sourceLang else null
            )?.uppercase() ?: "AUTO"
        activeDetectedSourceCode = resolvedSourceCode

        val meaningful = orderedBlocks.mapIndexedNotNull { idx, block ->
            val trans = translatedList.getOrNull(idx)?.trim().orEmpty()
            val orig = block.originalText.trim()
            if (trans.isEmpty() || trans.equals(orig, ignoreCase = true)) null
            else block.copy(translatedText = trans)
        }

        if (meaningful.isEmpty()) {
            showAreaErrorState(
                service = service,
                areaRect = session.cropRect,
                message = "No readable text found in this area"
            )
            return
        }

        currentBlocks = meaningful
        labelsHidden = false
        _isTranslating.value = false
        _isOverlayShowing.value = true

        val originalCombined = meaningful.joinToString("\n") { it.originalText.trim() }
        val translatedCombined = meaningful.joinToString("\n") { it.translatedText.trim() }
        cachedAreaSession = session.copy(
            lastOriginalCombined = originalCombined,
            lastTranslatedCombined = translatedCombined
        )
        _lastStatusBanner.value = "Area translated ($resolvedSourceCode → ${targetLangObj.code.uppercase()})"

        // Window A: near-solid #F512151E card directly over selectedRect (zero bleed-through, FLAG_NOT_TOUCHABLE)
        renderPassthroughTranslationCanvasWindowA(
            service = service,
            blocks = meaningful,
            safeContentRect = session.safeContentRect,
            opacity = settings.overlayOpacity,
            focusedAreaRect = session.cropRect,
            focusedTranslatedText = translatedCombined,
            isScanning = false
        )

        // Window B: crisp action bar [TA → EN] [Mark New] [Copy] [×]
        showAreaResultActionBarWindowB(
            service = service,
            sourceBadgeCode = resolvedSourceCode,
            targetLang = targetLangObj,
            areaRectForAnchor = session.cropRect
        )
        postActiveTranslateNotification(service, targetLangObj)
        requestTileStateRefresh(service)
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

    private suspend fun scanAndTranslateCurrentScreen(
        service: AccessibilityService,
        forceFullImageOcr: Boolean
    ) {
        try {
            _isTranslating.value = true
            pendingMissingOcrPackCodes = emptyList()
            activeSelectedAreaRect = null
            clearCroppedSessionCache()
            removeExpandPopupImmediate(service)
            val settings = ScreenTranslateEngine.loadSettings(service)
            val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
            val ocrScript = settings.ocrSourceScript

            delay(60L)

            // 1. Strictly resolve the active foreground TYPE_APPLICATION window & safeContentRect
            val activeAppContext = resolveActiveAppWindowAndSafeBounds(service)
            if (activeAppContext == null) {
                _isTranslating.value = false
                removeTranslationAndPillWindowsImmediate(service)
                cancelActiveTranslateNotification(service)
                requestTileStateRefresh(service)
                _lastStatusBanner.value = "Open an app screen first"
                Toast.makeText(service, "Open an app screen first", Toast.LENGTH_SHORT).show()
                return
            }

            activeTranslatedPackage = activeAppContext.packageName
            _lastStatusBanner.value = "Scanning screen..."

            // Show or update Window B control pill in "Scanning..." state
            showOrUpdateControlPillWindowB(
                service = service,
                statusText = "Scanning…",
                ocrScript = ocrScript,
                targetLang = targetLangObj,
                hasBlocks = false,
                missingOcrHint = null
            )
            postActiveTranslateNotification(service, targetLangObj)
            requestTileStateRefresh(service)

            // 2. Extract Accessibility text nodes AND detect if the active window has a large photo/media container
            val a11yScrape = withContext(Dispatchers.Default) {
                collectVisibleTextNodesFromActiveApp(service, activeAppContext)
            }

            // Smart Context Hint: inspect Accessibility text already on screen (e.g. Instagram Tamil caption
            // below a Tamil news image, or Hindi/Urdu WhatsApp messages) to prioritize that script automatically.
            val pageContextScript = if (ocrScript == OcrSourceScript.AUTO && a11yScrape.blocks.isNotEmpty()) {
                ScreenTranslateOcrManager.detectPageContextScript(
                    texts = a11yScrape.blocks.map { it.originalText },
                    targetLang = settings.targetLang
                )
            } else {
                null
            }

            var rawBlocks = a11yScrape.blocks
            var missingOcrCodes: List<String> = emptyList()
            var missingOcrLabel: String? = null
            var ocrErrorStatus: String? = null
            var detectedContextScript: OcrSourceScript? = pageContextScript

            // 3. ALWAYS run screenshot Image OCR when:
            //    - Accessibility found < 8 substantial text blocks (excluding short UI chrome/timestamps), OR
            //    - The active window contains a large ImageView / PhotoView / WebView / SurfaceView (>30% of safeContentRect), OR
            //    - The user tapped Re-scan (forceFullImageOcr == true), OR
            //    - A specific image OCR script (like Urdu/Arabic or Tamil) is selected.
            val shouldRunImageOcr = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (
                a11yScrape.substantialBlockCount < 8 ||
                    a11yScrape.hasLargeMediaOrImageContainer ||
                    forceFullImageOcr ||
                    ocrScript != OcrSourceScript.AUTO ||
                    pageContextScript != null
                )

            if (shouldRunImageOcr) {
                showOrUpdateControlPillWindowB(
                    service = service,
                    statusText = "Scanning image…",
                    ocrScript = ocrScript,
                    targetLang = targetLangObj,
                    hasBlocks = false,
                    missingOcrHint = null
                )
                val ocrRes = captureCleanScreenshotAndRunMultiScriptOcr(
                    service = service,
                    safeContentRect = activeAppContext.safeContentRect,
                    excludedRects = activeAppContext.excludedRects,
                    ocrScript = ocrScript,
                    sourceLang = settings.sourceLang,
                    targetLangObj = targetLangObj,
                    pageScriptHint = pageContextScript
                )
                missingOcrCodes = ocrRes.missingOcrPackCodes
                missingOcrLabel = ocrRes.missingOcrPackLabel
                ocrErrorStatus = ocrRes.ocrErrorStatus
                detectedContextScript = ocrRes.detectedContextScript ?: pageContextScript
                if (ocrRes.blocks.isNotEmpty()) {
                    rawBlocks = mergeTextBlocksWithIoU(rawBlocks, ocrRes.blocks)
                }
            }

            // 4. Filter out blocks that are ALREADY in the target language
            val foreignBlocks = withContext(Dispatchers.Default) {
                rawBlocks.filterNot { block ->
                    ScreenTranslateOcrManager.isTextAlreadyInTargetLanguage(
                        text = block.originalText,
                        targetLang = settings.targetLang
                    )
                }
            }

            if (foreignBlocks.isEmpty()) {
                _isTranslating.value = false
                _isOverlayShowing.value = true
                currentBlocks = emptyList()
                translationOverlayView?.updateBlocks(emptyList(), hidden = true)

                if (missingOcrCodes.isNotEmpty() && !missingOcrLabel.isNullOrBlank()) {
                    pendingMissingOcrPackCodes = missingOcrCodes
                    _lastStatusBanner.value = "No foreign text • $missingOcrLabel"
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = ocrErrorStatus ?: "No foreign text • Try Tamil/Urdu",
                        ocrScript = ocrScript,
                        targetLang = targetLangObj,
                        hasBlocks = false,
                        missingOcrHint = missingOcrLabel
                    )
                } else {
                    val statusMsg = ocrErrorStatus ?: "No foreign text • Try Tamil/Urdu"
                    _lastStatusBanner.value = ocrErrorStatus ?: if (rawBlocks.isNotEmpty()) {
                        "Screen text is already in ${targetLangObj.name} — tap Tamil/Urdu on pill for dark posters"
                    } else {
                        "No foreign text found — tap Tamil/Urdu on pill to force photo OCR"
                    }
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = statusMsg,
                        ocrScript = ocrScript,
                        targetLang = targetLangObj,
                        hasBlocks = false,
                        missingOcrHint = null
                    )
                }
                return
            }

            // Update pill inline status to "Translating X blocks..."
            val translatingStatus = if (foreignBlocks.size == 1) {
                "Translating 1 block…"
            } else {
                "Translating ${foreignBlocks.size} blocks…"
            }
            showOrUpdateControlPillWindowB(
                service = service,
                statusText = translatingStatus,
                ocrScript = ocrScript,
                targetLang = targetLangObj,
                hasBlocks = false,
                missingOcrHint = null
            )

            // Determine effective source language when a specific OCR script or Smart Context hint was used
            val resolvedScriptHint = if (ocrScript != OcrSourceScript.AUTO) ocrScript else detectedContextScript
            val effectiveSourceLang = when {
                !settings.sourceLang.equals("auto", ignoreCase = true) -> settings.sourceLang
                resolvedScriptHint?.languageCodeHint() != null &&
                    !resolvedScriptHint.languageCodeHint().equals(settings.targetLang, ignoreCase = true) ->
                    resolvedScriptHint.languageCodeHint()!!
                else -> "auto"
            }

            val originals = foreignBlocks.map { it.originalText }
            val (translatedList, engineBadge) = ScreenTranslateEngine.translateBatch(
                texts = originals,
                sourceLang = effectiveSourceLang,
                targetLang = settings.targetLang,
                mode = settings.mode
            )
            activeEngineBadge = engineBadge

            // 5. Post-translation filter: skip drawing an overlay box for any item whose translated output
            //    equals the original text (case-insensitive trimmed).
            val meaningfulTranslatedBlocks = foreignBlocks.mapIndexedNotNull { idx, block ->
                val trans = translatedList.getOrNull(idx)?.trim().orEmpty()
                val orig = block.originalText.trim()
                if (trans.isEmpty() || trans.equals(orig, ignoreCase = true)) {
                    null
                } else {
                    block.copy(translatedText = trans)
                }
            }

            currentBlocks = meaningfulTranslatedBlocks
            labelsHidden = false
            _isTranslating.value = false
            _isOverlayShowing.value = true

            if (meaningfulTranslatedBlocks.isEmpty()) {
                _lastStatusBanner.value = "No foreign text needed translation"
                translationOverlayView?.updateBlocks(emptyList(), hidden = true)
                showOrUpdateControlPillWindowB(
                    service = service,
                    statusText = "No foreign text • Try Tamil/Urdu",
                    ocrScript = ocrScript,
                    targetLang = targetLangObj,
                    hasBlocks = false,
                    missingOcrHint = null
                )
                return
            }

            _lastStatusBanner.value = "Translated ${meaningfulTranslatedBlocks.size} blocks to ${targetLangObj.name} ($engineBadge)"

            // Render Window A (strictly FLAG_NOT_TOUCHABLE passthrough canvas)
            renderPassthroughTranslationCanvasWindowA(
                service = service,
                blocks = meaningfulTranslatedBlocks,
                safeContentRect = activeAppContext.safeContentRect,
                opacity = settings.overlayOpacity
            )

            // Update Window B (compact WRAP_CONTENT floating control pill)
            val blockCountText = if (meaningfulTranslatedBlocks.size == 1) "1 block" else "${meaningfulTranslatedBlocks.size} blocks"
            showOrUpdateControlPillWindowB(
                service = service,
                statusText = blockCountText,
                ocrScript = ocrScript,
                targetLang = targetLangObj,
                hasBlocks = true,
                missingOcrHint = null
            )
            postActiveTranslateNotification(service, targetLangObj)
            requestTileStateRefresh(service)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            stopAndClearAll(service)
        }
    }

    /**
     * Cycles the OCR Source Script chip directly on the floating pill
     * (`Auto` -> `Urdu/Arabic` -> `Tamil` -> `Hindi` -> `English` when target != en),
     * auto-downloads any missing compact `tessdata_fast` pack on demand, and immediately re-scans
     * (reusing the cached cropped area bitmap if currently in Area Result Mode!).
     */
    private fun cycleOcrSourceScriptInPlace(service: AccessibilityService) {
        val currentSettings = ScreenTranslateEngine.loadSettings(service)
        val pillScripts = buildList {
            add(OcrSourceScript.AUTO)
            add(OcrSourceScript.ARABIC_URDU)
            add(OcrSourceScript.TAMIL)
            add(OcrSourceScript.HINDI)
            if (!currentSettings.targetLang.equals("en", ignoreCase = true)) {
                add(OcrSourceScript.ENGLISH)
            }
        }
        val curIdx = pillScripts.indexOf(currentSettings.ocrSourceScript).coerceAtLeast(0)
        val nextScript = pillScripts[(curIdx + 1) % pillScripts.size]
        val updated = ScreenTranslateEngine.updateSettings(service) {
            it.copy(ocrSourceScript = nextScript)
        }

        val activeAreaSession = cachedAreaSession
        if (activeAreaSession != null && !activeAreaSession.croppedBitmap.isRecycled) {
            activeScanJob?.cancel()
            activeScanJob = scope.launch {
                try {
                    _isTranslating.value = true
                    val targetLangObj = ScreenTranslateEngine.languageByCode(updated.targetLang)
                    val neededCodes = nextScript.requiredTessCodes
                    val missingCodes = neededCodes.filterNot { ScreenTranslateOcrManager.isTessPackInstalled(service, it) }
                    if (missingCodes.isNotEmpty() && ScreenTranslateOcrManager.isNetworkAvailable(service)) {
                        showOrUpdateControlPillWindowB(
                            service = service,
                            statusText = "Downloading ${nextScript.pillLabel} OCR…",
                            ocrScript = nextScript,
                            targetLang = targetLangObj,
                            hasBlocks = currentBlocks.isNotEmpty(),
                            missingOcrHint = null,
                            areaRectForAnchor = activeAreaSession.cropRect
                        )
                        ScreenTranslateOcrManager.downloadTessPacksBatch(service, missingCodes)
                    }
                    runOcrAndTranslateOnCachedArea(service, activeAreaSession, skipOcrUseA11yOnly = false)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    stopAndClearAll(service)
                }
            }
            return
        }

        val neededCodes = nextScript.requiredTessCodes
        val missingCodes = neededCodes.filterNot { ScreenTranslateOcrManager.isTessPackInstalled(service, it) }
        if (missingCodes.isNotEmpty() && ScreenTranslateOcrManager.isNetworkAvailable(service)) {
            activeScanJob?.cancel()
            activeScanJob = scope.launch {
                try {
                    val targetLangObj = ScreenTranslateEngine.languageByCode(updated.targetLang)
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = "Downloading ${nextScript.pillLabel} OCR…",
                        ocrScript = nextScript,
                        targetLang = targetLangObj,
                        hasBlocks = currentBlocks.isNotEmpty(),
                        missingOcrHint = null
                    )
                    ScreenTranslateOcrManager.downloadTessPacksBatch(service, missingCodes)
                    scanAndTranslateCurrentScreen(service, forceFullImageOcr = true)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    stopAndClearAll(service)
                }
            }
        } else {
            triggerLiveTranslateNow(delayMs = 80L, forceFullImageOcr = true)
        }
    }

    /**
     * Cycles target language on the fly from Window B (`English` -> `Hindi` -> `Tamil` -> `Urdu`)
     * and updates Window A in place (re-translating cached cropped blocks without re-cropping!).
     */
    private fun cycleTargetLanguageInPlace(service: AccessibilityService) {
        val currentSettings = ScreenTranslateEngine.loadSettings(service)
        val cycleOrder = listOf("en", "hi", "ta", "ur")
        val curIdx = cycleOrder.indexOfFirst { it.equals(currentSettings.targetLang, ignoreCase = true) }
        val nextCode = cycleOrder[(curIdx + 1) % cycleOrder.size]
        val updated = ScreenTranslateEngine.updateSettings(service) { it.copy(targetLang = nextCode) }
        val nextLang = ScreenTranslateEngine.languageByCode(updated.targetLang)

        val activeAreaSession = cachedAreaSession
        if (currentBlocks.isEmpty()) {
            if (activeAreaSession != null && !activeAreaSession.croppedBitmap.isRecycled) {
                activeScanJob?.cancel()
                activeScanJob = scope.launch {
                    try {
                        _isTranslating.value = true
                        withTimeout(8_000L) {
                            runOcrAndTranslateOnCachedArea(service, activeAreaSession, skipOcrUseA11yOnly = false)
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
                if (activeAreaSession != null) {
                    showAreaScanningPillWindowB(
                        service = service,
                        statusText = "Translating → ${nextLang.code.uppercase()}…",
                        areaRectForAnchor = activeAreaSession.cropRect
                    )
                } else {
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = "Translating ${currentBlocks.size} blocks…",
                        ocrScript = updated.ocrSourceScript,
                        targetLang = nextLang,
                        hasBlocks = true,
                        missingOcrHint = null
                    )
                }
                val outcome = withTimeout(8_000L) {
                    val originals = currentBlocks.map { it.originalText }
                    ScreenTranslateEngine.translateBatchDetailed(
                        texts = originals,
                        sourceLang = updated.sourceLang,
                        targetLang = updated.targetLang,
                        mode = updated.mode
                    )
                }
                val translatedList = outcome.translatedTexts
                activeEngineBadge = outcome.engineBadge
                val badgeSrc = (outcome.detectedSourceLangCode ?: activeDetectedSourceCode ?: "AUTO").uppercase()
                activeDetectedSourceCode = badgeSrc

                val updatedBlocks = currentBlocks.mapIndexed { idx, block ->
                    val trans = translatedList.getOrNull(idx)?.trim().orEmpty().ifEmpty { block.originalText }
                    block.copy(translatedText = trans)
                }
                currentBlocks = updatedBlocks
                labelsHidden = false
                _isTranslating.value = false

                if (activeAreaSession != null) {
                    val originalCombined = updatedBlocks.joinToString("\n") { it.originalText.trim() }
                    val translatedCombined = updatedBlocks.joinToString("\n") { it.translatedText.trim() }
                    cachedAreaSession = activeAreaSession.copy(
                        lastOriginalCombined = originalCombined,
                        lastTranslatedCombined = translatedCombined
                    )
                    translationOverlayView?.updateBlocks(
                        blocks = updatedBlocks,
                        hidden = false,
                        focusedAreaRect = activeAreaSession.cropRect,
                        focusedTranslatedText = translatedCombined,
                        isScanning = false
                    )
                    showAreaResultActionBarWindowB(
                        service = service,
                        sourceBadgeCode = badgeSrc,
                        targetLang = nextLang,
                        areaRectForAnchor = activeAreaSession.cropRect
                    )
                } else {
                    translationOverlayView?.updateBlocks(updatedBlocks, hidden = false)
                    val countLabel = if (updatedBlocks.size == 1) "1 block" else "${updatedBlocks.size} blocks"
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = countLabel,
                        ocrScript = updated.ocrSourceScript,
                        targetLang = nextLang,
                        hasBlocks = updatedBlocks.isNotEmpty(),
                        missingOcrHint = null
                    )
                }
                postActiveTranslateNotification(service, nextLang)
                requestTileStateRefresh(service)
            } catch (_: TimeoutCancellationException) {
                if (activeAreaSession != null) {
                    showAreaErrorState(service, activeAreaSession.cropRect, "Translation timed out — tap Retry")
                } else {
                    stopAndClearAll(service)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
    }

    /**
     * 1-tap handler when the user taps the missing OCR pack prompt chip on the floating pill:
     * downloads the required `tessdata_fast` pack(s) (`urd`, `ara`, `tam`, etc.) and automatically re-scans!
     */
    private fun downloadMissingOcrPacksAndRescan(service: AccessibilityService) {
        val codesToDownload = pendingMissingOcrPackCodes.ifEmpty { listOf("urd", "ara", "tam") }
        val activeAreaSession = cachedAreaSession
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                val settings = ScreenTranslateEngine.loadSettings(service)
                val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)
                showOrUpdateControlPillWindowB(
                    service = service,
                    statusText = "Downloading OCR…",
                    ocrScript = settings.ocrSourceScript,
                    targetLang = targetLangObj,
                    hasBlocks = false,
                    missingOcrHint = null,
                    areaRectForAnchor = activeAreaSession?.cropRect
                )
                val res = ScreenTranslateOcrManager.downloadTessPacksBatch(service, codesToDownload)
                if (res.isSuccess) {
                    Toast.makeText(service, "Image OCR pack ready! Re-scanning…", Toast.LENGTH_SHORT).show()
                    if (activeAreaSession != null && !activeAreaSession.croppedBitmap.isRecycled) {
                        runOcrAndTranslateOnCachedArea(service, activeAreaSession, skipOcrUseA11yOnly = false)
                    } else {
                        scanAndTranslateCurrentScreen(service, forceFullImageOcr = true)
                    }
                } else {
                    showOrUpdateControlPillWindowB(
                        service = service,
                        statusText = "Download failed",
                        ocrScript = settings.ocrSourceScript,
                        targetLang = targetLangObj,
                        hasBlocks = false,
                        missingOcrHint = "Check internet & tap to retry OCR pack",
                        areaRectForAnchor = activeAreaSession?.cropRect
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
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

        var safeLeft = rawAppBounds.left.coerceIn(0, screenW)
        var safeTop = max(rawAppBounds.top, statusBarInsetPx).coerceIn(0, screenH)
        var safeRight = rawAppBounds.right.coerceIn(0, screenW)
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

    /**
     * Traverses ONLY the active application window within `safeContentRect` AND detects whether
     * a large `ImageView`, `PhotoView`, `WebView`, `SurfaceView`, or media container (>30% of `safeContentRect`)
     * is present on screen.
     */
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

            // Detect ImageView / PhotoView / WebView / SurfaceView / media containers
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
                        // Count as a substantial content block if it has > 18 chars or >= 3 words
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

    /**
     * Temporarily hides both `translationOverlayView` and `controlPillView` (`View.INVISIBLE`),
     * waits 80ms for a clean frame so we never screenshot our own overlay, calls `takeScreenshot()`,
     * immediately restores the floating pill in `"Scanning..."` state, crops the bitmap strictly
     * to `safeContentRect`, and runs multi-script OCR (ML Kit + Tesseract4Android).
     */
    private suspend fun captureCleanScreenshotAndRunMultiScriptOcr(
        service: AccessibilityService,
        safeContentRect: Rect,
        excludedRects: List<Rect>,
        ocrScript: OcrSourceScript,
        sourceLang: String,
        targetLangObj: ScreenTranslateLanguage,
        pageScriptHint: OcrSourceScript? = null
    ): MultiScriptOcrResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return MultiScriptOcrResult(emptyList())
        }

        // Hide our overlay views before capturing screenshot
        translationOverlayView?.visibility = View.INVISIBLE
        controlPillView?.visibility = View.INVISIBLE
        floatingBubbleView?.visibility = View.INVISIBLE

        delay(85L)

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

        // Immediately restore the floating control pill in "Scanning image..." state
        controlPillView?.visibility = View.VISIBLE
        if (ScreenTranslateEngine.loadSettings(service).floatingBubbleEnabled) {
            floatingBubbleView?.visibility = View.VISIBLE
        }
        val initialOcrLabel = when {
            ocrScript != OcrSourceScript.AUTO -> "OCR (${ocrScript.pillLabel})…"
            pageScriptHint != null -> "OCR (${pageScriptHint.pillLabel})…"
            else -> "Scanning image…"
        }
        showOrUpdateControlPillWindowB(
            service = service,
            statusText = initialOcrLabel,
            ocrScript = ocrScript,
            targetLang = targetLangObj,
            hasBlocks = false,
            missingOcrHint = null
        )

        if (fullBitmap == null) {
            translationOverlayView?.visibility = View.VISIBLE
            return MultiScriptOcrResult(emptyList())
        }

        var croppedBitmap: Bitmap? = null
        return try {
            val cropLeft = safeContentRect.left.coerceIn(0, fullBitmap.width - 1)
            val cropTop = safeContentRect.top.coerceIn(0, fullBitmap.height - 1)
            val cropWidth = safeContentRect.width().coerceIn(1, fullBitmap.width - cropLeft)
            val cropHeight = safeContentRect.height().coerceIn(1, fullBitmap.height - cropTop)

            if (cropWidth < 60 || cropHeight < 60) {
                return MultiScriptOcrResult(emptyList())
            }

            croppedBitmap = Bitmap.createBitmap(fullBitmap, cropLeft, cropTop, cropWidth, cropHeight)

            val rawOcrResult = ScreenTranslateOcrManager.runMultiScriptImageOcr(
                context = service,
                croppedBitmap = croppedBitmap,
                cropLeft = cropLeft,
                cropTop = cropTop,
                safeContentRect = safeContentRect,
                ocrScript = ocrScript,
                sourceLang = sourceLang,
                pageScriptHint = pageScriptHint,
                onStageStatus = { stageStatus ->
                    withContext(Dispatchers.Main.immediate) {
                        showOrUpdateControlPillWindowB(
                            service = service,
                            statusText = stageStatus,
                            ocrScript = ocrScript,
                            targetLang = targetLangObj,
                            hasBlocks = false,
                            missingOcrHint = null
                        )
                    }
                }
            )

            val safeFiltered = rawOcrResult.blocks.filter { block ->
                isRectStrictlyInsideSafeAppArea(
                    rect = block.boundsInScreen,
                    safeContentRect = safeContentRect,
                    excludedRects = excludedRects
                )
            }
            rawOcrResult.copy(blocks = safeFiltered)
        } finally {
            translationOverlayView?.visibility = View.VISIBLE
            runCatching {
                if (croppedBitmap != null && croppedBitmap !== fullBitmap) {
                    croppedBitmap.recycle()
                }
            }
            runCatching { fullBitmap.recycle() }
        }
    }

    /**
     * Merges Accessibility text blocks and OCR text blocks cleanly:
     * if an OCR box overlaps an existing Accessibility box (>50% IoU), keeps one without duplicating.
     */
    private fun mergeTextBlocksWithIoU(
        accessibilityBlocks: List<CapturedScreenTextBlock>,
        ocrBlocks: List<CapturedScreenTextBlock>
    ): List<CapturedScreenTextBlock> {
        val merged = accessibilityBlocks.toMutableList()
        for (ocrCand in ocrBlocks) {
            val duplicateIdx = merged.indexOfFirst { existing ->
                ScreenTranslateOcrManager.computeIoU(existing.boundsInScreen, ocrCand.boundsInScreen) > 0.50f ||
                    (existing.originalText.equals(ocrCand.originalText, ignoreCase = true) &&
                        abs(existing.boundsInScreen.top - ocrCand.boundsInScreen.top) < 32)
            }
            if (duplicateIdx < 0 && merged.size < 45) {
                merged += ocrCand
            }
        }
        return merged.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
    }

    /**
     * Window A — Touch-Passthrough Translation Canvas (`translationOverlayView`).
     * Full-screen `MATCH_PARENT` x `MATCH_PARENT`, `TYPE_ACCESSIBILITY_OVERLAY`, `PixelFormat.TRANSLUCENT`.
     * Flags strictly include `FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_LAYOUT_IN_SCREEN`
     * with ZERO touch listeners so all touches, swipes, back gestures, and shade pull-downs pass straight through.
     */
    private fun renderPassthroughTranslationCanvasWindowA(
        service: AccessibilityService,
        blocks: List<CapturedScreenTextBlock>,
        safeContentRect: Rect,
        opacity: Float,
        focusedAreaRect: Rect? = null,
        focusedTranslatedText: String? = null,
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
                focusedTranslatedText = focusedTranslatedText,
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
            initialFocusedTranslatedText = focusedTranslatedText,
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
            controlPillView?.let { pill ->
                runCatching {
                    wm.removeViewImmediate(pill)
                    wm.addView(pill, pill.layoutParams)
                }
            }
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    private fun buildAreaAnchoredWindowBParams(
        service: AccessibilityService,
        areaRectForAnchor: Rect,
        approxBarWidthPx: Int,
        approxBarHeightPx: Int
    ): WindowManager.LayoutParams {
        val dp = service.resources.displayMetrics.density
        val metrics = service.resources.displayMetrics
        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)

        val spaceBelow = (metrics.heightPixels - navBarInsetPx) - areaRectForAnchor.bottom
        val spaceAbove = areaRectForAnchor.top - statusBarInsetPx
        val yPos = if (spaceBelow >= approxBarHeightPx + (12 * dp).toInt() || spaceBelow >= spaceAbove) {
            (areaRectForAnchor.bottom + (8 * dp).toInt()).coerceIn(
                statusBarInsetPx + (8 * dp).toInt(),
                (metrics.heightPixels - navBarInsetPx - approxBarHeightPx - (8 * dp).toInt())
                    .coerceAtLeast(statusBarInsetPx + (8 * dp).toInt())
            )
        } else {
            (areaRectForAnchor.top - approxBarHeightPx - (8 * dp).toInt()).coerceIn(
                statusBarInsetPx + (8 * dp).toInt(),
                (metrics.heightPixels - navBarInsetPx - approxBarHeightPx - (8 * dp).toInt())
                    .coerceAtLeast(statusBarInsetPx + (8 * dp).toInt())
            )
        }
        val xPos = (areaRectForAnchor.centerX() - approxBarWidthPx / 2).coerceIn(
            (8 * dp).toInt(),
            (metrics.widthPixels - approxBarWidthPx - (8 * dp).toInt()).coerceAtLeast((8 * dp).toInt())
        )
        val windowBFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            windowBFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = xPos
            y = yPos
        }
    }

    /**
     * Compact `WRAP_CONTENT` Window B pill shown while scanning `areaRectForAnchor`:
     * displays crisp single-line status + **`Cancel ×`** button with generous padding.
     */
    private fun showAreaScanningPillWindowB(
        service: AccessibilityService,
        statusText: String,
        areaRectForAnchor: Rect
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density

        val existing = controlPillView
        if (existing != null && (existing.tag as? String) == "mode_scan_area") {
            existing.visibility = View.VISIBLE
            existing.findViewWithTag<TextView>("scan_status_tv")?.text = statusText
            return
        }
        existing?.let { runCatching { wm.removeViewImmediate(it) } }
        controlPillView = null

        val pill = LinearLayout(service).apply {
            tag = "mode_scan_area"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((14 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#F512151E"))
                setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        val statusTv = TextView(service).apply {
            tag = "scan_status_tv"
            text = statusText
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (10 * dp).toInt() }
        }
        pill.addView(statusTv)

        val cancelTv = TextView(service).apply {
            text = "Cancel ×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2AF87171"))
                setStroke((1 * dp).toInt(), Color.parseColor("#66F87171"))
            }
            setOnClickListener { stopAndClearAll(service) }
        }
        pill.addView(cancelTv)

        val params = buildAreaAnchoredWindowBParams(
            service = service,
            areaRectForAnchor = areaRectForAnchor,
            approxBarWidthPx = (220 * dp).toInt(),
            approxBarHeightPx = (44 * dp).toInt()
        )
        runCatching {
            wm.addView(pill, params)
            controlPillView = pill
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    /**
     * Compact `WRAP_CONTENT` Window B bar shown on timeout, OCR download error, or 0 readable text:
     * displays a clear message with **`Retry`** and **`×`** buttons (and **`Mark New`**).
     */
    private fun showAreaErrorPillWindowB(
        service: AccessibilityService,
        errorText: String,
        areaRectForAnchor: Rect
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density

        controlPillView?.let { runCatching { wm.removeViewImmediate(it) } }
        controlPillView = null

        val container = LinearLayout(service).apply {
            tag = "mode_error_area"
            orientation = LinearLayout.VERTICAL
            setPadding((12 * dp).toInt(), (9 * dp).toInt(), (12 * dp).toInt(), (9 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#FA12151E"))
                setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.parseColor("#FBBF24"))
            }
            elevation = 14 * dp
        }

        val msgTv = TextView(service).apply {
            text = errorText
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, (7 * dp).toInt())
        }
        container.addView(msgTv)

        val btnRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val markNewTv = TextView(service).apply {
            text = "Mark New"
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#1E2434"))
                setStroke((1 * dp).toInt(), Color.parseColor("#334155"))
            }
            setOnClickListener {
                activeScanJob?.cancel()
                activeScanJob = scope.launch { openAreaSelectorOverlay(service) }
            }
        }
        btnRow.addView(markNewTv)

        val retryTv = TextView(service).apply {
            text = "Retry"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((12 * dp).toInt(), (5 * dp).toInt(), (12 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                val cached = cachedAreaSession
                if (cached != null && !cached.croppedBitmap.isRecycled && cached.croppedBitmap.width > 1) {
                    activeScanJob?.cancel()
                    activeScanJob = scope.launch {
                        try {
                            _isTranslating.value = true
                            renderPassthroughTranslationCanvasWindowA(
                                service = service,
                                blocks = emptyList(),
                                safeContentRect = cached.safeContentRect,
                                opacity = ScreenTranslateEngine.loadSettings(service).overlayOpacity,
                                focusedAreaRect = cached.cropRect,
                                focusedTranslatedText = null,
                                isScanning = true
                            )
                            showAreaScanningPillWindowB(service, "Retrying…", cached.cropRect)
                            withTimeout(8_000L) {
                                runOcrAndTranslateOnCachedArea(service, cached, skipOcrUseA11yOnly = false)
                            }
                        } catch (_: TimeoutCancellationException) {
                            showAreaErrorState(service, cached.cropRect, "Scan timed out — tap Retry")
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            showAreaErrorState(service, cached.cropRect, "No readable text found in this area")
                        }
                    }
                } else {
                    launchTranslateSelectedArea(service, areaRectForAnchor)
                }
            }
        }
        btnRow.addView(retryTv)

        val closeTv = TextView(service).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (4 * dp).toInt(), (10 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 12 * dp
                setColor(Color.parseColor("#2AF87171"))
            }
            setOnClickListener { stopAndClearAll(service) }
        }
        btnRow.addView(closeTv)
        container.addView(btnRow)

        val params = buildAreaAnchoredWindowBParams(
            service = service,
            areaRectForAnchor = areaRectForAnchor,
            approxBarWidthPx = (268 * dp).toInt(),
            approxBarHeightPx = (78 * dp).toInt()
        )
        runCatching {
            wm.addView(container, params)
            controlPillView = container
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    /**
     * Compact `WRAP_CONTENT` Result Window B (`FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL`)
     * anchored neatly above or below `areaRectForAnchor` with generous padding, showing:
     * `[TA → EN]` `[Mark New]` `[Copy]` `[×]`.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showAreaResultActionBarWindowB(
        service: AccessibilityService,
        sourceBadgeCode: String,
        targetLang: ScreenTranslateLanguage,
        areaRectForAnchor: Rect
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density
        val metrics = service.resources.displayMetrics

        controlPillView?.let { runCatching { wm.removeViewImmediate(it) } }
        controlPillView = null

        val actionBar = LinearLayout(service).apply {
            tag = "mode_result_area"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#FA12151E"))
                setStroke((1.2f * dp).toInt().coerceAtLeast(1), Color.parseColor("#38BDF8"))
            }
            elevation = 14 * dp
        }

        // Detected language badge (e.g. "TA → EN"), tapping swaps target language in place
        val badgeTv = TextView(service).apply {
            tag = "area_lang_badge"
            text = "$sourceBadgeCode → ${targetLang.code.uppercase()}"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((9 * dp).toInt(), (5 * dp).toInt(), (9 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2438BDF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5538BDF8"))
            }
            setOnClickListener {
                cycleTargetLanguageInPlace(service)
            }
        }
        actionBar.addView(badgeTv)

        val markNewTv = TextView(service).apply {
            text = "Mark New"
            setTextColor(Color.parseColor("#04121D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#38BDF8"))
            }
            setOnClickListener {
                activeScanJob?.cancel()
                activeScanJob = scope.launch {
                    openAreaSelectorOverlay(service)
                }
            }
        }
        actionBar.addView(markNewTv)

        val copyTv = TextView(service).apply {
            text = "Copy"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = (6 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2234D399"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5534D399"))
            }
            setOnClickListener {
                copyCurrentTranslatedText(service)
            }
        }
        actionBar.addView(copyTv)

        val closeTv = TextView(service).apply {
            text = "×"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            setPadding((9 * dp).toInt(), (3 * dp).toInt(), (9 * dp).toInt(), (3 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 999 * dp
                setColor(Color.parseColor("#2AF87171"))
            }
            setOnClickListener { stopAndClearAll(service) }
        }
        actionBar.addView(closeTv)

        val params = buildAreaAnchoredWindowBParams(
            service = service,
            areaRectForAnchor = areaRectForAnchor,
            approxBarWidthPx = (290 * dp).toInt(),
            approxBarHeightPx = (48 * dp).toInt()
        )

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        actionBar.setOnTouchListener { _, ev ->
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
                        params.x = (startX + dx).coerceIn((4 * dp).toInt(), (metrics.widthPixels - (80 * dp).toInt()).coerceAtLeast((4 * dp).toInt()))
                        params.y = (startY + dy).coerceIn((36 * dp).toInt(), metrics.heightPixels - (80 * dp).toInt())
                        runCatching { wm.updateViewLayout(actionBar, params) }
                        true
                    } else false
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(actionBar, params)
            controlPillView = actionBar
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    /**
     * Window B — Compact Draggable Control Bar (`controlPillView`).
     * Strictly `WRAP_CONTENT` x `WRAP_CONTENT` with `FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL`.
     *
     * In **Area Result Mode** (`areaRectForAnchor != null`):
     * - Positioned neatly just above or below `selectedRect` (clamped inside screen safe bounds)
     * - Shows **`Select New`**, **`Script -> Target`** chips, **`Copy`**, **`Expand`**, and **`×` Close**.
     * In **Full Screen Mode**:
     * - Anchored `Gravity.TOP or Gravity.END` with **`Script -> Target`**, **`Hide/Show`**, **`Re-scan`**, **`Area`**, and **`×` Close**.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showOrUpdateControlPillWindowB(
        service: AccessibilityService,
        statusText: String,
        ocrScript: OcrSourceScript,
        targetLang: ScreenTranslateLanguage,
        hasBlocks: Boolean,
        missingOcrHint: String?,
        areaRectForAnchor: Rect? = activeSelectedAreaRect
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density
        val isAreaMode = areaRectForAnchor != null

        controlPillView?.let { existing ->
            val wasAreaMode = (existing.tag as? String) == "mode_area"
            if (wasAreaMode == isAreaMode) {
                existing.visibility = View.VISIBLE
                val statusTv = existing.findViewWithTag<TextView>("pill_status_tv")
                val scriptChipTv = existing.findViewWithTag<TextView>("pill_script_chip")
                val langChipTv = existing.findViewWithTag<TextView>("pill_lang_chip")
                val hideShowTv = existing.findViewWithTag<TextView>("pill_hide_show")
                val copyTv = existing.findViewWithTag<TextView>("pill_copy")
                val expandTv = existing.findViewWithTag<TextView>("pill_expand")
                val missingOcrTv = existing.findViewWithTag<TextView>("pill_missing_ocr")

                statusTv?.text = statusText
                scriptChipTv?.text = ocrScript.pillLabel
                langChipTv?.text = "→ ${targetLang.code.uppercase()}"
                hideShowTv?.visibility = if (!isAreaMode && hasBlocks) View.VISIBLE else View.GONE
                hideShowTv?.text = if (labelsHidden) "Show" else "Hide"
                copyTv?.visibility = if (isAreaMode && hasBlocks) View.VISIBLE else View.GONE
                expandTv?.visibility = if (isAreaMode && hasBlocks) View.VISIBLE else View.GONE

                if (!missingOcrHint.isNullOrBlank()) {
                    missingOcrTv?.text = "⬇ $missingOcrHint"
                    missingOcrTv?.visibility = View.VISIBLE
                } else {
                    missingOcrTv?.visibility = View.GONE
                }
                return
            } else {
                runCatching { wm.removeViewImmediate(existing) }
                controlPillView = null
            }
        }

        val rootPillContainer = LinearLayout(service).apply {
            tag = if (isAreaMode) "mode_area" else "mode_full"
            orientation = LinearLayout.VERTICAL
            gravity = if (isAreaMode) Gravity.CENTER_HORIZONTAL else Gravity.END
        }

        val pillLayout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#FA12151E"))
                setStroke(
                    (1 * dp).toInt().coerceAtLeast(1),
                    if (isAreaMode) Color.parseColor("#38BDF8") else Color.parseColor("#2D3548")
                )
            }
            elevation = 12 * dp
        }

        // Row 1: Live Status + Close `×`
        val statusHeaderRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, (4 * dp).toInt())
        }

        val statusTv = TextView(service).apply {
            tag = "pill_status_tv"
            text = statusText
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = (240 * dp).toInt()
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply { marginEnd = (6 * dp).toInt() }
        }
        statusHeaderRow.addView(statusTv)

        val closeTv = TextView(service).apply {
            tag = "pill_close"
            text = "×"
            setTextColor(Color.parseColor("#F87171"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((6 * dp).toInt(), 0, (2 * dp).toInt(), 0)
            setOnClickListener {
                stopAndClearAll(service)
            }
        }
        statusHeaderRow.addView(closeTv)
        pillLayout.addView(statusHeaderRow)

        // Row 2: Compact Action Chips
        val actionsRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        if (isAreaMode) {
            val selectNewTv = TextView(service).apply {
                tag = "pill_select_new"
                text = "Select New"
                setTextColor(Color.parseColor("#04121D"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (4 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setColor(Color.parseColor("#38BDF8"))
                }
                setOnClickListener {
                    activeScanJob?.cancel()
                    activeScanJob = scope.launch {
                        openAreaSelectorOverlay(service)
                    }
                }
            }
            actionsRow.addView(selectNewTv)
        }

        // Source Script chip (Auto / Urdu-Arabic / Tamil / Hindi / English)
        val scriptChipTv = TextView(service).apply {
            tag = "pill_script_chip"
            text = ocrScript.pillLabel
            setTextColor(Color.parseColor("#A5B4FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 10 * dp
                setColor(Color.parseColor("#24818CF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#55818CF8"))
            }
            setOnClickListener {
                cycleOcrSourceScriptInPlace(service)
            }
        }
        actionsRow.addView(scriptChipTv)

        // Target Language chip (-> EN / HI / TA / UR)
        val langChipTv = TextView(service).apply {
            tag = "pill_lang_chip"
            text = "→ ${targetLang.code.uppercase()}"
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (4 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 10 * dp
                setColor(Color.parseColor("#2438BDF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5538BDF8"))
            }
            setOnClickListener {
                cycleTargetLanguageInPlace(service)
            }
        }
        actionsRow.addView(langChipTv)

        if (isAreaMode) {
            val copyTv = TextView(service).apply {
                tag = "pill_copy"
                text = "Copy"
                visibility = if (hasBlocks) View.VISIBLE else View.GONE
                setTextColor(Color.parseColor("#34D399"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (4 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setColor(Color.parseColor("#2234D399"))
                }
                setOnClickListener {
                    copyCurrentTranslatedText(service)
                }
            }
            actionsRow.addView(copyTv)

            val expandTv = TextView(service).apply {
                tag = "pill_expand"
                text = "Expand"
                visibility = if (hasBlocks) View.VISIBLE else View.GONE
                setTextColor(Color.parseColor("#FBBF24"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (4 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setColor(Color.parseColor("#22FBBF24"))
                }
                setOnClickListener {
                    showExpandTranslationPopup(service)
                }
            }
            actionsRow.addView(expandTv)
        } else {
            val hideShowTv = TextView(service).apply {
                tag = "pill_hide_show"
                text = if (labelsHidden) "Show" else "Hide"
                visibility = if (hasBlocks) View.VISIBLE else View.GONE
                setTextColor(Color.parseColor("#FBBF24"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (4 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setColor(Color.parseColor("#22FBBF24"))
                }
                setOnClickListener {
                    labelsHidden = !labelsHidden
                    text = if (labelsHidden) "Show" else "Hide"
                    translationOverlayView?.updateBlocks(
                        blocks = currentBlocks,
                        hidden = labelsHidden
                    )
                }
            }
            actionsRow.addView(hideShowTv)

            val rescanTv = TextView(service).apply {
                tag = "pill_rescan"
                text = "Re-scan"
                setTextColor(Color.parseColor("#34D399"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding((7 * dp).toInt(), (3 * dp).toInt(), (7 * dp).toInt(), (3 * dp).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (4 * dp).toInt() }
                background = GradientDrawable().apply {
                    cornerRadius = 10 * dp
                    setColor(Color.parseColor("#2234D399"))
                }
                setOnClickListener {
                    triggerLiveTranslateNow(delayMs = 80L, forceFullImageOcr = true)
                }
            }
            actionsRow.addView(rescanTv)
        }

        pillLayout.addView(actionsRow)
        rootPillContainer.addView(pillLayout)

        // Smart non-blocking 1-tap prompt chip when an Arabic/Urdu/Tamil OCR pack is missing
        val missingOcrTv = TextView(service).apply {
            tag = "pill_missing_ocr"
            text = if (!missingOcrHint.isNullOrBlank()) "⬇ $missingOcrHint" else ""
            visibility = if (!missingOcrHint.isNullOrBlank()) View.VISIBLE else View.GONE
            setTextColor(Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((10 * dp).toInt(), (5 * dp).toInt(), (10 * dp).toInt(), (5 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (4 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 16 * dp
                setColor(Color.parseColor("#F2141824"))
                setStroke((1 * dp).toInt(), Color.parseColor("#77FBBF24"))
            }
            setOnClickListener {
                downloadMissingOcrPacksAndRescan(service)
            }
        }
        rootPillContainer.addView(missingOcrTv)

        val windowBFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL

        val metrics = service.resources.displayMetrics
        val (statusBarInsetPx, navBarInsetPx) = computeSystemBarInsetsPx(service, dp)
        val approxBarHeight = (74 * dp).toInt()
        val approxBarWidth = (290 * dp).toInt()

        val params = if (isAreaMode && areaRectForAnchor != null) {
            val spaceBelow = (metrics.heightPixels - navBarInsetPx) - areaRectForAnchor.bottom
            val spaceAbove = areaRectForAnchor.top - statusBarInsetPx
            val yPos = if (spaceBelow >= approxBarHeight + (14 * dp).toInt() || spaceBelow >= spaceAbove) {
                (areaRectForAnchor.bottom + (8 * dp).toInt()).coerceIn(
                    statusBarInsetPx + (8 * dp).toInt(),
                    (metrics.heightPixels - navBarInsetPx - approxBarHeight - (8 * dp).toInt())
                        .coerceAtLeast(statusBarInsetPx + (8 * dp).toInt())
                )
            } else {
                (areaRectForAnchor.top - approxBarHeight - (8 * dp).toInt()).coerceIn(
                    statusBarInsetPx + (8 * dp).toInt(),
                    (metrics.heightPixels - navBarInsetPx - approxBarHeight - (8 * dp).toInt())
                        .coerceAtLeast(statusBarInsetPx + (8 * dp).toInt())
                )
            }
            val xPos = (areaRectForAnchor.centerX() - approxBarWidth / 2).coerceIn(
                (8 * dp).toInt(),
                (metrics.widthPixels - approxBarWidth - (8 * dp).toInt()).coerceAtLeast((8 * dp).toInt())
            )
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                windowBFlags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = xPos
                y = yPos
            }
        } else {
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                windowBFlags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = (10 * dp).toInt()
                y = (50 * dp).toInt()
            }
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        pillLayout.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = params.x
                    startY = params.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val rawDx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(rawDx) > 8 || abs(dy) > 8) {
                        params.x = if (isAreaMode) {
                            (startX + rawDx).coerceIn((4 * dp).toInt(), (metrics.widthPixels - (80 * dp).toInt()).coerceAtLeast((4 * dp).toInt()))
                        } else {
                            (startX - rawDx).coerceAtLeast((6 * dp).toInt())
                        }
                        params.y = (startY + dy).coerceIn(
                            (36 * dp).toInt(),
                            metrics.heightPixels - (96 * dp).toInt()
                        )
                        runCatching { wm.updateViewLayout(rootPillContainer, params) }
                        true
                    } else false
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(rootPillContainer, params)
            controlPillView = rootPillContainer
        }.onFailure {
            stopAndClearAll(service)
        }
    }

    private fun copyCurrentTranslatedText(service: Context, explicitText: String? = null) {
        val textToCopy = (explicitText
            ?: cachedAreaSession?.lastTranslatedCombined?.takeIf { it.isNotBlank() }
            ?: currentBlocks.joinToString("\n") { it.translatedText.trim() }).trim()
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

    private fun showExpandTranslationPopup(service: AccessibilityService) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        removeExpandPopupImmediate(service)

        val session = cachedAreaSession
        val originalText = session?.lastOriginalCombined?.takeIf { it.isNotBlank() }
            ?: currentBlocks.joinToString("\n") { it.originalText.trim() }
        val translatedText = session?.lastTranslatedCombined?.takeIf { it.isNotBlank() }
            ?: currentBlocks.joinToString("\n") { it.translatedText.trim() }

        if (translatedText.isBlank()) {
            Toast.makeText(service, "Nothing to expand yet", Toast.LENGTH_SHORT).show()
            return
        }

        val settings = ScreenTranslateEngine.loadSettings(service)
        val targetLang = ScreenTranslateEngine.languageByCode(settings.targetLang)
        val sourceLabel = settings.ocrSourceScript.pillLabel

        val popup = ExpandTranslationDetailView(
            context = service,
            originalText = originalText,
            translatedText = translatedText,
            sourceLabel = sourceLabel,
            targetLabel = targetLang.name,
            onCopy = { txt -> copyCurrentTranslatedText(service, txt) },
            onClose = { removeExpandPopupImmediate(service) }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        runCatching {
            wm.addView(popup, params)
            expandPopupView = popup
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
