package com.example.feature.tools.partition

import com.example.feature.tools.multiboot.formatBinarySize

enum class PartitionScheme(val label: String) {
    GPT("GPT"),
    MBR("MBR"),
    SUPERFLOPPY("No partition table (Superfloppy)"),
    NONE("Unpartitioned / Raw")
}

data class PartitionEntryInfo(
    val index: Int,
    val label: String,
    val fileSystem: String,
    val startLba: Long,
    val sectorCount: Long,
    val sizeBytes: Long,
    val typeSummary: String,
    val isBootOrEfi: Boolean = false
) {
    val sizeText: String get() = formatBinarySize(sizeBytes)
}

data class PartitionInspectionResult(
    val driveName: String,
    val devicePath: String,
    val sectorSize: Int,
    val totalSectors: Long,
    val totalBytes: Long,
    val scheme: PartitionScheme,
    val partitions: List<PartitionEntryInfo>,
    val unallocatedBytes: Long
) {
    val totalSizeText: String get() = formatBinarySize(totalBytes)

    fun toShareReport(): String = buildString {
        appendLine("Drive: $driveName ($totalSizeText)")
        appendLine("Scheme: ${scheme.label}")
        appendLine("Sectors: $totalSectors × $sectorSize B")
        appendLine("Access: Read-only")
        appendLine()
        if (partitions.isEmpty()) {
            appendLine("No partitions detected.")
        } else {
            appendLine("Partitions (${partitions.size}):")
            for (p in partitions) {
                appendLine(
                    "${p.index}. ${p.label}, ${p.fileSystem} — ${p.sizeText} " +
                        "(LBA ${p.startLba}, ${p.typeSummary})"
                )
            }
        }
        if (unallocatedBytes > 1_048_576L) {
            appendLine("Unallocated: ${formatBinarySize(unallocatedBytes)}")
        }
    }.trimEnd()
}

data class DetectedPartitionDrive(
    val deviceName: String,
    val displayName: String,
    val hasPermission: Boolean
)

data class PartitionViewerUiState(
    val detectedDrive: DetectedPartitionDrive? = null,
    val isScanning: Boolean = false,
    val inspection: PartitionInspectionResult? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)
