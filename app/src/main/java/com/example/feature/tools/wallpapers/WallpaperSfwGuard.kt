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
 * Child-Safe Adult/Nudity Guard for Wallpaper Studio (GUARD_VERSION = 4).
 * - Strictly blocks ONLY nudity, 18+, adult, pornography, hentai, ecchi, bikini/lingerie, and gore
 * - Allows ALL safe Zedge-style topics: superheroes (Spiderman, Iron Man), anime (One Piece),
 *   sports/athletes (Dhoni), celebrities/actors (Salman Khan), cars (BMW), gaming, nature, AMOLED, etc.
 */
object WallpaperSfwGuard {

    const val GUARD_VERSION = 4

    const val FILTER_APPLIED_NOTICE = "18+ & nudity terms were removed to keep wallpapers child-safe."
    const val UNSUPPORTED_SEARCH_NOTICE = "18+ and adult searches are blocked for child safety. Try Spiderman, One Piece, Dhoni, BMW, or Nature."

    /**
     * Strict adult/nudity negative exclusion keywords appended to Wallhaven searches.
     * Does NOT exclude anime, superheroes, people, or athletes so all safe topics work.
     */
    val WALLHAVEN_NEGATIVE_KEYWORDS = listOf(
        "nsfw", "nude", "nudity", "hentai", "ecchi", "porn", "xxx", "bikini", "lingerie"
    )

    val STRICT_NEGATIVE_KEYWORDS = (
        WALLHAVEN_NEGATIVE_KEYWORDS + listOf(
            "naked", "pornography", "erotic", "erotica", "fetish", "sex", "sexy",
            "swimsuit", "swimsuits", "swimwear", "underwear", "undergarment",
            "undergarments", "panties", "panty", "bra", "braless", "topless",
            "boob", "boobs", "breast", "breasts", "cleavage", "tits", "ass",
            "booty", "oppai", "ahegao", "lewd", "boudoir", "seductive", "pinup",
            "pin-up", "onlyfans", "playboy", "strip", "stripper", "bdsm",
            "adult", "r18", "r-18", "nsfl", "gore", "snuff", "rule34", "r34",
            "doujin", "yuri", "yaoi", "suggestive", "sketchy", "scant",
            "scantily", "thong", "corset", "thighhigh", "thigh-high", "upskirt",
            "cameltoe", "milf", "cum", "dick", "cock", "pussy", "vagina",
            "penis", "nipple", "nipples", "areola", "genital", "genitals",
            "intercourse", "orgasm", "horny", "slut", "whore", "escort",
            "incest", "loli", "shota", "chaturbate", "pornhub", "xvideos",
            "xnxx", "brazzers", "nudes", "bikinis", "lingeries", "waifu",
            "waifus", "schoolgirl", "catgirl", "bunnygirl"
        )
    ).distinct()

    val WALLHAVEN_NEGATIVE_CLAUSE: String =
        WALLHAVEN_NEGATIVE_KEYWORDS.joinToString(" ") { "-$it" }

    val STRICT_NEGATIVE_QUERY_CLAUSE: String =
        STRICT_NEGATIVE_KEYWORDS.joinToString(" ") { "-$it" }

    /**
     * Popular Zedge-style child-safe trending search chips shown in Search.
     */
    val CURATED_TRENDING_TAGS: List<String> = listOf(
        "Spiderman",
        "One Piece",
        "Iron Man",
        "Dhoni",
        "BMW",
        "Dark AMOLED",
        "Nature",
        "Space",
        "Minimal",
        "Mountains"
    )

    private val extraBlockedPatterns = listOf(
        "18+",
        "18 plus",
        "r-18",
        "nsfw",
        "masturbat\\w*",
        "prostitut\\w*",
        "strip\\s*club",
        "nude\\s*art",
        "softcore",
        "hardcore",
        "hentai\\w*",
        "furry\\s*nsfw",
        "bondage",
        "handjob",
        "blowjob",
        "anal\\s*sex"
    )

    private val blockedWordRegex: Regex = Regex(
        "(?:\\b(?:${STRICT_NEGATIVE_KEYWORDS.joinToString("|") { Regex.escape(it) }})\\b|(?<!\\w)18\\+|\\b(?:${extraBlockedPatterns.joinToString("|")})\\b)",
        RegexOption.IGNORE_CASE
    )

    private val allowedSourceNames: Set<String> = WallpaperSourceId.entries.map { it.name }.toSet()

    fun containsBlockedTerms(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return blockedWordRegex.containsMatchIn(text)
    }

    /**
     * Allows ANY safe non-empty query that does not contain 18+, nudity, or explicit terms.
     */
    fun isQueryAllowed(rawQuery: String): Boolean {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return false
        if (containsBlockedTerms(trimmed)) return false
        return trimmed.any { it.isLetterOrDigit() }
    }

    /**
     * Strips ONLY blocked 18+/nudity/explicit words while preserving all safe queries
     * such as Spiderman, Dhoni, One Piece, Iron Man, BMW, Salman Khan, Nature, etc.
     */
    fun sanitizeUserQuery(rawQuery: String): SanitizedQueryResult {
        val blockedMatches = blockedWordRegex.findAll(rawQuery).map { it.value }.toList()
        val clean = rawQuery
            .replace(blockedWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val hasSafeContent = clean.any { it.isLetterOrDigit() }
        return SanitizedQueryResult(
            cleanQuery = if (hasSafeContent) clean else "",
            wasFiltered = blockedMatches.isNotEmpty(),
            removedTerms = blockedMatches,
            isAllowedSearch = hasSafeContent
        )
    }

    /**
     * Builds Wallhaven search query with strict adult/nudity negative exclusions only.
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
     * Builds a safe search query for general image APIs.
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
     * Strict client-side child-safety filter applied to every incoming metadata payload before display.
     * Allows Wallhaven General, Anime, and People categories ONLY when purity == "sfw".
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
        if (!wallhavenCategory.isNullOrBlank()) {
            val catLower = wallhavenCategory.trim().lowercase(Locale.ROOT)
            if (catLower !in ALLOWED_WALLHAVEN_CATEGORIES) {
                return false
            }
        }

        val combined = listOfNotNull(title, tagsOrDescription, author, url)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (containsBlockedTerms(combined)) return false

        return true
    }

    private val ALLOWED_WALLHAVEN_CATEGORIES = setOf("general", "anime", "people")

    /**
     * Validates a [WallpaperEntity] against allowed sources, allowed categories, and strict 18+/nudity terms.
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
     * Determines whether a cached Room/JSON entry should be purged due to user report or adult/nudity filter.
     */
    fun shouldPurgeCachedEntity(entity: WallpaperEntity, reportedIds: Set<String> = emptySet()): Boolean {
        if (entity.id in reportedIds) return true
        if (!isSafeWallpaper(entity)) return true
        return false
    }
}
