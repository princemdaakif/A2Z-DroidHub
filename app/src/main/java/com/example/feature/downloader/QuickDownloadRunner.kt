package com.example.feature.downloader

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import com.example.data.local.DownloadItemDao
import com.example.data.local.DownloadItemEntity
import com.example.feature.selfupdate.ActiveOperationGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Formats an estimated or actual byte size into a compact human-readable label.
 * Returns "Auto size" when unknown (<= 0).
 */
fun formatFileSizeEstimate(bytes: Long): String {
    if (bytes <= 0L) return "Auto size"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "~%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "~%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "~%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

/**
 * Formats media duration seconds into m:ss or h:mm:ss. Returns empty string when <= 0.
 */
fun formatDurationShort(seconds: Long): String {
    if (seconds <= 0L) return ""
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    val s = seconds % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%d:%02d", m, s)
    }
}

/**
 * Builds the selectable quality/format list shown in both the floating Quick Download window
 * and the in-app "Ask quality before download" picker.
 */
fun buildQualityPickerOptions(
    preview: MediaPreviewResult,
    tab: DownloaderMediaTab
): List<MediaFormatOption> {
    return when (tab) {
        DownloaderMediaTab.VIDEO -> preview.videoOptions
        DownloaderMediaTab.AUDIO -> {
            if (preview.audioOptions.isNotEmpty()) {
                preview.audioOptions
            } else if (preview.videoOptions.isNotEmpty()) {
                listOf(
                    MediaFormatOption("mp3", "MP3 320k", "bestaudio/best", "mp3", 0L),
                    MediaFormatOption("m4a", "M4A AAC", "bestaudio[ext=m4a]/bestaudio/best", "m4a", 0L),
                    MediaFormatOption("opus", "Opus HQ", "bestaudio/best", "opus", 0L)
                )
            } else {
                emptyList()
            }
        }
        DownloaderMediaTab.PHOTOS -> {
            if (preview.isPlaylist && preview.playlistItems.size > 1) {
                val thumb = preview.thumbnailUrl.ifBlank { preview.photoUrls.firstOrNull().orEmpty() }
                if (thumb.isNotBlank()) {
                    listOf(MediaFormatOption("photo_each", "Cover Photo (Each)", thumb, "jpg", 180_000L))
                } else {
                    emptyList()
                }
            } else {
                val candidates = buildList {
                    addAll(preview.photoUrls)
                    if (preview.thumbnailUrl.isNotBlank()) add(preview.thumbnailUrl)
                }.distinct()
                candidates.take(4).mapIndexed { idx, imgUrl ->
                    val label = when {
                        idx == 0 && preview.photoUrls.isNotEmpty() -> "Best Image"
                        idx == 0 -> "Thumbnail (HD)"
                        else -> "Image #${idx + 1}"
                    }
                    MediaFormatOption(
                        id = "photo_$idx",
                        label = label,
                        formatSelector = "direct_http:$imgUrl",
                        extension = "jpg",
                        estimatedBytes = 180_000L
                    )
                }
            }
        }
    }
}

/**
 * Resolves the pre-selected format option id matching user defaults (or first available).
 */
fun buildDefaultSelectedOptionId(
    options: List<MediaFormatOption>,
    tab: DownloaderMediaTab,
    defaultQuality: String,
    audioFormat: String
): String {
    if (options.isEmpty()) return ""
    return when (tab) {
        DownloaderMediaTab.VIDEO -> {
            options.firstOrNull {
                it.id.equals(defaultQuality, ignoreCase = true) ||
                    (defaultQuality != "best" && it.label.contains(defaultQuality, ignoreCase = true))
            }?.id ?: options.first().id
        }
        DownloaderMediaTab.AUDIO -> {
            options.firstOrNull {
                it.id.equals(audioFormat, ignoreCase = true) ||
                    it.extension.equals(audioFormat, ignoreCase = true)
            }?.id ?: options.first().id
        }
        DownloaderMediaTab.PHOTOS -> options.first().id
    }
}

/**
 * Converts a preview + selected quality option into Room queue entities ready to start.
 */
