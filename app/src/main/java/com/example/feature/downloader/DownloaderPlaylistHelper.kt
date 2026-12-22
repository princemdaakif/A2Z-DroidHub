package com.example.feature.downloader

import com.example.data.local.DownloadItemEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.net.URI
import java.util.Locale

data class ParsedPlaylistResult(
    val title: String,
    val uploader: String,
    val thumbnailUrl: String,
    val webpageUrl: String,
    val entries: List<PlaylistEntryItem>,
    val skippedUnavailableCount: Int,
    val totalRawEntries: Int,
    val totalDurationSec: Long,
    val isPlaylist: Boolean
)

data class PlaylistBatchSummary(
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val downloadingCount: Int = 0,
    val queuedCount: Int = 0,
    val waitingCount: Int = 0,
    val pausedCount: Int = 0,
    val failedCount: Int = 0,
    val overallProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalEstimatedBytes: Long = 0L,
    val activeTitle: String = "",
    val hasActiveWork: Boolean = false,
    val isAllDone: Boolean = false
)

object PlaylistUrlNormalizer {

    fun isYouTubeHost(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.contains("youtube.com") || lower.contains("youtu.be") || lower.contains("music.youtube.com")
    }

    fun isPlaylistOrChannelUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        return lower.contains("list=") ||
            lower.contains("/playlist") ||
            lower.contains("/channel/") ||
            lower.contains("/@") ||
            lower.contains("/c/") ||
            lower.contains("/user/") ||
            lower.contains("/sets/")
    }

    fun extractQueryParam(url: String, key: String): String? {
        val query = url.substringAfter('?', "").substringBefore('#')
        if (query.isBlank()) return null
        return query.split('&')
            .asSequence()
            .mapNotNull { pair ->
                val eqIdx = pair.indexOf('=')
                if (eqIdx <= 0) null
                else pair.substring(0, eqIdx) to pair.substring(eqIdx + 1)
            }
            .firstOrNull { (k, _) -> k.equals(key, ignoreCase = true) }
            ?.second
            ?.takeIf { it.isNotBlank() }
    }

    fun extractYouTubeVideoId(url: String): String? {
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.US)
        if (!isYouTubeHost(trimmed)) return null

        extractQueryParam(trimmed, "v")?.let { v ->
            val clean = v.takeWhile { it.isLetterOrDigit() || it == '-' || it == '_' }
            if (clean.length >= 6) return clean
        }
        if (lower.contains("youtu.be/")) {
            val id = trimmed.substringAfter("youtu.be/").substringBefore('?').substringBefore('/').substringBefore('#')
            if (id.length >= 6) return id
        }
        if (lower.contains("/shorts/")) {
            val id = trimmed.substringAfter("/shorts/").substringBefore('?').substringBefore('/').substringBefore('#')
            if (id.length >= 6) return id
        }
        if (lower.contains("/live/")) {
            val id = trimmed.substringAfter("/live/").substringBefore('?').substringBefore('/').substringBefore('#')
            if (id.length >= 6) return id
        }
        return null
    }

    fun hasSingleVideoAndPlaylist(url: String): Boolean {
        if (!isYouTubeHost(url)) return false
        val listId = extractQueryParam(url, "list")
        val vid = extractYouTubeVideoId(url)
        return !listId.isNullOrBlank() && !vid.isNullOrBlank()
    }

    fun extractSingleVideoUrl(url: String): String? {
        val vid = extractYouTubeVideoId(url) ?: return null
        val host = if (url.lowercase(Locale.US).contains("music.youtube.com")) {
            "https://music.youtube.com"
        } else {
            "https://www.youtube.com"
        }
        return "$host/watch?v=$vid"
    }

    fun toCanonicalPlaylistUrl(url: String): String {
        val trimmed = url.trim()
        if (!isYouTubeHost(trimmed)) return trimmed
        val listId = extractQueryParam(trimmed, "list") ?: return trimmed
        val host = if (trimmed.lowercase(Locale.US).contains("music.youtube.com")) {
            "https://music.youtube.com"
        } else {
            "https://www.youtube.com"
        }
        // Radio/Mix playlists (RD...) require the seed video URL + --yes-playlist
        if (listId.startsWith("RD", ignoreCase = true)) {
            val vid = extractYouTubeVideoId(trimmed)
            return if (vid != null) "$host/watch?v=$vid&list=$listId" else "$host/playlist?list=$listId"
        }
        return "$host/playlist?list=$listId"
    }

    fun youtubeThumbnailCandidates(videoId: String): List<String> {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return emptyList()
        return listOf(
            "https://i.ytimg.com/vi/$cleanId/maxresdefault.jpg",
            "https://i.ytimg.com/vi/$cleanId/sddefault.jpg",
            "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg"
        )
    }

    fun youtubeDefaultThumbnail(videoId: String): String =
        if (videoId.isBlank()) "" else "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
}

