package com.example.core.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class LanRequestLogEntry(
    val id: Long,
    val timestampMs: Long,
    val serviceId: String,
    val serviceLabel: String,
    val clientIp: String,
    val method: String,
    val path: String,
    val statusCode: Int
)

data class LanInterfaceUrl(
    val entry: LanAddressEntry,
    val url: String
)

data class LanToolStatus(
    val serviceId: String,
    val serviceLabel: String,
    val isRunning: Boolean = false,
    val port: Int = 0,
    val urls: List<LanInterfaceUrl> = emptyList(),
    val selectedIp: String = "",
    val hasDeviceConnected: Boolean = false,
    val activeClientsCount: Int = 0,
    val lastClientIp: String? = null,
    val lastActivityMs: Long = 0L,
    val pathSuffix: String = "",
    val selfCheckPassed: Boolean? = null,
    val selfCheckDetail: String = ""
) {
    val connectionBadgeText: String
        get() = if (hasDeviceConnected) "Device connected" else "Waiting for a device"

    val selectedUrl: String
        get() = urls.firstOrNull { it.entry.ipAddress == selectedIp }?.url
            ?: urls.firstOrNull()?.url
            ?: ""
}

data class ConnectionDoctorCheck(
    val id: String,
    val title: String,
    val passed: Boolean,
    val isWarningOnly: Boolean = false,
    val summary: String,
    val detail: String,
    val fixHint: String = ""
)

data class ConnectionDoctorReport(
    val serviceLabel: String,
    val testedUrl: String,
    val checkedAtMs: Long = System.currentTimeMillis(),
    val overallReachable: Boolean,
    val selfTestLatencyMs: Long = 0L,
    val checks: List<ConnectionDoctorCheck>,
    val commonCauses: List<String>,
    val otherDeviceSteps: List<String>
)

/**
 * Process-wide registry and lock/port/diagnostics helper shared across all 6 DroidHub LAN tools:
 * - PC Link (`pc_link`)
 * - FTP Server (`ftp_server` companion / port note)
 * - Quick Share over Wi-Fi (`quick_share`)
 * - APK Share over Wi-Fi (`apk_share`)
 * - Receive from any device (`web_receive`)
 * - Screen Mirror (`screen_mirror`)
 */
object LanServerRegistry {
    const val PORT_MIN = 8080
    const val PORT_MAX = 8099
    val SAFE_HTTP_PORT_RANGE: IntRange = PORT_MIN..PORT_MAX

    const val SERVICE_PC_LINK = "pc_link"
    const val SERVICE_QUICK_SHARE = "quick_share"
    const val SERVICE_APK_SHARE = "apk_share"
    const val SERVICE_WEB_RECEIVE = "web_receive"
    const val SERVICE_SCREEN_MIRROR = "screen_mirror"

    const val BROWSER_HTTP_NOTE = "Type the whole link including http://, because some browsers switch to https."

    private val lock = Any()
    private val activeServiceIds = CopyOnWriteArraySet<String>()
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val requestIdSeq = AtomicLong(1L)

    @Volatile
    private var sharedResolver: NetworkAddressResolver? = null

    private val _networkSnapshot = MutableStateFlow(LanNetworkSnapshot())
    val networkSnapshot: StateFlow<LanNetworkSnapshot> = _networkSnapshot.asStateFlow()

    private val _toolStatuses = MutableStateFlow<Map<String, LanToolStatus>>(emptyMap())
    val toolStatuses: StateFlow<Map<String, LanToolStatus>> = _toolStatuses.asStateFlow()

    private val _requestLogs = MutableStateFlow<List<LanRequestLogEntry>>(emptyList())
    val requestLogs: StateFlow<List<LanRequestLogEntry>> = _requestLogs.asStateFlow()

    fun getOrCreateResolver(context: Context): NetworkAddressResolver {
        sharedResolver?.let { return it }
        return synchronized(lock) {
            sharedResolver ?: NetworkAddressResolver(context.applicationContext).also { created ->
                sharedResolver = created
                _networkSnapshot.value = created.refresh()
            }
        }
    }

