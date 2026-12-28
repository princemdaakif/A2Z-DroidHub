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
    data object RebootRouter : PendingRouterConfirmation
}

@Immutable
data class WiFiFreedomUiState(
    val activeSection: WiFiFreedomSection = WiFiFreedomSection.OVERVIEW,
    val probe: RouterProbeResult = RouterProbeResult(),
    val isScanning: Boolean = false,
    val manualGatewayInput: String = "",
    val usernameInput: String = "",
    val passwordInput: String = "",
    val saveMode: CredentialSaveMode = CredentialSaveMode.SESSION_ONLY,
    val vaultMeta: SavedVaultMeta = SavedVaultMeta(),
    val authSession: RouterAuthSession = RouterAuthSession(),
    val isAuthenticating: Boolean = false,
    val diagnosticsReport: NetworkDiagnosticsReport = NetworkDiagnosticsReport(),
    val isRunningDiagnostics: Boolean = false,
    val auditReport: SecurityAuditReport = SecurityAuditReport(),
    val isRunningAudit: Boolean = false,
    val fixSuggestions: List<FixSuggestion> = emptyList(),
    val primaryDnsInput: String = "",
    val secondaryDnsInput: String = "",
    val pendingConfirmation: PendingRouterConfirmation? = null,
    val actionBanner: String? = null,
    val isBusyAction: Boolean = false
)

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

    private var diagnosticsJob: Job? = null

    init {
        viewModelScope.launch {
            credentialManager.vaultMetaFlow.collect { meta ->
                _uiState.update { it.copy(vaultMeta = meta) }
            }
        }
        scanRouter()
    }

    fun selectSection(section: WiFiFreedomSection) {
        _uiState.update { it.copy(activeSection = section, actionBanner = null) }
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

    fun updateSaveMode(mode: CredentialSaveMode) {
        _uiState.update { it.copy(saveMode = mode) }
    }

    fun updatePrimaryDns(value: String) {
        _uiState.update { it.copy(primaryDnsInput = value) }
    }

    fun updateSecondaryDns(value: String) {
        _uiState.update { it.copy(secondaryDnsInput = value) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(actionBanner = null) }
    }

    fun scanRouter(overrideGateway: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, actionBanner = null) }
            val result = discoveryEngine.scanCurrentNetwork(
                overrideGatewayHost = overrideGateway ?: _uiState.value.manualGatewayInput.takeIf { it.isNotBlank() }
            )
            _uiState.update { state ->
                val filledGateway = if (state.manualGatewayInput.isBlank() && !result.gatewayIp.isNullOrBlank()) {
                    result.gatewayIp
                } else {
                    state.manualGatewayInput
                }
                val suggestions = fixAssistant.buildSuggestions(result, state.diagnosticsReport, state.authSession)
                state.copy(
                    probe = result,
                    isScanning = false,
                    manualGatewayInput = filledGateway,
                    fixSuggestions = suggestions
                )
            }
        }
    }

    fun loadSavedCredentialsForCurrentGateway() {
        val host = _uiState.value.manualGatewayInput.ifBlank { _uiState.value.probe.gatewayIp.orEmpty() }
        if (host.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Scan router or enter a gateway IP first.") }
            return
        }
        viewModelScope.launch {
            val saved = authManager.loadSavedCredential(host)
            if (saved != null) {
                _uiState.update {
                    it.copy(
                        manualGatewayInput = saved.gatewayHost,
                        usernameInput = saved.username,
                        passwordInput = saved.password,
                        actionBanner = "Loaded encrypted credentials for ${saved.gatewayHost}."
                    )
                }
            } else {
                _uiState.update { it.copy(actionBanner = "No saved credentials match $host.") }
            }
        }
    }

    fun connectRouter() {
        val state = _uiState.value
        val gw = state.manualGatewayInput.ifBlank { state.probe.gatewayIp.orEmpty() }
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true, actionBanner = null) }
            val session = authManager.authenticate(
                probe = state.probe,
                gatewayInput = gw,
                username = state.usernameInput.trim(),
                password = state.passwordInput,
                saveMode = state.saveMode
            )
            val dnsList = session.dnsConfig?.upstreamServers.orEmpty()
            _uiState.update { cur ->
                val suggestions = fixAssistant.buildSuggestions(cur.probe, cur.diagnosticsReport, session)
                cur.copy(
                    authSession = session,
                    isAuthenticating = false,
                    primaryDnsInput = dnsList.getOrNull(0) ?: cur.primaryDnsInput,
                    secondaryDnsInput = dnsList.getOrNull(1) ?: cur.secondaryDnsInput,
                    fixSuggestions = suggestions,
                    actionBanner = session.statusMessage
                )
            }
        }
    }

    fun approvePendingCertificateAndConnect() {
        val cert = _uiState.value.authSession.pendingCertApproval ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthenticating = true) }
            authManager.approveCertificate(cert)
            val refreshedProbe = discoveryEngine.scanCurrentNetwork(cert.host)
            _uiState.update { it.copy(probe = refreshedProbe) }
            connectRouter()
        }
    }

    fun rejectPendingCertificate() {
        _uiState.update { state ->
            state.copy(
                authSession = state.authSession.copy(
                    pendingCertApproval = null,
                    statusMessage = "Certificate rejected. Credentials were not sent."
                ),
                actionBanner = "HTTPS certificate rejected cleanly."
            )
        }
    }

    fun logoutAndWipe() {
        viewModelScope.launch {
            authManager.logoutAndWipe(wipeTrustedCerts = false)
            _uiState.update { state ->
                val clearedSession = RouterAuthSession(statusMessage = "Logged out and credentials wiped.")
                state.copy(
                    usernameInput = "",
                    passwordInput = "",
                    authSession = clearedSession,
                    fixSuggestions = fixAssistant.buildSuggestions(state.probe, state.diagnosticsReport, clearedSession),
                    actionBanner = "Session closed and vault credentials wiped."
                )
            }
        }
    }

    fun refreshConnectedDevices() {
        val session = _uiState.value.authSession
        if (!session.isAuthenticated || !session.confirmedCapabilities.connectedDevices) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyAction = true) }
            val devices = authManager.refreshConnectedDevices(session)
            _uiState.update { state ->
                state.copy(
                    isBusyAction = false,
                    authSession = state.authSession.copy(connectedClients = devices),
                    actionBanner = "Refreshed ${devices.size} connected device(s)."
                )
            }
        }
    }

    fun requestDnsUpdateConfirmation() {
        val state = _uiState.value
        val p1 = state.primaryDnsInput.trim()
        val p2 = state.secondaryDnsInput.trim()
        if (p1.isBlank() && p2.isBlank()) {
            _uiState.update { it.copy(actionBanner = "Enter at least one DNS IP address.") }
            return
        }
        _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.UpdateDns(p1, p2)) }
    }

    fun requestRebootConfirmation() {
        _uiState.update { it.copy(pendingConfirmation = PendingRouterConfirmation.RebootRouter) }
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
                        _uiState.update { cur ->
                            cur.copy(authSession = cur.authSession.copy(dnsConfig = updatedDns))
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

    fun runDiagnostics() {
        diagnosticsJob?.cancel()
        diagnosticsJob = viewModelScope.launch {
            _uiState.update { it.copy(isRunningDiagnostics = true, actionBanner = null) }
            try {
                val report = diagnosticsEngine.runFullDiagnostics(_uiState.value.probe)
                _uiState.update { state ->
                    state.copy(
                        diagnosticsReport = report,
                        isRunningDiagnostics = false,
                        fixSuggestions = fixAssistant.buildSuggestions(state.probe, report, state.authSession)
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isRunningDiagnostics = false, actionBanner = "Diagnostics cancelled.") }
            }
        }
    }

    fun cancelDiagnostics() {
        diagnosticsJob?.cancel()
        _uiState.update { it.copy(isRunningDiagnostics = false) }
    }

    fun runSecurityAudit() {
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningAudit = true, actionBanner = null) }
            val report = fixAssistant.runSecurityAudit(_uiState.value.probe)
            _uiState.update { it.copy(auditReport = report, isRunningAudit = false) }
        }
    }

    fun executeFixSuggestion(suggestion: FixSuggestion) {
        when (suggestion.actionType) {
            FixActionType.REPROBE_ROUTER -> scanRouter()
            FixActionType.REBOOT_ROUTER -> requestRebootConfirmation()
            else -> {
                val launched = fixAssistant.launchSystemAction(suggestion.actionType, _uiState.value.probe)
                if (!launched) {
                    _uiState.update { it.copy(actionBanner = "Could not open system panel on this device.") }
                }
            }
        }
    }

    fun openRouterAdminPage() {
        val probe = _uiState.value.probe
        val url = probe.preferredAdminUrl
            ?: _uiState.value.manualGatewayInput.takeIf { it.isNotBlank() }?.let { "http://${RouterDiscoveryEngine.sanitizeGatewayHost(it)}" }
            ?: probe.gatewayIp?.let { "http://$it" }
        val ok = fixAssistant.openRouterAdminInBrowser(url)
        if (!ok) {
            _uiState.update { it.copy(actionBanner = "No valid gateway HTTP/HTTPS URL available to launch.") }
        }
    }
}
