package com.example.feature.tools.wallpapers

import android.content.Context
import android.content.Intent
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
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

@Immutable
data class WallpaperUiState(
    val activeTab: WallpaperSubTab = WallpaperSubTab.DISCOVER,
    val savedSectionTab: SavedSectionTab = SavedSectionTab.FAVORITES,
    val selectedCategory: WallpaperCategory = WallpaperCategory.ALL,
    val feedMode: WallpaperFeedMode = WallpaperFeedMode.TRENDING,
    val qualityFilter: WallpaperQualityFilter = WallpaperQualityFilter.ALL,
    val orientationFilter: WallpaperOrientationFilter = WallpaperOrientationFilter.ALL,
    val searchQuery: String = "",
    val searchFilterNotice: String? = null,
    val isSearchOverlayOpen: Boolean = false,
    val isSearching: Boolean = false,
    val searchResults: List<WallpaperEntity> = emptyList(),
    val activeCategoryDetail: WallpaperCategory? = null,
    val categoryDetailSort: CategoryDetailSort = CategoryDetailSort.TRENDING_TODAY,
    val categoryDetailPage: Int = 1,
    val isCategoryDetailLoading: Boolean = false,
    val isCategoryDetailLoadingMore: Boolean = false,
    val dailySpotlightItems: List<WallpaperEntity> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val currentPage: Int = 1,
    val activeSourceNote: String = "",
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val isApplying: Boolean = false,
    val isPreparingShareOrCrop: Boolean = false,
    val selectedWallpaperId: String? = null,
    val viewerListIds: List<String> = emptyList(),
    val brokenWallpaperIds: Set<String> = emptySet(),
    val cacheSizeBytes: Long = 0L,
    val sourceHealth: List<SourceHealthStatus> = emptyList()
)

