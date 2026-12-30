package com.example.feature.tools.system

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import java.util.Locale

/**
 * 1) Focus Mode UI: timer duration, DND & overlay permission guides, and blocked app selector.
 */
@Composable
fun FocusModeToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val apps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isActive by FocusModeService.isActive.collectAsStateWithLifecycle()
    val remainingSec by FocusModeService.remainingSec.collectAsStateWithLifecycle()
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val hasDnd = nm?.isNotificationPolicyAccessGranted == true
    val hasOverlay = Settings.canDrawOverlays(context)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text(
                text = if (isActive) String.format(Locale.US, "%02d:%02d left", remainingSec / 60, remainingSec % 60)
                else "Focus Mode (${cfg.focusDurationMin} min)",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Turns on Do Not Disturb and pauses distracting apps until your timer ends.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isActive) {
                    Button(
                        onClick = { FocusModeService.stop(context) },
                        modifier = Modifier.testTag("focus_stop_btn")
                    ) { Text("End Focus") }
                } else {
                    Button(
                        onClick = { FocusModeService.start(context, cfg.focusDurationMin) },
                        modifier = Modifier.testTag("focus_start_btn")
                    ) { Text("Start Focus") }
                }
            }
        }

        if (!hasDnd) {
            PermissionInlineCard(
                reason = "Do Not Disturb access lets Focus Mode silence notifications automatically.",
                actionLabel = "Allow DND",
                onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }
            )
        }
        if (!hasOverlay) {
            PermissionInlineCard(
                reason = "Display over other apps lets Focus Mode show a gentle pause screen over blocked apps.",
                actionLabel = "Allow Overlay",
                onClick = { openOverlaySettings(context) }
            )
        }

        CleanCard {
            Text("Session length", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45, 60).forEach { mins ->
                    FilterChip(
                        selected = cfg.focusDurationMin == mins,
                        onClick = { viewModel.updateConfig { it.copy(focusDurationMin = mins) } },
                        label = { Text("${mins}m") }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Allow priority / starred calls", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.focusAllowStarredCalls,
                    onCheckedChange = { v -> viewModel.updateConfig { it.copy(focusAllowStarredCalls = v) } }
                )
            }
        }

        CleanCard {
            Text("Apps to pause during Focus (${cfg.focusBlockedPackages.size} selected)", style = MaterialTheme.typography.titleMedium)
            Text(
                "Requires Usage Access + Overlay to detect when a paused app opens.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            apps.take(16).forEach { app ->
                val checked = app.packageName in cfg.focusBlockedPackages
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { add ->
                            viewModel.updateConfig {
                                val next = it.focusBlockedPackages.toMutableSet()
                                if (add) next += app.packageName else next -= app.packageName
                                it.copy(focusBlockedPackages = next)
                            }
                        }
                    )
                    Text(app.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * 2) Flip to Silence UI.
 */
@Composable
fun FlipToSilenceToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val running by FlipToSilenceService.isRunning.collectAsStateWithLifecycle()
    val silenced by FlipToSilenceService.currentlySilenced.collectAsStateWithLifecycle()
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val hasDnd = nm?.isNotificationPolicyAccessGranted == true

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Flip to Silence", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (silenced) "Phone is face-down · Silenced"
                        else if (running) "Listening · Place face-down to mute"
                        else "Uses accelerometer and proximity sensor to mute face-down",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = running,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(flipToSilenceEnabled = on) }
                        if (on) FlipToSilenceService.start(context) else FlipToSilenceService.stop(context)
                    },
                    modifier = Modifier.testTag("flip_silence_switch")
                )
            }
        }

        if (!hasDnd) {
            PermissionInlineCard(
                reason = "Do Not Disturb access lets Flip to Silence mute alerts and restore them when you pick up the phone.",
                actionLabel = "Allow DND",
                onClick = { openSystemSettings(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) }
            )
        }

        CleanCard {
            Text("Mute behavior", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = cfg.flipToSilenceMode == "DND",
                    onClick = { viewModel.updateConfig { it.copy(flipToSilenceMode = "DND") } },
                    label = { Text("Do Not Disturb") }
                )
                FilterChip(
                    selected = cfg.flipToSilenceMode == "SILENT",
                    onClick = { viewModel.updateConfig { it.copy(flipToSilenceMode = "SILENT") } },
                    label = { Text("Silent ringer") }
                )
            }
        }
    }
}

/**
 * 3) Driving Mode UI.
 */
@Composable
fun DrivingModeToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val active by DrivingModeService.isActive.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Text("Driving Mode", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                if (active) "Active · Do Not Disturb enabled for distraction-free driving."
                else "Turns on Do Not Disturb and keeps quick large buttons handy while driving.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val next = !active
                    viewModel.updateConfig { it.copy(drivingModeEnabled = next) }
                    if (next) DrivingModeService.start(context) else DrivingModeService.stop(context)
                },
                modifier = Modifier.fillMaxWidth().testTag("driving_mode_toggle_btn")
            ) {
                Text(if (active) "Exit Driving Mode" else "Start Driving Mode")
            }
        }

        CleanCard {
            Text("Car Bluetooth & quick reply", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cfg.drivingBtDeviceName,
                onValueChange = { v -> viewModel.updateConfig { it.copy(drivingBtDeviceName = v) } },
                label = { Text("Car Bluetooth device name (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = cfg.drivingAutoReplyMessage,
                onValueChange = { v -> viewModel.updateConfig { it.copy(drivingAutoReplyMessage = v) } },
                label = { Text("Quick SMS reply message") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Open Maps") }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Dialer") }
            }
        }
    }
}

