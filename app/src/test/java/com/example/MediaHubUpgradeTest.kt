package com.example

import com.example.data.local.DownloadItemEntity
import com.example.feature.downloader.DirectHtmlMediaExtractor
import com.example.feature.downloader.DownloadPresetSpec
import com.example.feature.downloader.DownloadServiceSignal
import com.example.feature.downloader.DownloaderErrorKind
import com.example.feature.downloader.DownloaderMediaTab
import com.example.feature.downloader.DownloaderRetryPolicy
import com.example.feature.downloader.DownloaderSpeedParser
import com.example.feature.downloader.LargePlaylistBatchPlanner
import com.example.feature.downloader.MediaHubTab
import com.example.feature.downloader.MediaPlatformDetector
import com.example.feature.downloader.PlaylistEntryItem
import com.example.feature.downloader.PlaylistUrlNormalizer
import com.example.feature.downloader.RetryRoute
import com.example.feature.downloader.YoutubePlaylistParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaHubUpgradeTest {

    @Test
    fun extractBatchUrls_parsesMultiLineDeduplicatesAndCleansPunctuation() {
        val raw = """
            Check these links:
            https://youtu.be/abc12345678,
            http://example.com/video.mp4!
            https://youtu.be/abc12345678
            ftp://ignored.example.com/file.mp4
            https://www.instagram.com/reel/XYZ987654321/);
            not-a-link https://short
        """.trimIndent()

        val urls = DownloaderRetryPolicy.extractBatchUrls(raw)
        assertEquals(
            listOf(
                "https://youtu.be/abc12345678",
                "http://example.com/video.mp4",
                "https://www.instagram.com/reel/XYZ987654321/"
            ),
            urls
        )
        assertTrue(DownloaderRetryPolicy.extractBatchUrls("   ").isEmpty())
    }

    @Test
    fun parsePlaylistRange_handlesRangesSinglesClampingAndInvertedBounds() {
        assertEquals(listOf(0, 1, 2, 4, 7, 8), DownloaderRetryPolicy.parsePlaylistRange("1-3, 5, 8-10", 9))
        assertEquals(listOf(3, 4, 5), DownloaderRetryPolicy.parsePlaylistRange("6-4", 10))
        assertEquals(listOf(0, 9), DownloaderRetryPolicy.parsePlaylistRange("0-1; 10-99; abc", 10))
        assertTrue(DownloaderRetryPolicy.parsePlaylistRange("1-5", 0).isEmpty())
        assertTrue(DownloaderRetryPolicy.parsePlaylistRange("", 10).isEmpty())
    }

    @Test
    fun computeExponentialBackoffMs_doublesPerAttemptAndCapsAtMax() {
        assertEquals(5_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(0))
        assertEquals(5_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(1))
        assertEquals(10_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(2))
        assertEquals(20_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(3))
        assertEquals(40_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(4))
        assertEquals(80_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(5))
        assertEquals(120_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(6))
        assertEquals(120_000L, DownloaderRetryPolicy.computeExponentialBackoffMs(20))
    }

    @Test
    fun shouldAutoRetry_respectsErrorKindAndMaxAttempts() {
        assertTrue(DownloaderRetryPolicy.shouldAutoRetry(DownloaderErrorKind.NETWORK, 0))
        assertTrue(DownloaderRetryPolicy.shouldAutoRetry(DownloaderErrorKind.NETWORK, 2))
        assertFalse(DownloaderRetryPolicy.shouldAutoRetry(DownloaderErrorKind.NETWORK, 3))

        assertTrue(DownloaderRetryPolicy.shouldAutoRetry(DownloaderErrorKind.UNKNOWN, 0))
        assertFalse(DownloaderRetryPolicy.shouldAutoRetry(DownloaderErrorKind.UNKNOWN, 1))

        listOf(
            DownloaderErrorKind.ENGINE_UPDATE_NEEDED,
            DownloaderErrorKind.SIGN_IN_REQUIRED,
            DownloaderErrorKind.PRIVATE_OR_INVALID,
            DownloaderErrorKind.REGION_BLOCKED,
            DownloaderErrorKind.NO_STORAGE
        ).forEach { nonRetryable ->
            assertFalse("Expected $nonRetryable not to auto-retry", DownloaderRetryPolicy.shouldAutoRetry(nonRetryable, 0))
        }
    }

    @Test
    fun resolveRetryRoute_distinguishesOfflineWifiWaitAndRunNow() {
        assertEquals(RetryRoute.WAIT_NETWORK, DownloaderRetryPolicy.resolveRetryRoute(wifiOnly = false, isOnWifi = false, isOnline = false))
        assertEquals(RetryRoute.WAIT_NETWORK, DownloaderRetryPolicy.resolveRetryRoute(wifiOnly = true, isOnWifi = true, isOnline = false))
        assertEquals(RetryRoute.WAIT_WIFI, DownloaderRetryPolicy.resolveRetryRoute(wifiOnly = true, isOnWifi = false, isOnline = true))
        assertEquals(RetryRoute.RUN_NOW, DownloaderRetryPolicy.resolveRetryRoute(wifiOnly = true, isOnWifi = true, isOnline = true))
        assertEquals(RetryRoute.RUN_NOW, DownloaderRetryPolicy.resolveRetryRoute(wifiOnly = false, isOnWifi = false, isOnline = true))
    }

    @Test
    fun cleanupStaleDownloadCache_removesOldTempEntriesOnlyAndReportsExactFreedBytes() {
        val tempRoot = Files.createTempDirectory("a2z_dl_cache_test").toFile()
        try {
            val now = 1_000_000_000L
            val staleDir = File(tempRoot, "dl_tmp_stale").apply { mkdirs() }
            val staleFile = File(staleDir, "part.bin").apply {
                writeBytes(ByteArray(1024))
                setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 1_000L)
            }
            staleDir.setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 1_000L)

            val staleDirect = File(tempRoot, "dl_direct_old.mp4").apply {
                writeBytes(ByteArray(512))
                setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 5_000L)
            }

            val freshDir = File(tempRoot, "dl_tmp_fresh").apply { mkdirs() }
            val freshFile = File(freshDir, "active.part").apply {
                writeBytes(ByteArray(2048))
                setLastModified(now - 60_000L)
            }
            freshDir.setLastModified(now - 60_000L)

            val unrelated = File(tempRoot, "image_cache_keep.png").apply {
                writeBytes(ByteArray(4096))
                setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 10_000L)
            }

            assertEquals(1024L + 512L + 2048L, DownloaderRetryPolicy.computeTempCacheBytes(tempRoot))

            val freed = DownloaderRetryPolicy.cleanupStaleDownloadCache(tempRoot, nowMs = now)
            assertEquals(1024L + 512L, freed)
            assertFalse(staleDir.exists())
            assertFalse(staleFile.exists())
            assertFalse(staleDirect.exists())
            assertTrue(freshFile.exists())
            assertTrue(unrelated.exists())
            assertEquals(2048L, DownloaderRetryPolicy.computeTempCacheBytes(tempRoot))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun downloadPresets_haveUniqueIdsNonBlankSelectorsAndValidMediaTypes() {
        val presets = DownloadPresetSpec.entries
        assertEquals(5, presets.size)
        assertEquals(5, presets.map { it.id }.toSet().size)
        presets.forEach { preset ->
            assertTrue(preset.label.isNotBlank())
            assertTrue(preset.shortLabel.isNotBlank())
            assertTrue(preset.formatSelector.isNotBlank())
            assertTrue(preset.extension.isNotBlank())
            assertTrue(preset.mediaType == "VIDEO" || preset.mediaType == "AUDIO")
        }
    }

    @Test
    fun downloadServiceSignal_incrementsSequenceOnStopAll() {
        val before = DownloadServiceSignal.stopAllSeq.value
        DownloadServiceSignal.emitStopAll()
        assertEquals(before + 1L, DownloadServiceSignal.stopAllSeq.value)
    }

    @Test
    fun playlistUrlNormalizer_detectsExtractsAndCanonicalizesStandardAndMixPlaylists() {
        val watchWithList = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1234567890&index=3"
        val radioMix = "https://www.youtube.com/watch?v=abc12345678&list=RDabc12345678"
        val musicList = "https://music.youtube.com/watch?v=xyz98765432&list=OLAK5uy_abc123"
        val plainVideo = "https://youtu.be/dQw4w9WgXcQ"

        assertTrue(PlaylistUrlNormalizer.isPlaylistOrChannelUrl(watchWithList))
        assertTrue(PlaylistUrlNormalizer.hasSingleVideoAndPlaylist(watchWithList))
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", PlaylistUrlNormalizer.extractSingleVideoUrl(watchWithList))
        assertEquals("https://www.youtube.com/playlist?list=PL1234567890", PlaylistUrlNormalizer.toCanonicalPlaylistUrl(watchWithList))

        // Radio Mix keeps seed video ID
        assertEquals("https://www.youtube.com/watch?v=abc12345678&list=RDabc12345678", PlaylistUrlNormalizer.toCanonicalPlaylistUrl(radioMix))

        // YouTube Music preserves host
        assertEquals("https://music.youtube.com/watch?v=xyz98765432", PlaylistUrlNormalizer.extractSingleVideoUrl(musicList))
        assertEquals("https://music.youtube.com/playlist?list=OLAK5uy_abc123", PlaylistUrlNormalizer.toCanonicalPlaylistUrl(musicList))

        assertFalse(PlaylistUrlNormalizer.isPlaylistOrChannelUrl(plainVideo))
        assertFalse(PlaylistUrlNormalizer.hasSingleVideoAndPlaylist(plainVideo))
    }

    @Test
    fun youtubePlaylistParser_parsesWarningsSkipsUnavailableAndReconstructsUrls() {
        val stdout = """
            WARNING: [youtube:tab] Some minor extractor notice
            {"_type":"playlist","title":"Kotlin Masterclass","uploader":"DevChannel","entries":[
              {"id":"vid00000001","title":"Intro to Coroutines","url":"vid00000001","duration":185,"uploader":"DevChannel"},
              {"id":"priv0000002","title":"[Private video]","url":"priv0000002"},
              {"id":"del00000003","title":"[Deleted video]","availability":"private"},
              {"id":"vid00000004","title":"Flow Deep Dive","webpage_url":"https://www.youtube.com/watch?v=vid00000004","duration":420,"thumbnails":[{"url":"https://i.ytimg.com/vi/vid00000004/hqdefault.jpg","width":480,"height":360},{"url":"https://i.ytimg.com/vi/vid00000004/maxresdefault.jpg","width":1280,"height":720}]}
            ]}
        """.trimIndent()

        val parsed = YoutubePlaylistParser.parseFlatPlaylistJson(
            stdout,
            "https://www.youtube.com/playlist?list=PLkotlin123"
        )
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.isPlaylist)
        assertEquals("Kotlin Masterclass", parsed.title)
        assertEquals("DevChannel", parsed.uploader)
        assertEquals(2, parsed.skippedUnavailableCount)
        assertEquals(4, parsed.totalRawEntries)
        assertEquals(2, parsed.entries.size)
        assertEquals(605L, parsed.totalDurationSec)

        val first = parsed.entries[0]
        assertEquals(1, first.index)
        assertEquals("https://www.youtube.com/watch?v=vid00000001", first.url)
        assertEquals("https://i.ytimg.com/vi/vid00000001/hqdefault.jpg", first.thumbnailUrl)

        val second = parsed.entries[1]
        assertEquals(2, second.index)
        assertEquals("https://i.ytimg.com/vi/vid00000004/maxresdefault.jpg", second.thumbnailUrl)
    }

    @Test
    fun youtubePlaylistParser_handlesLargePlaylistAndSingleVideoDistinction() {
        val entriesJson = (1..250).joinToString(",") { idx ->
            """{"id":"vid_%05d","title":"Episode $idx","url":"vid_%05d","duration":60}""".format(idx, idx)
        }
        val largeJson = """{"_type":"playlist","title":"Large Course","entries":[$entriesJson]}"""
        val parsedLarge = YoutubePlaylistParser.parseFlatPlaylistJson(
            largeJson,
            "https://www.youtube.com/playlist?list=PLlarge250"
        )
        assertNotNull(parsedLarge)
        parsedLarge!!
        assertTrue(parsedLarge.isPlaylist)
        assertEquals(250, parsedLarge.entries.size)
        assertEquals(1, parsedLarge.entries.first().index)
        assertEquals(250, parsedLarge.entries.last().index)
        assertEquals(250L * 60L, parsedLarge.totalDurationSec)

        val singleJson = """{"id":"solo1234567","title":"Single Track","webpage_url":"https://www.youtube.com/watch?v=solo1234567","duration":210,"uploader":"Artist"}"""
        val parsedSingle = YoutubePlaylistParser.parseFlatPlaylistJson(
            singleJson,
            "https://www.youtube.com/watch?v=solo1234567"
        )
        assertNotNull(parsedSingle)
        parsedSingle!!
        assertFalse(parsedSingle.isPlaylist)
        assertEquals(1, parsedSingle.entries.size)
        assertEquals("Single Track", parsedSingle.title)
        assertNull(YoutubePlaylistParser.parseFlatPlaylistJson("no json here", "https://www.youtube.com"))
    }

    @Test
    fun largePlaylistBatchPlanner_filtersSelectsAndComputesBatchProgress() {
        val entries = listOf(
            PlaylistEntryItem(id = "1", title = "Compose Basics", url = "u1", index = 1, durationSec = 90, uploader = "Android"),
            PlaylistEntryItem(id = "2", title = "State & Flow", url = "u2", index = 2, durationSec = 3665, uploader = "Kotlin"),
            PlaylistEntryItem(id = "3", title = "Room Database", url = "u3", index = 3, durationSec = 240, uploader = "Android")
        )

        assertEquals(listOf(entries[1]), LargePlaylistBatchPlanner.filterEntries(entries, "kotlin"))
        assertEquals(listOf(entries[2]), LargePlaylistBatchPlanner.filterEntries(entries, "#3"))
        assertEquals(entries, LargePlaylistBatchPlanner.filterEntries(entries, "   "))

        val firstTwo = LargePlaylistBatchPlanner.applyQuickSelection(entries, 2)
        assertEquals(listOf(true, true, false), firstTwo.map { it.selected })
        val selectAll = LargePlaylistBatchPlanner.applyQuickSelection(firstTwo, null)
        assertEquals(listOf(true, true, true), selectAll.map { it.selected })

        assertEquals("1:30", LargePlaylistBatchPlanner.formatDurationCompact(90L))
        assertEquals("1:01:05", LargePlaylistBatchPlanner.formatDurationCompact(3665L))

        fun entity(id: String, status: String, title: String = id, dl: Long = 0L, total: Long = 1000L) =
            DownloadItemEntity(
                id = id,
                sourceUrl = "https://youtube.com/watch?v=$id",
                resolvedMediaUrl = "",
                platform = "YOUTUBE",
                title = title,
                thumbnailUrl = null,
                mediaType = "VIDEO",
                qualityLabel = "1080p MP4",
                fileName = "$id.mp4",
                relativeFolder = "Download/A2Z-DroidHub/Videos",
                savedPath = null,
                savedUri = null,
                totalBytes = total,
                downloadedBytes = dl,
                status = status
            )

        val items = listOf(
            entity("a", "COMPLETED", dl = 1000L, total = 1000L),
            entity("b", "DOWNLOADING", title = "Active Episode", dl = 200L, total = 1000L),
            entity("c", "WAITING_WIFI", dl = 0L, total = 1000L),
            entity("d", "FAILED", dl = 0L, total = 1000L),
            entity("e", "CANCELLED", dl = 0L, total = 1000L) // ignored in summary
        )
        val summary = LargePlaylistBatchPlanner.computeBatchSummary(
            items = items,
            progressPctOverrides = mapOf("b" to 60f)
        )
        assertEquals(4, summary.totalCount)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.downloadingCount)
        assertEquals(1, summary.waitingCount)
        assertEquals(1, summary.failedCount)
        assertEquals("Active Episode", summary.activeTitle)
        assertTrue(summary.hasActiveWork)
        assertFalse(summary.isAllDone)
        // (1.0 + 0.6 + 0.0 + 0.0) / 4 = 0.40
        assertEquals(0.40f, summary.overallProgress, 0.005f)
    }

    @Test
    fun cleanupStaleDownloadCache_cleansStaleWorkDirectories() {
        val tempRoot = Files.createTempDirectory("a2z_dl_work_test").toFile()
        try {
            val now = 2_000_000_000L
            val staleWork = File(tempRoot, "dl_work_old123").apply { mkdirs() }
            val workFile = File(staleWork, "video.part").apply {
                writeBytes(ByteArray(1536))
                setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 2_000L)
            }
            staleWork.setLastModified(now - DownloaderRetryPolicy.STALE_CACHE_MAX_AGE_MS - 2_000L)

            assertEquals(1536L, DownloaderRetryPolicy.computeTempCacheBytes(tempRoot))
            val freed = DownloaderRetryPolicy.cleanupStaleDownloadCache(tempRoot, nowMs = now)
            assertEquals(1536L, freed)
            assertFalse(staleWork.exists())
            assertFalse(workFile.exists())
            assertEquals(0L, DownloaderRetryPolicy.computeTempCacheBytes(tempRoot))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun downloaderSpeedParser_parsesYtdlpAndAria2cLinesAccurately() {
        val ytdlpSample = DownloaderSpeedParser.parseProgressLine(
            "[download]  45.0% of ~ 10.00MiB at  4.50MiB/s ETA 00:02",
            fallbackPercent = 45f
        )
        assertEquals("4.7 MB/s", ytdlpSample.speedLabel)
        assertEquals(4_718_592L, ytdlpSample.speedBytesPerSec)
        assertEquals(10_485_760L, ytdlpSample.totalBytes)
        assertEquals("00:02 left", ytdlpSample.etaLabel)

        val ariaSample = DownloaderSpeedParser.parseProgressLine(
            "[#a1b2c3 4.0MiB/10.0MiB(40%) CN:16 DL:8.0MiB ETA:1s]"
        )
        assertEquals("8.4 MB/s", ariaSample.speedLabel)
        assertEquals(8_388_608L, ariaSample.speedBytesPerSec)
        assertEquals(4_194_304L, ariaSample.downloadedBytes)
        assertEquals(10_485_760L, ariaSample.totalBytes)
        assertEquals("1s left", ariaSample.etaLabel)

        assertEquals("640 KB/s", DownloaderSpeedParser.formatCompactSpeed(640_000L))
    }

    @Test
    fun autoHealWithAlternateClient_allowsOneAutoHealPassForApiAndSignInErrors() {
        assertTrue(DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(DownloaderErrorKind.ENGINE_UPDATE_NEEDED, 0))
        assertTrue(DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(DownloaderErrorKind.SIGN_IN_REQUIRED, 0))
        assertFalse(DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(DownloaderErrorKind.ENGINE_UPDATE_NEEDED, 1))
        assertFalse(DownloaderRetryPolicy.shouldAutoHealWithAlternateClient(DownloaderErrorKind.PRIVATE_OR_INVALID, 0))

        val beforePause = DownloadServiceSignal.pauseAllSeq.value
        DownloadServiceSignal.emitPauseAll()
        assertEquals(beforePause + 1L, DownloadServiceSignal.pauseAllSeq.value)
    }

    @Test
    fun sortQueueItemsForDisplay_pinsDownloadingFirstAndOrdersQueuedAsc() {
        fun item(id: String, status: String, createdAt: Long, updatedAt: Long = createdAt) =
            DownloadItemEntity(
                id = id,
                sourceUrl = "https://youtube.com/watch?v=$id",
                resolvedMediaUrl = "",
                platform = "YOUTUBE",
                title = id,
                thumbnailUrl = null,
                mediaType = "AUDIO",
                qualityLabel = "MP3 320k",
                fileName = "$id.mp3",
                relativeFolder = "Download/A2Z-DroidHub/Audio",
                savedPath = null,
                savedUri = null,
                status = status,
                createdAtMs = createdAt,
                updatedAtMs = updatedAt
            )

        val unsorted = listOf(
            item("q_last", "QUEUED", createdAt = 300L),
            item("done_old", "COMPLETED", createdAt = 10L, updatedAt = 50L),
            item("paused_1", "PAUSED", createdAt = 20L, updatedAt = 80L),
            item("active_dl", "DOWNLOADING", createdAt = 250L),
            item("q_first", "QUEUED", createdAt = 100L),
            item("wait_1", "WAITING_WIFI", createdAt = 150L),
            item("fail_1", "FAILED", createdAt = 90L, updatedAt = 90L)
        )

        val sortedIds = LargePlaylistBatchPlanner.sortQueueItemsForDisplay(unsorted).map { it.id }
        assertEquals(
            listOf("active_dl", "wait_1", "q_first", "q_last", "fail_1", "paused_1", "done_old"),
            sortedIds
        )
    }

    @Test
    fun simplifiedMediaHub_usesTwoTabsAndThreeConcurrentDownloadsDefault() {
        assertEquals(2, MediaHubTab.entries.size)
        assertEquals(listOf("Download", "My files"), MediaHubTab.entries.map { it.label })
        assertEquals(listOf("Video", "Audio", "Image"), DownloaderMediaTab.entries.map { it.label })
        assertEquals(3, DownloaderRetryPolicy.DEFAULT_CONCURRENT_DOWNLOADS)
    }

    @Test
    fun drmAndUnsupportedLinks_classifyCleanlyAndDoNotAutoRetry() {
        assertTrue(MediaPlatformDetector.isDrmUrl("https://open.spotify.com/track/123"))
        assertTrue(MediaPlatformDetector.isDrmUrl("https://www.netflix.com/watch/999"))
        assertFalse(MediaPlatformDetector.isDrmUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))

        val drmErr = MediaPlatformDetector.classifyError("DRM protected Widevine stream", "https://example.com")
        assertEquals(DownloaderErrorKind.DRM_PROTECTED, drmErr.kind)
        assertFalse(DownloaderRetryPolicy.shouldAutoRetry(drmErr.kind, 0))
        assertEquals("DRM protected", MediaPlatformDetector.toShortCardStatus(drmErr.headline))

        val unsupportedErr = MediaPlatformDetector.classifyError("ERROR: Unsupported URL: https://site.test/page", "https://site.test/page")
        assertEquals(DownloaderErrorKind.UNSUPPORTED_LINK, unsupportedErr.kind)
        assertFalse(DownloaderRetryPolicy.shouldAutoRetry(unsupportedErr.kind, 0))
        assertEquals("Unsupported link", MediaPlatformDetector.toShortCardStatus(unsupportedErr.headline))

        assertEquals("No internet", MediaPlatformDetector.toShortCardStatus("SocketTimeoutException: failed to connect"))
        assertEquals("Not enough space", MediaPlatformDetector.toShortCardStatus("ENOSPC no space left"))
    }

    @Test
    fun directHtmlMediaExtractor_extractsImagesEvenWithoutVideoOrAudio() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Sample Gallery" />
                <meta property="og:image" content="https://cdn.example.com/hero.jpg" />
              </head>
              <body>
                <img src="/assets/photo2.png" />
                <img src="/favicon.ico" />
              </body>
            </html>
        """.trimIndent()

        val parsed = DirectHtmlMediaExtractor.parseFromHtml("https://example.com/gallery", html)
        assertNotNull(parsed)
        parsed!!
        assertEquals("Sample Gallery", parsed.title)
        assertTrue(parsed.photoUrls.contains("https://cdn.example.com/hero.jpg"))
        assertTrue(parsed.photoUrls.contains("https://example.com/assets/photo2.png"))
        assertFalse(parsed.photoUrls.any { it.contains("favicon") })
    }
}
