package com.example.feature.tools.pricetracker

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.PriceHistoryEventRow
import com.example.data.local.PricePointEntity
import com.example.data.local.PriceTrackerDao
import com.example.data.local.TrackedProductEntity
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

enum class PriceTrackerNavTab(val label: String) {
    DASHBOARD("Dashboard"),
    EXPLORE_DEALS("Explore Deals"),
    WATCHLIST("Watchlist"),
    HISTORY("Price History"),
    SETTINGS("Settings")
}

enum class PriceTrackerSubScreen {
    NONE,
    ADD_PRODUCT,
    COMPARE_PRICES,
    PRODUCT_DETAIL
}

enum class PriceCollectionFilter(val label: String) {
    ALL("All"),
    WATCHLIST("Watchlist"),
    DROPPED("Price Drops"),
    ALERTS("Active Alerts"),
    RECENT("Recent")
}

@Immutable
data class PriceTrackerUiState(
    val activeTab: PriceTrackerNavTab = PriceTrackerNavTab.DASHBOARD,
    val subScreen: PriceTrackerSubScreen = PriceTrackerSubScreen.NONE,
    val isTrackingNew: Boolean = false,
    val isRefreshingAll: Boolean = false,
    val isCheckingOffers: Boolean = false,
    val isSearching: Boolean = false,
    val searchQuery: String = "",
    val searchPlatform: ShoppingPlatform = ShoppingPlatform.AMAZON,
    val searchResults: List<ProductSearchResult> = emptyList(),
    val searchError: String? = null,
    val selectedProductId: String? = null,
    val activeFilter: PriceCollectionFilter = PriceCollectionFilter.ALL,
    val selectedHistoryRange: PriceHistoryRange = PriceHistoryRange.ALL_TIME,
    val includeUnverifiedOffersInPayable: Boolean = false,
    val customOfferInput: String = "",
    val standaloneCheckedOffer: ProductOffer? = null,
    val compareSelectedIds: Set<String> = emptySet(),
    val showNotificationsSheet: Boolean = false,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val bannerMessage: String? = null
)

