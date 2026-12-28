package com.example.feature.tools.pcmonitor

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapVert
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors

@Composable
fun PcMonitorScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PcMonitorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val snackbarHostState = remember { SnackbarHostState() }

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

    BackHandler(enabled = state.isConnected || state.connectionState == PcMonitorConnectionState.CONNECTING) {
        viewModel.disconnect()
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)
    val trackColor = if (palette.isDark) palette.progressTrack else Color(0xFFE7ECF6)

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
                            if (state.isConnected) {
                                viewModel.disconnect()
                            } else {
                                viewModel.disconnect()
                                onBack()
                            }
                        },
                        modifier = Modifier.testTag("pc_monitor_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = palette.textPrimary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.title_pc_monitor),
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        ),
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (!state.isConnected) {
                        IconButton(
                            onClick = viewModel::scanNetwork,
                            enabled = !state.isDiscovering,
                            modifier = Modifier.testTag("pc_monitor_scan_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Scan for Windows PCs",
                                tint = palette.textSecondary
                            )
                        }
                    }
                }
                val subtitleText = when {
                    state.isConnected -> "${state.snapshot?.pcName ?: "Windows PC"} connected"
                    state.connectionState == PcMonitorConnectionState.CONNECTING -> "Connecting encrypted session…"
                    else -> "Encrypted local monitor over Wi-Fi or USB tether"
                }
                Text(
                    text = subtitleText,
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
            AnimatedContent(
                targetState = state.isConnected,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
                label = "pc_monitor_mode",
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) { connected ->
                if (connected && state.snapshot != null) {
                    PcMonitorDashboard(
                        snapshot = state.snapshot!!,
                        accentColor = accentColor,
                        trackColor = trackColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onDisconnect = viewModel::disconnect
                    )
                } else {
                    PcMonitorSetupContent(
                        state = state,
                        accentColor = accentColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onSaveHelperZip = { saveHelperLauncher.launch("A2Z-PC-Monitor-Helper.zip") },
                        onCancelExport = viewModel::cancelExport,
                        onScanNetwork = viewModel::scanNetwork,
                        onSelectPc = viewModel::selectDiscoveredPc,
                        onHostChange = viewModel::updateHostInput,
                        onPortChange = viewModel::updatePortInput,
                        onPairingCodeChange = viewModel::updatePairingCode,
                        onConnect = viewModel::connect,
                        onCancelConnect = viewModel::disconnect
                    )
                }
            }
        }
    }
}

@Composable
private fun PcMonitorDashboard(
    snapshot: PcTelemetrySnapshot,
    accentColor: Color,
    trackColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
    onDisconnect: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 2x2 Gauge Grid matching pc_tool_monitor_light & pc_tool_monitor_dark
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            MetricRingCard(
                valueText = "${snapshot.cpuPercent}%",
                label = "CPU",
                progress = snapshot.cpuPercent / 100f,
                accentColor = accentColor,
                trackColor = trackColor,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pc_monitor_cpu_card")
            )
            MetricRingCard(
                valueText = "${snapshot.ramPercent}%",
                label = "RAM",
                progress = snapshot.ramPercent / 100f,
                accentColor = accentColor,
                trackColor = trackColor,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pc_monitor_ram_card")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val tempC = snapshot.cpuTempCelsius
            MetricRingCard(
                valueText = tempC?.let { "${it}°" } ?: "--°",
                label = "CPU temp",
                progress = if (tempC != null) (tempC / 100f).coerceIn(0f, 1f) else 0f,
                accentColor = accentColor,
                trackColor = trackColor,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pc_monitor_temp_card")
            )
            MetricRingCard(
                valueText = "${snapshot.diskUsedPercent}%",
                label = "Disk used",
                progress = snapshot.diskUsedPercent / 100f,
                accentColor = accentColor,
                trackColor = trackColor,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pc_monitor_disk_card")
            )
        }

        // Network card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pc_monitor_network_card")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(badgeBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapVert,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = snapshot.networkSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = onDisconnect,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = accentColor,
                contentColor = primaryBtnText
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("pc_monitor_disconnect_btn")
        ) {
            Text(
                text = "Disconnect",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        // Honest note when Windows thermal WMI sensor is unavailable without admin/LibreHardwareMonitor
        if (snapshot.cpuTempCelsius == null) {
            Text(
                text = snapshot.cpuTempNote
                    ?: "Windows did not expose a CPU temperature sensor. Run the helper as Administrator or keep LibreHardwareMonitor open to read CPU temp.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textMuted,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun MetricRingCard(
    valueText: String,
    label: String,
    progress: Float,
    accentColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "metric_ring_$label"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 18.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.size(112.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 12.dp.toPx()
                    val inset = strokePx / 2f
                    val arcSize = Size(size.width - strokePx, size.height - strokePx)
                    val topLeft = Offset(inset, inset)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                    if (animatedProgress > 0.002f) {
                        drawArc(
                            color = accentColor,
                            startAngle = -90f,
                            sweepAngle = animatedProgress * 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                        )
                    }
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 23.sp
                    ),
                    color = palette.textPrimary
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp
                ),
                color = palette.textPrimary
            )
        }
    }
}

