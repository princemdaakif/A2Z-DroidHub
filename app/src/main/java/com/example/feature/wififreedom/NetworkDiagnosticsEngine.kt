package com.example.feature.wififreedom

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

/**
 * Real network diagnostics engine executing on Dispatchers.IO:
 * Gateway reachability, DNS resolution, HTTPS internet accessibility, captive portal detection,
 * multi-sample RTT latency & packet loss, bounded speed check, Proxy/VPN inspection, and filtering checks.
 */
@Singleton
class NetworkDiagnosticsEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val baseOkHttpClient: OkHttpClient
) {
    private val diagClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(3_000L, TimeUnit.MILLISECONDS)
            .readTimeout(4_000L, TimeUnit.MILLISECONDS)
            .callTimeout(5_000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    suspend fun runFullDiagnostics(probe: RouterProbeResult): NetworkDiagnosticsReport =
        withContext(Dispatchers.IO) {
            val checks = mutableListOf<DiagCheckItem>()

            // 1. Gateway reachability
            val gatewayIp = probe.gatewayIp
            val gwPort = if (!probe.reachableHttpsUrl.isNullOrBlank()) 443 else 80
            val gwLatency = if (!gatewayIp.isNullOrBlank()) {
                measureTcpConnectMs(gatewayIp, gwPort, 2000)
                    ?: measureTcpConnectMs(gatewayIp, if (gwPort == 443) 80 else 443, 2000)
            } else {
                null
            }
            val gwReachable = gwLatency != null
            checks += DiagCheckItem(
                id = "gateway",
                title = "Gateway Reachability",
                status = if (gwReachable) DiagStatus.PASS else DiagStatus.FAIL,
                summary = if (gwReachable) "$gatewayIp responded in ${gwLatency}ms" else "Gateway unreachable or no Wi-Fi IP",
                detail = if (probe.dnsServers.isNotEmpty()) "Active DNS: ${probe.dnsServers.joinToString(", ")}" else ""
            )

            currentCoroutineContext().ensureActive()

            // 2. DNS Resolution test
            val dnsResult = testDnsResolution()
            checks += DiagCheckItem(
                id = "dns",
                title = "DNS Resolution",
                status = when {
                    dnsResult.sinkholeDetected -> DiagStatus.WARN
                    dnsResult.success -> DiagStatus.PASS
                    else -> DiagStatus.FAIL
                },
                summary = dnsResult.summary,
                detail = dnsResult.detail
            )

            currentCoroutineContext().ensureActive()

            // 3. Internet & Captive Portal check
            val internetCheck = checkInternetAndCaptivePortal()
            checks += DiagCheckItem(
                id = "internet",
                title = "Internet & Website Access",
                status = if (internetCheck.internetReachable) DiagStatus.PASS else DiagStatus.FAIL,
                summary = internetCheck.internetSummary,
                detail = internetCheck.internetDetail
            )
            checks += DiagCheckItem(
                id = "captive",
                title = "Captive Portal Check",
                status = if (internetCheck.captiveDetected) DiagStatus.WARN else DiagStatus.PASS,
                summary = if (internetCheck.captiveDetected) {
                    "Wi-Fi sign-in / captive portal detected"
                } else {
                    "No captive portal redirect"
                }
            )

            currentCoroutineContext().ensureActive()

            // 4. Latency & Packet Loss estimation (5 probes)
            val samples = mutableListOf<Long?>()
            val targetHost = if (internetCheck.internetReachable) "1.1.1.1" else (gatewayIp ?: "1.1.1.1")
            val targetPort = if (internetCheck.internetReachable) 443 else gwPort
            repeat(5) {
                currentCoroutineContext().ensureActive()
                samples += measureTcpConnectMs(targetHost, targetPort, 1800)
            }
            val (avgRtt, lossPct) = computeLatencyAndLoss(samples)
            checks += DiagCheckItem(
                id = "latency",
                title = "Latency & Packet Loss",
                status = when {
                    avgRtt == null || lossPct >= 40 -> DiagStatus.FAIL
                    lossPct > 0 || avgRtt > 180 -> DiagStatus.WARN
                    else -> DiagStatus.PASS
                },
                summary = if (avgRtt != null) "${avgRtt}ms avg • $lossPct% loss (5 probes)" else "100% packet loss",
                detail = "Target: $targetHost:$targetPort"
            )

            currentCoroutineContext().ensureActive()

            // 5. Lightweight Download Speed Check
            val speedMbps = if (internetCheck.internetReachable) {
                runLightweightDownloadCheck()
            } else {
                null
            }
            checks += DiagCheckItem(
                id = "speed",
                title = "Lightweight Download Test",
                status = when {
                    speedMbps == null -> DiagStatus.INFO
                    speedMbps < 1.5 -> DiagStatus.WARN
                    else -> DiagStatus.PASS
                },
                summary = if (speedMbps != null) {
                    "${"%.1f".format(speedMbps)} Mbps (1.5 MB sample)"
                } else {
                    "Skipped or timed out (offline / blocked)"
                }
            )

            // 6. Proxy & VPN Inspection
            val proxyVpn = inspectProxyAndVpn()
            checks += DiagCheckItem(
                id = "proxy_vpn",
                title = "Proxy & VPN Inspection",
                status = if (proxyVpn.proxyDesc != null || proxyVpn.vpnActive) DiagStatus.INFO else DiagStatus.PASS,
                summary = buildString {
                    append(if (proxyVpn.vpnActive) "VPN active" else "No VPN")
                    append(" • ")
                    append(proxyVpn.proxyDesc ?: "No HTTP proxy")
                },
                detail = if (proxyVpn.vpnActive) "Active VPNs can intercept local LAN routing to your router." else ""
            )

            // 7. Filtering / Throttling indicator
            val filtering = dnsResult.sinkholeDetected ||
                internetCheck.captiveDetected ||
                (gwReachable && !internetCheck.internetReachable) ||
                lossPct >= 20
            checks += DiagCheckItem(
                id = "filtering",
                title = "Filtering & Throttling Indicators",
                status = if (filtering) DiagStatus.WARN else DiagStatus.PASS,
                summary = when {
                    dnsResult.sinkholeDetected -> "Possible DNS filtering / sinkhole IP returned"
                    internetCheck.captiveDetected -> "Network requires hotspot login or policy acceptance"
                    gwReachable && !internetCheck.internetReachable -> "LAN works, WAN blocked (check ISP, firewall, or parental lock)"
                    lossPct >= 20 -> "Elevated packet loss detected (${lossPct}%)"
                    else -> "No obvious DNS sinkhole or portal block detected"
                }
            )

            val summaryLine = when {
                !gwReachable -> "Cannot reach gateway. Verify Wi-Fi connection."
                internetCheck.captiveDetected -> "Captive portal sign-in required for internet."
                !dnsResult.success -> "Gateway OK, DNS resolution failing."
                !internetCheck.internetReachable -> "Local gateway OK, internet unreachable."
                else -> "Internet healthy (${avgRtt ?: "--"}ms RTT${speedMbps?.let { ", ${"%.1f".format(it)} Mbps" }.orEmpty()})."
            }

            NetworkDiagnosticsReport(
                completedAtMs = System.currentTimeMillis(),
                checks = checks,
                gatewayReachable = gwReachable,
                gatewayLatencyMs = gwLatency,
                averageLatencyMs = avgRtt,
                packetLossPct = lossPct,
                downloadMbps = speedMbps,
                dnsWorking = dnsResult.success,
                internetReachable = internetCheck.internetReachable,
                captivePortalDetected = internetCheck.captiveDetected,
                proxyConfigured = proxyVpn.proxyDesc,
                vpnActive = proxyVpn.vpnActive,
                filteringSuspected = filtering,
                summaryLine = summaryLine
            )
        }

    private fun measureTcpConnectMs(host: String, port: Int, timeoutMs: Int): Long? = runCatching {
        val start = System.nanoTime()
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        }
        ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()

    private data class DnsTestResult(
        val success: Boolean,
        val sinkholeDetected: Boolean,
        val summary: String,
        val detail: String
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
                summary = if (sinkhole) {
                    "DNS returned sinkhole address (${ips.firstOrNull()})"
                } else {
                    "Resolved example.com in ${elapsedMs}ms"
                },
                detail = ips.take(2).joinToString(", ")
            )
        }.getOrElse { err ->
            DnsTestResult(
                success = false,
                sinkholeDetected = false,
                summary = "DNS lookup failed (${err.javaClass.simpleName})",
                detail = ""
            )
        }
    }

    private data class InternetCheckResult(
        val internetReachable: Boolean,
        val captiveDetected: Boolean,
        val internetSummary: String,
        val internetDetail: String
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
            diagClient.newCall(req).execute().use { resp ->
                resp.code to resp.header("Location").orEmpty()
            }
        }.getOrNull()

        if (probeResult == null) {
            val http204 = runCatching {
                val req = Request.Builder().url("http://connectivitycheck.gstatic.com/generate_204").get().build()
                diagClient.newCall(req).execute().use { it.code to it.header("Location").orEmpty() }
            }.getOrNull()

            if (http204 != null && http204.first in 300..399) {
                return InternetCheckResult(
                    internetReachable = false,
                    captiveDetected = true,
                    internetSummary = "HTTP captive redirect (${http204.first})",
                    internetDetail = http204.second
                )
            }
            return InternetCheckResult(
                internetReachable = false,
                captiveDetected = systemCaptive,
                internetSummary = "HTTPS internet probe unreachable",
                internetDetail = ""
            )
        }

        val (code, location) = probeResult
        val portalRedirect = systemCaptive || (code in 300..399)
        val ok = code == 204 || code in 200..299
        return InternetCheckResult(
            internetReachable = ok && !portalRedirect,
            captiveDetected = portalRedirect,
            internetSummary = if (ok) "HTTPS internet verified (HTTP $code)" else "Unexpected response HTTP $code",
            internetDetail = location
        )
    }

    private suspend fun runLightweightDownloadCheck(): Double? = runCatching {
        val speedClient = diagClient.newBuilder()
            .readTimeout(4_500L, TimeUnit.MILLISECONDS)
            .callTimeout(5_500L, TimeUnit.MILLISECONDS)
            .build()
        val req = Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=1500000")
            .header("User-Agent", "A2Z-DroidHub-Diag/1.0")
            .get()
            .build()
        val startNs = System.nanoTime()
        var totalBytes = 0L
        speedClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@runCatching null
            val stream = resp.body?.byteStream() ?: return@runCatching null
            val buf = ByteArray(16_384)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = stream.read(buf)
                if (read <= 0) break
                totalBytes += read
                if (totalBytes >= 1_500_000L) break
            }
        }
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        evaluateDownloadMbps(totalBytes, elapsedMs)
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

        return ProxyVpnResult(
            vpnActive = vpnActive,
            proxyDesc = linkProxy ?: sysProxy
        )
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
