package com.example.feature.tools.pricetracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.local.PriceHistoryEventRow
import com.example.data.local.PricePointEntity
import com.example.data.local.TrackedProductEntity
import com.example.data.local.UserSettings
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceTrackerScreen(
    initialSharedUrl: String? = null,
    initialProductId: String? = null,
    initialRefreshNow: Boolean = false,
    onBack: () -> Unit = {},
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: PriceTrackerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val allPricePointsByProduct by viewModel.allPricePointsByProduct.collectAsStateWithLifecycle()
    val productExtras by viewModel.productExtras.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistoryEvents.collectAsStateWithLifecycle()
    val selectedProduct by viewModel.selectedProduct.collectAsStateWithLifecycle()
    val selectedPoints by viewModel.selectedProductPoints.collectAsStateWithLifecycle()
    val busSharedPayload by SharedPriceLinkBus.pendingPayload.collectAsStateWithLifecycle()

    var editingProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }
    var deletingProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }
    var prefillCalcProduct by remember { mutableStateOf<TrackedProductEntity?>(null) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    var clipboardRawText by remember { mutableStateOf<String?>(null) }
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted
        viewModel.postBanner(
            if (granted) "Price drop notifications enabled"
            else "Enable notifications in Android settings to receive price alerts"
        )
    }

    // SAF Backup / Export launchers (Zero storage permissions required!)
    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportWatchlistJson(it) } }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> uri?.let { viewModel.exportWatchlistCsv(it) } }

    val importJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importWatchlistJson(it) } }

    // Detect Indian shopping link in clipboard once when Dashboard appears
    LaunchedEffect(ui.selectedTab) {
        if (ui.selectedTab == PriceTrackerTab.DASHBOARD) {
            val rawClip = runCatching { clipboard.getText()?.text.orEmpty() }.getOrDefault("")
            if (PriceParsingAndAlertRules.isShoppingUrl(rawClip)) {
                clipboardUrl = PriceParsingAndAlertRules.extractFirstUrl(rawClip)
                clipboardRawText = rawClip
            } else {
                clipboardUrl = null
                clipboardRawText = null
            }
        }
    }

    // Direct share-to-app routing (cold start + warm onNewIntent via SharedPriceLinkBus)
    LaunchedEffect(initialSharedUrl) {
        if (!initialSharedUrl.isNullOrBlank()) {
            val payload = SharedPriceLinkBus.consumePayload()
            val rawText = payload?.rawText?.ifBlank { initialSharedUrl } ?: initialSharedUrl
            val extracted = payload?.url ?: PriceParsingAndAlertRules.extractFirstUrl(rawText) ?: initialSharedUrl
            viewModel.openAddProduct(prefillUrl = extracted, rawSharedText = rawText, autoExtract = true)
        }
    }
    LaunchedEffect(busSharedPayload) {
        if (busSharedPayload != null) {
            val consumed = SharedPriceLinkBus.consumePayload()
            if (consumed != null && consumed.url.isNotBlank()) {
                viewModel.openAddProduct(
                    prefillUrl = consumed.url,
                    rawSharedText = consumed.rawText,
                    autoExtract = true
                )
            }
        }
    }
    LaunchedEffect(initialProductId) {
        if (!initialProductId.isNullOrBlank()) viewModel.openProduct(initialProductId)
    }
    LaunchedEffect(initialRefreshNow) {
        if (initialRefreshNow) viewModel.refreshAllProducts()
    }
    LaunchedEffect(ui.bannerMessage) {
        ui.bannerMessage?.let { msg ->
            onNotify(msg)
            kotlinx.coroutines.delay(3_200)
            viewModel.clearBanner()
        }
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { viewModel.postBanner("No browser available to open link.") }
    }

    fun openBatteryOptimizationSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        viewModel.refreshBatteryOptStatus()
    }

    BackHandler(enabled = ui.selectedProductId != null || ui.showAddProductScreen) {
        when {
            ui.showAddProductScreen -> viewModel.closeAddProduct()
            ui.selectedProductId != null -> viewModel.openProduct(null)
        }
    }

    val droppedCount = remember(products) {
        products.count { p ->
            val cur = p.currentPrice
            val prev = p.previousPrice
            cur != null && prev != null && cur < prev - 0.5
        }
    }
    val watchlistedProducts = remember(products) { products.filter { it.isWatchlisted } }
    val activeAlertsCount = remember(products) { products.count { it.alertEnabled && !it.isPaused } }

    editingProduct?.let { target ->
        EditProductSheet(
            product = target,
            extraConfig = productExtras[target.id] ?: ProductExtraConfig(),
            onDismiss = { editingProduct = null },
            onSave = { title, targetPriceText, mode, sigPct, alertEn, watchlisted, paused, notes, backInStock, priceInc, cssSel, watchTextEn, watchKeyword, smartGuard, customMins ->
                viewModel.updateProduct(
                    product = target,
                    title = title,
                    targetPriceText = targetPriceText,
                    alertMode = mode,
                    significantDropPct = sigPct,
                    alertEnabled = alertEn,
                    isWatchlisted = watchlisted,
                    isPaused = paused,
                    notes = notes,
                    backInStockAlert = backInStock,
                    priceIncreaseAlert = priceInc,
                    customCssSelector = cssSel,
                    watchTextEnabled = watchTextEn,
                    watchTextContains = watchKeyword,
                    smartVerifyGuard = smartGuard,
                    customCheckMinutes = customMins
                )
                editingProduct = null
            }
        )
    }

    deletingProduct?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProduct = null },
            containerColor = PtPalette.Surface,
            title = { Text("Remove tracked product?", color = PtPalette.TextPrimary) },
            text = {
                Text(
                    "Remove '${target.title}' and its local price history from Price Tracker?",
                    color = PtPalette.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProduct(target)
                        deletingProduct = null
                    }
                ) { Text("Remove", color = PtPalette.Rose) }
            },
            dismissButton = {
                TextButton(onClick = { deletingProduct = null }) { Text("Cancel") }
            }
        )
    }

    val isSubScreen = ui.showAddProductScreen || selectedProduct != null

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(PtPalette.Background),
        containerColor = PtPalette.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!isSubScreen) {
                // Clean Top Bar (Zero Duplicate Settings Gear Icon — ONLY Alerts Bell + Quick Add (+))
                Surface(
                    color = PtPalette.Background,
                    modifier = Modifier.fillMaxWidth().statusBarsPadding()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("pt_top_back_btn")
                            ) {
                                Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = PtPalette.TextPrimary)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Price Tracker",
                                    style = DsType.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = PtPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (products.isEmpty()) "9 Indian stores · Accurate monitor"
                                    else "${products.size} tracked · $droppedCount price drop${if (droppedCount == 1) "" else "s"}",
                                    style = DsType.labelSmall,
                                    color = PtPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            // Compact Notifications/Alerts icon
                            IconButton(
                                onClick = {
                                    if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        viewModel.setHistoryFilter(HistoryFilterOption.DROPS_ONLY)
                                        viewModel.selectTab(PriceTrackerTab.HISTORY)
                                    }
                                },
                                modifier = Modifier.testTag("pt_top_alerts_btn")
                            ) {
                                Icon(
                                    imageVector = when {
                                        !hasNotifPerm -> Icons.Rounded.NotificationsOff
                                        droppedCount > 0 -> Icons.Rounded.NotificationsActive
                                        else -> Icons.Rounded.Notifications
                                    },
                                    contentDescription = "Price Alerts",
                                    tint = if (!hasNotifPerm) PtPalette.Amber else if (droppedCount > 0) PtPalette.Emerald else PtPalette.TextSecondary
                                )
                            }
                            // Compact Quick Add (+) button
                            Surface(
                                onClick = { viewModel.openAddProduct() },
                                shape = CircleShape,
                                color = PtPalette.EmeraldDeep,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(38.dp)
                                    .testTag("pt_top_add_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = "Track New Product",
                                        tint = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                    }
                }
            }
        },
        bottomBar = {
            if (!isSubScreen) {
                Column(modifier = Modifier.background(PtPalette.NavBarBg)) {
                    HorizontalDivider(color = PtPalette.Border, thickness = 0.5.dp)
                    NavigationBar(
                        containerColor = PtPalette.NavBarBg,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        val tabs = listOf(
                            Triple(PriceTrackerTab.DASHBOARD, Icons.Rounded.Dashboard, "Dashboard"),
                            Triple(PriceTrackerTab.DEALS, Icons.Rounded.LocalOffer, "Deals"),
                            Triple(PriceTrackerTab.WATCHLIST, Icons.Rounded.Bookmark, "Watchlist"),
                            Triple(PriceTrackerTab.HISTORY, Icons.Rounded.History, "History"),
                            Triple(PriceTrackerTab.SETTINGS, Icons.Rounded.Settings, "Settings")
                        )
                        tabs.forEach { (tab, icon, label) ->
                            val selected = ui.selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = { Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp)) },
                                label = { Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PtPalette.Emerald,
                                    selectedTextColor = PtPalette.Emerald,
                                    unselectedIconColor = PtPalette.TextSecondary,
                                    unselectedTextColor = PtPalette.TextSecondary,
                                    indicatorColor = PtPalette.EmeraldContainer
                                ),
                                modifier = Modifier.testTag("pt_nav_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .then(
                    if (isSubScreen) {
                        Modifier.statusBarsPadding().navigationBarsPadding()
                    } else {
                        Modifier
                    }
                )
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            when {
                ui.showAddProductScreen -> {
                    AddProductScreen(
                        ui = ui,
                        onBack = { viewModel.closeAddProduct() },
                        onUrlChange = viewModel::updateAddInputUrl,
                        onFetchPreview = viewModel::previewProductUrl,
                        onCancelFetch = viewModel::cancelPreview,
                        onOpenStoreSearch = { q, store -> openExternalUrl(viewModel.buildStoreSearchUrl(q, store)) },
                        onOpenExternalUrl = { url -> openExternalUrl(url) },
                        onSaveProduct = { url, title, manualPrice, targetPrice, alertMode, sigPct, watch, bis, inc, notes, css, wt, wtc, obs, guard, mins ->
                            viewModel.saveProductFromAddFlow(
                                url, title, manualPrice, targetPrice, alertMode, sigPct, watch, bis, inc, notes, css, wt, wtc, obs, guard, mins, skipRefetch = false
                            )
                        },
                        onSaveAnyway = { url, title, manualPrice, targetPrice, alertMode, sigPct, watch, bis, inc, notes, css, wt, wtc, obs, guard, mins ->
                            viewModel.saveProductFromAddFlow(
                                url, title, manualPrice, targetPrice, alertMode, sigPct, watch, bis, inc, notes, css, wt, wtc, obs, guard, mins, skipRefetch = true
                            )
                        }
                    )
                }
                selectedProduct != null -> {
                    val prod = selectedProduct!!
                    ProductDetailScreen(
                        product = prod,
                        extraConfig = productExtras[prod.id] ?: ProductExtraConfig(),
                        points = selectedPoints,
                        selectedRange = ui.selectedRange,
                        isRefreshing = ui.refreshingProductId == prod.id,
                        onBack = { viewModel.openProduct(null) },
                        onSelectRange = viewModel::setHistoryRange,
                        onRefreshNow = { viewModel.refreshProduct(prod) },
                        onOpenBuyLink = { openExternalUrl(prod.resolvedUrl.ifBlank { prod.url }) },
                        onCompareAcrossStores = { q -> viewModel.compareAcrossStores(q, switchToDealsTab = true) },
                        onOpenCalculatorWithProduct = { item ->
                            prefillCalcProduct = item
                            viewModel.selectTab(PriceTrackerTab.DEALS)
                        },
                        onApplyBrowserCapture = { title, price, mrp, inStock, selector, obsText ->
                            viewModel.applyManualBrowserCapture(prod.id, title, price, mrp, inStock, selector, obsText)
                        },
                        onToggleWatchlist = { viewModel.toggleWatchlist(prod) },
                        onTogglePaused = { viewModel.togglePaused(prod) },
                        onToggleAlert = { viewModel.toggleProductAlertEnabled(prod) },
                        onToggleBackInStockAlert = { en -> viewModel.updateProductExtraAlerts(prod.id, backInStock = en) },
                        onTogglePriceIncreaseAlert = { en -> viewModel.updateProductExtraAlerts(prod.id, priceIncrease = en) },
                        onEdit = { editingProduct = prod },
                        onDelete = { deletingProduct = prod },
                        onNotify = viewModel::postBanner
                    )
                }
                else -> {
                    var isOnlineNow by remember { mutableStateOf(SmartPriceVerifier.isDeviceOnline(context)) }
                    Column(Modifier.fillMaxSize()) {
                        if (!isOnlineNow || settings.offlineModeEnabled) {
                            Surface(
                                color = PtPalette.AmberContainer,
                                border = BorderStroke(1.dp, PtPalette.Amber.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag("pt_offline_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = if (settings.offlineModeEnabled) "Offline Mode enabled" else "No internet connection",
                                            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = PtPalette.Amber
                                        )
                                        Text(
                                            text = "Showing saved local price history. Live checks paused.",
                                            style = DsType.labelSmall,
                                            color = PtPalette.TextSecondary
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            isOnlineNow = SmartPriceVerifier.isDeviceOnline(context)
                                            if (isOnlineNow && !settings.offlineModeEnabled) {
                                                viewModel.refreshAllProducts(onlyWatchlist = false)
                                            }
                                        },
                                        modifier = Modifier.testTag("pt_offline_retry_btn")
                                    ) {
                                        Text("Retry", color = PtPalette.Amber, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when (ui.selectedTab) {
                        PriceTrackerTab.DASHBOARD -> DashboardTabContent(
                            ui = ui,
                            products = products,
                            pricePointsByProduct = allPricePointsByProduct,
                            productExtras = productExtras,
                            droppedCount = droppedCount,
                            watchlistedCount = watchlistedProducts.size,
                            activeAlertsCount = activeAlertsCount,
                            clipboardUrl = clipboardUrl,
                            onDismissClipboard = {
                                clipboardUrl = null
                                clipboardRawText = null
                            },
                            onTrackClipboard = { url ->
                                val raw = clipboardRawText?.ifBlank { url } ?: url
                                clipboardUrl = null
                                clipboardRawText = null
                                viewModel.openAddProduct(prefillUrl = url, rawSharedText = raw, autoExtract = true)
                            },
                            onQuickPasteTrack = { raw ->
                                val extracted = PriceParsingAndAlertRules.extractFirstUrl(raw) ?: raw
                                viewModel.openAddProduct(prefillUrl = extracted, rawSharedText = raw, autoExtract = true)
                            },
                            onOpenBrowseStores = { viewModel.selectTab(PriceTrackerTab.DEALS) },
                            onPlatformFilter = viewModel::setPlatformFilter,
                            onSearchChange = viewModel::updateSearchQuery,
                            onRefreshAll = { viewModel.refreshAllProducts(onlyWatchlist = false) },
                            onRefreshProduct = viewModel::refreshProduct,
                            onOpenProduct = viewModel::openProduct,
                            onOpenStore = { p -> openExternalUrl(p.resolvedUrl.ifBlank { p.url }) },
                            onCompareProduct = { p -> viewModel.compareAcrossStores(p.title, switchToDealsTab = true) },
                            onToggleWatchlist = viewModel::toggleWatchlist,
                            onEdit = { editingProduct = it },
                            onDelete = { deletingProduct = it }
                        )

                        PriceTrackerTab.DEALS -> DealsAndOffersTabContent(
                            ui = ui,
                            products = products,
                            prefillCalcProduct = prefillCalcProduct,
                            onConsumePrefillCalc = { prefillCalcProduct = null },
                            onQueryChange = viewModel::updateDealsSearchQuery,
                            onSelectStore = viewModel::setDealsStoreFilter,
                            onSearchDeals = { viewModel.searchLiveDeals() },
                            onCompareAcrossStores = { q -> viewModel.compareAcrossStores(q, switchToDealsTab = false) },
                            onTrackDeal = viewModel::quickTrackDeal,
                            onOpenUrl = ::openExternalUrl,
                            onOpenStoreSearch = { q, store -> openExternalUrl(viewModel.buildStoreSearchUrl(q, store)) },
                            onTrackDirectUrl = { url -> viewModel.openAddProduct(url, autoExtract = true) }
                        )

                        PriceTrackerTab.WATCHLIST -> WatchlistTabContent(
                            ui = ui,
                            products = watchlistedProducts,
                            pricePointsByProduct = allPricePointsByProduct,
                            productExtras = productExtras,
                            onSelectSort = viewModel::setWatchlistSort,
                            onRefreshAll = { viewModel.refreshAllProducts(onlyWatchlist = true) },
                            onRefreshProduct = viewModel::refreshProduct,
                            onOpenAddProduct = { viewModel.openAddProduct() },
                            onOpenProduct = viewModel::openProduct,
                            onOpenStore = { p -> openExternalUrl(p.resolvedUrl.ifBlank { p.url }) },
                            onCompareProduct = { p -> viewModel.compareAcrossStores(p.title, switchToDealsTab = true) },
                            onToggleWatchlist = viewModel::toggleWatchlist,
                            onEdit = { editingProduct = it },
                            onDelete = { deletingProduct = it }
                        )

                        PriceTrackerTab.HISTORY -> PriceHistoryTabContent(
                            events = recentHistory,
                            selectedFilter = ui.historyFilter,
                            onSelectFilter = viewModel::setHistoryFilter,
                            onOpenProduct = viewModel::openProduct
                        )

                        PriceTrackerTab.SETTINGS -> SettingsTabContent(
                            ui = ui,
                            hasNotifPerm = hasNotifPerm,
                            settings = settings,
                            onRequestNotifPerm = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onSetAlertsEnabled = viewModel::setAlertsEnabled,
                            onSetNotifyTarget = viewModel::setNotifyTargetReached,
                            onSetNotifySignificant = viewModel::setNotifySignificantDrop,
                            onSetSignificantPct = viewModel::setSignificantDropPct,
                            onSetBackInStockAlerts = viewModel::setBackInStockAlertsEnabled,
                            onSetQuietHoursEnabled = viewModel::setQuietHoursEnabled,
                            onSetQuietHoursRange = viewModel::setQuietHoursRange,
                            onSetAutoWebViewFallback = viewModel::setAutoWebViewFallback,
                            onSetInterval = viewModel::setCheckInterval,
                            onSetWifiOnly = viewModel::setWifiOnly,
                            onSetLiveMode = viewModel::setLiveMode,
                            onExportJson = { exportJsonLauncher.launch("a2z_price_tracker_backup.json") },
                            onExportCsv = { exportCsvLauncher.launch("a2z_price_tracker_watchlist.csv") },
                            onImportBackup = { importJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            onTestNotification = viewModel::sendTestNotification,
                            onOpenBatteryOpt = ::openBatteryOptimizationSettings
                        )
                    }
                        }
                    }
                }
            }

            // Floating status toast pill at top of viewport
            AnimatedVisibility(
                visible = !ui.bannerMessage.isNullOrBlank(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = PtPalette.SurfaceHigh,
                    border = BorderStroke(1.dp, PtPalette.Emerald.copy(alpha = 0.55f))
                ) {
                    Text(
                        text = ui.bannerMessage.orEmpty(),
                        style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PtPalette.TextPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardTabContent(
    ui: PriceTrackerUiState,
    products: List<TrackedProductEntity>,
    pricePointsByProduct: Map<String, List<PricePointEntity>>,
    productExtras: Map<String, ProductExtraConfig>,
    droppedCount: Int,
    watchlistedCount: Int,
    activeAlertsCount: Int,
    clipboardUrl: String?,
    onDismissClipboard: () -> Unit,
    onTrackClipboard: (String) -> Unit,
    onQuickPasteTrack: (String) -> Unit,
    onOpenBrowseStores: () -> Unit,
    onPlatformFilter: (ShoppingPlatform?) -> Unit,
    onSearchChange: (String) -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshProduct: (TrackedProductEntity) -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenStore: (TrackedProductEntity) -> Unit,
    onCompareProduct: (TrackedProductEntity) -> Unit,
    onToggleWatchlist: (TrackedProductEntity) -> Unit,
    onEdit: (TrackedProductEntity) -> Unit,
    onDelete: (TrackedProductEntity) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var quickUrl by remember { mutableStateOf("") }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(ui.searchQuery) {
        val q = ui.searchQuery.trim()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filteredProducts = remember(products, ui.selectedPlatformFilter, debouncedQuery) {
        products.filter { p ->
            val matchPlatform = ui.selectedPlatformFilter == null ||
                ShoppingPlatform.fromStored(p.platform) == ui.selectedPlatformFilter
            val q = debouncedQuery
            val matchQuery = q.isBlank() ||
                p.title.contains(q, ignoreCase = true) ||
                p.platform.contains(q, ignoreCase = true) ||
                p.notes.contains(q, ignoreCase = true)
            matchPlatform && matchQuery
        }
    }

    PullToRefreshBox(
        isRefreshing = ui.isRefreshingAll,
        onRefresh = onRefreshAll,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pt_dashboard_tab"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Compact 4-Metric Summary Strip (replaces bulky 2x2 KPI boxes)
            item(key = "dash_metrics_strip") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = PtPalette.Surface,
                    border = BorderStroke(1.dp, PtPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SummaryMetricCell("Tracked", products.size.toString(), PtPalette.TextPrimary, Modifier.weight(1f))
                        VerticalDivider(modifier = Modifier.height(28.dp), thickness = 0.75.dp, color = PtPalette.Border)
                        SummaryMetricCell("Drops", droppedCount.toString(), PtPalette.Emerald, Modifier.weight(1f))
                        VerticalDivider(modifier = Modifier.height(28.dp), thickness = 0.75.dp, color = PtPalette.Border)
                        SummaryMetricCell("Watchlist", watchlistedCount.toString(), PtPalette.Amber, Modifier.weight(1f))
                        VerticalDivider(modifier = Modifier.height(28.dp), thickness = 0.75.dp, color = PtPalette.Border)
                        SummaryMetricCell("Alerts", activeAlertsCount.toString(), PtPalette.Cyan, Modifier.weight(1f))
                    }
                }
            }

            // 2. Auto-detected Clipboard Shopping Link Banner
            if (!clipboardUrl.isNullOrBlank()) {
                val clipPlatform = PriceParsingAndAlertRules.detectPlatform(clipboardUrl)
                item(key = "dash_clipboard_banner") {
                    PtGlassCard(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        borderColor = PtPalette.Emerald.copy(alpha = 0.45f),
                        containerColor = PtPalette.EmeraldContainer.copy(alpha = 0.45f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = PtPalette.Emerald, modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "${clipPlatform.displayName} link detected in clipboard",
                                    style = DsType.titleSmall,
                                    color = PtPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = clipboardUrl,
                                    style = DsType.labelSmall,
                                    color = PtPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Button(
                                onClick = { onTrackClipboard(clipboardUrl) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PtPalette.EmeraldDeep,
                                    contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                                )
                            ) {
                                Text("Track Now", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                            }
                            IconButton(onClick = onDismissClipboard, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Dismiss", tint = PtPalette.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 3. Sleek Add / Paste Product Link Bar + Browse Stores CTA
            item(key = "dash_quick_add") {
                PtGlassCard(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    OutlinedTextField(
                        value = quickUrl,
                        onValueChange = { next ->
                            quickUrl = next
                            val pastedUrl = PriceParsingAndAlertRules.extractFirstUrl(next)
                            if (pastedUrl != null && (pastedUrl.startsWith("https://", true) || pastedUrl.startsWith("http://", true)) &&
                                next.length >= pastedUrl.length && next.contains("://")
                            ) {
                                // Only auto-jump on real paste (when string is an actual URL rather than typing)
                                if (PriceParsingAndAlertRules.isShoppingUrl(next)) {
                                    onQuickPasteTrack(next)
                                    quickUrl = ""
                                }
                            }
                        },
                        placeholder = { Text("Paste Amazon, Flipkart, Myntra, Croma… link") },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = PtPalette.Cyan) },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    val clip = clipboard.getText()?.text.orEmpty().trim()
                                    if (clip.isNotBlank()) {
                                        quickUrl = ""
                                        onQuickPasteTrack(clip)
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste Link", tint = PtPalette.Emerald)
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = {
                            if (quickUrl.isNotBlank()) {
                                onQuickPasteTrack(quickUrl)
                                quickUrl = ""
                            }
                        }),
                        modifier = Modifier.fillMaxWidth().testTag("pt_dash_quick_url_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val target = quickUrl.trim()
                                onQuickPasteTrack(target)
                                quickUrl = ""
                            },
                            modifier = Modifier.weight(1f).testTag("price_tracker_quick_add_btn"),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PtPalette.EmeraldDeep,
                                contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (quickUrl.isBlank()) "Track Link" else "Track Now", maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onOpenBrowseStores,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Browse Stores", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Bulk Refresh Progress Bar
            if (ui.isRefreshingAll && ui.bulkRefreshTotal > 0) {
                item(key = "dash_bulk_progress") {
                    PtGlassCard(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        borderColor = PtPalette.Cyan.copy(alpha = 0.4f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Checking live store prices…", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                            Text(
                                "${ui.bulkRefreshDone}/${ui.bulkRefreshTotal}",
                                style = DsType.monoLabel,
                                color = PtPalette.Cyan
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (ui.bulkRefreshDone.toFloat() / ui.bulkRefreshTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                            color = PtPalette.Cyan,
                            trackColor = PtPalette.SurfaceHigh
                        )
                    }
                }
            }

            // Store Filter Chips (edge-to-edge LazyRow with proper 16dp horizontal padding — zero clipping!)
            if (products.isNotEmpty()) {
                item(key = "dash_search_filter") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tracked Products (${filteredProducts.size})",
                                style = DsType.sectionTitle,
                                color = PtPalette.TextPrimary
                            )
                            TextButton(
                                onClick = onRefreshAll,
                                enabled = !ui.isRefreshingAll && products.any { !it.isPaused }
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Check All", maxLines = 1, softWrap = false)
                            }
                        }

                        OutlinedTextField(
                            value = ui.searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text("Filter tracked products…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = PtPalette.TextSecondary) },
                            trailingIcon = {
                                if (ui.searchQuery.isNotBlank()) {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear", tint = PtPalette.TextSecondary)
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "flt_all") {
                                FilterChip(
                                    selected = ui.selectedPlatformFilter == null,
                                    onClick = { onPlatformFilter(null) },
                                    label = { Text("All", maxLines = 1, softWrap = false) }
                                )
                            }
                            items(ShoppingPlatform.primaryIndianStores, key = { "flt_${it.name}" }) { store ->
                                FilterChip(
                                    selected = ui.selectedPlatformFilter == store,
                                    onClick = { onPlatformFilter(if (ui.selectedPlatformFilter == store) null else store) },
                                    label = { Text(store.displayName, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }
                }
            }

            // Product Cards or Clean Empty State
            if (filteredProducts.isEmpty()) {
                item(key = "dash_empty") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        CleanEmptyState(
                            icon = Icons.Rounded.ShoppingBag,
                            title = if (products.isEmpty()) "No tracked products yet" else "No matching products",
                            subtitle = if (products.isEmpty()) {
                                "Paste a link above or use Share → A2Z DroidHub from Amazon, Flipkart, Myntra, Croma, Reliance Digital, Tata CLiQ, Ajio, Meesho, or JioMart."
                            } else {
                                "Try clearing your search query or switching store filter."
                            }
                        )
                    }
                }
            } else {
                items(filteredProducts, key = { it.id }) { product ->
                    RichTrackedProductCard(
                        product = product,
                        extraConfig = productExtras[product.id] ?: ProductExtraConfig(),
                        sparklineValues = pricePointsByProduct[product.id]?.map { it.price }.orEmpty(),
                        isRefreshing = ui.refreshingProductId == product.id,
                        onClick = { onOpenProduct(product.id) },
                        onRefresh = { onRefreshProduct(product) },
                        onOpenStore = { onOpenStore(product) },
                        onCompare = { onCompareProduct(product) },
                        onToggleWatchlist = { onToggleWatchlist(product) },
                        onEdit = { onEdit(product) },
                        onDelete = { onDelete(product) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = DsType.titleLarge.copy(fontFamily = DsType.mono.fontFamily, fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = label,
            style = DsType.labelSmall,
            color = PtPalette.TextSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Rich Keepa/BuyHatke-style Tracked Product Card with sparkline, MRP discount, delta badge,
 * stock status, confidence badge, target progress pill, relative check timestamp, and 1-tap actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RichTrackedProductCard(
    product: TrackedProductEntity,
    extraConfig: ProductExtraConfig,
    sparklineValues: List<Double>,
    isRefreshing: Boolean,
    onClick: () -> Unit,
    onRefresh: () -> Unit,
    onOpenStore: () -> Unit,
    onCompare: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val platform = ShoppingPlatform.fromStored(product.platform)
    val storeAccent = PtPalette.storeAccent(platform)
    val cur = product.currentPrice
    val prev = product.previousPrice
    val mrp = product.originalPrice
    val delta = if (cur != null && prev != null) cur - prev else 0.0
    val discountPct = if (cur != null && mrp != null && mrp > cur) {
        (((mrp - cur) / mrp) * 100.0).roundToInt()
    } else 0
    val target = product.targetPrice
    val targetHit = cur != null && target != null && cur <= target + 0.5
    val isVerified = extraConfig.confidenceLabel.equals("Verified", ignoreCase = true)

    val sparkColor = when {
        delta < -0.5 || targetHit -> PtPalette.Emerald
        delta > 0.5 -> PtPalette.Rose
        else -> PtPalette.Cyan
    }

    PtGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("pt_product_card_${product.id}"),
        borderColor = if (targetHit) PtPalette.Emerald.copy(alpha = 0.50f) else PtPalette.Border,
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Crisp Thumbnail
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PtPalette.SurfaceHigh)
                    .border(1.dp, PtPalette.Border, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (!product.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = product.imageUrl,
                        contentDescription = product.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = product.title.take(2).uppercase(),
                        style = DsType.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = storeAccent
                    )
                }
            }

            // Title + Badges + Price Row
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = product.title,
                    style = DsType.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = PtPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    PtPillBadge(platform.displayName, storeAccent.copy(alpha = 0.16f), storeAccent)
                    PtPillBadge(
                        text = if (product.inStock) "In Stock" else "Out of Stock",
                        containerColor = if (product.inStock) PtPalette.EmeraldContainer else PtPalette.RoseContainer,
                        contentColor = if (product.inStock) PtPalette.Emerald else PtPalette.Rose
                    )
                    PtPillBadge(
                        text = if (isVerified) "Verified" else "Estimated",
                        containerColor = if (isVerified) PtPalette.CyanContainer else PtPalette.AmberContainer,
                        contentColor = if (isVerified) PtPalette.Cyan else PtPalette.Amber
                    )
                    if (product.isPaused) {
                        PtPillBadge("Paused", PtPalette.SurfaceHigh, PtPalette.TextSecondary)
                    }
                }
            }
        }

        // Price + MRP + Delta + Live Sparkline Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = cur?.let { formatInr(it, product.currencySymbol) } ?: "Check Store",
                        style = DsType.titleLarge.copy(
                            fontFamily = DsType.mono.fontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (product.isPaused) PtPalette.TextSecondary else PtPalette.TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (mrp != null && cur != null && mrp > cur) {
                        Text(
                            text = formatInr(mrp, product.currencySymbol),
                            style = DsType.labelSmall.copy(
                                fontFamily = DsType.mono.fontFamily,
                                textDecoration = TextDecoration.LineThrough
                            ),
                            color = PtPalette.TextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (discountPct > 0) {
                        PtPillBadge("-$discountPct%", PtPalette.EmeraldContainer, PtPalette.Emerald)
                    }
                    if (abs(delta) >= 1.0) {
                        val dropped = delta < 0
                        PtPillBadge(
                            text = "${if (dropped) "▼" else "▲"} ${formatInr(abs(delta), product.currencySymbol)}",
                            containerColor = if (dropped) PtPalette.EmeraldContainer else PtPalette.RoseContainer,
                            contentColor = if (dropped) PtPalette.Emerald else PtPalette.Rose
                        )
                    }
                    if (target != null) {
                        val targetLabel = if (targetHit) {
                            "Target Hit!"
                        } else if (cur != null && cur > target) {
                            "${formatInr(cur - target, product.currencySymbol)} to target"
                        } else {
                            "Target ${formatInr(target, product.currencySymbol)}"
                        }
                        PtPillBadge(
                            text = targetLabel,
                            containerColor = if (targetHit) PtPalette.EmeraldContainer else PtPalette.AmberContainer,
                            contentColor = if (targetHit) PtPalette.Emerald else PtPalette.Amber
                        )
                    }
                }
            }

            if (sparklineValues.isNotEmpty()) {
                PtMiniSparkline(
                    values = sparklineValues,
                    lineColor = sparkColor,
                    modifier = Modifier
                        .width(74.dp)
                        .height(34.dp)
                )
            }
        }

        HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)

        // Footer: Relative Timestamp + 1-Tap Quick Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatRelativeTime(product.lastCheckedMs),
                style = DsType.labelSmall,
                color = PtPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.size(48.dp)
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = PtPalette.Cyan)
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Price", tint = PtPalette.Cyan, modifier = Modifier.size(18.dp))
                    }
                }
                IconButton(onClick = onOpenStore, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.OpenInBrowser, contentDescription = "Open Store", tint = PtPalette.Emerald, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onCompare, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.CompareArrows, contentDescription = "Compare Stores", tint = PtPalette.Indigo, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onToggleWatchlist, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (product.isWatchlisted) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "Toggle Watchlist",
                        tint = if (product.isWatchlisted) PtPalette.Amber else PtPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit", tint = PtPalette.TextSecondary, modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = PtPalette.Rose, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchlistTabContent(
    ui: PriceTrackerUiState,
    products: List<TrackedProductEntity>,
    pricePointsByProduct: Map<String, List<PricePointEntity>>,
    productExtras: Map<String, ProductExtraConfig>,
    onSelectSort: (WatchlistSortOption) -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshProduct: (TrackedProductEntity) -> Unit,
    onOpenAddProduct: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onOpenStore: (TrackedProductEntity) -> Unit,
    onCompareProduct: (TrackedProductEntity) -> Unit,
    onToggleWatchlist: (TrackedProductEntity) -> Unit,
    onEdit: (TrackedProductEntity) -> Unit,
    onDelete: (TrackedProductEntity) -> Unit
) {
    val sortedProducts = remember(products, ui.watchlistSort) {
        when (ui.watchlistSort) {
            WatchlistSortOption.BIGGEST_DROP -> products.sortedByDescending { p ->
                val cur = p.currentPrice
                val ref = p.previousPrice ?: p.originalPrice
                if (cur != null && ref != null && ref > cur) (ref - cur) / ref else -1.0
            }
            WatchlistSortOption.CLOSEST_TARGET -> products.sortedBy { p ->
                val cur = p.currentPrice
                val target = p.targetPrice
                if (cur != null && target != null) (cur - target) else Double.MAX_VALUE
            }
            WatchlistSortOption.LOWEST_PRICE -> products.sortedBy { it.currentPrice ?: Double.MAX_VALUE }
            WatchlistSortOption.RECENTLY_UPDATED -> products.sortedByDescending { it.lastCheckedMs }
        }
    }

    PullToRefreshBox(
        isRefreshing = ui.isRefreshingAll,
        onRefresh = onRefreshAll,
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pt_watchlist_tab"),
            contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "wl_hdr") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Watchlist (${products.size})", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                        Text("Swipe down or tap Check All for live updates", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                    }
                    FilledTonalButton(
                        onClick = onRefreshAll,
                        enabled = products.any { !it.isPaused } && !ui.isRefreshingAll,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Check All Now", maxLines = 1, softWrap = false)
                    }
                }
            }

            if (ui.isRefreshingAll && ui.bulkRefreshTotal > 0) {
                item(key = "wl_progress") {
                    PtGlassCard(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        borderColor = PtPalette.Cyan.copy(alpha = 0.4f),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Updating Watchlist…", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                            Text("${ui.bulkRefreshDone}/${ui.bulkRefreshTotal}", style = DsType.monoLabel, color = PtPalette.Cyan)
                        }
                        LinearProgressIndicator(
                            progress = { (ui.bulkRefreshDone.toFloat() / ui.bulkRefreshTotal.coerceAtLeast(1)).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                            color = PtPalette.Cyan,
                            trackColor = PtPalette.SurfaceHigh
                        )
                    }
                }
            }

            // Edge-to-edge Sort Chips LazyRow
            if (products.isNotEmpty()) {
                item(key = "wl_sort_chips") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(WatchlistSortOption.entries, key = { it.name }) { opt ->
                            FilterChip(
                                selected = ui.watchlistSort == opt,
                                onClick = { onSelectSort(opt) },
                                label = { Text(opt.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
            }

            if (sortedProducts.isEmpty()) {
                item(key = "wl_empty") {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CleanEmptyState(
                            icon = Icons.Rounded.BookmarkBorder,
                            title = "Watchlist is empty",
                            subtitle = "Bookmark priority products so they appear here and run in Live Mode."
                        )
                        Button(
                            onClick = onOpenAddProduct,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PtPalette.EmeraldDeep,
                                contentColor = if (com.example.core.ui.droidHubTokens().isDark) Color(0xFF04140E) else Color.White
                            )
                        ) {
                            Text("Track a Product", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                items(sortedProducts, key = { "wl_${it.id}" }) { p ->
                    RichTrackedProductCard(
                        product = p,
                        extraConfig = productExtras[p.id] ?: ProductExtraConfig(),
                        sparklineValues = pricePointsByProduct[p.id]?.map { it.price }.orEmpty(),
                        isRefreshing = ui.refreshingProductId == p.id,
                        onClick = { onOpenProduct(p.id) },
                        onRefresh = { onRefreshProduct(p) },
                        onOpenStore = { onOpenStore(p) },
                        onCompare = { onCompareProduct(p) },
                        onToggleWatchlist = { onToggleWatchlist(p) },
                        onEdit = { onEdit(p) },
                        onDelete = { onDelete(p) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PriceHistoryTabContent(
    events: List<PriceHistoryEventRow>,
    selectedFilter: HistoryFilterOption,
    onSelectFilter: (HistoryFilterOption) -> Unit,
    onOpenProduct: (String) -> Unit
) {
    // Compute previous recorded price per product so we can show exact Old ₹ -> New ₹ diff pills!
    val previousPriceByPointId = remember(events) {
        val prevMap = HashMap<Long, Double>()
        val byProduct = events.groupBy { it.productId }
        byProduct.values.forEach { list ->
            val asc = list.sortedBy { it.timestampMs }
            for (i in 1 until asc.size) {
                prevMap[asc[i].pointId] = asc[i - 1].price
            }
        }
        prevMap
    }

    val filteredEvents = remember(events, selectedFilter, previousPriceByPointId) {
        when (selectedFilter) {
            HistoryFilterOption.ALL -> events
            HistoryFilterOption.DROPS_ONLY -> events.filter { ev ->
                val prev = previousPriceByPointId[ev.pointId]
                (prev != null && ev.price < prev - 0.5) ||
                    ev.note.contains("drop", ignoreCase = true) ||
                    ev.isAlertTriggered
            }
            HistoryFilterOption.TARGET_HIT -> events.filter { ev ->
                ev.note.contains("target", ignoreCase = true)
            }
            HistoryFilterOption.BACK_IN_STOCK -> events.filter { ev ->
                ev.note.contains("stock", ignoreCase = true)
            }
        }
    }

    val groupedByDate = remember(filteredEvents) {
        val nowCal = Calendar.getInstance()
        val todayDay = nowCal.get(Calendar.DAY_OF_YEAR)
        val todayYear = nowCal.get(Calendar.YEAR)
        val yestCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val yestDay = yestCal.get(Calendar.DAY_OF_YEAR)
        val yestYear = yestCal.get(Calendar.YEAR)

        filteredEvents.groupBy { ev ->
            val c = Calendar.getInstance().apply { timeInMillis = ev.timestampMs }
            val d = c.get(Calendar.DAY_OF_YEAR)
            val y = c.get(Calendar.YEAR)
            when {
                y == todayYear && d == todayDay -> "Today"
                y == yestYear && d == yestDay -> "Yesterday"
                else -> "Earlier"
            }
        }
    }

    val timeFmt = remember { SimpleDateFormat("hh:mm a", Locale.US) }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("pt_history_tab"),
        contentPadding = PaddingValues(top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "hist_hdr") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text("Price History Timeline", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                Text("${filteredEvents.size} recorded event(s)", style = DsType.labelSmall, color = PtPalette.TextSecondary)
            }
        }

        // Edge-to-edge filter chips
        item(key = "hist_filters") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(HistoryFilterOption.entries, key = { it.name }) { opt ->
                    FilterChip(
                        selected = selectedFilter == opt,
                        onClick = { onSelectFilter(opt) },
                        label = { Text(opt.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        if (filteredEvents.isEmpty()) {
            item(key = "hist_empty") {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    CleanEmptyState(
                        icon = Icons.Rounded.History,
                        title = "No matching history events",
                        subtitle = "Price drops, target hits, and stock changes appear here grouped by date."
                    )
                }
            }
        } else {
            val sectionOrder = listOf("Today", "Yesterday", "Earlier")
            sectionOrder.forEach { sectionLabel ->
                val list = groupedByDate[sectionLabel].orEmpty()
                if (list.isNotEmpty()) {
                    item(key = "hist_sec_$sectionLabel") {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = sectionLabel,
                                style = DsType.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = PtPalette.Cyan,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = PtPalette.Surface,
                                border = BorderStroke(1.dp, PtPalette.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    list.forEachIndexed { idx, ev ->
                                        val platform = ShoppingPlatform.fromStored(ev.platform)
                                        val prevPrice = previousPriceByPointId[ev.pointId]
                                        val diff = if (prevPrice != null) ev.price - prevPrice else 0.0
                                        val isStockEvent = ev.note.contains("stock", ignoreCase = true)

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onOpenProduct(ev.productId) }
                                                .padding(horizontal = 12.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(PtPalette.SurfaceHigh),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!ev.imageUrl.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = ev.imageUrl,
                                                        contentDescription = ev.productTitle,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Text(ev.productTitle.take(2).uppercase(), style = DsType.labelSmall, color = PtPalette.Cyan)
                                                }
                                            }
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(
                                                    text = ev.productTitle,
                                                    style = DsType.titleSmall,
                                                    color = PtPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${platform.displayName} · ${ev.note.ifBlank { "Checked" }}",
                                                    style = DsType.labelSmall,
                                                    color = when {
                                                        isStockEvent -> PtPalette.Cyan
                                                        ev.isAlertTriggered || diff < -0.5 -> PtPalette.Emerald
                                                        diff > 0.5 -> PtPalette.Rose
                                                        else -> PtPalette.TextSecondary
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (sectionLabel == "Earlier") dateFmt.format(Date(ev.timestampMs))
                                                    else timeFmt.format(Date(ev.timestampMs)),
                                                    style = DsType.monoLabel,
                                                    color = PtPalette.TextMuted
                                                )
                                            }
                                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(
                                                    text = formatInr(ev.price, ev.currencySymbol),
                                                    style = DsType.mono.copy(fontWeight = FontWeight.Bold),
                                                    color = if (diff < -0.5 || ev.isAlertTriggered) PtPalette.Emerald else PtPalette.TextPrimary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                                if (prevPrice != null && abs(diff) >= 1.0) {
                                                    val dropped = diff < 0
                                                    PtPillBadge(
                                                        text = "${formatInr(prevPrice, ev.currencySymbol)} → ${if (dropped) "▼" else "▲"}",
                                                        containerColor = if (dropped) PtPalette.EmeraldContainer else PtPalette.RoseContainer,
                                                        contentColor = if (dropped) PtPalette.Emerald else PtPalette.Rose
                                                    )
                                                } else if (isStockEvent) {
                                                    PtPillBadge("Stock", PtPalette.CyanContainer, PtPalette.Cyan)
                                                }
                                            }
                                        }
                                        if (idx < list.lastIndex) {
                                            HorizontalDivider(
                                                color = PtPalette.Divider,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(start = 66.dp, end = 12.dp)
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsTabContent(
    ui: PriceTrackerUiState,
    hasNotifPerm: Boolean,
    settings: UserSettings,
    onRequestNotifPerm: () -> Unit,
    onSetAlertsEnabled: (Boolean) -> Unit,
    onSetNotifyTarget: (Boolean) -> Unit,
    onSetNotifySignificant: (Boolean) -> Unit,
    onSetSignificantPct: (Int) -> Unit,
    onSetBackInStockAlerts: (Boolean) -> Unit,
    onSetQuietHoursEnabled: (Boolean) -> Unit,
    onSetQuietHoursRange: (Int, Int) -> Unit,
    onSetAutoWebViewFallback: (Boolean) -> Unit,
    onSetInterval: (Int) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetLiveMode: (Boolean) -> Unit,
    onExportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onImportBackup: () -> Unit,
    onTestNotification: () -> Unit,
    onOpenBatteryOpt: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("pt_settings_tab"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item(key = "set_notif_perm") {
                PtGlassCard(borderColor = PtPalette.Amber.copy(alpha = 0.5f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = PtPalette.Amber)
                        Column(Modifier.weight(1f)) {
                            Text("Notification Permission Needed", style = DsType.titleSmall, color = PtPalette.TextPrimary)
                            Text("Allow notifications to get instant price-drop and back-in-stock alerts.", style = DsType.bodySecondary, color = PtPalette.TextSecondary)
                        }
                    }
                    Button(onClick = onRequestNotifPerm, modifier = Modifier.fillMaxWidth()) {
                        Text("Allow Notifications")
                    }
                }
            }
        }

        // Alerts & Quiet Hours
        item(key = "set_alerts") {
            PtGlassCard {
                Text("Alerts & Quiet Hours", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                SettingSwitchRow(
                    title = "Price drop alerts",
                    subtitle = "Send high-priority notifications on drops",
                    checked = settings.priceAlertsEnabled,
                    onCheckedChange = onSetAlertsEnabled
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Target price reached",
                    subtitle = "Alert immediately when price hits your target",
                    checked = settings.priceNotifyOnTargetReached,
                    onCheckedChange = onSetNotifyTarget
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Back-in-Stock alerts",
                    subtitle = "Notify immediately when out-of-stock items return",
                    checked = settings.priceBackInStockAlertsEnabled,
                    onCheckedChange = onSetBackInStockAlerts
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Significant drop alerts",
                    subtitle = "Highlight sudden large discounts above threshold",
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
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Quiet Hours (${formatHour12(settings.priceQuietStartHour)} – ${formatHour12(settings.priceQuietEndHour)})",
                    subtitle = "Silence background alert notifications overnight",
                    checked = settings.priceQuietHoursEnabled,
                    onCheckedChange = onSetQuietHoursEnabled
                )
                AnimatedVisibility(visible = settings.priceQuietHoursEnabled) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(23, 7, "11 PM – 7 AM"),
                            Triple(22, 7, "10 PM – 7 AM"),
                            Triple(0, 8, "12 AM – 8 AM")
                        ).forEach { (start, end, label) ->
                            FilterChip(
                                selected = settings.priceQuietStartHour == start && settings.priceQuietEndHour == end,
                                onClick = { onSetQuietHoursRange(start, end) },
                                label = { Text(label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onTestNotification,
                    modifier = Modifier.fillMaxWidth().testTag("pt_test_notif_btn")
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send Test Notification", maxLines = 1, softWrap = false)
                }
            }
        }

        // Extraction Engine & Background Schedule
        item(key = "set_schedule") {
            PtGlassCard {
                Text("Monitoring & Extraction Engine", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                SettingSwitchRow(
                    title = "Auto-Use WebView Fallback",
                    subtitle = "Render JS-only pages (Flipkart, Myntra, Croma, Reliance) safely with a 7s timeout when direct HTTP fails",
                    checked = settings.priceAutoWebViewFallback,
                    onCheckedChange = onSetAutoWebViewFallback
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                Text("Background check interval (WorkManager)", style = DsType.labelSmall, color = PtPalette.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15 to "15 min", 30 to "30 min", 60 to "1 hour", 360 to "6 hours").forEach { (minVal, label) ->
                        FilterChip(
                            selected = settings.priceCheckIntervalMinutes == minVal,
                            onClick = { onSetInterval(minVal) },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Wi-Fi only checks",
                    subtitle = "Run background price checks only on unmetered Wi-Fi",
                    checked = settings.priceWifiOnly,
                    onCheckedChange = onSetWifiOnly
                )
                HorizontalDivider(color = PtPalette.Divider, thickness = 0.5.dp)
                SettingSwitchRow(
                    title = "Live Mode (Every 1 min · FGS)",
                    subtitle = "Foreground monitor for your top 5 active products. Uses more battery.",
                    checked = settings.priceLiveModeEnabled,
                    onCheckedChange = onSetLiveMode
                )
            }
        }

        // Backup & Export Watchlist
        item(key = "set_backup") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Backup, contentDescription = null, tint = PtPalette.Cyan, modifier = Modifier.size(18.dp))
                    Text("Backup & Export Watchlist", style = DsType.sectionTitle, color = PtPalette.TextPrimary)
                }
                Text(
                    "Export your tracked products as JSON (full backup) or CSV (spreadsheet), or restore a saved backup.",
                    style = DsType.bodySecondary,
                    color = PtPalette.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onExportJson,
                        modifier = Modifier.weight(1f).testTag("pt_export_json_btn")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Export JSON", maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onExportCsv,
                        modifier = Modifier.weight(1f).testTag("pt_export_csv_btn")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Export CSV", maxLines = 1, softWrap = false)
                    }
                }
                OutlinedButton(
                    onClick = onImportBackup,
                    modifier = Modifier.fillMaxWidth().testTag("pt_import_json_btn")
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import Backup (JSON)", maxLines = 1, softWrap = false)
                }
            }
        }

        // Battery Optimization Reliability
        item(key = "set_battery") {
            PtGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = PtPalette.Emerald)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (ui.isIgnoringBatteryOptimizations) "Battery Optimization: Unrestricted"
                            else "Background Check Reliability",
                            style = DsType.titleSmall,
                            color = PtPalette.TextPrimary
                        )
                        Text(
                            "Allow unrestricted battery usage on Xiaomi, Realme, Vivo, Oppo, OnePlus, or Samsung devices for reliable price alerts.",
                            style = DsType.bodySecondary,
                            color = PtPalette.TextSecondary
                        )
                    }
                }
                OutlinedButton(onClick = onOpenBatteryOpt, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Battery Optimization Settings", maxLines = 1, softWrap = false)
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = DsType.body.copy(fontWeight = FontWeight.Medium), color = PtPalette.TextPrimary)
            Text(subtitle, style = DsType.labelSmall, color = PtPalette.TextSecondary)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatHour12(hour24: Int): String {
    val h = hour24.coerceIn(0, 23)
    return when {
        h == 0 -> "12 AM"
        h < 12 -> "$h AM"
        h == 12 -> "12 PM"
        else -> "${h - 12} PM"
    }
}
