package com.example.feature.tools.system

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 12) Notification History UI.
 */
@Composable
fun NotificationHistoryToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val logs by viewModel.notificationLogs.collectAsStateWithLifecycle()
    val listenerReady by com.example.core.flavor.PlatformBridge.isNotificationListenerConnected.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val filtered = remember(logs, query) {
        if (query.isBlank()) logs
        else logs.filter {
            it.appName.contains(query, true) || it.title.contains(query, true) || it.text.contains(query, true)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!com.example.core.flavor.FlavorFeatures.isFullVersion) {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Notification History requires Notification Listener access available in the Full version."
            )
        }
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notification History", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("${logs.size} saved locally · Stored only on your phone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.notifHistoryEnabled && com.example.core.flavor.FlavorFeatures.isFullVersion,
                    enabled = com.example.core.flavor.FlavorFeatures.isFullVersion,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(notifHistoryEnabled = v) } },
                    modifier = Modifier.testTag("notif_history_switch")
                )
            }
        }

        if (com.example.core.flavor.FlavorFeatures.isFullVersion && !listenerReady) {
            PermissionInlineCard(
                reason = "Notification access lets DroidHub keep a local history of notifications you may have swiped away.",
                actionLabel = "Grant Access",
                onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
        }

        CleanCard {
            Text("Keep history for ${cfg.notifHistoryRetentionDays} days", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 7, 14, 30).forEach { days ->
                    FilterChip(
                        selected = cfg.notifHistoryRetentionDays == days,
                        onClick = { viewModel.updateConfig { it.copy(notifHistoryRetentionDays = days) } },
                        label = { Text("${days}d") }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search app, title, or message...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = viewModel::clearNotificationHistory, modifier = Modifier.fillMaxWidth()) {
                Text("Clear saved history")
            }
        }

        if (filtered.isEmpty()) {
            CleanCard {
                Text(
                    "No notifications logged yet. Turn on Notification History and grant Notification Access above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            filtered.take(40).forEach { item ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.appName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text(fmt.format(Date(item.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    if (item.text.isNotBlank()) {
                        Text(item.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (item.wasBlocked || item.postponedForDigest) {
                        Spacer(Modifier.height(4.dp))
                        SubtleStatusChip(if (item.wasBlocked) "Blocked" else "Held for summary")
                    }
                }
            }
        }
    }
}

/**
 * 13) Notification Summary (scheduled digest) UI.
 */
@Composable
fun NotificationSummaryToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    val logs by viewModel.notificationLogs.collectAsStateWithLifecycle()
    val listenerReady by com.example.core.flavor.PlatformBridge.isNotificationListenerConnected.collectAsStateWithLifecycle()
    val pendingCount = logs.count { it.postponedForDigest }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!com.example.core.flavor.FlavorFeatures.isFullVersion) {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Notification Summary requires Notification Listener access available in the Full version."
            )
        }
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notification Summary", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("$pendingCount pending items waiting for digest", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.notifSummaryEnabled && com.example.core.flavor.FlavorFeatures.isFullVersion,
                    enabled = com.example.core.flavor.FlavorFeatures.isFullVersion,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(notifSummaryEnabled = v) } },
                    modifier = Modifier.testTag("notif_summary_switch")
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = viewModel::deliverSummaryNow,
                enabled = com.example.core.flavor.FlavorFeatures.isFullVersion,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Deliver Summary Now ($pendingCount)")
            }
        }

        if (com.example.core.flavor.FlavorFeatures.isFullVersion && !listenerReady) {
            PermissionInlineCard(
                reason = "Notification access is required to hold non-urgent app alerts into a grouped summary.",
                actionLabel = "Grant Access",
                onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
        }

        CleanCard {
            OutlinedTextField(
                value = cfg.notifSummaryHoursCsv,
                onValueChange = { v -> viewModel.updateConfig { it.copy(notifSummaryHoursCsv = v) } },
                label = { Text("Summary hours (24h, comma-separated e.g. 12,19)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        CleanCard {
            Text("Apps included in summary (${cfg.notifSummaryPackages.size})", style = MaterialTheme.typography.titleMedium)
            apps.take(16).forEach { app ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = app.packageName in cfg.notifSummaryPackages,
                        onCheckedChange = { add ->
                            viewModel.updateConfig {
                                val next = it.notifSummaryPackages.toMutableSet()
                                if (add) next += app.packageName else next -= app.packageName
                                it.copy(notifSummaryPackages = next)
                            }
                        }
                    )
                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/**
 * 14) Notification Blocker UI.
 */
@Composable
fun NotificationBlockerToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    val blockedCount by viewModel.blockedNotifCount.collectAsStateWithLifecycle()
    val listenerReady by com.example.core.flavor.PlatformBridge.isNotificationListenerConnected.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!com.example.core.flavor.FlavorFeatures.isFullVersion) {
            com.example.core.flavor.FullVersionNoticeCard(
                reason = "Notification Blocker requires Notification Listener access available in the Full version."
            )
        }
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notification Blocker", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("$blockedCount noisy alerts blocked · Logged privately for review", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.notifBlockerEnabled && com.example.core.flavor.FlavorFeatures.isFullVersion,
                    enabled = com.example.core.flavor.FlavorFeatures.isFullVersion,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(notifBlockerEnabled = v) } },
                    modifier = Modifier.testTag("notif_blocker_switch")
                )
            }
        }

        if (com.example.core.flavor.FlavorFeatures.isFullVersion && !listenerReady) {
            PermissionInlineCard(
                reason = "Notification access lets DroidHub dismiss muted apps and spam keywords automatically.",
                actionLabel = "Grant Access",
                onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
            )
        }

        CleanCard {
            OutlinedTextField(
                value = cfg.notifBlockerKeywordsCsv,
                onValueChange = { v -> viewModel.updateConfig { it.copy(notifBlockerKeywordsCsv = v) } },
                label = { Text("Block notifications containing keywords (comma-separated)") },
                placeholder = { Text("promo, sale, offer, flash deal") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        CleanCard {
            Text("Muted apps (${cfg.notifBlockerMutedPackages.size})", style = MaterialTheme.typography.titleMedium)
            apps.take(16).forEach { app ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = app.packageName in cfg.notifBlockerMutedPackages,
                        onCheckedChange = { add ->
                            viewModel.updateConfig {
                                val next = it.notifBlockerMutedPackages.toMutableSet()
                                if (add) next += app.packageName else next -= app.packageName
                                it.copy(notifBlockerMutedPackages = next)
                            }
                        }
                    )
                    Text(app.label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/**
 * 16) Always-On Clock (Screen Saver / DreamService) UI.
 */
@Composable
fun AlwaysOnClockToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Always-On Clock (Screen Saver)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Uses Android's built-in Screen Saver (DreamService) while charging or docked. Works on every phone without waking the CPU.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { openSystemSettings(context, Settings.ACTION_DREAM_SETTINGS) },
                modifier = Modifier.fillMaxWidth().testTag("open_dream_settings_btn")
            ) {
                Text("Select \"A2Z Always-On Clock\" in Screen Saver")
            }
        }

        CleanCard {
            Text("Clock style", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DIGITAL" to "Digital", "MINIMAL" to "Minimal", "LARGE" to "Large").forEach { (id, label) ->
                    FilterChip(
                        selected = cfg.aodClockStyle == id,
                        onClick = { viewModel.updateConfig { it.copy(aodClockStyle = id) } },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Clock brightness: ${cfg.aodBrightnessPct}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.aodBrightnessPct.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(aodBrightnessPct = v.toInt()) } },
                valueRange = 5f..60f
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("OLED burn-in pixel shift", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = cfg.aodBurnInShift, onCheckedChange = { v -> viewModel.updateConfig { it.copy(aodBurnInShift = v) } })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Show unread notification count", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = cfg.aodShowNotifCount, onCheckedChange = { v -> viewModel.updateConfig { it.copy(aodShowNotifCount = v) } })
            }
        }
    }
}

