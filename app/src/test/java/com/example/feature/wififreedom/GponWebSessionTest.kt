package com.example.feature.wififreedom

import com.example.feature.wififreedom.adapters.GponGatewayAdapter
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GponWebSessionTest {

    private val allAdapters = buildList {
        add(OpenWrtLuciAdapter())
        add(MikroTikRestAdapter())
        add(GponGatewayAdapter())
        add(UpnpIgdAdapter())
        addAll(SignatureRouterProfiles.allSignatureAdapters())
    }

    @Test
    fun noAdapterContainsLegacyHeadlessApiBlockText() {
        val probe = RouterProbeResult(gatewayIp = "192.168.0.1", reachableHttpUrl = "http://192.168.0.1")
        for (adapter in allAdapters) {
            val report = RouterCompatibilityEngine.buildCompatibilityReport(
                vendorId = adapter.vendorId,
                adapter = adapter,
                capabilities = RouterCapabilities(),
                reachableAdminUrl = "http://192.168.0.1",
                certInfo = null
            )
            assertFalse(
                "Legacy headless API block found on ${adapter.displayName}",
                report.contains("headless API", ignoreCase = true)
            )
        }
        assertEquals("http://192.168.0.1", probe.reachableHttpUrl)
    }

    @Test
    fun gponGatewayAdapter_matches1921681254AndLoginCgi() {
        val gponProbe = RouterProbeResult(
            gatewayIp = "192.168.1.254",
            pageTitle = "GPON Home Gateway",
            reachableHttpUrl = "http://192.168.1.254/login.cgi",
            preferredAdminUrl = "http://192.168.1.254/login.cgi"
        )
        val matched = RouterCompatibilityEngine.matchBestAdapter(gponProbe, allAdapters)
        assertEquals(RouterVendorId.GPON_GATEWAY, matched.vendorId)
        assertTrue(matched.isProtocolInteractive)
    }

    @Test
    fun gponDomSnapshotParser_extractsRealMenuStatusDevicesWifiAndLoginState() {
        val loginJson = """
            {
              "url": "http://192.168.1.254/login.cgi",
              "hasLoginForm": true,
              "hasLoginError": false,
              "hasLogoutControl": false,
              "menuLinks": [],
              "statusRows": [],
              "deviceRows": [],
              "rebootFound": false
            }
        """.trimIndent()
        val loginSnap = GponGatewayAdapter.parseDomSnapshotJson(loginJson)
        assertNotNull(loginSnap)
        assertTrue(loginSnap!!.hasLoginForm)
        assertFalse(loginSnap.isLikelyLoggedIn)

        val loggedInJson = """
            {
              "url": "http://192.168.1.254/main.html",
              "hasLoginForm": false,
              "hasLoginError": false,
              "hasLogoutControl": true,
              "menuLinks": [
                {"label": "Status", "url": "http://192.168.1.254/status.asp", "docKey": "0.0", "domId": "a2z_m_1"},
                {"label": "WLAN Settings", "url": "http://192.168.1.254/wlan.asp", "docKey": "0.0", "domId": "a2z_m_2"},
                {"label": "Reboot", "url": "http://192.168.1.254/reboot.asp", "docKey": "0.0", "domId": "a2z_m_3"}
              ],
              "statusRows": [
                {"label": "PON Status", "value": "O5 Operational"},
                {"label": "WAN IP", "value": "100.64.12.9"}
              ],
              "deviceRows": [
                ["Pixel-8", "192.168.1.44", "AA:BB:CC:DD:EE:FF", "WLAN"],
                ["LivingRoom-TV", "192.168.1.50", "11:22:33:44:55:66", "LAN1"]
              ],
              "wifiForm": {
                "formIndex": 0,
                "docKey": "0.1",
                "ssidField": "ssid",
                "ssidValue": "HomeFiber_5G",
                "passwordField": "pskValue",
                "securityValue": "WPA2-PSK",
                "channelValue": "36"
              },
              "rebootFound": true,
              "rebootDocKey": "0.1",
              "rebootSelector": "a2z_rb_1"
            }
        """.trimIndent()
        val snap = GponGatewayAdapter.parseDomSnapshotJson(loggedInJson)
        assertNotNull(snap)
        assertTrue(snap!!.isLikelyLoggedIn)
        assertEquals(3, snap.menuLinks.size)
        assertEquals(RouterSettingType.WIFI_NAME_PASSWORD, snap.menuLinks[1].settingType)
        assertEquals(RouterSettingType.RESTART_ROUTER, snap.menuLinks[2].settingType)
        assertEquals(2, snap.statusEntries.size)
        assertEquals("O5 Operational", snap.statusEntries[0].value)
        assertEquals(2, snap.connectedClients.size)
        assertEquals("AA:BB:CC:DD:EE:FF", snap.connectedClients[0].macAddress)
        assertEquals("192.168.1.44", snap.connectedClients[0].ipAddress)
        assertEquals("HomeFiber_5G", snap.wifiSummary?.ssid)
        assertEquals("ssid", snap.wifiSummary?.ssidFieldName)
        assertTrue(snap.rebootControlFound)
    }

    @Test
    fun webSessionController_scopesHttpToPrivateRouterIpsAndChecksHostBeforeFill() {
        assertTrue(RouterWebSessionController.isAllowedRouterUrl("http://192.168.1.254/login.cgi", "192.168.1.254"))
        assertTrue(RouterWebSessionController.isAllowedRouterUrl("https://192.168.1.1/", "192.168.1.1"))
        assertFalse(RouterWebSessionController.isAllowedRouterUrl("http://example.com/login.cgi", "192.168.1.254"))
        assertFalse(RouterWebSessionController.isAllowedRouterUrl("https://google.com", "192.168.1.254"))
        assertFalse(RouterWebSessionController.isAllowedRouterUrl("http://8.8.8.8/", "8.8.8.8"))

        assertTrue(RouterWebSessionController.isHostAuthorizedForCredentialFill("http://192.168.1.254/login.cgi", "192.168.1.254"))
        assertFalse(RouterWebSessionController.isHostAuthorizedForCredentialFill("http://192.168.1.1/login.cgi", "192.168.1.254"))
        assertFalse(RouterWebSessionController.isHostAuthorizedForCredentialFill("https://evil.com/login", "192.168.1.254"))

        assertNull(RouterWebSessionController.buildCredentialFillScript("example.com", "user", "pass"))
        val js = RouterWebSessionController.buildCredentialFillScript("192.168.1.254", "telecomadmin", "s3cr3t")
        assertNotNull(js)
        assertTrue(js!!.contains("192.168.1.254"))

        val wifiJs = RouterWebSessionController.buildApplyWifiFormScript(
            expectedHost = "192.168.1.254",
            formIndex = 0,
            docKey = "0.1",
            ssidField = "wl[0].ssid",
            passwordField = "wl[0].psk",
            newSsid = "Home_WiFi",
            newPassword = null
        )
        assertNotNull(wifiJs)
        assertTrue(wifiJs!!.contains("doc.getElementById(nameOrId)"))
        assertFalse(wifiJs.contains(", #' + nameOrId"))
    }
}
