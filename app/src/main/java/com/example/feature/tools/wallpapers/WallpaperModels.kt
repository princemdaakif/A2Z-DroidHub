package com.example.feature.tools.wallpapers

import androidx.compose.runtime.Immutable
import com.example.data.local.WallpaperEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Strict 14-Category Family-Safe Allowlist (+ ALL).
 */
enum class WallpaperCategory(
    val displayName: String,
    val fullTitle: String,
    val subtitle: String,
    val tagBadge: String,
    val searchQuery: String,
    val wallhavenQuery: String,
    val wallhavenColors: String = "",
    val fallbackThumbUrl: String,
    val gradientColors: Pair<Long, Long>
) {
    ALL(
        displayName = "All",
        fullTitle = "All Categories",
        subtitle = "Family-safe scenic, space & minimal wallpapers",
        tagBadge = "4K · SAFE",
        searchQuery = "nature mountain space minimal",
        wallhavenQuery = "nature landscape minimal",
        fallbackThumbUrl = "https://picsum.photos/id/1015/360/780.webp",
        gradientColors = 0xFF6366F1L to 0xFF0EA5E9L
    ),
    NATURE(
        displayName = "Nature",
        fullTitle = "Nature",
        subtitle = "Valleys, waterfalls, rivers & crisp landscapes",
        tagBadge = "4K Scenic",
        searchQuery = "nature landscape waterfall valley",
        wallhavenQuery = "nature landscape valley",
        fallbackThumbUrl = "https://picsum.photos/id/1015/360/780.webp",
        gradientColors = 0xFF065F46L to 0xFF10B981L
    ),
    MOUNTAINS(
        displayName = "Mountains",
        fullTitle = "Mountains",
        subtitle = "Snow peaks, alpine ridges & dramatic cliffs",
        tagBadge = "Alpine · 4K",
        searchQuery = "mountains alpine peaks ridge",
        wallhavenQuery = "mountain peak alpine ridge",
        fallbackThumbUrl = "https://picsum.photos/id/1018/360/780.webp",
        gradientColors = 0xFF1E3A8AL to 0xFF38BDF8L
    ),
    OCEAN_AND_BEACHES(
        displayName = "Ocean and Beaches",
        fullTitle = "Ocean and Beaches",
        subtitle = "Turquoise tides, waves & serene coastal horizons",
        tagBadge = "Coast · Blue",
        searchQuery = "ocean waves coast beach sea",
        wallhavenQuery = "ocean waves sea coast",
        fallbackThumbUrl = "https://picsum.photos/id/1041/360/780.webp",
        gradientColors = 0xFF0369A1L to 0xFF06B6D4L
    ),
    FORESTS(
        displayName = "Forests",
        fullTitle = "Forests",
        subtitle = "Misty pines, emerald woods & sunlit trails",
        tagBadge = "Woods · Mist",
        searchQuery = "forest pine woods trees mist",
        wallhavenQuery = "forest pine trees mist",
        fallbackThumbUrl = "https://picsum.photos/id/1043/360/780.webp",
        gradientColors = 0xFF14532DL to 0xFF22C55EL
    ),
    SKY_AND_CLOUDS(
        displayName = "Sky and Clouds",
        fullTitle = "Sky and Clouds",
        subtitle = "Auroras, golden sunsets & dramatic cloudscapes",
        tagBadge = "Aurora · Sky",
        searchQuery = "sky clouds aurora sunset sunrise",
        wallhavenQuery = "sky clouds sunset aurora",
        fallbackThumbUrl = "https://picsum.photos/id/1021/360/780.webp",
        gradientColors = 0xFF4338CAL to 0xFFF59E0BL
    ),
    SPACE(
        displayName = "Space",
        fullTitle = "Space",
        subtitle = "Deep nebulas, planets, galaxies & NASA imagery",
        tagBadge = "NASA · 4K",
        searchQuery = "nebula galaxy space stars",
        wallhavenQuery = "space nebula galaxy stars",
        fallbackThumbUrl = "https://picsum.photos/id/1022/360/780.webp",
        gradientColors = 0xFF1E1B4BL to 0xFF6366F1L
    ),
    CITIES_AND_ARCHITECTURE(
        displayName = "Cities and Architecture",
        fullTitle = "Cities and Architecture",
        subtitle = "Skylines, bridges & geometric modern towers",
        tagBadge = "Urban · Sky",
        searchQuery = "architecture skyline building bridge city",
        wallhavenQuery = "architecture building skyline city",
        fallbackThumbUrl = "https://picsum.photos/id/1048/360/780.webp",
        gradientColors = 0xFF1E293BL to 0xFF4F46E5L
    ),
    ANIMALS_AND_WILDLIFE(
        displayName = "Animals and Wildlife",
        fullTitle = "Animals and Wildlife",
        subtitle = "Eagles, foxes, deer & wild nature photography",
        tagBadge = "Wild · 4K",
        searchQuery = "wildlife bird eagle fox deer",
        wallhavenQuery = "wildlife animal bird fox",
        fallbackThumbUrl = "https://picsum.photos/id/1024/360/780.webp",
        gradientColors = 0xFFB45309L to 0xFF4D7C0FL
    ),
    FLOWERS(
        displayName = "Flowers",
        fullTitle = "Flowers",
        subtitle = "Botanical macro petals, blossoms & leaves",
        tagBadge = "Floral · Macro",
        searchQuery = "flowers botanical blossom petals garden",
        wallhavenQuery = "flower botanical blossom macro",
        fallbackThumbUrl = "https://picsum.photos/id/106/360/780.webp",
        gradientColors = 0xFF9D174DL to 0xFFEC4899L
    ),
    ABSTRACT_AND_GRADIENTS(
        displayName = "Abstract and Gradients",
        fullTitle = "Abstract and Gradients",
        subtitle = "3D glass waves, smooth blends & fluid geometry",
        tagBadge = "3D · Fluid",
        searchQuery = "abstract gradient 3d fluid geometry",
        wallhavenQuery = "abstract gradient 3d geometry",
        fallbackThumbUrl = "https://picsum.photos/id/1069/360/780.webp",
        gradientColors = 0xFFBE185DL to 0xFF7C3AEDL
    ),
    MINIMAL(
        displayName = "Minimal",
        fullTitle = "Minimal",
        subtitle = "Clean monochrome geometry & calm low-noise frames",
        tagBadge = "Clean UI",
        searchQuery = "minimal minimalism simple geometry",
        wallhavenQuery = "minimal minimalism clean geometry",
        fallbackThumbUrl = "https://picsum.photos/id/1060/360/780.webp",
        gradientColors = 0xFF334155L to 0xFF0EA5E9L
    ),
    TECHNOLOGY(
        displayName = "Technology",
        fullTitle = "Technology",
        subtitle = "Circuit macro, dark hardware & clean cyber lines",
        tagBadge = "Tech · Macro",
        searchQuery = "technology circuit hardware macro",
        wallhavenQuery = "technology circuit macro",
        fallbackThumbUrl = "https://picsum.photos/id/180/360/780.webp",
        gradientColors = 0xFF0F172AL to 0xFF0284C7L
    ),
    DARK_AND_AMOLED(
        displayName = "Dark and AMOLED",
        fullTitle = "Dark and AMOLED",
        subtitle = "Deep #000000 blacks built for OLED displays",
        tagBadge = "OLED · #000",
        searchQuery = "dark black amoled night shadow",
        wallhavenQuery = "black dark amoled night",
        wallhavenColors = "000000",
        fallbackThumbUrl = "https://picsum.photos/id/1042/360/780.webp",
        gradientColors = 0xFF090A0FL to 0xFF4F46E5L
    ),
    COLORS(
        displayName = "Colors",
        fullTitle = "Colors",
        subtitle = "Rich chromatic palettes, emerald, cobalt & gold",
        tagBadge = "Palette · 4K",
        searchQuery = "colorful texture rainbow emerald blue",
        wallhavenQuery = "colorful texture palette gradient",
        fallbackThumbUrl = "https://picsum.photos/id/1039/360/780.webp",
        gradientColors = 0xFF059669L to 0xFFF59E0BL
    ),
    SUPERHEROES(
        displayName = "Superheroes",
        fullTitle = "Superheroes",
        subtitle = "Spiderman, Iron Man, Batman & comic heroes",
        tagBadge = "Heroes · HD",
        searchQuery = "superhero spiderman iron man batman",
        wallhavenQuery = "spiderman iron man batman superhero",
        fallbackThumbUrl = "https://picsum.photos/id/1042/360/780.webp",
        gradientColors = 0xFFB91C1CL to 0xFF1D4ED8L
    ),
    ANIME(
        displayName = "Anime",
        fullTitle = "Anime",
        subtitle = "One Piece, Naruto & clean child-safe anime art",
        tagBadge = "SFW Anime",
        searchQuery = "one piece naruto anime art",
        wallhavenQuery = "one piece naruto anime",
        fallbackThumbUrl = "https://picsum.photos/id/1022/360/780.webp",
        gradientColors = 0xFF7C3AEDL to 0xFFEC4899L
    ),
    CARS(
        displayName = "Cars",
        fullTitle = "Cars",
        subtitle = "BMW, supercars, bikes & sleek racing machines",
        tagBadge = "Auto · 4K",
        searchQuery = "bmw sports car supercar racing",
        wallhavenQuery = "bmw supercar sports car",
        fallbackThumbUrl = "https://picsum.photos/id/1071/360/780.webp",
        gradientColors = 0xFF0F172AL to 0xFFDC2626L
    ),
    SPORTS(
        displayName = "Sports",
        fullTitle = "Sports",
        subtitle = "Cricket, Dhoni, football & stadium action",
        tagBadge = "Sports · HD",
        searchQuery = "cricket dhoni football stadium sports",
        wallhavenQuery = "cricket football stadium sports",
        fallbackThumbUrl = "https://picsum.photos/id/1058/360/780.webp",
        gradientColors = 0xFF047857L to 0xFFF59E0BL
    ),
    GAMING(
        displayName = "Gaming",
        fullTitle = "Gaming",
        subtitle = "Cyberpunk worlds, game art & setup backdrops",
        tagBadge = "Game · 4K",
        searchQuery = "gaming cyber neon fantasy world",
        wallhavenQuery = "video games fantasy art",
        fallbackThumbUrl = "https://picsum.photos/id/180/360/780.webp",
        gradientColors = 0xFF312E81L to 0xFF06B6D4L
    );

    companion object {
        val browsableCategories: List<WallpaperCategory> = listOf(
            SUPERHEROES,
            ANIME,
            CARS,
            SPORTS,
            GAMING,
            DARK_AND_AMOLED,
            NATURE,
            MOUNTAINS,
            SPACE,
            OCEAN_AND_BEACHES,
            FORESTS,
            SKY_AND_CLOUDS,
            CITIES_AND_ARCHITECTURE,
            ANIMALS_AND_WILDLIFE,
            FLOWERS,
            ABSTRACT_AND_GRADIENTS,
            MINIMAL,
            TECHNOLOGY,
            COLORS
        )

        val discoverChipCategories: List<WallpaperCategory> = listOf(
            ALL,
            SUPERHEROES,
            ANIME,
            CARS,
            SPORTS,
            GAMING,
            DARK_AND_AMOLED,
            NATURE,
            MOUNTAINS,
            SPACE,
            OCEAN_AND_BEACHES,
            FORESTS,
            SKY_AND_CLOUDS,
            CITIES_AND_ARCHITECTURE,
            ANIMALS_AND_WILDLIFE,
            FLOWERS,
            ABSTRACT_AND_GRADIENTS,
            MINIMAL,
            TECHNOLOGY,
            COLORS
        )

        private val allowedCategoryNamesLower: Set<String> = buildSet {
            entries.forEach { c ->
                add(c.displayName.lowercase(Locale.ROOT))
                add(c.name.lowercase(Locale.ROOT))
                add(c.fullTitle.lowercase(Locale.ROOT))
            }
        }

        fun isAllowedStoredCategory(categoryText: String): Boolean =
            categoryText.trim().lowercase(Locale.ROOT) in allowedCategoryNamesLower

        fun fromStoredOrDefault(categoryText: String): WallpaperCategory {
            val clean = categoryText.trim().lowercase(Locale.ROOT)
            return entries.firstOrNull {
                it.displayName.lowercase(Locale.ROOT) == clean ||
                    it.name.lowercase(Locale.ROOT) == clean ||
                    it.fullTitle.lowercase(Locale.ROOT) == clean
            } ?: NATURE
        }

        fun matchesEntity(category: WallpaperCategory, entityCategory: String): Boolean {
            if (category == ALL) return isAllowedStoredCategory(entityCategory)
            return entityCategory.equals(category.displayName, ignoreCase = true) ||
                entityCategory.equals(category.name, ignoreCase = true) ||
                entityCategory.equals(category.fullTitle, ignoreCase = true)
        }
    }
}

