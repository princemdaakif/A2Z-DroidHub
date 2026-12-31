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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R

@Composable
fun PcKeyboardMouseScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PcHidViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val forceDark = state.isConnected && (state.activeSubScreen == null || state.activeSubScreen == PcHidSubScreen.SETTINGS)
    val colors = rememberPcHidColors(forceDarkRemote = forceDark)
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showFavoritesSheet by remember { mutableStateOf(false) }
    var favoritesEditMode by remember { mutableStateOf(false) }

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

    val scanPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (viewModel.hasScanPermission() && viewModel.hasConnectPermission()) {
            viewModel.startNearbyPcScan()
        } else {
            viewModel.showInfo("Allow nearby scan permission to find PCs from this phone.")
        }
    }

    val advertiseLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runCatching {
                val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                    putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                }
                viewModel.onDiscoverableStarted(300)
                discoverableLauncher.launch(intent)
                val name = state.localDeviceName.ifBlank { "this phone" }
                viewModel.showInfo("Visible for 5 min as \"$name\". Add it on your PC.")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureStarted()
    }

    // Keep screen on while connecting (prevents dropped multi-phone handshakes) or when enabled while connected.
    val shouldKeepScreenOn = (state.isConnected && state.settings.keepScreenOn) || state.isConnectingAny
    DisposableEffect(view, shouldKeepScreenOn) {
        val previous = view.keepScreenOn
        view.keepScreenOn = shouldKeepScreenOn
        onDispose {
            view.keepScreenOn = previous
        }
    }

    // Always release every pressed key/modifier/mouse button when leaving or stopping.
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

    val activeSub = state.activeSubScreen
    val showingSwarm = activeSub == PcHidSubScreen.SWARM || (!state.isConnected && state.swarmOpenStandalone)
    val showingBtLog = activeSub == PcHidSubScreen.BT_LOG

    val sharePcLauncherScript: () -> Unit = {
        val shareIntent = PcReceiverScript.buildShareIntent(context)
        if (shareIntent != null) {
            runCatching {
                context.startActivity(Intent.createChooser(shareIntent, "Send PC Receiver file"))
            }.onFailure {
                viewModel.showInfo("Couldn't open Share menu.")
            }
        } else {
            viewModel.showInfo("Couldn't prepare Start_DroidHub_PC.cmd.")
        }
    }

    BackHandler(enabled = state.isConnected || state.swarmOpenStandalone || showingBtLog) {
        if (showingBtLog) {
            viewModel.navigateSubScreenBack()
        } else if (!state.isConnected && state.swarmOpenStandalone) {
            viewModel.closeSwarmStandalone()
        } else if (!viewModel.navigateSubScreenBack()) {
            viewModel.disconnect()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding(),
        containerColor = colors.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            when {
                showingBtLog -> PcHidSubScreenHeader(
                    title = PcHidSubScreen.BT_LOG.title,
                    colors = colors,
                    onBack = { viewModel.navigateSubScreenBack() }
                )
                showingSwarm -> PcHidSubScreenHeader(
                    title = PcHidSubScreen.SWARM.title,
                    colors = colors,
                    onBack = {
                        if (!state.isConnected && state.swarmOpenStandalone) {
                            viewModel.closeSwarmStandalone()
                        } else {
                            viewModel.navigateSubScreenBack()
                        }
                    }
                )
                !state.isConnected -> PcHidConnectHeader(
                    colors = colors,
                    onBack = {
                        viewModel.releaseAllInputs()
                        onBack()
                    },
                    onRefresh = viewModel::refreshDevices
                )
                activeSub == PcHidSubScreen.SETTINGS -> PcHidDeviceSettingsHeader(
                    colors = colors,
                    onBack = { viewModel.navigateSubScreenBack() },
                    onDone = { viewModel.navigateSubScreenBack() }
                )
                activeSub != null -> PcHidSubScreenHeader(
                    title = activeSub.title,
                    colors = colors,
                    onBack = { viewModel.navigateSubScreenBack() }
                )
                else -> {
                    val statusText = when (state.connectedTransport) {
                        PcConnectionMode.WIFI -> state.lanLatencyMs?.let { "Connected (Wi-Fi Ultra · $it ms)" } ?: "Connected (Wi-Fi Ultra)"
                        PcConnectionMode.BLUETOOTH -> "Connected (Bluetooth)"
                        null -> "Connected"
                    }
                    PcHidConnectedHeader(
                        computerName = state.connectedName ?: stringResource(R.string.title_pc_keyboard_mouse),
                        colors = colors,
                        statusLabel = statusText,
                        onBack = { viewModel.disconnect() },
                        onDisconnect = { viewModel.disconnect() },
                        onOpenSettings = { viewModel.openSubScreen(PcHidSubScreen.SETTINGS) },
                        onOpenMore = { viewModel.openSubScreen(PcHidSubScreen.MORE_OPTIONS) }
                    )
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
            val containerMaxWidth = if (state.isConnected && activeSub == null) 680.dp else 600.dp

            AnimatedContent(
                targetState = Triple(state.isConnected, if (showingSwarm) PcHidSubScreen.SWARM else activeSub, state.activeTab),
                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(110)) },
                label = "pc_hid_screen_router",
                modifier = Modifier
                    .widthIn(max = containerMaxWidth)
                    .fillMaxSize()
            ) { (connected, sub, tab) ->
                when {
                    sub == PcHidSubScreen.BT_LOG -> BluetoothLogAndDiagnosticsScreen(
                        state = state,
                        colors = colors,
                        onClearLogs = viewModel::clearBtLogs
                    )

                    sub == PcHidSubScreen.SWARM -> PcSwarmControllerScreen(
                        state = state,
                        colors = colors,
                        onRefreshSwarm = viewModel::refreshSwarm,
                        onTogglePauseAll = viewModel::toggleSwarmPauseAll,
                        onToggleDevicePause = viewModel::toggleSwarmDevicePause,
                        onKickDevice = viewModel::kickSwarmDevice,
                        onSyncAction = viewModel::sendSwarmSyncAction,
                        onSyncPulse = { viewModel.sendSwarmSyncPulseOnly("Sync ping") },
                        onGoToWifiConnect = {
                            viewModel.closeSwarmStandalone()
                            viewModel.selectConnectionMode(PcConnectionMode.WIFI)
                            if (connected) {
                                viewModel.navigateSubScreenBack()
                            }
                        },
                        onSharePcScript = sharePcLauncherScript
                    )

                    !connected -> PcConnectScreenContent(
                        state = state,
                        colors = colors,
                        onSelectConnectionMode = viewModel::selectConnectionMode,
                        onSharePcScript = sharePcLauncherScript,
                        onToggleLanSetupSteps = viewModel::toggleLanSetupSteps,
                        onScanLanPcs = viewModel::scanLanPcs,
                        onSelectLanPc = viewModel::selectLanPc,
                        onRemoveSavedLanPc = viewModel::removeSavedLanPc,
                        onLanHostChange = viewModel::updateLanHost,
                        onLanPinChange = viewModel::updateLanPin,
                        onConnectLan = { viewModel.connectLan() },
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
                                    viewModel.onDiscoverableStarted(300)
                                    discoverableLauncher.launch(intent)
                                    val name = state.localDeviceName.ifBlank { "this phone" }
                                    viewModel.showInfo("Visible for 5 min as \"$name\". Add it on your PC.")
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
                        onRunFixAndRepair = {
                            val removed = viewModel.runFixAndRepair(null)
                            if (!removed) {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                }
                            }
                        },
                        onStartNearbyScan = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                if (!viewModel.hasScanPermission() || !viewModel.hasConnectPermission()) {
                                    scanPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.BLUETOOTH_SCAN,
                                            Manifest.permission.BLUETOOTH_CONNECT
                                        )
                                    )
                                } else {
                                    viewModel.startNearbyPcScan()
                                }
                            } else if (!viewModel.hasScanPermission()) {
                                scanPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                            } else {
                                viewModel.startNearbyPcScan()
                            }
                        },
                        onPairNearbyPc = viewModel::pairNearbyPc,
                        onDismissExternalWarning = viewModel::dismissExternalSettingsWarning,
                        onOpenBtLogs = viewModel::openBtLogs,
                        onConnectPc = viewModel::connectTo,
                        onOpenSwarm = viewModel::openSwarmStandalone,
                        onScanQrPayload = viewModel::connectFromQrPayload,
                        onShowInfo = viewModel::showInfo
                    )

                    sub == PcHidSubScreen.MORE_OPTIONS -> MoreOptionsScreen(
                        hasGyroscope = state.hasGyroscope,
                        colors = colors,
                        onOpenSubScreen = viewModel::openSubScreen,
                        onOpenShortcutsTab = { viewModel.selectTab(HidControlTab.KEYBOARD) }
                    )

                    sub == PcHidSubScreen.NUMBER_PAD -> NumberPadScreen(
                        numLockState = state.numLockState,
                        vibrate = state.settings.vibrateOnTap,
                        colors = colors,
                        onPressKey = viewModel::pressKey,
                        onReleaseKey = viewModel::releaseKey,
                        onTapKey = { viewModel.tapKey(it) }
                    )

                    sub == PcHidSubScreen.SEND_TEXT -> SendTextScreen(
                        state = state,
                        colors = colors,
                        onSendText = viewModel::sendUsText,
                        onCancelSend = viewModel::cancelSendingText,
                        onTogglePressEnter = { enabled ->
                            viewModel.updateSettings { it.copy(pressEnterAfterSending = enabled) }
                        }
                    )

                    sub == PcHidSubScreen.PRESENTATION -> PresentationScreen(
                        state = state,
                        colors = colors,
                        onTapKey = { viewModel.tapKey(it) },
                        onToggleTimer = viewModel::togglePresentationTimer,
                        onResetTimer = viewModel::resetPresentationTimer,
                        onMovePointer = viewModel::moveMouseScaled,
                        onMotionEnd = viewModel::resetMotionAccumulators
                    )

                    sub == PcHidSubScreen.AIR_MOUSE -> AirMouseScreen(
                        vibrate = state.settings.vibrateOnTap,
                        colors = colors,
                        onMovePointer = viewModel::moveMouseScaled,
                        onScrollSmooth = viewModel::scrollMouseSmooth,
                        onMotionEnd = viewModel::resetMotionAccumulators,
                        onLeftClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_LEFT) },
                        onRightClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_RIGHT) }
                    )

                    sub == PcHidSubScreen.LOCK_SLEEP -> LockOrSleepScreen(
                        colors = colors,
                        vibrate = state.settings.vibrateOnTap,
                        onTapShortcut = viewModel::tapShortcut,
                        onConfirmSleep = viewModel::triggerSleepSequence
                    )

                    sub == PcHidSubScreen.MY_BUTTONS -> MyButtonsScreen(
                        buttons = state.customButtons,
                        vibrate = state.settings.vibrateOnTap,
                        colors = colors,
                        onTriggerButton = viewModel::triggerCustomButton,
                        onSaveButton = viewModel::addOrUpdateCustomButton,
                        onDeleteButton = viewModel::deleteCustomButton
                    )

                    sub == PcHidSubScreen.SETTINGS -> {
                        val transportLabel = when (state.connectedTransport) {
                            PcConnectionMode.WIFI -> state.lanLatencyMs?.let { "Connected (Wi-Fi Ultra · $it ms)" } ?: "Connected (Wi-Fi Ultra)"
                            PcConnectionMode.BLUETOOTH -> "Connected (Bluetooth)"
                            null -> "Disconnected"
                        }
                        PcHidDeviceSettingsScreen(
                            deviceName = state.connectedName ?: "PC Device",
                            transportLabel = transportLabel,
                            settings = state.settings,
                            favoriteApps = state.favoriteApps,
                            colors = colors,
                            onUpdateSettings = viewModel::updateSettings,
                            onOpenFavoriteAppsManager = {
                                favoritesEditMode = true
                                showFavoritesSheet = true
                            },
                            onResetSizeAndSensitivity = viewModel::resetSizeAndSensitivityToDefaults,
                            onFactoryResetAll = viewModel::factoryResetAllSettings
                        )
                    }

                    else -> PcHidMainRemoteScreen(
                        state = state,
                        colors = colors,
                        onLaunchFavorite = viewModel::launchFavoriteApp,
                        onOpenAddFavorite = {
                            favoritesEditMode = false
                            showFavoritesSheet = true
                        },
                        onOpenEditFavorites = {
                            favoritesEditMode = true
                            showFavoritesSheet = true
                        },
                        onPressKey = viewModel::pressKey,
                        onReleaseKey = viewModel::releaseKey,
                        onTapKey = { viewModel.tapKey(it) },
                        onToggleModifier = viewModel::toggleModifier,
                        onTapShortcut = viewModel::tapShortcut,
                        onTapMedia = viewModel::tapMedia,
                        onSendImeText = viewModel::sendImeText,
                        onMoveScaled = viewModel::moveMouseScaled,
                        onMotionEnd = viewModel::resetMotionAccumulators,
                        onScrollSmooth = viewModel::scrollMouseSmooth,
                        onScrollStep = { step ->
                            val directed = if (state.settings.naturalScrolling) step else -step
                            viewModel.scrollMouse(directed)
                        },
                        onZoomWheel = viewModel::zoomWheel,
                        onLeftClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_LEFT) },
                        onRightClick = { viewModel.clickMouse(HidReportDescriptor.MOUSE_RIGHT) },
                        onMouseButtonDown = { mask -> viewModel.setMouseButton(mask, true) },
                        onMouseButtonUp = { mask -> viewModel.setMouseButton(mask, false) }
                    )
                }
            }
        }
    }

    if (showFavoritesSheet) {
        FavoriteAppsManagerSheet(
            pinnedApps = state.favoriteApps,
            colors = rememberPcHidColors(forceDarkRemote = true),
            initialModeEdit = favoritesEditMode,
            onDismiss = { showFavoritesSheet = false },
            onSaveApp = viewModel::saveFavoriteApp,
            onRemoveApp = viewModel::removeFavoriteApp,
            onMoveApp = viewModel::moveFavoriteApp
        )
    }
}
