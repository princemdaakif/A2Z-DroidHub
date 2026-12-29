package com.example.feature.tvremote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tvremote.ir.IrCodeFinderWizardCard
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun ScanAndAddTab(
    state: TvRemoteUiState,
    onScan: () -> Unit,
    onRequestBtPermission: () -> Unit,
    onSelectCandidate: (TvDeviceCandidate) -> Unit,
    onManualIpChange: (String) -> Unit,
    onSonyPskChange: (String) -> Unit,
    onProbeManualIp: () -> Unit,
    onSelectIrBrand: (TvBrand) -> Unit,
    onTestIrBrand: (TvBrand, Int) -> Unit,
    onIrCycleBrandFilterChange: (TvBrand?) -> Unit,
    onIrCycleCommandChange: (TvCommand) -> Unit,
    onIrCyclePaceChange: (IrCyclePace) -> Unit,
    onStartIrAutoCycle: () -> Unit,
    onToggleIrPause: () -> Unit,
    onStepIrPrev: () -> Unit,
    onStepIrNext: () -> Unit,
    onResendIr: () -> Unit,
    onStopIrAutoCycle: () -> Unit,
    onConfirmIrMatch: () -> Unit,
    onVerifyIrCommand: (TvCommand) -> Unit,
    onIrCustomNameChange: (String) -> Unit,
    onSaveIrMatch: () -> Unit,
    onResumeIrNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hardware Priority Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HardwarePill(
                label = when {
                    state.irHardware.hasBuiltInIr -> "IR Blaster Ready"
                    state.irHardware.externalUsbIrDevices.isNotEmpty() -> "USB-C IR Detected"
                    else -> "No Built-in IR"
                },
                active = state.irHardware.hasBuiltInIr,
                icon = Icons.Rounded.SettingsRemote
            )
            HardwarePill(
                label = if (state.isWifiConnected) "Wi-Fi Connected" else "Wi-Fi Off",
                active = state.isWifiConnected,
                icon = Icons.Rounded.Wifi
            )
            HardwarePill(
                label = when {
                    state.isBluetoothPermissionMissing -> "Grant BT Perm"
                    state.isBluetoothAvailable -> "Bluetooth Ready"
                    else -> "Bluetooth Off"
                },
                active = state.isBluetoothAvailable && !state.isBluetoothPermissionMissing,
                icon = Icons.Rounded.Bluetooth,
                onClick = if (state.isBluetoothPermissionMissing) onRequestBtPermission else null
            )
        }

        // Primary Scan Button
        Button(
            onClick = onScan,
            enabled = !state.isScanning,
            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("tv_scan_button")
        ) {
            if (state.isScanning) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text("Scanning TVs...", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            } else {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Scan IR, Wi-Fi & Bluetooth TVs", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
        }

        Text(
            text = state.statusMessage,
            color = TvPalette.TextSecondary,
            fontFamily = PoppinsFontFamily,
            fontSize = 12.sp
        )

        // Discovered Devices List
        if (state.discoveredDevices.isNotEmpty()) {
            Text(
                text = "Found TVs (${state.discoveredDevices.size})",
                color = TvPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            state.discoveredDevices.forEach { dev ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TvPalette.Surface,
                    border = BorderStroke(
                        1.dp,
                        if (dev.isVerifiedInteractive) TvPalette.Border else TvPalette.Warning.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_candidate_${dev.id}")
                        .clickable { onSelectCandidate(dev) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(TvPalette.SurfaceElevated),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Tv, contentDescription = null, tint = TvPalette.ElectricBlue)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = dev.name,
                                color = TvPalette.TextPrimary,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                TransportBadge(dev.transport)
                                Text(
                                    text = dev.hostIp.ifBlank { dev.protocol.displayName },
                                    color = TvPalette.TextMuted,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 11.sp
                                )
                            }
                            if (dev.note.isNotBlank()) {
                                Text(
                                    text = dev.note,
                                    color = TvPalette.TextSecondary,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                        Text(
                            text = if (dev.isVerifiedInteractive) "Select" else "Info",
                            color = TvPalette.ElectricBlue,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        // Manual IP Entry Card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Router, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(18.dp))
                    Text("Connect by TV IP Address", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                OutlinedTextField(
                    value = state.manualIpInput,
                    onValueChange = onManualIpChange,
                    placeholder = { Text("e.g. 192.168.1.45", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TvPalette.TextPrimary,
                        unfocusedTextColor = TvPalette.TextPrimary,
                        focusedBorderColor = TvPalette.ElectricBlue,
                        unfocusedBorderColor = TvPalette.Border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_manual_ip_input")
                )
                OutlinedTextField(
                    value = state.sonyPskInput,
                    onValueChange = onSonyPskChange,
                    placeholder = { Text("Optional Sony Bravia PSK key", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TvPalette.TextPrimary,
                        unfocusedTextColor = TvPalette.TextPrimary,
                        focusedBorderColor = TvPalette.VioletSoft,
                        unfocusedBorderColor = TvPalette.Border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_sony_psk_input")
                )
                OutlinedButton(
                    onClick = onProbeManualIp,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("tv_probe_ip_button")
                ) {
                    Text("Check TV IP", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Manual IR Brand Selection
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("IR Brand & Code Profile", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    text = if (state.irHardware.hasBuiltInIr) {
                        "Supports non-smart & smart TVs (${state.irHardware.carrierRangesLabel.ifBlank { "36-40 kHz" }})."
                    } else {
                        "Your phone has no built-in IR blaster. You can still preview codes or switch to Wi-Fi/Bluetooth."
                    },
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TvBrand.entries.forEach { brand ->
                        val selected = brand == state.selectedIrBrand
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.3f) else TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, if (selected) TvPalette.ElectricBlue else TvPalette.Border),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("tv_brand_${brand.name}")
                                .clickable { onSelectIrBrand(brand) }
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    text = brand.displayName,
                                    color = if (selected) TvPalette.ElectricBlue else TvPalette.TextPrimary,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                val codeSets = IrCodeLibrary.codeSetsFor(state.selectedIrBrand)
                codeSets.forEachIndexed { idx, set ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(TvPalette.SurfaceElevated)
                            .clickable { onTestIrBrand(state.selectedIrBrand, idx) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(set.name, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text("${set.frequencyHz / 1000} kHz • ${set.codes.size} verified keys", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                        }
                        Text("Test →", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Interactive 3-Step IR Auto-Cycle Code Finder Wizard
        IrCodeFinderWizardCard(
            state = state,
            onBrandFilterChange = onIrCycleBrandFilterChange,
            onCommandChange = onIrCycleCommandChange,
            onPaceChange = onIrCyclePaceChange,
            onStart = onStartIrAutoCycle,
            onTogglePause = onToggleIrPause,
            onStepPrev = onStepIrPrev,
            onStepNext = onStepIrNext,
            onResend = onResendIr,
            onStop = onStopIrAutoCycle,
            onConfirmMatch = onConfirmIrMatch,
            onVerifyCommand = onVerifyIrCommand,
            onCustomNameChange = onIrCustomNameChange,
            onSaveMatch = onSaveIrMatch,
            onKeepSearching = onResumeIrNext
        )

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
fun TestProfileTab(
    state: TvRemoteUiState,
    onRunTest: (TvCommand) -> Unit,
    onSaveAndStart: () -> Unit,
    onBackToScan: () -> Unit
) {
    val profile = state.activeProfile
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (profile == null) {
            Text("Pick a TV in Scan first to test it.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            Button(onClick = onBackToScan, colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue)) {
                Text("Go to Scan", fontFamily = PoppinsFontFamily)
            }
            return
        }

        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusDot(state.connectionState)
                    Text(profile.name, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TransportBadge(profile.transport)
                    Text(state.connectionState.label, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
                Text(state.statusMessage, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            }
        }

        Text("Tap to verify your TV responds:", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TactileRemoteKey(
                onClick = { onRunTest(TvCommand.POWER) },
                icon = Icons.Rounded.PowerSettingsNew,
                label = "Power",
                contentDesc = "Test Power button",
                testTag = "tv_test_power",
                containerColor = TvPalette.PowerRed.copy(alpha = 0.16f),
                contentColor = TvPalette.PowerRed,
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
            )
            TactileRemoteKey(
                onClick = { onRunTest(TvCommand.VOLUME_UP) },
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = "Vol +",
                contentDesc = "Test Volume Up button",
                testTag = "tv_test_vol_up",
                contentColor = TvPalette.ElectricBlue,
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TactileRemoteKey(
                onClick = { onRunTest(TvCommand.MUTE) },
                icon = Icons.AutoMirrored.Rounded.VolumeMute,
                label = "Mute",
                contentDesc = "Test Mute button",
                testTag = "tv_test_mute",
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
            )
            TactileRemoteKey(
                onClick = { onRunTest(TvCommand.HOME) },
                icon = Icons.Rounded.Home,
                label = "Home",
                contentDesc = "Test Home button",
                testTag = "tv_test_home",
                contentColor = TvPalette.VioletSoft,
                modifier = Modifier
                    .weight(1f)
                    .height(68.dp)
            )
        }

        Button(
            onClick = onSaveAndStart,
            colors = ButtonDefaults.buttonColors(containerColor = TvPalette.Connected),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("tv_save_start_button")
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.Black)
            Spacer(Modifier.width(8.dp))
            Text("It Works — Save & Start Remote", color = Color.Black, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = onBackToScan,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Text("Try Another TV / Code Set", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
        }
    }
}

@Composable
fun SavedTvsTab(
    state: TvRemoteUiState,
    onSelectProfile: (SavedTvProfile) -> Unit,
    onReconnect: () -> Unit,
    onDeleteProfile: (String) -> Unit,
    onAddNew: () -> Unit
) {
    var confirmDelete by remember { mutableStateOf<SavedTvProfile?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.savedProfiles.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = TvPalette.Surface,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = TvPalette.TextMuted, modifier = Modifier.size(40.dp))
                    Text("No saved TVs yet", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                    Text("Scan or add your TV once for instant switching.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    Button(onClick = onAddNew, colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue)) {
                        Text("Add Your First TV", fontFamily = PoppinsFontFamily)
                    }
                }
            }
        } else {
            state.savedProfiles.forEach { profile ->
                val isActive = state.activeProfile?.id == profile.id
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = TvPalette.Surface,
                    border = BorderStroke(1.dp, if (isActive) TvPalette.ElectricBlue.copy(alpha = 0.7f) else TvPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tv_saved_${profile.id}")
                        .clickable { onSelectProfile(profile) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatusDot(if (isActive) state.connectionState else TvConnectionState.DISCONNECTED)
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(profile.name, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                TransportBadge(profile.transport)
                                if (profile.hostIp.isNotBlank()) {
                                    Text(profile.hostIp, color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                                }
                            }
                        }
                        if (isActive) {
                            IconButton(onClick = onReconnect, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Reconnect TV", tint = TvPalette.ElectricBlue)
                            }
                        }
                        IconButton(onClick = { confirmDelete = profile }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove saved TV", tint = TvPalette.TextMuted)
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onAddNew,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("+ Add Another TV", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    confirmDelete?.let { profile ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = TvPalette.SurfaceElevated,
            title = { Text("Remove TV?", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily) },
            text = { Text("Delete saved profile and pairing key for ${profile.name}?", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteProfile(profile.id)
                    confirmDelete = null
                }) {
                    Text("Remove", color = TvPalette.PowerRed, fontFamily = PoppinsFontFamily)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
                }
            }
        )
    }
}

@Composable
private fun HardwarePill(
    label: String,
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) TvPalette.Connected.copy(alpha = 0.14f) else TvPalette.SurfaceElevated,
        border = BorderStroke(1.dp, if (active) TvPalette.Connected.copy(alpha = 0.45f) else TvPalette.Border),
        modifier = Modifier
            .height(48.dp)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (active) TvPalette.Connected else TvPalette.TextSecondary, modifier = Modifier.size(16.dp))
            Text(label, color = if (active) TvPalette.Connected else TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}
