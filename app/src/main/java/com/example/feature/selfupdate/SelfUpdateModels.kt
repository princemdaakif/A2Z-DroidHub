package com.example.feature.selfupdate

import androidx.compose.runtime.Immutable

/**
 * Update automation modes for A2Z DroidHub self-updater (4 entries expected by Settings & tests).
 */
enum class SelfUpdateMode(
    val title: String,
    val subtitle: String
) {
    OFF(
        title = "Off (manual only)",
        subtitle = "Only check for updates when you tap Check now"
    ),
    NOTIFY_ONLY(
        title = "Notify only",
        subtitle = "Alert when a new release is available; download only when you tap Update"
    ),
    DOWNLOAD_WIFI_ASK(
        title = "Auto-download on Wi-Fi, ask before install",
        subtitle = "Pre-download and verify the APK on Wi-Fi so install takes 1 tap"
    ),
    INSTALL_AUTO(
        title = "Auto-update silently when possible (Pro / Shizuku)",
        subtitle = "Install verified updates automatically when Shizuku or unattended update is allowed"
    )
}

/**
 * Distinct stages of the self-update state machine.
 */
enum class SelfUpdateStage {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALLING,
    SUCCEEDED,
    FAILED
}

enum class Sha256CheckStatus {
    VERIFIED,
    MISSING_CHECKSUMS,
    MISMATCH
}

/**
 * Classified install/verification failure reasons so we show the exact fix.
 */
enum class SelfUpdateFailureType(
    val title: String,
    val plainFix: String
) {
    NONE(
        title = "OK",
        plainFix = ""
    ),
    DIFFERENT_SIGNING_KEY(
        title = "Signed with a different key",
        plainFix = "The downloaded APK was signed with a different certificate than your installed build. Use the 1-tap Backup -> Uninstall -> Install assistant below so your data is preserved."
    ),
    VERSION_NOT_NEWER(
        title = "Version is not newer",
        plainFix = "The downloaded APK has an equal or lower version than your installed app."
    ),
    PACKAGE_MISMATCH(
        title = "Package name mismatch",
        plainFix = "The downloaded APK does not match this app's package name."
    ),
    ABI_INCOMPATIBLE(
        title = "CPU architecture mismatch",
        plainFix = "This APK does not include native libraries supported by your phone's CPU."
    ),
    MIN_SDK_TOO_HIGH(
        title = "Requires newer Android version",
        plainFix = "This release requires a higher Android version than your device is running."
    ),
    CORRUPTED_FILE(
        title = "Incomplete or corrupted APK",
        plainFix = "The download was interrupted or failed SHA-256 verification. Tap Retry to download a fresh copy."
    ),
    INSUFFICIENT_STORAGE(
        title = "Not enough free storage",
        plainFix = "Free up at least 200 MB of internal storage and try again."
    ),
    PERMISSION_REQUIRED(
        title = "Install permission needed",
        plainFix = "Enable 'Allow from this source' for A2Z DroidHub, then tap Install Now."
    ),
    PLAY_PROTECT_BLOCKED(
        title = "Blocked by installer verification",
        plainFix = "Android paused the install for verification. If Android shows 'More details -> Install anyway', tap it to finish updating."
    ),
    USER_CANCELLED(
        title = "Update cancelled",
        plainFix = "You cancelled the system install prompt. Tap Install Now whenever you're ready."
    ),
    NETWORK_OR_RATE_LIMIT(
        title = "Network error",
        plainFix = "Check your internet connection and tap Retry."
    ),
    NETWORK_ERROR(
        title = "Network error",
        plainFix = "Check your internet connection and tap Retry."
    ),
    RATE_LIMITED(
        title = "GitHub rate limit reached",
        plainFix = "Using cached release info. Try again in a few minutes."
    ),
    UNKNOWN(
        title = "Install could not complete",
        plainFix = "Try installing again or use the system package installer."
    )
}

/**
 * Grouped, sanitized release notes (New, Improved, Fixed, Other changes).
 */
