package com.example.feature.tools.multiboot

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

const val VENTOY_GITHUB_REPO_URL = "https://github.com/ventoy/Ventoy"
const val VENTOY_RELEASES_API_URL = "https://api.github.com/repos/ventoy/Ventoy/releases/latest"
const val VENTOY_LICENSE_URL = "https://www.gnu.org/licenses/gpl-3.0.html"
const val VENTOY_LICENSE_LABEL = "Ventoy — GNU GPL v3.0"
const val MICROSOFT_WIN11_URL = "https://www.microsoft.com/software-download/windows11"
const val MICROSOFT_WIN10_URL = "https://www.microsoft.com/software-download/windows10"

const val FAT32_MAX_FILE_BYTES: Long = 0xFFFF_FFFFL // 4 GiB - 1 byte

enum class MultibootStep {
    SETUP,
    SPLIT,
    MY_ISOS,
    GET_ISO
}

enum class PartitionStyle(val label: String, val shortLabel: String, val description: String) {
    MBR("MBR (Legacy BIOS + UEFI)", "MBR", "Works best with older and most modern PCs"),
    GPT("GPT (Modern UEFI + BIOS)", "GPT", "Best for modern UEFI PCs and drives over 2 TB")
}

enum class IsoFileSystem(val label: String, val supportsOver4Gb: Boolean, val description: String) {
    EXFAT("exFAT", true, "Recommended. Works with files over 4 GB on Windows, Linux & Mac"),
    FAT32("FAT32", false, "Maximum 4 GB per file. Good for small Linux or rescue ISOs")
}

enum class StorageLayoutMode {
    ISO_ONLY,
    SPLIT
}

enum class IsoCategory(val label: String) {
    ALL("All"),
    WINDOWS("Windows"),
    LINUX("Linux"),
    TOOLS("Tools")
}

enum class IsoActionKind {
    MICROSOFT_PAGE,
    DIRECT_OFFICIAL,
    ADD_MY_ISO_ONLY
}

@Immutable
data class MultibootOptions(
    val partitionStyle: PartitionStyle = PartitionStyle.MBR,
    val fileSystem: IsoFileSystem = IsoFileSystem.EXFAT,
    val secureBootEnabled: Boolean = true,
    val verifyAfterWrite: Boolean = true,
    val layoutMode: StorageLayoutMode = StorageLayoutMode.ISO_ONLY,
    val isoPartitionGb: Int = 20
)

