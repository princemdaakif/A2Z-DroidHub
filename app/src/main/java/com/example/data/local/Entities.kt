package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "catalog_apps",
    indices = [Index(value = ["group", "hiddenFromMainList"])]
)
data class CatalogAppEntity(
    @PrimaryKey val id: String,
    val name: String,
    val packageName: String,
    val githubRepo: String,
    val repo: String = "",
    val channel: String = "stable", // stable, prerelease, both
    val versionSource: String = "asset_name", // asset_name, release_name, version_code
    val assetNameRegex: String = "",
    val appVersionRegex: String = "",
    val versionRegex: String = "",
    val category: String,
    val group: String = "ESSENTIALS", // YOUTUBE, ESSENTIALS, MICROG
    val description: String,
    val iconCode: String,
    val requiresMicroG: Boolean = false,
    val isMicroG: Boolean = false,
    val microGId: String? = null,
    val apkFilterKeyword: String? = null,
    val hiddenFromMainList: Boolean = false,
    val featured: Boolean = false,
    val isFavorite: Boolean = false,
    val latestVersion: String? = null,
    val remoteBuildTag: String? = null,
    val remoteVersionCode: Long? = null,
    val isPrerelease: Boolean = false,
    val versionSourceUsed: String? = null,
    val releaseNotes: String? = null,
    val apkDownloadUrl: String? = null,
    val apkFileName: String? = null,
    val apkSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val releasePublishedAt: String? = null,
    val releaseHtmlUrl: String? = null,
    val lastSyncedEpochMs: Long = 0L,
    val sourceUnavailable: Boolean = false,
    val latestFiveDiagnostics: String = ""
) {
    val effectiveRepo: String
        get() = repo.ifBlank { githubRepo }

    val effectiveAppVersionRegex: String
        get() = appVersionRegex.ifBlank { versionRegex }
}

@Entity(tableName = "battery_history")
data class BatteryHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val percentage: Int,
    val temperatureC: Float,
    val voltageMv: Int,
    val currentMa: Int = 0,
    val isCharging: Boolean
)

@Entity(tableName = "charge_sessions")
data class ChargeSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTimeMs: Long,
    val endTimeMs: Long? = null,
    val startLevelPct: Int,
    val endLevelPct: Int,
    val plugType: String,
    val avgCurrentMa: Int = 0,
    val peakCurrentMa: Int = 0,
    val minTempC: Float = 0f,
    val maxTempC: Float = 0f
) {
    val percentGained: Int get() = (endLevelPct - startLevelPct).coerceAtLeast(0)
    val durationMs: Long get() = ((endTimeMs ?: System.currentTimeMillis()) - startTimeMs).coerceAtLeast(0L)
}

@Entity(tableName = "clipboard_entries")
data class ClipboardEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val pinned: Boolean = false
)

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val query: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val direction: String, // SEND or RECEIVE
    val mode: String,      // PHONE_CLONE or FILE_TRANSFER
    val peerName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val status: String,    // COMPLETED, PARTIAL, FAILED
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "thermal_logs")
data class ThermalLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val batteryTempC: Float,
    val thermalStatusCode: Int,
    val thermalStatusLabel: String,
    val foregroundApp: String
)

@Entity(tableName = "dns_rules")
data class DnsRuleEntity(
    @PrimaryKey val domain: String,
    val ruleType: String // ALLOW or BLOCK
)

@Entity(tableName = "quick_notes")
data class QuickNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val pinned: Boolean = false,
    val checklistJson: String = "",
    val reminderAtMs: Long = 0L
)

@Entity(tableName = "qr_history")
data class QrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val kind: String, // SCANNED, TEXT, VCARD
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_usage_limits")
data class AppUsageLimitEntity(
    @PrimaryKey val packageName: String,
    val appName: String,
    val dailyLimitMinutes: Int,
    val overlayWarningEnabled: Boolean = false
)

@Entity(
    tableName = "fdroid_index_apps",
    indices = [Index(value = ["name", "sourceRepo"])]
)
data class FDroidAppEntity(
    @PrimaryKey val packageName: String,
    val name: String,
    val summary: String,
    val iconUrl: String? = null,
    val versionName: String,
    val versionCode: Long = 0L,
    val apkUrl: String,
    val apkFileName: String,
    val sha256: String? = null,
    val sizeBytes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val sourceRepo: String = "FDROID",
    val categories: String = "",
    val license: String = "",
    val sourceUrl: String = "",
    val screenshotsJson: String = "",
    val description: String = ""
)

