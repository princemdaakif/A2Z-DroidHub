package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.CertificateTrustInfo
import com.example.feature.wififreedom.MappedFilterEntry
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
        message = "DNS changes use the router web page for $displayName.",
        confirmedSupported = false
    )

    suspend fun fetchWifiSummary(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterWifiSummary? = null

    suspend fun updateWifiSettings(
        session: RouterAuthSession,
        newSsid: String,
        newKey: String?,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "Wi-Fi changes use the router web page for $displayName.",
        confirmedSupported = false
    )

    suspend fun updateGuestWifi(
        session: RouterAuthSession,
        enabled: Boolean,
        guestSsid: String,
        guestKey: String?,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "Guest Wi-Fi uses the router web page for $displayName.",
        confirmedSupported = false
    )

    suspend fun fetchBlockedMacs(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): List<MappedFilterEntry> = emptyList()

    suspend fun blockMacAddress(
        session: RouterAuthSession,
        macAddress: String,
        label: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "MAC blocking uses the router web page for $displayName.",
        confirmedSupported = false
    )

    suspend fun unblockMacAddress(
        session: RouterAuthSession,
        macAddress: String,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "MAC unblocking uses the router web page for $displayName.",
        confirmedSupported = false
    )

    suspend fun rebootRouter(
        session: RouterAuthSession,
        httpClient: OkHttpClient
    ): RouterOperationOutcome = RouterOperationOutcome(
        success = false,
        message = "Restart uses the router web page for $displayName.",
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
            return "${adapter.displayName} supports ${adapter.protocolLabel}. Confirmed controls: $features."
        }
        val certNote = if (certInfo != null && !certInfo.isTrustedBySystem && !reachableAdminUrl.isNullOrBlank() && reachableAdminUrl.startsWith("https://")) {
            " Gateway uses a self-signed HTTPS certificate."
        } else {
            ""
        }
        val adminNote = if (!reachableAdminUrl.isNullOrBlank()) {
            " Open the router web page below to view or change all router settings."
        } else {
            " No router admin web page responded on the Wi-Fi gateway."
        }
        return when (vendorId) {
            RouterVendorId.GPON_GATEWAY ->
                "${adapter.displayName} uses its web login portal inside the app.$adminNote$certNote"
            RouterVendorId.JIOFIBER, RouterVendorId.AIRTEL_XSTREAM ->
                "${adapter.displayName} uses its web admin portal inside the app.$adminNote$certNote"
            RouterVendorId.GENERIC ->
                "Web page login detected.$adminNote$certNote"
            else ->
                "${adapter.displayName} uses its web admin portal inside the app.$adminNote$certNote"
        }
    }
}
