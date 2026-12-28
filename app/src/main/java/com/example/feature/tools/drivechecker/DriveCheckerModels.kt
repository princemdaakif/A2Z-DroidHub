package com.example.feature.tools.drivechecker

import java.util.Locale

enum class CheckMode(
    val title: String,
    val subtitle: String
) {
    QUICK(
        title = "Quick check",
        subtitle = "A few minutes. Samples free space."
    ),
    FULL(
        title = "Full check",
        subtitle = "Slower. Tests all free space."
    )
}

enum class CheckPhase {
    IDLE,
    CLEANING_PREVIOUS,
    WRITING,
    VERIFYING,
    CLEANING,
    DONE
}

enum class DriveCheckOutcome {
    /** Only possible on a FULL check where all free space verified cleanly with no read-back failure. */
    PASSED,
    /** Quick check found no issue in the sampled blocks. Never claims the drive is definitely genuine. */
    QUICK_NO_ISSUE,
    /** Read-back mismatch or fake wrap-around/corruption detected. */
    FAKE_OR_FAULTY,
    /** Cancelled, drive removed, low space, or stopped before finishing. */
    INCOMPLETE
}

data class DriveTargetInfo(
    val treeUriString: String,
    val displayName: String,
    val claimedTotalBytes: Long,
    val availableBytes: Long,
    val isRemovableHint: Boolean
) {
    val claimedLabel: String
        get() = if (claimedTotalBytes > 0L) {
            "Shows as ${DriveFormatters.formatStorageSize(claimedTotalBytes)}"
        } else if (availableBytes > 0L) {
            "${DriveFormatters.formatStorageSize(availableBytes)} free"
        } else {
            "Tap to change drive"
        }
}

data class DriveCheckReport(
    val mode: CheckMode,
    val outcome: DriveCheckOutcome,
    val driveName: String,
    val claimedBytes: Long,
    val testedBytes: Long,
    val verifiedBytes: Long,
    val estimatedRealBytes: Long?,
    val writeSpeedMBps: Double,
    val readSpeedMBps: Double,
    val elapsedMillis: Long,
    val isCacheUncertain: Boolean,
    val cacheNote: String?,
    val detailMessage: String,
    val cleanupComplete: Boolean,
    val chunkCount: Int,
    val maxChunkBytes: Long
) {
    val headline: String
        get() = when (outcome) {
            DriveCheckOutcome.FAKE_OR_FAULTY -> "Fake capacity"
            DriveCheckOutcome.PASSED -> if (isCacheUncertain) "Passed (uncertain)" else "Passed"
            DriveCheckOutcome.QUICK_NO_ISSUE -> "No issue found"
            DriveCheckOutcome.INCOMPLETE -> "Check incomplete"
        }

    val summaryLine: String
        get() = when (outcome) {
            DriveCheckOutcome.FAKE_OR_FAULTY -> {
                val claimed = if (claimedBytes > 0L) DriveFormatters.formatStorageSize(claimedBytes) else "unknown size"
                val real = estimatedRealBytes ?: verifiedBytes
                "Claims $claimed. Real space about ${DriveFormatters.formatStorageSize(real)}."
            }
            DriveCheckOutcome.PASSED -> {
                val verified = DriveFormatters.formatStorageSize(verifiedBytes)
                if (isCacheUncertain) {
                    "Verified $verified. Phone cache could not be fully bypassed."
                } else {
                    "Verified $verified of free space with no errors."
                }
            }
            DriveCheckOutcome.QUICK_NO_ISSUE -> {
                val verified = DriveFormatters.formatStorageSize(verifiedBytes)
                "Quick sample verified $verified. Run Full check to confirm."
            }
            DriveCheckOutcome.INCOMPLETE -> detailMessage
        }

    val adviceLine: String
        get() = when (outcome) {
            DriveCheckOutcome.FAKE_OR_FAULTY -> "Do not sell or store files on it"
            DriveCheckOutcome.PASSED -> if (isCacheUncertain) {
                "Uncertain result — re-test after unplugging or on a PC"
            } else {
                "Free space checked out cleanly"
            }
            DriveCheckOutcome.QUICK_NO_ISSUE -> "Quick check cannot prove a drive is genuine"
            DriveCheckOutcome.INCOMPLETE -> "Keep drive connected and run the check again"
        }

    fun toShareText(): String = buildString {
        appendLine("A2Z DroidHub — Fake Drive Checker Report")
        appendLine("----------------------------------------")
        appendLine("Drive: $driveName")
        appendLine("Mode: ${mode.title}")
        appendLine("Result: $headline")
        appendLine("Summary: $summaryLine")
        if (claimedBytes > 0L) {
            appendLine("Claimed size: ${DriveFormatters.formatStorageSize(claimedBytes)}")
        }
        appendLine("Tested data: ${DriveFormatters.formatStorageSize(testedBytes)}")
        appendLine("Verified size: ${DriveFormatters.formatStorageSize(verifiedBytes)}")
        if (estimatedRealBytes != null && outcome == DriveCheckOutcome.FAKE_OR_FAULTY) {
            appendLine("Estimated real space: ${DriveFormatters.formatStorageSize(estimatedRealBytes)}")
        }
        appendLine("Write speed: ${DriveFormatters.formatSpeed(writeSpeedMBps)}")
        appendLine("Read speed: ${DriveFormatters.formatSpeed(readSpeedMBps)}")
        appendLine("Duration: ${DriveFormatters.formatDuration(elapsedMillis)}")
        appendLine("Chunk size: ${DriveFormatters.formatStorageSize(maxChunkBytes)} x $chunkCount (FAT32 safe)")
        if (isCacheUncertain) {
            appendLine("Cache note: ${cacheNote ?: "Uncached reads could not be guaranteed over Android storage access."}")
        }
        if (mode == CheckMode.QUICK && outcome == DriveCheckOutcome.QUICK_NO_ISSUE) {
            appendLine("Note: Quick check samples free space only and cannot prove a drive is genuine.")
        }
        if (!cleanupComplete) {
            appendLine("Cleanup: Some test files are still waiting to be removed. Reconnect the drive and reopen this tool.")
        } else {
            appendLine("Cleanup: All temporary test files removed. Your files were not touched.")
        }
        appendLine("Advice: $adviceLine")
    }
}