@HiltViewModel
class WallpaperViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val apiProviders: WallpaperApiProviders,
    private val wallpaperDao: WallpaperDao,
    private val managerHelper: WallpaperManagerHelper,
    private val preferencesRepository: PreferencesRepository,
    private val workManager: WorkManager,
    private val notificationManager: WallpaperNotificationManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(WallpaperUiState(sourceHealth = apiProviders.getHealthSnapshot()))
    val uiState: StateFlow<WallpaperUiState> = _uiState

    private var searchDebounceJob: Job? = null

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    val allWallpapers: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeAllWallpapers()
        .map { list -> list.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeFavorites()
        .map { list -> list.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentlyViewed: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeRecentlyViewed()
        .map { list -> list.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadedWallpapers: StateFlow<List<WallpaperEntity>> = wallpaperDao.observeDownloaded()
        .map { list -> list.filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) } }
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
        val broken = ui.brokenWallpaperIds
        val base = items.filter { item ->
            if (item.id in broken || !WallpaperSfwGuard.isSafeWallpaper(item)) return@filter false
            val catMatch = WallpaperCategory.matchesEntity(ui.selectedCategory, item.category)
            val qualityMatch = WallpaperParsingAndValidation.matchesQualityFilter(item, ui.qualityFilter)
            val orientationMatch = WallpaperParsingAndValidation.matchesOrientation(item.width, item.height, ui.orientationFilter)
            catMatch && qualityMatch && orientationMatch
        }
        sortByFeedMode(base, ui.feedMode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categoryDetailWallpapers: StateFlow<List<WallpaperEntity>> = combine(
        allWallpapers,
        _uiState
    ) { items, ui ->
        val cat = ui.activeCategoryDetail ?: return@combine emptyList()
        val broken = ui.brokenWallpaperIds
        val filtered = items.filter { item ->
            item.id !in broken &&
                WallpaperSfwGuard.isSafeWallpaper(item) &&
                WallpaperCategory.matchesEntity(cat, item.category)
        }
        sortByFeedMode(filtered, ui.categoryDetailSort.feedMode)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val viewerWallpapers: StateFlow<List<WallpaperEntity>> = combine(
        allWallpapers,
        _uiState
    ) { items, ui ->
        val selectedId = ui.selectedWallpaperId ?: return@combine emptyList()
        val byId = items.associateBy { it.id }
        val broken = ui.brokenWallpaperIds
        val resolved = ui.viewerListIds
            .mapNotNull { id -> byId[id] }
            .filter { it.id !in broken || it.id == selectedId }
        if (resolved.any { it.id == selectedId }) {
            resolved
        } else {
            val single = byId[selectedId]
            if (single != null) listOf(single) + resolved else resolved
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
        viewModelScope.launch(Dispatchers.IO) {
            notificationManager.ensureChannel()
            apiProviders.invalidateStaleFeedCacheIfNeeded()

            // Permanently purge any unsafe or legacy uncurated "Anime" entries cached in Room
            val existingRoom = wallpaperDao.getAllWallpapers()
            val toPurgeIds = existingRoom
                .filter { WallpaperSfwGuard.shouldPurgeCachedEntity(it) }
                .map { it.id }
            if (toPurgeIds.isNotEmpty()) {
                toPurgeIds.chunked(200).forEach { chunk -> wallpaperDao.deleteByIds(chunk) }
            }

            // Always ensure curated 100% SFW Male Anime portrait artworks are seeded
            val curatedMaleAnime = WallpaperSfwGuard.curatedMaleAnimeWallpapers(appContext.packageName)
            upsertPreservingUserFlags(curatedMaleAnime)

            val snap = runCatching { preferencesRepository.getSnapshot() }.getOrNull()
            val sanitizedRecents = parseRecentSearches(snap?.wallpaperRecentSearchesCsv.orEmpty())
            if (snap != null && sanitizedRecents.joinToString(",") != snap.wallpaperRecentSearchesCsv) {
                preferencesRepository.setWallpaperSettings(recentSearchesCsv = sanitizedRecents.joinToString(","))
            }

            val enabledSources = apiProviders.parseEnabledSources(snap?.wallpaperEnabledSourcesCsv.orEmpty())
            val cacheBytes = managerHelper.getCacheSizeBytes()

            // Instant cache-first hydration: load local JSON spotlight + feed cache right away
            val cachedSpotlight = apiProviders.readDailySpotlightCache()
                .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
            var roomItems = wallpaperDao.getAllWallpapers()
                .filter { !WallpaperSfwGuard.shouldPurgeCachedEntity(it) }
            if (roomItems.size <= curatedMaleAnime.size) {
                val localFeed = apiProviders.readLocalFeedCache(
                    WallpaperCategory.ALL,
                    WallpaperFeedMode.TRENDING,
                    ""
                )
                val seed = (curatedMaleAnime + cachedSpotlight + localFeed)
                    .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
                    .distinctBy { it.id }
                if (seed.isNotEmpty()) {
                    wallpaperDao.upsertAll(seed)
                    roomItems = seed
                }
            }

            _uiState.value = _uiState.value.copy(
                dailySpotlightItems = cachedSpotlight.ifEmpty {
                    roomItems.filter { it.isTrending }.take(8).ifEmpty { roomItems.take(6) }
                },
                cacheSizeBytes = cacheBytes,
                sourceHealth = apiProviders.getHealthSnapshot(enabledSources)
            )

            // Auto-refresh silently when daily date changes or cache was purged/empty
            val today = todayDateKey()
            val dateChanged = snap?.wallpaperLastDailyDate != today
            val shouldRefreshFeed = roomItems.size <= curatedMaleAnime.size || dateChanged || toPurgeIds.isNotEmpty()
            val shouldRefreshSpotlight = cachedSpotlight.isEmpty() || dateChanged || toPurgeIds.isNotEmpty()

            if (snap?.offlineModeEnabled != true) {
                if (shouldRefreshSpotlight) {
                    launch { refreshDailySpotlightSilent(snap?.wallpaperLowDataMode ?: true, today) }
                }
                if (shouldRefreshFeed) {
                    refreshFeed(resetPage = true, silent = roomItems.size > curatedMaleAnime.size)
                }
            }
        }
    }

    private suspend fun refreshDailySpotlightSilent(lowDataMode: Boolean, today: String) {
        val fresh = apiProviders.fetchDailyTrendingCarousel(lowDataMode = lowDataMode)
            .filter { WallpaperSfwGuard.isSafeWallpaper(it) }
        if (fresh.isNotEmpty()) {
            upsertPreservingUserFlags(fresh)
            preferencesRepository.setWallpaperSettings(lastDailyDate = today)
            _uiState.value = _uiState.value.copy(
                dailySpotlightItems = fresh.filter { it.id !in _uiState.value.brokenWallpaperIds },
                cacheSizeBytes = managerHelper.getCacheSizeBytes()
            )
        }
    }

    fun selectTab(tab: WallpaperSubTab) {
        if (tab == WallpaperSubTab.SETTINGS) {
            refreshCacheSize()
        }
        val mappedTab = if (tab == WallpaperSubTab.HISTORY) WallpaperSubTab.COLLECTIONS else tab
        val savedTab = if (tab == WallpaperSubTab.HISTORY) SavedSectionTab.HISTORY else _uiState.value.savedSectionTab
        _uiState.value = _uiState.value.copy(
            activeTab = mappedTab,
            savedSectionTab = savedTab,
            activeCategoryDetail = if (mappedTab != WallpaperSubTab.CATEGORIES) null else _uiState.value.activeCategoryDetail
        )
    }

    fun selectSavedSectionTab(tab: SavedSectionTab) {
        _uiState.value = _uiState.value.copy(savedSectionTab = tab)
    }

    fun openSearchOverlay() {
        _uiState.value = _uiState.value.copy(isSearchOverlayOpen = true, searchFilterNotice = null)
    }

    fun closeSearchOverlay() {
        searchDebounceJob?.cancel()
        _uiState.value = _uiState.value.copy(
            isSearchOverlayOpen = false,
            isSearching = false,
            searchQuery = "",
            searchFilterNotice = null,
            searchResults = emptyList()
        )
    }

    fun onSearchQueryChange(query: String) {
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(query)
        val effectiveQuery = if (sanitized.wasFiltered) sanitized.cleanQuery else query
        _uiState.value = _uiState.value.copy(
            searchQuery = effectiveQuery,
            searchFilterNotice = when {
                sanitized.wasFiltered -> WallpaperSfwGuard.FILTER_APPLIED_NOTICE
                effectiveQuery.isBlank() -> null
                else -> _uiState.value.searchFilterNotice
            }
        )
        searchDebounceJob?.cancel()
        val trimmed = effectiveQuery.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = _uiState.value.copy(isSearching = false, searchResults = emptyList())
            return
        }
        if (trimmed.length < 2) return
        searchDebounceJob = viewModelScope.launch {
            delay(400L)
            executeLiveSearch(trimmed, saveToRecent = false)
        }
    }

    fun submitSearch(explicitQuery: String? = null) {
        val raw = explicitQuery ?: _uiState.value.searchQuery
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(raw)
        val clean = sanitized.cleanQuery
        searchDebounceJob?.cancel()
        _uiState.value = _uiState.value.copy(
            searchQuery = clean,
            isSearchOverlayOpen = true,
            searchFilterNotice = if (sanitized.wasFiltered) WallpaperSfwGuard.FILTER_APPLIED_NOTICE else null,
            statusMessage = if (sanitized.wasFiltered) WallpaperSfwGuard.FILTER_APPLIED_NOTICE else _uiState.value.statusMessage
        )
        if (clean.isBlank()) {
            _uiState.value = _uiState.value.copy(isSearching = false, searchResults = emptyList())
            return
        }
        viewModelScope.launch {
            executeLiveSearch(clean, saveToRecent = true)
        }
    }

    private suspend fun executeLiveSearch(query: String, saveToRecent: Boolean) {
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(query)
        val safeQ = sanitized.cleanQuery
        if (safeQ.isBlank()) {
            _uiState.value = _uiState.value.copy(
                isSearching = false,
                searchResults = emptyList(),
                searchFilterNotice = if (sanitized.wasFiltered) WallpaperSfwGuard.FILTER_APPLIED_NOTICE else null
            )
            return
        }
        if (saveToRecent) {
            saveRecentSearchTerm(safeQ)
        }
        withContext(Dispatchers.IO) {
            // Show instant safe local Room matches while live APIs respond
            val lower = safeQ.lowercase(Locale.ROOT)
            val broken = _uiState.value.brokenWallpaperIds
            val localMatches = allWallpapers.value.filter {
                it.id !in broken &&
                    WallpaperSfwGuard.isSafeWallpaper(it) &&
                    (!sanitized.isAnimeQuery || WallpaperCategory.matchesEntity(WallpaperCategory.ANIME, it.category)) &&
                    (
                        it.title.lowercase(Locale.ROOT).contains(lower) ||
                            it.category.lowercase(Locale.ROOT).contains(lower) ||
                            it.tagsCsv.lowercase(Locale.ROOT).contains(lower) ||
                            it.author.lowercase(Locale.ROOT).contains(lower)
                        )
            }
            _uiState.value = _uiState.value.copy(
                isSearching = true,
                searchResults = localMatches
            )

            if (settings.value.offlineModeEnabled) {
                _uiState.value = _uiState.value.copy(isSearching = false)
                return@withContext
            }

            val outcome = apiProviders.searchLiveParallel(
                query = safeQ,
                page = 1,
                lowDataMode = settings.value.wallpaperLowDataMode,
                qualityFilter = _uiState.value.qualityFilter,
                orientationFilter = _uiState.value.orientationFilter
            )
            val merged = if (outcome.items.isNotEmpty()) {
                upsertPreservingUserFlags(outcome.items)
            } else {
                emptyList()
            }
            val combined = WallpaperParsingAndValidation.deduplicateWallpapers(merged + localMatches)
                .filter { it.id !in _uiState.value.brokenWallpaperIds && WallpaperSfwGuard.isSafeWallpaper(it) }

            _uiState.value = _uiState.value.copy(
                isSearching = false,
                searchResults = combined,
                activeSourceNote = outcome.note,
                sourceHealth = outcome.healthSnapshot,
                cacheSizeBytes = managerHelper.getCacheSizeBytes()
            )
        }
    }

    private fun saveRecentSearchTerm(term: String) {
        val sanitized = WallpaperSfwGuard.sanitizeUserQuery(term)
        val clean = sanitized.cleanQuery.trim().replace(",", " ").take(32)
        if (clean.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val current = parseRecentSearches(preferencesRepository.getSnapshot().wallpaperRecentSearchesCsv)
            val updated = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) }).take(8)
            preferencesRepository.setWallpaperSettings(recentSearchesCsv = updated.joinToString(","))
        }
    }

    fun removeRecentSearch(term: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = parseRecentSearches(preferencesRepository.getSnapshot().wallpaperRecentSearchesCsv)
            val updated = current.filterNot { it.equals(term, ignoreCase = true) }
            preferencesRepository.setWallpaperSettings(recentSearchesCsv = updated.joinToString(","))
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch(Dispatchers.IO) {
            preferencesRepository.setWallpaperSettings(recentSearchesCsv = "")
        }
    }

    fun parseRecentSearches(csv: String): List<String> =
        csv.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() && !WallpaperSfwGuard.containsBlockedTerms(it) }
            .distinct()
            .take(8)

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

    fun openCategoryDetail(category: WallpaperCategory) {
        _uiState.value = _uiState.value.copy(
            activeCategoryDetail = category,
            categoryDetailSort = CategoryDetailSort.TRENDING_TODAY,
            categoryDetailPage = 1,
            isCategoryDetailLoading = true,
            isCategoryDetailLoadingMore = false
        )
        fetchCategoryDetailPage(category, CategoryDetailSort.TRENDING_TODAY, page = 1)
    }

    fun closeCategoryDetail() {
        _uiState.value = _uiState.value.copy(
            activeCategoryDetail = null,
            isCategoryDetailLoading = false,
            isCategoryDetailLoadingMore = false
        )
    }

    fun selectCategoryDetailSort(sort: CategoryDetailSort) {
        val cat = _uiState.value.activeCategoryDetail ?: return
        _uiState.value = _uiState.value.copy(
            categoryDetailSort = sort,
            categoryDetailPage = 1,
            isCategoryDetailLoading = true,
            isCategoryDetailLoadingMore = false
        )
        fetchCategoryDetailPage(cat, sort, page = 1)
    }

    fun loadMoreCategoryDetail() {
        val ui = _uiState.value
        val cat = ui.activeCategoryDetail ?: return
        if (ui.isCategoryDetailLoading || ui.isCategoryDetailLoadingMore) return
        val nextPage = ui.categoryDetailPage + 1
        _uiState.value = ui.copy(isCategoryDetailLoadingMore = true)
        fetchCategoryDetailPage(cat, ui.categoryDetailSort, page = nextPage)
    }

    private fun fetchCategoryDetailPage(
        category: WallpaperCategory,
        sort: CategoryDetailSort,
        page: Int
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            if (settings.value.offlineModeEnabled) {
                _uiState.value = _uiState.value.copy(
                    isCategoryDetailLoading = false,
                    isCategoryDetailLoadingMore = false
                )
                return@launch
            }
            // Hydrate from local JSON cache on page 1 if present
            if (page == 1) {
                val cached = apiProviders.readLocalFeedCache(category, sort.feedMode, "")
                if (cached.isNotEmpty()) {
                    upsertPreservingUserFlags(cached)
                }
            }
            val outcome = apiProviders.fetchFeed(
                category = category,
                feedMode = sort.feedMode,
                query = "",
                page = page,
                qualityFilter = _uiState.value.qualityFilter,
                orientationFilter = _uiState.value.orientationFilter
            )
            if (outcome.items.isNotEmpty()) {
                upsertPreservingUserFlags(outcome.items)
            }
            _uiState.value = _uiState.value.copy(
                isCategoryDetailLoading = false,
                isCategoryDetailLoadingMore = false,
                categoryDetailPage = if (outcome.items.isNotEmpty()) page else _uiState.value.categoryDetailPage,
                activeSourceNote = outcome.note,
                sourceHealth = outcome.healthSnapshot,
                cacheSizeBytes = managerHelper.getCacheSizeBytes()
            )
        }
    }

    fun refreshFeed(resetPage: Boolean = true, silent: Boolean = false) {
        val cur = _uiState.value
        if (!resetPage && (cur.isLoading || cur.isLoadingMore)) return
        val nextPage = if (resetPage) 1 else cur.currentPage + 1
        viewModelScope.launch(Dispatchers.IO) {
            if (settings.value.offlineModeEnabled) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    isLoadingMore = false,
                    activeSourceNote = "Offline mode · showing cached wallpapers"
                )
                return@launch
            }
            if (!silent) {
                _uiState.value = _uiState.value.copy(
                    isLoading = resetPage,
                    isLoadingMore = !resetPage,
                    errorMessage = null
                )
            }
            if (resetPage && cur.selectedCategory == WallpaperCategory.ALL) {
                launch {
                    refreshDailySpotlightSilent(settings.value.wallpaperLowDataMode, todayDateKey())
                }
            }
            val outcome = apiProviders.fetchFeed(
                category = cur.selectedCategory,
                feedMode = cur.feedMode,
                query = "",
                page = nextPage,
                qualityFilter = cur.qualityFilter,
                orientationFilter = cur.orientationFilter
            )
            if (outcome.items.isNotEmpty()) {
                upsertPreservingUserFlags(outcome.items)
                preferencesRepository.setWallpaperSettings(
                    lastSyncMs = System.currentTimeMillis(),
                    lastDailyDate = todayDateKey()
                )
            }
            _uiState.value = _uiState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                currentPage = if (outcome.items.isNotEmpty()) nextPage else cur.currentPage,
                activeSourceNote = outcome.note,
                errorMessage = if (outcome.items.isEmpty() && allWallpapers.value.isEmpty()) outcome.note else null,
                sourceHealth = outcome.healthSnapshot,
                cacheSizeBytes = managerHelper.getCacheSizeBytes()
            )
        }
    }

    fun pickRandomWallpaper() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val broken = _uiState.value.brokenWallpaperIds
            val localPool = (filteredFeedWallpapers.value.ifEmpty { allWallpapers.value }).filter { it.id !in broken }
            val outcome = if (!settings.value.offlineModeEnabled) {
                apiProviders.fetchRandomBatch(
                    category = _uiState.value.selectedCategory,
                    qualityFilter = _uiState.value.qualityFilter
                )
            } else {
                WallpaperFetchOutcome(emptyList(), null, apiProviders.getHealthSnapshot())
            }

            val chosenPool = if (outcome.items.isNotEmpty()) {
                upsertPreservingUserFlags(outcome.items)
            } else {
                localPool
            }
            val chosen = chosenPool.randomOrNull()

            _uiState.value = _uiState.value.copy(
                isLoading = false,
                sourceHealth = apiProviders.getHealthSnapshot(),
                activeSourceNote = outcome.note.ifBlank { _uiState.value.activeSourceNote },
                cacheSizeBytes = managerHelper.getCacheSizeBytes()
            )
            if (chosen != null) {
                openWallpaper(chosen, chosenPool)
            } else {
                _uiState.value = _uiState.value.copy(statusMessage = "No wallpapers available yet. Check internet and tap Refresh.")
            }
        }
    }

    fun markWallpaperBroken(id: String) {
        if (id in _uiState.value.brokenWallpaperIds) return
        val nextBroken = _uiState.value.brokenWallpaperIds + id
        _uiState.value = _uiState.value.copy(
            brokenWallpaperIds = nextBroken,
            dailySpotlightItems = _uiState.value.dailySpotlightItems.filterNot { it.id in nextBroken },
            searchResults = _uiState.value.searchResults.filterNot { it.id in nextBroken }
        )
    }

    fun openWallpaper(wallpaper: WallpaperEntity, contextList: List<WallpaperEntity> = emptyList()) {
        val baseList = contextList.ifEmpty { filteredFeedWallpapers.value.ifEmpty { allWallpapers.value } }
        val ids = buildList {
            if (baseList.none { it.id == wallpaper.id }) add(wallpaper.id)
            baseList.forEach { add(it.id) }
        }.distinct()
        _uiState.value = _uiState.value.copy(
            selectedWallpaperId = wallpaper.id,
            viewerListIds = ids
        )
        recordWallpaperView(wallpaper)
    }

    fun onViewerPageChanged(wallpaper: WallpaperEntity) {
        if (_uiState.value.selectedWallpaperId == wallpaper.id) return
        _uiState.value = _uiState.value.copy(selectedWallpaperId = wallpaper.id)
        recordWallpaperView(wallpaper)
    }

    private fun recordWallpaperView(wallpaper: WallpaperEntity) {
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
        refreshCacheSize()
    }

    fun computeSimilarWallpapers(current: WallpaperEntity): List<WallpaperEntity> {
        val broken = _uiState.value.brokenWallpaperIds
        val currentTags = WallpaperParsingAndValidation.extractReadableTags(current).toSet()
        val isCurrentMaleAnime = current.category.equals(WallpaperCategory.ANIME.displayName, ignoreCase = true)
        return allWallpapers.value
            .asSequence()
            .filter { candidate ->
                candidate.id != current.id &&
                    candidate.id !in broken &&
                    WallpaperSfwGuard.isSafeWallpaper(candidate) &&
                    (!isCurrentMaleAnime || candidate.category.equals(WallpaperCategory.ANIME.displayName, ignoreCase = true) ||
                        WallpaperSfwGuard.isSafeMaleAnimeMetadata("${candidate.title} ${candidate.tagsCsv}"))
            }
            .sortedByDescending { candidate ->
                var score = 0
                if (candidate.category.equals(current.category, ignoreCase = true)) score += 10
                val overlap = WallpaperParsingAndValidation.extractReadableTags(candidate).count { it in currentTags }
                score += overlap * 3
                if (candidate.qualityTier == "UHD_4K") score += 2
                score
            }
            .take(12)
            .toList()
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
                    onSuccess = { "Saved HD wallpaper to ${WallpaperManagerHelper.GALLERY_RELATIVE_PATH}" },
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

    fun prepareShareIntent(wallpaper: WallpaperEntity, onReady: (Intent) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isPreparingShareOrCrop = true)
            val res = managerHelper.prepareShareableFileUri(wallpaper)
            _uiState.value = _uiState.value.copy(isPreparingShareOrCrop = false)
            res.fold(
                onSuccess = { (uri, mime) ->
                    onReady(managerHelper.buildShareIntent(uri, mime, wallpaper.title))
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Could not share: ${err.message ?: "Network error"}"
                    )
                }
            )
        }
    }

    fun prepareCropAndSetIntent(wallpaper: WallpaperEntity, onReady: (Intent) -> Unit) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isPreparingShareOrCrop = true)
            val res = managerHelper.prepareShareableFileUri(wallpaper)
            _uiState.value = _uiState.value.copy(isPreparingShareOrCrop = false)
            res.fold(
                onSuccess = { (uri, mime) ->
                    onReady(managerHelper.buildCropAndSetIntent(uri, mime))
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        statusMessage = "Could not open crop tool: ${err.message ?: "Network error"}"
                    )
                }
            )
        }
    }

    fun toggleSourceEnabled(source: WallpaperSourceId, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val snap = preferencesRepository.getSnapshot()
            val current = apiProviders.parseEnabledSources(snap.wallpaperEnabledSourcesCsv).toMutableSet()
            if (enabled) {
                current += source
            } else {
                if (current.size <= 1 && source in current) {
                    _uiState.value = _uiState.value.copy(statusMessage = "At least one free source must stay active")
                    return@launch
                }
                current -= source
            }
            val csv = current.joinToString(",") { it.name }
            preferencesRepository.setWallpaperSettings(enabledSourcesCsv = csv)
            _uiState.value = _uiState.value.copy(
                sourceHealth = apiProviders.getHealthSnapshot(current),
                statusMessage = "${source.displayName} ${if (enabled) "enabled" else "paused"}"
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
            val pick = _uiState.value.dailySpotlightItems.firstOrNull()
                ?: filteredFeedWallpapers.value.firstOrNull()
                ?: allWallpapers.value.firstOrNull()
            if (pick != null) {
                notificationManager.notifyDailyWallpaper(pick, filteredFeedWallpapers.value.size)
                _uiState.value = _uiState.value.copy(statusMessage = "Daily wallpaper notification sent")
            } else {
                _uiState.value = _uiState.value.copy(statusMessage = "Load wallpapers first to preview notification")
            }
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = managerHelper.getCacheSizeBytes()
            _uiState.value = _uiState.value.copy(cacheSizeBytes = bytes)
        }
    }

    fun clearTransientCache() {
        viewModelScope.launch(Dispatchers.IO) {
            wallpaperDao.clearTransientCache()
            managerHelper.clearImageCaches()
            _uiState.value = _uiState.value.copy(
                cacheSizeBytes = managerHelper.getCacheSizeBytes(),
                brokenWallpaperIds = emptySet(),
                statusMessage = "Cleared image & feed cache (favorites & downloads kept)"
            )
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

    private suspend fun upsertPreservingUserFlags(freshItems: List<WallpaperEntity>): List<WallpaperEntity> {
        val safeItems = freshItems.filter { WallpaperSfwGuard.isSafeWallpaper(it) }
        if (safeItems.isEmpty()) return emptyList()
        val existingById = wallpaperDao.getAllWallpapers().associateBy { it.id }
        val merged = safeItems.map { fresh ->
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
        return merged
    }

    private fun sortByFeedMode(items: List<WallpaperEntity>, mode: WallpaperFeedMode): List<WallpaperEntity> =
        when (mode) {
            WallpaperFeedMode.DAILY_NEW -> items.sortedWith(
                compareByDescending<WallpaperEntity> { it.isDailyNew }
                    .thenByDescending { it.cachedAtMs }
                    .thenByDescending { it.popularityScore }
            )
            WallpaperFeedMode.TRENDING -> items.sortedWith(
                compareByDescending<WallpaperEntity> { it.isTrending }
                    .thenByDescending { it.popularityScore }
            )
            WallpaperFeedMode.LATEST -> items.sortedByDescending { it.cachedAtMs }
            WallpaperFeedMode.POPULAR -> items.sortedByDescending { it.popularityScore }
        }

    private fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
