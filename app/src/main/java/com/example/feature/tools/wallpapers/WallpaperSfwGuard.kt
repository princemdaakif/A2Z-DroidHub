package com.example.feature.tools.wallpapers

import com.example.data.local.WallpaperEntity
import java.util.Locale

data class SanitizedQueryResult(
    val cleanQuery: String,
    val wasFiltered: Boolean,
    val removedTerms: List<String> = emptyList(),
    val isAnimeQuery: Boolean = false
)

/**
 * 100% SFW Content Curation Guard & Male-Anime-Only Enforcer for Wallpaper Studio.
 * Permanently locks out suggestive, revealing, or NSFW imagery across URL parameters,
 * user searches, API JSON payloads, Room cache, and curated category artwork.
 */
object WallpaperSfwGuard {

    const val GUARD_VERSION = 2

    const val FILTER_APPLIED_NOTICE = "Filters applied for safe, family-friendly results."

    /**
     * Exact negative exclusion keywords appended to image search queries.
     */
    val STRICT_NEGATIVE_KEYWORDS = listOf(
        "girl", "female", "woman", "waifu", "bikini", "swimsuit",
        "lingerie", "underwear", "undergarment", "thigh", "stocking",
        "sexy", "nsfw", "sketchy", "ecchi", "nudity", "naked", "lewd",
        "scant", "suggestive", "panties", "breast", "cleavage",
        "glamour", "hot", "nude"
    )

    val STRICT_NEGATIVE_QUERY_CLAUSE: String =
        STRICT_NEGATIVE_KEYWORDS.joinToString(" ") { "-$it" }

    /**
     * Mandatory Wallhaven query injection when "Male Anime" is selected or anime is searched.
     */
    const val MALE_ANIME_WALLHAVEN_QUERY: String =
        "+anime +boy +guy +male +man +warrior +\"cool boy\" -girl -female -woman -waifu -bikini -sexy -ecchi -nudity"

    /**
     * Full Wallhaven Male Anime query including all strict negative exclusions.
     */
    val MALE_ANIME_WALLHAVEN_FULL_QUERY: String =
        "+anime +boy +guy +male +man +warrior +\"cool boy\" $STRICT_NEGATIVE_QUERY_CLAUSE"

    /**
     * Curated Male Anime fallback queries (used if strict AND-all-terms returns empty on Wallhaven)
     * — always demands `+anime` + a male subject and always includes all negative exclusions.
     */
    val MALE_ANIME_FALLBACK_QUERIES: List<String> = listOf(
        "+anime +boy $STRICT_NEGATIVE_QUERY_CLAUSE",
        "+anime +warrior +male $STRICT_NEGATIVE_QUERY_CLAUSE",
        "+anime +man $STRICT_NEGATIVE_QUERY_CLAUSE",
        "+anime +guy $STRICT_NEGATIVE_QUERY_CLAUSE"
    )

    /**
     * Curated male-focused trending search tags shown in Discover & Search.
     */
    val CURATED_TRENDING_TAGS: List<String> = listOf(
        "AMOLED Male Anime",
        "Anime Boy",
        "Anime Warrior",
        "Cyberpunk Anime Boy",
        "Fantasy Anime Guy",
        "Minimalist Anime Boy"
    )

    private val extraBlockedTerms = listOf(
        "girls", "females", "women", "waifus", "bikinis", "swimsuits", "swimwear",
        "lingeries", "undergarments", "thighs", "thighhigh", "thigh-high", "stockings",
        "nudes", "breasts", "boob", "boobs", "tits", "ass", "booty", "hentai",
        "oppai", "ahegao", "yuri", "yaoi", "pinup", "pin-up", "erotic", "erotica",
        "fetish", "boudoir", "seductive", "topless", "braless", "bra", "panty",
        "corset", "scantily", "glamor", "babe", "babes", "lady", "ladies",
        "bishoujo", "shoujo", "schoolgirl", "catgirl", "bunnygirl", "maid"
    )

    private val allBlockedTokens: List<String> =
        (STRICT_NEGATIVE_KEYWORDS + extraBlockedTerms).distinct()

    private val blockedWordRegex: Regex = Regex(
        "\\b(${allBlockedTokens.joinToString("|") { Regex.escape(it) }})\\b",
        RegexOption.IGNORE_CASE
    )

    private val animeIntentRegex: Regex = Regex(
        "\\b(anime|manga|otaku|shonen|shounen|samurai|ninja|cyberpunk)\\b",
        RegexOption.IGNORE_CASE
    )

    private val maleIntentRegex: Regex = Regex(
        "\\b(boy|boys|guy|guys|male|man|men|warrior|knight|samurai|hero|prince|king|guy)\\b",
        RegexOption.IGNORE_CASE
    )

