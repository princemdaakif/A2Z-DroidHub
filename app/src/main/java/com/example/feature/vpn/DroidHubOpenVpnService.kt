package com.example.feature.vpn

import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.core.app.ServiceCompat
import net.openvpn.ovpn3.ClientAPI_Config
import net.openvpn.ovpn3.ClientAPI_Event
import net.openvpn.ovpn3.ClientAPI_ExternalPKICertRequest
import net.openvpn.ovpn3.ClientAPI_ExternalPKISignRequest
import net.openvpn.ovpn3.ClientAPI_LogInfo
import net.openvpn.ovpn3.ClientAPI_OpenVPNClient
import net.openvpn.ovpn3.ClientAPI_ProvideCreds
import net.openvpn.ovpn3.ClientAPI_StringVec
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.Inet4Address
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class VpnConnectFailure(
    val serverId: String,
    val message: String,
    val isAuthFailure: Boolean
)

/**
 * In-process state/telemetry bridge between [DroidHubOpenVpnService] and [VpnController].
 */
object VpnEngineBridge {
    private val _stage = MutableStateFlow(VpnConnectionStage.DISCONNECTED)
    val stage: StateFlow<VpnConnectionStage> = _stage.asStateFlow()

    private val _traffic = MutableStateFlow(VpnTrafficStats())
    val traffic: StateFlow<VpnTrafficStats> = _traffic.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private val _connectFailures = MutableSharedFlow<VpnConnectFailure>(extraBufferCapacity = 8)
    val connectFailures: SharedFlow<VpnConnectFailure> = _connectFailures.asSharedFlow()

    private val _revokedBySystem = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val revokedBySystem: SharedFlow<Unit> = _revokedBySystem.asSharedFlow()

    private val _unexpectedDrop = MutableSharedFlow<String?>(extraBufferCapacity = 4)
    val unexpectedDrop: SharedFlow<String?> = _unexpectedDrop.asSharedFlow()

    @Volatile
    private var activeRunner: DroidHubOpenVpnService? = null

    internal fun attachService(service: DroidHubOpenVpnService?) {
        activeRunner = service
    }

    fun isServiceRunning(): Boolean = activeRunner != null

    fun notifyNetworkChanged() {
        runCatching { activeRunner?.reconnectOnNetworkChange() }
    }

    internal fun emitStage(stage: VpnConnectionStage) {
        _stage.value = stage
    }

    internal fun emitTraffic(stats: VpnTrafficStats) {
        _traffic.value = stats
    }

    internal fun emitError(message: String) {
        if (message.isNotBlank()) _errors.tryEmit(message)
    }

    internal fun emitConnectFailure(serverId: String, message: String, isAuthFailure: Boolean) {
        _connectFailures.tryEmit(
            VpnConnectFailure(
                serverId = serverId,
                message = message,
                isAuthFailure = isAuthFailure
            )
        )
    }

    internal fun emitRevoked() {
        _revokedBySystem.tryEmit(Unit)
    }

    internal fun emitUnexpectedDrop(reason: String?) {
        _unexpectedDrop.tryEmit(reason)
    }
}

/**
 * Pure Kotlin IPv4 CIDR planner supporting route inclusion & exclusion subtraction cleanly
 * across Android 9–16 without depending on API 33+ Builder.excludeRoute().
 */
class VpnRoutePlanner {
    private data class Interval(val start: Long, val end: Long)

    private val includes = mutableListOf<Interval>()
    private val excludes = mutableListOf<Interval>()

    fun clear() {
        includes.clear()
        excludes.clear()
    }

    fun addInclude(ip: String, prefixLen: Int) {
        toInterval(ip, prefixLen)?.let { includes.add(it) }
    }

    fun addExclude(ip: String, prefixLen: Int) {
        toInterval(ip, prefixLen)?.let { excludes.add(it) }
    }