fun buildDownloadEntities(
    preview: MediaPreviewResult,
    tab: DownloaderMediaTab,
    option: MediaFormatOption,
    baseFolder: String,
    singleVideoOnly: Boolean = false
): List<DownloadItemEntity> {
    val chosenItems = if (singleVideoOnly && preview.isPlaylist) {
        val fallbackUrl = preview.singleVideoFallbackUrl.ifBlank { preview.sourceUrl }
        val first = preview.playlistItems.firstOrNull()
        listOf(
            PlaylistEntryItem(
                id = first?.id ?: UUID.randomUUID().toString(),
                title = first?.title?.ifBlank { preview.title } ?: preview.title,
                url = fallbackUrl,
                selected = true,
                index = 1,
                durationSec = first?.durationSec ?: preview.durationSec,
                thumbnailUrl = first?.thumbnailUrl?.ifBlank { preview.thumbnailUrl } ?: preview.thumbnailUrl,
                uploader = first?.uploader?.ifBlank { preview.uploader } ?: preview.uploader
            )
        )
    } else {
        preview.playlistItems.ifEmpty {
            listOf(
                PlaylistEntryItem(
                    id = UUID.randomUUID().toString(),
                    title = preview.title,
                    url = preview.sourceUrl,
                    selected = true,
                    index = 1,
                    durationSec = preview.durationSec,
                    thumbnailUrl = preview.thumbnailUrl,
                    uploader = preview.uploader
                )
            )
        }
    }

    val mediaType = tab.name
    val folder = when (mediaType) {
        "AUDIO" -> "$baseFolder/Audio"
        "PHOTOS" -> "$baseFolder/Photos"
        else -> "$baseFolder/Video"
    }
    val safeExt = if (mediaType == "PHOTOS") "jpg" else option.extension
    val baseTime = System.currentTimeMillis()
    return chosenItems.mapIndexed { idx, entry ->
        val id = UUID.randomUUID().toString()
        val entryThumb = entry.thumbnailUrl.ifBlank { preview.thumbnailUrl }
        val resolvedSelector = if (mediaType == "PHOTOS") {
            if (option.id == "photo_each" || (preview.isPlaylist && !singleVideoOnly)) {
                val target = entryThumb.ifBlank { option.formatSelector.removePrefix("direct_http:") }
                "direct_http:$target"
            } else {
                option.formatSelector.ifBlank { "direct_http:$entryThumb" }
            }
        } else {
            option.formatSelector
        }
        val titleWithIndex = if (chosenItems.size > 1 && entry.index > 0) {
            "${entry.index}. ${entry.title}"
        } else {
            entry.title
        }
        DownloadItemEntity(
            id = id,
            sourceUrl = entry.url,
            resolvedMediaUrl = resolvedSelector,
            platform = MediaPlatformDetector.detectPlatform(entry.url),
            title = titleWithIndex,
            thumbnailUrl = entryThumb,
            mediaType = mediaType,
            qualityLabel = option.label,
            fileName = "${entry.title.take(40).replace(Regex("[^a-zA-Z0-9._ -]"), "_")}.$safeExt",
            relativeFolder = folder,
            savedPath = null,
            savedUri = null,
            totalBytes = option.estimatedBytes,
            status = "QUEUED",
            createdAtMs = baseTime + idx,
            updatedAtMs = baseTime + idx
        )
    }
}

/**
 * Application-scoped download runner that survives after [QuickDownloadActivity] finishes,
 * so users can tap Download in the floating window and stay right inside the source app
 * (YouTube, Instagram, Chrome, etc.) while downloads progress live in the notification shade
 * and in A2Z DroidHub's shared Room queue.
 */
