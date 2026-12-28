package com.example.feature.tools.secondscreen

enum class SecondScreenQuality(val label: String) {
    SMOOTH("Smooth"),
    SHARP("Sharp")
}

enum class SecondScreenInputMode(val label: String) {
    DIRECT_TOUCH("Touch"),
    TRACKPAD("Cursor")
}

data class DiscoveredScreenHost(
    val name: String,
    val host: String,
    val port: Int,
    val displayCount: Int = 1,
    val lastSeenMs: Long = 0L
)

data class SecondScreenSessionInfo(
    val pcName: String = "Windows PC",
    val displayName: String = "",
    val displayCount: Int = 1,
    val width: Int = 0,
    val height: Int = 0,
    val isExtended: Boolean = false,
    val fps: Int = 0
)

enum class SecondScreenConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

data class SecondScreenUiState(
    val connectionState: SecondScreenConnectionState = SecondScreenConnectionState.DISCONNECTED,
    val discoveredHosts: List<DiscoveredScreenHost> = emptyList(),
    val hostInput: String = "",
    val portInput: String = DEFAULT_PORT.toString(),
    val pairingCode: String = "",
    val quality: SecondScreenQuality = SecondScreenQuality.SHARP,
    val inputMode: SecondScreenInputMode = SecondScreenInputMode.DIRECT_TOUCH,
    val sessionInfo: SecondScreenSessionInfo? = null,
    val isDiscovering: Boolean = false,
    val isExportingHelper: Boolean = false,
    val exportProgress: Float = 0f,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectionState == SecondScreenConnectionState.CONNECTED && sessionInfo != null

    companion object {
        const val DEFAULT_PORT = 48730
        const val DISCOVERY_PORT = 48731
    }
}
