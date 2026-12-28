package com.example.feature.tools.recovery

import android.net.Uri
import com.example.feature.tools.multiboot.formatBinarySize

enum class RecoveryCategory(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    DOCUMENTS("Documents")
}

enum class RecoveredFileType(
    val extension: String,
    val mimeType: String,
    val category: RecoveryCategory,
    val displayLabel: String
) {
    JPEG("jpg", "image/jpeg", RecoveryCategory.PHOTOS, "JPEG Photo"),
    PNG("png", "image/png", RecoveryCategory.PHOTOS, "PNG Image"),
    GIF("gif", "image/gif", RecoveryCategory.PHOTOS, "GIF Image"),
    WEBP("webp", "image/webp", RecoveryCategory.PHOTOS, "WebP Image"),
    MP4("mp4", "video/mp4", RecoveryCategory.VIDEOS, "MP4 Video"),
    AVI("avi", "video/x-msvideo", RecoveryCategory.VIDEOS, "AVI Video"),
    MKV("mkv", "video/x-matroska", RecoveryCategory.VIDEOS, "MKV Video"),
    PDF("pdf", "application/pdf", RecoveryCategory.DOCUMENTS, "PDF Document"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", RecoveryCategory.DOCUMENTS, "Word Document"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", RecoveryCategory.DOCUMENTS, "Excel Sheet"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation", RecoveryCategory.DOCUMENTS, "PowerPoint"),
    ZIP("zip", "application/zip", RecoveryCategory.DOCUMENTS, "ZIP Archive"),
    RTF("rtf", "application/rtf", RecoveryCategory.DOCUMENTS, "RTF Document"),
    TXT("txt", "text/plain", RecoveryCategory.DOCUMENTS, "Text Document")
}

enum class RecoverySourceMethod(val label: String) {
    DELETED_FAT_ENTRY("Deleted entry"),
    RAW_CARVE("Signature scan")
}

data class RecoverableFileItem(
    val id: String,
    val name: String,
    val fileType: RecoveredFileType,
    val method: RecoverySourceMethod,
    val startByteOffset: Long,
    val sizeBytes: Long,
    val selected: Boolean = true
) {
    val sizeText: String get() = formatBinarySize(sizeBytes)
    val category: RecoveryCategory get() = fileType.category
}

enum class RecoveryPhase(val label: String) {
    IDLE("Ready"),
    SCANNING("Scanning USB drive (read-only)"),
    SAVING("Saving to another drive"),
    DONE("Complete")
}

data class RecoveryUsbDriveInfo(
    val deviceName: String,
    val displayName: String,
    val vendorId: Int,
    val productId: Int,
    val sectorSize: Int,
    val sectorCount: Long,
    val totalBytes: Long,
    val volumeSerialIds: Set<String> = emptySet(),
    val hasPermission: Boolean
) {
    val sizeText: String
        get() = if (totalBytes > 0L) formatBinarySize(totalBytes) else "Unknown size"
}

data class RecoveryDestinationInfo(
    val treeUri: Uri,
    val displayName: String,
    val availableBytes: Long?
)

data class RecoverySaveSummary(
    val savedCount: Int,
    val skippedCount: Int,
    val bytesWritten: Long,
    val destinationName: String
)

data class FileRecoveryUiState(
    val drive: RecoveryUsbDriveInfo? = null,
    val phase: RecoveryPhase = RecoveryPhase.IDLE,
    val selectedCategory: RecoveryCategory = RecoveryCategory.ALL,
    val foundFiles: List<RecoverableFileItem> = emptyList(),
    val scannedBytes: Long = 0L,
    val totalScanBytes: Long = 0L,
    val savedFilesDone: Int = 0,
    val totalFilesToSave: Int = 0,
    val savedBytesDone: Long = 0L,
    val totalBytesToSave: Long = 0L,
    val destination: RecoveryDestinationInfo? = null,
    val lastSaveSummary: RecoverySaveSummary? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isBusy: Boolean
        get() = phase == RecoveryPhase.SCANNING || phase == RecoveryPhase.SAVING

    val scanProgressFraction: Float
        get() = if (totalScanBytes > 0L) {
            (scannedBytes.toDouble() / totalScanBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else 0f

    val saveProgressFraction: Float
        get() = if (totalBytesToSave > 0L) {
            (savedBytesDone.toDouble() / totalBytesToSave.toDouble()).toFloat().coerceIn(0f, 1f)
        } else 0f

    val filteredFiles: List<RecoverableFileItem>
        get() = if (selectedCategory == RecoveryCategory.ALL) {
            foundFiles
        } else {
            foundFiles.filter { it.category == selectedCategory }
        }

    val selectedFiles: List<RecoverableFileItem>
        get() = foundFiles.filter { it.selected }

    val selectedTotalBytes: Long
        get() = foundFiles.asSequence().filter { it.selected }.sumOf { it.sizeBytes }
}
