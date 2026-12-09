package com.example.feature.tools.wallpapers

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.data.local.WallpaperCollectionEntity
import com.example.data.local.WallpaperDao
import com.example.data.local.WallpaperEntity
import com.example.data.local.WallpaperHistoryEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@Immutable
data class WallpaperUiState(
    val activeTab: WallpaperSubTab = WallpaperSubTab.DISCOVER,
    val selectedCategory: WallpaperCategory = WallpaperCategory.ALL,
    val feedMode: WallpaperFeedMode = WallpaperFeedMode.DAILY_NEW,
    val qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
    val orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.ALL,
    val searchQuery: String = "",
    val isSearchExpanded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 1,
    val activeSourceNote: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isApplying: Boolean = false,
    val selectedWallpaperId: String? = null,
    val sourceHealth: List<SourceHealthStatus> = emptyList()
)

@HiltViewModel
class WallpaperViewModel @Inject constructor(
    private val apiProviders: WallpaperApiProviders,
    private val wallpaperDao: WallpaperDao,
    private val managerHelper: WallpaperManagerHelper,
    private val preferencesRepository: PreferencesRepository,
    private val workManager: WorkManager,
    private val notificationManager: WallpaperNotificationManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(WallpaperUiState(sourceHealth = apiProviders.getHealthSnapshot()))
    val uiState: StateFlow<WallpaperUiState> = _uiState

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val allWallpapers: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeAllWallpapers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentlyViewed: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeRecentlyViewed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadedWallpapers: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeDownloaded()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val collections: StateFlow<List<WallpaperCollectionEntity>> = wallpaperDao.observeCollections()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val historyEvents: StateFlow<List<WallpaperHistoryEntity>> = wallpaperDao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadProgress: StateFlow<Map<String, Float>> = managerHelper.downloadProgress

    val filteredFeedWallpapers: StateFlow<List<WallpaperEntity>> = combine(
        allWallpapers,
        _uiState
    ) { items, ui ->
        val q = ui.searchQuery.trim().lowercase()
        val base = items.filter { item ->
            val catMatch = ui.selectedCategory == WallpaperCategory.ALL ||
                item.category.equals(ui.selectedCategory.displayName, ignoreCase = true)
            val queryMatch = q.isBlank() ||
                item.title.lowercase().contains(q) ||
                item.category.lowercase().contains(q) ||
                item.tagsCsv.lowercase().contains(q) ||
                item.author.lowercase().contains(q)
            val qualityMatch = WallpaperParsingAndValidation.matchesQualityFilter(item, ui.qualityFilter)
            val orientationMatch = WallpaperParsingAndValidation.matchesOrientation(item.width, item.height, ui.orientationFilter)
            catMatch && queryMatch && qualityMatch && orientationMatch
        }
        when (ui.feedMode) {
            WallpaperFeedMode.DAILY_NEW -> base.sortedWith(
                compareByDescending<WallpaperEntity> { it.isDailyNew }
                    .thenByDescending { it.cachedAtMs }
                    .thenByDescending { it.popularityScore }
            )
            WallpaperFeedMode.TRENDING -> base.sortedWith(
                compareByDescending<WallpaperEntity> { it.isTrending }
                    .thenByDescending { it.popularityScore }
            )
            WallpaperFeedMode.LATEST -> base.sortedByDescending { it.cachedAtMs }
            WallpaperFeedMode.POPULAR -> base.sortedByDescending { it.popularityScore }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val selectedWallpaper: StateFlow<WallpaperEntity?> = combine(
        allWallpapers,
        _uiState
    ) { items, ui ->
        val id = ui.selectedWallpaperId ?: return@combine null
        items.firstOrNull { it.id == id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            notificationManager.ensureChannel()
            val cached = wallpaperDao.getAllWallpapers()
            if (cached.isEmpty()) {
                refreshFeed(resetPage = true)
            }
        }
    }

    fun selectTab(tab: WallpaperSubTab) {
        _uiState.value = _uiState.value.copy(activeTab = tab)
    }

    fun toggleSearchBar() {
        val next = !_uiState.value.isSearchExpanded
        _uiState.value = _uiState.value.copy(
            isSearchExpanded = next,
            searchQuery = if (!next) "" else _uiState.value.searchQuery
        )
    }

    fun onSearchQueryChange(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun submitSearch() {
        refreshFeed(resetPage = true)
    }

    fun selectCategory(category: WallpaperCategory, switchToDiscover: Boolean = false) {
        _uiState.value = _uiState.value.copy(
            selectedCategory = category,
            activeTab = if (switchToDiscover) WallpaperSubTab.DISCOVER else _uiState.value.activeTab
        )
        refreshFeed(resetPage = true)
    }

    fun selectFeedMode(mode: WallpaperFeedMode) {
        _uiState.value = _uiState.value.copy(feedMode = mode)
        refreshFeed(resetPage = true)
    }

    fun selectQualityFilter(quality: WallpaperQualityFilter) {
        _uiState.value = _uiState.value.copy(qualityFilter = quality)
        refreshFeed(resetPage = true)
    }

    fun selectOrientationFilter(orientation: WallpaperOrientationFilter) {
        _uiState.value = _uiState.value.copy(orientationFilter = orientation)
    }

    fun refreshFeed(resetPage: Boolean = true) {
        val cur = _uiState.value
        val nextPage = if (resetPage) 1 else cur.currentPage + 1
        viewModelScope.launch(Dispatchers.IO) {
            if (settings.value.offlineModeEnabled) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    activeSourceNote = "Offline mode active · showing cached wallpapers"
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(
                isLoading = resetPage,
                isLoadingMore = !resetPage,
                errorMessage = null
            )
            val outcome = apiProviders.fetchFeed(
                category = cur.selectedCategory,
                feedMode = cur.feedMode,
                query = cur.searchQuery,
                page = nextPage,
                qualityFilter = cur.qualityFilter,
                orientationFilter = cur.orientationFilter
            )
            if (outcome.items.isNotEmpty()) {
                val existingById = wallpaperDao.getAllWallpapers().associateBy { it.id }
                val merged = outcome.items.map { fresh ->
                    val old = existingById[fresh.id]
                    if (old != null) {
                        fresh.copy(
                            isFavorite = old.isFavorite,
                            collectionId = old.collectionId,
                            lastViewedAtMs = old.lastViewedAtMs,
                            viewCount = old.viewCount,
                            localFileUri = old.localFileUri,
                            localFileName = old.localFileName,
                            downloadedAtMs = old.downloadedAtMs,
                            appliedTarget = old.appliedTarget,
                            appliedAtMs = old.appliedAtMs
                        )
                    } else fresh
                }
                wallpaperDao.upsertAll(merged)
                preferencesRepository.setWallpaperSettings(lastSyncMs = System.currentTimeMillis())
            }
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                currentPage = if (outcome.items.isNotEmpty()) nextPage else cur.currentPage,
                activeSourceNote = outcome.note,
                errorMessage = if (outcome.items.isEmpty() && allWallpapers.value.isEmpty()) outcome.note else null,
                sourceHealth = outcome.healthSnapshot
            )
        }
    }

    fun pickRandomWallpaper() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val localPool = filteredFeedWallpapers.value.ifEmpty { allWallpapers.value }
            val outcome = if (!settings.value.offlineModeEnabled) {
                apiProviders.fetchRandomBatch(
                    category = _uiState.value.selectedCategory,
                    qualityFilter = _uiState.value.qualityFilter
                )
            } else {
                WallpaperFetchOutcome(emptyList(), null, apiProviders.getHealthSnapshot())
            }

            val chosen = if (outcome.items.isNotEmpty()) {
                val existingById = wallpaperDao.getAllWallpapers().associateBy { it.id }
                val merged = outcome.items.map { fresh ->
                    val old = existingById[fresh.id]
                    if (old != null) fresh.copy(
                        isFavorite = old.isFavorite,
                        collectionId = old.collectionId,
                        lastViewedAtMs = old.lastViewedAtMs,
                        viewCount = old.viewCount,
                        localFileUri = old.localFileUri,
                        localFileName = old.localFileName,
                        downloadedAtMs = old.downloadedAtMs,
                        appliedTarget = old.appliedTarget,
                        appliedAtMs = old.appliedAtMs
                    ) else fresh
                }
                wallpaperDao.upsertAll(merged)
                merged.random()
            } else {
                localPool.randomOrNull()
            }

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                sourceHealth = apiProviders.getHealthSnapshot(),
                activeSourceNote = outcome.note.ifBlank { _uiState.value.activeSourceNote }
            )
            if (chosen != null) {
                openWallpaper(chosen)
            } else {
                _uiState.value = _uiState.value.copy(statusMessage = "No wallpapers available yet. Check internet and tap Refresh.")
            }
        }
    }

    fun openWallpaper(wallpaper: WallpaperEntity) {
        _uiState.value = _uiState.value.copy(selectedWallpaperId = wallpaper.id)
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.recordViewed(wallpaper.id)
            wallpaperDao.insertHistory(
                WallpaperHistoryEntity(
                    wallpaperId = wallpaper.id,
                    title = wallpaper.title,
                    thumbUrl = wallpaper.thumbUrl,
                    category = wallpaper.category,
                    sourceProvider = wallpaper.sourceProvider,
                    eventType = "VIEWED",
                    detail = WallpaperParsingAndValidation.formatResolutionLabel(wallpaper.width, wallpaper.height)
                )
            )
        }
    }

    fun openWallpaperById(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val found = wallpaperDao.getById(id)
            if (found != null) {
                openWallpaper(found)
            }
        }
    }

    fun closeViewer() {
        _uiState.value = _uiState.value.copy(selectedWallpaperId = null)
    }

    fun toggleFavorite(wallpaper: WallpaperEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val next = !wallpaper.isFavorite
            wallpaperDao.setFavorite(wallpaper.id, next)
            _uiState.value = _uiState.value.copy(
                statusMessage = if (next) "Saved to Favorites" else "Removed from Favorites"
            )
        }
    }

    fun createCollection(name: String) {
        val clean = name.trim().take(36)
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.upsertCollection(
                WallpaperCollectionEntity(
                    id = "col_${UUID.randomUUID().toString().take(8)}",
                    name = clean
                )
            )
            _uiState.value = _uiState.value.copy(statusMessage = "Collection \"$clean\" created")
        }
    }

    fun assignToCollection(wallpaper: WallpaperEntity, collectionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.assignToCollection(wallpaper.id, collectionId)
            val colName = collections.value.firstOrNull { it.id == collectionId }?.name ?: "Collection"
            _uiState.value = _uiState.value.copy(statusMessage = "Added to $colName")
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.detachCollection(collectionId)
            wallpaperDao.deleteCollection(collectionId)
            _uiState.value = _uiState.value.copy(statusMessage = "Collection deleted")
        }
    }

    fun downloadWallpaper(wallpaper: WallpaperEntity) {
        viewModelScope.launch {
            val res = managerHelper.downloadWallpaper(wallpaper)
            _uiState.value = _uiState.value.copy(
                statusMessage = res.fold(
                    onSuccess = { "Saved to Pictures/A2Z DroidHub Wallpapers" },
                    onFailure = { "Download failed: ${it.message ?: "Network error"}" }
                )
            )
        }
    }

    fun deleteDownloadedWallpaper(wallpaper: WallpaperEntity) {
        viewModelScope.launch {
            val res = managerHelper.deleteDownloadedWallpaper(wallpaper)
            _uiState.value = _uiState.value.copy(
                statusMessage = res.fold(
                    onSuccess = { "Removed downloaded wallpaper" },
                    onFailure = { "Delete failed: ${it.message}" }
                )
            )
        }
    }

    fun applyWallpaper(wallpaper: WallpaperEntity, target: WallpaperTarget) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isApplying = true)
            val res = managerHelper.applyWallpaper(wallpaper, target)
            _uiState.value = _uiState.value.copy(
                isApplying = false,
                statusMessage = res.fold(
                    onSuccess = { "Applied to ${target.label}" },
                    onFailure = { "Could not apply wallpaper: ${it.message ?: "Try again"}" }
                )
            )
        }
    }

    fun updateWallpaperSettings(
        dailySyncEnabled: Boolean? = null,
        dailyNotifEnabled: Boolean? = null,
        wifiOnly: Boolean? = null,
        defaultQuality: String? = null,
        autoApplyTarget: String? = null,
        lowDataMode: Boolean? = null,
        enabledSourcesCsv: String? = null
    ) {
        viewModelScope.launch {
            preferencesRepository.setWallpaperSettings(
                dailySyncEnabled = dailySyncEnabled,
                dailyNotifEnabled = dailyNotifEnabled,
                wifiOnly = wifiOnly,
                defaultQuality = defaultQuality,
                autoApplyTarget = autoApplyTarget,
                lowDataMode = lowDataMode,
                enabledSourcesCsv = enabledSourcesCsv
            )
            val snap = preferencesRepository.getSnapshot()
            WallpaperSyncWorker.schedule(
                workManager = workManager,
                enabled = snap.wallpaperDailySyncEnabled,
                wifiOnly = snap.wallpaperWifiOnly
            )
        }
    }

    fun triggerManualDailyNotificationTest() {
        viewModelScope.launch {
            val pick = filteredFeedWallpapers.value.firstOrNull() ?: allWallpapers.value.firstOrNull()
            if (pick != null) {
                notificationManager.notifyDailyWallpaper(pick, filteredFeedWallpapers.value.size)
                _uiState.value = _uiState.value.copy(statusMessage = "Daily wallpaper notification sent")
            } else {
                _uiState.value = _uiState.value.copy(statusMessage = "Load wallpapers first to preview notification")
            }
        }
    }

    fun clearTransientCache() {
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.clearTransientCache()
            managerHelper.clearImageCaches()
            _uiState.value = _uiState.value.copy(statusMessage = "Cleared transient wallpaper & image cache (favorites & downloads kept)")
        }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.clearHistory()
            _uiState.value = _uiState.value.copy(statusMessage = "Cleared wallpaper history log")
        }
    }

    fun consumeStatusMessage() {
        _uiState.value = _uiState.value.copy(statusMessage = null)
    }
}
