package com.example.feature.tools.ottmovies

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.OttAddonEntity
import com.example.data.local.OttPlaylistEntity
import com.example.data.local.OttWatchHistoryEntity
import com.example.data.local.OttWatchlistEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@Immutable
data class OttUiState(
    val activeTab: OttTab = OttTab.DISCOVER,
    val discoverFilter: OttMediaType? = null,
    val selectedGenre: String? = null,
    val genreItems: List<OttMediaItem> = emptyList(),
    val isGenreLoading: Boolean = false,
    val isDiscoverLoading: Boolean = true,
    val discoverError: String? = null,
    val discover: OttDiscoverBundle = OttDiscoverBundle(
        heroItems = OpenClassicsCatalog.films.take(2),
        openClassics = OpenClassicsCatalog.films
    ),
    val searchQuery: String = "",
    val searchFilter: OttMediaType? = null,
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val searchResults: List<OttMediaItem> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val libraryFilter: OttMediaType? = null,
    val liveChannels: List<OttLiveChannel> = emptyList(),
    val liveChannelQuery: String = "",
    val liveSelectedGroup: String = "All",
    val isLiveLoading: Boolean = false,
    val selectedDetail: OttMediaDetail? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val selectedSeason: Int = 1,
    val activeStreams: List<OttStreamOption> = emptyList(),
    val activeSubtitles: List<OttSubtitleOption> = emptyList(),
    val isStreamsLoading: Boolean = false,
    val latestResumeHistory: OttWatchHistoryEntity? = null,
    val activePlayback: OttPlaybackRequest? = null,
    val playerPreference: OttPlayerPreference = OttPlayerPreference.BUILT_IN,
    val qualityPreference: OttQualityPreference = OttQualityPreference.AUTO,
    val isMutatingSource: Boolean = false,
    val hostConfig: OttHostConfig = OttHostConfig(),
    val isSyncingHostConfig: Boolean = false,
    val statusMessage: String? = null,
    val showSettingsSheet: Boolean = false
)

