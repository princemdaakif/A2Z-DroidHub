package com.example.feature.tvremote.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.feature.tvremote.TvBrand
import com.example.feature.tvremote.TvDeviceCandidate
import com.example.feature.tvremote.TvProtocol
import com.example.feature.tvremote.TvTransport
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Discovers real Smart TVs on the active local Wi-Fi network via:
 * 1) SSDP multicast M-SEARCH (Roku, Samsung, LG, Sony, DLNA/DIAL renderers)
 * 2) NSD / mDNS (_androidtvremote2._tcp, _googlecast._tcp, _roku._tcp)
 * 3) Targeted TCP protocol probing for manual IP entry
 *
 * Strictly restricted to private RFC1918 / link-local LAN addresses.
 */
@Singleton
class TvDiscoveryEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val connectivityManager: ConnectivityManager? by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    private val wifiManager: WifiManager? by lazy {
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    }

    private val nsdManager: NsdManager? by lazy {
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    }

    fun getActiveWifiNetwork(): Network? {
        val cm = connectivityManager ?: return null
        return runCatching {
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net) ?: return@firstOrNull false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            }
        }.getOrNull()
    }

    fun isWifiConnected(): Boolean = getActiveWifiNetwork() != null

    suspend fun scanWifiNetwork(
        timeoutMs: Long = 3200L
    ): List<TvDeviceCandidate> = withContext(Dispatchers.IO) {
        val wifiNet = getActiveWifiNetwork() ?: return@withContext emptyList()
        val foundIps = ConcurrentHashMap<String, SsdpHint>()

        coroutineScope {
            val ssdpJob = async { runSsdpDiscovery(foundIps, timeoutMs.coerceAtMost(2600L)) }
            val nsdJob = async { runNsdDiscovery(foundIps, timeoutMs.coerceAtMost(2600L)) }
            ssdpJob.await()
            nsdJob.await()
        }

        val httpClient = buildWifiHttpClient(wifiNet, timeoutMs = 1500L)
        coroutineScope {
            foundIps.entries.map { (ip, hint) ->
                async {
                    if (!isPrivateLanIp(ip)) return@async emptyList()
                    val xmlInfo = hint.locationUrl?.let { fetchUpnpDeviceInfo(httpClient, it) }
                    val mergedName = listOf(hint.adbServiceName, xmlInfo?.friendlyName, hint.friendlyName)
                        .firstOrNull { !it.isNullOrBlank() }
                        .orEmpty()
                    val mergedMfg = xmlInfo?.manufacturer.orEmpty()
                    val mergedModel = xmlInfo?.modelName.orEmpty()
                    val extraPorts = listOfNotNull(
                        hint.adbTlsPort.takeIf { it > 0 },
                        hint.adbPairingPort.takeIf { it > 0 }
                    )
                    val openPorts = probeOpenPorts(wifiNet, ip, extraPorts)
                    if (openPorts.isEmpty() && hint.serviceType.isBlank() && hint.adbTlsPort == 0 && hint.adbPairingPort == 0) {
                        return@async emptyList()
                    }
                    buildCandidatesForHost(
                        ip = ip,
                        openPorts = openPorts,
                        hintName = mergedName,
                        manufacturer = mergedMfg,
                        modelName = mergedModel,
                        serverHeader = hint.serverHeader,
                        serviceType = hint.serviceType,
                        adbServiceName = hint.adbServiceName,
                        adbTlsPort = hint.adbTlsPort,
                        adbPairingPort = hint.adbPairingPort,
                        httpClient = httpClient
                    )
                }
            }.awaitAll().flatten()
        }.distinctBy { "${it.hostIp}:${it.protocol.name}" }
            .sortedWith(compareByDescending<TvDeviceCandidate> { it.isVerifiedInteractive }.thenBy { it.name })
    }

    suspend fun probeHost(rawIp: String): List<TvDeviceCandidate> = withContext(Dispatchers.IO) {
        val cleaned = rawIp.trim().removePrefix("http://").removePrefix("https://").substringBefore("/")
        val ip = cleaned.substringBefore(":").trim()
        val explicitPort = cleaned.substringAfter(":", "").toIntOrNull()?.takeIf { it in 1..65535 }
        if (!isPrivateLanIp(ip)) return@withContext emptyList()
        val wifiNet = getActiveWifiNetwork()
        val openPorts = probeOpenPorts(wifiNet, ip, listOfNotNull(explicitPort))
        if (openPorts.isEmpty()) return@withContext emptyList()
        val httpClient = buildWifiHttpClient(wifiNet, timeoutMs = 1600L)
        val useExplicitTls = explicitPort != null && explicitPort !in setOf(5555, 8060, 8001, 8002, 3000, 3001, 80, 6095, 6466, 36669)
        buildCandidatesForHost(
            ip = ip,
            openPorts = openPorts,
            hintName = "",
            manufacturer = "",
            modelName = "",
            serverHeader = "",
            serviceType = "",
            adbServiceName = "",
            adbTlsPort = if (useExplicitTls) explicitPort ?: 0 else 0,
            adbPairingPort = 0,
            httpClient = httpClient
        )
    }

    private fun runSsdpDiscovery(
        results: ConcurrentHashMap<String, SsdpHint>,
        durationMs: Long
    ) {
        val lock = runCatching {
            wifiManager?.createMulticastLock("a2z_tv_ssdp_lock")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 450
                reuseAddress = true
            }
            val multicastAddr = InetAddress.getByName("239.255.255.250")
            val targets = listOf(
                "roku:ecp",
                "urn:dial-multiscreen-org:service:dial:1",
                "urn:schemas-upnp-org:device:MediaRenderer:1",
                "ssdp:all"
            )
            targets.forEach { st ->
                val msg = buildString {
                    append("M-SEARCH * HTTP/1.1\r\n")
                    append("HOST: 239.255.255.250:1900\r\n")
                    append("MAN: \"ssdp:discover\"\r\n")
                    append("MX: 2\r\n")
                    append("ST: $st\r\n\r\n")
                }.toByteArray(Charsets.UTF_8)
                runCatching {
                    socket.send(DatagramPacket(msg, msg.size, multicastAddr, 1900))
                }
            }

            val deadline = System.currentTimeMillis() + durationMs
            val buf = ByteArray(2048)
            while (System.currentTimeMillis() < deadline) {
                val packet = DatagramPacket(buf, buf.size)
                val received = runCatching {
                    socket.receive(packet)
                    true
                }.getOrDefault(false)
                if (!received) continue
                val senderIp = packet.address?.hostAddress ?: continue
                if (!isPrivateLanIp(senderIp)) continue
                val raw = String(packet.data, 0, packet.length, Charsets.UTF_8)
                val headers = parseHttpHeaders(raw)
                val st = headers["st"].orEmpty()
                val server = headers["server"].orEmpty()
                val location = headers["location"]?.takeIf { it.startsWith("http://") }
                val combined = "$st $server ${headers["usn"].orEmpty()}".lowercase()
                val looksLikeTv = combined.contains("roku") ||
                    combined.contains("samsung") ||
                    combined.contains("webos") ||
                    combined.contains("lge") ||
                    combined.contains("sony") ||
                    combined.contains("bravia") ||
                    combined.contains("android") ||
                    combined.contains("dial") ||
                    combined.contains("tv") ||
                    combined.contains("mediarenderer") ||
                    combined.contains("hisense") ||
                    combined.contains("vidaa") ||
                    combined.contains("xiaomi") ||
                    combined.contains("mitv") ||
                    combined.contains("xgimi") ||
                    combined.contains("fire")
                if (!looksLikeTv) continue
                results.compute(senderIp) { _, prev ->
                    SsdpHint(
                        locationUrl = location ?: prev?.locationUrl,
                        serverHeader = server.ifBlank { prev?.serverHeader.orEmpty() },
                        serviceType = st.ifBlank { prev?.serviceType.orEmpty() },
                        friendlyName = prev?.friendlyName.orEmpty(),
                        adbServiceName = prev?.adbServiceName.orEmpty(),
                        adbTlsPort = prev?.adbTlsPort ?: 0,
                        adbPairingPort = prev?.adbPairingPort ?: 0
                    )
                }
            }
        } finally {
            runCatching { socket?.close() }
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }

    private suspend fun runNsdDiscovery(
        results: ConcurrentHashMap<String, SsdpHint>,
        durationMs: Long
    ) {
        val mgr = nsdManager ?: return
        val services = listOf(
            "_adb-tls-connect._tcp.",
            "_adb-tls-pairing._tcp.",
            "_adb._tcp.",
            "_androidtvremote2._tcp.",
            "_googlecast._tcp.",
            "_roku._tcp.",
            "_amzn-wplay._tcp."
        )
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        try {
            services.forEach { serviceType ->
                val listener = object : NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(regType: String) {}
                    override fun onServiceFound(service: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        runCatching {
                            mgr.resolveService(service, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                                override fun onServiceResolved(resolved: NsdServiceInfo) {
                                    @Suppress("DEPRECATION")
                                    val ip = resolved.host?.hostAddress ?: return
                                    if (!isPrivateLanIp(ip)) return
                                    val rawName = resolved.serviceName.orEmpty()
                                    val cleanName = if (rawName.startsWith("adb-")) {
                                        if (rawName.equals("adb-unidentified", ignoreCase = true)) {
                                            "Android / Google TV"
                                        } else {
                                            rawName
                                        }
                                    } else {
                                        rawName.replace(Regex("-[a-f0-9]{16,}$"), "")
                                    }
                                    val resolvedPort = resolved.port
                                    results.compute(ip) { _, prev ->
                                        val isAdbConnect = serviceType == "_adb-tls-connect._tcp."
                                        val isAdbPairing = serviceType == "_adb-tls-pairing._tcp."
                                        val prevFriendly = prev?.friendlyName.orEmpty()
                                        val chosenFriendly = when {
                                            prevFriendly.isNotBlank() && !prevFriendly.startsWith("adb-") && cleanName.startsWith("adb-") -> prevFriendly
                                            cleanName.isNotBlank() && !cleanName.startsWith("adb-") -> cleanName
                                            prevFriendly.isNotBlank() -> prevFriendly
                                            else -> cleanName
                                        }
                                        SsdpHint(
                                            locationUrl = prev?.locationUrl,
                                            serverHeader = prev?.serverHeader.orEmpty(),
                                            serviceType = if (prev?.serviceType.isNullOrBlank()) serviceType else "${prev?.serviceType} $serviceType",
                                            friendlyName = chosenFriendly,
                                            adbServiceName = if (isAdbConnect || isAdbPairing || rawName.startsWith("adb-")) {
                                                rawName.ifBlank { prev?.adbServiceName.orEmpty() }
                                            } else {
                                                prev?.adbServiceName.orEmpty()
                                            },
                                            adbTlsPort = if (isAdbConnect && resolvedPort > 0) resolvedPort else (prev?.adbTlsPort ?: 0),
                                            adbPairingPort = if (isAdbPairing && resolvedPort > 0) resolvedPort else (prev?.adbPairingPort ?: 0)
                                        )
                                    }
                                }
                            })
                        }
                    }

                    override fun onServiceLost(service: NsdServiceInfo) {}
                    override fun onDiscoveryStopped(serviceType: String) {}
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                }
                val started = runCatching {
                    mgr.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                    true
                }.getOrDefault(false)
                if (started) listeners.add(listener)
            }
            delay(durationMs)
        } finally {
            listeners.forEach { runCatching { mgr.stopServiceDiscovery(it) } }
        }
    }

    private fun probeOpenPorts(wifiNetwork: Network?, ip: String, extraPorts: List<Int> = emptyList()): Set<Int> {
        val ports = (listOf(5555, 6466, 8060, 8001, 8002, 3000, 3001, 80, 6095, 36669) + extraPorts).distinct()
        val open = mutableSetOf<Int>()
        ports.forEach { port ->
            val socket = runCatching {
                wifiNetwork?.socketFactory?.createSocket() ?: Socket()
            }.getOrNull() ?: return@forEach
            val ok = runCatching {
                socket.connect(InetSocketAddress(ip, port), 380)
                true
            }.getOrDefault(false)
            runCatching { socket.close() }
            if (ok) open.add(port)
        }
        return open
    }

    private fun buildCandidatesForHost(
        ip: String,
        openPorts: Set<Int>,
        hintName: String,
        manufacturer: String,
        modelName: String,
        serverHeader: String,
        serviceType: String,
        adbServiceName: String,
        adbTlsPort: Int,
        adbPairingPort: Int,
        httpClient: OkHttpClient
    ): List<TvDeviceCandidate> {
        val out = mutableListOf<TvDeviceCandidate>()
        val meta = "$hintName $manufacturer $modelName $serverHeader $serviceType $adbServiceName".lowercase()
        val hasClassicAdb = 5555 in openPorts
        val hasTlsAdb = adbTlsPort > 0 && adbTlsPort in openPorts
        val hasAnyAdb = hasClassicAdb || hasTlsAdb || adbPairingPort > 0

        if (hasAnyAdb) {
            val brandGuess = inferBrand(meta)
            val isFire = meta.contains("fire") || meta.contains("amzn") || meta.contains("amazon")
            val resolvedName = when {
                adbServiceName.isNotBlank() -> adbServiceName
                hintName.isNotBlank() -> hintName
                isFire -> "Amazon Fire TV ($ip)"
                else -> "Android device ($ip)"
            }
            out.add(
                TvDeviceCandidate(
                    id = "wifi_adb_$ip",
                    name = resolvedName,
                    brand = brandGuess,
                    transport = TvTransport.WIFI,
                    protocol = if (isFire) TvProtocol.WIFI_FIRE_TV else TvProtocol.WIFI_ADB,
                    hostIp = ip,
                    port = if (hasTlsAdb) adbTlsPort else 5555,
                    modelHint = modelName.ifBlank { if (hasTlsAdb) "Wireless Debugging" else "Wi-Fi ADB (5555)" },
                    isVerifiedInteractive = true,
                    note = "Wi-Fi Remote, Junk/Ad Cleaner, APK Sideload & Cast (no Bluetooth needed).",
                    adbPort = if (hasClassicAdb) 5555 else 5555,
                    adbTlsPort = if (hasTlsAdb) adbTlsPort else 0,
                    adbPairingPort = adbPairingPort,
                    useAdbTls = hasTlsAdb && !hasClassicAdb
                )
            )
        }

        if (8060 in openPorts) {
            val rokuName = fetchRokuFriendlyName(httpClient, ip)
                ?: hintName.ifBlank { "Roku TV ($ip)" }
            out.add(
                TvDeviceCandidate(
                    id = "wifi_roku_$ip",
                    name = rokuName,
                    brand = if (meta.contains("tcl")) TvBrand.TCL else TvBrand.ROKU,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_ROKU_ECP,
                    hostIp = ip,
                    port = 8060,
                    modelHint = modelName.ifBlank { "Roku ECP" },
                    isVerifiedInteractive = true,
                    note = "Direct Wi-Fi control (no pairing prompt required)."
                )
            )
        }

        if (8001 in openPorts || 8002 in openPorts) {
            val samsungName = fetchSamsungFriendlyName(httpClient, ip)
                ?: hintName.ifBlank { "Samsung Smart TV ($ip)" }
            out.add(
                TvDeviceCandidate(
                    id = "wifi_samsung_$ip",
                    name = samsungName,
                    brand = TvBrand.SAMSUNG,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_SAMSUNG_TIZEN,
                    hostIp = ip,
                    port = if (8001 in openPorts) 8001 else 8002,
                    modelHint = modelName.ifBlank { "Samsung Tizen" },
                    isVerifiedInteractive = true,
                    note = "Accept the remote prompt on your Samsung TV the first time."
                )
            )
        }

        if (3000 in openPorts || 3001 in openPorts) {
            if (meta.contains("lg") || meta.contains("webos") || openPorts.none { it == 8001 || it == 8060 }) {
                out.add(
                    TvDeviceCandidate(
                        id = "wifi_lg_$ip",
                        name = hintName.ifBlank { "LG webOS TV ($ip)" },
                        brand = TvBrand.LG,
                        transport = TvTransport.WIFI,
                        protocol = TvProtocol.WIFI_LG_WEBOS,
                        hostIp = ip,
                        port = 3000,
                        modelHint = modelName.ifBlank { "LG webOS SSAP" },
                        isVerifiedInteractive = true,
                        note = "Accept pairing prompt on TV. Supports touchpad & text input."
                    )
                )
            }
        }

        if (6095 in openPorts) {
            out.add(
                TvDeviceCandidate(
                    id = "wifi_xiaomi_$ip",
                    name = hintName.ifBlank { "Xiaomi / Mi TV ($ip)" },
                    brand = TvBrand.XIAOMI,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_XIAOMI_MITV,
                    hostIp = ip,
                    port = 6095,
                    modelHint = modelName.ifBlank { "Mi TV Local HTTP" },
                    isVerifiedInteractive = true,
                    note = "Direct Mi TV Wi-Fi control over port 6095."
                )
            )
        }

        if (80 in openPorts && (meta.contains("sony") || meta.contains("bravia") || checkSonyBraviaEndpoint(httpClient, ip))) {
            out.add(
                TvDeviceCandidate(
                    id = "wifi_sony_$ip",
                    name = hintName.ifBlank { "Sony Bravia TV ($ip)" },
                    brand = TvBrand.SONY,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_SONY_BRAVIA,
                    hostIp = ip,
                    port = 80,
                    modelHint = modelName.ifBlank { "Bravia IRCC" },
                    isVerifiedInteractive = true,
                    note = "Add optional Pre-Shared Key (PSK) if IP Control authentication is enabled."
                )
            )
        }

        if (36669 in openPorts) {
            out.add(
                TvDeviceCandidate(
                    id = "wifi_hisense_$ip",
                    name = hintName.ifBlank { "Hisense / VIDAA TV ($ip)" },
                    brand = TvBrand.HISENSE,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_HISENSE_VIDAA,
                    hostIp = ip,
                    port = 36669,
                    modelHint = modelName.ifBlank { "VIDAA Remote" },
                    isVerifiedInteractive = false,
                    note = "VIDAA TV detected on Wi-Fi. Use IR Brand picker (Hisense) or enable ADB debugging."
                )
            )
        }

        if (6466 in openPorts && !hasAnyAdb) {
            val brandGuess = inferBrand(meta)
            val isFire = meta.contains("fire")
            out.add(
                TvDeviceCandidate(
                    id = "wifi_atv_$ip",
                    name = hintName.ifBlank { if (isFire) "Amazon Fire TV ($ip)" else "Android / Google TV ($ip)" },
                    brand = brandGuess,
                    transport = TvTransport.WIFI,
                    protocol = if (isFire) TvProtocol.WIFI_FIRE_TV else TvProtocol.WIFI_ANDROID_TV,
                    hostIp = ip,
                    port = 6466,
                    modelHint = modelName.ifBlank { if (isFire) "Fire TV Wi-Fi" else "Android TV Remote v2" },
                    isVerifiedInteractive = true,
                    note = if (isFire) {
                        "Turn on ADB Debugging in Settings → My Fire TV → Developer Options to connect over Wi-Fi."
                    } else {
                        "Supports Wi-Fi TLS Remote v2 pairing (6-character TV code) & quick-launch apps."
                    },
                    adbPort = 5555,
                    adbTlsPort = adbTlsPort,
                    adbPairingPort = adbPairingPort,
                    useAdbTls = false
                )
            )
        }

        if (out.isEmpty() && serviceType.isNotBlank() && (meta.contains("fire") || meta.contains("amzn"))) {
            out.add(
                TvDeviceCandidate(
                    id = "wifi_fire_$ip",
                    name = hintName.ifBlank { "Amazon Fire TV ($ip)" },
                    brand = TvBrand.GENERIC_NEC,
                    transport = TvTransport.WIFI,
                    protocol = TvProtocol.WIFI_FIRE_TV,
                    hostIp = ip,
                    port = 5555,
                    modelHint = "Fire TV Wi-Fi ADB",
                    isVerifiedInteractive = true,
                    note = "Turn on ADB Debugging under My Fire TV → Developer Options, then tap Connect.",
                    adbPort = 5555
                )
            )
        }

        return out
    }

    private fun fetchRokuFriendlyName(client: OkHttpClient, ip: String): String? = runCatching {
        val req = Request.Builder().url("http://$ip:8060/query/device-info").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string()?.take(8192).orEmpty()
            extractXmlTag(body, "user-device-name")
                ?: extractXmlTag(body, "friendly-device-name")
                ?: extractXmlTag(body, "model-name")
        }
    }.getOrNull()

    private fun fetchSamsungFriendlyName(client: OkHttpClient, ip: String): String? = runCatching {
        val req = Request.Builder().url("http://$ip:8001/api/v2/").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body?.string()?.take(8192).orEmpty()
            Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").find(body)?.groupValues?.getOrNull(1)
        }
    }.getOrNull()

    private fun checkSonyBraviaEndpoint(client: OkHttpClient, ip: String): Boolean = runCatching {
        val req = Request.Builder().url("http://$ip/sony/system").get().build()
        client.newCall(req).execute().use { resp ->
            resp.code in listOf(200, 403, 404, 405) &&
                resp.header("Server").orEmpty().contains("sony", ignoreCase = true)
        }
    }.getOrDefault(false)

    private fun fetchUpnpDeviceInfo(client: OkHttpClient, urlStr: String): UpnpXmlInfo? {
        val host = runCatching { URL(urlStr).host }.getOrNull() ?: return null
        if (!isPrivateLanIp(host)) return null
        return runCatching {
            val req = Request.Builder().url(urlStr).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val xml = resp.body?.string()?.take(16_384).orEmpty()
                UpnpXmlInfo(
                    friendlyName = extractXmlTag(xml, "friendlyName").orEmpty(),
                    manufacturer = extractXmlTag(xml, "manufacturer").orEmpty(),
                    modelName = extractXmlTag(xml, "modelName").orEmpty()
                )
            }
        }.getOrNull()
    }

    private fun buildWifiHttpClient(network: Network?, timeoutMs: Long): OkHttpClient =
        OkHttpClient.Builder()
            .apply { network?.socketFactory?.let { socketFactory(it) } }
            .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()

    private data class SsdpHint(
        val locationUrl: String?,
        val serverHeader: String,
        val serviceType: String,
        val friendlyName: String,
        val adbServiceName: String = "",
        val adbTlsPort: Int = 0,
        val adbPairingPort: Int = 0
    )

    private data class UpnpXmlInfo(
        val friendlyName: String,
        val manufacturer: String,
        val modelName: String
    )

    companion object {
        fun isPrivateLanIp(ip: String): Boolean {
            val trimmed = ip.trim()
            val parts = trimmed.split(".")
            if (parts.size != 4) return false
            val nums = parts.map { it.toIntOrNull() ?: return false }
            if (nums.any { it !in 0..255 }) return false
            val (a, b, _, _) = nums
            return (a == 10) ||
                (a == 172 && b in 16..31) ||
                (a == 192 && b == 168) ||
                (a == 169 && b == 254)
        }

        fun parseHttpHeaders(raw: String): Map<String, String> = buildMap {
            raw.lineSequence().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim()
                    put(key, value)
                }
            }
        }

        fun extractXmlTag(xml: String, tag: String): String? =
            Regex("<$tag[^>]*>([^<]+)</$tag>", RegexOption.IGNORE_CASE)
                .find(xml)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?.takeIf { it.isNotBlank() }

        fun inferBrand(metaLower: String): TvBrand = when {
            metaLower.contains("samsung") -> TvBrand.SAMSUNG
            metaLower.contains("lg") || metaLower.contains("webos") -> TvBrand.LG
            metaLower.contains("sony") || metaLower.contains("bravia") -> TvBrand.SONY
            metaLower.contains("tcl") -> TvBrand.TCL
            metaLower.contains("hisense") || metaLower.contains("vidaa") -> TvBrand.HISENSE
            metaLower.contains("xiaomi") || metaLower.contains("mitv") -> TvBrand.XIAOMI
            metaLower.contains("roku") -> TvBrand.ROKU
            metaLower.contains("oneplus") -> TvBrand.ONEPLUS
            metaLower.contains("realme") -> TvBrand.REALME
            metaLower.contains("philips") -> TvBrand.PHILIPS
            metaLower.contains("panasonic") -> TvBrand.PANASONIC
            metaLower.contains("toshiba") -> TvBrand.TOSHIBA
            metaLower.contains("sharp") -> TvBrand.SHARP
            else -> TvBrand.GENERIC_NEC
        }
    }
}
