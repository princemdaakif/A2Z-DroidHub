package com.example.feature.tools.game_controller_suite

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/**
 * Instant 1-Tap Quick Pairing Modal Overlay rendered directly over the landscape controller canvas
 * so players can connect a PC/TV, share 1v1 QR/PIN, or toggle 1v1 Input Split without leaving gameplay.
 */
@Composable
fun GameQuickPairingModalOverlay(
    state: GameControllerUiState,
    onDismiss: () -> Unit,
    onOpenFullPairing: () -> Unit,
    onSelectProtocol: (ConnectionProtocol) -> Unit,
    onScanHosts: () -> Unit,
    onUpdateManualHost: (String) -> Unit,
    onUpdateManualPort: (String) -> Unit,
    onConnectHost: (DiscoveredHost) -> Unit,
    onConnectManual: () -> Unit,
    onDisconnect: () -> Unit,
    onRegeneratePin: () -> Unit,
    onJoinRoomInput: (String) -> Unit,
    onToggleSplit1v1: (Boolean) -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onRepairBluetooth: (String?) -> Unit = {},
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showJoinPinDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var joinInputText by remember { mutableStateOf("") }

    val qrBitmap = remember(state.roomInvitePayload) {
        GameQrCodec.generateQrBitmap(state.roomInvitePayload, 220)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showQrScannerDialog = true
        else {
            onShowMessage("Camera permission denied — enter 4-digit Room PIN manually.")
            showJoinPinDialog = true
        }
    }

    BackHandler(onBack = onDismiss)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF04070E).copy(alpha = 0.78f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("game_quick_pairing_overlay")
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(GameCtrlPalette.CardGlassBrush)
                .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(14.dp)
        ) {
            val wideTwoPane = maxWidth >= 560.dp

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.isConnected) GameCtrlPalette.ConnectedGreen
                                else GameCtrlPalette.AccentGlow
                            )
                    )
                    Text(
                        text = if (state.isConnected) {
                            "QUICK PAIRING • ${state.connectedHostName} (${state.latencyMs}ms)"
                        } else {
                            "QUICK PAIRING • SOLO OR 1v1 READY"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                            fontSize = 13.5.sp
                        ),
                        color = GameCtrlPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (state.isConnected) {
                        Surface(
                            onClick = onDisconnect,
                            shape = RoundedCornerShape(9.dp),
                            color = GameCtrlPalette.DangerBg,
                            border = BorderStroke(1.dp, GameCtrlPalette.DangerBorder),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text(
                                text = "Disconnect",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = GameCtrlPalette.DangerRed,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        onClick = onOpenFullPairing,
                        shape = RoundedCornerShape(9.dp),
                        color = GameCtrlPalette.ControlSurface,
                        border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("quick_pairing_full_btn")
                    ) {
                        Text(
                            text = "Advanced",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = GameCtrlPalette.AccentGlow,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("quick_pairing_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close pairing overlay",
                            tint = GameCtrlPalette.TextPrimary
                        )
                    }
                }

                // Protocol Tabs: [Wi-Fi UDP] | [Bluetooth] | [Wireless ADB]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GameCtrlPalette.ControlRecessed)
                        .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(12.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ConnectionProtocol.entries.forEach { proto ->
                        val selected = state.protocol == proto
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(9.dp))
                                .background(
                                    if (selected) GameCtrlPalette.AccentIndigo else Color.Transparent
                                )
                                .clickable { onSelectProtocol(proto) }
                                .padding(vertical = 6.dp)
                                .testTag("quick_protocol_tab_${proto.name}")
                        ) {
                            Text(
                                text = proto.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                ),
                                color = if (selected) Color.White else GameCtrlPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Body: 2-pane landscape layout or 1-column fallback
                if (wideTwoPane) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QuickHostsPane(
                            state = state,
                            onScanHosts = onScanHosts,
                            onUpdateManualHost = onUpdateManualHost,
                            onUpdateManualPort = onUpdateManualPort,
                            onConnectHost = { host ->
                                onConnectHost(host)
                            },
                            onConnectManual = onConnectManual,
                            onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                            onRequestDiscoverable = onRequestDiscoverable,
                            onRepairBluetooth = onRepairBluetooth,
                            modifier = Modifier
                                .weight(1.15f)
                                .verticalScroll(rememberScrollState())
                        )
                        QuickMultiplayerAndSplitPane(
                            state = state,
                            qrBitmap = qrBitmap,
                            onRegeneratePin = onRegeneratePin,
                            onOpenJoinDialog = { showJoinPinDialog = true },
                            onOpenQrScanner = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) showQrScannerDialog = true
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onToggleSplit1v1 = onToggleSplit1v1,
                            onCopyPin = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Room PIN", state.roomPin))
                                onShowMessage("Copied Room PIN: ${state.roomPin}")
                            },
                            modifier = Modifier
                                .weight(0.95f)
                                .verticalScroll(rememberScrollState())
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickHostsPane(
                            state = state,
                            onScanHosts = onScanHosts,
                            onUpdateManualHost = onUpdateManualHost,
                            onUpdateManualPort = onUpdateManualPort,
                            onConnectHost = onConnectHost,
                            onConnectManual = onConnectManual,
                            onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                            onRequestDiscoverable = onRequestDiscoverable,
                            onRepairBluetooth = onRepairBluetooth
                        )
                        QuickMultiplayerAndSplitPane(
                            state = state,
                            qrBitmap = qrBitmap,
                            onRegeneratePin = onRegeneratePin,
                            onOpenJoinDialog = { showJoinPinDialog = true },
                            onOpenQrScanner = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) showQrScannerDialog = true
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onToggleSplit1v1 = onToggleSplit1v1,
                            onCopyPin = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Room PIN", state.roomPin))
                                onShowMessage("Copied Room PIN: ${state.roomPin}")
                            }
                        )
                    }
                }

                // Bottom Done CTA
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GameCtrlPalette.AccentHorizontalBrush)
                        .clickable(onClick = onDismiss)
                        .testTag("quick_pairing_done_btn")
                ) {
                    Text(
                        text = if (state.isConnected) "Done • Resume with ${state.connectedHostName}" else "Done • Play Solo / 1v1",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    if (showJoinPinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinPinDialog = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            textContentColor = GameCtrlPalette.TextSecondary,
            title = { Text("Join P2 Room / Connect Host") },
            text = {
                OutlinedTextField(
                    value = joinInputText,
                    onValueChange = { joinInputText = it },
                    placeholder = { Text("4-digit PIN (e.g. 4829)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo,
                        unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onJoinRoomInput(joinInputText)
                        showJoinPinDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
                ) {
                    Text("Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinPinDialog = false }) {
                    Text("Cancel", color = GameCtrlPalette.TextSecondary)
                }
            }
        )
    }

    if (showQrScannerDialog) {
        InAppQrScannerDialog(
            onCodeDetected = { raw ->
                showQrScannerDialog = false
                onJoinRoomInput(raw)
            },
            onDismiss = { showQrScannerDialog = false }
        )
    }
}

@Composable
private fun QuickHostsPane(
    state: GameControllerUiState,
    onScanHosts: () -> Unit,
    onUpdateManualHost: (String) -> Unit,
    onUpdateManualPort: (String) -> Unit,
    onConnectHost: (DiscoveredHost) -> Unit,
    onConnectManual: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onRepairBluetooth: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .gameGlassCard(cornerRadius = 14.dp, backgroundColor = GameCtrlPalette.ControlRecessed.copy(alpha = 0.72f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = when (state.protocol) {
                    ConnectionProtocol.WIFI_UDP -> Icons.Rounded.Wifi
                    ConnectionProtocol.BLUETOOTH -> Icons.Rounded.Bluetooth
                    ConnectionProtocol.WIRELESS_ADB -> Icons.Rounded.Tv
                },
                contentDescription = null,
                tint = GameCtrlPalette.AccentGlow,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = when (state.protocol) {
                    ConnectionProtocol.WIFI_UDP -> "Auto-Discovered PCs & TVs"
                    ConnectionProtocol.BLUETOOTH -> "Bluetooth HID Gamepad"
                    ConnectionProtocol.WIRELESS_ADB -> "Wireless ADB (Android TV)"
                },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (state.isScanning || state.isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = GameCtrlPalette.AccentGlow
                )
            }
            Surface(
                onClick = onScanHosts,
                shape = RoundedCornerShape(8.dp),
                color = GameCtrlPalette.ControlSurface,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text(
                    text = "Scan",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = GameCtrlPalette.AccentGlow,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (state.protocol == ConnectionProtocol.BLUETOOTH) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = onRequestBluetoothPermissions,
                    shape = RoundedCornerShape(9.dp),
                    color = GameCtrlPalette.ControlSurface,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = if (state.bluetoothRegistered) "HID Ready" else "Enable BT HID",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.bluetoothRegistered) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    onClick = onRequestDiscoverable,
                    shape = RoundedCornerShape(9.dp),
                    color = GameCtrlPalette.ControlSurface,
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = if (state.bluetoothDiscoverable) "Visible" else "Discoverable",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = GameCtrlPalette.AccentGlow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            if (state.bluetoothNeedsRepairPrompt) {
                Surface(
                    onClick = {
                        onRepairBluetooth(
                            state.lastPairedHost?.takeIf { it.protocol == ConnectionProtocol.BLUETOOTH }?.address
                        )
                    },
                    shape = RoundedCornerShape(9.dp),
                    color = GameCtrlPalette.AccentIndigo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Fix & Re-pair (Clear stale PC Bluetooth cache)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.manualHostInput,
                    onValueChange = onUpdateManualHost,
                    placeholder = { Text("IP (192.168.1.40)", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo,
                        unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                    ),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = state.manualPortInput,
                    onValueChange = onUpdateManualPort,
                    placeholder = { Text("Port", fontSize = 11.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo,
                        unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                    ),
                    modifier = Modifier.width(74.dp)
                )
                Button(
                    onClick = onConnectManual,
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo),
                    shape = RoundedCornerShape(9.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Connect", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        val visibleHosts = if (state.protocol == ConnectionProtocol.BLUETOOTH) {
            state.discoveredHosts.filter { !it.isAccessory }
        } else {
            state.discoveredHosts
        }
        if (visibleHosts.isEmpty()) {
            Text(
                text = if (state.protocol == ConnectionProtocol.BLUETOOTH) {
                    "No paired PCs/TVs found. Tap Discoverable & add from PC Bluetooth settings."
                } else {
                    "Tap Scan to discover nearby PCs & TVs, or enter host IP above."
                },
                style = MaterialTheme.typography.labelSmall,
                color = GameCtrlPalette.TextSecondary
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                visibleHosts.take(5).forEach { host ->
                    val isCurrent = state.isConnected && state.connectedHostAddress == host.address
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GameCtrlPalette.CardSlateGlass)
                            .border(
                                1.dp,
                                if (isCurrent) GameCtrlPalette.ConnectedGreen.copy(alpha = 0.65f)
                                else GameCtrlPalette.CardHairlineBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .minimumInteractiveComponentSize()
                            .clickable { onConnectHost(host) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = host.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = GameCtrlPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${host.address}${if (host.port > 0) ":${host.port}" else ""} • ${host.platform.label}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = GameCtrlPalette.TextSecondary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isCurrent) GameCtrlPalette.ConnectedBannerBg else GameCtrlPalette.AccentIndigo.copy(alpha = 0.22f),
                            border = BorderStroke(
                                1.dp,
                                if (isCurrent) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.AccentIndigo
                            )
                        ) {
                            Text(
                                text = if (isCurrent) "Connected" else "Connect",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isCurrent) GameCtrlPalette.ConnectedGreen else Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickMultiplayerAndSplitPane(
    state: GameControllerUiState,
    qrBitmap: android.graphics.Bitmap?,
    onRegeneratePin: () -> Unit,
    onOpenJoinDialog: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onToggleSplit1v1: (Boolean) -> Unit,
    onCopyPin: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // P2 Multiplayer QR + 4-digit PIN Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gameGlassCard(cornerRadius = 14.dp, backgroundColor = GameCtrlPalette.ControlRecessed.copy(alpha = 0.72f))
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "P2 Multiplayer Join",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = GameCtrlPalette.TextPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = onCopyPin,
                        shape = RoundedCornerShape(8.dp),
                        color = GameCtrlPalette.ControlSurface,
                        border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "PIN: ${state.roomPin}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = GameCtrlPalette.TextPrimary
                            )
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy PIN",
                                tint = GameCtrlPalette.TextSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    IconButton(onClick = onRegeneratePin) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "New Room PIN",
                            tint = GameCtrlPalette.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        onClick = onOpenJoinDialog,
                        shape = RoundedCornerShape(8.dp),
                        color = GameCtrlPalette.ControlSurface,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = "Join PIN",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = GameCtrlPalette.TextPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        onClick = onOpenQrScanner,
                        shape = RoundedCornerShape(8.dp),
                        color = GameCtrlPalette.AccentIndigo.copy(alpha = 0.24f),
                        border = BorderStroke(1.dp, GameCtrlPalette.AccentGlow.copy(alpha = 0.55f)),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = "Scan QR",
                                tint = GameCtrlPalette.AccentGlow,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Scan QR",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = GameCtrlPalette.TextPrimary
                            )
                        }
                    }
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF3F6FC))
                    .padding(4.dp)
            ) {
                if (qrBitmap != null) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "P2 Invite QR Code",
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Local 1v1 Input Split Toggle Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gameGlassCard(cornerRadius = 14.dp, backgroundColor = GameCtrlPalette.ControlRecessed.copy(alpha = 0.72f))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Local 1v1 Input Split",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = GameCtrlPalette.TextPrimary
                )
                Text(
                    text = if (state.settings.local1v1InputSplit) "P1 WASD + P2 Arrows active" else "Dual virtual gamepads (P1 + P2)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = GameCtrlPalette.TextSecondary
                )
            }
            Switch(
                checked = state.settings.local1v1InputSplit,
                onCheckedChange = onToggleSplit1v1,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = GameCtrlPalette.AccentIndigo,
                    uncheckedThumbColor = GameCtrlPalette.TextSecondary,
                    uncheckedTrackColor = GameCtrlPalette.ControlSurface
                ),
                modifier = Modifier.testTag("quick_pairing_split_switch")
            )
        }
    }
}