data class DriveCheckUiState(
    val target: DriveTargetInfo? = null,
    val selectedMode: CheckMode = CheckMode.QUICK,
    val phase: CheckPhase = CheckPhase.IDLE,
    val progress: Float = 0f,
    val processedBytes: Long = 0L,
    val plannedTotalBytes: Long = 0L,
    val verifiedBytes: Long = 0L,
    val writeSpeedMBps: Double = 0.0,
    val readSpeedMBps: Double = 0.0,
    val etaMillis: Long? = null,
    val statusText: String = "",
    val report: DriveCheckReport? = null,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
    val hasPendingCleanup: Boolean = false
) {
    val isRunning: Boolean
        get() = phase == CheckPhase.CLEANING_PREVIOUS ||
            phase == CheckPhase.WRITING ||
            phase == CheckPhase.VERIFYING ||
            phase == CheckPhase.CLEANING
}

object DriveFormatters {
    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0

    fun formatStorageSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        return when {
            bytes >= GB -> {
                val gb = bytes / GB
                if (gb >= 10.0) String.format(Locale.US, "%.0f GB", gb)
                else String.format(Locale.US, "%.1f GB", gb)
            }
            bytes >= MB -> {
                val mb = bytes / MB
                if (mb >= 10.0) String.format(Locale.US, "%.0f MB", mb)
                else String.format(Locale.US, "%.1f MB", mb)
            }
            else -> String.format(Locale.US, "%.0f KB", (bytes / KB).coerceAtLeast(1.0))
        }
    }

    fun formatSpeed(mbPerSec: Double): String {
        if (mbPerSec <= 0.0 || mbPerSec.isNaN() || mbPerSec.isInfinite()) return "—"
        return if (mbPerSec >= 10.0) {
            String.format(Locale.US, "%.0f MB/s", mbPerSec)
        } else {
            String.format(Locale.US, "%.1f MB/s", mbPerSec)
        }
    }

    fun formatEta(etaMillis: Long?): String {
        if (etaMillis == null || etaMillis <= 0L) return "Calculating..."
        val totalSec = (etaMillis / 1000L).coerceAtLeast(1L)
        return when {
            totalSec < 60L -> "${totalSec}s left"
            totalSec < 3600L -> {
                val m = totalSec / 60L
                val s = totalSec % 60L
                if (s >= 10L) "${m}m ${s}s left" else "${m}m left"
            }
            else -> {
                val h = totalSec / 3600L
                val m = (totalSec % 3600L) / 60L
                "${h}h ${m}m left"
            }
        }
    }

    fun formatDuration(elapsedMillis: Long): String {
        val totalSec = (elapsedMillis / 1000L).coerceAtLeast(1L)
        return when {
            totalSec < 60L -> "${totalSec}s"
            totalSec < 3600L -> "${totalSec / 60L}m ${totalSec % 60L}s"
            else -> "${totalSec / 3600L}h ${(totalSec % 3600L) / 60L}m"
        }
    }
}