    fun resolveRoutes(): List<Pair<String, Int>> {
        if (includes.isEmpty()) return emptyList()

        val mergedIncludes = mergeIntervals(includes)
        val mergedExcludes = mergeIntervals(excludes)

        val remaining = mutableListOf<Interval>()
        for (inc in mergedIncludes) {
            var curStart = inc.start
            val incEnd = inc.end
            for (exc in mergedExcludes) {
                if (exc.end < curStart) continue
                if (exc.start > incEnd) break
                if (exc.start > curStart) {
                    remaining.add(Interval(curStart, minOf(incEnd, exc.start - 1L)))
                }
                curStart = maxOf(curStart, exc.end + 1L)
                if (curStart > incEnd) break
            }
            if (curStart <= incEnd) {
                remaining.add(Interval(curStart, incEnd))
            }
        }

        val out = mutableListOf<Pair<String, Int>>()
        for (iv in remaining) {
            splitToCidrs(iv.start, iv.end, out)
        }
        return out
    }

    private fun mergeIntervals(list: List<Interval>): List<Interval> {
        if (list.isEmpty()) return emptyList()
        val sorted = list.sortedWith(compareBy<Interval> { it.start }.thenBy { it.end })
        val merged = mutableListOf<Interval>()
        var cur = sorted[0]
        for (i in 1 until sorted.size) {
            val next = sorted[i]
            if (next.start <= cur.end + 1L) {
                cur = Interval(cur.start, maxOf(cur.end, next.end))
            } else {
                merged.add(cur)
                cur = next
            }
        }
        merged.add(cur)
        return merged
    }

    private fun splitToCidrs(startIp: Long, endIp: Long, out: MutableList<Pair<String, Int>>) {
        var cur = startIp
        while (cur <= endIp) {
            val maxSizeByAlignment = if (cur == 0L) 32 else java.lang.Long.numberOfTrailingZeros(cur)
            val remaining = (endIp - cur + 1L)
            val maxSizeByRange = 63 - java.lang.Long.numberOfLeadingZeros(remaining)
            val shift = minOf(maxSizeByAlignment, maxSizeByRange).coerceIn(0, 32)
            val prefix = 32 - shift
            out.add(longToIpv4(cur) to prefix)
            val step = 1L shl shift
            cur += step
        }
    }

    companion object {
        private fun toInterval(ip: String, prefixLen: Int): Interval? {
            val raw = ipv4ToLong(ip) ?: return null
            val prefix = prefixLen.coerceIn(0, 32)
            val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            val start = raw and mask
            val size = if (prefix == 0) 0x100000000L else 1L shl (32 - prefix)
            val end = (start + size - 1L).coerceAtMost(0xFFFFFFFFL)
            return Interval(start, end)
        }

        fun ipv4ToLong(ip: String): Long? {
            val parts = ip.trim().split('.')
            if (parts.size != 4) return null
            var res = 0L
            for (p in parts) {
                val b = p.toIntOrNull() ?: return null
                if (b !in 0..255) return null
                res = (res shl 8) or b.toLong()
            }
            return res and 0xFFFFFFFFL
        }

        fun longToIpv4(value: Long): String {
            val v = value and 0xFFFFFFFFL
            return "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"
        }
    }
}

/**
 * In-process OpenVPN3 [VpnService] supporting:
 * - Legacy & modern ciphers (`enableLegacyAlgorithms = true`, `enableNonPreferredDCAlgorithms = true`,
 *   `tlsCertProfileOverride = "legacy"`, `tlsVersionMinOverride = "tls_1_0"`) for VPNGate + custom profiles
 * - Native per-app Split Tunneling (`ALL_APPS`, `BYPASS_SELECTED`, `ONLY_SELECTED`)
 * - Fast 8s connect timeout & instant cancellation without `:openvpn` child-process suicide
 * - Live interface/transport traffic speed polling & notification updates
 */
