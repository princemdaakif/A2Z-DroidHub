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
    data class UpdateDns(val primary: String, val secondary: String) : PendingRouterConfirmation
    data class UpdateWifi(val ssid: String, val key: String) : PendingRouterConfirmation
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
    val nativeControlSheet: RouterSettingType? = null,
    val pendingConfirmation: PendingRouterConfirmation? = null,
    val webViewUrl: String = "",
    val actionBanner: String? = null,
    val isBusyAction: Boolean = false
) {
    val activeSection: WiFiFreedomSection
        get() = navStack.lastOrNull() ?: WiFiFreedomSection.HOME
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

    fun selectDevice(device: LocalSubnetDevice?) {
        _uiState.update { it.copy(selectedDevice = device) }
    }

    fun dismissNativeControlSheet() {
        _uiState.update { it.copy(nativeControlSheet = null) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(actionBanner = null) }
    }

    fun scanRouter(overrideGateway: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningRouter = true, scanError = null) }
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
                    _uiState.update { cur ->
                        cur.copy(
                            authSession = session,
                            isAuthenticating = false,
                            primaryDnsInput = dnsList.getOrNull(0) ?: cur.primaryDnsInput,
                            secondaryDnsInput = dnsList.getOrNull(1) ?: cur.secondaryDnsInput,
                            wifiSsidInput = session.wifiSummary?.ssid ?: cur.wifiSsidInput,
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
                cur.copy(
                    isAuthenticating = false,
                    authSession = RouterAuthSession(
                        isAuthenticated = true,
                        gatewayUrl = targetUrl,
                        vendorId = cur.probe.detectedVendor,
                        protocolUsed = "WebView Portal",
                        saveMode = saveMode,
                        confirmedCapabilities = initialCaps,
                        statusMessage = "Logged in to ${cur.probe.detectedVendor.displayName}.",
                        connectedClients = snapshot.connectedClients,
                        wifiSummary = snapshot.wifiSummary,
                        statusEntries = snapshot.statusEntries,
                        discoveredMenuLinks = snapshot.menuLinks
                    ),
                    wifiSsidInput = snapshot.wifiSummary?.ssid?.takeIf { it.isNotBlank() } ?: cur.wifiSsidInput,
                    actionBanner = "Logged in. Reading router menu..."
                )
            }
            crawlAuthenticatedWebRouter(snapshot)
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

    private fun crawlAuthenticatedWebRouter(initialSnapshot: WebDomEvaluationSnapshot) {
        val controller = webController ?: return
        webCrawlJob?.cancel()
        webCrawlJob = viewModelScope.launch {
            _uiState.update { it.copy(isReadingWebRouter = true) }
            try {
                var allLinks = initialSnapshot.menuLinks
                var statusEntries = initialSnapshot.statusEntries
                var clients = initialSnapshot.connectedClients
                var wifiSummary = initialSnapshot.wifiSummary
                var rebootDoc = initialSnapshot.rebootDocKey
                var rebootSel = initialSnapshot.rebootElementSelector

                // Read real Status menu page if current page didn't already include status rows
                val statusLink = GponGatewayAdapter.findBestMenuDestination(
                    allLinks,
                    "status", "device info", "summary", "pon", "wan", "overview"
                )
                if (statusEntries.isEmpty() && statusLink != null) {
                    controller.navigateToMenuDestination(statusLink)?.let { snap ->
                        allLinks = (allLinks + snap.menuLinks).distinctBy { "${it.label}|${it.url}|${it.domId}" }
                        if (snap.statusEntries.isNotEmpty()) statusEntries = snap.statusEntries
                        if (snap.connectedClients.isNotEmpty()) clients = snap.connectedClients
                    }
                }

                // Read real Connected Devices / LAN / DHCP / WLAN client table if available
                val devicesLink = GponGatewayAdapter.findBestMenuDestination(
                    allLinks,
                    "connected device", "associated device", "dhcp", "client", "host", "lan", "station", "user"
                )
                if (clients.isEmpty() && devicesLink != null) {
                    controller.navigateToMenuDestination(devicesLink)?.let { snap ->
                        allLinks = (allLinks + snap.menuLinks).distinctBy { "${it.label}|${it.url}|${it.domId}" }
                        if (snap.connectedClients.isNotEmpty()) clients = snap.connectedClients
                    }
                }

                // Read real Wi-Fi settings form if linked in menu
                val wifiLink = GponGatewayAdapter.findBestMenuDestination(
                    allLinks,
                    "wlan", "wi-fi", "wifi", "wireless", "ssid"
                )
                if (wifiSummary == null && wifiLink != null) {
                    controller.navigateToMenuDestination(wifiLink)?.let { snap ->
                        allLinks = (allLinks + snap.menuLinks).distinctBy { "${it.label}|${it.url}|${it.domId}" }
                        if (snap.wifiSummary != null) wifiSummary = snap.wifiSummary
                    }
                }

                // Read real Restart / Reboot trigger if linked in menu
                val rebootLink = GponGatewayAdapter.findBestMenuDestination(
                    allLinks,
                    "reboot", "restart", "reset", "management", "system", "admin", "maintain"
                )
                if (rebootSel.isBlank() && rebootLink != null) {
                    controller.navigateToMenuDestination(rebootLink)?.let { snap ->
                        allLinks = (allLinks + snap.menuLinks).distinctBy { "${it.label}|${it.url}|${it.domId}" }
                        if (snap.rebootControlFound && snap.rebootElementSelector.isNotBlank()) {
                            rebootDoc = snap.rebootDocKey
                            rebootSel = snap.rebootElementSelector
                        }
                    }
                }

                discoveredRebootDocKey = rebootDoc
                discoveredRebootSelector = rebootSel

                val caps = RouterCapabilities(
                    statusReadback = statusEntries.isNotEmpty(),
                    connectedDevices = clients.isNotEmpty(),
                    wifiSettings = wifiSummary != null && wifiSummary.ssidFieldName.isNotBlank(),
                    reboot = rebootSel.isNotBlank()
                )
                _uiState.update { cur ->
                    val confirmedMsg = buildList {
                        if (caps.statusReadback) add("Status")
                        if (caps.connectedDevices) add("Devices")
                        if (caps.wifiSettings) add("Wi-Fi")
                        if (caps.reboot) add("Restart")
                    }
                    cur.copy(
                        isReadingWebRouter = false,
                        authSession = cur.authSession.copy(
                            confirmedCapabilities = caps,
                            statusEntries = statusEntries,
                            connectedClients = clients,
                            wifiSummary = wifiSummary,
                            discoveredMenuLinks = allLinks,
                            statusMessage = if (confirmedMsg.isNotEmpty()) {
                                "Logged in. Ready: ${confirmedMsg.joinToString(", ")}."
                            } else {
                                "Logged in via router web page."
                            }
                        ),
                        wifiSsidInput = wifiSummary?.ssid?.takeIf { it.isNotBlank() } ?: cur.wifiSsidInput,
                        actionBanner = if (confirmedMsg.isNotEmpty()) {
                            "Router ready (${confirmedMsg.joinToString(", ")})."
                        } else {
                            "Logged in on router web page."
                        }
                    )
                }
            } finally {
                _uiState.update { it.copy(isReadingWebRouter = false) }
            }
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
        val session = _uiState.value.authSession
        if (!session.isAuthenticated) return false
        return when (settingType) {
            RouterSettingType.STATUS -> session.confirmedCapabilities.statusReadback
            RouterSettingType.DNS -> session.confirmedCapabilities.dnsSettings
            RouterSettingType.RESTART_ROUTER -> session.confirmedCapabilities.reboot
            RouterSettingType.WIFI_NAME_PASSWORD ->
                session.confirmedCapabilities.wifiSettings &&
                    (session.vendorId == RouterVendorId.OPENWRT || session.protocolUsed == "WebView Portal")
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
            RouterSettingType.DNS -> {
                _uiState.update { it.copy(nativeControlSheet = settingType) }
            }
            RouterSettingType.WIFI_NAME_PASSWORD -> {
                val curSsid = _uiState.value.authSession.wifiSummary?.ssid.orEmpty()
                _uiState.update {
                    it.copy(
                        wifiSsidInput = curSsid.ifBlank { it.wifiSsidInput },
                        nativeControlSheet = settingType
                    )
                }
            }
            RouterSettingType.RESTART_ROUTER -> {
                _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.RebootRouter) }
            }
            else -> openRouterWebPage(settingType)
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
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateDns(p1, p2)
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
        _uiState.update {
            it.copy(
                nativeControlSheet = null,
                pendingConfirmation = PendingRouterConfirmation.UpdateWifi(ssid, key)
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
                    val res = authManager.updateDnsConfig(session, action.primary, action.secondary)
                    if (res.success) {
                        val updatedDns = authManager.fetchDnsConfig(session)
                        _uiState.update { it.copy(authSession = it.authSession.copy(dnsConfig = updatedDns)) }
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
        wifiSettings = snapshot.wifiSummary != null && snapshot.wifiSummary.ssidFieldName.isNotBlank(),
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
