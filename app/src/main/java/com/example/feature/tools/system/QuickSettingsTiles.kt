package com.example.feature.tools.system

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.feature.tools.battery.ChargeGuardService
import com.example.feature.tools.device.LiveOverlayService
import com.example.feature.tools.utilities.ScreenFilterService

/**
 * 11) 8 Quick Settings Tiles:
 * 1. Charge Guard, 2. Focus mode, 3. Screen filter, 4. Live overlay,
 * 5. Flashlight, 6. Private DNS guide, 7. Junk cleaner, 8. Clipboard.
 */
class ChargeGuardTileService : TileService() {
    override fun onStartListening() {
        val enabled = SystemToolsPrefs(applicationContext).getChargeGuardSnapshot().enabled
        qsTile?.apply {
            state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (enabled) "${SystemToolsPrefs(applicationContext).getChargeGuardSnapshot().targetPct}% limit" else "Off"
            }
            updateTile()
        }
    }

    override fun onClick() {
        val prefs = SystemToolsPrefs(applicationContext)
        val next = !prefs.getChargeGuardSnapshot().enabled
        prefs.updateChargeGuard { it.copy(enabled = next) }
        if (next) ChargeGuardService.start(applicationContext) else ChargeGuardService.stop(applicationContext)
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
            updateTile()
        }
    }

    override fun onClick() {
        if (FocusModeService.isActive.value) FocusModeService.stop(applicationContext)
        else FocusModeService.start(applicationContext)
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
            updateTile()
        }
    }

    override fun onClick() {
        if (ScreenFilterService.isRunning.value) {
            ScreenFilterService.stop(applicationContext)
        } else if (Settings.canDrawOverlays(applicationContext)) {
            val mode = SystemToolsPrefs(applicationContext).getToolsSnapshot().eyeComfortMode
            ScreenFilterService.startOrUpdate(applicationContext, warmth = 0.28f, dimAlpha = 0.15f, mode = mode)
        } else {
            launchRoute("tool/screen_filter")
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
            updateTile()
        }
    }

    override fun onClick() {
        if (LiveOverlayService.isRunning.value) {
            LiveOverlayService.stop(applicationContext)
        } else if (Settings.canDrawOverlays(applicationContext)) {
            LiveOverlayService.start(applicationContext)
        } else {
            launchRoute("tool/live_overlay")
        }
        onStartListening()
    }
}

class FlashlightTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = if (torchState) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        runCatching {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull() ?: return
            torchState = !torchState
            cm.setTorchMode(id, torchState)
        }
        onStartListening()
    }

    companion object {
        @Volatile private var torchState = false
    }
}

class PrivateDnsGuideTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() = launchRoute("tool/private_dns")
}

class JunkCleanerTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() = launchRoute("tool/storage_cleaner")
}

class ClipboardTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() = launchRoute("tool/clipboard")
}

private fun TileService.launchRoute(route: String) {
    val intent = Intent(this, MainActivity::class.java).apply {
        putExtra(MainActivity.EXTRA_START_ROUTE, route)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this, route.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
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
