package com.example.feature.tools.pcmonitor

import java.util.Locale

data class DiscoveredPc(
    val name: String,
    val host: String,
    val port: Int,
    val lastSeenMs: Long
)

data class PcTelemetrySnapshot(
    val pcName: String = "Windows PC",
    val cpuPercent: Int = 0,
    val ramPercent: Int = 0,
    val ramDetail: String = "",
    val cpuTempCelsius: Int? = null,
    val cpuTempNote: String? = null,
    val diskUsedPercent: Int = 0,
    val diskDetail: String = "",
    val netDownMBps: Double = 0.0,
    val netUpMBps: Double = 0.0,
    val updatedAtMs: Long = 0L
) {
    val networkSummary: String
        get() = String.format(
            Locale.US,
            "Down %.1f MB/s, up %.1f MB/s",
            netDownMBps.coerceAtLeast(0.0),
            netUpMBps.coerceAtLeast(0.0)
        )
}

enum class PcMonitorConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

data class PcMonitorUiState(
    val connectionState: PcMonitorConnectionState = PcMonitorConnectionState.DISCONNECTED,
    val discoveredPcs: List<DiscoveredPc> = emptyList(),
    val hostInput: String = "",
    val portInput: String = DEFAULT_PORT.toString(),
    val pairingCode: String = "",
    val snapshot: PcTelemetrySnapshot? = null,
    val isDiscovering: Boolean = false,
    val isExportingHelper: Boolean = false,
    val exportProgress: Float = 0f,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectionState == PcMonitorConnectionState.CONNECTED && snapshot != null

    companion object {
        const val DEFAULT_PORT = 48720
        const val DISCOVERY_PORT = 48721
    }
}
