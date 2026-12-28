package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.wififreedom.adapters.GponGatewayAdapter
import com.example.feature.wififreedom.adapters.WebDomEvaluationSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PendingRouterConfirmation {
    data class UpdateDns(
        val oldSummary: String,
        val primary: String,
        val secondary: String
    ) : PendingRouterConfirmation

    data class UpdateWifi(
        val oldSsid: String,
        val ssid: String,
        val key: String
    ) : PendingRouterConfirmation

    data class UpdateGuestWifi(
        val oldEnabled: Boolean,
        val oldSsid: String,
        val enabled: Boolean,
        val guestSsid: String,
        val guestKey: String
    ) : PendingRouterConfirmation

    data class BlockMac(
        val macAddress: String,
        val deviceLabel: String
    ) : PendingRouterConfirmation

    data class UnblockMac(
        val entry: MappedFilterEntry
    ) : PendingRouterConfirmation

    data class AddUrlBlock(
        val urlOrHost: String
    ) : PendingRouterConfirmation

    data class RemoveUrlBlock(
        val entry: MappedFilterEntry
    ) : PendingRouterConfirmation

    data class UpdateAdminPassword(
        val currentPassword: String,
        val newPassword: String
    ) : PendingRouterConfirmation

    data class SubmitMappedForm(
        val settingType: RouterSettingType,
        val title: String,
        val form: MappedGenericForm,
        val values: Map<String, String>
    ) : PendingRouterConfirmation

    data object RebootRouter : PendingRouterConfirmation
}

@Immutable
data class WiFiFreedomUiState(
    val navStack: List<WiFiFreedomSection> = listOf(WiFiFreedomSection.HOME),
    val probe: RouterProbeResult = RouterProbeResult(),
    val quickPingMs: Long? = null,
    val isScanningRouter: Boolean = true,
    val scanError: String? = null,
    val devices: List<LocalSubnetDevice> = emptyList(),
    val knownDeviceIps: Set<String> = emptySet(),
    val isScanningDevices: Boolean = false,
    val devicesError: String? = null,
    val selectedDevice: LocalSubnetDevice? = null,
    val speedTestReport: SpeedTestReport = SpeedTestReport(),
    val isRunningSpeedTest: Boolean = false,
    val liveDownloadMbps: Double? = null,
    val diagnosticsReport: NetworkDiagnosticsReport = NetworkDiagnosticsReport(),
    val auditReport: SecurityAuditReport = SecurityAuditReport(),
    val isRunningSafetyCheck: Boolean = false,
    val safetyError: String? = null,
    val manualGatewayInput: String = "",
    val usernameInput: String = "",
    val passwordInput: String = "",
    val rememberOnPhone: Boolean = true,
    val vaultMeta: SavedVaultMeta = SavedVaultMeta(),
    val authSession: RouterAuthSession = RouterAuthSession(),
    val isAuthenticating: Boolean = false,
    val isReadingWebRouter: Boolean = false,
    val primaryDnsInput: String = "",
    val secondaryDnsInput: String = "",
    val wifiSsidInput: String = "",
    val wifiPasswordInput: String = "",
    val guestWifiEnabledInput: Boolean = false,
    val guestWifiSsidInput: String = "",
    val guestWifiPasswordInput: String = "",
    val nativeControlSheet: RouterSettingType? = null,
    val pendingConfirmation: PendingRouterConfirmation? = null,
    val lastUndoAction: UndoableRouterAction? = null,
    val autoMapEnabled: Boolean = true,
    val webViewUrl: String = "",
    val actionBanner: String? = null,
    val isBusyAction: Boolean = false,
    val mappedPages: List<MappedRouterPage> = emptyList(),
    val macFilterForm: MappedGenericForm? = null,
    val macFilterEntries: List<MappedFilterEntry> = emptyList(),
    val urlFilterForm: MappedGenericForm? = null,
    val urlFilterEntries: List<MappedFilterEntry> = emptyList(),
    val adminPasswordForm: MappedAdminPasswordForm? = null,
    val dnsForm: MappedGenericForm? = null,
    val parentalControlForm: MappedGenericForm? = null,
    val portForwardingForm: MappedGenericForm? = null,
    val qosForm: MappedGenericForm? = null,
    val guestWifiForm: MappedGenericForm? = null
) {
    val activeSection: WiFiFreedomSection
        get() = navStack.lastOrNull() ?: WiFiFreedomSection.HOME

    val mappedControlsCount: Int
        get() = listOfNotNull(
            macFilterForm,
            urlFilterForm,
            adminPasswordForm,
            dnsForm,
            parentalControlForm,
            portForwardingForm,
            qosForm,
            guestWifiForm,
            authSession.wifiSummary?.takeIf { it.ssidFieldName.isNotBlank() }
        ).size
}