@Immutable
data class GroupedReleaseNotes(
    val whatsNew: List<String> = emptyList(),
    val whatsImproved: List<String> = emptyList(),
    val whatsFixed: List<String> = emptyList(),
    val otherChanges: List<String> = emptyList()
) {
    val totalLines: Int
        get() = whatsNew.size + whatsImproved.size + whatsFixed.size + otherChanges.size

    val isEmpty: Boolean
        get() = totalLines == 0

    fun toMarkdown(): String = buildString {
        if (whatsNew.isNotEmpty()) {
            appendLine("### New")
            whatsNew.forEach { appendLine("- $it") }
            appendLine()
        }
        if (whatsImproved.isNotEmpty()) {
            appendLine("### Improved")
            whatsImproved.forEach { appendLine("- $it") }
            appendLine()
        }
        if (whatsFixed.isNotEmpty()) {
            appendLine("### Fixed")
            whatsFixed.forEach { appendLine("- $it") }
            appendLine()
        }
        if (otherChanges.isNotEmpty()) {
            appendLine("### Other changes")
            otherChanges.forEach { appendLine("- $it") }
        }
    }.trim()
}

/**
 * Structured release changelog entry for the Update Sheet and Update Log screen.
 */
@Immutable
data class ReleaseChangelogEntry(
    val versionName: String,
    val versionCode: Int = 0,
    val publishedAt: String = "",
    val whatsNew: List<String> = emptyList(),
    val whatsImproved: List<String> = emptyList(),
    val whatsFixed: List<String> = emptyList(),
    val otherChanges: List<String> = emptyList()
)

@Immutable
data class SelfUpdateCandidate(
    val tagName: String,
    val releaseName: String = "",
    val versionName: String,
    val versionCode: Int,
    val isPrerelease: Boolean = false,
    val releaseNotes: String = "",
    val whatsNew: List<String> = emptyList(),
    val whatsImproved: List<String> = emptyList(),
    val whatsFixed: List<String> = emptyList(),
    val otherChanges: List<String> = emptyList(),
    val releaseUrl: String = "",
    val publishedAt: String = "",
    val assetName: String,
    val assetDownloadUrl: String = "",
    val assetSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val checksumsUrl: String? = null,
    val flavorLabel: String = "Release",
    val isPreview: Boolean = false
) {
    val releaseTitle: String
        get() = releaseName.ifBlank { "A2Z DroidHub v${versionName.removePrefix("v")}" }

    val downloadUrl: String
        get() = assetDownloadUrl

    val sizeBytes: Long
        get() = assetSizeBytes

    val groupedNotes: GroupedReleaseNotes
        get() = GroupedReleaseNotes(
            whatsNew = whatsNew,
            whatsImproved = whatsImproved,
            whatsFixed = whatsFixed,
            otherChanges = otherChanges
        )
}

/**
 * Five-point pre-install verification report run on the downloaded APK BEFORE launching the installer.
 */
@Immutable
data class SelfUpdateVerificationReport(
    val packageMatches: Boolean,
    val installedPackage: String,
    val apkPackage: String,
    val versionIsNewer: Boolean,
    val installedVersionName: String,
    val installedVersionCode: Int,
    val apkVersionName: String,
    val apkVersionCode: Int,
    val sameSigningKey: Boolean,
    val installedCertSha256: String,
    val apkCertSha256: String,
    val abiCompatible: Boolean,
    val supportedAbis: List<String>,
    val apkAbis: List<String>,
    val minSdkCompatible: Boolean,
    val deviceSdk: Int,
    val apkMinSdk: Int,
    val sha256Verified: Boolean,
    val computedFileSha256: String,
    val expectedFileSha256: String?,
    val sizeMatches: Boolean = true,
    val sha256Status: Sha256CheckStatus = if (expectedFileSha256.isNullOrBlank()) {
        Sha256CheckStatus.MISSING_CHECKSUMS
    } else if (sha256Verified) {
        Sha256CheckStatus.VERIFIED
    } else {
        Sha256CheckStatus.MISMATCH
    },
    val failureType: SelfUpdateFailureType,
    val errorReason: String?
) {
    val allPassed: Boolean
        get() = failureType == SelfUpdateFailureType.NONE

    val packageNameMatches: Boolean
        get() = packageMatches

    val parsedPackageName: String
        get() = apkPackage

    val installedKeyShort: String
        get() = installedCertSha256.replace(":", "").take(8).uppercase()

    val apkKeyShort: String
        get() = apkCertSha256.replace(":", "").take(8).uppercase()
}