/**
 * 17) Charging Animation & Info Overlay UI.
 */
@Composable
fun ChargingAnimationToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val hasOverlay = Settings.canDrawOverlays(context)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Charging Animation & Info", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Briefly displays live wattage, voltage & % when charger connects", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = cfg.chargingAnimEnabled,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(chargingAnimEnabled = v) } },
                    modifier = Modifier.testTag("charging_anim_switch")
                )
            }
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = {
                    if (hasOverlay) ChargingAnimationOverlay.showBriefly(context, cfg.chargingAnimStyle, cfg.chargingAnimDurationSec)
                    else openOverlaySettings(context)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (hasOverlay) "Preview Animation Now" else "Allow Overlay to Preview")
            }
        }

        CleanCard {
            Text("Animation style", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("PULSE_RING" to "Pulse Ring", "WAVE" to "Wave", "MINIMAL" to "Minimal").forEach { (id, label) ->
                    FilterChip(
                        selected = cfg.chargingAnimStyle == id,
                        onClick = { viewModel.updateConfig { it.copy(chargingAnimStyle = id) } },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Display duration: ${cfg.chargingAnimDurationSec} seconds", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.chargingAnimDurationSec.toFloat(),
                onValueChange = { v -> viewModel.updateConfig { it.copy(chargingAnimDurationSec = v.toInt()) } },
                valueRange = 3f..10f,
                steps = 6
            )
        }
    }
}
