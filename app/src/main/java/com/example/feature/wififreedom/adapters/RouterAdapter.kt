package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.CertificateTrustInfo
import com.example.feature.wififreedom.RouterAuthSession
import com.example.feature.wififreedom.RouterCapabilities
import com.example.feature.wififreedom.RouterDeviceClient
import com.example.feature.wififreedom.RouterDnsConfig
import com.example.feature.wififreedom.RouterOperationOutcome
import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterVendorId
import com.example.feature.wififreedom.RouterWifiSummary
import okhttp3.OkHttpClient

/**
 * Contract for every router protocol / signature adapter in Universal WiFi Freedom.
 * Adapters must NEVER fake success or report unverified capabilities as enabled.
 */
interface RouterAdapter {
    val vendorId: RouterVendorId
    val displayName: String
    val protocolLabel: String
    val isProtocolInteractive: Boolean

    fun detectConfidence(probe: RouterProbeResult): Int

    fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities

    suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession

    suspend fun fetchConnectedDevices(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): List<RouterDeviceClient> = emptyList()

    suspend fun fetchDnsConfig(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterDnsConfig? = null

    suspend fun updateDnsConfig(
        session: RouterAuthSession,
        primaryDns: String,
        secondaryDns: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "DNS changes are not verified for $displayName via headless API.",
        confirmedSupported = false
    )

    suspend fun fetchWifiSummary(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterWifiSummary? = null

    suspend fun rebootRouter(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "Remote reboot is not verified for $displayName via headless API.",
        confirmedSupported = false
    )
}

/**
 * Pure JVM compatibility & signature matching engine (zero Android Context required).
 */
object RouterCompatibilityEngine {

    private val titleRegex = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    fun extractHtmlTitle(html: String): String {
        val raw = titleRegex.find(html)?.groupValues?.getOrNull(1).orEmpty()
        return raw.replace(Regex("\\s+"), " ").trim().take(90)
    }

    fun combineProbeText(probe: RouterProbeResult): String = buildString {
        append(probe.serverHeader).append(' ')
        append(probe.wwwAuthenticateHeader).append(' ')
        append(probe.pageTitle).append(' ')
        append(probe.htmlSnippet).append(' ')
        append(probe.upnpFriendlyName.orEmpty()).append(' ')
        append(probe.upnpManufacturer.orEmpty()).append(' ')
        append(probe.upnpModelName.orEmpty())
    }.lowercase()

    fun matchBestAdapter(
        probe: RouterProbeResult,
        adapters: List<RouterAdapter>
    ): RouterAdapter {
        return adapters
            .map { adapter -> adapter to adapter.detectConfidence(probe) }
            .maxWithOrNull(
                compareBy<Pair<RouterAdapter, Int>> { it.second }
                    .thenBy { if (it.first.isProtocolInteractive) 1 else 0 }
            )
            ?.takeIf { it.second > 0 }
            ?.first
            ?: adapters.last { it.vendorId == RouterVendorId.GENERIC }
    }

    fun buildCompatibilityReport(
        vendorId: RouterVendorId,
        adapter: RouterAdapter,
        capabilities: RouterCapabilities,
        reachableAdminUrl: String?,
        certInfo: CertificateTrustInfo?
    ): String {
        if (adapter.isProtocolInteractive && capabilities.hasAnyControl()) {
            val features = capabilities.confirmedFeatures().joinToString(", ")
            return "${adapter.displayName} supports ${adapter.protocolLabel}. Confirmed capabilities: $features."
        }
        val certNote = if (certInfo != null && !certInfo.isTrustedBySystem) {
            " Gateway uses a self-signed HTTPS certificate (SHA-256 verification required before API calls)."
        } else {
            ""
        }
        val adminNote = if (!reachableAdminUrl.isNullOrBlank()) {
            " Use 'Open Router Admin Page' to manage settings in your browser."
        } else {
            " No HTTP/HTTPS admin interface responded on the gateway."
        }
        return when (vendorId) {
            RouterVendorId.JIOFIBER, RouterVendorId.AIRTEL_XSTREAM ->
                "${adapter.displayName} is an ISP-managed gateway without an open local control API. Read-only detection & phone diagnostics work normally.$adminNote$certNote"
            RouterVendorId.GENERIC ->
                "Generic or proprietary router firmware detected. Only verified network diagnostics and web admin portal launch are available unless OpenWrt uBUS or MikroTik REST is enabled.$adminNote$certNote"
            else ->
                "${adapter.displayName} detected via HTTP/UPnP signature. Proprietary web portals differ by firmware version, so headless router edits stay locked to prevent misconfiguration.$adminNote$certNote"
        }
    }
}
