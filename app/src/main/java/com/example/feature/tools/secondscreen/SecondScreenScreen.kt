package com.example.feature.tools.secondscreen

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark
import kotlin.math.abs

private const val VDD_RELEASES_URL =
    "https://github.com/VirtualDrivers/Virtual-Display-Driver/releases/latest"

@Composable
fun SecondScreenScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SecondScreenViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val frameBitmap by viewModel.currentFrame.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showDriverLicenseDialog by remember { mutableStateOf(false) }

    val saveHelperLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportHelperZip(uri)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.scanNetwork()
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.disconnect()
        }
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler(enabled = state.isConnected || state.connectionState == SecondScreenConnectionState.CONNECTING) {
        viewModel.disconnect()
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)

    if (showDriverLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showDriverLicenseDialog = false },
            title = { Text("Virtual Display Driver (MIT)") },
            text = {
                Text(
                    "Android cannot act as a hardware HDMI input without a driver on Windows. " +
                        "To create an independent 2nd extended screen (instead of mirroring your main screen), " +
                        "install the open-source MIT-licensed Virtual Display Driver (VirtualDrivers/Virtual-Display-Driver) " +
                        "on your Windows 10/11 PC, then run Start-Second-Screen.bat."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDriverLicenseDialog = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(VDD_RELEASES_URL)))
                        }
                    }
                ) {
                    Text("Open GitHub releases")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDriverLicenseDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    AnimatedContent(
        targetState = state.isConnected,
        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
        label = "second_screen_mode",
        modifier = modifier.fillMaxSize()
    ) { connected ->
        if (connected && state.sessionInfo != null) {
            ConnectedDisplayViewport(
                state = state,
                session = state.sessionInfo!!,
                bitmap = frameBitmap,
                accentColor = accentColor,
                primaryBtnText = primaryBtnText,
                onSendTouch = viewModel::sendTouchAction,
                onSelectQuality = viewModel::setQuality,
                onToggleInputMode = viewModel::toggleInputMode,
                onOpenDriverInfo = { showDriverLicenseDialog = true },
                onDisconnect = viewModel::disconnect
            )
        } else {
            Scaffold(
                modifier = Modifier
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
                            .padding(top = 6.dp, bottom = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    viewModel.disconnect()
                                    onBack()
                                },
                                modifier = Modifier.testTag("second_screen_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = stringResource(R.string.cd_back),
                                    tint = palette.textPrimary
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.title_second_screen),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp
                                ),
                                color = palette.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { showDriverLicenseDialog = true },
                                modifier = Modifier.testTag("second_screen_driver_info_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = "Virtual display driver license info",
                                    tint = palette.textSecondary
                                )
                            }
                            IconButton(
                                onClick = viewModel::scanNetwork,
                                enabled = !state.isDiscovering,
                                modifier = Modifier.testTag("second_screen_scan_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Scan for Windows PCs",
                                    tint = palette.textSecondary
                                )
                            }
                        }
                        Text(
                            text = "Use this phone as a PC display",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary,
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
                    SecondScreenSetupContent(
                        state = state,
                        accentColor = accentColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onSaveHelperZip = { saveHelperLauncher.launch("A2Z-Second-Screen-Helper.zip") },
                        onCancelExport = viewModel::cancelExport,
                        onOpenDriverInfo = { showDriverLicenseDialog = true },
                        onScanNetwork = viewModel::scanNetwork,
                        onSelectHost = viewModel::selectHost,
                        onHostChange = viewModel::updateHostInput,
                        onPortChange = viewModel::updatePortInput,
                        onPairingCodeChange = viewModel::updatePairingCode,
                        onSelectQuality = viewModel::setQuality,
                        onConnect = viewModel::connect,
                        onCancelConnect = viewModel::disconnect,
                        modifier = Modifier.widthIn(max = 600.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SecondScreenSetupContent(
    state: SecondScreenUiState,
    accentColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
    onSaveHelperZip: () -> Unit,
    onCancelExport: () -> Unit,
    onOpenDriverInfo: () -> Unit,
    onScanNetwork: () -> Unit,
    onSelectHost: (DiscoveredScreenHost) -> Unit,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onPairingCodeChange: (String) -> Unit,
    onSelectQuality: (SecondScreenQuality) -> Unit,
    onConnect: () -> Unit,
    onCancelConnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val focusManager = LocalFocusManager.current
    val codeFocusRequester = remember { FocusRequester() }
    var showHostPicker by remember { mutableStateOf(false) }

    val isConnecting = state.connectionState == SecondScreenConnectionState.CONNECTING

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Card 1: Install the PC helper (matches pc_tool_screen_light)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScreenStepBadge("1", badgeBg, accentColor)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Install the PC helper",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "On your computer",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = if (state.isExportingHelper) onCancelExport else onSaveHelperZip,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("second_screen_save_helper_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isExportingHelper) "Cancel" else "Save .zip")
                    }
                }
                if (state.isExportingHelper) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.exportProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onOpenDriverInfo,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("second_screen_vdd_notice_btn")
                ) {
                    Text(
                        text = "Uses MIT Virtual Display Driver for extended screen",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                    )
                }
            }
        }

        // Card 2: Connect (Same Wi-Fi or USB) with collapsible PC picker/IP
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !isConnecting) { showHostPicker = !showHostPicker }
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScreenStepBadge("2", badgeBg, accentColor)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Connect",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        val hostSummary = when {
                            state.hostInput.isNotBlank() -> "${state.hostInput}:${state.portInput}"
                            state.isDiscovering -> "Scanning Wi-Fi / USB…"
                            else -> "Same Wi-Fi or USB"
                        }
                        Text(
                            text = hostSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                    }
                    TextButton(
                        onClick = { showHostPicker = !showHostPicker },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("second_screen_pc_picker_toggle")
                    ) {
                        Text(if (showHostPicker) "Hide" else "Choose PC")
                    }
                }

                if (showHostPicker || state.discoveredHosts.isNotEmpty() || state.hostInput.isBlank()) {
                    if (state.isDiscovering) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }

                    if (state.discoveredHosts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.discoveredHosts.forEach { pc ->
                                val selected = state.hostInput == pc.host && state.portInput == pc.port.toString()
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (selected) badgeBg else palette.background,
                                    border = BorderStroke(1.dp, if (selected) accentColor else palette.border),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(enabled = !isConnecting) { onSelectHost(pc) }
                                        .testTag("second_screen_host_${pc.host}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Computer,
                                            contentDescription = null,
                                            tint = accentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pc.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = palette.textPrimary
                                            )
                                            Text(
                                                text = "${pc.host}:${pc.port} • ${pc.displayCount} display(s)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = palette.textSecondary
                                            )
                                        }
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = accentColor,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (showHostPicker) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = state.hostInput,
                                onValueChange = onHostChange,
                                enabled = !isConnecting,
                                singleLine = true,
                                label = { Text("PC IP address") },
                                placeholder = { Text("192.168.1.42") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .weight(1.7f)
                                    .testTag("second_screen_host_input")
                            )
                            OutlinedTextField(
                                value = state.portInput,
                                onValueChange = onPortChange,
                                enabled = !isConnecting,
                                singleLine = true,
                                label = { Text("Port") },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .weight(0.9f)
                                    .testTag("second_screen_port_input")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onScanNetwork,
                                enabled = !state.isDiscovering && !isConnecting,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text(if (state.isDiscovering) "Scanning…" else "Scan network")
                            }
                        }
                    }
                }
            }
        }

        // Card 3: Enter pairing code
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScreenStepBadge("3", badgeBg, accentColor)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Enter pairing code",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "Shown on the PC",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
            }
        }

        // Card 4: - - - - - - pairing code card (exact match to mockup)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !isConnecting) { codeFocusRequester.requestFocus() }
                .testTag("second_screen_code_card")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                BasicTextField(
                    value = state.pairingCode,
                    onValueChange = onPairingCodeChange,
                    enabled = !isConnecting,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            if (state.pairingCode.length == 6 && state.hostInput.isNotBlank()) {
                                onConnect()
                            }
                        }
                    ),
                    modifier = Modifier
                        .size(1.dp)
                        .alpha(0.01f)
                        .focusRequester(codeFocusRequester)
                        .testTag("second_screen_code_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (i in 0 until 6) {
                        val ch = state.pairingCode.getOrNull(i)?.toString() ?: "–"
                        val filled = i < state.pairingCode.length
                        Text(
                            text = ch,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp
                            ),
                            color = if (filled) accentColor else palette.textMuted
                        )
                    }
                }
            }
        }

        // Card 5: Quality (Smooth | Sharp) matching pc_tool_screen_light
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Quality",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondScreenQuality.entries.forEach { preset ->
                        val selected = state.quality == preset
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) {
                                if (palette.isDark) badgeBg else Color(0xFFE7ECF6)
                            } else {
                                if (palette.isDark) palette.background else Color(0xFFF3F6FC)
                            },
                            border = if (selected) BorderStroke(1.dp, accentColor.copy(alpha = 0.35f)) else null,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isConnecting) { onSelectQuality(preset) }
                                .testTag("second_screen_quality_${preset.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 22.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) palette.textPrimary else palette.textMuted
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isConnecting) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(2.dp))

        Button(
            onClick = if (isConnecting) onCancelConnect else {
                {
                    focusManager.clearFocus()
                    onConnect()
                }
            },
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = primaryBtnText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("second_screen_connect_btn")
        ) {
            Text(
                text = if (isConnecting) "Cancel" else "Connect",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun ConnectedDisplayViewport(
    state: SecondScreenUiState,
    session: SecondScreenSessionInfo,
    bitmap: android.graphics.Bitmap?,
    accentColor: Color,
    primaryBtnText: Color,
    onSendTouch: (String, Float, Float, Int) -> Unit,
    onSelectQuality: (SecondScreenQuality) -> Unit,
    onToggleInputMode: () -> Unit,
    onOpenDriverInfo: () -> Unit,
    onDisconnect: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var showOverlayControls by remember { mutableStateOf(true) }
    var cursorNx by remember { mutableFloatStateOf(0.5f) }
    var cursorNy by remember { mutableFloatStateOf(0.5f) }

    val frameW = (bitmap?.width ?: session.width).coerceAtLeast(1)
    val frameH = (bitmap?.height ?: session.height).coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .pointerInput(state.inputMode, frameW, frameH, viewportSize) {
                    detectTapGestures(
                        onTap = { pos ->
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                val mapped = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
                                    pos.x, pos.y,
                                    viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    frameW, frameH
                                )
                                cursorNx = mapped.nx
                                cursorNy = mapped.ny
                                onSendTouch("click", mapped.nx, mapped.ny, 0)
                            } else {
                                onSendTouch("click", cursorNx, cursorNy, 0)
                            }
                        },
                        onLongPress = { pos ->
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                val mapped = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
                                    pos.x, pos.y,
                                    viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    frameW, frameH
                                )
                                cursorNx = mapped.nx
                                cursorNy = mapped.ny
                                onSendTouch("right_click", mapped.nx, mapped.ny, 0)
                            } else {
                                onSendTouch("right_click", cursorNx, cursorNy, 0)
                            }
                        }
                    )
                }
                .pointerInput(state.inputMode, frameW, frameH, viewportSize) {
                    detectDragGestures(
                        onDragStart = { start ->
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                val mapped = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
                                    start.x, start.y,
                                    viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    frameW, frameH
                                )
                                cursorNx = mapped.nx
                                cursorNy = mapped.ny
                                onSendTouch("down", mapped.nx, mapped.ny, 0)
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                val mapped = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
                                    change.position.x, change.position.y,
                                    viewportSize.width.toFloat(), viewportSize.height.toFloat(),
                                    frameW, frameH
                                )
                                cursorNx = mapped.nx
                                cursorNy = mapped.ny
                                onSendTouch("move", mapped.nx, mapped.ny, 0)
                            } else {
                                // Trackpad relative move
                                val dx = dragAmount.x / viewportSize.width.coerceAtLeast(1)
                                val dy = dragAmount.y / viewportSize.height.coerceAtLeast(1)
                                cursorNx = (cursorNx + dx * 1.4f).coerceIn(0f, 1f)
                                cursorNy = (cursorNy + dy * 1.4f).coerceIn(0f, 1f)
                                onSendTouch("move", cursorNx, cursorNy, 0)
                            }
                        },
                        onDragEnd = {
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                onSendTouch("up", cursorNx, cursorNy, 0)
                            }
                        },
                        onDragCancel = {
                            if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) {
                                onSendTouch("up", cursorNx, cursorNy, 0)
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "PC second display stream",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = "Waiting for first video frame from ${session.pcName}…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }
        }

        // Floating HUD control strip at top
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showOverlayControls) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color(0xCC111622),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${session.pcName} • ${session.width}×${session.height}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (session.isExtended) {
                                        "Extended display • ${session.fps} fps"
                                    } else {
                                        "Mirroring primary (1 display) • ${session.fps} fps"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (session.isExtended) Color(0xFF90CAF9) else warnColor,
                                    maxLines = 1
                                )
                            }

                            TextButton(
                                onClick = {
                                    onSelectQuality(
                                        if (state.quality == SecondScreenQuality.SMOOTH) {
                                            SecondScreenQuality.SHARP
                                        } else {
                                            SecondScreenQuality.SMOOTH
                                        }
                                    )
                                },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("second_screen_live_quality_btn")
                            ) {
                                Text(
                                    text = state.quality.label,
                                    color = Color.White
                                )
                            }

                            IconButton(
                                onClick = onToggleInputMode,
                                modifier = Modifier.testTag("second_screen_input_mode_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = "Switch touch/cursor mode (${state.inputMode.label})",
                                    tint = if (state.inputMode == SecondScreenInputMode.DIRECT_TOUCH) accentColor else Color.White
                                )
                            }

                            IconButton(
                                onClick = onDisconnect,
                                modifier = Modifier.testTag("second_screen_disconnect_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LinkOff,
                                    contentDescription = "Disconnect",
                                    tint = Color(0xFFEF9A9A)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xCC111622),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
                ) {
                    IconButton(
                        onClick = { showOverlayControls = !showOverlayControls },
                        modifier = Modifier.testTag("second_screen_toggle_hud_btn")
                    ) {
                        Icon(
                            imageVector = if (showOverlayControls) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle overlay controls",
                            tint = Color.White
                        )
                    }
                }
            }

            // Honest notice if only 1 display was detected on Windows (no Virtual Display Driver installed)
            if (showOverlayControls && !session.isExtended) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xE02A1E08),
                    border = BorderStroke(1.dp, warnColor.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDriverInfo() }
                ) {
                    Text(
                        text = "Windows only exposed 1 monitor (mirror mode). Install Virtual Display Driver (MIT) for a true 2nd extended screen. Tap for guide.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFE082),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenStepBadge(number: String, badgeBg: Color, accentColor: Color) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(badgeBg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = accentColor
        )
    }
}
