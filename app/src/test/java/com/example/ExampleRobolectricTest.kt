package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.feature.dns.DnsPresets
import com.example.feature.store.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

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
  fun `wallpaperStudio json parsers work under Android org json`() {
    val rules = com.example.feature.tools.wallpapers.WallpaperParsingAndValidation

    val wallhavenJson = """
        {"data":[
          {"id":"wh1","url":"https://wallhaven.cc/w/wh1","short_url":"https://whvn.cc/wh1","views":1200,"favorites":90,"purity":"sfw","dimension_x":3840,"dimension_y":2160,"resolution":"3840x2160","file_size":2400000,"file_type":"image/jpeg","colors":["#000000"],"path":"https://w.wallhaven.cc/full/wh1.jpg","thumbs":{"large":"https://th.wallhaven.cc/lg/wh1.jpg","original":"https://th.wallhaven.cc/orig/wh1.jpg"}},
          {"id":"wh2","url":"https://wallhaven.cc/w/wh2","purity":"nsfw","dimension_x":3840,"dimension_y":2160,"path":"https://w.wallhaven.cc/full/wh2.jpg","thumbs":{"large":"https://th.wallhaven.cc/lg/wh2.jpg"}}
        ]}
    """.trimIndent()
    val whItems = rules.parseWallhavenSearchJson(
      wallhavenJson,
      com.example.feature.tools.wallpapers.WallpaperCategory.AMOLED,
      com.example.feature.tools.wallpapers.WallpaperFeedMode.TRENDING
    )
    assertEquals(1, whItems.size)
    assertEquals("wh_wh1", whItems.first().id)
    assertEquals("UHD_4K", whItems.first().qualityTier)
    assertTrue(whItems.first().isTrending)
    assertTrue(rules.matchesQualityFilter(whItems.first(), com.example.feature.tools.wallpapers.WallpaperQualityFilter.UHD_4K))
    assertTrue(rules.matchesOrientation(whItems.first().width, whItems.first().height, com.example.feature.tools.wallpapers.WallpaperOrientationFilter.LANDSCAPE))

    val openverseJson = """
        {"results":[{"id":"ov1","title":"Alpine Dusk","url":"https://cdn.openverse.org/alpine.jpg","thumbnail":"https://cdn.openverse.org/alpine_sm.jpg","width":2560,"height":1440,"creator":"Jane Doe","license":"cc0","license_url":"https://creativecommons.org/publicdomain/zero/1.0/"}]}
    """.trimIndent()
    val ovItems = rules.parseOpenverseSearchJson(
      openverseJson,
      com.example.feature.tools.wallpapers.WallpaperCategory.NATURE,
      com.example.feature.tools.wallpapers.WallpaperFeedMode.DAILY_NEW
    )
    assertEquals(1, ovItems.size)
    assertEquals("Openverse CC0", ovItems.first().licenseName)
    assertEquals("QHD_2K", ovItems.first().qualityTier)

    val picsumJson = """
        [{"id":"42","author":"Paul Jarvis","width":2160,"height":3840,"url":"https://unsplash.com/photos/42","download_url":"https://picsum.photos/id/42/2160/3840"}]
    """.trimIndent()
    val psItems = rules.parsePicsumListJson(
      picsumJson,
      com.example.feature.tools.wallpapers.WallpaperCategory.MINIMAL,
      com.example.feature.tools.wallpapers.WallpaperFeedMode.POPULAR
    )
    assertEquals(1, psItems.size)
    assertEquals("UHD_4K", psItems.first().qualityTier)
    assertTrue(rules.matchesOrientation(psItems.first().width, psItems.first().height, com.example.feature.tools.wallpapers.WallpaperOrientationFilter.PORTRAIT))
  }
}
