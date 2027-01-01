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
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Devices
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
import androidx.compose.ui.graphics.Color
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
 * Screen 1 — Dual-mode Connect screen:
 * - Wi-Fi Ultra (TCP_NODELAY + UDP, < 5 ms latency, 5+ phones at once, works on Wi-Fi/Hotspot/USB)
 * - Bluetooth HID (direct, no PC software)
 */
@Composable
fun PcConnectScreenContent(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onSelectConnectionMode: (PcConnectionMode) -> Unit,
    onSharePcScript: () -> Unit,
    onToggleLanSetupSteps: () -> Unit,
    onScanLanPcs: () -> Unit,
    onSelectLanPc: (LanPcInfo) -> Unit,
    onRemoveSavedLanPc: (String) -> Unit,
    onLanHostChange: (String) -> Unit,
    onLanPinChange: (String) -> Unit,
    onConnectLan: () -> Unit,
    onRequestPermission: () -> Unit,
    onMakeVisible: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onToggleOtherDevices: () -> Unit,
    onToggleRepairHelp: () -> Unit,
    onRunFixAndRepair: () -> Unit,
    onStartNearbyScan: () -> Unit,
    onPairNearbyPc: (PairedPcInfo) -> Unit,
    onDismissExternalWarning: () -> Unit,
    onOpenBtLogs: () -> Unit,
    onConnectPc: (PairedPcInfo) -> Unit,
    onOpenSwarm: () -> Unit,
    onScanQrPayload: (String) -> Unit = {},
    onShowInfo: (String) -> Unit = {}
) {
    val palette = LocalDroidHubColors.current
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Sleek Wi-Fi Ultra / Bluetooth mode switch
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp)
            ) {
                PcConnectionMode.entries.forEach { mode ->
                    val selected = state.connectionMode == mode
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (selected) colors.primary else Color.Transparent)
                            .clickable { onSelectConnectionMode(mode) }
                            .testTag("pc_mode_${mode.name.lowercase()}")
                    ) {
                        Icon(
                            imageVector = if (mode == PcConnectionMode.WIFI) Icons.Rounded.Bolt else Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            tint = if (selected) colors.onPrimary else colors.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) colors.onPrimary else colors.textPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (state.connectionMode == PcConnectionMode.WIFI) {
            PcWifiConnectSection(
                state = state,
                colors = colors,
                onSharePcScript = onSharePcScript,
                onToggleSetupSteps = onToggleLanSetupSteps,
                onScanPcs = onScanLanPcs,
                onSelectPc = onSelectLanPc,
                onRemoveSavedPc = onRemoveSavedLanPc,
                onHostChange = onLanHostChange,
                onPinChange = onLanPinChange,
                onConnect = onConnectLan,
                onScanQrPayload = onScanQrPayload,
                onShowInfo = onShowInfo
            )
        } else {
            BluetoothConnectSection(
                state = state,
                colors = colors,
                warnColor = warnColor,
                onSwitchToWifi = { onSelectConnectionMode(PcConnectionMode.WIFI) },
                onRequestPermission = onRequestPermission,
                onMakeVisible = onMakeVisible,
                onEnableBluetooth = onEnableBluetooth,
                onOpenBluetoothSettings = onOpenBluetoothSettings,
                onToggleOtherDevices = onToggleOtherDevices,
                onToggleRepairHelp = onToggleRepairHelp,
                onRunFixAndRepair = onRunFixAndRepair,
                onStartNearbyScan = onStartNearbyScan,
                onPairNearbyPc = onPairNearbyPc,
                onDismissExternalWarning = onDismissExternalWarning,
                onOpenBtLogs = onOpenBtLogs,
                onConnectPc = onConnectPc
            )
        }

        // Quick entry to the dedicated 5-phone Swarm Controller
        Surface(
            onClick = onOpenSwarm,
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_open_swarm_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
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
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Swarm controller",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Manage & sync up to ${state.swarmMaxSlots} phones live",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = colors.primarySoftBg
                ) {
                    Text(
                        text = "${state.swarmDevices.size}/${state.swarmMaxSlots}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BluetoothConnectSection(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    warnColor: Color,
    onSwitchToWifi: () -> Unit,
    onRequestPermission: () -> Unit,
    onMakeVisible: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onToggleOtherDevices: () -> Unit,
    onToggleRepairHelp: () -> Unit,
    onRunFixAndRepair: () -> Unit,
    onStartNearbyScan: () -> Unit,
    onPairNearbyPc: (PairedPcInfo) -> Unit,
    onDismissExternalWarning: () -> Unit,
    onOpenBtLogs: () -> Unit,
    onConnectPc: (PairedPcInfo) -> Unit
) {
    val controlsEnabled = state.isHidReady
    val phoneLabel = state.localDeviceName.ifBlank { "This phone" }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.supportStatus != HidSupportStatus.SUPPORTED && state.supportStatus != HidSupportStatus.CHECKING) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = warnColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_hid_status_banner")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.BluetoothDisabled,
                            contentDescription = null,
                            tint = warnColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (state.supportStatus == HidSupportStatus.UNSUPPORTED) {
                                "This phone does not support Bluetooth keyboard mode"
                            } else {
                                state.statusDetail.ifBlank {
                                    "This phone does not support Bluetooth keyboard mode"
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                    if (state.supportStatus == HidSupportStatus.UNSUPPORTED) {
                        Button(
                            onClick = onSwitchToWifi,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("pc_hid_unsupported_switch_wifi_btn")
                        ) {
                            Text("Switch to Wi-Fi Ultra", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (state.btExternalSettingsWarning) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = warnColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_bt_external_warning_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Pairing was started from Android Bluetooth settings. Windows may bind calls/contacts instead of keyboard & mouse. Remove the PC and use \"Pair new PC\" here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onDismissExternalWarning,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("OK", color = warnColor, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Calm fallback pill if Bluetooth HID was rejected by Windows/OEM stack
        if (state.btLastFailed) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.primarySoftBg,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_bt_fallback_wifi_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Bluetooth refused by PC? Use Wi-Fi Ultra.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onSwitchToWifi,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Switch", color = colors.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Hero card
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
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
                Spacer(Modifier.height(12.dp))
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
                Spacer(Modifier.height(10.dp))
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
                            text = "No PC software · Up to 5 phones",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.primary
                        )
                    }
                }
            }
        }

        val primaryLabel = when {
            state.supportStatus == HidSupportStatus.PERMISSION_REQUIRED -> "Allow Bluetooth"
            state.supportStatus == HidSupportStatus.BLUETOOTH_DISABLED -> "Turn on Bluetooth"
            state.supportStatus == HidSupportStatus.SUPPORTED && !state.btAppRegistered -> "Registering keyboard & mouse..."
            else -> "Pair new PC"
        }
        val primaryEnabled = (state.supportStatus == HidSupportStatus.SUPPORTED && state.btAppRegistered) ||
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

        // Live pairing steps card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_bt_pairing_steps_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Live pairing steps",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                val activeIdx = state.btPairingStep.index
                listOf(
                    1 to "1. Phone discoverable for 5 minutes",
                    2 to "2. On your PC: Settings > Bluetooth & devices > Add device > Bluetooth > choose this phone",
                    3 to "3. Auto-confirm pairing request & watch bond state",
                    4 to "4. Connect HID profile & send test key to confirm"
                ).forEach { (stepNo, label) ->
                    val done = activeIdx > stepNo && state.btPairingStep != BtPairingStep.FAILED
                    val current = activeIdx == stepNo || (stepNo == 4 && (state.btPairingStep == BtPairingStep.CONNECTING_HID || state.btPairingStep == BtPairingStep.TESTING_KEY))
                    Text(
                        text = if (done) "✓ $label" else if (current) "→ $label" else label,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (current || done) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = when {
                            done -> colors.connectedGreen
                            current -> colors.primary
                            else -> colors.textSecondary
                        }
                    )
                }
                if (state.btPairingStepMessage.isNotBlank()) {
                    Text(
                        text = state.btPairingStepMessage,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.btPairingStep == BtPairingStep.FAILED) warnColor else colors.primary
                    )
                }
            }
        }

        // Pair from this phone: scan nearby PCs & HID connect directly
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_bt_pair_from_phone_card")
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pair from this phone",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Find nearby PCs without opening Android Bluetooth settings",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onStartNearbyScan,
                        enabled = !state.btScanningNearby && state.supportStatus != HidSupportStatus.UNSUPPORTED,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("pc_bt_scan_nearby_btn")
                    ) {
                        Text(if (state.btScanningNearby) "Scanning..." else "Scan")
                    }
                }
                if (state.btNearbyPcs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.btNearbyPcs.forEach { pc ->
                            ComputerRowCard(
                                pc = pc,
                                controlsEnabled = state.supportStatus == HidSupportStatus.SUPPORTED && state.btAppRegistered,
                                colors = colors,
                                onClick = { onPairNearbyPc(pc) }
                            )
                        }
                    }
                }
            }
        }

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
                        text = "Windows fix (3 steps)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "1. Remove \"$phoneLabel\" in Windows Settings → Bluetooth & devices, and unpair the PC on this phone.\n" +
                            "2. Tap \"Pair new PC\" above first (stay on this screen).\n" +
                            "3. On Windows, click Add device → Bluetooth and select \"$phoneLabel\".\n" +
                            "Do NOT initiate pairing from Android Bluetooth settings — Windows pairs phones for calls/contacts instead of keyboard & mouse.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onRunFixAndRepair,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("pc_hid_fix_repair_btn")
                        ) {
                            Text("Remove old bond", maxLines = 1, fontWeight = FontWeight.Bold)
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
                    if (BluetoothPairingFormatter.shouldSuggestWifiUltra(state.btFailureCount, state.supportStatus != HidSupportStatus.UNSUPPORTED)) {
                        Text(
                            text = "Multiple pairing failures (${state.btFailureCount}) — Wi-Fi Ultra is recommended for this PC/phone pair.",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = warnColor
                        )
                    }
                    Button(
                        onClick = onSwitchToWifi,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Use Wi-Fi Ultra instead", maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onOpenBtLogs,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pc_open_bt_logs_btn")
        ) {
            Text(
                text = "Bluetooth logs & diagnostics (${state.btLogs.size})",
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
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
