package com.example.core.display

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Surface
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class DisplayRefreshInfo(
    val currentHz: Int = 60,
    val maxHz: Int = 60,
    val supportedRatesHz: List<Int> = listOf(60)
)

/**
 * Accurately reads real display max & live refresh rates via [Display.supportedModes] and
 * [DisplayManager.DisplayListener], and unlocks true 90/120/144Hz rendering via
 * preferredDisplayModeId, preferredRefreshRate, and API 30+ frame-rate hints.
 */
object RefreshRateManager {

    private val standardTiers = listOf(60, 90, 120, 144, 165)

    fun readRefreshInfo(context: Context): DisplayRefreshInfo {
        val display = resolveDisplay(context) ?: return DisplayRefreshInfo()
        val currentHz = display.refreshRate.roundToInt().coerceAtLeast(30)
        val modes = runCatching { display.supportedModes.toList() }.getOrDefault(emptyList())
        if (modes.isEmpty()) {
            return DisplayRefreshInfo(currentHz, currentHz, listOf(currentHz))
        }

        // True hardware max across all supported modes
        val maxHz = modes.maxOfOrNull { it.refreshRate.roundToInt() }
            ?.coerceAtLeast(currentHz)
            ?: currentHz

        val activeMode = display.mode
        val sameResModes = modes.filter {
            it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
        }.ifEmpty { modes }

        val rawRates = sameResModes.map { it.refreshRate.roundToInt() }
            .plus(maxHz)
            .distinct()
            .sorted()

        val selectableRates = rawRates.map { hz ->
            standardTiers.firstOrNull { abs(it - hz) <= 3 } ?: hz
        }.distinct().sorted()

        return DisplayRefreshInfo(
            currentHz = currentHz,
            maxHz = maxHz,
            supportedRatesHz = selectableRates.ifEmpty { listOf(currentHz) }
        )
    }

    /**
     * Observes live refresh rate changes (e.g. LTPO Adaptive 60 / 120Hz -> 120 / 120Hz)
     * via [DisplayManager.DisplayListener].
     */
    fun observeRefreshInfo(context: Context): Flow<DisplayRefreshInfo> = callbackFlow {
        val appContext = context.applicationContext
        val dm = appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        trySend(readRefreshInfo(appContext))

        if (dm == null) {
            awaitClose { }
            return@callbackFlow
        }

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                trySend(readRefreshInfo(appContext))
            }

            override fun onDisplayRemoved(displayId: Int) {
                trySend(readRefreshInfo(appContext))
            }

            override fun onDisplayChanged(displayId: Int) {
                trySend(readRefreshInfo(appContext))
            }
        }
        val handler = Handler(Looper.getMainLooper())
        runCatching { dm.registerDisplayListener(listener, handler) }
        awaitClose {
            runCatching { dm.unregisterDisplayListener(listener) }
        }
    }.distinctUntilChanged()

    /**
     * Selects the highest-refresh [Display.Mode] matching the display's physical width/height
     * and applies preferredDisplayModeId, preferredRefreshRate, and window/surface frame rate hints.
     */
    fun requestMaxRefreshRate(activity: Activity) {
        runCatching {
            val display = resolveDisplay(activity) ?: return
            val activeMode = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
            }.ifEmpty { display.supportedModes.toList() }

            val maxMode = sameResModes.maxByOrNull { it.refreshRate } ?: return
            applyModeToWindow(activity, maxMode)
        }
    }

    /**
     * Applies requested refresh rate (<= 0 unlocks maximum supported Hz automatically).
     */
    fun applyToActivity(activity: Activity, preferredHz: Int) {
        if (preferredHz <= 0) {
            requestMaxRefreshRate(activity)
            return
        }
        runCatching {
            val display = resolveDisplay(activity) ?: return
            val activeMode = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
            }.ifEmpty { display.supportedModes.toList() }

            val bestMode = sameResModes.minByOrNull { abs(it.refreshRate - preferredHz) } ?: return
            applyModeToWindow(activity, bestMode)
        }
    }

    private fun applyModeToWindow(activity: Activity, mode: Display.Mode) {
        val window = activity.window ?: return
        val params = window.attributes
        params.preferredDisplayModeId = mode.modeId
        params.preferredRefreshRate = mode.refreshRate
        window.attributes = params
        applyFrameRateHint(window, mode.refreshRate)
    }

    private fun applyFrameRateHint(window: Window, refreshRate: Float) {
        if (refreshRate <= 0f) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // API 30+ Window.setFrameRate() where supported by platform/SDK
            runCatching {
                val method = Window::class.java.getMethod(
                    "setFrameRate",
                    Float::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                method.invoke(window, refreshRate, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT)
            }
            // Re-assert preferredRefreshRate after decorView attaches on high-Hz OEM ROMs
            runCatching {
                val decor = window.decorView
                decor.post {
                    runCatching {
                        val attrs = window.attributes
                        if (attrs.preferredRefreshRate != refreshRate) {
                            attrs.preferredRefreshRate = refreshRate
                            window.attributes = attrs
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplay(context: Context): Display? {
        return runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)
                ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    context.display ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
                } else {
                    (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
                }
        }.getOrNull()
    }
}