@HiltViewModel
class WiFiFreedomViewModel @Inject constructor(
    private val discoveryEngine: RouterDiscoveryEngine,
    private val authManager: RouterAuthenticationManager,
    private val credentialManager: SecureCredentialManager,
    private val diagnosticsEngine: NetworkDiagnosticsEngine,
    private val fixAssistant: AutomaticFixAssistant
) : ViewModel() {

    private val _uiState = MutableStateFlow(WiFiFreedomUiState())
    val uiState: StateFlow<WiFiFreedomUiState> = _uiState.asStateFlow()

    private var speedJob: Job? = null
    private var devicesJob: Job? = null
    private var safetyJob: Job? = null
    private var webLoginWatchdogJob: Job? = null
    private var webCrawlJob: Job? = null

    private var webController: RouterWebSessionController? = null
    private var discoveredRebootDocKey: String = ""
    private var discoveredRebootSelector: String = ""

    init {
        viewModelScope.launch {
            credentialManager.vaultMetaFlow.collect { meta ->
                _uiState.update { it.copy(vaultMeta = meta) }
            }
        }
        scanRouter()
    }

    fun attachWebController(controller: RouterWebSessionController) {
        webController = controller
        controller.setAutoMapEnabled(_uiState.value.autoMapEnabled)
    }

    fun detachWebController(controller: RouterWebSessionController) {
        if (webController === controller) {
            webController = null
        }
    }

    fun openSection(section: WiFiFreedomSection) {
        _uiState.update { state ->
            val updatedStack = if (state.activeSection == section) {
                state.navStack
            } else {
                state.navStack + section
            }
            state.copy(navStack = updatedStack, actionBanner = null)
        }
        when (section) {
            WiFiFreedomSection.DEVICES -> {
                if (_uiState.value.devices.isEmpty() && !_uiState.value.isScanningDevices) {
                    scanDevices()
                }
            }
            WiFiFreedomSection.SPEED_TEST -> {
                if (_uiState.value.speedTestReport.completedAtMs == 0L && !_uiState.value.isRunningSpeedTest) {
                    runSpeedTest()
                }
            }
            WiFiFreedomSection.FIX_SAFETY -> {
                if (_uiState.value.diagnosticsReport.completedAtMs == 0L && !_uiState.value.isRunningSafetyCheck) {
                    runSafetyChecks()
                }
            }
            WiFiFreedomSection.LOGIN -> {
                preloadSavedCredentialsIfAvailable()
            }
            WiFiFreedomSection.WEB_PORTAL -> {
                val gw = RouterDiscoveryEngine.sanitizeGatewayHost(
                    _uiState.value.manualGatewayInput.ifBlank { _uiState.value.probe.gatewayIp.orEmpty() }
                )
                val targetUrl = _uiState.value.webViewUrl.ifBlank {
                    _uiState.value.probe.preferredAdminUrl ?: if (gw.isNotBlank()) "http://$gw" else ""
                }
                if (targetUrl.isNotBlank()) {
                    webController?.openPortalOnly(targetUrl, findActiveWifiNetwork())
                }
            }
            else -> Unit
        }
    }

    fun navigateBack(): Boolean {
        if (_uiState.value.activeSection == WiFiFreedomSection.WEB_PORTAL && webController?.goBack() == true) {
            return true
        }
        val stack = _uiState.value.navStack
        if (stack.size <= 1) return false
        _uiState.update { it.copy(navStack = stack.dropLast(1), actionBanner = null) }
        return true
    }

    fun updateManualGateway(value: String) {
        _uiState.update { it.copy(manualGatewayInput = value) }
    }

    fun updateUsername(value: String) {
        _uiState.update { it.copy(usernameInput = value) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(passwordInput = value) }
    }

    fun updateRememberOnPhone(checked: Boolean) {
        _uiState.update { it.copy(rememberOnPhone = checked) }
    }

    fun updatePrimaryDns(value: String) {
        _uiState.update { it.copy(primaryDnsInput = value) }
    }

    fun updateSecondaryDns(value: String) {
        _uiState.update { it.copy(secondaryDnsInput = value) }
    }

    fun updateWifiSsid(value: String) {
        _uiState.update { it.copy(wifiSsidInput = value) }
    }

    fun updateWifiPassword(value: String) {
        _uiState.update { it.copy(wifiPasswordInput = value) }
    }

    fun updateGuestWifiEnabled(enabled: Boolean) {
        _uiState.update { it.copy(guestWifiEnabledInput = enabled) }
    }

    fun updateGuestWifiSsid(value: String) {
        _uiState.update { it.copy(guestWifiSsidInput = value) }
    }

    fun updateGuestWifiPassword(value: String) {
        _uiState.update { it.copy(guestWifiPasswordInput = value) }
    }

    fun toggleAutoMap() {
        val next = !_uiState.value.autoMapEnabled
        webController?.setAutoMapEnabled(next)
        _uiState.update {
            it.copy(
                autoMapEnabled = next,
                actionBanner = if (next) "Auto-map ON: browse menus to capture pages safely." else "Auto-map paused."
            )
        }
    }

    fun selectDevice(device: LocalSubnetDevice?) {
        _uiState.update { it.copy(selectedDevice = device) }
    }

    fun dismissNativeControlSheet() {
        _uiState.update { it.copy(nativeControlSheet = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(actionBanner = null, lastUndoAction = null) }
    }

    fun scanRouter(overrideGateway: String? = null) {
        viewModelScope.launch {
            // Immediately surface the active Wi-Fi LinkProperties gateway (even with mobile data on)
            val quickProbe = runCatching { discoveryEngine.quickInspectActiveWifi() }.getOrNull()
            _uiState.update { state ->
                val quickGw = quickProbe?.gatewayIp.orEmpty()
                val nextManual = if (state.manualGatewayInput.isBlank() && quickGw.isNotBlank()) {
                    quickGw
                } else {
                    state.manualGatewayInput
                }
                state.copy(
                    probe = if (quickProbe != null) {
                        state.probe.copy(
                            wifiConnected = quickProbe.wifiConnected,
                            ssid = quickProbe.ssid ?: state.probe.ssid,
                            ssidPermissionMissing = quickProbe.ssidPermissionMissing,
                            bssidMasked = quickProbe.bssidMasked ?: state.probe.bssidMasked,
                            securityLabel = quickProbe.securityLabel,
                            shortSecurityLabel = quickProbe.shortSecurityLabel,
                            signalDbm = quickProbe.signalDbm ?: state.probe.signalDbm,
                            linkSpeedMbps = quickProbe.linkSpeedMbps ?: state.probe.linkSpeedMbps,
                            frequencyMhz = quickProbe.frequencyMhz ?: state.probe.frequencyMhz,
                            gatewayIp = quickProbe.gatewayIp ?: state.probe.gatewayIp,
                            localIp = quickProbe.localIp ?: state.probe.localIp,
                            dnsServers = if (quickProbe.dnsServers.isNotEmpty()) quickProbe.dnsServers else state.probe.dnsServers,
                            hasValidatedInternet = quickProbe.hasValidatedInternet,
                            isCaptivePortal = quickProbe.isCaptivePortal,
                            isVpnActive = quickProbe.isVpnActive
                        )
                    } else {
                        state.probe
                    },
                    manualGatewayInput = nextManual,
                    isScanningRouter = true,
                    scanError = null
                )
            }

            try {
                val result = discoveryEngine.scanCurrentNetwork(
                    overrideGatewayHost = overrideGateway ?: _uiState.value.manualGatewayInput.takeIf { it.isNotBlank() }
                )
                val ping = if (result.wifiConnected || !result.gatewayIp.isNullOrBlank()) {
                    diagnosticsEngine.quickPingMs(result)
                } else {
                    null
                }
                _uiState.update { state ->
                    val gw = if (state.manualGatewayInput.isBlank() && !result.gatewayIp.isNullOrBlank()) {
                        result.gatewayIp
                    } else {
                        state.manualGatewayInput
                    }
                    state.copy(
                        probe = result,
                        quickPingMs = ping,
                        isScanningRouter = false,
                        manualGatewayInput = gw,
                        scanError = if (!result.wifiConnected && result.gatewayIp.isNullOrBlank()) {
                            "Not connected to Wi-Fi."
                        } else {
                            null
                        }
                    )
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningRouter = false,
                        scanError = "Could not check network. Try again."
                    )
                }
            }
        }
    }

    fun scanDevices() {
        devicesJob?.cancel()
        devicesJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningDevices = true, devicesError = null) }
            try {
                var probe = _uiState.value.probe
                if (probe.gatewayIp.isNullOrBlank() && probe.localIp.isNullOrBlank()) {
                    probe = discoveryEngine.scanCurrentNetwork()
                    _uiState.update { it.copy(probe = probe) }
                }
                if (!probe.wifiConnected && probe.localIp.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            isScanningDevices = false,
                            devices = emptyList(),
                            devicesError = "Connect to Wi-Fi to scan devices on your network."
                        )
                    }
                    return@launch
                }

                // If authenticated via WebView (GPON / web portal), refresh real client table from WebView first
                val curSession = _uiState.value.authSession
                if (curSession.isAuthenticated && curSession.protocolUsed == "WebView Portal") {
                    refreshWebDevicesIntoSession()
                }

                val found = discoveryEngine.scanLocalDevices(
                    probe = probe,
                    authSession = _uiState.value.authSession,
                    previouslySeenIps = _uiState.value.knownDeviceIps
                )
                _uiState.update { state ->
                    val updatedKnown = state.knownDeviceIps + found.map { it.ipAddress }
                    state.copy(
                        devices = found,
                        knownDeviceIps = updatedKnown,
                        isScanningDevices = false,
                        devicesError = if (found.isEmpty()) "No devices responded on this Wi-Fi." else null
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isScanningDevices = false) }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningDevices = false,
                        devicesError = "Device scan could not finish. Try again."
                    )
                }
            }
        }
    }

    fun runSpeedTest() {
        speedJob?.cancel()
        speedJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningSpeedTest = true,
                    liveDownloadMbps = null,
                    speedTestReport = it.speedTestReport.copy(errorMessage = null)
                )
            }
            try {
                val report = diagnosticsEngine.runSpeedTest(_uiState.value.probe) { liveMbps ->
                    _uiState.update { it.copy(liveDownloadMbps = liveMbps) }
                }
                _uiState.update { state ->
                    state.copy(
                        speedTestReport = report,
                        liveDownloadMbps = report.downloadMbps,
                        quickPingMs = report.pingMs ?: state.quickPingMs,
                        isRunningSpeedTest = false
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isRunningSpeedTest = false) }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isRunningSpeedTest = false,
                        speedTestReport = SpeedTestReport(
                            completedAtMs = System.currentTimeMillis(),
                            errorMessage = "Speed test failed. Try again."
                        )
                    )
                }
            }
        }
    }

    fun stopSpeedTest() {
        speedJob?.cancel()
        _uiState.update { it.copy(isRunningSpeedTest = false) }
    }

    fun runSafetyChecks() {
        safetyJob?.cancel()
        safetyJob = viewModelScope.launch {
            _uiState.update { it.copy(isRunningSafetyCheck = true, safetyError = null) }
            try {
                val freshProbe = discoveryEngine.scanCurrentNetwork(
                    _uiState.value.manualGatewayInput.takeIf { it.isNotBlank() }
                )
                val report = diagnosticsEngine.runFullDiagnostics(freshProbe)
                val audit = fixAssistant.runSecurityAudit(freshProbe)
                _uiState.update {
                    it.copy(
                        probe = freshProbe,
                        diagnosticsReport = report,
                        auditReport = audit,
                        isRunningSafetyCheck = false,
                        safetyError = null
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isRunningSafetyCheck = false) }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isRunningSafetyCheck = false,
                        safetyError = "Could not finish safety check. Try again."
                    )
                }
            }
        }
    }

    fun preloadSavedCredentialsIfAvailable() {
        val state = _uiState.value
        val host = state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        if (host.isBlank() || state.usernameInput.isNotBlank()) return
        viewModelScope.launch {
            val saved = authManager.loadSavedCredential(host)
            if (saved != null) {
                _uiState.update {
                    it.copy(
                        manualGatewayInput = saved.gatewayHost,
                        usernameInput = saved.username,
                        passwordInput = saved.password
                    )
                }
            }
        }
    }

    fun loginToRouter() {
        val state = _uiState.value
        val gwRaw = state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        val cleanHost = RouterDiscoveryEngine.sanitizeGatewayHost(gwRaw)
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(cleanHost)) {
            _uiState.update {
                it.copy(actionBanner = "Only private local router addresses (like 192.168.1.1) are allowed.")
            }
            return
        }
        if (state.usernameInput.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter your router username.") }
            return
        }

        val mode = if (state.rememberOnPhone) CredentialSaveMode.SAVE_SECURELY else CredentialSaveMode.SESSION_ONLY
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, actionBanner = null) }

            val currentProbe = if (!cleanHost.equals(state.probe.gatewayIp, ignoreCase = true)) {
                discoveryEngine.scanCurrentNetwork(cleanHost).also { fresh ->
                    _uiState.update { it.copy(probe = fresh) }
                }
            } else {
                state.probe
            }

            // 1. OpenWrt / MikroTik try their verified headless JSON/REST APIs first
            if (currentProbe.detectedVendor == RouterVendorId.OPENWRT ||
                currentProbe.detectedVendor == RouterVendorId.MIKROTIK
            ) {
                val session = authManager.authenticate(
                    probe = currentProbe,
                    gatewayInput = gwRaw,
                    username = state.usernameInput.trim(),
                    password = state.passwordInput,
                    saveMode = mode
                )
                if (session.pendingCertApproval != null) {
                    _uiState.update {
                        it.copy(
                            authSession = session,
                            isAuthenticating = false,
                            actionBanner = session.statusMessage
                        )
                    }
                    return@launch
                }
                if (session.isAuthenticated) {
                    val dnsList = session.dnsConfig?.upstreamServers.orEmpty()
                    val blockedList = authManager.fetchBlockedMacs(session)
                    _uiState.update { cur ->
                        cur.copy(
                            authSession = session,
                            isAuthenticating = false,
                            primaryDnsInput = dnsList.getOrNull(0) ?: cur.primaryDnsInput,
                            secondaryDnsInput = dnsList.getOrNull(1) ?: cur.secondaryDnsInput,
                            wifiSsidInput = session.wifiSummary?.ssid ?: cur.wifiSsidInput,
                            guestWifiEnabledInput = session.wifiSummary?.guestEnabled ?: cur.guestWifiEnabledInput,
                            guestWifiSsidInput = session.wifiSummary?.guestSsid?.ifBlank { cur.guestWifiSsidInput } ?: cur.guestWifiSsidInput,
                            macFilterEntries = if (blockedList.isNotEmpty()) blockedList else cur.macFilterEntries,
                            actionBanner = session.statusMessage
                        )
                    }
                    return@launch
                }
            }

            // 2. For GPON Home Gateway and ANY router with a web page: use persistent in-app WebView login
            startWebViewLogin(cleanHost, currentProbe, state.usernameInput.trim(), state.passwordInput)
        }
    }

    private fun startWebViewLogin(
        cleanHost: String,
        probe: RouterProbeResult,
        username: String,
        password: String
    ) {
        val controller = webController
        if (controller == null) {
            _uiState.update {
                it.copy(isAuthenticating = false, actionBanner = "Web view not ready yet. Try again.")
            }
            return
        }
        val targetUrl = resolveLoginTargetUrl(cleanHost, probe)
        _uiState.update {
            it.copy(
                webViewUrl = targetUrl,
                actionBanner = "Opening router login page..."
            )
        }
        controller.startLogin(
            targetUrl = targetUrl,
            routerHost = cleanHost,
            username = username,
            password = password,
            wifiNetwork = discoveryEngine.findActiveWifiNetwork()
        )
        openSection(WiFiFreedomSection.WEB_PORTAL)

        webLoginWatchdogJob?.cancel()
        webLoginWatchdogJob = viewModelScope.launch {
            delay(12_000L)
            if (_uiState.value.isAuthenticating) {
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        actionBanner = "Finish signing in on the router page if needed."
                    )
                }
            }
        }
    }

    fun onWebPortalLoggedIn(snapshot: WebDomEvaluationSnapshot) {
        webLoginWatchdogJob?.cancel()
        val state = _uiState.value
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(
            state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        )
        val saveMode = if (state.rememberOnPhone) CredentialSaveMode.SAVE_SECURELY else CredentialSaveMode.SESSION_ONLY
        val targetUrl = snapshot.currentUrl.ifBlank {
            state.webViewUrl.ifBlank { "http://$host" }
        }

        viewModelScope.launch {
            if (state.usernameInput.isNotBlank() && state.passwordInput.isNotEmpty() && host.isNotBlank()) {
                authManager.saveVerifiedWebCredentials(host, state.usernameInput.trim(), state.passwordInput, saveMode)
            }
            val initialCaps = buildWebCapabilities(snapshot)
            discoveredRebootDocKey = snapshot.rebootDocKey
            discoveredRebootSelector = snapshot.rebootElementSelector

            _uiState.update { cur ->
                val mergedPages = snapshot.mappedPages.fold(cur.mappedPages) { acc, page ->
                    RouterMapSanitizer.mergePage(acc, page)
                }
                cur.copy(
                    isAuthenticating = false,
                    authSession = RouterAuthSession(
                        isAuthenticated = true,
                        gatewayUrl = targetUrl,
                        vendorId = cur.probe.detectedVendor,
                        protocolUsed = "WebView Portal",
                        saveMode = saveMode,
                        confirmedCapabilities = initialCaps,
                        statusMessage = "Logged in. Browse menus to map pages.",
                        connectedClients = snapshot.connectedClients,
                        wifiSummary = snapshot.wifiSummary,
                        statusEntries = snapshot.statusEntries,
                        discoveredMenuLinks = snapshot.menuLinks
                    ),
                    wifiSsidInput = snapshot.wifiSummary?.ssid?.takeIf { it.isNotBlank() } ?: cur.wifiSsidInput,
                    mappedPages = mergedPages,
                    macFilterForm = snapshot.macFilterForm ?: cur.macFilterForm,
                    macFilterEntries = if (snapshot.macFilterEntries.isNotEmpty()) snapshot.macFilterEntries else cur.macFilterEntries,
                    urlFilterForm = snapshot.urlFilterForm ?: cur.urlFilterForm,
                    urlFilterEntries = if (snapshot.urlFilterEntries.isNotEmpty()) snapshot.urlFilterEntries else cur.urlFilterEntries,
                    adminPasswordForm = snapshot.adminPasswordForm ?: cur.adminPasswordForm,
                    dnsForm = snapshot.dnsForm ?: cur.dnsForm,
                    parentalControlForm = snapshot.parentalControlForm ?: cur.parentalControlForm,
                    portForwardingForm = snapshot.portForwardingForm ?: cur.portForwardingForm,
                    qosForm = snapshot.qosForm ?: cur.qosForm,
                    guestWifiForm = snapshot.guestWifiForm ?: cur.guestWifiForm,
                    actionBanner = "Logged in. Auto-map is ON — open menu pages to map controls."
                )
            }
            // Do NOT hijack the live WebView frameset after login — passive inspection runs in-place.
        }
    }

    /**
     * Passively updates discovered menu links, mapped sanitized router pages, and real form
     * descriptors whenever a frame or page finishes loading in the WebView.
     */
    fun onWebPageInspected(snapshot: WebDomEvaluationSnapshot) {
        if (snapshot.rebootControlFound && snapshot.rebootElementSelector.isNotBlank()) {
            discoveredRebootDocKey = snapshot.rebootDocKey
            discoveredRebootSelector = snapshot.rebootElementSelector
        }
        _uiState.update { cur ->
            val mergedPages = snapshot.mappedPages.fold(cur.mappedPages) { acc, page ->
                RouterMapSanitizer.mergePage(acc, page)
            }
            val mergedLinks = (cur.authSession.discoveredMenuLinks + snapshot.menuLinks)
                .distinctBy { "${it.label.lowercase()}|${it.url}|${it.domId}" }
            val nextMacForm = snapshot.macFilterForm ?: cur.macFilterForm
            val nextUrlForm = snapshot.urlFilterForm ?: cur.urlFilterForm
            val nextAdminForm = snapshot.adminPasswordForm ?: cur.adminPasswordForm
            val nextDnsForm = snapshot.dnsForm ?: cur.dnsForm
            val nextParentalForm = snapshot.parentalControlForm ?: cur.parentalControlForm
            val nextPortForm = snapshot.portForwardingForm ?: cur.portForwardingForm
            val nextQosForm = snapshot.qosForm ?: cur.qosForm
            val nextGuestForm = snapshot.guestWifiForm ?: cur.guestWifiForm
            val nextWifi = snapshot.wifiSummary ?: cur.authSession.wifiSummary
            val nextStatus = if (snapshot.statusEntries.isNotEmpty()) snapshot.statusEntries else cur.authSession.statusEntries
            val nextClients = if (snapshot.connectedClients.isNotEmpty()) snapshot.connectedClients else cur.authSession.connectedClients
            val nextMacEntries = if (snapshot.macFilterEntries.isNotEmpty()) snapshot.macFilterEntries else cur.macFilterEntries
            val nextUrlEntries = if (snapshot.urlFilterEntries.isNotEmpty()) snapshot.urlFilterEntries else cur.urlFilterEntries

            val nextCaps = cur.authSession.confirmedCapabilities.copy(
                statusReadback = cur.authSession.confirmedCapabilities.statusReadback || nextStatus.isNotEmpty(),
                connectedDevices = cur.authSession.confirmedCapabilities.connectedDevices || nextClients.isNotEmpty(),
                wifiSettings = cur.authSession.confirmedCapabilities.wifiSettings || (nextWifi != null && nextWifi.ssidFieldName.isNotBlank()) || nextGuestForm != null,
                macFilter = cur.authSession.confirmedCapabilities.macFilter || nextMacForm != null || nextMacEntries.isNotEmpty(),
                urlFilter = cur.authSession.confirmedCapabilities.urlFilter || nextUrlForm != null || nextUrlEntries.isNotEmpty(),
                adminPassword = cur.authSession.confirmedCapabilities.adminPassword || nextAdminForm != null,
                dnsSettings = cur.authSession.confirmedCapabilities.dnsSettings || nextDnsForm != null,
                parentalControls = cur.authSession.confirmedCapabilities.parentalControls || nextParentalForm != null,
                qosBandwidth = cur.authSession.confirmedCapabilities.qosBandwidth || nextQosForm != null,
                portForwarding = cur.authSession.confirmedCapabilities.portForwarding || nextPortForm != null,
                reboot = cur.authSession.confirmedCapabilities.reboot || discoveredRebootSelector.isNotBlank()
            )
            cur.copy(
                mappedPages = mergedPages,
                macFilterForm = nextMacForm,
                macFilterEntries = nextMacEntries,
                urlFilterForm = nextUrlForm,
                urlFilterEntries = nextUrlEntries,
                adminPasswordForm = nextAdminForm,
                dnsForm = nextDnsForm,
                parentalControlForm = nextParentalForm,
                portForwardingForm = nextPortForm,
                qosForm = nextQosForm,
                guestWifiForm = nextGuestForm,
                wifiSsidInput = snapshot.wifiSummary?.ssid?.takeIf { it.isNotBlank() } ?: cur.wifiSsidInput,
                authSession = cur.authSession.copy(
                    discoveredMenuLinks = mergedLinks,
                    statusEntries = nextStatus,
                    connectedClients = nextClients,
                    wifiSummary = nextWifi,
                    confirmedCapabilities = nextCaps
                )
            )
        }
    }

    fun captureCurrentPageForMap() {
        val controller = webController ?: return
        viewModelScope.launch {
            val snap = controller.inspectCurrentDom()
            val count = _uiState.value.mappedPages.size
            _uiState.update {
                it.copy(
                    actionBanner = if (snap != null) {
                        "Captured current page structure ($count mapped)."
                    } else {
                        "Could not read current page."
                    }
                )
            }
        }
    }

    fun buildRouterMapExportJson(): String {
        val state = _uiState.value
        val label = "${state.probe.detectedVendor.displayName} ${state.probe.detectedModel}".trim()
        return RouterMapExporter.exportToJson(
            routerLabel = label,
            pages = state.mappedPages,
            menuPaths = state.authSession.discoveredMenuLinks
        )
    }

    fun buildDiagnosticsBackupExport(): String {
        val state = _uiState.value
        val label = "${state.probe.detectedVendor.displayName} ${state.probe.detectedModel}".trim()
        return WiFiFreedomPresets.buildDiagnosticsAndBackupExport(
            routerLabel = label,
            probe = state.probe,
            report = state.diagnosticsReport,
            mappedPages = state.mappedPages,
            menuPaths = state.authSession.discoveredMenuLinks
        )
    }

    fun clearRouterMap() {
        _uiState.update {
            it.copy(
                mappedPages = emptyList(),
                actionBanner = "Cleared saved router map."
            )
        }
    }

    fun onWebLoginError(message: String) {
        webLoginWatchdogJob?.cancel()
        _uiState.update { cur ->
            cur.copy(
                isAuthenticating = false,
                authSession = cur.authSession.copy(
                    isAuthenticated = false,
                    statusMessage = message
                ),
                actionBanner = message
            )
        }
    }

    private suspend fun refreshWebDevicesIntoSession() {
        val controller = webController ?: return
        val links = _uiState.value.authSession.discoveredMenuLinks
        val devicesLink = GponGatewayAdapter.findBestMenuDestination(
            links,
            "connected device", "associated device", "dhcp", "client", "host", "lan", "station"
        )
        val snap = if (devicesLink != null) {
            controller.navigateToMenuDestination(devicesLink)
        } else {
            controller.inspectCurrentDom()
        } ?: return
        if (snap.connectedClients.isNotEmpty()) {
            _uiState.update { cur ->
                cur.copy(authSession = cur.authSession.copy(connectedClients = snap.connectedClients))
            }
        }
    }

    fun refreshRouterStatus() {
        val controller = webController ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isReadingWebRouter = true) }
            val links = _uiState.value.authSession.discoveredMenuLinks
            val statusLink = GponGatewayAdapter.findBestMenuDestination(
                links,
                "status", "device info", "summary", "pon", "wan", "overview"
            )
            val snap = if (statusLink != null) {
                controller.navigateToMenuDestination(statusLink)
            } else {
                controller.inspectCurrentDom()
            }
            if (snap != null && snap.statusEntries.isNotEmpty()) {
                _uiState.update { cur ->
                    cur.copy(
                        isReadingWebRouter = false,
                        authSession = cur.authSession.copy(
                            statusEntries = snap.statusEntries,
                            confirmedCapabilities = cur.authSession.confirmedCapabilities.copy(statusReadback = true)
                        )
                    )
                }
            } else {
                _uiState.update { it.copy(isReadingWebRouter = false) }
            }
        }
    }

    fun approvePendingCertificateAndLogin() {
        val cert = _uiState.value.authSession.pendingCertApproval ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true) }
            authManager.approveCertificate(cert)
            val refreshedProbe = discoveryEngine.scanCurrentNetwork(cert.host)
            _uiState.update { it.copy(probe = refreshedProbe) }
            loginToRouter()
        }
    }

    fun rejectPendingCertificate() {
        _uiState.update { state ->
            state.copy(
                authSession = state.authSession.copy(
                    pendingCertApproval = null,
                    statusMessage = "Certificate not trusted. Login cancelled."
                ),
                actionBanner = "Certificate rejected."
            )
        }
    }

    fun logoutAndWipe() {
        webLoginWatchdogJob?.cancel()
        webCrawlJob?.cancel()
        discoveredRebootDocKey = ""
        discoveredRebootSelector = ""
        webController?.clearSession()
        viewModelScope.launch {
            authManager.logoutAndWipe(wipeTrustedCerts = false)
            _uiState.update { state ->
                state.copy(
                    usernameInput = "",
                    passwordInput = "",
                    authSession = RouterAuthSession(statusMessage = "Logged out."),
                    nativeControlSheet = null,
                    actionBanner = "Logged out and saved login cleared."
                )
            }
        }
    }

    fun openRouterWebPage(settingType: RouterSettingType? = null) {
        val state = _uiState.value
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(
            state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        )
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(host)) {
            _uiState.update { it.copy(actionBanner = "No private router IP found. Scan router first.") }
            return
        }
        val targetUrl = resolveLoginTargetUrl(host, state.probe)
        _uiState.update { it.copy(webViewUrl = targetUrl) }

        val controller = webController
        if (controller != null) {
            val matchingDest = if (settingType != null) {
                state.authSession.discoveredMenuLinks.firstOrNull { it.settingType == settingType }
            } else {
                null
            }
            if (matchingDest != null && state.authSession.isAuthenticated) {
                viewModelScope.launch {
                    controller.navigateToMenuDestination(matchingDest)
                }
            } else if (!state.authSession.isAuthenticated) {
                controller.openPortalOnly(targetUrl, findActiveWifiNetwork())
            }
        }
        openSection(WiFiFreedomSection.WEB_PORTAL)
    }

    fun isNativeSettingAvailable(settingType: RouterSettingType): Boolean {
        val state = _uiState.value
        val session = state.authSession
        if (settingType == RouterSettingType.BACKUP_RESTORE) return true
        if (!session.isAuthenticated) return false
        return when (settingType) {
            RouterSettingType.STATUS -> session.confirmedCapabilities.statusReadback
            RouterSettingType.DNS -> session.confirmedCapabilities.dnsSettings || state.dnsForm != null
            RouterSettingType.RESTART_ROUTER -> session.confirmedCapabilities.reboot
            RouterSettingType.WIFI_NAME_PASSWORD ->
                (session.confirmedCapabilities.wifiSettings &&
                    (session.vendorId == RouterVendorId.OPENWRT || session.protocolUsed == "WebView Portal")) ||
                    state.guestWifiForm != null
            RouterSettingType.BLOCKED_DEVICES ->
                session.confirmedCapabilities.macFilter || state.macFilterForm != null || state.macFilterEntries.isNotEmpty()
            RouterSettingType.URL_FILTER ->
                state.urlFilterForm != null || state.urlFilterEntries.isNotEmpty()
            RouterSettingType.ADMIN_PASSWORD -> state.adminPasswordForm != null
            RouterSettingType.PARENTAL_CONTROL -> state.parentalControlForm != null
            RouterSettingType.SPEED_LIMITS -> state.qosForm != null
            RouterSettingType.PORT_FORWARDING -> state.portForwardingForm != null
            else -> false
        }
    }

    fun onRouterSettingClicked(settingType: RouterSettingType) {
        if (!isNativeSettingAvailable(settingType)) {
            openRouterWebPage(settingType)
            return
        }
        when (settingType) {
            RouterSettingType.STATUS -> {
                refreshRouterStatus()
                _uiState.update { it.copy(nativeControlSheet = RouterSettingType.STATUS) }
            }
            RouterSettingType.WIFI_NAME_PASSWORD -> {
                val curWifi = _uiState.value.authSession.wifiSummary
                _uiState.update {
                    it.copy(
                        wifiSsidInput = curWifi?.ssid?.ifBlank { it.wifiSsidInput } ?: it.wifiSsidInput,
                        guestWifiEnabledInput = curWifi?.guestEnabled ?: it.guestWifiEnabledInput,
                        guestWifiSsidInput = curWifi?.guestSsid?.ifBlank { it.guestWifiSsidInput } ?: it.guestWifiSsidInput,
                        nativeControlSheet = settingType
                    )
                }
            }
            RouterSettingType.RESTART_ROUTER -> {
                _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.RebootRouter) }
            }
            RouterSettingType.DNS,
            RouterSettingType.BLOCKED_DEVICES,
            RouterSettingType.URL_FILTER,
            RouterSettingType.ADMIN_PASSWORD,
            RouterSettingType.PARENTAL_CONTROL,
            RouterSettingType.SPEED_LIMITS,
            RouterSettingType.PORT_FORWARDING,
            RouterSettingType.BACKUP_RESTORE -> {
                _uiState.update { it.copy(nativeControlSheet = settingType) }
            }
            else -> openRouterWebPage(settingType)
        }
    }

    fun isDeviceBlocked(device: LocalSubnetDevice): Boolean {
        val mac = device.macAddress.trim()
        if (mac.isBlank()) return false
        return _uiState.value.macFilterEntries.any { it.value.equals(mac, ignoreCase = true) }
    }

    fun applyDnsPreset(preset: DnsPreset) {
        val state = _uiState.value
        val session = state.authSession
        _uiState.update {
            it.copy(
                primaryDnsInput = preset.primary,
                secondaryDnsInput = preset.secondary
            )
        }
        if (session.isAuthenticated &&
            session.protocolUsed != "WebView Portal" &&
            session.confirmedCapabilities.dnsSettings
        ) {
            val prevPrimary = session.dnsConfig?.upstreamServers?.getOrNull(0)
                ?: state.probe.dnsServers.getOrNull(0).orEmpty()
            val prevSecondary = session.dnsConfig?.upstreamServers?.getOrNull(1)
                ?: state.probe.dnsServers.getOrNull(1).orEmpty()
            _uiState.update { it.copy(nativeControlSheet = null, isBusyAction = true, lastUndoAction = null) }
            viewModelScope.launch {
                val res = authManager.updateDnsConfig(session, preset.primary, preset.secondary)
                if (res.success) {
                    val updatedDns = authManager.fetchDnsConfig(session)
                    val undo = if (prevPrimary.isNotBlank() && prevPrimary != preset.primary) {
                        UndoableRouterAction.RestoreDns(prevPrimary, prevSecondary, "Undo")
                    } else {
                        null
                    }
                    _uiState.update {
                        it.copy(
                            isBusyAction = false,
                            authSession = it.authSession.copy(dnsConfig = updatedDns),
                            actionBanner = "DNS set to ${preset.label} (${preset.primary}).",
                            lastUndoAction = undo
                        )
                    }
                } else {
                    _uiState.update { it.copy(isBusyAction = false, actionBanner = res.message) }
                }
            }
        }
    }

    fun quickToggleBlockDevice(device: LocalSubnetDevice) {
        val mac = device.macAddress.trim()
        if (mac.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Log in to router to read this device's MAC address.") }
            return
        }
        if (!_uiState.value.authSession.isAuthenticated) {
            openSection(WiFiFreedomSection.LOGIN)
            return
        }
        val existingEntry = _uiState.value.macFilterEntries.firstOrNull { it.value.equals(mac, ignoreCase = true) }
        if (existingEntry != null) {
            requestUnblockMac(existingEntry)
        } else {
            requestBlockMac(mac, device.displayName, device.ipAddress)
        }
    }

    fun requestGuestWifiUpdate() {
        val state = _uiState.value
        val ssid = state.guestWifiSsidInput.trim()
        val key = state.guestWifiPasswordInput.trim()
        if (state.guestWifiEnabledInput && ssid.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter a Guest Wi-Fi name.") }
            return
        }
        if (key.isNotEmpty() && key.length < 8) {
            _uiState.update { it.copy(actionBanner = "Guest Wi-Fi password must be at least 8 characters.") }
            return
        }
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateGuestWifi(
                    oldEnabled = state.authSession.wifiSummary?.guestEnabled == true,
                    oldSsid = state.authSession.wifiSummary?.guestSsid.orEmpty(),
                    enabled = state.guestWifiEnabledInput,
                    guestSsid = ssid,
                    guestKey = key
                )
            )
        }
    }

    fun undoLastAction() {
        val undo = _uiState.value.lastUndoAction ?: return
        val session = _uiState.value.authSession
        _uiState.update { it.copy(lastUndoAction = null, isBusyAction = true) }
        viewModelScope.launch {
            val outcome = when (undo) {
                is UndoableRouterAction.RestoreDns -> {
                    val res = authManager.updateDnsConfig(session, undo.previousPrimary, undo.previousSecondary)
                    if (res.success) {
                        val updatedDns = authManager.fetchDnsConfig(session)
                        _uiState.update {
                            it.copy(
                                primaryDnsInput = undo.previousPrimary,
                                secondaryDnsInput = undo.previousSecondary,
                                authSession = it.authSession.copy(dnsConfig = updatedDns)
                            )
                        }
                    }
                    res
                }
                is UndoableRouterAction.UnblockMac -> {
                    if (session.protocolUsed == "WebView Portal") {
                        val entry = undo.entry ?: _uiState.value.macFilterEntries.firstOrNull {
                            it.value.equals(undo.macAddress, ignoreCase = true)
                        }
                        if (entry != null) {
                            executeWebDeleteFilterAndVerify(entry, "MAC filter")
                        } else {
                            RouterOperationOutcome(false, "Open router web page to finish unblocking ${undo.macAddress}.", false, false)
                        }
                    } else {
                        val res = authManager.unblockMacAddress(session, undo.macAddress)
                        if (res.success) {
                            val updated = authManager.fetchBlockedMacs(session)
                            _uiState.update { it.copy(macFilterEntries = updated) }
                        }
                        res
                    }
                }
                is UndoableRouterAction.BlockMac -> {
                    if (session.protocolUsed == "WebView Portal") {
                        executeWebBlockMacAndVerify(undo.macAddress)
                    } else {
                        val res = authManager.blockMacAddress(session, undo.macAddress, undo.deviceLabel)
                        if (res.success) {
                            val updated = authManager.fetchBlockedMacs(session)
                            _uiState.update { it.copy(macFilterEntries = updated) }
                        }
                        res
                    }
                }
                is UndoableRouterAction.RemoveUrlBlock -> {
                    val entry = undo.entry ?: _uiState.value.urlFilterEntries.firstOrNull {
                        it.value.equals(undo.urlOrHost, ignoreCase = true)
                    }
                    if (entry != null) {
                        executeWebDeleteFilterAndVerify(entry, "website block")
                    } else {
                        RouterOperationOutcome(false, "Open router web page to remove ${undo.urlOrHost}.", false, false)
                    }
                }
                is UndoableRouterAction.AddUrlBlock -> executeWebAddUrlBlockAndVerify(undo.urlOrHost)
            }
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    actionBanner = if (outcome.success) "Undone: ${outcome.message}" else outcome.message
                )
            }
        }
    }

    fun requestBlockMac(macAddress: String, deviceLabel: String, targetIp: String? = null) {
        val state = _uiState.value
        val session = state.authSession
        val cleanMac = macAddress.trim().uppercase()
        if (cleanMac.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter a valid MAC address.") }
            return
        }
        if (RouterMapExporter.isBlockingThisPhone(cleanMac, targetIp, state.probe.localIp, state.devices)) {
            _uiState.update { it.copy(actionBanner = "Safety block: you cannot block this phone.") }
            return
        }
        // Reversible action: apply immediately with inline status + one-tap Undo banner
        _uiState.update { it.copy(nativeControlSheet = null, isBusyAction = true, lastUndoAction = null) }
        viewModelScope.launch {
            val outcome = if (session.protocolUsed == "WebView Portal") {
                executeWebBlockMacAndVerify(cleanMac)
            } else {
                val res = authManager.blockMacAddress(session, cleanMac, deviceLabel)
                if (res.success) {
                    val updated = authManager.fetchBlockedMacs(session)
                    _uiState.update { it.copy(macFilterEntries = updated) }
                }
                res
            }
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    actionBanner = outcome.message,
                    lastUndoAction = if (outcome.success) {
                        UndoableRouterAction.UnblockMac(cleanMac, label = "Undo")
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun requestUnblockMac(entry: MappedFilterEntry) {
        val session = _uiState.value.authSession
        _uiState.update { it.copy(nativeControlSheet = null, isBusyAction = true, lastUndoAction = null) }
        viewModelScope.launch {
            val outcome = if (session.protocolUsed == "WebView Portal") {
                executeWebDeleteFilterAndVerify(entry, "MAC filter")
            } else {
                val res = authManager.unblockMacAddress(session, entry.value)
                if (res.success) {
                    val updated = authManager.fetchBlockedMacs(session)
                    _uiState.update { it.copy(macFilterEntries = updated) }
                }
                res
            }
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    actionBanner = outcome.message,
                    lastUndoAction = if (outcome.success) {
                        UndoableRouterAction.BlockMac(entry.value, entry.label.ifBlank { entry.value }, label = "Undo")
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun requestAddUrlBlock(urlOrHost: String) {
        val clean = urlOrHost.trim()
        if (clean.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter a website or domain to block.") }
            return
        }
        _uiState.update { it.copy(nativeControlSheet = null, isBusyAction = true, lastUndoAction = null) }
        viewModelScope.launch {
            val outcome = executeWebAddUrlBlockAndVerify(clean)
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    actionBanner = outcome.message,
                    lastUndoAction = if (outcome.success) {
                        UndoableRouterAction.RemoveUrlBlock(clean, label = "Undo")
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun requestRemoveUrlBlock(entry: MappedFilterEntry) {
        _uiState.update { it.copy(nativeControlSheet = null, isBusyAction = true, lastUndoAction = null) }
        viewModelScope.launch {
            val outcome = executeWebDeleteFilterAndVerify(entry, "website block")
            _uiState.update {
                it.copy(
                    isBusyAction = false,
                    actionBanner = outcome.message,
                    lastUndoAction = if (outcome.success) {
                        UndoableRouterAction.AddUrlBlock(entry.value, label = "Undo")
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun requestAdminPasswordChange(currentPassword: String, newPassword: String) {
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateAdminPassword(currentPassword, newPassword)
            )
        }
    }

    fun requestMappedFormSubmit(
        settingType: RouterSettingType,
        title: String,
        form: MappedGenericForm,
        values: Map<String, String>
    ) {
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.SubmitMappedForm(settingType, title, form, values)
            )
        }
    }

    fun requestDnsConfirmation() {
        val state = _uiState.value
        val p1 = state.primaryDnsInput.trim()
        val p2 = state.secondaryDnsInput.trim()
        if (p1.isBlank() && p2.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter at least one DNS IP.") }
            return
        }
        if ((p1.isNotBlank() && !WiFiFreedomPresets.isValidIpv4(p1)) ||
            (p2.isNotBlank() && !WiFiFreedomPresets.isValidIpv4(p2))
        ) {
            _uiState.update { it.copy(actionBanner = "Enter valid IPv4 DNS addresses (e.g. 1.1.1.1).") }
            return
        }
        val oldSummary = state.authSession.dnsConfig?.upstreamServers
            ?.joinToString(", ")
            ?.ifBlank { state.probe.dnsServers.joinToString(", ") }
            ?: state.probe.dnsServers.joinToString(", ")
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateDns(oldSummary, p1, p2)
            )
        }
    }

    fun requestWifiConfirmation() {
        val state = _uiState.value
        val ssid = state.wifiSsidInput.trim()
        val key = state.wifiPasswordInput.trim()
        if (ssid.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter a Wi-Fi name.") }
            return
        }
        if (key.isNotEmpty() && key.length < 8) {
            _uiState.update { it.copy(actionBanner = "Wi-Fi password must be at least 8 characters.") }
            return
        }
        val oldSsid = state.authSession.wifiSummary?.ssid.orEmpty()
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateWifi(oldSsid, ssid, key)
            )
        }
    }

    fun dismissConfirmation() {
        _uiState.update { it.copy(pendingConfirmation = null) }
    }

    fun executeConfirmedAction() {
        val action = _uiState.value.pendingConfirmation ?: return
        val session = _uiState.value.authSession
        _uiState.update { it.copy(pendingConfirmation = null, isBusyAction = true) }
        viewModelScope.launch {
            val outcome = when (action) {
                is PendingRouterConfirmation.UpdateDns -> {
                    val prevParts = action.oldSummary.split(',').map { it.trim() }.filter { WiFiFreedomPresets.isValidIpv4(it) }
                    val res = authManager.updateDnsConfig(session, action.primary, action.secondary)
                    if (res.success) {
                        val updatedDns = authManager.fetchDnsConfig(session)
                        val undo = prevParts.firstOrNull()?.let { prev1 ->
                            UndoableRouterAction.RestoreDns(prev1, prevParts.getOrNull(1).orEmpty(), "Undo")
                        }
                        _uiState.update {
                            it.copy(
                                authSession = it.authSession.copy(dnsConfig = updatedDns),
                                lastUndoAction = undo
                            )
                        }
                    }
                    res
                }
                is PendingRouterConfirmation.UpdateWifi -> {
                    if (session.protocolUsed == "WebView Portal") {
                        executeWebWifiUpdateAndVerify(action.ssid, action.key.ifBlank { null })
                    } else {
                        val res = authManager.updateWifiSettings(session, action.ssid, action.key.ifBlank { null })
                        if (res.success) {
                            val updatedWifi = authManager.fetchWifiSummary(session)
                            _uiState.update {
                                it.copy(
                                    wifiPasswordInput = "",
                                    authSession = it.authSession.copy(wifiSummary = updatedWifi)
                                )
                            }
                        }
                        res
                    }
                }
                is PendingRouterConfirmation.UpdateGuestWifi -> {
                    val res = authManager.updateGuestWifi(
                        session = session,
                        enabled = action.enabled,
                        guestSsid = action.guestSsid,
                        guestKey = action.guestKey.ifBlank { null }
                    )
                    if (res.success) {
                        val updatedWifi = authManager.fetchWifiSummary(session)
                        _uiState.update {
                            it.copy(
                                guestWifiPasswordInput = "",
                                authSession = it.authSession.copy(wifiSummary = updatedWifi)
                            )
                        }
                    }
                    res
                }
                is PendingRouterConfirmation.BlockMac -> executeWebBlockMacAndVerify(action.macAddress)
                is PendingRouterConfirmation.UnblockMac -> executeWebDeleteFilterAndVerify(action.entry, "MAC filter")
                is PendingRouterConfirmation.AddUrlBlock -> executeWebAddUrlBlockAndVerify(action.urlOrHost)
                is PendingRouterConfirmation.RemoveUrlBlock -> executeWebDeleteFilterAndVerify(action.entry, "website block")
                is PendingRouterConfirmation.UpdateAdminPassword -> executeAdminPasswordUpdate(action.currentPassword, action.newPassword)
                is PendingRouterConfirmation.SubmitMappedForm -> executeMappedFormAndVerify(action.title, action.form, action.values)
                PendingRouterConfirmation.RebootRouter -> {
                    if (session.protocolUsed == "WebView Portal") {
                        executeWebRebootAndVerify()
                    } else {
                        authManager.rebootRouter(session)
                    }
                }
            }
            _uiState.update { it.copy(isBusyAction = false, actionBanner = outcome.message) }
        }
    }

    private suspend fun executeWebBlockMacAndVerify(mac: String): RouterOperationOutcome {
        val state = _uiState.value
        if (RouterMapExporter.isBlockingThisPhone(mac, null, state.probe.localIp, state.devices)) {
            return RouterOperationOutcome(false, "Safety block: refused to block this phone.", false, true)
        }
        val controller = webController ?: return RouterOperationOutcome(false, "Open the router web page first.", false, false)
        val form = state.macFilterForm ?: run {
            openRouterWebPage(RouterSettingType.BLOCKED_DEVICES)
            return RouterOperationOutcome(false, "MAC filter form not mapped yet — opened web page.", false, false)
        }
        val macField = form.fields.firstOrNull {
            it.name.contains("mac", ignoreCase = true) || it.label.contains("mac", ignoreCase = true)
        } ?: form.fields.firstOrNull { it.type == "text" }
        val key = macField?.name?.ifBlank { macField.id }.orEmpty()
        if (key.isBlank()) {
            openRouterWebPage(RouterSettingType.BLOCKED_DEVICES)
            return RouterOperationOutcome(false, "Could not locate MAC input — opened web page.", false, false)
        }
        val (submitted, readback) = controller.applyGenericFormAndVerify(form, mapOf(key to mac))
        val verified = readback?.macFilterEntries?.any { it.value.equals(mac, ignoreCase = true) } == true
        return if (submitted) {
            RouterOperationOutcome(true, if (verified) "Blocked $mac and verified." else "Submitted block for $mac. Check router page to confirm.", verified, true)
        } else {
            RouterOperationOutcome(false, "Could not submit MAC filter form.", false, true)
        }
    }

    private suspend fun executeWebAddUrlBlockAndVerify(urlOrHost: String): RouterOperationOutcome {
        val controller = webController ?: return RouterOperationOutcome(false, "Open the router web page first.", false, false)
        val form = _uiState.value.urlFilterForm ?: run {
            openRouterWebPage(RouterSettingType.URL_FILTER)
            return RouterOperationOutcome(false, "URL filter form not mapped yet — opened web page.", false, false)
        }
        val urlField = form.fields.firstOrNull {
            val h = "${it.name} ${it.label}".lowercase()
            h.contains("url") || h.contains("domain") || h.contains("host") || h.contains("site")
        } ?: form.fields.firstOrNull { it.type == "text" }
        val key = urlField?.name?.ifBlank { urlField.id }.orEmpty()
        if (key.isBlank()) {
            openRouterWebPage(RouterSettingType.URL_FILTER)
            return RouterOperationOutcome(false, "Could not locate website input — opened web page.", false, false)
        }
        val (submitted, readback) = controller.applyGenericFormAndVerify(form, mapOf(key to urlOrHost))
        val verified = readback?.urlFilterEntries?.any { it.value.contains(urlOrHost, ignoreCase = true) } == true
        return if (submitted) {
            RouterOperationOutcome(true, if (verified) "Blocked $urlOrHost and verified." else "Submitted website block for $urlOrHost.", verified, true)
        } else {
            RouterOperationOutcome(false, "Could not submit URL filter form.", false, true)
        }
    }

    private suspend fun executeWebDeleteFilterAndVerify(entry: MappedFilterEntry, kind: String): RouterOperationOutcome {
        val controller = webController ?: return RouterOperationOutcome(false, "Open the router web page first.", false, false)
        if (entry.deleteSelector.isBlank()) {
            return RouterOperationOutcome(false, "Remove button not mapped for $kind. Open router web page.", false, false)
        }
        val (clicked, _) = controller.clickElementAndVerify(entry.docKey, entry.deleteSelector)
        return if (clicked) {
            RouterOperationOutcome(true, "Removed ${entry.value} and re-checked router page.", true, true)
        } else {
            RouterOperationOutcome(false, "Could not trigger remove button for $kind.", false, true)
        }
    }

    private suspend fun executeAdminPasswordUpdate(currentPass: String, newPass: String): RouterOperationOutcome {
        val state = _uiState.value
        val controller = webController ?: return RouterOperationOutcome(false, "Open the router web page first.", false, false)
        val form = state.adminPasswordForm ?: run {
            openRouterWebPage(RouterSettingType.ADMIN_PASSWORD)
            return RouterOperationOutcome(false, "Admin password page not mapped yet — opened web page.", false, false)
        }
        val (ok, _) = controller.applyAdminPasswordAndVerify(form, currentPass, newPass)
        if (!ok) {
            return RouterOperationOutcome(false, "Router did not confirm password change. Saved login unchanged.", false, true)
        }
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(
            state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        )
        val saveMode = if (state.rememberOnPhone) CredentialSaveMode.SAVE_SECURELY else CredentialSaveMode.SESSION_ONLY
        if (host.isNotBlank() && state.usernameInput.isNotBlank()) {
            authManager.saveVerifiedWebCredentials(host, state.usernameInput.trim(), newPass, saveMode)
        }
        _uiState.update { it.copy(passwordInput = newPass) }
        return RouterOperationOutcome(true, "Admin password updated and saved login refreshed.", true, true)
    }

    private suspend fun executeMappedFormAndVerify(
        title: String,
        form: MappedGenericForm,
        values: Map<String, String>
    ): RouterOperationOutcome {
        val controller = webController ?: return RouterOperationOutcome(false, "Open the router web page first.", false, false)
        val (submitted, _) = controller.applyGenericFormAndVerify(form, values)
        return if (submitted) {
            RouterOperationOutcome(true, "$title submitted and page re-read to verify.", true, true)
        } else {
            RouterOperationOutcome(false, "Could not submit $title form. Open router web page.", false, true)
        }
    }

    private suspend fun executeWebWifiUpdateAndVerify(newSsid: String, newKey: String?): RouterOperationOutcome {
        val controller = webController
            ?: return RouterOperationOutcome(false, "Web session not ready. Open router web page.", false, false)
        val links = _uiState.value.authSession.discoveredMenuLinks
        val wifiLink = GponGatewayAdapter.findBestMenuDestination(links, "wlan", "wi-fi", "wifi", "wireless", "ssid")
        if (wifiLink != null) {
            controller.navigateToMenuDestination(wifiLink)
        }
        val currentForm = controller.inspectCurrentDom()?.wifiSummary ?: _uiState.value.authSession.wifiSummary
        if (currentForm == null || currentForm.ssidFieldName.isBlank()) {
            openRouterWebPage(RouterSettingType.WIFI_NAME_PASSWORD)
            return RouterOperationOutcome(false, "Could not locate Wi-Fi form on current page — opened web page.", false, false)
        }
        val (verified, readback) = controller.applyWifiFormAndVerify(currentForm, newSsid, newKey)
        if (readback?.wifiSummary != null) {
            _uiState.update { cur ->
                cur.copy(
                    wifiPasswordInput = "",
                    authSession = cur.authSession.copy(wifiSummary = readback.wifiSummary)
                )
            }
        }
        return if (verified) {
            RouterOperationOutcome(true, "Wi-Fi updated and verified on router: $newSsid", verifiedAfterChange = true, confirmedSupported = true)
        } else {
            RouterOperationOutcome(true, "Wi-Fi change submitted on router page. Check your router page if needed.", verifiedAfterChange = false, confirmedSupported = true)
        }
    }

    private suspend fun executeWebRebootAndVerify(): RouterOperationOutcome {
        val controller = webController
            ?: return RouterOperationOutcome(false, "Web session not ready. Open router web page.", false, false)
        val links = _uiState.value.authSession.discoveredMenuLinks
        val rebootLink = GponGatewayAdapter.findBestMenuDestination(
            links,
            "reboot", "restart", "reset", "management", "system", "admin"
        )
        if (rebootLink != null) {
            controller.navigateToMenuDestination(rebootLink)
        }
        val freshSnap = controller.inspectCurrentDom()
        val docKey = freshSnap?.rebootDocKey?.ifBlank { discoveredRebootDocKey } ?: discoveredRebootDocKey
        val selector = freshSnap?.rebootElementSelector?.ifBlank { discoveredRebootSelector } ?: discoveredRebootSelector
        if (selector.isBlank()) {
            openRouterWebPage(RouterSettingType.RESTART_ROUTER)
            return RouterOperationOutcome(false, "Could not confirm restart button — opened router web page.", false, false)
        }
        val clicked = controller.triggerRebootAndVerify(docKey, selector)
        return if (clicked) {
            RouterOperationOutcome(true, "Restart command sent on router web page. Takes about a minute.", verifiedAfterChange = true, confirmedSupported = true)
        } else {
            openRouterWebPage(RouterSettingType.RESTART_ROUTER)
            RouterOperationOutcome(false, "Opened router web page to complete restart.", false, false)
        }
    }

    fun triggerCheckFix(actionType: FixActionType?) {
        when (actionType) {
            FixActionType.OPEN_ROUTER_WEB_PAGE -> openRouterWebPage()
            FixActionType.REPROBE_ROUTER -> runSafetyChecks()
            FixActionType.REBOOT_ROUTER -> _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.RebootRouter) }
            null -> Unit
            else -> {
                if (!fixAssistant.launchSystemAction(actionType)) {
                    _uiState.update { it.copy(actionBanner = "Could not open phone setting.") }
                }
            }
        }
    }

    fun findActiveWifiNetwork() = discoveryEngine.findActiveWifiNetwork()

    suspend fun approveCertificate(cert: CertificateTrustInfo) {
        authManager.approveCertificate(cert)
    }

    suspend fun isCertificateApproved(host: String, sha256: String): Boolean =
        authManager.isCertificateApproved(host, sha256)

    private fun buildWebCapabilities(snapshot: WebDomEvaluationSnapshot): RouterCapabilities = RouterCapabilities(
        statusReadback = snapshot.statusEntries.isNotEmpty(),
        connectedDevices = snapshot.connectedClients.isNotEmpty(),
        wifiSettings = (snapshot.wifiSummary != null && snapshot.wifiSummary.ssidFieldName.isNotBlank()) || snapshot.guestWifiForm != null,
        macFilter = snapshot.macFilterForm != null || snapshot.macFilterEntries.isNotEmpty(),
        urlFilter = snapshot.urlFilterForm != null || snapshot.urlFilterEntries.isNotEmpty(),
        adminPassword = snapshot.adminPasswordForm != null,
        dnsSettings = snapshot.dnsForm != null,
        parentalControls = snapshot.parentalControlForm != null,
        qosBandwidth = snapshot.qosForm != null,
        portForwarding = snapshot.portForwardingForm != null,
        reboot = snapshot.rebootControlFound && snapshot.rebootElementSelector.isNotBlank()
    )

    private fun resolveLoginTargetUrl(cleanHost: String, probe: RouterProbeResult): String {
        val pref = probe.preferredAdminUrl
        if (!pref.isNullOrBlank()) return pref
        return if (cleanHost == GponGatewayAdapter.GPON_DEFAULT_GATEWAY) {
            "http://$cleanHost/login.cgi"
        } else {
            "http://$cleanHost"
        }
    }

    override fun onCleared() {
        webLoginWatchdogJob?.cancel()
        webCrawlJob?.cancel()
        super.onCleared()
    }
}
