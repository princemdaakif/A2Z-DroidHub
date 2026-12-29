package com.example.feature.store

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.network.ActionIdempotencyGuard
import com.example.data.local.CatalogAppEntity
import com.example.data.local.MicroGPreferenceEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.UpdateCheckLogEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class StoreSortOption(val label: String) {
    RECOMMENDED("Recommended"),
    UPDATES_FIRST("Updates first"),
    NAME_AZ("Name A–Z"),
    RECENTLY_UPDATED("Recently updated"),
    SIZE("Size")
}

@Immutable
data class CombinedMicroGState(
    val selectionMode: String = "AUTO",
    val selectedId: String = MicroGSelector.VANCEDTO_MICROG_ID,
    val activeItem: StoreAppItem? = null,
    val revancedItem: StoreAppItem? = null,
    val morpheItem: StoreAppItem? = null,
    val reason: String = "Auto-matches the patched YouTube app you install",
    val isGooglePlayServicesPresent: Boolean = false,
    val standAloneMicroGItem: StoreAppItem? = null,
    val gmsInfoMessage: String? = null
)

@Immutable
data class TwoStepInstallFlow(
    val targetYouTubeApp: StoreAppItem,
    val microGApp: CatalogAppEntity,
    val step: Int, // 1 = Installing MicroG, 2 = Installing YouTube
    val label: String
)

@Immutable
data class OnlineSearchUiState(
    val isSearching: Boolean = false,
    val results: List<OnlineSearchAppResult> = emptyList(),
    val gitHubRateLimited: Boolean = false,
    val errorMessage: String? = null,
    val fromCache: Boolean = false
)

