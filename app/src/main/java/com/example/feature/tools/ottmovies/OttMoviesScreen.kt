package com.example.feature.tools.ottmovies

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubIconBox
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubTopBar
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.data.local.OttPlaylistEntity
import com.example.data.local.OttWatchHistoryEntity
import com.example.data.local.OttWatchlistEntity

@Composable
fun OttMoviesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OttMoviesViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()

    val t = droidHubTokens()
    val accent = ottAccent()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeStatusMessage()
    }

    // Back navigation hierarchy
    BackHandler {
        when {
            state.activePlayback != null -> viewModel.closePlayback()
            state.showSettingsSheet -> viewModel.setSettingsSheetVisible(false)
            state.selectedDetail != null -> viewModel.closeDetail()
            state.activeTab != OttTab.DISCOVER -> viewModel.selectTab(OttTab.DISCOVER)
            else -> onBack()
        }
    }

    // Full-screen player takes over completely
    state.activePlayback?.let { req ->
        OttPlayerScreen(
            request = req,
            onSaveProgress = { pos, dur -> viewModel.savePlaybackProgress(req, pos, dur) },
            onClose = { viewModel.closePlayback() }
        )
        return
    }

    val savedIds = remember(watchlist) { watchlist.map { it.id }.toSet() }

    // Detail screen overlay
    state.selectedDetail?.let { detail ->
        OttDetailScreen(
            detail = detail,
            isSaved = detail.item.id in savedIds,
            isLoadingDetail = state.isDetailLoading,
            isLoadingStreams = state.isStreamsLoading,
            selectedSeason = state.selectedSeason,
            streams = state.activeStreams,
            subtitles = state.activeSubtitles,
            resumeHistory = state.latestResumeHistory,
            playerPref = state.playerPreference,
            onSelectSeason = viewModel::selectSeason,
            onEpisodeSelected = { ep ->
                viewModel.refreshStreamsForCurrentDetail(ep.season, ep.episode)
            },
            onToggleSave = { viewModel.toggleWatchlist(detail.item) },
            onPlayStream = { option, ep ->
                val resumePos = if (state.latestResumeHistory?.streamUrl == option.url) {
                    val h = state.latestResumeHistory!!
                    if (h.durationMs > 0 && h.positionMs > h.durationMs - 10_000L) 0L else h.positionMs
                } else 0L
                viewModel.startPlayback(
                    OttPlaybackRequest(
                        mediaId = detail.item.id,
                        mediaType = detail.item.type,
                        title = detail.item.title,
                        subtitleText = if (ep != null) "S${ep.season} · E${ep.episode} ${ep.title}" else option.sourceName,
                        episodeTitle = ep?.title.orEmpty(),
                        season = ep?.season ?: 0,
                        episode = ep?.episode ?: 0,
                        posterUrl = detail.item.posterUrl,
                        backdropUrl = detail.item.backdropUrl,
                        provider = detail.item.provider,
                        streamUrl = option.url,
                        headers = option.headers,
                        subtitles = (option.subtitles + state.activeSubtitles).distinctBy { it.url },
                        isLive = option.isLive,
                        startPositionMs = resumePos,
                        availableStreams = state.activeStreams
                    )
                )
            },
            onOpenSourcesSheet = { viewModel.setSettingsSheetVisible(true) },
            onRefreshStreams = { viewModel.refreshStreamsForCurrentDetail(0, 0) },
            onBack = { viewModel.closeDetail() }
        )
        if (state.showSettingsSheet) {
            OttSourcesAndSettingsSheet(
                addons = addons,
                playlists = playlists,
                playerPref = state.playerPreference,
                qualityPref = state.qualityPreference,
                isBusy = state.isMutatingSource,
                hostConfig = state.hostConfig,
                isSyncingHostConfig = state.isSyncingHostConfig,
                onToggleAutoSyncConfig = viewModel::setHostConfigAutoSync,
                onSyncHostConfig = viewModel::syncHostConfig,
                onResetHostConfig = viewModel::resetHostConfig,
                onInstallAddon = viewModel::installAddon,
                onToggleAddon = viewModel::setAddonEnabled,
                onDeleteAddon = viewModel::deleteAddon,
                onAddPlaylistUrl = viewModel::addPlaylistUrl,
                onAddPlaylistRaw = viewModel::addPlaylistRaw,
                onRefreshPlaylist = viewModel::refreshPlaylist,
                onTogglePlaylist = viewModel::setPlaylistEnabled,
                onDeletePlaylist = viewModel::deletePlaylist,
                onSelectPlayerPref = viewModel::setPlayerPreference,
                onSelectQualityPref = viewModel::setQualityPreference,
                onClearCache = viewModel::clearCatalogCache,
                onClearHistory = viewModel::clearHistory,
                onDismiss = { viewModel.setSettingsSheetVisible(false) }
            )
        }
        return
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(t.background),
        containerColor = t.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.navigationBarsPadding()) },
        topBar = {
            DroidHubTopBar(
                title = "OTT & Movies",
                subtitle = when {
                    state.activeTab == OttTab.LIVE_TV && state.liveChannels.isNotEmpty() ->
                        "${state.liveChannels.size} live channels"
                    addons.any { it.enabled } ->
                        "${addons.count { it.enabled }} addon${if (addons.count { it.enabled } > 1) "s" else ""} active"
                    else -> "Movies, series, anime & live TV"
                },
                onBack = onBack,
                backTestTag = "ott_back_button",
                actions = {
                    IconButton(
                        onClick = {
                            if (state.activeTab == OttTab.LIVE_TV) {
                                viewModel.refreshLiveChannelsFromDb(true)
                            } else {
                                viewModel.loadDiscover(true)
                            }
                        },
                        modifier = Modifier.testTag("ott_refresh_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", tint = t.textPrimary)
                    }
                    IconButton(
                        onClick = { viewModel.setSettingsSheetVisible(true) },
                        modifier = Modifier.testTag("ott_settings_button")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Sources and settings", tint = t.textPrimary)
                    }
                }
            )
        },
        bottomBar = {
            OttBottomTabBar(
                activeTab = state.activeTab,
                onSelect = viewModel::selectTab
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            when (state.activeTab) {
                OttTab.DISCOVER -> OttDiscoverTab(
                    state = state,
                    history = history,
                    savedIds = savedIds,
                    onFilterChange = viewModel::setDiscoverFilter,
                    onGenreSelect = viewModel::selectGenre,
                    onItemClick = { viewModel.openDetail(it) },
                    onSaveToggle = { viewModel.toggleWatchlist(it) },
                    onResumeHistory = { viewModel.resumeFromHistory(it) },
                    onRemoveHistory = { viewModel.deleteHistoryItem(it.key) },
                    onRetry = { viewModel.loadDiscover(true) },
                    onOpenSearch = { viewModel.selectTab(OttTab.SEARCH) }
                )
                OttTab.SEARCH -> OttSearchTab(
                    state = state,
                    onQueryChange = viewModel::onSearchQueryChange,
                    onSubmitSearch = viewModel::submitSearch,
                    onFilterChange = viewModel::setSearchFilter,
                    onClearRecents = viewModel::clearRecentSearches,
                    onItemClick = { viewModel.openDetail(it) }
                )
                OttTab.LIVE_TV -> OttLiveTvTab(
                    state = state,
                    playlists = playlists,
                    onQueryChange = viewModel::onLiveChannelQueryChange,
                    onGroupSelect = viewModel::selectLiveGroup,
                    onChannelClick = { ch ->
                        if (state.playerPreference == OttPlayerPreference.EXTERNAL) {
                            openInExternalPlayer(context, ch.streamUrl, ch.name)
                        } else {
                            viewModel.playLiveChannel(ch)
                        }
                    },
                    onOpenSources = { viewModel.setSettingsSheetVisible(true) },
                    onQuickLoadPublicIptv = {
                        viewModel.addPlaylistUrl("IPTV-org Public", OttGenres.IPTV_ORG_PUBLIC_M3U)
                    }
                )
                OttTab.LIBRARY -> OttLibraryTab(
                    watchlist = watchlist,
                    history = history,
                    activeFilter = state.libraryFilter,
                    onFilterChange = viewModel::setLibraryFilter,
                    onItemClick = { viewModel.openDetail(it) },
                    onResumeHistory = { viewModel.resumeFromHistory(it) },
                    onRemoveHistory = { viewModel.deleteHistoryItem(it.key) },
                    onClearHistory = viewModel::clearHistory,
                    onOpenDiscover = { viewModel.selectTab(OttTab.DISCOVER) }
                )
            }
        }
    }

    if (state.showSettingsSheet) {
        OttSourcesAndSettingsSheet(
            addons = addons,
            playlists = playlists,
            playerPref = state.playerPreference,
            qualityPref = state.qualityPreference,
            isBusy = state.isMutatingSource,
            hostConfig = state.hostConfig,
            isSyncingHostConfig = state.isSyncingHostConfig,
            onToggleAutoSyncConfig = viewModel::setHostConfigAutoSync,
            onSyncHostConfig = viewModel::syncHostConfig,
            onResetHostConfig = viewModel::resetHostConfig,
            onInstallAddon = viewModel::installAddon,
            onToggleAddon = viewModel::setAddonEnabled,
            onDeleteAddon = viewModel::deleteAddon,
            onAddPlaylistUrl = viewModel::addPlaylistUrl,
            onAddPlaylistRaw = viewModel::addPlaylistRaw,
            onRefreshPlaylist = viewModel::refreshPlaylist,
            onTogglePlaylist = viewModel::setPlaylistEnabled,
            onDeletePlaylist = viewModel::deletePlaylist,
            onSelectPlayerPref = viewModel::setPlayerPreference,
            onSelectQualityPref = viewModel::setQualityPreference,
            onClearCache = viewModel::clearCatalogCache,
            onClearHistory = viewModel::clearHistory,
            onDismiss = { viewModel.setSettingsSheetVisible(false) }
        )
    }
}

