package com.example.feature.tools.wallpapers

import android.content.Context
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.local.PreferencesRepository
import com.example.data.local.WallpaperEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import com.example.core.network.InMemoryLruCache
import com.example.core.network.SourceCircuitBreaker
import java.io.File
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.util.ArrayDeque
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
 * Sliding-window client-side rate limiter capping Wallhaven API calls to <= 45 requests / 60s.
 */
class WallhavenRateLimiter(
    private val maxRequestsPerMinute: Int = 45,
    private val windowMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val timestamps = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clockMs()
        pruneOld(now)
        if (timestamps.size >= maxRequestsPerMinute) return false
        timestamps.addLast(now)
        return true
    }

    @Synchronized
    fun remainingInWindow(): Int {
        pruneOld(clockMs())
        return (maxRequestsPerMinute - timestamps.size).coerceAtLeast(0)
    }

    @Synchronized
    fun millisUntilNextSlot(): Long {
        val now = clockMs()
        pruneOld(now)
        if (timestamps.size < maxRequestsPerMinute) return 0L
        val oldest = timestamps.peekFirst() ?: return 0L
        return ((oldest + windowMs) - now).coerceAtLeast(0L)
    }

    private fun pruneOld(now: Long) {
        val cutoff = now - windowMs
        while (timestamps.isNotEmpty() && timestamps.peekFirst() <= cutoff) {
            timestamps.removeFirst()
        }
    }
}

/**
 * Shared low-bandwidth optimized OkHttp & Coil ImageLoader for Wallpaper Studio:
 * - 150 MB persistent disk cache + 25% memory cache + hardware bitmaps enabled
 * - Max 3 requests per host, 6 total requests for smooth 120Hz scrolling
 */