@Entity(tableName = "store_download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val appId: String,
    val appName: String,
    val packageName: String,
    val versionName: String = "",
    val versionCode: Long = 0L,
    val apkUrl: String,
    val apkFileName: String,
    val expectedSha256: String? = null,
    val partFilePath: String,
    val finalFilePath: String,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val status: String = "DOWNLOADING",
    val errorMessage: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_user_apps")
data class SavedUserAppEntity(
    @PrimaryKey val id: String,
    val source: String, // GITHUB or FDROID
    val name: String,
    val packageName: String,
    val description: String,
    val repoOrPkg: String, // owner/repo for GitHub, packageName for F-Droid
    val iconUrl: String? = null,
    val latestVersion: String? = null,
    val apkDownloadUrl: String? = null,
    val apkFileName: String? = null,
    val apkSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val savedAtMs: Long = System.currentTimeMillis(),
    val lastCheckedMs: Long = 0L
)

@Entity(tableName = "widget_configs")
data class WidgetConfigEntity(
    @PrimaryKey val appWidgetId: Int,
    val widgetTypeId: String = "battery",
    val refreshMinutes: Int = 30, // 15, 30, 60
    val themeMode: String = "SYSTEM", // SYSTEM, LIGHT, DARK, TRANSPARENT
    val cornerStyle: String = "ROUNDED", // COMPACT, ROUNDED, PILL
    val stylePreset: String = "SOLID", // TRANSPARENT, GLASS, SOLID, OUTLINE, DYNAMIC
    val transparencyPct: Int = 0, // 0..100 for TRANSPARENT preset
    val textColorMode: String = "AUTO", // AUTO, LIGHT, DARK
    val cornerRadiusDp: Int = 20, // 8, 16, 20, 28
    val sizeTier: String = "MEDIUM" // SMALL, MEDIUM, LARGE
)

@Entity(tableName = "app_update_state")
data class AppUpdateStateEntity(
    @PrimaryKey val packageName: String,
    val appId: String,
    val appName: String,
    val lastNotifiedVersion: String? = null,
    val lastNotifiedBuildTag: String? = null,
    val ignoredVersion: String? = null,
    val muted: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "installed_build_records")
data class InstalledBuildRecordEntity(
    @PrimaryKey val packageName: String,
    val appId: String,
    val installedAppVersion: String,
    val installedVersionCode: Long = 0L,
    val buildTag: String,
    val buildDate: String = "",
    val installedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "update_check_logs")
data class UpdateCheckLogEntity(
    @PrimaryKey val appId: String,
    val appName: String,
    val packageName: String,
    val installedVersion: String,
    val remoteVersion: String,
    val assetName: String = "",
    val regexUsed: String = "",
    val parsedValues: String,
    val sourceUsed: String,
    val channel: String,
    val decision: String, // Update, Up to date, Unknown, Skipped
    val reason: String,
    val latestFiveDiagnostics: String = "",
    val checkedAtMs: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)

@Entity(tableName = "microg_preference")
data class MicroGPreferenceEntity(
    @PrimaryKey val id: String = "default",
    val selectionMode: String = "AUTO", // AUTO or MANUAL
    val selectedMicroGId: String = "vancedto-microg-re", // vancedto-microg-re (vancedto/vanced.to)
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "automations")
data class AutomationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean = true,
    val templateId: String? = null,
    val schemaVersion: Int = 1,
    val triggersJson: String = "[]",
    val conditionsJson: String = "[]",
    val actionsJson: String = "[]",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val lastRunAtMs: Long = 0L,
    val lastRunStatus: String? = null,
    val lastRunReason: String? = null
)

@Entity(tableName = "automation_history")
data class AutomationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val automationId: String,
    val automationName: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val result: String, // DONE, NEEDS_PERMISSION, NEEDS_USER_TAP, FAILED
    val reason: String
)

@Entity(tableName = "charge_guard_events")
data class ChargeGuardEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val levelPct: Int,
    val targetPct: Int,
    val action: String, // ALERT_TRIGGERED, SNOOZED, STOPPED, UNPLUGGED, ROOT_STOPPED, ROOT_RESUMED, ROOT_VERIFY_OK, ROOT_VERIFY_FAIL, LOW_REMINDER
    val result: String,
    val timeAboveTargetMs: Long = 0L,
    val endedAtOrBelowTarget: Boolean = false
)

@Entity(tableName = "notification_logs")
data class NotificationLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val notificationKey: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val wasRemoved: Boolean = false,
    val wasBlocked: Boolean = false,
    val postponedForDigest: Boolean = false
)

@Entity(tableName = "performance_sessions")
data class PerformanceSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val avgFpsEstimate: Int,
    val peakTempC: Float,
    val batteryUsedPct: Int,
    val peakCpuMhz: Int = 0
)

@Entity(tableName = "haptic_patterns")
data class HapticPatternEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val timingsCsv: String,
    val amplitudesCsv: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "sound_profiles")
data class SoundProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val ringerMode: String, // NORMAL, VIBRATE, SILENT
    val ringPct: Int,
    val mediaPct: Int,
    val alarmPct: Int,
    val notificationPct: Int
)

