package com.example.feature.transfer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.flavor.FlavorFeatures
import com.example.core.network.BatterySleepGuideDialog
import com.example.core.network.ConnectionDoctorDialog
import com.example.core.network.LanServerRegistry
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubSwitchRow
import com.example.core.ui.DroidHubTopBar
import com.example.core.ui.DroidHubType
import com.example.core.ui.MlKitQrScannerView
import com.example.core.ui.droidHubTokens
import com.example.data.local.TransferHistoryEntity
import com.example.feature.home.formatBytes
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Quick Share & Phone Clone flow screen using the unified A2Z DroidHub Light/Dark design system.
 */
@Composable
fun TransferScreen(
    viewModel: TransferViewModel,
    initialCloneMode: Boolean = false,
    initialMode: String = "share",
    onExitFlow: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val recent by viewModel.recentTransfers.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val t = droidHubTokens()

    var showHomeRenameDialog by remember { mutableStateOf(false) }
    var homeRenameInput by remember(state.friendlyName) { mutableStateOf(state.friendlyName) }

    val effectiveMode = if (initialCloneMode && initialMode == "share") "clone" else initialMode

    LaunchedEffect(effectiveMode) {
        viewModel.refreshStorageDestinations()
        if (state.flow == TransferFlowType.HOME) {
            when (effectiveMode) {
                "send" -> viewModel.startFlowWithReadinessCheck(TransferFlowType.SEND)
                "receive" -> viewModel.startFlowWithReadinessCheck(TransferFlowType.RECEIVE)
                "clone" -> viewModel.openCloneRoleSelection()
                "received" -> viewModel.openReceivedFromApps()
                "diagnostics" -> viewModel.openDiagnostics()
                "web" -> viewModel.openWebReceive()
                else -> viewModel.consumeSystemSharedUrisIfAny()
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.recheckReadinessAndAdvanceIfReady()
                viewModel.refreshLocalNetworkStatus()
                viewModel.refreshStorageDestinations()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        LanServerRegistry.refreshNetworkSnapshot(context)
        viewModel.recheckReadinessAndAdvanceIfReady()
    }

    val lanPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        LanServerRegistry.refreshNetworkSnapshot(context)
    }

    val cloneOptionalPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.scanCloneCategories()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.toggleQrScanner(true)
    }

    val locationResolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        viewModel.recheckReadinessAndAdvanceIfReady()
    }

    val smsRoleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.onDefaultSmsRoleChanged()
    }

    val openFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> viewModel.addDocumentUris(uris) }

    val pickPhotosLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris -> viewModel.addDocumentUris(uris) }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> viewModel.addFolderTreeUri(uri) }

    val importCloneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importUniversalCloneUri(uri) }

    LaunchedEffect(state.statusSnackbar) {
        val msg = state.statusSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
    }

    LaunchedEffect(state.stage) {
        if (state.stage == TransferStage.GettingReady && !state.readiness.permissionsGranted) {
            permLauncher.launch(viewModel.getRequiredPermissionsForCurrentFlow())
        }
    }

    val isDirectHubLaunch = onExitFlow != null && effectiveMode != "share"
    val handleBackNavigation: () -> Unit = {
        when {
            state.stage == TransferStage.Transferring || state.stage == TransferStage.Paused -> {
                viewModel.cancelActiveTransfer()
            }
            (state.flow == TransferFlowType.CLONE_OLD || state.flow == TransferFlowType.CLONE_NEW) &&
                (state.stage == TransferStage.Selecting || state.stage == TransferStage.Discovering || state.stage == TransferStage.GettingReady) -> {
                viewModel.returnHome()
                viewModel.openCloneRoleSelection()
            }
            state.flow == TransferFlowType.SEND && state.stage == TransferStage.Discovering -> {
                viewModel.startFlowWithReadinessCheck(TransferFlowType.SEND)
            }
            isDirectHubLaunch -> {
                viewModel.returnHome()
                onExitFlow?.invoke()
            }
            state.flow != TransferFlowType.HOME -> {
                viewModel.returnHome()
            }
            else -> {
                onExitFlow?.invoke()
            }
        }
    }

    if (state.flow != TransferFlowType.HOME || isDirectHubLaunch) {
        BackHandler(onBack = handleBackNavigation)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .navigationBarsPadding()
                    .imePadding()
            )
        },
        containerColor = t.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(if (state.flow == TransferFlowType.HOME) Modifier.statusBarsPadding() else Modifier)
                .navigationBarsPadding()
                .imePadding()
        ) {
            if (state.flow != TransferFlowType.HOME) {
                DroidHubTopBar(
                    title = when (state.flow) {
                        TransferFlowType.SEND -> "Send files"
                        TransferFlowType.RECEIVE -> "Receive files"
                        TransferFlowType.CLONE_ROLE,
                        TransferFlowType.CLONE_OLD,
                        TransferFlowType.CLONE_NEW -> "Phone Clone"
                        TransferFlowType.HELP -> stringResource(R.string.transfer_help_title)
                        TransferFlowType.WEB_RECEIVE -> "Receive from browser"
                        TransferFlowType.RECEIVED_FROM_APPS -> "Received files"
                        TransferFlowType.DIAGNOSTICS -> "Transfer diagnostics"
                        TransferFlowType.SAVE_INCOMING_SHARED -> "Save received files"
                        TransferFlowType.HOME -> stringResource(R.string.title_transfer)
                    },
                    onBack = handleBackNavigation,
                    backTestTag = "transfer_sub_back_btn"
                )
            }

            when {
                state.flow == TransferFlowType.HOME -> TransferHomeContent(
                    state = state,
                    recent = recent,
                    onToggleQuickReceive = viewModel::toggleQuickReceiveOnHome,
                    onEditName = {
                        homeRenameInput = state.friendlyName
                        showHomeRenameDialog = true
                    },
                    onSend = { viewModel.startFlowWithReadinessCheck(TransferFlowType.SEND) },
                    onReceive = { viewModel.startFlowWithReadinessCheck(TransferFlowType.RECEIVE) },
                    onCopyOldPhone = { viewModel.openCloneRoleSelection() },
                    onOpenHelp = { viewModel.openHelp() },
                    onOpenWebReceive = { viewModel.openWebReceive() },
                    onOpenReceivedApps = { viewModel.openReceivedFromApps() },
                    onOpenDiagnostics = { viewModel.openDiagnostics() },
                    onContinueClone = { viewModel.continueSavedClone() },
                    onDismissClone = { viewModel.dismissSavedClone() }
                )

                state.flow == TransferFlowType.HELP -> TransferHelpGuideScreen()

                state.flow == TransferFlowType.WEB_RECEIVE -> WebReceiveSubScreen(localWifiIp = state.localWifiIp)

                state.flow == TransferFlowType.RECEIVED_FROM_APPS -> ReceivedFromOtherAppsSubScreen()

                state.flow == TransferFlowType.DIAGNOSTICS -> TransferDiagnosticsSubScreen(transferLogDao = viewModel.transferLogDao)

                state.flow == TransferFlowType.SAVE_INCOMING_SHARED -> SaveIncomingSharedScreen(
                    stagedFiles = state.customPickedFiles,
                    onSaveToDownloads = viewModel::saveIncomingSharedToDownloads,
                    onSendToNearby = viewModel::forwardSharedFilesViaDroidHub,
                    onShareViaOtherApp = viewModel::shareSelectedViaSystemSheet,
                    onDone = {
                        viewModel.returnHome()
                        if (isDirectHubLaunch) onExitFlow?.invoke()
                    }
                )

                state.flow == TransferFlowType.CLONE_ROLE -> CloneRoleSelectionScreen(
                    universalBusy = state.universalCloneBusy,
                    universalStatus = state.universalCloneStatus,
                    onOldPhone = { viewModel.startFlowWithReadinessCheck(TransferFlowType.CLONE_OLD) },
                    onNewPhone = { viewModel.startFlowWithReadinessCheck(TransferFlowType.CLONE_NEW) },
                    onExportUniversalZip = { viewModel.exportUniversalClone(shareImmediately = true) },
                    onImportUniversalClone = { importCloneLauncher.launch(arrayOf("*/*")) }
                )

                state.stage == TransferStage.GettingReady -> GettingReadyCardScreen(
                    readiness = state.readiness,
                    onTurnOnWifi = { openWifiQuickPanel(context) },
                    onTurnOnLocation = {
                        requestOneTapLocationEnable(
                            context = context,
                            onLaunchResolution = { req -> locationResolutionLauncher.launch(req) },
                            onAlreadyEnabled = { viewModel.recheckReadinessAndAdvanceIfReady() }
                        )
                    },
                    onRequestPermissions = { permLauncher.launch(viewModel.getRequiredPermissionsForCurrentFlow()) },
                    onCancel = handleBackNavigation
                )

                state.stage == TransferStage.Selecting && state.flow == TransferFlowType.SEND -> {
                    val (selCount, selBytes) = viewModel.selectedSendSummary()
                    SendPickerScreen(
                        state = state,
                        selectedCount = selCount,
                        selectedBytes = selBytes,
                        onSelectTab = viewModel::selectSendTab,
                        onSearchQueryChange = viewModel::updateSendSearchQuery,
                        onSelectFilesStorage = viewModel::setActiveFilesStorage,
                        onToggleItem = viewModel::togglePickerItem,
                        onToggleSelectAll = viewModel::toggleSelectAllInActiveTab,
                        onPickFromPhone = { openFilesLauncher.launch(arrayOf("*/*")) },
                        onPickPhotos = {
                            pickPhotosLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        onPickFolder = { pickFolderLauncher.launch(null) },
                        onStartSend = { viewModel.startSenderDiscoveryAndHost(isClone = false) },
                        onShareViaAnyApp = viewModel::shareSelectedViaSystemSheet
                    )
                }

                state.stage == TransferStage.Selecting && state.flow == TransferFlowType.CLONE_OLD -> {
                    CloneOldPhoneChecklistScreen(
                        state = state,
                        onToggleCategory = viewModel::toggleCloneCategory,
                        onSelectEverything = viewModel::setSelectAllCloneCategories,
                        onSelectStorageDestination = viewModel::setStorageDestination,
                        onRequestPersonalPermissions = {
                            cloneOptionalPermLauncher.launch(viewModel.getClonePersonalDataPermissions())
                        },
                        onStart = { viewModel.startSenderDiscoveryAndHost(isClone = true) }
                    )
                }

                state.stage == TransferStage.Discovering || state.stage == TransferStage.Connecting -> {
                    val isReceiver = state.flow == TransferFlowType.RECEIVE || state.flow == TransferFlowType.CLONE_NEW
                    val isClone = state.flow == TransferFlowType.CLONE_OLD || state.flow == TransferFlowType.CLONE_NEW
                    val title = when {
                        state.stage == TransferStage.Connecting -> "Connecting to ${state.connectedPeerName.ifBlank { "phone" }}…"
                        isReceiver -> "Ready to receive"
                        else -> "Finding nearby phones"
                    }
                    val subtitle = if (isReceiver) {
                        "Keep the other phone nearby — connects automatically with no PIN."
                    } else {
                        "Tap the nearby phone below to start right away."
                    }
                    RadarDiscoveryScreen(
                        title = title,
                        subtitle = subtitle,
                        friendlyName = state.friendlyName,
                        activeTransportLabel = state.activeTransportLabel,
                        isCreatingDirectLink = state.isCreatingDirectLink,
                        isReceiver = isReceiver,
                        nearbyPeers = state.nearbyPeers,
                        showTapConnectHint = state.showTapConnectHint,
                        hasQrReady = state.qrBitmap != null,
                        qrBitmap = state.qrBitmap,
                        pairingCode = state.pairingCode6,
                        quickShareWebPort = state.quickShareWebPort,
                        storageDestination = state.storageDestination,
                        availableStorageDestinations = state.availableStorageDestinations,
                        lastSaveDirDisplay = state.lastSaveDirDisplay,
                        onSelectStorageDestination = viewModel::setStorageDestination,
                        onEditName = viewModel::updateFriendlyName,
                        onTapPeer = viewModel::tapNearbyPeer,
                        onShowCode = { viewModel.toggleQrDialog(true) },
                        onScanCode = {
                            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                PackageManager.PERMISSION_GRANTED
                            if (hasCam) viewModel.toggleQrScanner(true)
                            else cameraPermLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onEnterCode = {},
                        onCreateDirectLink = {},
                        onShowSnackbar = viewModel::showStatusSnackbar,
                        onRequestLanPermissions = {
                            val missing = LanServerRegistry.missingLanPermissions(context)
                            if (missing.isNotEmpty()) lanPermLauncher.launch(missing.toTypedArray())
                        },
                        isClone = isClone
                    )
                }

                state.stage == TransferStage.AwaitingApproval -> {
                    val offer = state.incomingOffer
                    if (offer != null) {
                        ApprovalOfferScreen(
                            offer = offer,
                            onAccept = { viewModel.respondToIncomingOffer(true) },
                            onDecline = { viewModel.respondToIncomingOffer(false) }
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize().background(t.background).padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                TransferPipelineStepper(activeStepIndex = 1, accent = t.accent)
                                CircularProgressIndicator(color = t.accent)
                                Text(
                                    text = "Connecting with ${state.connectedPeerName.ifBlank { "nearby phone" }}…",
                                    style = DroidHubType.cardTitle,
                                    color = t.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                state.stage == TransferStage.Transferring || state.stage == TransferStage.Paused -> {
                    val isSending = state.flow == TransferFlowType.SEND || state.flow == TransferFlowType.CLONE_OLD
                    val isClone = state.flow == TransferFlowType.CLONE_OLD || state.flow == TransferFlowType.CLONE_NEW
                    TransferProgressRingScreen(
                        isSending = isSending,
                        isPaused = state.stage == TransferStage.Paused,
                        isClone = isClone,
                        progress = state.progress,
                        onTogglePause = viewModel::togglePause,
                        onCancel = viewModel::cancelActiveTransfer
                    )
                }

                state.stage == TransferStage.Done -> TransferDoneScreen(
                    state = state,
                    onSendMore = viewModel::sendMore,
                    onDone = {
                        viewModel.returnHome()
                        if (isDirectHubLaunch) onExitFlow?.invoke()
                    },
                    onOpenFiles = { openDownloadsFolder(context) },
                    onInstallApk = viewModel::installReceivedApk,
                    onImportContacts = viewModel::importReceivedContactsVcf,
                    onRequestDefaultSms = {
                        viewModel.createDefaultSmsRoleIntent()?.let { smsRoleLauncher.launch(it) }
                            ?: runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                    },
                    onInstallAllApps = viewModel::installAllReceivedApps,
                    onRetryRestore = { viewModel.runCloneRestore() }
                )

                state.stage == TransferStage.Failed -> Box(
                    modifier = Modifier.fillMaxSize().background(t.background).padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    DroidHubErrorState(
                        title = state.errorTitle ?: "Transfer stopped",
                        message = state.errorMessage ?: "Please try again.",
                        retryLabel = state.errorFixLabel,
                        onRetry = handleBackNavigation
                    )
                }
            }
        }
    }

    if (showHomeRenameDialog) {
        DroidHubDialog(
            title = stringResource(R.string.transfer_your_phone_name),
            onDismissRequest = { showHomeRenameDialog = false },
            confirmLabel = "Save",
            onConfirm = {
                viewModel.updateFriendlyName(homeRenameInput)
                showHomeRenameDialog = false
            },
            dismissLabel = "Cancel"
        ) {
            OutlinedTextField(
                value = homeRenameInput,
                onValueChange = { homeRenameInput = it },
                singleLine = true,
                label = { Text("Device name") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (state.showQrDialog) {
        DroidHubDialog(
            title = "Quick QR connect",
            onDismissRequest = { viewModel.toggleQrDialog(false) },
            confirmLabel = "Done"
        ) {
            Text(
                text = "Scan this QR on the other phone to connect directly.",
                style = DroidHubType.caption,
                color = t.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            state.qrBitmap?.let { bmp ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Connection QR code",
                            modifier = Modifier.padding(14.dp).size(204.dp)
                        )
                    }
                }
            }
        }
    }

    if (state.showQrScanner) {
        DroidHubDialog(
            title = stringResource(R.string.transfer_scan_code),
            onDismissRequest = { viewModel.toggleQrScanner(false) },
            confirmLabel = "Close"
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp))) {
                MlKitQrScannerView(
                    onBarcodeDetected = { raw -> viewModel.connectByQrText(raw) },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun TransferHomeContent(
    state: TransferUiState,
    recent: List<TransferHistoryEntity>,
    onToggleQuickReceive: (Boolean) -> Unit,
    onEditName: () -> Unit,
    onSend: () -> Unit,
    onReceive: () -> Unit,
    onCopyOldPhone: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenWebReceive: () -> Unit,
    onOpenReceivedApps: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onContinueClone: () -> Unit,
    onDismissClone: () -> Unit
) {
    val context = LocalContext.current
    val t = droidHubTokens()
    var showHomeDoctorDialog by remember { mutableStateOf(false) }
    var showHomeSleepGuide by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background).testTag("transfer_home_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "quick_share_visibility_card") {
            DroidHubCard(shape = DroidHubShapes.Hero) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DroidHubIconBox(icon = Icons.Rounded.NearMe, tint = t.accent, size = 48.dp, iconSize = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEditName)
                        ) {
                            Text(
                                text = state.friendlyName,
                                style = DroidHubType.cardTitle,
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.transfer_edit_name),
                                modifier = Modifier.size(16.dp),
                                tint = t.accent
                            )
                        }
                        Text(
                            text = when {
                                state.isQuickReceiveEnabled -> "Visible to nearby DroidHub phones"
                                state.localWifiIp.isNotBlank() -> "Wi-Fi ready · Encrypted offline transfer"
                                else -> "Offline transfer · Wi-Fi or QR code"
                            },
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                    }
                    IconButton(
                        onClick = onOpenHelp,
                        modifier = Modifier.size(48.dp).testTag("transfer_help_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = stringResource(R.string.cd_help),
                            tint = t.textSecondary
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = t.divider)
                Spacer(Modifier.height(8.dp))
                DroidHubSwitchRow(
                    title = "Ready to receive nearby",
                    subtitle = if (state.isQuickReceiveEnabled) "Nearby senders can connect automatically" else "Turn on so nearby phones can send",
                    checked = state.isQuickReceiveEnabled,
                    onCheckedChange = onToggleQuickReceive,
                    icon = Icons.Rounded.Wifi,
                    iconTint = if (state.isQuickReceiveEnabled) t.success else t.textSecondary,
                    switchTestTag = "quick_receive_home_switch"
                )
            }
        }

        item(key = "quick_share_primary_tiles") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BigTransferTileButton(
                    icon = Icons.Rounded.ArrowUpward,
                    label = stringResource(R.string.transfer_send),
                    subtitle = "Photos, apps & files",
                    tint = t.accent,
                    containerColor = t.heroCard,
                    contentColor = Color.White,
                    onClick = onSend,
                    modifier = Modifier.weight(1f).height(148.dp).testTag("transfer_big_send_btn")
                )
                BigTransferTileButton(
                    icon = Icons.Rounded.ArrowDownward,
                    label = stringResource(R.string.transfer_receive),
                    subtitle = "Auto-scan nearby",
                    tint = t.success,
                    containerColor = t.card,
                    contentColor = t.textPrimary,
                    onClick = onReceive,
                    modifier = Modifier.weight(1f).height(148.dp).testTag("transfer_big_receive_btn")
                )
            }
        }

        item(key = "quick_share_clone_card") {
            DroidHubCard(
                onClick = onCopyOldPhone,
                modifier = Modifier.testTag("transfer_copy_old_phone_btn")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DroidHubIconBox(
                        icon = Icons.Rounded.PhonelinkSetup,
                        tint = if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB),
                        size = 48.dp,
                        iconSize = 24.dp
                    )
                    Column(Modifier.weight(1f)) {
                        Text("Phone Clone", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Text(
                            text = stringResource(R.string.transfer_copy_old_phone_sub),
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = t.textMuted)
                }
            }
        }

        state.resumableCheckpoint?.let { cp ->
            item(key = "continue_clone_card") {
                DroidHubCard {
                    Text(
                        text = "Continue Phone Clone (${cp.completedFiles}/${cp.totalFiles} files)",
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Resume your interrupted transfer with ${cp.peerName}.",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DroidHubPrimaryButton(
                            label = "Continue clone",
                            onClick = onContinueClone,
                            modifier = Modifier.weight(1f).testTag("continue_clone_btn")
                        )
                        DroidHubSecondaryButton(label = "Dismiss", onClick = onDismissClone)
                    }
                }
            }
        }

        item(key = "universal_tools_card") {
            DroidHubCard {
                Text("Works with any phone or PC", style = DroidHubType.cardTitle, color = t.textPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Use a browser on iPhone, PC, or Mac — no extra app needed.",
                    style = DroidHubType.caption,
                    color = t.textSecondary
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DroidHubPrimaryButton(
                        label = "Browser receive",
                        onClick = onOpenWebReceive,
                        modifier = Modifier.weight(1f).testTag("open_web_receive_btn")
                    )
                    DroidHubSecondaryButton(
                        label = "Downloads",
                        onClick = onOpenReceivedApps,
                        modifier = Modifier.weight(1f).testTag("open_received_apps_btn")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    DroidHubSecondaryButton(
                        label = "Quick Share",
                        onClick = { SystemShareLaunchers.openQuickShareReceive(context) },
                        modifier = Modifier.weight(1f).testTag("sys_quick_share_btn")
                    )
                    DroidHubSecondaryButton(
                        label = "Easy Share",
                        onClick = { SystemShareLaunchers.openEasyShareReceive(context) },
                        modifier = Modifier.weight(1f).testTag("sys_easy_share_btn")
                    )
                }
                Spacer(Modifier.height(8.dp))
                DroidHubSecondaryButton(
                    label = "Transfer diagnostics & logs",
                    onClick = onOpenDiagnostics,
                    contentColor = t.accent,
                    modifier = Modifier.fillMaxWidth().testTag("open_transfer_diagnostics_btn")
                )
            }
        }

        item(key = "recent_hdr") {
            Text(
                text = stringResource(R.string.transfer_recent),
                style = DroidHubType.sectionLabel,
                color = t.textSecondary,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        if (recent.isEmpty()) {
            item(key = "recent_empty") {
                DroidHubEmptyState(
                    icon = Icons.Rounded.NearMe,
                    title = "No transfers yet",
                    description = stringResource(R.string.transfer_recent_empty)
                )
            }
        } else {
            item(key = "recent_card") {
                val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
                DroidHubCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                    recent.forEachIndexed { idx, entry ->
                        val isSend = entry.direction.contains("SEND")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DroidHubIconBox(
                                icon = if (isSend) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                tint = if (isSend) t.accent else t.success,
                                size = 38.dp,
                                iconSize = 18.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                val verb = if (isSend) "Sent" else "Received"
                                val kind = if (entry.mode == "PHONE_CLONE") "phone copy" else "files"
                                Text("$verb ${entry.fileCount} $kind", style = DroidHubType.itemTitle, color = t.textPrimary)
                                Text(
                                    text = "${entry.peerName} · ${formatBytes(entry.totalBytes)} · ${fmt.format(Date(entry.timestampMs))}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = t.success, modifier = Modifier.size(20.dp))
                        }
                        if (idx < recent.lastIndex) HorizontalDivider(color = t.divider)
                    }
                }
            }
        }
    }

    // Dialogs hosted outside LazyColumn so scrolling never dismisses them
    if (showHomeDoctorDialog) {
        ConnectionDoctorDialog(
            serviceId = LanServerRegistry.SERVICE_QUICK_SHARE,
            serviceLabel = "Quick Share over Wi-Fi",
            activePort = state.quickShareWebPort.takeIf { it > 0 } ?: 8082,
            selectedIp = state.localWifiIp.ifBlank { null },
            onDismiss = { showHomeDoctorDialog = false },
            onOpenSleepGuide = {
                showHomeDoctorDialog = false
                showHomeSleepGuide = true
            }
        )
    }
    if (showHomeSleepGuide) {
        BatterySleepGuideDialog(
            batteryExempt = LanServerRegistry.isBatteryOptimizationExempt(context),
            onRequestIgnoreBatteryOpt = {
                runCatching { context.startActivity(LanServerRegistry.buildBatteryOptimizationIntent(context)) }
            },
            onOpenAppInfo = {
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            onDismiss = { showHomeSleepGuide = false }
        )
    }
}

@Composable
private fun BigTransferTileButton(
    icon: ImageVector,
    label: String,
    subtitle: String,
    tint: Color,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightText = contentColor == Color.White
    Surface(
        modifier = modifier
            .clip(DroidHubShapes.Hero)
            .clickable(onClick = onClick),
        shape = DroidHubShapes.Hero,
        color = containerColor
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(DroidHubShapes.IconBox)
                    .background(if (isLightText) Color.White.copy(alpha = 0.2f) else tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (isLightText) Color.White else tint, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(text = label, style = DroidHubType.cardTitle, color = contentColor)
            Text(
                text = subtitle,
                style = DroidHubType.caption,
                color = contentColor.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CloneRoleSelectionScreen(
    universalBusy: Boolean,
    universalStatus: String,
    onOldPhone: () -> Unit,
    onNewPhone: () -> Unit,
    onExportUniversalZip: () -> Unit,
    onImportUniversalClone: () -> Unit
) {
    val t = droidHubTokens()
    var showZipTools by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(t.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "clone_intro") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Phone Clone", style = DroidHubType.pageTitle.copy(fontSize = 22.sp), color = t.textPrimary)
                Text(
                    text = "Pick Old or New Phone to copy apps, photos, videos, and contacts offline.",
                    style = DroidHubType.body,
                    color = t.textSecondary
                )
            }
        }

        item(key = "clone_old_btn") {
            val purple = if (t.isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB)
            DroidHubCard(onClick = onOldPhone, modifier = Modifier.testTag("clone_role_old_btn")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    DroidHubIconBox(icon = Icons.Rounded.PhoneAndroid, tint = purple, size = 50.dp, iconSize = 26.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Old phone · Send", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Text(
                            text = "Choose apps, photos, videos & contacts to send",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = t.textMuted)
                }
            }
        }

        item(key = "clone_new_btn") {
            DroidHubCard(onClick = onNewPhone, modifier = Modifier.testTag("clone_role_new_btn")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    DroidHubIconBox(icon = Icons.Rounded.Smartphone, tint = t.success, size = 50.dp, iconSize = 26.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("New phone · Receive", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Text(
                            text = "Wait nearby and receive everything automatically",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = t.textMuted)
                }
            }
        }

        item(key = "clone_zip_backup") {
            DroidHubCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { showZipTools = !showZipTools },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Offline ZIP backup", style = DroidHubType.itemTitle, color = t.textPrimary)
                        Text("Export or import a portable backup archive", style = DroidHubType.caption, color = t.textSecondary)
                    }
                    Text(
                        text = if (showZipTools) "Hide" else "Options",
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = t.accent
                    )
                }
                if (showZipTools || universalBusy || universalStatus.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = t.divider)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Includes Contacts (.vcf), Calendar (.ics), ${if (FlavorFeatures.isFullVersion) "SMS/Call Logs" else "Call Logs"} (.xml), and User Apps (.apk).",
                        style = DroidHubType.caption,
                        color = t.textSecondary
                    )
                    if (universalStatus.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(universalStatus, style = DroidHubType.caption.copy(fontWeight = FontWeight.Medium), color = t.accent)
                    }
                    Spacer(Modifier.height(10.dp))
                    if (universalBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = t.accent)
                            Text("Building backup archive…", style = DroidHubType.caption, color = t.textSecondary)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            DroidHubPrimaryButton(
                                label = "Export ZIP",
                                onClick = onExportUniversalZip,
                                modifier = Modifier.weight(1f).testTag("universal_clone_export_btn")
                            )
                            DroidHubSecondaryButton(
                                label = "Import ZIP",
                                onClick = onImportUniversalClone,
                                modifier = Modifier.weight(1f).testTag("universal_clone_import_btn")
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CloneOldPhoneChecklistScreen(
    state: TransferUiState,
    onToggleCategory: (CloneCategory) -> Unit,
    onSelectEverything: (Boolean) -> Unit,
    onSelectStorageDestination: (StorageDestination) -> Unit,
    onRequestPersonalPermissions: () -> Unit,
    onStart: () -> Unit
) {
    val t = droidHubTokens()
    val selectableCategories = state.cloneCategories.filter {
        FlavorFeatures.isFullVersion || it.category != CloneCategory.SMS_MMS
    }
    val allSelected = selectableCategories.isNotEmpty() && selectableCategories.all { it.selected }
    val selectedBytes = state.cloneCategories.filter { it.selected }.sumOf { it.estimatedBytes }
    val selectedCats = state.cloneCategories.count { it.selected }

    Column(modifier = Modifier.fillMaxSize().background(t.background)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Select data to copy", style = DroidHubType.cardTitle, color = t.textPrimary, modifier = Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("All", style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold), color = t.textSecondary)
                Switch(
                    checked = allSelected,
                    onCheckedChange = onSelectEverything,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = t.heroCard,
                        uncheckedThumbColor = Color.White,
                        uncheckedBorderColor = Color.Transparent
                    ),
                    modifier = Modifier.testTag("clone_select_everything_switch")
                )
            }
        }

        if (state.cloneMissingOptionalPerms) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                DroidHubSetupBanner(
                    title = "Include personal items",
                    description = if (FlavorFeatures.isFullVersion) {
                        "Allow Contacts, SMS & Call Logs to copy them."
                    } else {
                        "Allow Contacts & Call Logs to copy them."
                    },
                    actionLabel = "Allow access",
                    onAction = onRequestPersonalPermissions,
                    icon = Icons.Rounded.Security,
                    accent = t.accent
                )
            }
        }

        if (state.isScanningClone) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = t.accent)
                    Text("Scanning apps, photos, videos & contacts…", style = DroidHubType.caption, color = t.textSecondary)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "clone_storage_dest") {
                    StorageDestinationPill(
                        selected = state.storageDestination,
                        available = state.availableStorageDestinations,
                        displayPath = state.lastSaveDirDisplay,
                        onSelect = onSelectStorageDestination
                    )
                }

                items(state.cloneCategories, key = { it.category.name }) { item ->
                    val isLockedLite = item.category == CloneCategory.SMS_MMS && !FlavorFeatures.isFullVersion
                    val selected = item.selected && !isLockedLite
                    DroidHubCard(
                        color = if (selected) t.accent.copy(alpha = if (t.isDark) 0.16f else 0.08f) else t.card,
                        contentPadding = PaddingValues(12.dp),
                        onClick = if (!isLockedLite) { { onToggleCategory(item.category) } } else null
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DroidHubIconBox(
                                icon = cloneCategoryIcon(item.category),
                                tint = if (selected) t.accent else t.textSecondary,
                                size = 42.dp,
                                iconSize = 20.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                val title = if (item.category == CloneCategory.CONTACTS) "Contacts (.vcf)" else item.category.label
                                Text(title, style = DroidHubType.itemTitle, color = t.textPrimary)
                                Text(
                                    text = if (isLockedLite) "Requires SMS permission (Full version)"
                                    else "${item.count} items · ${formatBytes(item.estimatedBytes)}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                            Checkbox(
                                checked = selected,
                                enabled = !isLockedLite,
                                onCheckedChange = { if (!isLockedLite) onToggleCategory(item.category) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = t.heroCard,
                                    checkmarkColor = Color.White,
                                    uncheckedColor = t.textMuted
                                )
                            )
                        }
                    }
                }
            }
        }

        Surface(modifier = Modifier.fillMaxWidth(), color = t.card) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$selectedCats selected · ${formatBytes(selectedBytes)}", style = DroidHubType.itemTitle, color = t.textPrimary)
                    Text(estimateCloneDurationText(selectedBytes), style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold), color = t.success)
                }
                DroidHubPrimaryButton(
                    label = "Find nearby phones",
                    icon = Icons.Rounded.PlayArrow,
                    enabled = selectedCats > 0,
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().testTag("clone_start_btn")
                )
            }
        }
    }
}

private fun openWifiQuickPanel(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Intent(Settings.Panel.ACTION_WIFI)
    } else {
        Intent(Settings.ACTION_WIFI_SETTINGS)
    }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private fun requestOneTapLocationEnable(
    context: Context,
    onLaunchResolution: (IntentSenderRequest) -> Unit,
    onAlreadyEnabled: () -> Unit
) {
    val fallback = {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
    runCatching {
        val locReq = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 5000L).build()
        val settingsReq = LocationSettingsRequest.Builder()
            .addLocationRequest(locReq)
            .setAlwaysShow(true)
            .build()
        LocationServices.getSettingsClient(context)
            .checkLocationSettings(settingsReq)
            .addOnSuccessListener { onAlreadyEnabled() }
            .addOnFailureListener { ex ->
                if (ex is ResolvableApiException) {
                    runCatching {
                        onLaunchResolution(IntentSenderRequest.Builder(ex.resolution).build())
                    }.onFailure { fallback() }
                } else {
                    fallback()
                }
            }
    }.onFailure { fallback() }
}

private fun openDownloadsFolder(context: Context) {
    val opened = runCatching {
        context.startActivity(
            Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)
    if (!opened) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    type = "*/*"
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }
    }
}
