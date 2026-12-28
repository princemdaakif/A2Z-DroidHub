package com.example.feature.wififreedom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.feature.wififreedom.adapters.RouterAdapterRegistry
import com.example.feature.wififreedom.adapters.RouterCompatibilityEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Discovers the active Wi-Fi connection, local gateway IP, DNS servers, UPnP IGD identity,
 * HTTP/HTTPS router admin interfaces, and X.509 certificate SHA-256 fingerprint.
 * Zero root required. Strictly scoped to local/private gateway hosts.
 */
@Singleton
class RouterDiscoveryEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseOkHttpClient: OkHttpClient,
    private val adapterRegistry: RouterAdapterRegistry,
    private val credentialManager: SecureCredentialManager
) {
    private val probeHttpClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(3_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(3_000L, TimeUnit.MILLISECONDS)
            .callTimeout(4_000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }

    suspend fun scanCurrentNetwork(overrideGatewayHost: String? = null): RouterProbeResult =
        withContext(Dispatchers.IO) {
            val baseNetwork = inspectActiveWifiState()
            val cleanOverride = overrideGatewayHost?.trim()?.takeIf { it.isNotBlank() }
                ?.let { sanitizeGatewayHost(it) }

            val targetGateway = when {
                cleanOverride != null && isAllowedLocalGatewayHost(cleanOverride) -> cleanOverride
                else -> baseNetwork.gatewayIp
            }

            if (targetGateway.isNullOrBlank()) {
                return@withContext baseNetwork.copy(
                    compatibilitySummary = "Connect to Wi-Fi or enter a local gateway IP (e.g. 192.168.1.1) to scan your router.",
                    probedAtMs = System.currentTimeMillis()
                )
            }

            val certInfo = inspectGatewayCertificate(targetGateway, 443)
            val approvedFp = certInfo?.takeIf {
                it.isTrustedBySystem ||
                    credentialManager.isCertificateFingerprintTrusted(targetGateway, it.sha256Fingerprint)
            }?.sha256Fingerprint

            val updatedCert = certInfo?.copy(
                isApprovedByUser = approvedFp != null &&
                    credentialManager.isCertificateFingerprintTrusted(targetGateway, certInfo.sha256Fingerprint)
            )

            val httpsClient = buildClientForGateway(
                gatewayHost = targetGateway,
                approvedSha256 = approvedFp
            )
            val httpsSnapshot = probeHttpEndpoint("https://$targetGateway", httpsClient)
            val httpSnapshot = probeHttpEndpoint("http://$targetGateway", probeHttpClient)

            val upnp = adapterRegistry.upnpIgdAdapter.discoverGatewayUpnp(targetGateway, probeHttpClient)

            val reachableHttps = httpsSnapshot?.url
            val reachableHttp = httpSnapshot?.url
            val preferredUrl = reachableHttps ?: reachableHttp
            val primarySnap = httpsSnapshot ?: httpSnapshot

            val ubusResponsive = when {
                reachableHttps != null -> adapterRegistry.openWrtAdapter.isUbusResponsive(reachableHttps, httpsClient)
                reachableHttp != null -> adapterRegistry.openWrtAdapter.isUbusResponsive(reachableHttp, probeHttpClient)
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
                certificateInfo = updatedCert,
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
                certInfo = updatedCert
            )

            partial.copy(
                detectedVendor = matchedAdapter.vendorId,
                detectedModel = detectedModel,
                protocolLabel = matchedAdapter.protocolLabel,
                confirmedCapabilities = capabilities,
                compatibilitySummary = compatSummary
            )
        }

    fun buildClientForGateway(gatewayHost: String, approvedSha256: String?): OkHttpClient {
        val builder = baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(4_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(4_000L, TimeUnit.MILLISECONDS)
            .callTimeout(5_000L, TimeUnit.MILLISECONDS)
            .followRedirects(true)

        val cleanFp = approvedSha256?.let { SecureCredentialManager.normalizeFingerprint(it) }
        if (!cleanFp.isNullOrBlank()) {
            val tm = buildPinnedOrSystemTrustManager(cleanFp)
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(tm), null)
            }
            builder.sslSocketFactory(sslContext.socketFactory, tm)
            builder.hostnameVerifier(HostnameVerifier { hostname, session ->
                hostname.equals(gatewayHost, ignoreCase = true) ||
                    javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
            })
        }
        return builder.build()
    }

    @SuppressLint("MissingPermission")
    private fun inspectActiveWifiState(): RouterProbeResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

        val activeNetwork = cm?.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }

        val hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isVpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val hasValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val isCaptive = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true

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
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: linkProps?.routes?.firstOrNull { it.isDefaultRoute && it.gateway != null }?.gateway?.hostAddress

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

        val securityLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wifiInfo != null) {
            mapWifiSecurityType(wifiInfo.currentSecurityType)
        } else if (hasWifiTransport) {
            "WPA2 / Protected (API <31)"
        } else {
            "Unknown"
        }

        return RouterProbeResult(
            wifiConnected = hasWifiTransport || (wifiInfo != null && wifiInfo.networkId != -1),
            ssid = validSsid,
            ssidPermissionMissing = hasWifiTransport && validSsid == null && !canReadSsid,
            bssidMasked = maskBssid(wifiInfo?.bssid),
            securityLabel = securityLabel,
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
                url = url,
                statusCode = resp.code,
                serverHeader = resp.header("Server").orEmpty(),
                wwwAuthHeader = resp.header("WWW-Authenticate").orEmpty(),
                pageTitle = title,
                htmlSnippet = snippet.take(3000)
            )
        }
    }.getOrNull()

    /**
     * Inspects the gateway X.509 certificate metadata (no credentials or request payload sent).
     */
    private fun inspectGatewayCertificate(host: String, port: Int): CertificateTrustInfo? = runCatching {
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
        val socket = (sslContext.socketFactory as SSLSocketFactory).createSocket() as SSLSocket
        socket.use { s ->
            s.soTimeout = 2500
            s.connect(InetSocketAddress(host, port), 2500)
            s.startHandshake()
            if (capturedLeaf == null) {
                capturedLeaf = s.session.peerCertificates.firstOrNull() as? X509Certificate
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
                if (leafFp == approvedSha256) {
                    return
                }
                systemTm.checkServerTrusted(chain, authType)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers
        }
    }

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

        /**
         * Restricts router probing, credentials, and local port audits strictly to
         * local private/CGNAT/link-local gateway IPs or .local/.lan/.home router domains.
         */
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
                a == 10 -> true // 10.0.0.0/8
                a == 172 && b in 16..31 -> true // 172.16.0.0/12
                a == 192 && b == 168 -> true // 192.168.0.0/16
                a == 100 && b in 64..127 -> true // CGNAT 100.64.0.0/10 (common ISP routers)
                a == 169 && b == 254 -> true // Link-local
                a == 127 -> true // Local loopback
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
            1 -> "WEP (Weak / Legacy)"
            2 -> "WPA2-Personal (PSK)"
            3 -> "WPA2/WPA3-Enterprise"
            4 -> "WPA3-Personal (SAE)"
            6 -> "Enhanced Open (OWE)"
            else -> "Protected Wi-Fi ($type)"
        }
    }
}
