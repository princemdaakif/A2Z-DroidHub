package com.example.feature.tools.pchid

enum class HidControlTab(val label: String) {
    TOUCHPAD("Touchpad"),
    KEYS("Keys"),
    MEDIA("Media")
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

data class PcHidUiState(
    val supportStatus: HidSupportStatus = HidSupportStatus.CHECKING,
    val statusDetail: String = "",
    val pairedComputers: List<PairedPcInfo> = emptyList(),
    val otherPairedDevices: List<PairedPcInfo> = emptyList(),
    val showOtherDevices: Boolean = false,
    val showRepairHelp: Boolean = false,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val activeTab: HidControlTab = HidControlTab.TOUCHPAD,
    val activeModifiers: Int = 0,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectedAddress != null

    val isHidReady: Boolean
        get() = supportStatus == HidSupportStatus.SUPPORTED

    fun hasModifier(mask: Int): Boolean = (activeModifiers and mask) != 0
}