enum class WallpaperFeedMode(val label: String) {
    TRENDING("Daily Trending"),
    DAILY_NEW("Daily New"),
    POPULAR("Most Popular"),
    LATEST("Latest")
}

enum class CategoryDetailSort(val label: String, val feedMode: WallpaperFeedMode) {
    TRENDING_TODAY("Trending", WallpaperFeedMode.TRENDING),
    LATEST("Latest", WallpaperFeedMode.LATEST),
    MOST_POPULAR("Most Popular", WallpaperFeedMode.POPULAR)
}

enum class WallpaperQualityFilter(val label: String, val badge: String, val minLongEdgePx: Int) {
    ALL("Auto HD", "HD", 720),
    HD("HD+", "HD", 1280),
    FULL_HD("Full HD+", "FHD", 1920),
    QHD_2K("2K QHD+", "2K", 2560),
    UHD_4K("4K UHD", "4K", 3840)
}

enum class WallpaperOrientationFilter(val label: String) {
    ALL("Any Aspect"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class WallpaperSubTab(val label: String) {
    DISCOVER("Discover"),
    CATEGORIES("Categories"),
    COLLECTIONS("Saved"),
    HISTORY("History"),
    SETTINGS("Settings")
}

enum class SavedSectionTab(val label: String) {
    FAVORITES("Favorites"),
    DOWNLOADED("Downloaded"),
    HISTORY("History")
}

enum class WallpaperTarget(val label: String) {
    HOME("Home Screen"),
    LOCK("Lock Screen"),
    BOTH("Home & Lock")
}

enum class WallpaperAutoChangeInterval(val hours: Int, val label: String) {
    HOURLY(1, "Hourly"),
    EVERY_6_HOURS(6, "Every 6 hours"),
    DAILY(24, "Daily")
}

/**
 * Free keyless public wallpaper sources (zero API keys or logins required).
 */
enum class WallpaperSourceId(
    val displayName: String,
    val licenseSummary: String,
    val attributionUrl: String
) {
    WALLHAVEN("Wallhaven", "Wallhaven Public SFW Archive", "https://wallhaven.cc"),
    OPENVERSE("Openverse", "CC / Public Domain via Openverse", "https://openverse.org"),
    LEXICA("Lexica Art", "Public SFW Art Search via Lexica", "https://lexica.art"),
    WIKIMEDIA("Wikimedia Commons", "CC-BY / CC0 / Public Domain", "https://commons.wikimedia.org"),
    ARTIC("Art Institute", "Public Domain Collection (Chicago)", "https://www.artic.edu"),
    BING("Bing Daily", "Bing Daily Wallpaper Archive", "https://www.bing.com"),
    NASA("NASA", "NASA Public Domain Archive", "https://images.nasa.gov"),
    PICSUM("Lorem Picsum", "Unsplash License via Lorem Picsum", "https://picsum.photos"),
    GITHUB_CURATED("GitHub Curated", "A2Z DroidHub Open Collection", "https://github.com/princemdaakif/A2Z-DroidHub")
}

enum class SourceState { READY, OK, RATE_LIMITED, DISABLED, HIDDEN_UNAVAILABLE, ERROR }

@Immutable
data class SourceHealthStatus(
    val source: WallpaperSourceId,
    val state: SourceState = SourceState.READY,
    val itemCount: Int = 0,
    val message: String = "Free · Keyless public source",
    val lastCheckedMs: Long = 0L,
    val cooldownUntilMs: Long = 0L,
    val autoHidden: Boolean = false
)

@Immutable
data class WallpaperCropSpec(
    val scale: Float = 1f,
    val panFractionX: Float = 0f,
    val panFractionY: Float = 0f
)

object WallpaperParsingAndValidation {

    private val htmlTagRegex = Regex("<[^>]*>")
    private val hexColorRegex = Regex("^#[0-9A-Fa-f]{6}$")
    private val supportedMimeTypes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

    val TRENDING_SEARCH_KEYWORDS: List<String> = WallpaperSfwGuard.CURATED_TRENDING_TAGS

    fun classifyQualityTier(width: Int, height: Int): String {
        val longEdge = max(width, height)
        val shortEdge = min(width, height)
        return when {
            longEdge >= 3800 || shortEdge >= 2160 -> "UHD_4K"
            longEdge >= 2500 || shortEdge >= 1440 -> "QHD_2K"
            longEdge >= 1900 || shortEdge >= 1080 -> "FULL_HD"
            else -> "HD"
        }
    }

    fun qualityBadgeLabel(tier: String): String = when (tier) {
        "UHD_4K" -> "4K"
        "QHD_2K" -> "2K"
        else -> "HD"
    }

    fun qualityDetailedBadgeLabel(tier: String): String = when (tier) {
        "UHD_4K" -> "4K UHD"
        "QHD_2K" -> "2K QHD+"
        "FULL_HD" -> "Full HD+"
        else -> "HD"
    }

    fun qualityRank(tier: String): Int = when (tier) {
        "UHD_4K" -> 4
        "QHD_2K" -> 3
        "FULL_HD" -> 2
        else -> 1
    }

    fun formatAspectRatio(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "9:16"
        val ratio = width.toFloat() / height.toFloat()
        val standardRatios = listOf(
            (9f / 21f) to "9:21",
            (9f / 20f) to "9:20",
            (9f / 19.5f) to "9:19.5",
            (9f / 19f) to "9:19",
            (9f / 16f) to "9:16",
            (10f / 16f) to "10:16",
            (2f / 3f) to "2:3",
            (3f / 4f) to "3:4",
            (1f) to "1:1",
            (4f / 3f) to "4:3",
            (3f / 2f) to "3:2",
            (16f / 10f) to "16:10",
            (16f / 9f) to "16:9",
            (21f / 9f) to "21:9"
        )
        val closest = standardRatios.minByOrNull { abs(it.first - ratio) }
        if (closest != null && abs(closest.first - ratio) < 0.045f) {
            return closest.second
        }
        val g = gcd(width, height).coerceAtLeast(1)
        val rw = width / g
        val rh = height / g
        return if (rw <= 32 && rh <= 32) "$rw:$rh" else String.format(Locale.US, "%.2f:1", ratio)
    }

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return x
    }

    fun extractPaletteColors(entity: WallpaperEntity): List<String> {
        val colors = LinkedHashSet<String>()
        if (hexColorRegex.matches(entity.dominantColorHex.trim())) {
            colors += entity.dominantColorHex.trim().uppercase(Locale.ROOT)
        }
        entity.tagsCsv.split(',').forEach { token ->
            val t = token.trim()
            if (t.startsWith("hex:", ignoreCase = true)) {
                val hex = t.substring(4).trim()
                if (hexColorRegex.matches(hex)) {
                    colors += hex.uppercase(Locale.ROOT)
                }
            }
        }
        if (colors.isEmpty()) {
            colors += "#14161D"
        }
        return colors.take(5)
    }

    fun extractReadableTags(entity: WallpaperEntity): List<String> =
        entity.tagsCsv.split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("hex:", ignoreCase = true) }
            .distinct()
            .take(8)

