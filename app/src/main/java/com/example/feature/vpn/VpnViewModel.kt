package com.example.feature.vpn

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Immutable
data class VpnUiState(
    val stage: VpnConnectionStage = VpnConnectionStage.DISCONNECTED,
    val activeServer: VpnServer? = null,
    val fastestServer: VpnServer? = null,
    val traffic: VpnTrafficStats = VpnTrafficStats(),
    val elapsedMs: Long = 0L,
    val countryGroups: List<VpnCountryGroup> = emptyList(),
    val totalServerCount: Int = 0,
    val totalCountryCount: Int = 0,
    val searchQuery: String = "",
    val filterMode: VpnFilterMode = VpnFilterMode.ALL,
    val regionFilter: VpnRegion = VpnRegion.ALL,
    val favoriteIds: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isProbingPing: Boolean = false,
    val lastSyncedMs: Long = 0L,
    val publicIpInfo: VpnPublicIpInfo? = null,
    val isCheckingIp: Boolean = false,
    val notificationToggleEnabled: Boolean = true,
    val autoFailoverEnabled: Boolean = true,
    val autoReconnectEnabled: Boolean = true,
    val splitTunnelMode: VpnSplitTunnelMode = VpnSplitTunnelMode.ALL_APPS,
    val splitTunnelPackages: Set<String> = emptySet(),
    val installedApps: List<InstalledAppChoice> = emptyList(),
    val isLoadingApps: Boolean = false,
    val pendingConnectAfterPermission: VpnServer? = null,
    val statusHint: String? = null,
    val statusMessage: String? = null
)

