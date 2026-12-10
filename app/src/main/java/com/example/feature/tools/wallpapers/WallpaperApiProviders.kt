package com.example.feature.tools.wallpapers

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.local.PreferencesRepository
import com.example.data.local.WallpaperEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class WallpaperFetchOutcome(
    val items: List<WallpaperEntity>,
    val activeSource: WallpaperSourceId?,
    val healthSnapshot: List<SourceHealthStatus>,
    val note: String = ""
)

/**
 * Shared low-bandwidth optimized OkHttp & Coil ImageLoader for Wallpaper Studio:
 * - User-Agent: A2Z-DroidHub/1.0 (Android)
 * - Accept: image/webp, image/jpeg
 * - Dispatcher: maxRequestsPerHost = 3, maxRequests = 6 (ultra-fast on slow networks)
 * - 150 MB persistent disk cache + 25% memory cache + hardware bitmaps enabled
 */
object WallpaperNetworkAndImageCache {
    const val USER_AGENT = "A2Z-DroidHub/1.0 (Android)"
    private const val IMAGE_ACCEPT = "image/webp,image/jpeg,image/*;q=0.8"
    private const val DISK_CACHE_BYTES = 150L * 1024L * 1024L // 150 MB

    @Volatile
    private var sharedHttpClient: OkHttpClient? = null

    @Volatile
    private var sharedImageLoader: ImageLoader? = null

    fun getHttpClient(baseClient: OkHttpClient? = null): OkHttpClient {
        sharedHttpClient?.let { return it }
        synchronized(this) {
            sharedHttpClient?.let { return it }
            val dispatcher = Dispatcher().apply {
                maxRequests = 6
                maxRequestsPerHost = 3
            }
            val headerInterceptor = Interceptor { chain ->
                val req = chain.request()
                val builder = req.newBuilder()
                    .header("User-Agent", USER_AGENT)
                if (req.header("Accept") == null) {
                    builder.header("Accept", IMAGE_ACCEPT)
                }
                chain.proceed(builder.build())
            }
            val builder = (baseClient?.newBuilder() ?: OkHttpClient.Builder())
            builder.interceptors().clear()
            val built = builder
                .dispatcher(dispatcher)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .addInterceptor(headerInterceptor)
                .build()
            sharedHttpClient = built
            return built
        }
    }

    fun getImageLoader(context: Context): ImageLoader {
        sharedImageLoader?.let { return it }
        synchronized(this) {
            sharedImageLoader?.let { return it }
            val appCtx = context.applicationContext
            val diskDir = File(appCtx.cacheDir, "wallpaper_image_cache")
            val loader = ImageLoader.Builder(appCtx)
                .okHttpClient { getHttpClient() }
                .allowHardware(true)
                .memoryCache {
                    MemoryCache.Builder(appCtx)
                        .maxSizePercent(0.25)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(diskDir)
                        .maxSizeBytes(DISK_CACHE_BYTES)
                        .build()
                }
                .crossfade(200)
                .respectCacheHeaders(false)
                .build()
            sharedImageLoader = loader
            return loader
        }
    }

    fun getFeedCacheDir(context: Context): File =
        File(context.applicationContext.cacheDir, "wallpaper_feed_cache").apply {
            if (!exists()) mkdirs()
        }

    fun getTotalCacheBytes(context: Context): Long {
        val appCtx = context.applicationContext
        val imgDir = File(appCtx.cacheDir, "wallpaper_image_cache")
        val feedDir = File(appCtx.cacheDir, "wallpaper_feed_cache")
        val shareDir = File(appCtx.cacheDir, "shared_wallpapers")
        return folderSize(imgDir) + folderSize(feedDir) + folderSize(shareDir)
    }

    fun clearAllWallpaperCaches(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            sharedImageLoader?.memoryCache?.clear()
            sharedImageLoader?.diskCache?.clear()
        }
        runCatching { File(appCtx.cacheDir, "wallpaper_image_cache").deleteRecursively() }
        runCatching { File(appCtx.cacheDir, "wallpaper_feed_cache").deleteRecursively() }
        runCatching { File(appCtx.cacheDir, "shared_wallpapers").deleteRecursively() }
        runCatching { File(appCtx.cacheDir, "wp_downloads").deleteRecursively() }
    }

    private fun folderSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}

