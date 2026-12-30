package com.example.feature.dashboard

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.display.DisplayRefreshInfo
import com.example.core.display.RefreshRateManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.PriceTrackerDao
import com.example.data.local.UserSettings
import com.example.data.local.WallpaperDao
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.pclink.PcLinkController
import com.example.feature.pclink.PcLinkState
import com.example.feature.store.StoreAppItem
import com.example.feature.store.StoreRepository
import com.example.feature.tools.ToolCategory
import com.example.feature.tools.pricetracker.PriceParsingAndAlertRules
import com.example.feature.vpn.VpnConnectionStage
import com.example.feature.vpn.VpnController
import com.example.feature.vpn.VpnCountryUtils
import com.example.feature.vpn.VpnServer
import com.example.feature.vpn.VpnTrafficStats
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

@Immutable
data class SettingSearchItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val route: String = "settings"
)

@Immutable
data class CachedSummaryBanner(
    val batteryPct: Int = 0,
    val batteryTempC: Float = 0f,
    val batteryStatus: String = "",
    val ramUsedPct: Int = 0,
    val storageUsedPct: Int = 0,
    val cpuUsedPct: Int = 0,
    val storageFreeLabel: String = "",
    val refreshHz: Int = 60,
    val maxRefreshHz: Int = 60
)

@Immutable
data class PriceTrackerDashboardSummary(
    val trackedCount: Int = 0,
    val watchlistCount: Int = 0,
    val droppedCount: Int = 0,
    val targetReachedCount: Int = 0,
    val topDropTitle: String? = null,
    val topDropPct: Int = 0,
    val topDropPriceLabel: String? = null
)

@Immutable
data class WallpapersDashboardSummary(
    val cachedCount: Int = 0,
    val favoritesCount: Int = 0,
    val downloadedCount: Int = 0,
    val dailyNewCount: Int = 0,
    val spotlightTitle: String? = null
)

