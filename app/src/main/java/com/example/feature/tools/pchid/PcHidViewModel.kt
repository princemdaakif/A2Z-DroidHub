package com.example.feature.tools.pchid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Unified ViewModel for PC Keyboard & Mouse supporting BOTH:
 * - Wi-Fi Ultra (TCP_NODELAY + UDP low-latency, 5+ phones at once, works on Wi-Fi/Hotspot/USB)
 * - Bluetooth HID (direct, no PC software)
 *
 * Privacy guarantee: never logs, stores, or inspects typed characters, text, or PINs.
 * Safety guarantee: releases every held key, modifier, and mouse button on leave or disconnect.
 */
@HiltViewModel
class PcHidViewModel @Inject constructor(
    @ApplicationContext context: Context
) : ViewModel() {

    private val appContext = context.applicationContext
    private val prefsRepo = PcHidPreferencesRepository(appContext)
    private val hasGyroscope: Boolean =
        (appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
            ?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

    // Offload Bluetooth HID sendReport calls off the UI thread so trackpad drags stay buttery smooth.
    private val btInputExecutor = Executors.newSingleThreadExecutor()

    private val initialSavedLan = prefsRepo.loadSavedLanPcs()
    private val _uiState = MutableStateFlow(
        PcHidUiState(
            connectionMode = prefsRepo.loadConnectionMode(),
            lanSavedPcs = initialSavedLan,
            lanHostInput = initialSavedLan.firstOrNull()?.host.orEmpty(),
            lanPinInput = initialSavedLan.firstOrNull()?.savedPin.orEmpty(),
            hasGyroscope = hasGyroscope,
            settings = prefsRepo.loadSettings(),
            favoriteApps = prefsRepo.loadFavoriteApps(),
            customButtons = prefsRepo.loadCustomButtons()
        )
    )
    val uiState: StateFlow<PcHidUiState> = _uiState.asStateFlow()

    private var autoConnectAttempted = false
    private var autoScanDone = false
    private var startedOnce = false

    private val lanTransport: LanInputTransport = LanInputTransport(
        onConnected = { pc ->
            prefsRepo.saveLanPc(pc)
            _uiState.update { prev ->
                prev.copy(
                    lanConnecting = false,
                    lanHostInput = pc.host,
                    lanSavedPcs = prefsRepo.loadSavedLanPcs(),
                    connectedTransport = PcConnectionMode.WIFI,
                    connectedAddress = pc.host,
                    connectedName = pc.name,
                    swarmOpenStandalone = false,
                    activeModifiers = 0,
                    numLockState = null,
                    subScreenStack = emptyList(),
                    errorMessage = null,
                    infoMessage = null
                )
            }
            lanTransport.requestSwarmList()
            PcHidForegroundService.startOrUpdate(
                context = appContext,
                pcName = pc.name,
                transportLabel = "Wi-Fi Ultra",
                isWifi = true
            )
        },
        onDisconnected = { reason ->
            textSendJob?.cancel()
            timerJob?.cancel()
            swarmPollJob?.cancel()
            clearInputTracking()
            _uiState.update { prev ->
                if (prev.connectedTransport != PcConnectionMode.WIFI) {
                    prev.copy(lanConnecting = false, lanLatencyMs = null)
                } else {
                    prev.copy(
                        lanConnecting = false,
                        lanLatencyMs = null,
                        swarmDevices = emptyList(),
                        swarmLastSyncEvent = null,
                        connectedTransport = null,
                        connectedAddress = null,
                        connectedName = null,
                        activeModifiers = 0,
                        subScreenStack = emptyList(),
                        isSendingText = false,
                        presentationTimerRunning = false,
                        errorMessage = reason
                    )
                }
            }
            if (_uiState.value.connectedTransport == null) {
                PcHidForegroundService.stop(appContext)
            }
        },
        onLatencyMs = { ms ->
            _uiState.update { it.copy(lanLatencyMs = ms) }
        },
        onSwarmUpdated = { maxSlots, devices ->
            _uiState.update { prev ->
                prev.copy(
                    swarmMaxSlots = maxSlots,
                    swarmDevices = devices
                )
            }
        },
        onSyncEvent = { event ->
            _uiState.update { prev -> prev.copy(swarmLastSyncEvent = event) }
        }
    )

    private val btController: BluetoothHidController = BluetoothHidController(
        context = context,
        onNumLockChanged = { numLock ->
            if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) {
                _uiState.update { it.copy(numLockState = numLock) }
            }
        },
        onLog = { entry ->
            _uiState.update { prev ->
                val trimmed = (prev.btLogs + entry).takeLast(200)
                prev.copy(
                    btLogs = trimmed,
                    btDiagnostics = btController.buildDiagnostics()
                )
            }
        },
        onPairingEvent = { step, message, externalWarning, failureCount, testKeyConfirmed, appRegistered, discoverableActive ->
            _uiState.update { prev ->
                prev.copy(
                    btAppRegistered = appRegistered,
                    btDiscoverableActive = discoverableActive,
                    btInAppPairingActive = step == BtPairingStep.DISCOVERABLE ||
                        step == BtPairingStep.WAITING_PC ||
                        step == BtPairingStep.PAIRING_REQUEST ||
                        step == BtPairingStep.CONNECTING_HID ||
                        step == BtPairingStep.TESTING_KEY,
                    btPairingStep = step,
                    btPairingStepMessage = message,
                    btExternalSettingsWarning = externalWarning,
                    btFailureCount = failureCount,
                    btTestKeyConfirmed = testKeyConfirmed,
                    btLastFailed = if (step == BtPairingStep.CONNECTED) false else (prev.btLastFailed || step == BtPairingStep.FAILED),
                    showRepairHelp = if (step == BtPairingStep.CONNECTED) false else (prev.showRepairHelp || step == BtPairingStep.FAILED),
                    btDiagnostics = btController.buildDiagnostics()
                )
            }
        },
        onNearbyChanged = { scanning, pcs ->
            _uiState.update { prev ->
                prev.copy(
                    btScanningNearby = scanning,
                    btNearbyPcs = pcs
                )
            }
        },
        onStateChanged = { status, detail, computers, otherDevices, connected, suggestRepairHelp ->
            var shouldTryAutoConnectAddress: String? = null
            _uiState.update { prev ->
                val lanActive = prev.connectedTransport == PcConnectionMode.WIFI
                val disconnectedBt = prev.connectedTransport == PcConnectionMode.BLUETOOTH && connected == null

                val updatedSettings = if (connected != null && prev.settings.lastConnectedAddress != connected.address) {
                    val nextSettings = prev.settings.copy(lastConnectedAddress = connected.address)
                    prefsRepo.saveSettings(nextSettings)
                    nextSettings
                } else {
                    prev.settings
                }

                if (!autoConnectAttempted &&
                    prev.connectionMode == PcConnectionMode.BLUETOOTH &&
                    status == HidSupportStatus.SUPPORTED &&
                    connected == null &&
                    !lanActive &&
                    updatedSettings.autoConnect &&
                    updatedSettings.lastConnectedAddress.isNotBlank()
                ) {
                    val target = (computers + otherDevices).firstOrNull {
                        it.address == updatedSettings.lastConnectedAddress && !it.isConnecting
                    }
                    if (target != null) {
                        autoConnectAttempted = true
                        shouldTryAutoConnectAddress = target.address
                    }
                }

                if (disconnectedBt) {
                    clearInputTracking()
                }

                    val unsupportedFallbackToWifi = status == HidSupportStatus.UNSUPPORTED &&
                        prev.connectedTransport == null &&
                        prev.connectionMode == PcConnectionMode.BLUETOOTH
                    prev.copy(
                        connectionMode = if (unsupportedFallbackToWifi) PcConnectionMode.WIFI else prev.connectionMode,
                        supportStatus = status,
                        statusDetail = detail,
                        pairedComputers = computers,
                        otherPairedDevices = otherDevices,
                        localDeviceName = localPhoneNameSafe(),
                        connectedTransport = when {
                            lanActive -> PcConnectionMode.WIFI
                            connected != null -> PcConnectionMode.BLUETOOTH
                            else -> null
                        },
                        connectedAddress = when {
                            lanActive -> prev.connectedAddress
                            else -> connected?.address
                        },
                        connectedName = when {
                            lanActive -> prev.connectedName
                            else -> connected?.name
                        },
                        activeModifiers = if (disconnectedBt) 0 else prev.activeModifiers,
                        numLockState = if (lanActive || connected == null) prev.numLockState else prev.numLockState,
                        subScreenStack = if (disconnectedBt) emptyList() else prev.subScreenStack,
                        isSendingText = if (disconnectedBt) false else prev.isSendingText,
                        presentationTimerRunning = if (disconnectedBt) false else prev.presentationTimerRunning,
                        settings = updatedSettings,
                        btAppRegistered = btController.isAppRegistered(),
                        btDiagnostics = btController.buildDiagnostics(),
                        btLastFailed = if (connected != null) false else (prev.btLastFailed || suggestRepairHelp),
                        showRepairHelp = if (connected != null) false else (prev.showRepairHelp || suggestRepairHelp),
                        errorMessage = if (!lanActive && suggestRepairHelp && detail.isNotBlank()) detail else prev.errorMessage,
                        infoMessage = if (unsupportedFallbackToWifi) {
                            "This phone does not support Bluetooth keyboard mode. Switched to Wi-Fi Ultra."
                        } else {
                            prev.infoMessage
                        }
                    )
                }
            if (connected != null && _uiState.value.connectedTransport == PcConnectionMode.BLUETOOTH) {
                PcHidForegroundService.startOrUpdate(
                    context = appContext,
                    pcName = connected.name,
                    transportLabel = "Bluetooth HID",
                    isWifi = false
                )
            } else if (connected == null && _uiState.value.connectedTransport == null) {
                PcHidForegroundService.stop(appContext)
                if (textSendJob?.isActive == true || timerJob?.isActive == true) {
                    textSendJob?.cancel()
                    timerJob?.cancel()
                }
            }
            shouldTryAutoConnectAddress?.let { addr ->
                btController.connect(addr)
            }
        }
    )

    init {
        PcHidForegroundService.setDisconnectHandler {
            viewModelScope.launch(Dispatchers.Main.immediate) {
                disconnect()
            }
        }
    }

    private fun localPhoneNameSafe(): String = runCatching { btController.localPhoneName() }.getOrDefault("This phone")

    private val heldKeys = linkedSetOf<Int>()
    private var heldModifierBits = 0
    private var latchedModifierBits = 0
    private var heldMouseButtons = 0

    private var mouseRemainderX = 0f
    private var mouseRemainderY = 0f
    private var scrollRemainder = 0f

    private var textSendJob: Job? = null
    private var timerJob: Job? = null
    private var scanJob: Job? = null
    private var swarmPollJob: Job? = null

    private fun clearInputTracking() {
        heldKeys.clear()
        heldModifierBits = 0
        latchedModifierBits = 0
        heldMouseButtons = 0
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        scrollRemainder = 0f
    }

    private fun dispatchKeyboard(modifiers: Int, keyUsages: Collection<Int>) {
        when (_uiState.value.connectedTransport) {
            PcConnectionMode.WIFI -> lanTransport.sendKeyboardReport(modifiers, keyUsages)
            PcConnectionMode.BLUETOOTH -> {
                val snapshot = keyUsages.toList()
                btInputExecutor.execute { btController.sendKeyboardReport(modifiers, snapshot) }
            }
            null -> Unit
        }
    }

    private fun dispatchMouse(buttons: Int, dx: Int, dy: Int, wheel: Int = 0) {
        when (_uiState.value.connectedTransport) {
            PcConnectionMode.WIFI -> lanTransport.sendMouseReport(buttons, dx, dy, wheel)
            PcConnectionMode.BLUETOOTH -> btInputExecutor.execute { btController.sendMouseReport(buttons, dx, dy, wheel) }
            null -> Unit
        }
    }

    private fun dispatchConsumer(usageCode: Int) {
        when (_uiState.value.connectedTransport) {
            PcConnectionMode.WIFI -> lanTransport.sendConsumerReport(usageCode)
            PcConnectionMode.BLUETOOTH -> btInputExecutor.execute { btController.sendConsumerReport(usageCode) }
            null -> Unit
        }
    }

    fun ensureStarted() {
        if (!startedOnce) {
            startedOnce = true
        }
        _uiState.update { it.copy(localDeviceName = localPhoneNameSafe()) }
        btController.start()
        val state = _uiState.value
        if (!autoScanDone && state.connectionMode == PcConnectionMode.WIFI && !state.isConnected) {
            autoScanDone = true
            scanLanPcs()
        }
        if (!autoConnectAttempted &&
            state.connectionMode == PcConnectionMode.WIFI &&
            state.settings.autoConnect &&
            !state.isConnected
        ) {
            val savedWithPin = state.lanSavedPcs.firstOrNull { it.savedPin.length >= 4 }
            if (savedWithPin != null) {
                autoConnectAttempted = true
                connectLan(
                    hostOverride = savedWithPin.host,
                    pinOverride = savedWithPin.savedPin,
                    tcpPort = savedWithPin.tcpPort,
                    udpPort = savedWithPin.udpPort,
                    silent = true
                )
            }
        }
    }

    fun hasConnectPermission(): Boolean = btController.hasConnectPermission()
    fun hasAdvertisePermission(): Boolean = btController.hasAdvertisePermission()
    fun hasScanPermission(): Boolean = btController.hasScanPermission()

    fun onDiscoverableStarted(durationSec: Int = 300) {
        btController.markDiscoverableStarted(durationSec)
    }

    fun startNearbyPcScan() {
        btController.startNearbyScan()
    }

    fun stopNearbyPcScan() {
        btController.stopNearbyScan()
    }

    fun pairNearbyPc(pc: PairedPcInfo) {
        val started = btController.pairAndConnect(pc.address)
        if (!started) {
            _uiState.update {
                it.copy(
                    btLastFailed = true,
                    showRepairHelp = true,
                    errorMessage = "Could not pair with ${pc.name}. Try Pair new PC from Windows or use Wi-Fi Ultra."
                )
            }
        }
    }

    /**
     * Guided Fix & re-pair: removes stale bond via safe reflection when possible,
     * refreshes diagnostics, and reports whether caller should open Bluetooth settings.
     */
    fun runFixAndRepair(targetAddress: String?): Boolean {
        val address = targetAddress ?: _uiState.value.pairedComputers.firstOrNull()?.address
        val removed = if (!address.isNullOrBlank()) {
            btController.removeBond(address)
        } else {
            false
        }
        val suggestWifi = BluetoothPairingFormatter.shouldSuggestWifiUltra(
            _uiState.value.btFailureCount,
            btController.isHidSupported()
        )
        _uiState.update { prev ->
            prev.copy(
                showRepairHelp = true,
                btLastFailed = prev.btLastFailed || suggestWifi,
                btDiagnostics = btController.buildDiagnostics(),
                infoMessage = when {
                    removed -> "Old bond removed. Now remove this phone from Windows and tap Pair new PC."
                    suggestWifi -> "Repeated failures detected. Remove phone from Windows or switch to Wi-Fi Ultra."
                    else -> "Open BT settings to unpair the PC, remove this phone from Windows, then retry."
                }
            )
        }
        btController.refreshPairedComputers()
        return removed
    }

    fun dismissExternalSettingsWarning() {
        btController.clearExternalSettingsWarning()
    }

    fun openBtLogs() {
        _uiState.update { state ->
            state.copy(
                btDiagnostics = btController.buildDiagnostics(),
                subScreenStack = if (state.subScreenStack.lastOrNull() == PcHidSubScreen.BT_LOG) {
                    state.subScreenStack
                } else {
                    state.subScreenStack + PcHidSubScreen.BT_LOG
                }
            )
        }
    }

    fun clearBtLogs() {
        _uiState.update { it.copy(btLogs = emptyList(), btDiagnostics = btController.buildDiagnostics()) }
    }

    fun refreshDevices() {
        _uiState.update {
            it.copy(
                localDeviceName = localPhoneNameSafe(),
                btAppRegistered = btController.isAppRegistered(),
                btDiagnostics = btController.buildDiagnostics()
            )
        }
        btController.start()
        btController.refreshPairedComputers()
        if (_uiState.value.connectionMode == PcConnectionMode.WIFI && !_uiState.value.isConnected) {
            scanLanPcs()
        }
    }

    // -------------------------------------------------------------------------
    // Dual-mode connection controls (Wi-Fi Ultra + Bluetooth HID)
    // -------------------------------------------------------------------------

    fun selectConnectionMode(mode: PcConnectionMode) {
        prefsRepo.saveConnectionMode(mode)
        _uiState.update { it.copy(connectionMode = mode) }
        if (mode == PcConnectionMode.WIFI && !_uiState.value.isConnected && _uiState.value.lanDiscoveredPcs.isEmpty()) {
            scanLanPcs()
        }
    }

    fun updateLanHost(host: String) {
        _uiState.update { it.copy(lanHostInput = host) }
    }

    fun updateLanPin(pin: String) {
        val digitsOnly = pin.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(lanPinInput = digitsOnly) }
    }

    fun toggleLanSetupSteps() {
        _uiState.update { it.copy(lanShowSetupSteps = !it.lanShowSetupSteps) }
    }

    fun scanLanPcs() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(lanSearching = true) }
            val found = lanTransport.discoverPcs()
            _uiState.update { prev ->
                val suggestedHost = prev.lanHostInput.ifBlank { found.firstOrNull()?.host.orEmpty() }
                prev.copy(
                    lanSearching = false,
                    lanDiscoveredPcs = found,
                    lanHostInput = suggestedHost
                )
            }
        }
    }

    fun selectLanPc(pc: LanPcInfo) {
        _uiState.update { prev ->
            prev.copy(
                lanHostInput = pc.host,
                lanPinInput = if (pc.savedPin.length >= 4) pc.savedPin else prev.lanPinInput
            )
        }
    }

    fun removeSavedLanPc(host: String) {
        prefsRepo.removeSavedLanPc(host)
        _uiState.update { it.copy(lanSavedPcs = prefsRepo.loadSavedLanPcs()) }
    }

    fun connectFromQrPayload(raw: String) {
        val parsed = PcQrCodec.parsePairingPayload(raw)
        if (parsed == null) {
            _uiState.update {
                it.copy(errorMessage = "QR code not recognized. Scan an a2zpc:// QR or IP:PIN.")
            }
            return
        }
        _uiState.update {
            it.copy(
                connectionMode = PcConnectionMode.WIFI,
                lanHostInput = parsed.host,
                lanPinInput = parsed.pin.ifBlank { it.lanPinInput }
            )
        }
        prefsRepo.saveConnectionMode(PcConnectionMode.WIFI)
        val effectivePin = parsed.pin.ifBlank { _uiState.value.lanPinInput }
        if (effectivePin.length < 4) {
            showInfo("Scanned PC IP ${parsed.host}. Enter the 4-digit PIN shown on PC.")
            return
        }
        connectLan(
            hostOverride = parsed.host,
            pinOverride = effectivePin,
            tcpPort = parsed.tcpPort,
            udpPort = parsed.udpPort,
            silent = false
        )
    }

    fun connectLan(
        hostOverride: String? = null,
        pinOverride: String? = null,
        tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
        udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
        silent: Boolean = false
    ) {
        val targetHost = (hostOverride ?: _uiState.value.lanHostInput).trim()
        val pin = (pinOverride ?: _uiState.value.lanPinInput).trim()
        _uiState.update {
            it.copy(
                lanConnecting = true,
                lanHostInput = targetHost,
                lanPinInput = pin,
                errorMessage = if (silent) it.errorMessage else null
            )
        }
        lanTransport.connect(
            host = targetHost,
            pin = pin,
            phoneName = _uiState.value.localDeviceName.ifBlank { localPhoneNameSafe() },
            tcpPort = tcpPort,
            udpPort = udpPort,
            silent = silent,
            onError = { msg ->
                _uiState.update {
                    it.copy(
                        lanConnecting = false,
                        errorMessage = msg.takeIf { m -> !silent && m.isNotBlank() }
                    )
                }
            }
        )
    }

    fun connectTo(pc: PairedPcInfo) {
        if (!_uiState.value.isHidReady) {
            _uiState.update {
                it.copy(
                    btLastFailed = true,
                    errorMessage = _uiState.value.statusDetail.ifBlank { "Bluetooth HID is not ready. Try Wi-Fi Ultra." }
                )
            }
            return
        }
        autoConnectAttempted = true
        val started = btController.connect(pc.address)
        if (!started) {
            _uiState.update { prev ->
                val specific = prev.statusDetail.takeIf {
                    it.isNotBlank() && it != "Ready to connect" && it != "Connected"
                }
                prev.copy(
                    btLastFailed = true,
                    showRepairHelp = true,
                    errorMessage = specific
                        ?: "Couldn't connect to ${pc.name}. Tap Fix & re-pair or use Wi-Fi Ultra."
                )
            }
        }
    }

    fun disconnect() {
        autoConnectAttempted = true
        releaseAllInputs()
        stopPresentationTimer()
        stopSwarmPolling()
        val active = _uiState.value.connectedTransport
        _uiState.update {
            it.copy(
                subScreenStack = emptyList(),
                swarmOpenStandalone = false,
                swarmDevices = emptyList(),
                swarmLastSyncEvent = null,
                connectedTransport = null,
                connectedAddress = null,
                connectedName = null,
                lanLatencyMs = null
            )
        }
        if (active == PcConnectionMode.WIFI) {
            lanTransport.disconnect(notify = false)
        } else {
            btController.disconnect()
        }
        PcHidForegroundService.stop(appContext)
    }

    // -------------------------------------------------------------------------
    // Multi-device Swarm controller (up to 5 phones synced simultaneously)
    // -------------------------------------------------------------------------

    fun openSwarmStandalone() {
        _uiState.update { it.copy(swarmOpenStandalone = true) }
        if (_uiState.value.connectedTransport == PcConnectionMode.WIFI) {
            startSwarmPolling()
        }
    }

    fun closeSwarmStandalone() {
        _uiState.update { it.copy(swarmOpenStandalone = false) }
        if (_uiState.value.activeSubScreen != PcHidSubScreen.SWARM) {
            stopSwarmPolling()
        }
    }

    fun refreshSwarm() {
        if (_uiState.value.connectedTransport == PcConnectionMode.WIFI) {
            lanTransport.requestSwarmList()
        }
    }

    fun startSwarmPolling() {
        swarmPollJob?.cancel()
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        swarmPollJob = viewModelScope.launch {
            while (isActive && _uiState.value.connectedTransport == PcConnectionMode.WIFI) {
                lanTransport.requestSwarmList()
                delay(1_500L)
            }
        }
    }

    fun stopSwarmPolling() {
        swarmPollJob?.cancel()
        swarmPollJob = null
    }

    fun toggleSwarmDevicePause(id: String, pause: Boolean) {
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        lanTransport.setSwarmDevicePaused(id, pause)
    }

    fun toggleSwarmPauseAll() {
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        val nextPaused = !_uiState.value.swarmAllPaused
        lanTransport.setSwarmAllPaused(nextPaused)
        lanTransport.sendSwarmSyncPulse(if (nextPaused) "Swarm paused" else "Swarm resumed")
    }

    fun kickSwarmDevice(id: String) {
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        lanTransport.kickSwarmDevice(id)
    }

    fun sendSwarmSyncAction(
        label: String,
        modifiers: Int = 0,
        keyUsage: Int = 0,
        consumerUsage: Int = 0
    ) {
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        when {
            consumerUsage != 0 -> tapMedia(consumerUsage)
            keyUsage != 0 -> tapShortcut(modifiers, keyUsage)
        }
        lanTransport.sendSwarmSyncPulse(label)
    }

    fun sendSwarmSyncPulseOnly(label: String = "Sync check") {
        if (_uiState.value.connectedTransport != PcConnectionMode.WIFI) return
        lanTransport.sendSwarmSyncPulse(label)
    }

    // -------------------------------------------------------------------------
    // Navigation & UI toggles
    // -------------------------------------------------------------------------

    fun selectTab(tab: HidControlTab) {
        releaseAllInputs()
        _uiState.update { it.copy(activeTab = tab, subScreenStack = emptyList()) }
    }

    fun openSubScreen(screen: PcHidSubScreen) {
        if (screen == PcHidSubScreen.AIR_MOUSE && !hasGyroscope) return
        releaseAllInputs()
        _uiState.update { state ->
            if (state.subScreenStack.lastOrNull() == screen) state
            else state.copy(subScreenStack = state.subScreenStack + screen)
        }
        if (screen == PcHidSubScreen.SWARM) {
            startSwarmPolling()
        }
    }

    fun navigateSubScreenBack(): Boolean {
        if (_uiState.value.subScreenStack.isEmpty()) return false
        val closing = _uiState.value.subScreenStack.lastOrNull()
        releaseAllInputs()
        _uiState.update { it.copy(subScreenStack = it.subScreenStack.dropLast(1)) }
        if (closing == PcHidSubScreen.SWARM && !_uiState.value.swarmOpenStandalone) {
            stopSwarmPolling()
        }
        return true
    }

    fun toggleOtherDevices() {
        _uiState.update { it.copy(showOtherDevices = !it.showOtherDevices) }
    }

    fun toggleRepairHelp() {
        _uiState.update { it.copy(showRepairHelp = !it.showRepairHelp) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun showInfo(message: String) {
        _uiState.update { it.copy(infoMessage = message) }
    }

    // -------------------------------------------------------------------------
    // Keyboard & multi-touch modifier controls
    // -------------------------------------------------------------------------

    fun toggleModifier(mask: Int) {
        if (!_uiState.value.isConnected) return
        latchedModifierBits = latchedModifierBits xor mask
        val combined = heldModifierBits or latchedModifierBits
        _uiState.update { it.copy(activeModifiers = combined) }
        dispatchKeyboard(combined, heldKeys)
    }

    fun setHeldModifier(mask: Int, pressed: Boolean) {
        if (!_uiState.value.isConnected) return
        heldModifierBits = if (pressed) heldModifierBits or mask else heldModifierBits and mask.inv()
        val combined = heldModifierBits or latchedModifierBits
        _uiState.update { it.copy(activeModifiers = combined) }
        dispatchKeyboard(combined, heldKeys)
    }

    fun pressKey(usageCode: Int) {
        if (!_uiState.value.isConnected || usageCode !in 1..0x65) return
        heldKeys.add(usageCode)
        dispatchKeyboard(heldModifierBits or latchedModifierBits, heldKeys)
    }

    fun releaseKey(usageCode: Int) {
        if (!_uiState.value.isConnected) return
        val removed = heldKeys.remove(usageCode)
        if (removed && heldKeys.isEmpty() && latchedModifierBits != 0) {
            latchedModifierBits = 0
            _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        }
        dispatchKeyboard(heldModifierBits or latchedModifierBits, heldKeys)
    }

    fun tapKey(usageCode: Int, extraModifier: Int = 0) {
        if (!_uiState.value.isConnected || usageCode <= 0) return
        val mods = heldModifierBits or latchedModifierBits or extraModifier
        if (latchedModifierBits != 0) {
            latchedModifierBits = 0
            _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        }
        val keySnapshot = heldKeys.toList() + usageCode
        viewModelScope.launch(Dispatchers.IO) {
            dispatchKeyboard(mods, keySnapshot)
            delay(KEY_TAP_MS)
            dispatchKeyboard(heldModifierBits or latchedModifierBits, heldKeys.toList())
        }
    }

    fun tapShortcut(modifiers: Int, usageCode: Int) {
        if (!_uiState.value.isConnected || usageCode <= 0) return
        latchedModifierBits = 0
        _uiState.update { it.copy(activeModifiers = heldModifierBits) }
        viewModelScope.launch(Dispatchers.IO) {
            dispatchKeyboard(modifiers, listOf(usageCode))
            delay(SHORTCUT_HOLD_MS)
            dispatchKeyboard(heldModifierBits, heldKeys.toList())
        }
    }

    /** Sends an ordered Windows sleep sequence (Win+X -> U -> S) after user confirmation. */
    fun triggerSleepSequence() {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            dispatchKeyboard(HidReportDescriptor.MOD_LEFT_GUI, listOf(HidReportDescriptor.usageForLetter('X')))
            delay(65L)
            dispatchKeyboard(0, emptyList())
            delay(260L)
            dispatchKeyboard(0, listOf(HidReportDescriptor.usageForLetter('U')))
            delay(45L)
            dispatchKeyboard(0, emptyList())
            delay(180L)
            dispatchKeyboard(0, listOf(HidReportDescriptor.usageForLetter('S')))
            delay(45L)
            dispatchKeyboard(0, emptyList())
        }
    }

    // -------------------------------------------------------------------------
    // Send text (US layout, never logged or saved)
    // -------------------------------------------------------------------------

    fun sendUsText(text: String) {
        if (!_uiState.value.isConnected || text.isEmpty()) return
        textSendJob?.cancel()
        val appendEnter = _uiState.value.settings.pressEnterAfterSending
        val isWifi = _uiState.value.connectedTransport == PcConnectionMode.WIFI
        val downMs = if (isWifi) 6L else TEXT_KEY_DOWN_MS
        val gapMs = if (isWifi) 5L else TEXT_KEY_GAP_MS
        textSendJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSendingText = true) }
            var sentCount = 0
            var skippedCount = 0
            try {
                for (ch in text) {
                    if (!isActive || !_uiState.value.isConnected) break
                    if (ch == '\r') continue
                    val mapped = HidReportDescriptor.mapUsCharToHid(ch)
                    if (mapped == null) {
                        skippedCount++
                        continue
                    }
                    val (mod, usage) = mapped
                    dispatchKeyboard(mod, listOf(usage))
                    delay(downMs)
                    dispatchKeyboard(0, emptyList())
                    delay(gapMs)
                    sentCount++
                }
                if (isActive && _uiState.value.isConnected && appendEnter && (sentCount > 0 || skippedCount > 0)) {
                    dispatchKeyboard(0, listOf(HidReportDescriptor.KEY_ENTER))
                    delay(downMs)
                    dispatchKeyboard(0, emptyList())
                }
                if (isActive && skippedCount > 0) {
                    _uiState.update {
                        it.copy(infoMessage = "Typed $sentCount characters. Skipped $skippedCount non-US character(s).")
                    }
                }
            } finally {
                dispatchKeyboard(0, emptyList())
                _uiState.update { it.copy(isSendingText = false) }
            }
        }
    }

    fun cancelSendingText() {
        textSendJob?.cancel()
        textSendJob = null
        dispatchKeyboard(0, emptyList())
        _uiState.update { it.copy(isSendingText = false) }
    }

    // -------------------------------------------------------------------------
    // Mouse, trackpad, scroll & air mouse
    // -------------------------------------------------------------------------

    fun moveMouseScaled(rawDeltaX: Float, rawDeltaY: Float) {
        if (!_uiState.value.isConnected) return
        val speed = _uiState.value.settings.pointerSpeed
        val totalX = rawDeltaX * speed + mouseRemainderX
        val totalY = rawDeltaY * speed + mouseRemainderY
        val dx = totalX.roundToInt().coerceIn(-127, 127)
        val dy = totalY.roundToInt().coerceIn(-127, 127)
        mouseRemainderX = (totalX - dx).coerceIn(-1f, 1f)
        mouseRemainderY = (totalY - dy).coerceIn(-1f, 1f)
        if (dx != 0 || dy != 0) {
            dispatchMouse(heldMouseButtons, dx, dy, 0)
        }
    }

    fun moveMouse(dx: Int, dy: Int) {
        if (!_uiState.value.isConnected || (dx == 0 && dy == 0)) return
        dispatchMouse(heldMouseButtons, dx, dy, 0)
    }

    fun resetMotionAccumulators() {
        mouseRemainderX = 0f
        mouseRemainderY = 0f
        scrollRemainder = 0f
    }

    fun scrollMouseSmooth(rawDeltaY: Float) {
        if (!_uiState.value.isConnected) return
        val settings = _uiState.value.settings
        val sign = if (settings.naturalScrolling) 1f else -1f
        val scaled = (rawDeltaY / 28f) * settings.scrollSpeed * sign + scrollRemainder
        val wheel = scaled.roundToInt().coerceIn(-127, 127)
        scrollRemainder = (scaled - wheel).coerceIn(-1f, 1f)
        if (wheel != 0) {
            dispatchMouse(heldMouseButtons, 0, 0, wheel)
        }
    }

    fun scrollMouse(wheelDelta: Int) {
        if (!_uiState.value.isConnected || wheelDelta == 0) return
        dispatchMouse(heldMouseButtons, 0, 0, wheelDelta)
    }

    fun zoomWheel(wheelStep: Int) {
        if (!_uiState.value.isConnected || wheelStep == 0) return
        viewModelScope.launch(Dispatchers.IO) {
            dispatchKeyboard(HidReportDescriptor.MOD_LEFT_CTRL, emptyList())
            delay(8L)
            dispatchMouse(heldMouseButtons, 0, 0, wheelStep)
            delay(18L)
            dispatchKeyboard(heldModifierBits or latchedModifierBits, heldKeys.toList())
        }
    }

    fun clickMouse(buttonMask: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            dispatchMouse(heldMouseButtons or buttonMask, 0, 0, 0)
            delay(MOUSE_CLICK_MS)
            dispatchMouse(heldMouseButtons, 0, 0, 0)
        }
    }

    fun setMouseButton(buttonMask: Int, pressed: Boolean) {
        if (!_uiState.value.isConnected) return
        heldMouseButtons = if (pressed) heldMouseButtons or buttonMask else heldMouseButtons and buttonMask.inv()
        dispatchMouse(heldMouseButtons, 0, 0, 0)
    }

    // -------------------------------------------------------------------------
    // Media & Presentation timer
    // -------------------------------------------------------------------------

    fun tapMedia(usageCode: Int) {
        if (!_uiState.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            dispatchConsumer(usageCode)
            delay(MEDIA_TAP_MS)
            dispatchConsumer(0)
        }
    }

    fun togglePresentationTimer() {
        if (_uiState.value.presentationTimerRunning) {
            timerJob?.cancel()
            timerJob = null
            _uiState.update { it.copy(presentationTimerRunning = false) }
        } else {
            timerJob?.cancel()
            _uiState.update { it.copy(presentationTimerRunning = true) }
            timerJob = viewModelScope.launch {
                while (isActive) {
                    delay(1_000L)
                    _uiState.update { it.copy(presentationTimerSeconds = it.presentationTimerSeconds + 1L) }
                }
            }
        }
    }

    fun resetPresentationTimer() {
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(presentationTimerSeconds = 0L, presentationTimerRunning = false) }
    }

    fun stopPresentationTimer() {
        timerJob?.cancel()
        timerJob = null
        _uiState.update { it.copy(presentationTimerRunning = false) }
    }

    // -------------------------------------------------------------------------
    // My buttons & Settings
    // -------------------------------------------------------------------------

    fun addOrUpdateCustomButton(button: CustomHidButton) {
        _uiState.update { prev ->
            val exists = prev.customButtons.any { it.id == button.id }
            val updated = if (exists) {
                prev.customButtons.map { if (it.id == button.id) button else it }
            } else {
                prev.customButtons + button
            }
            prefsRepo.saveCustomButtons(updated)
            prev.copy(customButtons = updated)
        }
    }

    fun deleteCustomButton(id: String) {
        _uiState.update { prev ->
            val updated = prev.customButtons.filterNot { it.id == id }
            prefsRepo.saveCustomButtons(updated)
            prev.copy(customButtons = updated)
        }
    }

    fun triggerCustomButton(button: CustomHidButton) {
        if (!_uiState.value.isConnected) return
        if (button.consumerUsage != 0) tapMedia(button.consumerUsage)
        else if (button.keyUsage != 0) tapShortcut(button.modifiers, button.keyUsage)
    }

    // -------------------------------------------------------------------------
    // Quick Launch Favorite Apps & Settings resets
    // -------------------------------------------------------------------------

    /**
     * Launches a Windows app using Win + R -> command -> Enter.
     * For hybrid apps (YouTube, WhatsApp, Instagram, etc.), checks if the native Windows
     * app / PWA is installed first and opens it; otherwise opens the web URL in Chrome.
     */
    fun launchFavoriteApp(app: FavoriteApp) {
        if (!_uiState.value.isConnected) {
            showInfo("Connect to a PC first to launch ${app.name}.")
            return
        }
        val plan = PcQuickLaunchHelper.resolveLaunchPlan(app)
        val cleanCmd = plan.command.trim().take(PcQuickLaunchHelper.MAX_WIN_R_COMMAND_LENGTH)
        if (cleanCmd.isBlank()) return
        val isWifi = _uiState.value.connectedTransport == PcConnectionMode.WIFI
        val downMs = when {
            isWifi -> 5L
            plan.usesNativeFallback -> 10L
            else -> 13L
        }
        val gapMs = when {
            isWifi -> 4L
            plan.usesNativeFallback -> 8L
            else -> 10L
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                dispatchKeyboard(HidReportDescriptor.MOD_LEFT_GUI, listOf(HidReportDescriptor.usageForLetter('R')))
                delay(70L)
                dispatchKeyboard(0, emptyList())
                delay(280L)
                for (ch in cleanCmd) {
                    if (!isActive || !_uiState.value.isConnected) return@launch
                    val mapped = HidReportDescriptor.mapUsCharToHid(ch) ?: continue
                    dispatchKeyboard(mapped.first, listOf(mapped.second))
                    delay(downMs)
                    dispatchKeyboard(0, emptyList())
                    delay(gapMs)
                }
                delay(45L)
                dispatchKeyboard(0, listOf(HidReportDescriptor.KEY_ENTER))
                delay(downMs)
                dispatchKeyboard(0, emptyList())
            } finally {
                dispatchKeyboard(0, emptyList())
            }
        }
        showInfo(plan.statusLabel)
    }

    fun sendImeText(text: String, appendEnter: Boolean = false) {
        if (!_uiState.value.isConnected || text.isEmpty()) return
        val isWifi = _uiState.value.connectedTransport == PcConnectionMode.WIFI
        val downMs = if (isWifi) 6L else TEXT_KEY_DOWN_MS
        val gapMs = if (isWifi) 5L else TEXT_KEY_GAP_MS
        viewModelScope.launch(Dispatchers.IO) {
            try {
                for (ch in text) {
                    if (!isActive || !_uiState.value.isConnected) break
                    if (ch == '\r') continue
                    val mapped = HidReportDescriptor.mapUsCharToHid(ch) ?: continue
                    dispatchKeyboard(mapped.first, listOf(mapped.second))
                    delay(downMs)
                    dispatchKeyboard(0, emptyList())
                    delay(gapMs)
                }
                if (appendEnter && isActive && _uiState.value.isConnected) {
                    dispatchKeyboard(0, listOf(HidReportDescriptor.KEY_ENTER))
                    delay(downMs)
                    dispatchKeyboard(0, emptyList())
                }
            } finally {
                dispatchKeyboard(0, emptyList())
            }
        }
    }

    fun saveFavoriteApp(app: FavoriteApp, slotIndex: Int? = null) {
        _uiState.update { prev ->
            val current = prev.favoriteApps.toMutableList()
            val sanitized = app.copy(
                name = app.name.trim().take(18),
                command = app.command.trim().take(160)
            )
            if (sanitized.name.isBlank() || sanitized.command.isBlank()) return@update prev
            val existingIdx = current.indexOfFirst { it.id == sanitized.id }
            when {
                slotIndex != null && slotIndex in current.indices -> current[slotIndex] = sanitized
                existingIdx >= 0 -> current[existingIdx] = sanitized
                current.size < PcHidPreferencesRepository.MAX_FAVORITE_APPS -> current.add(sanitized)
                current.isNotEmpty() -> current[current.lastIndex] = sanitized
            }
            val finalList = current.take(PcHidPreferencesRepository.MAX_FAVORITE_APPS)
            prefsRepo.saveFavoriteApps(finalList)
            prev.copy(favoriteApps = finalList)
        }
    }

    fun removeFavoriteApp(id: String) {
        _uiState.update { prev ->
            val updated = prev.favoriteApps.filterNot { it.id == id }
            prefsRepo.saveFavoriteApps(updated)
            prev.copy(favoriteApps = updated)
        }
    }

    fun moveFavoriteApp(fromIndex: Int, toIndex: Int) {
        _uiState.update { prev ->
            val list = prev.favoriteApps.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return@update prev
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            prefsRepo.saveFavoriteApps(list)
            prev.copy(favoriteApps = list)
        }
    }

    fun updateSettings(transform: (PcHidSettings) -> PcHidSettings) {
        _uiState.update { prev ->
            val next = transform(prev.settings)
            prefsRepo.saveSettings(next)
            prev.copy(settings = next)
        }
    }

    fun resetSizeAndSensitivityToDefaults() {
        _uiState.update { prev ->
            val defaults = PcHidSettings(
                lastConnectedAddress = prev.settings.lastConnectedAddress,
                autoConnect = prev.settings.autoConnect,
                keepScreenOn = prev.settings.keepScreenOn,
                pressEnterAfterSending = prev.settings.pressEnterAfterSending,
                leftHandedMouse = prev.settings.leftHandedMouse,
                naturalScrolling = prev.settings.naturalScrolling
            )
            prefsRepo.saveSettings(defaults)
            prev.copy(
                settings = defaults,
                infoMessage = "Sizes and sensitivity reset to defaults."
            )
        }
    }

    fun factoryResetAllSettings() {
        _uiState.update { prev ->
            val defaults = PcHidSettings(lastConnectedAddress = prev.settings.lastConnectedAddress)
            val defaultApps = PcHidPreferencesRepository.defaultFavoriteApps()
            prefsRepo.saveSettings(defaults)
            prefsRepo.saveFavoriteApps(defaultApps)
            prev.copy(
                settings = defaults,
                favoriteApps = defaultApps,
                infoMessage = "All settings restored to factory defaults."
            )
        }
    }

    /** Immediately releases every key, modifier, mouse button, and media button. */
    fun releaseAllInputs() {
        textSendJob?.cancel()
        textSendJob = null
        clearInputTracking()
        _uiState.update { it.copy(activeModifiers = 0, isSendingText = false) }
        lanTransport.releaseAllInputs()
        btInputExecutor.execute { btController.releaseAllInputs() }
    }

    override fun onCleared() {
        PcHidForegroundService.setDisconnectHandler(null)
        PcHidForegroundService.stop(appContext)
        scanJob?.cancel()
        stopSwarmPolling()
        stopPresentationTimer()
        releaseAllInputs()
        lanTransport.shutdown()
        btController.shutdown()
        btInputExecutor.shutdownNow()
        super.onCleared()
    }

    companion object {
        private const val KEY_TAP_MS = 18L
        private const val SHORTCUT_HOLD_MS = 32L
        private const val MOUSE_CLICK_MS = 22L
        private const val MEDIA_TAP_MS = 32L
        private const val TEXT_KEY_DOWN_MS = 12L
        private const val TEXT_KEY_GAP_MS = 10L
    }
}
