package com.example

import com.example.data.local.WallpaperEntity
import com.example.feature.tools.wallpapers.WallhavenRateLimiter
import com.example.feature.tools.wallpapers.WallpaperApiProviders
import com.example.feature.tools.wallpapers.WallpaperCategory
import com.example.feature.tools.wallpapers.WallpaperFeedMode
import com.example.feature.tools.wallpapers.WallpaperOrientationFilter
import com.example.feature.tools.wallpapers.WallpaperParsingAndValidation
import com.example.feature.tools.wallpapers.WallpaperSfwGuard
import com.example.feature.tools.wallpapers.WallpaperSourceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WallpaperSfwGuardTest {

    @Test
    fun childSafeGuardV4_hasZedgeCategoriesAndKeylessSources() {
        assertEquals(4, WallpaperSfwGuard.GUARD_VERSION)
        assertTrue(WallpaperCategory.browsableCategories.contains(WallpaperCategory.SUPERHEROES))
        assertTrue(WallpaperCategory.browsableCategories.contains(WallpaperCategory.ANIME))
        assertTrue(WallpaperCategory.browsableCategories.contains(WallpaperCategory.CARS))
        assertTrue(WallpaperCategory.browsableCategories.contains(WallpaperCategory.SPORTS))
        assertTrue(WallpaperCategory.browsableCategories.contains(WallpaperCategory.GAMING))
        assertTrue(WallpaperCategory.isAllowedStoredCategory("Anime"))
        assertTrue(WallpaperCategory.isAllowedStoredCategory("Superheroes"))
        assertTrue(WallpaperCategory.isAllowedStoredCategory("Cars"))
        assertTrue(WallpaperSourceId.entries.contains(WallpaperSourceId.OPENVERSE))
        assertTrue(WallpaperSourceId.entries.contains(WallpaperSourceId.LEXICA))
        assertTrue(WallpaperSourceId.entries.contains(WallpaperSourceId.ARTIC))
    }

    @Test
    fun sanitizeUserQuery_allowsAllSafeTopicsAndBlocksOnlyAdultNudity() {
        listOf("spiderman", "dhoni", "one piece", "iron man", "bmw", "salman khan", "dark amoled").forEach { topic ->
            assertTrue("Expected safe topic allowed: $topic", WallpaperSfwGuard.isQueryAllowed(topic))
            val sanitized = WallpaperSfwGuard.sanitizeUserQuery(topic)
            assertFalse("Should not filter safe topic: $topic", sanitized.wasFiltered)
            assertTrue(sanitized.isAllowedSearch)
            assertEquals(topic, sanitized.cleanQuery)
        }

        val mixed = WallpaperSfwGuard.sanitizeUserQuery("spiderman nude 18+ bikini")
        assertTrue(mixed.wasFiltered)
        assertTrue(mixed.isAllowedSearch)
        assertEquals("spiderman", mixed.cleanQuery)

        listOf("nude", "nudity", "nsfw", "18+", "porn", "hentai", "xxx", "lingerie", "gore").forEach { bad ->
            assertFalse("Expected adult/nudity query blocked: $bad", WallpaperSfwGuard.isQueryAllowed(bad))
            val res = WallpaperSfwGuard.sanitizeUserQuery(bad)
            assertTrue(res.wasFiltered)
            assertFalse(res.isAllowedSearch)
            assertEquals("", res.cleanQuery)
        }
    }

    @Test
    fun wallhavenQueryAndUrl_locksSfw100AndAllowsAllSafeCategories() {
        val q = WallpaperSfwGuard.buildWallhavenQuery("one piece", WallpaperCategory.ANIME)
        WallpaperSfwGuard.WALLHAVEN_NEGATIVE_KEYWORDS.forEach { neg ->
            assertTrue("Missing -$neg in query: $q", q.contains("-$neg"))
        }
        assertFalse(q.contains("-anime"))
        assertFalse(q.contains("-girl"))
        assertFalse(q.contains("-woman"))

        val searchUrl = WallpaperApiProviders.buildWallhavenSearchUrl(
            qText = q,
            category = WallpaperCategory.ALL,
            feedMode = WallpaperFeedMode.TRENDING,
            page = 1,
            orientationFilter = WallpaperOrientationFilter.ALL,
            rawQueryBlank = false
        )
        assertTrue(searchUrl.contains("categories=111"))
        assertTrue(searchUrl.contains("purity=100"))
        assertTrue(searchUrl.contains("sorting=relevance"))
        assertFalse(searchUrl.contains("ratios=portrait"))
    }

    @Test
    fun wallhavenRateLimiter_capsAt45RequestsPer60Seconds() {
        var now = 1_000_000L
        val limiter = WallhavenRateLimiter(maxRequestsPerMinute = 45, windowMs = 60_000L) { now }
        repeat(45) { idx ->
            assertTrue("Request #$idx should acquire", limiter.tryAcquire())
        }
        assertFalse("46th request inside 60s must be throttled", limiter.tryAcquire())
        assertEquals(0, limiter.remainingInWindow())
        assertTrue(limiter.millisUntilNextSlot() > 0L)

        now += 61_000L
        assertTrue("Slot must replenish after 60s window expires", limiter.tryAcquire())
    }

    @Test
    fun metadataAndParsers_allowSfwAnimePeopleAndStrictlyBlockAdultOrMature() {
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Bikini Sunset", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "One Piece", purity = "sketchy"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "One Piece", purity = "nsfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Spiderman", matureFlag = true))
        assertTrue(WallpaperSfwGuard.isMetadataSafe(title = "One Piece Art", wallhavenCategory = "anime", purity = "sfw"))
        assertTrue(WallpaperSfwGuard.isMetadataSafe(title = "MS Dhoni", wallhavenCategory = "people", purity = "sfw"))
        assertTrue(WallpaperSfwGuard.isMetadataSafe(title = "Alpine Dawn", tagsOrDescription = "mountain,sky", purity = "sfw", wallhavenCategory = "general"))

        val whJson = """
            {"data":[
              {"id":"safe1","purity":"sfw","category":"anime","url":"https://wallhaven.cc/w/safe1","path":"https://w.wallhaven.cc/full/sa/safe1.jpg","dimension_x":1080,"dimension_y":1920,"file_type":"image/jpeg","thumbs":{"small":"https://th.wallhaven.cc/small/sa/safe1.jpg","large":"https://th.wallhaven.cc/lg/sa/safe1.jpg"},"colors":["#000000"]},
              {"id":"nsfw1","purity":"nsfw","category":"anime","url":"https://wallhaven.cc/w/nsfw1","path":"https://w.wallhaven.cc/full/ns/nsfw1.jpg","dimension_x":1080,"dimension_y":1920,"file_type":"image/jpeg","thumbs":{"small":"https://th.wallhaven.cc/small/ns/nsfw1.jpg"}}
            ]}
        """.trimIndent()
        val whItems = WallpaperParsingAndValidation.parseWallhavenSearchJson(
            rawJson = whJson,
            category = WallpaperCategory.ALL,
            feedMode = WallpaperFeedMode.TRENDING,
            queryTag = "one piece"
        )
        assertEquals(1, whItems.size)
        assertEquals("wh_safe1", whItems.first().id)
        assertTrue(whItems.first().tagsCsv.contains("one piece"))

        val ovJson = """
            {"results":[
              {"id":"ov1","title":"MS Dhoni Cricket","mature":false,"url":"https://example.com/dhoni.jpg","thumbnail":"https://example.com/dhoni_t.jpg","width":1200,"height":1600,"creator":"Fan","license":"by"},
              {"id":"ov2","title":"Mature Item","mature":true,"url":"https://example.com/bad.jpg","thumbnail":"https://example.com/bad_t.jpg","width":1200,"height":1600}
            ]}
        """.trimIndent()
        val ovItems = WallpaperParsingAndValidation.parseOpenverseSearchJson(ovJson, WallpaperCategory.SPORTS, WallpaperFeedMode.TRENDING, "dhoni")
        assertEquals(1, ovItems.size)
        assertEquals("ov_ov1", ovItems.first().id)

        val lxJson = """
            {"images":[
              {"id":"lx1","nsfw":false,"prompt":"Iron Man armor neon dark wallpaper","src":"https://example.com/iron.jpg","srcSmall":"https://example.com/iron_s.jpg","width":1024,"height":1536},
              {"id":"lx2","nsfw":true,"prompt":"Explicit content","src":"https://example.com/bad2.jpg","srcSmall":"https://example.com/bad2_s.jpg","width":1024,"height":1536}
            ]}
        """.trimIndent()
        val lxItems = WallpaperParsingAndValidation.parseLexicaSearchJson(lxJson, WallpaperCategory.SUPERHEROES, WallpaperFeedMode.TRENDING, "iron man")
        assertEquals(1, lxItems.size)
        assertEquals("lx_lx1", lxItems.first().id)

        val valid = WallpaperEntity(
            id = "wh_safe_1",
            sourceProvider = WallpaperSourceId.WALLHAVEN.name,
            title = "Spiderman Night",
            category = WallpaperCategory.SUPERHEROES.displayName,
            thumbUrl = "https://example.com/t.jpg",
            previewUrl = "https://example.com/p.jpg",
            fullUrl = "https://example.com/f.jpg"
        )
        assertTrue(WallpaperSfwGuard.isSafeWallpaper(valid))
        assertFalse(WallpaperSfwGuard.shouldPurgeCachedEntity(valid))
        assertTrue(WallpaperSfwGuard.shouldPurgeCachedEntity(valid, reportedIds = setOf("wh_safe_1")))
    }
}
