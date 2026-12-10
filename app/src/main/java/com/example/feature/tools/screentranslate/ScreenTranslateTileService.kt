package com.example.feature.tools.screentranslate

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.MainActivity
import com.example.R
import com.example.feature.tools.system.DroidHubAccessibilityService

/**
 * Quick Settings notification tile ("Screen Translate") that sits beside Wi-Fi and Mobile Data.
 *
 * When tapped:
 * - If Accessibility Service is active: stays on the exact current app screen, dismisses the notification shade
 *   via `GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE` (API 31+), and translates visible screen text in place!
 * - Only if Accessibility Service is not enabled yet: opens A2Z DroidHub directly to the Live Screen Translate
 *   setup screen using `startActivityAndCollapse(PendingIntent)` on API 34+ (`FLAG_IMMUTABLE`).
 */
class ScreenTranslateTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTileState()
    }

    override fun onClick() {
        super.onClick()
        // Fail-safe exit #2: If translation overlays are currently active, tapping the tile immediately turns them OFF!
        if (ScreenTranslateOverlayController.isOverlayActive()) {
            ScreenTranslateOverlayController.stopAndClearAll(this)
            refreshTileState(forceActive = false)
            return
        }

        val a11yActive = DroidHubAccessibilityService.isRunning(this)
        if (a11yActive) {
            // Stay on the exact current screen! Dismiss notification shade via Accessibility & translate in place.
            val triggered = ScreenTranslateOverlayController.triggerLiveTranslateFromTile()
            if (triggered) {
                refreshTileState(forceActive = true)
                return
            }
        }

        // Accessibility Service is not enabled yet -> open Live Screen Translate setup screen safely
        launchSetupScreenAndCollapse()
    }

    private fun refreshTileState(forceActive: Boolean? = null) {
        val tile = qsTile ?: return
        val settings = ScreenTranslateEngine.loadSettings(this)
        val targetLang = ScreenTranslateEngine.languageByCode(settings.targetLang)
        val a11yActive = DroidHubAccessibilityService.isRunning(this)
        val overlayActive = forceActive ?: ScreenTranslateOverlayController.isOverlayActive()

        tile.label = "Screen Translate"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when {
                overlayActive -> "Active • Tap to stop"
                a11yActive -> "→ ${targetLang.nativeName}"
                else -> "Tap to set up"
            }
        }
        tile.state = if (overlayActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        runCatching { tile.updateTile() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchSetupScreenAndCollapse() {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(MainActivity.EXTRA_START_ROUTE, "tool/screen_translate")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                7401,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pendingIntent)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
    }

    companion object {
        /**
         * Prompts Android 13+ (API 33+) `StatusBarManager.requestAddTileService` to add the
         * "Screen Translate" tile directly to the user's Quick Settings notification shade in 1 tap.
         */
        fun requestAddTileToQuickSettings(
            context: Context,
            onResultMessage: (String) -> Unit
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                if (statusBarManager != null) {
                    val componentName = ComponentName(context, ScreenTranslateTileService::class.java)
                    val icon = Icon.createWithResource(context, R.drawable.ic_qs_screen_translate)
                    runCatching {
                        statusBarManager.requestAddTileService(
                            componentName,
                            "Screen Translate",
                            icon,
                            context.mainExecutor
                        ) { status ->
                            val msg = when (status) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    "Screen Translate tile added to your Quick Settings notification shade!"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    "Screen Translate tile is already in your Quick Settings shade."
                                else ->
                                    "Pull down your notification shade, tap Edit (pencil), and drag 'Screen Translate' into your active tiles."
                            }
                            onResultMessage(msg)
                        }
                    }.onFailure {
                        onResultMessage("Pull down your notification shade, tap Edit (pencil), and drag 'Screen Translate' into your active tiles.")
                    }
                    return
                }
            }
            val fallbackMsg = "Pull down your notification shade, tap Edit (pencil), and drag 'Screen Translate' beside Wi-Fi & Mobile Data."
            Toast.makeText(context, fallbackMsg, Toast.LENGTH_LONG).show()
            onResultMessage(fallbackMsg)
        }
    }
}
