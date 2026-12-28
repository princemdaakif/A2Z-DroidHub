package com.example.feature.wififreedom

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

    init {
        viewModelScope.launch {
            credentialManager.vaultMetaFlow.collect { meta ->
                _uiState.update { it.copy(vaultMeta = meta) }
            }
        }
        scanRouter()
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
            else -> Unit
        }
    }

    fun navigateBack(): Boolean {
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
            } catch (e: Exception) {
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
        val gw = state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        val mode = if (state.rememberOnPhone) CredentialSaveMode.SAVE_SECURELY else CredentialSaveMode.SESSION_ONLY
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, actionBanner = null) }
            val session = authManager.authenticate(
                probe = state.probe,
                gatewayInput = gw,
                username = state.usernameInput.trim(),
                password = state.passwordInput,
                saveMode = mode
            )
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

    fun openRouterWebPage() {
        val state = _uiState.value
        val host = RouterDiscoveryEngine.sanitizeGatewayHost(
            state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        )
        if (!RouterDiscoveryEngine.isAllowedLocalGatewayHost(host)) {
            _uiState.update { it.copy(actionBanner = "No private router IP found. Scan router first.") }
            return
        }
        val targetUrl = state.probe.preferredAdminUrl ?: "http://$host"
        _uiState.update { it.copy(webViewUrl = targetUrl) }
        openSection(WiFiFreedomSection.WEB_PORTAL)
    }

    fun isNativeSettingAvailable(settingType: RouterSettingType): Boolean {
        val session = _uiState.value.authSession
        if (!session.isAuthenticated) return false
        return when (settingType) {
            RouterSettingType.DNS -> session.confirmedCapabilities.dnsSettings
            RouterSettingType.RESTART_ROUTER -> session.confirmedCapabilities.reboot
            RouterSettingType.WIFI_NAME_PASSWORD ->
                session.confirmedCapabilities.wifiSettings && session.vendorId == RouterVendorId.OPENWRT
            else -> false
        }
    }

    fun onRouterSettingClicked(settingType: RouterSettingType) {
        if (!isNativeSettingAvailable(settingType)) {
            openRouterWebPage()
            return
        }
        when (settingType) {
            RouterSettingType.DNS, RouterSettingType.WIFI_NAME_PASSWORD -> {
                _uiState.update { it.copy(nativeControlSheet = settingType) }
            }
            RouterSettingType.RESTART_ROUTER -> {
                _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.RebootRouter) }
            }
            else -> openRouterWebPage()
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
                PendingRouterConfirmation.RebootRouter -> {
                    authManager.rebootRouter(session)
                }
            }
            _uiState.update { it.copy(isBusyAction = false, actionBanner = outcome.message) }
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
}