class DroidHubOpenVpnService : VpnService() {

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> }
    )

    private val currentClient = AtomicReference<OvpnClientRunner?>(null)
    private var statsJob: Job? = null
    private var sessionToken = 0L

    @Volatile
    private var stopRequestedExplicitly = false

    @Volatile
    private var connectedAtMs = 0L

    private var activeSplitMode: VpnSplitTunnelMode = VpnSplitTunnelMode.ALL_APPS
    private var activeSplitPackages: Set<String> = emptySet()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopRequestedExplicitly = true
                stopActiveTunnel(emitDisconnected = true)
                return START_NOT_STICKY
            }

            ACTION_START -> {
                val ovpnConfig = intent.getStringExtra(EXTRA_OVPN_CONFIG).orEmpty()
                val splitModeName = intent.getStringExtra(EXTRA_SPLIT_MODE).orEmpty()
                val splitPkgs = intent.getStringArrayListExtra(EXTRA_SPLIT_PACKAGES).orEmpty().toSet()
                val serverId = intent.getStringExtra(EXTRA_SERVER_ID).orEmpty()
                val isCustom = intent.getBooleanExtra(EXTRA_IS_CUSTOM, false)

                activeSplitMode = VpnSplitTunnelMode.entries.firstOrNull { it.name == splitModeName }
                    ?: VpnSplitTunnelMode.ALL_APPS
                activeSplitPackages = splitPkgs

                promoteForeground(isConnected = false)

                if (ovpnConfig.isBlank()) {
                    VpnEngineBridge.emitConnectFailure(serverId, "Empty OpenVPN profile.", isAuthFailure = false)
                    stopSelfAndForeground()
                    return START_NOT_STICKY
                }

                startTunnelSession(ovpnConfig, serverId, isCustom)
                return START_NOT_STICKY
            }

            else -> {
                stopSelfAndForeground()
                return START_NOT_STICKY
            }
        }
    }

    override fun onRevoke() {
        stopRequestedExplicitly = true
        VpnEngineBridge.emitRevoked()
        stopActiveTunnel(emitDisconnected = true)
        super.onRevoke()
    }

    override fun onDestroy() {
        VpnEngineBridge.attachService(null)
        statsJob?.cancel()
        runCatching { currentClient.getAndSet(null)?.stopClient() }
        serviceScope.cancel()
        super.onDestroy()
    }

    fun reconnectOnNetworkChange() {
        runCatching { currentClient.get()?.reconnect(0) }
    }

    private fun startTunnelSession(sanitizedConfig: String, serverId: String, isCustom: Boolean) {
        if (!ensureNativeLoaded()) {
            VpnEngineBridge.emitError("Native OpenVPN3 engine unavailable on this CPU ABI.")
            VpnEngineBridge.emitStage(VpnConnectionStage.ERROR)
            stopSelfAndForeground()
            return
        }

        // Cleanly tear down any previous runner first
        runCatching { currentClient.getAndSet(null)?.stopClient() }
        statsJob?.cancel()

        val myToken = ++sessionToken
        stopRequestedExplicitly = false
        connectedAtMs = 0L
        VpnEngineBridge.attachService(this)
        VpnEngineBridge.emitTraffic(VpnTrafficStats())
        VpnEngineBridge.emitStage(VpnConnectionStage.CONNECTING)

        val runner = OvpnClientRunner(myToken, sanitizedConfig, serverId, isCustom)
        currentClient.set(runner)
        Thread(runner, "A2Z-OpenVPN3-$myToken").apply {
            isDaemon = true
            start()
        }
    }

    private fun stopActiveTunnel(emitDisconnected: Boolean) {
        sessionToken++
        statsJob?.cancel()
        val prev = currentClient.getAndSet(null)
        runCatching { prev?.stopClient() }
        if (emitDisconnected) {
            VpnEngineBridge.emitTraffic(VpnTrafficStats())
            VpnEngineBridge.emitStage(VpnConnectionStage.DISCONNECTED)
        }
        stopSelfAndForeground()
    }

    private fun stopSelfAndForeground() {
        VpnEngineBridge.attachService(null)
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        runCatching {
            getSystemService(NotificationManager::class.java)
                ?.cancel(DroidHubOpenVpnNotification.NOTIFICATION_ID_ACTIVE)
        }
        stopSelf()
    }

    private fun promoteForeground(isConnected: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null) DroidHubOpenVpnNotification.ensureChannel(this, nm)
        val meta = VpnPrefsStore.readMetaFromContext(this)
        val notif = DroidHubOpenVpnNotification.buildActiveNotification(
            context = this,
            meta = meta,
            isConnected = isConnected
        )
        ServiceCompat.startForeground(
            this,
            DroidHubOpenVpnNotification.NOTIFICATION_ID_ACTIVE,
            notif,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        )
    }

    private fun startStatsPolling(runner: OvpnClientRunner, token: Long) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var lastRx = 0L
            var lastTx = 0L
            var lastTs = System.currentTimeMillis()
            var lastNotifMs = 0L
            while (isActive && sessionToken == token) {
                delay(1_000L)
                if (sessionToken != token) break
                val ifStats = runCatching { runner.tun_stats() }.getOrNull()
                val trStats = runCatching { runner.transport_stats() }.getOrNull()
                val rx = (ifStats?.bytesIn?.takeIf { it > 0L } ?: trStats?.bytesIn ?: 0L).coerceAtLeast(0L)
                val tx = (ifStats?.bytesOut?.takeIf { it > 0L } ?: trStats?.bytesOut ?: 0L).coerceAtLeast(0L)

                val now = System.currentTimeMillis()
                val dtMs = (now - lastTs).coerceAtLeast(1L)
                val rxSpeed = if (lastRx > 0L && rx >= lastRx) ((rx - lastRx) * 1000L) / dtMs else 0L
                val txSpeed = if (lastTx > 0L && tx >= lastTx) ((tx - lastTx) * 1000L) / dtMs else 0L
                lastRx = rx
                lastTx = tx
                lastTs = now

                val stats = VpnTrafficStats(
                    rxBytes = rx,
                    txBytes = tx,
                    rxBytesPerSec = rxSpeed,
                    txBytesPerSec = txSpeed,
                    connectedSinceMs = connectedAtMs
                )
                VpnEngineBridge.emitTraffic(stats)

                if (now - lastNotifMs >= 2_500L) {
                    lastNotifMs = now
                    val meta = VpnPrefsStore.readMetaFromContext(this@DroidHubOpenVpnService).copy(
                        stageName = VpnConnectionStage.CONNECTED.name,
                        connectedSinceMs = connectedAtMs,
                        rxBytesPerSec = rxSpeed,
                        txBytesPerSec = txSpeed
                    )
                    val nm = getSystemService(NotificationManager::class.java)
                    if (nm != null) {
                        val notif = DroidHubOpenVpnNotification.buildActiveNotification(
                            context = this@DroidHubOpenVpnService,
                            meta = meta,
                            isConnected = true
                        )
                        runCatching { nm.notify(DroidHubOpenVpnNotification.NOTIFICATION_ID_ACTIVE, notif) }
                    }
                }
            }
        }
    }

    private inner class OvpnClientRunner(
        private val token: Long,
        private val sanitizedConfig: String,
        private val serverId: String,
        private val isCustom: Boolean
    ) : ClientAPI_OpenVPNClient(), Runnable {

        private val stoppedFlag = AtomicBoolean(false)
        private val planner = VpnRoutePlanner()
        private var localIpv4: Pair<String, Int>? = null
        private var localIpv6: Pair<String, Int>? = null
        private val ipv6Routes = mutableListOf<Pair<String, Int>>()
        private val dnsServers = mutableListOf<String>()
        private val searchDomains = mutableListOf<String>()
        private var tunMtu = 1500
        private var sessionLabel = "A2Z DroidHub VPN"
        private var remoteHostIp: String? = null
        private var remoteIsIpv6 = false
        private var reachedConnected = false
        private var capturedErrorMsg: String? = null
        private var capturedAuthFailure = false

        fun stopClient() {
            if (stoppedFlag.compareAndSet(false, true)) {
                runCatching { stop() }
            }
        }

        override fun run() {
            val cfg = ClientAPI_Config().apply {
                content = sanitizedConfig
                guiVersion = "A2Z-DroidHub-VPN/1.1"
                platformVersion = "Android ${Build.VERSION.RELEASE}"
                connTimeout = 7
                tunPersist = true
                dco = false
                autologinSessions = true
                retryOnAuthFailed = false
                googleDnsFallback = true
                allowLocalLanAccess = true
                allowLocalDnsResolvers = true
                enableLegacyAlgorithms = true
                enableNonPreferredDCAlgorithms = true
                tlsCertProfileOverride = "legacy"
                tlsVersionMinOverride = "tls_1_0"
                compressionMode = "asym"
                synchronousDnsLookup = false
            }

            val eval = eval_config(cfg)
            if (eval.error) {
                val msg = eval.message.ifBlank { "Invalid OpenVPN profile configuration" }
                if (sessionToken == token) {
                    VpnEngineBridge.emitConnectFailure(serverId, msg, isAuthFailure = false)
                    stopSelfAndForeground()
                }
                return
            }

            // Supply official public VPNGate credentials ("vpn"/"vpn") when profile requires auth
            // so OpenVPN3 doesn't immediately fail with AUTH_FAILED on relays enforcing auth-user-pass.
            if (!isCustom) {
                val creds = ClientAPI_ProvideCreds().apply {
                    username = VPNGATE_PUBLIC_USER
                    password = VPNGATE_PUBLIC_PASS
                    cachePassword = true
                }
                val credsStatus = runCatching { provide_creds(creds) }.getOrNull()
                if (credsStatus != null && credsStatus.error) {
                    Log.w(TAG, "provide_creds notice: ${credsStatus.message}")
                }
            }

            val status = connect()
            if (sessionToken != token) return

            statsJob?.cancel()
            val errorText = capturedErrorMsg ?: if (status.error) {
                humanizeOpenVpnError(status.status.orEmpty(), status.message.orEmpty())
            } else null

            if (!stopRequestedExplicitly && !stoppedFlag.get()) {
                if (reachedConnected) {
                    VpnEngineBridge.emitUnexpectedDrop(errorText)
                } else {
                    VpnEngineBridge.emitConnectFailure(
                        serverId = serverId,
                        message = errorText ?: "Connection failed on this relay.",
                        isAuthFailure = capturedAuthFailure ||
                            errorText?.contains("credentials", ignoreCase = true) == true
                    )
                }
            }
            stopSelfAndForeground()
        }

        override fun socket_protect(socket: Int, remote: String?, ipv6: Boolean): Boolean {
            return this@DroidHubOpenVpnService.protect(socket)
        }

        override fun pause_on_connection_timeout(): Boolean = false

        override fun tun_builder_new(): Boolean {
            planner.clear()
            localIpv4 = null
            localIpv6 = null
            ipv6Routes.clear()
            dnsServers.clear()
            searchDomains.clear()
            tunMtu = 1500
            remoteHostIp = null
            remoteIsIpv6 = false
            return true
        }

        override fun tun_builder_set_layer(layer: Int): Boolean = layer == 3

        override fun tun_builder_set_remote_address(address: String, ipv6: Boolean): Boolean {
            remoteHostIp = address
            remoteIsIpv6 = ipv6
            return true
        }

        override fun tun_builder_add_address(
            address: String,
            prefix_length: Int,
            gateway: String,
            ipv6: Boolean,
            net30: Boolean
        ): Boolean {
            if (!ipv6) {
                localIpv4 = address to prefix_length.coerceIn(1, 32)
            } else {
                localIpv6 = address to prefix_length.coerceIn(1, 128)
            }
            return true
        }

        override fun tun_builder_reroute_gw(ipv4: Boolean, ipv6: Boolean, flags: Long): Boolean {
            // Bit 16 (65536) in OpenVPN3 indicates EmulateExcludeRoutes skip
            if ((flags and 65536L) != 0L) return true
            if (ipv4) {
                planner.addInclude("0.0.0.0", 0)
            }
            if (ipv6 && localIpv6 != null) {
                ipv6Routes.add("::" to 0)
            }
            return true
        }

        override fun tun_builder_add_route(
            address: String,
            prefix_length: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (!ipv6) {
                planner.addInclude(address, prefix_length)
            } else {
                ipv6Routes.add(address to prefix_length.coerceIn(0, 128))
            }
            return true
        }

        override fun tun_builder_exclude_route(
            address: String,
            prefix_length: Int,
            metric: Int,
            ipv6: Boolean
        ): Boolean {
            if (!ipv6) {
                planner.addExclude(address, prefix_length)
            }
            return true
        }

        override fun tun_builder_add_dns_server(address: String, ipv6: Boolean): Boolean {
            if (address.isNotBlank()) dnsServers.add(address.trim())
            return true
        }

        override fun tun_builder_add_search_domain(domain: String): Boolean {
            if (domain.isNotBlank()) searchDomains.add(domain.trim())
            return true
        }

        override fun tun_builder_set_mtu(mtu: Int): Boolean {
            if (mtu in 576..1500) tunMtu = mtu
            return true
        }

        override fun tun_builder_set_session_name(name: String): Boolean {
            if (name.isNotBlank()) sessionLabel = name
            return true
        }

        override fun tun_builder_get_local_networks(ipv6: Boolean): ClientAPI_StringVec {
            val vec = ClientAPI_StringVec()
            val cm = getSystemService(ConnectivityManager::class.java) ?: return vec
            val nets = cm.allNetworks
            for (net in nets) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                val lp: LinkProperties = cm.getLinkProperties(net) ?: continue
                for (la in lp.linkAddresses) {
                    val addr = la.address ?: continue
                    val isV4 = addr is Inet4Address
                    if ((ipv6 && !isV4) || (!ipv6 && isV4)) {
                        vec.add("${addr.hostAddress}/${la.prefixLength}")
                    }
                }
            }
            return vec
        }

        override fun tun_builder_establish(): Int {
            val builder = Builder()
                .setSession(sessionLabel)
                .setMtu(tunMtu.coerceIn(1200, 1500))

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }

            localIpv4?.let { (addr, prefix) ->
                runCatching { builder.addAddress(addr, prefix) }
            }
            localIpv6?.let { (addr, prefix) ->
                runCatching { builder.addAddress(addr, prefix) }
            }

            // Exclude remote VPN endpoint IP if IPv4 to guard against routing loops
            remoteHostIp?.let { host ->
                if (!remoteIsIpv6 && VpnRoutePlanner.ipv4ToLong(host) != null) {
                    planner.addExclude(host, 32)
                }
            }

            val v4Routes = planner.resolveRoutes()
            if (v4Routes.isEmpty() && localIpv4 != null) {
                runCatching { builder.addRoute("0.0.0.0", 0) }
            } else {
                v4Routes.forEach { (ip, prefix) ->
                    runCatching { builder.addRoute(ip, prefix) }
                }
            }

            ipv6Routes.distinct().forEach { (ip, prefix) ->
                runCatching { builder.addRoute(ip, prefix) }
            }

            val effectiveDns = dnsServers.ifEmpty { listOf("1.1.1.1", "1.0.0.1") }
            effectiveDns.distinct().forEach { dns ->
                runCatching { builder.addDnsServer(dns) }
            }

            searchDomains.distinct().forEach { domain ->
                runCatching { builder.addSearchDomain(domain) }
            }

            // Apply per-app Split Tunneling (note: Android forbids mixing allowed & disallowed)
            when (activeSplitMode) {
                VpnSplitTunnelMode.ALL_APPS -> {
                    runCatching { builder.addDisallowedApplication(packageName) }
                }

                VpnSplitTunnelMode.BYPASS_SELECTED -> {
                    runCatching { builder.addDisallowedApplication(packageName) }
                    activeSplitPackages
                        .filter { it.isNotBlank() && it != packageName }
                        .forEach { pkg ->
                            runCatching { builder.addDisallowedApplication(pkg) }
                        }
                }

                VpnSplitTunnelMode.ONLY_SELECTED -> {
                    val targets = activeSplitPackages.filter { it.isNotBlank() && it != packageName }
                    if (targets.isEmpty()) {
                        runCatching { builder.addDisallowedApplication(packageName) }
                    } else {
                        var addedAny = false
                        targets.forEach { pkg ->
                            if (runCatching { builder.addAllowedApplication(pkg) }.isSuccess) {
                                addedAny = true
                            }
                        }
                        if (!addedAny) {
                            runCatching { builder.addDisallowedApplication(packageName) }
                        }
                    }
                }
            }

            val pfd = runCatching { builder.establish() }.getOrNull() ?: return -1
            return pfd.detachFd()
        }

        override fun tun_builder_teardown(disconnect: Boolean) {
            // OpenVPN3 closes detached tun fd itself during teardown
        }

        override fun event(event: ClientAPI_Event) {
            if (sessionToken != token) return
            val name = event.name.orEmpty()
            val info = event.info.orEmpty()

            if (event.error || name == "AUTH_FAILED") {
                if (name == "AUTH_FAILED" || info.contains("AUTH_FAILED", ignoreCase = true)) {
                    capturedAuthFailure = true
                }
                capturedErrorMsg = humanizeOpenVpnError(name, info)
            }

            when (name) {
                "CONNECTED" -> {
                    reachedConnected = true
                    if (connectedAtMs == 0L) connectedAtMs = System.currentTimeMillis()
                    VpnEngineBridge.emitStage(VpnConnectionStage.CONNECTED)
                    promoteForeground(isConnected = true)
                    startStatsPolling(this, token)
                }

                "RESOLVE", "WAIT", "CONNECTING", "AUTH", "GET_CONFIG", "ASSIGN_IP", "ADD_ROUTES", "RECONNECTING" -> {
                    VpnEngineBridge.emitStage(VpnConnectionStage.CONNECTING)
                }

                "AUTH_FAILED" -> {
                    capturedAuthFailure = true
                    capturedErrorMsg = humanizeOpenVpnError(name, info)
                    stopClient()
                }

                "DISCONNECTED" -> {
                    // Handled uniformly in run() once connect() returns so failover works cleanly without UI flicker
                }
            }
        }

        override fun log(loginfo: ClientAPI_LogInfo) {
            val line = loginfo.text?.trim().orEmpty()
            if (line.isNotBlank() && BuildConfigLogFilter.shouldLog(line)) {
                Log.d(TAG, line)
            }
        }

        override fun external_pki_cert_request(req: ClientAPI_ExternalPKICertRequest) {
            req.error = true
            req.errorText = "External PKI unsupported"
        }

        override fun external_pki_sign_request(req: ClientAPI_ExternalPKISignRequest) {
            req.error = true
            req.errorText = "External PKI unsupported"
        }
    }

    private fun humanizeOpenVpnError(name: String, info: String): String {
        val combined = "$name $info".lowercase()
        return when {
            "auth_failed" in combined -> "Server rejected credentials. Trying another relay."
            "connection_timeout" in combined || "timeout" in combined ->
                "Handshake timed out on this node. Try Fastest or another server."
            "cert" in combined || "ssl" in combined || "tls" in combined ->
                "TLS handshake failed ($name). Switching node."
            "transport_error" in combined || "network" in combined ->
                "Server unreachable on this port ($info)."
            info.isNotBlank() -> info.take(120)
            name.isNotBlank() -> "VPN error ($name)"
            else -> "OpenVPN tunnel failed to establish"
        }
    }

    private object BuildConfigLogFilter {
        fun shouldLog(line: String): Boolean =
            line.contains("ERR", ignoreCase = true) ||
                line.contains("CONNECTED", ignoreCase = true) ||
                line.contains("AUTH", ignoreCase = true)
    }

    companion object {
        private const val TAG = "DroidHubOpenVpn"
        const val ACTION_START = "com.example.feature.vpn.START_OPENVPN"
        const val ACTION_STOP = "com.example.feature.vpn.STOP_OPENVPN"
        const val EXTRA_OVPN_CONFIG = "extra_ovpn_config"
        const val EXTRA_SPLIT_MODE = "extra_split_mode"
        const val EXTRA_SPLIT_PACKAGES = "extra_split_packages"
        const val EXTRA_SERVER_ID = "extra_server_id"
        const val EXTRA_IS_CUSTOM = "extra_is_custom"
        private const val VPNGATE_PUBLIC_USER = "vpn"
        private const val VPNGATE_PUBLIC_PASS = "vpn"

        private val nativeLoaded = AtomicBoolean(false)

        fun ensureNativeLoaded(): Boolean {
            if (nativeLoaded.get()) return true
            return synchronized(this) {
                if (nativeLoaded.get()) return@synchronized true
                val ok = runCatching {
                    System.loadLibrary("ovpn3")
                    true
                }.getOrDefault(false)
                nativeLoaded.set(ok)
                ok
            }
        }
    }
}
