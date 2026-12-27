package com.example.feature.downloader

import java.io.File
import java.util.Locale
import kotlin.math.min

enum class DownloadPresetSpec(
    val id: String,
    val label: String,
    val shortLabel: String,
    val mediaType: String,
    val formatSelector: String,
    val extension: String
) {
    VIDEO_1080P(
        id = "preset_1080p",
        label = "1080p Full HD (MP4)",
        shortLabel = "1080p",
        mediaType = "VIDEO",
        formatSelector = "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=1080]+bestaudio/best[height<=1080]/best",
        extension = "mp4"
    ),
    VIDEO_720P(
        id = "preset_720p",
        label = "720p HD (MP4)",
        shortLabel = "720p",
        mediaType = "VIDEO",
        formatSelector = "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]/best",
        extension = "mp4"
    ),
    VIDEO_480P(
        id = "preset_480p",
        label = "480p Data Saver",
        shortLabel = "480p",
        mediaType = "VIDEO",
        formatSelector = "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480]/best",
        extension = "mp4"
    ),
    AUDIO_MP3_320(
        id = "preset_mp3_320",
        label = "MP3 320 kbps",
        shortLabel = "MP3 320k",
        mediaType = "AUDIO",
        formatSelector = "bestaudio/best",
        extension = "mp3"
    ),
    AUDIO_M4A(
        id = "preset_m4a",
        label = "M4A High Quality",
        shortLabel = "M4A",
        mediaType = "AUDIO",
        formatSelector = "bestaudio[ext=m4a]/bestaudio/best",
        extension = "m4a"
    )
}

enum class RetryRoute {
    RUN_NOW,
    WAIT_WIFI,
    WAIT_NETWORK
}

object DownloaderRetryPolicy {
    const val DEFAULT_CONCURRENT_DOWNLOADS = 3
    const val DEFAULT_MAX_RETRY_ATTEMPTS = 3
    const val DEFAULT_BASE_BACKOFF_MS = 5_000L
    const val DEFAULT_MAX_BACKOFF_MS = 120_000L
    const val STALE_CACHE_MAX_AGE_MS = 6L * 60L * 60L * 1000L // 6 hours

    private val batchUrlRegex = Regex("""https?://[^\s,;<>"']+""", RegexOption.IGNORE_CASE)

