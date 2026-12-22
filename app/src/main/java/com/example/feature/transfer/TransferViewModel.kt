package com.example.feature.transfer

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.flavor.FlavorFeatures
import com.example.core.flavor.PlatformBridge
import com.example.data.local.CloneCheckpointDao
import com.example.data.local.CloneSessionCheckpointEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.TransferHistoryDao
import com.example.data.local.TransferHistoryEntity
import com.example.data.local.TransferLogDao
import com.example.data.local.TransferLogEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.crypto.SecretKey
import javax.inject.Inject
import kotlin.math.ceil

enum class TransferStage {
    Idle,
    GettingReady,
    Selecting,
    Discovering,
    Connecting,
    AwaitingApproval,
    Transferring,
    Paused,
    Done,
    Failed
}

enum class TransferFlowType {
    HOME,
    SEND,
    RECEIVE,
    CLONE_ROLE,
    CLONE_OLD,
    CLONE_NEW,
    HELP,
    WEB_RECEIVE,
    RECEIVED_FROM_APPS,
    DIAGNOSTICS,
    SAVE_INCOMING_SHARED
}

@Immutable
data class ReadinessState(
    val wifiOn: Boolean = false,
    val locationOn: Boolean = true,
    val locationRequired: Boolean = false,
    val permissionsGranted: Boolean = false,
    val connectionReady: Boolean = false,
    val wifiWasOffAtStart: Boolean = false
) {
    val allReady: Boolean get() = wifiOn && (!locationRequired || locationOn) && permissionsGranted && connectionReady
}

@Immutable
data class TransferUiState(
    val flow: TransferFlowType = TransferFlowType.HOME,
    val stage: TransferStage = TransferStage.Idle,
    val readiness: ReadinessState = ReadinessState(),
    val friendlyName: String = "My phone",

    // Quick Share Home visibility toggle
    val isQuickReceiveEnabled: Boolean = false,
    val localWifiIp: String = "",
    val activeTransportLabel: String = "",
    val isCreatingDirectLink: Boolean = false,
    val connectedPeerName: String = "",

    // Send 5-tab picker
    val activeSendTab: SendPickerTab = SendPickerTab.APPS,
    val sendSearchQuery: String = "",
    val activeFilesStorage: StorageDestination = StorageDestination.INTERNAL,
    val isLoadingPicker: Boolean = false,
    val pickerItems: Map<SendPickerTab, List<PickableDeviceItem>> = emptyMap(),
    val selectedItemIds: Set<String> = emptySet(),
    val customPickedFiles: List<TransferItemDescriptor> = emptyList(),

    // Save destination (Internal Storage / SD Card)
    val storageDestination: StorageDestination = StorageDestination.INTERNAL,
    val availableStorageDestinations: List<StorageRootInfo> = emptyList(),
    val lastSaveDirDisplay: String = "Internal Storage/Download/A2Z-DroidHub",

    // Phone Clone (Old phone)
    val cloneCategories: List<CloneCategoryCount> = emptyList(),
    val isScanningClone: Boolean = false,
    val cloneMissingOptionalPerms: Boolean = false,

    // Radar / Discovery / Pairing
    val nearbyPeers: List<NearbyTransferPeer> = emptyList(),
    val pairingCode6: String = "",
    val quickShareWebPort: Int = 0,
    val qrBitmap: Bitmap? = null,
    val directLinkSsid: String = "",
    val showQrDialog: Boolean = false,
    val showEnterCodeDialog: Boolean = false,
    val showQrScanner: Boolean = false,
    val showTapConnectHint: Boolean = false,

    // Approval & Live progress
    val incomingOffer: IncomingTransferOffer? = null,
    val progress: LiveTransferProgress = LiveTransferProgress(),

    // Done & Restore
    val receivedFiles: List<File> = emptyList(),
    val receivedApkFiles: List<File> = emptyList(),
    val receivedContactsVcf: File? = null,
    val isRestoring: Boolean = false,
    val restoreResults: List<CategoryRestoreResult> = emptyList(),
    val receivedAppBundles: List<ReceivedAppBundle> = emptyList(),
    val needsDefaultSmsForRestore: Boolean = false,
    val isDefaultSmsApp: Boolean = false,

    // Plain-language error / message
    val errorTitle: String? = null,
    val errorMessage: String? = null,
    val errorFixLabel: String = "Try again",
    val statusSnackbar: String? = null,

    // Universal Transfer, Clone Checkpoint & Fallback Status
    val resumableCheckpoint: CloneSessionCheckpointEntity? = null,
    val universalCloneBusy: Boolean = false,
    val universalCloneStatus: String = "",
    val fallbackBannerMessage: String? = null
)

fun formatPlainEta(etaSeconds: Long): String {
    if (etaSeconds <= 0L) return "Almost done"
    if (etaSeconds < 60L) return "Less than a minute left"
    val mins = ceil(etaSeconds / 60.0).toLong()
    return when {
        mins == 1L -> "About 1 minute left"
        mins < 60L -> "About $mins minutes left"
        else -> {
            val hrs = mins / 60L
            val rem = mins % 60L
            if (rem == 0L) "About $hrs hour${if (hrs > 1) "s" else ""} left"
            else "About ${hrs}h ${rem}m left"
        }
    }
}

fun estimateCloneDurationText(totalBytes: Long): String {
    if (totalBytes <= 0L) return "Less than a minute"
    val estSec = (totalBytes / (14.0 * 1024 * 1024)).toLong().coerceAtLeast(10L)
    if (estSec < 60L) return "about 1 minute"
    val mins = ceil(estSec / 60.0).toLong()
    return if (mins < 60L) "about $mins minutes" else "about ${mins / 60}h ${mins % 60}m"
}