@Immutable
data class StoreUiState(
    val allCatalogItems: List<StoreAppItem> = emptyList(),
    val featuredApps: List<StoreAppItem> = emptyList(),
    val recentlyUpdatedApps: List<StoreAppItem> = emptyList(),
    val combinedMicroG: CombinedMicroGState = CombinedMicroGState(),
    val microGApps: List<StoreAppItem> = emptyList(),
    val youtubeApps: List<StoreAppItem> = emptyList(),
    val essentialApps: List<StoreAppItem> = emptyList(),
    val savedApps: List<SavedUserAppItem> = emptyList(),
    val savedAppIds: Set<String> = emptySet(),
    val updatesAvailable: List<StoreAppItem> = emptyList(),
    val savedUpdatesAvailable: List<SavedUserAppItem> = emptyList(),
    val searchQuery: String = "",
    val onlineSearch: OnlineSearchUiState = OnlineSearchUiState(),
    val selectedFilter: String = "All",
    val sortOption: StoreSortOption = StoreSortOption.RECOMMENDED,
    val filters: List<String> = listOf(
        "All",
        "Updates",
        "Installed",
        "Not installed",
        "YouTube",
        "MicroG",
        "Media",
        "Privacy",
        "Tools",
        "My apps",
        "Favorites"
    ),
    val downloads: Map<String, DownloadTaskState> = emptyMap(),
    val twoStepFlow: TwoStepInstallFlow? = null,
    val isMicroGInstalled: Boolean = false,
    val isLoading: Boolean = true,
    val isSyncing: Boolean = false,
    val syncError: String? = null,
    val releaseNotesApp: StoreAppItem? = null,
    val rollbackApp: StoreAppItem? = null,
    val rollbackOptions: List<RollbackReleaseOption> = emptyList(),
    val isLoadingRollback: Boolean = false,
    val detailAssetsByAppId: Map<String, List<CandidateApkAsset>> = emptyMap(),
    val loadingDetailAssetsAppId: String? = null,
    val showInstallPermissionDialog: Boolean = false,
    val pendingInstallApp: StoreAppItem? = null,
    val pendingOnlineInstall: OnlineSearchAppResult? = null,
    val confirmInstallApp: StoreAppItem? = null,
    val confirmOnlineInstall: OnlineSearchAppResult? = null,
    val installHelpAppId: String? = null,
    val playProtectBlockedAppId: String? = null,
    val playProtectStillBlocked: Boolean = false,
    val skipInstallScanPro: Boolean = false,
    val showMorphePostInstallDialog: Boolean = false,
    val lastUpdateCheckMs: Long = 0L,
    val snackbarMessage: String? = null,
    val fossDiscoveryApps: List<OnlineSearchAppResult> = emptyList(),
    val hasMoreFossApps: Boolean = false,
    val isLoadingMoreFoss: Boolean = false,
    val categoryDiscoveryApps: List<OnlineSearchAppResult> = emptyList(),
    val isLoadingFossCategory: Boolean = false,
    val selectedDynamicDetail: DynamicAppDetailBundle? = null,
    val isLoadingDynamicDetail: Boolean = false,
    val storeIncludeBetaDev: Boolean = false,
    val storeBetaOptInPackages: Set<String> = emptySet(),
    val autoTrackedInstalledApps: List<StoreAppItem> = emptyList(),
    val autoTrackedUpdates: List<StoreAppItem> = emptyList(),
    val catalogScreenshotsByAppId: Map<String, List<String>> = emptyMap()
) {
    val totalUpdatesCount: Int
        get() = (updatesAvailable.map { it.entity.packageName } +
            savedUpdatesAvailable.map { it.entity.packageName } +
            autoTrackedUpdates.map { it.entity.packageName }).distinct().size

    val activeDownloadQueueCount: Int
        get() = downloads.values.count {
            it.phase == DownloadPhase.DOWNLOADING ||
                it.phase == DownloadPhase.PAUSED ||
                it.phase == DownloadPhase.VERIFYING ||
                it.phase == DownloadPhase.INSTALLING
        }

    fun isBetaOptInForPackage(packageName: String): Boolean =
        storeIncludeBetaDev || packageName in storeBetaOptInPackages

    fun findCatalogAppById(id: String): StoreAppItem? =
        allCatalogItems.firstOrNull { it.entity.id == id }
            ?: autoTrackedInstalledApps.firstOrNull { it.entity.id == id }
            ?: combinedMicroG.revancedItem?.takeIf { it.entity.id == id }
            ?: combinedMicroG.morpheItem?.takeIf { it.entity.id == id }
            ?: combinedMicroG.standAloneMicroGItem?.takeIf { it.entity.id == id }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class StoreViewModel @Inject constructor(
    private val storeRepository: StoreRepository,
    private val onlineSearchRepository: OnlineAppSearchRepository,
    private val downloadManager: ApkDownloadInstallManager,
    private val updateNotificationManager: AppUpdateNotificationManager,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val pendingActivityIntents = downloadManager.pendingActivityIntents
    val downloadsFlow: StateFlow<Map<String, DownloadTaskState>> = downloadManager.downloads

    fun observeDownload(appId: String) = downloadManager.observeDownload(appId)

    private val distinctPhaseDownloadsFlow = downloadManager.downloads
        .distinctUntilChanged { old, new ->
            old.keys == new.keys && old.all { (k, v) ->
                val nv = new[k]
                nv != null &&
                    v.phase == nv.phase &&
                    v.isConnecting == nv.isConnecting &&
                    v.failureType == nv.failureType &&
                    v.message == nv.message &&
                    v.statusDetails == nv.statusDetails &&
                    v.confirmIntent == nv.confirmIntent &&
                    v.awaitingUninstallRetry == nv.awaitingUninstallRetry &&
                    v.sharedUserConflictPackage == nv.sharedUserConflictPackage
            }
        }

    private val queryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow("All")
    private val sortOptionFlow = MutableStateFlow(StoreSortOption.RECOMMENDED)
    private val onlineSearchFlow = MutableStateFlow(OnlineSearchUiState())
    private val syncingFlow = MutableStateFlow(false)
    private val loadingFlow = MutableStateFlow(true)
    private val releaseNotesFlow = MutableStateFlow<StoreAppItem?>(null)
    private val permissionDialogFlow = MutableStateFlow<StoreAppItem?>(null)
    private val pendingOnlinePermFlow = MutableStateFlow<OnlineSearchAppResult?>(null)
    private val managerPermissionNeededFlow = MutableStateFlow(false)
    private val confirmInstallAppFlow = MutableStateFlow<StoreAppItem?>(null)
    private val confirmOnlineFlow = MutableStateFlow<OnlineSearchAppResult?>(null)
    private val installHelpAppIdFlow = MutableStateFlow<String?>(null)
    private val twoStepFlowState = MutableStateFlow<TwoStepInstallFlow?>(null)
    private val snackbarFlow = MutableStateFlow<String?>(null)
    private val refreshTick = MutableStateFlow(0)
    private val rollbackStateFlow = MutableStateFlow<Triple<StoreAppItem?, List<RollbackReleaseOption>, Boolean>>(
        Triple(null, emptyList(), false)
    )
    private val detailAssetsFlow = MutableStateFlow<Pair<Map<String, List<CandidateApkAsset>>, String?>>(
        emptyMap<String, List<CandidateApkAsset>>() to null
    )
    private val syncErrorFlow = MutableStateFlow<String?>(null)
    private val playProtectHelpAppIdFlow = MutableStateFlow<Pair<String?, Boolean>>(null to false)
    private val showMorphePostInstallFlow = MutableStateFlow(false)
    private val shownPlayProtectIds = mutableSetOf<String>()
    private val attemptedSharedUserFallbackApps = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var onlineSearchJob: Job? = null
    private var pendingUpdateAllJob: Job? = null
    private var categoryJob: Job? = null
    private val optimisticFavorites = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val optimisticMutes = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val fossDiscoveryFlow = MutableStateFlow<Triple<List<OnlineSearchAppResult>, Boolean, Boolean>>(
        Triple(emptyList(), false, false)
    )
    private val categoryDiscoveryFlow = MutableStateFlow<Pair<List<OnlineSearchAppResult>, Boolean>>(emptyList<OnlineSearchAppResult>() to false)
    private val dynamicDetailFlow = MutableStateFlow<Pair<DynamicAppDetailBundle?, Boolean>>(null to false)
    private val autoTrackedAppsFlow = MutableStateFlow<List<StoreAppItem>>(emptyList())
    private val catalogScreenshotsFlow = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val packageFlagsFlow = MutableStateFlow(false to false)

    val updateCheckLogs: StateFlow<List<UpdateCheckLogEntity>> = storeRepository.observeUpdateCheckLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val storeChannelSettingsFlow = preferencesRepository.settingsFlow
        .map { Triple(it.lastUpdateCheckMs, it.storeIncludeBetaDev, it.storeBetaOptInPackages) }
        .distinctUntilChanged()

    private data class CatalogStateBundle(
        val catalog: List<StoreAppItem>,
        val saved: List<SavedUserAppItem>,
        val lastCheckMs: Long,
        val includeBetaDev: Boolean,
        val betaOptInPkgs: Set<String>,
        val microGPref: MicroGPreferenceEntity,
        val autoTracked: List<StoreAppItem>
    )

    private data class QueryFilterSortBundle(
        val query: String,
        val filter: String,
        val sortOption: StoreSortOption,
        val online: OnlineSearchUiState,
        val discoveryTriple: Triple<Triple<List<OnlineSearchAppResult>, Boolean, Boolean>, Pair<List<OnlineSearchAppResult>, Boolean>, Pair<DynamicAppDetailBundle?, Boolean>>,
        val catalogScreenshots: Map<String, List<String>>
    )

    private val optimisticCatalogFlow = combine(
        storeRepository.observeCatalog(),
        optimisticFavorites,
        optimisticMutes
    ) { catalog, favOverrides, muteOverrides ->
        if (favOverrides.isEmpty() && muteOverrides.isEmpty()) {
            catalog
        } else {
            catalog.map { item ->
                val favOv = favOverrides[item.entity.id]
                val muteOv = muteOverrides[item.entity.id]
                val updatedEntity = if (favOv != null && favOv != item.entity.isFavorite) {
                    item.entity.copy(isFavorite = favOv)
                } else {
                    item.entity
                }
                if (updatedEntity !== item.entity || (muteOv != null && muteOv != item.isMuted)) {
                    item.copy(entity = updatedEntity, isMuted = muteOv ?: item.isMuted)
                } else {
                    item
                }
            }
        }
    }

    val uiState: StateFlow<StoreUiState> = combine(
        combine(
            optimisticCatalogFlow,
            storeRepository.observeSavedApps(),
            storeChannelSettingsFlow,
            storeRepository.observeMicroGPreference(),
            autoTrackedAppsFlow
        ) { cat, saved, channelTriple, microGPref, autoTracked ->
            CatalogStateBundle(
                catalog = cat,
                saved = saved,
                lastCheckMs = channelTriple.first,
                includeBetaDev = channelTriple.second,
                betaOptInPkgs = channelTriple.third,
                microGPref = microGPref,
                autoTracked = autoTracked
            )
        },
        combine(
            queryFlow,
            filterFlow,
            sortOptionFlow,
            onlineSearchFlow,
            combine(fossDiscoveryFlow, categoryDiscoveryFlow, dynamicDetailFlow, catalogScreenshotsFlow) { foss, cat, dyn, shots ->
                Pair(Triple(foss, cat, dyn), shots)
            }
        ) { q, f, s, online, discoveryPair ->
            QueryFilterSortBundle(q, f, s, online, discoveryPair.first, discoveryPair.second)
        },
        combine(
            distinctPhaseDownloadsFlow,
            downloadManager.skipInstallScanPro,
            playProtectHelpAppIdFlow,
            detailAssetsFlow,
            showMorphePostInstallFlow
        ) { dls, skip, pp, detailAssets, showMorphe ->
            DownloadBundle(dls, skip, pp, detailAssets, showMorphe)
        },
        combine(
            twoStepFlowState,
            rollbackStateFlow,
            combine(confirmInstallAppFlow, confirmOnlineFlow, installHelpAppIdFlow) { a, b, h -> Triple(a, b, h) }
        ) { ts, rb, conf -> Triple(ts, rb, conf) },
        combine(
            syncingFlow,
            loadingFlow,
            releaseNotesFlow,
            combine(permissionDialogFlow, pendingOnlinePermFlow, managerPermissionNeededFlow) { a, b, m -> Triple(a, b, m) },
            combine(snackbarFlow, refreshTick, syncErrorFlow) { s, t, e -> Triple(s, t, e) },
            packageFlagsFlow
        ) { flows ->
            val sync = flows[0] as Boolean
            val load = flows[1] as Boolean
            val notes = flows[2] as StoreAppItem?
            @Suppress("UNCHECKED_CAST")
            val permTriple = flows[3] as Triple<StoreAppItem?, OnlineSearchAppResult?, Boolean>
            @Suppress("UNCHECKED_CAST")
            val ste = flows[4] as Triple<String?, Int, String?>
            @Suppress("UNCHECKED_CAST")
            val pkgFlags = flows[5] as Pair<Boolean, Boolean>
            MetaUi(
                syncing = sync,
                loading = load,
                notes = notes,
                permApp = permTriple.first,
                pendingOnline = permTriple.second,
                managerPermNeeded = permTriple.third,
                snackbar = ste.first,
                tick = ste.second,
                syncError = ste.third,
                gmsPresent = pkgFlags.first,
                microGInstalled = pkgFlags.second
            )
        }
    ) { catalogBundle, queryBundle, downloadsBundle, twoStepRollbackConf, meta ->
        val catalog = catalogBundle.catalog
        val savedApps = catalogBundle.saved
        val lastUpdateCheckMs = catalogBundle.lastCheckMs
        val includeBetaDev = catalogBundle.includeBetaDev
        val betaOptInPkgs = catalogBundle.betaOptInPkgs
        val microGPref = catalogBundle.microGPref
        val autoTracked = catalogBundle.autoTracked

        val query = queryBundle.query
        val filter = queryBundle.filter
        val sortOption = queryBundle.sortOption
        val onlineState = queryBundle.online
        val (fossDiscovery, hasMoreFoss, loadingMoreFoss) = queryBundle.discoveryTriple.first
        val (catDiscovery, loadingCat) = queryBundle.discoveryTriple.second
        val (dynDetail, loadingDynDetail) = queryBundle.discoveryTriple.third
        val catalogScreenshots = queryBundle.catalogScreenshots

        val downloads = downloadsBundle.downloads
        val skipInstallScan = downloadsBundle.skipInstallScan
        val playProtectPair = downloadsBundle.playProtect
        val detailAssetsPair = downloadsBundle.detailAssets

        val (twoStep, rollback, confirmTriple) = twoStepRollbackConf

        val gmsPresent = meta.gmsPresent
        val rawVisible = catalog.filterNot { it.entity.hiddenFromMainList }
        val effectiveCatalog = rawVisible

        val combinedMicroG = buildCombinedMicroGState(
            allCatalog = rawVisible,
            pref = microGPref,
            gmsPresent = gmsPresent
        )

        val microGInstalled = meta.microGInstalled
        val updates = effectiveCatalog.filter { item ->
            item.hasActiveUpdate
        }.distinctBy { it.entity.packageName }
        val catalogUpdatePkgs = updates.map { it.entity.packageName }.toSet()
        val savedUpdates = savedApps
            .filter { it.hasActiveUpdate && it.entity.packageName !in catalogUpdatePkgs }
            .distinctBy { it.entity.packageName }
        val seenUpdatePkgs = catalogUpdatePkgs + savedUpdates.map { it.entity.packageName }
        val autoTrackedUpdates = autoTracked
            .filter { it.hasActiveUpdate && it.entity.packageName !in seenUpdatePkgs }
            .distinctBy { it.entity.packageName }

        val featuredApps = sortStoreItems(
            effectiveCatalog.filter { it.entity.featured },
            sortOption
        )
        val recentlyUpdatedApps = effectiveCatalog
            .filter { !it.entity.releasePublishedAt.isNullOrBlank() }
            .sortedByDescending { it.entity.releasePublishedAt.orEmpty() }
            .take(8)

        val q = query.trim()
        val matches = effectiveCatalog.filter { item ->
            val filterOk = when (filter) {
                "All" -> true
                "Updates" -> item.status == AppInstallStatus.UPDATE_AVAILABLE || item.status == AppInstallStatus.VERSION_UNKNOWN
                "Installed" -> item.installedVersion != null && item.status != AppInstallStatus.SYSTEM_CONFLICT
                "Not installed" -> item.status == AppInstallStatus.NOT_INSTALLED
                "MicroG" -> item.entity.group == "MICROG" || item.entity.isMicroG
                "My apps" -> false
                "Favorites" -> item.entity.isFavorite
                else -> item.entity.category.equals(filter, ignoreCase = true)
            }
            val queryOk = q.isEmpty() ||
                item.entity.name.contains(q, ignoreCase = true) ||
                item.entity.description.contains(q, ignoreCase = true) ||
                item.entity.packageName.contains(q, ignoreCase = true) ||
                item.entity.githubRepo.contains(q, ignoreCase = true)
            filterOk && queryOk
        }

        val microGGroup = matches
            .filter { it.entity.group == "MICROG" || it.entity.isMicroG }
        val ytGroup = sortStoreItems(
            matches.filter { it.entity.group == "YOUTUBE" },
            sortOption
        )
        val essentialsGroup = sortStoreItems(
            matches.filter {
                it.entity.group != "MICROG" && !it.entity.isMicroG && it.entity.group != "YOUTUBE"
            },
            sortOption
        )

        val filteredSaved = if (q.isEmpty()) savedApps else savedApps.filter {
            it.entity.name.contains(q, ignoreCase = true) ||
                it.entity.description.contains(q, ignoreCase = true) ||
                it.entity.repoOrPkg.contains(q, ignoreCase = true)
        }

        StoreUiState(
            allCatalogItems = effectiveCatalog,
            featuredApps = featuredApps,
            recentlyUpdatedApps = recentlyUpdatedApps,
            combinedMicroG = combinedMicroG,
            microGApps = microGGroup,
            youtubeApps = ytGroup,
            essentialApps = essentialsGroup,
            savedApps = filteredSaved,
            savedAppIds = savedApps.map { it.entity.id }.toSet(),
            updatesAvailable = updates,
            savedUpdatesAvailable = savedUpdates,
            searchQuery = query,
            onlineSearch = onlineState,
            selectedFilter = filter,
            sortOption = sortOption,
            downloads = downloads,
            twoStepFlow = twoStep,
            isMicroGInstalled = microGInstalled,
            isLoading = meta.loading && effectiveCatalog.isEmpty(),
            isSyncing = meta.syncing,
            syncError = meta.syncError,
            releaseNotesApp = meta.notes,
            rollbackApp = rollback.first,
            rollbackOptions = rollback.second,
            isLoadingRollback = rollback.third,
            detailAssetsByAppId = detailAssetsPair.first,
            loadingDetailAssetsAppId = detailAssetsPair.second,
            showInstallPermissionDialog = meta.permApp != null || meta.pendingOnline != null || meta.managerPermNeeded,
            pendingInstallApp = meta.permApp,
            pendingOnlineInstall = meta.pendingOnline,
            confirmInstallApp = confirmTriple.first,
            confirmOnlineInstall = confirmTriple.second,
            installHelpAppId = confirmTriple.third,
            playProtectBlockedAppId = playProtectPair.first,
            playProtectStillBlocked = playProtectPair.second,
            skipInstallScanPro = skipInstallScan,
            showMorphePostInstallDialog = downloadsBundle.showMorphePostInstall,
            lastUpdateCheckMs = lastUpdateCheckMs,
            snackbarMessage = meta.snackbar,
            fossDiscoveryApps = fossDiscovery,
            hasMoreFossApps = hasMoreFoss,
            isLoadingMoreFoss = loadingMoreFoss,
            categoryDiscoveryApps = catDiscovery,
            isLoadingFossCategory = loadingCat,
            selectedDynamicDetail = dynDetail,
            isLoadingDynamicDetail = loadingDynDetail,
            storeIncludeBetaDev = includeBetaDev,
            storeBetaOptInPackages = betaOptInPkgs,
            autoTrackedInstalledApps = autoTracked,
            autoTrackedUpdates = autoTrackedUpdates,
            catalogScreenshotsByAppId = catalogScreenshots
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StoreUiState()
    )

    private data class DownloadBundle(
        val downloads: Map<String, DownloadTaskState>,
        val skipInstallScan: Boolean,
        val playProtect: Pair<String?, Boolean>,
        val detailAssets: Pair<Map<String, List<CandidateApkAsset>>, String?>,
        val showMorphePostInstall: Boolean
    )

    private data class MetaUi(
        val syncing: Boolean,
        val loading: Boolean,
        val notes: StoreAppItem?,
        val permApp: StoreAppItem?,
        val pendingOnline: OnlineSearchAppResult?,
        val managerPermNeeded: Boolean,
        val snackbar: String?,
        val tick: Int,
        val syncError: String?,
        val gmsPresent: Boolean,
        val microGInstalled: Boolean
    )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            packageFlagsFlow.value =
                storeRepository.isGooglePlayServicesPresent() to storeRepository.isMicroGInstalled()
        }

        viewModelScope.launch {
            storeRepository.ensureCatalogSeeded()
            loadingFlow.value = false
            syncReleases(force = false, notifyIfUpdates = false)
        }

        // Show cached Room FOSS discovery apps immediately, then refresh remote F-Droid / IzzyOnDroid indexes in background
        viewModelScope.launch(Dispatchers.IO) {
            val cachedFoss = runCatching {
                onlineSearchRepository.getCachedTopFossAppsPaged(limit = FOSS_PAGE_SIZE, offset = 0)
            }.getOrDefault(emptyList())
            if (cachedFoss.isNotEmpty()) {
                storeRepository.registerOnlineApps(cachedFoss)
                fossDiscoveryFlow.value = Triple(cachedFoss, cachedFoss.size >= FOSS_PAGE_SIZE, false)
            }
            val topFoss = runCatching {
                onlineSearchRepository.browseTopFossAppsPaged(limit = FOSS_PAGE_SIZE, offset = 0)
            }.getOrDefault(cachedFoss)
            if (topFoss.isNotEmpty()) {
                storeRepository.registerOnlineApps(topFoss)
            }
            fossDiscoveryFlow.value = Triple(topFoss, topFoss.size >= FOSS_PAGE_SIZE, false)
            rescanInstalledOpenSourceApps()
        }

        // Immediately refresh UI rows & 2-step flow when an install succeeds or PACKAGE_ADDED fires
        viewModelScope.launch {
            downloadManager.installedPackageEvents.collect {
                refreshInstalledStates()
            }
        }

        // Automatically open Play Protect help sheet whenever Play Protect blocks an install
        viewModelScope.launch {
            downloadManager.downloads.collect { dls ->
                dls.values.forEach { st ->
                    if (st.phase != DownloadPhase.ERROR) {
                        shownPlayProtectIds.remove(st.appId)
                    }
                }
                dls.values.firstOrNull {
                    it.phase == DownloadPhase.ERROR &&
                        (it.failureType == InstallFailureType.PLAY_PROTECT_BLOCKED ||
                            PlayProtectHelper.isPlayProtectBlocked(null, it.message, it.statusDetails)) &&
                        it.appId !in shownPlayProtectIds
                }?.let { blocked ->
                    shownPlayProtectIds += blocked.appId
                    val still = blocked.message?.contains("still blocks", ignoreCase = true) == true
                    playProtectHelpAppIdFlow.value = blocked.appId to still
                }
            }
        }

        // Show Import Recommended Morphe Settings popup ONLY after Morphe YouTube install succeeds
        viewModelScope.launch {
            var lastMorphePhase: DownloadPhase? = null
            downloadManager.downloads.collect { dls ->
                val morpheTask = dls[MorpheSettingsPreset.MORPHE_YOUTUBE_APP_ID]
                    ?: dls.values.firstOrNull { it.packageName == MorpheSettingsPreset.MORPHE_YOUTUBE_PACKAGE }
                val currentPhase = morpheTask?.phase
                if (currentPhase == DownloadPhase.COMPLETED && lastMorphePhase != DownloadPhase.COMPLETED) {
                    showMorphePostInstallFlow.value = true
                }
                lastMorphePhase = currentPhase
            }
        }

        // Show unknown sources rationale if permission is missing right before install
        viewModelScope.launch {
            downloadManager.permissionNeededEvents.collect {
                managerPermissionNeededFlow.value = true
            }
        }

        // Automatically try the next best ABI asset when STATUS_FAILURE_INCOMPATIBLE occurs
        viewModelScope.launch {
            downloadManager.incompatibleRetryRequests.collect { request ->
                val ranked = storeRepository.fetchRankedApkAssets(request.app)
                val nextAsset = ranked.firstOrNull { it.downloadUrl !in request.triedUrls }
                if (nextAsset != null) {
                    val nextEntity = request.app.copy(
                        apkDownloadUrl = nextAsset.downloadUrl,
                        apkFileName = nextAsset.fileName,
                        apkSizeBytes = nextAsset.sizeBytes,
                        expectedSha256 = nextAsset.sha256
                    )
                    downloadManager.startOrResumeDownload(
                        app = nextEntity,
                        attempt = 0,
                        resetTriedUrls = false,
                        customStatusMessage = "Trying next compatible build (${nextAsset.fileName})..."
                    )
                }
            }
        }

        // Automatically switch Termux add-on source (F-Droid <-> GitHub) on shared-user signature conflicts
        viewModelScope.launch {
            downloadManager.sharedUserConflictRetryRequests.collect { request ->
                val pkg = request.app.packageName
                if (pkg !in TERMUX_ADDON_GITHUB_REPOS || !attemptedSharedUserFallbackApps.add(request.app.id)) {
                    return@collect
                }
                val failedFromGitHub = request.failedUrl.contains("github", ignoreCase = true)
                val matched = resolveMatchingTermuxBuild(
                    packageName = pkg,
                    preferGitHub = !failedFromGitHub,
                    displayName = request.app.name,
                    description = request.app.description
                ) ?: return@collect
                if (matched.apkDownloadUrl.isBlank() || matched.apkDownloadUrl == request.failedUrl) {
                    return@collect
                }
                val targetLabel = if (failedFromGitHub) "F-Droid" else "GitHub"
                val nextEntity = request.app.copy(
                    githubRepo = matched.repoOrPkg,
                    latestVersion = matched.latestVersion,
                    remoteVersionCode = matched.versionCode.takeIf { it > 0L } ?: request.app.remoteVersionCode,
                    apkDownloadUrl = matched.apkDownloadUrl,
                    apkFileName = matched.apkFileName,
                    apkSizeBytes = matched.apkSizeBytes,
                    expectedSha256 = matched.expectedSha256
                )
                snackbarFlow.value = "${request.app.name}: Matched $targetLabel build to ${request.sharedUserPackage}"
                downloadManager.startOrResumeDownload(
                    app = nextEntity,
                    attempt = 0,
                    resetTriedUrls = true,
                    customStatusMessage = "Switching to $targetLabel build to match ${request.sharedUserPackage}..."
                )
            }
        }

        // 400 ms debounced simultaneous GitHub + F-Droid search at 2+ characters
        viewModelScope.launch {
            queryFlow
                .debounce(400L)
                .distinctUntilChanged()
                .collect { raw ->
                    val trimmed = raw.trim()
                    if (trimmed.length < 2) {
                        onlineSearchJob?.cancel()
                        onlineSearchFlow.value = OnlineSearchUiState()
                    } else {
                        triggerOnlineSearch(trimmed, forceRefresh = false)
                    }
                }
        }
    }

    private fun buildCombinedMicroGState(
        allCatalog: List<StoreAppItem>,
        pref: MicroGPreferenceEntity,
        gmsPresent: Boolean
    ): CombinedMicroGState {
        val microGReItem = allCatalog.firstOrNull { it.entity.id == MicroGSelector.VANCEDTO_MICROG_ID }
        val revancedGmsItem = allCatalog.firstOrNull { it.entity.id == MicroGSelector.REVANCED_GMSCORE_ID }
        val (resolvedId, reason) = MicroGSelector.resolveActiveId(allCatalog, pref)
        val activeItem = if (resolvedId == MicroGSelector.REVANCED_GMSCORE_ID) {
            revancedGmsItem ?: microGReItem
        } else {
            microGReItem ?: revancedGmsItem
        }

        val gmsInfoMessage = if (gmsPresent) {
            "Both MicroG-RE (v8+ Morphe) and ReVanced GmsCore run isolated alongside Google Play Services."
        } else {
            null
        }

        return CombinedMicroGState(
            selectionMode = pref.selectionMode,
            selectedId = resolvedId,
            activeItem = activeItem,
            revancedItem = revancedGmsItem,
            morpheItem = microGReItem,
            reason = reason,
            isGooglePlayServicesPresent = gmsPresent,
            standAloneMicroGItem = revancedGmsItem,
            gmsInfoMessage = gmsInfoMessage
        )
    }

    private fun sortStoreItems(
        items: List<StoreAppItem>,
        sortOption: StoreSortOption
    ): List<StoreAppItem> {
        return when (sortOption) {
            StoreSortOption.RECOMMENDED -> items
            StoreSortOption.UPDATES_FIRST -> items.sortedWith(
                compareByDescending<StoreAppItem> { it.hasActiveUpdate }
                    .thenByDescending { it.status == AppInstallStatus.UPDATE_AVAILABLE }
                    .thenByDescending { it.installedVersion != null }
                    .thenBy { it.entity.name.lowercase() }
            )
            StoreSortOption.NAME_AZ -> items.sortedBy { it.entity.name.lowercase() }
            StoreSortOption.RECENTLY_UPDATED -> items.sortedByDescending { it.entity.releasePublishedAt.orEmpty() }
            StoreSortOption.SIZE -> items.sortedByDescending { it.entity.apkSizeBytes }
        }
    }

    fun onQueryChange(value: String) {
        queryFlow.value = value
        if (value.trim().length < 2) {
            onlineSearchJob?.cancel()
            onlineSearchFlow.value = OnlineSearchUiState()
        } else {
            onlineSearchFlow.value = onlineSearchFlow.value.copy(isSearching = true, errorMessage = null)
        }
    }

    fun retryOnlineSearch() {
        val trimmed = queryFlow.value.trim()
        if (trimmed.length >= 2) {
            triggerOnlineSearch(trimmed, forceRefresh = true)
        }
    }

    private fun triggerOnlineSearch(query: String, forceRefresh: Boolean) {
        onlineSearchJob?.cancel()
        onlineSearchJob = viewModelScope.launch {
            onlineSearchFlow.value = onlineSearchFlow.value.copy(isSearching = true, errorMessage = null)
            val response = onlineSearchRepository.searchOnline(query, forceRefresh = forceRefresh)
            storeRepository.registerOnlineApps(response.results)
            onlineSearchFlow.value = OnlineSearchUiState(
                isSearching = false,
                results = response.results,
                gitHubRateLimited = response.gitHubRateLimited,
                errorMessage = response.errorMessage,
                fromCache = response.fromCache
            )
        }
    }

    fun registerOnlineAppForDetail(app: OnlineSearchAppResult) {
        storeRepository.registerOnlineApp(app)
    }

    fun loadDynamicDetail(appId: String) {
        if (uiState.value.findCatalogAppById(appId) != null) {
            dynamicDetailFlow.value = null to false
            return
        }
        viewModelScope.launch {
            dynamicDetailFlow.value = dynamicDetailFlow.value.first to true
            val resolved = runCatching { storeRepository.resolveDynamicAppDetail(appId) }.getOrNull()
            dynamicDetailFlow.value = resolved to false
        }
    }

    fun loadMoreFossApps() {
        val (current, hasMore, isLoadingMore) = fossDiscoveryFlow.value
        if (!hasMore || isLoadingMore) return
        viewModelScope.launch {
            fossDiscoveryFlow.value = Triple(current, true, true)
            val nextPage = runCatching {
                onlineSearchRepository.browseTopFossAppsPaged(limit = FOSS_PAGE_SIZE, offset = current.size)
            }.getOrDefault(emptyList())
            if (nextPage.isNotEmpty()) {
                storeRepository.registerOnlineApps(nextPage)
            }
            val merged = (current + nextPage).distinctBy { it.id }
            fossDiscoveryFlow.value = Triple(merged, nextPage.size >= FOSS_PAGE_SIZE, false)
        }
    }

    fun loadFossCategory(categoryName: String) {
        categoryJob?.cancel()
        categoryJob = viewModelScope.launch {
            categoryDiscoveryFlow.value = emptyList<OnlineSearchAppResult>() to true
            val items = runCatching { onlineSearchRepository.browseFossCategory(categoryName, limit = 50) }
                .getOrDefault(emptyList())
            storeRepository.registerOnlineApps(items)
            categoryDiscoveryFlow.value = items to false
        }
    }

    fun selectFilter(filter: String) {
        filterFlow.value = filter
    }

    fun selectSortOption(option: StoreSortOption) {
        sortOptionFlow.value = option
    }

    fun setMicroGSelection(selectionMode: String, selectedMicroGId: String) {
        viewModelScope.launch {
            storeRepository.setMicroGPreference(selectionMode, selectedMicroGId)
            refreshTick.value += 1
        }
    }

    fun setStoreIncludeBetaDev(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setStoreIncludeBetaDev(enabled)
            syncReleases(force = true, notifyIfUpdates = false)
            rescanInstalledOpenSourceApps()
            snackbarFlow.value = if (enabled) {
                "Beta / Dev updates enabled globally"
            } else {
                "Strict Stable-Only mode enabled (Recommended)"
            }
        }
    }

    fun setPackageBetaOptIn(packageName: String, appName: String, enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setPackageBetaOptIn(packageName, enabled)
            val catalogMatch = uiState.value.findCatalogAppById(packageName)
                ?: uiState.value.allCatalogItems.firstOrNull { it.entity.packageName == packageName }
            if (catalogMatch != null) {
                storeRepository.syncSingleApp(catalogMatch.entity, allowBetaDev = enabled)
            }
            rescanInstalledOpenSourceApps()
            refreshTick.value += 1
            snackbarFlow.value = if (enabled) {
                "Allowing Beta/Dev updates for $appName"
            } else {
                "Locked $appName to stable releases only"
            }
        }
    }

    fun rescanInstalledOpenSourceApps() {
        viewModelScope.launch {
            val tracked = runCatching { storeRepository.scanInstalledOpenSourceApps() }
                .getOrDefault(emptyList())
            autoTrackedAppsFlow.value = tracked
        }
    }

    fun loadCatalogScreenshots(app: StoreAppItem) {
        if (catalogScreenshotsFlow.value.containsKey(app.entity.id)) return
        viewModelScope.launch {
            val shots = runCatching { storeRepository.fetchCatalogScreenshots(app.entity) }
                .getOrDefault(emptyList())
            val next = catalogScreenshotsFlow.value.toMutableMap().apply {
                put(app.entity.id, shots)
            }
            catalogScreenshotsFlow.value = next
        }
    }

    fun checkNow() {
        syncReleases(force = true, notifyIfUpdates = true)
    }

    fun ensureNotificationChannel() {
        updateNotificationManager.ensureChannel()
    }

    fun syncReleases(force: Boolean = true, notifyIfUpdates: Boolean = false) {
        viewModelScope.launch {
            syncingFlow.value = true
            val result = storeRepository.checkForUpdatesUnified(
                forceAll = force,
                notifyIfUpdates = notifyIfUpdates,
                forceNotify = notifyIfUpdates
            )
            refreshTick.value += 1
            if (result.hadSyncError) {
                snackbarFlow.value = "Offline mode — showing cached releases."
            }
            syncingFlow.value = false
        }
    }

    fun requestUpdateAllWhenReady() {
        if (pendingUpdateAllJob?.isActive == true) return
        pendingUpdateAllJob = viewModelScope.launch {
            // Wait for catalog seeding + initial load before inspecting updates on cold start
            val settled = uiState.first { state ->
                !state.isLoading && (state.updatesAvailable.isNotEmpty() || state.savedUpdatesAvailable.isNotEmpty() || !state.isSyncing)
            }
            if (settled.updatesAvailable.isNotEmpty() || settled.savedUpdatesAvailable.isNotEmpty()) {
                updateAll()
            } else {
                // Ensure freshly synced in case cache was empty or cold start beat sync
                syncingFlow.value = true
                storeRepository.checkForUpdatesUnified(forceAll = true, notifyIfUpdates = false, forceNotify = false)
                syncingFlow.value = false
                refreshTick.value += 1
                updateAll()
            }
        }
    }

    fun refreshInstalledStates() {
        viewModelScope.launch {
            val (gmsPresent, microGInstalled) = withContext(Dispatchers.IO) {
                storeRepository.isGooglePlayServicesPresent() to storeRepository.isMicroGInstalled()
            }
            packageFlagsFlow.value = gmsPresent to microGInstalled
            refreshTick.value += 1
            val currentStep = twoStepFlowState.value
            if (currentStep != null && currentStep.step == 1 && microGInstalled) {
                advanceToYouTubeInstallStep(currentStep)
            }
            withContext(Dispatchers.IO) {
                storeRepository.recordUpdateCheckLogs()
                rescanInstalledOpenSourceApps()
                updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true)
            }
        }
    }

    fun loadApkAssetsForDetail(item: StoreAppItem) {
        viewModelScope.launch {
            detailAssetsFlow.value = detailAssetsFlow.value.first to item.entity.id
            val ranked = storeRepository.fetchRankedApkAssets(item.entity)
            val nextMap = detailAssetsFlow.value.first.toMutableMap().apply {
                put(item.entity.id, ranked)
            }
            detailAssetsFlow.value = nextMap to null
        }
    }

    fun installSpecificAsset(item: StoreAppItem, asset: CandidateApkAsset) {
        val guardKey = "store_asset_${item.entity.id}_${asset.fileName}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return
        try {
            if (item.status == AppInstallStatus.SYSTEM_CONFLICT) {
                snackbarFlow.value = item.systemConflictReason ?: "Cannot be installed next to real Google services"
                return
            }
            if (!downloadManager.canRequestPackageInstalls()) {
                permissionDialogFlow.value = item
                return
            }
            val overrideEntity = item.entity.copy(
                apkDownloadUrl = asset.downloadUrl,
                apkFileName = asset.fileName,
                apkSizeBytes = asset.sizeBytes,
                expectedSha256 = asset.sha256
            )
            downloadManager.startOrResumeDownload(overrideEntity)
        } finally {
            ActionIdempotencyGuard.release(guardKey)
        }
    }

    fun ignoreCurrentVersion(item: StoreAppItem) {
        viewModelScope.launch {
            storeRepository.ignoreCurrentVersion(
                packageName = item.entity.packageName,
                appId = item.entity.id,
                appName = item.entity.name,
                latestVersion = item.entity.latestVersion
            )
            updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true)
            snackbarFlow.value = if (item.isVersionIgnored) {
                "Restored update alerts for ${item.entity.name}"
            } else {
                "Ignoring ${item.entity.latestVersion ?: "current version"} for ${item.entity.name}"
            }
        }
    }

    fun toggleMuteUpdates(item: StoreAppItem) {
        val nextMuted = !item.isMuted
        optimisticMutes.value = optimisticMutes.value + (item.entity.id to nextMuted)
        snackbarFlow.value = if (nextMuted) {
            "Muted updates for ${item.entity.name}"
        } else {
            "Unmuted updates for ${item.entity.name}"
        }
        viewModelScope.launch {
            try {
                storeRepository.toggleMuteUpdates(
                    packageName = item.entity.packageName,
                    appId = item.entity.id,
                    appName = item.entity.name
                )
                updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true)
            } catch (_: Throwable) {
                optimisticMutes.value = optimisticMutes.value + (item.entity.id to item.isMuted)
                snackbarFlow.value = "Could not update mute setting — rolled back"
            } finally {
                optimisticMutes.value = optimisticMutes.value - item.entity.id
            }
        }
    }

    fun onPrimaryAction(item: StoreAppItem) {
        if (item.status == AppInstallStatus.SYSTEM_CONFLICT) {
            snackbarFlow.value = item.systemConflictReason ?: "Cannot be installed next to real system services"
            return
        }
        if (item.status == AppInstallStatus.INSTALLED) {
            if (!downloadManager.openInstalledApp(item.effectiveInstalledPackageName)) {
                snackbarFlow.value = "Could not open ${item.entity.name}."
            }
            return
        }
        installOrUpdate(item)
    }

    fun confirmPendingCatalogInstall() {
        val target = confirmInstallAppFlow.value ?: return
        confirmInstallAppFlow.value = null
        installOrUpdate(target)
    }

    fun confirmPendingOnlineInstall() {
        val target = confirmOnlineFlow.value ?: return
        confirmOnlineFlow.value = null
        installOnlineAppDirect(target)
    }

    fun dismissConfirmInstallDialog() {
        confirmInstallAppFlow.value = null
        confirmOnlineFlow.value = null
    }

    fun installOrUpdate(item: StoreAppItem) {
        val guardKey = "store_install_${item.entity.id}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return
        if (item.status == AppInstallStatus.SYSTEM_CONFLICT) {
            ActionIdempotencyGuard.release(guardKey)
            snackbarFlow.value = item.systemConflictReason ?: "Cannot be installed next to real system services"
            return
        }
        if (!downloadManager.canRequestPackageInstalls()) {
            ActionIdempotencyGuard.release(guardKey)
            permissionDialogFlow.value = item
            return
        }

        val needsUrlSync = item.entity.apkDownloadUrl.isNullOrBlank()
        if (needsUrlSync) {
            downloadManager.markFetchingMetadata(item.entity)
        }

        viewModelScope.launch {
            try {
                if (item.entity.requiresMicroG && !storeRepository.isMicroGInstalledFor(item.entity)) {
                    val queuedTwoStep = startTwoStepMicroGAndYouTube(item)
                    if (queuedTwoStep) return@launch
                }
                val fresh = if (needsUrlSync) {
                    runCatching { storeRepository.syncSingleApp(item.entity) }
                        .onFailure {
                            val msg = "${item.entity.name}: Failed to fetch release info"
                            downloadManager.markFetchError(item.entity, msg)
                            snackbarFlow.value = msg
                        }
                        .getOrNull() ?: return@launch
                } else {
                    item.entity
                }
                if (fresh.apkDownloadUrl.isNullOrBlank()) {
                    val msg = "${fresh.name}: Source unavailable"
                    downloadManager.markFetchError(fresh, msg)
                    snackbarFlow.value = msg
                    return@launch
                }
                downloadManager.startOrResumeDownload(fresh)
            } finally {
                ActionIdempotencyGuard.release(guardKey)
            }
        }
    }

    fun installOnlineApp(result: OnlineSearchAppResult) {
        installOnlineAppDirect(result)
    }

    private fun installOnlineAppDirect(result: OnlineSearchAppResult) {
        val guardKey = "store_online_${result.id}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return
        if (!downloadManager.canRequestPackageInstalls()) {
            ActionIdempotencyGuard.release(guardKey)
            pendingOnlinePermFlow.value = result
            return
        }
        if (result.apkDownloadUrl.isBlank()) {
            ActionIdempotencyGuard.release(guardKey)
            snackbarFlow.value = "${result.name}: Source unavailable"
            return
        }
        attemptedSharedUserFallbackApps.remove(result.id)
        val baseEntity = CatalogAppEntity(
            id = result.id,
            name = result.name,
            packageName = result.packageName,
            githubRepo = result.repoOrPkg,
            category = "Tools & Utilities",
            group = "ONLINE",
            description = result.description,
            iconCode = result.name.take(2).uppercase(),
            latestVersion = result.latestVersion,
            remoteVersionCode = result.versionCode.takeIf { it > 0L },
            apkDownloadUrl = result.apkDownloadUrl,
            apkFileName = result.apkFileName,
            apkSizeBytes = result.apkSizeBytes,
            expectedSha256 = result.expectedSha256
        )

        if (result.packageName in TERMUX_ADDON_GITHUB_REPOS && result.packageName != ReleaseChannelFilter.TERMUX_PACKAGE) {
            downloadManager.markFetchingMetadata(baseEntity)
            viewModelScope.launch {
                try {
                    val installedFamily = withContext(Dispatchers.IO) {
                        TERMUX_ADDON_GITHUB_REPOS.keys.firstNotNullOfOrNull { pkg ->
                            downloadManager.inspectPackageSignature(pkg).takeIf { it.isInstalled }
                        }
                    }
                    val targetEntity = if (installedFamily != null) {
                        val existingIsFDroid = isFDroidSigned(installedFamily)
                        val resultIsFDroid = result.source != AppSource.GITHUB
                        if (existingIsFDroid != resultIsFDroid) {
                            val matched = resolveMatchingTermuxBuild(
                                packageName = result.packageName,
                                preferGitHub = !existingIsFDroid,
                                displayName = result.name,
                                description = result.description
                            )
                            if (matched != null && matched.apkDownloadUrl.isNotBlank()) {
                                val srcLabel = if (existingIsFDroid) "F-Droid" else "GitHub"
                                snackbarFlow.value = "Using $srcLabel ${result.name} to match ${installedFamily.packageName} signature"
                                baseEntity.copy(
                                    githubRepo = matched.repoOrPkg,
                                    latestVersion = matched.latestVersion,
                                    remoteVersionCode = matched.versionCode.takeIf { it > 0L } ?: baseEntity.remoteVersionCode,
                                    apkDownloadUrl = matched.apkDownloadUrl,
                                    apkFileName = matched.apkFileName,
                                    apkSizeBytes = matched.apkSizeBytes,
                                    expectedSha256 = matched.expectedSha256
                                )
                            } else {
                                baseEntity
                            }
                        } else {
                            baseEntity
                        }
                    } else {
                        baseEntity
                    }
                    downloadManager.startOrResumeDownload(targetEntity)
                } finally {
                    ActionIdempotencyGuard.release(guardKey)
                }
            }
        } else {
            try {
                downloadManager.startOrResumeDownload(baseEntity)
            } finally {
                ActionIdempotencyGuard.release(guardKey)
            }
        }
    }

    private fun isFDroidSigned(inspection: InstalledPackageInspection): Boolean {
        if (!inspection.isInstalled) return false
        return inspection.signerSubjects.any { subj ->
            val lower = subj.lowercase()
            lower.contains("fdroid") || lower.contains("f-droid")
        }
    }

    private suspend fun resolveMatchingTermuxBuild(
        packageName: String,
        preferGitHub: Boolean,
        displayName: String,
        description: String
    ): OnlineSearchAppResult? = withContext(Dispatchers.IO) {
        if (preferGitHub) {
            val repoPair = TERMUX_ADDON_GITHUB_REPOS[packageName] ?: return@withContext null
            onlineSearchRepository.resolveDirectGitHubRepoPublic(
                owner = repoPair.first,
                repoName = repoPair.second,
                targetPackageName = packageName,
                displayName = displayName,
                description = description
            )
        } else {
            onlineSearchRepository.resolveFDroidPackagePublic(
                pkg = packageName,
                fallbackName = displayName
            )
        }
    }

    fun installSavedApp(item: SavedUserAppItem) {
        if (item.status == AppInstallStatus.INSTALLED && !item.entity.packageName.startsWith("github.")) {
            if (!downloadManager.openInstalledApp(item.entity.packageName)) {
                snackbarFlow.value = "Could not open ${item.entity.name}."
            }
            return
        }
        val url = item.entity.apkDownloadUrl
        if (url.isNullOrBlank()) {
            snackbarFlow.value = "${item.entity.name}: Source unavailable"
            return
        }
        installOnlineAppDirect(
            OnlineSearchAppResult(
                id = item.entity.id,
                source = when (item.entity.source) {
                    AppSource.FDROID.name -> AppSource.FDROID
                    AppSource.IZZYONDROID.name -> AppSource.IZZYONDROID
                    else -> AppSource.GITHUB
                },
                name = item.entity.name,
                packageName = item.entity.packageName,
                repoOrPkg = item.entity.repoOrPkg,
                description = item.entity.description,
                iconUrl = item.entity.iconUrl,
                latestVersion = item.entity.latestVersion ?: "Latest",
                apkDownloadUrl = url,
                apkFileName = item.entity.apkFileName ?: "${item.entity.id}.apk",
                apkSizeBytes = item.entity.apkSizeBytes,
                expectedSha256 = item.entity.expectedSha256
            )
        )
    }

    fun toggleSaveOnlineApp(result: OnlineSearchAppResult) {
        viewModelScope.launch {
            val saved = storeRepository.toggleSaveOnlineApp(result)
            snackbarFlow.value = if (saved) {
                "Saved ${result.name} to My apps"
            } else {
                "Removed ${result.name} from My apps"
            }
        }
    }

    fun removeSavedApp(id: String) {
        viewModelScope.launch {
            storeRepository.removeSavedApp(id)
            updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true)
        }
    }

    private suspend fun startTwoStepMicroGAndYouTube(youtubeItem: StoreAppItem): Boolean {
        val combined = uiState.value.combinedMicroG
        val requiresMorpheMicroG = youtubeItem.entity.microGId == MicroGSelector.VANCEDTO_MICROG_ID ||
            youtubeItem.entity.packageName.startsWith("app.morphe.")
        val preferredMicroGId = when {
            requiresMorpheMicroG -> MicroGSelector.VANCEDTO_MICROG_ID
            combined.selectionMode == "MANUAL" -> combined.selectedId
            else -> youtubeItem.entity.microGId ?: combined.selectedId
        }
        val microGEntity = storeRepository.getById(preferredMicroGId)
            ?: storeRepository.getById(MicroGSelector.VANCEDTO_MICROG_ID)
            ?: return false

        val syncedMicroG = if (microGEntity.apkDownloadUrl.isNullOrBlank()) {
            runCatching { storeRepository.syncSingleApp(microGEntity) }.getOrNull() ?: return false
        } else {
            microGEntity
        }
        if (syncedMicroG.apkDownloadUrl.isNullOrBlank()) return false

        val flow = TwoStepInstallFlow(
            microGApp = syncedMicroG,
            targetYouTubeApp = youtubeItem,
            step = 1,
            label = "Step 1 of 2: Installing ${syncedMicroG.name} for ${youtubeItem.entity.name}"
        )
        twoStepFlowState.value = flow
        snackbarFlow.value = if (requiresMorpheMicroG) {
            "New MicroG-RE needed — installing side-by-side (keep old MicroG first)"
        } else {
            "MicroG required — installing ${syncedMicroG.name} first"
        }
        downloadManager.startOrResumeDownload(syncedMicroG)
        watchForMicroGCompletion(flow)
        return true
    }

    private fun watchForMicroGCompletion(flow: TwoStepInstallFlow) {
        viewModelScope.launch {
            repeat(90) {
                delay(2_000L)
                val active = twoStepFlowState.value
                if (active == null || active.step != 1) return@launch
                if (storeRepository.isMicroGInstalledFor(active.targetYouTubeApp.entity)) {
                    advanceToYouTubeInstallStep(active)
                    return@launch
                }
            }
        }
    }

    fun continueToStep2Manually() {
        val current = twoStepFlowState.value ?: return
        advanceToYouTubeInstallStep(current)
    }

    private fun advanceToYouTubeInstallStep(flow: TwoStepInstallFlow) {
        viewModelScope.launch {
            val yt = flow.targetYouTubeApp
            twoStepFlowState.value = flow.copy(
                step = 2,
                label = "Step 2 of 2: Installing ${yt.entity.name}"
            )
            val freshYt = if (yt.entity.apkDownloadUrl.isNullOrBlank()) {
                storeRepository.syncSingleApp(yt.entity)
            } else {
                yt.entity
            }
            downloadManager.startOrResumeDownload(freshYt)
            refreshTick.value += 1
        }
    }

    fun cancelTwoStepFlow() {
        val current = twoStepFlowState.value
        if (current != null) {
            downloadManager.cancelDownload(current.microGApp.id)
            downloadManager.cancelDownload(current.targetYouTubeApp.entity.id)
        }
        twoStepFlowState.value = null
    }

    fun updateAll() {
        val updates = uiState.value.updatesAvailable
        val savedUpdates = uiState.value.savedUpdatesAvailable
        val autoUpdates = uiState.value.autoTrackedUpdates
        if (updates.isEmpty() && savedUpdates.isEmpty() && autoUpdates.isEmpty()) {
            updateNotificationManager.cancelNotification()
            return
        }
        if (!downloadManager.canRequestPackageInstalls()) {
            (updates.firstOrNull() ?: autoUpdates.firstOrNull())?.let { permissionDialogFlow.value = it }
            return
        }
        updates.forEach { installOrUpdate(it) }
        autoUpdates.forEach { installOrUpdate(it) }
        savedUpdates.forEach { saved ->
            val url = saved.entity.apkDownloadUrl
            if (!url.isNullOrBlank()) {
                installOnlineAppDirect(
                    OnlineSearchAppResult(
                        id = saved.entity.id,
                        source = when (saved.entity.source) {
                            AppSource.FDROID.name -> AppSource.FDROID
                            AppSource.IZZYONDROID.name -> AppSource.IZZYONDROID
                            else -> AppSource.GITHUB
                        },
                        name = saved.entity.name,
                        packageName = saved.entity.packageName,
                        repoOrPkg = saved.entity.repoOrPkg,
                        description = saved.entity.description,
                        iconUrl = saved.entity.iconUrl,
                        latestVersion = saved.entity.latestVersion ?: "Latest",
                        apkDownloadUrl = url,
                        apkFileName = saved.entity.apkFileName ?: "${saved.entity.id}.apk",
                        apkSizeBytes = saved.entity.apkSizeBytes,
                        expectedSha256 = saved.entity.expectedSha256
                    )
                )
            }
        }
        // Watch until everything finishes and clear notification once 0 updates remain
        viewModelScope.launch {
            repeat(60) {
                delay(2_000L)
                val remaining = updateNotificationManager.reconcilePendingUpdates(onlyIfAlreadyActive = true)
                if (remaining == 0) {
                    updateNotificationManager.cancelNotification()
                    refreshTick.value += 1
                    return@launch
                }
            }
        }
    }

    fun pauseDownload(appId: String) = downloadManager.pauseDownload(appId)

    fun resumeDownload(appId: String) = downloadManager.resumeDownloadById(appId)

    fun cancelDownload(appId: String) = downloadManager.cancelDownload(appId)

    fun clearFinishedDownloads() = downloadManager.clearFinishedDownloads()

    fun retryInstall(appId: String) = downloadManager.retryInstall(appId)

    fun uninstallAndRetryInstall(appId: String) = downloadManager.uninstallAndRetryInstall(appId)

    fun consumeAndLaunchPendingConfirmIntent(context: Context): Boolean =
        downloadManager.consumeAndLaunchPendingConfirmIntent(context)

    fun launchConfirmIntent(context: Context, intent: Intent) {
        if (!downloadManager.consumeAndLaunchPendingConfirmIntent(context)) {
            downloadManager.launchConfirmIntent(context, intent)
        }
    }

    fun relaunchConfirmationPrompt(appId: String, context: Context? = null) {
        if (context != null) {
            downloadManager.relaunchConfirmationPrompt(appId, context)
        } else {
            downloadManager.relaunchConfirmationPrompt(appId)
        }
    }

    fun openInstallHelp(appId: String) {
        val dl = downloadManager.downloads.value[appId]
        if (dl?.failureType == InstallFailureType.PLAY_PROTECT_BLOCKED ||
            PlayProtectHelper.isPlayProtectBlocked(null, dl?.message, dl?.statusDetails)
        ) {
            val still = dl?.message?.contains("still blocks", ignoreCase = true) == true
            playProtectHelpAppIdFlow.value = appId to still
        } else {
            installHelpAppIdFlow.value = appId
        }
    }

    fun dismissInstallHelp() {
        installHelpAppIdFlow.value = null
    }

    fun openPlayProtectHelp(appId: String, stillBlocked: Boolean = false) {
        playProtectHelpAppIdFlow.value = appId to stillBlocked
    }

    fun dismissPlayProtectHelp() {
        playProtectHelpAppIdFlow.value = null to false
    }

    fun dismissMorphePostInstallDialog() {
        showMorphePostInstallFlow.value = false
    }

    fun setSkipInstallScanPro(enabled: Boolean) {
        downloadManager.setSkipInstallScanPro(enabled)
    }

    fun onScreenResumed() {
        downloadManager.checkStatesOnResume()
        if (downloadManager.canRequestPackageInstalls()) {
            val pendingCatalog = permissionDialogFlow.value
            val pendingOnline = pendingOnlinePermFlow.value
            if (pendingCatalog != null || pendingOnline != null || managerPermissionNeededFlow.value) {
                dismissInstallPermissionDialog()
                if (pendingCatalog != null) {
                    installOrUpdate(pendingCatalog)
                } else if (pendingOnline != null) {
                    installOnlineAppDirect(pendingOnline)
                } else {
                    downloadManager.resumePendingPermissionInstall()
                }
            }
        }
        refreshInstalledStates()
    }

    fun onReturnedFromInstallPermissionSettings() {
        val pendingCatalog = permissionDialogFlow.value
        val pendingOnline = pendingOnlinePermFlow.value
        val hadManagerPending = managerPermissionNeededFlow.value
        dismissInstallPermissionDialog()
        if (!downloadManager.canRequestPackageInstalls()) {
            snackbarFlow.value = "Permission to install unknown apps is still disabled."
            return
        }
        when {
            pendingCatalog != null -> installOrUpdate(pendingCatalog)
            pendingOnline != null -> installOnlineAppDirect(pendingOnline)
            hadManagerPending -> downloadManager.resumePendingPermissionInstall()
        }
    }

    fun uninstallApp(packageName: String) = downloadManager.uninstallApp(packageName)

    fun showReleaseNotes(item: StoreAppItem?) {
        releaseNotesFlow.value = item
    }

    fun toggleFavorite(item: StoreAppItem) {
        val nextFav = !item.entity.isFavorite
        optimisticFavorites.value = optimisticFavorites.value + (item.entity.id to nextFav)
        viewModelScope.launch {
            try {
                storeRepository.toggleFavorite(item.entity.id, item.entity.isFavorite)
            } catch (_: Throwable) {
                optimisticFavorites.value = optimisticFavorites.value + (item.entity.id to item.entity.isFavorite)
                snackbarFlow.value = "Could not save favorite — rolled back"
            } finally {
                optimisticFavorites.value = optimisticFavorites.value - item.entity.id
            }
        }
    }

    fun openVersionRollback(item: StoreAppItem) {
        rollbackStateFlow.value = Triple(item, emptyList(), true)
        viewModelScope.launch {
            val res = storeRepository.fetchOlderReleases(item.entity)
            res.onSuccess { list ->
                rollbackStateFlow.value = Triple(item, list, false)
            }.onFailure {
                rollbackStateFlow.value = Triple(item, emptyList(), false)
                snackbarFlow.value = "Could not load older releases offline."
            }
        }
    }

    fun installRollbackOption(app: StoreAppItem, option: RollbackReleaseOption) {
        val guardKey = "store_rb_${app.entity.id}_${option.tag}"
        if (!ActionIdempotencyGuard.tryAcquire(guardKey, cooldownMs = 1_500L)) return
        try {
            if (!downloadManager.canRequestPackageInstalls()) {
                permissionDialogFlow.value = app
                return
            }
            rollbackStateFlow.value = Triple(null, emptyList(), false)
            val overrideEntity = app.entity.copy(
                latestVersion = option.tag,
                apkDownloadUrl = option.downloadUrl,
                apkFileName = option.fileName,
                apkSizeBytes = option.sizeBytes,
                expectedSha256 = option.sha256
            )
            downloadManager.startOrResumeDownload(overrideEntity)
        } finally {
            ActionIdempotencyGuard.release(guardKey)
        }
    }

    fun dismissRollback() {
        rollbackStateFlow.value = Triple(null, emptyList(), false)
    }

    fun dismissInstallPermissionDialog() {
        permissionDialogFlow.value = null
        pendingOnlinePermFlow.value = null
        managerPermissionNeededFlow.value = false
    }

    fun createInstallPermissionIntent() = downloadManager.createInstallPermissionIntent()

    fun dismissSnackbar() {
        snackbarFlow.value = null
    }

    companion object {
        private const val FOSS_PAGE_SIZE = 30
        private val TERMUX_ADDON_GITHUB_REPOS = mapOf(
            "com.termux" to ("termux" to "termux-app"),
            "com.termux.api" to ("termux" to "termux-api"),
            "com.termux.boot" to ("termux" to "termux-boot"),
            "com.termux.styling" to ("termux" to "termux-styling"),
            "com.termux.widget" to ("termux" to "termux-widget"),
            "com.termux.float" to ("termux" to "termux-float"),
            "com.termux.tasker" to ("termux" to "termux-tasker")
        )
    }
}
