package com.example.feature.tools.pchid

enum class PcConnectionMode(val label: String) {
    WIFI("Wi-Fi Ultra"),
    BLUETOOTH("Bluetooth")
}

enum class HidControlTab(val label: String) {
    MOUSE("Mouse"),
    KEYBOARD("Keyboard"),
    MEDIA("Media")
}

enum class PcHidSubScreen(val title: String) {
    SWARM("Swarm controller"),
    MORE_OPTIONS("More options"),
    NUMBER_PAD("Number pad"),
    SEND_TEXT("Send text"),
    PRESENTATION("Presentation"),
    AIR_MOUSE("Air mouse"),
    LOCK_SLEEP("Lock or sleep PC"),
    MY_BUTTONS("My buttons"),
    SETTINGS("SETTINGS • DEVICE & CONTROLS"),
    BT_LOG("Bluetooth logs")
}

enum class KeyLabelSize(val label: String, val scale: Float) {
    SMALL("Small", 0.86f),
    NORMAL("Normal", 1.0f),
    LARGE("Large", 1.18f)
}

data class FavoriteApp(
    val id: String,
    val name: String,
    val command: String,
    val iconKey: String = "app"
)

enum class HidSupportStatus {
    CHECKING,
    SUPPORTED,
    BLUETOOTH_DISABLED,
    PERMISSION_REQUIRED,
    UNSUPPORTED,
    REGISTER_FAILED
}

data class PairedPcInfo(
    val name: String,
    val address: String,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val isComputerClass: Boolean = true
)

data class LanPcInfo(
    val name: String,
    val host: String,
    val tcpPort: Int = LanProtocol.DEFAULT_TCP_PORT,
    val udpPort: Int = LanProtocol.DEFAULT_UDP_PORT,
    val isSaved: Boolean = false,
    val savedPin: String = ""
)

data class SwarmDeviceInfo(
    val id: String,
    val name: String,
    val ip: String,
    val isPaused: Boolean = false,
    val eventCount: Long = 0L,
    val latencyMs: Int? = null,
    val connectedSeconds: Long = 0L,
    val isSelf: Boolean = false
)

data class SwarmSyncEvent(
    val label: String,
    val fromDevice: String,
    val timestampMs: Long
)

data class PcHidSettings(
    val pointerSpeed: Float = 1.5f,
    val scrollSpeed: Float = 1.0f,
    val naturalScrolling: Boolean = true,
    val vibrateOnTap: Boolean = true,
    val hapticIntensity: Float = 0.7f,
    val keepScreenOn: Boolean = true,
    val leftHandedMouse: Boolean = false,
    val autoConnect: Boolean = true,
    val pressEnterAfterSending: Boolean = true,
    val lastConnectedAddress: String = "",
    // New live layout & control preferences
    val keyboardScale: Float = 1.0f,
    val keyLabelSize: KeyLabelSize = KeyLabelSize.NORMAL,
    val showFunctionRow: Boolean = true,
    val touchpadScale: Float = 0.70f,
    val twoFingerScrollEnabled: Boolean = true,
    val dragLockDelayMs: Int = 300,
    val showMiddleMouseButton: Boolean = true,
    val compactMediaBar: Boolean = true
)

enum class CustomButtonColor(val label: String) {
    CARD("Default"),
    BLUE("Blue"),
    TEAL("Teal"),
    AMBER("Amber"),
    ROSE("Rose")
}

data class CustomHidButton(
    val id: String,
    val name: String,
    val modifiers: Int = 0,
    val keyUsage: Int = 0,
    val consumerUsage: Int = 0,
    val color: CustomButtonColor = CustomButtonColor.CARD
)

data class PcHidUiState(
    val connectionMode: PcConnectionMode = PcConnectionMode.WIFI,
    val supportStatus: HidSupportStatus = HidSupportStatus.CHECKING,
    val statusDetail: String = "",
    val pairedComputers: List<PairedPcInfo> = emptyList(),
    val otherPairedDevices: List<PairedPcInfo> = emptyList(),
    val showOtherDevices: Boolean = false,
    val showRepairHelp: Boolean = false,
    val btLastFailed: Boolean = false,
    val lanSearching: Boolean = false,
    val lanConnecting: Boolean = false,
    val lanHostInput: String = "",
    val lanPinInput: String = "",
    val lanDiscoveredPcs: List<LanPcInfo> = emptyList(),
    val lanSavedPcs: List<LanPcInfo> = emptyList(),
    val lanLatencyMs: Int? = null,
    val lanShowSetupSteps: Boolean = false,
    val swarmMaxSlots: Int = LanProtocol.MAX_SWARM_DEVICES,
    val swarmDevices: List<SwarmDeviceInfo> = emptyList(),
    val swarmLastSyncEvent: SwarmSyncEvent? = null,
    val swarmOpenStandalone: Boolean = false,
    val connectedTransport: PcConnectionMode? = null,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val activeTab: HidControlTab = HidControlTab.MOUSE,
    val subScreenStack: List<PcHidSubScreen> = emptyList(),
    val activeModifiers: Int = 0,
    val numLockState: Boolean? = null,
    val hasGyroscope: Boolean = false,
    val settings: PcHidSettings = PcHidSettings(),
    val favoriteApps: List<FavoriteApp> = emptyList(),
    val customButtons: List<CustomHidButton> = emptyList(),
    val isSendingText: Boolean = false,
    val presentationTimerSeconds: Long = 0L,
    val presentationTimerRunning: Boolean = false,
    val localDeviceName: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val btAppRegistered: Boolean = false,
    val btDiscoverableActive: Boolean = false,
    val btInAppPairingActive: Boolean = false,
    val btPairingStep: BtPairingStep = BtPairingStep.IDLE,
    val btPairingStepMessage: String = "",
    val btExternalSettingsWarning: Boolean = false,
    val btFailureCount: Int = 0,
    val btTestKeyConfirmed: Boolean = false,
    val btScanningNearby: Boolean = false,
    val btNearbyPcs: List<PairedPcInfo> = emptyList(),
    val btLogs: List<BtLogEntry> = emptyList(),
    val btDiagnostics: BtDiagnosticsSnapshot? = null
) {
    val isConnected: Boolean
        get() = connectedAddress != null

    val isConnectingAny: Boolean
        get() = lanConnecting ||
            pairedComputers.any { it.isConnecting } ||
            otherPairedDevices.any { it.isConnecting }

    val isHidReady: Boolean
        get() = supportStatus == HidSupportStatus.SUPPORTED && btAppRegistered

    val activeSubScreen: PcHidSubScreen?
        get() = subScreenStack.lastOrNull()

    val swarmAllPaused: Boolean
        get() = swarmDevices.isNotEmpty() && swarmDevices.all { it.isPaused }

    val swarmActiveCount: Int
        get() = swarmDevices.count { !it.isPaused }

    fun hasModifier(mask: Int): Boolean = (activeModifiers and mask) != 0
}