@HiltViewModel
class TransferViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val connectionManager: TransferConnectionManager,
    private val nearbyConnectionsTransport: NearbyConnectionsTransport,
    private val phoneCloneEngine: PhoneCloneEngine,
    private val universalPhoneClone: UniversalPhoneClone,
    private val transferHistoryDao: TransferHistoryDao,
    private val cloneCheckpointDao: CloneCheckpointDao,
    val transferLogDao: TransferLogDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TransferUiState())
    val uiState: StateFlow<TransferUiState> = _uiState.asStateFlow()

    val recentTransfers: StateFlow<List<TransferHistoryEntity>> = transferHistoryDao.observeAll()
        .map { it.take(5) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeSessionKey: SecretKey? = null
    private var transferJob: Job? = null
    private var hostListenerJob: Job? = null
    private var nearbyReceiveJob: Job? = null
    private var discoveryTimeoutJob: Job? = null
    private var quickReceiveHomeJob: Job? = null
    private var peerCleanupJob: Job? = null
    private var readinessWatchJob: Job? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var lastReceiveSaveDir: File? = null
    private var pendingTargetFlowAfterReady: TransferFlowType = TransferFlowType.SEND
    private var pendingSendItems: List<TransferItemDescriptor> = emptyList()
    private var pendingSendIsClone: Boolean = false

    init {
        viewModelScope.launch {
            val savedName = runCatching { preferencesRepository.settingsFlow.first().deviceFriendlyName }.getOrNull()
            val cleanModel = Build.MODEL.orEmpty().ifBlank { "My phone" }
            val defaultName = savedName?.takeIf { it.isNotBlank() } ?: cleanModel
            val (wifiIp, storageRoots) = withContext(Dispatchers.IO) {
                connectionManager.resolveLocalIpv4().orEmpty() to phoneCloneEngine.getAvailableStorageDestinations()
            }
            val defaultDisplay = storageRoots.firstOrNull()?.displayPath ?: "Internal Storage/Download/A2Z-DroidHub"
            _uiState.update {
                it.copy(
                    friendlyName = defaultName,
                    localWifiIp = wifiIp,
                    availableStorageDestinations = storageRoots,
                    lastSaveDirDisplay = defaultDisplay,
                    isDefaultSmsApp = phoneCloneEngine.isDefaultSmsApp()
                )
            }
            consumeSystemSharedUrisIfAny()
        }
        viewModelScope.launch {
            cloneCheckpointDao.observeLatestResumable().collect { cp ->
                _uiState.update { it.copy(resumableCheckpoint = cp) }
            }
        }
    }

    fun setStorageDestination(dest: StorageDestination) {
        val info = _uiState.value.availableStorageDestinations.firstOrNull { it.destination == dest }
        _uiState.update {
            it.copy(
                storageDestination = dest,
                lastSaveDirDisplay = info?.displayPath ?: if (dest == StorageDestination.SD_CARD) {
                    "SD Card/A2Z-DroidHub"
                } else {
                    "Internal Storage/Download/A2Z-DroidHub"
                }
            )
        }
    }

    fun updateSendSearchQuery(query: String) {
        _uiState.update { it.copy(sendSearchQuery = query) }
    }

    fun setActiveFilesStorage(dest: StorageDestination) {
        if (_uiState.value.activeFilesStorage == dest) return
        _uiState.update { it.copy(activeFilesStorage = dest, isLoadingPicker = true) }
        viewModelScope.launch {
            val files = phoneCloneEngine.loadFilesOnlyForStorage(dest)
            _uiState.update { s ->
                s.copy(
                    pickerItems = s.pickerItems + (SendPickerTab.FILES to files),
                    isLoadingPicker = false
                )
            }
        }
    }

    fun refreshStorageDestinations() {
        viewModelScope.launch(Dispatchers.IO) {
            val roots = phoneCloneEngine.getAvailableStorageDestinations()
            _uiState.update { it.copy(availableStorageDestinations = roots) }
        }
    }

    fun importReceivedContactsVcf() {
        val vcf = _uiState.value.receivedContactsVcf
        if (vcf != null && vcf.exists()) {
            val opened = SystemShareLaunchers.openFileWithSystem(context, vcf)
            if (!opened) {
                runCloneRestore()
                _uiState.update { it.copy(statusSnackbar = "Importing contacts directly into Contacts…") }
            }
        } else {
            runCloneRestore()
            _uiState.update { it.copy(statusSnackbar = "Restoring contacts into your address book…") }
        }
    }

    fun consumeSystemSharedUrisIfAny() {
        val uris = PendingQuickShareHolder.consume()
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val staged = stageContentUris(uris)
            if (staged.isNotEmpty()) {
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            flow = TransferFlowType.SAVE_INCOMING_SHARED,
                            stage = TransferStage.Idle,
                            customPickedFiles = staged,
                            selectedItemIds = emptySet()
                        )
                    }
                }
            }
        }
    }

    fun openWebReceive() {
        stopQuickReceiveHome()
        refreshLocalNetworkStatus()
        _uiState.update { it.copy(flow = TransferFlowType.WEB_RECEIVE, stage = TransferStage.Idle) }
    }

    fun openReceivedFromApps() {
        stopQuickReceiveHome()
        _uiState.update { it.copy(flow = TransferFlowType.RECEIVED_FROM_APPS, stage = TransferStage.Idle) }
    }

    fun openDiagnostics() {
        stopQuickReceiveHome()
        _uiState.update { it.copy(flow = TransferFlowType.DIAGNOSTICS, stage = TransferStage.Idle) }
    }

    fun saveIncomingSharedToDownloads() {
        val staged = _uiState.value.customPickedFiles
        if (staged.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val destDir = File(
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                "DroidHub_Received"
            ).apply { mkdirs() }
            var savedCount = 0
            for (item in staged) {
                val target = TransferNetworkUtils.makeUniqueFile(destDir, item.file.name)
                runCatching {
                    item.file.copyTo(target, overwrite = true)
                    android.media.MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
                    savedCount++
                }
            }
            logTransferEvent("Done", "SYSTEM_SHARE", "", "Saved $savedCount shared file(s) to Downloads/DroidHub_Received")
            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        flow = TransferFlowType.HOME,
                        customPickedFiles = emptyList(),
                        statusSnackbar = "Saved $savedCount file(s) to Downloads/DroidHub_Received"
                    )
                }
            }
        }
    }

    fun forwardSharedFilesViaDroidHub() {
        val staged = _uiState.value.customPickedFiles
        if (staged.isEmpty()) return
        _uiState.update { it.copy(flow = TransferFlowType.SEND) }
        startSenderDiscoveryAndHost(isClone = false, overrideItems = staged)
    }

    fun shareSelectedViaSystemSheet() {
        val state = _uiState.value
        val pickerFiles = state.pickerItems.values.flatten()
            .filter { it.id in state.selectedItemIds }
            .map { it.file }
        val allFiles = pickerFiles + state.customPickedFiles.map { it.file }
        if (allFiles.isEmpty()) {
            _uiState.update { it.copy(statusSnackbar = "Select at least one file first.") }
            return
        }
        val launched = SystemShareLaunchers.shareFilesViaSystemSheet(context, allFiles, "Send via Quick Share or any app")
        viewModelScope.launch {
            logTransferEvent(if (launched) "Done" else "Failed", "SYSTEM_SHARE", "", "Shared ${allFiles.size} file(s) via system share sheet")
        }
        if (!launched) {
            _uiState.update { it.copy(statusSnackbar = "Could not open system Share Sheet for selected files.") }
        }
    }

    fun exportUniversalClone(shareImmediately: Boolean) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    universalCloneBusy = true,
                    universalCloneStatus = "Exporting Contacts (.vcf), Calendar (.ics), ${if (FlavorFeatures.isFullVersion) "SMS/Calls" else "Call Logs"} (.xml) & APKs..."
                )
            }
            val res = runCatching { universalPhoneClone.exportUniversalCloneZip() }
            res.onSuccess { exported ->
                val smsPart = if (FlavorFeatures.isFullVersion) ", ${exported.smsCount} SMS" else ""
                val summary = "Exported ${exported.zipFile.name}: ${exported.contactsCount} contacts, ${exported.calendarCount} events, ${exported.callsCount} calls$smsPart, ${exported.apkCount} APKs."
                logTransferEvent("Done", "UNIVERSAL_CLONE", "", summary)
                _uiState.update {
                    it.copy(
                        universalCloneBusy = false,
                        universalCloneStatus = summary,
                        statusSnackbar = "Universal Clone ZIP saved to Downloads/DroidHub_Clone"
                    )
                }
                if (shareImmediately) {
                    SystemShareLaunchers.shareFilesViaSystemSheet(context, listOf(exported.zipFile), "Send Phone Clone ZIP via any app")
                }
            }.onFailure { err ->
                logTransferEvent("Failed", "UNIVERSAL_CLONE", "EXPORT_ERR", err.message ?: "Export failed")
                _uiState.update {
                    it.copy(
                        universalCloneBusy = false,
                        universalCloneStatus = "Export failed: ${err.message}"
                    )
                }
            }
        }
    }

    fun importUniversalCloneUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(universalCloneBusy = true, universalCloneStatus = "Importing clone bundle (skipping duplicates)...") }
            val res = runCatching { universalPhoneClone.importFromUri(uri) }
            res.onSuccess { report ->
                logTransferEvent("Done", "UNIVERSAL_CLONE", "", report.summaryMessage)
                _uiState.update {
                    it.copy(
                        universalCloneBusy = false,
                        universalCloneStatus = report.summaryMessage,
                        receivedApkFiles = report.extractedApkFiles,
                        statusSnackbar = report.summaryMessage
                    )
                }
            }.onFailure { err ->
                logTransferEvent("Failed", "UNIVERSAL_CLONE", "IMPORT_ERR", err.message ?: "Import failed")
                _uiState.update {
                    it.copy(
                        universalCloneBusy = false,
                        universalCloneStatus = "Import failed: ${err.message}"
                    )
                }
            }
        }
    }

    fun continueSavedClone() {
        val cp = _uiState.value.resumableCheckpoint ?: return
        val target = if (cp.role.equals("SEND", ignoreCase = true)) TransferFlowType.CLONE_OLD else TransferFlowType.CLONE_NEW
        startFlowWithReadinessCheck(target)
    }

    fun dismissSavedClone() {
        val cp = _uiState.value.resumableCheckpoint ?: return
        viewModelScope.launch { cloneCheckpointDao.delete(cp.sessionId) }
    }

    private suspend fun logTransferEvent(state: String, transport: String, errorCode: String, message: String) {
        runCatching {
            transferLogDao.insert(
                TransferLogEntity(
                    state = state,
                    transport = transport,
                    errorCode = errorCode,
                    message = message
                )
            )
        }
    }

    fun updateFriendlyName(newName: String) {
        val clean = newName.trim().take(28).ifBlank { "My phone" }
        _uiState.update { it.copy(friendlyName = clean) }
        viewModelScope.launch { preferencesRepository.setDeviceFriendlyName(clean) }
    }

    fun refreshLocalNetworkStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val ip = connectionManager.resolveLocalIpv4().orEmpty()
            _uiState.update { it.copy(localWifiIp = ip) }
        }
    }

    fun openHelp() {
        stopQuickReceiveHome()
        _uiState.update { it.copy(flow = TransferFlowType.HELP, stage = TransferStage.Idle) }
    }

    fun openCloneRoleSelection() {
        stopQuickReceiveHome()
        _uiState.update { it.copy(flow = TransferFlowType.CLONE_ROLE, stage = TransferStage.Idle) }
    }

    // ==================== Quick Share Home "Visible to Nearby" Toggle ====================

    fun toggleQuickReceiveOnHome(enable: Boolean) {
        if (!enable) {
            stopQuickReceiveHome()
            return
        }
        if (!isWifiEnabledNow()) {
            _uiState.update { it.copy(statusSnackbar = "Turn on Wi-Fi first to become visible to nearby phones.") }
            return
        }
        startQuickReceiveHomeListener()
    }

    private fun startQuickReceiveHomeListener() {
        stopQuickReceiveHome()
        connectionManager.resetControls(clearLedger = true)

        quickReceiveHomeJob = viewModelScope.launch {
            val wifiIp = withContext(Dispatchers.IO) { connectionManager.resolveLocalIpv4().orEmpty() }
            if (wifiIp.isBlank()) {
                _uiState.update {
                    it.copy(
                        isQuickReceiveEnabled = false,
                        localWifiIp = "",
                        statusSnackbar = "Connect to Wi-Fi, or tap Receive to use QR / Direct mode."
                    )
                }
                return@launch
            }

            val key = TransferCrypto.generateAes256Key().also { activeSessionKey = it }
            val pin = TransferCrypto.generateFourDigitCode()
            val server = runCatching { withContext(Dispatchers.IO) { connectionManager.openReusableServerSocket() } }.getOrNull()
            if (server == null) {
                _uiState.update { it.copy(isQuickReceiveEnabled = false, statusSnackbar = "Couldn't open receive listener.") }
                return@launch
            }
            val port = server.localPort
            val webPort = withContext(Dispatchers.IO) {
                connectionManager.startQuickShareWebBridge(
                    role = "RECEIVER",
                    friendlyName = _uiState.value.friendlyName,
                    pin = pin,
                    itemsProvider = { emptyList() },
                    saveDirProvider = { resolveSaveDirForMode("FILE_TRANSFER") }
                )
            }

            _uiState.update {
                it.copy(
                    isQuickReceiveEnabled = true,
                    localWifiIp = wifiIp,
                    pairingCode6 = pin,
                    quickShareWebPort = webPort,
                    activeTransportLabel = "Visible on Wi-Fi · $wifiIp"
                )
            }

            connectionManager.startDiscoveryBeacon(
                scope = viewModelScope,
                friendlyName = _uiState.value.friendlyName,
                role = "RECEIVER",
                hostIp = wifiIp,
                port = port,
                mode = "FILE_TRANSFER",
                pinCode6 = pin,
                base64Key = TransferCrypto.keyToBase64(key),
                ssid = "",
                passphrase = "",
                transport = "SAME_WIFI"
            )

            val result = connectionManager.hostEncryptedReceiveServer(
                server = server,
                key = key,
                defaultMode = "FILE_TRANSFER",
                saveDirResolver = { offerMode -> resolveSaveDirForMode(offerMode) },
                onAwaitApproval = { offer ->
                    val targetFlow = if (offer.mode == "PHONE_CLONE") TransferFlowType.CLONE_NEW else TransferFlowType.RECEIVE
                    val deferred = CompletableDeferred<Boolean>()
                    approvalDeferred = deferred
                    _uiState.update {
                        it.copy(
                            flow = targetFlow,
                            stage = TransferStage.AwaitingApproval,
                            incomingOffer = offer,
                            connectedPeerName = offer.senderName
                        )
                    }
                    deferred.await()
                },
                onTransferStarted = {
                    connectionManager.stopBeacons()
                    _uiState.update { it.copy(isQuickReceiveEnabled = false, stage = TransferStage.Transferring) }
                },
                onProgress = { prog ->
                    val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                    TransferForegroundService.updateProgress(
                        context,
                        "Quick Share — Receiving",
                        "Receiving ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                        pct
                    )
                    _uiState.update { it.copy(progress = prog) }
                }
            )

            TransferForegroundService.stop(context)
            _uiState.update { it.copy(isQuickReceiveEnabled = false) }
            handleReceiveResult(result, fallbackPeerName = _uiState.value.connectedPeerName.ifBlank { "Nearby phone" })
        }
    }

    private fun stopQuickReceiveHome() {
        quickReceiveHomeJob?.cancel()
        quickReceiveHomeJob = null
        if (_uiState.value.flow == TransferFlowType.HOME) {
            connectionManager.stopBeacons()
            connectionManager.closeServer()
        }
        _uiState.update { it.copy(isQuickReceiveEnabled = false, quickShareWebPort = 0) }
    }

    // ==================== Readiness Flow ====================

    fun startFlowWithReadinessCheck(targetFlow: TransferFlowType) {
        stopQuickReceiveHome()
        pendingTargetFlowAfterReady = targetFlow
        val wifiCurrentlyOn = isWifiEnabledNow()
        val locRequired = isLocationRequiredOnThisAndroid()
        val locOn = if (locRequired) isLocationEnabledNow() else true
        val permsOk = areRequiredPermissionsGranted(targetFlow)
        val connReady = TransferAutoFlowHelper.computeConnectionReady(
            permissionsGranted = permsOk,
            locationRequired = locRequired,
            locationOn = locOn
        )
        if (connReady) {
            _uiState.update {
                it.copy(
                    flow = targetFlow,
                    readiness = ReadinessState(
                        wifiOn = wifiCurrentlyOn,
                        locationOn = locOn,
                        locationRequired = locRequired,
                        permissionsGranted = true,
                        connectionReady = true,
                        wifiWasOffAtStart = !wifiCurrentlyOn
                    ),
                    errorTitle = null,
                    errorMessage = null
                )
            }
            enterTargetFlowAfterReady(targetFlow)
            return
        }
        _uiState.update {
            it.copy(
                flow = targetFlow,
                stage = TransferStage.GettingReady,
                readiness = ReadinessState(
                    wifiOn = wifiCurrentlyOn,
                    locationOn = locOn,
                    locationRequired = locRequired,
                    permissionsGranted = permsOk,
                    connectionReady = false,
                    wifiWasOffAtStart = !wifiCurrentlyOn
                ),
                errorTitle = null,
                errorMessage = null
            )
        }
        startReadinessWatcher()
    }

    fun recheckReadinessAndAdvanceIfReady() {
        val cur = _uiState.value
        if (cur.stage != TransferStage.GettingReady) return

        val wifiOn = isWifiEnabledNow()
        val locRequired = isLocationRequiredOnThisAndroid()
        val locOn = if (locRequired) isLocationEnabledNow() else true
        val permsOk = areRequiredPermissionsGranted(pendingTargetFlowAfterReady)
        val connReady = TransferAutoFlowHelper.computeConnectionReady(
            permissionsGranted = permsOk,
            locationRequired = locRequired,
            locationOn = locOn
        )

        _uiState.update {
            it.copy(
                readiness = it.readiness.copy(
                    wifiOn = wifiOn,
                    locationOn = locOn,
                    locationRequired = locRequired,
                    permissionsGranted = permsOk,
                    connectionReady = connReady
                )
            )
        }

        if (connReady) {
            stopReadinessWatcher()
            viewModelScope.launch {
                delay(120L)
                if (_uiState.value.stage == TransferStage.GettingReady) {
                    enterTargetFlowAfterReady(pendingTargetFlowAfterReady)
                }
            }
        }
    }

    private fun enterTargetFlowAfterReady(flow: TransferFlowType) {
        when (flow) {
            TransferFlowType.SEND -> {
                _uiState.update { it.copy(flow = TransferFlowType.SEND, stage = TransferStage.Selecting) }
                loadSendPickerItems()
            }
            TransferFlowType.RECEIVE -> {
                _uiState.update { it.copy(flow = TransferFlowType.RECEIVE, stage = TransferStage.Discovering) }
                startReceiverRadar(isClone = false)
            }
            TransferFlowType.CLONE_OLD -> {
                _uiState.update { it.copy(flow = TransferFlowType.CLONE_OLD, stage = TransferStage.Selecting) }
                scanCloneCategories()
            }
            TransferFlowType.CLONE_NEW -> {
                _uiState.update { it.copy(flow = TransferFlowType.CLONE_NEW, stage = TransferStage.Discovering) }
                startReceiverRadar(isClone = true)
            }
            else -> returnHome()
        }
    }

    fun getRequiredPermissionsForCurrentFlow(): Array<String> {
        val list = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
            list += Manifest.permission.POST_NOTIFICATIONS
            list += Manifest.permission.READ_MEDIA_IMAGES
            list += Manifest.permission.READ_MEDIA_VIDEO
            list += Manifest.permission.READ_MEDIA_AUDIO
        } else {
            list += Manifest.permission.ACCESS_FINE_LOCATION
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                list += Manifest.permission.READ_EXTERNAL_STORAGE
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_ADVERTISE
            list += Manifest.permission.BLUETOOTH_CONNECT
        }
        list += Manifest.permission.CAMERA

        if (pendingTargetFlowAfterReady == TransferFlowType.CLONE_OLD ||
            pendingTargetFlowAfterReady == TransferFlowType.CLONE_NEW
        ) {
            list += getClonePersonalDataPermissions()
        }
        return list.distinct().toTypedArray()
    }

    fun getClonePersonalDataPermissions(): Array<String> = PlatformBridge.clonePersonalDataPermissions

    private fun isLocationRequiredOnThisAndroid(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU

    private fun areRequiredPermissionsGranted(flow: TransferFlowType): Boolean {
        val nearbyWifiOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPerm(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            hasPerm(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val bluetoothOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            hasPerm(Manifest.permission.BLUETOOTH_SCAN) &&
                hasPerm(Manifest.permission.BLUETOOTH_ADVERTISE) &&
                hasPerm(Manifest.permission.BLUETOOTH_CONNECT)
        } else true
        // Never deadlock on Contacts/SMS during GettingReady — users can still clone media/apps or grant inside checklist!
        return nearbyWifiOk && bluetoothOk
    }

    private fun hasPerm(p: String): Boolean =
        ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED

    private fun isWifiEnabledNow(): Boolean {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        return runCatching { wm?.isWifiEnabled == true }.getOrDefault(true)
    }

    private fun isLocationEnabledNow(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { lm.isLocationEnabled }.getOrDefault(true)
        } else {
            true
        }
    }

    private fun startReadinessWatcher() {
        stopReadinessWatcher()
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val req = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    recheckReadinessAndAdvanceIfReady()
                }
            }
            wifiCallback = cb
            cm?.registerNetworkCallback(req, cb)
        }
        readinessWatchJob = viewModelScope.launch {
            while (isActive && _uiState.value.stage == TransferStage.GettingReady) {
                recheckReadinessAndAdvanceIfReady()
                delay(900L)
            }
        }
    }

    private fun stopReadinessWatcher() {
        readinessWatchJob?.cancel()
        readinessWatchJob = null
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            wifiCallback?.let { cm?.unregisterNetworkCallback(it) }
        }
        wifiCallback = null
    }

    // ==================== 5-Tab Send Picker ====================

    fun loadSendPickerItems() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPicker = true) }
            val loaded = phoneCloneEngine.loadDeviceItemsForSendPicker(_uiState.value.activeFilesStorage)
            _uiState.update { it.copy(pickerItems = loaded, isLoadingPicker = false) }
        }
    }

    fun selectSendTab(tab: SendPickerTab) {
        _uiState.update { it.copy(activeSendTab = tab) }
    }

    fun togglePickerItem(id: String) {
        _uiState.update { state ->
            val next = if (id in state.selectedItemIds) state.selectedItemIds - id else state.selectedItemIds + id
            state.copy(selectedItemIds = next)
        }
    }

    fun toggleSelectAllInActiveTab() {
        _uiState.update { state ->
            val itemsInTab = state.pickerItems[state.activeSendTab].orEmpty()
            val tabIds = itemsInTab.map { it.id }.toSet()
            val allSelected = tabIds.isNotEmpty() && tabIds.all { it in state.selectedItemIds }
            val next = if (allSelected) state.selectedItemIds - tabIds else state.selectedItemIds + tabIds
            state.copy(selectedItemIds = next)
        }
    }

    fun addDocumentUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val added = stageContentUris(uris)
            if (added.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        customPickedFiles = (it.customPickedFiles + added).distinctBy { d -> d.file.absolutePath },
                        statusSnackbar = "Added ${added.size} file${if (added.size == 1) "" else "s"}"
                    )
                }
            }
        }
    }

    fun addFolderTreeUri(treeUri: Uri?) {
        if (treeUri == null) return
        viewModelScope.launch(Dispatchers.IO) {
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return@launch
            val cacheRoot = File(context.cacheDir, "transfer_send_cache/folder_${System.currentTimeMillis()}").apply { mkdirs() }
            val added = mutableListOf<TransferItemDescriptor>()

            fun walk(parentDocId: String, relPrefix: String, depth: Int) {
                if (depth > 8 || added.size >= 400) return
                val childUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                )
                runCatching {
                    context.contentResolver.query(childUri, projection, null, null, null)?.use { c ->
                        val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                        val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (c.moveToNext() && added.size < 400) {
                            val docId = c.getString(idIdx) ?: continue
                            val rawName = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: continue
                            val safeName = rawName.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "file" }
                            val mime = c.getString(mimeIdx).orEmpty()
                            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                                walk(docId, if (relPrefix.isEmpty()) safeName else "$relPrefix/$safeName", depth + 1)
                            } else {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                val subDir = if (relPrefix.isEmpty()) cacheRoot else File(cacheRoot, relPrefix).apply { mkdirs() }
                                val dest = TransferNetworkUtils.makeUniqueFile(subDir, safeName)
                                runCatching {
                                    context.contentResolver.openInputStream(docUri)?.use { input ->
                                        FileOutputStream(dest).use { output -> input.copyTo(output) }
                                    }
                                    if (dest.exists() && dest.length() > 0L) {
                                        val cat = guessCategoryFromName(dest.name)
                                        val relPath = if (relPrefix.isEmpty()) "$cat/${dest.name}" else "$relPrefix/${dest.name}"
                                        added += TransferItemDescriptor(relPath, cat, dest)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            walk(rootDocId, "", 0)
            if (added.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        customPickedFiles = (it.customPickedFiles + added).distinctBy { d -> d.file.absolutePath },
                        statusSnackbar = "Added ${added.size} file${if (added.size == 1) "" else "s"} from folder"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusSnackbar = "Selected folder has no readable files.")
                }
            }
        }
    }

    private fun stageContentUris(uris: List<Uri>): List<TransferItemDescriptor> {
        val cacheDir = File(context.cacheDir, "transfer_send_cache").apply { mkdirs() }
        val added = mutableListOf<TransferItemDescriptor>()
        uris.forEach { uri ->
            runCatching {
                val rawName = queryDisplayName(uri) ?: "file_${System.currentTimeMillis()}"
                val dest = TransferNetworkUtils.makeUniqueFile(cacheDir, rawName)
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                if (dest.exists() && dest.length() > 0L) {
                    val cat = guessCategoryFromName(dest.name)
                    added += TransferItemDescriptor("$cat/${dest.name}", cat, dest)
                }
            }
        }
        return added
    }

    private fun guessCategoryFromName(name: String): String = when {
        name.matches(Regex(".*\\.(jpg|jpeg|png|webp|gif|heic)$", RegexOption.IGNORE_CASE)) -> "Photos"
        name.matches(Regex(".*\\.(mp4|mkv|mov|avi|webm|3gp)$", RegexOption.IGNORE_CASE)) -> "Videos"
        name.matches(Regex(".*\\.(mp3|m4a|aac|flac|wav|ogg|opus)$", RegexOption.IGNORE_CASE)) -> "Music"
        name.matches(Regex(".*\\.(apk|apks|xapk|apkm)$", RegexOption.IGNORE_CASE)) -> "Apps"
        else -> "Files"
    }

    fun selectedSendSummary(): Pair<Int, Long> {
        val state = _uiState.value
        val allPicker = state.pickerItems.values.flatten().filter { it.id in state.selectedItemIds }
        val count = allPicker.size + state.customPickedFiles.size
        val bytes = allPicker.sumOf { it.sizeBytes } + state.customPickedFiles.sumOf { it.sizeBytes }
        return count to bytes
    }

    // ==================== Phone Clone Old Phone Selection ====================

    fun scanCloneCategories() {
        viewModelScope.launch {
            val missingPersonal = !hasPerm(Manifest.permission.READ_CONTACTS) ||
                (FlavorFeatures.isFullVersion && !PlatformBridge.hasReadSmsPermission(context)) ||
                !hasPerm(Manifest.permission.READ_CALL_LOG)
            _uiState.update { it.copy(isScanningClone = true, cloneMissingOptionalPerms = missingPersonal) }
            val list = phoneCloneEngine.scanAvailableCloneData()
            _uiState.update { it.copy(cloneCategories = list, isScanningClone = false) }
        }
    }

    fun toggleCloneCategory(cat: CloneCategory) {
        if (cat == CloneCategory.SMS_MMS && !FlavorFeatures.isFullVersion) {
            _uiState.update { it.copy(statusSnackbar = "Messages backup & restore is available in the Full version.") }
            return
        }
        _uiState.update { s ->
            s.copy(cloneCategories = s.cloneCategories.map {
                if (it.category == cat) it.copy(selected = !it.selected) else it
            })
        }
    }

    fun setSelectAllCloneCategories(selectAll: Boolean) {
        _uiState.update { s ->
            s.copy(cloneCategories = s.cloneCategories.map { item ->
                if (item.category == CloneCategory.SMS_MMS && !FlavorFeatures.isFullVersion) {
                    item.copy(selected = false)
                } else {
                    item.copy(selected = selectAll)
                }
            })
        }
    }

    // ==================== Quick Share Sender Radar (Supports BOTH Push & Pull/QR!) ====================

    fun startSenderDiscoveryAndHost(
        isClone: Boolean,
        forceDirectOffline: Boolean = false,
        overrideItems: List<TransferItemDescriptor>? = null
    ) {
        transferJob?.cancel()
        hostListenerJob?.cancel()
        nearbyReceiveJob?.cancel()
        discoveryTimeoutJob?.cancel()
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        connectionManager.resetControls(clearLedger = true)

        transferJob = viewModelScope.launch {
            val items = overrideItems ?: if (isClone) {
                val chosen = _uiState.value.cloneCategories.filter { it.selected }.map { it.category }.toSet()
                phoneCloneEngine.buildClonePayload(chosen)
            } else {
                val state = _uiState.value
                val pickerDescs = state.pickerItems.values.flatten()
                    .filter { it.id in state.selectedItemIds }
                    .map { item ->
                        TransferItemDescriptor(
                            relativePath = "${item.tab.title}/${item.file.name}",
                            category = item.tab.title,
                            file = item.file,
                            sizeBytes = item.sizeBytes
                        )
                    }
                pickerDescs + state.customPickedFiles
            }

            if (items.isEmpty()) {
                _uiState.update { it.copy(statusSnackbar = "Please select at least one item to send.") }
                return@launch
            }

            pendingSendItems = items
            pendingSendIsClone = isClone

            val key = TransferCrypto.generateAes256Key().also { activeSessionKey = it }
            val pin = TransferCrypto.generateFourDigitCode()
            val mode = if (isClone) "PHONE_CLONE" else "FILE_TRANSFER"

            val server = runCatching { withContext(Dispatchers.IO) { connectionManager.openReusableServerSocket() } }.getOrNull()
            val actualPort = server?.localPort ?: 0

            _uiState.update {
                it.copy(
                    stage = TransferStage.Discovering,
                    pairingCode6 = pin,
                    quickShareWebPort = 0,
                    nearbyPeers = emptyList(),
                    isCreatingDirectLink = false,
                    fallbackBannerMessage = null,
                    activeTransportLabel = "Scanning nearby phones automatically…",
                    showQrDialog = false,
                    showEnterCodeDialog = false,
                    errorTitle = null,
                    errorMessage = null
                )
            }

            startPeerExpirationLoop()

            // 1. Start Google Nearby Connections discovery (works over Bluetooth + BLE + Wi-Fi Direct without router or hotspot!)
            val nearbyStarted = nearbyConnectionsTransport.startDiscovery(
                expectedRole = "RECEIVER",
                onPeerDiscovered = { peer -> addOrUpdatePeer(peer) },
                onPeerLost = { lostId -> removePeerById(lostId) },
                onFallbackNeeded = { /* LAN NSD/UDP + QR already run seamlessly in parallel */ }
            )

            // 2. Simultaneously listen for nearby RECEIVER phones over LAN (mDNS + UDP)
            connectionManager.startListeningForPeers(
                scope = viewModelScope,
                expectedRole = "RECEIVER",
                myPinToIgnore = pin,
                onPeerLost = { lostId -> removePeerById(lostId) }
            ) { peer ->
                addOrUpdatePeer(peer)
            }

            // 3. Silently prepare Wi-Fi / P2P fallback QR in background if server opened
            if (server != null) {
                connectionManager.prepareAutomaticLink(forceDirectOffline = forceDirectOffline) { hostIp, transport, ssid, pass ->
                    val payload = TransferPairingPayload(
                        host = hostIp,
                        port = actualPort,
                        base64Key = TransferCrypto.keyToBase64(key),
                        pinCode6 = pin,
                        transport = transport,
                        ssid = ssid,
                        passphrase = pass,
                        mode = mode
                    )
                    val qrBmp = TransferCrypto.generateQrBitmap(payload.toQrString())
                    val txLabel = when {
                        nearbyStarted && hostIp.isNotBlank() -> "Auto-scan active (Nearby & Wi-Fi)"
                        nearbyStarted -> "Auto-scan active (Nearby Wireless)"
                        transport == "WIFI_DIRECT" -> "Direct Wi-Fi scan active"
                        else -> "Wi-Fi scan active"
                    }
                    _uiState.update {
                        it.copy(
                            qrBitmap = qrBmp,
                            directLinkSsid = ssid,
                            isCreatingDirectLink = false,
                            activeTransportLabel = txLabel
                        )
                    }

                    connectionManager.startDiscoveryBeacon(
                        scope = viewModelScope,
                        friendlyName = _uiState.value.friendlyName,
                        role = "SENDER",
                        hostIp = hostIp,
                        port = actualPort,
                        mode = mode,
                        pinCode6 = pin,
                        base64Key = payload.base64Key,
                        ssid = ssid,
                        passphrase = pass,
                        transport = transport
                    )

                    launchSendHostLoop(server, key, mode, pin, items)
                }
            }
        }
    }

    /**
     * Switches Sender on demand to a standalone Wi-Fi Direct / LocalOnlyHotspot link + QR
     * when the two phones are NOT on the same Wi-Fi network (or router blocks local traffic).
     */
    fun switchToDirectOfflineLink() {
        if (pendingSendItems.isEmpty()) return
        startSenderDiscoveryAndHost(
            isClone = pendingSendIsClone,
            forceDirectOffline = true,
            overrideItems = pendingSendItems
        )
    }

    private fun launchSendHostLoop(
        server: java.net.ServerSocket,
        key: SecretKey,
        mode: String,
        pin: String,
        items: List<TransferItemDescriptor>
    ) {
        hostListenerJob?.cancel()
        hostListenerJob = viewModelScope.launch {
            var transferMarked = false
            try {
                val result = connectionManager.hostEncryptedSendSession(
                    server = server,
                    key = key,
                    senderFriendlyName = _uiState.value.friendlyName,
                    mode = mode,
                    verificationPin = pin,
                    items = items,
                    onPeerConnectedAwaitingApproval = {
                        nearbyConnectionsTransport.stopAll(resetState = true)
                        connectionManager.stopBeacons()
                        _uiState.update { it.copy(stage = TransferStage.Connecting, showQrDialog = false) }
                    },
                    onTransferStarted = {
                        if (!transferMarked) {
                            transferMarked = true
                            com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                        }
                        _uiState.update { it.copy(stage = TransferStage.Transferring) }
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending files…",
                            0
                        )
                    },
                    onProgress = { prog ->
                        val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                            pct
                        )
                        _uiState.update { it.copy(progress = prog) }
                    }
                )
                // If hostListenerJob was intentionally cancelled because sender tapped a receiver directly, ignore
                if (_uiState.value.stage == TransferStage.Connecting || _uiState.value.stage == TransferStage.Transferring) {
                    return@launch
                }
                finishSendResult(result, mode, peerName = "Nearby phone")
            } finally {
                if (transferMarked) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                }
            }
        }
    }

    /**
     * ZERO-PIN NEARBY CONNECTIONS PUSH: Sender tapped a Nearby Cluster peer on radar!
     */
    private fun pushFilesViaNearbyConnections(peer: NearbyTransferPeer) {
        val items = pendingSendItems
        if (items.isEmpty()) {
            _uiState.update { it.copy(statusSnackbar = "No files selected to send.") }
            return
        }
        val endpointId = peer.id.removePrefix("nearby_").ifBlank {
            peer.hostIp.removePrefix("nearby://")
        }
        if (endpointId.isBlank()) {
            _uiState.update { it.copy(statusSnackbar = "Could not reach ${peer.friendlyName}.") }
            return
        }

        hostListenerJob?.cancel()
        transferJob?.cancel()
        discoveryTimeoutJob?.cancel()
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        connectionManager.resetControls(clearLedger = true)
        nearbyConnectionsTransport.stopDiscoveryOnly()

        val mode = if (pendingSendIsClone) "PHONE_CLONE" else "FILE_TRANSFER"

        transferJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    stage = TransferStage.Connecting,
                    connectedPeerName = peer.friendlyName,
                    showTapConnectHint = false,
                    showQrDialog = false
                )
            }
            var transferMarked = false
            try {
                val result = nearbyConnectionsTransport.sendItemsOverNearby(
                    endpointId = endpointId,
                    senderFriendlyName = _uiState.value.friendlyName,
                    mode = mode,
                    items = items,
                    onAwaitAuth = { true }, // Zero-PIN automatic ECDH handshake
                    onAwaitingOfferApproval = {
                        _uiState.update { it.copy(stage = TransferStage.Connecting) }
                    },
                    onTransferStarted = {
                        if (!transferMarked) {
                            transferMarked = true
                            com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                        }
                        _uiState.update { it.copy(stage = TransferStage.Transferring) }
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending to ${peer.friendlyName}…",
                            0
                        )
                    },
                    onProgress = { prog ->
                        val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                            pct
                        )
                        _uiState.update { it.copy(progress = prog) }
                    }
                )
                nearbyConnectionsTransport.stopAll(resetState = true)
                finishSendResult(result, mode, peerName = peer.friendlyName)
            } finally {
                if (transferMarked) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                }
            }
        }
    }

    /**
     * QUICK SHARE PUSH: Sender tapped a discovered Receiver phone on Wi-Fi radar!
     * Connects straight to Receiver's listening server and streams files automatically.
     */
    private fun pushFilesToNearbyReceiver(peer: NearbyTransferPeer) {
        val items = pendingSendItems
        if (items.isEmpty()) {
            _uiState.update { it.copy(statusSnackbar = "No files selected to send.") }
            return
        }
        val key = runCatching { TransferCrypto.keyFromBase64(peer.base64Key) }.getOrNull()
        if (key == null) {
            _uiState.update { it.copy(statusSnackbar = "Connecting with ${peer.friendlyName}…") }
            return
        }

        hostListenerJob?.cancel()
        transferJob?.cancel()
        discoveryTimeoutJob?.cancel()
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        connectionManager.resetControls(clearLedger = true)

        val mode = if (pendingSendIsClone) "PHONE_CLONE" else "FILE_TRANSFER"

        transferJob = viewModelScope.launch {
            val needsNetworkPopup = peer.ssid.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            _uiState.update {
                it.copy(
                    stage = TransferStage.Connecting,
                    connectedPeerName = peer.friendlyName,
                    showTapConnectHint = needsNetworkPopup,
                    showQrDialog = false
                )
            }

            if (needsNetworkPopup) {
                val joined = connectionManager.autoJoinPeerNetworkIfNeeded(peer.ssid, peer.passphrase)
                _uiState.update { it.copy(showTapConnectHint = false) }
                if (!joined) {
                    showFriendlyError(IllegalStateException("CONNECT_TIMEOUT"))
                    return@launch
                }
            }

            var transferMarked = false
            try {
                val result = connectionManager.connectAndSendEncrypted(
                    host = peer.hostIp,
                    port = peer.port,
                    key = key,
                    senderFriendlyName = _uiState.value.friendlyName,
                    mode = mode,
                    verificationPin = peer.pinCode6.ifBlank { _uiState.value.pairingCode6 },
                    items = items,
                    onAwaitingApproval = {
                        _uiState.update { it.copy(stage = TransferStage.Connecting) }
                    },
                    onTransferStarted = {
                        if (!transferMarked) {
                            transferMarked = true
                            com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                        }
                        _uiState.update { it.copy(stage = TransferStage.Transferring) }
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending to ${peer.friendlyName}…",
                            0
                        )
                    },
                    onProgress = { prog ->
                        val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                        TransferForegroundService.updateProgress(
                            context,
                            if (mode == "PHONE_CLONE") "Copying phone" else "Quick Share — Sending",
                            "Sending ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                            pct
                        )
                        _uiState.update { it.copy(progress = prog) }
                    }
                )
                finishSendResult(result, mode, peerName = peer.friendlyName)
            } finally {
                if (transferMarked) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                }
            }
        }
    }

    private suspend fun finishSendResult(
        result: Result<LiveTransferProgress>,
        mode: String,
        peerName: String
    ) {
        TransferForegroundService.stop(context)
        val wifiWasOff = _uiState.value.readiness.wifiWasOffAtStart
        connectionManager.cleanupAfterTransfer(wifiWasOffBefore = wifiWasOff)

        result.onSuccess { summary ->
            if (!connectionManager.isCancelled.get()) {
                recordHistory(
                    direction = "SEND",
                    mode = mode,
                    peerName = peerName,
                    bytes = summary.transferredBytes,
                    files = summary.completedFiles,
                    status = "COMPLETED"
                )
                _uiState.update { it.copy(stage = TransferStage.Done, progress = summary) }
            }
        }.onFailure { err ->
            if (!connectionManager.isCancelled.get()) {
                showFriendlyError(err)
            }
        }
    }

    // ==================== Unified Receiver Radar (Nearby Connections + LAN Auto-Listen) ====================

    private suspend fun resolveIncomingOfferDecision(offer: IncomingTransferOffer): Boolean {
        val snap = _uiState.value
        if (TransferAutoFlowHelper.shouldAutoApproveIncoming(snap.flow, snap.stage, offer.hasEnoughSpace)) {
            _uiState.update { it.copy(incomingOffer = offer, connectedPeerName = offer.senderName) }
            return true
        }
        val deferred = CompletableDeferred<Boolean>()
        approvalDeferred = deferred
        _uiState.update {
            it.copy(
                stage = TransferStage.AwaitingApproval,
                incomingOffer = offer,
                connectedPeerName = offer.senderName
            )
        }
        return deferred.await()
    }

    private fun startReceiverRadar(isClone: Boolean) {
        transferJob?.cancel()
        hostListenerJob?.cancel()
        nearbyReceiveJob?.cancel()
        discoveryTimeoutJob?.cancel()
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        connectionManager.resetControls(clearLedger = true)

        val mode = if (isClone) "PHONE_CLONE" else "FILE_TRANSFER"
        val key = TransferCrypto.generateAes256Key().also { activeSessionKey = it }
        val pin = TransferCrypto.generateFourDigitCode()

        _uiState.update {
            it.copy(
                stage = TransferStage.Discovering,
                pairingCode6 = pin,
                quickShareWebPort = 0,
                nearbyPeers = emptyList(),
                incomingOffer = null,
                receivedFiles = emptyList(),
                receivedApkFiles = emptyList(),
                restoreResults = emptyList(),
                receivedAppBundles = emptyList(),
                fallbackBannerMessage = null,
                activeTransportLabel = "Visible nearby · Auto-connect ready",
                errorTitle = null,
                errorMessage = null
            )
        }

        startPeerExpirationLoop()

        // 1. Start Google Nearby Connections advertising (Bluetooth + BLE + Wi-Fi Direct, NO router/hotspot needed!)
        val nearbyAdvStarted = nearbyConnectionsTransport.startAdvertising(
            friendlyName = _uiState.value.friendlyName,
            role = "RECEIVER",
            mode = mode,
            pinCode = pin,
            saveDirResolver = { offerMode -> resolveSaveDirForMode(offerMode) },
            onAwaitAuth = { true }, // Zero-PIN automatic auth
            onAwaitOffer = { offer -> resolveIncomingOfferDecision(offer) },
            onTransferStarted = {
                com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                connectionManager.stopBeacons()
                connectionManager.closeServer()
                hostListenerJob?.cancel()
                _uiState.update { it.copy(stage = TransferStage.Transferring, showQrDialog = false) }
            },
            onProgress = { prog ->
                val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                TransferForegroundService.updateProgress(
                    context,
                    if (isClone) "Copying to new phone" else "Quick Share — Receiving",
                    "Receiving ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                    pct
                )
                _uiState.update { it.copy(progress = prog) }
            },
            onFallbackNeeded = { /* LAN / Direct Wi-Fi handles seamlessly */ }
        )

        if (nearbyAdvStarted) {
            nearbyReceiveJob = viewModelScope.launch {
                val res = nearbyConnectionsTransport.awaitIncomingNearbyReceive()
                com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                if (_uiState.value.stage == TransferStage.Connecting ||
                    _uiState.value.stage == TransferStage.Discovering ||
                    _uiState.value.stage == TransferStage.Transferring ||
                    _uiState.value.stage == TransferStage.AwaitingApproval
                ) {
                    hostListenerJob?.cancel()
                    connectionManager.stopBeacons()
                    connectionManager.closeServer()
                    TransferForegroundService.stop(context)
                    nearbyConnectionsTransport.stopAll(resetState = true)
                    handleReceiveResult(res, fallbackPeerName = _uiState.value.connectedPeerName.ifBlank { "Nearby phone" })
                }
            }
        }

        // 2. Listen for nearby SENDERS over LAN (mDNS + UDP)
        connectionManager.startListeningForPeers(
            scope = viewModelScope,
            expectedRole = "SENDER",
            myPinToIgnore = pin,
            onPeerLost = { lostId -> removePeerById(lostId) }
        ) { peer ->
            addOrUpdatePeer(peer)
        }

        // 3. Open reusable LAN ServerSocket & advertise over NSD + UDP (plus automatic QR if needed)
        hostListenerJob = viewModelScope.launch {
            val server = runCatching { withContext(Dispatchers.IO) { connectionManager.openReusableServerSocket() } }.getOrNull()
                ?: return@launch
            val actualPort = server.localPort
            val b64Key = TransferCrypto.keyToBase64(key)
            val myIp = withContext(Dispatchers.IO) { connectionManager.resolveLocalIpv4().orEmpty() }

            if (myIp.isNotBlank()) {
                val receiverPayload = TransferPairingPayload(
                    host = myIp,
                    port = actualPort,
                    base64Key = b64Key,
                    pinCode6 = pin,
                    transport = "SAME_WIFI",
                    mode = mode
                )
                val qrBmp = TransferCrypto.generateQrBitmap(receiverPayload.toQrString())
                _uiState.update {
                    it.copy(
                        localWifiIp = myIp,
                        qrBitmap = qrBmp,
                        activeTransportLabel = if (nearbyAdvStarted) {
                            "Visible nearby · Nearby & Wi-Fi ready"
                        } else {
                            "Visible on Wi-Fi · Ready to receive"
                        }
                    )
                }

                connectionManager.startDiscoveryBeacon(
                    scope = viewModelScope,
                    friendlyName = _uiState.value.friendlyName,
                    role = "RECEIVER",
                    hostIp = myIp,
                    port = actualPort,
                    mode = mode,
                    pinCode6 = pin,
                    base64Key = b64Key,
                    ssid = "",
                    passphrase = "",
                    transport = "SAME_WIFI"
                )
            } else {
                _uiState.update {
                    it.copy(
                        activeTransportLabel = if (nearbyAdvStarted) {
                            "Visible nearby · Bluetooth & Direct Wireless"
                        } else {
                            "Scanning nearby devices…"
                        }
                    )
                }
            }

            var transferMarked = false
            try {
                val result = connectionManager.hostEncryptedReceiveServer(
                    server = server,
                    key = key,
                    defaultMode = mode,
                    saveDirResolver = { offerMode -> resolveSaveDirForMode(offerMode) },
                    onAwaitApproval = { offer -> resolveIncomingOfferDecision(offer) },
                    onTransferStarted = {
                        if (!transferMarked) {
                            transferMarked = true
                            com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                        }
                        nearbyReceiveJob?.cancel()
                        nearbyConnectionsTransport.stopAll(resetState = true)
                        connectionManager.stopBeacons()
                        _uiState.update { it.copy(stage = TransferStage.Transferring, showQrDialog = false) }
                    },
                    onProgress = { prog ->
                        val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                        TransferForegroundService.updateProgress(
                            context,
                            if (isClone) "Copying to new phone" else "Quick Share — Receiving",
                            "Receiving ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                            pct
                        )
                        _uiState.update { it.copy(progress = prog) }
                    }
                )

                // Ignore socket closed if Receiver intentionally connected via Nearby or tapped a Sender / scanned QR
                if (_uiState.value.stage == TransferStage.Connecting || _uiState.value.stage == TransferStage.Transferring) {
                    return@launch
                }
                TransferForegroundService.stop(context)
                val wifiWasOff = _uiState.value.readiness.wifiWasOffAtStart
                connectionManager.cleanupAfterTransfer(wifiWasOffBefore = wifiWasOff)
                handleReceiveResult(result, fallbackPeerName = _uiState.value.connectedPeerName.ifBlank { "Nearby phone" })
            } finally {
                if (transferMarked) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                }
            }
        }
    }

    // ==================== Bidirectional Peer Tap / QR ====================

    fun tapNearbyPeer(peer: NearbyTransferPeer) {
        val currentFlow = _uiState.value.flow
        val iAmSender = currentFlow == TransferFlowType.SEND || currentFlow == TransferFlowType.CLONE_OLD

        if (iAmSender && peer.role == "RECEIVER") {
            if (TransferAutoFlowHelper.isNearbyClusterPeer(peer)) {
                pushFilesViaNearbyConnections(peer)
            } else {
                pushFilesToNearbyReceiver(peer)
            }
            return
        }

        if (!iAmSender && peer.role == "SENDER" && peer.base64Key.isNotBlank()) {
            val payload = TransferPairingPayload(
                host = peer.hostIp,
                port = peer.port,
                base64Key = peer.base64Key,
                pinCode6 = peer.pinCode6,
                transport = peer.transport,
                ssid = peer.ssid,
                passphrase = peer.passphrase,
                mode = peer.mode
            )
            connectAndReceiveFromPayload(payload, peer.friendlyName)
            return
        }

        _uiState.update {
            it.copy(statusSnackbar = "Connecting with ${peer.friendlyName}…")
        }
    }

    fun connectByQrText(rawQr: String) {
        val payload = TransferPairingPayload.parse(rawQr)
        if (payload == null) {
            _uiState.update { it.copy(statusSnackbar = "That QR code wasn't recognized. Scan the code shown in DroidHub.") }
            return
        }
        _uiState.update { it.copy(showQrScanner = false, showEnterCodeDialog = false) }
        val currentFlow = _uiState.value.flow
        val iAmSender = currentFlow == TransferFlowType.SEND || currentFlow == TransferFlowType.CLONE_OLD
        if (iAmSender && pendingSendItems.isNotEmpty()) {
            pushFilesToNearbyReceiver(
                NearbyTransferPeer(
                    id = "qr_${payload.host}_${payload.port}",
                    friendlyName = "Nearby phone",
                    role = "RECEIVER",
                    hostIp = payload.host,
                    port = payload.port,
                    mode = payload.mode,
                    pinCode6 = payload.pinCode6,
                    base64Key = payload.base64Key,
                    ssid = payload.ssid,
                    passphrase = payload.passphrase,
                    transport = payload.transport
                )
            )
        } else {
            connectAndReceiveFromPayload(payload, "Nearby phone")
        }
    }

    fun connectBySixDigitCode(code: String) {
        val clean = code.filter { it.isDigit() }
        if (clean.length != 4 && clean.length != 6) {
            _uiState.update { it.copy(statusSnackbar = "Please enter the 4-digit pairing code shown on the other phone.") }
            return
        }
        val matched = _uiState.value.nearbyPeers.firstOrNull {
            (it.pinCode6 == clean || it.pinCode6.endsWith(clean)) && it.base64Key.isNotBlank()
        }
        if (matched != null) {
            _uiState.update { it.copy(showEnterCodeDialog = false) }
            tapNearbyPeer(matched)
        } else {
            _uiState.update {
                it.copy(statusSnackbar = "No phone on this Wi-Fi matched $clean yet. If on different Wi-Fi, tap Scan QR instead.")
            }
        }
    }

    private fun resolveSaveDirForMode(offerMode: String): File {
        val isClone = offerMode == "PHONE_CLONE" || _uiState.value.flow == TransferFlowType.CLONE_NEW
        val baseDir = phoneCloneEngine.getDefaultReceiveDir(_uiState.value.storageDestination)
        val dir = if (isClone) {
            File(baseDir, "Clone_${System.currentTimeMillis()}").apply { mkdirs() }
        } else {
            baseDir
        }
        lastReceiveSaveDir = dir
        return dir
    }

    private fun connectAndReceiveFromPayload(payload: TransferPairingPayload, peerLabel: String) {
        hostListenerJob?.cancel()
        nearbyReceiveJob?.cancel()
        nearbyConnectionsTransport.stopAll(resetState = true)
        transferJob?.cancel()
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        connectionManager.resetControls(clearLedger = true)

        transferJob = viewModelScope.launch {
            val needsNetworkPopup = payload.ssid.isNotBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            _uiState.update {
                it.copy(
                    stage = TransferStage.Connecting,
                    connectedPeerName = peerLabel,
                    showTapConnectHint = needsNetworkPopup
                )
            }

            if (needsNetworkPopup) {
                val joined = connectionManager.autoJoinPeerNetworkIfNeeded(payload.ssid, payload.passphrase)
                _uiState.update { it.copy(showTapConnectHint = false) }
                if (!joined) {
                    showFriendlyError(IllegalStateException("CONNECT_TIMEOUT"))
                    return@launch
                }
            }

            var transferMarked = false
            try {
                val result = connectionManager.connectAndReceiveEncrypted(
                    payload = payload,
                    saveDirResolver = { offerMode -> resolveSaveDirForMode(offerMode) },
                    onAwaitApproval = { offer -> resolveIncomingOfferDecision(offer) },
                    onTransferStarted = {
                        if (!transferMarked) {
                            transferMarked = true
                            com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(true)
                        }
                        _uiState.update { it.copy(stage = TransferStage.Transferring) }
                    },
                    onProgress = { prog ->
                        val pct = if (prog.totalBytes > 0) ((prog.transferredBytes * 100) / prog.totalBytes).toInt() else 0
                        val isClone = payload.mode == "PHONE_CLONE" || _uiState.value.flow == TransferFlowType.CLONE_NEW
                        TransferForegroundService.updateProgress(
                            context,
                            if (isClone) "Copying to new phone" else "Quick Share — Receiving",
                            "Receiving ${prog.completedFiles + 1} of ${prog.totalFiles} · ${formatPlainEta(prog.etaSeconds)}",
                            pct
                        )
                        _uiState.update { it.copy(progress = prog) }
                    }
                )

                TransferForegroundService.stop(context)
                val wifiWasOff = _uiState.value.readiness.wifiWasOffAtStart
                connectionManager.cleanupAfterTransfer(wifiWasOffBefore = wifiWasOff)
                handleReceiveResult(result, fallbackPeerName = peerLabel)
            } finally {
                if (transferMarked) {
                    com.example.feature.selfupdate.ActiveOperationGuard.setTransferActive(false)
                }
            }
        }
    }

    private suspend fun handleReceiveResult(
        result: Result<Triple<List<File>, LiveTransferProgress, String>>,
        fallbackPeerName: String
    ) {
        result.onSuccess { (files, summary, offerMode) ->
            phoneCloneEngine.scanReceivedFilesToMediaStore(files)
            val isClone = offerMode == "PHONE_CLONE" || _uiState.value.flow == TransferFlowType.CLONE_NEW
            val apkFiles = files.filter { it.extension.equals("apk", true) }
            val vcfFile = files.firstOrNull { it.extension.equals("vcf", true) }
                ?: lastReceiveSaveDir?.let { File(it, "clone_meta/contacts.vcf").takeIf { f -> f.exists() } }
            recordHistory(
                direction = "RECEIVE",
                mode = if (isClone) "PHONE_CLONE" else "FILE_TRANSFER",
                peerName = _uiState.value.incomingOffer?.senderName ?: fallbackPeerName,
                bytes = summary.transferredBytes,
                files = summary.verifiedOk,
                status = "COMPLETED"
            )
            _uiState.update {
                it.copy(
                    flow = if (isClone) TransferFlowType.CLONE_NEW else TransferFlowType.RECEIVE,
                    stage = TransferStage.Done,
                    progress = summary,
                    receivedFiles = files,
                    receivedApkFiles = apkFiles,
                    receivedContactsVcf = vcfFile
                )
            }
            if (isClone && lastReceiveSaveDir != null) {
                runCloneRestore(lastReceiveSaveDir)
            }
        }.onFailure { err ->
            if (!connectionManager.isCancelled.get()) {
                showFriendlyError(err)
            }
        }
    }

    fun respondToIncomingOffer(accept: Boolean) {
        approvalDeferred?.complete(accept)
        approvalDeferred = null
        if (!accept) {
            _uiState.update { it.copy(incomingOffer = null) }
        }
    }

    // ==================== Clone Restore & App Install ====================

    fun runCloneRestore(dir: File? = lastReceiveSaveDir) {
        val targetDir = dir ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isRestoring = true) }
            val (results, bundles) = phoneCloneEngine.restoreCloneDirectory(targetDir)
            val smsNeedsDefault = FlavorFeatures.isFullVersion &&
                results.any { it.category == CloneCategory.SMS_MMS && it.failed > 0 } &&
                !phoneCloneEngine.isDefaultSmsApp()
            _uiState.update {
                it.copy(
                    isRestoring = false,
                    restoreResults = results,
                    receivedAppBundles = bundles,
                    needsDefaultSmsForRestore = smsNeedsDefault,
                    isDefaultSmsApp = phoneCloneEngine.isDefaultSmsApp()
                )
            }
        }
    }

    fun createDefaultSmsRoleIntent(): Intent? = phoneCloneEngine.createRequestDefaultSmsIntent()

    fun onDefaultSmsRoleChanged() {
        val nowDefault = phoneCloneEngine.isDefaultSmsApp()
        _uiState.update { it.copy(isDefaultSmsApp = nowDefault) }
        if (nowDefault && lastReceiveSaveDir != null) {
            runCloneRestore(lastReceiveSaveDir)
        }
    }

    fun installReceivedApk(apkFile: File) {
        phoneCloneEngine.installSingleApkFile(apkFile)
            .onSuccess { _uiState.update { it.copy(statusSnackbar = "Opening installer for ${apkFile.name}…") } }
            .onFailure { _uiState.update { it.copy(statusSnackbar = "Couldn't open installer for ${apkFile.name}.") } }
    }

    fun installAllReceivedApps() {
        val bundles = _uiState.value.receivedAppBundles
        if (bundles.isEmpty()) return
        viewModelScope.launch {
            bundles.forEachIndexed { idx, bundle ->
                phoneCloneEngine.installSplitApkBundle(bundle)
                if (idx < bundles.lastIndex) delay(1200L)
            }
            _uiState.update { it.copy(statusSnackbar = "Installer started for ${bundles.size} app${if (bundles.size == 1) "" else "s"}.") }
        }
    }

    // ==================== Controls & Dialogs ====================

    fun togglePause() {
        val nowPaused = !connectionManager.isPaused.get()
        if (nowPaused) {
            connectionManager.pause()
            nearbyConnectionsTransport.pause()
            _uiState.update { it.copy(stage = TransferStage.Paused) }
        } else {
            connectionManager.resume()
            nearbyConnectionsTransport.resume()
            _uiState.update { it.copy(stage = TransferStage.Transferring) }
        }
    }

    fun cancelActiveTransfer() {
        approvalDeferred?.complete(false)
        approvalDeferred = null
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.cancel()
        transferJob?.cancel()
        hostListenerJob?.cancel()
        nearbyReceiveJob?.cancel()
        discoveryTimeoutJob?.cancel()
        TransferForegroundService.stop(context)
        connectionManager.cleanupAfterTransfer(wifiWasOffBefore = _uiState.value.readiness.wifiWasOffAtStart)
        returnHome()
    }

    fun toggleQrDialog(show: Boolean) { _uiState.update { it.copy(showQrDialog = show) } }
    fun toggleEnterCodeDialog(show: Boolean) { _uiState.update { it.copy(showEnterCodeDialog = show) } }
    fun toggleQrScanner(show: Boolean) { _uiState.update { it.copy(showQrScanner = show) } }
    fun showStatusSnackbar(message: String) { _uiState.update { it.copy(statusSnackbar = message) } }
    fun dismissSnackbar() { _uiState.update { it.copy(statusSnackbar = null) } }

    fun sendMore() {
        _uiState.update {
            it.copy(
                flow = TransferFlowType.SEND,
                stage = TransferStage.Selecting,
                selectedItemIds = emptySet(),
                customPickedFiles = emptyList(),
                progress = LiveTransferProgress()
            )
        }
        loadSendPickerItems()
    }

    fun returnHome() {
        stopReadinessWatcher()
        peerCleanupJob?.cancel()
        peerCleanupJob = null
        discoveryTimeoutJob?.cancel()
        discoveryTimeoutJob = null
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.stopBeacons()
        connectionManager.closeServer()
        transferJob?.cancel()
        hostListenerJob?.cancel()
        nearbyReceiveJob?.cancel()
        quickReceiveHomeJob?.cancel()
        TransferForegroundService.stop(context)
        _uiState.update {
            it.copy(
                flow = TransferFlowType.HOME,
                stage = TransferStage.Idle,
                isQuickReceiveEnabled = false,
                quickShareWebPort = 0,
                isCreatingDirectLink = false,
                showQrDialog = false,
                showEnterCodeDialog = false,
                showQrScanner = false,
                showTapConnectHint = false,
                incomingOffer = null,
                nearbyPeers = emptyList(),
                errorTitle = null,
                errorMessage = null
            )
        }
        refreshLocalNetworkStatus()
    }

    private fun startPeerExpirationLoop() {
        peerCleanupJob?.cancel()
        peerCleanupJob = viewModelScope.launch {
            while (isActive) {
                delay(3_000L)
                val now = System.currentTimeMillis()
                _uiState.update { s ->
                    val fresh = PeerRadarStateHelper.pruneStale(s.nearbyPeers, now)
                    if (fresh.size == s.nearbyPeers.size) s else s.copy(nearbyPeers = fresh)
                }
            }
        }
    }

    private fun addOrUpdatePeer(peer: NearbyTransferPeer) {
        val now = System.currentTimeMillis()
        _uiState.update { s ->
            s.copy(nearbyPeers = PeerRadarStateHelper.upsert(s.nearbyPeers, peer, now))
        }
    }

    private fun removePeerById(lostId: String) {
        _uiState.update { s ->
            val updated = PeerRadarStateHelper.removeById(s.nearbyPeers, lostId)
            if (updated.size == s.nearbyPeers.size) s else s.copy(nearbyPeers = updated)
        }
    }

    private fun showFriendlyError(err: Throwable) {
        val msg = err.message.orEmpty()
        val (title, body, btn) = when {
            msg.contains("DECLINED_BY_ME") -> Triple(
                "Transfer declined",
                "You declined the incoming transfer.",
                "Back"
            )
            msg.contains("DECLINED") -> Triple(
                "Other phone declined",
                "The other phone chose not to accept these files.",
                "Try again"
            )
            msg.contains("CONNECT_TIMEOUT") || msg.contains("timed out", true) || msg.contains("refused", true) -> Triple(
                "Couldn't reach other phone",
                "Make sure both phones are on the same Wi-Fi, or tap 'Direct Wi-Fi / QR' on the sending phone.",
                "Try again"
            )
            msg.contains("ENOSPC", true) || msg.contains("No space", true) -> Triple(
                "Not enough storage",
                "Free up some space on the receiving phone and try again.",
                "Try again"
            )
            else -> Triple(
                "Connection interrupted",
                "Keep both screens awake and nearby, or use Direct Wi-Fi / QR mode.",
                "Try again"
            )
        }
        _uiState.update {
            it.copy(
                stage = TransferStage.Failed,
                errorTitle = title,
                errorMessage = body,
                errorFixLabel = btn
            )
        }
    }

    private suspend fun recordHistory(
        direction: String,
        mode: String,
        peerName: String,
        bytes: Long,
        files: Int,
        status: String
    ) {
        runCatching {
            transferHistoryDao.insert(
                TransferHistoryEntity(
                    direction = direction,
                    mode = mode,
                    peerName = peerName,
                    fileCount = files,
                    totalBytes = bytes,
                    status = status
                )
            )
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    override fun onCleared() {
        stopReadinessWatcher()
        peerCleanupJob?.cancel()
        discoveryTimeoutJob?.cancel()
        nearbyConnectionsTransport.stopAll(resetState = true)
        connectionManager.cleanupAfterTransfer(wifiWasOffBefore = false)
        super.onCleared()
    }
}