object YoutubePlaylistParser {
    private val moshi: Moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    private val unavailableMarkers = setOf(
        "[private video]",
        "[deleted video]",
        "[unavailable video]",
        "private video",
        "deleted video",
        "unavailable video"
    )

    fun parseFlatPlaylistJson(rawStdout: String, sourceUrl: String): ParsedPlaylistResult? {
        val jsonPayload = extractJsonObjectPayload(rawStdout) ?: return null
        val root = runCatching { mapAdapter.fromJson(jsonPayload) }.getOrNull() ?: return null

        val rootType = root.str("_type").lowercase(Locale.US)
        val rawEntries = collectRawEntries(root)
        val isYt = PlaylistUrlNormalizer.isYouTubeHost(sourceUrl) ||
            root.str("extractor_key").contains("youtube", ignoreCase = true) ||
            root.str("webpage_url").contains("youtube", ignoreCase = true)

        val validEntries = ArrayList<PlaylistEntryItem>(rawEntries.size)
        var skippedCount = 0
        var totalDuration = 0L

        rawEntries.forEachIndexed { rawIdx, entry ->
            val rawId = entry.str("id").ifBlank { entry.str("display_id") }
            val rawTitle = entry.str("title").ifBlank { entry.str("fulltitle") }
            val availability = entry.str("availability").lowercase(Locale.US)
            val normalizedTitle = rawTitle.trim().lowercase(Locale.US)

            val rawUrl = entry.str("webpage_url")
                .ifBlank { entry.str("url") }
                .ifBlank { entry.str("original_url") }

            val isMarkedUnavailable = normalizedTitle in unavailableMarkers ||
                availability == "private" ||
                availability == "needs_auth" ||
                availability == "subscriber_only" ||
                (rawTitle.isBlank() && rawUrl.isBlank() && rawId.isBlank())

            if (isMarkedUnavailable) {
                skippedCount++
                return@forEachIndexed
            }

            val resolvedUrl = resolveEntryUrl(rawUrl, rawId, isYt, sourceUrl)
            if (resolvedUrl.isBlank()) {
                skippedCount++
                return@forEachIndexed
            }

            val vidForThumb = rawId.ifBlank { PlaylistUrlNormalizer.extractYouTubeVideoId(resolvedUrl).orEmpty() }
            val thumb = extractBestThumbnail(entry).ifBlank {
                if (isYt && vidForThumb.isNotBlank()) PlaylistUrlNormalizer.youtubeDefaultThumbnail(vidForThumb) else ""
            }
            val dur = entry.long("duration").coerceAtLeast(0L)
            totalDuration += dur

            val entryUploader = entry.str("uploader")
                .ifBlank { entry.str("channel") }
                .ifBlank { entry.str("playlist_uploader") }

            val nextIndex = validEntries.size + 1
            val finalTitle = rawTitle.trim().ifBlank { "Item #$nextIndex" }

            validEntries += PlaylistEntryItem(
                id = rawId.ifBlank { "entry_${rawIdx + 1}_${resolvedUrl.hashCode()}" },
                title = finalTitle,
                url = resolvedUrl,
                selected = true,
                index = nextIndex,
                durationSec = dur,
                thumbnailUrl = thumb,
                uploader = entryUploader
            )
        }

        if (rawEntries.isEmpty() && rootType != "playlist" && rootType != "multi_video") {
            val singleId = root.str("id")
            val singleTitle = root.str("title").ifBlank { "Media Download" }
            val singleUrl = root.str("webpage_url").ifBlank { sourceUrl }
            val singleThumb = extractBestThumbnail(root).ifBlank {
                if (isYt && singleId.isNotBlank()) PlaylistUrlNormalizer.youtubeDefaultThumbnail(singleId) else ""
            }
            val singleDur = root.long("duration").coerceAtLeast(0L)
            return ParsedPlaylistResult(
                title = singleTitle,
                uploader = root.str("uploader").ifBlank { root.str("channel") },
                thumbnailUrl = singleThumb,
                webpageUrl = singleUrl,
                entries = listOf(
                    PlaylistEntryItem(
                        id = singleId.ifBlank { singleUrl.hashCode().toString() },
                        title = singleTitle,
                        url = singleUrl,
                        selected = true,
                        index = 1,
                        durationSec = singleDur,
                        thumbnailUrl = singleThumb,
                        uploader = root.str("uploader")
                    )
                ),
                skippedUnavailableCount = 0,
                totalRawEntries = 1,
                totalDurationSec = singleDur,
                isPlaylist = false
            )
        }

        val rootTitle = root.str("title")
            .ifBlank { root.str("playlist_title") }
            .ifBlank { "YouTube Playlist (${validEntries.size})" }
        val rootUploader = root.str("uploader")
            .ifBlank { root.str("channel") }
            .ifBlank { validEntries.firstOrNull { it.uploader.isNotBlank() }?.uploader.orEmpty() }
        val rootThumb = extractBestThumbnail(root)
            .ifBlank { validEntries.firstOrNull { it.thumbnailUrl.isNotBlank() }?.thumbnailUrl.orEmpty() }

        return ParsedPlaylistResult(
            title = rootTitle,
            uploader = rootUploader,
            thumbnailUrl = rootThumb,
            webpageUrl = root.str("webpage_url").ifBlank { sourceUrl },
            entries = validEntries,
            skippedUnavailableCount = skippedCount,
            totalRawEntries = rawEntries.size,
            totalDurationSec = totalDuration,
            isPlaylist = validEntries.size > 1 || rootType == "playlist" || rootType == "multi_video"
        )
    }

