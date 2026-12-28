package com.example.feature.tools.pchid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

/**
 * Screen 1 — Simple Connect screen designed for fast 1-tap pairing
 * and smooth simultaneous control across up to 5 Android phones via Bluetooth HID.
 */
@Composable
fun PcConnectScreenContent(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onRequestPermission: () -> Unit,
    onMakeVisible: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onToggleOtherDevices: () -> Unit,
    onToggleRepairHelp: () -> Unit,
    onConnectPc: (PairedPcInfo) -> Unit
) {
    val palette = LocalDroidHubColors.current
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    val controlsEnabled = state.isHidReady
    val phoneLabel = state.localDeviceName.ifBlank { "This phone" }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (state.supportStatus != HidSupportStatus.SUPPORTED && state.supportStatus != HidSupportStatus.CHECKING) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = warnColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_hid_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BluetoothDisabled,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = state.statusDetail.ifBlank {
                            "This phone does not support Bluetooth keyboard and mouse mode."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary
                    )
                }
            }
        }

        // Calm, compact hero card showing the exact phone name for effortless multi-phone setup
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primarySoftBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Computer,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    if (state.isConnectingAny) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.4.dp,
                            color = colors.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = colors.primary.copy(alpha = 0.85f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.primarySoftBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = if (state.isConnectingAny) "Connecting..." else "Ready for PC",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    ),
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = phoneLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = CircleShape,
                    color = colors.primarySoftBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Multi-phone ready · Up to 5 phones",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary
                        )
                    }
                }
            }
        }

        // Primary 1-tap pairing button
        val primaryLabel = when (state.supportStatus) {
            HidSupportStatus.PERMISSION_REQUIRED -> "Allow Bluetooth"
            HidSupportStatus.BLUETOOTH_DISABLED -> "Turn on Bluetooth"
            else -> "Pair new PC"
        }
        val primaryEnabled = state.supportStatus == HidSupportStatus.SUPPORTED ||
            state.supportStatus == HidSupportStatus.PERMISSION_REQUIRED ||
            state.supportStatus == HidSupportStatus.BLUETOOTH_DISABLED

        Button(
            onClick = {
                when (state.supportStatus) {
                    HidSupportStatus.PERMISSION_REQUIRED -> onRequestPermission()
                    HidSupportStatus.BLUETOOTH_DISABLED -> onEnableBluetooth()
                    else -> onMakeVisible()
                }
            },
            enabled = primaryEnabled,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                disabledContainerColor = colors.cardBorder,
                disabledContentColor = colors.textSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("pc_hid_visible_btn")
        ) {
            Text(
                text = primaryLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        // Your paired PCs
        Text(
            text = "Your PCs",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = colors.textPrimary
        )

        if (state.pairedComputers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (state.supportStatus == HidSupportStatus.PERMISSION_REQUIRED) {
                        "Allow Bluetooth to see your paired PCs."
                    } else {
                        "Tap \"Pair new PC\", then select \"$phoneLabel\" on your PC."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(18.dp)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.pairedComputers.forEach { pc ->
                    ComputerRowCard(
                        pc = pc,
                        controlsEnabled = controlsEnabled,
                        colors = colors,
                        onClick = { onConnectPc(pc) }
                    )
                }
            }
        }

        // Compact Fix & re-pair toggle (clean card only shown when needed)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            TextButton(
                onClick = onToggleRepairHelp,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("pc_hid_help_toggle_btn")
            ) {
                Text(
                    text = "Fix & re-pair",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = if (state.showRepairHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = state.showRepairHelp,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_hid_repair_help_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Quick re-pair (2 steps)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "1. Remove \"$phoneLabel\" in your PC's Bluetooth settings.\n" +
                            "2. Tap Make visible below, then add it again on your PC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onMakeVisible,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("Make visible", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenBluetoothSettings,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text("BT settings", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (state.otherPairedDevices.isNotEmpty()) {
            TextButton(
                onClick = onToggleOtherDevices,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    if (state.showOtherDevices) {
                        "Hide other devices (${state.otherPairedDevices.size})"
                    } else {
                        "Other Bluetooth devices (${state.otherPairedDevices.size})"
                    },
                    color = colors.textSecondary
                )
            }
            if (state.showOtherDevices) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    state.otherPairedDevices.forEach { dev ->
                        ComputerRowCard(
                            pc = dev,
                            controlsEnabled = controlsEnabled,
                            colors = colors,
                            onClick = { onConnectPc(dev) }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ComputerRowCard(
    pc: PairedPcInfo,
    controlsEnabled: Boolean,
    colors: PcHidVisualTokens,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBg,
        border = BorderStroke(
            width = 1.dp,
            color = if (pc.isConnecting) colors.primary.copy(alpha = 0.5f) else colors.cardBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (controlsEnabled) 1f else 0.55f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = controlsEnabled, onClick = onClick)
            .testTag("pc_hid_device_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primarySoftBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = stringResource(R.string.cd_paired_pc),
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pc.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = when {
                        pc.isConnected -> "Connected"
                        pc.isConnecting -> "Connecting..."
                        else -> "Paired"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        pc.isConnected -> colors.connectedGreen
                        pc.isConnecting -> colors.primary
                        else -> colors.textSecondary
                    }
                )
            }
            Spacer(Modifier.width(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (pc.isConnecting) colors.primary else colors.primarySoftBg
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (pc.isConnecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimary
                        )
                    }
                    Text(
                        text = when {
                            pc.isConnected -> "Open"
                            pc.isConnecting -> "Stop"
                            else -> "Connect"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (pc.isConnecting) colors.onPrimary else colors.primary
                    )
                }
            }
        }
    }
}