    /**
     * Extracts clean, unique HTTP/HTTPS URLs from multi-line or pasted text while preserving order.
     */
    fun extractBatchUrls(rawText: String): List<String> {
        if (rawText.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        batchUrlRegex.findAll(rawText).forEach { match ->
            val cleaned = match.value.trim().trimEnd('.', ',', ')', ']', ';', '>', '"', '\'', '!')
            val lower = cleaned.lowercase(Locale.US)
            if ((lower.startsWith("http://") || lower.startsWith("https://")) && cleaned.length > 10) {
                val host = lower.substringAfter("://").substringBefore('/').substringBefore(':')
                if (host.contains('.') || host == "localhost") {
                    seen += cleaned
                }
            }
        }
        return seen.toList()
    }

    /**
     * Parses 1-based playlist range specs like `"1-3, 5, 8-10"` into sorted 0-based indices
     * clamped strictly inside `0 until totalItems`.
     */
    fun parsePlaylistRange(rawRange: String, totalItems: Int): List<Int> {
        if (totalItems <= 0 || rawRange.isBlank()) return emptyList()
        val result = sortedSetOf<Int>()
        rawRange.split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { token ->
                if (token.contains('-')) {
                    val parts = token.split('-', limit = 2)
                    val start = parts[0].trim().toIntOrNull() ?: return@forEach
                    val end = parts[1].trim().toIntOrNull() ?: return@forEach
                    val lo = minOf(start, end).coerceAtLeast(1)
                    val hi = maxOf(start, end).coerceAtMost(totalItems)
                    if (lo <= hi) {
                        for (oneBased in lo..hi) {
                            result += (oneBased - 1)
                        }
                    }
                } else {
                    val oneBased = token.toIntOrNull() ?: return@forEach
                    if (oneBased in 1..totalItems) {
                        result += (oneBased - 1)
                    }
                }
            }
        return result.toList()
    }

    /**
     * Computes bounded exponential backoff delay in milliseconds:
     * attempt 1 -> 5s, 2 -> 10s, 3 -> 20s, 4 -> 40s, 5 -> 80s, 6+ -> 120s.
     */
    fun computeExponentialBackoffMs(
        attempt: Int,
        baseMs: Long = DEFAULT_BASE_BACKOFF_MS,
        maxMs: Long = DEFAULT_MAX_BACKOFF_MS
    ): Long {
        if (attempt <= 1) return baseMs.coerceAtMost(maxMs)
        var delay = baseMs
        repeat((attempt - 1).coerceAtMost(10)) {
            delay = min(delay * 2L, maxMs)
        }
        return delay.coerceAtMost(maxMs)
    }

    fun shouldAutoRetry(
        errorKind: DownloaderErrorKind,
        attempt: Int,
        maxAttempts: Int = DEFAULT_MAX_RETRY_ATTEMPTS
    ): Boolean {
        if (attempt >= maxAttempts) return false
        return when (errorKind) {
            DownloaderErrorKind.NETWORK -> true
            DownloaderErrorKind.UNKNOWN -> attempt == 0 // single gentle retry for transient unknown blips
            DownloaderErrorKind.ENGINE_UPDATE_NEEDED,
            DownloaderErrorKind.SIGN_IN_REQUIRED,
            DownloaderErrorKind.PRIVATE_OR_INVALID,
            DownloaderErrorKind.DRM_PROTECTED,
            DownloaderErrorKind.UNSUPPORTED_LINK,
            DownloaderErrorKind.REGION_BLOCKED,
            DownloaderErrorKind.NO_STORAGE -> false
        }
    }

    /**
     * When a stream hits a transient API/bot-check/format error despite initial extraction,
     * allow an automatic delayed recovery pass using an alternate client profile.
     */
    fun shouldAutoHealWithAlternateClient(
        errorKind: DownloaderErrorKind,
        attempt: Int
    ): Boolean = attempt == 0 && (
        errorKind == DownloaderErrorKind.ENGINE_UPDATE_NEEDED ||
            errorKind == DownloaderErrorKind.SIGN_IN_REQUIRED
        )

    fun resolveRetryRoute(
        wifiOnly: Boolean,
        isOnWifi: Boolean,
        isOnline: Boolean
    ): RetryRoute = when {
        !isOnline -> RetryRoute.WAIT_NETWORK
        wifiOnly && !isOnWifi -> RetryRoute.WAIT_WIFI
        else -> RetryRoute.RUN_NOW
    }

    fun computeTempCacheBytes(cacheDir: File): Long {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return 0L
        return cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("dl_tmp_") || it.name.startsWith("dl_work_") || it.name.startsWith("dl_direct_") }
            .sumOf { entry ->
                if (entry.isDirectory) entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                else entry.length()
            }
    }

    /**
     * Removes stale temporary downloader directories (`dl_tmp_*`, `dl_work_*`, `dl_direct_*`) older than [maxAgeMs]
     * while preserving active downloads and unrelated cache entries.
     */
    fun cleanupStaleDownloadCache(
        cacheDir: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = STALE_CACHE_MAX_AGE_MS
    ): Long {
        if (!cacheDir.exists() || !cacheDir.isDirectory) return 0L
        var freedBytes = 0L
        cacheDir.listFiles().orEmpty()
            .filter { it.name.startsWith("dl_tmp_") || it.name.startsWith("dl_work_") || it.name.startsWith("dl_direct_") }
            .forEach { entry ->
                val ageMs = (nowMs - entry.lastModified()).coerceAtLeast(0L)
                if (ageMs >= maxAgeMs) {
                    val bytes = if (entry.isDirectory) {
                        entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                    } else {
                        entry.length()
                    }
                    val deleted = runCatching {
                        if (entry.isDirectory) entry.deleteRecursively() else entry.delete()
                    }.getOrDefault(false)
                    if (deleted) freedBytes += bytes
                }
            }
        return freedBytes
    }
}

data class DownloadTelemetrySample(
    val speedLabel: String = "",
    val speedBytesPerSec: Long = 0L,
    val etaLabel: String = "",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L
)