@Immutable
data class SelfUpdateInstallLogEntry(
    val timestampMs: Long,
    val versionName: String,
    val versionCode: Int,
    val status: String,
    val failureType: SelfUpdateFailureType,
    val detail: String,
    val whatsNew: List<String> = emptyList(),
    val whatsImproved: List<String> = emptyList(),
    val whatsFixed: List<String> = emptyList(),
    val otherChanges: List<String> = emptyList()
)

/**
 * Snapshot for the Update Self-Test & Diagnostics screen.
 */
@Immutable
data class UpdateSelfTestSnapshot(
    val installedVersionName: String = "",
    val installedVersionCode: Int = 0,
    val installedFlavor: String = "Release",
    val installedCertSha256: String = "",
    val installerPackage: String? = null,
    val installerDisplayName: String = "Unknown",
    val lastUpdateTimeMs: Long = 0L,
    val canRequestPackageInstalls: Boolean = false,
    val updateWithoutUserActionPermission: Boolean = false,
    val shizukuReady: Boolean = false,
    val silentUpdateAllowed: Boolean = false,
    val silentUpdateReason: String = "",
    val latestTagFound: String? = null,
    val latestVersionName: String? = null,
    val latestVersionCode: Int? = null,
    val assetChosen: String? = null,
    val signatureMatchStatus: String = "Not checked yet",
    val installLogLines: List<String> = emptyList(),
    val checkedAtMs: Long = 0L,
    val remoteCheckNote: String = ""
)

@Immutable
data class SelfUpdateUiState(
    val stage: SelfUpdateStage = SelfUpdateStage.IDLE,
    val mode: SelfUpdateMode = SelfUpdateMode.DOWNLOAD_WIFI_ASK,
    val autoCheckEnabled: Boolean = true,
    val checkIntervalHours: Int = 6,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val includeBeta: Boolean = false,
    val autoInstallViaShizuku: Boolean = false,
    val installedVersionName: String = "",
    val installedVersionCode: Int = 0,
    val installedCertSha256: String = "",
    val candidate: SelfUpdateCandidate? = null,
    val isSnoozed: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val cachedApkPath: String? = null,
    val verification: SelfUpdateVerificationReport? = null,
    val failureType: SelfUpdateFailureType = SelfUpdateFailureType.NONE,
    val isSwitchingToLite: Boolean = false,
    val statusMessage: String = "",
    val manualFeedbackMessage: String? = null,
    val showUpdateDialog: Boolean = false,
    val showPlayProtectSheet: Boolean = false,
    val showMigrationAssistant: Boolean = false,
    val showUnknownSourcesDialog: Boolean = false,
    val hasPendingUserAction: Boolean = false,
    val showPostUpdateCard: Boolean = false,
    val showWhatsNewSheet: Boolean = false,
    val postUpdateVersionName: String = "",
    val postUpdateReleaseNotes: String = "",
    val postUpdateWhatsNew: List<String> = emptyList(),
    val postUpdateWhatsImproved: List<String> = emptyList(),
    val postUpdateWhatsFixed: List<String> = emptyList(),
    val postUpdateOtherChanges: List<String> = emptyList(),
    val lastCheckedMs: Long = 0L,
    val skippedVersionCode: Int = 0,
    val installLog: List<SelfUpdateInstallLogEntry> = emptyList(),
    val releaseHistory: List<ReleaseChangelogEntry> = emptyList()
) {
    val hasAvailableUpdate: Boolean
        get() = candidate != null && !candidate.isPreview && stage != SelfUpdateStage.SUCCEEDED
}
