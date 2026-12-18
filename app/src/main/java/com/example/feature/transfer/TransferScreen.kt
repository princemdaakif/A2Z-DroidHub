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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.core.network.LanPermissionBanner
import com.example.core.network.LanServerControlCard
import com.example.core.network.LanServerRegistry
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.MlKitQrScannerView
import com.example.data.local.TransferHistoryEntity
import com.example.feature.dashboard.ObsidianPalette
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
 * Google Quick Share-style Transfer & Phone Clone screen:
 * - Instant visibility toggle ("Ready to receive") on Home
 * - Bidirectional nearby discovery (NSD mDNS + UDP + Wi-Fi Direct / QR)
 * - 1-tap Send, Receive, and full Phone Clone ("Copy my old phone")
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

    var enterCodeInput by remember { mutableStateOf("") }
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
    ) { uris ->
        viewModel.addDocumentUris(uris)
    }

    val pickPhotosLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        viewModel.addDocumentUris(uris)
    }

    val pickFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        viewModel.addFolderTreeUri(uri)
    }

    val importCloneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importUniversalCloneUri(uri)
    }

    LaunchedEffect(state.statusSnackbar) {
        val msg = state.statusSnackbar ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = ObsidianPalette.Background
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.flow != TransferFlowType.HOME) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianPalette.Background)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = handleBackNavigation,
                        modifier = Modifier.testTag("transfer_sub_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = ObsidianPalette.TextPrimary
                        )
                    }
                    Text(
                        text = when (state.flow) {
                            TransferFlowType.SEND -> "Send Files"
                            TransferFlowType.RECEIVE -> "Receive Files"
                            TransferFlowType.CLONE_ROLE,
                            TransferFlowType.CLONE_OLD,
                            TransferFlowType.CLONE_NEW -> "Phone Clone"
                            TransferFlowType.HELP -> stringResource(R.string.transfer_help_title)
                            TransferFlowType.WEB_RECEIVE -> "Receive from Browser"
                            TransferFlowType.RECEIVED_FROM_APPS -> "Received Files"
                            TransferFlowType.DIAGNOSTICS -> "Transfer Diagnostics"
                            TransferFlowType.SAVE_INCOMING_SHARED -> "Save Received Files"
                            TransferFlowType.HOME -> stringResource(R.string.title_transfer)
                        },
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                HorizontalDivider(color = ObsidianPalette.Border)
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
                    onDismissClone = { viewModel.dismissSavedClone() },
                    onRequestLanPerms = {
                        val missing = LanServerRegistry.missingLanPermissions(context)
                        if (missing.isNotEmpty()) lanPermLauncher.launch(missing.toTypedArray())
                    },
                    onShowSnackbar = viewModel::showStatusSnackbar
                )

                state.flow == TransferFlowType.HELP -> TransferHelpGuideScreen()

                state.flow == TransferFlowType.WEB_RECEIVE -> WebReceiveSubScreen(
                    localWifiIp = state.localWifiIp
                )

                state.flow == TransferFlowType.RECEIVED_FROM_APPS -> ReceivedFromOtherAppsSubScreen()

                state.flow == TransferFlowType.DIAGNOSTICS -> TransferDiagnosticsSubScreen(
                    transferLogDao = viewModel.transferLogDao
                )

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
                    onRequestPermissions = {
                        permLauncher.launch(viewModel.getRequiredPermissionsForCurrentFlow())
                    },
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
                    val title = when {
                        state.stage == TransferStage.Connecting -> "Connecting to ${state.connectedPeerName.ifBlank { "phone" }}…"
                        state.flow == TransferFlowType.CLONE_NEW -> "Waiting for Old Phone"
                        isReceiver -> "Ready to Receive"
                        state.flow == TransferFlowType.CLONE_OLD -> "Select Your New Phone"
                        else -> "Find Nearby Receiver"
                    }
                    val subtitle = if (isReceiver) {
                        "Show the QR code or 4-digit code below to the sender, or let them tap your phone name."
                    } else {
                        "Tap a nearby device below, scan the receiver's QR code, or enter their 4-digit code."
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
                        onEnterCode = {
                            enterCodeInput = ""
                            viewModel.toggleEnterCodeDialog(true)
                        },
                        onCreateDirectLink = { viewModel.switchToDirectOfflineLink() },
                        onShowSnackbar = viewModel::showStatusSnackbar,
                        onRequestLanPermissions = {
                            val missing = LanServerRegistry.missingLanPermissions(context)
                            if (missing.isNotEmpty()) lanPermLauncher.launch(missing.toTypedArray())
                        }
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
                            Modifier
                                .fillMaxSize()
                                .background(ObsidianPalette.Background)
                                .padding(DsSpace.xl),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                TransferPipelineStepper(
                                    activeStepIndex = 1,
                                    accent = ObsidianPalette.CatTransfer
                                )
                                Spacer(Modifier.height(8.dp))
                                CircularProgressIndicator(color = ObsidianPalette.CatTransfer)
                                Text(
                                    text = "Waiting for ${state.connectedPeerName.ifBlank { "the other phone" }} to tap Accept…",
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                if (state.pairingCode6.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ObsidianPalette.CatTransfer.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.35f))
                                    ) {
                                        Text(
                                            text = "CODE ${state.pairingCode6.chunked(2).joinToString(" ")}",
                                            color = ObsidianPalette.CatTransfer,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 1.5.sp,
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                                        )
                                    }
                                }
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

                state.stage == TransferStage.Failed -> TransferErrorScreen(
                    title = state.errorTitle ?: "Transfer stopped",
                    message = state.errorMessage ?: "Please try again.",
                    fixLabel = state.errorFixLabel,
                    onFix = handleBackNavigation
                )
            }
        }
    }

    if (showHomeRenameDialog) {
        AlertDialog(
            onDismissRequest = { showHomeRenameDialog = false },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            textContentColor = ObsidianPalette.TextSecondary,
            title = { Text(stringResource(R.string.transfer_your_phone_name), fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = homeRenameInput,
                    onValueChange = { homeRenameInput = it },
                    singleLine = true,
                    label = { Text("Device name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateFriendlyName(homeRenameInput)
                        showHomeRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    )
                ) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showHomeRenameDialog = false }) {
                    Text("Cancel", color = ObsidianPalette.TextSecondary)
                }
            }
        )
    }

    // Show Code (QR + 4-digit Pairing Code) Dialog
    if (state.showQrDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleQrDialog(false) },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            textContentColor = ObsidianPalette.TextSecondary,
            title = { Text("Transfer Pairing Code", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (state.directLinkSsid.isNotBlank()) {
                            "Scan this QR on the other phone to join ${state.directLinkSsid} directly — no Wi-Fi router needed."
                        } else {
                            "Scan this QR on the other phone or type the 4-digit pairing code below."
                        },
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    state.qrBitmap?.let { bmp ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, ObsidianPalette.Border)
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Connection QR code",
                                modifier = Modifier
                                    .padding(DsSpace.md)
                                    .size(204.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(DsSpace.md))
                    Text(
                        text = state.pairingCode6.chunked(2).joinToString(" "),
                        color = ObsidianPalette.CatTransfer,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 4.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.toggleQrDialog(false) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    )
                ) { Text("Done", fontWeight = FontWeight.Bold) }
            }
        )
    }

    // Enter 4-digit Pairing Code Dialog
    if (state.showEnterCodeDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleEnterCodeDialog(false) },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            textContentColor = ObsidianPalette.TextSecondary,
            title = { Text("Enter Pairing Code", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                    Text(
                        "Type the 4-digit code shown on the nearby receiver phone.",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = enterCodeInput,
                        onValueChange = { enterCodeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        singleLine = true,
                        label = { Text("4-digit code") },
                        modifier = Modifier.fillMaxWidth().testTag("enter_6digit_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.connectBySixDigitCode(enterCodeInput) },
                    enabled = enterCodeInput.length >= 4,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    )
                ) {
                    Text("Connect", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.toggleEnterCodeDialog(false) }) {
                    Text("Cancel", color = ObsidianPalette.TextSecondary)
                }
            }
        )
    }

    // Scan QR Camera Overlay Dialog
    if (state.showQrScanner) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleQrScanner(false) },
            containerColor = ObsidianPalette.Surface,
            titleContentColor = ObsidianPalette.TextPrimary,
            title = { Text(stringResource(R.string.transfer_scan_code), fontWeight = FontWeight.Bold) },
            text = {
                Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp))) {
                    MlKitQrScannerView(
                        onBarcodeDetected = { raw -> viewModel.connectByQrText(raw) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.toggleQrScanner(false) }) {
                    Text("Close", color = ObsidianPalette.CatTransfer, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

/**
 * Google Quick Share-style Transfer Home:
 * - Live Device Visibility & instant "Ready to receive" switch
 * - Expressive Send & Receive action tiles
 * - Full-width Phone Clone card
 * - Recent encrypted transfers
 */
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
    onDismissClone: () -> Unit,
    onRequestLanPerms: () -> Unit,
    onShowSnackbar: (String) -> Unit
) {
    val context = LocalContext.current
    var showHomeDoctorDialog by remember { mutableStateOf(false) }
    var showHomeSleepGuide by remember { mutableStateOf(false) }
    val missingLanPerms = remember(state.isQuickReceiveEnabled) {
        LanServerRegistry.missingLanPermissions(context)
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("transfer_home_list"),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        // Quick Share Visibility Status Card
        item(key = "quick_share_visibility_card") {
            val statusGradient = Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    MaterialTheme.colorScheme.surfaceContainerLow
                )
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = DsRadius.shapeLg,
                color = Color.Transparent,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (state.isQuickReceiveEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(statusGradient)
                        .padding(DsSpace.lg),
                    verticalArrangement = Arrangement.spacedBy(DsSpace.md)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NearMe,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.width(DsSpace.md))
                        Column(Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(DsRadius.shapeSm)
                                    .clickable(onClick = onEditName)
                                    .padding(vertical = 2.dp)
                            ) {
                                Text(
                                    text = state.friendlyName,
                                    style = DsType.sectionTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.width(DsSpace.xs))
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.transfer_edit_name),
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = when {
                                    state.isQuickReceiveEnabled -> "Visible to nearby DroidHub phones"
                                    state.localWifiIp.isNotBlank() -> "Wi-Fi ready · Offline & AES-256 encrypted"
                                    else -> "Offline transfer · Same Wi-Fi or Direct QR"
                                },
                                style = DsType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onOpenHelp,
                            modifier = Modifier.testTag("transfer_help_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                                contentDescription = stringResource(R.string.cd_help),
                                modifier = Modifier.size(DsIcon.size)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    // Instant Quick Share "Visible / Ready to receive" toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wifi,
                                contentDescription = null,
                                tint = if (state.isQuickReceiveEnabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = "Ready to receive nearby",
                                    style = DsType.body.copy(fontWeight = FontWeight.Medium)
                                )
                                Text(
                                    text = if (state.isQuickReceiveEnabled) "Nearby senders can tap your phone right now"
                                    else "Turn on so friends can send to you instantly",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = state.isQuickReceiveEnabled,
                            onCheckedChange = onToggleQuickReceive,
                            modifier = Modifier.testTag("quick_receive_home_switch")
                        )
                    }

                    if (missingLanPerms.isNotEmpty()) {
                        LanPermissionBanner(
                            missingPermissions = missingLanPerms,
                            onRequestPermissions = onRequestLanPerms
                        )
                    }
                    if (state.isQuickReceiveEnabled && state.quickShareWebPort > 0) {
                        LanServerControlCard(
                            serviceId = LanServerRegistry.SERVICE_QUICK_SHARE,
                            serviceLabel = "Quick Share over Wi-Fi",
                            activePort = state.quickShareWebPort,
                            qrGenerator = { url -> TransferCrypto.generateQrBitmap(url) },
                            onNotify = onShowSnackbar,
                            initiallyExpanded = false
                        )
                    }
                }
            }
        }

        // Two Expressive Quick Share Cards: Send & Receive
        item(key = "quick_share_primary_tiles") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
            ) {
                BigTransferTileButton(
                    icon = Icons.Rounded.ArrowUpward,
                    label = stringResource(R.string.transfer_send),
                    subtitle = "Photos, apps & files",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = onSend,
                    modifier = Modifier
                        .weight(1f)
                        .height(164.dp)
                        .testTag("transfer_big_send_btn")
                )
                BigTransferTileButton(
                    icon = Icons.Rounded.ArrowDownward,
                    label = stringResource(R.string.transfer_receive),
                    subtitle = "Radar, QR or PIN",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = onReceive,
                    modifier = Modifier
                        .weight(1f)
                        .height(164.dp)
                        .testTag("transfer_big_receive_btn")
                )
            }
        }

        // Phone Clone Full-Width Feature Card
        item(key = "quick_share_clone_card") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DsRadius.shapeLg)
                    .clickable(onClick = onCopyOldPhone)
                    .testTag("transfer_copy_old_phone_btn"),
                shape = DsRadius.shapeLg,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(DsSpace.lg),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(DsRadius.shapeSm)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhonelinkSetup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(Modifier.width(DsSpace.md))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                        ) {
                            Text(
                                text = "Phone Clone",
                                style = DsType.screenTitle
                            )
                            Surface(
                                shape = DsRadius.shapeSm,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "Encrypted",
                                        style = DsType.label,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(R.string.transfer_copy_old_phone_sub),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Continue interrupted Clone banner (if checkpoint exists)
        state.resumableCheckpoint?.let { cp ->
            item(key = "continue_clone_card") {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.tertiaryContainer) {
                    Text(
                        "Continue Phone Clone (${cp.completedFiles}/${cp.totalFiles} files)",
                        style = DsType.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        "Resume your interrupted transfer with ${cp.peerName} without duplicating already copied items.",
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        Button(
                            onClick = onContinueClone,
                            modifier = Modifier.weight(1f).testTag("continue_clone_btn")
                        ) { Text("Continue Clone") }
                        TextButton(onClick = onDismissClone) { Text("Dismiss") }
                    }
                }
            }
        }

        // Universal Transfer & System Integrations Card
        item(key = "universal_tools_card") {
            DsSurfaceCard {
                Text("Universal Compatibility (Any Phone or PC)", style = DsType.titleSmall)
                Text(
                    "Works with iPhone, PC, Mac, Quick Share & Easy Share — no app required on the other device.",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(DsSpace.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm), modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(
                        onClick = onOpenWebReceive,
                        modifier = Modifier.weight(1f).testTag("open_web_receive_btn")
                    ) { Text("Browser Receive") }
                    OutlinedButton(
                        onClick = onOpenReceivedApps,
                        modifier = Modifier.weight(1f).testTag("open_received_apps_btn")
                    ) { Text("Downloads") }
                }
                Spacer(Modifier.height(DsSpace.xs))
                Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { SystemShareLaunchers.openQuickShareReceive(context) },
                        modifier = Modifier.weight(1f).testTag("sys_quick_share_btn")
                    ) { Text("Quick Share") }
                    OutlinedButton(
                        onClick = { SystemShareLaunchers.openEasyShareReceive(context) },
                        modifier = Modifier.weight(1f).testTag("sys_easy_share_btn")
                    ) { Text("Easy Share") }
                }
                Spacer(Modifier.height(DsSpace.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    TextButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.fillMaxWidth().testTag("open_transfer_diagnostics_btn")
                    ) { Text("Transfer Diagnostics & Logs") }
                }
            }
        }
        if (showHomeDoctorDialog) {
            item(key = "home_doctor_dialog_host") {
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
        }
        if (showHomeSleepGuide) {
            item(key = "home_sleep_guide_host") {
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

        // Recent transfers list
        item(key = "recent_hdr") {
            DsSectionHeader(stringResource(R.string.transfer_recent))
        }

        if (recent.isEmpty()) {
            item(key = "recent_empty") {
                DsSurfaceCard {
                    Text(
                        text = stringResource(R.string.transfer_recent_empty),
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item(key = "recent_card") {
                val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
                DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                    recent.forEachIndexed { idx, entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (entry.direction.contains("SEND")) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            Column(Modifier.weight(1f)) {
                                val verb = if (entry.direction.contains("SEND")) "Sent" else "Received"
                                val kind = if (entry.mode == "PHONE_CLONE") "phone copy" else "files"
                                Text(
                                    text = "$verb ${entry.fileCount} $kind",
                                    style = DsType.body.copy(fontWeight = FontWeight.Medium)
                                )
                                Text(
                                    text = "${entry.peerName} · ${formatBytes(entry.totalBytes)} · ${fmt.format(Date(entry.timestampMs))}",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (idx < recent.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = DsSpace.lg),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigTransferTileButton(
    icon: ImageVector,
    label: String,
    subtitle: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(DsRadius.shapeLg)
            .clickable(onClick = onClick),
        shape = DsRadius.shapeLg,
        color = containerColor
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(DsSpace.lg),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(contentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(DsSpace.md))
            Text(
                text = label,
                style = DsType.screenTitle,
                color = contentColor
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = DsType.label,
                color = contentColor.copy(alpha = 0.8f),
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
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianPalette.CatApps.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "STEP 1 OF 4 · SELECT DEVICE ROLE",
                        color = ObsidianPalette.CatApps,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.7.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = "Which phone is this?",
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Move apps, photos, videos, audio, documents & contacts (.vcf) directly over encrypted local Wi-Fi.",
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }

        item {
            val oldGradient = Brush.linearGradient(
                listOf(
                    ObsidianPalette.CatApps.copy(alpha = 0.24f),
                    ObsidianPalette.Surface
                )
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOldPhone)
                    .testTag("clone_role_old_btn"),
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.42f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(oldGradient)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ObsidianPalette.CatApps.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = ObsidianPalette.CatApps,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "Old Phone (Send Data)",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Choose apps, media, documents & contacts to send to your new phone",
                            color = ObsidianPalette.TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ObsidianPalette.CatApps
                    )
                }
            }
        }

        item {
            val newGradient = Brush.linearGradient(
                listOf(
                    ObsidianPalette.CatBattery.copy(alpha = 0.24f),
                    ObsidianPalette.Surface
                )
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onNewPhone)
                    .testTag("clone_role_new_btn"),
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, ObsidianPalette.CatBattery.copy(alpha = 0.42f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(newGradient)
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(ObsidianPalette.CatBattery.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = ObsidianPalette.CatBattery,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "New Phone (Receive Data)",
                            color = ObsidianPalette.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Show a 1-scan QR code and receive everything from your old phone",
                            color = ObsidianPalette.TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = ObsidianPalette.CatBattery
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianPalette.Surface,
                border = BorderStroke(1.dp, ObsidianPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Universal Clone Archive (.zip)",
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Export Contacts (.vcf), Calendar (.ics), ${if (FlavorFeatures.isFullVersion) "SMS/Call Logs" else "Call Logs"} (.xml), and User Apps (.apk) into a standard ZIP for iPhone, PC, or backup.",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    )
                    if (universalStatus.isNotBlank()) {
                        Text(universalStatus, color = ObsidianPalette.CatTransfer, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                    if (universalBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = ObsidianPalette.CatTransfer)
                            Text("Building archive…", color = ObsidianPalette.TextSecondary, fontSize = 12.5.sp)
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onExportUniversalZip,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObsidianPalette.CatTransfer,
                                    contentColor = ObsidianPalette.Background
                                ),
                                modifier = Modifier.weight(1f).testTag("universal_clone_export_btn")
                            ) { Text("Export ZIP", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = onImportUniversalClone,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, ObsidianPalette.BorderStrong),
                                modifier = Modifier.weight(1f).testTag("universal_clone_import_btn")
                            ) { Text("Import ZIP", color = ObsidianPalette.TextPrimary) }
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
    val selectableCategories = state.cloneCategories.filter {
        FlavorFeatures.isFullVersion || it.category != CloneCategory.SMS_MMS
    }
    val allSelected = selectableCategories.isNotEmpty() && selectableCategories.all { it.selected }
    val selectedBytes = state.cloneCategories.filter { it.selected }.sumOf { it.estimatedBytes }
    val selectedCats = state.cloneCategories.count { it.selected }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "STEP 2 OF 4 · CHOOSE DATA",
                    color = ObsidianPalette.CatApps,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                )
                Text(
                    text = "Select what to migrate",
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("All", color = ObsidianPalette.TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Switch(
                    checked = allSelected,
                    onCheckedChange = onSelectEverything,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ObsidianPalette.Background,
                        checkedTrackColor = ObsidianPalette.CatApps
                    ),
                    modifier = Modifier.testTag("clone_select_everything_switch")
                )
            }
        }

        if (state.cloneMissingOptionalPerms) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                shape = RoundedCornerShape(14.dp),
                color = ObsidianPalette.CatApps.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = ObsidianPalette.CatApps
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (FlavorFeatures.isFullVersion) {
                            "Allow Contacts (.vcf), SMS & Call Logs to include them in the clone."
                        } else {
                            "Allow Contacts (.vcf) & Call Logs to include them in the clone."
                        },
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onRequestPersonalPermissions,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianPalette.CatApps,
                            contentColor = ObsidianPalette.Background
                        )
                    ) {
                        Text("Allow", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        if (state.isScanningClone) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(color = ObsidianPalette.CatApps)
                    Text(
                        "Scanning apps, photos, videos & contacts…",
                        color = ObsidianPalette.TextSecondary,
                        fontSize = 13.sp
                    )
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
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = !isLockedLite) { onToggleCategory(item.category) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) ObsidianPalette.CatApps.copy(alpha = 0.14f) else ObsidianPalette.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (selected) ObsidianPalette.CatApps.copy(alpha = 0.45f) else ObsidianPalette.Border
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (selected) ObsidianPalette.CatApps.copy(alpha = 0.22f)
                                        else ObsidianPalette.SubCard
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = cloneCategoryIcon(item.category),
                                    contentDescription = null,
                                    tint = if (selected) ObsidianPalette.CatApps else ObsidianPalette.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                val title = if (item.category == CloneCategory.CONTACTS) {
                                    "Contacts (.vcf)"
                                } else {
                                    item.category.label
                                }
                                Text(
                                    text = title,
                                    color = ObsidianPalette.TextPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isLockedLite) {
                                        "Available in Full version — requires SMS permission"
                                    } else {
                                        "${item.count} items · ${formatBytes(item.estimatedBytes)}"
                                    },
                                    color = ObsidianPalette.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Checkbox(
                                checked = selected,
                                enabled = !isLockedLite,
                                onCheckedChange = { if (!isLockedLite) onToggleCategory(item.category) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ObsidianPalette.CatApps,
                                    checkmarkColor = ObsidianPalette.Background,
                                    uncheckedColor = ObsidianPalette.TextMuted
                                )
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = ObsidianPalette.Surface,
            border = BorderStroke(1.dp, ObsidianPalette.Border)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selectedCats categories · ${formatBytes(selectedBytes)}",
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = estimateCloneDurationText(selectedBytes),
                        color = ObsidianPalette.CatBattery,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Button(
                    onClick = onStart,
                    enabled = selectedCats > 0,
                    modifier = Modifier.fillMaxWidth().height(54.dp).testTag("clone_start_btn"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatApps,
                        contentColor = ObsidianPalette.Background
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Connect to New Phone", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun TransferErrorScreen(
    title: String,
    message: String,
    fixLabel: String,
    onFix: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ObsidianPalette.Surface,
            border = BorderStroke(1.dp, ObsidianPalette.CatMedia.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(ObsidianPalette.CatMedia.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = ObsidianPalette.CatMedia,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Text(
                    title,
                    color = ObsidianPalette.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = message,
                    color = ObsidianPalette.TextSecondary,
                    fontSize = 13.5.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = onFix,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ObsidianPalette.CatTransfer,
                        contentColor = ObsidianPalette.Background
                    )
                ) {
                    Text(fixLabel, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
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
