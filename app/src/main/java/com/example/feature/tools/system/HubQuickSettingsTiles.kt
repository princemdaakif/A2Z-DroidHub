package com.example.feature.tools.system

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.work.WorkManager
import com.example.R
import com.example.feature.downloader.QuickDownloadActivity
import com.example.feature.store.UpdateCheckWorker
import com.example.feature.tools.pricetracker.PriceTrackerWorker

/**
 * 5 additional Quick Settings Tiles covering the app's flagship hubs:
 * 1. File Transfer Share
 * 2. Video Downloader Quick Paste (floating overlay)
 * 3. TV Remote
 * 4. Price Tracker Check Now
 * 5. App Store Updates Check Now
 */
class FileTransferTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_file_transfer)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Send or receive"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        launchRoute("transfer?mode=send")
    }
}

class QuickDownloadTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_quick_download)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Paste & save"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        val intent = Intent(this, QuickDownloadActivity::class.java).apply {
            putExtra(QuickDownloadActivity.EXTRA_AUTO_PASTE_CLIPBOARD, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        launchActivityIntent(intent, 9102)
    }
}

class TvRemoteTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_tv_remote)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Wi-Fi remote"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        launchRoute("tool/tv_remote")
    }
}

class PriceTrackerCheckTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_price_check)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Tap to check"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        val queued = runCatching { PriceTrackerWorker.runNow(applicationContext) }.isSuccess
        qsTile?.apply {
            state = if (queued) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (queued) "Checking prices…" else "Open tracker"
            }
            runCatching { updateTile() }
        }
        if (!queued) {
            launchRoute("tool/price_tracker?refresh=1")
        }
    }
}

class AppUpdatesCheckTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.qs_tile_app_updates)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Check updates"
            }
            runCatching { updateTile() }
        }
    }

    override fun onClick() {
        val queued = runCatching {
            UpdateCheckWorker.triggerImmediate(
                workManager = WorkManager.getInstance(applicationContext),
                wifiOnly = false,
                forceNotify = true
            )
        }.isSuccess
        qsTile?.apply {
            state = if (queued) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (queued) "Checking…" else "Open App Store"
            }
            runCatching { updateTile() }
        }
        if (!queued) {
            launchRoute("apps")
        }
    }
}

/**
 * Helper to request adding any DroidHub Quick Settings tile on Android 13+ (API 33+)
 * with clean fallback instructions on Android 6-12.
 */
object HubQuickTileHelper {
    fun requestAddTile(
        context: Context,
        tileClass: Class<out TileService>,
        label: String,
        iconResId: Int = R.drawable.ic_stat_droidhub,
        onResult: (String) -> Unit
    ) {
        val fallback = "Pull down Quick Settings, tap Edit, and add \"$label\"."
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm != null) {
                val component = ComponentName(context, tileClass)
                val icon = Icon.createWithResource(context, iconResId)
                runCatching {
                    sbm.requestAddTileService(
                        component,
                        label,
                        icon,
                        context.mainExecutor
                    ) { status ->
                        val msg = when (status) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                "\"$label\" added to Quick Settings!"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                "\"$label\" is already in your Quick Settings."
                            else -> fallback
                        }
                        onResult(msg)
                    }
                }.onFailure { onResult(fallback) }
                return
            }
        }
        Toast.makeText(context, fallback, Toast.LENGTH_LONG).show()
        onResult(fallback)
    }
}
