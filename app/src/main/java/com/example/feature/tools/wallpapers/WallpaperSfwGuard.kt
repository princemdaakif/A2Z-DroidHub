package com.example.feature.tools.wallpapers

import com.example.data.local.WallpaperEntity
import java.util.Locale

data class SanitizedQueryResult(
    val cleanQuery: String,
    val wasFiltered: Boolean,
    val removedTerms: List<String> = emptyList(),
    val isAllowedSearch: Boolean = true
)

/**
 * Always-on Family-Safe Content Guard for Wallpaper Studio (GUARD_VERSION = 3).
 * - Enforces strict allowlist categories (14 family-safe categories only)
 * - Strips/blocks adult, suggestive, anime, and people/portrait terms across queries & metadata
 * - Ensures all legacy unsafe/anime/Openverse Room rows and disk caches are purged on upgrade
 */
object WallpaperSfwGuard {

    const val GUARD_VERSION = 3

    const val FILTER_APPLIED_NOTICE = "Sources are filtered for family-safe scenic & art wallpapers."
    const val UNSUPPORTED_SEARCH_NOTICE = "Try a family-safe theme like Nature, Mountains, Space, Flowers, Minimal, or Dark AMOLED."

    /**
     * Exact negative exclusion keywords appended to Wallhaven and general search queries.
     */
    val WALLHAVEN_NEGATIVE_KEYWORDS = listOf(
        "girl", "woman", "women", "anime", "manga", "hentai", "nsfw", "nude"
    )

    val STRICT_NEGATIVE_KEYWORDS = (
        WALLHAVEN_NEGATIVE_KEYWORDS + listOf(
            "female", "waifu", "bikini", "swimsuit", "lingerie", "underwear",
            "undergarment", "thigh", "stocking", "sexy", "sketchy", "ecchi",
            "nudity", "naked", "lewd", "scant", "suggestive", "panties",
            "breast", "cleavage", "glamour", "hot", "cosplay", "portrait",
            "people", "person", "selfie", "model", "fashion"
        )
    ).distinct()

    val WALLHAVEN_NEGATIVE_CLAUSE: String =
        WALLHAVEN_NEGATIVE_KEYWORDS.joinToString(" ") { "-$it" }

    val STRICT_NEGATIVE_QUERY_CLAUSE: String =
        STRICT_NEGATIVE_KEYWORDS.joinToString(" ") { "-$it" }

    /**
     * Safe curated trending search chips shown in Discover & Search (strictly allowlisted).
     */
    val CURATED_TRENDING_TAGS: List<String> = listOf(
        "Mountains",
        "Dark and AMOLED",
        "Space",
        "Ocean and Beaches",
        "Forests",
        "Minimal",
        "Flowers",
        "Animals and Wildlife"
    )

    /**
     * Allowlist of safe descriptive tokens/themes for user search input.
     */
    val ALLOWED_SEARCH_THEMES: Set<String> = setOf(
        "nature", "mountain", "mountains", "alps", "peak", "peaks", "valley", "canyon", "cliff",
        "ocean", "oceans", "beach", "beaches", "sea", "coast", "wave", "waves", "island", "lagoon",
        "forest", "forests", "woods", "pine", "trees", "jungle", "moss", "autumn", "mist",
        "sky", "clouds", "sunset", "sunrise", "aurora", "northern", "lights", "twilight", "rainbow",
        "space", "galaxy", "nebula", "cosmos", "stars", "starry", "earth", "moon", "mars", "planet", "planets", "milky", "way",
        "city", "cities", "architecture", "building", "buildings", "bridge", "skyline", "tower", "street", "urban", "modern",
        "animal", "animals", "wildlife", "bird", "birds", "eagle", "lion", "tiger", "wolf", "fox", "deer", "owl", "whale", "butterfly",
        "flower", "flowers", "floral", "rose", "lotus", "cherry", "blossom", "botanical", "garden", "leaf", "leaves", "plant",
        "abstract", "gradient", "gradients", "fluid", "waves", "geometry", "geometric", "texture", "glass", "3d", "render", "pattern",
        "minimal", "minimalist", "minimalism", "clean", "simple", "monochrome", "line", "zen",
        "technology", "tech", "circuit", "hardware", "code", "server", "macro", "chip", "matrix", "futuristic",
        "dark", "amoled", "oled", "black", "night", "shadow", "midnight", "obsidian", "slate",
        "color", "colors", "colour", "colorful", "blue", "emerald", "green", "cyan", "indigo", "amber", "gold", "violet", "teal", "orange", "red",
        "lake", "river", "waterfall", "snow", "winter", "desert", "glacier", "volcano", "rain", "fog", "landscape", "scenic", "wallpaper", "4k", "hd"
    )

    private val extraBlockedTerms = listOf(
        "girls", "females", "women", "waifus", "bikinis", "swimsuits", "swimwear",
        "lingeries", "undergarments", "thighs", "thighhigh", "thigh-high", "stockings",
        "nudes", "breasts", "boob", "boobs", "tits", "ass", "booty", "oppai",
        "ahegao", "yuri", "yaoi", "pinup", "pin-up", "erotic", "erotica",
        "fetish", "boudoir", "seductive", "topless", "braless", "bra", "panty",
        "corset", "scantily", "glamor", "babe", "babes", "lady", "ladies",
        "bishoujo", "shoujo", "shonen", "shounen", "otaku", "schoolgirl",
        "catgirl", "bunnygirl", "maid", "bikini", "nudity", "porn", "xxx",
        "adult", "18+", "nsfl", "gore", "blood", "weapon", "gun", "cars",
        "supercar", "babe", "model", "models", "actress", "actor", "man",
        "men", "boy", "boys", "guy", "guys", "human", "humans", "face", "faces",
        "portraits", "selfies", "couple", "couples", "wedding", "bride", "kiss"
    )

