package com.example.feature.dashboard

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.store.AppInstallStatus
import com.example.feature.store.StoreAppItem
import com.example.feature.store.StoreRepository
import com.example.feature.tools.ToolCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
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
    val storageFreeLabel: String = "",
    val refreshHz: Int = 60,
    val maxRefreshHz: Int = 60
)

@Immutable
data class DashboardUiState(
    val snapshot: DeviceDashboardSnapshot = DeviceDashboardSnapshot(),
    val cachedSummary: CachedSummaryBanner? = null,
    val isLoaded: Boolean = false,
    val searchQuery: String = "",
    val updatesCount: Int = 0,
    val expandedCategory: String = "",
    val recentTools: List<ToolRegistryEntry> = emptyList(),
    val frequentTools: List<ToolRegistryEntry> = emptyList(),
    val favoriteTools: List<ToolRegistryEntry> = emptyList(),
    val favoriteToolIds: Set<String> = emptySet(),
    val matchedTools: List<ToolRegistryEntry> = emptyList(),
    val matchedApps: List<StoreAppItem> = emptyList(),
    val matchedSettings: List<SettingSearchItem> = emptyList()
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val collector: DeviceStatsCollector,
    private val storeRepository: StoreRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val snapshotFlow = MutableStateFlow(DeviceDashboardSnapshot())
    private val loadedFlow = MutableStateFlow(false)
    private val searchQueryFlow = MutableStateFlow("")

    private val settingsSearchIndex = listOf(
        SettingSearchItem("widgets", "Home screen widgets", "Preview & add Small, Medium and Large widgets", route = "widgets"),
        SettingSearchItem("theme", "Theme & color studio", "System, Light, Dark, AMOLED and Material You dynamic color", route = "settings?category=APPEARANCE"),
        SettingSearchItem("simple_mode", "Simple mode", "Show only Favorites and the 3 hero categories on Home", route = "settings?category=DISPLAY_PERFORMANCE"),
        SettingSearchItem("refresh_rate", "Display refresh rate", "Auto / 60 / 90 / 120 / 144 Hz selector", route = "settings?category=DISPLAY_PERFORMANCE"),
        SettingSearchItem("github_token", "Personal GitHub token", "Encrypted token in DataStore for higher search rate limits", route = "settings?category=APPS_DOWNLOADS"),
        SettingSearchItem("updates", "Update schedule", "Auto-check interval, Wi-Fi only and charging only", route = "settings?category=UPDATES_NOTIFICATIONS"),
        SettingSearchItem("battery_alerts", "Battery alerts", "Charge level reminder and high temperature alert", route = "settings?category=BATTERY_DEVICE"),
        SettingSearchItem("backup_settings", "Backup & restore settings", "Export or import A2Z DroidHub settings as JSON", route = "settings?category=STORAGE_DATA"),
        SettingSearchItem("storage_cache", "Download location & cache", "Manage APK downloads folder and clear cache", route = "settings?category=STORAGE_DATA"),
        SettingSearchItem("whats_new_v2", "What's new in 2.0", "View the DroidHub 2.0 highlights and new features", route = "whats_new_v2"),
        SettingSearchItem("about_community", "About & Community", "WhatsApp Community, licenses and developer profile", route = "settings?category=ABOUT_COMMUNITY")
    )

    val uiState: StateFlow<DashboardUiState> = combine(
        snapshotFlow,
        loadedFlow,
        searchQueryFlow,
        combine(storeRepository.observeCatalog(), storeRepository.observeSavedApps()) { cat, saved -> cat to saved },
        preferencesRepository.settingsFlow
    ) { snap, loaded, query, catalogAndSaved, settings ->
        val (catalog, savedApps) = catalogAndSaved
        val visibleCatalog = catalog.filterNot { it.entity.hiddenFromMainList }
        val updatesCount = visibleCatalog.count { it.hasActiveUpdate } + savedApps.count { it.hasActiveUpdate }
        val q = query.trim().lowercase()

        val matchedTools = if (q.isBlank()) emptyList() else ToolRegistry.allTools.filter {
            it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.category.title.lowercase().contains(q)
        }
        val matchedApps = if (q.isBlank()) emptyList() else visibleCatalog.filter {
            it.entity.name.lowercase().contains(q) ||
                it.entity.description.lowercase().contains(q) ||
                it.entity.category.lowercase().contains(q)
        }
        val matchedSettings = if (q.isBlank()) emptyList() else settingsSearchIndex.filter {
            it.title.lowercase().contains(q) || it.subtitle.lowercase().contains(q)
        }

        val recentTools = settings.recentToolIds
            .mapNotNull { ToolRegistry.findById(it) }
            .distinctBy { it.id }
            .take(5)

        val frequentFromCounts = settings.toolUsageCounts.entries
            .sortedByDescending { it.value }
            .mapNotNull { ToolRegistry.findById(it.key) }
            .take(5)
        val frequentTools = frequentFromCounts.ifEmpty { recentTools }

        val favoriteTools = settings.favoriteToolIds
            .mapNotNull { ToolRegistry.findById(it) }
            .sortedBy { it.name }

        val cachedBanner = parseCachedSummary(settings.cachedDashboardSummaryJson)

        DashboardUiState(
            snapshot = snap,
            cachedSummary = cachedBanner,
            isLoaded = loaded,
            searchQuery = query,
            updatesCount = updatesCount,
            expandedCategory = settings.lastExpandedToolCategory,
            recentTools = recentTools,
            frequentTools = frequentTools,
            favoriteTools = favoriteTools,
            favoriteToolIds = settings.favoriteToolIds,
            matchedTools = matchedTools,
            matchedApps = matchedApps,
            matchedSettings = matchedSettings
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DashboardUiState()
    )

    val userSettings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            storeRepository.ensureCatalogSeeded()
        }
        viewModelScope.launch(Dispatchers.Default) {
            var cachedOnce = false
            while (isActive) {
                val live = collector.collectSnapshot()
                snapshotFlow.value = live
                loadedFlow.value = true
                if (!cachedOnce) {
                    cachedOnce = true
                    persistSummaryCache(live)
                }
                delay(2_000L)
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQueryFlow.value = query
    }

    fun toggleCategory(category: ToolCategory) {
        viewModelScope.launch {
            val current = userSettings.value.lastExpandedToolCategory
            val next = if (current.equals(category.name, ignoreCase = true)) "" else category.name
            preferencesRepository.setLastExpandedToolCategory(next)
        }
    }

    fun recordToolOpened(toolId: String) {
        viewModelScope.launch {
            preferencesRepository.recordRecentTool(toolId)
        }
    }

    fun toggleFavoriteTool(toolId: String) {
        viewModelScope.launch {
            preferencesRepository.toggleFavoriteTool(toolId)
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

    private suspend fun persistSummaryCache(snap: DeviceDashboardSnapshot) {
        runCatching {
            val json = JSONObject().apply {
                put("batPct", snap.battery.percentage)
                put("batTemp", snap.battery.temperatureC.toDouble())
                put("batStatus", snap.battery.statusText)
                put("ramPct", (snap.ram.usedFraction * 100).toInt())
                put("hz", snap.device.refreshInfo.currentHz)
                put("maxHz", snap.device.refreshInfo.maxHz)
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
                refreshHz = hz,
                maxRefreshHz = o.optInt("maxHz", hz)
            )
        }.getOrNull()
    }
}