@Singleton
class QuickDownloadRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: DownloaderEngine,
    private val downloadDao: DownloadItemDao
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("a2z_downloader_prefs", Context.MODE_PRIVATE)

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val pendingIds = ConcurrentHashMap.newKeySet<String>()
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val retryAttempts = ConcurrentHashMap<String, Int>()
    private val liveBytes = ConcurrentHashMap<String, Long>()
    private val liveTotals = ConcurrentHashMap<String, Long>()
    private val maxPctMap = ConcurrentHashMap<String, Float>()
    private val speedBytesMap = ConcurrentHashMap<String, Long>()

    @Volatile
    private var lastNotifMs = 0L

    @Volatile
    private var semaphoreLimit = readParallelLimit()

    @Volatile
    private var parallelLimiter = Semaphore(semaphoreLimit)

    init {
        scope.launch {
            DownloadServiceSignal.stopAllSeq.drop(1).collect {
                stopAll()
            }
        }
        scope.launch {
            DownloadServiceSignal.pauseAllSeq.drop(1).collect {
                pauseAll()
            }
        }
    }

    private fun readParallelLimit(): Int =
        prefs.getInt("parallel_downloads", DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS)
            .coerceIn(1, 6)

    private fun refreshLimiterIfChanged() {
        val current = readParallelLimit()
        if (current != semaphoreLimit) {
            semaphoreLimit = current
            parallelLimiter = Semaphore(current)
        }
    }

    private fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnectedOrConnecting == true
        }
    }

    fun isActive(id: String): Boolean =
        pendingIds.contains(id) || activeJobs.containsKey(id) || retryJobs.containsKey(id)

    fun activeCount(): Int = (pendingIds + activeJobs.keys).size

    fun enqueueAndStart(
        items: List<DownloadItemEntity>,
        extension: String,
        includeSubtitles: Boolean,
        useAlternateClient: Boolean = false
    ) {
        if (items.isEmpty()) return
        refreshLimiterIfChanged()
        scope.launch {
            val chunks = items.chunked(25)
            for ((idx, chunk) in chunks.withIndex()) {
                val activeChunk = chunk.filterNot { cancelledIds.contains(it.id) }
                if (activeChunk.isNotEmpty()) {
                    downloadDao.upsertAll(activeChunk)
                    activeChunk.forEach { entity ->
                        if (!cancelledIds.contains(entity.id)) {
                            startSingle(entity, extension, includeSubtitles, useAlternateClient)
                        }
                    }
                }
                if (idx < chunks.lastIndex) delay(15L)
            }
        }
    }

    private fun startSingle(
        item: DownloadItemEntity,
        extension: String,
        includeSubtitles: Boolean,
        useAlternateClient: Boolean
    ) {
        if (cancelledIds.contains(item.id)) return
        val wifiOnly = prefs.getBoolean("wifi_only", false)
        val route = DownloaderRetryPolicy.resolveRetryRoute(
            wifiOnly = wifiOnly,
            isOnWifi = engine.isOnWifi(),
            isOnline = isOnline()
        )
        if (route == RetryRoute.WAIT_WIFI) {
            scope.launch {
                downloadDao.updateStatus(item.id, "WAITING_WIFI", "Waiting for Wi-Fi")
            }
            return
        }
        if (route == RetryRoute.WAIT_NETWORK) {
            scope.launch {
                downloadDao.updateStatus(item.id, "WAITING_NETWORK", "No internet")
            }
            return
        }

        retryJobs.remove(item.id)?.cancel()
        activeJobs[item.id]?.cancel()
        pendingIds.add(item.id)

        val job = scope.launch {
            var succeeded = false
            try {
                if (cancelledIds.contains(item.id)) return@launch
                if (!engine.hasEnoughFreeSpace(item.totalBytes)) {
                    downloadDao.updateStatus(item.id, "FAILED", "Not enough space")
                    return@launch
                }

                val ultraSpeed = prefs.getBoolean("ultra_speed_mode", true)
                val initialSaved = maxOf(item.downloadedBytes, engine.getSavedPartialBytes(item.id))
                if (initialSaved > 0L) liveBytes[item.id] = initialSaved
                if (item.totalBytes > 0L) liveTotals[item.id] = item.totalBytes
                val initPct = if (item.totalBytes > 0L && initialSaved > 0L) {
                    ((initialSaved.toFloat() / item.totalBytes.toFloat()) * 100f).coerceIn(0f, 99f)
                } else {
                    maxPctMap[item.id] ?: 0f
                }
                maxPctMap[item.id] = initPct

                updateNotification(item.title, initPct.toInt(), force = true)

                parallelLimiter.withPermit {
                    if (cancelledIds.contains(item.id)) return@withPermit
                    ActiveOperationGuard.setDownloadActive(true)
                    downloadDao.updateStatus(item.id, "DOWNLOADING", null)

                    var lastDbMs = 0L
                    val res = engine.downloadToMediaStore(
                        processId = item.id,
                        url = item.sourceUrl,
                        mediaType = item.mediaType,
                        formatSelector = item.resolvedMediaUrl.ifBlank { "best" },
                        extension = extension,
                        includeSubtitles = includeSubtitles,
                        useAlternateClient = useAlternateClient,
                        preferredTitle = item.title,
                        ultraSpeed = ultraSpeed,
                        expectedTotalBytes = item.totalBytes,
                        onBytesProgress = { dlBytes, totalBytes, spdBps ->
                            if (cancelledIds.contains(item.id)) return@downloadToMediaStore
                            if (dlBytes > 0L) liveBytes[item.id] = dlBytes
                            if (totalBytes > 0L) liveTotals[item.id] = totalBytes
                            if (spdBps > 0L) speedBytesMap[item.id] = spdBps
                        },
                        onProgress = { pct, _ ->
                            if (cancelledIds.contains(item.id)) return@downloadToMediaStore
                            val prev = maxPctMap[item.id] ?: 0f
                            val smoothPct = pct.coerceAtLeast(prev).coerceIn(0f, 99.5f)
                            maxPctMap[item.id] = smoothPct
                            val now = System.currentTimeMillis()
                            if (now - lastDbMs > 500L || pct >= 99.5f) {
                                lastDbMs = now
                                val knownTotal = liveTotals[item.id]?.takeIf { it > 0L }
                                    ?: item.totalBytes.coerceAtLeast(0L)
                                val downloaded = liveBytes[item.id]?.takeIf { it > 0L }
                                    ?: if (knownTotal > 0L) (knownTotal * (smoothPct / 100f)).toLong() else 0L
                                val spd = speedBytesMap[item.id] ?: 0L
                                scope.launch {
                                    if (!cancelledIds.contains(item.id)) {
                                        downloadDao.updateProgress(item.id, downloaded, knownTotal, spd, "DOWNLOADING")
                                    }
                                }
                                updateNotification(item.title, smoothPct.toInt(), force = false)
                            }
                        }
                    )

                    if (cancelledIds.contains(item.id)) {
                        res.onSuccess { (file, uriStr) ->
                            runCatching { file.delete() }
                            if (uriStr.startsWith("content://")) {
                                runCatching { context.contentResolver.delete(Uri.parse(uriStr), null, null) }
                            }
                        }
                        engine.cancelAndDeleteWorkFiles(item.id)
                        return@withPermit
                    }

                    res.onSuccess { (file, uriStr) ->
                        succeeded = true
                        clearMaps(item.id)
                        retryAttempts.remove(item.id)
                        downloadDao.markCompleted(item.id, file.absolutePath, uriStr, file.length())
                    }.onFailure { err ->
                        speedBytesMap.remove(item.id)
                        if (cancelledIds.contains(item.id)) {
                            engine.cancelAndDeleteWorkFiles(item.id)
                            return@onFailure
                        }
                        val savedOffset = maxOf(liveBytes[item.id] ?: 0L, engine.getSavedPartialBytes(item.id))
                        val knownTotal = liveTotals[item.id]?.takeIf { it > 0L } ?: item.totalBytes
                        if (savedOffset > 0L) {
                            downloadDao.updateProgress(item.id, savedOffset, knownTotal, 0L, item.status)
                        }
                        val rawErr = listOfNotNull(err.message, err.cause?.message).joinToString(" ").ifBlank { err.javaClass.simpleName }
                        val classified = MediaPlatformDetector.classifyError(rawErr, item.sourceUrl)
                        val done = retryAttempts[item.id] ?: 0
                        if (DownloaderRetryPolicy.shouldAutoRetry(classified.kind, done)) {
                            val nextAttempt = done + 1
                            retryAttempts[item.id] = nextAttempt
                            val waitMs = DownloaderRetryPolicy.computeExponentialBackoffMs(nextAttempt)
                            val msg = "Retrying in ${(waitMs / 1000L).coerceAtLeast(1L)}s"
                            downloadDao.updateStatus(item.id, "WAITING_NETWORK", msg)
                            retryJobs[item.id] = scope.launch {
                                delay(waitMs)
                                retryJobs.remove(item.id)
                                if (!cancelledIds.contains(item.id)) {
                                    startSingle(item, extension, includeSubtitles, useAlternateClient)
                                }
                            }
                        } else if (DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(classified.kind, done)) {
                            retryAttempts[item.id] = done + 1
                            downloadDao.updateStatus(item.id, "WAITING_NETWORK", "Retrying alternate stream...")
                            retryJobs[item.id] = scope.launch {
                                delay(1_500L)
                                retryJobs.remove(item.id)
                                if (!cancelledIds.contains(item.id)) {
                                    startSingle(item, extension, includeSubtitles, useAlternateClient = true)
                                }
                            }
                        } else {
                            clearMaps(item.id)
                            retryAttempts.remove(item.id)
                            downloadDao.updateStatus(item.id, "FAILED", classified.headline)
                        }
                    }
                }
            } finally {
                pendingIds.remove(item.id)
                activeJobs.remove(item.id)
                speedBytesMap.remove(item.id)
                if (pendingIds.isEmpty() && activeJobs.isEmpty() && retryJobs.isEmpty()) {
                    ActiveOperationGuard.setDownloadActive(false)
                    DownloadForegroundService.stop(context)
                    if (succeeded && !cancelledIds.contains(item.id)) {
                        DownloadForegroundService.showCompletedSummary(
                            context,
                            "Quick Download Complete",
                            item.title.take(60)
                        )
                    }
                }
            }
        }
        activeJobs[item.id] = job
    }

    private fun updateNotification(title: String, pct: Int, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotifMs < 400L && pct < 100) return
        lastNotifMs = now
        val count = activeCount().coerceAtLeast(1)
        val totalSpd = speedBytesMap.values.sum()
        val spdText = if (totalSpd > 0L) " • ${DownloaderSpeedParser.formatCompactSpeed(totalSpd)}" else ""
        val header = if (count > 1) "Downloading $count items$spdText" else "Downloading$spdText"
        val body = if (pct > 0) "${title.take(40)} ($pct%)" else title.take(48)
        DownloadForegroundService.update(context, header, body, pct.coerceIn(0, 100))
    }

    fun pauseItem(id: String) {
        retryJobs.remove(id)?.cancel()
        activeJobs.remove(id)?.cancel()
        pendingIds.remove(id)
        speedBytesMap.remove(id)
        engine.cancelProcess(id)
        scope.launch {
            val saved = maxOf(liveBytes[id] ?: 0L, engine.getSavedPartialBytes(id))
            val total = liveTotals[id] ?: 0L
            if (saved > 0L) downloadDao.updateProgress(id, saved, total, 0L, "PAUSED")
            downloadDao.updateStatus(id, "PAUSED", "On hold")
        }
        stopServiceIfIdle()
    }

    fun cancelItem(id: String) {
        cancelledIds.add(id)
        retryJobs.remove(id)?.cancel()
        activeJobs.remove(id)?.cancel()
        pendingIds.remove(id)
        clearMaps(id)
        retryAttempts.remove(id)
        scope.launch {
            engine.cancelAndDeleteWorkFiles(id)
        }
        stopServiceIfIdle()
    }

    fun pauseAll() {
        val ids = (activeJobs.keys + retryJobs.keys + pendingIds).toSet()
        if (ids.isEmpty()) return
        ids.forEach { pauseItem(it) }
    }

    fun stopAll() {
        val ids = (activeJobs.keys + retryJobs.keys + pendingIds).toSet()
        if (ids.isEmpty()) return
        ids.forEach { pauseItem(it) }
    }

    private fun stopServiceIfIdle() {
        if (pendingIds.isEmpty() && activeJobs.isEmpty() && retryJobs.isEmpty()) {
            ActiveOperationGuard.setDownloadActive(false)
            DownloadForegroundService.stop(context)
        }
    }

    private fun clearMaps(id: String) {
        liveBytes.remove(id)
        liveTotals.remove(id)
        maxPctMap.remove(id)
        speedBytesMap.remove(id)
    }
}
