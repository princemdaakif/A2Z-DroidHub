package com.example.feature.tools.ottmovies

import com.example.data.local.OttAddonEntity
import com.example.data.local.OttMoviesDao
import com.example.data.local.OttPlaylistEntity
import com.example.data.local.OttWatchHistoryEntity
import com.example.data.local.OttWatchlistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OttMoviesRepository @Inject constructor(
    okHttpClient: OkHttpClient,
    private val dao: OttMoviesDao,
    private val hostConfigManager: OttHostConfigManager
) {
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var cachedDiscover: OttDiscoverBundle? = null
    private val cachedDetails = ConcurrentHashMap<String, OttMediaDetail>()
    private val cachedSearch = ConcurrentHashMap<String, List<OttMediaItem>>()
    private val cachedGenre = ConcurrentHashMap<String, List<OttMediaItem>>()
    @Volatile
    private var cachedChannels: List<OttLiveChannel>? = null

    private val cacheTtlMs = 10 * 60 * 1000L // 10 minutes

    fun getCachedDiscover(): OttDiscoverBundle? = cachedDiscover

    fun getCachedChannels(): List<OttLiveChannel>? = cachedChannels

    fun observeWatchlist(): Flow<List<OttWatchlistEntity>> = dao.observeWatchlist()
    fun observeWatchlistCount(): Flow<Int> = dao.observeWatchlistCount()
    fun observeHistory(): Flow<List<OttWatchHistoryEntity>> = dao.observeHistory()
    fun observeAddons(): Flow<List<OttAddonEntity>> = dao.observeAddons()
    fun observePlaylists(): Flow<List<OttPlaylistEntity>> = dao.observePlaylists()

    fun getCurrentHostConfig(): OttHostConfig = hostConfigManager.current()

    fun setHostConfigAutoSync(enabled: Boolean): OttHostConfig =
        hostConfigManager.setAutoSyncEnabled(enabled)

    fun setHostConfigSourceUrl(rawUrl: String): Result<OttHostConfig> =
        hostConfigManager.setConfigSourceUrl(rawUrl)

    fun resetHostConfigToDefaults(): OttHostConfig {
        clearMemoryCaches()
        return hostConfigManager.resetToDefaults()
    }

    suspend fun syncHostConfigNow(urlOverride: String? = null): Result<OttHostConfig> =
        withContext(Dispatchers.IO) {
            hostConfigManager.syncNow(urlOverride).onSuccess { cfg ->
                clearMemoryCaches()
                // Optionally register newly declared addon manifests and playlists from config JSON
                cfg.addonManifestUrls.forEach { url ->
                    runCatching { installAddon(url) }
                }
                cfg.playlistUrls.forEach { pl ->
                    runCatching { addPlaylistFromUrl(pl.name, pl.url) }
                }
            }
        }

    suspend fun loadDiscoverFeed(forceRefresh: Boolean = false): OttDiscoverBundle =
        withContext(Dispatchers.IO) {
            // Auto-check remote host config if due (no-op unless user set a config URL)
            val synced = hostConfigManager.syncIfDue(isFailover = false)
            if (synced?.isSuccess == true) {
                clearMemoryCaches()
            }

            val existing = cachedDiscover
            if (!forceRefresh && existing != null &&
                System.currentTimeMillis() - existing.fetchedAtMs < cacheTtlMs &&
                (existing.trendingMovies.isNotEmpty() || existing.topAnime.isNotEmpty())
            ) {
                return@withContext existing
            }

            coroutineScope {
                val moviesDeferred = async { fetchCinemetaCatalog("movie", "top") }
                val seriesDeferred = async { fetchCinemetaCatalog("series", "top") }
                val animeDeferred = async { fetchJikanTopAnime() }
                val archiveDeferred = async { fetchArchivePublicDomainMovies() }

                val moviesRes = moviesDeferred.await()
                val seriesRes = seriesDeferred.await()
                val animeRes = animeDeferred.await()
                val archiveRes = archiveDeferred.await()

                val movies = moviesRes.getOrDefault(emptyList())
                val series = seriesRes.getOrDefault(emptyList())
                val anime = animeRes.getOrDefault(emptyList())
                val archive = archiveRes.getOrDefault(emptyList())
                val openClassics = OpenClassicsCatalog.films

                val heroPool = buildList {
                    addAll(openClassics.take(2))
                    addAll(movies.filter { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() }.take(3))
                    addAll(series.filter { it.backdropUrl.isNotBlank() || it.posterUrl.isNotBlank() }.take(2))
                }.distinctBy { it.id }.take(6)

                val failedCount = listOf(moviesRes, seriesRes, animeRes, archiveRes).count { it.isFailure }
                val warning = when {
                    failedCount == 4 -> "Unable to reach online catalogs right now. Open Classics are ready offline/direct."
                    failedCount > 0 -> "Some catalogs took too long to respond. Showing loaded titles."
                    else -> null
                }

                val bundle = OttDiscoverBundle(
                    heroItems = heroPool,
                    trendingMovies = movies,
                    popularSeries = series,
                    topAnime = anime,
                    openClassics = openClassics,
                    archiveMovies = archive,
                    fetchedAtMs = System.currentTimeMillis(),
                    warningMessage = warning
                )
                cachedDiscover = bundle
                bundle
            }
        }

    suspend fun loadGenreCatalog(
        type: OttMediaType,
        genre: String
    ): Result<List<OttMediaItem>> = withContext(Dispatchers.IO) {
        val key = "${type.wire}:${genre.lowercase(Locale.ROOT)}"
        cachedGenre[key]?.let { return@withContext Result.success(it) }
        val encoded = URLEncoder.encode(genre, "UTF-8")
        val catType = if (type == OttMediaType.SERIES) "series" else "movie"
        val url = "${hostConfigManager.current().cinemetaBaseUrl}/catalog/$catType/top/genre=$encoded.json"
        fetchText(url).map { json ->
            OttParsers.parseCinemetaCatalogJson(json, if (catType == "series") OttMediaType.SERIES else OttMediaType.MOVIE)
                .also { if (it.isNotEmpty()) cachedGenre[key] = it }
        }
    }

    suspend fun searchAll(
        rawQuery: String,
        filterType: OttMediaType? = null
    ): List<OttMediaItem> = withContext(Dispatchers.IO) {
        val q = rawQuery.trim()
        if (q.length < 2) return@withContext emptyList()
        val cacheKey = "${q.lowercase(Locale.ROOT)}|${filterType?.wire ?: "all"}"
        cachedSearch[cacheKey]?.let { return@withContext it }

        val encoded = URLEncoder.encode(q, "UTF-8")
        val cfg = hostConfigManager.current()
        coroutineScope {
            val moviesTask = if (filterType == null || filterType == OttMediaType.MOVIE) {
                async {
                    fetchText("${cfg.cinemetaBaseUrl}/catalog/movie/top/search=$encoded.json")
                        .map { OttParsers.parseCinemetaCatalogJson(it, OttMediaType.MOVIE) }
                        .getOrDefault(emptyList())
                }
            } else null

            val seriesTask = if (filterType == null || filterType == OttMediaType.SERIES) {
                async {
                    fetchText("${cfg.cinemetaBaseUrl}/catalog/series/top/search=$encoded.json")
                        .map { OttParsers.parseCinemetaCatalogJson(it, OttMediaType.SERIES) }
                        .getOrDefault(emptyList())
                }
            } else null

            val animeTask = if (filterType == null || filterType == OttMediaType.ANIME) {
                async {
                    fetchText("${cfg.jikanBaseUrl}/anime?q=$encoded&limit=12&sfw=true")
                        .map { OttParsers.parseJikanAnimeListJson(it) }
                        .getOrDefault(emptyList())
                }
            } else null

            val archiveTask = if (filterType == null || filterType == OttMediaType.OPEN) {
                async {
                    val archiveQuery = URLEncoder.encode("($q) AND mediatype:movies AND collection:feature_films", "UTF-8")
                    fetchText(
                        "${cfg.archiveBaseUrl}/advancedsearch.php?q=$archiveQuery&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&sort[]=downloads+desc&rows=10&page=1&output=json"
                    )
                        .map { OttParsers.parseArchiveSearchJson(it) }
                        .getOrDefault(emptyList())
                }
            } else null

            val localOpenMatches = if (filterType == null || filterType == OttMediaType.OPEN) {
                OpenClassicsCatalog.films.filter {
                    it.title.contains(q, ignoreCase = true) ||
                        it.genres.any { g -> g.contains(q, ignoreCase = true) }
                }
            } else emptyList()

            val results = buildList {
                addAll(localOpenMatches)
                addAll(moviesTask?.await().orEmpty())
                addAll(seriesTask?.await().orEmpty())
                addAll(animeTask?.await().orEmpty())
                addAll(archiveTask?.await().orEmpty())
            }.distinctBy { it.id }

            if (results.isNotEmpty()) {
                cachedSearch[cacheKey] = results
            }
            results
        }
    }

    suspend fun loadDetail(item: OttMediaItem): Result<OttMediaDetail> = withContext(Dispatchers.IO) {
        cachedDetails[item.id]?.let { return@withContext Result.success(it) }
        when (item.provider) {
            "cinemeta" -> {
                val catType = if (item.type == OttMediaType.SERIES) "series" else "movie"
                val url = "${hostConfigManager.current().cinemetaBaseUrl}/meta/$catType/${item.id}.json"
                fetchText(url).mapCatching { json ->
                    OttParsers.parseCinemetaMetaJson(json, item.id, item.type)
                        ?: OttMediaDetail(item = item)
                }.onSuccess { cachedDetails[item.id] = it }
            }
            else -> {
                val detail = OttMediaDetail(item = item)
                cachedDetails[item.id] = detail
                Result.success(detail)
            }
        }
    }

    /**
     * Resolves playable streams from built-in Open Classics, Internet Archive metadata,
     * and any user-enabled Stremio-compatible addons persisted in Room.
     */
    suspend fun loadStreams(
        item: OttMediaItem,
        season: Int = 0,
        episode: Int = 0
    ): Pair<List<OttStreamOption>, List<OttSubtitleOption>> = withContext(Dispatchers.IO) {
        val streams = mutableListOf<OttStreamOption>()
        val subtitles = mutableListOf<OttSubtitleOption>()

        // 1) Direct Open Movie stream
        if (item.isPlayableDirect && item.directStreamUrl.startsWith("http")) {
            streams.add(
                OttStreamOption(
                    id = "direct_${item.id}",
                    title = "${item.title} (Direct Open Stream)",
                    sourceName = if (item.provider == "m3u") "Live TV" else "Open Movie",
                    url = item.directStreamUrl,
                    qualityLabel = OttParsers.inferQualityTag(item.directStreamUrl).ifBlank { "HD" },
                    isLive = item.type == OttMediaType.CHANNEL
                )
            )
        }

        // 2) Internet Archive playable MP4 / WebM files
        val archiveId = OpenClassicsCatalog.archiveIdFor(item)
        if (!archiveId.isNullOrBlank()) {
            val metaUrl = "${hostConfigManager.current().archiveBaseUrl}/metadata/$archiveId"
            fetchText(metaUrl).onSuccess { json ->
                streams.addAll(OttParsers.parseArchiveMetadataStreams(json, archiveId))
            }
        }

        // 3) Enabled user-configured Stremio addons
        val addons = dao.getEnabledAddons()
        if (addons.isNotEmpty() && (item.provider == "cinemeta" || item.id.startsWith("tt"))) {
            val reqType = if (item.type == OttMediaType.SERIES) "series" else "movie"
            val reqId = if (item.type == OttMediaType.SERIES && season > 0 && episode > 0) {
                "${item.id}:$season:$episode"
            } else {
                item.id
            }
            val encodedId = URLEncoder.encode(reqId, "UTF-8").replace("%3A", ":")
            coroutineScope {
                val addonResults = addons.map { addon ->
                    async {
                        val base = addon.manifestUrl.removeSuffix("/manifest.json").trimEnd('/')
                        val resTypes = addon.resourcesCsv.split(',').map { it.trim().lowercase(Locale.ROOT) }
                        val foundStreams = if (resTypes.isEmpty() || resTypes.contains("stream") || resTypes.all { it.isBlank() }) {
                            fetchText("$base/stream/$reqType/$encodedId.json")
                                .map { OttParsers.parseStremioStreamsJson(it, addon.name) }
                                .getOrDefault(emptyList())
                        } else emptyList()
                        val foundSubs = if (resTypes.contains("subtitles")) {
                            fetchText("$base/subtitles/$reqType/$encodedId.json")
                                .map { OttParsers.parseStremioSubtitlesJson(it) }
                                .getOrDefault(emptyList())
                        } else emptyList()
                        foundStreams to foundSubs
                    }
                }.awaitAll()
                addonResults.forEach { (st, sb) ->
                    streams.addAll(st)
                    subtitles.addAll(sb)
                }
            }
        }

        val distinctStreams = streams.distinctBy { it.url }
        val allSubs = (subtitles + distinctStreams.flatMap { it.subtitles }).distinctBy { it.url }
        distinctStreams to allSubs
    }

    suspend fun installAddon(rawManifestUrl: String): Result<OttAddonEntity> = withContext(Dispatchers.IO) {
        val url = OttParsers.normalizeManifestUrl(rawManifestUrl)
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid https:// addon manifest URL."))
        }
        fetchText(url).mapCatching { json ->
            val manifest = OttParsers.parseStremioManifestJson(json, url)
                ?: error("Invalid Stremio addon manifest JSON.")
            val entity = OttAddonEntity(
                id = manifest.id,
                manifestUrl = manifest.manifestUrl,
                name = manifest.name,
                version = manifest.version,
                description = manifest.description,
                resourcesCsv = manifest.resources.joinToString(","),
                typesCsv = manifest.types.joinToString(","),
                enabled = true,
                addedAtMs = System.currentTimeMillis()
            )
            dao.upsertAddon(entity)
            entity
        }
    }

    suspend fun setAddonEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.setAddonEnabled(id, enabled)
    }

    suspend fun deleteAddon(id: String) = withContext(Dispatchers.IO) {
        dao.deleteAddon(id)
    }

    suspend fun addPlaylistFromUrl(name: String, rawUrl: String): Result<OttPlaylistEntity> =
        withContext(Dispatchers.IO) {
            val cleanUrl = rawUrl.trim()
            if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
                return@withContext Result.failure(IllegalArgumentException("Enter a valid http(s) M3U or M3U8 URL."))
            }
            fetchText(cleanUrl, maxChars = 1_500_000).mapCatching { content ->
                val channels = OttParsers.parseM3uPlaylist(content, name.ifBlank { "Playlist" })
                if (channels.isEmpty()) error("No playable channels found in this M3U playlist.")
                val entity = OttPlaylistEntity(
                    id = "pl_${cleanUrl.hashCode().toUInt()}",
                    name = name.trim().ifBlank { cleanUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Live TV List" } },
                    url = cleanUrl,
                    // Cap stored raw M3U to avoid bloating Room cursor window (2MB Android limit)
                    cachedM3uContent = content.take(450_000),
                    channelCount = channels.size,
                    enabled = true,
                    lastSyncedAtMs = System.currentTimeMillis()
                )
                dao.upsertPlaylist(entity)
                cachedChannels = null
                entity
            }
        }

    suspend fun addPlaylistFromRawText(name: String, m3uContent: String): Result<OttPlaylistEntity> =
        withContext(Dispatchers.IO) {
            val label = name.trim().ifBlank { "Custom M3U" }
            val channels = OttParsers.parseM3uPlaylist(m3uContent, label)
            if (channels.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("No #EXTINF or stream links found."))
            }
            val entity = OttPlaylistEntity(
                id = "pl_text_${System.currentTimeMillis()}",
                name = label,
                url = "local://pasted",
                cachedM3uContent = m3uContent.take(450_000),
                channelCount = channels.size,
                enabled = true,
                lastSyncedAtMs = System.currentTimeMillis()
            )
            dao.upsertPlaylist(entity)
            cachedChannels = null
            Result.success(entity)
        }

    suspend fun refreshPlaylist(playlist: OttPlaylistEntity): Result<OttPlaylistEntity> =
        withContext(Dispatchers.IO) {
            if (!playlist.url.startsWith("http")) return@withContext Result.success(playlist)
            fetchText(playlist.url, maxChars = 1_500_000).mapCatching { content ->
                val channels = OttParsers.parseM3uPlaylist(content, playlist.name)
                if (channels.isEmpty()) error("Playlist returned no playable channels.")
                val updated = playlist.copy(
                    cachedM3uContent = content.take(450_000),
                    channelCount = channels.size,
                    lastSyncedAtMs = System.currentTimeMillis()
                )
                dao.upsertPlaylist(updated)
                cachedChannels = null
                updated
            }
        }

    suspend fun setPlaylistEnabled(id: String, enabled: Boolean) = withContext(Dispatchers.IO) {
        dao.setPlaylistEnabled(id, enabled)
        cachedChannels = null
    }

    suspend fun deletePlaylist(id: String) = withContext(Dispatchers.IO) {
        dao.deletePlaylist(id)
        cachedChannels = null
    }

    suspend fun loadAllLiveChannels(forceRefresh: Boolean = false): List<OttLiveChannel> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) cachedChannels?.let { return@withContext it }
            val playlists = dao.getEnabledPlaylists()
            val all = ArrayList<OttLiveChannel>()
            playlists.forEach { pl ->
                val parsed = OttParsers.parseM3uPlaylist(pl.cachedM3uContent, pl.name, maxChannels = 800)
                all.addAll(parsed)
            }
            val result = all.distinctBy { it.streamUrl }
            cachedChannels = result
            result
        }

    suspend fun toggleWatchlist(item: OttMediaItem): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getWatchlistItem(item.id)
        if (existing != null) {
            dao.removeWatchlistItem(item.id)
            false
        } else {
            dao.upsertWatchlistItem(
                OttWatchlistEntity(
                    id = item.id,
                    mediaType = item.type.wire,
                    title = item.title,
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    year = item.year,
                    rating = item.rating,
                    genresCsv = item.genres.joinToString(","),
                    provider = item.provider,
                    directStreamUrl = item.directStreamUrl,
                    addedAtMs = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun saveWatchProgress(
        request: OttPlaybackRequest,
        positionMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        if (request.isLive) return@withContext
        val key = if (request.season > 0 && request.episode > 0) {
            "${request.mediaType.wire}:${request.mediaId}:${request.season}:${request.episode}"
        } else {
            "${request.mediaType.wire}:${request.mediaId}"
        }
        dao.upsertHistory(
            OttWatchHistoryEntity(
                key = key,
                mediaId = request.mediaId,
                mediaType = request.mediaType.wire,
                title = request.title,
                episodeTitle = request.episodeTitle,
                season = request.season,
                episode = request.episode,
                posterUrl = request.posterUrl,
                backdropUrl = request.backdropUrl,
                streamUrl = request.streamUrl,
                streamHeadersJson = OttParsers.headersToJson(request.headers),
                provider = request.provider,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                lastWatchedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun getLatestHistoryForMedia(mediaId: String): OttWatchHistoryEntity? =
        withContext(Dispatchers.IO) { dao.getLatestHistoryForMedia(mediaId) }

    suspend fun deleteHistoryItem(key: String) = withContext(Dispatchers.IO) {
        dao.deleteHistoryItem(key)
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        dao.clearHistory()
    }

    fun clearMemoryCaches() {
        cachedDiscover = null
        cachedDetails.clear()
        cachedSearch.clear()
        cachedGenre.clear()
        cachedChannels = null
    }

    private fun fetchCinemetaCatalog(type: String, catalogId: String): Result<List<OttMediaItem>> {
        val url = "${hostConfigManager.current().cinemetaBaseUrl}/catalog/$type/$catalogId.json"
        return fetchText(url).map { json ->
            OttParsers.parseCinemetaCatalogJson(
                json,
                if (type == "series") OttMediaType.SERIES else OttMediaType.MOVIE
            )
        }
    }

    private fun fetchJikanTopAnime(): Result<List<OttMediaItem>> {
        val url = "${hostConfigManager.current().jikanBaseUrl}/top/anime?filter=bypopularity&limit=18&sfw=true"
        return fetchText(url).map { OttParsers.parseJikanAnimeListJson(it) }
    }

    private fun fetchArchivePublicDomainMovies(): Result<List<OttMediaItem>> {
        val q = URLEncoder.encode("mediatype:movies AND collection:feature_films", "UTF-8")
        val url = "${hostConfigManager.current().archiveBaseUrl}/advancedsearch.php?q=$q&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&sort[]=downloads+desc&rows=16&page=1&output=json"
        return fetchText(url).map { OttParsers.parseArchiveSearchJson(it) }
    }

    private fun fetchText(url: String, maxChars: Int = 2_000_000): Result<String> = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "A2Z-DroidHub/2.1 (Android)")
            .header("Accept", "application/json, text/plain, */*")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty response")
            val text = body.string()
            if (text.length > maxChars) text.substring(0, maxChars) else text
        }
    }
}