    private fun extractJsonObjectPayload(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed

        val lines = trimmed.lines()
        val lastNonBlank = lines.lastOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (lastNonBlank.startsWith("{") && lastNonBlank.endsWith("}")) {
            return lastNonBlank
        }

        val end = trimmed.lastIndexOf('}')
        if (end <= 0) return null

        // Multi-line JSON after warning lines: find the first line whose trimmed content starts with '{'
        var offset = 0
        for (line in lines) {
            val lineStartTrimmed = line.trimStart()
            if (lineStartTrimmed.startsWith("{")) {
                val braceIdx = offset + (line.length - lineStartTrimmed.length)
                if (braceIdx in 0 until end) {
                    return trimmed.substring(braceIdx, end + 1)
                }
            }
            offset += line.length + 1
        }

        val longestJsonLine = lines
            .asSequence()
            .map { it.trim() }
            .filter { it.startsWith("{") && it.endsWith("}") }
            .maxByOrNull { it.length }
        if (longestJsonLine != null) return longestJsonLine

        val start = trimmed.indexOf('{')
        return if (start in 0 until end) trimmed.substring(start, end + 1) else null
    }

    @Suppress("UNCHECKED_CAST")
    private fun collectRawEntries(root: Map<String, Any?>): List<Map<String, Any?>> {
        val direct = (root["entries"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
        if (direct.isEmpty()) return emptyList()
        val flattened = ArrayList<Map<String, Any?>>(direct.size)
        for (item in direct) {
            val subEntries = (item["entries"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }
            if (!subEntries.isNullOrEmpty()) {
                flattened.addAll(subEntries)
            } else {
                flattened.add(item)
            }
        }
        return flattened
    }

    private fun resolveEntryUrl(rawUrl: String, id: String, isYouTube: Boolean, sourceUrl: String): String {
        val cleanUrl = rawUrl.trim()
        if (cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            return cleanUrl
        }
        if (cleanUrl.startsWith("//")) {
            return "https:$cleanUrl"
        }
        if (isYouTube) {
            val vid = cleanUrl.ifBlank { id }.trim()
            if (vid.isNotBlank() && !vid.contains(' ')) {
                val host = if (sourceUrl.lowercase(Locale.US).contains("music.youtube.com")) {
                    "https://music.youtube.com"
                } else {
                    "https://www.youtube.com"
                }
                return "$host/watch?v=$vid"
            }
        }
        if (cleanUrl.startsWith("/")) {
            val base = runCatching {
                val uri = URI(sourceUrl)
                "${uri.scheme ?: "https"}://${uri.host}"
            }.getOrNull()
            if (!base.isNullOrBlank()) return "$base$cleanUrl"
        }
        return ""
    }

    @Suppress("UNCHECKED_CAST")
    private fun extractBestThumbnail(map: Map<String, Any?>): String {
        val direct = map.str("thumbnail")
        if (direct.startsWith("http://") || direct.startsWith("https://")) return direct
        val thumbs = (map["thumbnails"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
        if (thumbs.isEmpty()) return ""
        val ranked = thumbs.maxByOrNull { t ->
            val w = t.long("width")
            val h = t.long("height")
            val pref = t.long("preference")
            (w * h) + pref
        }
        val candidate = ranked?.str("url").orEmpty().ifBlank { thumbs.lastOrNull()?.str("url").orEmpty() }
        return if (candidate.startsWith("http")) candidate else ""
    }

    private fun Map<String, Any?>.str(key: String): String =
        (this[key] as? String)?.trim().orEmpty()

    private fun Map<String, Any?>.long(key: String): Long = when (val v = this[key]) {
        is Number -> v.toLong()
        is String -> v.trim().toDoubleOrNull()?.toLong() ?: 0L
        else -> 0L
    }
}

object LargePlaylistBatchPlanner {

    fun filterEntries(entries: List<PlaylistEntryItem>, query: String): List<PlaylistEntryItem> {
        val clean = query.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return entries
        val numericQuery = clean.removePrefix("#").toIntOrNull()
        return entries.filter { entry ->
            entry.title.lowercase(Locale.US).contains(clean) ||
                entry.uploader.lowercase(Locale.US).contains(clean) ||
                (numericQuery != null && entry.index == numericQuery)
        }
    }

    fun applyQuickSelection(entries: List<PlaylistEntryItem>, firstN: Int?): List<PlaylistEntryItem> {
        if (firstN == null) return entries.map { it.copy(selected = true) }
        val limit = firstN.coerceAtLeast(0)
        return entries.mapIndexed { idx, item ->
            item.copy(selected = (idx + 1) <= limit)
        }
    }

    fun formatDurationCompact(seconds: Long): String {
        if (seconds <= 0L) return ""
        val totalMins = seconds / 60L
        val secs = seconds % 60L
        val hrs = totalMins / 60L
        val mins = totalMins % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun computeBatchSummary(
        items: List<DownloadItemEntity>,
        progressPctOverrides: Map<String, Float> = emptyMap()
    ): PlaylistBatchSummary {
        if (items.isEmpty()) return PlaylistBatchSummary()

        // Consider active/waiting/paused/failed plus recently finished items within the last session window
        val activeStatuses = setOf("DOWNLOADING", "QUEUED", "WAITING_WIFI", "WAITING_NETWORK", "PAUSED", "FAILED")
        val hasAnyActiveOrQueued = items.any { it.status in activeStatuses }
        val completed = items.count { it.status == "COMPLETED" }
        val downloading = items.count { it.status == "DOWNLOADING" }
        val queued = items.count { it.status == "QUEUED" }
        val waiting = items.count { it.status == "WAITING_WIFI" || it.status == "WAITING_NETWORK" }
        val paused = items.count { it.status == "PAUSED" }
        val failed = items.count { it.status == "FAILED" }

        val nonCancelled = items.filter { it.status != "CANCELLED" }
        if (nonCancelled.isEmpty()) return PlaylistBatchSummary()

        var progressAcc = 0f
        var downloadedSum = 0L
        var estimatedSum = 0L
        var activeTitle = ""

        for (item in nonCancelled) {
            downloadedSum += item.downloadedBytes.coerceAtLeast(0L)
            estimatedSum += item.totalBytes.coerceAtLeast(item.downloadedBytes).coerceAtLeast(0L)
            when (item.status) {
                "COMPLETED" -> progressAcc += 1f
                "DOWNLOADING" -> {
                    if (activeTitle.isBlank()) activeTitle = item.title
                    val pctFrac = progressPctOverrides[item.id]?.div(100f)?.coerceIn(0f, 0.995f)
                        ?: if (item.totalBytes > 0L) (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 0.995f) else 0f
                    progressAcc += pctFrac
                }
                "PAUSED", "WAITING_WIFI", "WAITING_NETWORK" -> {
                    val pctFrac = progressPctOverrides[item.id]?.div(100f)?.coerceIn(0f, 0.99f)
                        ?: if (item.totalBytes > 0L) (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 0.99f) else 0f
                    progressAcc += pctFrac
                }
            }
        }

        val overall = (progressAcc / nonCancelled.size.toFloat()).coerceIn(0f, 1f)
        val hasActive = downloading > 0 || queued > 0 || waiting > 0

        return PlaylistBatchSummary(
            totalCount = nonCancelled.size,
            completedCount = completed,
            downloadingCount = downloading,
            queuedCount = queued,
            waitingCount = waiting,
            pausedCount = paused,
            failedCount = failed,
            overallProgress = overall,
            downloadedBytes = downloadedSum,
            totalEstimatedBytes = estimatedSum,
            activeTitle = activeTitle,
            hasActiveWork = hasActive,
            isAllDone = !hasAnyActiveOrQueued && completed > 0
        )
    }

    /**
     * Orders queue cards so actively downloading items are always pinned at the top,
     * followed by waiting, queued (in original batch order), failed/paused, and finished items.
     */
    fun sortQueueItemsForDisplay(items: List<DownloadItemEntity>): List<DownloadItemEntity> {
        fun rank(status: String): Int = when (status) {
            "DOWNLOADING" -> 0
            "WAITING_WIFI", "WAITING_NETWORK" -> 1
            "QUEUED" -> 2
            "FAILED" -> 3
            "PAUSED" -> 4
            "COMPLETED" -> 5
            else -> 6
        }
        return items.sortedWith { a, b ->
            val ra = rank(a.status)
            val rb = rank(b.status)
            if (ra != rb) {
                ra.compareTo(rb)
            } else if (ra in 0..2) {
                a.createdAtMs.compareTo(b.createdAtMs)
            } else {
                b.updatedAtMs.compareTo(a.updatedAtMs)
            }
        }
    }
}
