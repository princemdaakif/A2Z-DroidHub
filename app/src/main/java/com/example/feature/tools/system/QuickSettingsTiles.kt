package com.example.feature.tools.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.ForegroundServiceStartNotAllowedException
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.device.LiveOverlayService
import com.example.feature.tools.utilities.ScreenFilterService

/**
 * 8 hardened Quick Settings Tiles (API 24-37 safe):
 * 1. Charge Guard, 2. Focus mode, 3. Screen filter, 4. Live overlay,
 * 5. Flashlight (with TorchCallback sync), 6. Private DNS guide,
 * 7. Junk cleaner, 8. Clipboard.
 */
class ChargeGuardTileService : TileService() {
    override fun onStartListening() {
        val snap = runCatching { SystemToolsPrefs(applicationContext).getChargeGuardSnapshot() }.getOrNull()
        val enabled = snap?.enabled == true
        qsTile?.apply {
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (enabled) "${snap?.targetPct ?: 80}% limit" else "Off"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        val prefs = SystemToolsPrefs(applicationContext)
        val next = !prefs.getChargeGuardSnapshot().enabled
        if (next && !hasNotificationPermission(applicationContext)) {
            launchRoute("tool/charge_guard")
            return
        }
        prefs.updateChargeGuard { it.copy(enabled = next) }
        if (next) {
            val started = startServiceSafely { ChargeGuardService.start(applicationContext) }
            if (!started) {
                launchRoute("tool/charge_guard")
                return
            }
        } else {
            runCatching { ChargeGuardService.stop(applicationContext) }
        }
        onStartListening()
    }
}

class FocusModeTileService : TileService() {
    override fun onStartListening() {
        val active = FocusModeService.isActive.value
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) "Active" else "Off"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        if (FocusModeService.isActive.value) {
            runCatching { FocusModeService.stop(applicationContext) }
        } else {
            if (!hasNotificationPermission(applicationContext)) {
                launchRoute("tool/focus_mode")
                return
            }
            val started = startServiceSafely { FocusModeService.start(applicationContext) }
            if (!started) {
                launchRoute("tool/focus_mode")
                return
            }
        }
        onStartListening()
    }
}

class ScreenFilterTileService : TileService() {
    override fun onStartListening() {
        val active = ScreenFilterService.isRunning.value
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) "On" else "Off"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        if (ScreenFilterService.isRunning.value) {
            runCatching { ScreenFilterService.stop(applicationContext) }
        } else if (canDrawOverlaysSafe(applicationContext) && hasNotificationPermission(applicationContext)) {
            val mode = runCatching {
                SystemToolsPrefs(applicationContext).getToolsSnapshot().eyeComfortMode.ifBlank { "WARM" }
            }.getOrDefault("WARM")
            val started = startServiceSafely {
                ScreenFilterService.startOrUpdate(applicationContext, warmth = 0.28f, dimAlpha = 0.15f, mode = mode)
            }
            if (!started) {
                launchRoute("tool/screen_filter")
                return
            }
        } else {
            launchRoute("tool/screen_filter")
            return
        }
        onStartListening()
    }
}

class LiveOverlayTileService : TileService() {
    override fun onStartListening() {
        val active = LiveOverlayService.isRunning.value
        qsTile?.apply {
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (active) "Showing" else "Off"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        if (LiveOverlayService.isRunning.value) {
            runCatching { LiveOverlayService.stop(applicationContext) }
        } else if (canDrawOverlaysSafe(applicationContext) && hasNotificationPermission(applicationContext)) {
            val started = startServiceSafely { LiveOverlayService.start(applicationContext) }
            if (!started) {
                launchRoute("tool/live_overlay")
                return
            }
        } else {
            launchRoute("tool/live_overlay")
            return
        }
        onStartListening()
    }
}

class FlashlightTileService : TileService() {
    private var torchCameraId: String? = null
    private var callbackRegistered = false
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) {
                torchState = enabled
                updateVisualState(available = true)
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == torchCameraId) {
                updateVisualState(available = false)
            }
        }
    }

    override fun onStartListening() {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        torchCameraId = cm?.let(::findFlashCameraId)
        val hasFlash = torchCameraId != null
        if (cm != null && hasFlash && !callbackRegistered) {
            runCatching {
                cm.registerTorchCallback(torchCallback, mainHandler)
                callbackRegistered = true
            }
        }
        updateVisualState(available = hasFlash)
    }

    override fun onStopListening() {
        if (callbackRegistered) {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            runCatching { cm?.unregisterTorchCallback(torchCallback) }
            callbackRegistered = false
        }
    }

    override fun onClick() {
        val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
        val id = torchCameraId ?: findFlashCameraId(cm).also { torchCameraId = it }
        if (id == null) {
            updateVisualState(available = false)
            return
        }
        runCatching {
            val next = !torchState
            cm.setTorchMode(id, next)
            torchState = next
            updateVisualState(available = true)
        }.onFailure {
            updateVisualState(available = false)
        }
    }

    private fun updateVisualState(available: Boolean) {
        qsTile?.apply {
            state = when {
                !available -> Tile.STATE_UNAVAILABLE
                torchState -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = when {
                    !available -> "Unavailable"
                    torchState -> "On"
                    else -> "Off"
                }
            }
            runCatching { updateTile() }
        }
    }

    private fun findFlashCameraId(cm: CameraManager): String? = runCatching {
        cm.cameraIdList.firstOrNull { id ->
            val chars = cm.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }.getOrNull()

    companion object {
        @Volatile private var torchState = false
    }
}

class PrivateDnsGuideTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            runCatching { updateTile() }
        }
    }

    override fun onClick() = launchRoute("tool/private_dns")
}

class JunkCleanerTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            runCatching { updateTile() }
        }
    }

    override fun onClick() = launchRoute("tool/junk_cleaner")
}

class ClipboardTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            runCatching { updateTile() }
        }
    }

    override fun onClick() = launchRoute("tool/clipboard")
}

internal fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

internal fun canDrawOverlaysSafe(context: Context): Boolean = runCatching {
    Settings.canDrawOverlays(context)
}.getOrDefault(false)

internal inline fun startServiceSafely(action: () -> Unit): Boolean {
    return try {
        action()
        true
    } catch (e: Throwable) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && e is ForegroundServiceStartNotAllowedException) {
            false
        } else if (e is SecurityException || e is IllegalStateException) {
            false
        } else {
            false
        }
    }
}

internal fun TileService.launchRoute(route: String) {
    val intent = Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, route)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
    launchActivityIntent(intent, route.hashCode())
}

internal fun TileService.launchActivityIntent(intent: Intent, requestCode: Int) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            startActivityAndCollapse(pi)
        } else {
            launchRouteLegacy(intent)
        }
    }
}

@Suppress("DEPRECATION")
@SuppressLint("StartActivityAndCollapseDeprecated")
private fun TileService.launchRouteLegacy(intent: Intent) {
    startActivityAndCollapse(intent)
}
