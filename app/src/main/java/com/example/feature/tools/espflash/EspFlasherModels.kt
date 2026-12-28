package com.example.feature.tools.espflash

import com.example.feature.tools.serial.SerialDeviceSummary

data class FirmwareImageEntry(
    val id: String,
    val uriString: String,
    val fileName: String,
    val sizeBytes: Long,
    val addressLong: Long
) {
    val addressHex: String
        get() = Esp32ProtocolCodec.formatHexAddress(addressLong)

    val sizeLabel: String
        get() = if (sizeBytes >= 1024L * 1024L) {
            String.format(java.util.Locale.US, "%.2f MB", sizeBytes / (1024.0 * 1024.0))
        } else {
            String.format(java.util.Locale.US, "%.0f KB", (sizeBytes / 1024.0).coerceAtLeast(1.0))
        }
}

data class DetectedEspBoard(
    val chip: EspChipFamily,
    val flashSizeBytes: Long?,
    val jedecIdHex: String?,
    val usbDevice: SerialDeviceSummary
) {
    val headline: String
        get() = "${chip.displayName} found"

    val flashLabel: String
        get() = if (flashSizeBytes != null) {
            Esp32ProtocolCodec.formatFlashSize(flashSizeBytes)
        } else {
            "Flash size unavailable"
        }
}

enum class FlashPhase {
    IDLE,
    DETECTING,
    FLASHING,
    VERIFYING,
    DONE,
    ERROR,
    CANCELLED
}

data class EspFlasherUiState(
    val usbHostSupported: Boolean = true,
    val availableDevices: List<SerialDeviceSummary> = emptyList(),
    val selectedDevice: SerialDeviceSummary? = null,
    val detectedBoard: DetectedEspBoard? = null,
    val images: List<FirmwareImageEntry> = emptyList(),
    val baudRate: Int = 460800,
    val phase: FlashPhase = FlashPhase.IDLE,
    val progress: Float = 0f,
    val statusHeading: String = "Ready",
    val statusDetail: String = "Connect your ESP32 over USB OTG",
    val validationError: String? = null,
    val validationWarning: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val verifySummary: String? = null
) {
    val isBusy: Boolean
        get() = phase == FlashPhase.DETECTING ||
            phase == FlashPhase.FLASHING ||
            phase == FlashPhase.VERIFYING

    val canStartFlash: Boolean
        get() = !isBusy &&
            usbHostSupported &&
            detectedBoard != null &&
            images.isNotEmpty() &&
            validationError == null

    companion object {
        val FLASH_SPEEDS = listOf(115200, 230400, 460800, 921600)
    }
}
