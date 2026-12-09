package com.example.feature.tools.wallpapers

import androidx.compose.runtime.Immutable
import com.example.data.local.WallpaperEntity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class WallpaperCategory(
    val displayName: String,
    val fullTitle: String,
    val tagBadge: String,
    val searchQuery: String,
    val wallhavenQuery: String,
    val wallhavenColors: String = "",
    val wallhavenCategories: String = "110",
    val fallbackThumbUrl: String,
    val gradientColors: Pair<Long, Long>
) {
    ALL(
        displayName = "All",
        fullTitle = "All Categories",
        tagBadge = "4K · HD",
        searchQuery = "scenic dark minimal wallpaper",
        wallhavenQuery = "",
        fallbackThumbUrl = "https://picsum.photos/id/1015/360/640.webp",
        gradientColors = 0xFF6366F1L to 0xFF0EA5E9L
    ),
    AMOLED(
        displayName = "AMOLED",
        fullTitle = "AMOLED / Pure Black",
        tagBadge = "OLED · #000",
        searchQuery = "amoled black dark",
        wallhavenQuery = "amoled black dark",
        wallhavenColors = "000000",
        fallbackThumbUrl = "https://picsum.photos/id/1042/360/640.webp",
        gradientColors = 0xFF090A0FL to 0xFF4F46E5L
    ),
    NATURE(
        displayName = "Nature",
        fullTitle = "Nature",
        tagBadge = "4K Scenic",
        searchQuery = "nature mountain forest",
        wallhavenQuery = "nature mountain forest",
        fallbackThumbUrl = "https://picsum.photos/id/1018/360/640.webp",
        gradientColors = 0xFF065F46L to 0xFF10B981L
    ),
    CARS(
        displayName = "Cars",
        fullTitle = "Supercars & Bikes",
        tagBadge = "Auto · Moto",
        searchQuery = "supercar sports car motorcycle",
        wallhavenQuery = "supercar sports car motorcycle",
        fallbackThumbUrl = "https://picsum.photos/id/1071/360/640.webp",
        gradientColors = 0xFFB91C1CL to 0xFFF97316L
    ),
    ABSTRACT(
        displayName = "Abstract",
        fullTitle = "Abstract & 3D",
        tagBadge = "3D · Fluid",
        searchQuery = "abstract 3d render fluid",
        wallhavenQuery = "abstract 3d render fluid",
        fallbackThumbUrl = "https://picsum.photos/id/1069/360/640.webp",
        gradientColors = 0xFFBE185DL to 0xFF7C3AEDL
    ),
    ANIME(
        displayName = "Anime",
        fullTitle = "Anime",
        tagBadge = "Art · 2D",
        searchQuery = "anime",
        wallhavenQuery = "anime",
        wallhavenCategories = "010",
        fallbackThumbUrl = "https://picsum.photos/id/1039/360/640.webp",
        gradientColors = 0xFF7E22CEL to 0xFF2563EBL
    ),
    SPACE(
        displayName = "Space",
        fullTitle = "Space & Galaxy",
        tagBadge = "NASA · 4K",
        searchQuery = "space nebula galaxy",
        wallhavenQuery = "space nebula galaxy",
        fallbackThumbUrl = "https://picsum.photos/id/1022/360/640.webp",
        gradientColors = 0xFF1E1B4BL to 0xFF6366F1L
    ),
    MINIMAL(
        displayName = "Minimal",
        fullTitle = "Minimal",
        tagBadge = "Clean UI",
        searchQuery = "minimal minimalism simple",
        wallhavenQuery = "minimal minimalism simple",
        fallbackThumbUrl = "https://picsum.photos/id/1060/360/640.webp",
        gradientColors = 0xFF334155L to 0xFF0EA5E9L
    ),
    NEON(
        displayName = "Cyberpunk",
        fullTitle = "Cyberpunk & Neon",
        tagBadge = "Night Glow",
        searchQuery = "cyberpunk neon night",
        wallhavenQuery = "cyberpunk neon night",
        fallbackThumbUrl = "https://picsum.photos/id/1076/360/640.webp",
        gradientColors = 0xFF7E22CEL to 0xFF06B6D4L
    ),
    GAMING(
        displayName = "Gaming",
        fullTitle = "Gaming",
        tagBadge = "Esports · 4K",
        searchQuery = "gaming video game cyber",
        wallhavenQuery = "gaming video game cyber",
        fallbackThumbUrl = "https://picsum.photos/id/1079/360/640.webp",
        gradientColors = 0xFF5B21B6L to 0xFF1D4ED8L
    ),
    ARCHITECTURE(
        displayName = "City",
        fullTitle = "City & Architecture",
        tagBadge = "Urban · Night",
        searchQuery = "cityscape architecture night",
        wallhavenQuery = "cityscape architecture night",
        fallbackThumbUrl = "https://picsum.photos/id/1048/360/640.webp",
        gradientColors = 0xFF1E293BL to 0xFF4F46E5L
    ),
    AESTHETIC(
        displayName = "Aesthetic",
        fullTitle = "Aesthetic",
        tagBadge = "Pastel · Soft",
        searchQuery = "aesthetic gradient pastel",
        wallhavenQuery = "aesthetic gradient pastel",
        fallbackThumbUrl = "https://picsum.photos/id/1080/360/640.webp",
        gradientColors = 0xFF9D174DL to 0xFF818CF8L
    ),
    ANIMALS(
        displayName = "Wildlife",
        fullTitle = "Wildlife",
        tagBadge = "Wild · 4K",
        searchQuery = "wildlife animals panther lion",
        wallhavenQuery = "wildlife animals panther lion",
        fallbackThumbUrl = "https://picsum.photos/id/1024/360/640.webp",
        gradientColors = 0xFFB45309L to 0xFF4D7C0FL
    );

    companion object {
        val browsableCategories: List<WallpaperCategory> = listOf(
            AMOLED,
            NATURE,
            CARS,
            ABSTRACT,
            ANIME,
            SPACE,
            MINIMAL,
            NEON,
            GAMING,
            ARCHITECTURE,
            AESTHETIC,
            ANIMALS
        )

        val discoverChipCategories: List<WallpaperCategory> = listOf(
            ALL,
            AMOLED,
            NATURE,
            CARS,
            ABSTRACT,
            ANIME,
            SPACE,
            MINIMAL
        )

        fun matchesEntity(category: WallpaperCategory, entityCategory: String): Boolean {
            if (category == ALL) return true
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

enum class WallpaperSourceId(
    val displayName: String,
    val licenseSummary: String
) {
    WALLHAVEN("Wallhaven", "Public Wallhaven Archive (SFW, No Key)"),
    BING("Bing Daily", "Bing Daily Wallpaper Archive"),
    OPENVERSE("Openverse", "Creative Commons / Public Domain"),
    WIKIMEDIA("Wikimedia Commons", "CC0 / CC-BY / Public Domain"),
    NASA("NASA Images", "NASA Public Domain Archive"),
    PICSUM("Picsum Photos", "Fast WebP Photography Archive")
}

enum class SourceState { READY, OK, RATE_LIMITED, DISABLED, ERROR }

@Immutable
data class SourceHealthStatus(
    val source: WallpaperSourceId,
    val state: SourceState = SourceState.READY,
    val itemCount: Int = 0,
    val message: String = "Free · No API key required",
    val lastCheckedMs: Long = 0L,
    val cooldownUntilMs: Long = 0L
)

object WallpaperParsingAndValidation {

    private val htmlTagRegex = Regex("<[^>]*>")
    private val hexColorRegex = Regex("^#[0-9A-Fa-f]{6}$")
    private val supportedMimeTypes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")

    val TRENDING_SEARCH_KEYWORDS = listOf(
        "AMOLED",
        "Supercars",
        "Anime",
        "Minimal",
        "Cyberpunk",
        "Nature",
        "Space",
        "Dark 4K"
    )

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
        "FULL_HD" -> "HD"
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
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return false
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
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(data.length())
        for (i in 0 until data.length()) {
            val item = data.optJSONObject(i) ?: continue
            if (item.optString("purity", "sfw") != "sfw") continue
            val fullUrl = item.optString("path")
            val thumbs = item.optJSONObject("thumbs")
            val smallThumb = thumbs?.optString("small").orEmpty()
            val largeThumb = thumbs?.optString("large").orEmpty()
            val origThumb = thumbs?.optString("original").orEmpty()

            // 3-tier progressive URLs:
            // thumbUrl: tiny ~20-45KB for fast grid scrolling
            // previewUrl: medium ~140-260KB for crisp fast viewer display
            // fullUrl: original Full HD / 2K / 4K for HD download & apply
            val thumbUrl = if (lowDataMode) {
                smallThumb.ifBlank { largeThumb }.ifBlank { origThumb }
            } else {
                smallThumb.ifBlank { largeThumb }.ifBlank { origThumb }
            }
            val previewUrl = largeThumb.ifBlank { origThumb }.ifBlank { fullUrl }

            val mime = item.optString("file_type", "image/jpeg")
            val w = item.optInt("dimension_x", 0)
            val h = item.optInt("dimension_y", 0)
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl) || !isSupportedImageMime(mime)) continue
            if (!meetsMinResolution(w, h, 1080)) continue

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
            val catLabel = if (category == WallpaperCategory.ALL) {
                when {
                    item.optString("category").equals("anime", ignoreCase = true) -> "Anime"
                    dominantHex.equals("#000000", ignoreCase = true) -> "AMOLED"
                    else -> "Studio"
                }
            } else {
                category.displayName
            }
            val title = "$catLabel · #$whId"
            val tagsWithPalette = buildList {
                add(catLabel.lowercase(Locale.ROOT))
                if (category != WallpaperCategory.ALL) add(category.displayName.lowercase(Locale.ROOT))
                add("wallhaven")
                paletteHexes.forEach { add("hex:$it") }
            }.joinToString(",")

            out += WallpaperEntity(
                id = "wh_$whId",
                sourceProvider = WallpaperSourceId.WALLHAVEN.name,
                title = title,
                author = "Wallhaven #$whId",
                authorUrl = item.optString("short_url").ifBlank { item.optString("url") },
                sourcePageUrl = item.optString("url"),
                licenseName = WallpaperSourceId.WALLHAVEN.licenseSummary,
                licenseUrl = item.optString("url"),
                category = if (category == WallpaperCategory.ALL) catLabel else category.displayName,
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
            val copyright = cleanText(item.optString("copyright")).take(60).ifBlank { "Bing Daily Archive" }
            val hsh = item.optString("hsh").ifBlank { item.optString("startdate", "${i + 1}") }
            val catName = if (category == WallpaperCategory.ALL) "Nature" else category.displayName

            out += WallpaperEntity(
                id = "bing_$hsh",
                sourceProvider = WallpaperSourceId.BING.name,
                title = rawTitle,
                author = copyright,
                sourcePageUrl = item.optString("copyrightlink").takeIf { it.startsWith("http") } ?: "https://www.bing.com",
                downloadCallbackUrl = previewUrl,
                licenseName = WallpaperSourceId.BING.licenseSummary,
                licenseUrl = "https://www.bing.com",
                category = catName,
                tagsCsv = "daily,spotlight,nature,${catName.lowercase(Locale.ROOT)},hex:#14161D,hex:#38BDF8,hex:#34D399",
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
        }
        return out
    }

    fun parseOpenverseSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val results = runCatching {
            JSONObject(rawJson).optJSONArray("results")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(results.length())
        for (i in 0 until results.length()) {
            val item = results.optJSONObject(i) ?: continue
            val fullUrl = item.optString("url")
            val thumbUrl = item.optString("thumbnail").ifBlank { fullUrl }
            val w = item.optInt("width", 1080).let { if (it <= 0) 1080 else it }
            val h = item.optInt("height", 1920).let { if (it <= 0) 1920 else it }
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl) || !meetsMinResolution(w, h, 1080)) continue

            val ovId = item.optString("id").ifBlank { "${fullUrl.hashCode()}" }
            val title = cleanText(item.optString("title")).take(54).ifBlank { "${category.displayName} Frame" }
            val creator = cleanText(item.optString("creator")).ifBlank { "Openverse Creator" }
            val license = item.optString("license", "cc0").uppercase(Locale.ROOT)
            val tier = classifyQualityTier(w, h)

            out += WallpaperEntity(
                id = "ov_$ovId",
                sourceProvider = WallpaperSourceId.OPENVERSE.name,
                title = title,
                author = creator,
                authorUrl = item.optString("creator_url"),
                sourcePageUrl = item.optString("foreign_landing_url"),
                licenseName = "Openverse $license",
                licenseUrl = item.optString("license_url"),
                category = category.displayName,
                tagsCsv = "${category.displayName.lowercase(Locale.ROOT)},openverse",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = fullUrl,
                fullUrl = fullUrl,
                width = w,
                height = h,
                qualityTier = tier,
                feedTag = feedMode.name,
                popularityScore = 480L - i * 3L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
        }
        return out
    }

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
            if (!isValidImageUrl(fullUrl) || !isValidImageUrl(thumbUrl) || !meetsMinResolution(w, h, 1080)) continue

            // Medium 1440px preview derived cleanly from Wikimedia thumbnail URL
            val previewUrl = if (thumbUrl.contains("/480px-")) {
                thumbUrl.replace("/480px-", "/1440px-")
            } else {
                fullUrl
            }

            val ext = info.optJSONObject("extmetadata")
            val rawTitle = page.optString("title").removePrefix("File:")
                .substringBeforeLast('.')
                .replace('_', ' ')
                .take(54)
                .ifBlank { "${category.displayName} Commons" }
            val artist = cleanText(ext?.optJSONObject("Artist")?.optString("value")).take(40)
                .ifBlank { "Wikimedia Contributor" }
            val license = cleanText(ext?.optJSONObject("LicenseShortName")?.optString("value"))
                .ifBlank { "Creative Commons / PD" }
            val licenseUrl = ext?.optJSONObject("LicenseUrl")?.optString("value").orEmpty()
            val pageUrl = info.optString("descriptionurl")
            val tier = classifyQualityTier(w, h)

            out += WallpaperEntity(
                id = "wm_$key",
                sourceProvider = WallpaperSourceId.WIKIMEDIA.name,
                title = rawTitle,
                author = artist,
                sourcePageUrl = pageUrl,
                licenseName = license,
                licenseUrl = licenseUrl.ifBlank { pageUrl },
                category = category.displayName,
                tagsCsv = "${category.displayName.lowercase(Locale.ROOT)},wikimedia",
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
        }
        return out
    }

    fun parseNasaSearchJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val items = runCatching {
            JSONObject(rawJson).optJSONObject("collection")?.optJSONArray("items")
        }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(items.length())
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
            val highResUrl = when {
                smallThumbUrl.contains("~thumb.") -> smallThumbUrl.replace("~thumb.", "~large.")
                smallThumbUrl.contains("~small.") -> smallThumbUrl.replace("~small.", "~large.")
                else -> smallThumbUrl
            }
            val mediumUrl = when {
                smallThumbUrl.contains("~thumb.") -> smallThumbUrl.replace("~thumb.", "~medium.")
                else -> highResUrl
            }
            val title = cleanText(meta.optString("title")).take(54).ifBlank { "NASA Deep Space #$nasaId" }
            val photographer = cleanText(meta.optString("photographer")).ifBlank { "NASA Public Domain" }
            out += WallpaperEntity(
                id = "nasa_$nasaId",
                sourceProvider = WallpaperSourceId.NASA.name,
                title = title,
                author = photographer,
                sourcePageUrl = "https://images.nasa.gov/details/$nasaId",
                licenseName = WallpaperSourceId.NASA.licenseSummary,
                licenseUrl = "https://www.nasa.gov/multimedia/guidelines/index.html",
                category = if (category == WallpaperCategory.ALL) WallpaperCategory.SPACE.displayName else category.displayName,
                tagsCsv = "space,cosmos,nasa,${category.displayName.lowercase(Locale.ROOT)},hex:#0B0C10,hex:#312E81,hex:#38BDF8",
                dominantColorHex = "#0B0C10",
                thumbUrl = smallThumbUrl,
                previewUrl = mediumUrl,
                fullUrl = highResUrl,
                width = 1920,
                height = 1080,
                qualityTier = "FULL_HD",
                feedTag = feedMode.name,
                popularityScore = 520L - i * 4L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
        }
        return out
    }

    fun parsePicsumListJson(
        rawJson: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        nowMs: Long = System.currentTimeMillis()
    ): List<WallpaperEntity> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = ArrayList<WallpaperEntity>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val pid = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            val w = item.optInt("width", 1080)
            val h = item.optInt("height", 1920)
            val rawDownloadUrl = item.optString("download_url")
            if (!isValidImageUrl(rawDownloadUrl) || !meetsMinResolution(w, h, 1080)) continue

            val thumbUrl = "https://picsum.photos/id/$pid/360/640.webp"
            val previewUrl = "https://picsum.photos/id/$pid/720/1280.webp"
            val fullUrl = "https://picsum.photos/id/$pid/1080/1920.jpg"
            val author = item.optString("author").ifBlank { "Curated Photographer" }
            val tier = classifyQualityTier(w, h)

            out += WallpaperEntity(
                id = "ps_$pid",
                sourceProvider = WallpaperSourceId.PICSUM.name,
                title = "Studio Frame #$pid · $author",
                author = author,
                sourcePageUrl = item.optString("url"),
                licenseName = WallpaperSourceId.PICSUM.licenseSummary,
                licenseUrl = item.optString("url"),
                category = category.displayName,
                tagsCsv = "curated,photography,${category.displayName.lowercase(Locale.ROOT)}",
                dominantColorHex = "#14161D",
                thumbUrl = thumbUrl,
                previewUrl = previewUrl,
                fullUrl = fullUrl,
                width = 1080,
                height = 1920,
                qualityTier = tier,
                feedTag = feedMode.name,
                popularityScore = 340L - i * 2L,
                isDailyNew = feedMode == WallpaperFeedMode.DAILY_NEW,
                isTrending = feedMode == WallpaperFeedMode.TRENDING,
                isLatest = feedMode == WallpaperFeedMode.LATEST,
                validatedAtMs = nowMs,
                cachedAtMs = nowMs
            )
        }
        return out
    }

    fun serializeEntitiesToJson(items: List<WallpaperEntity>): String {
        val arr = JSONArray()
        items.forEach { e ->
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
            out += WallpaperEntity(
                id = id,
                sourceProvider = o.optString("sourceProvider", WallpaperSourceId.WALLHAVEN.name),
                title = o.optString("title", "Wallpaper"),
                author = o.optString("author", ""),
                authorUrl = o.optString("authorUrl", ""),
                sourcePageUrl = o.optString("sourcePageUrl", ""),
                downloadCallbackUrl = o.optString("downloadCallbackUrl", ""),
                licenseName = o.optString("licenseName", ""),
                licenseUrl = o.optString("licenseUrl", ""),
                category = o.optString("category", "All"),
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
        }
        return out
    }
}
