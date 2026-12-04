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
import androidx.compose.material3.Checkbox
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.flavor.FlavorFeatures
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.MlKitQrScannerView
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
 * Google Quick Share-style Transfer & Phone Clone screen:
 * - Instant visibility toggle ("Ready to receive") on Home
 * - Bidirectional nearby discovery (NSD mDNS + UDP + Wi-Fi Direct / QR)
 * - 1-tap Send, Receive, and full Phone Clone ("Copy my old phone")
 */
@Composable
fun TransferScreen(
    viewModel: TransferViewModel,
    initialCloneMode: Boolean = false,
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

    LaunchedEffect(initialCloneMode) {
        if (initialCloneMode && state.flow == TransferFlowType.HOME) {
            viewModel.openCloneRoleSelection()
        } else {
            viewModel.consumeSystemSharedUrisIfAny()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.recheckReadinessAndAdvanceIfReady()
                viewModel.refreshLocalNetworkStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.recheckReadinessAndAdvanceIfReady()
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

    if (state.flow != TransferFlowType.HOME) {
        BackHandler {
            if (state.stage == TransferStage.Transferring || state.stage == TransferStage.Paused) {
                viewModel.cancelActiveTransfer()
            } else {
                viewModel.returnHome()
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.flow != TransferFlowType.HOME) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = DsSpace.sm, vertical = DsSpace.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.returnHome() }, modifier = Modifier.testTag("transfer_sub_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.cd_back))
                    }
                    Text(
                        text = when (state.flow) {
                            TransferFlowType.SEND -> "Quick Share · Send"
                            TransferFlowType.RECEIVE -> "Quick Share · Receive"
                            TransferFlowType.CLONE_ROLE,
                            TransferFlowType.CLONE_OLD,
                            TransferFlowType.CLONE_NEW -> "Phone Clone"
                            TransferFlowType.HELP -> stringResource(R.string.transfer_help_title)
                            TransferFlowType.WEB_RECEIVE -> "Receive from any device"
                            TransferFlowType.RECEIVED_FROM_APPS -> "Received from other apps"
                            TransferFlowType.DIAGNOSTICS -> "Transfer Diagnostics"
                            TransferFlowType.SAVE_INCOMING_SHARED -> "Save Received Files"
                            TransferFlowType.HOME -> stringResource(R.string.title_transfer)
                        },
                        style = DsType.screenTitle
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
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
                    onDone = viewModel::returnHome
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
                    onCancel = { viewModel.returnHome() }
                )

                state.stage == TransferStage.Selecting && state.flow == TransferFlowType.SEND -> {
                    val (selCount, selBytes) = viewModel.selectedSendSummary()
                    SendPickerScreen(
                        state = state,
                        selectedCount = selCount,
                        selectedBytes = selBytes,
                        onSelectTab = viewModel::selectSendTab,
                        onToggleItem = viewModel::togglePickerItem,
                        onToggleSelectAll = viewModel::toggleSelectAllInActiveTab,
                        onPickFromPhone = { openFilesLauncher.launch(arrayOf("*/*")) },
                        onStartSend = { viewModel.startSenderDiscoveryAndHost(isClone = false) },
                        onShareViaAnyApp = viewModel::shareSelectedViaSystemSheet
                    )
                }

                state.stage == TransferStage.Selecting && state.flow == TransferFlowType.CLONE_OLD -> {
                    CloneOldPhoneChecklistScreen(
                        state = state,
                        onToggleCategory = viewModel::toggleCloneCategory,
                        onSelectEverything = viewModel::setSelectAllCloneCategories,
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
                        state.flow == TransferFlowType.CLONE_NEW -> stringResource(R.string.transfer_waiting_for_old_phone)
                        isReceiver -> stringResource(R.string.transfer_ready_to_receive)
                        else -> "Looking for nearby phones…"
                    }
                    val subtitle = if (isReceiver) {
                        "Your phone is visible. The sender can tap your name, or you can scan their QR code."
                    } else {
                        "Tap a nearby phone below to send immediately, or share your QR code."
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
                        onCreateDirectLink = { viewModel.switchToDirectOfflineLink() }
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
                        Box(Modifier.fillMaxSize().padding(DsSpace.xl), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(DsSpace.md)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Waiting for ${state.connectedPeerName.ifBlank { "the other phone" }} to tap Accept…",
                                    style = DsType.sectionTitle,
                                    textAlign = TextAlign.Center
                                )
                                if (state.pairingCode6.isNotBlank()) {
                                    Surface(
                                        shape = DsRadius.shapeSm,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = "PIN ${state.pairingCode6.chunked(3).joinToString(" ")}",
                                            style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = DsSpace.lg, vertical = DsSpace.sm)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                state.stage == TransferStage.Transferring || state.stage == TransferStage.Paused -> {
                    val isSending = state.flow == TransferFlowType.SEND || state.flow == TransferFlowType.CLONE_OLD
                    TransferProgressRingScreen(
                        isSending = isSending,
                        isPaused = state.stage == TransferStage.Paused,
                        progress = state.progress,
                        onTogglePause = viewModel::togglePause,
                        onCancel = viewModel::cancelActiveTransfer
                    )
                }

                state.stage == TransferStage.Done -> TransferDoneScreen(
                    state = state,
                    onSendMore = viewModel::sendMore,
                    onDone = viewModel::returnHome,
                    onOpenFiles = { openDownloadsFolder(context) },
                    onInstallApk = viewModel::installReceivedApk,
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
                    onFix = { viewModel.returnHome() }
                )
            }
        }
    }

    if (showHomeRenameDialog) {
        AlertDialog(
            onDismissRequest = { showHomeRenameDialog = false },
            title = { Text(stringResource(R.string.transfer_your_phone_name)) },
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
                Button(onClick = {
                    viewModel.updateFriendlyName(homeRenameInput)
                    showHomeRenameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showHomeRenameDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Show Code (QR + 6-digit PIN) Dialog
    if (state.showQrDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleQrDialog(false) },
            title = { Text("Quick Share Code") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (state.directLinkSsid.isNotBlank()) {
                            "Scan this QR on the other phone to join ${state.directLinkSsid} directly — no Wi-Fi router needed."
                        } else {
                            "Scan this QR on the other phone or enter the 6-digit PIN below."
                        },
                        style = DsType.bodySecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(DsSpace.md))
                    state.qrBitmap?.let { bmp ->
                        Surface(
                            shape = DsRadius.shapeLg,
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
                        text = state.pairingCode6.chunked(3).joinToString(" "),
                        style = DsType.display,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.toggleQrDialog(false) }) { Text("Done") }
            }
        )
    }

    // Enter 6-digit PIN Dialog
    if (state.showEnterCodeDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleEnterCodeDialog(false) },
            title = { Text(stringResource(R.string.transfer_enter_code)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                    Text("Type the 6-digit PIN shown on the nearby phone.", style = DsType.bodySecondary)
                    OutlinedTextField(
                        value = enterCodeInput,
                        onValueChange = { enterCodeInput = it.filter { ch -> ch.isDigit() }.take(6) },
                        singleLine = true,
                        label = { Text("6-digit PIN") },
                        modifier = Modifier.fillMaxWidth().testTag("enter_6digit_input")
                    )
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.connectBySixDigitCode(enterCodeInput) }) {
                    Text("Connect")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.toggleEnterCodeDialog(false) }) { Text("Cancel") }
            }
        )
    }

    // Scan QR Camera Overlay Dialog
    if (state.showQrScanner) {
        AlertDialog(
            onDismissRequest = { viewModel.toggleQrScanner(false) },
            title = { Text(stringResource(R.string.transfer_scan_code)) },
            text = {
                Box(modifier = Modifier.fillMaxWidth().height(260.dp).clip(DsRadius.shapeLg)) {
                    MlKitQrScannerView(
                        onBarcodeDetected = { raw -> viewModel.connectByQrText(raw) },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.toggleQrScanner(false) }) { Text("Close") }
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
    onDismissClone: () -> Unit
) {
    val context = LocalContext.current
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
                TextButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.fillMaxWidth().testTag("open_transfer_diagnostics_btn")
                ) { Text("Connection Test (8 Checks) & Transfer Log") }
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
            .padding(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.md)
    ) {
        item {
            Text("Which phone is this?", style = DsType.display)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Transfer directly between two DroidHub phones, or export/import a universal cross-platform Clone ZIP (.vcf, .ics, .xml, .apk).",
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DsRadius.shapeLg)
                    .clickable(onClick = onOldPhone)
                    .testTag("clone_role_old_btn"),
                shape = DsRadius.shapeLg,
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(DsSpace.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.transfer_old_phone),
                            style = DsType.screenTitle,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.transfer_old_phone_sub),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DsRadius.shapeLg)
                    .clickable(onClick = onNewPhone)
                    .testTag("clone_role_new_btn"),
                shape = DsRadius.shapeLg,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(DsSpace.lg),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.md)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Smartphone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(36.dp)
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.transfer_new_phone),
                            style = DsType.screenTitle,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = stringResource(R.string.transfer_new_phone_sub),
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }

        item {
            DsSurfaceCard(modifier = Modifier.fillMaxWidth()) {
                Text("Universal Clone (Cross-Platform ZIP)", style = DsType.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Export Contacts (.vcf), Calendar (.ics), ${if (FlavorFeatures.isFullVersion) "SMS/Call Logs" else "Call Logs"} (.xml), and User Apps (.apk) into a standard ZIP that works with Quick Share, iPhone, PC, or any app.",
                    style = DsType.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (universalStatus.isNotBlank()) {
                    Spacer(Modifier.height(DsSpace.xs))
                    Text(universalStatus, style = DsType.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(DsSpace.sm))
                if (universalBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Text("Working...", style = DsType.bodySmall)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onExportUniversalZip,
                            modifier = Modifier.weight(1f).testTag("universal_clone_export_btn")
                        ) { Text("Export & Share") }
                        FilledTonalButton(
                            onClick = onImportUniversalClone,
                            modifier = Modifier.weight(1f).testTag("universal_clone_import_btn")
                        ) { Text("Import Clone") }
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
    onRequestPersonalPermissions: () -> Unit,
    onStart: () -> Unit
) {
    val selectableCategories = state.cloneCategories.filter {
        FlavorFeatures.isFullVersion || it.category != CloneCategory.SMS_MMS
    }
    val allSelected = selectableCategories.isNotEmpty() && selectableCategories.all { it.selected }
    val selectedBytes = state.cloneCategories.filter { it.selected }.sumOf { it.estimatedBytes }
    val selectedCats = state.cloneCategories.count { it.selected }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = DsSpace.lg, vertical = DsSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.transfer_select_everything), style = DsType.sectionTitle)
            Switch(
                checked = allSelected,
                onCheckedChange = onSelectEverything,
                modifier = Modifier.testTag("clone_select_everything_switch")
            )
        }

        if (state.cloneMissingOptionalPerms) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DsSpace.lg, vertical = DsSpace.xs),
                shape = DsRadius.shapeLg,
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(DsSpace.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.width(DsSpace.sm))
                    Text(
                        text = if (FlavorFeatures.isFullVersion) {
                            "Allow Contacts, SMS & Call Logs to include them in the clone."
                        } else {
                            "Allow Contacts & Call Logs to include them in the clone."
                        },
                        style = DsType.label,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(DsSpace.sm))
                    FilledTonalButton(onClick = onRequestPersonalPermissions) {
                        Text("Allow")
                    }
                }
            }
        }

        if (state.isScanningClone) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = DsSpace.lg, vertical = DsSpace.xs),
                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                items(state.cloneCategories, key = { it.category.name }) { item ->
                    val isLockedLite = item.category == CloneCategory.SMS_MMS && !FlavorFeatures.isFullVersion
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DsRadius.shapeLg)
                            .clickable(enabled = !isLockedLite) { onToggleCategory(item.category) },
                        shape = DsRadius.shapeLg,
                        color = if (item.selected && !isLockedLite) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(DsSpace.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(DsRadius.shapeSm)
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = cloneCategoryIcon(item.category),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            Column(Modifier.weight(1f)) {
                                Text(item.category.label, style = DsType.body.copy(fontWeight = FontWeight.Medium))
                                Text(
                                    text = if (isLockedLite) {
                                        "Available in the Full version — requires SMS permission."
                                    } else {
                                        "${item.count} items · ${formatBytes(item.estimatedBytes)}"
                                    },
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Checkbox(
                                checked = item.selected && !isLockedLite,
                                enabled = !isLockedLite,
                                onCheckedChange = { if (!isLockedLite) onToggleCategory(item.category) }
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                modifier = Modifier.padding(DsSpace.lg),
                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                Text(
                    text = "About ${formatBytes(selectedBytes)} · ${estimateCloneDurationText(selectedBytes)}",
                    style = DsType.body.copy(fontWeight = FontWeight.SemiBold)
                )
                Button(
                    onClick = onStart,
                    enabled = selectedCats > 0,
                    modifier = Modifier.fillMaxWidth().height(56.dp).testTag("clone_start_btn"),
                    shape = DsRadius.shapeLg
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(DsSpace.sm))
                    Text("Find New Phone", style = DsType.sectionTitle)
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
        modifier = Modifier.fillMaxSize().padding(DsSpace.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        DsSurfaceCard {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(56.dp).align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(DsSpace.md))
            Text(title, style = DsType.screenTitle, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(DsSpace.xs))
            Text(
                text = message,
                style = DsType.bodySecondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(DsSpace.lg))
            Button(
                onClick = onFix,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = DsRadius.shapeLg
            ) {
                Text(fixLabel, style = DsType.sectionTitle)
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
