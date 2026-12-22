package com.example

import com.example.feature.downloader.DownloadPresetSpec
import com.example.feature.downloader.DownloadServiceSignal
import com.example.feature.downloader.DownloaderErrorKind
import com.example.feature.downloader.DownloaderRetryPolicy
import com.example.feature.downloader.RetryRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
