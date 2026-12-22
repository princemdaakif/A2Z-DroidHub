package com.example.feature.pclink

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.R
import java.util.concurrent.Executors

/**
 * Quick Settings tile letting users start or stop PC Link directly from the notification shade.
 */
class PcLinkQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val st = PcLinkController.state.value
        if (st.isRunning || st.isStarting) {
            PcLinkController.stop(applicationContext)
            Toast.makeText(applicationContext, "PC Link stopped", Toast.LENGTH_SHORT).show()
        } else {
            val prefs = PcLinkPrefs.read(applicationContext)
            PcLinkController.start(
                context = applicationContext,
                enableFtp = prefs.ftpEnabled,
                enablePin = prefs.pinLockEnabled,
                readOnly = prefs.readOnlyEnabled
            )
            Toast.makeText(applicationContext, "Starting PC Link...", Toast.LENGTH_SHORT).show()
        }
        syncTileUi()
    }

    private fun syncTileUi() {
        val tile = qsTile ?: return
        val st = PcLinkController.state.value
        tile.label = "PC Link"
        if (st.isRunning) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = st.httpUrl.removePrefix("http://").ifBlank { "Active" }
            }
        } else if (st.isStarting) {
            tile.state = Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Starting…"
            }
        } else {
            tile.state = Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = "Tap to share"
            }
        }
        runCatching { tile.updateTile() }
    }

    companion object {
        fun requestSync(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, PcLinkQuickTileService::class.java)
                )
            }
        }

        fun requestAddTileToQuickSettings(context: Context, onMessage: (String) -> Unit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val sbm = context.getSystemService(StatusBarManager::class.java)
                if (sbm == null) {
                    onMessage("Quick Settings unavailable on this device")
                    return
                }
                val comp = ComponentName(context, PcLinkQuickTileService::class.java)
                val icon = Icon.createWithResource(context, R.drawable.ic_stat_droidhub)
                runCatching {
                    sbm.requestAddTileService(
                        comp,
                        "PC Link",
                        icon,
                        Executors.newSingleThreadExecutor()
                    ) { result ->
                        val msg = when (result) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                "PC Link tile added to Quick Settings"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                "PC Link tile is already in Quick Settings"
                            else -> "Quick Settings tile request dismissed"
                        }
                        onMessage(msg)
                    }
                }.onFailure {
                    onMessage("Pull down Quick Settings, tap Edit, and drag in PC Link")
                }
            } else {
                onMessage("Pull down Quick Settings, tap Edit, and add the PC Link tile")
            }
        }
    }
}