@Immutable
data class UsbDriveInfo(
    val deviceId: Int,
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val displayName: String,
    val manufacturer: String,
    val product: String,
    val hasPermission: Boolean,
    val sectorCount: Long = 0L,
    val sectorSize: Int = 512,
    val isVentoyInstalled: Boolean = false,
    val ventoyPartitionStyle: PartitionStyle? = null,
    val isoFileSystem: IsoFileSystem? = null,
    val isoPartStartLba: Long = 0L,
    val isoPartSectorCount: Long = 0L,
    val myFilesPartStartLba: Long = 0L,
    val myFilesPartSectorCount: Long = 0L,
    val totalIsoBytes: Long = 0L,
    val freeIsoBytes: Long = 0L,
    val myFilesTotalBytes: Long = 0L
) {
    val totalBytes: Long
        get() = if (sectorCount > 0L && sectorSize > 0) sectorCount * sectorSize else 0L

    val totalGbRounded: Int
        get() = if (totalBytes <= 0L) 0 else ((totalBytes + 500_000_000L) / 1_000_000_000L).toInt().coerceAtLeast(1)

    val usedIsoBytes: Long
        get() = (totalIsoBytes - freeIsoBytes).coerceAtLeast(0L)

    val isoUsageFraction: Float
        get() = if (totalIsoBytes <= 0L) 0f else (usedIsoBytes.toDouble() / totalIsoBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}

@Immutable
data class IsoEntry(
    val fileName: String,
    val displayTitle: String,
    val sizeBytes: Long,
    val firstCluster: Long = 0L,
    val isContiguous: Boolean = true
)

@Immutable
data class OfficialIsoRelease(
    val version: String,
    val fileName: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long = -1L,
    val sourcePageUrl: String = ""
)

enum class DownloadPhase {
    IDLE,
    FETCHING_INFO,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY_TO_COPY,
    COPYING_TO_USB,
    COMPLETED,
    FAILED
}

@Immutable
data class IsoCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val badgeLetter: String,
    val category: IsoCategory,
    val actionKind: IsoActionKind,
    val officialPageUrl: String = "",
    val isSupportEnded: Boolean = false,
    val release: OfficialIsoRelease? = null,
    val isLoadingRelease: Boolean = false,
    val downloadPhase: DownloadPhase = DownloadPhase.IDLE,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val statusMessage: String? = null,
    val localFilePath: String? = null
) {
    val downloadProgress: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

@Immutable
data class VentoyReleaseInfo(
    val version: String,
    val archiveUrl: String,
    val archiveFileName: String,
    val sha256Url: String?,
    val expectedSha256: String?
)

@Immutable
data class ActiveOperation(
    val title: String,
    val detail: String,
    val progress: Float = 0f,
    val isIndeterminate: Boolean = false,
    val canCancel: Boolean = true
)

@Immutable
data class MultibootLogEntry(
    val timestampMs: Long,
    val level: String,
    val message: String
) {
    fun formatLine(): String {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return "[${fmt.format(Date(timestampMs))}] $level: $message"
    }
}

@Immutable
data class MultibootUiState(
    val step: MultibootStep = MultibootStep.SETUP,
    val drive: UsbDriveInfo? = null,
    val isDetecting: Boolean = false,
    val isEjected: Boolean = false,
    val options: MultibootOptions = MultibootOptions(),
    val isoFiles: List<IsoEntry> = emptyList(),
    val selectedCategory: IsoCategory = IsoCategory.ALL,
    val catalog: List<IsoCatalogItem> = emptyList(),
    val isRefreshingCatalog: Boolean = false,
    val activeOperation: ActiveOperation? = null,
    val ventoyVersion: String? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val showEraseConfirmDialog: Boolean = false,
    val showAdvancedSheet: Boolean = false,
    val showLogsDialog: Boolean = false,
    val showCreditDialog: Boolean = false,
    val logs: List<MultibootLogEntry> = emptyList()
)

fun formatStorageSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gb = bytes / 1_000_000_000.0
    if (gb >= 100.0) return String.format(Locale.US, "%.0f GB", gb)
    if (gb >= 1.0) return String.format(Locale.US, "%.1f GB", gb).replace(".0 GB", " GB")
    val mb = bytes / 1_000_000.0
    if (mb >= 1.0) return String.format(Locale.US, "%.0f MB", mb)
    val kb = bytes / 1_000.0
    return String.format(Locale.US, "%.0f KB", kb)
}

fun formatBinarySize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val gib = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gib >= 1.0) return String.format(Locale.US, "%.1f GB", gib)
    val mib = bytes / (1024.0 * 1024.0)
    if (mib >= 1.0) return String.format(Locale.US, "%.0f MB", mib)
    return "${bytes / 1024L} KB"
}

fun friendlyIsoTitle(fileName: String): String {
    val base = fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
    if (base.isEmpty()) return fileName
    val lower = base.lowercase(Locale.US)
    return when {
        "win11" in lower || "windows 11" in lower -> "Windows 11 setup"
        "win10" in lower || "windows 10" in lower -> "Windows 10 setup"
        "windows" in lower -> "Windows setup"
        "ubuntu" in lower -> "Ubuntu Linux"
        "linuxmint" in lower || "mint" in lower -> "Linux Mint"
        "kali" in lower -> "Kali Linux"
        "parrot" in lower -> "Parrot OS"
        "fedora" in lower -> "Fedora Linux"
        "debian" in lower -> "Debian Linux"
        "rescue" in lower || "gparted" in lower || "clonezilla" in lower -> "Rescue tools"
        else -> base.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
    }
}

fun clampIsoSplitGb(desiredGb: Int, totalGb: Int): Int {
    if (totalGb <= 2) return 1
    val minIsoGb = if (totalGb >= 8) 4 else 1
    val maxIsoGb = (totalGb - 1).coerceAtLeast(minIsoGb)
    return desiredGb.coerceIn(minIsoGb, maxIsoGb)
}

fun approximateEqual(a: Long, b: Long, tolerance: Long = 512L): Boolean = abs(a - b) <= tolerance
