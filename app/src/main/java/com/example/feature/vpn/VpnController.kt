package com.example.feature.vpn

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.feature.tools.network.LocalAdBlockVpnService
import com.tim.basevpn.IConnectionStateListener
import com.tim.basevpn.IVPNService
import com.tim.basevpn.singleProcess.ProtocolsVpnService
import com.tim.basevpn.state.ConnectionState
import com.tim.openvpn.configuration.OpenVPNConfig
import com.tim.openvpn.service.OpenVPNService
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

    private val _standbyNotificationEnabled = MutableStateFlow(prefsStore.isNotificationToggleEnabled())
    val standbyNotificationEnabled: StateFlow<Boolean> = _standbyNotificationEnabled.asStateFlow()

    private val _autoFailoverEnabled = MutableStateFlow(prefsStore.isAutoFailoverEnabled())
    val autoFailoverEnabled: StateFlow<Boolean> = _autoFailoverEnabled.asStateFlow()

    @Volatile
    private var vpnServiceBinder: IVPNService? = null
    @Volatile
    private var isBound = false
    @Volatile
    private var connectedSinceMs = 0L
    @Volatile
    private var lastMetaNotifUpdateMs = 0L
    @Volatile
    private var userRequestedStop = false
    private var watchdogJob: Job? = null
    private var connectJob: Job? = null

    private val stateListener = object : IConnectionStateListener.Stub() {
        override fun stateChanged(state: ConnectionState?) {
            val mapped = when (state) {
                ConnectionState.CONNECTING -> VpnConnectionStage.CONNECTING
                ConnectionState.CONNECTED -> VpnConnectionStage.CONNECTED
                ConnectionState.DISCONNECTING -> VpnConnectionStage.DISCONNECTING
                ConnectionState.DISCONNECTED -> VpnConnectionStage.DISCONNECTED
                ConnectionState.PERMISSION_NOT_GRANTED -> VpnConnectionStage.ERROR
                ConnectionState.IDLE, ConnectionState.READYFORCONNECT, null -> VpnConnectionStage.DISCONNECTED
            }
            handleRemoteStage(mapped)
        }

        override fun trafficUpdate(rxBytes: Long, txBytes: Long, rxSpeed: Long, txSpeed: Long) {
            val current = _traffic.value
            val updated = current.copy(
                rxBytes = rxBytes.coerceAtLeast(0L),
                txBytes = txBytes.coerceAtLeast(0L),
                rxBytesPerSec = rxSpeed.coerceAtLeast(0L),
                txBytesPerSec = txSpeed.coerceAtLeast(0L),
                connectedSinceMs = connectedSinceMs
            )
            _traffic.value = updated

            val now = System.currentTimeMillis()
            if (_stage.value == VpnConnectionStage.CONNECTED && now - lastMetaNotifUpdateMs >= 2_500L) {
                lastMetaNotifUpdateMs = now
                updateActiveNotificationOverlay(updated)
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = IVPNService.Stub.asInterface(service)
            vpnServiceBinder = stub
            isBound = true
            runCatching {
                stub?.registerCallback(stateListener)
                when (stub?.state) {
                    ConnectionState.CONNECTED -> handleRemoteStage(VpnConnectionStage.CONNECTED)
                    ConnectionState.CONNECTING -> handleRemoteStage(VpnConnectionStage.CONNECTING)
                    ConnectionState.DISCONNECTING -> handleRemoteStage(VpnConnectionStage.DISCONNECTING)
                    else -> Unit
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            vpnServiceBinder = null
            isBound = false
            if (!userRequestedStop && _stage.value == VpnConnectionStage.CONNECTING) {
                handleRemoteStage(VpnConnectionStage.ERROR, "Tunnel closed during handshake. Try another server or country.")
            } else {
                handleRemoteStage(VpnConnectionStage.DISCONNECTED)
            }
        }
    }

    init {
        restoreLastSelectedOrMeta()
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
        runCatching {
            if (!isBound) {
                val bindIntent = Intent(context, OpenVPNService::class.java)
                context.bindService(bindIntent, serviceConnection, 0)
            }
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

    fun connect(server: VpnServer, candidatesForFailover: List<VpnServer> = emptyList()) {
        if (VpnService.prepare(context) != null) {
            _statusBanner.value = "Approve Android VPN permission first"
            return
        }

        connectJob?.cancel()
        watchdogJob?.cancel()
        userRequestedStop = false

        connectJob = scope.launch {
            // Ensure mutual exclusion with A2Z's Local AdBlocker VpnService
            if (LocalAdBlockVpnService.isRunning.value) {
                LocalAdBlockVpnService.stop(context)
                delay(280L)
            }

            // If switching servers while connected/connecting, stop previous instance cleanly first
            if (_stage.value.isActiveOrTransitioning) {
                runCatching {
                    vpnServiceBinder?.stopVPN()
                    context.startService(
                        Intent(context, OpenVPNService::class.java).apply {
                            putExtra(ProtocolsVpnService.ACTION_KEY, ProtocolsVpnService.ACTION_STOP_KEY)
                        }
                    )
                }
                delay(320L)
            }

            val rawOvpn = VpnConfigSanitizer.decodeBase64Config(server.ovpnConfigBase64)
            if (rawOvpn.isNullOrBlank()) {
                _stage.value = VpnConnectionStage.ERROR
                _statusBanner.value = "Invalid OpenVPN profile for ${server.displayCountry}"
                return@launch
            }

            val sanitizedOvpn = VpnConfigSanitizer.sanitizeForOpenVpn3(rawOvpn)
            _activeServer.value = server
            prefsStore.setSelectedServerId(server.id)
            _stage.value = VpnConnectionStage.PREPARING
            _traffic.value = VpnTrafficStats()
            connectedSinceMs = 0L

            persistMeta(server, VpnConnectionStage.CONNECTING, _traffic.value)
            cancelStandbyNotification()
            VpnQuickTileService.requestTileRefresh(context)

            val ovpnConfig = OpenVPNConfig(
                name = "${server.flagEmoji} ${server.displayCountry}",
                host = server.ip,
                port = server.port,
                type = server.proto,
                configuration = sanitizedOvpn
            )

            val startIntent = Intent(context, OpenVPNService::class.java).apply {
                putExtra(ProtocolsVpnService.ACTION_KEY, ProtocolsVpnService.ACTION_START_KEY)
                putExtra(OpenVPNService.CONFIGURATION_KEY, ovpnConfig)
                putExtra(ProtocolsVpnService.NOTIFICATION_CLASS_KEY, DroidHubOpenVpnNotification::class.java.name)
            }

            runCatching {
                ContextCompat.startForegroundService(context, startIntent)
            }.onFailure { err ->
                _stage.value = VpnConnectionStage.ERROR
                _statusBanner.value = "Could not start VPN service: ${err.localizedMessage ?: "error"}"
                restoreStandbyIfEnabled()
                VpnQuickTileService.requestTileRefresh(context)
                return@launch
            }

            _stage.value = VpnConnectionStage.CONNECTING
            delay(150L)
            bindIfServiceRunning()

            startHandshakeWatchdog(server, candidatesForFailover)
        }
    }

    private fun startHandshakeWatchdog(current: VpnServer, failoverList: List<VpnServer>) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(20_000L)
            if (!isActive || userRequestedStop) return@launch
            if (_stage.value == VpnConnectionStage.CONNECTING || _stage.value == VpnConnectionStage.PREPARING) {
                val backup = if (_autoFailoverEnabled.value) {
                    val pool = failoverList.ifEmpty { repository.loadCachedCatalog().servers }
                    pool.firstOrNull {
                        it.id != current.id &&
                            it.countryShort.equals(current.countryShort, ignoreCase = true) &&
                            it.isReachable != false
                    } ?: pool.firstOrNull { it.id != current.id && it.isReachable != false }
                } else {
                    null
                }

                if (backup != null && backup.id != current.id) {
                    _statusBanner.value = "${current.displayCountry} node timed out — switching to ${backup.ip}"
                    connect(backup, failoverList.filterNot { it.id == current.id })
                } else {
                    disconnect(userInitiated = false)
                    _stage.value = VpnConnectionStage.ERROR
                    _statusBanner.value = "Connection timed out for ${current.displayCountry}. Try another node or Fastest."
                }
            }
        }
    }

    fun disconnect(userInitiated: Boolean = true) {
        userRequestedStop = userInitiated
        connectJob?.cancel()
        watchdogJob?.cancel()
        if (_stage.value == VpnConnectionStage.DISCONNECTED) {
            restoreStandbyIfEnabled()
            VpnQuickTileService.requestTileRefresh(context)
            return
        }

        _stage.value = VpnConnectionStage.DISCONNECTING
        scope.launch {
            runCatching { vpnServiceBinder?.stopVPN() }
            runCatching {
                context.startService(
                    Intent(context, OpenVPNService::class.java).apply {
                        putExtra(ProtocolsVpnService.ACTION_KEY, ProtocolsVpnService.ACTION_STOP_KEY)
                    }
                )
            }
            delay(300L)
            if (_stage.value == VpnConnectionStage.DISCONNECTING) {
                handleRemoteStage(VpnConnectionStage.DISCONNECTED)
            }
        }
    }

    /**
     * Connects without launching MainActivity (called from Quick Settings Tile or Notification Toggle).
     * Returns `false` if OS VPN permission dialog is required first.
     */
    suspend fun connectQuickFromBackground(): Boolean {
        if (VpnService.prepare(context) != null) {
            return false
        }
        val target = resolveBestReadyServer() ?: run {
            _statusBanner.value = "No VPN servers available right now"
            return true
        }
        connect(target)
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
        val current = _activeServer.value ?: resolveBestReadyServer()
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
                    val server = _activeServer.value ?: resolveBestReadyServer()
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
                val server = _activeServer.value ?: resolveBestReadyServer()
                postStandbyNotification(server)
            }
        }
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        prefsStore.setAutoFailoverEnabled(enabled)
        _autoFailoverEnabled.value = enabled
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun onServiceStoppedBroadcast() {
        if (_stage.value != VpnConnectionStage.DISCONNECTED) {
            handleRemoteStage(VpnConnectionStage.DISCONNECTED)
        } else {
            restoreStandbyIfEnabled()
            VpnQuickTileService.requestTileRefresh(context)
        }
    }

    private fun handleRemoteStage(newStage: VpnConnectionStage, customError: String? = null) {
        _stage.value = newStage
        val server = _activeServer.value
        when (newStage) {
            VpnConnectionStage.CONNECTED -> {
                watchdogJob?.cancel()
                if (connectedSinceMs == 0L) connectedSinceMs = System.currentTimeMillis()
                _traffic.value = _traffic.value.copy(connectedSinceMs = connectedSinceMs)
                if (server != null) persistMeta(server, newStage, _traffic.value)
                cancelStandbyNotification()
                updateActiveNotificationOverlay(_traffic.value)
            }

            VpnConnectionStage.CONNECTING, VpnConnectionStage.PREPARING -> {
                if (server != null) persistMeta(server, newStage, _traffic.value)
                cancelStandbyNotification()
            }

            VpnConnectionStage.DISCONNECTED -> {
                watchdogJob?.cancel()
                connectedSinceMs = 0L
                _traffic.value = VpnTrafficStats()
                if (server != null) persistMeta(server, newStage, _traffic.value)
                restoreStandbyIfEnabled()
            }

            VpnConnectionStage.ERROR -> {
                watchdogJob?.cancel()
                connectedSinceMs = 0L
                _traffic.value = VpnTrafficStats()
                if (customError != null) _statusBanner.value = customError
                if (server != null) persistMeta(server, newStage, _traffic.value)
                restoreStandbyIfEnabled()
            }

            VpnConnectionStage.DISCONNECTING -> {
                if (server != null) persistMeta(server, newStage, _traffic.value)
            }
        }
        VpnQuickTileService.requestTileRefresh(context)
    }

    private suspend fun ensureServersLoaded(): List<VpnServer> {
        val cached = repository.loadCachedCatalog().servers
        if (cached.isNotEmpty()) return cached
        return repository.refreshFromNetwork().servers
    }

    private suspend fun resolveBestReadyServer(): VpnServer? {
        val all = ensureServersLoaded()
        if (all.isEmpty()) return null
        val savedId = prefsStore.getSelectedServerId()
        return all.firstOrNull { it.id == savedId }
            ?: all.firstOrNull { it.isReachable != false }
            ?: all.firstOrNull()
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

    private fun updateActiveNotificationOverlay(stats: VpnTrafficStats) {
        val server = _activeServer.value ?: return
        if (!hasNotificationPermission()) return
        persistMeta(server, _stage.value, stats)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val notif = DroidHubOpenVpnNotification.buildActiveNotification(
            context = context,
            meta = prefsStore.readActiveMeta(),
            isConnected = _stage.value == VpnConnectionStage.CONNECTED
        )
        runCatching { nm.notify(DroidHubOpenVpnNotification.NOTIFICATION_ID_ACTIVE, notif) }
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
}
