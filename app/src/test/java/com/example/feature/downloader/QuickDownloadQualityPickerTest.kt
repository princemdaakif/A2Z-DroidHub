package com.example.feature.downloader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickDownloadQualityPickerTest {

    private val samplePreview = MediaPreviewResult(
        sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
        title = "Sample 4K Clip",
        uploader = "Creator Channel",
        durationSec = 212L,
        thumbnailUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg",
        videoOptions = listOf(
            MediaFormatOption("best", "Best (1080p)", "bestvideo+bestaudio/best", "mp4", 60_000_000L, 1080),
            MediaFormatOption("1080p", "1080p", "bestvideo[height<=1080]+bestaudio/best", "mp4", 48_000_000L, 1080),
            MediaFormatOption("720p", "720p", "bestvideo[height<=720]+bestaudio/best", "mp4", 24_000_000L, 720),
            MediaFormatOption("480p", "480p", "bestvideo[height<=480]+bestaudio/best", "mp4", 12_000_000L, 480)
        ),
        audioOptions = listOf(
            MediaFormatOption("mp3", "MP3 320k", "bestaudio/best", "mp3", 8_000_000L),
            MediaFormatOption("m4a", "M4A AAC", "bestaudio[ext=m4a]/bestaudio/best", "m4a", 6_500_000L)
        ),
        photoUrls = listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg"),
        platformBadge = "YouTube"
    )

    @Test
    fun formatFileSizeEstimate_formatsAllRanges() {
        assertEquals("Auto size", formatFileSizeEstimate(0L))
        assertEquals("Auto size", formatFileSizeEstimate(-5L))
        assertEquals("~512 KB", formatFileSizeEstimate(512L * 1024L))
        assertEquals("~24.0 MB", formatFileSizeEstimate(24L * 1024L * 1024L))
        assertEquals("~1.50 GB", formatFileSizeEstimate((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun formatDurationShort_formatsSecondsMinutesHours() {
        assertEquals("", formatDurationShort(0L))
        assertEquals("0:45", formatDurationShort(45L))
        assertEquals("3:32", formatDurationShort(212L))
        assertEquals("1:02:05", formatDurationShort(3725L))
    }

    @Test
    fun buildQualityPickerOptions_returnsOptionsForAllTabs() {
        assertEquals(4, buildQualityPickerOptions(samplePreview, DownloaderMediaTab.VIDEO).size)
        assertEquals(2, buildQualityPickerOptions(samplePreview, DownloaderMediaTab.AUDIO).size)
        val photoOpts = buildQualityPickerOptions(samplePreview, DownloaderMediaTab.PHOTOS)
        assertTrue(photoOpts.isNotEmpty())
        assertTrue(photoOpts.first().formatSelector.startsWith("direct_http:"))
    }

    @Test
    fun buildQualityPickerOptions_providesAudioFallbackWhenAudioListEmpty() {
        val videoOnly = samplePreview.copy(audioOptions = emptyList())
        val fallback = buildQualityPickerOptions(videoOnly, DownloaderMediaTab.AUDIO)
        assertEquals(listOf("mp3", "m4a", "opus"), fallback.map { it.id })
    }

    @Test
    fun buildDefaultSelectedOptionId_matchesUserPreferenceOrFallsBack() {
        val videoOpts = buildQualityPickerOptions(samplePreview, DownloaderMediaTab.VIDEO)
        assertEquals("720p", buildDefaultSelectedOptionId(videoOpts, DownloaderMediaTab.VIDEO, "720p", "mp3"))
        assertEquals("best", buildDefaultSelectedOptionId(videoOpts, DownloaderMediaTab.VIDEO, "2160p", "mp3"))

        val audioOpts = buildQualityPickerOptions(samplePreview, DownloaderMediaTab.AUDIO)
        assertEquals("m4a", buildDefaultSelectedOptionId(audioOpts, DownloaderMediaTab.AUDIO, "best", "m4a"))
    }

    @Test
    fun buildDownloadEntities_respectsSingleVideoOverrideOnPlaylist() {
        val playlistPreview = samplePreview.copy(
            isPlaylist = true,
            singleVideoFallbackUrl = "https://www.youtube.com/watch?v=single123",
            playlistItems = listOf(
                PlaylistEntryItem("1", "First Track", "https://www.youtube.com/watch?v=1", index = 1),
                PlaylistEntryItem("2", "Second Track", "https://www.youtube.com/watch?v=2", index = 2)
            )
        )
        val option = samplePreview.videoOptions[2] // 720p

        val wholeList = buildDownloadEntities(playlistPreview, DownloaderMediaTab.VIDEO, option, "Downloads/A2Z-DroidHub", singleVideoOnly = false)
        assertEquals(2, wholeList.size)
        assertEquals("720p", wholeList.first().qualityLabel)

        val singleOnly = buildDownloadEntities(playlistPreview, DownloaderMediaTab.VIDEO, option, "Downloads/A2Z-DroidHub", singleVideoOnly = true)
        assertEquals(1, singleOnly.size)
        assertEquals("https://www.youtube.com/watch?v=single123", singleOnly.first().sourceUrl)
    }

    @Test
    fun sharedLinkBus_extractsUrlFromNoisyShareText() {
        val raw = "Watch this awesome video! https://youtu.be/dQw4w9WgXcQ?si=abc123 shared via app"
        val extracted = SharedLinkBus.extractUrl(raw)
        assertNotNull(extracted)
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc123", extracted)
    }
}
