package com.example.feature.tools.wallpapers

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recentlyViewed by viewModel.recentlyViewed.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedWallpapers.collectAsStateWithLifecycle()
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val historyEvents by viewModel.historyEvents.collectAsStateWithLifecycle()
    val selectedWallpaper by viewModel.selectedWallpaper.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()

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

    WallpaperDarkTheme {
        val activeViewerItem = selectedWallpaper
        if (activeViewerItem != null) {
            WallpaperViewerScreen(
                wallpaper = activeViewerItem,
                downloadProgress = downloadProgress[activeViewerItem.id],
                isApplying = ui.isApplying,
                collections = collections,
                onClose = viewModel::closeViewer,
                onToggleFavorite = { viewModel.toggleFavorite(activeViewerItem) },
                onDownload = { viewModel.downloadWallpaper(activeViewerItem) },
                onApply = { target -> viewModel.applyWallpaper(activeViewerItem, target) },
                onCreateCollection = viewModel::createCollection,
                onAssignCollection = { cid -> viewModel.assignToCollection(activeViewerItem, cid) },
                modifier = modifier.fillMaxSize()
            )
            return@WallpaperDarkTheme
        }

        BackHandler(enabled = ui.activeTab != WallpaperSubTab.DISCOVER) {
            viewModel.selectTab(WallpaperSubTab.DISCOVER)
        }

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
                        .background(WpPalette.SurfaceLow)
                        .windowInsetsPadding(WindowInsets.statusBars)
                ) {
                    TopAppBar(
                        title = {
                            Column {
                                Text("Wallpaper Studio", style = DsType.titleLarge, color = WpPalette.TextPrimary)
                                Text(
                                    text = ui.activeSourceNote.ifBlank { "4K · AMOLED · Multi-API Live Gallery" },
                                    style = DsType.labelSmall,
                                    color = WpPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("wp_top_back_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = viewModel::pickRandomWallpaper,
                                modifier = Modifier.testTag("wp_random_btn")
                            ) {
                                Icon(Icons.Rounded.Casino, contentDescription = "Random Wallpaper", tint = WpPalette.Cyan)
                            }
                            IconButton(
                                onClick = viewModel::toggleSearchBar,
                                modifier = Modifier.testTag("wp_search_toggle_btn")
                            ) {
                                Icon(
                                    if (ui.isSearchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                                    contentDescription = "Search wallpapers"
                                )
                            }
                            IconButton(
                                onClick = { viewModel.refreshFeed(resetPage = true) },
                                modifier = Modifier.testTag("wp_refresh_btn")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh wallpapers")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = WpPalette.SurfaceLow)
                    )

                    AnimatedVisibility(visible = ui.isSearchExpanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = ui.searchQuery,
                                onValueChange = viewModel::onSearchQueryChange,
                                placeholder = { Text("Search 4K nature, AMOLED, cars, anime...") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                                trailingIcon = {
                                    if (ui.searchQuery.isNotBlank()) {
                                        IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("wp_search_input")
                            )
                            Button(
                                onClick = viewModel::submitSearch,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("wp_search_submit_btn")
                            ) {
                                Text("Go")
                            }
                        }
                    }

                    if (ui.isLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = WpPalette.IrisBright,
                            trackColor = WpPalette.SurfaceHigh
                        )
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = WpPalette.SurfaceLow,
                    modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                ) {
                    val items = listOf(
                        Triple(WallpaperSubTab.DISCOVER, "Discover", Icons.Rounded.Explore),
                        Triple(WallpaperSubTab.CATEGORIES, "Categories", Icons.Rounded.Category),
                        Triple(WallpaperSubTab.COLLECTIONS, "Saved", Icons.Rounded.Bookmark),
                        Triple(WallpaperSubTab.HISTORY, "History", Icons.Rounded.History),
                        Triple(WallpaperSubTab.SETTINGS, "Settings", Icons.Rounded.Settings)
                    )
                    items.forEach { (tab, label, icon) ->
                        val selected = ui.activeTab == tab
                        NavigationBarItem(
                            selected = selected,
                            onClick = { viewModel.selectTab(tab) },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = WpPalette.IrisBright,
                                selectedTextColor = WpPalette.IrisBright,
                                indicatorColor = WpPalette.IrisContainer,
                                unselectedIconColor = WpPalette.TextSecondary,
                                unselectedTextColor = WpPalette.TextSecondary
                            ),
                            modifier = Modifier.testTag("wp_nav_${tab.name.lowercase()}")
                        )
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
                        onSelectQuality = viewModel::selectQualityFilter,
                        onSelectOrientation = viewModel::selectOrientationFilter,
                        onSelectCategory = { cat -> viewModel.selectCategory(cat, switchToDiscover = false) },
                        onOpenWallpaper = viewModel::openWallpaper,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onRandom = viewModel::pickRandomWallpaper,
                        onLoadMore = { viewModel.refreshFeed(resetPage = false) },
                        onRetry = { viewModel.refreshFeed(resetPage = true) }
                    )

                    WallpaperSubTab.CATEGORIES -> WallpaperCategoriesTab(
                        cachedByCategory = cachedByCategory,
                        onSelectCategory = { cat -> viewModel.selectCategory(cat, switchToDiscover = true) }
                    )

                    WallpaperSubTab.COLLECTIONS -> WallpaperCollectionsTab(
                        favorites = favorites,
                        collections = collections,
                        onOpenWallpaper = viewModel::openWallpaper,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onCreateCollection = viewModel::createCollection,
                        onDeleteCollection = viewModel::deleteCollection
                    )

                    WallpaperSubTab.HISTORY -> WallpaperHistoryTab(
                        downloaded = downloaded,
                        recentlyViewed = recentlyViewed,
                        historyEvents = historyEvents,
                        onOpenWallpaper = viewModel::openWallpaper,
                        onDeleteDownload = viewModel::deleteDownloadedWallpaper,
                        onClearHistory = viewModel::clearHistory
                    )

                    WallpaperSubTab.SETTINGS -> WallpaperSettingsTab(
                        settings = settings,
                        sourceHealth = ui.sourceHealth,
                        cachedCount = allWallpapers.size,
                        onUpdateSettings = viewModel::updateWallpaperSettings,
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
    onSelectQuality: (WallpaperQualityFilter) -> Unit,
    onSelectOrientation: (WallpaperOrientationFilter) -> Unit,
    onSelectCategory: (WallpaperCategory) -> Unit,
    onOpenWallpaper: (WallpaperEntity) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onRandom: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    val spotlight = wallpapers.firstOrNull()
    val trendingStrip = remember(wallpapers) {
        wallpapers.filter { it.isTrending || it.popularityScore > 200 }.take(8).ifEmpty { wallpapers.take(6) }
    }
    val gridRows = remember(wallpapers) { wallpapers.chunked(2) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Daily Spotlight Hero Banner
        if (spotlight != null) {
            item(key = "wp_daily_spotlight") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onOpenWallpaper(spotlight) }
                        .testTag("wp_daily_spotlight_card"),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        WpAsyncImage(
                            url = spotlight.previewUrl.ifBlank { spotlight.thumbUrl },
                            contentDescription = spotlight.title,
                            fallbackHex = spotlight.dominantColorHex,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(WpPalette.BottomScrim)
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WpPillBadge(
                                text = "DAILY SPOTLIGHT",
                                containerColor = WpPalette.Iris,
                                contentColor = Color.White
                            )
                            WpQualityBadge(spotlight.qualityTier)
                        }
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = spotlight.title,
                                    style = DsType.titleMedium,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${spotlight.category} · ${spotlight.author.ifBlank { spotlight.sourceProvider }}",
                                    style = DsType.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                            Button(
                                onClick = onRandom,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Surprise Me")
                            }
                        }
                    }
                }
            }
        }

        // Feed Mode selector (Daily New / Trending / Latest / Most Popular)
        item(key = "wp_feed_modes") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WallpaperFeedMode.entries, key = { it.name }) { mode ->
                    FilterChip(
                        selected = ui.feedMode == mode,
                        onClick = { onSelectFeedMode(mode) },
                        label = { Text(mode.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WpPalette.IrisContainer,
                            selectedLabelColor = WpPalette.OnIrisContainer
                        ),
                        modifier = Modifier.testTag("wp_feed_${mode.name.lowercase()}")
                    )
                }
            }
        }

        // Category Quick Chips
        item(key = "wp_category_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WallpaperCategory.entries, key = { it.name }) { cat ->
                    FilterChip(
                        selected = ui.selectedCategory == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat.displayName) }
                    )
                }
            }
        }

        // Quality & Aspect filters
        item(key = "wp_quality_orientation_filters") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(WallpaperQualityFilter.entries, key = { "q_${it.name}" }) { q ->
                    FilterChip(
                        selected = ui.qualityFilter == q,
                        onClick = { onSelectQuality(q) },
                        label = { Text(q.label) }
                    )
                }
                items(WallpaperOrientationFilter.entries, key = { "o_${it.name}" }) { o ->
                    FilterChip(
                        selected = ui.orientationFilter == o,
                        onClick = { onSelectOrientation(o) },
                        label = { Text(o.label) }
                    )
                }
            }
        }

        // Trending carousel if more than 2 items
        if (trendingStrip.size > 2) {
            item(key = "wp_trending_carousel_header") {
                Text("Trending & Popular Picks", style = DsType.titleSmall, color = WpPalette.TextPrimary)
            }
            item(key = "wp_trending_carousel") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(trendingStrip, key = { "tr_${it.id}" }) { wp ->
                        Surface(
                            modifier = Modifier
                                .width(132.dp)
                                .aspectRatio(0.68f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenWallpaper(wp) },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                WpAsyncImage(
                                    url = wp.thumbUrl,
                                    contentDescription = wp.title,
                                    fallbackHex = wp.dominantColorHex,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(6.dp)
                                ) {
                                    WpQualityBadge(wp.qualityTier)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (wallpapers.isEmpty()) {
            item(key = "wp_empty_state") {
                CleanEmptyState(
                    icon = Icons.Rounded.Wallpaper,
                    title = if (ui.isLoading) "Loading fresh wallpapers..." else "No matching wallpapers",
                    subtitle = ui.errorMessage ?: "Try switching categories, clearing quality filters, or tapping Refresh."
                )
                if (!ui.isLoading) {
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Retry Multi-API Fetch")
                    }
                }
            }
        } else {
            item(key = "wp_gallery_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${ui.selectedCategory.displayName} · ${ui.feedMode.label}",
                        style = DsType.titleSmall,
                        color = WpPalette.TextPrimary
                    )
                    Text(
                        text = "${wallpapers.size} wallpapers",
                        style = DsType.labelSmall,
                        color = WpPalette.TextSecondary
                    )
                }
            }

            items(gridRows, key = { pair -> "row_${pair.first().id}" }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { wp ->
                        WallpaperGridCard(
                            wallpaper = wp,
                            onClick = { onOpenWallpaper(wp) },
                            onToggleFavorite = { onToggleFavorite(wp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            item(key = "wp_pagination_footer") {
                OutlinedButton(
                    onClick = onLoadMore,
                    enabled = !ui.isLoadingMore,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                        .testTag("wp_load_more_btn")
                ) {
                    if (ui.isLoadingMore) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Loading next page...")
                    } else {
                        Text("Load More Wallpapers (Page ${ui.currentPage + 1})")
                    }
                }
            }
        }
    }
}

@Composable
internal fun WallpaperGridCard(
    wallpaper: WallpaperEntity,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    showFavoriteButton: Boolean = true,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .aspectRatio(0.66f)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .testTag("wp_card_${wallpaper.id}"),
        shape = RoundedCornerShape(24.dp),
        color = WpPalette.Surface
    ) {
        Box(Modifier.fillMaxSize()) {
            WpAsyncImage(
                url = wallpaper.thumbUrl,
                contentDescription = wallpaper.title,
                fallbackHex = wallpaper.dominantColorHex,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(86.dp)
                    .background(WpPalette.BottomScrim)
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WpQualityBadge(wallpaper.qualityTier)
                if (!wallpaper.localFileUri.isNullOrBlank()) {
                    Surface(shape = CircleShape, color = Color(0xAA05070E)) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = "Downloaded",
                            tint = WpPalette.EmeraldOk,
                            modifier = Modifier.padding(4.dp).size(15.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = wallpaper.title,
                        style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = wallpaper.sourceProvider.lowercase().replaceFirstChar { it.uppercase() },
                        style = DsType.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                }
                if (showFavoriteButton) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (wallpaper.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Toggle favorite",
                            tint = if (wallpaper.isFavorite) Color(0xFFF43F5E) else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
