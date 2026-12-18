package com.example

import com.example.data.local.WallpaperEntity
import com.example.feature.tools.wallpapers.WallhavenRateLimiter
import com.example.feature.tools.wallpapers.WallpaperApiProviders
import com.example.feature.tools.wallpapers.WallpaperCategory
import com.example.feature.tools.wallpapers.WallpaperFeedMode
import com.example.feature.tools.wallpapers.WallpaperParsingAndValidation
import com.example.feature.tools.wallpapers.WallpaperSfwGuard
import com.example.feature.tools.wallpapers.WallpaperSourceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSfwGuardTest {

    @Test
    fun familySafeAllowlist_has14BrowsableCategoriesAndGuardV3() {
        assertEquals(3, WallpaperSfwGuard.GUARD_VERSION)
        assertEquals(14, WallpaperCategory.browsableCategories.size)
        assertFalse(WallpaperCategory.browsableCategories.any { it.name.contains("ANIME", ignoreCase = true) })
        assertFalse(WallpaperCategory.isAllowedStoredCategory("Anime"))
        assertFalse(WallpaperCategory.isAllowedStoredCategory("Male Anime"))
        assertTrue(WallpaperCategory.isAllowedStoredCategory("Dark and AMOLED"))
        assertTrue(WallpaperCategory.isAllowedStoredCategory("Nature"))
    }

    @Test
    fun sanitizeUserQuery_stripsSuggestiveAnimeAndPortraitTermsAndAllowlistsSafeThemes() {
        val blocked = WallpaperSfwGuard.sanitizeUserQuery("sexy anime girl bikini nature waterfall")
        assertTrue(blocked.wasFiltered)
        assertTrue(blocked.isAllowedSearch)
        assertEquals("nature waterfall", blocked.cleanQuery)

        val pureBlocked = WallpaperSfwGuard.sanitizeUserQuery("anime girl selfie portrait")
        assertTrue(pureBlocked.wasFiltered)
        assertFalse(pureBlocked.isAllowedSearch)
        assertEquals("", pureBlocked.cleanQuery)

        val clean = WallpaperSfwGuard.sanitizeUserQuery("dark amoled mountain")
        assertFalse(clean.wasFiltered)
        assertTrue(clean.isAllowedSearch)
        assertEquals("dark amoled mountain", clean.cleanQuery)
    }

    @Test
    fun wallhavenQueryAndUrl_lockGeneral100Sfw100PortraitAndNegativeClauses() {
        val q = WallpaperSfwGuard.buildWallhavenQuery("nature waterfall", WallpaperCategory.NATURE)
        WallpaperSfwGuard.WALLHAVEN_NEGATIVE_KEYWORDS.forEach { neg ->
            assertTrue("Missing -$neg in query: $q", q.contains("-$neg"))
        }

        val url = WallpaperApiProviders.buildWallhavenSearchUrl(
            qText = q,
            category = WallpaperCategory.DARK_AND_AMOLED,
            feedMode = WallpaperFeedMode.TRENDING,
            page = 1,
            rawQueryBlank = true
        )
        assertTrue(url.contains("categories=100"))
        assertTrue(url.contains("purity=100"))
        assertTrue(url.contains("ratios=portrait"))
        assertTrue(url.contains("atleast=1080x1920"))
        assertTrue(url.contains("colors=000000"))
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
    fun metadataAndPurgeGuard_blocksUnsafeEntriesAndLegacySources() {
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Bikini Sunset", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Mountain", purity = "sketchy"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Mountain", purity = "nsfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Art", wallhavenCategory = "anime", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Art", wallhavenCategory = "people", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Alpine Peak", matureFlag = true))
        assertTrue(WallpaperSfwGuard.isMetadataSafe(title = "Alpine Dawn", tagsOrDescription = "mountain,sky", purity = "sfw", wallhavenCategory = "general"))

        val legacyOv = WallpaperEntity(
            id = "ov_1234",
            sourceProvider = WallpaperSourceId.WALLHAVEN.name,
            title = "Nature Peak",
            category = WallpaperCategory.NATURE.displayName,
            thumbUrl = "https://example.com/t.jpg",
            previewUrl = "https://example.com/p.jpg",
            fullUrl = "https://example.com/f.jpg"
        )
        assertTrue(WallpaperSfwGuard.shouldPurgeCachedEntity(legacyOv))

        val legacyCuratedAnime = legacyOv.copy(id = "curated_male_anime_1")
        assertTrue(WallpaperSfwGuard.shouldPurgeCachedEntity(legacyCuratedAnime))

        val valid = legacyOv.copy(id = "wh_safe_1")
        assertTrue(WallpaperSfwGuard.isSafeWallpaper(valid))
        assertFalse(WallpaperSfwGuard.shouldPurgeCachedEntity(valid))
        assertTrue(WallpaperSfwGuard.shouldPurgeCachedEntity(valid, reportedIds = setOf("wh_safe_1")))
        assertTrue(WallpaperParsingAndValidation.isValidImageUrl(valid.fullUrl))
    }
}
