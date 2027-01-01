package com.example.feature.tools.game_controller_suite

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

@HiltViewModel
class GameControllerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val prefsRepo: GameControllerPreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<GameControllerUiState> = _uiState.asStateFlow()

    private val seqCounter = AtomicInteger(0)
    private var rawButtonsMask = 0
    private var turboTargetMask = 0
    private var turboPulseOn = true
    private var turboJob: Job? = null

    private var rawLeftX = 0f
    private var rawLeftY = 0f
    private var rawRightX = 0f
    private var rawRightY = 0f
    private var rawLt = 0f
    private var rawRt = 0f
    private var wasRtHeavyRumbleActive = false

    private val gyroEngine = GameGyroSensorEngine(appContext) { dx, dy ->
        val s = _uiState.value
        if (s.settings.gyroAimingEnabled) {
            val combinedX = (rawRightX + dx).coerceIn(-1f, 1f)
            val combinedY = (rawRightY + dy).coerceIn(-1f, 1f)
            dispatchCurrentInput(overrideRightX = combinedX, overrideRightY = combinedY)
        }
    }

    private val transport: GameControllerTransportEngine = GameControllerTransportEngine(
        context = appContext,
        onHostConnectionChanged = { connected, hostName, hostAddr, proto, isWs, statusText ->
            _uiState.update { state ->
                val updatedPlayers = buildPlayerRoster(
                    selfSlot = state.activePlayerSlot,
                    selfPing = state.latencyMs,
                    protocolLabel = proto.label,
                    isHost = state.isHostingRoom,
                    remotePeers = state.connectedPlayers.filter { !it.isSelf }
                )
                state.copy(
                    isConnecting = false,
                    isConnected = connected,
                    isFallbackWebSocket = isWs,
                    connectedHostName = if (hostName.isNotBlank()) hostName else state.connectedHostName,
                    connectedHostAddress = hostAddr,
                    protocol = proto,
                    statusBannerText = statusText,
                    connectedPlayers = updatedPlayers,
                    roomInvitePayload = buildInvitePayload(
                        pin = state.roomPin,
                        pcHost = hostAddr,
                        pcPort = state.manualPortInput.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                        split = state.settings.local1v1InputSplit,
                        relayUrl = state.settings.onlineRelayUrl
                    )
                )
            }
            if (connected) {
                transport.sendActiveGenreMode(_uiState.value.settings.gameInputProfile)
            }
        },
        onLatencyUpdated = { ping ->
            _uiState.update { state ->
                val updatedPlayers = state.connectedPlayers.map { player ->
                    if (player.isSelf) player.copy(pingMs = ping) else player
                }
                val prefix = when (state.protocol) {
                    ConnectionProtocol.WIFI_UDP -> if (state.isFallbackWebSocket) "Wi-Fi WS" else "Wi-Fi UDP"
                    ConnectionProtocol.BLUETOOTH -> "Bluetooth"
                    ConnectionProtocol.WIRELESS_ADB -> "Wireless ADB"
                }
                val statusText = if (state.isConnected) "$prefix • ${ping}ms" else "$prefix • Ready"
                state.copy(
                    latencyMs = ping,
                    statusBannerText = statusText,
                    connectedPlayers = updatedPlayers
                )
            }
        },
        onHostsDiscovered = { hosts ->
            _uiState.update { it.copy(discoveredHosts = hosts, isScanning = false) }
        },
        onRoomPlayersUpdated = { remotePeers ->
            val hadPeers = _uiState.value.connectedPlayers.any { !it.isSelf }
            var newlyAutoSplit = false
            _uiState.update { state ->
                val shouldAutoSplit = remotePeers.isNotEmpty() && !state.settings.local1v1InputSplit
                val nextSettings = if (shouldAutoSplit) {
                    newlyAutoSplit = true
                    state.settings.copy(local1v1InputSplit = true).also { prefsRepo.saveSettings(it) }
                } else {
                    state.settings
                }
                val roster = buildPlayerRoster(
                    selfSlot = state.activePlayerSlot,
                    selfPing = state.latencyMs,
                    protocolLabel = state.protocol.label,
                    isHost = state.isHostingRoom,
                    remotePeers = remotePeers
                )
                state.copy(
                    settings = nextSettings,
                    connectedPlayers = roster,
                    infoMessage = if (!hadPeers && remotePeers.isNotEmpty()) {
                        if (shouldAutoSplit) {
                            "Player ${remotePeers.first().slot} joined! Split controls ON (P1 WASD • P2 Arrows)."
                        } else {
                            "Player ${remotePeers.first().slot} joined 1v1 room!"
                        }
                    } else state.infoMessage
                )
            }
            if (newlyAutoSplit) {
                transport.updateRoomSplitMode(true)
            }
        },
        onJoinedAsGuestSlot = { slot, hostName, pcHost, pcPort, splitMode ->
            _uiState.update { state ->
                val effectiveSplit = splitMode || state.settings.local1v1InputSplit
                val updatedSettings = if (effectiveSplit != state.settings.local1v1InputSplit) {
                    state.settings.copy(local1v1InputSplit = effectiveSplit).also { prefsRepo.saveSettings(it) }
                } else state.settings
                val selfPlayer = ConnectedPlayerInfo(
                    slot = slot,
                    displayName = "Your Phone",
                    isSelf = true,
                    isHost = false,
                    pingMs = 4,
                    signalBars = 4,
                    protocolLabel = "Wi-Fi UDP"
                )
                val hostPlayer = ConnectedPlayerInfo(
                    slot = 1,
                    displayName = hostName.ifBlank { "Host Phone" },
                    isSelf = false,
                    isHost = true,
                    pingMs = 3,
                    signalBars = 4,
                    protocolLabel = "Wi-Fi UDP"
                )
                state.copy(
                    activePlayerSlot = slot,
                    isHostingRoom = false,
                    isConnected = true,
                    connectedHostName = if (pcHost.isNotBlank()) pcHost else hostName,
                    connectedHostAddress = pcHost,
                    manualPortInput = pcPort.toString(),
                    settings = updatedSettings,
                    connectedPlayers = listOf(hostPlayer, selfPlayer),
                    infoMessage = "Joined as Player $slot (Arrows + Enter/RShift • independent of P1!)"
                )
            }
            transport.updateRoomSplitMode(true)
        },
        onBluetoothStateChanged = { supported, registered, discoverable ->
            _uiState.update {
                it.copy(
                    bluetoothSupported = supported,
                    bluetoothRegistered = registered,
                    bluetoothDiscoverable = discoverable
                )
            }
        },
        onTransportNotice = { msg ->
            _uiState.update { it.copy(infoMessage = msg, isConnecting = false) }
        },
        onOnlineRelayStateChanged = { online ->
            _uiState.update { it.copy(isOnlineRelayConnected = online) }
        },
        onBluetoothCompatChanged = { compat, needsRepair ->
            _uiState.update {
                it.copy(
                    bluetoothCompatModeActive = compat,
                    bluetoothNeedsRepairPrompt = needsRepair
                )
            }
        }
    )

    init {
        val initial = _uiState.value
        transport.initEngine(initial.roomPin)
        transport.updateRoomSplitMode(initial.settings.local1v1InputSplit)
        gyroEngine.setActive(initial.settings.gyroAimingEnabled, initial.settings.gyroSensitivity)
        startTelemetryLoop()
        scanHosts()
        attemptAutoReconnectOnLaunch(initial)
    }

    private fun attemptAutoReconnectOnLaunch(initial: GameControllerUiState) {
        if (!initial.settings.autoReconnectOnLaunch) return
        val last = initial.lastPairedHost ?: return
        if (last.isAccessory) return
        if (last.protocol != ConnectionProtocol.BLUETOOTH && isBluetoothMacAddress(last.address)) return
        viewModelScope.launch {
            if (last.protocol == ConnectionProtocol.BLUETOOTH) {
                // Wait briefly for Bluetooth HID profile registration before attempting silent reconnect
                repeat(10) {
                    if (_uiState.value.bluetoothRegistered) return@repeat
                    delay(250L)
                }
                if (!_uiState.value.isConnected && _uiState.value.bluetoothRegistered) {
                    transport.connect(last, silent = true)
                }
            } else {
                delay(450L)
                if (!_uiState.value.isConnected) {
                    transport.connect(last, silent = true)
                }
            }
        }
    }

    private fun buildInitialState(): GameControllerUiState {
        val settings = prefsRepo.loadSettings()
        val presets = prefsRepo.loadPresets()
        val activePresetId = prefsRepo.loadActivePresetId()
        val split = prefsRepo.loadSplitBindings()
        val keyMap = prefsRepo.loadKeyMapConfig()
        val protocol = prefsRepo.loadLastProtocol()
        val lastHost = prefsRepo.loadLastHost()
        val pin = prefsRepo.loadOrGenerateRoomPin()
        val validLastIpHost = lastHost?.takeIf {
            it.protocol != ConnectionProtocol.BLUETOOTH && !isBluetoothMacAddress(it.address)
        }
        val defaultPlayers = buildPlayerRoster(
            selfSlot = 1,
            selfPing = 3,
            protocolLabel = protocol.label,
            isHost = true,
            remotePeers = emptyList()
        )
        return GameControllerUiState(
            protocol = protocol,
            lastPairedHost = lastHost,
            connectedHostName = lastHost?.name ?: "No Host • Standalone Ready",
            manualHostInput = validLastIpHost?.address.orEmpty(),
            manualPortInput = (validLastIpHost?.port?.takeIf { it > 0 }
                ?: if (protocol == ConnectionProtocol.WIRELESS_ADB) GameControllerTransportEngine.DEFAULT_ADB_PORT
                else GameControllerTransportEngine.DEFAULT_UDP_PORT).toString(),
            roomPin = pin,
            roomInvitePayload = GameQrCodec.buildRoomInvitePayload(
                hostIp = "192.168.1.1",
                roomPort = GameControllerTransportEngine.ROOM_RELAY_PORT,
                pin = pin,
                roomName = Build.MODEL ?: "DroidHub P1",
                pcHost = validLastIpHost?.address.orEmpty(),
                pcPort = validLastIpHost?.port?.takeIf { it > 0 } ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                splitMode = settings.local1v1InputSplit,
                relayUrl = settings.onlineRelayUrl
            ),
            connectedPlayers = defaultPlayers,
            settings = settings,
            splitBindings = split,
            keyMapConfig = keyMap,
            presets = presets,
            activePresetId = activePresetId,
            statusBannerText = "${protocol.label} • Ready"
        )
    }

    private fun isBluetoothMacAddress(value: String): Boolean =
        value.trim().matches(Regex("^[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}$"))

    private fun buildPlayerRoster(
        selfSlot: Int,
        selfPing: Int,
        protocolLabel: String,
        isHost: Boolean,
        remotePeers: List<ConnectedPlayerInfo>
    ): List<ConnectedPlayerInfo> {
        val selfInfo = ConnectedPlayerInfo(
            slot = selfSlot,
            displayName = "Your Phone",
            isSelf = true,
            isHost = isHost,
            pingMs = selfPing,
            signalBars = 4,
            protocolLabel = protocolLabel
        )
        return (listOf(selfInfo) + remotePeers.filter { it.slot != selfSlot }).sortedBy { it.slot }
    }

    private fun buildInvitePayload(
        pin: String,
        pcHost: String,
        pcPort: Int,
        split: Boolean,
        relayUrl: String
    ): String {
        val localIp = transport.getLocalIpv4Address().ifBlank { "192.168.1.1" }
        return GameQrCodec.buildRoomInvitePayload(
            hostIp = localIp,
            roomPort = GameControllerTransportEngine.ROOM_RELAY_PORT,
            pin = pin,
            roomName = Build.MODEL ?: "DroidHub Room",
            pcHost = pcHost,
            pcPort = pcPort,
            splitMode = split,
            relayUrl = relayUrl
        )
    }

    private fun startTelemetryLoop() {
        viewModelScope.launch {
            val clockFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
            while (isActive) {
                val batteryIntent = runCatching {
                    appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                }.getOrNull()
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 85
                val clock = clockFmt.format(Date())
                val s = _uiState.value
                val invite = buildInvitePayload(
                    pin = s.roomPin,
                    pcHost = s.connectedHostAddress,
                    pcPort = s.manualPortInput.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                    split = s.settings.local1v1InputSplit,
                    relayUrl = s.settings.onlineRelayUrl
                )
                _uiState.update {
                    it.copy(
                        telemetry = it.telemetry.copy(batteryPercent = pct, clockText = clock),
                        roomInvitePayload = invite
                    )
                }
                delay(15_000L)
            }
        }
    }

    // =========================================================================
    // Navigation & Messages
    // =========================================================================

    fun navigateTo(screen: ControllerScreenRoute) {
        _uiState.update { it.copy(currentScreen = screen) }
        if (screen == ControllerScreenRoute.PAIRING) {
            scanHosts()
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(infoMessage = null, errorMessage = null) }
    }

    fun showNotice(message: String) {
        _uiState.update { it.copy(infoMessage = message) }
    }

    // =========================================================================
    // Connection & Multiplayer Pairing
    // =========================================================================

    fun selectProtocol(protocol: ConnectionProtocol) {
        prefsRepo.saveLastProtocol(protocol)
        val defaultPort = when (protocol) {
            ConnectionProtocol.WIFI_UDP -> "42100"
            ConnectionProtocol.WIRELESS_ADB -> "5555"
            ConnectionProtocol.BLUETOOTH -> "0"
        }
        _uiState.update {
            val cleanedHost = if (protocol != ConnectionProtocol.BLUETOOTH && isBluetoothMacAddress(it.manualHostInput)) {
                ""
            } else {
                it.manualHostInput
            }
            it.copy(
                protocol = protocol,
                manualHostInput = cleanedHost,
                manualPortInput = defaultPort,
                discoveredHosts = emptyList(),
                statusBannerText = if (it.isConnected) it.statusBannerText else "${protocol.label} • Ready"
            )
        }
        scanHosts()
    }

    fun setTargetPlatform(mode: TargetPlatformMode) {
        _uiState.update {
            it.copy(
                targetPlatform = mode,
                telemetry = it.telemetry.copy(lastActionBadge = mode.fullName)
            )
        }
        when (mode) {
            TargetPlatformMode.BROWSER -> selectGameInputProfile(GameInputProfile.BROWSER_WASD_MOUSE)
            TargetPlatformMode.SMART_TV -> selectGameInputProfile(GameInputProfile.TV_TABLET_NAV)
            TargetPlatformMode.TABLET -> selectGameInputProfile(GameInputProfile.GAMEPAD_STANDARD)
            TargetPlatformMode.PC -> {
                if (_uiState.value.settings.gameInputProfile == GameInputProfile.TV_TABLET_NAV) {
                    selectGameInputProfile(GameInputProfile.GAMEPAD_STANDARD)
                }
            }
        }
    }

    fun cycleGameInputProfile() {
        val entries = GameInputProfile.entries
        val current = _uiState.value.settings.gameInputProfile
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        selectGameInputProfile(next)
    }

    fun selectGameInputProfile(profile: GameInputProfile) {
        val s = _uiState.value
        val keepSplitForMultiplayer = s.connectedPlayers.size >= 2
        val updatedSettings = when (profile) {
            GameInputProfile.GAMEPAD_STANDARD -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = false,
                local1v1InputSplit = keepSplitForMultiplayer
            )
            GameInputProfile.BROWSER_WASD_MOUSE -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = true,
                local1v1InputSplit = keepSplitForMultiplayer
            )
            GameInputProfile.BROWSER_1V1_SPLIT -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = false,
                local1v1InputSplit = true
            )
            GameInputProfile.TV_TABLET_NAV -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = false,
                local1v1InputSplit = keepSplitForMultiplayer
            )
            GameInputProfile.FPS_GYRO_AIM -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = false,
                local1v1InputSplit = keepSplitForMultiplayer,
                gyroAimingEnabled = true,
                triggerThreshold = 0.08f
            )
            GameInputProfile.BROWSER_RACING -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = true,
                local1v1InputSplit = keepSplitForMultiplayer
            )
            GameInputProfile.BROWSER_FIGHTING -> s.settings.copy(
                gameInputProfile = profile,
                unsupportedGameKeyMap = true,
                local1v1InputSplit = keepSplitForMultiplayer
            )
        }
        prefsRepo.saveSettings(updatedSettings)
        transport.updateRoomSplitMode(updatedSettings.local1v1InputSplit)
        gyroEngine.setActive(updatedSettings.gyroAimingEnabled, updatedSettings.gyroSensitivity)
        // Never hijack LT/RT as Mouse Clicks automatically — user enables Mouse explicitly when needed!
        val mouseOn = false
        _uiState.update { state ->
            state.copy(
                settings = updatedSettings,
                mouseToggleEnabled = mouseOn,
                roomInvitePayload = buildInvitePayload(
                    pin = state.roomPin,
                    pcHost = state.connectedHostAddress,
                    pcPort = state.manualPortInput.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                    split = updatedSettings.local1v1InputSplit,
                    relayUrl = updatedSettings.onlineRelayUrl
                ),
                telemetry = state.telemetry.copy(
                    lastActionBadge = if (profile == GameInputProfile.BROWSER_RACING) {
                        "Racing (WASD+Arrows) • Click game window"
                    } else {
                        "${profile.title} Active"
                    }
                )
            )
        }
        transport.sendActiveGenreMode(profile)
        dispatchCurrentInput()
    }

    /**
     * 1-tap Genre Remote Console switcher used directly from the main controller strip.
     */
    fun selectGenreConsole(presetId: String) {
        switchPreset(presetId)
    }

    fun connectOnlineRelay(relayUrl: String) {
        val clean = relayUrl.trim()
        updateSettings { it.copy(onlineRelayUrl = clean) }
        if (clean.isBlank()) {
            transport.disconnectOnlineRelay()
            showNotice("Online Multiplayer Relay disconnected.")
            return
        }
        val s = _uiState.value
        transport.connectOnlineRelay(
            relayUrl = clean,
            roomPin = s.roomPin,
            isHost = s.isHostingRoom,
            myPhoneName = Build.MODEL ?: "DroidHub Phone",
            splitMode = s.settings.local1v1InputSplit
        )
    }

    fun disconnectOnlineRelay() {
        transport.disconnectOnlineRelay()
    }

    fun scanHosts() {
        _uiState.update { it.copy(isScanning = true) }
        transport.scanForHosts(_uiState.value.protocol)
        viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(isScanning = false) }
        }
    }

    fun updateManualHost(value: String) {
        _uiState.update { it.copy(manualHostInput = value) }
    }

    fun updateManualPort(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(5)
        _uiState.update { it.copy(manualPortInput = cleaned) }
    }

    fun updateAdbPairingCode(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(adbPairingCodeInput = cleaned) }
    }

    fun updateAdbPairingPort(value: String) {
        val cleaned = value.filter { it.isDigit() }.take(5)
        _uiState.update { it.copy(adbPairingPortInput = cleaned) }
    }

    fun toggleAdbPairingFields() {
        _uiState.update { it.copy(showAdbPairingFields = !it.showAdbPairingFields) }
    }

    fun connectToHost(host: DiscoveredHost) {
        prefsRepo.saveLastHost(host)
        prefsRepo.saveLastProtocol(host.protocol)
        _uiState.update {
            val isIpHost = host.protocol != ConnectionProtocol.BLUETOOTH && !isBluetoothMacAddress(host.address)
            it.copy(
                protocol = host.protocol,
                isConnecting = true,
                lastPairedHost = host,
                manualHostInput = if (isIpHost) host.address else it.manualHostInput,
                manualPortInput = if (isIpHost && host.port > 0) host.port.toString() else it.manualPortInput
            )
        }
        transport.connect(host)
    }

    fun connectManualHost() {
        val s = _uiState.value
        val hostStr = s.manualHostInput.trim()
        if (hostStr.isBlank()) {
            _uiState.update { it.copy(isConnecting = false) }
            showNotice("Enter a target IP address (e.g. 192.168.1.40).")
            return
        }
        if (isBluetoothMacAddress(hostStr)) {
            _uiState.update { it.copy(manualHostInput = "", isConnecting = false) }
            showNotice("That is a Bluetooth MAC address — enter a Wi-Fi IP address instead.")
            return
        }
        val port = s.manualPortInput.toIntOrNull()?.takeIf { it > 0 }
            ?: if (s.protocol == ConnectionProtocol.WIRELESS_ADB) GameControllerTransportEngine.DEFAULT_ADB_PORT
            else GameControllerTransportEngine.DEFAULT_UDP_PORT
        val host = DiscoveredHost(
            id = "manual_${s.protocol.name}_$hostStr:$port",
            name = if (s.targetPlatform == TargetPlatformMode.SMART_TV) "Smart TV ($hostStr)" else hostStr,
            address = hostStr,
            port = port,
            wsPort = port + 1,
            protocol = s.protocol,
            platform = s.targetPlatform
        )
        prefsRepo.saveLastHost(host)
        _uiState.update { it.copy(isConnecting = true, lastPairedHost = host) }
        transport.connect(
            host = host,
            pairingCode = s.adbPairingCodeInput,
            pairingPort = s.adbPairingPortInput.toIntOrNull() ?: 0
        )
    }

    fun reconnectLastHost() {
        val last = _uiState.value.lastPairedHost ?: run {
            navigateTo(ControllerScreenRoute.PAIRING)
            return
        }
        connectToHost(last)
    }

    fun disconnect() {
        transport.disconnect()
    }

    fun repairBluetoothHost(address: String? = null) {
        val targetAddr = address
            ?: _uiState.value.lastPairedHost?.takeIf { it.protocol == ConnectionProtocol.BLUETOOTH }?.address
            ?: _uiState.value.discoveredHosts.firstOrNull { it.protocol == ConnectionProtocol.BLUETOOTH && !it.isAccessory }?.address
        val removed = if (!targetAddr.isNullOrBlank()) transport.removeBond(targetAddr) else false
        _uiState.update {
            it.copy(
                bluetoothNeedsRepairPrompt = false,
                infoMessage = if (removed) {
                    "Old bond cleared. Tap 'Make Discoverable', then add this phone from PC Bluetooth settings."
                } else {
                    "Remove this phone in PC & phone Bluetooth settings, then tap 'Make Discoverable' to re-pair cleanly."
                }
            )
        }
    }

    fun regenerateRoomPin() {
        val newPin = prefsRepo.regenerateRoomPin()
        transport.updateRoomPin(newPin)
        _uiState.update {
            it.copy(
                roomPin = newPin,
                roomInvitePayload = buildInvitePayload(
                    pin = newPin,
                    pcHost = it.connectedHostAddress,
                    pcPort = it.manualPortInput.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                    split = it.settings.local1v1InputSplit,
                    relayUrl = it.settings.onlineRelayUrl
                ),
                infoMessage = "New 1v1 Room PIN: $newPin"
            )
        }
    }

    fun joinRoomFromCode(rawInput: String) {
        val parsed = GameQrCodec.parseInvitePayload(rawInput)
        if (parsed == null) {
            showNotice("Enter a valid 4-digit Room PIN, IP:Port, or scan a host QR.")
            return
        }
        if (parsed.pin.isBlank() && parsed.hostIp.isNotBlank()) {
            // Direct IP:Port PC/TV connect
            connectToHost(
                DiscoveredHost(
                    id = "qr_${parsed.hostIp}:${parsed.port}",
                    name = parsed.roomName,
                    address = parsed.hostIp,
                    port = parsed.port,
                    wsPort = parsed.port + 1,
                    protocol = ConnectionProtocol.WIFI_UDP
                )
            )
            return
        }
        transport.joinFriendRoom(parsed, Build.MODEL ?: "Player 2 Phone")
    }

    fun switchLocalPlayerSlot() {
        _uiState.update { state ->
            val next = if (state.activePlayerSlot >= 4) 1 else state.activePlayerSlot + 1
            val updatedPlayers = state.connectedPlayers.map { p ->
                if (p.isSelf) p.copy(slot = next) else p
            }
            val keyHint = when (next) {
                2 -> "P2 • Arrows + Enter / RShift / RCtrl (separate from P1!)"
                3 -> "P3 • IJKL + 7 / 8 / 9 / 0"
                4 -> "P4 • TFGH + Z / X / C / V"
                else -> if (state.settings.local1v1InputSplit) {
                    "P1 • WASD + Space / F / G / E"
                } else {
                    "Switched active slot to P1"
                }
            }
            val nextSettings = if (next >= 2 &&
                !state.settings.local1v1InputSplit &&
                state.settings.gameInputProfile != GameInputProfile.GAMEPAD_STANDARD
            ) {
                state.settings.copy(local1v1InputSplit = true).also { prefsRepo.saveSettings(it) }
            } else {
                state.settings
            }
            transport.updateRoomSplitMode(nextSettings.local1v1InputSplit)
            state.copy(
                activePlayerSlot = next,
                settings = nextSettings,
                connectedPlayers = updatedPlayers,
                infoMessage = keyHint
            )
        }
        dispatchCurrentInput()
    }

    // =========================================================================
    // Real-time 120Hz/144Hz Controller Input Dispatch
    // =========================================================================

    fun setButtonPressed(mask: Int, pressed: Boolean, actionLabel: String = "") {
        val prev = rawButtonsMask
        rawButtonsMask = if (pressed) rawButtonsMask or mask else rawButtonsMask and mask.inv()
        if (pressed && _uiState.value.turboEnabled && isTurboEligible(mask)) {
            turboTargetMask = turboTargetMask or mask
            ensureTurboLoopRunning()
        } else if (!pressed) {
            turboTargetMask = turboTargetMask and mask.inv()
        }
        if (prev != rawButtonsMask) {
            if (pressed) {
                triggerButtonFeedback(actionLabel)
            }
            dispatchCurrentInput()
        }
    }

    /**
     * Atomically clears [clearMask] and sets [setMask] in a single input frame so
     * fast steering/D-Pad reversals and multi-button swaps never emit an intermediate zero-gap packet.
     */
    fun replaceButtonsMask(clearMask: Int, setMask: Int, actionLabel: String = "") {
        val prev = rawButtonsMask
        val next = (rawButtonsMask and clearMask.inv()) or setMask
        rawButtonsMask = next
        val clearedOnly = clearMask and setMask.inv()
        if (clearedOnly != 0) {
            turboTargetMask = turboTargetMask and clearedOnly.inv()
        }
        if (setMask != 0 && _uiState.value.turboEnabled && isTurboEligible(setMask)) {
            turboTargetMask = turboTargetMask or setMask
            ensureTurboLoopRunning()
        }
        if (prev != next) {
            if (setMask != 0 && actionLabel.isNotBlank()) {
                triggerButtonFeedback(actionLabel)
            }
            dispatchCurrentInput()
        }
    }

    private fun isTurboEligible(mask: Int): Boolean {
        val faceAndBumpers = GamepadInputState.BTN_A or
            GamepadInputState.BTN_B or
            GamepadInputState.BTN_X or
            GamepadInputState.BTN_Y or
            GamepadInputState.BTN_LB or
            GamepadInputState.BTN_RB
        return (mask and faceAndBumpers) != 0
    }

    private fun ensureTurboLoopRunning() {
        if (turboJob?.isActive == true) return
        turboJob = viewModelScope.launch {
            while (isActive && _uiState.value.turboEnabled && turboTargetMask != 0) {
                val hz = _uiState.value.settings.turboRateHz.coerceIn(5, 30)
                val intervalMs = (1000L / (hz * 2)).coerceAtLeast(16L)
                turboPulseOn = !turboPulseOn
                dispatchCurrentInput()
                delay(intervalMs)
            }
            turboPulseOn = true
            dispatchCurrentInput()
        }
    }

    fun setLeftStick(x: Float, y: Float) {
        rawLeftX = x.coerceIn(-1f, 1f)
        rawLeftY = y.coerceIn(-1f, 1f)
        dispatchCurrentInput()
    }

    fun setRightStick(x: Float, y: Float) {
        rawRightX = x.coerceIn(-1f, 1f)
        rawRightY = y.coerceIn(-1f, 1f)
        dispatchCurrentInput()
    }

    fun setLeftTrigger(value: Float) {
        rawLt = value.coerceIn(0f, 1f)
        dispatchCurrentInput()
    }

    fun setRightTrigger(value: Float) {
        rawRt = value.coerceIn(0f, 1f)
        dispatchCurrentInput()
    }

    fun triggerMacro(placement: ControlPlacement) {
        val badge = "${placement.macroLabel}: ${placement.macroCommand.ifBlank { "Macro" }}"
        triggerButtonFeedback(badge)
        if (placement.id == GameControlId.EXTRA_TRIGGER_L) {
            setLeftTrigger(1f)
            viewModelScope.launch { delay(90L); setLeftTrigger(0f) }
        } else if (placement.id == GameControlId.EXTRA_TRIGGER_R) {
            setRightTrigger(1f)
            viewModelScope.launch { delay(90L); setRightTrigger(0f) }
        } else {
            val mask = if (placement.id == GameControlId.MACRO_M1) GamepadInputState.BTN_M1 else GamepadInputState.BTN_GUIDE
            rawButtonsMask = rawButtonsMask or mask
            dispatchCurrentInput()
            transport.sendUtilityCommand("MACRO|${placement.macroCommand}")
            viewModelScope.launch {
                delay(90L)
                rawButtonsMask = rawButtonsMask and mask.inv()
                dispatchCurrentInput()
            }
        }
    }

    fun toggleTurbo() {
        val next = !_uiState.value.turboEnabled
        _uiState.update {
            it.copy(
                turboEnabled = next,
                telemetry = it.telemetry.copy(
                    lastActionBadge = if (next) "Turbo ON (${it.settings.turboRateHz}Hz)" else "Turbo OFF"
                )
            )
        }
        if (!next) {
            turboTargetMask = 0
            turboPulseOn = true
            dispatchCurrentInput()
        }
    }

    fun toggleGyroAiming() {
        val s = _uiState.value
        val next = !s.settings.gyroAimingEnabled
        val updated = s.settings.copy(gyroAimingEnabled = next)
        prefsRepo.saveSettings(updated)
        gyroEngine.setActive(next, updated.gyroSensitivity)
        _uiState.update {
            it.copy(
                settings = updated,
                telemetry = it.telemetry.copy(
                    lastActionBadge = if (next) {
                        if (gyroEngine.isAvailable) "Gyro Aim ON" else "Gyro Unavailable"
                    } else "Gyro Aim OFF"
                )
            )
        }
    }

    fun toggleMouseToggle() {
        val next = !_uiState.value.mouseToggleEnabled
        _uiState.update {
            it.copy(
                mouseToggleEnabled = next,
                telemetry = it.telemetry.copy(
                    lastActionBadge = if (next) "Air-Mouse ON (RS + Triggers)" else "Gamepad Mode"
                )
            )
        }
        dispatchCurrentInput()
    }

    fun handleUtilityAction(command: String, label: String) {
        when (command) {
            "MIC_MUTE" -> _uiState.update {
                val next = !it.micMuted
                it.copy(
                    micMuted = next,
                    telemetry = it.telemetry.copy(lastActionBadge = if (next) "Mic Muted" else "Mic Live")
                )
            }
            "RECORD" -> _uiState.update {
                val next = !it.recordingActive
                it.copy(
                    recordingActive = next,
                    telemetry = it.telemetry.copy(lastActionBadge = if (next) "Clip Recording" else "Recording Saved")
                )
            }
            else -> _uiState.update {
                it.copy(telemetry = it.telemetry.copy(lastActionBadge = label))
            }
        }
        transport.sendUtilityCommand(command)
    }

    private fun triggerButtonFeedback(label: String) {
        val s = _uiState.value.settings
        GameHapticEngine.triggerClick(
            context = appContext,
            fallback = null,
            enabled = s.hapticRumbleEnabled,
            intensity = s.hapticIntensity,
            heavy = false
        )
        if (label.isNotBlank()) {
            _uiState.update { state ->
                val badge = if (!state.isConnected && !state.isOnlineRelayConnected) {
                    "$label • Tap Pair to connect PC/TV"
                } else {
                    label
                }
                state.copy(telemetry = state.telemetry.copy(lastActionBadge = badge))
            }
        }
    }

    private fun dispatchCurrentInput(
        overrideRightX: Float? = null,
        overrideRightY: Float? = null
    ) {
        val state = _uiState.value
        val cfg = state.settings
        val effectiveMask = if (state.turboEnabled && !turboPulseOn && turboTargetMask != 0) {
            rawButtonsMask and turboTargetMask.inv()
        } else {
            rawButtonsMask
        }

        val (lx, ly) = GamepadInputState.applyStickCalibration(
            rawLeftX, rawLeftY, cfg.stickDeadzone, cfg.sensitivityCurve, cfg.invertXYAxis
        )
        val (rx, ry) = GamepadInputState.applyStickCalibration(
            overrideRightX ?: rawRightX,
            overrideRightY ?: rawRightY,
            cfg.stickDeadzone,
            cfg.sensitivityCurve,
            cfg.invertXYAxis
        )
        val ltCal = GamepadInputState.applyTriggerThreshold(rawLt, cfg.triggerThreshold)
        val rtCal = GamepadInputState.applyTriggerThreshold(rawRt, cfg.triggerThreshold)

        // Haptic dual-motor trigger rumble edge-triggered once per heavy RT pull
        val isHeavyRt = rtCal > 0.85f
        if (isHeavyRt && !wasRtHeavyRumbleActive && cfg.hapticRumbleEnabled) {
            GameHapticEngine.triggerDualMotorRumble(appContext, true, cfg.hapticIntensity, pulseMs = 16L)
        }
        wasRtHeavyRumbleActive = isHeavyRt

        val frame = GamepadInputState(
            buttonsMask = effectiveMask,
            leftX = lx,
            leftY = ly,
            rightX = rx,
            rightY = ry,
            lt = ltCal,
            rt = rtCal,
            playerSlot = state.activePlayerSlot,
            seq = seqCounter.incrementAndGet() and 0xFF
        )

        _uiState.update { it.copy(inputState = frame) }
        transport.sendGamepadState(
            state = frame,
            settings = cfg,
            mouseToggle = state.mouseToggleEnabled,
            splitBindings = state.splitBindings,
            keyMapConfig = state.keyMapConfig
        )
    }

    // =========================================================================
    // Settings, Split Bindings, Key-Map & Interactive Layout Editor
    // =========================================================================

    fun updateSettings(transform: (ControllerSettings) -> ControllerSettings) {
        _uiState.update { state ->
            val updated = transform(state.settings)
            prefsRepo.saveSettings(updated)
            transport.updateRoomSplitMode(updated.local1v1InputSplit)
            gyroEngine.setActive(updated.gyroAimingEnabled, updated.gyroSensitivity)
            state.copy(
                settings = updated,
                roomInvitePayload = buildInvitePayload(
                    pin = state.roomPin,
                    pcHost = state.connectedHostAddress,
                    pcPort = state.manualPortInput.toIntOrNull() ?: GameControllerTransportEngine.DEFAULT_UDP_PORT,
                    split = updated.local1v1InputSplit,
                    relayUrl = updated.onlineRelayUrl
                )
            )
        }
    }

    fun updateSplitBindings(config: Split1v1BindingsConfig) {
        prefsRepo.saveSplitBindings(config)
        _uiState.update { it.copy(splitBindings = config, infoMessage = "Saved P1 + P2 split bindings") }
    }

    fun updateKeyMapConfig(config: KeyMapConfig) {
        prefsRepo.saveKeyMapConfig(config)
        _uiState.update { it.copy(keyMapConfig = config, infoMessage = "Saved Game Key-Map bindings") }
    }

    fun resetAllControllerSettings() {
        prefsRepo.resetAllControllerSettings()
        val defaults = ControllerSettings()
        val defaultPresets = DefaultLayoutPresets.builtInPresets()
        gyroEngine.setActive(defaults.gyroAimingEnabled, defaults.gyroSensitivity)
        _uiState.update {
            it.copy(
                settings = defaults,
                splitBindings = Split1v1BindingsConfig(),
                keyMapConfig = KeyMapConfig(),
                presets = defaultPresets,
                activePresetId = "xbox_default",
                infoMessage = "Controller settings & layouts reset to defaults."
            )
        }
    }

    fun selectEditorControl(id: GameControlId?) {
        _uiState.update { it.copy(selectedEditorControlId = id) }
    }

    fun updateSelectedPlacement(transform: (ControlPlacement) -> ControlPlacement) {
        val state = _uiState.value
        val targetId = state.selectedEditorControlId ?: return
        val preset = state.activePreset ?: return
        val newPlacements = preset.placements.map { p ->
            if (p.id == targetId) transform(p) else p
        }
        saveUpdatedPreset(preset.copy(placements = newPlacements))
    }

    fun moveControlPlacement(id: GameControlId, xFrac: Float, yFrac: Float) {
        val state = _uiState.value
        val preset = state.activePreset ?: return
        val newPlacements = preset.placements.map { p ->
            if (p.id == id) p.copy(
                xFrac = xFrac.coerceIn(0.04f, 0.96f),
                yFrac = yFrac.coerceIn(0.10f, 0.92f)
            ) else p
        }
        saveUpdatedPreset(preset.copy(placements = newPlacements))
    }

    fun makeFillSelectedControl() {
        val state = _uiState.value
        val targetId = state.selectedEditorControlId ?: return
        val preset = state.activePreset ?: return
        val newPlacements = preset.placements.map { p ->
            if (p.id == targetId) {
                val expand = p.scale < 1.30f
                p.copy(
                    scale = if (expand) 1.38f else 1.0f,
                    opacity = 1.0f
                )
            } else p
        }
        saveUpdatedPreset(preset.copy(placements = newPlacements))
    }

    fun makeFillScreenLayout() {
        val state = _uiState.value
        val preset = state.activePreset ?: return
        val filledSettings = state.settings.copy(autoFitAllScreens = true)
        prefsRepo.saveSettings(filledSettings)
        val newPlacements = preset.placements.map { p ->
            if (!p.visible) return@map p
            when (preset.id) {
                "racing" -> when (p.id) {
                    GameControlId.DPAD -> p.copy(xFrac = 0.20f, yFrac = 0.64f, scale = 1.36f, opacity = 1.0f)
                    GameControlId.LT -> p.copy(xFrac = 0.72f, yFrac = 0.69f, scale = 1.28f, opacity = 1.0f)
                    GameControlId.RT -> p.copy(xFrac = 0.90f, yFrac = 0.65f, scale = 1.38f, opacity = 1.0f)
                    GameControlId.ABXY_CLUSTER -> p.copy(xFrac = 0.82f, yFrac = 0.26f, scale = 1.06f, opacity = 1.0f)
                    GameControlId.CENTER_HUB -> p.copy(xFrac = 0.50f, yFrac = 0.54f, scale = 1.0f, opacity = 1.0f)
                    else -> p.copy(scale = p.scale.coerceAtLeast(1.15f), opacity = 1.0f)
                }
                "fighting" -> when (p.id) {
                    GameControlId.DPAD -> p.copy(xFrac = 0.18f, yFrac = 0.60f, scale = 1.42f, opacity = 1.0f)
                    GameControlId.ABXY_CLUSTER -> p.copy(xFrac = 0.80f, yFrac = 0.58f, scale = 1.28f, opacity = 1.0f)
                    GameControlId.CENTER_HUB -> p.copy(xFrac = 0.50f, yFrac = 0.54f, scale = 1.0f, opacity = 1.0f)
                    else -> p.copy(scale = p.scale.coerceAtLeast(1.15f), opacity = 1.0f)
                }
                else -> when (p.id) {
                    GameControlId.LT -> p.copy(xFrac = 0.08f, yFrac = 0.17f, scale = 1.32f, opacity = 1.0f)
                    GameControlId.LB -> p.copy(xFrac = 0.21f, yFrac = 0.17f, scale = 1.24f, opacity = 1.0f)
                    GameControlId.LEFT_STICK -> p.copy(xFrac = 0.15f, yFrac = 0.49f, scale = 1.26f, opacity = 1.0f)
                    GameControlId.DPAD -> p.copy(xFrac = 0.15f, yFrac = 0.81f, scale = 1.22f, opacity = 1.0f)
                    GameControlId.CENTER_HUB -> p.copy(xFrac = 0.50f, yFrac = 0.52f, scale = 1.08f, opacity = 1.0f)
                    GameControlId.RB -> p.copy(xFrac = 0.79f, yFrac = 0.17f, scale = 1.24f, opacity = 1.0f)
                    GameControlId.RT -> p.copy(xFrac = 0.92f, yFrac = 0.17f, scale = 1.32f, opacity = 1.0f)
                    GameControlId.ABXY_CLUSTER -> p.copy(xFrac = 0.85f, yFrac = 0.49f, scale = 1.26f, opacity = 1.0f)
                    GameControlId.RIGHT_STICK -> p.copy(xFrac = 0.85f, yFrac = 0.81f, scale = 1.24f, opacity = 1.0f)
                    else -> p.copy(scale = p.scale.coerceAtLeast(1.15f), opacity = 1.0f)
                }
            }
        }
        val updatedList = _uiState.value.presets.map {
            if (it.id == preset.id) preset.copy(placements = newPlacements) else it
        }
        prefsRepo.savePresets(updatedList)
        _uiState.update {
            it.copy(
                settings = filledSettings,
                presets = updatedList,
                infoMessage = "Expanded controls to fill screen"
            )
        }
    }

    fun toggleExtraHubTools() {
        updateSettings { it.copy(showExtraHubTools = !it.showExtraHubTools) }
    }

    fun commitLayoutUpdate() {
        val state = _uiState.value
        prefsRepo.savePresets(state.presets)
        prefsRepo.saveActivePresetId(state.activePresetId)
        prefsRepo.saveSettings(state.settings)
        _uiState.update {
            it.copy(
                currentScreen = ControllerScreenRoute.MAIN_CONTROLLER,
                infoMessage = "Controller layout updated"
            )
        }
    }

    fun toggleControlVisibility(id: GameControlId) {
        val state = _uiState.value
        val preset = state.activePreset ?: return
        val newPlacements = preset.placements.map { p ->
            if (p.id == id) p.copy(visible = !p.visible) else p
        }
        saveUpdatedPreset(preset.copy(placements = newPlacements))
    }

    fun switchPreset(presetId: String) {
        prefsRepo.saveActivePresetId(presetId)
        _uiState.update { it.copy(activePresetId = presetId) }
        when (presetId) {
            "racing" -> selectGameInputProfile(GameInputProfile.BROWSER_RACING)
            "fighting" -> selectGameInputProfile(GameInputProfile.BROWSER_FIGHTING)
            "crazygames_1v1" -> selectGameInputProfile(GameInputProfile.BROWSER_WASD_MOUSE)
            "fps_pro" -> selectGameInputProfile(GameInputProfile.FPS_GYRO_AIM)
            "smart_tv" -> selectGameInputProfile(GameInputProfile.TV_TABLET_NAV)
            "xbox_default" -> selectGameInputProfile(GameInputProfile.GAMEPAD_STANDARD)
        }
    }

    fun createNewCustomPreset(name: String) {
        val clean = name.trim().ifBlank { "Custom ${_uiState.value.presets.size + 1}" }
        val basePlacements = _uiState.value.activePreset?.placements
            ?: GameControlId.entries.map { ControlPlacement(it) }
        val newPreset = ControllerLayoutPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = clean,
            isBuiltIn = false,
            placements = basePlacements
        )
        val updated = _uiState.value.presets + newPreset
        prefsRepo.savePresets(updated)
        prefsRepo.saveActivePresetId(newPreset.id)
        _uiState.update {
            it.copy(
                presets = updated,
                activePresetId = newPreset.id,
                infoMessage = "Saved preset \"$clean\""
            )
        }
    }

    fun renameActivePreset(newName: String) {
        val clean = newName.trim().takeIf { it.isNotBlank() } ?: return
        val preset = _uiState.value.activePreset ?: return
        saveUpdatedPreset(preset.copy(name = clean))
    }

    fun resetActivePresetLayout() {
        val preset = _uiState.value.activePreset ?: return
        val resetVersion = DefaultLayoutPresets.builtInPresets()
            .firstOrNull { it.id == preset.id }
            ?: ControllerLayoutPreset(
                id = preset.id,
                name = preset.name,
                isBuiltIn = preset.isBuiltIn,
                placements = GameControlId.entries.map { ControlPlacement(it) }
            )
        saveUpdatedPreset(resetVersion)
    }

    private fun saveUpdatedPreset(updatedPreset: ControllerLayoutPreset) {
        val updatedList = _uiState.value.presets.map {
            if (it.id == updatedPreset.id) updatedPreset else it
        }
        prefsRepo.savePresets(updatedList)
        _uiState.update { it.copy(presets = updatedList) }
    }

    override fun onCleared() {
        gyroEngine.release()
        transport.release()
        super.onCleared()
    }
}
