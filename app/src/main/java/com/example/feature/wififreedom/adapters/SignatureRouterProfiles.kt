package com.example.feature.wififreedom.adapters

import com.example.feature.wififreedom.RouterAuthSession
import com.example.feature.wififreedom.RouterCapabilities
import com.example.feature.wififreedom.RouterProbeResult
import com.example.feature.wififreedom.RouterVendorId
import okhttp3.OkHttpClient

/**
 * Clean signature-based router compatibility profiles for proprietary, ISP, and community routers
 * that expose web portals without a standardized open headless JSON/REST API.
 *
 * Strictly obeys the Honesty Rule: headless control flags remain false unless an open protocol
 * (OpenWrt uBUS or MikroTik REST) responds and verifies permissions.
 */
class SignatureRouterProfileAdapter(
    override val vendorId: RouterVendorId,
    private val signatures: List<String>,
    private val headerHints: List<String> = emptyList(),
    override val protocolLabel: String = "Proprietary Web Portal (Read-Only)",
    private val baseScore: Int = 70
) : RouterAdapter {

    override val displayName: String = vendorId.displayName
    override val isProtocolInteractive: Boolean = false

    override fun detectConfidence(probe: RouterProbeResult): Int {
        if (vendorId == RouterVendorId.GENERIC) return 10
        val text = RouterCompatibilityEngine.combineProbeText(probe)
        val headersOnly = "${probe.serverHeader} ${probe.wwwAuthenticateHeader} ${probe.upnpManufacturer.orEmpty()}".lowercase()
        var score = 0
        for (sig in signatures) {
            if (text.contains(sig)) {
                score = maxOf(score, baseScore)
            }
        }
        for (hdr in headerHints) {
            if (headersOnly.contains(hdr)) {
                score = maxOf(score, baseScore + 15)
            }
        }
        return score
    }

    override fun advertisedCapabilities(probe: RouterProbeResult): RouterCapabilities =
        RouterCapabilities() // Read-only until an interactive open API verifies capabilities

    override suspend fun authenticateAndProbeCapabilities(
        gatewayUrl: String,
        username: String,
        password: String,
        trustedSha256: String?,
        httpClientFactory: (String?) -> OkHttpClient
    ): RouterAuthSession {
        return RouterAuthSession(
            isAuthenticated = false,
            gatewayUrl = gatewayUrl,
            vendorId = vendorId,
            protocolUsed = protocolLabel,
            confirmedCapabilities = RouterCapabilities(),
            statusMessage = "$displayName does not expose a verified open headless API.",
            readOnlyReason = "Use 'Open Router Admin Page' to sign in directly via your router's official HTTPS/HTTP portal. Credentials were not sent blindly."
        )
    }
}

object SignatureRouterProfiles {

    fun allSignatureAdapters(): List<RouterAdapter> = listOf(
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.JIOFIBER,
            signatures = listOf("jiofiber", "jiohome", "jco4032", "jcow404", "jiorouter", "reliance jio"),
            headerHints = listOf("jiofiber"),
            protocolLabel = "ISP Locked Portal (Read-Only)",
            baseScore = 88
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.AIRTEL_XSTREAM,
            signatures = listOf("airtel", "xstream fiber", "airtel xstream", "sercomm", "nokia g-2425"),
            headerHints = listOf("airtel"),
            protocolLabel = "ISP Locked Portal (Read-Only)",
            baseScore = 86
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.TP_LINK,
            signatures = listOf("tp-link", "tplink", "archer", "deco", "tl-wr", "tp-link_"),
            headerHints = listOf("tp-link", "tplink"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.MERCUSYS,
            signatures = listOf("mercusys", "mw305", "mr50g", "halo"),
            headerHints = listOf("mercusys"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.D_LINK,
            signatures = listOf("d-link", "dlink", "dir-", "dap-", "dwr-"),
            headerHints = listOf("d-link", "dlink"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.TENDA,
            signatures = listOf("tenda", "ac10", "ac11", "f3", "rx3"),
            headerHints = listOf("tenda"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.NETGEAR,
            signatures = listOf("netgear", "nighthawk", "orbi", "genie"),
            headerHints = listOf("netgear"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.ASUS,
            signatures = listOf("asuswrt", "asus router", "rt-ax", "rt-ac", "zenwifi", "asustek"),
            headerHints = listOf("asus", "httpd/2.0"),
            baseScore = 82
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.HUAWEI,
            signatures = listOf("huawei", "hilink", "echolife", "hg8", "ax3"),
            headerHints = listOf("huawei"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.ZTE,
            signatures = listOf("zte", "zxhn", "f660", "f670", "mc801"),
            headerHints = listOf("zte"),
            baseScore = 79
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.NOKIA,
            signatures = listOf("nokia", "alcatel-lucent", "beacon", "g-140w", "g-2425"),
            headerHints = listOf("nokia"),
            baseScore = 79
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.UBIQUITI,
            signatures = listOf("ubiquiti", "unifi", "edgeos", "edgemax", "airos", "amplifi"),
            headerHints = listOf("ubnt", "ubiquiti", "unifi"),
            baseScore = 84
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.LINKSYS,
            signatures = listOf("linksys", "velop", "smart wi-fi", "wrt"),
            headerHints = listOf("linksys"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.XIAOMI,
            signatures = listOf("xiaomi", "miwifi", "mi router", "redmi router"),
            headerHints = listOf("xiaomi", "miwifi"),
            baseScore = 80
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.DD_WRT,
            signatures = listOf("dd-wrt", "ddwrt"),
            headerHints = listOf("dd-wrt"),
            baseScore = 85
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.FRESHTOMATO,
            signatures = listOf("freshtomato", "tomato"),
            headerHints = listOf("tomato"),
            baseScore = 84
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.PFSENSE,
            signatures = listOf("pfsense", "netgate"),
            headerHints = listOf("pfsense"),
            baseScore = 86
        ),
        SignatureRouterProfileAdapter(
            vendorId = RouterVendorId.GENERIC,
            signatures = emptyList(),
            protocolLabel = "Generic Web Gateway (Read-Only)",
            baseScore = 10
        )
    )
}
