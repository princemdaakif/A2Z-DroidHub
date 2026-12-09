package com.example.feature.automation

import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.R
import com.example.feature.gaming.GamingOverlayService
import com.example.feature.gaming.GamingToolsPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class QsAutomationActionOption(
    val id: String,
    val label: String,
    val subtitle: String,
    val isPro: Boolean = false
)

object AutomationQuickTileActions {
    val options: List<QsAutomationActionOption> = listOf(
        QsAutomationActionOption("SLEEP_ROUTINE", "Night Routine", "Toggle DND, dim brightness & mute ringtone"),
        QsAutomationActionOption("GAME_MODE", "Game Mode", "Toggle Game Mode Booster & Edge Sidebar"),
        QsAutomationActionOption("FLASHLIGHT", "Flashlight", "Instant camera torch toggle"),
        QsAutomationActionOption("DND_TOGGLE", "Do Not Disturb", "Quickly silence or restore notifications"),
        QsAutomationActionOption("PRIVACY_FLIP", "Privacy Flip", "Lock down Location, Bluetooth & NFC", isPro = true),
        QsAutomationActionOption("HIBERNATE_NOW", "Hibernate Apps", "Freeze selected background apps", isPro = true),
        QsAutomationActionOption("CLEAN_NOW", "Quick Clean", "Trim caches & scan leftover APKs")
    )

    fun requestPinTile(context: Context, onResult: (String) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm != null) {
                val cfg = SmartAutomationPrefs.ensureLoaded(context)
                val comp = ComponentName(context, AutomationQuickTileService::class.java)
                val icon = Icon.createWithResource(context, R.drawable.ic_stat_droidhub)
                runCatching {
                    sbm.requestAddTileService(
                        comp,
                        cfg.qsTileLabel.ifBlank { "DroidHub Auto" },
                        icon,
                        context.mainExecutor
                    ) { status ->
                        val msg = when (status) {
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "Tile added to Quick Settings!"
                            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "Tile is already in your Quick Settings."
                            else -> "Open Quick Settings edit pencil to drag DroidHub tile."
                        }
                        onResult(msg)
                    }
                    return
                }
            }
        }
        onResult("Swipe down Quick Settings twice, tap Edit, and drag \"A2Z Auto\" into your tiles.")
    }
}

class AutomationQuickTileService : TileService() {

    private val ceHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + ceHandler)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val cfg = SmartAutomationPrefs.ensureLoaded(this)
        val isActiveNow = qsTile?.state == Tile.STATE_ACTIVE
        val nextActive = !isActiveNow

        scope.launch {
            val feedback = when (cfg.qsTileActionId) {
                "SLEEP_ROUTINE" -> SmartAutomationExecutor.applySleepRoutine(this@AutomationQuickTileService, nextActive)
                "GAME_MODE" -> {
                    val g = GamingToolsPrefs.update(this@AutomationQuickTileService) {
                        it.copy(gameModeEnabled = nextActive, edgeSidebarEnabled = nextActive)
                    }
                    if (g.edgeSidebarEnabled) GamingOverlayService.start(this@AutomationQuickTileService)
                    else GamingOverlayService.stopIfIdle(this@AutomationQuickTileService)
                    if (nextActive) "Game Mode ON" else "Game Mode OFF"
                }
                "FLASHLIGHT" -> {
                    val on = SmartAutomationExecutor.toggleFlashlight(this@AutomationQuickTileService)
                    if (on) "Flashlight ON" else "Flashlight OFF"
                }
                "DND_TOGGLE" -> {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    if (nm?.isNotificationPolicyAccessGranted == true) {
                        nm.setInterruptionFilter(
                            if (nextActive) NotificationManager.INTERRUPTION_FILTER_PRIORITY
                            else NotificationManager.INTERRUPTION_FILTER_ALL
                        )
                        if (nextActive) "DND ON" else "DND OFF"
                    } else {
                        "Grant DND access in DroidHub"
                    }
                }
                "PRIVACY_FLIP" -> SmartAutomationExecutor.applyPrivacyFlip(this@AutomationQuickTileService, nextActive)
                "HIBERNATE_NOW" -> SmartAutomationExecutor.hibernateSelectedApps(this@AutomationQuickTileService)
                "CLEAN_NOW" -> SmartAutomationExecutor.runScheduledCleanerNow(this@AutomationQuickTileService)
                else -> "Action ran"
            }
            withContext(Dispatchers.Main) {
                qsTile?.apply {
                    label = cfg.qsTileLabel.ifBlank { "A2Z Auto" }
                    state = if (cfg.qsTileActionId == "CLEAN_NOW" || cfg.qsTileActionId == "HIBERNATE_NOW") {
                        Tile.STATE_INACTIVE
                    } else if (nextActive) {
                        Tile.STATE_ACTIVE
                    } else {
                        Tile.STATE_INACTIVE
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        subtitle = feedback.take(28)
                    }
                    updateTile()
                }
                Toast.makeText(this@AutomationQuickTileService, feedback, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun refreshTile() {
        val cfg = SmartAutomationPrefs.ensureLoaded(this)
        qsTile?.apply {
            label = cfg.qsTileLabel.ifBlank { "A2Z Auto" }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "A2Z DroidHub"
            }
            if (state == Tile.STATE_UNAVAILABLE) state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
