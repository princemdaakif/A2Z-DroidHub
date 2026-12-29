package com.example.feature.tvremote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.tvremote.companion.TvPlatformType
import com.example.feature.tvremote.ir.IrCodeFinderWizardCard
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.ui.theme.PoppinsFontFamily

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanAndAddTab(
    state: TvRemoteUiState,
    onScan: () -> Unit,
    onSelectPlatform: (TvPlatformType) -> Unit,
    onToggleStep1: () -> Unit,
    onToggleStep2: () -> Unit,
    onToggleStepExpand: (Int) -> Unit,
    onConnectCandidate: (TvDeviceCandidate) -> Unit,
    onManualIpChange: (String) -> Unit,
    onSonyPskChange: (String) -> Unit,
    onProbeManualIp: () -> Unit,
    onShowAddByIp: (Boolean) -> Unit,
    onShowCantFindHelp: (Boolean) -> Unit,
    onOpenAdbPair: (String, Int) -> Unit,
    onDismissAdbPair: () -> Unit,
    onAdbPairHostChange: (String) -> Unit,
    onAdbPairPortChange: (String) -> Unit,
    onAdbPairCodeChange: (String) -> Unit,
    onSubmitAdbPair: () -> Unit,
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
    var showIrSection by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Info Pill Banner: "Keep your phone and TV on the same Wi-Fi."
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TvPalette.SurfaceElevated,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = TvPalette.TextPrimary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = if (state.isWifiConnected) {
                        "Keep your phone and TV on the same Wi-Fi."
                    } else {
                        "Connect your phone to Wi-Fi (same network as your TV)."
                    },
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        // "Pick your TV" Brand Chips
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Pick your TV",
                color = TvPalette.ElectricBlue,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TvPlatformType.entries.forEach { platform ->
                    val selected = state.selectedTvPlatform == platform
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.34f) else Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            if (selected) TvPalette.ElectricBlue.copy(alpha = 0.6f) else TvPalette.Border
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tv_platform_${platform.name}")
                            .clickable { onSelectPlatform(platform) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = TvPalette.TextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = platform.displayName,
                                color = if (selected) TvPalette.TextPrimary else TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // 3-Step Vertical Guided Stepper
        Column(modifier = Modifier.fillMaxWidth()) {
            // STEP 1: Unlock developer options
            GuidedStepRow(
                stepNumber = 1,
                completed = state.step1DevUnlocked,
                showConnectorBelow = true,
                title = "Unlock developer options",
                subtitle = if (state.step1DevUnlocked) "Developer options unlocked" else "Tap to view steps for ${state.selectedTvPlatform.displayName}",
                expanded = state.expandedGuideStep == 1,
                onHeaderClick = { onToggleStepExpand(1) },
                onBadgeClick = onToggleStep1
            ) {
                Column(
                    modifier = Modifier
                        .padding(top = 6.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvPalette.Surface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.selectedTvPlatform.devOptionsSteps.forEachIndexed { idx, line ->
                        Text(
                            text = "${idx + 1}. $line",
                            color = TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    TextButton(
                        onClick = onToggleStep1,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = if (state.step1DevUnlocked) "Unlocked ✓" else "Mark Step 1 Done",
                            color = TvPalette.ElectricBlue,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // STEP 2: Turn on Wireless debugging
            GuidedStepRow(
                stepNumber = 2,
                completed = state.step2DebuggingOn,
                showConnectorBelow = true,
                title = "Turn on Wireless debugging",
                subtitle = if (state.step2DebuggingOn) "Wireless debugging on" else "Enable ADB / Wireless debugging on TV",
                expanded = state.expandedGuideStep == 2,
                onHeaderClick = { onToggleStepExpand(2) },
                onBadgeClick = onToggleStep2
            ) {
                Column(
                    modifier = Modifier
                        .padding(top = 6.dp, bottom = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvPalette.Surface)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    state.selectedTvPlatform.wirelessDebuggingSteps.forEachIndexed { idx, line ->
                        Text(
                            text = "${idx + 1}. $line",
                            color = TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = onToggleStep2,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = if (state.step2DebuggingOn) "Debugging On ✓" else "Mark Step 2 Done",
                                color = TvPalette.ElectricBlue,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(
                            onClick = { onOpenAdbPair("", 0) },
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = "Pair 6-digit code",
                                color = TvPalette.VioletSoft,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // STEP 3: Find your TV
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                StepBadgeCircle(
                    stepNumber = 3,
                    completed = state.isAdbConnected || state.connectionState == TvConnectionState.CONNECTED,
                    onClick = onScan
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Find your TV",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    // Discovered Wi-Fi TV Cards with "Connect" Pill Button
                    val wifiAndIrDevices = state.discoveredDevices
                    if (wifiAndIrDevices.isEmpty() && !state.isScanning) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = TvPalette.Surface,
                            border = BorderStroke(1.dp, TvPalette.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (state.isWifiConnected) {
                                        "No TVs found on Wi-Fi yet."
                                    } else {
                                        "Phone Wi-Fi is disconnected."
                                    },
                                    color = TvPalette.TextPrimary,
                                    fontFamily = PoppinsFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "Check steps 1–2 on your TV or tap Add by IP address below.",
                                    color = TvPalette.TextSecondary,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    wifiAndIrDevices.forEach { dev ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, TvPalette.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tv_candidate_${dev.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (dev.transport == TvTransport.IR) Icons.Rounded.SettingsRemote else Icons.Rounded.Tv,
                                    contentDescription = null,
                                    tint = TvPalette.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = dev.name,
                                        color = TvPalette.TextPrimary,
                                        fontFamily = PoppinsFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = dev.hostIp.ifBlank { dev.protocol.displayName },
                                        color = TvPalette.TextSecondary,
                                        fontFamily = PoppinsFontFamily,
                                        fontSize = 12.sp
                                    )
                                    if (dev.adbPairingPort > 0 && dev.adbTlsPort == 0) {
                                        Text(
                                            text = "Pairing port ${dev.adbPairingPort} • Tap Connect to pair",
                                            color = TvPalette.ElectricBlue,
                                            fontFamily = PoppinsFontFamily,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                Button(
                                    onClick = { onConnectCandidate(dev) },
                                    enabled = !state.adbConnecting,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TvPalette.ElectricBlue.copy(alpha = 0.22f),
                                        contentColor = TvPalette.TextPrimary
                                    ),
                                    shape = RoundedCornerShape(24.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tv_connect_${dev.id}")
                                ) {
                                    Text(
                                        text = "Connect",
                                        fontFamily = PoppinsFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }
                    }

                    // "Looking for more TVs..." / Rescan row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !state.isScanning, onClick = onScan)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.isScanning) {
                            CircularProgressIndicator(
                                color = TvPalette.ElectricBlue,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Looking for more TVs...",
                                color = TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 13.sp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = TvPalette.ElectricBlue,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Look for more TVs",
                                color = TvPalette.ElectricBlue,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Bottom Helper Links: "+ Add by IP address" | "Can't find your TV?"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { onShowAddByIp(true) },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tv_add_by_ip_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Add by IP address",
                    color = TvPalette.ElectricBlue,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
            TextButton(
                onClick = { onShowCantFindHelp(true) },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tv_cant_find_button")
            ) {
                Text(
                    text = "Can't find your TV?",
                    color = TvPalette.ElectricBlue,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }
        }

        // Optional Built-in IR Blaster Collapse Section (never crowds Wi-Fi onboarding)
        if (state.irHardware.hasBuiltInIr) {
            HorizontalDivider(color = TvPalette.Border)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showIrSection = !showIrSection }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.SettingsRemote, contentDescription = null, tint = TvPalette.Connected, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Built-in IR Blaster Options",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    )
                }
                Icon(
                    imageVector = if (showIrSection) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = TvPalette.TextSecondary
                )
            }

            AnimatedVisibility(visible = showIrSection) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = TvPalette.Surface,
                        border = BorderStroke(1.dp, TvPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("IR Brand & Code Profile", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
                            IrCodeLibrary.codeSetsFor(state.selectedIrBrand).forEachIndexed { idx, set ->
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
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    // Add by IP Address Dialog
    if (state.showAddByIpDialog) {
        AlertDialog(
            onDismissRequest = { onShowAddByIp(false) },
            containerColor = TvPalette.SurfaceElevated,
            title = { Text("Add TV by IP address", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter your TV's Wi-Fi IP (e.g. 192.168.1.37) or IP:Port for Wireless Debugging.",
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = state.manualIpInput,
                        onValueChange = onManualIpChange,
                        placeholder = { Text("192.168.1.37 or 192.168.1.37:38421", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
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
                        placeholder = { Text("Optional Sony Bravia PSK key", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp) },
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
                }
            },
            confirmButton = {
                Button(
                    onClick = onProbeManualIp,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                    modifier = Modifier.testTag("tv_probe_ip_button")
                ) {
                    Text("Connect", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { onShowAddByIp(false) }) {
                    Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
                }
            }
        )
    }

    // Wireless Debugging 6-Digit Pairing Dialog
    if (state.showAdbPairDialog) {
        AlertDialog(
            onDismissRequest = onDismissAdbPair,
            containerColor = TvPalette.SurfaceElevated,
            title = { Text("Pair Wireless Debugging", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "On your TV, open Wireless debugging -> Pair device with pairing code, then enter the details shown on TV.",
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = state.adbPairHost,
                        onValueChange = onAdbPairHostChange,
                        label = { Text("TV IP Address", fontFamily = PoppinsFontFamily, fontSize = 11.sp) },
                        placeholder = { Text("192.168.1.37", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedBorderColor = TvPalette.ElectricBlue,
                            unfocusedBorderColor = TvPalette.Border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.adbPairPortInput,
                        onValueChange = onAdbPairPortChange,
                        label = { Text("Pairing Port (e.g. 37129)", fontFamily = PoppinsFontFamily, fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedBorderColor = TvPalette.ElectricBlue,
                            unfocusedBorderColor = TvPalette.Border
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = state.adbPairCodeInput,
                        onValueChange = onAdbPairCodeChange,
                        label = { Text("6-Digit Wi-Fi Pairing Code", fontFamily = PoppinsFontFamily, fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedBorderColor = TvPalette.ElectricBlue,
                            unfocusedBorderColor = TvPalette.Border
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tv_adb_pair_code_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onSubmitAdbPair,
                    enabled = !state.isAdbPairing,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue)
                ) {
                    Text(if (state.isAdbPairing) "Pairing..." else "Pair & Connect", fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAdbPair) {
                    Text("Cancel", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
                }
            }
        )
    }

    // Can't find your TV Help Dialog
    if (state.showCantFindHelpDialog) {
        AlertDialog(
            onDismissRequest = { onShowCantFindHelp(false) },
            containerColor = TvPalette.SurfaceElevated,
            title = { Text("Can't find your TV?", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Make sure phone and TV are on the exact same Wi-Fi (disable VPN on phone/TV while scanning).", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    Text("2. Confirm Step 1 & Step 2 above are turned ON on your TV (no Bluetooth needed).", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    Text("3. Check router AP/Client isolation is off, or use '+ Add by IP address' with the IP shown in your TV's Network / Status settings.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    Text("4. When the 'Allow USB/Wireless debugging' dialog appears on your TV, select 'Always allow from this computer' and tap OK.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { onShowCantFindHelp(false) }) {
                    Text("Got it", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun StepBadgeCircle(
    stepNumber: Int,
    completed: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (completed) TvPalette.RoyalBlue.copy(alpha = 0.55f) else TvPalette.ElectricBlue.copy(alpha = 0.45f),
        modifier = Modifier
            .size(30.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (completed) {
                Icon(Icons.Rounded.Check, contentDescription = "Completed", tint = Color.White, modifier = Modifier.size(16.dp))
            } else {
                Text(
                    text = stepNumber.toString(),
                    color = Color.White,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

@Composable
private fun GuidedStepRow(
    stepNumber: Int,
    completed: Boolean,
    showConnectorBelow: Boolean,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onHeaderClick: () -> Unit,
    onBadgeClick: () -> Unit,
    expandedContent: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StepBadgeCircle(stepNumber = stepNumber, completed = completed, onClick = onBadgeClick)
            if (showConnectorBelow) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .height(if (expanded) 170.dp else 54.dp)
                        .background(TvPalette.Border)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onHeaderClick)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp
                    )
                    Text(
                        text = subtitle,
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                }
                IconButton(onClick = onHeaderClick, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Expand step $stepNumber",
                        tint = TvPalette.TextSecondary
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                expandedContent()
            }
        }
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
            Text("Pick a TV in Add TV first to test it.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
            Button(onClick = onBackToScan, colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue)) {
                Text("Go to Add TV", fontFamily = PoppinsFontFamily)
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
            Text("Try Another TV", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily)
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
                    Text("Add your TV over Wi-Fi once for instant remote, cleaner & cast.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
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
