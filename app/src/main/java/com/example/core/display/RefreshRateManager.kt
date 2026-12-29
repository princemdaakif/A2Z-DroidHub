package com.example.core.display

import android.app.Activity
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Display
import android.view.Surface
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class DisplayRefreshInfo(
    val currentHz: Int = 60,
    val maxHz: Int = 60,
    val supportedRatesHz: List<Int> = listOf(60)
)

/**
 * Crash-safe display refresh rate helper.
 * Reads true max & live Hz via [Display.supportedModes] and [DisplayManager.DisplayListener],
 * and applies preferredDisplayModeId / preferredRefreshRate / API 35+ frame rate hints
 * strictly inside `window.decorView.post { runCatching { ... } }` while respecting
 * Android Battery Saver mode (`PowerManager.isPowerSaveMode`).
 */
object RefreshRateManager {

    private val standardTiers = listOf(60, 90, 120, 144, 165)

    fun isBatterySaverEnabled(context: Context): Boolean = runCatching {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)

    fun readRefreshInfo(context: Context): DisplayRefreshInfo = runCatching {
        val display = resolveDisplay(context) ?: return DisplayRefreshInfo()
        val activeMode = runCatching { display.mode }.getOrNull()
        val rawCurrent = display.refreshRate.takeIf { it > 0f } ?: activeMode?.refreshRate ?: 60f
        val currentHz = rawCurrent.roundToInt().coerceAtLeast(30)
        val modes = runCatching { display.supportedModes?.toList() }.getOrNull().orEmpty()
        if (modes.isEmpty()) {
            return DisplayRefreshInfo(currentHz, currentHz, listOf(currentHz))
        }

        val sameResModes = sameResolutionModes(modes, activeMode)

        val maxHz = sameResModes.maxOfOrNull { it.refreshRate.roundToInt() }
            ?.coerceAtLeast(currentHz)
            ?: currentHz

        val rawRates = sameResModes.map { it.refreshRate.roundToInt() }
            .plus(currentHz)
            .plus(maxHz)
            .distinct()
            .sorted()

        val selectableRates = rawRates.map { hz ->
            standardTiers.firstOrNull { abs(it - hz) <= 3 } ?: hz
        }.distinct().sorted()

        DisplayRefreshInfo(
            currentHz = currentHz,
            maxHz = maxHz,
            supportedRatesHz = selectableRates.ifEmpty { listOf(currentHz) }
        )
    }.getOrDefault(DisplayRefreshInfo())

    /**
     * Observes live refresh rate changes via [DisplayManager.DisplayListener] with
     * crash-safe registration and guaranteed unregistration on cancellation.
     */
    fun observeRefreshInfo(context: Context): Flow<DisplayRefreshInfo> = callbackFlow {
        val appContext = context.applicationContext
        val dm = runCatching {
            appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        }.getOrNull()
        trySend(readRefreshInfo(appContext))

        if (dm == null) {
            awaitClose { }
            return@callbackFlow
        }

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                runCatching { trySend(readRefreshInfo(appContext)) }
            }

            override fun onDisplayRemoved(displayId: Int) {
                runCatching { trySend(readRefreshInfo(appContext)) }
            }