@Composable
private fun OttBottomTabBar(
    activeTab: OttTab,
    onSelect: (OttTab) -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    Surface(
        color = t.card,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OttTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val icon: ImageVector = when (tab) {
                    OttTab.DISCOVER -> Icons.Rounded.Explore
                    OttTab.SEARCH -> Icons.Rounded.Search
                    OttTab.LIVE_TV -> Icons.Rounded.LiveTv
                    OttTab.LIBRARY -> Icons.Rounded.Bookmark
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Tab) { onSelect(tab) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (selected) accent.copy(alpha = t.iconBoxAlpha) else Color.Transparent)
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) accent else t.textSecondary,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = DroidHubType.caption.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (selected) accent else t.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun OttDiscoverTab(
    state: OttUiState,
    history: List<OttWatchHistoryEntity>,
    savedIds: Set<String>,
    onFilterChange: (OttMediaType?) -> Unit,
    onGenreSelect: (String?) -> Unit,
    onItemClick: (OttMediaItem) -> Unit,
    onSaveToggle: (OttMediaItem) -> Unit,
    onResumeHistory: (OttWatchHistoryEntity) -> Unit,
    onRemoveHistory: (OttWatchHistoryEntity) -> Unit,
    onRetry: () -> Unit,
    onOpenSearch: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val listState = rememberLazyListState()
    val filterOptions = listOf(
        null to "All",
        OttMediaType.MOVIE to "Movies",
        OttMediaType.SERIES to "Series",
        OttMediaType.ANIME to "Anime",
        OttMediaType.OPEN to "Open Films"
    )

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("ott_discover_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Filter chips
        item(key = "discover_filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterOptions) { (type, label) ->
                    DroidHubChip(
                        label = label,
                        selected = state.discoverFilter == type,
                        onClick = { onFilterChange(type) }
                    )
                }
            }
        }

        // Hero Spotlight Pager
        if (state.discover.heroItems.isNotEmpty() && state.selectedGenre == null) {
            item(key = "discover_hero") {
                val heroItems = remember(state.discover.heroItems, state.discoverFilter) {
                    val f = state.discoverFilter
                    val filtered = if (f == null) state.discover.heroItems else state.discover.heroItems.filter { it.type == f }
                    filtered.ifEmpty { state.discover.heroItems }
                }
                val pagerState = rememberPagerState(pageCount = { heroItems.size })
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        pageSpacing = 12.dp
                    ) { page ->
                        val item = heroItems[page]
                        OttHeroBanner(
                            item = item,
                            isSaved = item.id in savedIds,
                            onWatchClick = { onItemClick(item) },
                            onSaveClick = { onSaveToggle(item) }
                        )
                    }
                    if (heroItems.size > 1) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            repeat(heroItems.size) { idx ->
                                val active = idx == pagerState.currentPage
                                Box(
                                    modifier = Modifier
                                        .padding(horizontal = 3.dp)
                                        .height(6.dp)
                                        .width(if (active) 18.dp else 6.dp)
                                        .clip(CircleShape)
                                        .background(if (active) accent else t.progressTrack)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Warning banner if partial load
        state.discover.warningMessage?.let { warn ->
            item(key = "discover_warning") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    DroidHubCard(color = t.cardSub) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text(warn, style = DroidHubType.caption, color = t.textSecondary, modifier = Modifier.weight(1f))
                            Text(
                                "Retry",
                                style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                modifier = Modifier.clickable(onClick = onRetry).padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Continue Watching rail
        if (history.isNotEmpty() && state.discoverFilter == null && state.selectedGenre == null) {
            item(key = "discover_continue") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Continue watching",
                        style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                        color = t.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(history.take(10), key = { it.key }) { entry ->
                            OttContinueWatchingCard(
                                entry = entry,
                                onResume = { onResumeHistory(entry) },
                                onRemove = { onRemoveHistory(entry) }
                            )
                        }
                    }
                }
            }
        }

        // Loading / error
        if (state.isDiscoverLoading) {
            item(key = "discover_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent)
                        Text("Loading trending titles…", style = DroidHubType.body, color = t.textSecondary)
                    }
                }
            }
        } else if (state.discoverError != null) {
            item(key = "discover_error") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    DroidHubErrorState(message = state.discoverError, onRetry = onRetry)
                }
            }
        }

        // Genre Browse
        if (state.discoverFilter == null || state.discoverFilter == OttMediaType.MOVIE || state.discoverFilter == OttMediaType.SERIES) {
            item(key = "discover_genres") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Browse genres",
                        style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold, fontSize = 17.sp),
                        color = t.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(OttGenres.movieGenres, key = { it }) { g ->
                            DroidHubChip(
                                label = g,
                                selected = state.selectedGenre == g,
                                onClick = { onGenreSelect(g) }
                            )
                        }
                    }
                }
            }
        }

        // Selected Genre results
        if (state.selectedGenre != null) {
            item(key = "discover_genre_results") {
                if (state.isGenreLoading) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                } else {
                    OttMediaRail(
                        title = "${state.selectedGenre} picks",
                        items = state.genreItems,
                        onItemClick = onItemClick,
                        actionLabel = "Clear",
                        onActionClick = { onGenreSelect(null) }
                    )
                }
            }
        }

        // Category Rails
        val showAll = state.discoverFilter == null
        if (showAll || state.discoverFilter == OttMediaType.OPEN) {
            item(key = "rail_open_classics") {
                OttMediaRail(
                    title = "Open Films — Instant Play",
                    items = state.discover.openClassics,
                    onItemClick = onItemClick
                )
            }
        }
        if (showAll || state.discoverFilter == OttMediaType.MOVIE) {
            item(key = "rail_movies") {
                OttMediaRail(
                    title = "Trending Movies",
                    items = state.discover.trendingMovies,
                    onItemClick = onItemClick,
                    actionLabel = "Search",
                    onActionClick = onOpenSearch
                )
            }
        }
        if (showAll || state.discoverFilter == OttMediaType.SERIES) {
            item(key = "rail_series") {
                OttMediaRail(
                    title = "Popular Series",
                    items = state.discover.popularSeries,
                    onItemClick = onItemClick
                )
            }
        }
        if (showAll || state.discoverFilter == OttMediaType.ANIME) {
            item(key = "rail_anime") {
                OttMediaRail(
                    title = "Top Anime",
                    items = state.discover.topAnime,
                    onItemClick = onItemClick
                )
            }
        }
        if (showAll || state.discoverFilter == OttMediaType.OPEN) {
            item(key = "rail_archive") {
                OttMediaRail(
                    title = "Public Domain Classics",
                    items = state.discover.archiveMovies,
                    onItemClick = onItemClick
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OttSearchTab(
    state: OttUiState,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onFilterChange: (OttMediaType?) -> Unit,
    onClearRecents: () -> Unit,
    onItemClick: (OttMediaItem) -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val filters = listOf(
        null to "All",
        OttMediaType.MOVIE to "Movies",
        OttMediaType.SERIES to "Series",
        OttMediaType.ANIME to "Anime",
        OttMediaType.OPEN to "Open Films"
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            DroidHubSearchBar(
                query = state.searchQuery,
                onQueryChange = onQueryChange,
                placeholder = "Search movies, series, anime…",
                testTag = "ott_search_input"
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters) { (type, label) ->
                DroidHubChip(
                    label = label,
                    selected = state.searchFilter == type,
                    onClick = { onFilterChange(type) }
                )
            }
        }

        when {
            state.isSearching -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text("Searching catalogs…", style = DroidHubType.body, color = t.textSecondary)
                    }
                }
            }
            state.searchError != null -> {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    DroidHubErrorState(
                        message = state.searchError,
                        onRetry = { onSubmitSearch(state.searchQuery) }
                    )
                }
            }
            state.searchQuery.trim().length < 2 -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (state.recentSearches.isNotEmpty()) {
                        item(key = "recent_searches") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Recent searches", style = DroidHubType.cardTitle, color = t.textPrimary)
                                    Text(
                                        "Clear",
                                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = accent,
                                        modifier = Modifier.clickable(onClick = onClearRecents).padding(6.dp)
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    state.recentSearches.forEach { term ->
                                        Surface(
                                            shape = CircleShape,
                                            color = t.card,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { onSubmitSearch(term) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(Icons.Rounded.History, contentDescription = null, tint = t.textMuted, modifier = Modifier.size(16.dp))
                                                Text(term, style = DroidHubType.caption, color = t.textPrimary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "search_suggestions") {
                        DroidHubEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "Find something to watch",
                            description = "Search trending Movies, TV Series, Anime, or public-domain Open Films in one place.",
                            accent = accent
                        )
                    }
                }
            }
            state.searchResults.isEmpty() -> {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.Movie,
                        title = "No matches found",
                        description = "Try a shorter title or switch the category filter above.",
                        accent = accent
                    )
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(state.searchResults, key = { it.id }) { item ->
                        OttMediaPosterCard(
                            item = item,
                            widthDp = 120,
                            onClick = { onItemClick(item) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OttLiveTvTab(
    state: OttUiState,
    playlists: List<OttPlaylistEntity>,
    onQueryChange: (String) -> Unit,
    onGroupSelect: (String) -> Unit,
    onChannelClick: (OttLiveChannel) -> Unit,
    onOpenSources: () -> Unit,
    onQuickLoadPublicIptv: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val groups = remember(state.liveChannels) {
        listOf("All") + state.liveChannels.map { it.group }.distinct().sorted().take(24)
    }
    val filteredChannels = remember(state.liveChannels, state.liveSelectedGroup, state.liveChannelQuery) {
        val q = state.liveChannelQuery.trim()
        state.liveChannels.filter { ch ->
            (state.liveSelectedGroup == "All" || ch.group == state.liveSelectedGroup) &&
                (q.isEmpty() || ch.name.contains(q, ignoreCase = true) || ch.group.contains(q, ignoreCase = true))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.liveChannels.isNotEmpty()) {
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                DroidHubSearchBar(
                    query = state.liveChannelQuery,
                    onQueryChange = onQueryChange,
                    placeholder = "Search ${state.liveChannels.size} channels…",
                    testTag = "ott_live_search_input"
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups, key = { it }) { grp ->
                    DroidHubChip(
                        label = grp,
                        selected = state.liveSelectedGroup == grp,
                        onClick = { onGroupSelect(grp) }
                    )
                }
            }
        }

        when {
            state.isLiveLoading || state.isMutatingSource -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(color = accent, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        Text("Loading M3U playlists…", style = DroidHubType.body, color = t.textSecondary)
                    }
                }
            }
            playlists.isEmpty() || state.liveChannels.isEmpty() -> {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        DroidHubEmptyState(
                            icon = Icons.Rounded.LiveTv,
                            title = "No Live TV channels yet",
                            description = "Import your own M3U/M3U8 playlist or load the public free-to-air IPTV-org directory.",
                            actionLabel = "Load IPTV-org public list",
                            onAction = onQuickLoadPublicIptv,
                            accent = accent
                        )
                        DroidHubCard(onClick = onOpenSources) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                DroidHubIconBox(Icons.Rounded.Settings, tint = t.accent, size = 40.dp, iconSize = 20.dp)
                                Column(Modifier.weight(1f)) {
                                    Text("Add custom M3U URL or paste text", style = DroidHubType.itemTitle, color = t.textPrimary)
                                    Text("Open Sources & Settings to manage playlists", style = DroidHubType.caption, color = t.textSecondary)
                                }
                            }
                        }
                    }
                }
            }
            filteredChannels.isEmpty() -> {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.Search,
                        title = "No channels match",
                        description = "Clear the search box or pick another group chip.",
                        accent = accent
                    )
                }
            }
            else -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).testTag("ott_live_list")
                ) {
                    items(filteredChannels, key = { it.id }) { channel ->
                        OttLiveChannelRow(channel = channel, onClick = { onChannelClick(channel) })
                    }
                }
            }
        }
    }
}