@Composable
private fun PcMonitorSetupContent(
    state: PcMonitorUiState,
    accentColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
    onSaveHelperZip: () -> Unit,
    onCancelExport: () -> Unit,
    onScanNetwork: () -> Unit,
    onSelectPc: (DiscoveredPc) -> Unit,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onPairingCodeChange: (String) -> Unit,
    onConnect: () -> Unit,
    onCancelConnect: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val focusManager = LocalFocusManager.current
    val codeFocusRequester = remember { FocusRequester() }
    var showManualAddress by remember { mutableStateOf(false) }

    val isConnecting = state.connectionState == PcMonitorConnectionState.CONNECTING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Step 1 with helper ZIP export button
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StepBadge("1", badgeBg, accentColor)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Save the Windows helper",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Unzip on Windows 10/11 & run Start-PC-Monitor.bat",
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
                            .testTag("pc_monitor_save_helper_btn")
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
            }
        }

        SetupStepCard("2", "Connect", "Same Wi-Fi or USB tether (allow Private firewall)", badgeBg, accentColor)
        SetupStepCard("3", "Enter pairing code", "Shown in the Windows helper window", badgeBg, accentColor)

        // Discovered PCs or manual IP fallback
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.isDiscovering) "Scanning local network…" else "Computers on network",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onScanNetwork,
                        enabled = !state.isDiscovering && !isConnecting,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("pc_monitor_rescan_btn")
                    ) {
                        Text(if (state.isDiscovering) "Scanning…" else "Scan")
                    }
                }

                if (state.isDiscovering) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (state.discoveredPcs.isEmpty() && !state.isDiscovering) {
                    Text(
                        text = "No helper found yet. Start Start-PC-Monitor.bat on your PC, or enter its IP manually.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                } else {
                    state.discoveredPcs.forEach { pc ->
                        val selected = state.hostInput == pc.host && state.portInput == pc.port.toString()
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) badgeBg else palette.background,
                            border = BorderStroke(1.dp, if (selected) accentColor else palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = !isConnecting) { onSelectPc(pc) }
                                .testTag("pc_monitor_pc_${pc.host}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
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
                                        text = "${pc.host}:${pc.port}",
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

                TextButton(
                    onClick = { showManualAddress = !showManualAddress },
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("pc_monitor_toggle_manual_btn")
                ) {
                    Text(
                        text = if (showManualAddress || state.hostInput.isNotBlank()) "Edit IP & port" else "Enter IP address manually"
                    )
                }

                if (showManualAddress || state.hostInput.isNotBlank()) {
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
                                .testTag("pc_monitor_host_input")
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
                                .testTag("pc_monitor_port_input")
                        )
                    }
                }
            }
        }

        // 6-digit pairing code dash card (tap anywhere to enter digits)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !isConnecting) { codeFocusRequester.requestFocus() }
                .testTag("pc_monitor_code_card")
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
                        .testTag("pc_monitor_code_input")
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
                .testTag("pc_monitor_connect_btn")
        ) {
            Text(
                text = if (isConnecting) "Cancel" else "Connect",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun StepBadge(number: String, badgeBg: Color, accentColor: Color) {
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

@Composable
private fun SetupStepCard(
    step: String,
    title: String,
    subtitle: String,
    badgeBg: Color,
    accentColor: Color
) {
    val palette = LocalDroidHubColors.current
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
            StepBadge(step, badgeBg, accentColor)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
    }
}
