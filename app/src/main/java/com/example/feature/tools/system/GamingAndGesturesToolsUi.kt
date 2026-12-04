package com.example.feature.tools.system

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.DsHeroCard
import com.example.core.ui.SubtleStatusChip

/**
 * 6) Game Booster UI (with transparent note about Android's limits).
 */
@Composable
fun GameBoosterToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    val running by GameBoosterService.isRunning.collectAsStateWithLifecycle()
    val activeGame by GameBoosterService.activeGame.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Game Booster", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        activeGame?.let { "Playing: $it" } ?: if (running) "Watching ${cfg.gamePackages.size} selected games" else "Off",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = running,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(gameBoosterEnabled = on) }
                        if (on) GameBoosterService.start(context) else GameBoosterService.stop(context)
                    },
                    modifier = Modifier.testTag("game_booster_switch")
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Note: Android does not let apps boost CPU clocks or kill background apps. Game Booster automates Do Not Disturb and live FPS/temperature monitoring while you play.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        CleanCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto Do Not Disturb while playing", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.gameBoosterAutoDnd,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(gameBoosterAutoDnd = v) } }
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Auto show Live FPS & Temp overlay", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.gameBoosterShowOverlay,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(gameBoosterShowOverlay = v) } }
                )
            }
        }

        CleanCard {
            Text("Select games (${cfg.gamePackages.size})", style = MaterialTheme.typography.titleMedium)
            val sorted = apps.sortedByDescending { it.categoryName == "Games" }
            sorted.take(20).forEach { app ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = app.packageName in cfg.gamePackages,
                        onCheckedChange = { add ->
                            viewModel.updateConfig {
                                val next = it.gamePackages.toMutableSet()
                                if (add) next += app.packageName else next -= app.packageName
                                it.copy(gamePackages = next)
                            }
                        }
                    )
                    Text(app.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    SubtleStatusChip(app.categoryName)
                }
            }
        }
    }
}

/**
 * 8) Edge Panel UI.
 */
@Composable
fun EdgePanelToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val running by EdgePanelService.isRunning.collectAsStateWithLifecycle()
    val hasOverlay = Settings.canDrawOverlays(context)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Edge Panel", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Thin handle on screen edge for favorite apps & tools", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = running,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(edgePanelEnabled = on) }
                        if (on && hasOverlay) EdgePanelService.start(context) else EdgePanelService.stop(context)
                    },
                    modifier = Modifier.testTag("edge_panel_switch")
                )
            }
        }

        if (!hasOverlay) {
            PermissionInlineCard(
                reason = "Display over other apps is needed to place the slim Edge Panel handle on the screen border.",
                actionLabel = "Allow Overlay",
                onClick = { openOverlaySettings(context) }
            )
        }

        CleanCard {
            Text("Handle side", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("LEFT", "RIGHT").forEach { side ->
                    FilterChip(
                        selected = cfg.edgePanelSide == side,
                        onClick = {
                            viewModel.updateConfig { it.copy(edgePanelSide = side) }
                            if (running) EdgePanelService.start(context)
                        },
                        label = { Text(side.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Handle height: ${cfg.edgePanelHeightDp} dp", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.edgePanelHeightDp.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(edgePanelHeightDp = v.toInt()) } },
                onValueChangeFinished = { if (running) EdgePanelService.start(context) },
                valueRange = 70f..200f
            )
            Text("Vertical position: ${cfg.edgePanelYOffsetPct}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.edgePanelYOffsetPct.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(edgePanelYOffsetPct = v.toInt()) } },
                onValueChangeFinished = { if (running) EdgePanelService.start(context) },
                valueRange = 15f..75f
            )
        }
    }
}

/**
 * 9) Floating Assistive Button UI with explicit optional Accessibility disclosure.
 */
@Composable
fun AssistiveButtonToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val running by AssistiveButtonService.isRunning.collectAsStateWithLifecycle()
    val a11yConnected by com.example.core.flavor.PlatformBridge.isAccessibilityConnected.collectAsStateWithLifecycle()
    val hasOverlay = Settings.canDrawOverlays(context)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Floating Assistive Button", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Draggable shortcut button for Home, Volume, Back, Lock & Screenshot", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = running,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(assistiveButtonEnabled = on) }
                        if (on && hasOverlay) AssistiveButtonService.start(context) else AssistiveButtonService.stop(context)
                    },
                    modifier = Modifier.testTag("assistive_btn_switch")
                )
            }
        }

        if (!hasOverlay) {
            PermissionInlineCard(
                reason = "Display over other apps is needed to keep the floating assistive button reachable across apps.",
                actionLabel = "Allow Overlay",
                onClick = { openOverlaySettings(context) }
            )
        }

        if (com.example.core.flavor.FlavorFeatures.isFullVersion) {
            CleanCard {
                Text("Optional Accessibility Service", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Status: ${if (a11yConnected) "Enabled" else "Off (optional)"}. " +
                        "If enabled, A2Z DroidHub uses Android Accessibility strictly to trigger Back, Recents, Lock Screen, and Screenshot when you tap the assistive button. It never reads screen text, passwords, or notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FilledTonalButton(
                    onClick = { openSystemSettings(context, Settings.ACTION_ACCESSIBILITY_SETTINGS) }
                ) {
                    Text(if (a11yConnected) "Manage Accessibility" else "Enable Optional Accessibility")
                }
            }
        } else {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Global screen actions (Back, Recents, Lock Screen, Screenshot) require the Accessibility Service available in the Full version."
            )
        }

        CleanCard {
            Text("Button size: ${cfg.assistiveButtonSizeDp} dp", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.assistiveButtonSizeDp.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(assistiveButtonSizeDp = v.toInt()) } },
                onValueChangeFinished = { if (running) AssistiveButtonService.start(context) },
                valueRange = 42f..68f
            )
            Text("Opacity: ${(cfg.assistiveButtonAlpha * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.assistiveButtonAlpha,
                onValueChange = { v -> viewModel.updateConfig { it.copy(assistiveButtonAlpha = v) } },
                onValueChangeFinished = { if (running) AssistiveButtonService.start(context) },
                valueRange = 0.4f..1f
            )
        }
    }
}