object DownloaderSpeedParser {
    private val ytdlpLineRegex = Regex(
        """of\s+~?\s*([\d.]+)\s*([KMG]?i?B)\s+at\s+([\d.]+)\s*([KMG]?i?B)/s(?:\s+ETA\s+(\S+))?""",
        RegexOption.IGNORE_CASE
    )
    private val ytdlpSpeedOnlyRegex = Regex(
        """at\s+([\d.]+)\s*([KMG]?i?B)/s(?:\s+ETA\s+(\S+))?""",
        RegexOption.IGNORE_CASE
    )
    // aria2c line: [#123abc 4.2MiB/10.7MiB(39%) CN:16 DL:6.4MiB ETA:1s]
    private val aria2cRegex = Regex(
        """([\d.]+)\s*([KMG]?i?B)/([\d.]+)\s*([KMG]?i?B).*?DL:\s*([\d.]+)\s*([KMG]?i?B)(?:.*?ETA:\s*([0-9a-zA-Z:]+))?""",
        RegexOption.IGNORE_CASE
    )

    fun parseProgressLine(line: String, fallbackPercent: Float = 0f): DownloadTelemetrySample {
        if (line.isBlank()) return DownloadTelemetrySample()

        aria2cRegex.find(line)?.let { m ->
            val dlBytes = toBytes(m.groupValues[1], m.groupValues[2])
            val totalBytes = toBytes(m.groupValues[3], m.groupValues[4])
            val speedBps = toBytes(m.groupValues[5], m.groupValues[6])
            val eta = m.groupValues[7].trim().takeIf { it.isNotBlank() && !it.equals("Unknown", true) }.orEmpty()
            return DownloadTelemetrySample(
                speedLabel = formatCompactSpeed(speedBps),
                speedBytesPerSec = speedBps,
                etaLabel = if (eta.isNotBlank()) "$eta left" else "",
                totalBytes = totalBytes,
                downloadedBytes = dlBytes
            )
        }

        ytdlpLineRegex.find(line)?.let { m ->
            val totalBytes = toBytes(m.groupValues[1], m.groupValues[2])
            val speedBps = toBytes(m.groupValues[3], m.groupValues[4])
            val eta = m.groupValues[5].trim().takeIf { it.isNotBlank() && !it.equals("Unknown", true) }.orEmpty()
            val dlBytes = if (totalBytes > 0L && fallbackPercent > 0f) {
                (totalBytes * (fallbackPercent.coerceIn(0f, 100f) / 100f)).toLong()
            } else {
                0L
            }
            return DownloadTelemetrySample(
                speedLabel = formatCompactSpeed(speedBps),
                speedBytesPerSec = speedBps,
                etaLabel = if (eta.isNotBlank()) "$eta left" else "",
                totalBytes = totalBytes,
                downloadedBytes = dlBytes
            )
        }

        ytdlpSpeedOnlyRegex.find(line)?.let { m ->
            val speedBps = toBytes(m.groupValues[1], m.groupValues[2])
            val eta = m.groupValues[3].trim().takeIf { it.isNotBlank() && !it.equals("Unknown", true) }.orEmpty()
            return DownloadTelemetrySample(
                speedLabel = formatCompactSpeed(speedBps),
                speedBytesPerSec = speedBps,
                etaLabel = if (eta.isNotBlank()) "$eta left" else ""
            )
        }

        return DownloadTelemetrySample()
    }

    fun toBytes(valueStr: String, unitStr: String): Long {
        val value = valueStr.toDoubleOrNull() ?: return 0L
        val mult = when (unitStr.trim().lowercase(Locale.US)) {
            "b" -> 1.0
            "kb" -> 1_000.0
            "kib" -> 1_024.0
            "mb" -> 1_000_000.0
            "mib" -> 1_048_576.0
            "gb" -> 1_000_000_000.0
            "gib" -> 1_073_741_824.0
            else -> 1.0
        }
        return (value * mult).toLong().coerceAtLeast(0L)
    }

    fun formatCompactSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return when {
            bytesPerSec >= 1_000_000_000L -> String.format(Locale.US, "%.1f GB/s", bytesPerSec / 1_000_000_000.0)
            bytesPerSec >= 1_000_000L -> String.format(Locale.US, "%.1f MB/s", bytesPerSec / 1_000_000.0)
            bytesPerSec >= 1_000L -> String.format(Locale.US, "%.0f KB/s", bytesPerSec / 1_000.0)
            else -> "$bytesPerSec B/s"
        }
    }
}