@Singleton
class WallpaperApiProviders @Inject constructor(
    @ApplicationContext private val context: Context,
    baseOkHttpClient: OkHttpClient,
    private val preferencesRepository: PreferencesRepository
) {
    private val httpClient: OkHttpClient = WallpaperNetworkAndImageCache.getHttpClient(baseOkHttpClient)

    private val healthMap = ConcurrentHashMap<WallpaperSourceId, SourceHealthStatus>().apply {
        WallpaperSourceId.entries.forEach { src ->
            put(src, SourceHealthStatus(source = src))
        }
    }

    fun getHealthSnapshot(enabledSources: Set<WallpaperSourceId> = WallpaperSourceId.entries.toSet()): List<SourceHealthStatus> =
        WallpaperSourceId.entries.map { src ->
            val current = healthMap[src] ?: SourceHealthStatus(source = src)
            if (src !in enabledSources) {
                current.copy(state = SourceState.DISABLED, message = "Disabled in Settings")
            } else if (current.state == SourceState.DISABLED) {
                current.copy(state = SourceState.READY, message = "Free · No API key required")
            } else {
                current
            }
        }

    fun parseEnabledSources(csv: String): Set<WallpaperSourceId> {
        val tokens = csv.split(",")
            .map { it.trim().uppercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
        val parsed = WallpaperSourceId.entries.filter { it.name in tokens }.toSet()
        return parsed.ifEmpty { WallpaperSourceId.entries.toSet() }
    }

    fun invalidateStaleFeedCacheIfNeeded() {
        runCatching {
            val cacheDir = WallpaperNetworkAndImageCache.getFeedCacheDir(context)
            val marker = File(cacheDir, "sfw_guard_v${WallpaperSfwGuard.GUARD_VERSION}.flag")
            if (!marker.exists()) {
                cacheDir.listFiles()?.forEach { f ->
                    if (f.name.startsWith("feed_") && f.name.endsWith(".json")) {
                        f.delete()
                    }
                }
                marker.writeText("v${WallpaperSfwGuard.GUARD_VERSION}")
            }
        }
    }

    fun readDailySpotlightCache(): List<WallpaperEntity> =
        readLocalFeedCache(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, "__daily_carousel__")

    fun readLocalFeedCache(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        query: String
    ): List<WallpaperEntity> {
        invalidateStaleFeedCacheIfNeeded()
        val file = getFeedCacheFile(category, feedMode, query)
        if (!file.exists()) return emptyList()
        val raw = runCatching { file.readText() }.getOrNull().orEmpty()
        if (raw.isBlank()) return emptyList()
        return WallpaperParsingAndValidation.deserializeEntitiesFromJson(raw)
            .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
    }

    private fun writeLocalFeedCache(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        query: String,
        items: List<WallpaperEntity>
    ) {
        if (items.isEmpty()) return
        runCatching {
            val file = getFeedCacheFile(category, feedMode, query)
            file.writeText(WallpaperParsingAndValidation.serializeEntitiesToJson(items.take(40)))
        }
    }

    private fun getFeedCacheFile(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        query: String
    ): File {
        val cleanQ = query.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").take(24)
        val name = "feed_${category.name}_${feedMode.name}_$cleanQ.json"
        return File(WallpaperNetworkAndImageCache.getFeedCacheDir(context), name)
    }

    /**
     * Fetches dedicated Daily Spotlight carousel wallpapers:
     * - Wallhaven `sorting=toplist&topRange=1d&purity=100` (auto-fallback to `3d` or `1w`)
     * - Merged with Bing Daily Wallpaper Archive for fresh daily spotlight picks
     */
    suspend fun fetchDailyTrendingCarousel(
        lowDataMode: Boolean = true,
        qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL
    ): List<WallpaperEntity> = withContext(Dispatchers.IO) {
        invalidateStaleFeedCacheIfNeeded()
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val enabled = parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())
        val items = mutableListOf<WallpaperEntity>()

        // Include 100% SFW curated portrait Male Anime showcase in Spotlight mix
        items += WallpaperSfwGuard.curatedMaleAnimeWallpapers(context.packageName).take(2)

        coroutineScope {
            val bingDef = async {
                if (WallpaperSourceId.BING in enabled) {
                    fetchBingDaily(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, page = 1).getOrNull().orEmpty().take(5)
                } else emptyList()
            }
            val whDef = async {
                if (WallpaperSourceId.WALLHAVEN in enabled) {
                    fetchWallhavenWithTopRangeFallback(
                        rawQuery = "",
                        category = WallpaperCategory.ALL,
                        page = 1,
                        qualityFilter = qualityFilter,
                        orientationFilter = WallpaperOrientationFilter.PORTRAIT,
                        lowDataMode = lowDataMode
                    ).take(8)
                } else emptyList()
            }
            items += whDef.await()
            items += bingDef.await()
        }

        if (items.size < 6 && WallpaperSourceId.WIKIMEDIA in enabled) {
            fetchWikimedia("nature mountain dark landscape", WallpaperCategory.NATURE, WallpaperFeedMode.TRENDING, 1)
                .getOrNull()
                ?.let { items += it.take(6) }
        }

        if (items.size < 4 && WallpaperSourceId.PICSUM in enabled) {
            fetchPicsum(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, 1, lowDataMode)
                .getOrNull()
                ?.let { items += it }
        }

        val deduplicated = WallpaperParsingAndValidation.deduplicateWallpapers(items)
            .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
            .map { it.copy(isTrending = true, isDailyNew = true) }
        if (deduplicated.isNotEmpty()) {
            writeLocalFeedCache(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, "__daily_carousel__", deduplicated)
        }
        deduplicated
    }

    /**
     * Parallel live search across Wallhaven + Openverse + NASA (400ms debounced from ViewModel),
     * strictly sanitized and enforcing Male Anime Only redirects.
     */
    suspend fun searchLiveParallel(
        query: String,
        page: Int,
        lowDataMode: Boolean,
        qualityFilter: WallpaperQualityFilter,
        orientationFilter: WallpaperOrientationFilter
    ): WallpaperFetchOutcome = withContext(Dispatchers.IO) {
        invalidateStaleFeedCacheIfNeeded()
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(query)
        val cleanQuery = sanitized.cleanQuery
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val enabled = parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())

        if (cleanQuery.isBlank()) {
            return@withContext WallpaperFetchOutcome(
                items = emptyList(),
                activeSource = null,
                healthSnapshot = getHealthSnapshot(enabled),
                note = if (sanitized.wasFiltered) WallpaperSfwGuard.FILTER_APPLIED_NOTICE else "Enter safe search keywords"
            )
        }

        val perPage = if (lowDataMode) 12 else 18
        val targetCat = if (sanitized.isAnimeQuery) WallpaperCategory.ANIME else WallpaperCategory.ALL
        val curatedAnimeMatches = if (sanitized.isAnimeQuery || WallpaperSfwGuard.CURATED_TRENDING_TAGS.any { it.equals(cleanQuery, ignoreCase = true) }) {
            val tokens = cleanQuery.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
            val allCurated = WallpaperSfwGuard.curatedMaleAnimeWallpapers(context.packageName)
            val matched = allCurated.filter { wp ->
                val text = "${wp.title} ${wp.tagsCsv}".lowercase(Locale.ROOT)
                tokens.any { it in text }
            }
            matched.ifEmpty { allCurated }
        } else emptyList()

        val (whRes, ovRes, nasaRes) = coroutineScope {
            val whDeferred = async {
                if (WallpaperSourceId.WALLHAVEN in enabled) {
                    fetchWallhaven(
                        rawQuery = cleanQuery,
                        category = targetCat,
                        feedMode = WallpaperFeedMode.TRENDING,
                        page = page,
                        qualityFilter = qualityFilter,
                        orientationFilter = orientationFilter,
                        lowDataMode = lowDataMode
                    )
                } else Result.success(emptyList())
            }
            val ovDeferred = async {
                if (WallpaperSourceId.OPENVERSE in enabled && !sanitized.isAnimeQuery) {
                    fetchOpenverse(cleanQuery, targetCat, WallpaperFeedMode.TRENDING, page, perPage)
                } else Result.success(emptyList())
            }
            val nasaDeferred = async {
                if (WallpaperSourceId.NASA in enabled && !sanitized.isAnimeQuery) {
                    fetchNasa(cleanQuery, targetCat, WallpaperFeedMode.TRENDING, page)
                } else Result.success(emptyList())
            }
            Triple(whDeferred.await(), ovDeferred.await(), nasaDeferred.await())
        }

        val combined = mutableListOf<WallpaperEntity>()
        combined += curatedAnimeMatches
        val used = mutableListOf<WallpaperSourceId>()
        val now = System.currentTimeMillis()

        listOf(
            WallpaperSourceId.WALLHAVEN to whRes,
            WallpaperSourceId.OPENVERSE to ovRes,
            WallpaperSourceId.NASA to nasaRes
        ).forEach { (src, res) ->
            if (res.isSuccess) {
                val filtered = res.getOrDefault(emptyList()).filter {
                    WallpaperSfwGuard.isSafeWallpaper(it) &&
                        WallpaperParsingAndValidation.matchesQualityFilter(it, qualityFilter) &&
                        WallpaperParsingAndValidation.matchesOrientation(it.width, it.height, orientationFilter)
                }
                if (filtered.isNotEmpty()) {
                    combined += filtered
                    used += src
                    healthMap[src] = SourceHealthStatus(
                        source = src,
                        state = SourceState.OK,
                        itemCount = filtered.size,
                        message = "Loaded ${filtered.size} SFW results",
                        lastCheckedMs = now
                    )
                }
            }
        }

        if (combined.isEmpty() && WallpaperSourceId.WIKIMEDIA in enabled && !sanitized.isAnimeQuery) {
            fetchWikimedia(cleanQuery, targetCat, WallpaperFeedMode.TRENDING, page).getOrNull()?.let { wm ->
                val safeWm = wm.filter { WallpaperSfwGuard.isSafeWallpaper(it) }
                if (safeWm.isNotEmpty()) {
                    combined += safeWm
                    used += WallpaperSourceId.WIKIMEDIA
                }
            }
        }

        val deduplicated = WallpaperParsingAndValidation.deduplicateWallpapers(combined)
            .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
        if (page == 1 && deduplicated.isNotEmpty()) {
            writeLocalFeedCache(targetCat, WallpaperFeedMode.TRENDING, cleanQuery, deduplicated)
        }

        val note = when {
            sanitized.wasFiltered -> WallpaperSfwGuard.FILTER_APPLIED_NOTICE
            deduplicated.isNotEmpty() -> {
                val names = used.distinct().joinToString(" + ") { it.displayName }.ifBlank { "Curated SFW Studio" }
                "Found ${deduplicated.size} SFW via $names"
            }
            else -> "No SFW results for \"$cleanQuery\" across active sources"
        }

        WallpaperFetchOutcome(
            items = deduplicated,
            activeSource = used.firstOrNull(),
            healthSnapshot = getHealthSnapshot(enabled),
            note = note
        )
    }

    suspend fun fetchFeed(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        query: String,
        page: Int,
        qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
        orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.ALL
    ): WallpaperFetchOutcome = withContext(Dispatchers.IO) {
        invalidateStaleFeedCacheIfNeeded()
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val lowDataMode = snap?.wallpaperLowDataMode ?: true
        val enabledSources = parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())

        if (query.isNotBlank()) {
            return@withContext searchLiveParallel(
                query = query,
                page = page,
                lowDataMode = lowDataMode,
                qualityFilter = qualityFilter,
                orientationFilter = orientationFilter
            )
        }

        val effectiveQuery = category.searchQuery
        val collected = mutableListOf<WallpaperEntity>()
        val usedSources = mutableListOf<WallpaperSourceId>()
        val now = System.currentTimeMillis()
        val targetCount = if (lowDataMode) 14 else 20

        // Always include safe, verified Male Anime portraits on page 1 for ALL and Male Anime
        if (page == 1 && (category == WallpaperCategory.ALL || category == WallpaperCategory.ANIME)) {
            collected += WallpaperSfwGuard.curatedMaleAnimeWallpapers(context.packageName, now)
        }

        val providerOrder = buildList {
            add(WallpaperSourceId.WALLHAVEN)
            if (category == WallpaperCategory.ANIME) {
                // Keep Male Anime strictly to curated + Wallhaven/Openverse male-anime queries (never random landscape stock)
                add(WallpaperSourceId.OPENVERSE)
            } else {
                if (category == WallpaperCategory.ALL || category == WallpaperCategory.NATURE ||
                    feedMode == WallpaperFeedMode.TRENDING || feedMode == WallpaperFeedMode.DAILY_NEW
                ) {
                    add(WallpaperSourceId.BING)
                }
                if (category == WallpaperCategory.SPACE || category == WallpaperCategory.AMOLED) {
                    add(WallpaperSourceId.NASA)
                }
                add(WallpaperSourceId.OPENVERSE)
                add(WallpaperSourceId.WIKIMEDIA)
                if (category != WallpaperCategory.SPACE && category != WallpaperCategory.AMOLED) {
                    add(WallpaperSourceId.NASA)
                }
                add(WallpaperSourceId.PICSUM)
            }
        }.filter { it in enabledSources }

        for (source in providerOrder) {
            val currentHealth = healthMap[source]
            if (currentHealth != null && currentHealth.cooldownUntilMs > now) {
                continue
            }
            val result = when (source) {
                WallpaperSourceId.WALLHAVEN -> {
                    if (feedMode == WallpaperFeedMode.TRENDING) {
                        Result.success(
                            fetchWallhavenWithTopRangeFallback(
                                rawQuery = "",
                                category = category,
                                page = page,
                                qualityFilter = qualityFilter,
                                orientationFilter = orientationFilter,
                                lowDataMode = lowDataMode
                            )
                        )
                    } else {
                        fetchWallhaven(
                            rawQuery = "",
                            category = category,
                            feedMode = feedMode,
                            page = page,
                            qualityFilter = qualityFilter,
                            orientationFilter = orientationFilter,
                            lowDataMode = lowDataMode
                        )
                    }
                }
                WallpaperSourceId.BING -> fetchBingDaily(category, feedMode, page)
                WallpaperSourceId.OPENVERSE -> fetchOpenverse(effectiveQuery, category, feedMode, page, if (lowDataMode) 12 else 16)
                WallpaperSourceId.WIKIMEDIA -> fetchWikimedia(effectiveQuery, category, feedMode, page)
                WallpaperSourceId.NASA -> fetchNasa(
                    query = if (category == WallpaperCategory.SPACE || category == WallpaperCategory.AMOLED) "nebula galaxy deep space" else effectiveQuery,
                    category = category,
                    feedMode = feedMode,
                    page = page
                )
                WallpaperSourceId.PICSUM -> fetchPicsum(category, feedMode, page, lowDataMode)
            }

            if (result.isSuccess) {
                val rawItems = result.getOrDefault(emptyList())
                    .filter {
                        WallpaperSfwGuard.isSafeWallpaper(it) &&
                            WallpaperParsingAndValidation.matchesQualityFilter(it, qualityFilter) &&
                            WallpaperParsingAndValidation.matchesOrientation(it.width, it.height, orientationFilter)
                    }
                if (rawItems.isNotEmpty()) {
                    collected += rawItems
                    usedSources += source
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.OK,
                        itemCount = rawItems.size,
                        message = "Active · ${rawItems.size} SFW loaded",
                        lastCheckedMs = now
                    )
                } else {
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.OK,
                        itemCount = 0,
                        message = "0 matching on page $page; cascading",
                        lastCheckedMs = now
                    )
                }
            }

            val shouldAlsoMergeBing = page == 1 &&
                category == WallpaperCategory.ALL &&
                (feedMode == WallpaperFeedMode.TRENDING || feedMode == WallpaperFeedMode.DAILY_NEW) &&
                WallpaperSourceId.BING in enabledSources &&
                WallpaperSourceId.BING !in usedSources
            if (!shouldAlsoMergeBing && collected.size >= targetCount) break
        }

        val deduplicated = WallpaperParsingAndValidation.deduplicateWallpapers(collected)
            .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
        if (page == 1 && deduplicated.isNotEmpty()) {
            writeLocalFeedCache(category, feedMode, "", deduplicated)
        }

        val note = when {
            deduplicated.isNotEmpty() -> {
                val names = usedSources.distinct().joinToString(" · ") { it.displayName }.ifBlank { "Curated SFW Studio" }
                if (lowDataMode) "$names · Fast SFW" else "$names · HD SFW"
            }
            else -> "Showing cached SFW wallpapers · tap Refresh"
        }

        WallpaperFetchOutcome(
            items = deduplicated,
            activeSource = usedSources.firstOrNull(),
            healthSnapshot = getHealthSnapshot(enabledSources),
            note = note
        )
    }

    suspend fun fetchRandomBatch(
        category: WallpaperCategory = WallpaperCategory.ALL,
        qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL
    ): WallpaperFetchOutcome = withContext(Dispatchers.IO) {
        val page = (1..4).random()
        val outcome = fetchFeed(
            category = category,
            feedMode = WallpaperFeedMode.TRENDING,
            query = "",
            page = page,
            qualityFilter = qualityFilter
        )
        outcome.copy(items = outcome.items.shuffled())
    }

    suspend fun validateImageUrlReachable(url: String): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
        if (!WallpaperParsingAndValidation.isValidImageUrl(url)) {
            return@withContext false to null
        }
        if (url.startsWith("android.resource://")) {
            val ok = runCatching {
                context.contentResolver.openInputStream(android.net.Uri.parse(url))?.use { true } ?: false
            }.getOrDefault(false)
            return@withContext ok to (if (ok) "image/jpeg" else null)
        }
        val parsed = url.toHttpUrlOrNull() ?: return@withContext false to null
        val headReq = Request.Builder()
            .url(parsed)
            .head()
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .build()
        runCatching {
            httpClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val ct = resp.header("Content-Type")
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val okMime = WallpaperParsingAndValidation.isSupportedImageMime(ct)
                    val okSize = len == -1L || len >= 1024L
                    return@withContext (okMime && okSize) to ct
                }
            }
        }
        val rangeReq = Request.Builder()
            .url(parsed)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .header("Range", "bytes=0-127")
            .build()
        runCatching {
            httpClient.newCall(rangeReq).execute().use { resp ->
                val ct = resp.header("Content-Type")
                val ok = (resp.code == 200 || resp.code == 206) && WallpaperParsingAndValidation.isSupportedImageMime(ct)
                ok to ct
            }
        }.getOrDefault(false to null)
    }

    private fun fetchWallhavenWithTopRangeFallback(
        rawQuery: String,
        category: WallpaperCategory,
        page: Int,
        qualityFilter: WallpaperQualityFilter,
        orientationFilter: WallpaperOrientationFilter,
        lowDataMode: Boolean
    ): List<WallpaperEntity> {
        val ranges = listOf("1d", "3d", "1w")
        val accumulated = mutableListOf<WallpaperEntity>()
        for (range in ranges) {
            val res = fetchWallhaven(
                rawQuery = rawQuery,
                category = category,
                feedMode = WallpaperFeedMode.TRENDING,
                page = page,
                qualityFilter = qualityFilter,
                orientationFilter = orientationFilter,
                lowDataMode = lowDataMode,
                explicitTopRange = range
            )
            if (res.isSuccess) {
                accumulated += res.getOrDefault(emptyList())
                val dedup = WallpaperParsingAndValidation.deduplicateWallpapers(accumulated)
                if (dedup.size >= 10) {
                    return dedup
                }
            }
        }
        return WallpaperParsingAndValidation.deduplicateWallpapers(accumulated)
    }

    private fun fetchWallhaven(
        rawQuery: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int,
        qualityFilter: WallpaperQualityFilter,
        orientationFilter: WallpaperOrientationFilter,
        lowDataMode: Boolean,
        explicitTopRange: String? = null
    ): Result<List<WallpaperEntity>> {
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(rawQuery)
        val isMaleAnime = category == WallpaperCategory.ANIME || sanitized.isAnimeQuery
        val primaryQuery = WallpaperSfwGuard.buildWallhavenQuery(sanitized.cleanQuery, category)

        val primaryUrl = buildWallhavenSearchUrl(
            qText = primaryQuery,
            category = category,
            feedMode = feedMode,
            page = page,
            qualityFilter = qualityFilter,
            orientationFilter = orientationFilter,
            rawQueryBlank = sanitized.cleanQuery.isBlank(),
            explicitTopRange = explicitTopRange,
            ratiosOverride = null
        )
        val primary = executeGet(WallpaperSourceId.WALLHAVEN, primaryUrl) { body ->
            WallpaperParsingAndValidation.parseWallhavenSearchJson(
                rawJson = body,
                category = category,
                feedMode = feedMode,
                lowDataMode = lowDataMode,
                isMaleAnimeQuery = isMaleAnime
            )
        }
        if (primary.isSuccess && primary.getOrDefault(emptyList()).isNotEmpty()) {
            return primary
        }

        // For Male Anime, if strict multi-tag AND returned 0 items, cascade across strict male-anime fallbacks (never dropping +anime +male/+boy/+warrior or negative exclusions)
        if (primary.isSuccess && isMaleAnime) {
            for (fallbackQ in WallpaperSfwGuard.MALE_ANIME_FALLBACK_QUERIES) {
                val url = buildWallhavenSearchUrl(
                    qText = fallbackQ,
                    category = WallpaperCategory.ANIME,
                    feedMode = feedMode,
                    page = page,
                    qualityFilter = qualityFilter,
                    orientationFilter = orientationFilter,
                    rawQueryBlank = true,
                    explicitTopRange = explicitTopRange,
                    ratiosOverride = if (orientationFilter == WallpaperOrientationFilter.LANDSCAPE) "landscape" else "portrait"
                )
                val res = executeGet(WallpaperSourceId.WALLHAVEN, url) { body ->
                    WallpaperParsingAndValidation.parseWallhavenSearchJson(
                        rawJson = body,
                        category = WallpaperCategory.ANIME,
                        feedMode = feedMode,
                        lowDataMode = lowDataMode,
                        isMaleAnimeQuery = true
                    )
                }
                if (res.isSuccess && res.getOrDefault(emptyList()).isNotEmpty()) {
                    return res
                }
            }
            return primary
        }

        // Fallback 1: broader portrait ratio if strict phone ratios returned 0 items
        if (primary.isSuccess && orientationFilter != WallpaperOrientationFilter.LANDSCAPE) {
            val portraitUrl = buildWallhavenSearchUrl(
                qText = primaryQuery,
                category = category,
                feedMode = feedMode,
                page = page,
                qualityFilter = WallpaperQualityFilter.ALL,
                orientationFilter = orientationFilter,
                rawQueryBlank = sanitized.cleanQuery.isBlank(),
                explicitTopRange = explicitTopRange,
                ratiosOverride = "portrait"
            )
            val second = executeGet(WallpaperSourceId.WALLHAVEN, portraitUrl) { body ->
                WallpaperParsingAndValidation.parseWallhavenSearchJson(
                    rawJson = body,
                    category = category,
                    feedMode = feedMode,
                    lowDataMode = lowDataMode,
                    isMaleAnimeQuery = isMaleAnime
                )
            }
            if (second.isSuccess && second.getOrDefault(emptyList()).isNotEmpty()) {
                return second
            }
        }

        // Fallback 2: unrestricted aspect for narrow safe search terms (purity=100 + negative tags remain locked)
        if (primary.isSuccess) {
            val fallbackUrl = buildWallhavenSearchUrl(
                qText = primaryQuery,
                category = category,
                feedMode = feedMode,
                page = page,
                qualityFilter = WallpaperQualityFilter.ALL,
                orientationFilter = WallpaperOrientationFilter.ALL,
                rawQueryBlank = sanitized.cleanQuery.isBlank(),
                explicitTopRange = explicitTopRange,
                ratiosOverride = ""
            )
            return executeGet(WallpaperSourceId.WALLHAVEN, fallbackUrl) { body ->
                WallpaperParsingAndValidation.parseWallhavenSearchJson(
                    rawJson = body,
                    category = category,
                    feedMode = feedMode,
                    lowDataMode = lowDataMode,
                    isMaleAnimeQuery = isMaleAnime
                )
            }
        }
        return primary
    }

    private fun fetchBingDaily(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val idx = ((page - 1).coerceIn(0, 1)) * 8
        val url = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=$idx&n=8&mkt=en-US"
        return executeGet(WallpaperSourceId.BING, url) { body ->
            WallpaperParsingAndValidation.parseBingDailyJson(body, category, feedMode)
        }
    }

    private fun fetchOpenverse(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int,
        pageSize: Int = 16
    ): Result<List<WallpaperEntity>> {
        val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(
            rawQuery = query.ifBlank { "nature minimal dark" },
            category = category,
            includeNegativeFlags = true
        )
        val encoded = URLEncoder.encode(safeQuery, "UTF-8")
        val url = "https://api.openverse.org/v1/images/?q=$encoded&aspect_ratio=tall&mature=false&page_size=$pageSize&page=$page&format=json"
        return executeGet(WallpaperSourceId.OPENVERSE, url) { body ->
            WallpaperParsingAndValidation.parseOpenverseSearchJson(body, category, feedMode)
        }
    }

    private fun fetchWikimedia(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(
            rawQuery = query,
            category = category,
            includeNegativeFlags = true
        )
        val encoded = URLEncoder.encode("filetype:bitmap $safeQuery", "UTF-8")
        val offset = ((page - 1).coerceAtLeast(0)) * 16
        val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=16&gsroffset=$offset&prop=imageinfo&iiprop=url|size|mime|extmetadata&iiurlwidth=480&format=json"
        return executeGet(WallpaperSourceId.WIKIMEDIA, url) { body ->
            WallpaperParsingAndValidation.parseWikimediaSearchJson(body, category, feedMode)
        }
    }

    companion object {
        /**
         * Builds the strict SFW Wallhaven API URL (`purity=100`, locked category bits, and negative keywords).
         */
        fun buildWallhavenSearchUrl(
            qText: String,
            category: WallpaperCategory,
            feedMode: WallpaperFeedMode,
            page: Int,
            qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
            orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.PORTRAIT,
            rawQueryBlank: Boolean = true,
            explicitTopRange: String? = null,
            ratiosOverride: String? = null
        ): String {
            val enforcedQ = qText.trim().ifBlank { WallpaperSfwGuard.STRICT_NEGATIVE_QUERY_CLAUSE }
            val qParam = "&q=${URLEncoder.encode(enforcedQ, "UTF-8")}"
            val sorting = when (feedMode) {
                WallpaperFeedMode.TRENDING -> "toplist"
                WallpaperFeedMode.DAILY_NEW -> "date_added"
                WallpaperFeedMode.POPULAR -> "favorites"
                WallpaperFeedMode.LATEST -> "date_added"
            }
            val topRange = when {
                explicitTopRange != null && sorting == "toplist" -> "&topRange=$explicitTopRange"
                feedMode == WallpaperFeedMode.TRENDING -> "&topRange=1d"
                feedMode == WallpaperFeedMode.POPULAR -> "&topRange=1M"
                else -> ""
            }
            val ratiosValue = ratiosOverride ?: when (orientationFilter) {
                WallpaperOrientationFilter.LANDSCAPE -> "landscape"
                else -> "9x16,9x19,10x16"
            }
            val ratiosParam = if (ratiosValue.isNotBlank()) "&ratios=$ratiosValue" else ""
            val atleast = when (qualityFilter) {
                WallpaperQualityFilter.UHD_4K -> if (orientationFilter == WallpaperOrientationFilter.LANDSCAPE) "&atleast=3840x2160" else "&atleast=2160x3840"
                WallpaperQualityFilter.QHD_2K -> if (orientationFilter == WallpaperOrientationFilter.LANDSCAPE) "&atleast=2560x1440" else "&atleast=1440x2560"
                WallpaperQualityFilter.FULL_HD -> if (orientationFilter == WallpaperOrientationFilter.LANDSCAPE) "&atleast=1920x1080" else "&atleast=1080x1920"
                else -> ""
            }
            val colorParam = if (category.wallhavenColors.isNotBlank() && rawQueryBlank) {
                "&colors=${category.wallhavenColors}"
            } else ""
            val hasAnimeQueryIntent = WallpaperSfwGuard.sanitizeUserQuery(enforcedQ).isAnimeQuery
            val catsParam = if (category == WallpaperCategory.ANIME || hasAnimeQueryIntent) "010" else "100"

            return "https://wallhaven.cc/api/v1/search?categories=$catsParam&purity=100&sorting=$sorting$topRange$ratiosParam$atleast$colorParam$qParam&page=$page"
        }
    }

    private fun fetchNasa(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val encoded = URLEncoder.encode(query.ifBlank { "nebula galaxy" }, "UTF-8")
        val url = "https://images-api.nasa.gov/search?media_type=image&q=$encoded&page=$page&page_size=16"
        return executeGet(WallpaperSourceId.NASA, url) { body ->
            WallpaperParsingAndValidation.parseNasaSearchJson(body, category, feedMode)
        }
    }

    private fun fetchPicsum(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int,
        lowDataMode: Boolean
    ): Result<List<WallpaperEntity>> {
        val limit = if (lowDataMode) 12 else 16
        val url = "https://picsum.photos/v2/list?page=$page&limit=$limit"
        return executeGet(WallpaperSourceId.PICSUM, url) { body ->
            WallpaperParsingAndValidation.parsePicsumListJson(body, category, feedMode)
        }
    }

    private fun <T> executeGet(
        source: WallpaperSourceId,
        url: String,
        headers: Map<String, String> = emptyMap(),
        parser: (String) -> T
    ): Result<T> {
        val now = System.currentTimeMillis()
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .header("Accept", "application/json")
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 429) {
                    val retrySec = resp.header("Retry-After")?.toLongOrNull()?.coerceIn(15L, 600L) ?: 60L
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.RATE_LIMITED,
                        message = "Rate limit · cooling down ${retrySec}s",
                        lastCheckedMs = now,
                        cooldownUntilMs = now + retrySec * 1000L
                    )
                    error("HTTP 429 rate limited")
                }
                if (!resp.isSuccessful) {
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.ERROR,
                        message = "HTTP ${resp.code} unavailable",
                        lastCheckedMs = now,
                        cooldownUntilMs = now + 20_000L
                    )
                    error("HTTP ${resp.code}")
                }
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) error("Empty response")
                parser(bodyStr)
            }
        }.onFailure { err ->
            val prev = healthMap[source]
            if (prev?.state != SourceState.RATE_LIMITED) {
                healthMap[source] = SourceHealthStatus(
                    source = source,
                    state = SourceState.ERROR,
                    message = err.message?.take(60) ?: "Connection failed",
                    lastCheckedMs = now,
                    cooldownUntilMs = now + 15_000L
                )
            }
        }
    }
}
