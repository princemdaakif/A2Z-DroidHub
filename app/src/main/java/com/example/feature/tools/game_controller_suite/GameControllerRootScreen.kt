package com.example.feature.tools.game_controller_suite

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Isolated root entry composable for the PC & Smart TV 1v1 Game Controller Suite.
 * Handles orientation transitions (Auto-Landscape for Main Controller & Layout Editor,
 * Portrait for Pairing & Settings on handheld phones), safe area / cutout insets, runtime
 * permissions, and clean Back navigation returning to the main DroidHub tools list.
 */
@Composable
fun GameControllerSuiteScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GameControllerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val config = LocalConfiguration.current
    val isTablet = config.smallestScreenWidthDp >= 600
    val snackbarHostState = remember { SnackbarHostState() }
    var showQuickPairingOverlay by remember { mutableStateOf(false) }

    val btPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.scanHosts()
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.scanHosts()
    }

    // Preserve original Activity orientation on entry and restore it cleanly on exit
    val originalOrientation = remember(activity) {
        activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = originalOrientation
        }
    }

    LaunchedEffect(activity, state.currentScreen, isTablet) {
        val targetOrientation = when (state.currentScreen) {
            ControllerScreenRoute.MAIN_CONTROLLER,
            ControllerScreenRoute.LAYOUT_EDITOR -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ControllerScreenRoute.PAIRING,
            ControllerScreenRoute.SETTINGS -> {
                if (isTablet) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
        if (activity != null && activity.requestedOrientation != targetOrientation) {
            activity.requestedOrientation = targetOrientation
        }
    }

    LaunchedEffect(state.infoMessage, state.errorMessage) {
        val msg = state.errorMessage ?: state.infoMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    BackHandler {
        when {
            showQuickPairingOverlay -> showQuickPairingOverlay = false
            state.currentScreen == ControllerScreenRoute.MAIN_CONTROLLER -> onBack()
            else -> viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER)
        }
    }

    val safeInsets = WindowInsets.statusBars
        .union(WindowInsets.navigationBars)
        .union(WindowInsets.displayCutout)

    val handleSelectProtocol: (ConnectionProtocol) -> Unit = { proto ->
        if (proto == ConnectionProtocol.BLUETOOTH && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                )
            )
        } else if (proto == ConnectionProtocol.WIFI_UDP && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            btPermissionsLauncher.launch(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES))
        }
        viewModel.selectProtocol(proto)
    }

    val handleRequestBtPermissions: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                )
            )
        } else {
            viewModel.scanHosts()
        }
    }

    val handleRequestDiscoverable: () -> Unit = {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
        }
        runCatching { discoverableLauncher.launch(intent) }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(GameCtrlPalette.BgDeepNavy),
        containerColor = GameCtrlPalette.BgDeepNavy,
        contentWindowInsets = safeInsets,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            AnimatedContent(
                targetState = state.currentScreen,
                transitionSpec = {
                    fadeIn(tween(170)) togetherWith fadeOut(tween(140))
                },
                label = "game_ctrl_suite_router"
            ) { route ->
                when (route) {
                    ControllerScreenRoute.MAIN_CONTROLLER -> GameControllerMainScreen(
                        state = state,
                        onBack = onBack,
                        onOpenPairing = {
                            viewModel.scanHosts()
                            showQuickPairingOverlay = true
                        },
                        onOpenEditor = { viewModel.navigateTo(ControllerScreenRoute.LAYOUT_EDITOR) },
                        onOpenSettings = { viewModel.navigateTo(ControllerScreenRoute.SETTINGS) },
                        onReconnectTap = {
                            if (state.isConnected) {
                                viewModel.scanHosts()
                                showQuickPairingOverlay = true
                            } else {
                                viewModel.reconnectLastHost()
                            }
                        },
                        onCyclePlayerSlot = viewModel::switchLocalPlayerSlot,
                        onSelectPlatform = viewModel::setTargetPlatform,
                        onSetButtonPressed = viewModel::setButtonPressed,
                        onReplaceButtonsMask = viewModel::replaceButtonsMask,
                        onSetLeftStick = viewModel::setLeftStick,
                        onSetRightStick = viewModel::setRightStick,
                        onSetLeftTrigger = viewModel::setLeftTrigger,
                        onSetRightTrigger = viewModel::setRightTrigger,
                        onTriggerMacro = viewModel::triggerMacro,
                        onToggleTurbo = viewModel::toggleTurbo,
                        onToggleGyro = viewModel::toggleGyroAiming,
                        onToggleMouse = viewModel::toggleMouseToggle,
                        onCycleGameProfile = viewModel::cycleGameInputProfile,
                        onSelectGenrePreset = viewModel::selectGenreConsole,
                        onUtilityAction = viewModel::handleUtilityAction
                    )

                    ControllerScreenRoute.PAIRING -> GameControllerPairingScreen(
                        state = state,
                        onBack = { viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER) },
                        onOpenSettings = { viewModel.navigateTo(ControllerScreenRoute.SETTINGS) },
                        onSelectProtocol = handleSelectProtocol,
                        onScanHosts = viewModel::scanHosts,
                        onUpdateManualHost = viewModel::updateManualHost,
                        onUpdateManualPort = viewModel::updateManualPort,
                        onUpdateAdbPairingCode = viewModel::updateAdbPairingCode,
                        onUpdateAdbPairingPort = viewModel::updateAdbPairingPort,
                        onToggleAdbPairingFields = viewModel::toggleAdbPairingFields,
                        onConnectHost = viewModel::connectToHost,
                        onConnectManual = viewModel::connectManualHost,
                        onDisconnect = viewModel::disconnect,
                        onRegeneratePin = viewModel::regenerateRoomPin,
                        onJoinRoomInput = viewModel::joinRoomFromCode,
                        onToggleSplit1v1 = { enabled ->
                            viewModel.updateSettings { it.copy(local1v1InputSplit = enabled) }
                        },
                        onSaveSplitBindings = viewModel::updateSplitBindings,
                        onStartPlaying = { viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER) },
                        onRequestBluetoothPermissions = handleRequestBtPermissions,
                        onRequestDiscoverable = handleRequestDiscoverable,
                        onRepairBluetooth = { addr ->
                            viewModel.repairBluetoothHost(addr)
                            handleRequestDiscoverable()
                        },
                        onSwitchToWifi = { handleSelectProtocol(ConnectionProtocol.WIFI_UDP) },
                        onConnectOnlineRelay = viewModel::connectOnlineRelay,
                        onDisconnectOnlineRelay = viewModel::disconnectOnlineRelay,
                        onShowMessage = viewModel::showNotice
                    )

                    ControllerScreenRoute.SETTINGS -> GameControllerSettingsScreen(
                        state = state,
                        onBack = { viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER) },
                        onDone = { viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER) },
                        onUpdateSettings = viewModel::updateSettings,
                        onSelectGameProfile = viewModel::selectGameInputProfile,
                        onUpdateKeyMap = viewModel::updateKeyMapConfig,
                        onOpenLayoutEditor = { viewModel.navigateTo(ControllerScreenRoute.LAYOUT_EDITOR) },
                        onResetAll = viewModel::resetAllControllerSettings
                    )

                    ControllerScreenRoute.LAYOUT_EDITOR -> GameControllerLayoutEditorScreen(
                        state = state,
                        onDone = { viewModel.navigateTo(ControllerScreenRoute.MAIN_CONTROLLER) },
                        onCommitUpdate = viewModel::commitLayoutUpdate,
                        onSelectControl = viewModel::selectEditorControl,
                        onMoveControl = viewModel::moveControlPlacement,
                        onUpdateSelectedPlacement = viewModel::updateSelectedPlacement,
                        onMakeFillControl = viewModel::makeFillSelectedControl,
                        onMakeFillScreen = viewModel::makeFillScreenLayout,
                        onToggleControlVisibility = viewModel::toggleControlVisibility,
                        onToggleExtraHubTools = viewModel::toggleExtraHubTools,
                        onSwitchPreset = viewModel::switchPreset,
                        onCreatePreset = viewModel::createNewCustomPreset,
                        onRenamePreset = viewModel::renameActivePreset,
                        onResetPresetLayout = viewModel::resetActivePresetLayout
                    )
                }
            }

            if (showQuickPairingOverlay && state.currentScreen == ControllerScreenRoute.MAIN_CONTROLLER) {
                GameQuickPairingModalOverlay(
                    state = state,
                    onDismiss = { showQuickPairingOverlay = false },
                    onOpenFullPairing = {
                        showQuickPairingOverlay = false
                        viewModel.navigateTo(ControllerScreenRoute.PAIRING)
                    },
                    onSelectProtocol = handleSelectProtocol,
                    onScanHosts = viewModel::scanHosts,
                    onUpdateManualHost = viewModel::updateManualHost,
                    onUpdateManualPort = viewModel::updateManualPort,
                    onConnectHost = viewModel::connectToHost,
                    onConnectManual = viewModel::connectManualHost,
                    onDisconnect = viewModel::disconnect,
                    onRegeneratePin = viewModel::regenerateRoomPin,
                    onJoinRoomInput = viewModel::joinRoomFromCode,
                    onToggleSplit1v1 = { enabled ->
                        viewModel.updateSettings { it.copy(local1v1InputSplit = enabled) }
                    },
                    onRequestBluetoothPermissions = handleRequestBtPermissions,
                    onRequestDiscoverable = handleRequestDiscoverable,
                    onRepairBluetooth = { addr ->
                        viewModel.repairBluetoothHost(addr)
                        handleRequestDiscoverable()
                    },
                    onShowMessage = viewModel::showNotice
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
