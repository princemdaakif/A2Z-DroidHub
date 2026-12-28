package com.example.feature.tools.pchid

enum class HidControlTab(val label: String) {
    MOUSE("Mouse"),
    KEYBOARD("Keyboard"),
    MEDIA("Media")
}

enum class PcHidSubScreen(val title: String) {
    MORE_OPTIONS("More options"),
    NUMBER_PAD("Number pad"),
    SEND_TEXT("Send text"),
    PRESENTATION("Presentation"),
    AIR_MOUSE("Air mouse"),
    LOCK_SLEEP("Lock or sleep PC"),
    MY_BUTTONS("My buttons"),
    SETTINGS("Settings")
}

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

data class PcHidSettings(
    val pointerSpeed: Float = 1.35f,
    val scrollSpeed: Float = 1.15f,
    val naturalScrolling: Boolean = true,
    val vibrateOnTap: Boolean = true,
    val keepScreenOn: Boolean = true,
    val leftHandedMouse: Boolean = false,
    val autoConnect: Boolean = true,
    val pressEnterAfterSending: Boolean = true,
    val lastConnectedAddress: String = ""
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
    val supportStatus: HidSupportStatus = HidSupportStatus.CHECKING,
    val statusDetail: String = "",
    val pairedComputers: List<PairedPcInfo> = emptyList(),
    val otherPairedDevices: List<PairedPcInfo> = emptyList(),
    val showOtherDevices: Boolean = false,
    val showRepairHelp: Boolean = false,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val activeTab: HidControlTab = HidControlTab.MOUSE,
    val subScreenStack: List<PcHidSubScreen> = emptyList(),
    val activeModifiers: Int = 0,
    val numLockState: Boolean? = null,
    val hasGyroscope: Boolean = false,
    val settings: PcHidSettings = PcHidSettings(),
    val customButtons: List<CustomHidButton> = emptyList(),
    val isSendingText: Boolean = false,
    val presentationTimerSeconds: Long = 0L,
    val presentationTimerRunning: Boolean = false,
    val localDeviceName: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectedAddress != null

    val isConnectingAny: Boolean
        get() = pairedComputers.any { it.isConnecting } || otherPairedDevices.any { it.isConnecting }

    val isHidReady: Boolean
        get() = supportStatus == HidSupportStatus.SUPPORTED

    val activeSubScreen: PcHidSubScreen?
        get() = subScreenStack.lastOrNull()

    fun hasModifier(mask: Int): Boolean = (activeModifiers and mask) != 0
}