object WallpaperNetworkAndImageCache {
    const val USER_AGENT = "A2Z-DroidHub/2.1 (Android)"
    private const val IMAGE_ACCEPT = "image/webp,image/jpeg,image/png,*/*;q=0.8"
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
                maxRequests = 20
                maxRequestsPerHost = 6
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
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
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
                        .maxSizePercent(0.20)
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
    private val preferencesRepository: PreferencesRepository,
    private val faceFilter: WallpaperFaceFilter
) {
    private val httpClient: OkHttpClient = WallpaperNetworkAndImageCache.getHttpClient(baseOkHttpClient)
    val wallhavenRateLimiter = WallhavenRateLimiter(maxRequestsPerMinute = 45)
    private val feedMemoryCache = InMemoryLruCache<String, WallpaperFetchOutcome>(
        maxEntries = 64,
        defaultTtlMs = 10 * 60_000L
    )
    private val sourceBreaker = SourceCircuitBreaker(
        failureThreshold = 3,
        baseCooldownMs = 20_000L,
        maxCooldownMs = 5 * 60_000L
    )

    private val healthMap = ConcurrentHashMap<WallpaperSourceId, SourceHealthStatus>().apply {
        WallpaperSourceId.entries.forEach { src ->
            put(src, SourceHealthStatus(source = src))
        }
    }

    /**
     * Returns source health statuses, auto-hiding unhealthy/404 optional sources (such as 404 GitHub JSON)
     * so Settings and UI chips stay clean and honest.
     */
    fun getHealthSnapshot(
        enabledSources: Set<WallpaperSourceId> = WallpaperSourceId.entries.toSet(),
        includeHidden: Boolean = false
    ): List<SourceHealthStatus> =
        WallpaperSourceId.entries.mapNotNull { src ->
            val current = healthMap[src] ?: SourceHealthStatus(source = src)
            if (!includeHidden && current.autoHidden) {
                return@mapNotNull null
            }
            if (src !in enabledSources) {
                current.copy(state = SourceState.DISABLED, message = "Paused in Settings")
            } else if (current.state == SourceState.DISABLED) {
                current.copy(state = SourceState.READY, message = "Free · Keyless public source")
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
            val marker = File(cacheDir, "family_guard_v${WallpaperSfwGuard.GUARD_VERSION}.flag")
            if (!marker.exists()) {
                cacheDir.listFiles()?.forEach { f ->
                    if ((f.name.startsWith("feed_") && f.name.endsWith(".json")) ||
                        f.name.startsWith("sfw_guard_v")
                    ) {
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
     * Prefetches lightweight grid thumbnails into Coil memory+disk cache ahead of scroll.
     */
    fun prefetchThumbnails(items: List<WallpaperEntity>, maxCount: Int = 10) {
        if (items.isEmpty()) return
        val loader = WallpaperNetworkAndImageCache.getImageLoader(context)
        items.take(maxCount).forEach { wp ->
            if (WallpaperParsingAndValidation.isValidImageUrl(wp.thumbUrl)) {
                val req = ImageRequest.Builder(context)
                    .data(wp.thumbUrl)
                    .size(360, 640)
                    .allowHardware(true)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .build()
                loader.enqueue(req)
            }
        }
    }

    /**
     * Fetches Daily Featured Spotlight combining Bing Daily (`mkt=en-IN`), NASA, Wallhaven SFW General,
     * and optional GitHub curated JSON.
     */
    suspend fun fetchDailyTrendingCarousel(
        lowDataMode: Boolean = true,
        qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL
    ): List<WallpaperEntity> = withContext(Dispatchers.IO) {
        invalidateStaleFeedCacheIfNeeded()
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val enabled = parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())
        val reportedIds = snap?.wallpaperReportedIds ?: emptySet()
        val items = mutableListOf<WallpaperEntity>()

        coroutineScope {
            val bingDef = async {
                if (WallpaperSourceId.BING in enabled) {
                    fetchBingDaily(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, page = 1).getOrNull().orEmpty().take(8)
                } else emptyList()
            }
            val githubDef = async {
                if (WallpaperSourceId.GITHUB_CURATED in enabled) {
                    fetchGitHubCurated(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING).getOrNull().orEmpty().take(6)
                } else emptyList()
            }
            val whDef = async {
                if (WallpaperSourceId.WALLHAVEN in enabled) {
                    fetchWallhavenWithTopRangeFallback(
                        rawQuery = "",
                        category = WallpaperCategory.NATURE,
                        page = 1,
                        qualityFilter = qualityFilter,
                        orientationFilter = WallpaperOrientationFilter.PORTRAIT,
                        lowDataMode = lowDataMode
                    ).take(8)
                } else emptyList()
            }
            val nasaDef = async {
                if (WallpaperSourceId.NASA in enabled) {
                    fetchNasa(termIndex = 0, category = WallpaperCategory.SPACE, feedMode = WallpaperFeedMode.TRENDING, page = 1)
                        .getOrNull().orEmpty().take(4)
                } else emptyList()
            }
            items += bingDef.await()
            items += githubDef.await()
            items += whDef.await()
            items += nasaDef.await()
        }

        if (items.size < 6 && WallpaperSourceId.WIKIMEDIA in enabled) {
            fetchWikimedia("", WallpaperCategory.MOUNTAINS, WallpaperFeedMode.TRENDING, 1)
                .getOrNull()
                ?.let { items += it.take(6) }
        }

        if (items.size < 4 && WallpaperSourceId.PICSUM in enabled) {
            fetchPicsum(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, 1)
                .getOrNull()
                ?.let { items += it.take(6) }
        }

        val cleanCandidates = WallpaperParsingAndValidation.deduplicateWallpapers(items)
            .filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) }
        val hidePeople = snap?.wallpaperHidePeopleEnabled ?: false
        val faceFiltered = faceFilter.filterOutFaces(cleanCandidates, enabled = hidePeople)
            .map { it.copy(isTrending = true, isDailyNew = true) }

        if (faceFiltered.isNotEmpty()) {
            writeLocalFeedCache(WallpaperCategory.ALL, WallpaperFeedMode.TRENDING, "__daily_carousel__", faceFiltered)
            prefetchThumbnails(faceFiltered, maxCount = 8)
        }
        faceFiltered
    }

    /**
     * Live search strictly constrained by family-safe allowlist across NASA, Wallhaven, Wikimedia Commons, and GitHub Curated.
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
        val reportedIds = snap?.wallpaperReportedIds ?: emptySet()
        val hidePeople = snap?.wallpaperHidePeopleEnabled ?: false

        if (cleanQuery.isBlank()) {
            return@withContext WallpaperFetchOutcome(
                items = emptyList(),
                activeSource = null,
                healthSnapshot = getHealthSnapshot(enabled),
                note = if (sanitized.wasFiltered) WallpaperSfwGuard.UNSUPPORTED_SEARCH_NOTICE else "Enter a search term"
            )
        }

        val searchCacheKey = "search|${cleanQuery.lowercase(Locale.ROOT)}|$page|$qualityFilter|$orientationFilter|$hidePeople"
        if (page == 1) {
            feedMemoryCache.get(searchCacheKey)?.let { cached ->
                val filteredCached = cached.items.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) }
                if (filteredCached.isNotEmpty()) {
                    return@withContext cached.copy(
                        items = filteredCached,
                        healthSnapshot = getHealthSnapshot(enabled)
                    )
                }
            }
        }

        val lowerQ = cleanQuery.lowercase(Locale.ROOT)
        val matchedCategory = WallpaperCategory.browsableCategories.firstOrNull { cat ->
            cat.displayName.equals(cleanQuery, ignoreCase = true) ||
                lowerQ in cat.searchQuery.lowercase(Locale.ROOT)
        } ?: WallpaperCategory.ALL

        val isSpaceQuery = listOf("space", "nebula", "galaxy", "stars", "moon", "mars", "earth", "planet", "rocket", "nasa", "cosmos")
            .any { lowerQ.contains(it) }

        val sourceResults: List<Pair<WallpaperSourceId, Result<List<WallpaperEntity>>>> = coroutineScope {
            val whDeferred = async {
                WallpaperSourceId.WALLHAVEN to if (WallpaperSourceId.WALLHAVEN in enabled && !sourceBreaker.isOpen(WallpaperSourceId.WALLHAVEN.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchWallhaven(
                            rawQuery = cleanQuery,
                            category = matchedCategory,
                            feedMode = WallpaperFeedMode.TRENDING,
                            page = page,
                            qualityFilter = qualityFilter,
                            orientationFilter = orientationFilter,
                            lowDataMode = lowDataMode
                        )
                    } ?: Result.failure(SocketTimeoutException("Wallhaven timed out"))
                } else Result.success(emptyList())
            }
            val ovDeferred = async {
                WallpaperSourceId.OPENVERSE to if (WallpaperSourceId.OPENVERSE in enabled && !sourceBreaker.isOpen(WallpaperSourceId.OPENVERSE.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchOpenverse(cleanQuery, matchedCategory, WallpaperFeedMode.TRENDING, page)
                    } ?: Result.failure(SocketTimeoutException("Openverse timed out"))
                } else Result.success(emptyList())
            }
            val lxDeferred = async {
                WallpaperSourceId.LEXICA to if (page == 1 && WallpaperSourceId.LEXICA in enabled && !sourceBreaker.isOpen(WallpaperSourceId.LEXICA.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchLexica(cleanQuery, matchedCategory, WallpaperFeedMode.TRENDING)
                    } ?: Result.failure(SocketTimeoutException("Lexica timed out"))
                } else Result.success(emptyList())
            }
            val wmDeferred = async {
                WallpaperSourceId.WIKIMEDIA to if (WallpaperSourceId.WIKIMEDIA in enabled && !sourceBreaker.isOpen(WallpaperSourceId.WIKIMEDIA.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchWikimedia(cleanQuery, matchedCategory, WallpaperFeedMode.TRENDING, page)
                    } ?: Result.failure(SocketTimeoutException("Wikimedia timed out"))
                } else Result.success(emptyList())
            }
            val articDeferred = async {
                WallpaperSourceId.ARTIC to if (WallpaperSourceId.ARTIC in enabled && !sourceBreaker.isOpen(WallpaperSourceId.ARTIC.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchArtic(cleanQuery, matchedCategory, WallpaperFeedMode.TRENDING, page)
                    } ?: Result.failure(SocketTimeoutException("Art Institute timed out"))
                } else Result.success(emptyList())
            }
            val nasaDeferred = async {
                WallpaperSourceId.NASA to if (isSpaceQuery && WallpaperSourceId.NASA in enabled && !sourceBreaker.isOpen(WallpaperSourceId.NASA.name)) {
                    withTimeoutOrNull(SEARCH_SOURCE_TIMEOUT_MS) {
                        fetchNasaWithQuery(cleanQuery, matchedCategory, WallpaperFeedMode.TRENDING, page)
                    } ?: Result.failure(SocketTimeoutException("NASA timed out"))
                } else Result.success(emptyList())
            }
            listOf(
                whDeferred.await(),
                lxDeferred.await(),
                ovDeferred.await(),
                wmDeferred.await(),
                articDeferred.await(),
                nasaDeferred.await()
            )
        }

        val perSourceBuckets = mutableListOf<List<WallpaperEntity>>()
        val used = mutableListOf<WallpaperSourceId>()
        val now = System.currentTimeMillis()

        sourceResults.forEach { (src, res) ->
            if (res.isSuccess) {
                val filtered = res.getOrDefault(emptyList()).filter {
                    !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) &&
                        WallpaperParsingAndValidation.matchesQualityFilter(it, qualityFilter) &&
                        WallpaperParsingAndValidation.matchesOrientation(it.width, it.height, orientationFilter)
                }
                if (filtered.isNotEmpty()) {
                    perSourceBuckets += filtered
                    used += src
                    healthMap[src] = SourceHealthStatus(
                        source = src,
                        state = SourceState.OK,
                        itemCount = filtered.size,
                        message = "Active · ${filtered.size} loaded",
                        lastCheckedMs = now
                    )
                }
            }
        }

        val interleaved = interleaveBuckets(perSourceBuckets)
        val dedup = WallpaperParsingAndValidation.deduplicateWallpapers(interleaved)
        val faceFiltered = faceFilter.filterOutFaces(dedup, enabled = hidePeople)
        if (page == 1 && faceFiltered.isNotEmpty()) {
            writeLocalFeedCache(matchedCategory, WallpaperFeedMode.TRENDING, cleanQuery, faceFiltered)
            prefetchThumbnails(faceFiltered, maxCount = 12)
        }

        val anyTimedOut = sourceResults.any { (_, res) ->
            res.exceptionOrNull() is SocketTimeoutException ||
                res.exceptionOrNull()?.message?.contains("timed out", ignoreCase = true) == true
        }
        val activeSearchSources = listOf(
            WallpaperSourceId.WALLHAVEN,
            WallpaperSourceId.OPENVERSE,
            WallpaperSourceId.LEXICA,
            WallpaperSourceId.WIKIMEDIA,
            WallpaperSourceId.ARTIC
        )
        val allSourcesCooling = activeSearchSources.all { it !in enabled || sourceBreaker.isOpen(it.name) }

        val note = when {
            sanitized.wasFiltered -> WallpaperSfwGuard.FILTER_APPLIED_NOTICE
            faceFiltered.isNotEmpty() -> {
                val names = used.distinct().joinToString(" + ") { it.displayName }
                "Found ${faceFiltered.size} via $names"
            }
            anyTimedOut -> "Search timed out — check your connection & tap Retry"
            allSourcesCooling -> "Sources temporarily unavailable · retry in a moment"
            else -> "No child-safe results for \"$cleanQuery\""
        }

        val outcome = WallpaperFetchOutcome(
            items = faceFiltered,
            activeSource = used.firstOrNull(),
            healthSnapshot = getHealthSnapshot(enabled),
            note = note
        )
        if (page == 1 && faceFiltered.isNotEmpty()) {
            feedMemoryCache.put(searchCacheKey, outcome)
        }
        outcome
    }

    private fun interleaveBuckets(buckets: List<List<WallpaperEntity>>): List<WallpaperEntity> {
        if (buckets.size <= 1) return buckets.firstOrNull().orEmpty()
        val maxLen = buckets.maxOfOrNull { it.size } ?: 0
        val out = ArrayList<WallpaperEntity>()
        for (idx in 0 until maxLen) {
            for (b in buckets) {
                if (idx < b.size) out += b[idx]
            }
        }
        return out
    }

    suspend fun fetchFeed(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        query: String,
        page: Int,
        qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
        orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.PORTRAIT
    ): WallpaperFetchOutcome = withContext(Dispatchers.IO) {
        invalidateStaleFeedCacheIfNeeded()
        val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
        val lowDataMode = snap?.wallpaperLowDataMode ?: true
        val enabledSources = parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())
        val reportedIds = snap?.wallpaperReportedIds ?: emptySet()

        if (query.isNotBlank()) {
            return@withContext searchLiveParallel(
                query = query,
                page = page,
                lowDataMode = lowDataMode,
                qualityFilter = qualityFilter,
                orientationFilter = orientationFilter
            )
        }

        val feedCacheKey = "feed|${category.name}|${feedMode.name}|$page|$qualityFilter|$orientationFilter"
        feedMemoryCache.get(feedCacheKey)?.let { cached ->
            val safeCached = cached.items.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) }
            if (safeCached.isNotEmpty()) {
                return@withContext cached.copy(
                    items = safeCached,
                    healthSnapshot = getHealthSnapshot(enabledSources)
                )
            }
        }

        val effectiveQuery = category.searchQuery
        val collected = mutableListOf<WallpaperEntity>()
        val usedSources = mutableListOf<WallpaperSourceId>()
        val now = System.currentTimeMillis()
        val targetCount = if (lowDataMode) 16 else 24

        val providerOrder = buildList {
            if (page == 1 && (category == WallpaperCategory.ALL || category == WallpaperCategory.NATURE)) {
                add(WallpaperSourceId.BING)
            }
            if (page == 1) {
                add(WallpaperSourceId.GITHUB_CURATED)
            }
            if (category == WallpaperCategory.SPACE || category == WallpaperCategory.DARK_AND_AMOLED || category == WallpaperCategory.ALL) {
                add(WallpaperSourceId.NASA)
            }
            add(WallpaperSourceId.WALLHAVEN)
            if (category in setOf(
                    WallpaperCategory.SUPERHEROES,
                    WallpaperCategory.ANIME,
                    WallpaperCategory.GAMING,
                    WallpaperCategory.CARS,
                    WallpaperCategory.SPORTS,
                    WallpaperCategory.DARK_AND_AMOLED,
                    WallpaperCategory.ALL
                )
            ) {
                add(WallpaperSourceId.LEXICA)
                add(WallpaperSourceId.OPENVERSE)
            }
            add(WallpaperSourceId.WIKIMEDIA)
            add(WallpaperSourceId.ARTIC)
            add(WallpaperSourceId.PICSUM)
        }.distinct().filter { src ->
            src in enabledSources && (healthMap[src]?.autoHidden != true)
        }

        val parallelResults = coroutineScope {
            providerOrder.take(4).map { source ->
                async {
                    val currentHealth = healthMap[source]
                    if ((currentHealth != null && currentHealth.cooldownUntilMs > now) || sourceBreaker.isOpen(source.name)) {
                        return@async source to Result.success(emptyList<WallpaperEntity>())
                    }
                    val res = withTimeoutOrNull(FEED_SOURCE_TIMEOUT_MS) {
                        fetchFromSource(source, category, effectiveQuery, feedMode, page, qualityFilter, orientationFilter, lowDataMode)
                    } ?: Result.failure(SocketTimeoutException("${source.displayName} timed out"))
                    source to res
                }
            }.map { it.await() }
        }

        val perSourceBuckets = mutableListOf<List<WallpaperEntity>>()
        parallelResults.forEach { (source, result) ->
            if (result.isSuccess) {
                val rawItems = result.getOrDefault(emptyList()).filter {
                    !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) &&
                        WallpaperParsingAndValidation.matchesQualityFilter(it, qualityFilter) &&
                        WallpaperParsingAndValidation.matchesOrientation(it.width, it.height, orientationFilter)
                }
                if (rawItems.isNotEmpty()) {
                    perSourceBuckets += rawItems
                    collected += rawItems
                    usedSources += source
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.OK,
                        itemCount = rawItems.size,
                        message = "Active · ${rawItems.size} loaded",
                        lastCheckedMs = now,
                        autoHidden = false
                    )
                }
            }
        }

        if (collected.size < targetCount) {
            for (source in providerOrder.drop(4)) {
                val currentHealth = healthMap[source]
                if ((currentHealth != null && currentHealth.cooldownUntilMs > now) || sourceBreaker.isOpen(source.name)) {
                    continue
                }
                val result = withTimeoutOrNull(FEED_SOURCE_TIMEOUT_MS) {
                    fetchFromSource(source, category, effectiveQuery, feedMode, page, qualityFilter, orientationFilter, lowDataMode)
                } ?: Result.failure(SocketTimeoutException("${source.displayName} timed out"))
                if (result.isSuccess) {
                    val rawItems = result.getOrDefault(emptyList()).filter {
                        !WallpaperSfwGuard.shouldPurgeCachedEntity(it, reportedIds) &&
                            WallpaperParsingAndValidation.matchesQualityFilter(it, qualityFilter) &&
                            WallpaperParsingAndValidation.matchesOrientation(it.width, it.height, orientationFilter)
                    }
                    if (rawItems.isNotEmpty()) {
                        perSourceBuckets += rawItems
                        collected += rawItems
                        usedSources += source
                        healthMap[source] = SourceHealthStatus(
                            source = source,
                            state = SourceState.OK,
                            itemCount = rawItems.size,
                            message = "Active · ${rawItems.size} loaded",
                            lastCheckedMs = now,
                            autoHidden = false
                        )
                    }
                }
                if (collected.size >= targetCount) break
            }
        }

        val hidePeople = snap?.wallpaperHidePeopleEnabled ?: false
        val deduplicated = WallpaperParsingAndValidation.deduplicateWallpapers(interleaveBuckets(perSourceBuckets))
        val faceFiltered = faceFilter.filterOutFaces(deduplicated, enabled = hidePeople)
        if (page == 1 && faceFiltered.isNotEmpty()) {
            writeLocalFeedCache(category, feedMode, "", faceFiltered)
            prefetchThumbnails(faceFiltered, maxCount = 12)
        }

        val hasTimeout = providerOrder.any { src ->
            healthMap[src]?.message?.contains("timed out", ignoreCase = true) == true
        }
        val note = when {
            faceFiltered.isNotEmpty() -> {
                val names = usedSources.distinct().joinToString(" · ") { it.displayName }
                if (lowDataMode) "$names · Fast Safe" else "$names · HD Safe"
            }
            hasTimeout -> "Request timed out — showing cached wallpapers · tap Refresh"
            else -> "Source unavailable right now — showing cached safe wallpapers"
        }

        val outcome = WallpaperFetchOutcome(
            items = faceFiltered,
            activeSource = usedSources.firstOrNull(),
            healthSnapshot = getHealthSnapshot(enabledSources),
            note = note
        )
        if (faceFiltered.isNotEmpty()) {
            feedMemoryCache.put(feedCacheKey, outcome)
        }
        outcome
    }

    private fun fetchFromSource(
        source: WallpaperSourceId,
        category: WallpaperCategory,
        effectiveQuery: String,
        feedMode: WallpaperFeedMode,
        page: Int,
        qualityFilter: WallpaperQualityFilter,
        orientationFilter: WallpaperOrientationFilter,
        lowDataMode: Boolean
    ): Result<List<WallpaperEntity>> = when (source) {
        WallpaperSourceId.BING -> fetchBingDaily(category, feedMode, page)
        WallpaperSourceId.GITHUB_CURATED -> fetchGitHubCurated(category, feedMode)
        WallpaperSourceId.NASA -> fetchNasa(
            termIndex = page - 1,
            category = category,
            feedMode = feedMode,
            page = page
        )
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
        WallpaperSourceId.OPENVERSE -> fetchOpenverse(effectiveQuery, category, feedMode, page)
        WallpaperSourceId.LEXICA -> fetchLexica(effectiveQuery, category, feedMode)
        WallpaperSourceId.ARTIC -> fetchArtic(effectiveQuery, category, feedMode, page)
        WallpaperSourceId.WIKIMEDIA -> fetchWikimedia(effectiveQuery, category, feedMode, page)
        WallpaperSourceId.PICSUM -> fetchPicsum(category, feedMode, page)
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
                if (dedup.size >= 10) return dedup
            }
            if (healthMap[WallpaperSourceId.WALLHAVEN]?.state == SourceState.RATE_LIMITED) break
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
        if (!wallhavenRateLimiter.tryAcquire()) {
            val waitSec = ((wallhavenRateLimiter.millisUntilNextSlot() + 999L) / 1000L).coerceAtLeast(1L)
            healthMap[WallpaperSourceId.WALLHAVEN] = SourceHealthStatus(
                source = WallpaperSourceId.WALLHAVEN,
                state = SourceState.RATE_LIMITED,
                message = "Client limit <=45 req/min · wait ${waitSec}s",
                lastCheckedMs = System.currentTimeMillis(),
                cooldownUntilMs = System.currentTimeMillis() + waitSec * 1000L
            )
            return Result.success(emptyList())
        }

        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(rawQuery)
        val primaryQuery = WallpaperSfwGuard.buildWallhavenQuery(sanitized.cleanQuery, category)
        val primaryUrl = buildWallhavenSearchUrl(
            qText = primaryQuery,
            category = category,
            feedMode = feedMode,
            page = page,
            qualityFilter = qualityFilter,
            orientationFilter = orientationFilter,
            rawQueryBlank = sanitized.cleanQuery.isBlank(),
            explicitTopRange = explicitTopRange
        )
        return executeGet(WallpaperSourceId.WALLHAVEN, primaryUrl) { body ->
            WallpaperParsingAndValidation.parseWallhavenSearchJson(
                rawJson = body,
                category = category,
                feedMode = feedMode,
                lowDataMode = lowDataMode,
                queryTag = sanitized.cleanQuery
            )
        }
    }

    private fun fetchBingDaily(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val idx = ((page - 1).coerceIn(0, 1)) * 8
        val url = "https://www.bing.com/HPImageArchive.aspx?format=js&idx=$idx&n=8&mkt=en-IN"
        return executeGet(WallpaperSourceId.BING, url) { body ->
            WallpaperParsingAndValidation.parseBingDailyJson(body, category, feedMode)
        }
    }

    private fun fetchNasa(
        termIndex: Int,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val searchTerm = NASA_CURATED_TERMS[termIndex.mod(NASA_CURATED_TERMS.size)]
        return fetchNasaWithQuery(searchTerm, category, feedMode, page)
    }

    private fun fetchNasaWithQuery(
        term: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val encoded = URLEncoder.encode(term.ifBlank { "nebula" }, "UTF-8")
        val url = "https://images-api.nasa.gov/search?media_type=image&q=$encoded&page=$page&page_size=14"
        return executeGet(WallpaperSourceId.NASA, url) { body ->
            WallpaperParsingAndValidation.parseNasaSearchJson(
                rawJson = body,
                category = category,
                feedMode = feedMode
            )
        }
    }

    private fun resolveNasaFullAssetUrl(nasaId: String): String? {
        if (nasaId.isBlank()) return null
        val encoded = URLEncoder.encode(nasaId, "UTF-8")
        val assetUrl = "https://images-api.nasa.gov/asset/$encoded"
        val req = Request.Builder()
            .url(assetUrl)
            .header("User-Agent", WallpaperNetworkAndImageCache.USER_AGENT)
            .header("Accept", "application/json")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                WallpaperParsingAndValidation.extractBestNasaAssetUrl(body)
            }
        }.getOrNull()
    }

    private fun fetchWikimedia(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val offset = ((page - 1).coerceAtLeast(0)) * 16
        val url = if (query.isBlank()) {
            val featuredCat = when (category) {
                WallpaperCategory.ANIMALS_AND_WILDLIFE -> "Category:Featured_pictures_of_animals"
                WallpaperCategory.FLOWERS -> "Category:Featured_pictures_of_flowers"
                WallpaperCategory.SPACE -> "Category:Featured_pictures_of_astronomy"
                WallpaperCategory.SKY_AND_CLOUDS -> "Category:Featured_pictures_of_skies"
                WallpaperCategory.MOUNTAINS -> "Category:Featured_pictures_of_mountains"
                WallpaperCategory.OCEAN_AND_BEACHES -> "Category:Featured_pictures_of_seascapes"
                WallpaperCategory.CITIES_AND_ARCHITECTURE -> "Category:Featured_pictures_of_architecture"
                else -> WIKIMEDIA_FEATURED_CATEGORIES[(page - 1).mod(WIKIMEDIA_FEATURED_CATEGORIES.size)]
            }
            val encodedCat = URLEncoder.encode(featuredCat, "UTF-8")
            "https://commons.wikimedia.org/w/api.php?action=query&generator=categorymembers&gcmtitle=$encodedCat&gcmnamespace=6&gcmtype=file&gcmlimit=16&prop=imageinfo&iiprop=url|size|mime|extmetadata&iiurlwidth=480&format=json"
        } else {
            val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(
                rawQuery = query,
                category = category,
                includeNegativeFlags = false
            )
            val encoded = URLEncoder.encode("filetype:bitmap $safeQuery", "UTF-8")
            "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=16&gsroffset=$offset&prop=imageinfo&iiprop=url|size|mime|extmetadata&iiurlwidth=480&format=json"
        }
        return executeGet(WallpaperSourceId.WIKIMEDIA, url) { body ->
            WallpaperParsingAndValidation.parseWikimediaSearchJson(body, category, feedMode)
        }
    }

    private fun fetchPicsum(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val url = "https://picsum.photos/v2/list?page=$page&limit=30"
        return executeGet(WallpaperSourceId.PICSUM, url) { body ->
            WallpaperParsingAndValidation.parsePicsumListJson(body, category, feedMode)
        }
    }

    private fun fetchOpenverse(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(query, category, includeNegativeFlags = false)
        val encoded = URLEncoder.encode(safeQuery.ifBlank { "wallpaper" }, "UTF-8")
        val url = "https://api.openverse.org/v1/images/?q=$encoded&page=$page&page_size=20&mature=false&filter_dead=true"
        return executeGet(WallpaperSourceId.OPENVERSE, url) { body ->
            WallpaperParsingAndValidation.parseOpenverseSearchJson(body, category, feedMode, queryTag = safeQuery)
        }
    }

    private fun fetchLexica(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode
    ): Result<List<WallpaperEntity>> {
        val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(query, category, includeNegativeFlags = false)
        val encoded = URLEncoder.encode("$safeQuery wallpaper", "UTF-8")
        val url = "https://lexica.art/api/v1/search?q=$encoded"
        return executeGet(WallpaperSourceId.LEXICA, url) { body ->
            WallpaperParsingAndValidation.parseLexicaSearchJson(body, category, feedMode, queryTag = safeQuery)
        }
    }

    private fun fetchArtic(
        query: String,
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode,
        page: Int
    ): Result<List<WallpaperEntity>> {
        val safeQuery = WallpaperSfwGuard.buildGeneralApiSearchQuery(query, category, includeNegativeFlags = false)
        val encoded = URLEncoder.encode(safeQuery.ifBlank { "landscape" }, "UTF-8")
        val url = "https://api.artic.edu/api/v1/artworks/search?q=$encoded&page=$page&limit=14&fields=id,title,artist_display,image_id,thumbnail,is_public_domain"
        return executeGet(WallpaperSourceId.ARTIC, url) { body ->
            WallpaperParsingAndValidation.parseArticSearchJson(body, category, feedMode, queryTag = safeQuery)
        }
    }

    private fun fetchGitHubCurated(
        category: WallpaperCategory,
        feedMode: WallpaperFeedMode
    ): Result<List<WallpaperEntity>> {
        return executeGet(
            source = WallpaperSourceId.GITHUB_CURATED,
            url = GITHUB_CURATED_JSON_URL,
            hideOn404 = true
        ) { body ->
            WallpaperParsingAndValidation.parseGitHubCuratedJson(body, category, feedMode)
        }
    }

    private fun <T> executeGet(
        source: WallpaperSourceId,
        url: String,
        hideOn404: Boolean = false,
        headers: Map<String, String> = emptyMap(),
        parser: (String) -> T
    ): Result<T> {
        if (sourceBreaker.isOpen(source.name)) {
            val remSec = sourceBreaker.remainingCooldownSec(source.name)
            return Result.failure(IllegalStateException("${source.displayName} unavailable (retry in ${remSec}s)"))
        }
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
                    sourceBreaker.recordFailure(source.name, "HTTP 429")
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.RATE_LIMITED,
                        message = "Rate limit · cooling down ${retrySec}s",
                        lastCheckedMs = now,
                        cooldownUntilMs = now + retrySec * 1000L
                    )
                    error("HTTP 429 rate limited")
                }
                if (resp.code == 404 && hideOn404) {
                    sourceBreaker.recordFailure(source.name, "HTTP 404")
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.HIDDEN_UNAVAILABLE,
                        message = "Not published (404 · auto-hidden)",
                        lastCheckedMs = now,
                        cooldownUntilMs = now + 3_600_000L,
                        autoHidden = true
                    )
                    error("HTTP 404 optional source hidden")
                }
                if (!resp.isSuccessful) {
                    sourceBreaker.recordFailure(source.name, "HTTP ${resp.code}")
                    healthMap[source] = SourceHealthStatus(
                        source = source,
                        state = SourceState.ERROR,
                        message = "HTTP ${resp.code} unavailable",
                        lastCheckedMs = now,
                        cooldownUntilMs = now + 30_000L,
                        autoHidden = hideOn404
                    )
                    error("HTTP ${resp.code}")
                }
                val bodyStr = resp.body?.string().orEmpty()
                if (bodyStr.isBlank()) error("Empty response")
                val parsed = parser(bodyStr)
                sourceBreaker.recordSuccess(source.name)
                parsed
            }
        }.onFailure { err ->
            sourceBreaker.recordFailure(source.name, err.message)
            val prev = healthMap[source]
            if (prev?.state != SourceState.RATE_LIMITED && prev?.state != SourceState.HIDDEN_UNAVAILABLE) {
                val errLabel = if (err is SocketTimeoutException) {
                    "Request timed out"
                } else {
                    err.message?.take(60) ?: "Connection failed"
                }
                healthMap[source] = SourceHealthStatus(
                    source = source,
                    state = if (hideOn404) SourceState.HIDDEN_UNAVAILABLE else SourceState.ERROR,
                    message = errLabel,
                    lastCheckedMs = now,
                    cooldownUntilMs = now + (sourceBreaker.remainingCooldownSec(source.name).coerceAtLeast(20L) * 1000L),
                    autoHidden = hideOn404
                )
            }
        }
    }

    companion object {
        private const val SEARCH_SOURCE_TIMEOUT_MS = 7_000L
        private const val FEED_SOURCE_TIMEOUT_MS = 8_000L

        val NASA_CURATED_TERMS = listOf(
            "nebula", "galaxy", "earth", "moon", "mars", "planets", "stars"
        )

        val WIKIMEDIA_FEATURED_CATEGORIES = listOf(
            "Category:Featured_pictures_of_landscapes",
            "Category:Featured_pictures_of_mountains",
            "Category:Featured_pictures_of_animals",
            "Category:Featured_pictures_of_flowers",
            "Category:Featured_pictures_of_astronomy"
        )

        const val GITHUB_CURATED_JSON_URL =
            "https://raw.githubusercontent.com/princemdaakif/A2Z-DroidHub/main/wallpapers.json"

        /**
         * Builds the strict SFW-only Wallhaven API URL:
         * `categories=111&purity=100` (all Zedge-style safe categories: General, Anime, People)
         * and always appends adult/nudity negative exclusions only (`-nsfw -nude -nudity ...`).
         */
        fun buildWallhavenSearchUrl(
            qText: String,
            category: WallpaperCategory,
            feedMode: WallpaperFeedMode,
            page: Int,
            qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
            orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.ALL,
            rawQueryBlank: Boolean = true,
            explicitTopRange: String? = null
        ): String {
            val baseWords = qText.trim()
            val enforcedQ = if (baseWords.contains("-nsfw") && baseWords.contains("-nude")) {
                baseWords
            } else {
                listOf(baseWords, WallpaperSfwGuard.WALLHAVEN_NEGATIVE_CLAUSE)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
            }
            val qParam = "&q=${URLEncoder.encode(enforcedQ, "UTF-8")}"
            val sorting = when {
                !rawQueryBlank && feedMode == WallpaperFeedMode.TRENDING -> "relevance"
                feedMode == WallpaperFeedMode.TRENDING -> "toplist"
                feedMode == WallpaperFeedMode.DAILY_NEW -> "date_added"
                feedMode == WallpaperFeedMode.POPULAR -> "favorites"
                feedMode == WallpaperFeedMode.LATEST -> "date_added"
                else -> "relevance"
            }
            val topRange = when {
                sorting != "toplist" -> ""
                explicitTopRange != null -> "&topRange=$explicitTopRange"
                feedMode == WallpaperFeedMode.TRENDING -> "&topRange=1w"
                feedMode == WallpaperFeedMode.POPULAR -> "&topRange=1M"
                else -> ""
            }
            val ratiosParam = when (orientationFilter) {
                WallpaperOrientationFilter.LANDSCAPE -> "&ratios=landscape"
                WallpaperOrientationFilter.PORTRAIT -> "&ratios=portrait"
                WallpaperOrientationFilter.ALL -> ""
            }
            val atleast = when (qualityFilter) {
                WallpaperQualityFilter.UHD_4K -> "&atleast=2160x3840"
                WallpaperQualityFilter.QHD_2K -> "&atleast=1440x2560"
                WallpaperQualityFilter.FULL_HD -> "&atleast=1080x1920"
                else -> if (rawQueryBlank) "&atleast=1080x1920" else ""
            }
            val colorParam = if (category.wallhavenColors.isNotBlank() && rawQueryBlank) {
                "&colors=${category.wallhavenColors}"
            } else ""

            // Strictly locked purity=100 (SFW only), categories=111 (General + Anime + People)
            return "https://wallhaven.cc/api/v1/search?categories=111&purity=100&sorting=$sorting$topRange$ratiosParam$atleast$colorParam$qParam&page=$page"
        }
    }
}