    private val femaleOrSuggestiveAnimeRegex: Regex = Regex(
        "\\b(girl|girls|female|females|woman|women|waifu|waifus|shoujo|bishoujo|princess|queen|goddess|maid|schoolgirl|magical\\s+girl|heroine|lady|ladies|wife|bride|sister|daughter|mother)\\b",
        RegexOption.IGNORE_CASE
    )

    fun containsBlockedTerms(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        return blockedWordRegex.containsMatchIn(text)
    }

    /**
     * Strips suggestive/blocked keywords from user search input and flags when filtering occurred.
     */
    fun sanitizeUserQuery(rawQuery: String): SanitizedQueryResult {
        val matches = blockedWordRegex.findAll(rawQuery).map { it.value }.toList()
        val stripped = rawQuery
            .replace(blockedWordRegex, " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val hasAnime = Regex("\\b(anime|manga|otaku|shonen|shounen)\\b", RegexOption.IGNORE_CASE)
            .containsMatchIn(stripped)
        return SanitizedQueryResult(
            cleanQuery = stripped,
            wasFiltered = matches.isNotEmpty(),
            removedTerms = matches,
            isAnimeQuery = hasAnime
        )
    }

    /**
     * Ensures safe API query construction for Wallhaven (`purity=100` enforced separately).
     * Never allows blank or unmoderated queries in Male Anime tier, and always appends negative exclusions.
     */
    fun buildWallhavenQuery(rawQuery: String, category: WallpaperCategory): String {
        val sanitized = sanitizeUserQuery(rawQuery)
        val clean = sanitized.cleanQuery

        if (category == WallpaperCategory.ANIME || sanitized.isAnimeQuery) {
            val extraTerms = clean
                .split(Regex("\\s+"))
                .filter {
                    it.isNotBlank() &&
                        !it.equals("anime", ignoreCase = true) &&
                        !it.equals("male", ignoreCase = true) &&
                        !it.equals("boy", ignoreCase = true) &&
                        !it.equals("guy", ignoreCase = true) &&
                        !it.equals("man", ignoreCase = true) &&
                        !it.equals("warrior", ignoreCase = true) &&
                        !containsBlockedTerms(it)
                }
                .distinct()
                .take(4)
                .joinToString(" ") { "+${it.replace("\"", "")}" }

            return if (extraTerms.isBlank()) {
                MALE_ANIME_WALLHAVEN_FULL_QUERY
            } else {
                "$MALE_ANIME_WALLHAVEN_QUERY $extraTerms $STRICT_NEGATIVE_QUERY_CLAUSE"
            }.replace(Regex("\\s+"), " ").trim()
        }

        val base = clean.ifBlank { category.wallhavenQuery }
        return if (base.isBlank()) {
            STRICT_NEGATIVE_QUERY_CLAUSE
        } else {
            "$base $STRICT_NEGATIVE_QUERY_CLAUSE"
        }.replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Builds a safe search query for Openverse / Wikimedia / general image APIs with negative keywords.
     */
    fun buildGeneralApiSearchQuery(
        rawQuery: String,
        category: WallpaperCategory,
        includeNegativeFlags: Boolean = true
    ): String {
        val sanitized = sanitizeUserQuery(rawQuery)
        val clean = sanitized.cleanQuery
        val base = when {
            category == WallpaperCategory.ANIME || sanitized.isAnimeQuery -> {
                val suffix = clean.takeIf { it.isNotBlank() } ?: "anime boy warrior male"
                if (maleIntentRegex.containsMatchIn(suffix)) {
                    "$suffix male anime character"
                } else {
                    "$suffix anime boy male guy warrior"
                }
            }
            clean.isNotBlank() -> clean
            else -> category.searchQuery
        }
        return if (includeNegativeFlags) {
            "$base $STRICT_NEGATIVE_QUERY_CLAUSE".replace(Regex("\\s+"), " ").trim()
        } else {
            base.replace(Regex("\\s+"), " ").trim()
        }
    }

    /**
     * Strict client-side filter applied to every incoming metadata field before creating or caching a WallpaperEntity.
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
        if (!wallhavenCategory.isNullOrBlank() && wallhavenCategory.equals("people", ignoreCase = true)) return false

        val combined = listOfNotNull(title, tagsOrDescription, author, url)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (containsBlockedTerms(combined)) return false

        return true
    }

    /**
     * Strict client-side validation on any [WallpaperEntity] prior to DB upsert, JSON cache, or UI display.
     */
    fun isSafeWallpaper(entity: WallpaperEntity): Boolean {
        val combined = listOf(
            entity.title,
            entity.tagsCsv,
            entity.author,
            entity.category,
            entity.sourcePageUrl
        ).joinToString(" ")

        if (containsBlockedTerms(combined)) return false

        val isAnimeCat = entity.category.equals(WallpaperCategory.ANIME.displayName, ignoreCase = true) ||
            entity.category.equals("Anime", ignoreCase = true)
        if (isAnimeCat && !isSafeMaleAnimeMetadata(combined)) {
            return false
        }
        return true
    }

    /**
     * Verifies an anime-classified item contains zero feminine/suggestive cues and maintains male-anime alignment.
     */
    fun isSafeMaleAnimeMetadata(text: String): Boolean {
        if (containsBlockedTerms(text)) return false
        if (femaleOrSuggestiveAnimeRegex.containsMatchIn(text)) return false
        return true
    }

    /**
     * Ensures stale/legacy uncurated "Anime" entries or unsafe cached entries are purged on upgrade.
     */
    fun shouldPurgeCachedEntity(entity: WallpaperEntity): Boolean {
        if (entity.category.equals("Anime", ignoreCase = true)) return true
        return !isSafeWallpaper(entity)
    }

    fun bundledDrawableUri(packageName: String, drawableName: String): String =
        "android.resource://$packageName/drawable/$drawableName"

    /**
     * Guaranteed 100% SFW, high-contrast portrait Male Anime showcase wallpapers bundled locally
     * so Male Anime & Discover grids render fast and safely even before remote APIs respond.
     */
    fun curatedMaleAnimeWallpapers(packageName: String, nowMs: Long = System.currentTimeMillis()): List<WallpaperEntity> {
        val cyberUrl = bundledDrawableUri(packageName, "img_male_anime_cyber_boy")
        val warriorUrl = bundledDrawableUri(packageName, "img_male_anime_warrior")
        val casualUrl = bundledDrawableUri(packageName, "img_male_anime_casual")

        return listOf(
            WallpaperEntity(
                id = "curated_male_anime_cyber_boy",
                sourceProvider = WallpaperSourceId.WALLHAVEN.name,
                title = "Cyberpunk Headphones Boy",
                author = "A2Z Curated Studio",
                sourcePageUrl = "",
                licenseName = "Curated SFW Asset",
                licenseUrl = "",
                category = WallpaperCategory.ANIME.displayName,
                tagsCsv = "male anime,anime boy,cyberpunk anime boy,headphones,cool boy,amoled male anime,sfw,hex:#0B0C10,hex:#38BDF8,hex:#6366F1",
                dominantColorHex = "#0B0C10",
                thumbUrl = cyberUrl,
                previewUrl = cyberUrl,
                fullUrl = cyberUrl,
                width = 2160,
                height = 3840,
                mimeType = "image/jpeg",
                qualityTier = "UHD_4K",
                feedTag = WallpaperFeedMode.TRENDING.name,
                popularityScore = 9900L,
                isDailyNew = true,
                isTrending = true,
                isLatest = true,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            ),
            WallpaperEntity(
                id = "curated_male_anime_warrior",
                sourceProvider = WallpaperSourceId.WALLHAVEN.name,
                title = "Obsidian Knight Warrior",
                author = "A2Z Curated Studio",
                sourcePageUrl = "",
                licenseName = "Curated SFW Asset",
                licenseUrl = "",
                category = WallpaperCategory.ANIME.displayName,
                tagsCsv = "male anime,anime warrior,fantasy anime guy,knight,sword,cool boy,sfw,hex:#0B0C10,hex:#6366F1,hex:#34D399",
                dominantColorHex = "#0B0C10",
                thumbUrl = warriorUrl,
                previewUrl = warriorUrl,
                fullUrl = warriorUrl,
                width = 2160,
                height = 3840,
                mimeType = "image/jpeg",
                qualityTier = "UHD_4K",
                feedTag = WallpaperFeedMode.TRENDING.name,
                popularityScore = 9850L,
                isDailyNew = true,
                isTrending = true,
                isLatest = true,
                validatedAtMs = nowMs - 1000L,
                cachedAtMs = nowMs - 1000L
            ),
            WallpaperEntity(
                id = "curated_male_anime_casual",
                sourceProvider = WallpaperSourceId.WALLHAVEN.name,
                title = "Twilight Skyline Hoodie",
                author = "A2Z Curated Studio",
                sourcePageUrl = "",
                licenseName = "Curated SFW Asset",
                licenseUrl = "",
                category = WallpaperCategory.ANIME.displayName,
                tagsCsv = "male anime,anime boy,minimalist anime boy,casual guy,amoled male anime,sfw,hex:#0B0C10,hex:#34D399,hex:#1E293B",
                dominantColorHex = "#0B0C10",
                thumbUrl = casualUrl,
                previewUrl = casualUrl,
                fullUrl = casualUrl,
                width = 2160,
                height = 3840,
                mimeType = "image/jpeg",
                qualityTier = "UHD_4K",
                feedTag = WallpaperFeedMode.TRENDING.name,
                popularityScore = 9800L,
                isDailyNew = true,
                isTrending = true,
                isLatest = true,
                validatedAtMs = nowMs - 2000L,
                cachedAtMs = nowMs - 2000L
            )
        )
    }
}
