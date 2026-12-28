package com.example.feature.tools.pchid

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

@Composable
fun PcKeyboardMouseScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PcHidViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalDroidHubColors.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDevices()
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshDevices()
    }

    val advertiseLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                }
                discoverableLauncher.launch(intent)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureStarted()
    }

    // Release all keys/buttons whenever leaving the screen or moving to background.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.refreshDevices()
                Lifecycle.Event.ON_STOP -> viewModel.releaseAllInputs()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.releaseAllInputs()
        }
    }

    LaunchedEffect(state.errorMessage, state.infoMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler(enabled = state.isConnected) {
        viewModel.disconnect()
    }

    val accentColor = if (palette.isDark) palette.navSelected else palette.heroCard
    val primaryBtnText = if (palette.isDark) palette.background else Color.White
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
        containerColor = palette.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (state.isConnected) {
                            viewModel.disconnect()
                        } else {
                            viewModel.releaseAllInputs()
                            onBack()
                        }
                    },
                    modifier = Modifier.testTag("pc_hid_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = palette.textPrimary
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (state.isConnected) {
                        state.connectedName ?: stringResource(R.string.title_pc_keyboard_mouse)
                    } else {
                        stringResource(R.string.title_pc_keyboard_mouse)
                    },
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    ),
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (state.isConnected) {
                    IconButton(
                        onClick = viewModel::disconnect,
                        modifier = Modifier.testTag("pc_hid_disconnect_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = "Disconnect",
                            tint = palette.textPrimary
                        )
                    }
                } else {
                    IconButton(
                        onClick = viewModel::refreshDevices,
                        modifier = Modifier.testTag("pc_hid_refresh_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh paired computers",
                            tint = palette.textSecondary
                        )
                    }
                }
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
                transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(130)) },
                label = "pc_hid_screen_mode",
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
            ) { connected ->
                if (!connected) {
                    PcConnectContent(
                        state = state,
                        accentColor = accentColor,
                        primaryBtnText = primaryBtnText,
                        badgeBg = badgeBg,
                        onRequestPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                btPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.BLUETOOTH_CONNECT,
                                        Manifest.permission.BLUETOOTH_ADVERTISE
                                    )
                                )
                            } else {
                                viewModel.refreshDevices()
                            }
                        },
                        onMakeVisible = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !viewModel.hasAdvertisePermission()) {
                                advertiseLauncher.launch(Manifest.permission.BLUETOOTH_ADVERTISE)
                            } else {
                                runCatching {
                                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                                    }
                                    discoverableLauncher.launch(intent)
                                }
                            }
                        },
                        onEnableBluetooth = {
                            runCatching {
                                context.startActivity(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                            }
                        },
                        onOpenBluetoothSettings = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            }
                        },
                        onToggleOtherDevices = viewModel::toggleOtherDevices,
                        onToggleRepairHelp = viewModel::toggleRepairHelp,
                        onConnectPc = viewModel::connectTo
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // 3-segment pill tab bar matching pc_control_light/dark
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp)
                            ) {
                                HidControlTab.entries.forEach { tab ->
                                    val selected = state.activeTab == tab
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = if (selected) accentColor else Color.Transparent,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(22.dp))
                                            .clickable { viewModel.selectTab(tab) }
                                            .testTag("hid_tab_${tab.name.lowercase()}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = tab.label,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = if (selected) primaryBtnText else palette.textPrimary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        when (state.activeTab) {
                            HidControlTab.TOUCHPAD -> TouchpadTabContent(
                                state = state,
                                accentColor = accentColor,
                                activeKeyText = primaryBtnText,
                                onMove = viewModel::moveMouse,
                                onScroll = viewModel::scrollMouse,
                                onLeftClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_LEFT) },
                                onRightClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_RIGHT) },
                                onTapKey = { viewModel.tapKey(it) },
                                onToggleModifier = viewModel::toggleModifier
                            )
                            HidControlTab.KEYS -> FullKeysTabContent(
                                state = state,
                                accentColor = accentColor,
                                activeKeyText = primaryBtnText,
                                onTapKey = { viewModel.tapKey(it) },
                                onToggleModifier = viewModel::toggleModifier
                            )
                            HidControlTab.MEDIA -> MediaTabContent(
                                accentColor = accentColor,
                                onTapMedia = viewModel::tapMedia
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PcConnectContent(
    state: PcHidUiState,
    accentColor: Color,
    primaryBtnText: Color,
    badgeBg: Color,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Unsupported / permission / Bluetooth-off banner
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
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = state.statusDetail.ifBlank {
                            "This phone does not support Bluetooth keyboard and mouse mode."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary
                    )
                }
            }
        }

        // 3 numbered setup cards matching pc_connect_light/dark
        StepCard("1", "Turn on Bluetooth", "On phone and PC", badgeBg, accentColor)
        StepCard("2", "Stay here & pair from PC", "Remove old phone pairing first if already paired", badgeBg, accentColor)
        StepCard("3", "Start controlling", "No PC software needed", badgeBg, accentColor)

        Spacer(Modifier.height(2.dp))

        val primaryLabel = when (state.supportStatus) {
            HidSupportStatus.PERMISSION_REQUIRED -> "Allow Bluetooth"
            HidSupportStatus.BLUETOOTH_DISABLED -> "Turn on Bluetooth"
            else -> "Make phone visible"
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
                containerColor = accentColor,
                contentColor = primaryBtnText,
                disabledContainerColor = palette.borderStrong,
                disabledContentColor = palette.textMuted
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .testTag("pc_hid_visible_btn")
        ) {
            Text(
                text = primaryLabel,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        if (state.showRepairHelp) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = warnColor.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pc_hid_repair_help_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Stuck on Connecting or paired as a Phone?",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = palette.textPrimary
                    )
                    Text(
                        text = "If Windows shows a phone icon next to your phone, it paired without keyboard & mouse access:\n" +
                            "1. On PC: Remove this phone in Bluetooth settings (and Forget PC on phone).\n" +
                            "2. Keep this screen open and tap Make phone visible.\n" +
                            "3. On PC: Add Bluetooth device -> pick your phone again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenBluetoothSettings,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Phone Bluetooth settings")
                        }
                        TextButton(
                            onClick = onToggleRepairHelp,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Hide")
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Paired computers",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = palette.textPrimary
            )
            TextButton(
                onClick = onToggleRepairHelp,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Pairing fix")
            }
        }

        if (state.pairedComputers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (state.supportStatus == HidSupportStatus.PERMISSION_REQUIRED) {
                        "Allow Bluetooth permission to see your paired computers."
                    } else {
                        "No paired computers found. Tap \"Make phone visible\" and pair from your PC's Bluetooth settings."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(18.dp)
                )
            }
        } else {
            state.pairedComputers.forEach { pc ->
                PairedDeviceRow(
                    pc = pc,
                    controlsEnabled = controlsEnabled,
                    badgeBg = badgeBg,
                    accentColor = accentColor,
                    onClick = { onConnectPc(pc) }
                )
            }
        }

        if (state.otherPairedDevices.isNotEmpty()) {
            TextButton(
                onClick = onToggleOtherDevices,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    if (state.showOtherDevices) {
                        "Hide other Bluetooth devices (${state.otherPairedDevices.size})"
                    } else {
                        "Show other Bluetooth devices (${state.otherPairedDevices.size})"
                    }
                )
            }
            if (state.showOtherDevices) {
                state.otherPairedDevices.forEach { dev ->
                    PairedDeviceRow(
                        pc = dev,
                        controlsEnabled = controlsEnabled,
                        badgeBg = badgeBg,
                        accentColor = accentColor,
                        onClick = { onConnectPc(dev) }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PairedDeviceRow(
    pc: PairedPcInfo,
    controlsEnabled: Boolean,
    badgeBg: Color,
    accentColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (controlsEnabled) 1f else 0.5f)
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = controlsEnabled, onClick = onClick)
            .testTag("pc_hid_device_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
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
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = stringResource(R.string.cd_paired_pc),
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pc.name,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = when {
                        pc.isConnected -> "Connected"
                        pc.isConnecting -> "Connecting... (tap to cancel)"
                        controlsEnabled -> "Tap to connect"
                        else -> "Unavailable on this phone"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun StepCard(
    number: String,
    title: String,
    subtitle: String,
    badgeBg: Color,
    accentColor: Color
) {
    val palette = LocalDroidHubColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = accentColor
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}