@Immutable
data class DashboardUiState(
    val snapshot: DeviceDashboardSnapshot = DeviceDashboardSnapshot(),
    val liveRefreshInfo: DisplayRefreshInfo = DisplayRefreshInfo(),
    val cachedSummary: CachedSummaryBanner? = null,
    val isLoaded: Boolean = false,
    val searchQuery: String = "",
    val updatesCount: Int = 0,
    val expandedCategory: String = "",
    val priceTrackerSummary: PriceTrackerDashboardSummary = PriceTrackerDashboardSummary(),
    val wallpapersSummary: WallpapersDashboardSummary = WallpapersDashboardSummary(),
    val recentTools: List<ToolRegistryEntry> = emptyList(),
    val frequentTools: List<ToolRegistryEntry> = emptyList(),
    val favoriteTools: List<ToolRegistryEntry> = emptyList(),
    val favoriteToolIds: Set<String> = emptySet(),
    val matchedTools: List<ToolRegistryEntry> = emptyList(),
    val matchedApps: List<StoreAppItem> = emptyList(),
    val matchedSettings: List<SettingSearchItem> = emptyList(),
    val vpnStage: VpnConnectionStage = VpnConnectionStage.DISCONNECTED,
    val vpnServer: VpnServer? = null,
    val vpnTraffic: VpnTrafficStats = VpnTrafficStats(),
    val pcLinkState: PcLinkState = PcLinkState()
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val collector: DeviceStatsCollector,
    private val storeRepository: StoreRepository,
    private val preferencesRepository: PreferencesRepository,
    private val priceTrackerDao: PriceTrackerDao,
    private val wallpaperDao: WallpaperDao,
    private val vpnController: VpnController
) : ViewModel() {

    private val bgExceptionHandler = CoroutineExceptionHandler { _, _ -> }

    private val dashboardActiveFlow = MutableStateFlow(true)
    private val snapshotFlow = MutableStateFlow(DeviceDashboardSnapshot())
    private val loadedFlow = MutableStateFlow(false)
    private val searchQueryFlow = MutableStateFlow("")
    @OptIn(FlowPreview::class)
    private val debouncedQueryFlow: StateFlow<String> = searchQueryFlow
        .map { it.trim().lowercase() }
        .debounce { if (it.isEmpty()) 0L else 60L }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")
    private val optimisticFavoriteTogglesFlow = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val liveRefreshFlow: StateFlow<DisplayRefreshInfo> = RefreshRateManager
        .observeRefreshInfo(context)
        .catch { emit(DisplayRefreshInfo()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DisplayRefreshInfo()
        )

    private val settingsSearchIndex = listOf(
        SettingSearchItem("widgets", "Home screen widgets", "Preview & add Small, Medium and Large widgets", route = "widgets"),
        SettingSearchItem("theme", "Theme & color studio", "System, Light, Dark, AMOLED and Material You dynamic color", route = "settings?category=APPEARANCE"),
        SettingSearchItem("simple_mode", "Simple mode", "Show compact Home with Favorites and essential category boxes", route = "settings?category=DISPLAY_PERFORMANCE"),
        SettingSearchItem("refresh_rate", "Display refresh rate", "Auto / 60 / 90 / 120 / 144 Hz selector", route = "settings?category=DISPLAY_PERFORMANCE"),
        SettingSearchItem("github_token", "Personal GitHub token", "Encrypted token in DataStore for higher search rate limits", route = "settings?category=APPS_DOWNLOADS"),
        SettingSearchItem("updates", "Update schedule", "Auto-check interval, Wi-Fi only and charging only", route = "settings?category=UPDATES_NOTIFICATIONS"),
        SettingSearchItem("battery_alerts", "Battery alerts", "Charge level reminder and high temperature alert", route = "settings?category=BATTERY_DEVICE"),
        SettingSearchItem("backup_settings", "Backup & restore settings", "Export or import A2Z DroidHub settings as JSON", route = "settings?category=STORAGE_DATA"),
        SettingSearchItem("storage_cache", "Download location & cache", "Manage APK downloads folder and clear cache", route = "settings?category=STORAGE_DATA"),
        SettingSearchItem("verify_app", "Verify this app", "Check APK SHA-256, signing certificate & GitHub release checksums", route = "verify_app"),
        SettingSearchItem("security_help", "Security warning help", "Check APK on VirusTotal & report false positives", route = "security_help"),
        SettingSearchItem("whats_new_v2", "What's new in 2.1", "View the DroidHub highlights and updates", route = "whats_new_v2"),
        SettingSearchItem("about_community", "About & Community", "Check for App Updates, licenses and developer profile", route = "settings?category=ABOUT_COMMUNITY")
    )

    private val liveStatusBundleFlow = combine(
        vpnController.stage,
        vpnController.activeServer,
        vpnController.traffic,
        PcLinkController.state
    ) { vStage, vServer, vTraffic, pcState ->
        LiveConnectionStatusBundle(vStage, vServer, vTraffic, pcState)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        combine(snapshotFlow, loadedFlow, liveRefreshFlow) { snap, loaded, refresh ->
            Triple(snap, loaded, refresh)
        },
        combine(searchQueryFlow, debouncedQueryFlow, optimisticFavoriteTogglesFlow) { raw, debounced, optFav ->
            Triple(raw, debounced, optFav)
        },
        combine(
            combine(
                storeRepository.observeCatalog(),
                storeRepository.observeSavedApps(),
                priceTrackerDao.observeProducts()
            ) { cat, saved, products -> Triple(cat, saved, products) },
            wallpaperDao.observeAllWallpapers()
        ) { tri, wallpapers -> Pair(tri, wallpapers) },
        preferencesRepository.settingsFlow,
        liveStatusBundleFlow
    ) { telemetryTriple, queryAndOptFav, dataPair, settings, liveBundle ->
        val (snap, loaded, liveRefresh) = telemetryTriple
        val (query, q, optimisticFavs) = queryAndOptFav
        val (catalogSavedAndPrices, wallpapers) = dataPair
        val (catalog, savedApps, trackedProducts) = catalogSavedAndPrices
        val visibleCatalog = catalog.filterNot { it.entity.hiddenFromMainList }
        val updatesCount = visibleCatalog.count { it.hasActiveUpdate } + savedApps.count { it.hasActiveUpdate }
        val resolvedFavorites = buildSet {
            addAll(settings.favoriteToolIds)
            optimisticFavs.forEach { (id, wanted) ->
                if (wanted) add(id) else remove(id)
            }
        }

        val pinnedSet = settings.quickAccessIds.toSet()
        val recentIndexById = settings.recentToolIds.withIndex().associate { it.value to it.index }
        val matchedTools = if (q.isBlank()) emptyList() else {
            ToolRegistry.allTools.mapNotNull { entry ->
                val isPinned = entry.id in pinnedSet ||
                    (entry.id == "transfer_hub" && "transfer" in pinnedSet) ||
                    (entry.id == "apps_store" && "apps" in pinnedSet)
                val score = entry.searchScore(
                    normalizedQuery = q,
                    isPinned = isPinned,
                    isFavorite = entry.id in resolvedFavorites,
                    recentRankIndex = recentIndexById[entry.id] ?: -1
                )
                if (score > 0) entry to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
        val matchedApps = if (q.isBlank()) emptyList() else visibleCatalog.filter {
            it.entity.name.lowercase().contains(q) ||
                it.entity.description.lowercase().contains(q) ||
                it.entity.category.lowercase().contains(q)
        }
        val matchedSettings = if (q.isBlank()) emptyList() else settingsSearchIndex.filter {
            it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }

        val droppedProducts = trackedProducts.mapNotNull { p ->
            val cur = p.currentPrice
            val prev = p.previousPrice
            if (cur != null && prev != null && cur < prev) {
                val pct = PriceParsingAndAlertRules.computeDropPercent(prev, cur)
                if (pct > 0) p to pct else null
            } else {
                null
            }
        }
        val topDrop = droppedProducts.maxByOrNull { it.second }
        val priceTrackerSummary = PriceTrackerDashboardSummary(
            trackedCount = trackedProducts.size,
            watchlistCount = trackedProducts.count { it.isWatchlisted },
            droppedCount = droppedProducts.size,
            targetReachedCount = trackedProducts.count {
                val target = it.targetPrice
                val cur = it.currentPrice
                target != null && cur != null && cur <= target
            },
            topDropTitle = topDrop?.first?.title,
            topDropPct = topDrop?.second ?: 0,
            topDropPriceLabel = topDrop?.first?.let { item ->
                item.currentPrice?.let { priceVal ->
                    val nf = java.text.NumberFormat.getNumberInstance(java.util.Locale("en", "IN")).apply {
                        maximumFractionDigits = 0
                    }
                    "${item.currencySymbol}${nf.format(kotlin.math.round(priceVal))}"
                }
            }
        )

        val recentTools = if (settings.saveRecentHistory) {
            settings.recentToolIds
                .mapNotNull { ToolRegistry.findById(it) }
                .distinctBy { it.id }
                .take(5)
        } else {
            emptyList()
        }

        val frequentTools = if (settings.saveRecentHistory) {
            val frequentFromCounts = settings.toolUsageCounts.entries
                .sortedByDescending { it.value }
                .mapNotNull { ToolRegistry.findById(it.key) }
                .take(5)
            frequentFromCounts.ifEmpty { recentTools }
        } else {
            emptyList()
        }

        val favoriteTools = resolvedFavorites
            .mapNotNull { ToolRegistry.findById(it) }
            .sortedBy { it.name }

        val cachedBanner = parseCachedSummary(settings.cachedDashboardSummaryJson)

        val wallpapersSummary = WallpapersDashboardSummary(
            cachedCount = wallpapers.size,
            favoritesCount = wallpapers.count { it.isFavorite },
            downloadedCount = wallpapers.count { !it.localFileUri.isNullOrBlank() },
            dailyNewCount = wallpapers.count { it.isDailyNew },
            spotlightTitle = wallpapers.firstOrNull()?.title
        )

        DashboardUiState(
            snapshot = snap,
            liveRefreshInfo = liveRefresh,
            cachedSummary = cachedBanner,
            isLoaded = loaded,
            searchQuery = query,
            updatesCount = updatesCount,
            expandedCategory = settings.lastExpandedToolCategory,
            priceTrackerSummary = priceTrackerSummary,
            wallpapersSummary = wallpapersSummary,
            recentTools = recentTools,
            frequentTools = frequentTools,
            favoriteTools = favoriteTools,
            favoriteToolIds = resolvedFavorites,
            matchedTools = matchedTools,
            matchedApps = matchedApps,
            matchedSettings = matchedSettings,
            vpnStage = liveBundle.vpnStage,
            vpnServer = liveBundle.vpnServer,
            vpnTraffic = liveBundle.vpnTraffic,
            pcLinkState = liveBundle.pcState
        )
    }.flowOn(Dispatchers.Default)
        .catch { emit(DashboardUiState()) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardUiState()
        )

    private data class LiveConnectionStatusBundle(
        val vpnStage: VpnConnectionStage,
        val vpnServer: VpnServer?,
        val vpnTraffic: VpnTrafficStats,
        val pcState: PcLinkState
    )

    val userSettings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .catch { emit(UserSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    init {
        // Defer non-critical catalog seeding & telemetry polling past first frame for instant open
        viewModelScope.launch(Dispatchers.IO + bgExceptionHandler) {
            delay(400L)
            runCatching { PcLinkController.ensureLoaded(context) }
            runCatching { vpnController.bindIfServiceRunning() }
            delay(400L)
            runCatching { storeRepository.ensureCatalogSeeded() }
        }
        viewModelScope.launch(Dispatchers.IO + bgExceptionHandler) {
            delay(60L)
            var cachedOnce = false
            while (isActive) {
                dashboardActiveFlow.first { it }
                val live = runCatching { collector.collectSnapshot() }.getOrNull()
                if (live != null) {
                    snapshotFlow.value = live
                    loadedFlow.value = true
                    if (!cachedOnce) {
                        cachedOnce = true
                        persistSummaryCache(live)
                    }
                }
                delay(2_500L)
            }
        }
    }

    fun setDashboardActive(active: Boolean) {
        dashboardActiveFlow.value = active
    }

    fun onSearchQueryChange(query: String) {
        searchQueryFlow.value = query
    }

    fun connectQuickVpn() {
        viewModelScope.launch(Dispatchers.IO + bgExceptionHandler) {
            vpnController.connectQuickFromBackground()
        }
    }

    fun disconnectVpn() {
        vpnController.disconnect(userInitiated = true)
    }

    fun toggleCategory(category: ToolCategory) {
        viewModelScope.launch {
            val current = userSettings.value.lastExpandedToolCategory
            val next = if (current.equals(category.name, ignoreCase = true)) "" else category.name
            preferencesRepository.setLastExpandedToolCategory(next)
        }
    }

    fun recordToolOpened(toolId: String) {
        if (!userSettings.value.saveRecentHistory) return
        viewModelScope.launch {
            preferencesRepository.recordRecentTool(toolId)
        }
    }

    fun toggleFavoriteTool(toolId: String) {
        val nextWanted = toolId !in uiState.value.favoriteToolIds
        optimisticFavoriteTogglesFlow.update { it + (toolId to nextWanted) }
        viewModelScope.launch {
            try {
                preferencesRepository.toggleFavoriteTool(toolId)
            } catch (_: Throwable) {
                // Roll back optimistic toggle on persistence failure
            } finally {
                optimisticFavoriteTogglesFlow.update { it - toolId }
            }
        }
    }

    fun setThemeMode(mode: com.example.ui.theme.AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setAccent(accent: com.example.ui.theme.AppAccent) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColorEnabled(false)
            preferencesRepository.setAccent(accent)
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColorEnabled(enabled)
        }
    }

    fun setQuickAccessIds(ids: List<String>) {
        viewModelScope.launch {
            preferencesRepository.setQuickAccessIds(ids)
        }
    }

    fun togglePinToHomeFavorites(toolId: String) {
        viewModelScope.launch {
            val normalizedId = when (toolId) {
                "transfer_hub" -> "transfer"
                "apps_store" -> "apps"
                else -> toolId
            }
            val current = userSettings.value.quickAccessIds
                .ifEmpty { UserSettings.DEFAULT_QUICK_ACCESS_IDS }
                .toMutableList()
            val existingIdx = current.indexOfFirst { it == toolId || it == normalizedId }
            if (existingIdx >= 0) {
                if (current.size > 1) {
                    current.removeAt(existingIdx)
                    preferencesRepository.setQuickAccessIds(current)
                }
            } else {
                val updated = (listOf(normalizedId) + current).distinct().take(HomeQuickToolsCatalog.MAX_USEFUL_TOOLS)
                preferencesRepository.setQuickAccessIds(updated)
                if (toolId !in userSettings.value.favoriteToolIds) {
                    preferencesRepository.toggleFavoriteTool(toolId)
                }
            }
        }
    }

    private suspend fun persistSummaryCache(snap: DeviceDashboardSnapshot) {
        runCatching {
            val refresh = liveRefreshFlow.value
            val json = JSONObject().apply {
                put("batPct", snap.battery.percentage)
                put("batTemp", snap.battery.temperatureC.toDouble())
                put("batStatus", snap.battery.statusText)
                put("ramPct", (snap.ram.usedFraction * 100).toInt())
                put("stgPct", (snap.storage.internalUsedFraction * 100).toInt())
                put("cpuPct", snap.cpu.cpuLoadPercent ?: 0)
                put("hz", refresh.currentHz)
                put("maxHz", refresh.maxHz)
            }.toString()
            preferencesRepository.setCachedDashboardSummary(json)
        }
    }

    private fun parseCachedSummary(raw: String): CachedSummaryBanner? {
        if (raw.isBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val hz = o.optInt("hz", 60)
            CachedSummaryBanner(
                batteryPct = o.optInt("batPct", 0),
                batteryTempC = o.optDouble("batTemp", 0.0).toFloat(),
                batteryStatus = o.optString("batStatus", ""),
                ramUsedPct = o.optInt("ramPct", 0),
                storageUsedPct = o.optInt("stgPct", 0),
                cpuUsedPct = o.optInt("cpuPct", 0),
                refreshHz = hz,
                maxRefreshHz = o.optInt("maxHz", hz)
            )
        }.getOrNull()
    }
}
