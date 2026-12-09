package com.example.feature.selfupdate

import androidx.compose.runtime.Immutable

enum class SelfUpdateMode(
    val title: String,
    val subtitle: String
) {
    OFF(
        title = "Off",
        subtitle = "Only check when you tap Check for App Updates"
    ),
    NOTIFY_ONLY(
        title = "Notify only",
        subtitle = "Check automatically and show a badge when a newer release is posted"
    ),
    DOWNLOAD_WIFI_ASK(
        title = "Download on Wi-Fi then ask to install",
        subtitle = "Default · Downloads and verifies in the background, then notifies you to install"
    ),
    INSTALL_AUTO(
        title = "Install automatically when possible",
        subtitle = "Downloads, verifies, and updates seamlessly when Android 12+ or Shizuku allows it"
    )
}

enum class SelfUpdateFailureType(val title: String, val plainFix: String) {
    NONE("No errors", ""),
    DIFFERENT_SIGNING_KEY(
        title = "Signed with a different key",
        plainFix = "This update APK uses a different signing certificate than your installed build, so Android cannot overwrite it directly. Use Migration Assistant to save a JSON backup, uninstall this build, install the update, and restore on first launch."
    ),
    VERSION_NOT_NEWER(
        title = "Version is not newer",
        plainFix = "The downloaded APK does not have a higher version than the build already installed on this device."
    ),
    PLAY_PROTECT_BLOCKED(
        title = "Installation blocked by system security",
        plainFix = "Android system verification paused this install. Ensure the APK came from the official GitHub release with a matching SHA-256 checksum, then tap Retry or open the release page on GitHub."
    ),
    CORRUPTED_FILE(
        title = "Corrupted or mismatched file",
        plainFix = "The downloaded APK size, checksum, or package archive failed verification. Tap Retry to download a fresh copy on a stable connection."
    ),
    STORAGE_LOW(
        title = "Not enough free storage",
        plainFix = "Free up internal storage using Storage Cleaner so Android can unpack and install the update."
    ),
    INCOMPATIBLE_PHONE(
        title = "Not compatible with this phone",
        plainFix = "This APK requires a newer Android version or a CPU architecture (ABI) that differs from your device."
    ),
    USER_CANCELLED(
        title = "Install cancelled",
        plainFix = "You cancelled the installation prompt. Tap Update Now whenever you are ready to retry."
    ),
    NETWORK_OR_RATE_LIMIT(
        title = "Could not check for updates",
        plainFix = "Check your internet connection and tap Retry, or open GitHub Releases directly."
    ),
    UNKNOWN(
        title = "Installation could not complete",
        plainFix = "Allow Install unknown apps for A2Z DroidHub in system settings and tap Retry."
    )
}

enum class Sha256CheckStatus {
    VERIFIED,
    MISSING_CHECKSUMS,
    MISMATCH
}

@Immutable
data class SelfUpdateCandidate(
    val tagName: String,
    val releaseName: String = "",
    val versionName: String,
    val versionCode: Int,
    val isPrerelease: Boolean,
    val releaseNotes: String,
    val releaseUrl: String,
    val publishedAt: String,
    val assetName: String,
    val assetDownloadUrl: String,
    val assetSizeBytes: Long,
    val checksumsUrl: String?,
    val flavorLabel: String,
    val expectedSha256: String? = null
)

@Immutable
data class SelfUpdateVerificationReport(
    val sha256Status: Sha256CheckStatus,
    val computedSha256: String,
    val expectedSha256: String?,
    val sizeMatches: Boolean = true,
    val packageNameMatches: Boolean,
    val parsedPackageName: String?,
    val versionNewer: Boolean,
    val installedVersionCode: Long,
    val archiveVersionCode: Long,
    val archiveVersionName: String?,
    val fitsPhone: Boolean,
    val minSdkRequired: Int,
    val abiCompatible: Boolean,
    val supportedAbisInApk: List<String>,
    val sameSigningKey: Boolean,
    val installedKeyShort: String,
    val apkKeyShort: String,
    val failureType: SelfUpdateFailureType,
    val errorReason: String?,
    val plainFix: String?
) {
    val allPassed: Boolean
        get() = failureType == SelfUpdateFailureType.NONE &&
            sizeMatches &&
            sha256Status != Sha256CheckStatus.MISMATCH &&
            packageNameMatches &&
            versionNewer &&
            fitsPhone &&
            sameSigningKey
}

@Immutable
data class SelfUpdateInstallLogEntry(
    val timestampMs: Long,
    val versionName: String,
    val versionCode: Int,
    val status: String,
    val failureType: SelfUpdateFailureType = SelfUpdateFailureType.NONE,
    val detail: String
)

enum class SelfUpdateStage {
    IDLE,
    CHECKING,
    UPDATE_AVAILABLE,
    UP_TO_DATE,
    DOWNLOADING,
    VERIFYING,
    READY_TO_INSTALL,
    INSTALLING,
    SUCCEEDED,
    FAILED
}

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
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val includeBeta: Boolean = false,
    val autoInstallViaShizuku: Boolean = false,
    val lastCheckedMs: Long = 0L,
    val candidate: SelfUpdateCandidate? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val cachedApkPath: String? = null,
    val verification: SelfUpdateVerificationReport? = null,
    val failureType: SelfUpdateFailureType = SelfUpdateFailureType.NONE,
    val statusMessage: String = "",
    val installLog: List<SelfUpdateInstallLogEntry> = emptyList(),
    val showUpdateDialog: Boolean = false,
    val showUnknownSourcesDialog: Boolean = false,
    val hasPendingUserAction: Boolean = false,
    val isSwitchingToLite: Boolean = false,
    val showPlayProtectSheet: Boolean = false,
    val showMigrationAssistant: Boolean = false
) {
    val hasAvailableUpdate: Boolean
        get() = candidate != null && stage != SelfUpdateStage.UP_TO_DATE && stage != SelfUpdateStage.SUCCEEDED
}