    fun isValidImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        val isAllowedScheme = trimmed.startsWith("https://") || trimmed.startsWith("http://")
        if (!isAllowedScheme) return false
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.endsWith(".svg") || lower.endsWith(".ico") || lower.endsWith(".pdf") || lower.endsWith(".mp4")) {
            return false
        }
        return trimmed.length in 12..1024 && !lower.contains("placeholder")
    }

    fun isSupportedImageMime(mime: String?): Boolean {
        if (mime.isNullOrBlank()) return true
        val cleaned = mime.substringBefore(';').trim().lowercase(Locale.ROOT)
        return cleaned in supportedMimeTypes || (cleaned.startsWith("image/") && !cleaned.contains("svg") && !cleaned.contains("tiff"))
    }

    fun meetsMinResolution(width: Int, height: Int, minLongEdge: Int = 1080): Boolean {
        if (width <= 0 || height <= 0) return true
        val longEdge = max(width, height)
        val shortEdge = min(width, height)
        return longEdge >= minLongEdge && shortEdge >= 600
    }

    fun matchesQualityFilter(entity: WallpaperEntity, filter: WallpaperQualityFilter): Boolean {
        if (filter == WallpaperQualityFilter.ALL) return true
        if (entity.width <= 0 || entity.height <= 0) {
            return qualityRank(entity.qualityTier) >= when (filter) {
                WallpaperQualityFilter.ALL -> 0
                WallpaperQualityFilter.HD -> 1
                WallpaperQualityFilter.FULL_HD -> 2
                WallpaperQualityFilter.QHD_2K -> 3
                WallpaperQualityFilter.UHD_4K -> 4
            }
        }
        return max(entity.width, entity.height) >= filter.minLongEdgePx
    }

    fun matchesOrientation(width: Int, height: Int, filter: WallpaperOrientationFilter): Boolean {
        if (filter == WallpaperOrientationFilter.ALL || width <= 0 || height <= 0) return true
        return when (filter) {
            WallpaperOrientationFilter.ALL -> true
            WallpaperOrientationFilter.PORTRAIT -> height >= width
            WallpaperOrientationFilter.LANDSCAPE -> width > height
        }
    }

    fun formatResolutionLabel(width: Int, height: Int): String =
        if (width > 0 && height > 0) "${width}×${height}" else "High-Res"

    fun formatFileSizeLabel(bytes: Long): String = when {
        bytes <= 0L -> "Auto HD"
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }

    private fun cleanText(raw: String?): String =
        raw.orEmpty().replace(htmlTagRegex, " ").replace(Regex("\\s+"), " ").trim()

    fun deduplicateWallpapers(items: List<WallpaperEntity>): List<WallpaperEntity> {
        val seenIds = HashSet<String>()
        val seenUrls = HashSet<String>()
        val seenTitles = HashSet<String>()
        val result = ArrayList<WallpaperEntity>(items.size)
        for (item in items) {
            val normId = item.id.trim().lowercase(Locale.ROOT)
            val normUrl = item.fullUrl.trim().substringBefore('?').lowercase(Locale.ROOT)
            val normTitle = item.title.trim().lowercase(Locale.ROOT)
            if (normId.isEmpty() || normUrl.isEmpty()) continue
            if (!seenIds.add(normId)) continue
            if (!seenUrls.add(normUrl)) continue
            val titleKey = if (normTitle.length > 18) "$normTitle|${item.width}x${item.height}" else "$normTitle|$normId"
            if (!seenTitles.add(titleKey)) continue
            result += item
        }
        return result
    }

    fun parseWallhavenSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        lowDataMode: Boolean = true,
        queryTag: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(data.length())
        val cleanQueryTag = cleanText(queryTag).take(40)
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            val purity = item.optString("purity", "sfw")
            val whCategory = item.optString("category", "general")
            val urlStr = item.optString("url")
            val fullUrl = item.optString("path")

            // Strictly SFW only; allows General, Anime, and People categories for Zedge-style variety
            if (!purity.equals("sfw", ignoreCase = true)) {
                continue
            }
            if (!WallpaperSfwGuard.isMetadataSafe(
                    title = whCategory,
                    tagsOrDescription = item.optString("tags"),
                    url = urlStr,
                    purity = purity,
                    wallhavenCategory = whCategory
                )
            ) {
                continue
            }

            val thumbs = item.optJSONObject("thumbs")
            val smallThumb = thumbs?.optString("small").orEmpty()
            val largeThumb = thumbs?.optString("large").orEmpty()
            val origThumb = thumbs?.optString("original").orEmpty()

            val thumbUrl = if (lowDataMode) {
                smallThumb.ifBlank { largeThumb }.ifBlank { origThumb }
            } else {
                largeThumb.ifBlank { smallThumb }.ifBlank { origThumb }
            }
            val previewUrl = largeThumb.ifBlank { origThumb }.ifBlank { fullUrl }

            val mime = item.optString("file_type", "image/jpeg")
            val w = item.optInt("dimension_x", 0)
            val h = item.optInt("dimension_y", 0)
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl) || !isSupportedImageMime(mime)) continue
            if (!meetsMinResolution(w, h, 800)) continue

            val colorsArr = item.optJSONArray("colors")
            val paletteHexes = buildList {
                if (colorsArr != null) {
                    for (cIdx in 0 until min(colorsArr.length(), 5)) {
                        val hex = colorsArr.optString(cIdx).trim()
                        if (hexColorRegex.matches(hex)) add(hex)
                    }
                }
            }
            val dominantHex = paletteHexes.firstOrNull() ?: "#14161D"
            val whId = item.optString("id").ifBlank { fullUrl.hashCode().toString() }
            val views = item.optLong("views", 0L)
            val favs = item.optLong("favorites", 0L)
            val tier = classifyQualityTier(w, h)
            val resolvedCat = when {
                category != WallpaperCategory.ALL -> category.displayName
                whCategory.equals("anime", ignoreCase = true) -> WallpaperCategory.ANIME.displayName
                dominantHex.equals("#000000", ignoreCase = true) -> WallpaperCategory.DARK_AND_AMOLED.displayName
                else -> WallpaperCategory.NATURE.displayName
            }
            val title = if (cleanQueryTag.isNotBlank()) {
                "${cleanQueryTag.replaceFirstChar { it.uppercase(Locale.ROOT) }} · #$whId"
            } else {
                "$resolvedCat · #$whId"
            }
            val tagsWithPalette = buildList {
                if (cleanQueryTag.isNotBlank()) add(cleanQueryTag.lowercase(Locale.ROOT))
                add(resolvedCat.lowercase(Locale.ROOT))
                add(whCategory.lowercase(Locale.ROOT))
                add("sfw")
                add("wallhaven")
                paletteHexes.forEach { add("hex:$it") }
            }.joinToString(",")

            val entity = WallpaperEntity(
                id = "wh_$whId",
                sourceProvider = WallpaperSourceId.WALLHAVEN.name,
                title = title,
                author = "Wallhaven Contributor #$whId",
                authorUrl = item.optString("short_url").ifBlank { urlStr },
                sourcePageUrl = urlStr,
                licenseName = WallpaperSourceId.WALLHAVEN.licenseSummary,
                licenseUrl = urlStr,
                category = resolvedCat,
                tagsCsv = tagsWithPalette,
                dominantColorHex = dominantHex,
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = fullUrl,
                width = w,
                height = h,
                fileSizeBytes = item.optLong("file_size", 0L),
                mimeType = mime,
                qualityTier = tier,
                feedTag = feedMode.name,
                popularityScore = views + favs * 12L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING || favs >= 20L,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    fun parseBingDailyJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val images = root.optJSONArray("images") ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(images.length())
        for (i in 0 until images.length()) {
            val item = images.optJSONObject(i) ?: continue
            val urlBase = item.optString("urlbase").takeIf { it.isNotBlank() } ?: continue
            val prefix = if (urlBase.startsWith("http")) urlBase else "https://www.bing.com$urlBase"
            val thumbUrl = "${prefix}_480x800.jpg"
            val previewUrl = "${prefix}_1080x1920.jpg"
            val uhdUrl = "${prefix}_UHD.jpg"
            if (!isValidImageUrl(thumbUrl) || !isValidImageUrl(previewUrl)) continue

            val rawTitle = cleanText(item.optString("title"))
                .ifBlank { cleanText(item.optString("copyright")).substringBefore("(").trim() }
                .take(54)
                .ifBlank { "Daily Spotlight #${i + 1}" }
            val copyright = cleanText(item.optString("copyright")).take(80).ifBlank { "Bing Daily Archive" }
            val hsh = item.optString("hsh").ifBlank { item.optString("startdate", "${i + 1}") }
            val catName = if (category == WallpaperCategory.ALL) WallpaperCategory.NATURE.displayName else category.displayName

            val entity = WallpaperEntity(
                id = "bing_$hsh",
                sourceProvider = WallpaperSourceId.BING.name,
                title = rawTitle,
                author = copyright,
                sourcePageUrl = item.optString("copyrightlink").takeIf { it.startsWith("http") } ?: "https://www.bing.com",
                downloadCallbackUrl = previewUrl,
                licenseName = WallpaperSourceId.BING.licenseSummary,
                licenseUrl = "https://www.bing.com",
                category = catName,
                tagsCsv = "daily,spotlight,nature,${catName.lowercase(Locale.ROOT)},sfw,hex:#14161D,hex:#38BDF8,hex:#34D399",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = uhdUrl,
                width = 2160,
                height = 3840,
                qualityTier = "UHD_4K",
                feedTag = feedMode.name,
                popularityScore = 2500L - i * 40L,
                isDailyNew = true,
                isTrending = true,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses Wikimedia Commons query results and STRICTLY requires non-blank Artist AND LicenseShortName.
     * Any item missing Artist or LicenseShortName is skipped.
     */
    fun parseWikimediaSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        val keys = pages.keys()
        val out = ArrayList<WallpaperEntity>()
        val targetCat = if (category == WallpaperCategory.ALL) WallpaperCategory.NATURE else category
        while (keys.hasNext()) {
            val key = keys.next()
            val page = pages.optJSONObject(key) ?: continue
            val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
            val mime = info.optString("mime")
            if (!isSupportedImageMime(mime) || mime.contains("tiff") || mime.contains("svg")) continue
            val fullUrl = info.optString("url")
            val thumbUrl = info.optString("thumburl")
            val w = info.optInt("width", 0)
            val h = info.optInt("height", 0)
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl) || !meetsMinResolution(w, h, 800)) continue

            val previewUrl = if (thumbUrl.contains("/480px-")) {
                thumbUrl.replace("/480px-", "/1440px-")
            } else {
                fullUrl
            }

            val ext = info.optJSONObject("extmetadata") ?: continue
            // Strictly skip if Artist or LicenseShortName is missing
            val artist = cleanText(ext.optJSONObject("Artist")?.optString("value")).take(60)
            val license = cleanText(ext.optJSONObject("LicenseShortName")?.optString("value")).take(48)
            if (artist.isBlank() || license.isBlank()) {
                continue
            }

            val rawTitle = page.optString("title").removePrefix("File:")
                .substringBeforeLast('.')
                .replace('_', ' ')
                .take(54)
                .ifBlank { "${targetCat.displayName} Featured" }
            val wmCats = cleanText(ext.optJSONObject("Categories")?.optString("value"))
            val wmDesc = cleanText(ext.optJSONObject("ImageDescription")?.optString("value"))
            val pageUrl = info.optString("descriptionurl")

            if (!WallpaperSfwGuard.isMetadataSafe(
                    title = rawTitle,
                    tagsOrDescription = "$wmCats $wmDesc",
                    author = artist,
                    url = pageUrl
                )
            ) {
                continue
            }

            val licenseUrl = ext.optJSONObject("LicenseUrl")?.optString("value").orEmpty()
            val tier = classifyQualityTier(w, h)

            val entity = WallpaperEntity(
                id = "wm_$key",
                sourceProvider = WallpaperSourceId.WIKIMEDIA.name,
                title = rawTitle,
                author = artist,
                sourcePageUrl = pageUrl,
                licenseName = license,
                licenseUrl = licenseUrl.ifBlank { pageUrl },
                category = targetCat.displayName,
                tagsCsv = "${targetCat.displayName.lowercase(Locale.ROOT)},wikimedia,featured,sfw",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = fullUrl,
                width = w,
                height = h,
                fileSizeBytes = info.optLong("size", 0L),
                mimeType = mime.ifBlank { "image/jpeg" },
                qualityTier = tier,
                feedTag = feedMode.name,
                popularityScore = (w.toLong() * h.toLong()) / 20_000L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses NASA Image Library search results. Full image URLs are resolved from `/asset/<nasa_id>`
     * when provided in [resolvedFullUrlsByNasaId] (with fallback to `~large`).
     */
    fun parseNasaSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        resolvedFullUrlsByNasaId: Map<String, String> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val items = runCatching {
            JSONObject(rawJson).optJSONObject("collection")?.optJSONArray("items")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(items.length())
        val catName = when (category) {
            WallpaperCategory.ALL, WallpaperCategory.SPACE -> WallpaperCategory.SPACE.displayName
            else -> category.displayName
        }
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val meta = item.optJSONArray("data")?.optJSONObject(0) ?: continue
            val nasaId = meta.optString("nasa_id").takeIf { it.isNotBlank() } ?: continue
            val links = item.optJSONArray("links") ?: continue
            var smallThumbUrl = ""
            for (j in 0 until links.length()) {
                val linkObj = links.optJSONObject(j) ?: continue
                if (linkObj.optString("render") == "image") {
                    smallThumbUrl = linkObj.optString("href")
                    break
                }
            }
            if (!isValidImageUrl(smallThumbUrl)) continue
            val resolvedAsset = resolvedFullUrlsByNasaId[nasaId]?.takeIf { isValidImageUrl(it) }
            val highResUrl = resolvedAsset ?: when {
                smallThumbUrl.contains("~thumb.") -> smallThumbUrl.replace("~thumb.", "~large.")
                smallThumbUrl.contains("~small.") -> smallThumbUrl.replace("~small.", "~large.")
                else -> smallThumbUrl
            }
            val mediumUrl = when {
                smallThumbUrl.contains("~thumb.") -> smallThumbUrl.replace("~thumb.", "~medium.")
                else -> highResUrl
            }
            val title = cleanText(meta.optString("title")).take(54).ifBlank { "NASA Deep Space #$nasaId" }
            val photographer = cleanText(meta.optString("photographer")).ifBlank {
                cleanText(meta.optString("center")).takeIf { it.isNotBlank() }?.let { "NASA · $it" }
                    ?: "NASA Public Domain"
            }
            val desc = cleanText(meta.optString("description"))
            if (!WallpaperSfwGuard.isMetadataSafe(title = title, tagsOrDescription = desc, author = photographer)) {
                continue
            }

            val entity = WallpaperEntity(
                id = "nasa_$nasaId",
                sourceProvider = WallpaperSourceId.NASA.name,
                title = title,
                author = photographer,
                sourcePageUrl = "https://images.nasa.gov/details/$nasaId",
                licenseName = WallpaperSourceId.NASA.licenseSummary,
                licenseUrl = "https://www.nasa.gov/multimedia/guidelines/index.html",
                category = catName,
                tagsCsv = "space,cosmos,nasa,sfw,${catName.lowercase(Locale.ROOT)},hex:#0B0C10,hex:#312E81,hex:#38BDF8",
                dominantColorHex = "#0B0C10",
                thumbUrl = smallThumbUrl,
                previewUrl = mediumUrl,
                fullUrl = highResUrl,
                width = if (resolvedAsset != null) 2160 else 1920,
                height = if (resolvedAsset != null) 3840 else 1080,
                qualityTier = if (resolvedAsset != null) "UHD_4K" else "FULL_HD",
                feedTag = feedMode.name,
                popularityScore = 620L - i * 4L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Picks the best original/large full-res image href from NASA `/asset/<nasa_id>` JSON.
     */
    fun extractBestNasaAssetUrl(assetJson: String): String? {
        val items = runCatching {
            JSONObject(assetJson).optJSONObject("collection")?.optJSONArray("items")
        }.getOrNull() ?: return null
        val candidates = ArrayList<String>(items.length())
        for (i in 0 until items.length()) {
            val href = items.optJSONObject(i)?.optString("href").orEmpty().trim()
            if (!isValidImageUrl(href)) continue
            val lower = href.lowercase(Locale.ROOT)
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png")) {
                candidates += href
            }
        }
        return candidates.firstOrNull { it.contains("~orig.") }
            ?: candidates.firstOrNull { it.contains("~large.") }
            ?: candidates.firstOrNull { !it.contains("~thumb.") && !it.contains("~small.") }
            ?: candidates.firstOrNull()
    }

    /**
     * Parses Lorem Picsum `/v2/list?page=<n>&limit=30` with full `/id/<id>/1440/3120`.
     */
    fun parsePicsumListJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(arr.length())
        val catName = if (category == WallpaperCategory.ALL) WallpaperCategory.NATURE.displayName else category.displayName
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val pid = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val w = item.optInt("width", 1440)
            val h = item.optInt("height", 3120)
            val rawDownloadUrl = item.optString("download_url")
            if (!isValidImageUrl(rawDownloadUrl) || !meetsMinResolution(w, h, 1080)) continue

            val thumbUrl = "https://picsum.photos/id/$pid/360/780.webp"
            val previewUrl = "https://picsum.photos/id/$pid/720/1560.webp"
            val fullUrl = "https://picsum.photos/id/$pid/1440/3120"
            val author = cleanText(item.optString("author")).ifBlank { "Curated Photographer" }
            if (WallpaperSfwGuard.containsBlockedTerms(author)) continue

            val entity = WallpaperEntity(
                id = "ps_$pid",
                sourceProvider = WallpaperSourceId.PICSUM.name,
                title = "Studio Frame #$pid · $author",
                author = author,
                sourcePageUrl = item.optString("url"),
                licenseName = WallpaperSourceId.PICSUM.licenseSummary,
                licenseUrl = item.optString("url"),
                category = catName,
                tagsCsv = "curated,photography,sfw,${catName.lowercase(Locale.ROOT)}",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = fullUrl,
                width = 1440,
                height = 3120,
                qualityTier = "QHD_2K",
                feedTag = feedMode.name,
                popularityScore = 380L - i * 2L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses Openverse CC / Public Domain search results (strictly rejects `mature == true`).
     */
    fun parseOpenverseSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        queryTag: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val results = root.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(results.length())
        val catName = if (category == WallpaperCategory.ALL) WallpaperCategory.NATURE.displayName else category.displayName
        val cleanQueryTag = cleanText(queryTag).take(40)
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            if (item.optBoolean("mature", false)) continue
            val fullUrl = item.optString("url")
            val thumbUrl = item.optString("thumbnail").ifBlank { fullUrl }
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl)) continue
            val w = item.optInt("width", 0)
            val h = item.optInt("height", 0)
            if (w > 0 && h > 0 && !meetsMinResolution(w, h, 600)) continue

            val title = cleanText(item.optString("title"))
                .take(54)
                .ifBlank { cleanQueryTag.replaceFirstChar { it.uppercase(Locale.ROOT) }.ifBlank { "Openverse Photo" } }
            val creator = cleanText(item.optString("creator")).take(54).ifBlank { "Openverse Contributor" }
            val license = cleanText(item.optString("license")).uppercase(Locale.ROOT).ifBlank { "CC" }
            val pageUrl = item.optString("foreign_landing_url").ifBlank { "https://openverse.org" }

            val tagsArr = item.optJSONArray("tags")
            val tagNames = buildList {
                if (tagsArr != null) {
                    for (t in 0 until min(tagsArr.length(), 8)) {
                        val name = cleanText(tagsArr.optJSONObject(t)?.optString("name"))
                        if (name.isNotBlank()) add(name.lowercase(Locale.ROOT))
                    }
                }
            }

            if (!WallpaperSfwGuard.isMetadataSafe(
                    title = title,
                    tagsOrDescription = tagNames.joinToString(" "),
                    author = creator,
                    url = pageUrl,
                    matureFlag = item.optBoolean("mature", false)
                )
            ) continue

            val id = item.optString("id").ifBlank { "${fullUrl.hashCode()}_$i" }
            val tagsCsv = buildList {
                if (cleanQueryTag.isNotBlank()) add(cleanQueryTag.lowercase(Locale.ROOT))
                add(catName.lowercase(Locale.ROOT))
                add("openverse")
                add("sfw")
                addAll(tagNames.take(5))
            }.distinct().joinToString(",")

            val entity = WallpaperEntity(
                id = "ov_$id",
                sourceProvider = WallpaperSourceId.OPENVERSE.name,
                title = title,
                author = creator,
                sourcePageUrl = pageUrl,
                licenseName = "$license · Openverse",
                licenseUrl = item.optString("license_url").ifBlank { pageUrl },
                category = catName,
                tagsCsv = tagsCsv,
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = fullUrl,
                fullUrl = fullUrl,
                width = w.coerceAtLeast(1080),
                height = h.coerceAtLeast(1080),
                qualityTier = classifyQualityTier(w.coerceAtLeast(1080), h.coerceAtLeast(1080)),
                feedTag = feedMode.name,
                popularityScore = 620L - i * 8L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses Lexica Art public search results (strictly rejects `nsfw == true`).
     */
    fun parseLexicaSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        queryTag: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val images = root.optJSONArray("images") ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(images.length())
        val catName = if (category == WallpaperCategory.ALL) WallpaperCategory.ABSTRACT_AND_GRADIENTS.displayName else category.displayName
        val cleanQueryTag = cleanText(queryTag).take(40)
        for (i in 0 until images.length()) {
            val item = images.optJSONObject(i) ?: continue
            if (item.optBoolean("nsfw", false)) continue
            val fullUrl = item.optString("src")
            val thumbUrl = item.optString("srcSmall").ifBlank { fullUrl }
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl)) continue

            val rawPrompt = cleanText(item.optString("prompt"))
            val title = rawPrompt.substringBefore(',').trim().take(54)
                .ifBlank { cleanQueryTag.replaceFirstChar { it.uppercase(Locale.ROOT) }.ifBlank { "Art #${i + 1}" } }
            val id = item.optString("id").ifBlank { "${fullUrl.hashCode()}_$i" }

            if (!WallpaperSfwGuard.isMetadataSafe(
                    title = title,
                    tagsOrDescription = rawPrompt,
                    url = fullUrl,
                    matureFlag = item.optBoolean("nsfw", false)
                )
            ) continue

            val w = item.optInt("width", 1080).coerceAtLeast(512)
            val h = item.optInt("height", 1080).coerceAtLeast(512)
            val tagsCsv = buildList {
                if (cleanQueryTag.isNotBlank()) add(cleanQueryTag.lowercase(Locale.ROOT))
                add(catName.lowercase(Locale.ROOT))
                add("lexica")
                add("sfw")
                add("art")
            }.distinct().joinToString(",")

            val entity = WallpaperEntity(
                id = "lx_$id",
                sourceProvider = WallpaperSourceId.LEXICA.name,
                title = title,
                author = "Lexica Public Art",
                sourcePageUrl = "https://lexica.art/?q=${cleanQueryTag.replace(' ', '+')}",
                licenseName = WallpaperSourceId.LEXICA.licenseSummary,
                licenseUrl = WallpaperSourceId.LEXICA.attributionUrl,
                category = catName,
                tagsCsv = tagsCsv,
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = fullUrl,
                fullUrl = fullUrl,
                width = w,
                height = h,
                qualityTier = classifyQualityTier(w, h),
                feedTag = feedMode.name,
                popularityScore = 720L - i * 8L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses Art Institute of Chicago public domain search results via IIIF image API.
     */
    fun parseArticSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        queryTag: String = "",
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val iiifBase = root.optJSONObject("config")?.optString("iiif_url")
            ?.takeIf { it.startsWith("http") } ?: "https://www.artic.edu/iiif/2"
        val out = ArrayList<WallpaperEntity>(data.length())
        val catName = if (category == WallpaperCategory.ALL) WallpaperCategory.ABSTRACT_AND_GRADIENTS.displayName else category.displayName
        val cleanQueryTag = cleanText(queryTag).take(40)
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            if (!item.optBoolean("is_public_domain", true)) continue
            val imageId = item.optString("image_id").takeIf { it.isNotBlank() } ?: continue
            val thumbUrl = "$iiifBase/$imageId/full/400,/0/default.jpg"
            val previewUrl = "$iiifBase/$imageId/full/843,/0/default.jpg"
            val fullUrl = "$iiifBase/$imageId/full/1686,/0/default.jpg"
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl)) continue

            val title = cleanText(item.optString("title")).take(54).ifBlank { "Art Institute Work" }
            val artist = cleanText(item.optString("artist_display")).substringBefore('\n').take(54).ifBlank { "Public Domain" }
            val thumbMeta = item.optJSONObject("thumbnail")
            val altText = cleanText(thumbMeta?.optString("alt_text"))
            val w = thumbMeta?.optInt("width", 1200)?.coerceAtLeast(800) ?: 1200
            val h = thumbMeta?.optInt("height", 1600)?.coerceAtLeast(800) ?: 1600

            if (!WallpaperSfwGuard.isMetadataSafe(
                    title = title,
                    tagsOrDescription = altText,
                    author = artist,
                    url = fullUrl
                )
            ) continue

            val artId = item.optString("id").ifBlank { imageId }
            val tagsCsv = buildList {
                if (cleanQueryTag.isNotBlank()) add(cleanQueryTag.lowercase(Locale.ROOT))
                add(catName.lowercase(Locale.ROOT))
                add("artic")
                add("public domain")
                add("sfw")
            }.distinct().joinToString(",")

            val entity = WallpaperEntity(
                id = "artic_$artId",
                sourceProvider = WallpaperSourceId.ARTIC.name,
                title = title,
                author = artist,
                sourcePageUrl = "https://www.artic.edu/artworks/$artId",
                licenseName = "CC0 · Public Domain",
                licenseUrl = "https://www.artic.edu/open-access/open-access-images",
                category = catName,
                tagsCsv = tagsCsv,
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = fullUrl,
                width = w,
                height = h,
                qualityTier = classifyQualityTier(w, h),
                feedTag = feedMode.name,
                popularityScore = 540L - i * 6L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    /**
     * Parses optional GitHub `wallpapers.json` (`title`, `thumbnail URL`, `image URL`, `credit`, optional `category`/`license`).
     * Supports both JSON array or `{ "wallpapers": [...] }` wrapper and camelCase / spaced keys.
     */
    fun parseGitHubCuratedJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val trimmed = rawJson.trim()
        val arr = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).let { obj ->
                obj.optJSONArray("wallpapers") ?: obj.optJSONArray("items") ?: obj.optJSONArray("data")
            }
        }.getOrNull() ?: return emptyList()

        val out = ArrayList<WallpaperEntity>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val title = cleanText(item.optString("title")).take(60)
            val thumbUrl = item.optString("thumbnailUrl")
                .ifBlank { item.optString("thumbnail_url") }
                .ifBlank { item.optString("thumbnail URL") }
                .ifBlank { item.optString("thumb") }
            val imageUrl = item.optString("imageUrl")
                .ifBlank { item.optString("image_url") }
                .ifBlank { item.optString("image URL") }
                .ifBlank { item.optString("url") }
            val credit = cleanText(item.optString("credit").ifBlank { item.optString("author") }).take(60)
            if (title.isBlank() || credit.isBlank() || !isValidImageUrl(thumbUrl) || !isValidImageUrl(imageUrl)) {
                continue
            }
            val rawCat = item.optString("category").takeIf { it.isNotBlank() }
                ?.let { WallpaperCategory.fromStoredOrDefault(it).displayName }
                ?: if (category == WallpaperCategory.ALL) WallpaperCategory.NATURE.displayName else category.displayName
            val license = cleanText(item.optString("license")).ifBlank { WallpaperSourceId.GITHUB_CURATED.licenseSummary }
            if (!WallpaperSfwGuard.isMetadataSafe(title = title, tagsOrDescription = rawCat, author = credit, url = imageUrl)) {
                continue
            }
            val idSeed = item.optString("id").ifBlank { "${imageUrl.hashCode()}_$i" }
            val entity = WallpaperEntity(
                id = "gh_$idSeed",
                sourceProvider = WallpaperSourceId.GITHUB_CURATED.name,
                title = title,
                author = credit,
                sourcePageUrl = WallpaperSourceId.GITHUB_CURATED.attributionUrl,
                licenseName = license,
                licenseUrl = WallpaperSourceId.GITHUB_CURATED.attributionUrl,
                category = rawCat,
                tagsCsv = "curated,github,sfw,${rawCat.lowercase(Locale.ROOT)}",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = imageUrl,
                fullUrl = imageUrl,
                width = item.optInt("width", 1440).coerceAtLeast(1080),
                height = item.optInt("height", 3120).coerceAtLeast(1920),
                qualityTier = "QHD_2K",
                feedTag = feedMode.name,
                popularityScore = 700L - i * 5L,
                isDailyNew = true,
                isTrending = true,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
            if (WallpaperSfwGuard.isSafeWallpaper(entity)) {
                out += entity
            }
        }
        return out
    }

    fun serializeEntitiesToJson(items: List<WallpaperEntity>): String {
        val arr = JSONArray()
        items.filter { WallpaperSfwGuard.isSafeWallpaper(it) }.forEach { e ->
            val o = JSONObject()
            o.put("id", e.id)
            o.put("sourceProvider", e.sourceProvider)
            o.put("title", e.title)
            o.put("author", e.author)
            o.put("authorUrl", e.authorUrl)
            o.put("sourcePageUrl", e.sourcePageUrl)
            o.put("downloadCallbackUrl", e.downloadCallbackUrl)
            o.put("licenseName", e.licenseName)
            o.put("licenseUrl", e.licenseUrl)
            o.put("category", e.category)
            o.put("tagsCsv", e.tagsCsv)
            o.put("dominantColorHex", e.dominantColorHex)
            o.put("thumbUrl", e.thumbUrl)
            o.put("previewUrl", e.previewUrl)
            o.put("fullUrl", e.fullUrl)
            o.put("width", e.width)
            o.put("height", e.height)
            o.put("fileSizeBytes", e.fileSizeBytes)
            o.put("mimeType", e.mimeType)
            o.put("qualityTier", e.qualityTier)
            o.put("feedTag", e.feedTag)
            o.put("popularityScore", e.popularityScore)
            o.put("isDailyNew", e.isDailyNew)
            o.put("isTrending", e.isTrending)
            o.put("isLatest", e.isLatest)
            o.put("cachedAtMs", e.cachedAtMs)
            arr.put(o)
        }
        return arr.toString()
    }

    fun deserializeEntitiesFromJson(rawJson: String): List<WallpaperEntity> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val thumb = o.optString("thumbUrl")
            val full = o.optString("fullUrl")
            if (!isValidImageUrl(thumb) || !isValidImageUrl(full)) continue
            val entity = WallpaperEntity(
                id = id,
                sourceProvider = o.optString("sourceProvider", WallpaperSourceId.BING.name),
                title = o.optString("title", "Wallpaper"),
                author = o.optString("author", ""),
                authorUrl = o.optString("authorUrl", ""),
                sourcePageUrl = o.optString("sourcePageUrl", ""),
                downloadCallbackUrl = o.optString("downloadCallbackUrl", ""),
                licenseName = o.optString("licenseName", ""),
                licenseUrl = o.optString("licenseUrl", ""),
                category = o.optString("category", WallpaperCategory.NATURE.displayName),
                tagsCsv = o.optString("tagsCsv", ""),
                dominantColorHex = o.optString("dominantColorHex", "#14161D"),
                thumbUrl = thumb,
                previewUrl = o.optString("previewUrl", full),
                fullUrl = full,
                width = o.optInt("width", 1080),
                height = o.optInt("height", 1920),
                fileSizeBytes = o.optLong("file_size", o.optLong("fileSizeBytes", 0L)),
                mimeType = o.optString("mimeType", "image/jpeg"),
                qualityTier = o.optString("qualityTier", "FULL_HD"),
                feedTag = o.optString("feedTag", WallpaperFeedMode.TRENDING.name),
                popularityScore = o.optLong("popularityScore", 100L),
                isDailyNew = o.optBoolean("isDailyNew", false),
                isTrending = o.optBoolean("isTrending", false),
                isLatest = o.optBoolean("isLatest", false),
                cachedAtMs = o.optLong("cachedAtMs", System.currentTimeMillis())
            )
            if (!WallpaperSfwGuard.shouldPurgeCachedEntity(entity)) {
                out += entity
            }
        }
        return out
    }
}