/**
 * 10) Shake & Back-tap Shortcuts UI (honestly labeled "approximate").
 */
@Composable
fun GestureShortcutsToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val running by GestureShortcutService.isRunning.collectAsStateWithLifecycle()
    val lastGesture by GestureShortcutService.lastDetectedGesture.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Shake & Back-Tap Shortcuts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Accelerometer gestures (back-tap is approximate and varies by phone case)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = running,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(gestureShortcutsEnabled = on) }
                        if (on) GestureShortcutService.start(context) else GestureShortcutService.stop(context)
                    },
                    modifier = Modifier.testTag("gesture_shortcuts_switch")
                )
            }
            Spacer(Modifier.height(6.dp))
            SubtleStatusChip("Live test pad: $lastGesture")
        }

        CleanCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Shake phone to toggle Flashlight", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.shakeForTorchEnabled,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(shakeForTorchEnabled = v) } }
                )
            }
            Text("Shake sensitivity: ${(cfg.shakeSensitivity * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = cfg.shakeSensitivity,
                onValueChange = { v -> viewModel.updateConfig { it.copy(shakeSensitivity = v) } },
                valueRange = 0.1f..1f
            )
        }

        CleanCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Double back-tap shortcut (approximate)", style = MaterialTheme.typography.bodyMedium)
                    Text("Tap twice firmly on the back of your phone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.backTapEnabled,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(backTapEnabled = v) } }
                )
            }
            Text("Back-tap sensitivity: ${(cfg.backTapSensitivity * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
            Slider(
                value = cfg.backTapSensitivity,
                onValueChange = { v -> viewModel.updateConfig { it.copy(backTapSensitivity = v) } },
                valueRange = 0.1f..1f
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("flashlight" to "Flashlight", "quick_notes" to "Notes", "voice_recorder" to "Recorder").forEach { (id, label) ->
                    FilterChip(
                        selected = cfg.backTapToolId == id,
                        onClick = { viewModel.updateConfig { it.copy(backTapToolId = id) } },
                        label = { Text(label) }
                    )
                }
            }
        }
    }
}

/**
 * 11) Quick Settings Tiles Guide & Manager UI.
 */
@Composable
fun QuickSettingsTilesManagerScreen() {
    val tiles = listOf(
        "Charge Guard" to "Toggle battery charge limit alert directly from Quick Settings",
        "Focus Mode" to "Start or stop your Focus Mode timer with one tap",
        "Screen Filter" to "Toggle Eye Comfort & Extra Dim overlay",
        "Live Overlay" to "Show or hide live FPS, CPU & temperature stats",
        "Flashlight" to "Instant camera torch toggle",
        "Private DNS Guide" to "Jump straight to Private DNS configuration",
        "Junk Cleaner" to "Open Storage Cleaner to review cache and junk files",
        "Clipboard" to "Open Smart Clipboard history and quick actions"
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("8 Quick Settings Tiles Ready", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Swipe down twice from the top of your screen, tap the Edit (pencil) icon, and drag any A2Z DroidHub tile into your Quick Settings panel.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        tiles.forEach { (title, desc) ->
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    SubtleStatusChip("Installed")
                }
            }
        }
    }
}
