package com.example.feature.tools.pricetracker

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.PriceHistoryEventRow
import com.example.data.local.PricePointEntity
import com.example.data.local.PriceTrackerDao
import com.example.data.local.TrackedProductEntity
import com.example.data.local.UserSettings
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlin.math.abs

enum class PriceTrackerTab(val label: String) {
    DASHBOARD("Dashboard"),
    DEALS("Deals"),
    WATCHLIST("Watchlist"),
    HISTORY("History"),
    SETTINGS("Settings")
}

enum class WatchlistSortOption(val label: String) {
    BIGGEST_DROP("Biggest Drop"),
    CLOSEST_TARGET("Closest to Target"),
    LOWEST_PRICE("Lowest Price"),
    RECENTLY_UPDATED("Recently Updated")
}

enum class HistoryFilterOption(val label: String) {
    ALL("All"),
    DROPS_ONLY("Drops Only"),
    TARGET_HIT("Target Hit"),
    BACK_IN_STOCK("Back in Stock")
}

data class PriceTrackerUiState(
    val selectedTab: PriceTrackerTab = PriceTrackerTab.DASHBOARD,
    val selectedProductId: String? = null,
    val showAddProductScreen: Boolean = false,
    val selectedRange: PriceHistoryRange = PriceHistoryRange.MONTHLY,
    val selectedPlatformFilter: ShoppingPlatform? = null,
    val searchQuery: String = "",
    val watchlistSort: WatchlistSortOption = WatchlistSortOption.BIGGEST_DROP,
    val historyFilter: HistoryFilterOption = HistoryFilterOption.ALL,
    val historyAlertsOnly: Boolean = false,
    val addInputUrl: String = "",
    val isPreviewLoading: Boolean = false,
    val previewMeta: ExtractedProductMetadata? = null,
    val previewError: String? = null,
    val isRefreshingAll: Boolean = false,
    val bulkRefreshDone: Int = 0,
    val bulkRefreshTotal: Int = 0,
    val refreshingProductId: String? = null,
    val bannerMessage: String? = null,
    val isIgnoringBatteryOptimizations: Boolean = true,
    val dealsSearchQuery: String = "",
    val dealsSelectedStore: ShoppingPlatform? = null,
    val isSearchingDeals: Boolean = false,
    val liveDeals: List<StoreDealResult> = emptyList(),
    val dealsError: String? = null,
    val compareQuery: String = "",
    val isComparing: Boolean = false,
    val compareItems: List<CrossStoreCompareItem> = emptyList(),
    val fetchProgressText: String = "",
    val fetchLogs: List<PriceFetchLogEntry> = emptyList(),
    val sharedHintTitle: String = "",
    val sharedHintPriceText: String = "",
    val fetchFailed: Boolean = false,
    val inputSessionSeq: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PriceTrackerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val dao: PriceTrackerDao,
    private val prefs: PreferencesRepository
) : ViewModel() {

    private val router = PriceProviderRouter(appContext)
    private val notifier = PriceAlertNotificationManager(appContext)

    private val _ui = MutableStateFlow(PriceTrackerUiState())
    val ui: StateFlow<PriceTrackerUiState> = _ui.asStateFlow()

    val settings: StateFlow<UserSettings> = prefs.settingsFlow
        .catch { emit(UserSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val products: StateFlow<List<TrackedProductEntity>> = dao.observeProducts()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allPricePointsByProduct: StateFlow<Map<String, List<PricePointEntity>>> = dao.observeAllPricePoints()
        .map { all -> all.groupBy { it.productId } }
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val productExtras: StateFlow<Map<String, ProductExtraConfig>> = PriceProductExtrasStore.configs

    val recentHistoryEvents: StateFlow<List<PriceHistoryEventRow>> = dao.observeRecentPriceEvents(250)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val selectedIdFlow = MutableStateFlow<String?>(null)

    val selectedProduct: StateFlow<TrackedProductEntity?> = selectedIdFlow
        .flatMapLatest { id -> if (id == null) flowOf(null) else dao.observeProduct(id) }
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val selectedProductPoints: StateFlow<List<PricePointEntity>> = selectedIdFlow
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observePricePoints(id) }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { PriceProductExtrasStore.ensureLoaded(appContext) }
            runCatching { notifier.ensureChannels() }
            runCatching { refreshBatteryOptStatus() }
            runCatching {
                val s = prefs.settingsFlow.first()
                PriceTrackerWorker.schedulePeriodic(appContext, s.priceCheckIntervalMinutes, s.priceWifiOnly)
            }
        }
    }

    fun refreshBatteryOptStatus() {
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoring = pm?.isIgnoringBatteryOptimizations(appContext.packageName) ?: true
        _ui.update { it.copy(isIgnoringBatteryOptimizations = ignoring) }
    }

    fun selectTab(tab: PriceTrackerTab) {
        _ui.update {
            it.copy(
                selectedTab = tab,
                selectedProductId = null,
                showAddProductScreen = false
            )
        }
    }

    private var previewJob: kotlinx.coroutines.Job? = null
    private var autoFetchDebounceJob: kotlinx.coroutines.Job? = null
    private var lastAutoFetchedUrl: String = ""

    fun openAddProduct(
        prefillUrl: String = "",
        rawSharedText: String = prefillUrl,
        autoExtract: Boolean = false
    ) {
        autoFetchDebounceJob?.cancel()
        autoFetchDebounceJob = null
        previewJob?.cancel()
        previewJob = null
        val combinedRaw = rawSharedText.ifBlank { prefillUrl }
        val hint = SharedProductTextParser.parseSharedText(combinedRaw)
        val resolvedInput = hint?.url ?: prefillUrl
        val priceText = hint?.price?.let { formatEditablePrice(it) }.orEmpty()
        lastAutoFetchedUrl = if (autoExtract) resolvedInput else ""
        _ui.update {
            it.copy(
                showAddProductScreen = true,
                selectedProductId = null,
                addInputUrl = resolvedInput,
                isPreviewLoading = false,
                previewMeta = null,
                previewError = null,
                fetchProgressText = "",
                fetchLogs = emptyList(),
                sharedHintTitle = hint?.title.orEmpty(),
                sharedHintPriceText = priceText,
                fetchFailed = false,
                inputSessionSeq = it.inputSessionSeq + 1
            )
        }
        if (autoExtract && resolvedInput.isNotBlank()) {
            previewProductUrl(combinedRaw.ifBlank { resolvedInput })
        }
    }

    fun closeAddProduct() {
        autoFetchDebounceJob?.cancel()
        autoFetchDebounceJob = null
        previewJob?.cancel()
        previewJob = null
        lastAutoFetchedUrl = ""
        _ui.update {
            it.copy(
                showAddProductScreen = false,
                isPreviewLoading = false,
                previewMeta = null,
                previewError = null,
                fetchProgressText = "",
                fetchLogs = emptyList(),
                sharedHintTitle = "",
                sharedHintPriceText = "",
                fetchFailed = false
            )
        }
    }

    fun cancelPreview() {
        autoFetchDebounceJob?.cancel()
        autoFetchDebounceJob = null
        previewJob?.cancel()
        previewJob = null
        _ui.update {
            it.copy(
                isPreviewLoading = false,
                fetchProgressText = "",
                previewError = null
            )
        }
    }

    fun updateAddInputUrl(value: String) {
        if (value.isBlank()) {
            autoFetchDebounceJob?.cancel()
            autoFetchDebounceJob = null
            previewJob?.cancel()
            previewJob = null
            lastAutoFetchedUrl = ""
            _ui.update {
                it.copy(
                    addInputUrl = "",
                    isPreviewLoading = false,
                    previewMeta = null,
                    previewError = null,
                    fetchProgressText = "",
                    fetchLogs = emptyList(),
                    sharedHintTitle = "",
                    sharedHintPriceText = "",
                    fetchFailed = false,
                    inputSessionSeq = it.inputSessionSeq + 1
                )
            }
            return
        }
        val hint = SharedProductTextParser.parseSharedText(value)
        val extractedUrl = hint?.url
        val isNewUrl = !extractedUrl.isNullOrBlank() && extractedUrl != lastAutoFetchedUrl
        _ui.update {
            it.copy(
                addInputUrl = value,
                previewError = null,
                fetchFailed = false,
                sharedHintTitle = hint?.title?.ifBlank { null } ?: if (isNewUrl) "" else it.sharedHintTitle,
                sharedHintPriceText = hint?.price?.let { p -> formatEditablePrice(p) } ?: if (isNewUrl) "" else it.sharedHintPriceText,
                inputSessionSeq = if (isNewUrl) it.inputSessionSeq + 1 else it.inputSessionSeq
            )
        }
        // Automatically resolve & fetch whenever a new valid product link is pasted/typed
        if (isNewUrl && extractedUrl != null &&
            (extractedUrl.startsWith("https://", true) || extractedUrl.startsWith("http://", true))
        ) {
            autoFetchDebounceJob?.cancel()
            autoFetchDebounceJob = viewModelScope.launch {
                delay(350L)
                previewProductUrl(value)
            }
        }
    }

    private fun formatEditablePrice(price: Double): String {
        return if (price % 1.0 == 0.0) price.toInt().toString() else String.format(Locale.US, "%.2f", price)
    }

    fun openProduct(productId: String?) {
        selectedIdFlow.value = productId
        _ui.update {
            it.copy(
                selectedProductId = productId,
                showAddProductScreen = false
            )
        }
    }

    fun setHistoryRange(range: PriceHistoryRange) {
        _ui.update { it.copy(selectedRange = range) }
    }

    fun setPlatformFilter(platform: ShoppingPlatform?) {
        _ui.update { it.copy(selectedPlatformFilter = platform) }
    }

    fun updateSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
    }

    fun setWatchlistSort(sort: WatchlistSortOption) {
        _ui.update { it.copy(watchlistSort = sort) }
    }

    fun setHistoryFilter(filter: HistoryFilterOption) {
        _ui.update {
            it.copy(
                historyFilter = filter,
                historyAlertsOnly = filter != HistoryFilterOption.ALL
            )
        }
    }

    fun toggleHistoryAlertsOnly() {
        _ui.update {
            val next = !it.historyAlertsOnly
            it.copy(
                historyAlertsOnly = next,
                historyFilter = if (next) HistoryFilterOption.DROPS_ONLY else HistoryFilterOption.ALL
            )
        }
    }

    fun clearBanner() {
        _ui.update { it.copy(bannerMessage = null) }
    }

    fun postBanner(msg: String) {
        _ui.update { it.copy(bannerMessage = msg) }
    }

    fun updateDealsSearchQuery(query: String) {
        _ui.update { it.copy(dealsSearchQuery = query, dealsError = null) }
    }

    fun setDealsStoreFilter(store: ShoppingPlatform?) {
        _ui.update { it.copy(dealsSelectedStore = store) }
    }

    fun searchLiveDeals(explicitQuery: String? = null) {
        val query = (explicitQuery ?: _ui.value.dealsSearchQuery).trim()
        if (query.isBlank()) {
            _ui.update { it.copy(dealsError = "Enter a product name to search live store deals.") }
            return
        }
        val stores = _ui.value.dealsSelectedStore?.let { listOf(it) }
            ?: listOf(ShoppingPlatform.AMAZON, ShoppingPlatform.FLIPKART, ShoppingPlatform.CROMA)
        viewModelScope.launch {
            _ui.update { it.copy(dealsSearchQuery = query, isSearchingDeals = true, dealsError = null) }
            val results = router.searchLiveDeals(query, stores)
            _ui.update {
                it.copy(
                    isSearchingDeals = false,
                    liveDeals = results,
                    dealsError = if (results.isEmpty()) "No direct HTML listings returned. Tap Compare Across Stores or open the store browser." else null
                )
            }
        }
    }

    /**
     * Side-by-side Cross-Store Compare across Amazon, Flipkart, Croma, Reliance Digital, Tata CLiQ, and Myntra.
     */
    fun compareAcrossStores(query: String, switchToDealsTab: Boolean = false) {
        val clean = query.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _ui.update {
                it.copy(
                    compareQuery = clean,
                    dealsSearchQuery = clean,
                    isComparing = true,
                    selectedTab = if (switchToDealsTab) PriceTrackerTab.DEALS else it.selectedTab,
                    selectedProductId = if (switchToDealsTab) null else it.selectedProductId,
                    showAddProductScreen = false
                )
            }
            val items = router.compareAcrossStores(clean, ShoppingPlatform.compareStores)
            _ui.update {
                it.copy(
                    isComparing = false,
                    compareItems = items
                )
            }
        }
    }

    fun quickTrackDeal(deal: StoreDealResult) {
        viewModelScope.launch {
            val existingList = dao.getProducts()
            val canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(deal.url, deal.platform)
            val canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(canonicalUrl, deal.platform)
            val duplicate = findDuplicateProduct(existingList, canonicalUrl, canonicalKey)
            if (duplicate != null) {
                openProduct(duplicate.id)
                _ui.update { it.copy(bannerMessage = "Already tracked — opened existing item") }
                return@launch
            }
            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val entity = TrackedProductEntity(
                id = id,
                url = canonicalUrl,
                resolvedUrl = canonicalUrl,
                platform = deal.platform.name,
                title = deal.title,
                imageUrl = deal.imageUrl,
                currencySymbol = deal.currencySymbol,
                currentPrice = deal.currentPrice,
                originalPrice = deal.originalPrice,
                lowestPrice = deal.currentPrice,
                highestPrice = deal.currentPrice,
                alertMode = PriceAlertMode.ANY_DROP.name,
                lastCheckedMs = now,
                statusMessage = if (deal.currentPrice != null) "Tracked from Deals" else "Queued for live check",
                inStock = true,
                createdAtMs = now,
                isWatchlisted = true
            )
            dao.upsertProduct(entity)
            PriceProductExtrasStore.save(
                appContext,
                id,
                ProductExtraConfig(
                    backInStockAlert = true,
                    priceIncreaseAlert = false,
                    confidenceLabel = if (deal.currentPrice != null) "Verified" else "Estimated",
                    canonicalKey = canonicalKey
                )
            )
            if (deal.currentPrice != null) {
                dao.insertPricePoint(
                    PricePointEntity(
                        productId = id,
                        price = deal.currentPrice,
                        timestampMs = now,
                        source = "deals_search",
                        note = "Tracked from store deals"
                    )
                )
            }
            _ui.update { it.copy(bannerMessage = "Added '${deal.title.take(36)}' to Watchlist") }
            refreshProduct(entity)
        }
    }

    fun previewProductUrl(rawInput: String) {
        val hint = SharedProductTextParser.parseSharedText(rawInput)
        val url = hint?.url ?: PriceParsingAndAlertRules.extractFirstUrl(rawInput)
        if (url == null) {
            _ui.update {
                it.copy(
                    isPreviewLoading = false,
                    fetchProgressText = "",
                    previewError = "Paste a valid Indian shopping link (Amazon, Flipkart, Myntra, Croma, Reliance, Tata CLiQ, Ajio, Meesho, JioMart)."
                )
            }
            return
        }
        autoFetchDebounceJob?.cancel()
        autoFetchDebounceJob = null
        previewJob?.cancel()
        lastAutoFetchedUrl = url
        val previousHintTitle = _ui.value.sharedHintTitle
        val previousHintPrice = _ui.value.sharedHintPriceText
        val effectiveHintTitle = hint?.title?.ifBlank { null } ?: previousHintTitle
        val effectiveHintPrice = hint?.price?.let { p -> formatEditablePrice(p) } ?: previousHintPrice
        previewJob = viewModelScope.launch {
            _ui.update {
                it.copy(
                    addInputUrl = url,
                    isPreviewLoading = true,
                    previewMeta = null,
                    previewError = null,
                    fetchFailed = false,
                    fetchProgressText = "Resolving link",
                    fetchLogs = emptyList(),
                    sharedHintTitle = effectiveHintTitle,
                    sharedHintPriceText = effectiveHintPrice
                )
            }
            try {
                val meta = kotlinx.coroutines.withTimeoutOrNull(22_000L) {
                    router.resolveAndFetch(
                        rawInput = rawInput,
                        allowWebViewFallback = settings.value.priceAutoWebViewFallback,
                        forceRefresh = true,
                        onProgress = { step ->
                            _ui.update { prev -> prev.copy(fetchProgressText = step) }
                        }
                    )
                }
                val finalMeta = meta ?: ExtractedProductMetadata(
                    resolvedUrl = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(url),
                    canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(url)),
                    canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(url)),
                    platform = PriceParsingAndAlertRules.detectPlatform(url),
                    title = effectiveHintTitle.ifBlank {
                        GenericHtmlPriceProvider.fallbackTitleFromUrl(url, PriceParsingAndAlertRules.detectPlatform(url))
                    },
                    price = hint?.price ?: PriceParsingAndAlertRules.parsePriceText(effectiveHintPrice),
                    source = "timeout",
                    statusMessage = PriceProviderRouter.FAILURE_USER_MESSAGE,
                    confidenceLabel = "Estimated",
                    fetchLogs = listOf(
                        PriceFetchLogEntry("Timeout", SharedProductTextParser.hostOf(url), null, "Exceeded fetch timeout")
                    ),
                    fetchFailed = (hint?.price ?: PriceParsingAndAlertRules.parsePriceText(effectiveHintPrice)) == null
                )
                val failed = finalMeta.fetchFailed || finalMeta.price == null
                _ui.update {
                    it.copy(
                        isPreviewLoading = false,
                        previewMeta = finalMeta,
                        fetchLogs = finalMeta.fetchLogs,
                        fetchFailed = failed,
                        fetchProgressText = if (!failed) "Found title and price" else "",
                        previewError = if (failed) PriceProviderRouter.FAILURE_USER_MESSAGE else null
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                val fallbackPrice = hint?.price ?: PriceParsingAndAlertRules.parsePriceText(effectiveHintPrice)
                _ui.update {
                    it.copy(
                        isPreviewLoading = false,
                        fetchProgressText = "",
                        fetchFailed = fallbackPrice == null,
                        fetchLogs = listOf(
                            PriceFetchLogEntry(
                                step = "Error",
                                host = SharedProductTextParser.hostOf(url),
                                detail = (t.javaClass.simpleName + ": " + (t.message ?: "")).take(80)
                            )
                        ),
                        previewError = if (fallbackPrice == null) PriceProviderRouter.FAILURE_USER_MESSAGE else null
                    )
                }
            } finally {
                _ui.update { prev ->
                    if (prev.isPreviewLoading) prev.copy(isPreviewLoading = false, fetchProgressText = "")
                    else prev
                }
            }
        }
    }

    fun buildStoreSearchUrl(query: String, platform: ShoppingPlatform): String =
        router.buildStoreSearchUrl(query, platform)

    fun saveProductFromAddFlow(
        rawUrl: String,
        titleOverride: String,
        manualPriceText: String,
        targetPriceText: String,
        alertMode: PriceAlertMode,
        significantDropPct: Int,
        addToWatchlist: Boolean,
        backInStockAlert: Boolean = true,
        priceIncreaseAlert: Boolean = false,
        notes: String,
        customCssSelector: String = "",
        watchTextEnabled: Boolean = false,
        watchTextContains: String = "",
        lastObservedText: String = "",
        smartVerifyGuard: Boolean = true,
        customCheckMinutes: Int = 0,
        skipRefetch: Boolean = false
    ) {
        val url = PriceParsingAndAlertRules.extractFirstUrl(rawUrl)
        if (url == null) {
            _ui.update { it.copy(previewError = "Paste a valid product URL first.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isPreviewLoading = !skipRefetch, previewError = null) }
            val meta = if (skipRefetch) {
                _ui.value.previewMeta
            } else {
                _ui.value.previewMeta?.takeIf {
                    it.resolvedUrl == url || it.canonicalUrl == url || _ui.value.addInputUrl.trim() == rawUrl.trim()
                } ?: kotlinx.coroutines.withTimeoutOrNull(20_000L) {
                    router.resolveAndFetch(
                        rawInput = rawUrl,
                        allowWebViewFallback = settings.value.priceAutoWebViewFallback,
                        forceRefresh = true
                    )
                }
            }

            val platform = meta?.platform ?: PriceParsingAndAlertRules.detectPlatform(url)
            val canonicalUrl = meta?.canonicalUrl?.ifBlank { null }
                ?: PriceParsingAndAlertRules.normalizeCanonicalUrl(meta?.resolvedUrl ?: url, platform)
            val canonicalKey = meta?.canonicalKey?.ifBlank { null }
                ?: PriceParsingAndAlertRules.extractCanonicalProductKey(canonicalUrl, platform)

            val manualPrice = PriceParsingAndAlertRules.parsePriceText(manualPriceText)
            val currentPrice = manualPrice ?: meta?.price
            val targetPrice = PriceParsingAndAlertRules.parsePriceText(targetPriceText)
            val resolvedTitle = titleOverride.trim()
                .ifBlank { meta?.title.orEmpty() }
                .ifBlank { GenericHtmlPriceProvider.fallbackTitleFromUrl(canonicalUrl, platform) }

            val now = System.currentTimeMillis()
            val existingList = dao.getProducts()
            val duplicate = findDuplicateProduct(existingList, canonicalUrl, canonicalKey)

            if (duplicate != null) {
                val updated = duplicate.copy(
                    resolvedUrl = canonicalUrl,
                    title = resolvedTitle,
                    imageUrl = meta?.imageUrl ?: duplicate.imageUrl,
                    currentPrice = currentPrice ?: duplicate.currentPrice,
                    originalPrice = meta?.originalPrice ?: duplicate.originalPrice,
                    lowestPrice = listOfNotNull(duplicate.lowestPrice, currentPrice).minOrNull(),
                    highestPrice = listOfNotNull(duplicate.highestPrice, currentPrice).maxOrNull(),
                    targetPrice = targetPrice ?: duplicate.targetPrice,
                    alertMode = alertMode.name,
                    significantDropPct = significantDropPct.coerceIn(3, 50),
                    isWatchlisted = duplicate.isWatchlisted || addToWatchlist,
                    notes = notes.trim().ifBlank { duplicate.notes },
                    lastCheckedMs = now,
                    statusMessage = "Already tracked — updated with latest details"
                )
                dao.upsertProduct(updated)
                PriceProductExtrasStore.save(
                    appContext,
                    duplicate.id,
                    ProductExtraConfig(
                        backInStockAlert = backInStockAlert,
                        priceIncreaseAlert = priceIncreaseAlert,
                        confidenceLabel = if (manualPrice != null) "Verified" else (meta?.confidenceLabel ?: "Verified"),
                        canonicalKey = canonicalKey,
                        customCssSelector = customCssSelector.trim(),
                        watchTextEnabled = watchTextEnabled,
                        watchTextContains = watchTextContains.trim(),
                        lastObservedText = lastObservedText.trim(),
                        smartVerifyGuard = smartVerifyGuard,
                        customCheckMinutes = customCheckMinutes
                    )
                )
                if (currentPrice != null) {
                    dao.insertPricePoint(
                        PricePointEntity(
                            productId = duplicate.id,
                            price = currentPrice,
                            timestampMs = now,
                            source = if (manualPrice != null) "manual" else (meta?.source ?: "http"),
                            note = "Updated existing item"
                        )
                    )
                }
                WidgetRefreshWorker.triggerImmediate(appContext)
                _ui.update {
                    it.copy(
                        isPreviewLoading = false,
                        showAddProductScreen = false,
                        addInputUrl = "",
                        previewMeta = null,
                        previewError = null,
                        bannerMessage = "Already tracked — updated '${resolvedTitle.take(36)}'"
                    )
                }
                openProduct(duplicate.id)
                return@launch
            }

            val id = UUID.randomUUID().toString()
            val entity = TrackedProductEntity(
                id = id,
                url = canonicalUrl,
                resolvedUrl = canonicalUrl,
                platform = platform.name,
                title = resolvedTitle,
                imageUrl = meta?.imageUrl,
                currencySymbol = meta?.currencySymbol ?: "₹",
                currentPrice = currentPrice,
                originalPrice = meta?.originalPrice,
                lowestPrice = currentPrice,
                highestPrice = currentPrice,
                targetPrice = targetPrice,
                alertMode = alertMode.name,
                lastCheckedMs = now,
                statusMessage = if (currentPrice != null) (meta?.statusMessage ?: "Tracking active") else "Added · tap Verify in Browser",
                inStock = meta?.inStock ?: true,
                createdAtMs = now,
                isWatchlisted = addToWatchlist,
                isPaused = false,
                alertEnabled = true,
                significantDropPct = significantDropPct.coerceIn(3, 50),
                detailsText = meta?.detailsText.orEmpty(),
                notes = notes.trim(),
                offersJson = PriceDiscountEngine.toJson(meta?.offers.orEmpty())
            )
            dao.upsertProduct(entity)
            PriceProductExtrasStore.save(
                appContext,
                id,
                ProductExtraConfig(
                    backInStockAlert = backInStockAlert,
                    priceIncreaseAlert = priceIncreaseAlert,
                    confidenceLabel = if (manualPrice != null) "Verified" else (meta?.confidenceLabel ?: "Estimated"),
                    canonicalKey = canonicalKey,
                    customCssSelector = customCssSelector.trim(),
                    watchTextEnabled = watchTextEnabled,
                    watchTextContains = watchTextContains.trim(),
                    lastObservedText = lastObservedText.trim(),
                    smartVerifyGuard = smartVerifyGuard,
                    customCheckMinutes = customCheckMinutes
                )
            )
            if (currentPrice != null) {
                dao.insertPricePoint(
                    PricePointEntity(
                        productId = id,
                        price = currentPrice,
                        timestampMs = now,
                        source = if (manualPrice != null) "manual" else (meta?.source ?: "http"),
                        note = "Started tracking"
                    )
                )
            }
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update {
                it.copy(
                    isPreviewLoading = false,
                    showAddProductScreen = false,
                    addInputUrl = "",
                    previewMeta = null,
                    previewError = null,
                    bannerMessage = "Tracking '${resolvedTitle.take(38)}'"
                )
            }
            openProduct(id)
        }
    }

    private fun findDuplicateProduct(
        existing: List<TrackedProductEntity>,
        canonicalUrl: String,
        canonicalKey: String
    ): TrackedProductEntity? {
        return existing.firstOrNull { item ->
            val itemPlatform = ShoppingPlatform.fromStored(item.platform)
            val itemCanonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(item.resolvedUrl.ifBlank { item.url }, itemPlatform)
            val itemKey = PriceProductExtrasStore.get(appContext, item.id).canonicalKey.ifBlank {
                PriceParsingAndAlertRules.extractCanonicalProductKey(itemCanonicalUrl, itemPlatform)
            }
            itemKey.equals(canonicalKey, ignoreCase = true) ||
                itemCanonicalUrl.equals(canonicalUrl, ignoreCase = true)
        }
    }

    /**
     * Applies a verified live price captured from the interactive "Verify in In-App Browser" WebView modal.
     */
    fun applyManualBrowserCapture(
        productId: String,
        capturedTitle: String?,
        capturedPrice: Double,
        capturedMrp: Double?,
        capturedInStock: Boolean,
        customCssSelector: String = "",
        observedText: String = ""
    ) {
        viewModelScope.launch {
            val product = dao.getProduct(productId) ?: return@launch
            val now = System.currentTimeMillis()
            val oldPrice = product.currentPrice
            val priceChanged = oldPrice == null || abs(oldPrice - capturedPrice) >= 0.5
            val updated = product.copy(
                title = capturedTitle?.takeIf { it.length >= 4 } ?: product.title,
                previousPrice = if (priceChanged) oldPrice else product.previousPrice,
                currentPrice = capturedPrice,
                originalPrice = capturedMrp?.takeIf { it > capturedPrice } ?: product.originalPrice,
                lowestPrice = listOfNotNull(product.lowestPrice, capturedPrice).minOrNull(),
                highestPrice = listOfNotNull(product.highestPrice, capturedPrice).maxOrNull(),
                inStock = capturedInStock,
                lastCheckedMs = now,
                consecutiveFailures = 0,
                nextRetryAfterMs = 0L,
                statusMessage = if (customCssSelector.isNotBlank()) "Element pinned & verified" else "Verified in In-App Browser"
            )
            dao.upsertProduct(updated)
            PriceProductExtrasStore.update(appContext, productId) { cur ->
                cur.copy(
                    confidenceLabel = "Verified",
                    pendingVerifyPrice = null,
                    customCssSelector = customCssSelector.trim().ifBlank { cur.customCssSelector },
                    lastObservedText = observedText.trim().ifBlank { cur.lastObservedText }
                )
            }
            dao.insertPricePoint(
                PricePointEntity(
                    productId = productId,
                    price = capturedPrice,
                    timestampMs = now,
                    source = "browser_verified",
                    note = "Verified via In-App Browser"
                )
            )
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update { it.copy(bannerMessage = "Verified live price: ₹${capturedPrice.toInt()}") }
        }
    }

    fun updateProduct(
        product: TrackedProductEntity,
        title: String,
        targetPriceText: String,
        alertMode: PriceAlertMode,
        significantDropPct: Int,
        alertEnabled: Boolean,
        isWatchlisted: Boolean,
        isPaused: Boolean,
        notes: String,
        backInStockAlert: Boolean? = null,
        priceIncreaseAlert: Boolean? = null,
        customCssSelector: String? = null,
        watchTextEnabled: Boolean? = null,
        watchTextContains: String? = null,
        smartVerifyGuard: Boolean? = null,
        customCheckMinutes: Int? = null
    ) {
        viewModelScope.launch {
            val target = PriceParsingAndAlertRules.parsePriceText(targetPriceText)
            dao.upsertProduct(
                product.copy(
                    title = title.trim().ifBlank { product.title },
                    targetPrice = target,
                    alertMode = alertMode.name,
                    significantDropPct = significantDropPct.coerceIn(3, 50),
                    alertEnabled = alertEnabled,
                    isWatchlisted = isWatchlisted,
                    isPaused = isPaused,
                    notes = notes.trim()
                )
            )
            if (
                backInStockAlert != null ||
                priceIncreaseAlert != null ||
                customCssSelector != null ||
                watchTextEnabled != null ||
                watchTextContains != null ||
                smartVerifyGuard != null ||
                customCheckMinutes != null
            ) {
                PriceProductExtrasStore.update(appContext, product.id) { cur ->
                    cur.copy(
                        backInStockAlert = backInStockAlert ?: cur.backInStockAlert,
                        priceIncreaseAlert = priceIncreaseAlert ?: cur.priceIncreaseAlert,
                        customCssSelector = customCssSelector?.trim() ?: cur.customCssSelector,
                        watchTextEnabled = watchTextEnabled ?: cur.watchTextEnabled,
                        watchTextContains = watchTextContains?.trim() ?: cur.watchTextContains,
                        smartVerifyGuard = smartVerifyGuard ?: cur.smartVerifyGuard,
                        customCheckMinutes = customCheckMinutes ?: cur.customCheckMinutes
                    )
                }
            }
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update { it.copy(bannerMessage = "Updated '${title.trim().ifBlank { product.title }.take(34)}'") }
        }
    }

    fun updateProductExtraAlerts(productId: String, backInStock: Boolean? = null, priceIncrease: Boolean? = null) {
        PriceProductExtrasStore.update(appContext, productId) { cur ->
            cur.copy(
                backInStockAlert = backInStock ?: cur.backInStockAlert,
                priceIncreaseAlert = priceIncrease ?: cur.priceIncreaseAlert
            )
        }
    }

    fun toggleWatchlist(product: TrackedProductEntity) {
        viewModelScope.launch {
            val next = !product.isWatchlisted
            dao.setWatchlisted(product.id, next)
            _ui.update {
                it.copy(
                    bannerMessage = if (next) "Pinned to Watchlist" else "Removed from Watchlist"
                )
            }
        }
    }

    fun togglePaused(product: TrackedProductEntity) {
        viewModelScope.launch {
            val next = !product.isPaused
            dao.setPaused(product.id, next)
            _ui.update {
                it.copy(bannerMessage = if (next) "Tracking paused" else "Tracking resumed")
            }
        }
    }

    fun toggleProductAlertEnabled(product: TrackedProductEntity) {
        viewModelScope.launch {
            dao.setAlertEnabled(product.id, !product.alertEnabled)
        }
    }

    fun deleteProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            dao.deleteProduct(product.id)
            PriceProductExtrasStore.remove(appContext, product.id)
            if (selectedIdFlow.value == product.id) {
                selectedIdFlow.value = null
                _ui.update { it.copy(selectedProductId = null) }
            }
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update { it.copy(bannerMessage = "Removed '${product.title.take(36)}'") }
        }
    }

    fun refreshProduct(product: TrackedProductEntity) {
        if (settings.value.offlineModeEnabled) {
            _ui.update { it.copy(bannerMessage = "Offline Mode is enabled. Disable it to check live prices.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(refreshingProductId = product.id) }
            val s = settings.value
            val updated = PriceTrackerWorker.refreshSingleProduct(
                context = appContext,
                dao = dao,
                router = router,
                notifier = notifier,
                product = product,
                alertsEnabled = s.priceAlertsEnabled,
                notifyOnTarget = s.priceNotifyOnTargetReached,
                notifyOnSignificant = s.priceNotifyOnSignificantDrop,
                globalSignificantPct = s.priceSignificantDropPct,
                backInStockAlertsEnabled = s.priceBackInStockAlertsEnabled,
                quietHoursEnabled = s.priceQuietHoursEnabled,
                quietStartHour = s.priceQuietStartHour,
                quietEndHour = s.priceQuietEndHour,
                allowWebViewFallback = s.priceAutoWebViewFallback,
                forceRefresh = true
            )
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update {
                it.copy(
                    refreshingProductId = null,
                    bannerMessage = updated.currentPrice?.let { p ->
                        "${updated.title.take(28)}: ${updated.currencySymbol}${p.toInt()} (${updated.statusMessage})"
                    } ?: updated.statusMessage
                )
            }
        }
    }

    fun refreshAllProducts(onlyWatchlist: Boolean = false) {
        if (settings.value.offlineModeEnabled) {
            _ui.update { it.copy(bannerMessage = "Offline Mode is enabled. Disable it to check live prices.") }
            return
        }
        if (_ui.value.isRefreshingAll) return
        viewModelScope.launch {
            val all = dao.getProducts().filterNot { it.isPaused }
            val list = if (onlyWatchlist) all.filter { it.isWatchlisted } else all
            if (list.isEmpty()) {
                _ui.update { it.copy(bannerMessage = "No active products to check.") }
                return@launch
            }
            _ui.update {
                it.copy(
                    isRefreshingAll = true,
                    bulkRefreshDone = 0,
                    bulkRefreshTotal = list.size
                )
            }
            val s = settings.value
            var updatedCount = 0
            list.forEachIndexed { idx, p ->
                val res = PriceTrackerWorker.refreshSingleProduct(
                    context = appContext,
                    dao = dao,
                    router = router,
                    notifier = notifier,
                    product = p,
                    alertsEnabled = s.priceAlertsEnabled,
                    notifyOnTarget = s.priceNotifyOnTargetReached,
                    notifyOnSignificant = s.priceNotifyOnSignificantDrop,
                    globalSignificantPct = s.priceSignificantDropPct,
                    backInStockAlertsEnabled = s.priceBackInStockAlertsEnabled,
                    quietHoursEnabled = s.priceQuietHoursEnabled,
                    quietStartHour = s.priceQuietStartHour,
                    quietEndHour = s.priceQuietEndHour,
                    allowWebViewFallback = s.priceAutoWebViewFallback,
                    forceRefresh = true
                )
                if (res.consecutiveFailures == 0) updatedCount++
                _ui.update { it.copy(bulkRefreshDone = idx + 1) }
            }
            WidgetRefreshWorker.triggerImmediate(appContext)
            _ui.update {
                it.copy(
                    isRefreshingAll = false,
                    bulkRefreshDone = 0,
                    bulkRefreshTotal = 0,
                    bannerMessage = "Checked ${list.size} item(s) · $updatedCount updated"
                )
            }
        }
    }

    // ---- Backup & Export via Storage Access Framework ----

    fun exportWatchlistJson(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val items = dao.getProducts()
                    val arr = JSONArray()
                    items.forEach { p ->
                        val extra = PriceProductExtrasStore.get(appContext, p.id)
                        arr.put(
                            JSONObject().apply {
                                put("id", p.id)
                                put("url", p.url)
                                put("resolvedUrl", p.resolvedUrl)
                                put("platform", p.platform)
                                put("title", p.title)
                                p.imageUrl?.let { put("imageUrl", it) }
                                put("currencySymbol", p.currencySymbol)
                                p.currentPrice?.let { put("currentPrice", it) }
                                p.originalPrice?.let { put("originalPrice", it) }
                                p.lowestPrice?.let { put("lowestPrice", it) }
                                p.highestPrice?.let { put("highestPrice", it) }
                                p.targetPrice?.let { put("targetPrice", it) }
                                put("alertMode", p.alertMode)
                                put("isWatchlisted", p.isWatchlisted)
                                put("isPaused", p.isPaused)
                                put("alertEnabled", p.alertEnabled)
                                put("significantDropPct", p.significantDropPct)
                                put("notes", p.notes)
                                put("inStock", p.inStock)
                                put("backInStockAlert", extra.backInStockAlert)
                                put("priceIncreaseAlert", extra.priceIncreaseAlert)
                            }
                        )
                    }
                    val root = JSONObject().apply {
                        put("app", "A2Z DroidHub Price Tracker")
                        put("version", 1)
                        put("exportedAtMs", System.currentTimeMillis())
                        put("count", items.size)
                        put("products", arr)
                    }
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(root.toString(2).toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open destination file")
                    items.size
                }
            }
            result.onSuccess { count ->
                _ui.update { it.copy(bannerMessage = "Exported $count tracked item(s) as JSON") }
            }.onFailure { err ->
                _ui.update { it.copy(bannerMessage = "Export failed: ${err.localizedMessage ?: "unknown error"}") }
            }
        }
    }

    fun exportWatchlistCsv(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val items = dao.getProducts()
                    val sb = StringBuilder()
                    sb.appendLine("Title,Store,CurrentPrice,MRP,LowestPrice,TargetPrice,InStock,Watchlisted,URL,Notes")
                    items.forEach { p ->
                        fun esc(v: String) = "\"${v.replace("\"", "\"\"")}\""
                        sb.appendLine(
                            listOf(
                                esc(p.title),
                                esc(ShoppingPlatform.fromStored(p.platform).displayName),
                                p.currentPrice?.toString().orEmpty(),
                                p.originalPrice?.toString().orEmpty(),
                                p.lowestPrice?.toString().orEmpty(),
                                p.targetPrice?.toString().orEmpty(),
                                if (p.inStock) "In Stock" else "Out of Stock",
                                if (p.isWatchlisted) "Yes" else "No",
                                esc(p.resolvedUrl.ifBlank { p.url }),
                                esc(p.notes)
                            ).joinToString(",")
                        )
                    }
                    appContext.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(sb.toString().toByteArray(Charsets.UTF_8))
                    } ?: error("Cannot open destination file")
                    items.size
                }
            }
            result.onSuccess { count ->
                _ui.update { it.copy(bannerMessage = "Exported $count tracked item(s) as CSV") }
            }.onFailure { err ->
                _ui.update { it.copy(bannerMessage = "CSV export failed: ${err.localizedMessage ?: "unknown error"}") }
            }
        }
    }

    fun importWatchlistJson(uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = appContext.contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Cannot read backup file")
                    val root = JSONObject(raw)
                    val arr = root.optJSONArray("products") ?: error("Invalid backup format")
                    val existing = dao.getProducts().toMutableList()
                    var imported = 0
                    val now = System.currentTimeMillis()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("resolvedUrl").ifBlank { obj.optString("url") }
                        if (url.isBlank()) continue
                        val platform = ShoppingPlatform.fromStored(obj.optString("platform")).let {
                            if (it == ShoppingPlatform.OTHER) PriceParsingAndAlertRules.detectPlatform(url) else it
                        }
                        val canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(url, platform)
                        val canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(canonicalUrl, platform)
                        if (findDuplicateProduct(existing, canonicalUrl, canonicalKey) != null) continue

                        val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                        val curPrice = if (obj.has("currentPrice")) obj.optDouble("currentPrice").takeIf { it > 0 } else null
                        val entity = TrackedProductEntity(
                            id = id,
                            url = canonicalUrl,
                            resolvedUrl = canonicalUrl,
                            platform = platform.name,
                            title = obj.optString("title").ifBlank { GenericHtmlPriceProvider.fallbackTitleFromUrl(canonicalUrl, platform) },
                            imageUrl = obj.optString("imageUrl").takeIf { it.startsWith("http") },
                            currencySymbol = obj.optString("currencySymbol", "₹").ifBlank { "₹" },
                            currentPrice = curPrice,
                            originalPrice = if (obj.has("originalPrice")) obj.optDouble("originalPrice").takeIf { it > 0 } else null,
                            lowestPrice = if (obj.has("lowestPrice")) obj.optDouble("lowestPrice").takeIf { it > 0 } else curPrice,
                            highestPrice = if (obj.has("highestPrice")) obj.optDouble("highestPrice").takeIf { it > 0 } else curPrice,
                            targetPrice = if (obj.has("targetPrice")) obj.optDouble("targetPrice").takeIf { it > 0 } else null,
                            alertMode = obj.optString("alertMode", PriceAlertMode.ANY_DROP.name),
                            isWatchlisted = obj.optBoolean("isWatchlisted", true),
                            isPaused = obj.optBoolean("isPaused", false),
                            alertEnabled = obj.optBoolean("alertEnabled", true),
                            significantDropPct = obj.optInt("significantDropPct", 10).coerceIn(3, 50),
                            notes = obj.optString("notes", ""),
                            inStock = obj.optBoolean("inStock", true),
                            lastCheckedMs = now,
                            statusMessage = "Restored from backup",
                            createdAtMs = now
                        )
                        dao.upsertProduct(entity)
                        PriceProductExtrasStore.save(
                            appContext,
                            id,
                            ProductExtraConfig(
                                backInStockAlert = obj.optBoolean("backInStockAlert", true),
                                priceIncreaseAlert = obj.optBoolean("priceIncreaseAlert", false),
                                confidenceLabel = "Verified",
                                canonicalKey = canonicalKey
                            )
                        )
                        if (curPrice != null) {
                            dao.insertPricePoint(
                                PricePointEntity(
                                    productId = id,
                                    price = curPrice,
                                    timestampMs = now,
                                    source = "backup_import",
                                    note = "Imported from backup"
                                )
                            )
                        }
                        existing += entity
                        imported++
                    }
                    imported
                }
            }
            result.onSuccess { count ->
                WidgetRefreshWorker.triggerImmediate(appContext)
                _ui.update {
                    it.copy(
                        bannerMessage = if (count > 0) "Imported $count product(s) from backup"
                        else "All items in backup are already tracked"
                    )
                }
            }.onFailure { err ->
                _ui.update { it.copy(bannerMessage = "Import failed: ${err.localizedMessage ?: "invalid JSON"}") }
            }
        }
    }

    fun sendTestNotification() {
        val ok = notifier.sendTestNotification()
        _ui.update {
            it.copy(
                bannerMessage = if (ok) "Test notification sent!" else "Allow notification permission first."
            )
        }
    }

    // ---- Settings Setters ----

    fun setCheckInterval(minutes: Int) {
        viewModelScope.launch {
            prefs.setPriceTrackerSettings(intervalMinutes = minutes)
            PriceTrackerWorker.schedulePeriodic(appContext, minutes, settings.value.priceWifiOnly)
            _ui.update { it.copy(bannerMessage = "Background check interval set to every $minutes min") }
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            prefs.setPriceTrackerSettings(wifiOnly = wifiOnly)
            PriceTrackerWorker.schedulePeriodic(appContext, settings.value.priceCheckIntervalMinutes, wifiOnly)
        }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(alertsEnabled = enabled) }
    }

    fun setNotifyTargetReached(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(notifyOnTargetReached = enabled) }
    }

    fun setNotifySignificantDrop(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(notifyOnSignificantDrop = enabled) }
    }

    fun setSignificantDropPct(pct: Int) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(significantDropPct = pct) }
    }

    fun setBackInStockAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(backInStockAlertsEnabled = enabled) }
    }

    fun setQuietHoursEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(quietHoursEnabled = enabled) }
    }

    fun setQuietHoursRange(startHour: Int, endHour: Int) {
        viewModelScope.launch {
            prefs.setPriceTrackerSettings(quietStartHour = startHour, quietEndHour = endHour)
        }
    }

    fun setAutoWebViewFallback(enabled: Boolean) {
        viewModelScope.launch { prefs.setPriceTrackerSettings(autoWebViewFallback = enabled) }
    }

    fun setLiveMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setPriceTrackerSettings(liveModeEnabled = enabled)
            if (enabled) {
                notifier.ensureChannels()
                LivePriceMonitorService.start(appContext)
                val msg = if (notifier.hasNotificationPermission()) {
                    "Live Mode started (checks top 5 items every 1 min)"
                } else {
                    "Live Mode started · allow notifications for drop alerts"
                }
                _ui.update { it.copy(bannerMessage = msg) }
            } else {
                LivePriceMonitorService.stop(appContext)
                _ui.update { it.copy(bannerMessage = "Live Mode stopped") }
            }
        }
    }
}
