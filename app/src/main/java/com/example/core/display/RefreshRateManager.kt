package com.example.core.display

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class DisplayRefreshInfo(
    val currentHz: Int = 60,
    val maxHz: Int = 60,
    val supportedRatesHz: List<Int> = listOf(60)
)

/**
 * Reads supported display modes (60/90/120/144 Hz) and applies preferredDisplayModeId +
 * preferredRefreshRate on the Activity window for smooth high-refresh-rate rendering.
 */
object RefreshRateManager {

    private val standardTiers = listOf(60, 90, 120, 144)

    fun readRefreshInfo(context: Context): DisplayRefreshInfo {
        val display = resolveDisplay(context) ?: return DisplayRefreshInfo()
        val currentHz = display.refreshRate.roundToInt().coerceAtLeast(30)
        val modes = runCatching { display.supportedModes.toList() }.getOrDefault(emptyList())
        if (modes.isEmpty()) {
            return DisplayRefreshInfo(currentHz, currentHz, listOf(currentHz))
        }
        val activeMode = display.mode
        val sameResModes = modes.filter {
            it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
        }.ifEmpty { modes }

        val rawRates = sameResModes.map { it.refreshRate.roundToInt() }.distinct().sorted()
        val maxHz = rawRates.maxOrNull() ?: currentHz

        // Expose only supported rates, snapped to clean display rates (e.g., 60/90/120/144 or exact device Hz)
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
     * Applies requested refresh rate (0 = Auto / system default) to the Activity window.
     */
    fun applyToActivity(activity: Activity, preferredHz: Int) {
        runCatching {
            val display = resolveDisplay(activity) ?: return
            val params = activity.window.attributes
            if (preferredHz <= 0) {
                params.preferredDisplayModeId = 0
                params.preferredRefreshRate = 0f
                activity.window.attributes = params
                applySurfaceHint(activity, 0f)
                return
            }

            val activeMode = display.mode
            val sameResModes = display.supportedModes.filter {
                it.physicalWidth == activeMode.physicalWidth && it.physicalHeight == activeMode.physicalHeight
            }.ifEmpty { display.supportedModes.toList() }

            val bestMode = sameResModes.minByOrNull { abs(it.refreshRate - preferredHz) }
            if (bestMode != null) {
                params.preferredDisplayModeId = bestMode.modeId
                params.preferredRefreshRate = bestMode.refreshRate
                activity.window.attributes = params
                applySurfaceHint(activity, bestMode.refreshRate)
            }
        }
    }

    private fun applySurfaceHint(activity: Activity, refreshRate: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                val view = activity.window.decorView
                view.post {
                    runCatching {
                        val surfaceControl = view.rootSurfaceControl
                        // Keep compatibility across API 31-35 safely without crashing on unsupported devices
                        if (surfaceControl != null && refreshRate > 0f) {
                            activity.window.attributes = activity.window.attributes.apply {
                                preferredRefreshRate = refreshRate
                            }
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDisplay(context: Context): Display? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display ?: (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            } else {
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
            }
        }.getOrNull()
    }
}
