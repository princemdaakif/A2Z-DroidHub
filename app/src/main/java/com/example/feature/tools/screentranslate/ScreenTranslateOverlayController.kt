package com.example.feature.tools.screentranslate

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.provider.Settings
import android.service.quicksettings.TileService
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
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

private data class ActiveAppWindowContext(
    val packageName: String,
    val rootNode: AccessibilityNodeInfo,
    val safeContentRect: Rect,
    val excludedRects: List<Rect>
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
 *    - Provides `×` Close, `Re-scan`, `Hide / Show` toggle, and Target Language quick-switch chip.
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

    // Optional tiny WRAP_CONTENT edge bubble when enabled in settings
    private var floatingBubbleView: View? = null

    private var screenOffReceiver: BroadcastReceiver? = null

    private val _isOverlayShowing = MutableStateFlow(false)
    val isOverlayShowing: StateFlow<Boolean> = _isOverlayShowing.asStateFlow()

    private val _isTranslating = MutableStateFlow(false)
    val isTranslating: StateFlow<Boolean> = _isTranslating.asStateFlow()

    private val _lastStatusBanner = MutableStateFlow("Ready to translate any app screen in place")
    val lastStatusBanner: StateFlow<String> = _lastStatusBanner.asStateFlow()

    private var currentBlocks: List<CapturedScreenTextBlock> = emptyList()
    private var labelsHidden: Boolean = false
    private var activeEngineBadge: String = "Auto"
    @Volatile private var activeTranslatedPackage: String? = null

    /**
     * Returns true if either Window A or Window B is currently attached or a scan is in progress.
     */
    fun isOverlayActive(): Boolean {
        return _isOverlayShowing.value ||
            _isTranslating.value ||
            translationOverlayView != null ||
            controlPillView != null
    }

    /**
     * Triggered when the user taps the Quick Settings "Screen Translate" tile.
     * - If overlays are already active, immediately turns translation OFF and removes both windows.
     * - Otherwise dismisses the notification shade and translates the foreground app screen in place.
     */
    fun triggerLiveTranslateFromTile(): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        if (isOverlayActive()) {
            stopAndClearAll(service)
            return true
        }
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                removeTranslationAndPillWindowsImmediate(service)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                    }
                    delay(420L)
                } else {
                    delay(260L)
                }
                scanAndTranslateCurrentScreen(service)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
        return true
    }

    /**
     * Triggered from the floating control pill Re-scan button, optional edge bubble, or in-app button.
     */
    fun triggerLiveTranslateNow(delayMs: Long = 120L): Boolean {
        val service = DroidHubAccessibilityService.getActiveInstance() ?: return false
        activeScanJob?.cancel()
        activeScanJob = scope.launch {
            try {
                removeTranslationAndPillWindowsImmediate(service)
                if (delayMs > 0L) delay(delayMs)
                scanAndTranslateCurrentScreen(service)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
        return true
    }

    /**
     * Fail-safe immediate cleanup: cancels any running job, removes BOTH Window A (`translationOverlayView`)
     * and Window B (`controlPillView`), cancels the ongoing "Stop Translate" notification, and updates the QS tile.
     */
    fun stopAndClearAll(context: Context? = DroidHubAccessibilityService.getActiveInstance()) {
        activeScanJob?.cancel()
        activeScanJob = null
        activeTranslatedPackage = null
        currentBlocks = emptyList()
        labelsHidden = false
        _isTranslating.value = false
        _isOverlayShowing.value = false
        _lastStatusBanner.value = "Screen translation stopped"

        val ctx = context ?: DroidHubAccessibilityService.getActiveInstance()
        if (ctx != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                removeTranslationAndPillWindowsImmediate(ctx)
            } else {
                mainHandler.post { removeTranslationAndPillWindowsImmediate(ctx) }
            }
            cancelActiveTranslateNotification(ctx)
            requestTileStateRefresh(ctx)
        }
    }

    fun dismissAllOverlays() {
        stopAndClearAll(DroidHubAccessibilityService.getActiveInstance())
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
     * Called from [DroidHubAccessibilityService.onAccessibilityEvent] to automatically clear overlays
     * whenever the user switches to a different foreground app (`TYPE_WINDOW_STATE_CHANGED`).
     */
    fun onAccessibilityEvent(service: AccessibilityService, event: AccessibilityEvent?) {
        if (event == null) return
        if (!isOverlayActive()) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return

        val pkg = event.packageName?.toString()?.trim().orEmpty()
        if (pkg.isEmpty()) return

        // Ignore our own overlay window events or keyboard popups
        val ignoredPackages = getIgnoredPackages(service)
        if (pkg in ignoredPackages) return

        val trackedPkg = activeTranslatedPackage
        if (!trackedPkg.isNullOrBlank() && !pkg.equals(trackedPkg, ignoreCase = true)) {
            // Confirm that the newly focused application window actually changed package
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

    private fun removeTranslationAndPillWindowsImmediate(context: Context) {
        val wm = (DroidHubAccessibilityService.getActiveInstance() ?: context)
            .getSystemService(Context.WINDOW_SERVICE) as? WindowManager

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

    private suspend fun scanAndTranslateCurrentScreen(service: AccessibilityService) {
        try {
            _isTranslating.value = true
            val settings = ScreenTranslateEngine.loadSettings(service)
            val targetLangObj = ScreenTranslateEngine.languageByCode(settings.targetLang)

            // Wait briefly for notification shade collapse animation to finish
            delay(80L)

            // 1. Resolve strictly the active foreground TYPE_APPLICATION window & safe content bounds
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
            _lastStatusBanner.value = "Scanning ${targetLangObj.name}..."

            // Show compact WRAP_CONTENT Window B control pill while scanning
            showOrUpdateControlPillWindowB(
                service = service,
                targetLang = targetLangObj,
                isScanning = true,
                hasBlocks = false
            )
            postActiveTranslateNotification(service, targetLangObj)
            requestTileStateRefresh(service)

            // 2. Primary Fast Path: Traverse ONLY the active TYPE_APPLICATION window within safeContentRect
            var rawBlocks = withContext(Dispatchers.Default) {
                collectVisibleTextNodesFromActiveApp(service, activeAppContext)
            }

            // 3. Fallback: Silent Accessibility screenshot cropped strictly to safeContentRect + ML Kit OCR
            if (rawBlocks.size < 2 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val ocrBlocks = captureCroppedScreenshotAndRunOcr(service, activeAppContext.safeContentRect)
                    .filter { block ->
                        isRectStrictlyInsideSafeAppArea(
                            rect = block.boundsInScreen,
                            safeContentRect = activeAppContext.safeContentRect,
                            excludedRects = activeAppContext.excludedRects
                        )
                    }
                if (ocrBlocks.isNotEmpty()) {
                    rawBlocks = mergeTextBlocks(rawBlocks, ocrBlocks)
                }
            }

            if (rawBlocks.isEmpty()) {
                _isTranslating.value = false
                _isOverlayShowing.value = true
                _lastStatusBanner.value = "No readable app text found on this screen"
                showOrUpdateControlPillWindowB(
                    service = service,
                    targetLang = targetLangObj,
                    isScanning = false,
                    hasBlocks = false
                )
                return
            }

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
            labelsHidden = false
            _isTranslating.value = false
            _isOverlayShowing.value = true
            _lastStatusBanner.value = "Translated ${translatedBlocks.size} blocks to ${targetLangObj.name} ($engineBadge)"

            // Render Window A (strictly FLAG_NOT_TOUCHABLE passthrough canvas)
            renderPassthroughTranslationCanvasWindowA(
                service = service,
                blocks = translatedBlocks,
                safeContentRect = activeAppContext.safeContentRect,
                opacity = settings.overlayOpacity
            )

            // Update Window B (compact WRAP_CONTENT floating control pill)
            showOrUpdateControlPillWindowB(
                service = service,
                targetLang = targetLangObj,
                isScanning = false,
                hasBlocks = true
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
     * Cycles target language on the fly from Window B (Hindi -> Tamil -> Urdu -> English)
     * and updates Window A in place.
     */
    private fun cycleTargetLanguageInPlace(service: AccessibilityService) {
        val currentSettings = ScreenTranslateEngine.loadSettings(service)
        val cycleOrder = listOf("hi", "ta", "ur", "en")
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
            try {
                _isTranslating.value = true
                showOrUpdateControlPillWindowB(
                    service = service,
                    targetLang = nextLang,
                    isScanning = true,
                    hasBlocks = true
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
                labelsHidden = false
                _isTranslating.value = false
                translationOverlayView?.updateBlocks(currentBlocks, hidden = false)
                showOrUpdateControlPillWindowB(
                    service = service,
                    targetLang = nextLang,
                    isScanning = false,
                    hasBlocks = true
                )
                postActiveTranslateNotification(service, nextLang)
                requestTileStateRefresh(service)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                stopAndClearAll(service)
            }
        }
    }

    /**
     * Returns the set of package names that must NEVER be scraped or translated:
     * - `"com.android.systemui"` (status bar, notification shade, quick settings, navigation bar)
     * - Current default keyboard/IME package and all enabled IME packages
     * - `service.packageName` (A2Z DroidHub's own overlay / app)
     */
    private fun getIgnoredPackages(context: Context): Set<String> {
        val ignored = HashSet<String>()
        ignored += "com.android.systemui"
        ignored += context.packageName

        // Default input method package from Settings.Secure
        runCatching {
            val defaultIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ).orEmpty()
            val imePkg = defaultIme.substringBefore('/').trim()
            if (imePkg.isNotEmpty()) ignored += imePkg
        }

        // Enabled input methods from InputMethodManager
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { info ->
                if (info.packageName.isNotBlank()) {
                    ignored += info.packageName
                }
            }
        }

        // Well-known keyboard packages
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

    /**
     * Strictly locates the active foreground `TYPE_APPLICATION` window and computes `safeContentRect`:
     * - Rejects `TYPE_SYSTEM`, `TYPE_INPUT_METHOD`, `TYPE_ACCESSIBILITY_OVERLAY`, `TYPE_SPLIT_SCREEN_DIVIDER`
     * - Rejects `"com.android.systemui"`, IME packages, and `service.packageName`
     * - Aborts (returns `null`) if the notification shade is expanded or no valid `TYPE_APPLICATION` window is active
     * - Clips `safeContentRect` to exclude top status bar (`WindowInsets.Type.statusBars()`),
     *   bottom navigation bar (`WindowInsets.Type.navigationBars()`), and any visible `TYPE_INPUT_METHOD` window.
     */
    private fun resolveActiveAppWindowAndSafeBounds(service: AccessibilityService): ActiveAppWindowContext? {
        val metrics = service.resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val dp = metrics.density
        val ignoredPackages = getIgnoredPackages(service)

        val windows = runCatching { service.windows }.getOrNull().orEmpty()
        val imeBoundsList = mutableListOf<Rect>()
        var notificationShadeOpen = false

        // Inspect all windows to detect open notification shade and collect TYPE_INPUT_METHOD bounds
        for (win in windows) {
            when (win.type) {
                AccessibilityWindowInfo.TYPE_INPUT_METHOD -> {
                    val imeRect = Rect()
                    win.getBoundsInScreen(imeRect)
                    if (!imeRect.isEmpty) {
                        imeBoundsList += imeRect
                    }
                    // Also add the IME window's root package to ignored packages
                    runCatching {
                        win.root?.packageName?.toString()?.takeIf { it.isNotBlank() }
                    }
                }
                AccessibilityWindowInfo.TYPE_SYSTEM -> {
                    val sysRect = Rect()
                    win.getBoundsInScreen(sysRect)
                    val sysPkg = runCatching { win.root?.packageName?.toString() }.getOrNull().orEmpty()
                    // If a focused systemui window or full-screen system window (> 40% height) is open,
                    // the notification shade / Quick Settings panel is open.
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

        // Select ONLY the active/focused TYPE_APPLICATION window whose package is not ignored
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

        // Fallback to rootInActiveWindow ONLY if it belongs to a valid non-ignored application package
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

        // Compute status bar and navigation bar inset heights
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

        // Construct safeContentRect excluding top status bar, bottom navigation bar, and on-screen keyboard
        var safeLeft = rawAppBounds.left.coerceIn(0, screenW)
        var safeTop = max(rawAppBounds.top, statusBarInsetPx).coerceIn(0, screenH)
        var safeRight = rawAppBounds.right.coerceIn(0, screenW)
        var safeBottom = min(rawAppBounds.bottom, screenH - navBarInsetPx).coerceIn(0, screenH)

        // Subtract any visible TYPE_INPUT_METHOD (keyboard) window from safeContentRect
        for (imeRect in imeBoundsList) {
            // Standard bottom or docked keyboard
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
            // Top status bar region
            if (statusBarInsetPx > 0) {
                add(Rect(0, 0, screenW, statusBarInsetPx))
            }
            // Bottom navigation / gesture bar region
            if (navBarInsetPx > 0) {
                add(Rect(0, screenH - navBarInsetPx, screenW, screenH))
            }
            // All visible keyboard/IME windows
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
    ): List<CapturedScreenTextBlock> {
        val metrics = service.resources.displayMetrics
        val dp = metrics.density
        val ignoredPackages = getIgnoredPackages(service)
        val safeRect = appContext.safeContentRect
        val excludedRects = appContext.excludedRects

        val collected = mutableListOf<CapturedScreenTextBlock>()
        val seenKeys = HashSet<String>()

        fun traverse(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > 28 || collected.size >= 45) return
            if (!node.isVisibleToUser) return

            val nodePkg = node.packageName?.toString()?.trim().orEmpty()
            if (nodePkg.isNotEmpty() && (nodePkg in ignoredPackages || !nodePkg.equals(appContext.packageName, ignoreCase = true))) {
                return
            }

            val rawText = node.text?.toString()?.trim().orEmpty()
            if (rawText.length in 2..420 && hasTranslatableLetters(rawText)) {
                val rect = Rect()
                node.getBoundsInScreen(rect)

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
        return collected.sortedWith(
            compareBy<CapturedScreenTextBlock> { it.boundsInScreen.top }
                .thenBy { it.boundsInScreen.left }
        )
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

    /**
     * Captures a silent Accessibility screenshot on API 30+, crops it strictly to [safeContentRect]
     * BEFORE running ML Kit OCR (so status bar, nav bar, and keyboard keys are NEVER scanned),
     * and offsets detected bounding boxes back by `(cropLeft, cropTop)`.
     */
    private suspend fun captureCroppedScreenshotAndRunOcr(
        service: AccessibilityService,
        safeContentRect: Rect
    ): List<CapturedScreenTextBlock> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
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
        } ?: return emptyList()

        var croppedBitmap: Bitmap? = null
        return try {
            val cropLeft = safeContentRect.left.coerceIn(0, fullBitmap.width - 1)
            val cropTop = safeContentRect.top.coerceIn(0, fullBitmap.height - 1)
            val cropWidth = safeContentRect.width().coerceIn(1, fullBitmap.width - cropLeft)
            val cropHeight = safeContentRect.height().coerceIn(1, fullBitmap.height - cropTop)

            if (cropWidth < 60 || cropHeight < 60) {
                return emptyList()
            }

            croppedBitmap = Bitmap.createBitmap(fullBitmap, cropLeft, cropTop, cropWidth, cropHeight)
            val image = InputImage.fromBitmap(croppedBitmap, 0)

            val latinBlocks = suspendCancellableCoroutine<List<CapturedScreenTextBlock>> { cont ->
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        recognizer.close()
                        val list = visionText.textBlocks.mapNotNull { tb ->
                            val localBox = tb.boundingBox ?: return@mapNotNull null
                            val txt = tb.text.trim().replace("\n", " ")
                            if (txt.length >= 2 && hasTranslatableLetters(txt)) {
                                val screenBox = Rect(
                                    localBox.left + cropLeft,
                                    localBox.top + cropTop,
                                    localBox.right + cropLeft,
                                    localBox.bottom + cropTop
                                )
                                if (safeContentRect.contains(screenBox)) {
                                    CapturedScreenTextBlock(originalText = txt, boundsInScreen = screenBox)
                                } else null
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
                suspendCancellableCoroutine { cont ->
                    val devRecognizer = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
                    devRecognizer.process(image)
                        .addOnSuccessListener { visionText ->
                            devRecognizer.close()
                            val list = visionText.textBlocks.mapNotNull { tb ->
                                val localBox = tb.boundingBox ?: return@mapNotNull null
                                val txt = tb.text.trim().replace("\n", " ")
                                if (txt.length >= 2 && hasTranslatableLetters(txt)) {
                                    val screenBox = Rect(
                                        localBox.left + cropLeft,
                                        localBox.top + cropTop,
                                        localBox.right + cropLeft,
                                        localBox.bottom + cropTop
                                    )
                                    if (safeContentRect.contains(screenBox)) {
                                        CapturedScreenTextBlock(originalText = txt, boundsInScreen = screenBox)
                                    } else null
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
            runCatching {
                if (croppedBitmap != null && croppedBitmap !== fullBitmap) {
                    croppedBitmap.recycle()
                }
            }
            runCatching { fullBitmap.recycle() }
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
        opacity: Float
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val existing = translationOverlayView
        if (existing != null) {
            existing.updateBlocks(
                blocks = blocks,
                hidden = labelsHidden,
                safeClipRect = safeContentRect,
                opacity = opacity
            )
            return
        }

        val canvasView = TouchPassthroughTranslationCanvasView(
            context = service,
            initialBlocks = blocks,
            initialSafeClipRect = safeContentRect,
            initialOpacity = opacity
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
            // Ensure Window B (control pill) sits above Window A in z-order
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

    /**
     * Window B — Tiny Floating Control Pill (`controlPillView`).
     * Strictly `WRAP_CONTENT` x `WRAP_CONTENT` anchored to `Gravity.TOP or Gravity.END`.
     * Flags: `FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL` (NEVER `MATCH_PARENT`).
     * Controls:
     * - Target Language chip (quick-switch Hindi / Tamil / Urdu / English)
     * - `Hide / Show` (toggles translated labels on/off)
     * - `Re-scan` (re-translates after scrolling)
     * - `×` Close (immediately removes BOTH Window A and Window B and stops translation)
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showOrUpdateControlPillWindowB(
        service: AccessibilityService,
        targetLang: ScreenTranslateLanguage,
        isScanning: Boolean,
        hasBlocks: Boolean
    ) {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dp = service.resources.displayMetrics.density

        controlPillView?.let { existing ->
            val langChipTv = existing.findViewWithTag<TextView>("pill_lang_chip")
            val hideShowTv = existing.findViewWithTag<TextView>("pill_hide_show")
            val rescanTv = existing.findViewWithTag<TextView>("pill_rescan")
            langChipTv?.text = if (isScanning) {
                "Scanning ${targetLang.code.uppercase()}…"
            } else {
                "${targetLang.nativeName} (${targetLang.code.uppercase()})"
            }
            hideShowTv?.visibility = if (hasBlocks && !isScanning) View.VISIBLE else View.GONE
            hideShowTv?.text = if (labelsHidden) "Show" else "Hide"
            rescanTv?.alpha = if (isScanning) 0.5f else 1.0f
            return
        }

        val pillLayout = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((10 * dp).toInt(), (6 * dp).toInt(), (8 * dp).toInt(), (6 * dp).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24 * dp
                setColor(Color.parseColor("#F511141C"))
                setStroke((1.2f * dp).toInt(), Color.parseColor("#7738BDF8"))
            }
            elevation = 12 * dp
        }

        // 1. Target Language chip (quick-switch Hindi / Tamil / Urdu / English)
        val langChipTv = TextView(service).apply {
            tag = "pill_lang_chip"
            text = if (isScanning) {
                "Scanning ${targetLang.code.uppercase()}…"
            } else {
                "${targetLang.nativeName} (${targetLang.code.uppercase()})"
            }
            setTextColor(Color.parseColor("#38BDF8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
                setColor(Color.parseColor("#2438BDF8"))
                setStroke((1 * dp).toInt(), Color.parseColor("#5538BDF8"))
            }
            setOnClickListener {
                cycleTargetLanguageInPlace(service)
            }
        }
        pillLayout.addView(langChipTv)

        // 2. Hide / Show toggle button (toggles Window A translated labels on/off)
        val hideShowTv = TextView(service).apply {
            tag = "pill_hide_show"
            text = if (labelsHidden) "Show" else "Hide"
            visibility = if (hasBlocks && !isScanning) View.VISIBLE else View.GONE
            setTextColor(Color.parseColor("#FBBF24"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (5 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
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
        pillLayout.addView(hideShowTv)

        // 3. Re-scan button (re-translates after scrolling)
        val rescanTv = TextView(service).apply {
            tag = "pill_rescan"
            text = "Re-scan"
            setTextColor(Color.parseColor("#34D399"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (4 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (5 * dp).toInt() }
            background = GradientDrawable().apply {
                cornerRadius = 14 * dp
                setColor(Color.parseColor("#2234D399"))
            }
            setOnClickListener {
                triggerLiveTranslateNow(delayMs = 90L)
            }
        }
        pillLayout.addView(rescanTv)

        // 4. `×` Close button (immediately removes BOTH Window A and Window B and stops translation)
        val closeTv = TextView(service).apply {
            tag = "pill_close"
            text = "×"
            setTextColor(Color.parseColor("#F87171"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((9 * dp).toInt(), (2 * dp).toInt(), (5 * dp).toInt(), (2 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (4 * dp).toInt() }
            setOnClickListener {
                stopAndClearAll(service)
            }
        }
        pillLayout.addView(closeTv)

        val windowBFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            windowBFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * dp).toInt()
            y = (52 * dp).toInt()
        }

        // Allow dragging the compact control pill along the screen without intercepting outside touches
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        pillLayout.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = params.x
                    startY = params.y
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downRawX - ev.rawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        params.x = (startX + dx).coerceAtLeast((6 * dp).toInt())
                        params.y = (startY + dy).coerceIn(
                            (36 * dp).toInt(),
                            service.resources.displayMetrics.heightPixels - (88 * dp).toInt()
                        )
                        runCatching { wm.updateViewLayout(v, params) }
                        true
                    } else false
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(pillLayout, params)
            controlPillView = pillLayout
        }.onFailure {
            stopAndClearAll(service)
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

    /**
     * Posts a lightweight ongoing notification ("Screen Translate active") with a 1-tap "Stop" action
     * while translation overlays are visible.
     */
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

/**
 * Window A view: strictly touch-passthrough (`FLAG_NOT_TOUCHABLE`) full-screen canvas.
 * Has ZERO touch or click listeners so 100% of screen touches, scrolls, back gestures,
 * keyboard keys, and notification shade swipes pass straight through to the app below.
 */
@SuppressLint("ViewConstructor")
private class TouchPassthroughTranslationCanvasView(
    context: Context,
    initialBlocks: List<CapturedScreenTextBlock>,
    initialSafeClipRect: Rect,
    initialOpacity: Float
) : View(context) {

    private var blocks: List<CapturedScreenTextBlock> = initialBlocks
    private var hidden: Boolean = false
    private var safeClipRect: Rect = Rect(initialSafeClipRect)
    private var boxOpacity: Float = initialOpacity.coerceIn(0.65f, 1.0f)

    private val dp = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity

    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * dp
        color = Color.parseColor("#5038BDF8")
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F9FAFB")
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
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
        opacity: Float = boxOpacity
    ) {
        this.blocks = blocks
        this.hidden = hidden
        this.safeClipRect = Rect(safeClipRect)
        this.boxOpacity = opacity.coerceIn(0.65f, 1.0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (hidden || blocks.isEmpty()) return

        val alphaInt = (boxOpacity * 242).toInt().coerceIn(165, 250)
        boxFillPaint.color = Color.argb(alphaInt, 14, 17, 24)
        boxStrokePaint.color = Color.parseColor("#5038BDF8")

        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val offsetX = loc[0].toFloat()
        val offsetY = loc[1].toFloat()

        // Clip canvas strictly to safeClipRect so translated boxes can never bleed over status bar, nav bar, or keyboard
        canvas.save()
        canvas.clipRect(
            safeClipRect.left - offsetX,
            safeClipRect.top - offsetY,
            safeClipRect.right - offsetX,
            safeClipRect.bottom - offsetY
        )

        for (block in blocks) {
            val textToDraw = block.translatedText.ifBlank { block.originalText }
            val padH = 5f * dp
            val padV = 3f * dp
            val minLeft = (safeClipRect.left - offsetX + 2f * dp).coerceAtLeast(2f * dp)
            val minTop = (safeClipRect.top - offsetY + 2f * dp).coerceAtLeast(2f * dp)
            val maxRight = (safeClipRect.right - offsetX - 2f * dp).coerceAtMost(width - 2f * dp)
            val maxBottom = (safeClipRect.bottom - offsetY - 2f * dp).coerceAtMost(height - 2f * dp)

            val rawLeft = (block.boundsInScreen.left - offsetX - padH).coerceIn(minLeft, maxRight)
            val rawTop = (block.boundsInScreen.top - offsetY - padV).coerceIn(minTop, maxBottom)
            val rawRight = (block.boundsInScreen.right - offsetX + padH).coerceIn(rawLeft, maxRight)
            val minWidth = min(
                maxRight - rawLeft,
                max(block.boundsInScreen.width().toFloat() + padH * 2, 68f * dp)
            )
            val right = max(rawRight, rawLeft + minWidth).coerceAtMost(maxRight)
            val availTextWidth = (right - rawLeft - padH * 2).toInt().coerceAtLeast((44 * dp).toInt())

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
                .coerceAtMost(maxBottom)

            val drawRect = RectF(rawLeft, rawTop, right, bottom)
            canvas.drawRoundRect(drawRect, 8 * dp, 8 * dp, boxFillPaint)
            canvas.drawRoundRect(drawRect, 8 * dp, 8 * dp, boxStrokePaint)

            canvas.save()
            canvas.translate(rawLeft + padH, rawTop + padV)
            staticLayout.draw(canvas)
            canvas.restore()
        }

        canvas.restore()
    }
}