@OptIn(FlowPreview::class)
@HiltViewModel
class OttMoviesViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val repository: OttMoviesRepository
) : ViewModel() {

    private val prefs = context.getSharedPreferences("ott_movies_prefs", Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(
        OttUiState(
            discover = repository.getCachedDiscover() ?: OttDiscoverBundle(
                heroItems = OpenClassicsCatalog.films.take(2),
                openClassics = OpenClassicsCatalog.films
            ),
            isDiscoverLoading = repository.getCachedDiscover() == null,
            liveChannels = repository.getCachedChannels().orEmpty(),
            hostConfig = repository.getCurrentHostConfig(),
            playerPreference = runCatching {
                OttPlayerPreference.valueOf(prefs.getString("player_pref", OttPlayerPreference.BUILT_IN.name).orEmpty())
            }.getOrDefault(OttPlayerPreference.BUILT_IN),
            qualityPreference = runCatching {
                OttQualityPreference.valueOf(prefs.getString("quality_pref", OttQualityPreference.AUTO.name).orEmpty())
            }.getOrDefault(OttQualityPreference.AUTO),
            recentSearches = prefs.getString("recent_searches", "")
                .orEmpty()
                .split('\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(8)
        )
    )
    val uiState: StateFlow<OttUiState> = _uiState.asStateFlow()

    val watchlist: StateFlow<List<OttWatchlistEntity>> = repository.observeWatchlist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<OttWatchHistoryEntity>> = repository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val addons: StateFlow<List<OttAddonEntity>> = repository.observeAddons()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<OttPlaylistEntity>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val searchInputFlow = MutableStateFlow("")
    private var detailJob: Job? = null
    private var streamsJob: Job? = null
    private var genreJob: Job? = null

    init {
        loadDiscover(forceRefresh = false)
        viewModelScope.launch {
            searchInputFlow
                .debounce(350L)
                .distinctUntilChanged()
                .collectLatest { query ->
                    if (query.trim().length >= 2) {
                        executeSearch(query.trim(), _uiState.value.searchFilter)
                    } else {
                        _uiState.update { it.copy(searchResults = emptyList(), isSearching = false, searchError = null) }
                    }
                }
        }
        viewModelScope.launch {
            repository.observePlaylists().collectLatest {
                refreshLiveChannelsFromDb(forceRefresh = true)
            }
        }
    }

    fun selectTab(tab: OttTab) {
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == OttTab.LIVE_TV && _uiState.value.liveChannels.isEmpty()) {
            refreshLiveChannelsFromDb(forceRefresh = false)
        }
    }

    fun setDiscoverFilter(filter: OttMediaType?) {
        _uiState.update { it.copy(discoverFilter = filter, selectedGenre = null, genreItems = emptyList()) }
    }

    fun selectGenre(genre: String?) {
        if (genre == null || genre == _uiState.value.selectedGenre) {
            genreJob?.cancel()
            _uiState.update { it.copy(selectedGenre = null, genreItems = emptyList(), isGenreLoading = false) }
            return
        }
        _uiState.update { it.copy(selectedGenre = genre, isGenreLoading = true) }
        genreJob?.cancel()
        genreJob = viewModelScope.launch {
            val type = if (_uiState.value.discoverFilter == OttMediaType.SERIES) OttMediaType.SERIES else OttMediaType.MOVIE
            repository.loadGenreCatalog(type, genre)
                .onSuccess { items ->
                    _uiState.update { it.copy(genreItems = items, isGenreLoading = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isGenreLoading = false,
                            statusMessage = err.message ?: "Could not load $genre titles."
                        )
                    }
                }
        }
    }

    fun loadDiscover(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDiscoverLoading = forceRefresh || it.discover.trendingMovies.isEmpty(),
                    discoverError = null
                )
            }
            val bundle = runCatching { repository.loadDiscoverFeed(forceRefresh) }.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isDiscoverLoading = false,
                        discoverError = err.message ?: "Could not load catalog."
                    )
                }
                return@launch
            }
            _uiState.update {
                it.copy(
                    discover = bundle,
                    isDiscoverLoading = false,
                    discoverError = null
                )
            }
        }
    }

    fun onSearchQueryChange(value: String) {
        _uiState.update { it.copy(searchQuery = value) }
        searchInputFlow.value = value
    }

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        val clean = query.trim()
        if (clean.length < 2) return
        saveRecentSearch(clean)
        _uiState.update { it.copy(searchQuery = clean) }
        viewModelScope.launch {
            executeSearch(clean, _uiState.value.searchFilter)
        }
    }

    fun setSearchFilter(filter: OttMediaType?) {
        _uiState.update { it.copy(searchFilter = filter) }
        val q = _uiState.value.searchQuery.trim()
        if (q.length >= 2) {
            viewModelScope.launch { executeSearch(q, filter) }
        }
    }

    fun clearRecentSearches() {
        prefs.edit().remove("recent_searches").apply()
        _uiState.update { it.copy(recentSearches = emptyList()) }
    }

    private fun saveRecentSearch(query: String) {
        val updated = (listOf(query) + _uiState.value.recentSearches)
            .distinctBy { it.lowercase() }
            .take(8)
        prefs.edit().putString("recent_searches", updated.joinToString("\n")).apply()
        _uiState.update { it.copy(recentSearches = updated) }
    }

    private suspend fun executeSearch(query: String, filter: OttMediaType?) {
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        runCatching { repository.searchAll(query, filter) }
            .onSuccess { list ->
                _uiState.update { it.copy(searchResults = list, isSearching = false, searchError = null) }
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchError = err.message ?: "Search failed. Check your connection."
                    )
                }
            }
    }

    fun setLibraryFilter(filter: OttMediaType?) {
        _uiState.update { it.copy(libraryFilter = filter) }
    }

    fun onLiveChannelQueryChange(q: String) {
        _uiState.update { it.copy(liveChannelQuery = q) }
    }

    fun selectLiveGroup(group: String) {
        _uiState.update { it.copy(liveSelectedGroup = group) }
    }

    fun refreshLiveChannelsFromDb(forceRefresh: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLiveLoading = true) }
            val channels = runCatching { repository.loadAllLiveChannels(forceRefresh) }.getOrDefault(emptyList())
            _uiState.update {
                val validGroup = if (it.liveSelectedGroup == "All" || channels.any { c -> c.group == it.liveSelectedGroup }) {
                    it.liveSelectedGroup
                } else "All"
                it.copy(liveChannels = channels, liveSelectedGroup = validGroup, isLiveLoading = false)
            }
        }
    }

    fun openDetail(item: OttMediaItem) {
        detailJob?.cancel()
        streamsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedDetail = OttMediaDetail(item = item),
                isDetailLoading = true,
                detailError = null,
                selectedSeason = 1,
                activeStreams = emptyList(),
                activeSubtitles = emptyList(),
                isStreamsLoading = true,
                latestResumeHistory = null
            )
        }
        detailJob = viewModelScope.launch {
            val historyItem = repository.getLatestHistoryForMedia(item.id)
            _uiState.update { it.copy(latestResumeHistory = historyItem) }

            repository.loadDetail(item)
                .onSuccess { detail ->
                    val defaultSeason = historyItem?.season?.takeIf { s -> s > 0 && s in detail.totalSeasons }
                        ?: detail.totalSeasons.firstOrNull()
                        ?: 1
                    _uiState.update {
                        it.copy(
                            selectedDetail = detail,
                            selectedSeason = defaultSeason,
                            isDetailLoading = false,
                            detailError = null
                        )
                    }
                    val defaultEp = if (detail.item.type == OttMediaType.SERIES) {
                        detail.episodes.firstOrNull { it.season == defaultSeason }?.episode ?: 1
                    } else 0
                    loadStreamsFor(detail.item, if (detail.item.type == OttMediaType.SERIES) defaultSeason else 0, defaultEp)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isDetailLoading = false,
                            detailError = err.message ?: "Could not load details."
                        )
                    }
                    loadStreamsFor(item, 0, 0)
                }
        }
    }

    fun closeDetail() {
        detailJob?.cancel()
        streamsJob?.cancel()
        _uiState.update {
            it.copy(
                selectedDetail = null,
                isDetailLoading = false,
                detailError = null,
                activeStreams = emptyList(),
                activeSubtitles = emptyList(),
                isStreamsLoading = false,
                latestResumeHistory = null
            )
        }
    }

    fun selectSeason(season: Int) {
        _uiState.update { it.copy(selectedSeason = season) }
    }

    fun refreshStreamsForCurrentDetail(season: Int = 0, episode: Int = 0) {
        val item = _uiState.value.selectedDetail?.item ?: return
        loadStreamsFor(item, season, episode)
    }

    private fun loadStreamsFor(item: OttMediaItem, season: Int, episode: Int) {
        streamsJob?.cancel()
        _uiState.update { it.copy(isStreamsLoading = true) }
        streamsJob = viewModelScope.launch {
            val (streams, subs) = runCatching { repository.loadStreams(item, season, episode) }
                .getOrDefault(emptyList<OttStreamOption>() to emptyList())
            _uiState.update {
                it.copy(
                    activeStreams = sortStreamsByQuality(streams, it.qualityPreference),
                    activeSubtitles = subs,
                    isStreamsLoading = false
                )
            }
        }
    }

    private fun sortStreamsByQuality(
        streams: List<OttStreamOption>,
        pref: OttQualityPreference
    ): List<OttStreamOption> {
        fun rank(q: String): Int = when (q.uppercase()) {
            "4K" -> 4
            "1080P" -> 3
            "720P" -> 2
            "480P" -> 1
            else -> 0
        }
        val targetRank = when (pref) {
            OttQualityPreference.AUTO -> 4
            OttQualityPreference.UHD_4K -> 4
            OttQualityPreference.FHD_1080 -> 3
            OttQualityPreference.HD_720 -> 2
            OttQualityPreference.SD_480 -> 1
        }
        return streams.sortedBy { opt ->
            val r = rank(opt.qualityLabel)
            if (pref == OttQualityPreference.AUTO) -r else kotlin.math.abs(r - targetRank)
        }
    }

    fun toggleWatchlist(item: OttMediaItem) {
        viewModelScope.launch {
            val added = repository.toggleWatchlist(item)
            _uiState.update {
                it.copy(statusMessage = if (added) "Saved to Library" else "Removed from Library")
            }
        }
    }

    fun startPlayback(request: OttPlaybackRequest) {
        _uiState.update { it.copy(activePlayback = request) }
    }

    fun playLiveChannel(channel: OttLiveChannel) {
        startPlayback(
            OttPlaybackRequest(
                mediaId = channel.id,
                mediaType = OttMediaType.CHANNEL,
                title = channel.name,
                subtitleText = channel.group,
                posterUrl = channel.logoUrl,
                provider = "m3u",
                streamUrl = channel.streamUrl,
                headers = channel.headers,
                isLive = true
            )
        )
    }

    fun resumeFromHistory(entry: OttWatchHistoryEntity) {
        startPlayback(
            OttPlaybackRequest(
                mediaId = entry.mediaId,
                mediaType = OttMediaType.fromWire(entry.mediaType),
                title = entry.title,
                subtitleText = if (entry.season > 0 && entry.episode > 0) {
                    "S${entry.season} · E${entry.episode} ${entry.episodeTitle}".trim()
                } else entry.episodeTitle,
                episodeTitle = entry.episodeTitle,
                season = entry.season,
                episode = entry.episode,
                posterUrl = entry.posterUrl,
                backdropUrl = entry.backdropUrl,
                provider = entry.provider,
                streamUrl = entry.streamUrl,
                headers = OttParsers.jsonToHeaders(entry.streamHeadersJson),
                startPositionMs = if (entry.durationMs > 0 && entry.positionMs > entry.durationMs - 10_000L) {
                    0L
                } else {
                    entry.positionMs
                }
            )
        )
    }

    fun closePlayback() {
        _uiState.update { it.copy(activePlayback = null) }
    }

    fun savePlaybackProgress(request: OttPlaybackRequest, positionMs: Long, durationMs: Long) {
        viewModelScope.launch {
            repository.saveWatchProgress(request, positionMs, durationMs)
        }
    }

    fun deleteHistoryItem(key: String) {
        viewModelScope.launch { repository.deleteHistoryItem(key) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _uiState.update { it.copy(statusMessage = "Watch history cleared") }
        }
    }

    fun setSettingsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showSettingsSheet = visible) }
    }

    fun setPlayerPreference(pref: OttPlayerPreference) {
        prefs.edit().putString("player_pref", pref.name).apply()
        _uiState.update { it.copy(playerPreference = pref) }
    }

    fun setQualityPreference(pref: OttQualityPreference) {
        prefs.edit().putString("quality_pref", pref.name).apply()
        _uiState.update {
            it.copy(
                qualityPreference = pref,
                activeStreams = sortStreamsByQuality(it.activeStreams, pref)
            )
        }
    }

    fun installAddon(manifestUrl: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingSource = true) }
            repository.installAddon(manifestUrl)
                .onSuccess { addon ->
                    _uiState.update { it.copy(isMutatingSource = false, statusMessage = "Added ${addon.name}") }
                    _uiState.value.selectedDetail?.item?.let { loadStreamsFor(it, 0, 0) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isMutatingSource = false,
                            statusMessage = err.message ?: "Failed to add Stremio addon."
                        )
                    }
                }
        }
    }

    fun setAddonEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.setAddonEnabled(id, enabled) }
    }

    fun deleteAddon(id: String) {
        viewModelScope.launch {
            repository.deleteAddon(id)
            _uiState.update { it.copy(statusMessage = "Addon removed") }
        }
    }

    fun addPlaylistUrl(name: String, url: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingSource = true) }
            repository.addPlaylistFromUrl(name, url)
                .onSuccess { pl ->
                    _uiState.update {
                        it.copy(
                            isMutatingSource = false,
                            statusMessage = "Loaded ${pl.channelCount} channels from ${pl.name}"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isMutatingSource = false,
                            statusMessage = err.message ?: "Could not load playlist."
                        )
                    }
                }
        }
    }

    fun addPlaylistRaw(name: String, rawM3u: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingSource = true) }
            repository.addPlaylistFromRawText(name, rawM3u)
                .onSuccess { pl ->
                    _uiState.update {
                        it.copy(
                            isMutatingSource = false,
                            statusMessage = "Imported ${pl.channelCount} channels"
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isMutatingSource = false,
                            statusMessage = err.message ?: "Invalid M3U content."
                        )
                    }
                }
        }
    }

    fun refreshPlaylist(playlist: OttPlaylistEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isMutatingSource = true) }
            repository.refreshPlaylist(playlist)
                .onSuccess { pl ->
                    _uiState.update {
                        it.copy(isMutatingSource = false, statusMessage = "Refreshed ${pl.channelCount} channels")
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isMutatingSource = false, statusMessage = err.message ?: "Refresh failed.")
                    }
                }
        }
    }

    fun setPlaylistEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { repository.setPlaylistEnabled(id, enabled) }
    }

    fun deletePlaylist(id: String) {
        viewModelScope.launch {
            repository.deletePlaylist(id)
            _uiState.update { it.copy(statusMessage = "Playlist removed") }
        }
    }

    fun clearCatalogCache() {
        repository.clearMemoryCaches()
        _uiState.update { it.copy(statusMessage = "Cache cleared — refreshing…") }
        loadDiscover(forceRefresh = true)
    }

    fun setHostConfigAutoSync(enabled: Boolean) {
        val updated = repository.setHostConfigAutoSync(enabled)
        _uiState.update { it.copy(hostConfig = updated) }
    }

    fun syncHostConfig(urlInput: String) {
        val clean = urlInput.trim()
        if (clean.isNotEmpty()) {
            val saved = repository.setHostConfigSourceUrl(clean)
            if (saved.isFailure) {
                _uiState.update { it.copy(statusMessage = saved.exceptionOrNull()?.message ?: "Invalid config URL") }
                return
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingHostConfig = true) }
            repository.syncHostConfigNow(clean.ifBlank { null })
                .onSuccess { cfg ->
                    _uiState.update {
                        it.copy(
                            hostConfig = cfg,
                            isSyncingHostConfig = false,
                            statusMessage = "Hosts updated (${cfg.label})"
                        )
                    }
                    loadDiscover(forceRefresh = true)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingHostConfig = false,
                            statusMessage = err.message ?: "Host config sync failed."
                        )
                    }
                }
        }
    }

    fun resetHostConfig() {
        val defaults = repository.resetHostConfigToDefaults()
        _uiState.update {
            it.copy(
                hostConfig = defaults,
                statusMessage = "Reset hosts to built-in defaults"
            )
        }
        loadDiscover(forceRefresh = true)
    }

    fun consumeStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
