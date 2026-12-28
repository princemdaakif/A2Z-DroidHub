package com.example.feature.tools.serial

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticGood
import com.example.ui.theme.SemanticGoodDark
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

@Composable
fun SerialTerminalScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SerialTerminalViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var showBaudMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDevicePickerDialog by remember { mutableStateOf(false) }

    val saveLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            viewModel.saveLogToUri(uri)
        }
    }

    LaunchedEffect(state.lines.size, state.autoScroll) {
        if (state.autoScroll && state.lines.isNotEmpty()) {
            listState.animateScrollToItem(state.lines.lastIndex)
        }
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)
    val goodColor = if (palette.isDark) SemanticGoodDark else SemanticGood
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn

    if (showDevicePickerDialog) {
        SerialDeviceAndDriverDialog(
            state = state,
            accentColor = accentColor,
            onSelectDevice = {
                viewModel.selectDevice(it)
                showDevicePickerDialog = false
                viewModel.connectOrRequestPermission()
            },
            onSelectDriver = { viewModel.setDriverOverride(it) },
            onRefresh = { viewModel.refreshDevices() },
            onDismiss = { showDevicePickerDialog = false }
        )
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 6.dp, bottom = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("serial_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.title_serial_terminal),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            saveLogLauncher.launch("serial-log-${System.currentTimeMillis()}.txt")
                        },
                        modifier = Modifier.testTag("serial_save_log_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = "Save log",
                            tint = palette.textPrimary
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.testTag("serial_menu_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Serial options",
                                tint = palette.textPrimary
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("USB device & driver") },
                                leadingIcon = { Icon(Icons.Rounded.Usb, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.refreshDevices()
                                    showDevicePickerDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Line ending: ${state.lineEnding.label}") },
                                onClick = {
                                    val all = SerialLineEnding.entries
                                    val next = all[(all.indexOf(state.lineEnding) + 1) % all.size]
                                    viewModel.setLineEnding(next)
                                }
                            )
                            if (state.isConnected) {
                                DropdownMenuItem(
                                    text = { Text("Disconnect") },
                                    leadingIcon = { Icon(Icons.Rounded.LinkOff, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.disconnect()
                                    }
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Refresh USB devices") },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.refreshDevices()
                                    }
                                )
                            }
                        }
                    }
                }
                Text(
                    text = state.statusSubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Control pills row matching mockup: Baud | Auto scroll | Clear (plus USB Connect/Disconnect chip when helpful)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        SerialActionPill(
                            label = "${state.baudRate} baud",
                            selected = true,
                            accentColor = accentColor,
                            selectedBg = badgeBg,
                            onClick = { showBaudMenu = true },
                            modifier = Modifier.testTag("serial_baud_pill")
                        )
                        DropdownMenu(
                            expanded = showBaudMenu,
                            onDismissRequest = { showBaudMenu = false }
                        ) {
                            SerialTerminalUiState.COMMON_BAUD_RATES.forEach { baud ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "$baud baud",
                                            fontWeight = if (baud == state.baudRate) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        showBaudMenu = false
                                        viewModel.setBaudRate(baud)
                                    }
                                )
                            }
                        }
                    }

                    SerialActionPill(
                        label = "Auto scroll",
                        selected = state.autoScroll,
                        accentColor = accentColor,
                        selectedBg = badgeBg,
                        onClick = viewModel::toggleAutoScroll,
                        modifier = Modifier.testTag("serial_autoscroll_pill")
                    )

                    SerialActionPill(
                        label = "Clear",
                        selected = false,
                        accentColor = accentColor,
                        selectedBg = badgeBg,
                        onClick = viewModel::clearTerminal,
                        modifier = Modifier.testTag("serial_clear_pill")
                    )

                    if (state.isConnected) {
                        SerialActionPill(
                            label = "Disconnect",
                            selected = false,
                            accentColor = warnColor,
                            selectedBg = warnColor.copy(alpha = 0.14f),
                            onClick = { viewModel.disconnect() },
                            modifier = Modifier.testTag("serial_disconnect_pill")
                        )
                    } else if (state.connectionState != SerialConnectionState.NO_USB_HOST) {
                        SerialActionPill(
                            label = if (state.selectedDevice != null) "Connect USB" else "USB scan",
                            selected = state.selectedDevice != null,
                            accentColor = goodColor,
                            selectedBg = goodColor.copy(alpha = 0.14f),
                            onClick = {
                                if (state.selectedDevice != null) {
                                    viewModel.connectOrRequestPermission()
                                } else {
                                    viewModel.refreshDevices()
                                    showDevicePickerDialog = true
                                }
                            },
                            modifier = Modifier.testTag("serial_connect_pill")
                        )
                    }
                }

                if (state.isSavingLog) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saving log...",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.textPrimary
                                )
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { state.saveProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = accentColor,
                                    trackColor = palette.progressTrack
                                )
                            }
                            TextButton(onClick = viewModel::cancelSaveLog) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                // Terminal console card matching mockup
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("serial_log_panel")
                ) {
                    if (state.lines.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = when (state.connectionState) {
                                        SerialConnectionState.NO_USB_HOST ->
                                            "USB Host (OTG) is not supported on this phone."
                                        SerialConnectionState.CONNECTED ->
                                            "Connected at ${state.baudRate} baud. Waiting for serial data..."
                                        else -> if (state.selectedDevice != null) {
                                            "Found ${state.selectedDevice?.productTitle}. Tap Connect below to start."
                                        } else {
                                            "Connect a CH340, CP210x, FTDI, or USB CDC device with an OTG cable."
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = palette.textSecondary
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(state.lines, key = { it.id }) { line ->
                                val prefix = when {
                                    line.isStatus -> "# "
                                    line.isOutgoing -> "< "
                                    else -> "> "
                                }
                                val lineColor = when {
                                    line.isStatus -> accentColor
                                    line.isOutgoing -> goodColor
                                    else -> palette.textPrimary
                                }
                                Text(
                                    text = "$prefix${line.text}",
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 20.sp
                                    ),
                                    color = lineColor
                                )
                            }
                        }
                    }
                }

                // Command input card matching mockup
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(badgeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Keyboard,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (state.inputText.isEmpty()) {
                                Text(
                                    text = "Type a command",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = palette.textMuted
                                )
                            }
                            BasicTextField(
                                value = state.inputText,
                                onValueChange = viewModel::updateInputText,
                                singleLine = true,
                                enabled = state.connectionState != SerialConnectionState.NO_USB_HOST,
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary
                                ),
                                cursorBrush = SolidColor(accentColor),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { viewModel.sendCommand() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("serial_command_input")
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.subCard,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val all = SerialLineEnding.entries
                                    viewModel.setLineEnding(all[(all.indexOf(state.lineEnding) + 1) % all.size])
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("serial_line_ending_btn")
                        ) {
                            Text(
                                text = state.lineEnding.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                color = palette.textSecondary
                            )
                        }
                    }
                }

                // Primary action button matching mockup ("Send" when connected, "Connect USB" otherwise)
                val primaryLabel = when {
                    state.isConnected -> "Send"
                    state.connectionState == SerialConnectionState.AWAITING_PERMISSION -> "Waiting for permission..."
                    state.connectionState == SerialConnectionState.CONNECTING -> "Connecting..."
                    state.selectedDevice != null -> "Connect USB"
                    else -> "Scan USB device"
                }

                Button(
                    onClick = {
                        if (state.isConnected) {
                            viewModel.sendCommand()
                        } else if (state.selectedDevice != null) {
                            viewModel.connectOrRequestPermission()
                        } else {
                            viewModel.refreshDevices()
                            if (state.selectedDevice == null) {
                                showDevicePickerDialog = true
                            } else {
                                viewModel.connectOrRequestPermission()
                            }
                        }
                    },
                    enabled = state.connectionState != SerialConnectionState.NO_USB_HOST &&
                        state.connectionState != SerialConnectionState.CONNECTING,
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = primaryBtnText,
                        disabledContainerColor = palette.borderStrong,
                        disabledContentColor = palette.textMuted
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("serial_primary_btn")
                ) {
                    Text(
                        text = primaryLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
private fun SerialActionPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    selectedBg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) selectedBg else palette.surface,
        border = BorderStroke(1.dp, if (selected) accentColor.copy(alpha = 0.55f) else palette.border),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) accentColor else palette.textPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SerialDeviceAndDriverDialog(
    state: SerialTerminalUiState,
    accentColor: Color,
    onSelectDevice: (SerialDeviceSummary) -> Unit,
    onSelectDriver: (SerialChipFamily?) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("USB OTG Serial Device") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.devices.isEmpty()) {
                    Text(
                        text = "No compatible USB serial device detected yet. Plug in your CH340, CP210x, FTDI, ESP32, or Arduino board using an OTG adapter and tap Scan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                } else {
                    state.devices.forEach { dev ->
                        val isSel = state.selectedDevice?.deviceId == dev.deviceId
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(
                                if (isSel) 1.5.dp else 1.dp,
                                if (isSel) accentColor else palette.border
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectDevice(dev) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = dev.productTitle,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "${dev.detectedChip.label} • VID:PID ${dev.hexIds}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Driver family (auto-detected if Auto)",
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChipPill("Auto", state.driverOverride == null, accentColor) {
                            onSelectDriver(null)
                        }
                        SerialChipFamily.entries.forEach { chip ->
                            FilterChipPill(chip.name, state.driverOverride == chip, accentColor) {
                                onSelectDriver(chip)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onRefresh) {
                Text("Scan USB")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accentColor.copy(alpha = 0.16f) else palette.surface,
        border = BorderStroke(1.dp, if (selected) accentColor else palette.border),
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) accentColor else palette.textPrimary
            )
        }
    }
}