    private val allBlockedTokens: List<String> =
        (STRICT_NEGATIVE_KEYWORDS + extraBlockedTerms).distinct()

    private val blockedWordRegex: Regex = Regex(
        "\\b(${allBlockedTokens.joinToString("|") { Regex.escape(it) }})\\b",
        RegexOption.IGNORE_CASE
    )

    private val allowedSourceNames: Set<String> = WallpaperSourceId.entries.map { it.name }.toSet()

    fun containsBlockedTerms(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return blockedWordRegex.containsMatchIn(text)
    }

    /**
     * Checks whether a user search query matches the family-safe allowlist (every word either
     * matches an allowed scenic/abstract/nature/color term or is a safe category name) with zero blocked tokens.
     */
    fun isQueryAllowed(rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return false
        if (containsBlockedTerms(trimmed)) return false
        val tokens = trimmed.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return false
        return tokens.all { it in ALLOWED_SEARCH_THEMES }
    }

    /**
     * Enforces allowlist + strips blocked keywords from search queries.
     */
    fun sanitizeUserQuery(rawQuery: String): SanitizedQueryResult {
        val blockedMatches = blockedWordRegex.findAll(rawQuery).map { it.value }.toList()
        val words = rawQuery
            .replace(blockedWordRegex, " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val allowedWords = words.filter { token ->
            val norm = token.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            norm in ALLOWED_SEARCH_THEMES
        }
        val droppedNonAllowlisted = words.size != allowedWords.size
        val clean = allowedWords.joinToString(" ").trim()
        return SanitizedQueryResult(
            cleanQuery = clean,
            wasFiltered = blockedMatches.isNotEmpty() || droppedNonAllowlisted,
            removedTerms = blockedMatches,
            isAllowedSearch = clean.isNotBlank()
        )
    }

    /**
     * Builds Wallhaven search query with strict `-girl -woman -women -anime -manga -hentai -nsfw -nude`.
     */
    fun buildWallhavenQuery(rawQuery: String, category: WallpaperCategory): String {
        val sanitized = sanitizeUserQuery(rawQuery)
        val base = sanitized.cleanQuery.ifBlank { category.wallhavenQuery }
        return if (base.isBlank()) {
            WALLHAVEN_NEGATIVE_CLAUSE
        } else {
            "$base $WALLHAVEN_NEGATIVE_CLAUSE"
        }.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Builds a safe search query for general image APIs without people/anime/NSFW noise.
     */
    fun buildGeneralApiSearchQuery(
        rawQuery: String,
        category: WallpaperCategory,
        includeNegativeFlags: Boolean = false
    ): String {
        val sanitized = sanitizeUserQuery(rawQuery)
        val base = sanitized.cleanQuery.ifBlank { category.searchQuery }
        return if (includeNegativeFlags) {
            "$base $WALLHAVEN_NEGATIVE_CLAUSE".replace(Regex("\\s+"), " ").trim()
        } else {
            base.replace(Regex("\\s+"), " ").trim()
        }
    }

    /**
     * Strict client-side filter applied to every incoming metadata payload before caching or display.
     */
    fun isMetadataSafe(
        title: String? = null,
        tagsOrDescription: String? = null,
        author: String? = null,
        url: String? = null,
        purity: String? = null,
        wallhavenCategory: String? = null,
        matureFlag: Boolean = false
    ): Boolean {
        if (matureFlag) return false
        if (!purity.isNullOrBlank() && !purity.equals("sfw", ignoreCase = true)) return false
        if (!wallhavenCategory.isNullOrBlank() && !wallhavenCategory.equals("general", ignoreCase = true)) {
            return false
        }

        val combined = listOfNotNull(title, tagsOrDescription, author, url)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (containsBlockedTerms(combined)) return false

        return true
    }

    /**
     * Validates a [WallpaperEntity] against allowed sources, allowed categories, and blocked terms.
     */
    fun isSafeWallpaper(entity: WallpaperEntity): Boolean {
        if (entity.sourceProvider !in allowedSourceNames) return false
        if (!WallpaperCategory.isAllowedStoredCategory(entity.category)) return false

        val combined = listOf(
            entity.title,
            entity.tagsCsv,
            entity.author,
            entity.category,
            entity.sourcePageUrl,
            entity.thumbUrl,
            entity.previewUrl,
            entity.fullUrl
        ).joinToString(" ")

        return !containsBlockedTerms(combined)
    }

    /**
     * Determines whether a cached Room/JSON entry should be purged on upgrade (`GUARD_VERSION = 3`)
     * or due to user report / disallowlisted category or source.
     */
    fun shouldPurgeCachedEntity(entity: WallpaperEntity, reportedIds: Set<String> = emptySet()): Boolean {
        if (entity.id in reportedIds) return true
        if (entity.id.startsWith("curated_male_anime", ignoreCase = true)) return true
        if (entity.id.startsWith("ov_", ignoreCase = true)) return true
        if (!isSafeWallpaper(entity)) return true
        return false
    }
}
