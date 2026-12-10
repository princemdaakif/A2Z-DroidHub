package com.example

import com.example.data.local.WallpaperEntity
import com.example.feature.tools.wallpapers.WallpaperApiProviders
import com.example.feature.tools.wallpapers.WallpaperCategory
import com.example.feature.tools.wallpapers.WallpaperFeedMode
import com.example.feature.tools.wallpapers.WallpaperParsingAndValidation
import com.example.feature.tools.wallpapers.WallpaperSfwGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperSfwGuardTest {

    @Test
    fun sanitizeUserQuery_stripsSuggestiveTermsAndKeepsSafeKeywords() {
        val blocked = WallpaperSfwGuard.sanitizeUserQuery("sexy anime girl bikini wallpaper")
        assertTrue(blocked.wasFiltered)
        assertEquals("anime wallpaper", blocked.cleanQuery)
        assertTrue(blocked.isAnimeQuery)

        val partial = WallpaperSfwGuard.sanitizeUserQuery("hot neon cyberpunk waifu")
        assertTrue(partial.wasFiltered)
        assertEquals("neon cyberpunk", partial.cleanQuery)

        val clean = WallpaperSfwGuard.sanitizeUserQuery("amoled supercar night")
        assertFalse(clean.wasFiltered)
        assertEquals("amoled supercar night", clean.cleanQuery)
        assertFalse(clean.isAnimeQuery)
    }

    @Test
    fun maleAnimeCategoryAndTrendingTags_areStrictlyMaleFocused() {
        val anime = WallpaperCategory.ANIME
        assertEquals("Male Anime", anime.displayName)
        assertEquals("Male Anime", anime.fullTitle)
        assertEquals("High-quality, heroic & stylish male anime characters", anime.subtitle)
        assertEquals("010", anime.wallhavenCategories)

        assertEquals(
            listOf(
                "AMOLED Male Anime",
                "Anime Boy",
                "Anime Warrior",
                "Cyberpunk Anime Boy",
                "Fantasy Anime Guy",
                "Minimalist Anime Boy"
            ),
            WallpaperParsingAndValidation.TRENDING_SEARCH_KEYWORDS
        )
    }

    @Test
    fun wallhavenQueryAndUrl_alwaysLockPurity100AndExcludeNegativeKeywords() {
        val animeQuery = WallpaperSfwGuard.buildWallhavenQuery("cyberpunk", WallpaperCategory.ANIME)
        assertTrue(animeQuery.contains("+anime"))
        assertTrue(animeQuery.contains("+boy"))
        assertTrue(animeQuery.contains("+guy"))
        assertTrue(animeQuery.contains("+male"))
        assertTrue(animeQuery.contains("+man"))
        assertTrue(animeQuery.contains("+warrior"))
        assertTrue(animeQuery.contains("+\"cool boy\""))

        WallpaperSfwGuard.STRICT_NEGATIVE_KEYWORDS.forEach { neg ->
            assertTrue("Missing negative keyword -$neg in query: $animeQuery", animeQuery.contains("-$neg"))
        }

        val animeUrl = WallpaperApiProviders.buildWallhavenSearchUrl(
            qText = animeQuery,
            category = WallpaperCategory.ANIME,
            feedMode = WallpaperFeedMode.TRENDING,
            page = 1
        )
        assertTrue(animeUrl.contains("purity=100"))
        assertTrue(animeUrl.contains("categories=010"))

        val generalQuery = WallpaperSfwGuard.buildWallhavenQuery("dark amoled", WallpaperCategory.AMOLED)
        assertTrue(generalQuery.contains("-girl"))
        assertTrue(generalQuery.contains("-nsfw"))

        val generalUrl = WallpaperApiProviders.buildWallhavenSearchUrl(
            qText = generalQuery,
            category = WallpaperCategory.AMOLED,
            feedMode = WallpaperFeedMode.TRENDING,
            page = 1
        )
        assertTrue(generalUrl.contains("purity=100"))
        assertTrue(generalUrl.contains("categories=100"))

        // Searching anime from All tab must still lock Wallhaven to 010 + male anime terms
        val allTabAnimeQuery = WallpaperSfwGuard.buildWallhavenQuery("anime", WallpaperCategory.ALL)
        val allTabAnimeUrl = WallpaperApiProviders.buildWallhavenSearchUrl(
            qText = allTabAnimeQuery,
            category = WallpaperCategory.ALL,
            feedMode = WallpaperFeedMode.TRENDING,
            page = 1
        )
        assertTrue(allTabAnimeUrl.contains("purity=100"))
        assertTrue(allTabAnimeUrl.contains("categories=010"))
    }

    @Test
    fun metadataAndEntityGuard_blocksSuggestiveAndNonMaleAnimeContent() {
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Bikini Sunset", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Dark Neon", purity = "sketchy"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Dark Neon", purity = "nsfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Portrait", wallhavenCategory = "people", purity = "sfw"))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Art", tagsOrDescription = "waifu lingerie", matureFlag = false))
        assertFalse(WallpaperSfwGuard.isMetadataSafe(title = "Art", matureFlag = true))
        assertTrue(WallpaperSfwGuard.isMetadataSafe(title = "Cyberpunk Samurai", tagsOrDescription = "warrior dark neon", purity = "sfw", wallhavenCategory = "anime"))

        val unsafeAnime = WallpaperEntity(
            id = "test_unsafe_anime",
            sourceProvider = "WALLHAVEN",
            title = "Anime Princess Portrait",
            category = WallpaperCategory.ANIME.displayName,
            tagsCsv = "anime,shoujo",
            thumbUrl = "https://example.com/a.jpg",
            previewUrl = "https://example.com/a.jpg",
            fullUrl = "https://example.com/a_full.jpg"
        )
        assertFalse(WallpaperSfwGuard.isSafeWallpaper(unsafeAnime))

        val legacyAnime = WallpaperEntity(
            id = "test_legacy_anime",
            sourceProvider = "WALLHAVEN",
            title = "Dark Warrior",
            category = "Anime",
            tagsCsv = "warrior",
            thumbUrl = "https://example.com/b.jpg",
            previewUrl = "https://example.com/b.jpg",
            fullUrl = "https://example.com/b_full.jpg"
        )
        assertTrue(WallpaperSfwGuard.shouldPurgeCachedEntity(legacyAnime))

        val curated = WallpaperSfwGuard.curatedMaleAnimeWallpapers("com.deviceinfo.yfrxwb")
        assertEquals(3, curated.size)
        assertTrue(curated.all { WallpaperSfwGuard.isSafeWallpaper(it) })
        assertTrue(curated.all { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) })
        assertTrue(curated.all { WallpaperParsingAndValidation.isValidImageUrl(it.fullUrl) })
    }
}