@HiltViewModel
class PriceTrackerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: PriceTrackerDao,
    private val preferencesRepository: PreferencesRepository,
    private val router: PriceFetcherRouter,
    private val alertManager: PriceAlertNotificationManager,
    private val workManager: WorkManager
) : ViewModel() {

    val settings = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.data.local.UserSettings())

    val products: StateFlow<List<TrackedProductEntity>> = dao.observeProducts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentHistoryEvents: StateFlow<List<PriceHistoryEventRow>> = dao.observeRecentPriceEvents(200)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(PriceTrackerUiState())
    val uiState: StateFlow<PriceTrackerUiState> = _uiState.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedProduct: StateFlow<TrackedProductEntity?> = _uiState
        .flatMapLatest { st ->
            val id = st.selectedProductId ?: return@flatMapLatest flowOf(null)
            dao.observeProduct(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val selectedHistory: StateFlow<List<PricePointEntity>> = _uiState
        .flatMapLatest { st ->
            val id = st.selectedProductId ?: return@flatMapLatest flowOf(emptyList())
            dao.observePricePoints(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        alertManager.ensureChannel()
        refreshBatteryOptStatus()
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            PriceTrackerWorker.schedule(workManager, s.priceCheckIntervalMinutes, s.priceWifiOnly)
        }
    }

    fun selectBottomTab(tab: PriceTrackerNavTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                subScreen = PriceTrackerSubScreen.NONE,
                selectedProductId = null
            )
        }
    }

    fun openAddProductScreen() {
        _uiState.update { it.copy(subScreen = PriceTrackerSubScreen.ADD_PRODUCT, selectedProductId = null) }
    }

    fun openComparePricesScreen() {
        _uiState.update { it.copy(subScreen = PriceTrackerSubScreen.COMPARE_PRICES, selectedProductId = null) }
    }

    fun closeSubScreen() {
        _uiState.update {
            it.copy(
                subScreen = PriceTrackerSubScreen.NONE,
                selectedProductId = null
            )
        }
    }

    fun setNotificationsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showNotificationsSheet = visible) }
    }

    fun selectProduct(productId: String?) {
        _uiState.update {
            it.copy(
                selectedProductId = productId,
                subScreen = if (productId != null) PriceTrackerSubScreen.PRODUCT_DETAIL else PriceTrackerSubScreen.NONE,
                selectedHistoryRange = PriceHistoryRange.ALL_TIME,
                customOfferInput = "",
                standaloneCheckedOffer = null
            )
        }
    }

    fun setCollectionFilter(filter: PriceCollectionFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setHistoryRange(range: PriceHistoryRange) {
        _uiState.update { it.copy(selectedHistoryRange = range) }
    }

    fun setIncludeUnverifiedInPayable(include: Boolean) {
        _uiState.update { it.copy(includeUnverifiedOffersInPayable = include) }
    }

    fun toggleCompareSelection(productId: String) {
        _uiState.update { st ->
            val current = st.compareSelectedIds.toMutableSet()
            if (!current.add(productId)) {
                current.remove(productId)
            } else if (current.size > 4) {
                current.remove(current.first())
            }
            st.copy(compareSelectedIds = current)
        }
    }

    fun refreshBatteryOptStatus() {
        val ignoring = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } else true
        _uiState.update { it.copy(isIgnoringBatteryOptimizations = ignoring) }
    }

    fun openBatteryOptimizationSettings() {
        runCatching {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            } else {
                Intent(Settings.ACTION_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun trackProductUrl(
        rawInput: String,
        targetPrice: Double? = null,
        alertMode: String = "ANY_DROP",
        significantDropPct: Int = 10,
        addToWatchlist: Boolean = false
    ) {
        val url = PriceParsingAndAlertRules.extractFirstUrl(rawInput) ?: rawInput.trim()
        if (url.isBlank()) {
            _uiState.update { it.copy(bannerMessage = "Paste a shopping link first.") }
            return
        }
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (s.offlineModeEnabled) {
                _uiState.update { it.copy(bannerMessage = "Offline Mode is enabled in Settings. Disable it to fetch prices.") }
                return@launch
            }
            _uiState.update { it.copy(isTrackingNew = true) }
            val existing = dao.getProducts().firstOrNull { it.url == url || it.resolvedUrl == url }
            if (existing != null) {
                _uiState.update {
                    it.copy(
                        isTrackingNew = false,
                        selectedProductId = existing.id,
                        subScreen = PriceTrackerSubScreen.PRODUCT_DETAIL,
                        bannerMessage = "Already tracking ${existing.title}"
                    )
                }
                checkSingleProduct(existing)
                return@launch
            }

            val res = router.resolveAndFetch(url)
            val meta = res.getOrNull()
            val detectedPlatform = meta?.platform
                ?: PriceParsingAndAlertRules.detectPlatform(url, allowGenericHttp = true)
            if (detectedPlatform == null) {
                _uiState.update {
                    it.copy(
                        isTrackingNew = false,
                        bannerMessage = res.exceptionOrNull()?.localizedMessage ?: "Enter a valid http/https shopping link."
                    )
                }
                return@launch
            }

            val now = System.currentTimeMillis()
            val id = UUID.randomUUID().toString()
            val entity = TrackedProductEntity(
                id = id,
                url = url,
                resolvedUrl = meta?.resolvedUrl ?: url,
                platform = detectedPlatform.name,
                title = meta?.title ?: "${detectedPlatform.displayName} Product",
                imageUrl = meta?.imageUrl,
                currencySymbol = meta?.currencySymbol ?: "₹",
                currentPrice = meta?.price,
                originalPrice = meta?.originalPrice,
                lowestPrice = meta?.price,
                highestPrice = listOfNotNull(meta?.price, meta?.originalPrice).maxOrNull(),
                targetPrice = targetPrice,
                alertMode = alertMode,
                lastCheckedMs = now,
                statusMessage = if (meta?.price == null) "Price unavailable right now" else "",
                inStock = meta?.inStock ?: true,
                createdAtMs = now,
                isWatchlisted = addToWatchlist,
                isPaused = false,
                alertEnabled = true,
                significantDropPct = significantDropPct.coerceIn(3, 50),
                detailsText = meta?.detailsText.orEmpty(),
                offersJson = meta?.offers?.let { PriceDiscountEngine.serializeOffers(it) }.orEmpty()
            )
            dao.upsertProduct(entity)
            if (meta?.price != null) {
                dao.insertPricePoint(
                    PricePointEntity(
                        productId = id,
                        price = meta.price,
                        timestampMs = now,
                        source = meta.sourceMethod,
                        note = "Started tracking"
                    )
                )
            }
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isTrackingNew = false,
                    selectedProductId = id,
                    subScreen = PriceTrackerSubScreen.PRODUCT_DETAIL,
                    bannerMessage = if (meta?.price != null) {
                        val offerInfo = if (meta.offers.isNotEmpty()) " · ${meta.offers.size} offer(s)" else ""
                        "Tracking ${entity.title} at ${entity.currencySymbol}${meta.price.toInt()}$offerInfo"
                    } else {
                        "Saved item (${res.exceptionOrNull()?.localizedMessage ?: "Price unavailable right now"})"
                    }
                )
            }
        }
    }

    fun updateSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q, searchError = null) }
    }

    fun selectSearchPlatform(platform: ShoppingPlatform) {
        _uiState.update { it.copy(searchPlatform = platform, searchError = null) }
    }

    fun executeProductSearch() {
        val st = _uiState.value
        val q = st.searchQuery.trim()
        if (q.length < 2) {
            _uiState.update { it.copy(searchError = "Enter at least 2 characters to search.") }
            return
        }
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (s.offlineModeEnabled) {
                _uiState.update { it.copy(searchError = "Offline Mode is enabled in Settings.") }
                return@launch
            }
            _uiState.update { it.copy(isSearching = true, searchError = null, searchResults = emptyList()) }
            val res = router.searchProducts(q, st.searchPlatform)
            res.onSuccess { items ->
                _uiState.update { it.copy(isSearching = false, searchResults = items, searchError = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchResults = emptyList(),
                        searchError = err.localizedMessage ?: "Search failed on ${st.searchPlatform.displayName}."
                    )
                }
            }
        }
    }

    fun openBrowserSearch(query: String, platform: ShoppingPlatform) {
        if (query.isBlank()) return
        openProductInAppOrBrowser(router.buildBrowserSearchUrl(query, platform))
    }

    fun trackSearchResult(result: ProductSearchResult) {
        trackProductUrl(result.url)
    }

    fun updateCustomOfferInput(input: String) {
        _uiState.update { it.copy(customOfferInput = input) }
    }

    fun checkCustomOfferOnSelectedProduct(product: TrackedProductEntity) {
        val raw = _uiState.value.customOfferInput.trim()
        if (raw.isBlank()) {
            _uiState.update { it.copy(bannerMessage = "Enter a coupon code or bank offer text to test.") }
            return
        }
        val platform = ShoppingPlatform.fromStored(product.platform)
        val evaluated = PriceDiscountEngine.parseCustomOfferOrCode(raw, platform, product.currentPrice)
        if (evaluated == null) {
            _uiState.update { it.copy(bannerMessage = "Could not parse offer text. Try e.g. SAVE10 or HDFC 10% up to 1500.") }
            return
        }
        viewModelScope.launch {
            val existing = PriceDiscountEngine.deserializeOffers(product.offersJson)
                .filterNot { it.id == evaluated.id }
            val updated = listOf(evaluated) + existing
            dao.upsertProduct(product.copy(offersJson = PriceDiscountEngine.serializeOffers(updated)))
            _uiState.update {
                it.copy(
                    customOfferInput = "",
                    standaloneCheckedOffer = evaluated,
                    bannerMessage = "Checked ${evaluated.title} (${evaluated.verificationStatus.label})"
                )
            }
        }
    }

    fun evaluateStandaloneOffer(rawInput: String, samplePrice: Double?, platform: ShoppingPlatform) {
        val parsed = PriceDiscountEngine.parseCustomOfferOrCode(rawInput, platform, samplePrice)
        if (parsed == null) {
            _uiState.update { it.copy(bannerMessage = "Enter a coupon code or offer snippet (e.g. SAVE10, SBI 10% up to 1500).") }
            return
        }
        _uiState.update {
            it.copy(
                standaloneCheckedOffer = parsed,
                bannerMessage = "${parsed.verificationStatus.label}: ${parsed.title}"
            )
        }
    }

    fun checkOffersNow(product: TrackedProductEntity) {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (s.offlineModeEnabled) {
                _uiState.update { it.copy(bannerMessage = "Offline Mode is enabled in Settings.") }
                return@launch
            }
            _uiState.update { it.copy(isCheckingOffers = true) }
            val ok = checkSingleProductInternal(product, s)
            val refreshed = dao.getProduct(product.id)
            val offerCount = refreshed?.offersJson?.let { PriceDiscountEngine.deserializeOffers(it).size } ?: 0
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isCheckingOffers = false,
                    bannerMessage = when {
                        ok && offerCount > 0 -> "Checked live page: found $offerCount offer(s) & updated price"
                        ok -> "Checked live page: no extra promo/bank blocks exposed by store"
                        else -> "Could not reach store right now — try opening store page"
                    }
                )
            }
        }
    }

    fun checkAllNow() {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (s.offlineModeEnabled) {
                _uiState.update { it.copy(bannerMessage = "Offline Mode is enabled in Settings.") }
                return@launch
            }
            _uiState.update { it.copy(isRefreshingAll = true) }
            val active = dao.getProducts().filterNot { it.isPaused }
            var successCount = 0
            active.forEach { product ->
                if (checkSingleProductInternal(product, s)) successCount++
            }
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isRefreshingAll = false,
                    bannerMessage = if (active.isEmpty()) "All products are paused."
                    else "Updated $successCount of ${active.size} active product(s)"
                )
            }
        }
    }

    fun checkSingleProduct(product: TrackedProductEntity) {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (s.offlineModeEnabled) {
                _uiState.update { it.copy(bannerMessage = "Offline Mode is enabled in Settings.") }
                return@launch
            }
            _uiState.update { it.copy(isRefreshingAll = true) }
            val ok = checkSingleProductInternal(product, s)
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isRefreshingAll = false,
                    bannerMessage = if (ok) "Price & offers updated" else "Price unavailable — will retry with backoff"
                )
            }
        }
    }

    private suspend fun checkSingleProductInternal(
        product: TrackedProductEntity,
        settings: com.example.data.local.UserSettings
    ): Boolean {
        val now = System.currentTimeMillis()
        val meta = router.resolveAndFetch(product.resolvedUrl.ifBlank { product.url }).getOrNull()
        val newPrice = meta?.price
        if (newPrice == null) {
            val failures = product.consecutiveFailures + 1
            dao.upsertProduct(
                product.copy(
                    lastCheckedMs = now,
                    consecutiveFailures = failures,
                    nextRetryAfterMs = now + PriceParsingAndAlertRules.computeBackoffDelayMs(failures),
                    statusMessage = "Price unavailable"
                )
            )
            return false
        }
        val oldPrice = product.currentPrice
        val decision = PriceParsingAndAlertRules.evaluateAlert(
            product = product,
            newPrice = newPrice,
            alertsEnabled = settings.priceAlertsEnabled,
            notifyOnTargetReached = settings.priceNotifyOnTargetReached,
            notifyOnSignificantDrop = settings.priceNotifyOnSignificantDrop,
            globalSignificantPct = settings.priceSignificantDropPct
        )
        if (decision.shouldNotify && oldPrice != null) {
            alertManager.notifyPriceDrop(product, oldPrice, newPrice, decision.reason)
        }
        val noteText = when {
            decision.shouldNotify -> decision.reason
            oldPrice != null && newPrice < oldPrice ->
                "Dropped -${PriceParsingAndAlertRules.computeDropPercent(oldPrice, newPrice)}%"
            oldPrice != null && newPrice > oldPrice -> "Increased"
            else -> "Checked"
        }
        // Preserve any user-checked manual custom offers alongside fresh live store offers
        val existingCustomOffers = PriceDiscountEngine.deserializeOffers(product.offersJson)
            .filter { it.id.startsWith("custom_") }
        val mergedOffers = if (meta.offers.isNotEmpty()) {
            meta.offers + existingCustomOffers
        } else {
            PriceDiscountEngine.deserializeOffers(product.offersJson)
        }

        dao.upsertProduct(
            product.copy(
                title = meta.title.ifBlank { product.title },
                imageUrl = meta.imageUrl ?: product.imageUrl,
                currencySymbol = meta.currencySymbol,
                detailsText = meta.detailsText.ifBlank { product.detailsText },
                previousPrice = if (oldPrice != null && oldPrice != newPrice) oldPrice else product.previousPrice,
                currentPrice = newPrice,
                originalPrice = meta.originalPrice ?: product.originalPrice,
                lowestPrice = listOfNotNull(product.lowestPrice, newPrice).minOrNull(),
                highestPrice = listOfNotNull(product.highestPrice, newPrice, meta.originalPrice).maxOrNull(),
                offersJson = PriceDiscountEngine.serializeOffers(mergedOffers),
                lastNotifiedPrice = if (decision.shouldNotify) newPrice else product.lastNotifiedPrice,
                lastAlertAtMs = if (decision.shouldNotify) now else product.lastAlertAtMs,
                lastAlertReason = if (decision.shouldNotify) decision.reason else product.lastAlertReason,
                lastCheckedMs = now,
                consecutiveFailures = 0,
                nextRetryAfterMs = 0L,
                statusMessage = "",
                inStock = meta.inStock
            )
        )
        dao.insertPricePoint(
            PricePointEntity(
                productId = product.id,
                price = newPrice,
                timestampMs = now,
                source = meta.sourceMethod,
                note = noteText,
                isAlertTriggered = decision.shouldNotify
            )
        )
        return true
    }

    fun toggleWatchlist(product: TrackedProductEntity) {
        viewModelScope.launch {
            val next = !product.isWatchlisted
            dao.setWatchlisted(product.id, next)
            _uiState.update {
                it.copy(bannerMessage = if (next) "Added to Watchlist" else "Removed from Watchlist")
            }
        }
    }

    fun togglePaused(product: TrackedProductEntity) {
        viewModelScope.launch {
            val next = !product.isPaused
            dao.setPaused(product.id, next)
            _uiState.update {
                it.copy(bannerMessage = if (next) "Paused tracking for ${product.title}" else "Resumed tracking")
            }
        }
    }

    fun toggleAlertEnabled(product: TrackedProductEntity) {
        viewModelScope.launch {
            val next = !product.alertEnabled
            dao.setAlertEnabled(product.id, next)
            _uiState.update {
                it.copy(bannerMessage = if (next) "Price drop alerts enabled" else "Price drop alerts paused for item")
            }
        }
    }

    fun updateTargetAndAlertMode(
        product: TrackedProductEntity,
        targetPrice: Double?,
        alertMode: String,
        significantDropPct: Int = product.significantDropPct,
        alertEnabled: Boolean = product.alertEnabled
    ) {
        viewModelScope.launch {
            dao.upsertProduct(
                product.copy(
                    targetPrice = targetPrice,
                    alertMode = alertMode,
                    significantDropPct = significantDropPct.coerceIn(3, 50),
                    alertEnabled = alertEnabled
                )
            )
            _uiState.update { it.copy(bannerMessage = "Updated target price & alert rules") }
        }
    }

    fun editProductDetails(
        product: TrackedProductEntity,
        title: String,
        notes: String,
        targetPrice: Double?,
        alertMode: String,
        significantDropPct: Int,
        alertEnabled: Boolean,
        isWatchlisted: Boolean
    ) {
        viewModelScope.launch {
            dao.upsertProduct(
                product.copy(
                    title = title.trim().ifBlank { product.title },
                    notes = notes.trim(),
                    targetPrice = targetPrice,
                    alertMode = alertMode,
                    significantDropPct = significantDropPct.coerceIn(3, 50),
                    alertEnabled = alertEnabled,
                    isWatchlisted = isWatchlisted
                )
            )
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update { it.copy(bannerMessage = "Saved product changes") }
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            dao.deleteProduct(productId)
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    selectedProductId = null,
                    subScreen = PriceTrackerSubScreen.NONE,
                    compareSelectedIds = it.compareSelectedIds - productId,
                    bannerMessage = "Removed product"
                )
            }
        }
    }

    fun openProductInAppOrBrowser(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun setCheckIntervalMinutes(minutes: Int) {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            preferencesRepository.setPriceTrackerSettings(intervalMinutes = minutes)
            PriceTrackerWorker.schedule(workManager, minutes, s.priceWifiOnly)
        }
    }

    fun setWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            preferencesRepository.setPriceTrackerSettings(wifiOnly = wifiOnly)
            PriceTrackerWorker.schedule(workManager, s.priceCheckIntervalMinutes, wifiOnly)
        }
    }

    fun setAlertsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPriceTrackerSettings(alertsEnabled = enabled) }
    }

    fun setNotifyOnTargetReached(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPriceTrackerSettings(notifyOnTargetReached = enabled) }
    }

    fun setNotifyOnSignificantDrop(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setPriceTrackerSettings(notifyOnSignificantDrop = enabled) }
    }

    fun setSignificantDropPct(pct: Int) {
        viewModelScope.launch { preferencesRepository.setPriceTrackerSettings(significantDropPct = pct) }
    }

    fun setLiveModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            if (enabled && s.offlineModeEnabled) {
                _uiState.update { it.copy(bannerMessage = "Disable Offline Mode before starting Live Mode.") }
                return@launch
            }
            preferencesRepository.setPriceTrackerSettings(liveModeEnabled = enabled)
            if (enabled) PriceTrackerLiveService.start(context) else PriceTrackerLiveService.stop(context)
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }
}