@HiltViewModel
class VpnViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: VpnServerRepository,
    private val prefsStore: VpnPrefsStore,
    private val controller: VpnController
) : ViewModel() {

    private val rawServers = MutableStateFlow<List<VpnServer>>(emptyList())
    private val searchQuery = MutableStateFlow("")
    private val filterMode = MutableStateFlow(VpnFilterMode.ALL)
    private val regionFilter = MutableStateFlow(VpnRegion.ALL)
    private val favoriteIds = MutableStateFlow(prefsStore.getFavoriteIds())
    private val isLoading = MutableStateFlow(true)
    private val isRefreshing = MutableStateFlow(false)
    private val isProbingPing = MutableStateFlow(false)
    private val lastSyncedMs = MutableStateFlow(0L)
    private val elapsedMs = MutableStateFlow(0L)
    private val publicIpInfo = MutableStateFlow<VpnPublicIpInfo?>(null)
    private val isCheckingIp = MutableStateFlow(false)
    private val pendingServerAfterPermission = MutableStateFlow<VpnServer?>(null)
    private val localBanner = MutableStateFlow<String?>(null)
    private val installedApps = MutableStateFlow<List<InstalledAppChoice>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)

    private val filterGroupState = combine(
        rawServers,
        searchQuery,
        filterMode,
        regionFilter,
        favoriteIds
    ) { servers, q, mode, region, favs ->
        val groups = repository.groupByCountry(servers, mode, favs, q, region)
        val countriesTotal = servers.map { it.countryShort.ifBlank { it.displayCountry } }.distinct().size
        val fastest = servers.firstOrNull { it.isReachable != false } ?: servers.firstOrNull()
        FilterDerived(groups, servers.size, countriesTotal, fastest, q, mode, region, favs)
    }

    private val settingsAndProSlice = combine(
        controller.standbyNotificationEnabled,
        controller.autoFailoverEnabled,
        controller.autoReconnectEnabled,
        controller.splitTunnelMode,
        controller.splitTunnelPackages,
        installedApps,
        isLoadingApps
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        ProSettingsSlice(
            notifOn = arr[0] as Boolean,
            autoFailover = arr[1] as Boolean,
            autoReconnect = arr[2] as Boolean,
            splitMode = arr[3] as VpnSplitTunnelMode,
            splitPackages = arr[4] as Set<String>,
            apps = arr[5] as List<InstalledAppChoice>,
            loadingApps = arr[6] as Boolean
        )
    }

    private val statusSlice = combine(
        isLoading,
        isRefreshing,
        isProbingPing,
        lastSyncedMs,
        publicIpInfo,
        isCheckingIp,
        pendingServerAfterPermission,
        localBanner,
        controller.statusBanner,
        controller.statusHint
    ) { arr ->
        StatusSlice(
            isLoading = arr[0] as Boolean,
            isRefreshing = arr[1] as Boolean,
            isProbingPing = arr[2] as Boolean,
            lastSyncedMs = arr[3] as Long,
            publicIpInfo = arr[4] as VpnPublicIpInfo?,
            isCheckingIp = arr[5] as Boolean,
            pendingServer = arr[6] as VpnServer?,
            banner = (arr[7] as String?) ?: (arr[8] as String?),
            hint = arr[9] as String?
        )
    }

    val uiState: StateFlow<VpnUiState> = combine(
        controller.stage,
        controller.activeServer,
        controller.traffic,
        elapsedMs,
        settingsAndProSlice,
        filterGroupState,
        statusSlice
    ) { arr ->
        val stage = arr[0] as VpnConnectionStage
        val active = arr[1] as VpnServer?
        val traffic = arr[2] as VpnTrafficStats
        val elapsed = arr[3] as Long
        val pro = arr[4] as ProSettingsSlice
        val derived = arr[5] as FilterDerived
        val slice = arr[6] as StatusSlice

        VpnUiState(
            stage = stage,
            activeServer = active ?: derived.fastest,
            fastestServer = derived.fastest,
            traffic = traffic,
            elapsedMs = elapsed,
            countryGroups = derived.groups,
            totalServerCount = derived.totalServers,
            totalCountryCount = derived.totalCountries,
            searchQuery = derived.query,
            filterMode = derived.mode,
            regionFilter = derived.region,
            favoriteIds = derived.favorites,
            isLoading = slice.isLoading,
            isRefreshing = slice.isRefreshing,
            isProbingPing = slice.isProbingPing,
            lastSyncedMs = slice.lastSyncedMs,
            publicIpInfo = slice.publicIpInfo,
            isCheckingIp = slice.isCheckingIp,
            notificationToggleEnabled = pro.notifOn,
            autoFailoverEnabled = pro.autoFailover,
            autoReconnectEnabled = pro.autoReconnect,
            splitTunnelMode = pro.splitMode,
            splitTunnelPackages = pro.splitPackages,
            installedApps = pro.apps,
            isLoadingApps = pro.loadingApps,
            pendingConnectAfterPermission = slice.pendingServer,
            statusHint = slice.hint,
            statusMessage = slice.banner
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), VpnUiState())

    private var previousStage = VpnConnectionStage.DISCONNECTED

    init {
        controller.bindIfServiceRunning()
        controller.syncStandbyNotificationNow()
        loadInitialCatalog()
        observeConnectionTicker()
    }

    private fun loadInitialCatalog() {
        viewModelScope.launch {
            val cached = repository.loadCachedCatalog()
            if (cached.servers.isNotEmpty()) {
                rawServers.value = cached.servers
                lastSyncedMs.value = cached.fetchedAtMs
                isLoading.value = false
                if (controller.activeServer.value == null) {
                    val savedId = prefsStore.getSelectedServerId()
                    val picked = cached.servers.firstOrNull { it.id == savedId } ?: cached.servers.first()
                    controller.setSelectedServer(picked)
                }
            }
            val ageMs = System.currentTimeMillis() - cached.fetchedAtMs
            if (cached.servers.isEmpty() || ageMs > 5 * 60_000L) {
                refreshCatalog(showSpinner = cached.servers.isEmpty())
            } else {
                probeVisibleLatencies()
            }
        }
    }

    private fun observeConnectionTicker() {
        viewModelScope.launch {
            while (true) {
                val st = controller.stage.value
                val since = controller.traffic.value.connectedSinceMs
                elapsedMs.value = if (st == VpnConnectionStage.CONNECTED && since > 0L) {
                    (System.currentTimeMillis() - since).coerceAtLeast(0L)
                } else {
                    0L
                }

                if (st == VpnConnectionStage.CONNECTED && previousStage != VpnConnectionStage.CONNECTED) {
                    delay(1_000L)
                    checkPublicIp()
                } else if (st == VpnConnectionStage.DISCONNECTED && previousStage == VpnConnectionStage.CONNECTED) {
                    publicIpInfo.value = null
                }
                previousStage = st
                delay(1_000L)
            }
        }
    }

    fun refreshCatalog(showSpinner: Boolean = true) {
        viewModelScope.launch {
            if (showSpinner && rawServers.value.isEmpty()) isLoading.value = true
            isRefreshing.value = true
            repository.clearFailedCooldowns()

            val result = repository.refreshFromNetwork()
            if (result.servers.isNotEmpty()) {
                rawServers.value = result.servers
                lastSyncedMs.value = result.fetchedAtMs
                if (controller.activeServer.value == null) {
                    val savedId = prefsStore.getSelectedServerId()
                    val picked = result.servers.firstOrNull { it.id == savedId } ?: result.servers.first()
                    controller.setSelectedServer(picked)
                }
                controller.syncStandbyNotificationNow()
                probeVisibleLatencies()
            } else if (!result.errorMessage.isNullOrBlank()) {
                localBanner.value = result.errorMessage
            }

            isLoading.value = false
            isRefreshing.value = false
        }
    }

    fun probeVisibleLatencies() {
        val current = rawServers.value
        if (current.isEmpty() || isProbingPing.value) return
        viewModelScope.launch {
            isProbingPing.value = true
            val probed = repository.probeLatencies(current)
            rawServers.value = probed
            isProbingPing.value = false
        }
    }

    fun loadInstalledAppsIfNeeded() {
        if (installedApps.value.isNotEmpty() || isLoadingApps.value) return
        viewModelScope.launch {
            isLoadingApps.value = true
            val list = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val selfPkg = context.packageName
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .asSequence()
                    .filter { it.packageName != selfPkg }
                    .map { app ->
                        val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                        val label = runCatching { pm.getApplicationLabel(app).toString() }
                            .getOrDefault(app.packageName)
                            .ifBlank { app.packageName }
                        InstalledAppChoice(
                            packageName = app.packageName,
                            appName = label,
                            isSystemApp = isSys
                        )
                    }
                    .sortedWith(compareBy<InstalledAppChoice>({ it.isSystemApp }, { it.appName.lowercase() }))
                    .toList()
            }
            installedApps.value = list
            isLoadingApps.value = false
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterModeChange(mode: VpnFilterMode) {
        filterMode.value = mode
    }

    fun onRegionChange(region: VpnRegion) {
        regionFilter.value = region
    }

    fun toggleFavorite(serverId: String) {
        favoriteIds.value = prefsStore.toggleFavoriteId(serverId)
    }

    fun connectOrTogglePrimary() {
        val stage = controller.stage.value
        if (stage.isActiveOrTransitioning) {
            controller.disconnect(userInitiated = true)
            return
        }
        val current = controller.activeServer.value
        val target = when {
            current != null && !repository.isServerCoolingDown(current.id) -> current
            else -> rawServers.value.firstOrNull {
                !repository.isServerCoolingDown(it.id) && it.isReachable != false
            } ?: current ?: uiState.value.fastestServer ?: rawServers.value.firstOrNull()
        }
        if (target == null) {
            localBanner.value = "Updating live server list… please wait a moment."
            refreshCatalog(showSpinner = true)
            return
        }
        requestConnect(target)
    }

    fun connectFastest() {
        val target = rawServers.value.firstOrNull {
            !repository.isServerCoolingDown(it.id) && it.isReachable != false
        } ?: rawServers.value.firstOrNull { it.isReachable != false }
            ?: rawServers.value.firstOrNull()
        if (target == null) {
            refreshCatalog(showSpinner = true)
            return
        }
        requestConnect(target)
    }

    fun selectServerOnly(server: VpnServer) {
        controller.setSelectedServer(server)
    }

    fun requestConnect(server: VpnServer) {
        if (!controller.isVpnPermissionGranted()) {
            pendingServerAfterPermission.value = server
            return
        }
        pendingServerAfterPermission.value = null
        controller.connect(server, rawServers.value)
    }

    fun onPermissionResult(granted: Boolean) {
        val server = pendingServerAfterPermission.value
        pendingServerAfterPermission.value = null
        if (granted && server != null) {
            controller.connect(server, rawServers.value)
        } else if (!granted) {
            localBanner.value = "VPN permission is needed to create an encrypted tunnel."
        }
    }

    fun disconnect() {
        controller.disconnect(userInitiated = true)
    }

    fun setNotificationToggleEnabled(enabled: Boolean) {
        controller.setNotificationToggleEnabled(enabled)
        localBanner.value = if (enabled) {
            "Quick Toggle pinned to notification shade — connect directly without opening app."
        } else {
            "Notification Bar Quick Toggle hidden."
        }
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        controller.setAutoFailoverEnabled(enabled)
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        controller.setAutoReconnectEnabled(enabled)
    }

    fun updateSplitTunneling(mode: VpnSplitTunnelMode, packages: Set<String>) {
        controller.updateSplitTunneling(mode, packages)
    }

    fun checkPublicIp() {
        if (isCheckingIp.value) return
        viewModelScope.launch {
            isCheckingIp.value = true
            repository.fetchPublicIpInfo()
                .onSuccess { publicIpInfo.value = it }
                .onFailure { localBanner.value = "Could not verify public IP: ${it.localizedMessage ?: "error"}" }
            isCheckingIp.value = false
        }
    }

    fun importOvpnProfile(uri: Uri) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        .orEmpty()
                    val fileName = uri.lastPathSegment.orEmpty().ifBlank { "Imported Profile" }
                    VpnConfigSanitizer.buildCustomServerFromOvpn(text, fileName)
                }.getOrNull()
            }
            if (imported == null) {
                localBanner.value = "Could not parse .ovpn profile (missing remote or <ca> block)."
                return@launch
            }
            prefsStore.addCustomServer(imported)
            rawServers.value = listOf(imported) + rawServers.value.filterNot { it.id == imported.id }
            filterMode.value = VpnFilterMode.CUSTOM
            localBanner.value = "Imported ${imported.hostName}. Connecting…"
            requestConnect(imported)
        }
    }

    fun removeCustomServer(serverId: String) {
        prefsStore.removeCustomServer(serverId)
        rawServers.value = rawServers.value.filterNot { it.id == serverId }
    }

    fun postBanner(msg: String) {
        localBanner.value = msg
    }

    fun clearBanner() {
        localBanner.value = null
        controller.clearBanner()
    }

    private data class FilterDerived(
        val groups: List<VpnCountryGroup>,
        val totalServers: Int,
        val totalCountries: Int,
        val fastest: VpnServer?,
        val query: String,
        val mode: VpnFilterMode,
        val region: VpnRegion,
        val favorites: Set<String>
    )

    private data class ProSettingsSlice(
        val notifOn: Boolean,
        val autoFailover: Boolean,
        val autoReconnect: Boolean,
        val splitMode: VpnSplitTunnelMode,
        val splitPackages: Set<String>,
        val apps: List<InstalledAppChoice>,
        val loadingApps: Boolean
    )

    private data class StatusSlice(
        val isLoading: Boolean,
        val isRefreshing: Boolean,
        val isProbingPing: Boolean,
        val lastSyncedMs: Long,
        val publicIpInfo: VpnPublicIpInfo?,
        val isCheckingIp: Boolean,
        val pendingServer: VpnServer?,
        val banner: String?,
        val hint: String?
    )
}
