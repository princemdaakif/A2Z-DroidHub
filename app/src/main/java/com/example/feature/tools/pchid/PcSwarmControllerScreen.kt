package com.example.feature.tools.pchid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

/**
 * Dedicated multi-device Swarm Controller screen for monitoring and managing
 * up to 5 connected Android phones simultaneously over ultra-fast Wi-Fi Ultra sync.
 */
@Composable
fun PcSwarmControllerScreen(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onRefreshSwarm: () -> Unit,
    onTogglePauseAll: () -> Unit,
    onToggleDevicePause: (id: String, pause: Boolean) -> Unit,
    onKickDevice: (id: String) -> Unit,
    onSyncAction: (label: String, modifiers: Int, keyUsage: Int, consumerUsage: Int) -> Unit,
    onSyncPulse: () -> Unit,
    onGoToWifiConnect: () -> Unit,
    onSharePcScript: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    val errorColor = MaterialTheme.colorScheme.error
    val haptic = LocalHapticFeedback.current

    val isWifiSwarmActive = state.connectedTransport == PcConnectionMode.WIFI
    val maxSlots = state.swarmMaxSlots.coerceAtLeast(1)
    val devices = state.swarmDevices
    val totalEvents = remember(devices) { devices.sumOf { it.eventCount } }
    val avgLatency = remember(devices) {
        val valid = devices.mapNotNull { it.latencyMs }
        if (valid.isEmpty()) state.lanLatencyMs else valid.average().toInt()
    }

    var pendingKickDevice by remember { mutableStateOf<SwarmDeviceInfo?>(null) }
    var showLockConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.swarmLastSyncEvent?.timestampMs) {
        if (state.swarmLastSyncEvent != null) {
            haptic.performLightTapIfEnabled(state.settings.vibrateOnTap)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 5-Slot Swarm Status Radar Card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("swarm_status_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isWifiSwarmActive) {
                                "${devices.size} / $maxSlots phones"
                            } else {
                                "0 / $maxSlots phones"
                            },
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            ),
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (isWifiSwarmActive) {
                                state.connectedName ?: "Connected PC"
                            } else {
                                "Connect via Wi-Fi Ultra to sync"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (isWifiSwarmActive) {
                            colors.connectedGreen.copy(alpha = 0.14f)
                        } else {
                            colors.primarySoftBg
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isWifiSwarmActive) Icons.Rounded.Bolt else Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = if (isWifiSwarmActive) colors.connectedGreen else colors.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = when {
                                    isWifiSwarmActive && avgLatency != null -> "$avgLatency ms"
                                    isWifiSwarmActive -> "Live"
                                    else -> "Offline"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isWifiSwarmActive) colors.connectedGreen else colors.primary
                            )
                        }
                    }
                }

                // 5 Individual Hardware Slot Dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (slotIndex in 0 until maxSlots) {
                        val dev = devices.getOrNull(slotIndex)
                        val slotColor = when {
                            dev == null -> colors.cardBorder
                            dev.isPaused -> warnColor
                            else -> colors.connectedGreen
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (dev != null) slotColor.copy(alpha = 0.14f)
                                        else colors.background.copy(alpha = 0.6f)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (dev != null) slotColor.copy(alpha = 0.55f) else colors.cardBorder,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Smartphone,
                                    contentDescription = if (dev != null) dev.name else "Empty slot ${slotIndex + 1}",
                                    tint = if (dev != null) slotColor else colors.textSecondary.copy(alpha = 0.35f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Text(
                                text = "Slot ${slotIndex + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dev != null) colors.textPrimary else colors.textSecondary.copy(alpha = 0.6f),
                                maxLines = 1
                            )
                        }
                    }
                }

                if (isWifiSwarmActive) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SwarmMetricChip(label = "Active", value = "${state.swarmActiveCount}", colors = colors)
                        SwarmMetricChip(label = "Paused", value = "${devices.count { it.isPaused }}", colors = colors)
                        SwarmMetricChip(label = "Inputs", value = formatCompactCount(totalEvents), colors = colors)
                    }
                }
            }
        }

        // Live sync pulse indicator when any phone broadcasts an event
        AnimatedVisibility(
            visible = state.swarmLastSyncEvent != null && isWifiSwarmActive,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            state.swarmLastSyncEvent?.let { evt ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primarySoftBg,
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${evt.label} · from ${evt.fromDevice}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (!isWifiSwarmActive) {
            // Honest not-connected empty state with direct 1-tap actions
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primarySoftBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "Sync up to 5 Android phones",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = "Run Start_DroidHub_PC.cmd on your Windows PC, then connect up to 5 phones over Wi-Fi Ultra to monitor latency, pause input, or trigger synced actions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Button(
                        onClick = onGoToWifiConnect,
                        shape = RoundedCornerShape(26.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("swarm_connect_wifi_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Connect via Wi-Fi Ultra",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    OutlinedButton(
                        onClick = onSharePcScript,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("swarm_share_pc_file_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Send Start_DroidHub_PC.cmd",
                            color = colors.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        } else {
            // Instant Sync Controls
            Text(
                text = "Synced controls",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onTogglePauseAll,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.swarmAllPaused) colors.primary else colors.primarySoftBg,
                        contentColor = if (state.swarmAllPaused) colors.onPrimary else colors.primary
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("swarm_pause_all_btn")
                ) {
                    Icon(
                        imageVector = if (state.swarmAllPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (state.swarmAllPaused) "Resume all" else "Pause all",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onSyncPulse,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("swarm_sync_ping_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Sync ping",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SwarmQuickActionChip(
                    icon = Icons.Rounded.PlayArrow,
                    label = "Play",
                    colors = colors,
                    modifier = Modifier.weight(1f),
                    testTag = "swarm_action_play",
                    onClick = { onSyncAction("Play/Pause", 0, 0, HidReportDescriptor.MEDIA_PLAY_PAUSE) }
                )
                SwarmQuickActionChip(
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    label = "Mute",
                    colors = colors,
                    modifier = Modifier.weight(1f),
                    testTag = "swarm_action_mute",
                    onClick = { onSyncAction("Mute", 0, 0, HidReportDescriptor.MEDIA_MUTE) }
                )
                SwarmQuickActionChip(
                    icon = Icons.Rounded.Lock,
                    label = "Lock",
                    colors = colors,
                    modifier = Modifier.weight(1f),
                    testTag = "swarm_action_lock",
                    onClick = { showLockConfirm = true }
                )
            }

            // Connected devices header + refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Connected phones",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = onRefreshSwarm,
                    modifier = Modifier.testTag("swarm_refresh_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh swarm list",
                        tint = colors.primary
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                devices.forEach { dev ->
                    SwarmDeviceRowCard(
                        device = dev,
                        colors = colors,
                        warnColor = warnColor,
                        errorColor = errorColor,
                        onTogglePause = { onToggleDevicePause(dev.id, !dev.isPaused) },
                        onRequestKick = { pendingKickDevice = dev }
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    pendingKickDevice?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingKickDevice = null },
            title = { Text(if (target.isSelf) "Disconnect this phone?" else "Disconnect ${target.name}?") },
            text = {
                Text(
                    if (target.isSelf) {
                        "This phone will disconnect from the PC immediately."
                    } else {
                        "This will free a slot in the swarm and release any keys held by ${target.name}."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onKickDevice(target.id)
                        pendingKickDevice = null
                    }
                ) {
                    Text("Disconnect", color = errorColor, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingKickDevice = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showLockConfirm) {
        AlertDialog(
            onDismissRequest = { showLockConfirm = false },
            title = { Text("Lock PC now?") },
            text = { Text("Sends Win+L to the PC and notifies all connected phones.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSyncAction(
                            "PC locked",
                            HidReportDescriptor.MOD_LEFT_GUI,
                            HidReportDescriptor.usageForLetter('L'),
                            0
                        )
                        showLockConfirm = false
                    }
                ) {
                    Text("Lock PC", color = colors.primary, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLockConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SwarmMetricChip(
    label: String,
    value: String,
    colors: PcHidVisualTokens
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun SwarmQuickActionChip(
    icon: ImageVector,
    label: String,
    colors: PcHidVisualTokens,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SwarmDeviceRowCard(
    device: SwarmDeviceInfo,
    colors: PcHidVisualTokens,
    warnColor: androidx.compose.ui.graphics.Color,
    errorColor: androidx.compose.ui.graphics.Color,
    onTogglePause: () -> Unit,
    onRequestKick: () -> Unit
) {
    val accent = if (device.isPaused) warnColor else colors.connectedGreen
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBg,
        border = BorderStroke(
            width = 1.dp,
            color = if (device.isPaused) warnColor.copy(alpha = 0.45f) else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("swarm_device_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Smartphone,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isSelf) {
                        Surface(
                            shape = CircleShape,
                            color = colors.primarySoftBg
                        ) {
                            Text(
                                text = "You",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.primary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val rttLabel = device.latencyMs?.let { "$it ms" } ?: "—"
                Text(
                    text = "${if (device.isPaused) "Paused" else "Active"} · $rttLabel · ${formatCompactCount(device.eventCount)} inputs",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (device.isPaused) warnColor else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${device.ip} · ${formatDuration(device.connectedSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onTogglePause,
                modifier = Modifier.testTag("swarm_pause_device_btn")
            ) {
                Icon(
                    imageVector = if (device.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (device.isPaused) "Resume ${device.name}" else "Pause ${device.name}",
                    tint = if (device.isPaused) colors.connectedGreen else warnColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onRequestKick,
                modifier = Modifier.testTag("swarm_kick_device_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.LinkOff,
                    contentDescription = "Disconnect ${device.name}",
                    tint = errorColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val mins = safe / 60L
    val secs = safe % 60L
    return if (mins >= 60L) {
        val hrs = mins / 60L
        "${hrs}h ${mins % 60L}m"
    } else {
        "${mins}m ${secs.toString().padStart(2, '0')}s"
    }
}

private fun formatCompactCount(count: Long): String = when {
    count >= 10_000L -> "${count / 1000L}k"
    count >= 1_000L -> "${"%.1f".format(count / 1000f)}k"
    else -> count.toString()
}
