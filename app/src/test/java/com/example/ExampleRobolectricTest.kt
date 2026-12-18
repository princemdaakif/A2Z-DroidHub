package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.feature.dns.DnsPresets
import com.example.feature.selfupdate.DashboardUpdateBanner
import com.example.feature.selfupdate.SelfUpdateCandidate
import com.example.feature.selfupdate.SelfUpdateStage
import com.example.feature.selfupdate.SelfUpdateUiState
import com.example.feature.selfupdate.WhatsNewPostUpdateModalSheet
import com.example.feature.store.VersionComparator
import com.example.feature.tools.wallpapers.WallpaperCategory
import com.example.feature.tools.wallpapers.WallpaperFeedMode
import com.example.feature.tools.wallpapers.WallpaperOrientationFilter
import com.example.feature.tools.wallpapers.WallpaperParsingAndValidation
import com.example.feature.tools.wallpapers.WallpaperQualityFilter
import com.example.feature.tools.wallpapers.WallpaperSfwGuard
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("A2Z DroidHub", appName)
    }

    @Test
    fun `version comparator detects newer releases`() {
        assertTrue(VersionComparator.isNewer("1.2.0", "v1.3.0"))
        assertFalse(VersionComparator.isNewer("2.0.1", "v2.0.1"))
        assertFalse(VersionComparator.isNewer("2.1.0", "2.0.9"))
    }

    @Test
    fun `dns hostname validation works`() {
        assertTrue(DnsPresets.isValidHostname("dns.adguard-dns.com"))
        assertTrue(DnsPresets.isValidHostname("one.one.one.one"))
        assertFalse(DnsPresets.isValidHostname("not a host"))
        assertFalse(DnsPresets.isValidHostname("http://dns.google"))
    }

    @Test
    fun `wallpaperStudio keyless json parsers enforce SFW and attribution under Android org json`() {
        val rules = WallpaperParsingAndValidation

        // 1. Wallhaven parser keeps General SFW >=1080 and drops nsfw / sketchy / people / anime
        val wallhavenJson = """
            {"data":[
              {"id":"wh1","url":"https://wallhaven.cc/w/wh1","short_url":"https://whvn.cc/wh1","views":1200,"favorites":90,"category":"general","purity":"sfw","dimension_x":2160,"dimension_y":3840,"resolution":"2160x3840","file_size":2400000,"file_type":"image/jpeg","colors":["#000000"],"path":"https://w.wallhaven.cc/full/wh1.jpg","thumbs":{"large":"https://th.wallhaven.cc/lg/wh1.jpg","original":"https://th.wallhaven.cc/orig/wh1.jpg"}},
              {"id":"wh2","url":"https://wallhaven.cc/w/wh2","category":"general","purity":"nsfw","dimension_x":2160,"dimension_y":3840,"path":"https://w.wallhaven.cc/full/wh2.jpg","thumbs":{"large":"https://th.wallhaven.cc/lg/wh2.jpg"}}
            ]}
        """.trimIndent()
        val whItems = rules.parseWallhavenSearchJson(
            rawJson = wallhavenJson,
            category = WallpaperCategory.DARK_AND_AMOLED,
            feedMode = WallpaperFeedMode.TRENDING
        )
        assertEquals(1, whItems.size)
        assertEquals("wh_wh1", whItems.first().id)
        assertEquals("UHD_4K", whItems.first().qualityTier)
        assertTrue(whItems.first().isTrending)
        assertTrue(rules.matchesQualityFilter(whItems.first(), WallpaperQualityFilter.UHD_4K))
        assertTrue(rules.matchesOrientation(whItems.first().width, whItems.first().height, WallpaperOrientationFilter.PORTRAIT))

        // 2. Bing Daily parser
        val bingJson = """
            {"images":[
              {"startdate":"20260401","hsh":"bing123","urlbase":"/th?id=OHR.Alps_EN-US","title":"Alpine Sunrise","copyright":"Sunrise over Dolomites (Photo Agency)","copyrightlink":"https://www.bing.com"}
            ]}
        """.trimIndent()
        val bingItems = rules.parseBingDailyJson(
            rawJson = bingJson,
            category = WallpaperCategory.MOUNTAINS,
            feedMode = WallpaperFeedMode.DAILY_NEW
        )
        assertEquals(1, bingItems.size)
        assertEquals("bing_bing123", bingItems.first().id)
        assertEquals("UHD_4K", bingItems.first().qualityTier)

        // 3. Wikimedia parser strictly requires non-blank Artist AND LicenseShortName
        val wikimediaJson = """
            {"query":{"pages":{
              "101":{"title":"File:Blue_Glacier.jpg","imageinfo":[{"mime":"image/jpeg","url":"https://upload.wikimedia.org/glacier.jpg","thumburl":"https://upload.wikimedia.org/480px-glacier.jpg","width":2400,"height":3600,"descriptionurl":"https://commons.wikimedia.org/wiki/File:Blue_Glacier.jpg","extmetadata":{"Artist":{"value":"Alex Photographer"},"LicenseShortName":{"value":"CC BY-SA 4.0"},"Categories":{"value":"Glaciers|Mountains"}}}]},
              "102":{"title":"File:No_License.jpg","imageinfo":[{"mime":"image/jpeg","url":"https://upload.wikimedia.org/nolicense.jpg","thumburl":"https://upload.wikimedia.org/480px-nolicense.jpg","width":2400,"height":3600,"descriptionurl":"https://commons.wikimedia.org/wiki/File:No_License.jpg","extmetadata":{"Artist":{"value":"Anon"}}}]}
            }}}
        """.trimIndent()
        val wmItems = rules.parseWikimediaSearchJson(
            rawJson = wikimediaJson,
            category = WallpaperCategory.MOUNTAINS,
            feedMode = WallpaperFeedMode.POPULAR
        )
        assertEquals(1, wmItems.size)
        assertEquals("wm_101", wmItems.first().id)
        assertEquals("Alex Photographer", wmItems.first().author)
        assertEquals("CC BY-SA 4.0", wmItems.first().licenseName)

        // 4. NASA Image Library parser
        val nasaJson = """
            {"collection":{"items":[
              {"data":[{"nasa_id":"PIA12345","title":"Carina Nebula Pillars","photographer":"NASA/ESA","description":"Deep space cosmic dust"}],
               "links":[{"render":"image","href":"https://images-assets.nasa.gov/image/PIA12345/PIA12345~thumb.jpg"}]}
            ]}}
        """.trimIndent()
        val nasaItems = rules.parseNasaSearchJson(
            rawJson = nasaJson,
            category = WallpaperCategory.SPACE,
            feedMode = WallpaperFeedMode.TRENDING
        )
        assertEquals(1, nasaItems.size)
        assertEquals("nasa_PIA12345", nasaItems.first().id)
        assertTrue(nasaItems.all { WallpaperSfwGuard.isSafeWallpaper(it) })
    }

    @Test
    fun `dashboardUpdateBanner and whatsNewSheet render with testTags and reduceAnimations`() {
        val candidate = SelfUpdateCandidate(
            tagName = "v2.2.0",
            versionName = "2.2.0",
            versionCode = 20200000,
            assetName = "A2Z-DroidHub-v2.2.0.apk",
            whatsNew = listOf("Animated Material 3 update sheet"),
            whatsImproved = listOf("Unified LAN server & Connection Doctor"),
            whatsFixed = listOf("Resumable APK downloads")
        )
        val whatsNewState = SelfUpdateUiState(
            installedVersionName = "2.2.0",
            installedVersionCode = 20200000,
            showWhatsNewSheet = true,
            postUpdateVersionName = "2.2.0",
            postUpdateWhatsNew = listOf("Animated Material 3 update sheet"),
            postUpdateWhatsImproved = listOf("Unified LAN server & Connection Doctor"),
            postUpdateWhatsFixed = listOf("Resumable APK downloads")
        )

        composeTestRule.setContent {
            DroidHubTheme {
                DashboardUpdateBanner(
                    candidate = candidate,
                    stage = SelfUpdateStage.UPDATE_AVAILABLE,
                    isSnoozed = true,
                    reduceAnimations = true,
                    onClick = {}
                )
                WhatsNewPostUpdateModalSheet(
                    state = whatsNewState,
                    reduceAnimations = true,
                    onOpenGitHub = {},
                    onDismiss = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("dashboard_update_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Snoozed for today · Tap to review & update").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_post_update_sheet").assertIsDisplayed()
        composeTestRule.onNodeWithText("What's new in v2.2.0").assertIsDisplayed()
        composeTestRule.onNodeWithTag("whats_new_got_it_btn").assertIsDisplayed()
    }
}
