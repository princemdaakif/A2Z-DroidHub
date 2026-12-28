package com.example.feature.wififreedom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.feature.wififreedom.adapters.RouterAdapterRegistry
import com.example.feature.wififreedom.adapters.RouterCompatibilityEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Discovers the active Wi-Fi network, binds router HTTP/HTTPS/UPnP/device-scan traffic
 * directly to the Wi-Fi Network (never mobile data), restricts HTTP cleartext strictly to
 * private router addresses, and inspects HTTPS certificates ONLY when HTTPS is reachable.
 */
@Singleton
class RouterDiscoveryEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseOkHttpClient: OkHttpClient,
    private val adapterRegistry: RouterAdapterRegistry,
    private val credentialManager: SecureCredentialManager
) {
    /**
     * Finds the active Wi-Fi Network object so local router sockets route over Wi-Fi,
     * even when mobile data or VPN is also active.
     */
    @Suppress("DEPRECATION")
    fun findActiveWifiNetwork(): Network? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return null
        val networks = runCatching { cm.allNetworks }.getOrDefault(emptyArray())
        var fallbackWifi: Network? = null
        for (net in networks) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    return net
                }
                fallbackWifi = net
            }
        }
        return fallbackWifi ?: cm.activeNetwork?.takeIf { net ->
            cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }
    }

    private fun buildWifiBoundProbeClient(wifiNetwork: Network?): OkHttpClient {
        val builder = baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(3_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(3_000L, TimeUnit.MILLISECONDS)
            .callTimeout(4_000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .addInterceptor(privateOnlyCleartextInterceptor())

        if (wifiNetwork != null) {
            builder.socketFactory(wifiNetwork.socketFactory)
            builder.dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    wifiNetwork.getAllByName(hostname).toList()
            })
        }
        return builder.build()
    }

    /**
     * Fast, non-blocking read of the active Wi-Fi network's LinkProperties so the Login screen
     * can display the router gateway IP immediately before HTTP/HTTPS/UPnP probes finish.
     */
    fun quickInspectActiveWifi(): RouterProbeResult = inspectActiveWifiState(findActiveWifiNetwork())

    suspend fun scanCurrentNetwork(overrideGatewayHost: String? = null): RouterProbeResult =
        withContext(Dispatchers.IO) {
            val wifiNetwork = findActiveWifiNetwork()
            val baseNetwork = inspectActiveWifiState(wifiNetwork)
            val cleanOverride = overrideGatewayHost?.trim()?.takeIf { it.isNotBlank() }
                ?.let { sanitizeGatewayHost(it) }

            val targetGateway = when {
                cleanOverride != null && isAllowedLocalGatewayHost(cleanOverride) -> cleanOverride
                else -> baseNetwork.gatewayIp
            }

            if (targetGateway.isNullOrBlank()) {
                return@withContext baseNetwork.copy(
                    compatibilitySummary = "Connect to Wi-Fi or enter a private router IP (like 192.168.1.1).",
                    probedAtMs = System.currentTimeMillis()
                )
            }

            val wifiHttpClient = buildWifiBoundProbeClient(wifiNetwork)

            // 1. Probe HTTP over Wi-Fi (cleartext allowed strictly for private router IP)
            val httpSnapshot = probeHttpEndpoint("http://$targetGateway", wifiHttpClient)

            // 2. Inspect HTTPS only by verifying an actual TLS handshake over Wi-Fi
            val inspectedCert = inspectGatewayCertificate(targetGateway, 443, wifiNetwork)
            val approvedFp = inspectedCert?.takeIf {
                it.isTrustedBySystem ||
                    credentialManager.isCertificateFingerprintTrusted(targetGateway, it.sha256Fingerprint)
            }?.sha256Fingerprint

            // If TLS handshake itself works on port 443, probe HTTPS GET over Wi-Fi
            val httpsClient = if (inspectedCert != null) {
                buildClientForGateway(
                    gatewayHost = targetGateway,
                    approvedSha256 = approvedFp ?: inspectedCert.sha256Fingerprint,
                    wifiNetwork = wifiNetwork
                )
            } else {
                buildWifiBoundProbeClient(wifiNetwork)
            }
            val httpsSnapshot = probeHttpEndpoint("https://$targetGateway", httpsClient)

            val reachableHttps = httpsSnapshot?.url
            val reachableHttp = httpSnapshot?.url
            val preferredUrl = reachableHttps ?: reachableHttp
            val primarySnap = httpsSnapshot ?: httpSnapshot

            // NEVER report a self-signed certificate if HTTPS is not actually reachable
            val verifiedCert = if (reachableHttps != null && inspectedCert != null) {
                inspectedCert.copy(
                    isApprovedByUser = credentialManager.isCertificateFingerprintTrusted(
                        targetGateway,
                        inspectedCert.sha256Fingerprint
                    )
                )
            } else {
                null
            }

            val upnp = adapterRegistry.upnpIgdAdapter.discoverGatewayUpnp(targetGateway, wifiHttpClient)

            val ubusResponsive = when {
                reachableHttps != null -> adapterRegistry.openWrtAdapter.isUbusResponsive(reachableHttps, httpsClient)
                reachableHttp != null -> adapterRegistry.openWrtAdapter.isUbusResponsive(reachableHttp, wifiHttpClient)
                else -> false
            }

            val rawTitle = primarySnap?.pageTitle.orEmpty()
            val mergedTitle = if (ubusResponsive && !rawTitle.contains("openwrt", ignoreCase = true)) {
                "$rawTitle OpenWrt LuCI".trim()
            } else {
                rawTitle
            }

            val partial = baseNetwork.copy(
                gatewayIp = targetGateway,
                reachableHttpUrl = reachableHttp,
                reachableHttpsUrl = reachableHttps,
                preferredAdminUrl = preferredUrl,
                httpStatusCode = primarySnap?.statusCode,
                serverHeader = primarySnap?.serverHeader.orEmpty(),
                wwwAuthenticateHeader = primarySnap?.wwwAuthHeader.orEmpty(),
                pageTitle = mergedTitle,
                htmlSnippet = primarySnap?.htmlSnippet.orEmpty(),
                upnpFriendlyName = upnp?.friendlyName,
                upnpManufacturer = upnp?.manufacturer,
                upnpModelName = upnp?.modelName,
                certificateInfo = verifiedCert,
                probedAtMs = System.currentTimeMillis()
            )

            val matchedAdapter = adapterRegistry.resolveAdapter(partial)
            val capabilities = matchedAdapter.advertisedCapabilities(partial)
            val detectedModel = listOfNotNull(
                upnp?.manufacturer?.takeIf { it.isNotBlank() },
                upnp?.modelName?.takeIf { it.isNotBlank() } ?: upnp?.friendlyName?.takeIf { it.isNotBlank() }
            ).distinct().joinToString(" ").ifBlank {
                primarySnap?.pageTitle?.takeIf { it.isNotBlank() } ?: matchedAdapter.displayName
            }

            val compatSummary = RouterCompatibilityEngine.buildCompatibilityReport(
                vendorId = matchedAdapter.vendorId,
                adapter = matchedAdapter,
                capabilities = capabilities,
                reachableAdminUrl = preferredUrl,
                certInfo = verifiedCert
            )

            partial.copy(
                detectedVendor = matchedAdapter.vendorId,
                detectedModel = detectedModel,
                protocolLabel = matchedAdapter.protocolLabel,
                confirmedCapabilities = capabilities,
                compatibilitySummary = compatSummary
            )
        }

    /**
     * Real no-login local subnet neighbor scan bound directly to the Wi-Fi network.
     * Merges authenticated router DHCP clients if available. Shows real hosts only.
     */
    suspend fun scanLocalDevices(
        probe: RouterProbeResult,
        authSession: RouterAuthSession,
        previouslySeenIps: Set<String>
    ): List<LocalSubnetDevice> = withContext(Dispatchers.IO) {
        val wifiNetwork = findActiveWifiNetwork()
        val socketFactory = wifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        val localIp = probe.localIp
        val gatewayIp = probe.gatewayIp
        val authClientsByIp = authSession.connectedClients.associateBy { it.ipAddress }

        val prefixIp = localIp ?: gatewayIp
        val parts = prefixIp?.let { parseIpv4Parts(it) }
        val results = mutableMapOf<String, LocalSubnetDevice>()

        if (!localIp.isNullOrBlank()) {
            results[localIp] = LocalSubnetDevice(
                displayName = "This phone",
                ipAddress = localIp,
                macAddress = authClientsByIp[localIp]?.macAddress.orEmpty(),
                badgeChar = "P",
                isThisPhone = true,
                isNew = false,
                detailNote = "Your device on Wi-Fi"
            )
        }

        if (!gatewayIp.isNullOrBlank() && gatewayIp != localIp) {
            val gwPing = measureTcpAnyPort(gatewayIp, listOf(80, 443, 53), socketFactory, 250)
            results[gatewayIp] = LocalSubnetDevice(
                displayName = if (probe.detectedModel.isNotBlank() && probe.detectedModel != "Unknown") {
                    "Router (${probe.detectedModel})"
                } else {
                    "Router"
                },
                ipAddress = gatewayIp,
                macAddress = authClientsByIp[gatewayIp]?.macAddress.orEmpty(),
                badgeChar = "R",
                isRouter = true,
                isNew = false,
                responseMs = gwPing,
                detailNote = if (gwPing != null) "Gateway responded (${gwPing}ms)" else "Default Wi-Fi gateway"
            )
        }

        if (parts != null) {
            val subnetPrefix = "${parts[0]}.${parts[1]}.${parts[2]}"
            val semaphore = Semaphore(32)
            val discovered = coroutineScope {
                (1..254).map { hostOctet ->
                    val candidateIp = "$subnetPrefix.$hostOctet"
                    async {
                        if (candidateIp == localIp || candidateIp == gatewayIp) return@async null
                        semaphore.withPermit {
                            probeSubnetHost(
                                ip = candidateIp,
                                socketFactory = socketFactory,
                                wifiNetwork = wifiNetwork,
                                authClient = authClientsByIp[candidateIp],
                                previouslySeenIps = previouslySeenIps
                            )
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            discovered.forEach { dev -> results[dev.ipAddress] = dev }
        }

        // Also include any authenticated DHCP leases that didn't answer active probes
        authSession.connectedClients.forEach { client ->
            val ip = client.ipAddress
            if (ip.isNotBlank() && ip !in results) {
                val (label, badge) = classifyDeviceNameAndBadge(client.name, null)
                results[ip] = LocalSubnetDevice(
                    displayName = label,
                    ipAddress = ip,
                    macAddress = client.macAddress,
                    badgeChar = badge,
                    isNew = previouslySeenIps.isNotEmpty() && ip !in previouslySeenIps,
                    detailNote = "Reported by router DHCP"
                )
            }
        }

        results.values.sortedWith(
            compareByDescending<LocalSubnetDevice> { it.isThisPhone }
                .thenByDescending { it.isRouter }
                .thenBy { ipv4LastOctet(it.ipAddress) }
        )
    }

    private fun probeSubnetHost(
        ip: String,
        socketFactory: SocketFactory,
        wifiNetwork: Network?,
        authClient: RouterDeviceClient?,
        previouslySeenIps: Set<String>
    ): LocalSubnetDevice? {
        val commonPorts = listOf(80, 443, 62078, 8008, 445, 22, 554, 9100)
        var respondedPort: Int? = null
        var rttMs: Long? = null

        val addr = runCatching {
            if (wifiNetwork != null) wifiNetwork.getByName(ip) else InetAddress.getByName(ip)
        }.getOrNull()

        val startNs = System.nanoTime()
        val reachableIcmp = runCatching { addr?.isReachable(120) == true }.getOrDefault(false)
        if (reachableIcmp) {
            rttMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        } else {
            for (port in commonPorts) {
                val tcpMs = measureTcpPort(ip, port, socketFactory, 140)
                if (tcpMs != null) {
                    respondedPort = port
                    rttMs = tcpMs
                    break
                }
            }
        }

        if (!reachableIcmp && respondedPort == null) return null

        val resolvedName = authClient?.name?.takeIf { it.isNotBlank() && it != "Device" }
            ?: runCatching {
                val hostName = addr?.canonicalHostName?.takeIf { it.isNotBlank() && it != ip }
                hostName?.substringBefore('.')
            }.getOrNull()

        val (displayName, badgeChar) = classifyDeviceNameAndBadge(resolvedName, respondedPort)
        val detail = buildString {
            append(if (rttMs != null) "Online (${rttMs}ms)" else "Online")
            respondedPort?.let { append(" • Port $it") }
            authClient?.macAddress?.takeIf { it.isNotBlank() }?.let { append(" • $it") }
        }

        return LocalSubnetDevice(
            displayName = displayName,
            ipAddress = ip,
            macAddress = authClient?.macAddress.orEmpty(),
            badgeChar = badgeChar,
            isNew = previouslySeenIps.isNotEmpty() && ip !in previouslySeenIps,
            responseMs = rttMs,
            detailNote = detail
        )
    }

    fun buildClientForGateway(
        gatewayHost: String,
        approvedSha256: String?,
        wifiNetwork: Network? = findActiveWifiNetwork()
    ): OkHttpClient {
        val builder = baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(4_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(4_000L, TimeUnit.MILLISECONDS)
            .callTimeout(5_000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .addInterceptor(privateOnlyCleartextInterceptor())

        if (wifiNetwork != null) {
            builder.socketFactory(wifiNetwork.socketFactory)
            builder.dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> =
                    wifiNetwork.getAllByName(hostname).toList()
            })
        }

        val cleanFp = approvedSha256?.let { SecureCredentialManager.normalizeFingerprint(it) }
        if (!cleanFp.isNullOrBlank()) {
            val tm = buildPinnedOrSystemTrustManager(cleanFp)
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(tm), null)
            }
            builder.sslSocketFactory(sslContext.socketFactory, tm)
            builder.hostnameVerifier(HostnameVerifier { hostname, session ->
                hostname.equals(gatewayHost, ignoreCase = true) ||
                    HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
            })
        }
        return builder.build()
    }

    private fun privateOnlyCleartextInterceptor(): Interceptor = Interceptor { chain ->
        val req = chain.request()
        if (!req.isHttps && !isAllowedLocalGatewayHost(req.url.host)) {
            throw IOException("HTTP is only allowed for private router addresses.")
        }
        chain.proceed(req)
    }

    @SuppressLint("MissingPermission")
    private fun inspectActiveWifiState(wifiNetwork: Network?): RouterProbeResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        val targetNet = wifiNetwork ?: cm?.activeNetwork
        val caps = targetNet?.let { cm?.getNetworkCapabilities(it) }
        val linkProps = targetNet?.let { cm?.getLinkProperties(it) }
        val activeCaps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }

        val hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isVpn = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val hasValidated = (caps ?: activeCaps)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val isCaptive = (caps ?: activeCaps)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true

        val dnsServers = linkProps?.dnsServers
            ?.mapNotNull { it.hostAddress }
            ?.distinct()
            .orEmpty()

        val localIp = linkProps?.linkAddresses
            ?.mapNotNull { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
            ?: linkProps?.linkAddresses?.firstOrNull()?.address?.hostAddress

        val linkGateway = linkProps?.routes
            ?.firstOrNull { (it.isDefaultRoute || it.destination.prefixLength == 0) && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: linkProps?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress
            ?: linkProps?.routes?.firstOrNull { it.hasGateway() && it.gateway is Inet4Address }?.gateway?.hostAddress

        @Suppress("DEPRECATION")
        val dhcpGateway = wm?.dhcpInfo?.gateway?.takeIf { it != 0 }?.let { intToIpv4(it) }
        val resolvedGateway = linkGateway ?: dhcpGateway

        val canReadSsid = hasLocationOrNearbyWifiPermission()
        val transportWifiInfo: WifiInfo? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            caps?.transportInfo as? WifiInfo
        } else {
            null
        }
        @Suppress("DEPRECATION")
        val legacyWifiInfo: WifiInfo? = if (canReadSsid && transportWifiInfo == null) {
            runCatching { wm?.connectionInfo }.getOrNull()
        } else {
            null
        }
        val wifiInfo = transportWifiInfo ?: legacyWifiInfo

        val rawSsid = wifiInfo?.ssid?.trim('"')
        val validSsid = rawSsid?.takeIf {
            it.isNotBlank() && !it.equals("<unknown ssid>", ignoreCase = true)
        }

        val (securityLabel, shortSec) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
            mapWifiSecurityType(wifiInfo.currentSecurityType) to mapShortWifiSecurityType(wifiInfo.currentSecurityType)
        } else if (hasWifiTransport) {
            "WPA2" to "WPA2"
        } else {
            "Unknown" to "--"
        }

        return RouterProbeResult(
            wifiConnected = hasWifiTransport || (wifiInfo != null && wifiInfo.networkId != -1),
            ssid = validSsid,
            ssidPermissionMissing = hasWifiTransport && validSsid == null && !canReadSsid,
            bssidMasked = maskBssid(wifiInfo?.bssid),
            securityLabel = securityLabel,
            shortSecurityLabel = shortSec,
            signalDbm = wifiInfo?.rssi?.takeIf { it in -120..-1 },
            linkSpeedMbps = wifiInfo?.linkSpeed?.takeIf { it > 0 },
            frequencyMhz = wifiInfo?.frequency?.takeIf { it > 0 },
            gatewayIp = resolvedGateway,
            localIp = localIp,
            dnsServers = dnsServers,
            hasValidatedInternet = hasValidated,
            isCaptivePortal = isCaptive,
            isVpnActive = isVpn
        )
    }

    private fun hasLocationOrNearbyWifiPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val nearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
        return fine || nearby
    }

    private fun probeHttpEndpoint(url: String, client: OkHttpClient): HttpProbeSnapshot? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "A2Z-DroidHub-WiFiFreedom/1.0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val snippet = resp.body?.string()?.take(8192).orEmpty()
            val title = RouterCompatibilityEngine.extractHtmlTitle(snippet)
            HttpProbeSnapshot(
                url = resp.request.url.toString().ifBlank { url },
                statusCode = resp.code,
                serverHeader = resp.header("Server").orEmpty(),
                wwwAuthHeader = resp.header("WWW-Authenticate").orEmpty(),
                pageTitle = title,
                htmlSnippet = snippet.take(3000)
            )
        }
    }.getOrNull()

    private fun inspectGatewayCertificate(
        host: String,
        port: Int,
        wifiNetwork: Network?
    ): CertificateTrustInfo? = runCatching {
        var capturedLeaf: X509Certificate? = null
        val inspectorTm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                capturedLeaf = chain?.firstOrNull()
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(inspectorTm), null)
        }
        val rawFactory = wifiNetwork?.socketFactory ?: SocketFactory.getDefault()
        rawFactory.createSocket().use { raw ->
            raw.soTimeout = 2200
            raw.connect(InetSocketAddress(host, port), 2200)
            val sslSock = (sslContext.socketFactory as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket
            sslSock.use { s ->
                s.soTimeout = 2200
                s.startHandshake()
                if (capturedLeaf == null) {
                    capturedLeaf = s.session.peerCertificates.firstOrNull() as? X509Certificate
                }
            }
        }
        val leaf = capturedLeaf ?: return@runCatching null
        val fp = formatSha256Fingerprint(leaf.encoded)
        val systemTrusted = runCatching {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as java.security.KeyStore?)
            }
            val sysTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
            sysTm.checkServerTrusted(arrayOf(leaf), leaf.publicKey.algorithm)
            true
        }.getOrDefault(false)

        CertificateTrustInfo(
            host = host,
            port = port,
            sha256Fingerprint = fp,
            subject = leaf.subjectX500Principal?.name ?: "Router Certificate",
            issuer = leaf.issuerX500Principal?.name ?: "Self-Signed",
            validFrom = leaf.notBefore?.toString().orEmpty(),
            validUntil = leaf.notAfter?.toString().orEmpty(),
            isTrustedBySystem = systemTrusted
        )
    }.getOrNull()

    private fun buildPinnedOrSystemTrustManager(approvedSha256: String): X509TrustManager {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as java.security.KeyStore?)
        }
        val systemTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        return object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                systemTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull()
                    ?: throw java.security.cert.CertificateException("Empty server certificate chain")
                val leafFp = SecureCredentialManager.normalizeFingerprint(formatSha256Fingerprint(leaf.encoded))
                if (leafFp == approvedSha256) return
                systemTm.checkServerTrusted(chain, authType)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
        }
    }

    private fun measureTcpAnyPort(
        host: String,
        ports: List<Int>,
        socketFactory: SocketFactory,
        timeoutMs: Int
    ): Long? {
        for (p in ports) {
            val ms = measureTcpPort(host, p, socketFactory, timeoutMs)
            if (ms != null) return ms
        }
        return null
    }

    private fun measureTcpPort(
        host: String,
        port: Int,
        socketFactory: SocketFactory,
        timeoutMs: Int
    ): Long? = runCatching {
        val start = System.nanoTime()
        socketFactory.createSocket().use { sock ->
            sock.connect(InetSocketAddress(host, port), timeoutMs)
        }
        ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()

    private data class HttpProbeSnapshot(
        val url: String,
        val statusCode: Int,
        val serverHeader: String,
        val wwwAuthHeader: String,
        val pageTitle: String,
        val htmlSnippet: String
    )

    companion object {
        fun sanitizeGatewayHost(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("https://", ignoreCase = true)) s = s.substring(8)
            if (s.startsWith("http://", ignoreCase = true)) s = s.substring(7)
            s = s.substringBefore('/')
            if (s.startsWith("[") && s.contains("]")) {
                s = s.substringAfter("[").substringBefore("]")
            } else if (s.count { it == ':' } == 1) {
                s = s.substringBefore(':')
            }
            return s.trim()
        }

        fun isAllowedLocalGatewayHost(host: String): Boolean {
            val h = sanitizeGatewayHost(host).lowercase()
            if (h.isBlank()) return false
            if (h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home") || h.endsWith(".arpa")) {
                return !h.contains("..") && h.all { it.isLetterOrDigit() || it == '.' || it == '-' }
            }
            val ipv4 = parseIpv4Parts(h) ?: return false
            val a = ipv4[0]
            val b = ipv4[1]
            return when {
                a == 10 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                a == 100 && b in 64..127 -> true
                a == 169 && b == 254 -> true
                a == 127 -> true
                else -> false
            }
        }

        fun parseIpv4Parts(host: String): IntArray? {
            val parts = host.split('.')
            if (parts.size != 4) return null
            val nums = IntArray(4)
            for (i in 0 until 4) {
                val n = parts[i].toIntOrNull() ?: return null
                if (n !in 0..255) return null
                nums[i] = n
            }
            return nums
        }

        fun ipv4LastOctet(ip: String): Int =
            parseIpv4Parts(ip)?.getOrNull(3) ?: 999

        fun classifyDeviceNameAndBadge(resolvedName: String?, respondedPort: Int?): Pair<String, String> {
            val clean = resolvedName?.trim()?.takeIf { it.isNotBlank() }
            if (clean != null) {
                val first = clean.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "D"
                return clean to first
            }
            return when (respondedPort) {
                8008, 8009 -> "Smart TV / Cast" to "T"
                554 -> "Camera" to "C"
                445 -> "Computer" to "L"
                9100 -> "Printer" to "P"
                62078 -> "Phone / Tablet" to "M"
                else -> "Unknown device" to "?"
            }
        }

        fun formatSha256Fingerprint(encodedCert: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(encodedCert)
            return digest.joinToString(":") { b -> "%02X".format(b) }
        }

        fun intToIpv4(ip: Int): String =
            "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"

        fun maskBssid(bssid: String?): String? {
            if (bssid.isNullOrBlank() || bssid == "02:00:00:00:00:00") return null
            val parts = bssid.split(':')
            if (parts.size != 6) return bssid
            return "${parts[0]}:${parts[1]}:**:**:${parts[4]}:${parts[5]}"
        }

        fun mapWifiSecurityType(type: Int): String = when (type) {
            0 -> "Open (Unencrypted)"
            1 -> "WEP (Weak)"
            2 -> "WPA2"
            3 -> "WPA2/WPA3 Enterprise"
            4 -> "WPA3"
            6 -> "Enhanced Open (OWE)"
            else -> "Protected Wi-Fi"
        }

        fun mapShortWifiSecurityType(type: Int): String = when (type) {
            0 -> "Open"
            1 -> "WEP"
            2 -> "WPA2"
            3 -> "Enterprise"
            4 -> "WPA3"
            6 -> "OWE"
            else -> "Protected"
        }
    }
}
