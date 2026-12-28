package com.example.feature.tools.usbcloner

import android.net.Uri
import com.example.feature.tools.multiboot.formatBinarySize

enum class UsbClonerMode {
    BACKUP,
    RESTORE
}

enum class UsbClonerPhase(val label: String) {
    IDLE("Ready"),
    CHECKING("Checking drive & space"),
    BACKING_UP("Backing up drive"),
    RESTORING("Writing image to USB"),
    VERIFYING("Verifying SHA-256"),
    FLUSHING("Flushing USB cache"),
    DONE("Completed")
}

data class ClonerUsbDriveInfo(
    val deviceName: String,
    val displayName: String,
    val vendorId: Int,
    val productId: Int,
    val sectorSize: Int,
    val sectorCount: Long,
    val totalBytes: Long,
    val hasPermission: Boolean
) {
    val sizeText: String get() = formatBinarySize(totalBytes)
}

data class SelectedImageFile(
    val uri: Uri,
    val fileName: String,
    val sizeBytes: Long
) {
    val sizeText: String get() = formatBinarySize(sizeBytes)
}

data class UsbClonerResult(
    val mode: UsbClonerMode,
    val driveName: String,
    val bytesProcessed: Long,
    val verified: Boolean,
    val sha256Hex: String,
    val averageSpeedMBps: Double
)

data class UsbClonerUiState(
    val drive: ClonerUsbDriveInfo? = null,
    val mode: UsbClonerMode = UsbClonerMode.BACKUP,
    val verifyAfterTransfer: Boolean = true,
    val selectedRestoreImage: SelectedImageFile? = null,
    val pendingRestoreConfirmation: Boolean = false,
    val phase: UsbClonerPhase = UsbClonerPhase.IDLE,
    val bytesDone: Long = 0L,
    val totalBytes: Long = 0L,
    val speedMBps: Double = 0.0,
    val etaSeconds: Long = 0L,
    val lastResult: UsbClonerResult? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isBusy: Boolean
        get() = phase == UsbClonerPhase.CHECKING ||
            phase == UsbClonerPhase.BACKING_UP ||
            phase == UsbClonerPhase.RESTORING ||
            phase == UsbClonerPhase.VERIFYING ||
            phase == UsbClonerPhase.FLUSHING

    val progressFraction: Float
        get() = if (totalBytes > 0L) (bytesDone.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f) else 0f
}
