package com.example.feature.vpn

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.feature.tools.network.LocalAdBlockVpnService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VpnController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: VpnServerRepository,
    private val prefsStore: VpnPrefsStore
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    private val _stage = MutableStateFlow(VpnConnectionStage.DISCONNECTED)
    val stage: StateFlow<VpnConnectionStage> = _stage.asStateFlow()

    private val _activeServer = MutableStateFlow<VpnServer?>(null)
    val activeServer: StateFlow<VpnServer?> = _activeServer.asStateFlow()

    private val _traffic = MutableStateFlow(VpnTrafficStats())
    val traffic: StateFlow<VpnTrafficStats> = _traffic.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _statusHint = MutableStateFlow<String?>(null)
    val statusHint: StateFlow<String?> = _statusHint.asStateFlow()

    private val _standbyNotificationEnabled = MutableStateFlow(prefsStore.isNotificationToggleEnabled())
    val standbyNotificationEnabled: StateFlow<Boolean> = _standbyNotificationEnabled.asStateFlow()

    private val _autoFailoverEnabled = MutableStateFlow(prefsStore.isAutoFailoverEnabled())
    val autoFailoverEnabled: StateFlow<Boolean> = _autoFailoverEnabled.asStateFlow()

    private val _autoReconnectEnabled = MutableStateFlow(prefsStore.isAutoReconnectEnabled())
    val autoReconnectEnabled: StateFlow<Boolean> = _autoReconnectEnabled.asStateFlow()

    private val _splitTunnelMode = MutableStateFlow(prefsStore.getSplitTunnelMode())
    val splitTunnelMode: StateFlow<VpnSplitTunnelMode> = _splitTunnelMode.asStateFlow()

    private val _splitTunnelPackages = MutableStateFlow(prefsStore.getSplitTunnelPackages())
    val splitTunnelPackages: StateFlow<Set<String>> = _splitTunnelPackages.asStateFlow()

    @Volatile
    private var userRequestedStop = false
    @Volatile
    private var reconnectAttemptCount = 0
    @Volatile
    private var failoverAttemptCount = 0
    @Volatile
    private var didRefreshDuringFailover = false
    @Volatile
    private var lastFailoverPool: List<VpnServer> = emptyList()
    @Volatile
    private var currentFailoverBackups: List<VpnServer> = emptyList()
    @Volatile
    private var networkCallbackRegistered = false
    @Volatile
    private var lastPhysicalNetHash = 0

    private var watchdogJob: Job? = null
    private var connectJob: Job? = null
    private var autoReconnectJob: Job? = null
    private var bgRefreshJob: Job? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val hash = network.hashCode()
            val changed = lastPhysicalNetHash != 0 && lastPhysicalNetHash != hash
            lastPhysicalNetHash = hash
            if (!changed) return

            if (_stage.value == VpnConnectionStage.CONNECTED && _autoReconnectEnabled.value && !userRequestedStop) {
                VpnEngineBridge.notifyNetworkChanged()
            }
        }
    }

    init {
        if (!_standbyNotificationEnabled.value) {
            cancelStandbyNotification()
        }
        restoreLastSelectedOrMeta()
        observeEngineBridge()
    }

    private fun observeEngineBridge() {
        scope.launch {
            VpnEngineBridge.stage.collect { engineStage ->
                handleEngineStage(engineStage)
            }
        }
        scope.launch {
            VpnEngineBridge.traffic.collect { stats ->
                _traffic.value = stats
            }
        }
        scope.launch {
            VpnEngineBridge.errors.collect { errMsg ->
                if (!userRequestedStop) {
                    _statusBanner.value = errMsg
                }
            }
        }
        scope.launch {
            VpnEngineBridge.connectFailures.collect { failure ->
                if (userRequestedStop) return@collect
                val active = _activeServer.value
                // Ignore stale teardown failures from a previous relay already replaced by failover
                if (failure.serverId.isNotBlank() && active != null && failure.serverId != active.id) {
                    return@collect
                }
                handleConnectFailure(failure)
            }
        }
        scope.launch {
            VpnEngineBridge.revokedBySystem.collect {
                userRequestedStop = true
                autoReconnectJob?.cancel()
                watchdogJob?.cancel()
                unregisterNetworkMonitor()
                _statusHint.value = null
                _statusBanner.value = "VPN permission revoked by system"
            }
        }
        scope.launch {
            VpnEngineBridge.unexpectedDrop.collect { reason ->
                if (userRequestedStop) return@collect
                val srv = _activeServer.value
                if (_autoReconnectEnabled.value && srv != null && VpnService.prepare(context) == null) {
                    scheduleAutoReconnect(srv, lastFailoverPool, delayMs = 900L, reason = reason)
                } else {
                    _statusHint.value = null
                    _statusBanner.value = reason ?: "VPN tunnel dropped"
                    handleEngineStage(VpnConnectionStage.ERROR)
                }
            }
        }
    }

    private fun restoreLastSelectedOrMeta() {
        val meta = prefsStore.readActiveMeta()
        if (meta.serverId.isNotBlank()) {
            scope.launch {
                val cached = repository.loadCachedCatalog().servers
                val matched = cached.firstOrNull { it.id == meta.serverId }
                if (matched != null && _activeServer.value == null) {
                    _activeServer.value = matched
                }
            }
        }
    }

    fun bindIfServiceRunning() {
        val bridgeStage = VpnEngineBridge.stage.value
        if (VpnEngineBridge.isServiceRunning() && bridgeStage != _stage.value) {
            handleEngineStage(bridgeStage)
        }
    }

    fun isVpnPermissionGranted(): Boolean =
        runCatching { VpnService.prepare(context) == null }.getOrDefault(false)

    fun setSelectedServer(server: VpnServer) {
        _activeServer.value = server
        prefsStore.setSelectedServerId(server.id)
        persistMeta(server, _stage.value, _traffic.value)
        if (_stage.value == VpnConnectionStage.DISCONNECTED && _standbyNotificationEnabled.value) {
            postStandbyNotification(server)
        }
        VpnQuickTileService.requestTileRefresh(context)
    }

    fun connect(
        server: VpnServer,
        candidatesForFailover: List<VpnServer> = emptyList(),
        skipFastRace: Boolean = false,
        isFailoverHop: Boolean = false
    ) {
        if (VpnService.prepare(context) != null) {
            _statusBanner.value = "Approve Android VPN permission first"
            return
        }

        connectJob?.cancel()
        watchdogJob?.cancel()
        autoReconnectJob?.cancel()
        userRequestedStop = false
        if (!isFailoverHop) {
            reconnectAttemptCount = 0
            failoverAttemptCount = 0
            didRefreshDuringFailover = false
            _statusBanner.value = null
        }

        connectJob = scope.launch {
            var pool = candidatesForFailover
            if (pool.isEmpty()) {
                val cached = repository.loadCachedCatalog()
                pool = cached.servers
                val stale = cached.fetchedAtMs == 0L ||
                    (System.currentTimeMillis() - cached.fetchedAtMs) > AUTO_REFRESH_MAX_AGE_MS
                if (pool.isEmpty()) {
                    _stage.value = VpnConnectionStage.PREPARING
                    _statusHint.value = "Updating live servers…"
                    val fresh = repository.refreshFromNetwork()
                    pool = fresh.servers
                } else if (stale && !isFailoverHop) {
                    triggerBackgroundCatalogRefresh()
                }
            } else if (!isFailoverHop) {
                triggerBackgroundCatalogRefresh()
            }
            lastFailoverPool = pool

            if (LocalAdBlockVpnService.isRunning.value) {
                LocalAdBlockVpnService.stop(context)
                delay(180L)
            }

            if (_stage.value.isActiveOrTransitioning || VpnEngineBridge.isServiceRunning()) {
                runCatching {
                    context.startService(
                        Intent(context, DroidHubOpenVpnService::class.java).apply {
                            action = DroidHubOpenVpnService.ACTION_STOP
                        }
                    )
                }
                delay(180L)
            }

            _stage.value = VpnConnectionStage.PREPARING
            _activeServer.value = server
            if (!isFailoverHop) {
                _statusHint.value = "Finding fastest ${server.displayCountry} relay…"
            }
            cancelStandbyNotification()
            VpnQuickTileService.requestTileRefresh(context)

            // Fast 750ms TCP/UDP pre-check race so dead/auth-rejected IPs are skipped automatically
            val rankedCandidates = if (skipFastRace || server.isCustom) {
                listOf(server)
            } else {
                repository.selectFastestReachableOrder(
                    primary = server,
                    pool = pool,
                    allowCrossCountry = _autoFailoverEnabled.value,
                    maxCandidates = 12
                )
            }

            val chosen = rankedCandidates.firstOrNull() ?: server
            val remainingBackups = (rankedCandidates.drop(1) +
                pool.filter { p -> rankedCandidates.none { it.id == p.id } && p.id != chosen.id })
                .distinctBy { it.id }
            currentFailoverBackups = remainingBackups

            val rawOvpn = VpnConfigSanitizer.decodeBase64Config(chosen.ovpnConfigBase64)
            if (rawOvpn.isNullOrBlank()) {
                repository.markServerFailed(chosen.id, VpnServerRepository.AUTH_FAIL_COOLDOWN_MS)
                handleConnectFailure(
                    VpnConnectFailure(
                        serverId = chosen.id,
                        message = "Invalid OpenVPN profile for ${chosen.displayCountry}",
                        isAuthFailure = false
                    )
                )
                return@launch
            }

            val sanitizedOvpn = VpnConfigSanitizer.sanitizeForOpenVpn3(rawOvpn)
            _activeServer.value = chosen
            prefsStore.setSelectedServerId(chosen.id)
            _traffic.value = VpnTrafficStats()
            _statusHint.value = if (isFailoverHop) {
                "Trying ${chosen.displayCountry} backup (${failoverAttemptCount}/$MAX_FAILOVER_ATTEMPTS)…"
            } else {
                "Connecting to ${chosen.displayCountry}…"
            }
            persistMeta(chosen, VpnConnectionStage.CONNECTING, _traffic.value)
            registerNetworkMonitor()

            val startIntent = Intent(context, DroidHubOpenVpnService::class.java).apply {
                action = DroidHubOpenVpnService.ACTION_START
                putExtra(DroidHubOpenVpnService.EXTRA_OVPN_CONFIG, sanitizedOvpn)
                putExtra(DroidHubOpenVpnService.EXTRA_SPLIT_MODE, _splitTunnelMode.value.name)
                putExtra(DroidHubOpenVpnService.EXTRA_SERVER_ID, chosen.id)
                putExtra(DroidHubOpenVpnService.EXTRA_IS_CUSTOM, chosen.isCustom)
                putStringArrayListExtra(
                    DroidHubOpenVpnService.EXTRA_SPLIT_PACKAGES,
                    ArrayList(_splitTunnelPackages.value)
                )
            }

            runCatching {
                ContextCompat.startForegroundService(context, startIntent)
            }.onFailure { err ->
                _statusHint.value = null
                _stage.value = VpnConnectionStage.ERROR
                _statusBanner.value = "Could not start VPN service: ${err.localizedMessage ?: "error"}"
                restoreStandbyIfEnabled()
                VpnQuickTileService.requestTileRefresh(context)
                return@launch
            }

            _stage.value = VpnConnectionStage.CONNECTING
            VpnQuickTileService.requestTileRefresh(context)
            startHandshakeWatchdog(chosen, remainingBackups)
        }
    }

    private fun triggerBackgroundCatalogRefresh() {
        if (bgRefreshJob?.isActive == true) return
        bgRefreshJob = scope.launch {
            val fresh = repository.refreshFromNetwork()
            if (fresh.servers.isNotEmpty()) {
                lastFailoverPool = fresh.servers
            }
        }
    }

    private fun handleConnectFailure(failure: VpnConnectFailure) {
        if (userRequestedStop) return
        watchdogJob?.cancel()
        val current = _activeServer.value
        val failedId = failure.serverId.ifBlank { current?.id.orEmpty() }
        if (failedId.isNotBlank()) {
            repository.markServerFailed(
                serverId = failedId,
                ttlMs = if (failure.isAuthFailure) {
                    VpnServerRepository.AUTH_FAIL_COOLDOWN_MS
                } else {
                    VpnServerRepository.DEFAULT_FAIL_COOLDOWN_MS
                }
            )
        }

        val canFailover = _autoFailoverEnabled.value &&
            current?.isCustom != true &&
            failoverAttemptCount < MAX_FAILOVER_ATTEMPTS

        if (canFailover) {
            scope.launch {
                val backup = pickNextHealthyBackup(current)
                if (backup != null) {
                    failoverAttemptCount++
                    _stage.value = VpnConnectionStage.CONNECTING
                    _statusHint.value = if (failure.isAuthFailure) {
                        "Switching relay for ${backup.displayCountry}…"
                    } else {
                        "Trying faster ${backup.displayCountry} relay…"
                    }
                    val remaining = currentFailoverBackups.filterNot { it.id == failedId || it.id == backup.id }
                    connect(
                        server = backup,
                        candidatesForFailover = remaining.ifEmpty { lastFailoverPool.filterNot { it.id == failedId } },
                        skipFastRace = true,
                        isFailoverHop = true
                    )
                } else if (!didRefreshDuringFailover) {
                    didRefreshDuringFailover = true
                    _statusHint.value = "Updating fresh server list…"
                    val fresh = repository.refreshFromNetwork()
                    val freshPool = fresh.servers.filterNot { repository.isServerCoolingDown(it.id) }
                    val next = freshPool.firstOrNull {
                        current != null && it.countryShort.equals(current.countryShort, ignoreCase = true)
                    } ?: freshPool.firstOrNull()
                    if (next != null) {
                        failoverAttemptCount++
                        lastFailoverPool = fresh.servers
                        connect(next, fresh.servers, skipFastRace = false, isFailoverHop = true)
                    } else {
                        finishWithError(failure.message)
                    }
                } else {
                    finishWithError(failure.message)
                }
            }
        } else {
            finishWithError(failure.message)
        }
    }

    private fun pickNextHealthyBackup(current: VpnServer?): VpnServer? {
        val candidates = (currentFailoverBackups + lastFailoverPool).distinctBy { it.id }
            .filter { it.id != current?.id && !repository.isServerCoolingDown(it.id) && it.isReachable != false }
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull {
            current != null && it.countryShort.equals(current.countryShort, ignoreCase = true)
        } ?: candidates.firstOrNull()
    }

    private fun finishWithError(reason: String) {
        _statusHint.value = null
        _stage.value = VpnConnectionStage.ERROR
        _statusBanner.value = reason.ifBlank { "Could not connect right now. Tap to try another server." }
        restoreStandbyIfEnabled()
        VpnQuickTileService.requestTileRefresh(context)
    }

    private fun startHandshakeWatchdog(current: VpnServer, backups: List<VpnServer>) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(7_500L)
            if (!isActive || userRequestedStop) return@launch
            val curStage = _stage.value
            if (curStage == VpnConnectionStage.CONNECTING || curStage == VpnConnectionStage.PREPARING) {
                currentFailoverBackups = backups
                handleConnectFailure(
                    VpnConnectFailure(
                        serverId = current.id,
                        message = "Connection timed out for ${current.displayCountry}. Tap to retry.",
                        isAuthFailure = false
                    )
                )
            }
        }
    }

    private fun scheduleAutoReconnect(
        server: VpnServer,
        pool: List<VpnServer>,
        delayMs: Long,
        reason: String? = null
    ) {
        if (reconnectAttemptCount >= MAX_AUTO_RECONNECT_ATTEMPTS) {
            _stage.value = VpnConnectionStage.ERROR
            _statusBanner.value = reason ?: "VPN disconnected. Tap Connect Now to retry."
            restoreStandbyIfEnabled()
            return
        }
        reconnectAttemptCount++
        val attemptNum = reconnectAttemptCount
        autoReconnectJob?.cancel()
        autoReconnectJob = scope.launch {
            _stage.value = VpnConnectionStage.PREPARING
            _statusBanner.value = "Reconnecting VPN (attempt $attemptNum/$MAX_AUTO_RECONNECT_ATTEMPTS)…"
            delay(delayMs * attemptNum)
            if (!isActive || userRequestedStop) return@launch
            val nextTarget = if (attemptNum == 1) server else {
                pool.firstOrNull {
                    it.id != server.id &&
                        it.countryShort.equals(server.countryShort, ignoreCase = true) &&
                        it.isReachable != false
                } ?: server
            }
            connect(nextTarget, pool)
        }
    }

    fun disconnect(userInitiated: Boolean = true) {
        userRequestedStop = userInitiated
        reconnectAttemptCount = 0
        failoverAttemptCount = 0
        _statusHint.value = null
        connectJob?.cancel()
        watchdogJob?.cancel()
        autoReconnectJob?.cancel()
        unregisterNetworkMonitor()

        if (_stage.value == VpnConnectionStage.DISCONNECTED && !VpnEngineBridge.isServiceRunning()) {
            restoreStandbyIfEnabled()
            VpnQuickTileService.requestTileRefresh(context)
            return
        }

        _stage.value = VpnConnectionStage.DISCONNECTING
        scope.launch {
            runCatching {
                context.startService(
                    Intent(context, DroidHubOpenVpnService::class.java).apply {
                        action = DroidHubOpenVpnService.ACTION_STOP
                    }
                )
            }
            delay(250L)
            if (_stage.value == VpnConnectionStage.DISCONNECTING) {
                handleEngineStage(VpnConnectionStage.DISCONNECTED)
            }
        }
    }

    suspend fun connectQuickFromBackground(): Boolean {
        if (VpnService.prepare(context) != null) {
            return false
        }
        val all = ensureServersLoaded()
        val target = resolveBestReadyServer(all) ?: run {
            _statusBanner.value = "No VPN servers available right now"
            return true
        }
        connect(target, all)
        return true
    }

    suspend fun switchCountryFromBackground() {
        if (VpnService.prepare(context) != null) {
            return
        }
        val all = ensureServersLoaded()
        if (all.isEmpty()) return
        val current = _activeServer.value
        val byCountry = all.groupBy { it.countryShort }
            .values
            .mapNotNull { list -> list.firstOrNull { it.isReachable != false } ?: list.firstOrNull() }
            .sortedBy { it.effectivePingMs }

        val next = if (current == null) {
            byCountry.firstOrNull()
        } else {
            val idx = byCountry.indexOfFirst { it.countryShort.equals(current.countryShort, ignoreCase = true) }
            if (idx >= 0 && byCountry.size > 1) {
                byCountry[(idx + 1) % byCountry.size]
            } else {
                all.firstOrNull { it.id != current.id } ?: byCountry.firstOrNull()
            }
        } ?: return

        connect(next, all)
    }

    suspend fun cycleReadyCountryFromBackground() {
        val all = ensureServersLoaded()
        if (all.isEmpty()) return
        val current = _activeServer.value ?: resolveBestReadyServer(all)
        val byCountry = all.groupBy { it.countryShort }
            .values
            .mapNotNull { list -> list.firstOrNull { it.isReachable != false } ?: list.firstOrNull() }
            .sortedBy { it.effectivePingMs }
        if (byCountry.isEmpty()) return

        val idx = byCountry.indexOfFirst { it.countryShort.equals(current?.countryShort, ignoreCase = true) }
        val next = byCountry[(idx + 1).mod(byCountry.size)]
        setSelectedServer(next)
    }

    fun setNotificationToggleEnabled(enabled: Boolean) {
        prefsStore.setNotificationToggleEnabled(enabled)
        _standbyNotificationEnabled.value = enabled
        if (enabled) {
            if (_stage.value == VpnConnectionStage.DISCONNECTED || _stage.value == VpnConnectionStage.ERROR) {
                scope.launch {
                    val all = ensureServersLoaded()
                    val server = _activeServer.value ?: resolveBestReadyServer(all)
                    postStandbyNotification(server)
                }
            }
        } else {
            cancelStandbyNotification()
        }
    }

    fun syncStandbyNotificationNow() {
        if (!_standbyNotificationEnabled.value) {
            cancelStandbyNotification()
            return
        }
        if (_stage.value == VpnConnectionStage.DISCONNECTED || _stage.value == VpnConnectionStage.ERROR) {
            scope.launch {
                val all = ensureServersLoaded()
                val server = _activeServer.value ?: resolveBestReadyServer(all)
                postStandbyNotification(server)
            }
        }
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        prefsStore.setAutoFailoverEnabled(enabled)
        _autoFailoverEnabled.value = enabled
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        prefsStore.setAutoReconnectEnabled(enabled)
        _autoReconnectEnabled.value = enabled
    }

    fun updateSplitTunneling(mode: VpnSplitTunnelMode, packages: Set<String>) {
        prefsStore.setSplitTunnelMode(mode)
        prefsStore.setSplitTunnelPackages(packages)
        _splitTunnelMode.value = mode
        _splitTunnelPackages.value = packages

        val current = _activeServer.value
        if (mode != VpnSplitTunnelMode.ALL_APPS && _stage.value == VpnConnectionStage.CONNECTED && current != null) {
            _statusBanner.value = "Re-applying split tunnel rules on ${current.displayCountry}…"
            connect(current, lastFailoverPool, skipFastRace = true)
        } else if (_stage.value == VpnConnectionStage.CONNECTED && current != null) {
            _statusBanner.value = "Restoring full-device VPN tunnel…"
            connect(current, lastFailoverPool, skipFastRace = true)
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun onServiceStoppedBroadcast() {
        if (_stage.value != VpnConnectionStage.DISCONNECTED) {
            handleEngineStage(VpnConnectionStage.DISCONNECTED)
        } else {
            restoreStandbyIfEnabled()
            VpnQuickTileService.requestTileRefresh(context)
        }
    }

    private fun handleEngineStage(newStage: VpnConnectionStage) {
        _stage.value = newStage
        val server = _activeServer.value
        when (newStage) {
            VpnConnectionStage.CONNECTED -> {
                watchdogJob?.cancel()
                reconnectAttemptCount = 0
                failoverAttemptCount = 0
                _statusHint.value = null
                _statusBanner.value = null
                if (server != null) persistMeta(server, newStage, _traffic.value)
                cancelStandbyNotification()
            }

            VpnConnectionStage.CONNECTING, VpnConnectionStage.PREPARING -> {
                if (server != null) persistMeta(server, newStage, _traffic.value)
                cancelStandbyNotification()
            }

            VpnConnectionStage.DISCONNECTED -> {
                watchdogJob?.cancel()
                if (userRequestedStop) {
                    autoReconnectJob?.cancel()
                    _statusHint.value = null
                }
                unregisterNetworkMonitor()
                _traffic.value = VpnTrafficStats()
                if (server != null) persistMeta(server, newStage, _traffic.value)
                restoreStandbyIfEnabled()
            }

            VpnConnectionStage.ERROR -> {
                watchdogJob?.cancel()
                if (userRequestedStop) {
                    autoReconnectJob?.cancel()
                    _statusHint.value = null
                }
                unregisterNetworkMonitor()
                _traffic.value = VpnTrafficStats()
                if (server != null) persistMeta(server, newStage, _traffic.value)
                restoreStandbyIfEnabled()
            }

            VpnConnectionStage.DISCONNECTING -> {
                if (server != null) persistMeta(server, newStage, _traffic.value)
            }
        }
        VpnQuickTileService.requestTileRefresh(context)
    }

    private fun registerNetworkMonitor() {
        if (networkCallbackRegistered) return
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(req, networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterNetworkMonitor() {
        if (!networkCallbackRegistered) return
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            cm.unregisterNetworkCallback(networkCallback)
        }
        networkCallbackRegistered = false
        lastPhysicalNetHash = 0
    }

    private suspend fun ensureServersLoaded(): List<VpnServer> {
        val cached = repository.loadCachedCatalog().servers
        if (cached.isNotEmpty()) return cached
        return repository.refreshFromNetwork().servers
    }

    private suspend fun resolveBestReadyServer(pool: List<VpnServer>): VpnServer? {
        if (pool.isEmpty()) return null
        val savedId = prefsStore.getSelectedServerId()
        return pool.firstOrNull { it.id == savedId }
            ?: pool.firstOrNull { it.isReachable != false }
            ?: pool.firstOrNull()
    }

    private fun persistMeta(server: VpnServer, stage: VpnConnectionStage, stats: VpnTrafficStats) {
        prefsStore.saveActiveMeta(
            VpnActiveMeta(
                serverId = server.id,
                hostName = server.hostName,
                countryName = server.displayCountry,
                countryCode = server.countryShort,
                flagEmoji = server.flagEmoji,
                ip = server.ip,
                port = server.port,
                proto = server.proto,
                pingMs = server.effectivePingMs,
                stageName = stage.name,
                connectedSinceMs = stats.connectedSinceMs,
                rxBytesPerSec = stats.rxBytesPerSec,
                txBytesPerSec = stats.txBytesPerSec
            )
        )
    }

    private fun restoreStandbyIfEnabled() {
        if (!_standbyNotificationEnabled.value) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (!hasNotificationPermission()) return
        runCatching { nm.cancel(DroidHubOpenVpnNotification.NOTIFICATION_ID_ACTIVE) }
        postStandbyNotification(_activeServer.value)
    }

    private fun postStandbyNotification(readyServer: VpnServer?) {
        if (!hasNotificationPermission()) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = DroidHubOpenVpnNotification.buildStandbyToggleNotification(context, readyServer)
        runCatching { nm.notify(DroidHubOpenVpnNotification.NOTIFICATION_ID_STANDBY, notif) }
    }

    private fun cancelStandbyNotification() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { nm.cancel(DroidHubOpenVpnNotification.NOTIFICATION_ID_STANDBY) }
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val MAX_AUTO_RECONNECT_ATTEMPTS = 4
        private const val MAX_FAILOVER_ATTEMPTS = 6
        private const val AUTO_REFRESH_MAX_AGE_MS = 3 * 60_000L
    }
}
