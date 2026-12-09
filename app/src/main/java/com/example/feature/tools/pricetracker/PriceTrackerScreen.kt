package com.example.feature.tools.pricetracker

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsType
import com.example.data.local.PriceHistoryEventRow
import com.example.data.local.TrackedProductEntity
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceTrackerScreen(
    initialSharedUrl: String? = null,
    initialProductId: String? = null,
    initialRefreshNow: Boolean = false,
    onConsumeInitialArg: () -> Unit = {},
    onBack: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: PriceTrackerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val historyEvents by viewModel.recentHistoryEvents.collectAsStateWithLifecycle()
    val selectedProduct by viewModel.selectedProduct.collectAsStateWithLifecycle()
    val selectedHistory by viewModel.selectedHistory.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editingProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }
    var pendingSharedUrlInput by remember { mutableStateOf("") }
    var historyAlertsOnly by remember { mutableStateOf(false) }

    var hasNotifPerm by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else true
        )
    }
    var showNotifRationale by remember { mutableStateOf(false) }
    val notifPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasNotifPerm = ok
    }

    LaunchedEffect(initialSharedUrl, initialProductId, initialRefreshNow) {
        if (!initialProductId.isNullOrBlank()) {
            viewModel.selectProduct(initialProductId)
            onConsumeInitialArg()
        } else if (!initialSharedUrl.isNullOrBlank()) {
            pendingSharedUrlInput = initialSharedUrl
            viewModel.openAddProductScreen()
            viewModel.trackProductUrl(initialSharedUrl)
            onConsumeInitialArg()
        } else if (initialRefreshNow) {
            viewModel.checkAllNow()
            onConsumeInitialArg()
        }
    }

    LaunchedEffect(ui.bannerMessage) {
        val msg = ui.bannerMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onNotify(msg)
        viewModel.clearBanner()
    }

    BackHandler(enabled = ui.subScreen != PriceTrackerSubScreen.NONE || ui.selectedProductId != null) {
        viewModel.closeSubScreen()
    }

    val watchlistCount = remember(products) { products.count { it.isWatchlisted } }
    val droppedProducts = remember(products) {
        products.filter { p ->
            val cur = p.currentPrice
            val ref = p.originalPrice ?: p.previousPrice ?: p.highestPrice
            cur != null && ref != null && cur < ref
        }
    }
    val alertsCount = remember(products) { products.count { it.alertEnabled && (it.targetPrice != null || it.lastAlertAtMs > 0L) } }

    PriceTrackerDarkTheme {
        val activeDetail = selectedProduct
        if (activeDetail != null && ui.subScreen == PriceTrackerSubScreen.PRODUCT_DETAIL) {
            Scaffold(
                modifier = modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars),
                containerColor = PtPalette.Background,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPad ->
                ProductDetailView(
                    product = activeDetail,
                    points = selectedHistory,
                    historyRange = ui.selectedHistoryRange,
                    customOfferInput = ui.customOfferInput,
                    includeUnverifiedOffers = ui.includeUnverifiedOffersInPayable,
                    isRefreshing = ui.isRefreshingAll,
                    isCheckingOffers = ui.isCheckingOffers,
                    onSelectHistoryRange = viewModel::setHistoryRange,
                    onBack = { viewModel.selectProduct(null) },
                    onCheckNow = { viewModel.checkSingleProduct(activeDetail) },
                    onCheckOffersNow = { viewModel.checkOffersNow(activeDetail) },
                    onCustomOfferInputChange = viewModel::updateCustomOfferInput,
                    onEvaluateCustomOffer = { viewModel.checkCustomOfferOnSelectedProduct(activeDetail) },
                    onToggleIncludeUnverified = viewModel::setIncludeUnverifiedInPayable,
                    onToggleWatchlist = { viewModel.toggleWatchlist(activeDetail) },
                    onTogglePaused = { viewModel.togglePaused(activeDetail) },
                    onToggleAlertEnabled = { viewModel.toggleAlertEnabled(activeDetail) },
                    onSaveAlert = { target, mode, sPct, alertOn ->
                        viewModel.updateTargetAndAlertMode(activeDetail, target, mode, sPct, alertOn)
                    },
                    onEditProduct = { title, notes, target, mode, sPct, alertOn, watch ->
                        viewModel.editProductDetails(activeDetail, title, notes, target, mode, sPct, alertOn, watch)
                    },
                    onOpenStore = { viewModel.openProductInAppOrBrowser(activeDetail.resolvedUrl.ifBlank { activeDetail.url }) },
                    onDelete = { viewModel.deleteProduct(activeDetail.id) },
                    modifier = Modifier.padding(innerPad).windowInsetsPadding(WindowInsets.navigationBars)
                )
            }
            return@PriceTrackerDarkTheme
        }

        Scaffold(
            modifier = modifier.fillMaxSize().testTag("tool_price_tracker"),
            containerColor = PtPalette.Background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = PtPalette.Background,
                        titleContentColor = PtPalette.TextPrimary,
                        navigationIconContentColor = PtPalette.TextPrimary,
                        actionIconContentColor = PtPalette.TextPrimary
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (ui.subScreen != PriceTrackerSubScreen.NONE) {
                                    viewModel.closeSubScreen()
                                } else {
                                    onBack()
                                }
                            },
                            modifier = Modifier.testTag("pt_top_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = when (ui.subScreen) {
                                    PriceTrackerSubScreen.ADD_PRODUCT -> "Add Product"
                                    PriceTrackerSubScreen.COMPARE_PRICES -> "Compare Prices"
                                    else -> "Price Tracker"
                                },
                                style = DsType.screenTitle,
                                color = PtPalette.TextPrimary
                            )
                            Text(
                                text = if (products.isEmpty()) "Real-time Indian store monitor"
                                else "${products.size} tracked · ${droppedProducts.size} deals",
                                style = DsType.labelSmall,
                                color = PtPalette.TealBright
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.setNotificationsSheetVisible(true) },
                            modifier = Modifier.testTag("pt_top_notifications_btn")
                        ) {
                            BadgedBox(
                                badge = {
                                    if (alertsCount > 0 || !hasNotifPerm) {
                                        Badge(containerColor = if (!hasNotifPerm) PtPalette.WarnAmber else PtPalette.Teal) {
                                            Text(if (!hasNotifPerm) "!" else alertsCount.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Notifications, contentDescription = "Notifications")
                            }
                        }
                        IconButton(
                            onClick = { viewModel.selectBottomTab(PriceTrackerNavTab.SETTINGS) },
                            modifier = Modifier.testTag("pt_top_settings_btn")
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                        }
                    }
                )
            },
            bottomBar = {
                if (ui.subScreen == PriceTrackerSubScreen.NONE) {
                    NavigationBar(
                        containerColor = PtPalette.SurfaceLow,
                        contentColor = PtPalette.TextPrimary,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        val navItems = listOf(
                            Triple(PriceTrackerNavTab.DASHBOARD, Icons.Rounded.Dashboard, "Dashboard"),
                            Triple(PriceTrackerNavTab.EXPLORE_DEALS, Icons.Rounded.Explore, "Explore Deals"),
                            Triple(PriceTrackerNavTab.WATCHLIST, Icons.Rounded.Bookmark, "Watchlist"),
                            Triple(PriceTrackerNavTab.HISTORY, Icons.Rounded.History, "Price History"),
                            Triple(PriceTrackerNavTab.SETTINGS, Icons.Rounded.Settings, "Settings")
                        )
                        navItems.forEach { (tab, icon, label) ->
                            val selected = ui.activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectBottomTab(tab) },
                                icon = { Icon(icon, contentDescription = label) },
                                label = {
                                    Text(
                                        text = when (tab) {
                                            PriceTrackerNavTab.EXPLORE_DEALS -> "Deals"
                                            PriceTrackerNavTab.HISTORY -> "History"
                                            else -> label
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PtPalette.TealBright,
                                    selectedTextColor = PtPalette.TealBright,
                                    indicatorColor = PtPalette.TealContainer,
                                    unselectedIconColor = PtPalette.TextSecondary,
                                    unselectedTextColor = PtPalette.TextSecondary
                                )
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
                AnimatedContent(
                    targetState = Pair(ui.subScreen, ui.activeTab),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "pt_screen_transition"
                ) { (sub, tab) ->
                    when (sub) {
                        PriceTrackerSubScreen.ADD_PRODUCT -> AddProductScreenView(
                            ui = ui,
                            initialUrlValue = pendingSharedUrlInput,
                            onBack = viewModel::closeSubScreen,
                            onTrackUrl = { url, target, watch ->
                                viewModel.trackProductUrl(url, targetPrice = target, addToWatchlist = watch)
                            },
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onSelectSearchPlatform = viewModel::selectSearchPlatform,
                            onSearchStore = viewModel::executeProductSearch,
                            onOpenBrowserSearch = viewModel::openBrowserSearch,
                            onTrackSearchResult = viewModel::trackSearchResult,
                            onNotify = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                                onNotify(msg)
                            }
                        )

                        PriceTrackerSubScreen.COMPARE_PRICES -> ComparePricesScreenView(
                            products = products,
                            selectedIds = ui.compareSelectedIds,
                            onToggleSelect = viewModel::toggleCompareSelection,
                            onOpenProduct = { id -> viewModel.selectProduct(id) },
                            onSearchStoreToCompare = { query ->
                                viewModel.updateSearchQuery(query)
                                viewModel.selectBottomTab(PriceTrackerNavTab.EXPLORE_DEALS)
                                viewModel.executeProductSearch()
                            },
                            onBack = viewModel::closeSubScreen
                        )

                        else -> when (tab) {
                            PriceTrackerNavTab.DASHBOARD -> DashboardTabContent(
                                ui = ui,
                                products = products,
                                droppedCount = droppedProducts.size,
                                watchlistCount = watchlistCount,
                                alertsCount = alertsCount,
                                offlineModeEnabled = settings.offlineModeEnabled,
                                onOpenAddProduct = viewModel::openAddProductScreen,
                                onOpenExploreDeals = { viewModel.selectBottomTab(PriceTrackerNavTab.EXPLORE_DEALS) },
                                onOpenCompare = viewModel::openComparePricesScreen,
                                onOpenWatchlist = { viewModel.selectBottomTab(PriceTrackerNavTab.WATCHLIST) },
                                onRefreshAll = viewModel::checkAllNow,
                                onSelectFilter = viewModel::setCollectionFilter,
                                onOpenProduct = { viewModel.selectProduct(it) },
                                onToggleWatchlist = viewModel::toggleWatchlist,
                                onTogglePaused = viewModel::togglePaused,
                                onEdit = { editingProduct = it },
                                onDelete = { viewModel.deleteProduct(it.id) }
                            )

                            PriceTrackerNavTab.EXPLORE_DEALS -> ExploreDealsTabContent(
                                ui = ui,
                                products = products,
                                onSearchQueryChange = viewModel::updateSearchQuery,
                                onSelectSearchPlatform = viewModel::selectSearchPlatform,
                                onSearchStore = viewModel::executeProductSearch,
                                onOpenBrowserSearch = viewModel::openBrowserSearch,
                                onTrackSearchResult = viewModel::trackSearchResult,
                                onCheckOffersProduct = viewModel::checkOffersNow,
                                onEvaluateStandaloneOffer = viewModel::evaluateStandaloneOffer,
                                onOpenProduct = { viewModel.selectProduct(it) },
                                onOpenAddProduct = viewModel::openAddProductScreen,
                                onOpenCompare = viewModel::openComparePricesScreen
                            )

                            PriceTrackerNavTab.WATCHLIST -> WatchlistTabContent(
                                products = products.filter { it.isWatchlisted },
                                isRefreshing = ui.isRefreshingAll,
                                onRefreshAll = viewModel::checkAllNow,
                                onOpenAddProduct = viewModel::openAddProductScreen,
                                onOpenProduct = { viewModel.selectProduct(it) },
                                onToggleWatchlist = viewModel::toggleWatchlist,
                                onTogglePaused = viewModel::togglePaused,
                                onEdit = { editingProduct = it },
                                onDelete = { viewModel.deleteProduct(it.id) }
                            )

                            PriceTrackerNavTab.HISTORY -> PriceHistoryTabContent(
                                events = historyEvents,
                                alertsOnly = historyAlertsOnly,
                                onToggleAlertsOnly = { historyAlertsOnly = !historyAlertsOnly },
                                onOpenProduct = { viewModel.selectProduct(it) }
                            )

                            PriceTrackerNavTab.SETTINGS -> SettingsTabContent(
                                ui = ui,
                                hasNotifPerm = hasNotifPerm,
                                settings = settings,
                                onRequestNotifPerm = { showNotifRationale = true },
                                onSetAlertsEnabled = viewModel::setAlertsEnabled,
                                onSetNotifyTarget = viewModel::setNotifyOnTargetReached,
                                onSetNotifySignificant = viewModel::setNotifyOnSignificantDrop,
                                onSetSignificantPct = viewModel::setSignificantDropPct,
                                onSetInterval = viewModel::setCheckIntervalMinutes,
                                onSetWifiOnly = viewModel::setWifiOnly,
                                onSetLiveMode = viewModel::setLiveModeEnabled,
                                onOpenBatteryOpt = viewModel::openBatteryOptimizationSettings
                            )
                        }
                    }
                }
            }
        }

        if (ui.showNotificationsSheet) {
            NotificationsOverviewDialog(
                products = products,
                alertsEnabledGlobal = settings.priceAlertsEnabled,
                onToggleGlobalAlerts = viewModel::setAlertsEnabled,
                onOpenProduct = { viewModel.selectProduct(it) },
                onOpenSettings = { viewModel.selectBottomTab(PriceTrackerNavTab.SETTINGS) },
                onDismiss = { viewModel.setNotificationsSheetVisible(false) }
            )
        }

        editingProduct?.let { target ->
            EditTrackedProductDialog(
                product = target,
                onDismiss = { editingProduct = null },
                onSave = { title, notes, tPrice, mode, sPct, alertOn, watch ->
                    editingProduct = null
                    viewModel.editProductDetails(target, title, notes, tPrice, mode, sPct, alertOn, watch)
                }
            )
        }

        if (showNotifRationale && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AlertDialog(
                onDismissRequest = { showNotifRationale = false },
                title = { Text("Allow Price Alert Notifications") },
                text = { Text("Price Tracker uses notifications solely to alert you when a tracked product drops in price or hits your target.") },
                confirmButton = {
                    Button(onClick = {
                        showNotifRationale = false
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) { Text("Allow") }
                },
                dismissButton = {
                    TextButton(onClick = { showNotifRationale = false }) { Text("Not now") }
                }
            )
        }
    }
}

@Composable
private fun DashboardTabContent(
    ui: PriceTrackerUiState,
    products: List<TrackedProductEntity>,
    droppedCount: Int,
    watchlistCount: Int,
    alertsCount: Int,
    offlineModeEnabled: Boolean,
    onOpenAddProduct: () -> Unit,
    onOpenExploreDeals: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onRefreshAll: () -> Unit,
    onSelectFilter: (PriceCollectionFilter) -> Unit,
    onOpenProduct: (String) -> Unit,
    onToggleWatchlist: (TrackedProductEntity) -> Unit,
    onTogglePaused: (TrackedProductEntity) -> Unit,
    onEdit: (TrackedProductEntity) -> Unit,
    onDelete: (TrackedProductEntity) -> Unit
) {
    val filteredProducts = remember(products, ui.activeFilter) {
        when (ui.activeFilter) {
            PriceCollectionFilter.ALL -> products
            PriceCollectionFilter.WATCHLIST -> products.filter { it.isWatchlisted }
            PriceCollectionFilter.DROPPED -> products.filter { p ->
                val cur = p.currentPrice
                val ref = p.originalPrice ?: p.previousPrice ?: p.highestPrice
                cur != null && ref != null && cur < ref
            }
            PriceCollectionFilter.ALERTS -> products.filter { it.alertEnabled && (it.targetPrice != null || it.lastAlertAtMs > 0L) }
            PriceCollectionFilter.RECENT -> products.sortedByDescending { it.createdAtMs }.take(10)
        }
    }

    val dealHighlights = remember(products) {
        products.mapNotNull { p ->
            val cur = p.currentPrice ?: return@mapNotNull null
            val offers = PriceDiscountEngine.deserializeOffers(p.offersJson)
            val eval = PriceDiscountEngine.evaluateDiscounts(
                originalPrice = p.originalPrice ?: p.highestPrice,
                sellingPrice = cur,
                offers = offers
            )
            val ref = eval.originalPrice ?: p.previousPrice ?: p.highestPrice
            val pct = if (ref != null && ref > cur) PriceParsingAndAlertRules.computeDropPercent(ref, cur) else 0
            if (pct > 0 || eval.verifiedOffers.isNotEmpty()) Triple(p, eval, pct) else null
        }.sortedByDescending { maxOf(it.third, it.second.totalEffectiveDiscountPct) }.take(6)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("pt_dashboard_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (offlineModeEnabled) {
            item(key = "offline_banner") {
                PtGlassCard(borderColor = PtPalette.WarnAmber.copy(alpha = 0.5f)) {
                    Text("Offline Mode Enabled", style = DsType.titleSmall, color = PtPalette.WarnAmber)
                    Text(
                        "Disable Offline Mode in A2Z DroidHub Settings to fetch live store prices and offers.",
                        style = DsType.bodySecondary,
                        color = PtPalette.TextSecondary
                    )
                }
            }
        }

        if (ui.isRefreshingAll || ui.isTrackingNew) {
            item(key = "dash_progress") {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        // 1) Overview Cards (2x2 Grid)
        item(key = "overview_cards_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PtOverviewCard(
                        title = "Total Tracked",
                        value = products.size.toString(),
                        subtitle = "Active & paused items",
                        icon = Icons.Rounded.Inventory2,
                        accentColor = PtPalette.Blue,
                        onClick = { onSelectFilter(PriceCollectionFilter.ALL) },
                        modifier = Modifier.weight(1f).testTag("pt_overview_tracked")
                    )
                    PtOverviewCard(
                        title = "Price Drops",
                        value = droppedCount.toString(),
                        subtitle = "Below original/prev",
                        icon = Icons.Rounded.TrendingDown,
                        accentColor = PtPalette.DropGreen,
                        onClick = { onSelectFilter(PriceCollectionFilter.DROPPED) },
                        modifier = Modifier.weight(1f).testTag("pt_overview_drops")
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PtOverviewCard(
                        title = "Watchlist",
                        value = watchlistCount.toString(),
                        subtitle = "Priority saved items",
                        icon = Icons.Rounded.Bookmark,
                        accentColor = PtPalette.TealBright,
                        onClick = onOpenWatchlist,
                        modifier = Modifier.weight(1f).testTag("pt_overview_watchlist")
                    )
                    PtOverviewCard(
                        title = "Active Alerts",
                        value = alertsCount.toString(),
                        subtitle = "Target & drop rules",
                        icon = Icons.Rounded.NotificationsActive,
                        accentColor = PtPalette.WarnAmber,
                        onClick = { onSelectFilter(PriceCollectionFilter.ALERTS) },
                        modifier = Modifier.weight(1f).testTag("pt_overview_alerts")
                    )
                }
            }
        }

        // 2) Quick Actions
        item(key = "quick_actions_row") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Quick Actions", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    TextButton(
                        onClick = onRefreshAll,
                        enabled = products.any { !it.isPaused } && !ui.isRefreshingAll
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh All")
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(
                        title = "Add Product",
                        icon = Icons.Rounded.Add,
                        accent = PtPalette.Teal,
                        onClick = onOpenAddProduct,
                        modifier = Modifier.weight(1f).testTag("price_tracker_quick_add_btn")
                    )
                    QuickActionTile(
                        title = "Search Deals",
                        icon = Icons.Rounded.Search,
                        accent = PtPalette.Blue,
                        onClick = onOpenExploreDeals,
                        modifier = Modifier.weight(1f).testTag("pt_quick_search_deals")
                    )
                    QuickActionTile(
                        title = "Compare Prices",
                        icon = Icons.Rounded.CompareArrows,
                        accent = PtPalette.TealBright,
                        onClick = onOpenCompare,
                        modifier = Modifier.weight(1f).testTag("pt_quick_compare_prices")
                    )
                }
            }
        }

        // 3) Deal Highlights
        item(key = "deal_highlights_section") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Deal Highlights", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    TextButton(onClick = onOpenExploreDeals) {
                        Text("Discount Checker", color = PtPalette.TealBright)
                    }
                }

                if (dealHighlights.isEmpty()) {
                    PtGlassCard(contentPadding = PaddingValues(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = PtPalette.TealBright)
                            Column(Modifier.weight(1f)) {
                                Text("Scan live discounts & coupons", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                                Text(
                                    "Add a product link to see today's best drops, verified bank offers & payable prices.",
                                    style = DsType.labelSmall,
                                    color = PtPalette.TextSecondary
                                )
                            }
                            TextButton(onClick = onOpenAddProduct) { Text("Add") }
                        }
                    }
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(dealHighlights, key = { "hl_${it.first.id}" }) { (p, eval, pct) ->
                            val bestPct = maxOf(pct, eval.totalEffectiveDiscountPct)
                            Surface(
                                modifier = Modifier
                                    .width(236.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onOpenProduct(p.id) },
                                shape = RoundedCornerShape(18.dp),
                                color = PtPalette.SurfaceHigh,
                                border = BorderStroke(1.dp, PtPalette.Teal.copy(alpha = 0.35f))
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ProductThumbnail(p.imageUrl, p.title, Modifier.size(44.dp))
                                        Column(Modifier.weight(1f)) {
                                            PtPillBadge(
                                                text = if (bestPct > 0) "-$bestPct% OFF" else "${eval.verifiedOffers.size} OFFERS",
                                                containerColor = PtPalette.DropGreen.copy(alpha = 0.2f),
                                                contentColor = PtPalette.DropGreen
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                ShoppingPlatform.fromStored(p.platform).displayName,
                                                style = DsType.labelSmall,
                                                color = PtPalette.TextSecondary
                                            )
                                        }
                                    }
                                    Text(
                                        p.title,
                                        style = DsType.bodySecondary.copy(fontWeight = FontWeight.SemiBold),
                                        color = PtPalette.TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            formatInr(eval.finalPayablePrice ?: p.currentPrice, p.currencySymbol),
                                            style = DsType.mono,
                                            color = PtPalette.TealBright
                                        )
                                        eval.originalPrice?.let { mrp ->
                                            Text(
                                                formatInr(mrp, p.currencySymbol),
                                                style = DsType.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                                color = PtPalette.TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4) Tracked Products Header & Filters
        item(key = "tracked_products_hdr") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tracked Products (${filteredProducts.size})", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PriceCollectionFilter.entries, key = { it.name }) { filter ->
                        FilterChip(
                            selected = ui.activeFilter == filter,
                            onClick = { onSelectFilter(filter) },
                            label = { Text(filter.label) }
                        )
                    }
                }
            }
        }

        if (filteredProducts.isEmpty()) {
            item(key = "tracked_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.ShoppingBag,
                    title = if (products.isEmpty()) "No tracked products yet" else "No items match ${ui.activeFilter.label}",
                    subtitle = if (products.isEmpty()) {
                        "Tap Add Product above to search stores, paste a link, or share directly from Amazon, Flipkart, Myntra, Croma, Reliance Digital, or Tata CLiQ."
                    } else {
                        "Pick another filter above or add a product to track."
                    }
                )
            }
        } else {
            items(filteredProducts, key = { it.id }) { product ->
                TrackedProductCard(
                    product = product,
                    onClick = { onOpenProduct(product.id) },
                    onToggleWatchlist = { onToggleWatchlist(product) },
                    onTogglePaused = { onTogglePaused(product) },
                    onEdit = { onEdit(product) },
                    onDelete = { onDelete(product) }
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = PtPalette.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(20.dp))
            }
            Text(
                text = title,
                style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = PtPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TrackedProductCard(
    product: TrackedProductEntity,
    onClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onTogglePaused: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val cur = product.currentPrice
    val prev = product.previousPrice
    val original = product.originalPrice ?: product.highestPrice?.takeIf { cur != null && it > cur }
    val delta = if (cur != null && prev != null) cur - prev else 0.0
    val discountPct = if (cur != null && original != null && original > cur) {
        PriceParsingAndAlertRules.computeDropPercent(original, cur)
    } else if (cur != null && prev != null && prev > cur) {
        PriceParsingAndAlertRules.computeDropPercent(prev, cur)
    } else 0

    val offers = remember(product.offersJson) { PriceDiscountEngine.deserializeOffers(product.offersJson) }
    val verifiedCount = remember(offers) { offers.count { it.verificationStatus == OfferVerificationStatus.VERIFIED } }
    val platform = ShoppingPlatform.fromStored(product.platform)
    val reachedTarget = product.targetPrice != null && cur != null && cur <= product.targetPrice
    val atLowest = cur != null && product.lowestPrice != null && cur <= product.lowestPrice && delta < -0.5

    val statusText = when {
        product.isPaused -> "Paused"
        reachedTarget -> "Target Met"
        atLowest -> "Lowest Price"
        delta < -0.5 -> "Price Dropped"
        delta > 0.5 -> "Price Up"
        else -> "Monitoring"
    }
    val statusColor = when {
        product.isPaused -> PtPalette.TextSecondary
        reachedTarget || atLowest || delta < -0.5 -> PtPalette.DropGreen
        delta > 0.5 -> PtPalette.ErrorCoral
        else -> PtPalette.Blue
    }

    PtGlassCard(
        modifier = Modifier.clickable(onClick = onClick),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            ProductThumbnail(
                imageUrl = product.imageUrl,
                title = product.title,
                modifier = Modifier.size(72.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = product.title,
                    style = DsType.titleSmall,
                    color = PtPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PtPillBadge(platform.displayName, PtPalette.BlueContainer, PtPalette.OnBlueContainer)
                    PtPillBadge(statusText, statusColor.copy(alpha = 0.16f), statusColor)
                    if (discountPct > 0) {
                        PtPillBadge("-$discountPct% OFF", PtPalette.DropGreen.copy(alpha = 0.18f), PtPalette.DropGreen)
                    }
                    if (verifiedCount > 0) {
                        PtPillBadge("$verifiedCount Offer${if (verifiedCount > 1) "s" else ""}", PtPalette.TealContainer, PtPalette.OnTealContainer)
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = cur?.let { formatInr(it, product.currencySymbol) } ?: "Unavailable",
                        style = DsType.titleLarge.copy(fontFamily = DsType.mono.fontFamily),
                        color = if (product.isPaused) PtPalette.TextSecondary else PtPalette.TealBright
                    )
                    if (original != null && cur != null && original > cur) {
                        Text(
                            text = formatInr(original, product.currencySymbol),
                            style = DsType.bodySecondary.copy(
                                fontFamily = DsType.mono.fontFamily,
                                textDecoration = TextDecoration.LineThrough
                            ),
                            color = PtPalette.TextSecondary
                        )
                    }
                    if (delta < -0.5) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Price dropped", tint = PtPalette.DropGreen, modifier = Modifier.size(16.dp))
                    } else if (delta > 0.5) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Price increased", tint = PtPalette.ErrorCoral, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = product.targetPrice?.let { "Target ${formatInr(it, product.currencySymbol)}" }
                    ?: product.lowestPrice?.let { "Low ${formatInr(it, product.currencySymbol)}" }
                    ?: "",
                style = DsType.monoLabel,
                color = PtPalette.TextSecondary,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onToggleWatchlist, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (product.isWatchlisted) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = "Watchlist",
                    tint = if (product.isWatchlisted) PtPalette.TealBright else PtPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onTogglePaused, modifier = Modifier.size(40.dp)) {
                Icon(
                    if (product.isPaused) Icons.Rounded.PlayCircleOutline else Icons.Rounded.PauseCircleOutline,
                    contentDescription = if (product.isPaused) "Resume" else "Pause",
                    tint = PtPalette.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = PtPalette.TextSecondary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = PtPalette.ErrorCoral, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun WatchlistTabContent(
    products: List<TrackedProductEntity>,
    isRefreshing: Boolean,
    onRefreshAll: () -> Unit,
    onOpenAddProduct: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onToggleWatchlist: (TrackedProductEntity) -> Unit,
    onTogglePaused: (TrackedProductEntity) -> Unit,
    onEdit: (TrackedProductEntity) -> Unit,
    onDelete: (TrackedProductEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("pt_watchlist_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wl_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Watchlist (${products.size})", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    Text("Priority items tracked closely for drops", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                }
                OutlinedButton(
                    onClick = onRefreshAll,
                    enabled = products.any { !it.isPaused } && !isRefreshing
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Check")
                }
            }
        }

        if (products.isEmpty()) {
            item(key = "wl_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.BookmarkBorder,
                    title = "Watchlist is empty",
                    subtitle = "Bookmark any tracked product to keep it pinned in your Watchlist."
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onOpenAddProduct, modifier = Modifier.fillMaxWidth()) {
                    Text("Add Product")
                }
            }
        } else {
            items(products, key = { "wl_${it.id}" }) { p ->
                TrackedProductCard(
                    product = p,
                    onClick = { onOpenProduct(p.id) },
                    onToggleWatchlist = { onToggleWatchlist(p) },
                    onTogglePaused = { onTogglePaused(p) },
                    onEdit = { onEdit(p) },
                    onDelete = { onDelete(p) }
                )
            }
        }
    }
}

@Composable
private fun PriceHistoryTabContent(
    events: List<PriceHistoryEventRow>,
    alertsOnly: Boolean,
    onToggleAlertsOnly: () -> Unit,
    onOpenProduct: (String) -> Unit
) {
    val visibleEvents = remember(events, alertsOnly) {
        if (alertsOnly) events.filter { it.isAlertTriggered } else events
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("pt_history_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hist_hdr") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Price History Log", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                    Text("${visibleEvents.size} recorded check(s)", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                }
                FilterChip(
                    selected = alertsOnly,
                    onClick = onToggleAlertsOnly,
                    label = { Text("Alerts only") }
                )
            }
        }

        if (visibleEvents.isEmpty()) {
            item(key = "hist_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.History,
                    title = "No price history events yet",
                    subtitle = "Price checks and alert triggers across your tracked items appear here."
                )
            }
        } else {
            items(visibleEvents, key = { it.pointId }) { ev ->
                val platform = ShoppingPlatform.fromStored(ev.platform)
                PtGlassCard(
                    modifier = Modifier.clickable { onOpenProduct(ev.productId) },
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ProductThumbnail(ev.imageUrl, ev.productTitle, Modifier.size(46.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(ev.productTitle, style = DsType.titleSmall, color = PtPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = "${platform.displayName} · ${ev.note.ifBlank { ev.source.ifBlank { "Checked" } }}",
                                style = DsType.labelSmall,
                                color = if (ev.isAlertTriggered) PtPalette.DropGreen else PtPalette.TextSecondary
                            )
                            Text(
                                text = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ev.timestampMs)),
                                style = DsType.monoLabel,
                                color = PtPalette.TextSecondary
                            )
                        }
                        Text(
                            text = formatInr(ev.price, ev.currencySymbol),
                            style = DsType.mono,
                            color = if (ev.isAlertTriggered) PtPalette.DropGreen else PtPalette.TealBright
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTabContent(
    ui: PriceTrackerUiState,
    hasNotifPerm: Boolean,
    settings: com.example.data.local.UserSettings,
    onRequestNotifPerm: () -> Unit,
    onSetAlertsEnabled: (Boolean) -> Unit,
    onSetNotifyTarget: (Boolean) -> Unit,
    onSetNotifySignificant: (Boolean) -> Unit,
    onSetSignificantPct: (Int) -> Unit,
    onSetInterval: (Int) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetLiveMode: (Boolean) -> Unit,
    onOpenBatteryOpt: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("pt_settings_tab"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item(key = "set_notif_perm") {
                PtGlassCard(borderColor = PtPalette.WarnAmber.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = PtPalette.WarnAmber)
                        Column(Modifier.weight(1f)) {
                            Text("Notification Permission Needed", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                            Text("Enable notifications to receive instant price-drop alerts.", style = DsType.bodySecondary, color = PtPalette.TextSecondary)
                        }
                    }
                    Button(onClick = onRequestNotifPerm, modifier = Modifier.fillMaxWidth()) {
                        Text("Allow Notifications")
                    }
                }
            }
        }

        item(key = "set_alerts") {
            PtGlassCard {
                Text("Price Drop & Target Alerts", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                SettingSwitchRow(
                    title = "Price drop alerts",
                    subtitle = "Send high-priority Price Alerts notifications",
                    checked = settings.priceAlertsEnabled,
                    onCheckedChange = onSetAlertsEnabled
                )
                SettingSwitchRow(
                    title = "Notify when target price reached",
                    subtitle = "Alert immediately when price meets or beats your target",
                    checked = settings.priceNotifyOnTargetReached,
                    onCheckedChange = onSetNotifyTarget
                )
                SettingSwitchRow(
                    title = "Notify on significant drops",
                    subtitle = "Highlight sudden large price cuts above threshold",
                    checked = settings.priceNotifyOnSignificantDrop,
                    onCheckedChange = onSetNotifySignificant
                )
                AnimatedVisibility(visible = settings.priceNotifyOnSignificantDrop) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Significant drop threshold", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 15, 20).forEach { pct ->
                                FilterChip(
                                    selected = settings.priceSignificantDropPct == pct,
                                    onClick = { onSetSignificantPct(pct) },
                                    label = { Text("$pct%", style = DsType.monoLabel) }
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "set_schedule") {
            PtGlassCard {
                Text("Background Check Schedule", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                Text("Runs periodically via WorkManager.", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 360 to "6 hours").forEach { (minVal, label) ->
                        FilterChip(
                            selected = settings.priceCheckIntervalMinutes == minVal,
                            onClick = { onSetInterval(minVal) },
                            label = { Text(label) }
                        )
                    }
                }
                SettingSwitchRow(
                    title = "Wi-Fi only checks",
                    subtitle = "Wait for unmetered Wi-Fi before background price checks",
                    checked = settings.priceWifiOnly,
                    onCheckedChange = onSetWifiOnly
                )
            }
        }

        item(key = "set_live_mode") {
            PtGlassCard {
                SettingSwitchRow(
                    title = "Live Mode (Every 1 min · FGS)",
                    subtitle = "Foreground monitor for the top 5 active products. Increases battery usage.",
                    checked = settings.priceLiveModeEnabled,
                    onCheckedChange = onSetLiveMode
                )
            }
        }

        item(key = "set_battery") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = PtPalette.TealBright)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ui.isIgnoringBatteryOptimizations) "Battery Optimization: Unrestricted"
                            else "Background Check Reliability",
                            style = DsType.titleSmall,
                            color = PtPalette.TextPrimary
                        )
                        Text(
                            "Allow unrestricted battery usage on Xiaomi, Realme, Vivo, Oppo, OnePlus or Samsung phones for timely alerts.",
                            style = DsType.bodySecondary,
                            color = PtPalette.TextSecondary
                        )
                    }
                }
                OutlinedButton(onClick = onOpenBatteryOpt, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Battery Optimization Settings")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = DsType.body.copy(fontWeight = FontWeight.Medium), color = PtPalette.TextPrimary)
            Text(subtitle, style = DsType.bodySecondary, color = PtPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
