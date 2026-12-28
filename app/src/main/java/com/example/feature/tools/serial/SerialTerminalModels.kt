package com.example.feature.tools.serial

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SerialLineEnding(
    val label: String,
    val suffix: String
) {
    LF("\\n", "\n"),
    CRLF("\\r\\n", "\r\n"),
    CR("\\r", "\r"),
    NONE("None", "")
}

enum class SerialConnectionState {
    DISCONNECTED,
    AWAITING_PERMISSION,
    CONNECTING,
    CONNECTED,
    NO_USB_HOST
}

data class SerialDeviceSummary(
    val deviceId: Int,
    val deviceName: String,
    val productTitle: String,
    val vendorId: Int,
    val productId: Int,
    val detectedChip: SerialChipFamily,
    val hasPermission: Boolean
) {
    val hexIds: String
        get() = String.format(Locale.US, "%04X:%04X", vendorId, productId)
}

data class TerminalLine(
    val id: Long,
    val timestampMs: Long,
    val text: String,
    val isOutgoing: Boolean = false,
    val isStatus: Boolean = false
)

data class SerialTerminalUiState(
    val connectionState: SerialConnectionState = SerialConnectionState.DISCONNECTED,
    val devices: List<SerialDeviceSummary> = emptyList(),
    val selectedDevice: SerialDeviceSummary? = null,
    val driverOverride: SerialChipFamily? = null,
    val baudRate: Int = 115200,
    val autoScroll: Boolean = true,
    val lineEnding: SerialLineEnding = SerialLineEnding.LF,
    val lines: List<TerminalLine> = emptyList(),
    val inputText: String = "",
    val bytesRx: Long = 0L,
    val bytesTx: Long = 0L,
    val isSavingLog: Boolean = false,
    val saveProgress: Float = 0f,
    val statusSubtitle: String = "No USB serial device connected",
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isConnected: Boolean
        get() = connectionState == SerialConnectionState.CONNECTED

    val activeChip: SerialChipFamily?
        get() = driverOverride ?: selectedDevice?.detectedChip

    fun buildExportLogText(): String {
        val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
        return buildString {
            appendLine("# A2Z DroidHub — Serial Terminal Log")
            appendLine("# Device: ${selectedDevice?.productTitle ?: "Not connected"} (${activeChip?.label ?: "-"})")
            appendLine("# Baud: $baudRate | RX: $bytesRx B | TX: $bytesTx B")
            appendLine("# ----------------------------------------")
            for (line in lines) {
                val time = fmt.format(Date(line.timestampMs))
                val prefix = when {
                    line.isStatus -> "[SYS]"
                    line.isOutgoing -> "[TX] "
                    else -> "[RX] "
                }
                appendLine("$time $prefix ${line.text}")
            }
        }
    }

    companion object {
        val COMMON_BAUD_RATES = listOf(
            9600,
            19200,
            38400,
            57600,
            115200,
            230400,
            460800,
            921600
        )
    }
}