    fun refreshNetworkSnapshot(context: Context): LanNetworkSnapshot {
        val snap = getOrCreateResolver(context).refresh()
        _networkSnapshot.value = snap
        recomputeAllToolUrls(snap)
        return snap
    }

    /**
     * Finds the first free port inside [portRange] (defaulting to 8080..8099),
     * trying [preferredPort] first if valid, bound explicitly to 0.0.0.0 (all IPv4 interfaces).
     */
    fun openBoundServerSocket(
        preferredPort: Int = PORT_MIN,
        portRange: IntRange = SAFE_HTTP_PORT_RANGE
    ): Pair<ServerSocket, Int> {
        val candidatePorts = buildCandidatePorts(preferredPort, portRange)
        val wildcard = InetAddress.getByName("0.0.0.0")
        var lastError: Throwable? = null
        for (port in candidatePorts) {
            val result = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(wildcard, port), 50)
                }
            }
            if (result.isSuccess) {
                return result.getOrThrow() to port
            }
            lastError = result.exceptionOrNull()
        }
        throw IllegalStateException(
            "All safe browser ports ($PORT_MIN-$PORT_MAX) are currently busy",
            lastError
        )
    }

    fun findAvailablePort(
        preferredPort: Int = PORT_MIN,
        portRange: IntRange = SAFE_HTTP_PORT_RANGE
    ): Int {
        val (sock, port) = openBoundServerSocket(preferredPort, portRange)
        runCatching { sock.close() }
        return port
    }

    fun buildCandidatePorts(preferredPort: Int, portRange: IntRange = SAFE_HTTP_PORT_RANGE): List<Int> {
        val list = mutableListOf<Int>()
        if (preferredPort in portRange) {
            list += preferredPort
        }
        for (p in portRange) {
            if (p != preferredPort) list += p
        }
        return list
    }

    fun registerServerStarted(
        context: Context,
        serviceId: String,
        serviceLabel: String,
        port: Int,
        preferredIp: String? = null,
        pathSuffix: String = ""
    ): LanToolStatus {
        val resolver = getOrCreateResolver(context)
        acquireLanLocks(context, serviceId)
        val snap = resolver.refresh()
        _networkSnapshot.value = snap

        val urls = snap.addresses.map { entry ->
            LanInterfaceUrl(entry = entry, url = entry.httpUrl(port, pathSuffix))
        }
        val selectedIp = preferredIp?.takeIf { ip -> urls.any { it.entry.ipAddress == ip } }
            ?: urls.firstOrNull()?.entry?.ipAddress
            ?: resolver.currentPreferredIp().orEmpty()

        val status = LanToolStatus(
            serviceId = serviceId,
            serviceLabel = serviceLabel,
            isRunning = true,
            port = port,
            urls = urls,
            selectedIp = selectedIp,
            hasDeviceConnected = false,
            activeClientsCount = 0,
            lastClientIp = null,
            lastActivityMs = System.currentTimeMillis(),
            pathSuffix = pathSuffix
        )
        _toolStatuses.update { it + (serviceId to status) }
        return status
    }

    fun selectInterfaceIp(serviceId: String, ipAddress: String) {
        _toolStatuses.update { map ->
            val cur = map[serviceId] ?: return@update map
            if (cur.urls.none { it.entry.ipAddress == ipAddress }) return@update map
            map + (serviceId to cur.copy(selectedIp = ipAddress))
        }
    }

    fun registerServerStopped(context: Context, serviceId: String) {
        _toolStatuses.update { map ->
            val existing = map[serviceId] ?: return@update map
            map + (serviceId to existing.copy(
                isRunning = false,
                port = 0,
                hasDeviceConnected = false,
                activeClientsCount = 0,
                selfCheckPassed = null,
                selfCheckDetail = ""
            ))
        }
        releaseLanLocks(context, serviceId)
    }

    fun recordSelfCheckResult(serviceId: String, passed: Boolean, detail: String = "") {
        _toolStatuses.update { map ->
            val cur = map[serviceId] ?: return@update map
            map + (serviceId to cur.copy(
                selfCheckPassed = passed,
                selfCheckDetail = detail
            ))
        }
    }

    fun recordIncomingRequest(
        serviceId: String,
        serviceLabel: String,
        clientIp: String?,
        method: String,
        path: String,
        statusCode: Int = 200
    ) {
        val cleanIp = clientIp.orEmpty()
            .removePrefix("::ffff:")
            .ifBlank { "LAN client" }
        val isHealthProbe = path.startsWith("/health")
        val entry = LanRequestLogEntry(
            id = requestIdSeq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            serviceId = serviceId,
            serviceLabel = serviceLabel,
            clientIp = cleanIp,
            method = method.uppercase(Locale.US),
            path = path.ifBlank { "/" },
            statusCode = statusCode
        )
        _requestLogs.update { prev -> (listOf(entry) + prev).take(120) }

        if (!isHealthProbe) {
            _toolStatuses.update { map ->
                val cur = map[serviceId] ?: return@update map
                if (!cur.isRunning) return@update map
                map + (serviceId to cur.copy(
                    hasDeviceConnected = true,
                    activeClientsCount = (cur.activeClientsCount + 1).coerceAtLeast(1),
                    lastClientIp = cleanIp,
                    lastActivityMs = entry.timestampMs
                ))
            }
        }
    }

    fun logsForService(serviceId: String? = null): List<LanRequestLogEntry> {
        val all = _requestLogs.value
        return if (serviceId.isNullOrBlank()) all else all.filter { it.serviceId == serviceId }
    }

    fun formatLogsForClipboard(logs: List<LanRequestLogEntry>): String {
        if (logs.isEmpty()) return "No incoming HTTP requests recorded yet."
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return logs.joinToString("\n") { item ->
            "${fmt.format(Date(item.timestampMs))} | ${item.clientIp} | ${item.method} ${item.path} -> ${item.statusCode}"
        }
    }

    fun clearLogsForService(serviceId: String? = null) {
        if (serviceId.isNullOrBlank()) {
            _requestLogs.value = emptyList()
        } else {
            _requestLogs.update { list -> list.filterNot { it.serviceId == serviceId } }
        }
    }

    private fun recomputeAllToolUrls(snap: LanNetworkSnapshot) {
        _toolStatuses.update { map ->
            if (map.isEmpty()) return@update map
            map.mapValues { (_, st) ->
                if (!st.isRunning || st.port <= 0) st
                else {
                    val refreshedUrls = snap.addresses.map { entry ->
                        LanInterfaceUrl(entry = entry, url = entry.httpUrl(st.port, st.pathSuffix))
                    }
                    val chosenIp = st.selectedIp.takeIf { ip ->
                        refreshedUrls.any { it.entry.ipAddress == ip }
                    } ?: refreshedUrls.firstOrNull()?.entry?.ipAddress.orEmpty()
                    st.copy(urls = refreshedUrls, selectedIp = chosenIp)
                }
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    fun acquireLanLocks(context: Context, serviceId: String) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            activeServiceIds += serviceId
            if (wifiLock == null) {
                runCatching {
                    val wm = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm?.createWifiLock(mode, "a2z:lan_wifi_lock")?.apply {
                        setReferenceCounted(false)
                        if (!isHeld) acquire()
                    }
                }
            } else if (wifiLock?.isHeld != true) {
                runCatching { wifiLock?.acquire() }
            }

            if (wakeLock == null) {
                runCatching {
                    val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "a2z:lan_server_wakelock")?.apply {
                        setReferenceCounted(false)
                        if (!isHeld) acquire(6 * 60 * 60 * 1000L) // 6h safety max
                    }
                }
            } else if (wakeLock?.isHeld != true) {
                runCatching { wakeLock?.acquire(6 * 60 * 60 * 1000L) }
            }
        }
    }

    fun releaseLanLocks(context: Context, serviceId: String) {
        synchronized(lock) {
            activeServiceIds -= serviceId
            if (activeServiceIds.isEmpty()) {
                runCatching {
                    if (wifiLock?.isHeld == true) wifiLock?.release()
                }
                wifiLock = null
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock?.release()
                }
                wakeLock = null
                // Ensure process network binding is cleared when no LAN servers remain
                runCatching {
                    val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                    cm?.bindProcessToNetwork(null)
                }
            }
        }
    }

    fun requiredLanPermissions(): List<String> {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms += Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            perms += Manifest.permission.ACCESS_FINE_LOCATION
        }
        // Android 17 (Baklava+ / API 37+) Local Network access protection compat check
        if (Build.VERSION.SDK_INT >= 37) {
            perms += "android.permission.ACCESS_LOCAL_NETWORK"
        }
        return perms
    }

    fun missingLanPermissions(context: Context): List<String> {
        return requiredLanPermissions().filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) != PackageManager.PERMISSION_GRANTED
        }
    }

    fun isBatteryOptimizationExempt(context: Context): Boolean {
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun buildBatteryOptimizationIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            android.net.Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildHotspotSettingsIntent(): Intent {
        return Intent(Settings.ACTION_WIRELESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildTetheringSettingsIntent(context: Context): Intent {
        val aospTether = Intent().apply {
            setClassName("com.android.settings", "com.android.settings.TetherSettings")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val canResolve = runCatching {
            context.packageManager.resolveActivity(aospTether, 0) != null
        }.getOrDefault(false)
        return if (canResolve) aospTether else buildHotspotSettingsIntent()
    }

    fun buildWifiSettingsIntent(): Intent {
        return Intent(Settings.ACTION_WIFI_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildAdbReverseCommand(port: Int): String = "adb reverse tcp:$port tcp:$port"

    fun buildUsbLocalhostUrl(port: Int, pathSuffix: String = ""): String {
        val normalized = when {
            pathSuffix.isBlank() -> ""
            pathSuffix.startsWith("/") || pathSuffix.startsWith("?") -> pathSuffix
            else -> "/$pathSuffix"
        }
        return "http://localhost:$port$normalized"
    }

    fun isUsbCableConnected(context: Context): Boolean {
        return runCatching {
            val intent = context.applicationContext.registerReceiver(
                null,
                android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            )
            val plugged = intent?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0
            (plugged and android.os.BatteryManager.BATTERY_PLUGGED_USB) != 0
        }.getOrDefault(false)
    }

    fun performHttpHealthProbe(urlString: String, timeoutMs: Int = 2500): Pair<Boolean, String> {
        val startMs = System.currentTimeMillis()
        return runCatching {
            val url = URL(urlString)
            val conn = (url.openConnection(java.net.Proxy.NO_PROXY) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json,text/plain,*/*")
            }
            try {
                val code = conn.responseCode
                val body = runCatching {
                    val stream = if (code in 200..399) conn.inputStream else conn.errorStream
                    stream?.let { BufferedReader(InputStreamReader(it)).use { br -> br.readText() } }.orEmpty()
                }.getOrDefault("")
                val elapsed = System.currentTimeMillis() - startMs
                val ok = code in 200..299
                ok to if (ok) "HTTP $code in ${elapsed}ms ${body.take(80)}" else "HTTP $code ${body.take(80)}"
            } finally {
                conn.disconnect()
            }
        }.getOrElse { err ->
            false to (err.message ?: err.javaClass.simpleName)
        }
    }

    suspend fun runConnectionDoctor(
        context: Context,
        serviceId: String,
        serviceLabel: String,
        activePort: Int? = null,
        selectedHostIp: String? = null
    ): ConnectionDoctorReport = withContext(Dispatchers.IO) {
        val snap = refreshNetworkSnapshot(context)
        val status = _toolStatuses.value[serviceId]
        val port = activePort?.takeIf { it > 0 } ?: status?.port?.takeIf { it > 0 } ?: 0
        val targetEntry = snap.addresses.firstOrNull { it.ipAddress == selectedHostIp }
            ?: snap.addresses.firstOrNull { it.ipAddress == status?.selectedIp }
            ?: snap.preferred
        val targetIp = targetEntry?.ipAddress.orEmpty()
        val usbPlugged = isUsbCableConnected(context)

        val batteryExempt = isBatteryOptimizationExempt(context)
        val missingPerms = missingLanPermissions(context)
        val freePortSample = runCatching { findAvailablePort(PORT_MIN, SAFE_HTTP_PORT_RANGE) }.getOrNull()

        val checks = mutableListOf<ConnectionDoctorCheck>()

        checks += ConnectionDoctorCheck(
            id = "wifi",
            title = "Wi-Fi Connected",
            passed = snap.isWifiConnected,
            summary = if (snap.isWifiConnected) {
                if (snap.wifiSsid.isNotBlank()) "Connected to ${snap.wifiSsid}" else "Wi-Fi active"
            } else if (snap.isHotspotActive) {
                "Using Phone Hotspot instead of router Wi-Fi"
            } else if (snap.isUsbTetherActive) {
                "Using USB Tethering instead of Wi-Fi"
            } else {
                "No Wi-Fi network detected"
            },
            detail = if (snap.isWifiConnected) {
                "Your phone is connected to a local Wi-Fi network. If your PC uses Ethernet cable, ensure it isn't on a different subnet (like 172.x vs 192.168.x)."
            } else {
                "Connect both this phone and the other device to the same Wi-Fi, turn on your phone's hotspot, or use USB Cable Mode."
            }
        )

        val phonePrefix = NetworkAddressResolver.ipv4Prefix24(targetIp)
        checks += ConnectionDoctorCheck(
            id = "ip_subnet",
            title = "Phone IP & Subnet Mask",
            passed = targetEntry != null,
            summary = if (targetEntry != null) {
                "${targetEntry.ipAddress} / ${targetEntry.subnetMask} (${targetEntry.displayTitle})"
            } else {
                "No local Wi-Fi, Hotspot, or USB Tethering IPv4 address"
            },
            detail = if (snap.addresses.size > 1) {
                "Active interfaces: " + snap.addresses.joinToString { "${it.displayTitle}: ${it.ipAddress}" }
            } else if (phonePrefix != null) {
                "Your PC's IP must also start with $phonePrefix.x to connect wirelessly. If PC is 172.x or 10.x on Ethernet, connect PC to Wi-Fi or use USB Cable Mode."
            } else {
                "Loopback, VPN tunnel (tun), and cellular (rmnet) addresses are excluded so only reachable LAN links appear."
            }
        )

        checks += ConnectionDoctorCheck(
            id = "usb_cable",
            title = "USB Cable & Tethering Fallback",
            passed = snap.isUsbTetherActive || usbPlugged,
            isWarningOnly = !snap.isUsbTetherActive && !usbPlugged,
            summary = when {
                snap.isUsbTetherActive -> "USB Tethering active (${snap.addresses.firstOrNull { it.type == LanInterfaceType.USB_TETHER }?.ipAddress.orEmpty()})"
                usbPlugged -> "USB cable detected — USB Tethering or ADB localhost ready"
                else -> "No USB cable plugged in"
            },
            detail = if (port > 0) {
                "When Ethernet and Wi-Fi are on separate subnets, plug in USB and either turn on USB Tethering or run '${buildAdbReverseCommand(port)}' and open ${buildUsbLocalhostUrl(port)}."
            } else {
                "USB Tethering or ADB reverse bypasses router firewalls and Ethernet/Wi-Fi subnet mismatches."
            }
        )

        checks += ConnectionDoctorCheck(
            id = "hotspot",
            title = "Phone Hotspot",
            passed = true,
            isWarningOnly = !snap.isHotspotActive && !snap.isWifiConnected,
            summary = if (snap.isHotspotActive) "Hotspot is active" else "Hotspot is off",
            detail = "Phone Hotspot creates a direct private LAN between your phone and PC — no router firewall or AP isolation."
        )

        checks += ConnectionDoctorCheck(
            id = "vpn",
            title = "VPN Check",
            passed = !snap.isExternalVpnActive,
            isWarningOnly = snap.isExternalVpnActive || snap.isOwnDnsVpnActive,
            summary = when {
                snap.isExternalVpnActive -> "External VPN is ON — Turn it off or allow LAN access"
                snap.isOwnDnsVpnActive -> "Local AdBlocker DNS filter ON (LAN bypassed)"
                else -> "No blocking VPN active"
            },
            detail = if (snap.isExternalVpnActive) {
                "Many VPN apps block local 192.168.x.x / 10.x.x.x connections unless 'Allow LAN / Local Network' is enabled."
            } else {
                "Traffic on local Wi-Fi subnets is unobstructed."
            }
        )

        checks += ConnectionDoctorCheck(
            id = "battery",
            title = "Battery Optimization Exemption",
            passed = batteryExempt,
            isWarningOnly = !batteryExempt,
            summary = if (batteryExempt) "Unrestricted (server stays awake)" else "Battery optimization is ON — may sleep",
            detail = "Some OEMs (Xiaomi, Samsung, Realme, Oppo, Vivo) pause background sockets when battery optimization is enabled."
        )

        checks += ConnectionDoctorCheck(
            id = "permissions",
            title = "Nearby / Local Network Permission",
            passed = missingPerms.isEmpty(),
            isWarningOnly = missingPerms.isNotEmpty(),
            summary = if (missingPerms.isEmpty()) "All local network permissions granted" else "Missing: ${missingPerms.joinToString()}",
            detail = "Required on Android 13+ so DroidHub can inspect Wi-Fi / Hotspot LAN state."
        )

        checks += ConnectionDoctorCheck(
            id = "ports",
            title = "Safe Browser Ports ($PORT_MIN–$PORT_MAX)",
            passed = port in SAFE_HTTP_PORT_RANGE || freePortSample != null,
            summary = if (port in SAFE_HTTP_PORT_RANGE) {
                "Bound on 0.0.0.0:$port (all interfaces)"
            } else if (freePortSample != null) {
                "Port $freePortSample is free and ready (binds on 0.0.0.0)"
            } else {
                "Ports $PORT_MIN–$PORT_MAX are all busy"
            },
            detail = "Browsers block non-standard or privileged ports; DroidHub only picks open ports in 8080–8099 bound to all interfaces."
        )

        val probeUrl = when {
            port > 0 && targetIp.isNotBlank() -> "http://$targetIp:$port/health"
            port > 0 -> "http://127.0.0.1:$port/health"
            else -> ""
        }
        val t0 = System.currentTimeMillis()
        val (selfOk, selfMsg) = if (probeUrl.isNotBlank()) {
            performHttpHealthProbe(probeUrl)
        } else {
            false to "Start the $serviceLabel server first to run a live HTTP self-test."
        }
        val latency = System.currentTimeMillis() - t0

        checks += ConnectionDoctorCheck(
            id = "self_test",
            title = "Live HTTP Self-Test (/health)",
            passed = if (probeUrl.isBlank()) false else selfOk,
            isWarningOnly = probeUrl.isBlank(),
            summary = if (probeUrl.isBlank()) "Server not started yet" else if (selfOk) "Reachable ($selfMsg)" else "Self-test failed ($selfMsg)",
            detail = if (probeUrl.isNotBlank()) "Probed $probeUrl over local interface." else "Start the server and re-run Connection Doctor to verify HTTP response."
        )

        val causes = listOf(
            "PC on Ethernet vs Phone on Wi-Fi (Cross-Subnet): Desktop PC on Ethernet (e.g. 172.21.12.x or 10.x.x.x) while phone is on Wi-Fi (192.168.1.x) — routers often block traffic between wired and wireless subnets even under the same network name. Fix: Connect PC to Wi-Fi, turn on Phone Hotspot, or use USB Cable Mode.",
            "Different Prefix Typed in Browser: Never replace the first numbers of the phone's IP (e.g. opening 172.21.12.65 instead of 192.168.1.65 will always time out).",
            "AP Isolation / Client Isolation: Router prevents Wi-Fi devices from talking to each other (very common on office, shop, hotel, or guest Wi-Fi). Fix: Use your phone's hotspot or USB Cable Mode.",
            "Browser HTTPS Auto-Upgrade: Browser silently rewrote http:// to https:// and failed TLS. Always type the full link starting with http://.",
            "VPN Enabled on Phone or PC: Turn off VPN on both devices or enable 'Allow local network (LAN)' in your VPN settings.",
            "PC Firewall Blocking: Windows Defender or Linux ufw blocking outbound/inbound local connections."
        )

        val steps = buildList {
            if (targetIp.isNotBlank() && port > 0) {
                add("1. Connect your PC to the exact same Wi-Fi (${snap.wifiSsid.ifBlank { "or Phone Hotspot" }}) — if PC is plugged into Ethernet, connect PC Wi-Fi too or unplug/bypass VLAN isolation.")
                add("2. Type the EXACT IP shown on this phone: http://$targetIp:$port (never change the first 3 IP segments).")
                add("3. Make sure it starts with http:// (NOT https://).")
                add("4. Still timed out? Plug in a USB cable and turn on USB Tethering, OR run '${buildAdbReverseCommand(port)}' on the PC and open ${buildUsbLocalhostUrl(port)}.")
            } else {
                add("1. Start the server first so an active IP and port appear.")
                add("2. Connect your PC or second device to the same Wi-Fi, Phone Hotspot, or USB Tethering.")
                add("3. Type the exact http:// link shown on screen.")
            }
        }

        ConnectionDoctorReport(
            serviceLabel = serviceLabel,
            testedUrl = probeUrl,
            overallReachable = (probeUrl.isNotBlank() && selfOk) && !snap.isExternalVpnActive && (targetEntry != null || usbPlugged),
            selfTestLatencyMs = latency,
            checks = checks,
            commonCauses = causes,
            otherDeviceSteps = steps
        )
    }

    fun healthJsonResponse(serviceName: String, port: Int): String {
        return """{"ok":true,"service":"$serviceName","port":$port,"timestampMs":${System.currentTimeMillis()}}"""
    }
}

@Singleton
class LanServerManager @Inject constructor(
    @ApplicationContext private val context: Context,
    val addressResolver: NetworkAddressResolver
) {
    val networkSnapshot: StateFlow<LanNetworkSnapshot> = LanServerRegistry.networkSnapshot
    val toolStatuses: StateFlow<Map<String, LanToolStatus>> = LanServerRegistry.toolStatuses
    val requestLogs: StateFlow<List<LanRequestLogEntry>> = LanServerRegistry.requestLogs

    fun refreshNetwork(): LanNetworkSnapshot = LanServerRegistry.refreshNetworkSnapshot(context)

    fun openBoundServerSocket(preferredPort: Int = LanServerRegistry.PORT_MIN): Pair<ServerSocket, Int> =
        LanServerRegistry.openBoundServerSocket(preferredPort)

    fun selectInterfaceIp(serviceId: String, ip: String) =
        LanServerRegistry.selectInterfaceIp(serviceId, ip)

    suspend fun runConnectionDoctor(
        serviceId: String,
        serviceLabel: String,
        activePort: Int? = null,
        selectedHostIp: String? = null
    ): ConnectionDoctorReport = LanServerRegistry.runConnectionDoctor(
        context = context,
        serviceId = serviceId,
        serviceLabel = serviceLabel,
        activePort = activePort,
        selectedHostIp = selectedHostIp
    )

    fun missingPermissions(): List<String> = LanServerRegistry.missingLanPermissions(context)
    fun isBatteryOptimizationExempt(): Boolean = LanServerRegistry.isBatteryOptimizationExempt(context)
}
