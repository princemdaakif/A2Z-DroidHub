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

@Immutable
data class PriceTrackerUiState(
    val isTrackingNew: Boolean = false,
    val isRefreshingAll: Boolean = false,
    val selectedProductId: String? = null,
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
            PriceTrackerWorker.schedule(workManager, s.priceCheckIntervalMinutes)
        }
    }

    fun selectProduct(productId: String?) {
        _uiState.update { it.copy(selectedProductId = productId) }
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

    fun trackProductUrl(rawInput: String, targetPrice: Double? = null, alertMode: String = "ANY_DROP") {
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
                _uiState.update { it.copy(isTrackingNew = false, selectedProductId = existing.id, bannerMessage = "Already tracking ${existing.title}") }
                checkSingleProduct(existing)
                return@launch
            }

            val res = router.resolveAndFetch(url)
            val meta = res.getOrNull()
            val detectedPlatform = meta?.platform ?: PriceParsingAndAlertRules.detectPlatform(url)
            if (detectedPlatform == null) {
                _uiState.update {
                    it.copy(
                        isTrackingNew = false,
                        bannerMessage = res.exceptionOrNull()?.localizedMessage ?: "Unsupported store link."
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
                lowestPrice = meta?.price,
                highestPrice = meta?.price,
                targetPrice = targetPrice,
                alertMode = alertMode,
                lastCheckedMs = now,
                statusMessage = if (meta?.price == null) "Price unavailable" else "",
                inStock = meta?.inStock ?: true,
                createdAtMs = now
            )
            dao.upsertProduct(entity)
            if (meta?.price != null) {
                dao.insertPricePoint(PricePointEntity(productId = id, price = meta.price, timestampMs = now))
            }
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isTrackingNew = false,
                    selectedProductId = id,
                    bannerMessage = if (meta?.price != null) "Tracking ${entity.title} at ${entity.currencySymbol}${meta.price.toInt()}" else "Saved item (Price unavailable right now)"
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
            val list = dao.getProducts()
            list.forEach { checkSingleProductInternal(it) }
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update { it.copy(isRefreshingAll = false, bannerMessage = "Checked ${list.size} product(s)") }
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
            val ok = checkSingleProductInternal(product)
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update {
                it.copy(
                    isRefreshingAll = false,
                    bannerMessage = if (ok) "Price updated" else "Price unavailable — will retry with backoff"
                )
            }
        }
    }

    private suspend fun checkSingleProductInternal(product: TrackedProductEntity): Boolean {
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
        val shouldNotify = PriceParsingAndAlertRules.shouldNotifyDrop(product, newPrice)
        if (shouldNotify && oldPrice != null) {
            alertManager.notifyPriceDrop(product, oldPrice, newPrice)
        }
        dao.upsertProduct(
            product.copy(
                title = meta.title.ifBlank { product.title },
                imageUrl = meta.imageUrl ?: product.imageUrl,
                currencySymbol = meta.currencySymbol,
                previousPrice = if (oldPrice != null && oldPrice != newPrice) oldPrice else product.previousPrice,
                currentPrice = newPrice,
                lowestPrice = listOfNotNull(product.lowestPrice, newPrice).minOrNull(),
                highestPrice = listOfNotNull(product.highestPrice, newPrice).maxOrNull(),
                lastNotifiedPrice = if (shouldNotify) newPrice else product.lastNotifiedPrice,
                lastCheckedMs = now,
                consecutiveFailures = 0,
                nextRetryAfterMs = 0L,
                statusMessage = "",
                inStock = meta.inStock
            )
        )
        dao.insertPricePoint(PricePointEntity(productId = product.id, price = newPrice, timestampMs = now))
        return true
    }

    fun updateTargetAndAlertMode(product: TrackedProductEntity, targetPrice: Double?, alertMode: String) {
        viewModelScope.launch {
            dao.upsertProduct(product.copy(targetPrice = targetPrice, alertMode = alertMode))
            _uiState.update { it.copy(bannerMessage = "Updated price alert rules") }
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            dao.deleteProduct(productId)
            WidgetRefreshWorker.updateAllWidgets(context)
            _uiState.update { it.copy(selectedProductId = null, bannerMessage = "Removed product") }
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
            preferencesRepository.setPriceTrackerSettings(intervalMinutes = minutes)
            PriceTrackerWorker.schedule(workManager, minutes)
        }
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
