package com.example.feature.tvremote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.tvremote.bluetooth.BluetoothTvEngine
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.feature.tvremote.ir.IrRemoteEngine
import com.example.feature.tvremote.wifi.TvDiscoveryEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TvRemoteViewModel @Inject constructor(
    private val irEngine: IrRemoteEngine,
    private val discoveryEngine: TvDiscoveryEngine,
    private val bluetoothEngine: BluetoothTvEngine,
    private val coordinator: TvRemoteCoordinator,
    private val vault: TvRemoteVault
) : ViewModel() {

    private val _uiState = MutableStateFlow(TvRemoteUiState())
    val uiState: StateFlow<TvRemoteUiState> = _uiState.asStateFlow()

    init {
        refreshHardwareStatus()
        observeSavedProfiles()
    }

    private fun observeSavedProfiles() {
        viewModelScope.launch {
            val savedId = vault.loadActiveProfileId()
            val initialList = runCatching { vault.profilesFlow.first() }.getOrDefault(emptyList())
            val initialActive = initialList.firstOrNull { it.id == savedId } ?: initialList.firstOrNull()
            _uiState.update { state ->
                state.copy(
                    savedProfiles = initialList,
                    activeProfile = initialActive,
                    capabilities = coordinator.capabilitiesFor(initialActive),
                    activeTab = if (initialActive != null) TvRemoteTab.REMOTE else TvRemoteTab.SCAN
                )
            }
            if (initialActive != null) {
                connectProfileInternal(initialActive, switchToRemote = false)
            }
            vault.profilesFlow.collect { list ->
                _uiState.update { st ->
                    val current = st.activeProfile?.let { cur -> list.firstOrNull { it.id == cur.id } }
                    st.copy(
                        savedProfiles = list,
                        activeProfile = current ?: st.activeProfile
                    )
                }
            }
        }
    }

    fun refreshHardwareStatus() {
        val ir = irEngine.inspectHardware()
        val wifiOk = discoveryEngine.isWifiConnected()
        val btPermMissing = !bluetoothEngine.hasBluetoothPermission()
        val btReady = bluetoothEngine.isBluetoothEnabled()
        _uiState.update {
            it.copy(
                irHardware = ir,
                isWifiConnected = wifiOk,
                isBluetoothAvailable = btReady,
                isBluetoothPermissionMissing = btPermMissing
            )
        }
    }

    fun selectTab(tab: TvRemoteTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onBluetoothPermissionResult() {
        refreshHardwareStatus()
        scanAll()
    }

    fun scanAll() {
        refreshHardwareStatus()
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    statusMessage = "Scanning IR hardware, Wi-Fi TVs, and paired Bluetooth TVs..."
                )
            }
            val found = mutableListOf<TvDeviceCandidate>()

            // Priority 1: IR Hardware brand profile
            val hw = irEngine.inspectHardware()
            if (hw.hasBuiltInIr) {
                val brand = _uiState.value.selectedIrBrand
                found.add(
                    TvDeviceCandidate(
                        id = "ir_${brand.name}_0",
                        name = "${brand.displayName} (Built-in IR)",
                        brand = brand,
                        transport = TvTransport.IR,
                        protocol = brand.irProtocol,
                        codeSetIndex = 0,
                        modelHint = IrCodeLibrary.codeSetsFor(brand).firstOrNull()?.name.orEmpty(),
                        isVerifiedInteractive = true,
                        note = "Works with non-smart and smart TVs. Point phone at TV."
                    )
                )
            }

            // Priority 2: Wi-Fi Discovery (SSDP + mDNS + Port Probes)
            val wifiTvs = runCatching { discoveryEngine.scanWifiNetwork() }.getOrDefault(emptyList())
            found.addAll(wifiTvs)

            // Priority 3: Paired Bluetooth TVs
            val btTvs = bluetoothEngine.listPairedTvCandidates()
            found.addAll(btTvs)

            val sorted = found.sortedWith(
                compareBy<TvDeviceCandidate> { it.transport.priority }
                    .thenByDescending { it.isVerifiedInteractive }
                    .thenBy { it.name }
            )

            val msg = when {
                sorted.isNotEmpty() -> "Found ${sorted.size} TV option${if (sorted.size == 1) "" else "s"}. Select one to connect & test."
                !_uiState.value.isWifiConnected -> "No TVs found yet. Connect phone to Wi-Fi, pair via Bluetooth, or select an IR brand."
                else -> "No TVs answered scan. Try entering your TV's IP address or pick an IR brand below."
            }

            _uiState.update {
                it.copy(
                    isScanning = false,
                    discoveredDevices = sorted,
                    statusMessage = msg
                )
            }
        }
    }

    fun updateManualIp(ip: String) {
        _uiState.update { it.copy(manualIpInput = ip) }
    }

    fun updateSonyPsk(psk: String) {
        _uiState.update { it.copy(sonyPskInput = psk) }
    }

    fun probeManualIp() {
        val raw = _uiState.value.manualIpInput.trim()
        if (!TvDiscoveryEngine.isPrivateLanIp(raw)) {
            _uiState.update {
                it.copy(
                    lastCommandFeedback = "Enter a valid local Wi-Fi IP (e.g. 192.168.1.50).",
                    lastCommandOk = false
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, statusMessage = "Checking TV protocols on $raw...") }
            val candidates = discoveryEngine.probeHost(raw)
            if (candidates.isEmpty()) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        statusMessage = "No supported Smart TV remote port responded at $raw. Ensure TV is powered on and on the same Wi-Fi.",
                        lastCommandFeedback = "No TV remote ports open on $raw",
                        lastCommandOk = false
                    )
                }
            } else {
                val merged = (candidates + _uiState.value.discoveredDevices)
                    .distinctBy { it.id }
                    .sortedBy { it.transport.priority }
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        discoveredDevices = merged,
                        statusMessage = "Detected ${candidates.size} TV protocol(s) on $raw."
                    )
                }
            }
        }
    }

    fun selectIrBrand(brand: TvBrand, codeSetIndex: Int = 0) {
        _uiState.update {
            it.copy(selectedIrBrand = brand, selectedIrCodeSet = codeSetIndex)
        }
    }

    fun prepareIrBrandForTest(brand: TvBrand, codeSetIndex: Int) {
        val codeSetName = IrCodeLibrary.codeSetsFor(brand).getOrNull(codeSetIndex)?.name ?: "IR Set ${codeSetIndex + 1}"
        val candidate = TvDeviceCandidate(
            id = "ir_${brand.name}_$codeSetIndex",
            name = "${brand.displayName} TV ($codeSetName)",
            brand = brand,
            transport = TvTransport.IR,
            protocol = brand.irProtocol,
            codeSetIndex = codeSetIndex,
            modelHint = codeSetName,
            isVerifiedInteractive = _uiState.value.irHardware.hasBuiltInIr,
            note = if (_uiState.value.irHardware.hasBuiltInIr) {
                "Point top of phone at your TV and tap Test buttons below."
            } else {
                "No built-in IR blaster on this phone."
            }
        )
        selectCandidateAndConnectForTest(candidate)
    }

    fun selectCandidateAndConnectForTest(candidate: TvDeviceCandidate) {
        val profile = SavedTvProfile(
            id = candidate.id,
            name = candidate.name,
            brand = candidate.brand,
            transport = candidate.transport,
            protocol = candidate.protocol,
            hostIp = candidate.hostIp,
            port = candidate.port,
            btAddress = candidate.btAddress,
            codeSetIndex = candidate.codeSetIndex,
            supportsText = candidate.protocol.supportsText,
            supportsTouchpad = candidate.protocol.supportsTouchpad,
            modelHint = candidate.modelHint
        )
        _uiState.update {
            it.copy(
                pendingTestCandidate = candidate,
                activeProfile = profile,
                capabilities = coordinator.capabilitiesFor(profile),
                testResults = emptyMap(),
                activeTab = TvRemoteTab.TEST,
                lastCommandFeedback = null
            )
        }
        viewModelScope.launch {
            if (profile.protocol == TvProtocol.WIFI_SONY_BRAVIA && _uiState.value.sonyPskInput.isNotBlank()) {
                vault.savePairingToken(profile.id, _uiState.value.sonyPskInput.trim())
            }
            connectProfileInternal(profile, switchToRemote = false)
        }
    }

    fun runTestCommand(command: TvCommand) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true) }
            val result = coordinator.sendCommand(profile, command)
            _uiState.update { st ->
                st.copy(
                    isSendingCommand = false,
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { it > 0L },
                    testResults = st.testResults + (command to result.success)
                )
            }
        }
    }

    fun markTestPassedAndSave() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val saved = profile.copy(
                lastConnectedMs = System.currentTimeMillis(),
                hasPairingToken = vault.getPairingToken(profile.id) != null
            )
            vault.upsertProfile(saved)
            _uiState.update {
                it.copy(
                    activeProfile = saved,
                    pendingTestCandidate = null,
                    activeTab = TvRemoteTab.REMOTE,
                    lastCommandFeedback = "Saved ${saved.name}",
                    lastCommandOk = true
                )
            }
        }
    }

    fun switchToProfile(profile: SavedTvProfile) {
        _uiState.update {
            it.copy(
                activeProfile = profile,
                capabilities = coordinator.capabilitiesFor(profile),
                activeTab = TvRemoteTab.REMOTE,
                lastCommandFeedback = null
            )
        }
        viewModelScope.launch {
            vault.saveActiveProfileId(profile.id)
            connectProfileInternal(profile, switchToRemote = true)
        }
    }

    fun reconnectActive() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            connectProfileInternal(profile, switchToRemote = false)
        }
    }

    fun deleteProfile(profileId: String) {
        viewModelScope.launch {
            if (_uiState.value.activeProfile?.id == profileId) {
                coordinator.disconnectAll()
            }
            vault.deleteProfile(profileId)
            val remaining = _uiState.value.savedProfiles.filterNot { it.id == profileId }
            val next = if (_uiState.value.activeProfile?.id == profileId) remaining.firstOrNull() else _uiState.value.activeProfile
            _uiState.update {
                it.copy(
                    savedProfiles = remaining,
                    activeProfile = next,
                    capabilities = coordinator.capabilitiesFor(next),
                    connectionState = if (next == null) TvConnectionState.DISCONNECTED else it.connectionState
                )
            }
        }
    }

    fun sendCommand(command: TvCommand) {
        val profile = _uiState.value.activeProfile
        if (profile == null) {
            _uiState.update {
                it.copy(
                    activeTab = TvRemoteTab.SCAN,
                    lastCommandFeedback = "Select or scan a TV first.",
                    lastCommandOk = false
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingCommand = true) }
            val result = coordinator.sendCommand(profile, command)
            _uiState.update {
                it.copy(
                    isSendingCommand = false,
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L },
                    connectionState = when {
                        result.isUnsupported -> TvConnectionState.UNSUPPORTED
                        result.requiresPairing -> TvConnectionState.PAIRING
                        else -> it.connectionState
                    }
                )
            }
        }
    }

    fun updateTextInput(text: String) {
        _uiState.update { it.copy(textInputBuffer = text) }
    }

    fun sendTextBuffer() {
        val text = _uiState.value.textInputBuffer.trim()
        if (text.isEmpty()) return
        sendTextDirect(text)
        _uiState.update { it.copy(textInputBuffer = "") }
    }

    fun onVoiceTextRecognized(text: String) {
        if (text.isBlank()) return
        sendTextDirect(text.trim())
    }

    private fun sendTextDirect(text: String) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val result = coordinator.sendText(profile, text)
            _uiState.update {
                it.copy(
                    lastCommandFeedback = result.message,
                    lastCommandOk = result.success,
                    lastLatencyMs = result.latencyMs.takeIf { ms -> ms > 0L }
                )
            }
        }
    }

    fun sendPointerDelta(dx: Float, dy: Float) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            coordinator.sendPointerMove(profile, dx, dy)
        }
    }

    fun sendPointerClick() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val res = coordinator.sendPointerClick(profile)
            _uiState.update {
                it.copy(lastCommandFeedback = res.message, lastCommandOk = res.success)
            }
        }
    }

    fun toggleKeypad(show: Boolean) {
        _uiState.update { it.copy(showKeypadSheet = show, showTouchpadSheet = false, showKeyboardSheet = false) }
    }

    fun toggleTouchpad(show: Boolean) {
        _uiState.update { it.copy(showTouchpadSheet = show, showKeypadSheet = false, showKeyboardSheet = false) }
    }

    fun toggleKeyboard(show: Boolean) {
        _uiState.update { it.copy(showKeyboardSheet = show, showKeypadSheet = false, showTouchpadSheet = false) }
    }

    private suspend fun connectProfileInternal(profile: SavedTvProfile, switchToRemote: Boolean) {
        val token = vault.getPairingToken(profile.id)
        val result = coordinator.connect(
            profile = profile,
            savedToken = token,
            onStateChanged = { state, message ->
                _uiState.update { it.copy(connectionState = state, statusMessage = message) }
            },
            onTokenIssued = { newToken ->
                viewModelScope.launch {
                    vault.savePairingToken(profile.id, newToken)
                    vault.upsertProfile(profile.copy(hasPairingToken = true, lastConnectedMs = System.currentTimeMillis()))
                }
            }
        )
        _uiState.update { st ->
            st.copy(
                lastCommandFeedback = result.message,
                lastCommandOk = result.success,
                lastLatencyMs = result.latencyMs.takeIf { it > 0L },
                activeTab = if (switchToRemote) TvRemoteTab.REMOTE else st.activeTab
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        coordinator.disconnectAll()
    }
}
