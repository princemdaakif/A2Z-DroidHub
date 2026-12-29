package com.example.feature.vpn

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Android Quick Settings Tile ("A2Z VPN") sitting beside Wi-Fi & Mobile Data.
 *
 * Direct 1-tap connect/disconnect WITHOUT opening the app whenever VPN consent
 * has already been granted (`VpnService.prepare(this) == null`).
 */
class VpnQuickTileService : TileService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface VpnTileEntryPoint {
        fun vpnController(): VpnController
    }

    private fun controllerOrNull(): VpnController? = runCatching {
        EntryPointAccessors.fromApplication(applicationContext, VpnTileEntryPoint::class.java)
            .vpnController()
    }.getOrNull()

    override fun onStartListening() {
        super.onStartListening()
        refreshTileVisuals()
    }

    override fun onClick() {
        super.onClick()
        val controller = controllerOrNull()
        val currentStage = controller?.stage?.value ?: VpnConnectionStage.DISCONNECTED

        if (currentStage.isActiveOrTransitioning) {
            controller?.disconnect(userInitiated = true)
            updateTileImmediate(isActive = false, subtitleText = "Disconnecting…")
            return
        }

        if (VpnService.prepare(this) != null) {
            // Only first-time consent needs OS dialog; launches translucent trampoline without MainActivity
            launchPermissionTrampolineAndCollapse()
            return
        }

        updateTileImmediate(isActive = true, subtitleText = "Connecting…")
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            controller?.connectQuickFromBackground()
            refreshTileVisuals()
        }
    }

    private fun refreshTileVisuals() {
        val controller = controllerOrNull()
        val stage = controller?.stage?.value ?: VpnConnectionStage.DISCONNECTED
        val meta = VpnPrefsStore.readMetaFromContext(applicationContext)
        val countryLabel = if (meta.countryName.isNotBlank()) {
            "${meta.flagEmoji} ${meta.countryName}"
        } else {
            "Auto Fastest"
        }

        val isActive = stage.isActiveOrTransitioning
        val sub = when (stage) {
            VpnConnectionStage.CONNECTED -> "On · $countryLabel"
            VpnConnectionStage.PREPARING, VpnConnectionStage.CONNECTING -> "Connecting…"
            VpnConnectionStage.DISCONNECTING -> "Stopping…"
            VpnConnectionStage.DISCONNECTED, VpnConnectionStage.ERROR -> "Off · $countryLabel"
        }
        updateTileImmediate(isActive = isActive, subtitleText = sub)
    }

    private fun updateTileImmediate(isActive: Boolean, subtitleText: String) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.vpn_qs_tile_label)
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitleText
        }
        runCatching { tile.updateTile() }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchPermissionTrampolineAndCollapse() {
        val intent = Intent(this, VpnPrepareTrampolineActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                8301,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context.applicationContext,
                    ComponentName(context.applicationContext, VpnQuickTileService::class.java)
                )
            }
        }

        fun requestAddTileToQuickSettings(
            context: Context,
            onResultMessage: (String) -> Unit
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val statusBarManager = context.getSystemService(StatusBarManager::class.java)
                if (statusBarManager != null) {
                    val componentName = ComponentName(context, VpnQuickTileService::class.java)
                    val icon = Icon.createWithResource(context, R.drawable.ic_qs_vpn)
                    runCatching {
                        statusBarManager.requestAddTileService(
                            componentName,
                            context.getString(R.string.vpn_qs_tile_label),
                            icon,
                            context.mainExecutor
                        ) { status ->
                            val msg = when (status) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    "A2Z VPN Quick Tile added to your notification panel!"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    "A2Z VPN tile is already in your Quick Settings."
                                else ->
                                    "Pull down your notification panel, tap Edit (pencil), and drag 'A2Z VPN' into active tiles."
                            }
                            onResultMessage(msg)
                        }
                    }.onFailure {
                        onResultMessage("Pull down your notification panel, tap Edit (pencil), and drag 'A2Z VPN' into active tiles.")
                    }
                    return
                }
            }
            val msg = "Pull down your notification panel, tap Edit (pencil), and add 'A2Z VPN' beside Wi-Fi & Mobile Data."
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            onResultMessage(msg)
        }
    }
}