/**
 * 4) Wind-Down (Bedtime) UI.
 */
@Composable
fun WindDownToolScreen(
    viewModel: SystemToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val cfg by viewModel.config.collectAsStateWithLifecycle()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsHeroCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Wind-Down (Bedtime)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        String.format(Locale.US, "Schedule %02d:%02d → %02d:%02d", cfg.windDownStartHour, cfg.windDownStartMin, cfg.windDownEndHour, cfg.windDownEndMin),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = cfg.windDownEnabled,
                    onCheckedChange = { on ->
                        viewModel.updateConfig { it.copy(windDownEnabled = on) }
                        WindDownScheduler.syncSchedule(context, cfg.copy(windDownEnabled = on))
                    },
                    modifier = Modifier.testTag("wind_down_switch")
                )
            }
        }

        CleanCard {
            Text("Bedtime start hour: ${cfg.windDownStartHour}:00", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.windDownStartHour.toFloat(),
                onValueChange = { h ->
                    val next = cfg.copy(windDownStartHour = h.toInt())
                    viewModel.updateConfig { next }
                    WindDownScheduler.syncSchedule(context, next)
                },
                valueRange = 19f..23f,
                steps = 3
            )
            Text("Wake-up hour: ${cfg.windDownEndHour}:00", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.windDownEndHour.toFloat(),
                onValueChange = { h ->
                    val next = cfg.copy(windDownEndHour = h.toInt())
                    viewModel.updateConfig { next }
                    WindDownScheduler.syncSchedule(context, next)
                },
                valueRange = 5f..10f,
                steps = 4
            )
            Text("Target screen brightness: ${cfg.windDownBrightnessPct}%", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = cfg.windDownBrightnessPct.toFloat(),
                onValueChange = { b -> viewModel.updateConfig { it.copy(windDownBrightnessPct = b.toInt()) } },
                valueRange = 5f..50f
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Enable Do Not Disturb at bedtime", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = cfg.windDownEnableDnd,
                    onCheckedChange = { on -> viewModel.updateConfig { it.copy(windDownEnableDnd = on) } }
                )
            }
        }
    }
}

@Composable
internal fun PermissionInlineCard(
    reason: String,
    actionLabel: String,
    permissionKind: com.example.core.permissions.ToolPermissionKind? = null,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var showGuide by remember { mutableStateOf(false) }
    val inferredKind = remember(permissionKind, actionLabel, reason) {
        permissionKind ?: when {
            actionLabel.contains("Overlay", ignoreCase = true) || reason.contains("over other apps", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.OVERLAY
            actionLabel.contains("DND", ignoreCase = true) || reason.contains("Do Not Disturb", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.DND_ACCESS
            reason.contains("Notification access", ignoreCase = true) || reason.contains("Notification Listener", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.NOTIFICATION_LISTENER
            reason.contains("Accessibility", ignoreCase = true) || actionLabel.contains("Accessibility", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.ACCESSIBILITY
            reason.contains("Usage Access", ignoreCase = true) || actionLabel.contains("Usage", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.USAGE_ACCESS
            reason.contains("Modify system settings", ignoreCase = true) ->
                com.example.core.permissions.ToolPermissionKind.WRITE_SETTINGS
            else -> null
        }
    }

    CleanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(
                onClick = {
                    if (inferredKind != null) showGuide = true else onClick()
                }
            ) { Text(actionLabel) }
        }
    }

    if (showGuide && inferredKind != null) {
        val spec = remember(inferredKind, reason) {
            com.example.core.permissions.ToolPermissionHelper.specFor(inferredKind, reason)
        }
        com.example.core.permissions.PermissionGuideSheet(
            spec = spec,
            onOpenSettings = {
                showGuide = false
                onClick()
            },
            onOpenAppInfoForRestricted = if (!spec.restrictedSettingsTip.isNullOrBlank()) {
                {
                    com.example.core.permissions.ToolPermissionHelper.openSettings(
                        context,
                        com.example.core.permissions.ToolPermissionKind.APP_INFO
                    )
                }
            } else null,
            onDismiss = { showGuide = false }
        )
    }
}

internal fun openSystemSettings(context: Context, action: String) {
    val kind = when (action) {
        Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS -> com.example.core.permissions.ToolPermissionKind.DND_ACCESS
        Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS -> com.example.core.permissions.ToolPermissionKind.NOTIFICATION_LISTENER
        Settings.ACTION_ACCESSIBILITY_SETTINGS -> com.example.core.permissions.ToolPermissionKind.ACCESSIBILITY
        Settings.ACTION_USAGE_ACCESS_SETTINGS -> com.example.core.permissions.ToolPermissionKind.USAGE_ACCESS
        else -> null
    }
    if (kind != null) {
        com.example.core.permissions.ToolPermissionHelper.openSettings(context, kind)
        return
    }
    runCatching {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

internal fun openOverlaySettings(context: Context) {
    com.example.core.permissions.ToolPermissionHelper.openSettings(
        context,
        com.example.core.permissions.ToolPermissionKind.OVERLAY
    )
}
