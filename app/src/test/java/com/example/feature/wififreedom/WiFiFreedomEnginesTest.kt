package com.example.feature.wififreedom

import com.example.feature.dashboard.ToolRegistry
import com.example.feature.dashboard.ToolTier
import com.example.feature.tools.ToolCategory
import com.example.feature.wififreedom.adapters.MikroTikRestAdapter
import com.example.feature.wififreedom.adapters.OpenWrtLuciAdapter
import com.example.feature.wififreedom.adapters.RouterCompatibilityEngine
import com.example.feature.wififreedom.adapters.SignatureRouterProfiles
import com.example.feature.wififreedom.adapters.UpnpIgdAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WiFiFreedomEnginesTest {

    private val allAdapters = buildList {
        add(OpenWrtLuciAdapter())
        add(MikroTikRestAdapter())
        add(UpnpIgdAdapter())
        addAll(SignatureRouterProfiles.allSignatureAdapters())
    }

    @Test
    fun registryEntry_isRegisteredCorrectlyUnderNetworkPrivacyFreeTier() {
        val entry = ToolRegistry.findById("wifi_freedom")
        assertNotNull(entry)
        assertEquals("Universal WiFi Freedom", entry?.name)
        assertEquals("Universal Router Control & Network Diagnostics", entry?.description)
        assertEquals(ToolCategory.NETWORK_PRIVACY, entry?.category)
        assertEquals(ToolTier.FREE, entry?.tier)
    }

    @Test
    fun routerCapabilities_defaultsToAllDisabledAndFormatsConfirmedFeatures() {
        val empty = RouterCapabilities()
        assertFalse(empty.hasAnyControl())
        assertTrue(empty.confirmedFeatures().isEmpty())

        val verified = RouterCapabilities(
            connectedDevices = true,
            dnsSettings = true,
            wifiSettings = true,
            reboot = true
        )
        assertTrue(verified.hasAnyControl())
        assertEquals(
            listOf("Connected Devices", "DNS", "Wi-Fi name and password", "Restart router"),
            verified.confirmedFeatures()
        )
    }

    @Test
    fun routerCompatibilityEngine_extractsHtmlTitleAndMatchesVendorsAccurately() {
        val title = RouterCompatibilityEngine.extractHtmlTitle(
            "<html><head><title>  OpenWrt - LuCI  Login </title></head><body>/cgi-bin/luci</body></html>"
        )
        assertEquals("OpenWrt - LuCI Login", title)

        val openWrtProbe = RouterProbeResult(
            gatewayIp = "192.168.1.1",
            serverHeader = "uhttpd",
            pageTitle = title,
            htmlSnippet = "<form action=\"/cgi-bin/luci\">"
        )
        val matchedOpenWrt = RouterCompatibilityEngine.matchBestAdapter(openWrtProbe, allAdapters)
        assertEquals(RouterVendorId.OPENWRT, matchedOpenWrt.vendorId)
        assertTrue(matchedOpenWrt.isProtocolInteractive)

        val mikrotikProbe = RouterProbeResult(
            gatewayIp = "192.168.88.1",
            pageTitle = "RouterOS router configuration page",
            htmlSnippet = "MikroTik WebFig Login"
        )
        val matchedMikrotik = RouterCompatibilityEngine.matchBestAdapter(mikrotikProbe, allAdapters)
        assertEquals(RouterVendorId.MIKROTIK, matchedMikrotik.vendorId)
        assertTrue(matchedMikrotik.isProtocolInteractive)

        val jioProbe = RouterProbeResult(
            gatewayIp = "192.168.29.1",
            pageTitle = "JioFiber Home Gateway",
            reachableHttpUrl = "http://192.168.29.1"
        )
        val matchedJio = RouterCompatibilityEngine.matchBestAdapter(jioProbe, allAdapters)
        assertEquals(RouterVendorId.JIOFIBER, matchedJio.vendorId)
        assertFalse(matchedJio.isProtocolInteractive)
        assertFalse(matchedJio.advertisedCapabilities(jioProbe).hasAnyControl())

        val genericProbe = RouterProbeResult(
            gatewayIp = "192.168.0.1",
            pageTitle = "Router Status",
            reachableHttpUrl = "http://192.168.0.1"
        )
        val matchedGeneric = RouterCompatibilityEngine.matchBestAdapter(genericProbe, allAdapters)
        assertEquals(RouterVendorId.GENERIC, matchedGeneric.vendorId)
    }

    @Test
    fun routerCompatibilityEngine_buildsHonestCompatibilityReportAndHidesCertWhenHttpsUnreachable() {
        val jioAdapter = allAdapters.first { it.vendorId == RouterVendorId.JIOFIBER }
        val fakeUnreachableCert = CertificateTrustInfo(
            host = "192.168.29.1",
            port = 443,
            sha256Fingerprint = "AA:BB",
            subject = "CN=router",
            issuer = "CN=router",
            validFrom = "",
            validUntil = "",
            isTrustedBySystem = false
        )
        val httpOnlyReport = RouterCompatibilityEngine.buildCompatibilityReport(
            vendorId = RouterVendorId.JIOFIBER,
            adapter = jioAdapter,
            capabilities = RouterCapabilities(),
            reachableAdminUrl = "http://192.168.29.1",
            certInfo = fakeUnreachableCert
        )
        assertTrue(httpOnlyReport.contains("web admin portal inside the app"))
        assertFalse(httpOnlyReport.contains("self-signed"))

        val openWrtAdapter = allAdapters.first { it.vendorId == RouterVendorId.OPENWRT }
        val verifiedCaps = RouterCapabilities(connectedDevices = true, dnsSettings = true)
        val interactiveReport = RouterCompatibilityEngine.buildCompatibilityReport(
            vendorId = RouterVendorId.OPENWRT,
            adapter = openWrtAdapter,
            capabilities = verifiedCaps,
            reachableAdminUrl = "https://192.168.1.1",
            certInfo = null
        )
        assertTrue(interactiveReport.contains("Connected Devices"))
        assertTrue(interactiveReport.contains("DNS"))
    }

    @Test
    fun upnpXmlParser_extractsHardwareMetadataCleanly() {
        val sampleXml = """
            <root><device>
              <friendlyName>TP-Link Archer AX55</friendlyName>
              <manufacturer>TP-Link</manufacturer>
              <modelName>Archer AX55</modelName>
              <modelNumber>1.0</modelNumber>
            </device></root>
        """.trimIndent()
        val parsed = UpnpIgdAdapter.parseUpnpXml("http://192.168.0.1:1900/igd.xml", sampleXml)
        assertNotNull(parsed)
        assertEquals("TP-Link Archer AX55", parsed?.friendlyName)
        assertEquals("TP-Link", parsed?.manufacturer)
        assertEquals("Archer AX55", parsed?.modelName)
    }

    @Test
    fun networkDiagnosticsEngine_parsesLatencyLossDownloadSpeedAndSinkholes() {
        val (avg1, loss1) = NetworkDiagnosticsEngine.computeLatencyAndLoss(listOf(10L, 20L, null, 30L, 20L))
        assertEquals(20L, avg1)
        assertEquals(20, loss1)

        val (avgAllLost, lossAll) = NetworkDiagnosticsEngine.computeLatencyAndLoss(listOf(null, null, null))
        assertNull(avgAllLost)
        assertEquals(100, lossAll)

        val mbps = NetworkDiagnosticsEngine.evaluateDownloadMbps(bytesDownloaded = 1_500_000L, elapsedMs = 1_000L)
        assertNotNull(mbps)
        assertEquals(12.0, mbps!!, 0.01)
        assertNull(NetworkDiagnosticsEngine.evaluateDownloadMbps(0L, 1_000L))
        assertNull(NetworkDiagnosticsEngine.evaluateDownloadMbps(1_000L, 0L))

        assertTrue(NetworkDiagnosticsEngine.isSinkholeOrLoopbackIp("0.0.0.0"))
        assertTrue(NetworkDiagnosticsEngine.isSinkholeOrLoopbackIp("127.0.0.1"))
        assertTrue(NetworkDiagnosticsEngine.isSinkholeOrLoopbackIp("::1"))
        assertFalse(NetworkDiagnosticsEngine.isSinkholeOrLoopbackIp("93.184.216.34"))
    }

    @Test
    fun routerDiscoveryEngine_validatesLocalGatewayScopeAndDeviceLabels() {
        assertEquals("192.168.1.1", RouterDiscoveryEngine.sanitizeGatewayHost("https://192.168.1.1:8443/cgi-bin/luci"))
        assertTrue(RouterDiscoveryEngine.isAllowedLocalGatewayHost("192.168.1.1"))
        assertTrue(RouterDiscoveryEngine.isAllowedLocalGatewayHost("10.0.0.1"))
        assertTrue(RouterDiscoveryEngine.isAllowedLocalGatewayHost("172.16.0.1"))
        assertTrue(RouterDiscoveryEngine.isAllowedLocalGatewayHost("100.64.0.1"))
        assertTrue(RouterDiscoveryEngine.isAllowedLocalGatewayHost("openwrt.local"))
        assertFalse(RouterDiscoveryEngine.isAllowedLocalGatewayHost("8.8.8.8"))
        assertFalse(RouterDiscoveryEngine.isAllowedLocalGatewayHost("example.com"))

        assertEquals("Smart TV / Cast" to "T", RouterDiscoveryEngine.classifyDeviceNameAndBadge(null, 8008))
        assertEquals("Laptop" to "L", RouterDiscoveryEngine.classifyDeviceNameAndBadge("Laptop", null))
        assertEquals("Unknown device" to "?", RouterDiscoveryEngine.classifyDeviceNameAndBadge(null, null))
    }
}