/**
 * Persisted Phone Clone checkpoint so users can safely resume an interrupted
 * migration ("Continue Clone") after an app restart or connection drop.
 */
@Entity(tableName = "clone_session_checkpoints")
data class CloneSessionCheckpointEntity(
    @PrimaryKey val sessionId: String,
    val role: String, // "SEND" or "RECEIVE"
    val mode: String, // "QUICK_SHARE" or "PHONE_CLONE"
    val peerName: String,
    val totalFiles: Int,
    val completedFiles: Int,
    val totalBytes: Long,
    val completedBytes: Long,
    val completedRelativePathsJson: String, // JSON array of verified relative paths
    val pendingManifestJson: String, // JSON array of pending categories / paths
    val saveDirPath: String,
    val status: String, // "IN_PROGRESS", "PAUSED", "INTERRUPTED", "COMPLETED"
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persisted download entry for DroidHub Downloader (active queue + history).
 */
@Entity(
    tableName = "download_items",
    indices = [Index(value = ["status", "createdAtMs"])]
)
data class DownloadItemEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val resolvedMediaUrl: String,
    val platform: String, // YOUTUBE, INSTAGRAM, FACEBOOK, TIKTOK, X_TWITTER, PINTEREST, REDDIT, DIRECT_MEDIA, WEBSITE
    val title: String,
    val thumbnailUrl: String?,
    val mediaType: String, // VIDEO, PHOTO, AUDIO
    val qualityLabel: String, // e.g., "1080p", "720p", "Original", "MP3 Audio"
    val fileName: String,
    val relativeFolder: String, // "Download/A2Z DroidHub/Videos", ".../Photos", ".../Audio"
    val savedPath: String?,
    val savedUri: String?,
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: String = "QUEUED", // QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED
    val errorMessage: String? = null,
    val supportsRange: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_journal")
data class TransferJournalEntity(
    @PrimaryKey val key: String,
    val sessionId: String,
    val relativePath: String,
    val fileSize: Long,
    val expectedSha256: String,
    val bytesTransferred: Long,
    val chunkSize: Int,
    val partFilePath: String,
    val status: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "transfer_logs")
data class TransferLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: String = "",
    val timestampMs: Long = System.currentTimeMillis(),
    val state: String,
    val transport: String,
    val errorCode: String = "",
    val message: String
)

@Entity(tableName = "charger_benchmarks")
data class ChargerBenchmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val testName: String,
    val peakWatts: Float,
    val avgWatts: Float,
    val peakCurrentMa: Int,
    val voltageMv: Int,
    val chargeSource: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "scan_pdf_history")
data class ScanPdfHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val operationType: String, // SCAN, ID_CARD, IMAGES_TO_PDF, MERGE, SPLIT, COMPRESS, LOCK, UNLOCK, SIGN, ORGANIZE, PDF_TO_IMAGES, WATERMARK, OCR_PDF
    val mimeType: String,
    val relativePath: String,
    val savedUri: String,
    val thumbnailPath: String = "",
    val sizeBytes: Long,
    val pageCount: Int,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "tracked_products",
    indices = [Index(value = ["isPaused", "createdAtMs"])]
)
data class TrackedProductEntity(
    @PrimaryKey val id: String,
    val url: String,
    val resolvedUrl: String,
    val platform: String, // AMAZON, FLIPKART, MYNTRA, CROMA, RELIANCE_DIGITAL, TATA_CLIQ, MEESHO, AJIO, OTHER
    val title: String,
    val imageUrl: String? = null,
    val currencySymbol: String = "₹",
    val currentPrice: Double? = null,
    val previousPrice: Double? = null,
    val lowestPrice: Double? = null,
    val highestPrice: Double? = null,
    val targetPrice: Double? = null,
    val alertMode: String = "ANY_DROP", // ANY_DROP, TARGET_ONLY, SIGNIFICANT_CHANGE
    val lastNotifiedPrice: Double? = null,
    val lastCheckedMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val nextRetryAfterMs: Long = 0L,
    val statusMessage: String = "",
    val inStock: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis(),
    val isWatchlisted: Boolean = false,
    val isPaused: Boolean = false,
    val alertEnabled: Boolean = true,
    val significantDropPct: Int = 10,
    val detailsText: String = "",
    val notes: String = "",
    val lastAlertAtMs: Long = 0L,
    val lastAlertReason: String = "",
    val originalPrice: Double? = null,
    val offersJson: String = ""
)