@Composable
private fun OttLibraryTab(
    watchlist: List<OttWatchlistEntity>,
    history: List<OttWatchHistoryEntity>,
    activeFilter: OttMediaType?,
    onFilterChange: (OttMediaType?) -> Unit,
    onItemClick: (OttMediaItem) -> Unit,
    onResumeHistory: (OttWatchHistoryEntity) -> Unit,
    onRemoveHistory: (OttWatchHistoryEntity) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDiscover: () -> Unit
) {
    val t = droidHubTokens()
    val accent = ottAccent()
    val filteredWatchlist = remember(watchlist, activeFilter) {
        if (activeFilter == null) watchlist else watchlist.filter { it.mediaType.equals(activeFilter.wire, true) }
    }
    val filters = listOf(
        null to "All",
        OttMediaType.MOVIE to "Movies",
        OttMediaType.SERIES to "Series",
        OttMediaType.ANIME to "Anime",
        OttMediaType.OPEN to "Open Films"
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("ott_library_list"),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (history.isNotEmpty()) {
            item(key = "library_history") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Watch history", style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold), color = t.textPrimary)
                        Text(
                            "Clear all",
                            style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = t.error,
                            modifier = Modifier.clickable(onClick = onClearHistory).padding(6.dp)
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(history, key = { it.key }) { entry ->
                            OttContinueWatchingCard(
                                entry = entry,
                                onResume = { onResumeHistory(entry) },
                                onRemove = { onRemoveHistory(entry) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "library_saved_header") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Saved watchlist (${watchlist.size})",
                    style = DroidHubType.cardTitle.copy(fontWeight = FontWeight.Bold),
                    color = t.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filters) { (type, label) ->
                        DroidHubChip(
                            label = label,
                            selected = activeFilter == type,
                            onClick = { onFilterChange(type) }
                        )
                    }
                }
            }
        }

        if (filteredWatchlist.isEmpty()) {
            item(key = "library_empty") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.Bookmark,
                        title = "Your watchlist is empty",
                        description = "Tap the bookmark icon on any movie, series, or anime to save it here privately on your phone.",
                        actionLabel = "Explore Discover",
                        onAction = onOpenDiscover,
                        accent = accent
                    )
                }
            }
        } else {
            items(filteredWatchlist, key = { it.id }) { entity ->
                val item = remember(entity) { entity.toMediaItem() }
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Surface(
                        shape = DroidHubShapes.Card,
                        color = t.card,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DroidHubShapes.Card)
                            .clickable(role = Role.Button) { onItemClick(item) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OttPosterImage(
                                url = item.posterUrl,
                                contentDescription = item.title,
                                modifier = Modifier
                                    .width(52.dp)
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(item.title, style = DroidHubType.itemTitle, color = t.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = listOfNotNull(
                                    item.type.label,
                                    item.year.takeIf { it.isNotBlank() },
                                    item.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }
                                ).joinToString(" · ")
                                Text(sub, style = DroidHubType.caption, color = t.textSecondary, maxLines = 1)
                            }
                            Icon(Icons.Rounded.Bookmark, contentDescription = "Saved", tint = accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}
