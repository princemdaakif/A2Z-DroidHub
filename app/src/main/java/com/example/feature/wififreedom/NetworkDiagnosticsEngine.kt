package com.example.feature.wififreedom

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory
import kotlin.math.roundToInt

/**
 * Real network diagnostics & live speed test engine running on Dispatchers.IO:
 * - Download Mbps, Upload Mbps, Ping ms, Packet loss %
 * - Fix and safety checks: Internet, DNS, Login page portal, VPN and proxy, Wi-Fi encryption, Router HTTP check.
 * Never fakes measurements; uses HTTPS for all public probes so HTTP cleartext remains private-router-only.
 */
@Singleton
class NetworkDiagnosticsEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseOkHttpClient: OkHttpClient,
    private val discoveryEngine: RouterDiscoveryEngine
) {
    private val httpsDiagClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(4_500L, TimeUnit.MILLISECONDS)
            .writeTimeout(4_500L, TimeUnit.MILLISECONDS)
            .callTimeout(6_000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    suspend fun runSpeedTest(
        probe: RouterProbeResult,
        onLiveDownloadMbps: (Double) -> Unit = {}
    ): SpeedTestReport = withContext(Dispatchers.IO) {
        val pingTarget = "1.1.1.1"
        val samples = mutableListOf<Long?>()
        repeat(5) {
            currentCoroutineContext().ensureActive()
            samples += measureTcpConnectMs(pingTarget, 443, 1800, SocketFactory.getDefault())
        }
        val (pingMs, lossPct) = computeLatencyAndLoss(samples)

        val internetOk = checkInternetAndCaptivePortal().internetReachable
        if (!internetOk) {
            return@withContext SpeedTestReport(
                completedAtMs = System.currentTimeMillis(),
                downloadMbps = null,
                uploadMbps = null,
                pingMs = pingMs,
                packetLossPct = lossPct,
                errorMessage = "Internet is not reachable right now. Connect to online Wi-Fi and try again."
            )
        }

        val dlMbps = runDownloadCheck(onLiveDownloadMbps)
        currentCoroutineContext().ensureActive()
        val ulMbps = runUploadCheck()

        SpeedTestReport(
            completedAtMs = System.currentTimeMillis(),
            downloadMbps = dlMbps,
            uploadMbps = ulMbps,
            pingMs = pingMs,
            packetLossPct = lossPct,
            errorMessage = if (dlMbps == null) "Speed test server could not be reached. Try again." else null
        )
    }

    suspend fun quickPingMs(probe: RouterProbeResult): Long? = withContext(Dispatchers.IO) {
        val wifiNet = discoveryEngine.findActiveWifiNetwork()
        val gw = probe.gatewayIp
        if (!gw.isNullOrBlank()) {
            val gwPort = if (!probe.reachableHttpsUrl.isNullOrBlank()) 443 else 80
            val gwPing = measureTcpConnectMs(gw, gwPort, 1200, wifiNet?.socketFactory ?: SocketFactory.getDefault())
            if (gwPing != null) return@withContext gwPing
        }
        measureTcpConnectMs("1.1.1.1", 443, 1500, SocketFactory.getDefault())
    }

    suspend fun runFullDiagnostics(probe: RouterProbeResult): NetworkDiagnosticsReport =
        withContext(Dispatchers.IO) {
            val wifiNet = discoveryEngine.findActiveWifiNetwork()
            val wifiSocketFactory = wifiNet?.socketFactory ?: SocketFactory.getDefault()

            val gatewayIp = probe.gatewayIp
            val gwPort = if (!probe.reachableHttpsUrl.isNullOrBlank()) 443 else 80
            val gwLatency = if (!gatewayIp.isNullOrBlank()) {
                measureTcpConnectMs(gatewayIp, gwPort, 2000, wifiSocketFactory)
                    ?: measureTcpConnectMs(gatewayIp, if (gwPort == 443) 80 else 443, 2000, wifiSocketFactory)
            } else {
                null
            }
            val gwReachable = gwLatency != null

            currentCoroutineContext().ensureActive()
            val dnsResult = testDnsResolution()

            currentCoroutineContext().ensureActive()
            val internetCheck = checkInternetAndCaptivePortal()

            currentCoroutineContext().ensureActive()
            val samples = mutableListOf<Long?>()
            val pingHost = if (internetCheck.internetReachable) "1.1.1.1" else (gatewayIp ?: "1.1.1.1")
            val pingPort = if (internetCheck.internetReachable) 443 else gwPort
            repeat(5) {
                currentCoroutineContext().ensureActive()
                samples += measureTcpConnectMs(
                    pingHost,
                    pingPort,
                    1600,
                    if (internetCheck.internetReachable) SocketFactory.getDefault() else wifiSocketFactory
                )
            }
            val (avgRtt, lossPct) = computeLatencyAndLoss(samples)

            val proxyVpn = inspectProxyAndVpn()

            // Encryption check
            val secLower = probe.securityLabel.lowercase()
            val wifiSafe = probe.wifiConnected && !secLower.contains("wep") &&
                !(secLower.contains("open") && !secLower.contains("enhanced"))

            // Router HTTP check (only flag if HTTP page responded while HTTPS did NOT)
            val httpOnlyAdmin = !probe.reachableHttpUrl.isNullOrBlank() && probe.reachableHttpsUrl.isNullOrBlank()
            val httpsActive = !probe.reachableHttpsUrl.isNullOrBlank()

            val checks = buildList {
                add(
                    DiagCheckItem(
                        id = "internet",
                        title = "Internet",
                        status = if (internetCheck.internetReachable) DiagStatus.PASS else DiagStatus.FAIL,
                        summary = if (internetCheck.internetReachable) "Working" else internetCheck.internetSummary,
                        fixActionType = if (!internetCheck.internetReachable) FixActionType.OPEN_WIFI_PANEL else null
                    )
                )
                add(
                    DiagCheckItem(
                        id = "dns",
                        title = "DNS",
                        status = when {
                            dnsResult.sinkholeDetected -> DiagStatus.WARN
                            dnsResult.success -> DiagStatus.PASS
                            else -> DiagStatus.FAIL
                        },
                        summary = dnsResult.shortSummary,
                        fixActionType = if (!dnsResult.success || dnsResult.sinkholeDetected) FixActionType.OPEN_PRIVATE_DNS_SETTINGS else null
                    )
                )
                add(
                    DiagCheckItem(
                        id = "captive",
                        title = "Login page portal",
                        status = if (internetCheck.captiveDetected) DiagStatus.WARN else DiagStatus.PASS,
                        summary = if (internetCheck.captiveDetected) "Sign-in required" else "Not found",
                        fixActionType = if (internetCheck.captiveDetected) FixActionType.OPEN_CAPTIVE_PORTAL_SIGNIN else null
                    )
                )
                add(
                    DiagCheckItem(
                        id = "proxy_vpn",
                        title = "VPN and proxy",
                        status = if (proxyVpn.vpnActive || proxyVpn.proxyDesc != null) DiagStatus.WARN else DiagStatus.PASS,
                        summary = when {
                            proxyVpn.vpnActive && proxyVpn.proxyDesc != null -> "VPN and proxy active"
                            proxyVpn.vpnActive -> "VPN on (may block router IP)"
                            proxyVpn.proxyDesc != null -> "Proxy: ${proxyVpn.proxyDesc}"
                            else -> "Off"
                        },
                        fixActionType = if (proxyVpn.vpnActive || proxyVpn.proxyDesc != null) FixActionType.OPEN_VPN_SETTINGS else null
                    )
                )
                add(
                    DiagCheckItem(
                        id = "wifi_enc",
                        title = "Wi-Fi encryption",
                        status = when {
                            !probe.wifiConnected -> DiagStatus.WARN
                            wifiSafe -> DiagStatus.PASS
                            else -> DiagStatus.FAIL
                        },
                        summary = if (probe.wifiConnected) probe.shortSecurityLabel else "Not connected",
                        fixActionType = if (!wifiSafe) FixActionType.OPEN_ROUTER_WEB_PAGE else null
                    )
                )
                add(
                    DiagCheckItem(
                        id = "router_http",
                        title = if (httpOnlyAdmin) "Router page uses HTTP" else "Router web security",
                        status = if (httpOnlyAdmin) DiagStatus.WARN else if (httpsActive) DiagStatus.PASS else DiagStatus.INFO,
                        summary = when {
                            httpOnlyAdmin -> "Use HTTPS if available"
                            httpsActive -> "HTTPS enabled"
                            else -> "No web page responded"
                        },
                        fixActionType = if (httpOnlyAdmin) FixActionType.OPEN_ROUTER_WEB_PAGE else null
                    )
                )
            }

            val warningCount = checks.count { it.status == DiagStatus.WARN || it.status == DiagStatus.FAIL }
            val summaryLine = when {
                warningCount == 0 -> "All checks passed"
                warningCount == 1 -> "1 thing to check"
                else -> "$warningCount things to check"
            }

            NetworkDiagnosticsReport(
                completedAtMs = System.currentTimeMillis(),
                checks = checks,
                gatewayReachable = gwReachable,
                gatewayLatencyMs = gwLatency,
                averageLatencyMs = avgRtt,
                packetLossPct = lossPct,
                dnsWorking = dnsResult.success,
                internetReachable = internetCheck.internetReachable,
                captivePortalDetected = internetCheck.captiveDetected,
                proxyConfigured = proxyVpn.proxyDesc,
                vpnActive = proxyVpn.vpnActive,
                filteringSuspected = dnsResult.sinkholeDetected || internetCheck.captiveDetected || lossPct >= 20,
                summaryLine = summaryLine
            )
        }

    private fun measureTcpConnectMs(
        host: String,
        port: Int,
        timeoutMs: Int,
        socketFactory: SocketFactory
    ): Long? = runCatching {
        val start = System.nanoTime()
        socketFactory.createSocket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        }
        ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()

    private data class DnsTestResult(
        val success: Boolean,
        val sinkholeDetected: Boolean,
        val shortSummary: String
    )

    private fun testDnsResolution(): DnsTestResult {
        val start = System.nanoTime()
        return runCatching {
            val addresses = InetAddress.getAllByName("example.com")
            val elapsedMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val ips = addresses.mapNotNull { it.hostAddress }
            val sinkhole = ips.any { isSinkholeOrLoopbackIp(it) }
            DnsTestResult(
                success = ips.isNotEmpty() && !sinkhole,
                sinkholeDetected = sinkhole,
                shortSummary = if (sinkhole) "Blocked address (${ips.firstOrNull()})" else "Responding (${elapsedMs}ms)"
            )
        }.getOrElse {
            DnsTestResult(
                success = false,
                sinkholeDetected = false,
                shortSummary = "Not responding"
            )
        }
    }

    private data class InternetCheckResult(
        val internetReachable: Boolean,
        val captiveDetected: Boolean,
        val internetSummary: String
    )

    private fun checkInternetAndCaptivePortal(): InternetCheckResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeCaps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val systemCaptive = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true

        val probeResult = runCatching {
            val req = Request.Builder()
                .url("https://www.gstatic.com/generate_204")
                .header("User-Agent", "A2Z-DroidHub-Diag/1.0")
                .get()
                .build()
            httpsDiagClient.newCall(req).execute().use { resp -> resp.code }
        }.getOrNull()

        if (probeResult == null) {
            return InternetCheckResult(
                internetReachable = false,
                captiveDetected = systemCaptive,
                internetSummary = "Not reaching internet"
            )
        }

        val portalRedirect = systemCaptive || (probeResult in 300..399)
        val ok = probeResult == 204 || probeResult in 200..299
        return InternetCheckResult(
            internetReachable = ok && !portalRedirect,
            captiveDetected = portalRedirect,
            internetSummary = if (ok) "Working" else "Code $probeResult"
        )
    }

    private suspend fun runDownloadCheck(onLiveMbps: (Double) -> Unit): Double? = runCatching {
        val speedClient = httpsDiagClient.newBuilder()
            .readTimeout(6_000L, TimeUnit.MILLISECONDS)
            .callTimeout(8_000L, TimeUnit.MILLISECONDS)
            .build()
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=2500000")
            .header("User-Agent", "A2Z-DroidHub-Speed/1.0")
            .get()
            .build()
        val startNs = System.nanoTime()
        var totalBytes = 0L
        var lastEmitMs = 0L
        speedClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val stream = resp.body?.byteStream() ?: return@runCatching null
            val buf = ByteArray(16_384)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = stream.read(buf)
                if (read <= 0) break
                totalBytes += read
                val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (elapsedMs - lastEmitMs >= 120L && elapsedMs >= 150L) {
                    lastEmitMs = elapsedMs
                    evaluateDownloadMbps(totalBytes, elapsedMs)?.let(onLiveMbps)
                }
                if (totalBytes >= 2_500_000L) break
            }
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        evaluateDownloadMbps(totalBytes, elapsedMs)?.also(onLiveMbps)
    }.getOrNull()

    private suspend fun runUploadCheck(): Double? = runCatching {
        val uploadClient = httpsDiagClient.newBuilder()
            .writeTimeout(6_000L, TimeUnit.MILLISECONDS)
            .callTimeout(7_500L, TimeUnit.MILLISECONDS)
            .build()
        val payloadBytes = 750_000
        val payload = ByteArray(payloadBytes) { 0x41 }
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__up")
            .header("User-Agent", "A2Z-DroidHub-Speed/1.0")
            .post(payload.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val startNs = System.nanoTime()
        currentCoroutineContext().ensureActive()
        uploadClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        evaluateDownloadMbps(payloadBytes.toLong(), elapsedMs)
    }.getOrNull()

    private data class ProxyVpnResult(
        val vpnActive: Boolean,
        val proxyDesc: String?
    )

    private fun inspectProxyAndVpn(): ProxyVpnResult {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val net = cm?.activeNetwork
        val caps = net?.let { cm.getNetworkCapabilities(it) }
        val linkProps = net?.let { cm.getLinkProperties(it) }
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

        val linkProxy = linkProps?.httpProxy?.let { p ->
            val host = p.host
            if (!host.isNullOrBlank()) "$host:${p.port}" else null
        }
        val sysProxy = System.getProperty("https.proxyHost")?.takeIf { it.isNotBlank() }?.let { h ->
            val port = System.getProperty("https.proxyPort").orEmpty()
            if (port.isNotBlank()) "$h:$port" else h
        } ?: System.getProperty("http.proxyHost")?.takeIf { it.isNotBlank() }

        return ProxyVpnResult(vpnActive = vpnActive, proxyDesc = linkProxy ?: sysProxy)
    }

    companion object {
        fun computeLatencyAndLoss(samplesMs: List<Long?>): Pair<Long?, Int> {
            if (samplesMs.isEmpty()) return null to 100
            val valid = samplesMs.filterNotNull()
            val lossPct = (((samplesMs.size - valid.size) * 100.0) / samplesMs.size).roundToInt()
            val avg = if (valid.isNotEmpty()) valid.average().roundToInt().toLong() else null
            return avg to lossPct
        }

        fun evaluateDownloadMbps(bytesDownloaded: Long, elapsedMs: Long): Double? {
            if (bytesDownloaded <= 0L || elapsedMs <= 0L) return null
            val bits = bytesDownloaded.toDouble() * 8.0
            val seconds = elapsedMs.toDouble() / 1000.0
            return bits / seconds / 1_000_000.0
        }

        fun isSinkholeOrLoopbackIp(ip: String): Boolean {
            val clean = ip.trim()
            return clean == "0.0.0.0" ||
                clean.startsWith("127.") ||
                clean == "::" ||
                clean == "::1"
        }
    }
}
