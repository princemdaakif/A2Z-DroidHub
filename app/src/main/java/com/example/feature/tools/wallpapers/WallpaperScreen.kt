package com.example.feature.tools.wallpapers

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.data.local.WallpaperEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WallpaperScreen(
    initialWallpaperId: String? = null,
    onConsumeInitialArg: () -> Unit = {},
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: WallpaperViewModel = hiltViewModel()
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val allWallpapers by viewModel.allWallpapers.collectAsStateWithLifecycle()
    val feedWallpapers by viewModel.filteredFeedWallpapers.collectAsStateWithLifecycle()
    val categoryDetailWallpapers by viewModel.categoryDetailWallpapers.collectAsStateWithLifecycle()
    val viewerWallpapers by viewModel.viewerWallpapers.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recentlyViewed by viewModel.recentlyViewed.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedWallpapers.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val historyEvents by viewModel.historyEvents.collectAsStateWithLifecycle()
    val selectedWallpaper by viewModel.selectedWallpaper.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(initialWallpaperId) {
        if (!initialWallpaperId.isNullOrBlank()) {
            viewModel.openWallpaperById(initialWallpaperId)
            onConsumeInitialArg()
        }
    }

    LaunchedEffect(ui.statusMessage) {
        val msg = ui.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeStatusMessage()
    }

    val cachedByCategory = remember(allWallpapers) {
        allWallpapers.groupingBy { it.category }.eachCount()
    }
    val categoryPreviewThumbs = remember(allWallpapers, ui.brokenWallpaperIds, context) {
        val map = mutableMapOf<WallpaperCategory, String>()
        WallpaperCategory.browsableCategories.forEach { cat ->
            if (cat == WallpaperCategory.ANIME) {
                // Strictly lock Male Anime category card artwork to curated male anime illustration
                map[cat] = cat.resolvedFallbackThumbUrl(context.packageName)
            } else {
                val match = allWallpapers.firstOrNull {
                    it.id !in ui.brokenWallpaperIds &&
                        WallpaperSfwGuard.isSafeWallpaper(it) &&
                        WallpaperCategory.matchesEntity(cat, it.category)
                }
                if (match != null) map[cat] = match.thumbUrl
            }
        }
        map
    }
    val recentSearches = remember(settings.wallpaperRecentSearchesCsv) {
        viewModel.parseRecentSearches(settings.wallpaperRecentSearchesCsv)
    }

    WallpaperDarkTheme {
        // 1. Full-Screen Immersive Swipeable Viewer
        val activeViewerItem = selectedWallpaper
        if (activeViewerItem != null) {
            val playlist = remember(viewerWallpapers, activeViewerItem) {
                viewerWallpapers.ifEmpty { listOf(activeViewerItem) }
            }
            val similarWallpapers = remember(activeViewerItem.id, allWallpapers, ui.brokenWallpaperIds) {
                viewModel.computeSimilarWallpapers(activeViewerItem)
            }
            WallpaperViewerScreen(
                wallpapers = playlist,
                currentWallpaper = activeViewerItem,
                similarWallpapers = similarWallpapers,
                downloadProgressMap = downloadProgress,
                isApplying = ui.isApplying,
                isPreparingAction = ui.isPreparingShareOrCrop,
                collections = collections,
                onPageChanged = viewModel::onViewerPageChanged,
                onClose = viewModel::closeViewer,
                onToggleFavorite = viewModel::toggleFavorite,
                onDownload = viewModel::downloadWallpaper,
                onApply = viewModel::applyWallpaper,
                onShare = { wp ->
                    viewModel.prepareShareIntent(wp) { intent ->
                        runCatching { context.startActivity(intent) }
                    }
                },
                onCropAndSet = { wp ->
                    viewModel.prepareCropAndSetIntent(wp) { intent ->
                        runCatching { context.startActivity(intent) }
                    }
                },
                onOpenSimilar = { wp ->
                    viewModel.openWallpaper(wp, similarWallpapers)
                },
                onCreateCollection = viewModel::createCollection,
                onAssignCollection = { wp, cid -> viewModel.assignToCollection(wp, cid) },
                modifier = modifier.fillMaxSize()
            )
            return@WallpaperDarkTheme
        }

        // 2. Live Search Screen Overlay (400ms debounced + Recent + Male-Focused Trending Tags + SFW Guard)
        if (ui.isSearchOverlayOpen) {
            WallpaperSearchScreen(
                query = ui.searchQuery,
                filterNotice = ui.searchFilterNotice,
                isSearching = ui.isSearching,
                results = ui.searchResults,
                recentSearches = recentSearches,
                onQueryChange = viewModel::onSearchQueryChange,
                onSubmitSearch = { q -> viewModel.submitSearch(q) },
                onRemoveRecent = viewModel::removeRecentSearch,
                onClearRecents = viewModel::clearRecentSearches,
                onOpenWallpaper = { wp -> viewModel.openWallpaper(wp, ui.searchResults) },
                onToggleFavorite = viewModel::toggleFavorite,
                onMarkBroken = viewModel::markWallpaperBroken,
                onClose = viewModel::closeSearchOverlay,
                modifier = modifier.fillMaxSize()
            )
            return@WallpaperDarkTheme
        }

        // 3. Dedicated Zedge Infinite-Scroll Category Detail Screen
        val activeCategory = ui.activeCategoryDetail
        if (activeCategory != null) {
            WallpaperCategoryDetailScreen(
                category = activeCategory,
                sort = ui.categoryDetailSort,
                wallpapers = categoryDetailWallpapers,
                isLoading = ui.isCategoryDetailLoading,
                isLoadingMore = ui.isCategoryDetailLoadingMore,
                onSelectSort = viewModel::selectCategoryDetailSort,
                onOpenWallpaper = { wp -> viewModel.openWallpaper(wp, categoryDetailWallpapers) },
                onToggleFavorite = viewModel::toggleFavorite,
                onMarkBroken = viewModel::markWallpaperBroken,
                onLoadMore = viewModel::loadMoreCategoryDetail,
                onBack = viewModel::closeCategoryDetail,
                modifier = modifier.fillMaxSize()
            )
            return@WallpaperDarkTheme
        }

        BackHandler(enabled = ui.activeTab != WallpaperSubTab.DISCOVER) {
            viewModel.selectTab(WallpaperSubTab.DISCOVER)
        }

        // 4. Main Streamlined 4-Tab Zedge Obsidian Hub
        Scaffold(
            modifier = modifier
                .fillMaxSize()
                .background(WpPalette.Background),
            containerColor = WpPalette.Background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WpPalette.Background)
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    // Compact Flagship Header with Emerald SFW • SAFE Badge
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("wp_top_back_btn")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = WpPalette.TextPrimary
                                )
                            }
                            Text(
                                text = "Wallpaper Studio",
                                style = DsType.titleLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)),
                                color = WpPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(Modifier.width(4.dp))
                            WpSfwSafeBadge(modifier = Modifier.testTag("wp_sfw_safe_badge"))
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = viewModel::pickRandomWallpaper,
                                modifier = Modifier.testTag("wp_random_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Shuffle,
                                    contentDescription = "Shuffle random wallpaper",
                                    tint = WpPalette.Cyan
                                )
                            }
                            IconButton(
                                onClick = { viewModel.refreshFeed(resetPage = true) },
                                modifier = Modifier.testTag("wp_refresh_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Refresh wallpapers",
                                    tint = WpPalette.TextPrimary
                                )
                            }
                        }
                    }

                    // Sleek Pill Search Bar + Contextual Security Status Banner (Discover & Categories)
                    if (ui.activeTab == WallpaperSubTab.DISCOVER || ui.activeTab == WallpaperSubTab.CATEGORIES) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .height(46.dp)
                                .clip(CircleShape)
                                .clickable { viewModel.openSearchOverlay() }
                                .testTag("wp_search_pill_trigger"),
                            shape = CircleShape,
                            color = WpPalette.Surface,
                            border = BorderStroke(1.dp, WpPalette.Border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Search,
                                    contentDescription = "Search",
                                    tint = WpPalette.TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = "Search AMOLED, cars, male anime, nature...",
                                    style = DsType.bodySecondary,
                                    color = WpPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        WpSfwSecurityStatusBanner(
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                                .testTag("wp_sfw_status_banner")
                        )
                        Spacer(Modifier.height(2.dp))
                    }

                    if (ui.isLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = WpPalette.IrisBright,
                            trackColor = WpPalette.SurfaceHigh
                        )
                    } else {
                        HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)
                    }
                }
            },
            bottomBar = {
                Column(modifier = Modifier.background(WpPalette.SurfaceLow)) {
                    HorizontalDivider(thickness = 0.5.dp, color = WpPalette.Border)
                    NavigationBar(
                        containerColor = WpPalette.SurfaceLow,
                        tonalElevation = 0.dp,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        val navItems = listOf(
                            Triple(WallpaperSubTab.DISCOVER, "Discover", Icons.Rounded.Explore),
                            Triple(WallpaperSubTab.CATEGORIES, "Categories", Icons.Rounded.GridView),
                            Triple(WallpaperSubTab.COLLECTIONS, "Saved", Icons.Rounded.Favorite),
                            Triple(WallpaperSubTab.SETTINGS, "Settings", Icons.Rounded.Tune)
                        )
                        navItems.forEach { (tab, label, icon) ->
                            val selected = ui.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = { Text(label, maxLines = 1, softWrap = false) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = WpPalette.IrisBright,
                                    selectedTextColor = WpPalette.TextPrimary,
                                    indicatorColor = WpPalette.IrisContainer,
                                    unselectedIconColor = WpPalette.TextSecondary,
                                    unselectedTextColor = WpPalette.TextSecondary
                                ),
                                modifier = Modifier.testTag("wp_nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (ui.activeTab) {
                    WallpaperSubTab.DISCOVER -> DiscoverGalleryTab(
                        ui = ui,
                        wallpapers = feedWallpapers,
                        onSelectFeedMode = viewModel::selectFeedMode,
                        onSelectCategory = { cat -> viewModel.selectCategory(cat, switchToDiscover = false) },
                        onSearchTag = { tag -> viewModel.submitSearch(tag) },
                        onOpenWallpaper = { wp, list -> viewModel.openWallpaper(wp, list) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onMarkBroken = viewModel::markWallpaperBroken,
                        onLoadMore = { viewModel.refreshFeed(resetPage = false) },
                        onRetry = { viewModel.refreshFeed(resetPage = true) }
                    )

                    WallpaperSubTab.CATEGORIES -> WallpaperCategoriesTab(
                        cachedByCategory = cachedByCategory,
                        categoryPreviewThumbs = categoryPreviewThumbs,
                        onOpenCategoryDetail = viewModel::openCategoryDetail
                    )

                    WallpaperSubTab.COLLECTIONS, WallpaperSubTab.HISTORY -> WallpaperSavedTab(
                        activeSection = ui.savedSectionTab,
                        favorites = favorites,
                        collections = collections,
                        downloaded = downloaded,
                        recentlyViewed = recentlyViewed,
                        historyEvents = historyEvents,
                        onSelectSection = viewModel::selectSavedSectionTab,
                        onOpenWallpaper = { wp, list -> viewModel.openWallpaper(wp, list) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onMarkBroken = viewModel::markWallpaperBroken,
                        onCreateCollection = viewModel::createCollection,
                        onDeleteCollection = viewModel::deleteCollection,
                        onDeleteDownload = viewModel::deleteDownloadedWallpaper,
                        onClearHistory = viewModel::clearHistory
                    )

                    WallpaperSubTab.SETTINGS -> WallpaperSettingsTab(
                        settings = settings,
                        sourceHealth = ui.sourceHealth,
                        cachedCount = allWallpapers.size,
                        cacheSizeBytes = ui.cacheSizeBytes,
                        onUpdateSettings = viewModel::updateWallpaperSettings,
                        onToggleSource = viewModel::toggleSourceEnabled,
                        onTestNotification = viewModel::triggerManualDailyNotificationTest,
                        onClearCache = viewModel::clearTransientCache
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverGalleryTab(
    ui: WallpaperUiState,
    wallpapers: List<WallpaperEntity>,
    onSelectFeedMode: (WallpaperFeedMode) -> Unit,
    onSelectCategory: (WallpaperCategory) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenWallpaper: (WallpaperEntity, List<WallpaperEntity>) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onMarkBroken: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    val listState = rememberLazyListState()
    val spotlightItems = remember(ui.dailySpotlightItems, wallpapers, ui.brokenWallpaperIds) {
        val primary = ui.dailySpotlightItems.filterNot { it.id in ui.brokenWallpaperIds }
        if (primary.isNotEmpty()) primary.take(10)
        else wallpapers.filter { it.isTrending }.take(8).ifEmpty { wallpapers.take(6) }
    }
    val gridRows = remember(wallpapers) { wallpapers.chunked(2) }

    // Infinite scroll auto-pagination near the bottom
    val shouldLoadMore by remember(gridRows.size, ui.isLoading, ui.isLoadingMore) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 4 && lastVisible >= total - 3 && !ui.isLoading && !ui.isLoadingMore && wallpapers.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Horizontal Feed Mode Strip
        item(key = "wp_feed_modes") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(WallpaperFeedMode.entries, key = { it.name }) { mode ->
                    WpSelectPill(
                        label = mode.label,
                        selected = ui.feedMode == mode,
                        accentColor = WpPalette.IrisBright,
                        onClick = { onSelectFeedMode(mode) },
                        testTag = "wp_feed_${mode.name.lowercase()}"
                    )
                }
            }
        }

        // Quick Category Pills (with "Male Anime" enforced)
        item(key = "wp_category_chips") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(WallpaperCategory.discoverChipCategories, key = { it.name }) { cat ->
                    WpSelectPill(
                        label = cat.displayName,
                        selected = ui.selectedCategory == cat,
                        accentColor = WpPalette.Cyan,
                        compact = true,
                        onClick = { onSelectCategory(cat) },
                        testTag = "wp_cat_chip_${cat.name.lowercase()}"
                    )
                }
            }
        }

        // Curated Safe Male-Focused Trending Tags Strip
        item(key = "wp_discover_safe_tags") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(WallpaperParsingAndValidation.TRENDING_SEARCH_KEYWORDS, key = { "disc_tag_$it" }) { tag ->
                    Surface(
                        shape = CircleShape,
                        color = WpPalette.IrisContainer.copy(alpha = 0.55f),
                        border = BorderStroke(0.75.dp, WpPalette.Iris.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSearchTag(tag) }
                            .testTag("wp_discover_tag_${tag.lowercase().replace(' ', '_')}")
                    ) {
                        Text(
                            text = tag,
                            style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                            color = WpPalette.OnIrisContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Featured Daily Spotlight Carousel (snapping portrait cards)
        if (ui.selectedCategory == WallpaperCategory.ALL && spotlightItems.isNotEmpty()) {
            item(key = "wp_daily_spotlight_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = WpPalette.Gold4K,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Daily Spotlight",
                            style = DsType.titleSmall,
                            color = WpPalette.TextPrimary
                        )
                    }
                    WpPillBadge(
                        text = "FRESH TODAY",
                        containerColor = WpPalette.EmeraldOk.copy(alpha = 0.14f),
                        contentColor = WpPalette.EmeraldOk
                    )
                }
            }
            item(key = "wp_daily_spotlight_carousel") {
                val carouselState = rememberLazyListState()
                LazyRow(
                    state = carouselState,
                    flingBehavior = rememberSnapFlingBehavior(lazyListState = carouselState),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(spotlightItems, key = { "spot_${it.id}" }) { wp ->
                        DailySpotlightCard(
                            wallpaper = wp,
                            onClick = { onOpenWallpaper(wp, spotlightItems) },
                            onBroken = { onMarkBroken(wp.id) }
                        )
                    }
                }
            }
        }

        // Main 2-Column 9:16 Full-Bleed Portrait Grid
        if (wallpapers.isEmpty() && ui.isLoading) {
            item(key = "wp_grid_shimmer") {
                WallpaperShimmerGrid(count = 6)
            }
        } else if (wallpapers.isEmpty()) {
            item(key = "wp_empty_state") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CleanEmptyState(
                        icon = Icons.Rounded.Wallpaper,
                        title = "No wallpapers loaded yet",
                        subtitle = ui.errorMessage ?: "Check your connection or switch categories and tap Retry."
                    )
                    Button(
                        onClick = onRetry,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = WpPalette.Iris)
                    ) {
                        Text("Retry Fetch", color = Color.White)
                    }
                }
            }
        } else {
            item(key = "wp_gallery_section_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (ui.selectedCategory == WallpaperCategory.ALL) ui.feedMode.label
                        else "${ui.selectedCategory.fullTitle} · ${ui.feedMode.label}",
                        style = DsType.titleSmall,
                        color = WpPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (ui.activeSourceNote.isNotBlank()) {
                        Text(
                            text = ui.activeSourceNote,
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            items(gridRows, key = { pair -> "row_${pair.first().id}_${pair.size}" }) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    pair.forEach { wp ->
                        WallpaperGridCard(
                            wallpaper = wp,
                            onClick = { onOpenWallpaper(wp, wallpapers) },
                            onToggleFavorite = { onToggleFavorite(wp) },
                            onBroken = { onMarkBroken(wp.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            item(key = "wp_pagination_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (ui.isLoadingMore) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = WpPalette.IrisBright
                            )
                            Text("Loading more wallpapers...", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                        }
                    } else {
                        TextButton(
                            onClick = onLoadMore,
                            modifier = Modifier.testTag("wp_load_more_btn")
                        ) {
                            Text("Load more", color = WpPalette.IrisBright)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailySpotlightCard(
    wallpaper: WallpaperEntity,
    onClick: () -> Unit,
    onBroken: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(156.dp)
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("wp_spotlight_${wallpaper.id}")
    ) {
        WpGridThumbImage(
            url = wallpaper.thumbUrl,
            contentDescription = wallpaper.title,
            fallbackHex = wallpaper.dominantColorHex,
            shape = RoundedCornerShape(16.dp),
            onBroken = onBroken,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(84.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xCC0B0C10))
                    )
                )
        )
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color(0xB80B0C10),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Text(
                    text = "TRENDING",
                    style = DsType.monoLabel.copy(fontWeight = DesignTokens.WeightStrong),
                    color = WpPalette.Cyan,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            WpQualityBadge(wallpaper.qualityTier, compactGlass = true)
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = wallpaper.title,
                style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = wallpaper.category,
                style = DsType.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Zedge-Style Full-Bleed Portrait 9:16 Grid Card:
 * - Zero bulky borders or cluttered text underneath
 * - Tiny translucent 4K/HD glass badge in top-left corner
 * - Subtle quick-heart icon in bottom-right corner (+ tiny download check when saved)
 */
@Composable
internal fun WallpaperGridCard(
    wallpaper: WallpaperEntity,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onBroken: (() -> Unit)? = null,
    showFavoriteButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    val heartScale by animateFloatAsState(
        targetValue = if (wallpaper.isFavorite) 1.12f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "wp_heart_scale"
    )
    Box(
        modifier = modifier
            .aspectRatio(9f / 16f)
            .clip(RoundedCornerShape(14.dp))
            .background(WpPalette.Surface)
            .clickable(onClick = onClick)
            .testTag("wp_card_${wallpaper.id}")
    ) {
        WpGridThumbImage(
            url = wallpaper.thumbUrl,
            contentDescription = wallpaper.title,
            fallbackHex = wallpaper.dominantColorHex,
            shape = RoundedCornerShape(14.dp),
            onBroken = onBroken,
            modifier = Modifier.fillMaxSize()
        )

        // Top-left crisp glass quality pill + optional top-right download badge
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            WpQualityBadge(wallpaper.qualityTier, compactGlass = true)
            if (!wallpaper.localFileUri.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xB80B0C10)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = WpPalette.EmeraldOk,
                        modifier = Modifier
                            .padding(3.dp)
                            .size(14.dp)
                    )
                }
            }
        }

        // Subtle quick-heart button in bottom-right corner
        if (showFavoriteButton) {
            Surface(
                shape = CircleShape,
                color = Color(0x9E0B0C10),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleFavorite)
                    .testTag("wp_fav_${wallpaper.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (wallpaper.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Toggle favorite",
                        tint = if (wallpaper.isFavorite) Color(0xFFF43F5E) else Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .size(17.dp)
                            .scale(heartScale)
                    )
                }
            }
        }
    }
}

@Composable
internal fun WallpaperShimmerGrid(count: Int = 6) {
    val rows = remember(count) { (0 until count).toList().chunked(2) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { _ ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(14.dp))
                    ) {
                        WpShimmerBox()
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun WpSelectPill(
    label: String,
    selected: Boolean,
    accentColor: Color = WpPalette.IrisBright,
    compact: Boolean = false,
    onClick: () -> Unit,
    testTag: String = ""
) {
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .then(if (testTag.isNotBlank()) Modifier.testTag(testTag) else Modifier),
        shape = CircleShape,
        color = if (selected) accentColor.copy(alpha = 0.18f) else WpPalette.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accentColor.copy(alpha = 0.65f) else WpPalette.Border
        )
    ) {
        Text(
            text = label,
            style = if (compact) DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong)
            else DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
            color = if (selected) WpPalette.TextPrimary else WpPalette.TextSecondary,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(
                horizontal = if (compact) 12.dp else 14.dp,
                vertical = if (compact) 7.dp else 8.dp
            )
        )
    }
}

/**
 * Live Search Screen with 400ms Debounce, Recent Searches, and 1-Tap Trending Tags
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WallpaperSearchScreen(
    query: String,
    filterNotice: String?,
    isSearching: Boolean,
    results: List<WallpaperEntity>,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onOpenWallpaper: (WallpaperEntity) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onMarkBroken: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    val gridRows = remember(results) { results.chunked(2) }

    Scaffold(
        modifier = modifier.background(WpPalette.Background),
        containerColor = WpPalette.Background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WpPalette.Background)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("wp_search_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Close search",
                            tint = WpPalette.TextPrimary
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = CircleShape,
                        color = WpPalette.Surface,
                        border = BorderStroke(1.dp, WpPalette.IrisBright.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = WpPalette.IrisBright,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Search AMOLED, cars, male anime, nature...",
                                        style = DsType.bodySecondary,
                                        color = WpPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = DsType.body.copy(color = WpPalette.TextPrimary),
                                    cursorBrush = SolidColor(WpPalette.IrisBright),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(query) }),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                        .testTag("wp_search_input")
                                )
                            }
                            if (query.isNotEmpty()) {
                                IconButton(
                                    onClick = { onQueryChange("") },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = WpPalette.TextSecondary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                WpSfwSecurityStatusBanner(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                )

                if (!filterNotice.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = WpPalette.SfwEmeraldFill.copy(alpha = 0.22f),
                        border = BorderStroke(0.75.dp, WpPalette.SfwEmeraldAccent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                            .testTag("wp_search_filter_notice")
                    ) {
                        Text(
                            text = filterNotice,
                            style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                            color = WpPalette.SfwEmeraldAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                if (isSearching) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = WpPalette.Cyan,
                        trackColor = WpPalette.SurfaceHigh
                    )
                } else {
                    HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (query.isBlank()) {
                // Recent Searches
                if (recentSearches.isNotEmpty()) {
                    item(key = "wp_recent_searches") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recent Searches", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                                TextButton(onClick = onClearRecents) {
                                    Text("Clear", color = WpPalette.TextSecondary)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                recentSearches.forEach { term ->
                                    Surface(
                                        shape = CircleShape,
                                        color = WpPalette.Surface,
                                        border = BorderStroke(1.dp, WpPalette.Border),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { onSubmitSearch(term) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.History,
                                                contentDescription = null,
                                                tint = WpPalette.TextSecondary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = term,
                                                style = DsType.labelSmall,
                                                color = WpPalette.TextPrimary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remove $term",
                                                tint = WpPalette.TextSecondary,
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onRemoveRecent(term) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 1-Tap Trending Tag Pills
                item(key = "wp_trending_tags") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Trending Now", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WallpaperParsingAndValidation.TRENDING_SEARCH_KEYWORDS.forEach { tag ->
                                Surface(
                                    shape = CircleShape,
                                    color = WpPalette.IrisContainer.copy(alpha = 0.7f),
                                    border = BorderStroke(1.dp, WpPalette.Iris.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { onSubmitSearch(tag) }
                                        .testTag("wp_trending_tag_${tag.lowercase()}")
                                ) {
                                    Text(
                                        text = tag,
                                        style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                                        color = WpPalette.OnIrisContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (results.isEmpty() && isSearching) {
                item(key = "wp_search_shimmer") {
                    WallpaperShimmerGrid(count = 6)
                }
            } else if (results.isEmpty()) {
                item(key = "wp_search_empty") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        CleanEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "No SFW matches for \"$query\"",
                            subtitle = "Try safe terms like AMOLED Male Anime, Anime Boy, Anime Warrior, Supercars, or Minimal."
                        )
                    }
                }
            } else {
                item(key = "wp_search_count") {
                    Text(
                        text = "${results.size} results for \"$query\"",
                        style = DsType.labelSmall,
                        color = WpPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                items(gridRows, key = { pair -> "srow_${pair.first().id}_${pair.size}" }) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { wp ->
                            WallpaperGridCard(
                                wallpaper = wp,
                                onClick = { onOpenWallpaper(wp) },
                                onToggleFavorite = { onToggleFavorite(wp) },
                                onBroken = { onMarkBroken(wp.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/**
 * Dedicated Infinite-Scroll Zedge Category Detail Screen
 */
@Composable
private fun WallpaperCategoryDetailScreen(
    category: WallpaperCategory,
    sort: CategoryDetailSort,
    wallpapers: List<WallpaperEntity>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    onSelectSort: (CategoryDetailSort) -> Unit,
    onOpenWallpaper: (WallpaperEntity) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onMarkBroken: (String) -> Unit,
    onLoadMore: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val listState = rememberLazyListState()
    val gridRows = remember(wallpapers) { wallpapers.chunked(2) }

    val shouldLoadMore by remember(gridRows.size, isLoading, isLoadingMore) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 4 && lastVisible >= total - 3 && !isLoading && !isLoadingMore && wallpapers.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Scaffold(
        modifier = modifier.background(WpPalette.Background),
        containerColor = WpPalette.Background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WpPalette.Background)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("wp_cat_detail_back_btn")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Categories",
                            tint = WpPalette.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = category.fullTitle,
                                style = DsType.titleLarge,
                                color = WpPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            WpSfwSafeBadge()
                        }
                        Text(
                            text = "${category.subtitle} • ${wallpapers.size} wallpapers",
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(CategoryDetailSort.entries, key = { it.name }) { s ->
                        WpSelectPill(
                            label = s.label,
                            selected = sort == s,
                            accentColor = WpPalette.IrisBright,
                            compact = true,
                            onClick = { onSelectSort(s) },
                            testTag = "wp_cat_sort_${s.name.lowercase()}"
                        )
                    }
                }
                if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = WpPalette.IrisBright,
                        trackColor = WpPalette.SurfaceHigh
                    )
                } else {
                    HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (wallpapers.isEmpty() && isLoading) {
                item(key = "wp_cat_shimmer") {
                    WallpaperShimmerGrid(count = 6)
                }
            } else if (wallpapers.isEmpty()) {
                item(key = "wp_cat_empty") {
                    Box(modifier = Modifier.padding(16.dp)) {
                        CleanEmptyState(
                            icon = Icons.Rounded.Wallpaper,
                            title = "No ${category.displayName} wallpapers yet",
                            subtitle = "Check your internet connection or try switching sort mode."
                        )
                    }
                }
            } else {
                items(gridRows, key = { pair -> "catrow_${pair.first().id}_${pair.size}" }) { pair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { wp ->
                            WallpaperGridCard(
                                wallpaper = wp,
                                onClick = { onOpenWallpaper(wp) },
                                onToggleFavorite = { onToggleFavorite(wp) },
                                onBroken = { onMarkBroken(wp.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }

                item(key = "wp_cat_footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoadingMore) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = WpPalette.IrisBright
                                )
                                Text("Loading more...", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                            }
                        } else {
                            TextButton(onClick = onLoadMore) {
                                Text("Load more", color = WpPalette.IrisBright)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WpSfwSafeBadge(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = WpPalette.SfwEmeraldFill.copy(alpha = 0.30f),
        border = BorderStroke(1.dp, WpPalette.SfwEmeraldAccent.copy(alpha = 0.78f))
    ) {
        Text(
            text = "SFW • SAFE",
            style = DsType.monoLabel.copy(
                fontWeight = DesignTokens.WeightStrong,
                fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp)
            ),
            color = WpPalette.SfwEmeraldAccent,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun WpSfwSecurityStatusBanner(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = WpPalette.SfwEmeraldFill.copy(alpha = 0.13f),
        border = BorderStroke(0.75.dp, WpPalette.SfwEmeraldAccent.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(WpPalette.SfwEmeraldAccent)
            )
            Text(
                text = "100% Safe, Family-Friendly Mode Active (Filter: On) • Strictly Male Anime only",
                style = DsType.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = WpPalette.SfwEmeraldAccent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

