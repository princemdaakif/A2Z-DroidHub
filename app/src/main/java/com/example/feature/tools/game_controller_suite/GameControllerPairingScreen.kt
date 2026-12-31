package com.example.feature.tools.game_controller_suite

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * Screen 2 — Connect & 1v1 Pairing (`MULTIPLAYER PAIRING`)
 */
@Composable
fun GameControllerPairingScreen(
    state: GameControllerUiState,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectProtocol: (ConnectionProtocol) -> Unit,
    onScanHosts: () -> Unit,
    onUpdateManualHost: (String) -> Unit,
    onUpdateManualPort: (String) -> Unit,
    onUpdateAdbPairingCode: (String) -> Unit,
    onUpdateAdbPairingPort: (String) -> Unit,
    onToggleAdbPairingFields: () -> Unit,
    onConnectHost: (DiscoveredHost) -> Unit,
    onConnectManual: () -> Unit,
    onDisconnect: () -> Unit,
    onRegeneratePin: () -> Unit,
    onJoinRoomInput: (String) -> Unit,
    onToggleSplit1v1: (Boolean) -> Unit,
    onSaveSplitBindings: (Split1v1BindingsConfig) -> Unit,
    onStartPlaying: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onRepairBluetooth: (String?) -> Unit = {},
    onSwitchToWifi: () -> Unit = {},
    onConnectOnlineRelay: (String) -> Unit,
    onDisconnectOnlineRelay: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    var showJoinDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var showSplitEditorDialog by remember { mutableStateOf(false) }
    var showPcScriptDialog by remember { mutableStateOf(false) }
    var showOnlineRelayExpanded by remember { mutableStateOf(state.settings.onlineRelayUrl.isNotBlank() || state.isOnlineRelayConnected) }
    var relayUrlInput by remember(state.settings.onlineRelayUrl) { mutableStateOf(state.settings.onlineRelayUrl) }
    var joinInputText by remember { mutableStateOf("") }

    val qrBitmap = remember(state.roomInvitePayload) {
        GameQrCodec.generateQrBitmap(state.roomInvitePayload, 260)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScannerDialog = true
        } else {
            onShowMessage("Camera permission denied — enter 4-digit Room PIN manually.")
            showJoinDialog = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GameCtrlPalette.BgDeepNavy)
            .background(GameCtrlPalette.BackgroundMeshBrush)
            .testTag("game_ctrl_pairing_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("pairing_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to controller",
                    tint = GameCtrlPalette.TextPrimary
                )
            }
            Text(
                text = "MULTIPLAYER PAIRING",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    fontSize = 15.5.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("pairing_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Controller Settings",
                    tint = GameCtrlPalette.TextPrimary
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Protocol Selector Tabs: Bluetooth | Wi-Fi UDP | Wireless ADB
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(GameCtrlPalette.CardSlateGlass)
                    .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ConnectionProtocol.entries.forEach { proto ->
                    val selected = state.protocol == proto
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) GameCtrlPalette.AccentIndigo else Color.Transparent
                            )
                            .clickable { onSelectProtocol(proto) }
                            .padding(vertical = 10.dp)
                            .testTag("protocol_tab_${proto.name}")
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

            // Host Room / Connection Status Banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (state.isConnected) GameCtrlPalette.ConnectedBannerBg
                        else GameCtrlPalette.CardSlateGlass
                    )
                    .border(
                        1.dp,
                        if (state.isConnected) GameCtrlPalette.ConnectedBannerBorder
                        else GameCtrlPalette.BtnYAmber.copy(alpha = 0.45f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isConnected) GameCtrlPalette.ConnectedGreen
                            else GameCtrlPalette.BtnYAmber
                        )
                )
                Text(
                    text = if (state.isConnected) {
                        "CONNECTED: ${state.connectedHostName.uppercase()} • LIVE INPUT"
                    } else {
                        "NOT CONNECTED • SELECT PC / TV BELOW TO PAIR"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        fontSize = 11.5.sp
                    ),
                    color = if (state.isConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.BtnYAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.isConnected) {
                    Text(
                        text = "Disconnect",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GameCtrlPalette.DangerRed,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onDisconnect)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Dynamic Protocol Connection Card (Wi-Fi UDP / Bluetooth / Wireless ADB)
            ProtocolConnectionCard(
                state = state,
                onScanHosts = onScanHosts,
                onUpdateManualHost = onUpdateManualHost,
                onUpdateManualPort = onUpdateManualPort,
                onUpdateAdbPairingCode = onUpdateAdbPairingCode,
                onUpdateAdbPairingPort = onUpdateAdbPairingPort,
                onToggleAdbPairingFields = onToggleAdbPairingFields,
                onConnectHost = onConnectHost,
                onConnectManual = onConnectManual,
                onRequestBluetoothPermissions = onRequestBluetoothPermissions,
                onRequestDiscoverable = onRequestDiscoverable,
                onRepairBluetooth = onRepairBluetooth,
                onSwitchToWifi = onSwitchToWifi,
                onOpenPcScriptDialog = { showPcScriptDialog = true }
            )

            // Connected Players Section (Supports P1-P4)
            Text(
                text = "CONNECTED PLAYERS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    fontSize = 11.sp
                ),
                color = GameCtrlPalette.TextSecondary
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.connectedPlayers.forEach { player ->
                    ConnectedPlayerCard(player = player)
                }
                if (state.connectedPlayers.size < 2) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .gameGlassCard(
                                cornerRadius = 14.dp,
                                borderColor = GameCtrlPalette.Player2Emerald.copy(alpha = 0.35f),
                                backgroundColor = GameCtrlPalette.CardSlateGlass.copy(alpha = 0.72f)
                            )
                            .clickable { showJoinDialog = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(GameCtrlPalette.Player2Bg)
                                .border(1.dp, GameCtrlPalette.Player2Emerald.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                        ) {
                            Text(
                                text = "P2",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                                color = GameCtrlPalette.Player2Emerald
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Waiting for Friend Phone (P2–P4 optional)",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                ),
                                color = GameCtrlPalette.TextPrimary
                            )
                            Text(
                                text = "Play solo right now or have a friend scan QR / enter PIN",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = GameCtrlPalette.TextSecondary
                            )
                        }
                    }
                }
            }

            // Invite Friend Card (QR Code + Copyable PIN + Join Room)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .gameGlassCard(cornerRadius = 16.dp)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Invite Friend: Scan QR or PIN ${state.roomPin}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        ),
                        color = GameCtrlPalette.TextPrimary
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Room PIN", state.roomPin))
                                onShowMessage("Copied Room PIN: ${state.roomPin}")
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = GameCtrlPalette.ControlRecessed,
                            border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "PIN: ${state.roomPin}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = GameCtrlPalette.TextPrimary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy Room PIN",
                                    tint = GameCtrlPalette.TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        IconButton(onClick = onRegeneratePin) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Regenerate PIN",
                                tint = GameCtrlPalette.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = { showJoinDialog = true },
                            shape = RoundedCornerShape(9.dp),
                            color = GameCtrlPalette.ControlSurface,
                            border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder)
                        ) {
                            Text(
                                text = "Join by PIN",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = GameCtrlPalette.TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                        Surface(
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) showQrScannerDialog = true
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            shape = RoundedCornerShape(9.dp),
                            color = GameCtrlPalette.AccentIndigo.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, GameCtrlPalette.AccentGlow.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCodeScanner,
                                    contentDescription = "Scan Friend QR",
                                    tint = GameCtrlPalette.AccentGlow,
                                    modifier = Modifier.size(14.dp)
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

                // Scannable QR Bitmap
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF3F6FC))
                        .padding(5.dp)
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "1v1 Room Invite QR Code",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Online Multiplayer Relay (Any Network / 5G Remote Friends)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .gameGlassCard(cornerRadius = 16.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clickable { showOnlineRelayExpanded = !showOnlineRelayExpanded }
                        .testTag("pairing_online_relay_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = if (state.isOnlineRelayConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.AccentGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Online Multiplayer Relay (5G / Remote)",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = GameCtrlPalette.TextPrimary
                        )
                        Text(
                            text = if (state.isOnlineRelayConnected) {
                                "Online • Room ${state.roomPin} active for remote friends"
                            } else {
                                "Optional WebSocket room relay for friends outside your Wi-Fi"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (state.isOnlineRelayConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.isOnlineRelayConnected) GameCtrlPalette.ConnectedGreen
                                else GameCtrlPalette.TextMuted
                            )
                    )
                }

                AnimatedVisibility(visible = showOnlineRelayExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = relayUrlInput,
                                onValueChange = { relayUrlInput = it },
                                placeholder = { Text("wss://your-relay.example/ws", fontSize = 12.sp) },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = GameCtrlPalette.TextPrimary,
                                    unfocusedTextColor = GameCtrlPalette.TextPrimary,
                                    focusedBorderColor = GameCtrlPalette.AccentIndigo,
                                    unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pairing_online_relay_input")
                            )
                            Button(
                                onClick = {
                                    if (state.isOnlineRelayConnected) {
                                        onDisconnectOnlineRelay()
                                    } else {
                                        onConnectOnlineRelay(relayUrlInput)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (state.isOnlineRelayConnected) {
                                        GameCtrlPalette.DangerRed
                                    } else {
                                        GameCtrlPalette.AccentIndigo
                                    }
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("pairing_online_relay_btn")
                            ) {
                                Text(
                                    text = if (state.isOnlineRelayConnected) "Stop" else "Link",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // Dual 1v1 Input Routing (Local 1v1 Input Split (P1+P2))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .gameGlassCard(cornerRadius = 16.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local 1v1 Input Split (P1+P2)",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.5.sp
                            ),
                            color = GameCtrlPalette.TextPrimary
                        )
                        Text(
                            text = if (state.settings.local1v1InputSplit) {
                                "ON • 1v1 Split Keyboard for Browser / CrazyGames"
                            } else {
                                "OFF • Native Dual Virtual Gamepads (Slot 1 & Slot 2)"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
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
                            uncheckedTrackColor = GameCtrlPalette.ControlRecessed
                        ),
                        modifier = Modifier.testTag("pairing_split_1v1_switch")
                    )
                }

                AnimatedVisibility(visible = state.settings.local1v1InputSplit) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(GameCtrlPalette.ControlRecessed)
                            .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val p1 = state.splitBindings.p1
                        val p2 = state.splitBindings.p2
                        Text(
                            text = "P1: ${p1.up}${p1.left}${p1.down}${p1.right} • A=${p1.aKey} B=${p1.bKey} X=${p1.xKey} Y=${p1.yKey} RT=${p1.rtKey}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = GameCtrlPalette.Player1Blue
                        )
                        Text(
                            text = "P2: Arrows • A=${p2.aKey} B=${p2.bKey} X=${p2.xKey} Y=${p2.yKey} RT=${p2.rtKey}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = GameCtrlPalette.Player2Emerald
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Surface(
                                onClick = { showSplitEditorDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                color = GameCtrlPalette.ControlSurface
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit Split Bindings",
                                        tint = GameCtrlPalette.AccentGlow,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Edit P1/P2 Keys",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = GameCtrlPalette.TextPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom CTA Button: Ready to Play • Start 1v1
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(GameCtrlPalette.AccentHorizontalBrush)
                    .clickable(onClick = onStartPlaying)
                    .testTag("pairing_ready_cta_btn")
            ) {
                Text(
                    text = "Ready to Play • Start 1v1 (P${state.activePlayerSlot})",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    ),
                    color = Color.White
                )
            }
        }
    }

    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { showJoinDialog = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            textContentColor = GameCtrlPalette.TextSecondary,
            title = { Text("Join 1v1 Room / Connect Host") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the 4-digit Room PIN shown on Player 1's phone or a host IP:Port.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = joinInputText,
                        onValueChange = { joinInputText = it },
                        placeholder = { Text("e.g. 4829 or 192.168.1.45:42100") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = GameCtrlPalette.TextPrimary,
                            unfocusedTextColor = GameCtrlPalette.TextPrimary,
                            focusedBorderColor = GameCtrlPalette.AccentIndigo,
                            unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onJoinRoomInput(joinInputText)
                        showJoinDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
                ) {
                    Text("Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { showJoinDialog = false }) {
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

    if (showSplitEditorDialog) {
        SplitBindingsEditorDialog(
            initial = state.splitBindings,
            onSave = {
                onSaveSplitBindings(it)
                showSplitEditorDialog = false
            },
            onDismiss = { showSplitEditorDialog = false }
        )
    }

    if (showPcScriptDialog) {
        PcCompanionScriptDialog(
            onCopyScript = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(
                    ClipData.newPlainText("a2z_game_receiver.py", GamePcCompanionScript.buildPythonReceiverScript())
                )
                onShowMessage("Copied a2z_game_receiver.py to clipboard!")
                showPcScriptDialog = false
            },
            onDismiss = { showPcScriptDialog = false }
        )
    }
}

@Composable
private fun ProtocolConnectionCard(
    state: GameControllerUiState,
    onScanHosts: () -> Unit,
    onUpdateManualHost: (String) -> Unit,
    onUpdateManualPort: (String) -> Unit,
    onUpdateAdbPairingCode: (String) -> Unit,
    onUpdateAdbPairingPort: (String) -> Unit,
    onToggleAdbPairingFields: () -> Unit,
    onConnectHost: (DiscoveredHost) -> Unit,
    onConnectManual: () -> Unit,
    onRequestBluetoothPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onRepairBluetooth: (String?) -> Unit,
    onSwitchToWifi: () -> Unit,
    onOpenPcScriptDialog: () -> Unit
) {
    var showOtherBtDevices by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gameGlassCard(cornerRadius = 16.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = when (state.protocol) {
                    ConnectionProtocol.WIFI_UDP -> Icons.Rounded.Wifi
                    ConnectionProtocol.BLUETOOTH -> Icons.Rounded.Bluetooth
                    ConnectionProtocol.WIRELESS_ADB -> Icons.Rounded.Tv
                },
                contentDescription = null,
                tint = GameCtrlPalette.AccentGlow,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = when (state.protocol) {
                    ConnectionProtocol.WIFI_UDP -> "Wi-Fi UDP + WebSocket Auto-Discovery"
                    ConnectionProtocol.BLUETOOTH -> "Native Bluetooth HID Gamepad"
                    ConnectionProtocol.WIRELESS_ADB -> "Wireless ADB (Android TV / Fire TV)"
                },
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (state.isScanning || state.isConnecting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = GameCtrlPalette.AccentGlow
                )
                Spacer(Modifier.width(6.dp))
            }
            Surface(
                onClick = onScanHosts,
                shape = RoundedCornerShape(8.dp),
                color = GameCtrlPalette.ControlSurface
            ) {
                Text(
                    text = "Scan",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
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
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (state.bluetoothRegistered) "HID Profile Ready" else "Enable BT HID",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (state.bluetoothRegistered) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    onClick = onRequestDiscoverable,
                    shape = RoundedCornerShape(9.dp),
                    color = GameCtrlPalette.ControlSurface,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (state.bluetoothDiscoverable) "Visible on BT" else "Make Discoverable",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = GameCtrlPalette.AccentGlow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            AnimatedVisibility(visible = state.bluetoothNeedsRepairPrompt || state.bluetoothCompatModeActive) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(GameCtrlPalette.ControlRecessed)
                        .border(
                            1.dp,
                            if (state.bluetoothNeedsRepairPrompt) GameCtrlPalette.BtnYAmber.copy(alpha = 0.55f)
                            else GameCtrlPalette.AccentGlow.copy(alpha = 0.4f),
                            RoundedCornerShape(12.dp)
                        )
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (state.bluetoothNeedsRepairPrompt) {
                            "Windows may have cached an old Bluetooth profile. Tap Fix & Re-pair, then add this phone from PC Bluetooth settings — or switch to Wi-Fi UDP."
                        } else {
                            "Windows-safe Keyboard + Mouse HID mode active for maximum compatibility."
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (state.bluetoothNeedsRepairPrompt) GameCtrlPalette.BtnYAmber else GameCtrlPalette.TextSecondary
                    )
                    if (state.bluetoothNeedsRepairPrompt) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                onClick = {
                                    onRepairBluetooth(
                                        state.lastPairedHost?.takeIf { it.protocol == ConnectionProtocol.BLUETOOTH }?.address
                                    )
                                },
                                shape = RoundedCornerShape(9.dp),
                                color = GameCtrlPalette.AccentIndigo,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("bt_fix_repair_btn")
                            ) {
                                Text(
                                    text = "Fix & Re-pair",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                )
                            }
                            Surface(
                                onClick = onSwitchToWifi,
                                shape = RoundedCornerShape(9.dp),
                                color = GameCtrlPalette.ControlSurface,
                                border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("bt_switch_wifi_btn")
                            ) {
                                Text(
                                    text = "Use Wi-Fi UDP",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = GameCtrlPalette.AccentGlow,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Manual IP : Port entry for Wi-Fi UDP & Wireless ADB
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = state.manualHostInput,
                    onValueChange = onUpdateManualHost,
                    placeholder = { Text("IP (e.g. 192.168.1.40)", fontSize = 12.sp) },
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
                    placeholder = { Text("Port", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo,
                        unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                    ),
                    modifier = Modifier.width(84.dp)
                )
                Button(
                    onClick = onConnectManual,
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(50.dp)
                ) {
                    Text("Link", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (state.protocol == ConnectionProtocol.WIFI_UDP) {
                Surface(
                    onClick = onOpenPcScriptDialog,
                    shape = RoundedCornerShape(10.dp),
                    color = GameCtrlPalette.ControlRecessed,
                    border = BorderStroke(1.dp, GameCtrlPalette.AccentGlow.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("pairing_pc_receiver_script_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            tint = GameCtrlPalette.AccentGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "PC & Browser Receiver Script (Steam / CrazyGames / 1v1)",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = GameCtrlPalette.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Get",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = GameCtrlPalette.AccentGlow
                        )
                    }
                }
            }

            if (state.protocol == ConnectionProtocol.WIRELESS_ADB) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Android 11+ Wireless Debugging Pairing?",
                        style = MaterialTheme.typography.labelSmall,
                        color = GameCtrlPalette.TextSecondary
                    )
                    Text(
                        text = if (state.showAdbPairingFields) "Hide" else "Add Code",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = GameCtrlPalette.AccentGlow,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onToggleAdbPairingFields)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                AnimatedVisibility(visible = state.showAdbPairingFields) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.adbPairingPortInput,
                            onValueChange = onUpdateAdbPairingPort,
                            placeholder = { Text("Pair Port", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = GameCtrlPalette.TextPrimary,
                                unfocusedTextColor = GameCtrlPalette.TextPrimary,
                                focusedBorderColor = GameCtrlPalette.AccentIndigo,
                                unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = state.adbPairingCodeInput,
                            onValueChange = onUpdateAdbPairingCode,
                            placeholder = { Text("6-Digit Code", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = GameCtrlPalette.TextPrimary,
                                unfocusedTextColor = GameCtrlPalette.TextPrimary,
                                focusedBorderColor = GameCtrlPalette.AccentIndigo,
                                unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (state.discoveredHosts.isNotEmpty()) {
            val primaryHosts = if (state.protocol == ConnectionProtocol.BLUETOOTH) {
                state.discoveredHosts.filter { !it.isAccessory }
            } else {
                state.discoveredHosts
            }
            val otherBtDevices = if (state.protocol == ConnectionProtocol.BLUETOOTH) {
                state.discoveredHosts.filter { it.isAccessory }
            } else {
                emptyList()
            }

            if (primaryHosts.isEmpty() && state.protocol == ConnectionProtocol.BLUETOOTH) {
                Text(
                    text = "No paired PCs or Smart TVs found. Tap 'Make Discoverable' and add this phone from your PC/TV Bluetooth settings.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = GameCtrlPalette.TextSecondary
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    primaryHosts.take(8).forEach { host ->
                        val isCurrent = state.isConnected && state.connectedHostAddress == host.address
                        val isLinking = state.isConnecting && state.lastPairedHost?.address == host.address
                        DiscoveredHostRow(
                            host = host,
                            isCurrent = isCurrent,
                            isLinking = isLinking,
                            onClick = { onConnectHost(host) }
                        )
                    }
                }
            }

            if (otherBtDevices.isNotEmpty()) {
                Text(
                    text = if (showOtherBtDevices) {
                        "Hide audio / watch / other (${otherBtDevices.size})"
                    } else {
                        "Show other Bluetooth devices (${otherBtDevices.size})"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                    color = GameCtrlPalette.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .minimumInteractiveComponentSize()
                        .clickable { showOtherBtDevices = !showOtherBtDevices }
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                )
                AnimatedVisibility(visible = showOtherBtDevices) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        otherBtDevices.take(8).forEach { host ->
                            val isCurrent = state.isConnected && state.connectedHostAddress == host.address
                            val isLinking = state.isConnecting && state.lastPairedHost?.address == host.address
                            DiscoveredHostRow(
                                host = host,
                                isCurrent = isCurrent,
                                isLinking = isLinking,
                                onClick = { onConnectHost(host) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredHostRow(
    host: DiscoveredHost,
    isCurrent: Boolean,
    isLinking: Boolean,
    onClick: () -> Unit
) {
    val typeLabel = when {
        host.isAccessory -> "Other"
        else -> host.platform.label
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(GameCtrlPalette.ControlRecessed)
            .border(
                1.dp,
                when {
                    isCurrent -> GameCtrlPalette.ConnectedGreen.copy(alpha = 0.6f)
                    isLinking -> GameCtrlPalette.AccentGlow.copy(alpha = 0.65f)
                    else -> GameCtrlPalette.CardHairlineBorder
                },
                RoundedCornerShape(10.dp)
            )
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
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
                text = "${host.address}${if (host.port > 0) ":${host.port}" else ""} • $typeLabel",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = GameCtrlPalette.TextSecondary
            )
        }
        Text(
            text = when {
                isCurrent -> "Connected"
                isLinking -> "Connecting..."
                else -> "Connect"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = when {
                isCurrent -> GameCtrlPalette.ConnectedGreen
                isLinking -> GameCtrlPalette.BtnYAmber
                else -> GameCtrlPalette.AccentGlow
            }
        )
    }
}

@Composable
private fun ConnectedPlayerCard(player: ConnectedPlayerInfo) {
    val slotColor = when (player.slot) {
        2 -> GameCtrlPalette.Player2Emerald
        3 -> GameCtrlPalette.Player3Amber
        4 -> GameCtrlPalette.Player4Purple
        else -> GameCtrlPalette.Player1Blue
    }
    val slotBg = when (player.slot) {
        2 -> GameCtrlPalette.Player2Bg
        3 -> Color(0xFF2C220D)
        4 -> Color(0xFF25163B)
        else -> GameCtrlPalette.Player1Bg
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(slotBg.copy(alpha = 0.72f))
            .border(1.dp, slotColor.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(slotColor.copy(alpha = 0.25f))
                .border(1.dp, slotColor, RoundedCornerShape(10.dp))
        ) {
            Text(
                text = "P${player.slot}",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                ),
                color = GameCtrlPalette.TextPrimary
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "P${player.slot} • ${player.displayName}",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${player.pingMs}ms • ${if (player.isHost) "Host" else "Connected"}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = GameCtrlPalette.TextSecondary
            )
        }

        SignalStrengthBars(bars = player.signalBars, activeColor = GameCtrlPalette.ConnectedGreen)
    }
}

@Composable
private fun SignalStrengthBars(bars: Int, activeColor: Color) {
    Canvas(modifier = Modifier.size(width = 22.dp, height = 18.dp)) {
        val barWidth = size.width / 6f
        val gap = barWidth * 0.55f
        for (i in 0 until 4) {
            val h = size.height * (0.35f + i * 0.21f)
            val x = i * (barWidth + gap)
            val y = size.height - h
            drawRoundRect(
                color = if (i < bars) activeColor else Color.White.copy(alpha = 0.18f),
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
    }
}

@Composable
internal fun InAppQrScannerDialog(
    onCodeDetected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var handled by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { scanner.close() }
            executor.shutdownNow()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GameCtrlPalette.CardSlateGlass,
        titleContentColor = GameCtrlPalette.TextPrimary,
        title = { Text("Scan Friend Room QR Code") },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
            ) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener({
                            val provider = future.get()
                            val preview = Preview.Builder().build().apply {
                                surfaceProvider = previewView.surfaceProvider
                            }
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                                .apply {
                                    setAnalyzer(executor) { imageProxy ->
                                        val mediaImage = imageProxy.image
                                        if (mediaImage != null && !handled) {
                                            val inputImage = InputImage.fromMediaImage(
                                                mediaImage,
                                                imageProxy.imageInfo.rotationDegrees
                                            )
                                            scanner.process(inputImage)
                                                .addOnSuccessListener { barcodes ->
                                                    val value = barcodes.firstOrNull()?.rawValue
                                                    if (!value.isNullOrBlank() && !handled) {
                                                        handled = true
                                                        onCodeDetected(value)
                                                    }
                                                }
                                                .addOnCompleteListener { imageProxy.close() }
                                        } else {
                                            imageProxy.close()
                                        }
                                    }
                                }
                            runCatching {
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis
                                )
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = GameCtrlPalette.TextSecondary)
            }
        }
    )
}

@Composable
private fun SplitBindingsEditorDialog(
    initial: Split1v1BindingsConfig,
    onSave: (Split1v1BindingsConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var p1A by remember { mutableStateOf(initial.p1.aKey) }
    var p1B by remember { mutableStateOf(initial.p1.bKey) }
    var p1X by remember { mutableStateOf(initial.p1.xKey) }
    var p1Y by remember { mutableStateOf(initial.p1.yKey) }
    var p1Rt by remember { mutableStateOf(initial.p1.rtKey) }

    var p2A by remember { mutableStateOf(initial.p2.aKey) }
    var p2B by remember { mutableStateOf(initial.p2.bKey) }
    var p2X by remember { mutableStateOf(initial.p2.xKey) }
    var p2Y by remember { mutableStateOf(initial.p2.yKey) }
    var p2Rt by remember { mutableStateOf(initial.p2.rtKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GameCtrlPalette.CardSlateGlass,
        titleContentColor = GameCtrlPalette.TextPrimary,
        textContentColor = GameCtrlPalette.TextSecondary,
        title = { Text("Edit 1v1 Split Key Bindings") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Player 1 (WASD Movement)", color = GameCtrlPalette.Player1Blue, fontWeight = FontWeight.Bold)
                BindingEditRow("P1 A", p1A) { p1A = it }
                BindingEditRow("P1 B", p1B) { p1B = it }
                BindingEditRow("P1 X", p1X) { p1X = it }
                BindingEditRow("P1 Y", p1Y) { p1Y = it }
                BindingEditRow("P1 RT", p1Rt) { p1Rt = it }

                Spacer(Modifier.height(6.dp))
                Text("Player 2 (Arrow Keys Movement)", color = GameCtrlPalette.Player2Emerald, fontWeight = FontWeight.Bold)
                BindingEditRow("P2 A", p2A) { p2A = it }
                BindingEditRow("P2 B", p2B) { p2B = it }
                BindingEditRow("P2 X", p2X) { p2X = it }
                BindingEditRow("P2 Y", p2Y) { p2Y = it }
                BindingEditRow("P2 RT", p2Rt) { p2Rt = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        Split1v1BindingsConfig(
                            p1 = initial.p1.copy(aKey = p1A, bKey = p1B, xKey = p1X, yKey = p1Y, rtKey = p1Rt),
                            p2 = initial.p2.copy(aKey = p2A, bKey = p2B, xKey = p2X, yKey = p2Y, rtKey = p2Rt)
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = GameCtrlPalette.TextSecondary)
            }
        }
    )
}

@Composable
private fun BindingEditRow(label: String, value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = GameCtrlPalette.TextPrimary,
            modifier = Modifier.width(54.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = GameCtrlPalette.TextPrimary,
                unfocusedTextColor = GameCtrlPalette.TextPrimary,
                focusedBorderColor = GameCtrlPalette.AccentIndigo,
                unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
            ),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun PcCompanionScriptDialog(
    onCopyScript: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GameCtrlPalette.CardSlateGlass,
        titleContentColor = GameCtrlPalette.TextPrimary,
        textContentColor = GameCtrlPalette.TextSecondary,
        title = { Text("PC & Browser Universal Receiver") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Works with ALL games over Wi-Fi UDP (Auto-Discovery on port 42110, 16-byte stream on 42100):",
                    style = MaterialTheme.typography.bodySmall,
                    color = GameCtrlPalette.TextPrimary
                )
                Text(
                    text = "• Browser / CrazyGames / Poki / 1v1 Split / Air-Mouse: Zero extra install on Windows (built-in SendInput) or 'pip install pynput' on Mac/Linux.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "• Installed PC / Steam Games (P1-P4 Xbox 360): Run 'pip install vgamepad' once for full XInput.",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "1. Copy script & save as a2z_game_receiver.py\n2. Run: python a2z_game_receiver.py\n3. Tap Scan in Wi-Fi UDP tab above.",
                    style = MaterialTheme.typography.labelSmall,
                    color = GameCtrlPalette.AccentGlow
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onCopyScript,
                colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Copy Python Script")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = GameCtrlPalette.TextSecondary)
            }
        }
    )
}