@Entity(
    tableName = "price_points",
    foreignKeys = [
        ForeignKey(
            entity = TrackedProductEntity::class,
            parentColumns = ["id"],
            childColumns = ["productId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["productId", "timestampMs"])]
)
data class PricePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val productId: String,
    val price: Double,
    val timestampMs: Long = System.currentTimeMillis(),
    val source: String = "",
    val note: String = "",
    val isAlertTriggered: Boolean = false
)

@Entity(tableName = "storage_scan_snapshot")
data class StorageScanSnapshotEntity(
    @PrimaryKey val id: String = "latest",
    val totalBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val reclaimableBytes: Long = 0L,
    val imagesBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val documentsBytes: Long = 0L,
    val downloadsBytes: Long = 0L,
    val apksBytes: Long = 0L,
    val appsBytes: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Entity(
    tableName = "wallpapers",
    indices = [Index(value = ["category", "isFavorite", "popularityScore"])]
)
data class WallpaperEntity(
    @PrimaryKey val id: String,
    val sourceProvider: String, // UNSPLASH, PEXELS, PIXABAY, WALLHAVEN, WIKIMEDIA, NASA, OPENVERSE, PICSUM
    val title: String,
    val author: String = "",
    val authorUrl: String = "",
    val sourcePageUrl: String = "",
    val downloadCallbackUrl: String = "",
    val licenseName: String = "",
    val licenseUrl: String = "",
    val category: String = "Nature",
    val tagsCsv: String = "",
    val dominantColorHex: String = "#161B26",
    val thumbUrl: String,
    val previewUrl: String,
    val fullUrl: String,
    val width: Int = 0,
    val height: Int = 0,
    val fileSizeBytes: Long = 0L,
    val mimeType: String = "image/jpeg",
    val qualityTier: String = "FULL_HD", // HD, FULL_HD, QHD_2K, UHD_4K
    val feedTag: String = "DISCOVER", // DAILY_NEW, TRENDING, POPULAR, LATEST, DISCOVER
    val popularityScore: Long = 0L,
    val isDailyNew: Boolean = false,
    val isTrending: Boolean = false,
    val isLatest: Boolean = false,
    val isFavorite: Boolean = false,
    val collectionId: String = "",
    val lastViewedAtMs: Long = 0L,
    val viewCount: Int = 0,
    val localFileUri: String? = null,
    val localFileName: String? = null,
    val downloadedAtMs: Long = 0L,
    val appliedTarget: String = "", // HOME, LOCK, BOTH
    val appliedAtMs: Long = 0L,
    val validatedAtMs: Long = 0L,
    val cachedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "wallpaper_collections")
data class WallpaperCollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "wallpaper_history",
    indices = [Index(value = ["wallpaperId", "timestampMs"])]
)
data class WallpaperHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val wallpaperId: String,
    val title: String,
    val thumbUrl: String,
    val category: String,
    val sourceProvider: String,
    val eventType: String, // VIEWED, DOWNLOADED, SET_HOME, SET_LOCK, SET_BOTH
    val timestampMs: Long = System.currentTimeMillis(),
    val detail: String = ""
)

@Entity(tableName = "edge_pinned_apps")
data class PinnedApp(
    @PrimaryKey val packageName: String,
    val label: String,
    val sortOrder: Int = 0,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "edge_favorite_contacts")
data class FavoriteContact(
    @PrimaryKey val id: String,
    val displayName: String,
    val phoneNumber: String,
    val whatsappNumber: String = "",
    val sortOrder: Int = 0,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "edge_clip_items",
    indices = [Index(value = ["pinned", "timestampMs"])]
)
data class ClipItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val content: String,
    val pinned: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "edge_notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val body: String,
    val pinned: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "ott_watchlist")
data class OttWatchlistEntity(
    @PrimaryKey val id: String,
    val mediaType: String, // movie, series, anime, open, channel
    val title: String,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val year: String = "",
    val rating: String = "",
    val genresCsv: String = "",
    val provider: String = "cinemeta", // cinemeta, jikan, archive, open, m3u
    val directStreamUrl: String = "",
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ott_watch_history",
    indices = [Index(value = ["lastWatchedAtMs"])]
)
data class OttWatchHistoryEntity(
    @PrimaryKey val key: String, // e.g. "movie:tt123" or "series:tt456:1:2"
    val mediaId: String,
    val mediaType: String,
    val title: String,
    val episodeTitle: String = "",
    val season: Int = 0,
    val episode: Int = 0,
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val streamUrl: String = "",
    val streamHeadersJson: String = "",
    val provider: String = "cinemeta",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastWatchedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "ott_addons")
data class OttAddonEntity(
    @PrimaryKey val id: String,
    val manifestUrl: String,
    val name: String,
    val version: String = "",
    val description: String = "",
    val resourcesCsv: String = "",
    val typesCsv: String = "",
    val enabled: Boolean = true,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "ott_playlists")
data class OttPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val cachedM3uContent: String = "",
    val channelCount: Int = 0,
    val enabled: Boolean = true,
    val lastSyncedAtMs: Long = 0L,
    val addedAtMs: Long = System.currentTimeMillis()
)