            override fun onDisplayChanged(displayId: Int) {
                runCatching { trySend(readRefreshInfo(appContext)) }
            }
        }
        val registered = runCatching {
            dm.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            true
        }.getOrDefault(false)

        awaitClose {
            if (registered) {
                runCatching { dm.unregisterDisplayListener(listener) }
            }
        }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /**
     * Registers a lifecycle-bound [DisplayManager.DisplayListener] safely, returning an
     * unregister callback to invoke in Activity.onDestroy().
     */
    fun registerSafeDisplayListener(
        context: Context,
        onChanged: (DisplayRefreshInfo) -> Unit
    ): () -> Unit {
        val appContext = context.applicationContext
        val dm = runCatching {
            appContext.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        }.getOrNull() ?: return {}

        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {
                runCatching { onChanged(readRefreshInfo(appContext)) }
            }

            override fun onDisplayRemoved(displayId: Int) {
                runCatching { onChanged(readRefreshInfo(appContext)) }
            }

            override fun onDisplayChanged(displayId: Int) {
                runCatching { onChanged(readRefreshInfo(appContext)) }
            }
        }
        val ok = runCatching {
            dm.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
            true
        }.getOrDefault(false)
        return {
            if (ok) {
                runCatching { dm.unregisterDisplayListener(listener) }
            }
        }
    }

    /**
     * Requests the highest-refresh [Display.Mode] matching physical resolution, deferred to
     * `window.decorView.post { runCatching { ... } }`, or steps down to a power-saving ~60 Hz mode
     * when Battery Saver is active.
     */
    fun requestMaxRefreshRate(activity: Activity) {
        val window = runCatching { activity.window }.getOrNull() ?: return
        val decor = runCatching { window.decorView }.getOrNull() ?: return
        decor.post {
            runCatching {
                if (activity.isFinishing || activity.isDestroyed) return@runCatching
                val display = resolveDisplay(activity) ?: return@runCatching
                val activeMode = runCatching { display.mode }.getOrNull()
                val modes = runCatching { display.supportedModes?.toList() }.getOrNull().orEmpty()
                if (modes.isEmpty()) return@runCatching
                val sameResModes = sameResolutionModes(modes, activeMode)

                val targetMode = if (isBatterySaverEnabled(activity)) {
                    pickBatterySaverMode(sameResModes)
                } else {
                    sameResModes.maxByOrNull { it.refreshRate }
                } ?: return@runCatching
                applyModeToWindow(window, targetMode)
            }
        }
    }

    /**
     * Applies requested refresh rate (<= 0 unlocks maximum supported Hz at current resolution),
     * while capping at ~60 Hz whenever Battery Saver is enabled.
     */
    fun applyToActivity(activity: Activity, preferredHz: Int) {
        if (preferredHz <= 0 || isBatterySaverEnabled(activity)) {
            requestMaxRefreshRate(activity)
            return
        }
        val window = runCatching { activity.window }.getOrNull() ?: return
        val decor = runCatching { window.decorView }.getOrNull() ?: return
        decor.post {
            runCatching {
                if (activity.isFinishing || activity.isDestroyed) return@runCatching
                val display = resolveDisplay(activity) ?: return@runCatching
                val activeMode = runCatching { display.mode }.getOrNull()
                val modes = runCatching { display.supportedModes?.toList() }.getOrNull().orEmpty()
                if (modes.isEmpty()) return@runCatching
                val sameResModes = sameResolutionModes(modes, activeMode)

                val bestMode = sameResModes.minByOrNull { abs(it.refreshRate - preferredHz) } ?: return@runCatching
                applyModeToWindow(window, bestMode)
            }
        }
    }

    private fun sameResolutionModes(
        modes: List<Display.Mode>,
        activeMode: Display.Mode?
    ): List<Display.Mode> {
        if (activeMode == null) return modes
        return modes.filter {
            it.physicalWidth == activeMode.physicalWidth &&
                it.physicalHeight == activeMode.physicalHeight
        }.ifEmpty { modes }
    }

    private fun pickBatterySaverMode(sameResModes: List<Display.Mode>): Display.Mode? {
        val sixtyOrUnder = sameResModes.filter { it.refreshRate <= 62f }
        return sixtyOrUnder.maxByOrNull { it.refreshRate }
            ?: sameResModes.minByOrNull { it.refreshRate }
    }

    private fun applyModeToWindow(window: Window, mode: Display.Mode) {
        runCatching {
            val params = window.attributes
            if (params.preferredDisplayModeId != mode.modeId ||
                abs(params.preferredRefreshRate - mode.refreshRate) > 0.5f
            ) {
                params.preferredDisplayModeId = mode.modeId
                params.preferredRefreshRate = mode.refreshRate
                window.attributes = params
            }
        }
        applyFrameRateHint(window, mode.refreshRate)
    }

    private fun applyFrameRateHint(window: Window, refreshRate: Float) {
        if (refreshRate <= 0f) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                window.decorView.requestedFrameRate = refreshRate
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
