package com.example.feature.downloader

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickDownloadSheetComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val samplePreview = MediaPreviewResult(
        sourceUrl = "https://www.youtube.com/watch?v=abc12345678",
        title = "Demo Nature Clip",
        uploader = "Earth Studio",
        durationSec = 125L,
        thumbnailUrl = "",
        videoOptions = listOf(
            MediaFormatOption("best", "Best (1080p)", "bestvideo+bestaudio/best", "mp4", 50_000_000L, 1080),
            MediaFormatOption("720p", "720p", "bestvideo[height<=720]+bestaudio/best", "mp4", 22_000_000L, 720)
        ),
        audioOptions = listOf(
            MediaFormatOption("mp3", "MP3 320k", "bestaudio/best", "mp3", 5_000_000L),
            MediaFormatOption("m4a", "M4A AAC", "bestaudio[ext=m4a]/bestaudio/best", "m4a", 4_000_000L)
        ),
        photoUrls = listOf("https://example.com/thumb.jpg"),
        platformBadge = "YouTube"
    )

    @Test
    fun selectVideoQualityAndTapDownload_emitsExactOption() {
        var pickedTab: DownloaderMediaTab? = null
        var pickedOption: MediaFormatOption? = null

        composeRule.setContent {
            DroidHubTheme {
                QuickDownloadSheetContent(
                    title = "Quick Download",
                    url = samplePreview.sourceUrl,
                    isLoading = false,
                    loadingMessage = "",
                    preview = samplePreview,
                    error = null,
                    showOpenAppAction = true,
                    onDismiss = {},
                    onDownload = { _, tab, option, _ ->
                        pickedTab = tab
                        pickedOption = option
                    }
                )
            }
        }

        composeRule.onNodeWithTag("qd_option_720p").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("qd_start_download_btn").assertIsDisplayed().performClick()

        assertEquals(DownloaderMediaTab.VIDEO, pickedTab)
        assertNotNull(pickedOption)
        assertEquals("720p", pickedOption?.id)
    }

    @Test
    fun switchToAudioTab_emitsSelectedAudioFormat() {
        var pickedTab: DownloaderMediaTab? = null
        var pickedOption: MediaFormatOption? = null

        composeRule.setContent {
            DroidHubTheme {
                QuickDownloadSheetContent(
                    title = "Choose Quality",
                    url = samplePreview.sourceUrl,
                    isLoading = false,
                    loadingMessage = "",
                    preview = samplePreview,
                    error = null,
                    onDismiss = {},
                    onDownload = { _, tab, option, _ ->
                        pickedTab = tab
                        pickedOption = option
                    }
                )
            }
        }

        composeRule.onNodeWithTag("qd_tab_audio").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("qd_option_m4a").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("qd_start_download_btn").performClick()

        assertEquals(DownloaderMediaTab.AUDIO, pickedTab)
        assertEquals("m4a", pickedOption?.id)
    }

    @Test
    fun loadingAndErrorStates_renderCleanly() {
        composeRule.setContent {
            DroidHubTheme {
                QuickDownloadSheetContent(
                    title = "Quick Download",
                    url = samplePreview.sourceUrl,
                    isLoading = false,
                    loadingMessage = "",
                    preview = null,
                    error = ClassifiedDownloadError(
                        kind = DownloaderErrorKind.NETWORK,
                        headline = "No internet",
                        explanation = "Reconnect and retry.",
                        rawLog = "offline"
                    ),
                    showOpenAppAction = true,
                    onDismiss = {},
                    onDownload = { _, _, _, _ -> }
                )
            }
        }

        composeRule.onNodeWithTag("qd_error_state").assertIsDisplayed()
        composeRule.onNodeWithTag("qd_retry_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("qd_open_app_btn").assertIsDisplayed()
    }
}
