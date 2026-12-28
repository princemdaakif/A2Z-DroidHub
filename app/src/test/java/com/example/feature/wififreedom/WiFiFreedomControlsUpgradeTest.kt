package com.example.feature.wififreedom

import androidx.test.core.app.ApplicationProvider
import com.example.feature.wififreedom.adapters.GponGatewayAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WiFiFreedomControlsUpgradeTest {

    @Test
    fun dnsPresets_allHaveValidIpv4PrimaryAndSecondary() {
        assertTrue(WiFiFreedomPresets.dnsPresets.size >= 4)
        for (preset in WiFiFreedomPresets.dnsPresets) {
            assertTrue("Invalid primary on ${preset.id}", WiFiFreedomPresets.isValidIpv4(preset.primary))
            assertTrue("Invalid secondary on ${preset.id}", WiFiFreedomPresets.isValidIpv4(preset.secondary))
        }
        assertFalse(WiFiFreedomPresets.isValidIpv4("999.1.1.1"))
        assertFalse(WiFiFreedomPresets.isValidIpv4("1.1.1"))
        assertFalse(WiFiFreedomPresets.isValidIpv4("dns.example.com"))
    }

    @Test
    fun qosAndParentalPresetMappers_fillMatchingFormFields() {
        val qosForm = MappedGenericForm(
            formIndex = 0,
            docKey = "0.1",
            pagePath = "/qos.asp",
            fields = listOf(
                MappedFormField(name = "downRate", label = "Download Limit (kbps)", type = "text"),
                MappedFormField(name = "upRate", label = "Upload Limit (kbps)", type = "text"),
                MappedFormField(name = "ruleName", label = "Rule Name", type = "text")
            )
        )
        val mappedQos = WiFiFreedomPresets.applySpeedPresetToForm(qosForm, "10240")
        assertEquals("10240", mappedQos["downRate"])
        assertEquals("10240", mappedQos["upRate"])
        assertFalse(mappedQos.containsKey("ruleName"))

        val parentalForm = MappedGenericForm(
            formIndex = 0,
            docKey = "0.1",
            pagePath = "/parental.asp",
            fields = listOf(
                MappedFormField(name = "startTime", label = "Start Time", type = "text"),
                MappedFormField(name = "endTime", label = "End Time", type = "text"),
                MappedFormField(name = "deviceNote", label = "Description", type = "text")
            )
        )
        val mappedParental = WiFiFreedomPresets.applyParentalPresetToForm(parentalForm, "22:00")
        assertEquals("22:00", mappedParental["startTime"])
        assertEquals("22:00", mappedParental["endTime"])
        assertFalse(mappedParental.containsKey("deviceNote"))
    }

    @Test
    fun gponDomParser_extractsQosAndGuestWifiForms() {
        val json = """
            {
              "url": "http://192.168.1.254/qos.asp",
              "hasLoginForm": false,
              "hasLogoutControl": true,
              "qosForm": {
                "formIndex": 0, "docKey": "0.1", "pagePath": "/qos.asp", "actionPath": "/boafrm/formQos",
                "fields": [{"name": "maxRate", "id": "maxRate", "type": "text", "label": "Speed Limit", "formIndex": 0, "sensitive": false}]
              },
              "guestWifiForm": {
                "formIndex": 1, "docKey": "0.1", "pagePath": "/guest.asp", "actionPath": "/boafrm/formGuest",
                "fields": [{"name": "guestSsid", "id": "guestSsid", "type": "text", "label": "Guest SSID", "formIndex": 1, "sensitive": false}]
              }
            }
        """.trimIndent()
        val snap = GponGatewayAdapter.parseDomSnapshotJson(json)
        assertNotNull(snap)
        assertTrue(snap!!.isLikelyLoggedIn)
        assertEquals("maxRate", snap.qosForm?.fields?.firstOrNull()?.name)
        assertEquals("guestSsid", snap.guestWifiForm?.fields?.firstOrNull()?.name)
    }

    @Test
    fun diagnosticsBackupExport_stripsAllSensitiveValues() {
        val probe = RouterProbeResult(
            wifiConnected = true,
            securityLabel = "WPA2-PSK",
            gatewayIp = "192.168.1.254",
            localIp = "192.168.1.44"
        )
        val report = NetworkDiagnosticsReport(
            completedAtMs = 1000L,
            gatewayReachable = true,
            gatewayLatencyMs = 4L,
            dnsWorking = true,
            internetReachable = true,
            checks = listOf(
                DiagCheckItem(
                    id = "gw",
                    title = "Router reachable",
                    status = DiagStatus.PASS,
                    summary = "Ping 192.168.1.254 ok for AA:BB:CC:DD:EE:FF"
                )
            )
        )
        val page = MappedRouterPage(
            pagePath = "http://192.168.1.254/qos.asp?token=TOPSECRETTOKEN1234567890",
            fields = listOf(MappedFormField(name = "rate_limit", label = "Rate Limit SN:ONT99887766"))
        )
        val export = WiFiFreedomPresets.buildDiagnosticsAndBackupExport(
            routerLabel = "GPON Home Gateway 192.168.1.254",
            probe = probe,
            report = report,
            mappedPages = listOf(page),
            menuPaths = listOf(WebMenuDestination(label = "QoS", url = "http://192.168.1.254/qos.asp"))
        )
        assertTrue(export.contains("A2Z DroidHub Router Diagnostics & Map"))
        assertTrue(export.contains("\"/qos.asp\""))
        assertFalse(export.contains("192.168.1.254"))
        assertFalse(export.contains("192.168.1.44"))
        assertFalse(export.contains("AA:BB:CC:DD:EE:FF"))
        assertFalse(export.contains("TOPSECRETTOKEN1234567890"))
        assertFalse(export.contains("ONT99887766"))
    }

    @Test
    fun uiStateMappedControlsCount_andAutoMapToggleWorkCleanly() {
        val sampleForm = MappedGenericForm(
            formIndex = 0,
            pagePath = "/test.asp",
            fields = listOf(MappedFormField(name = "f1"))
        )
        val state = WiFiFreedomUiState(
            macFilterForm = sampleForm,
            qosForm = sampleForm,
            guestWifiForm = sampleForm
        )
        assertEquals(3, state.mappedControlsCount)

        val undo = UndoableRouterAction.RestoreDns("1.1.1.1", "1.0.0.1")
        assertEquals("Undo DNS", undo.label)

        val controller = RouterWebSessionController(
            context = ApplicationProvider.getApplicationContext(),
            isCertificateApproved = { _, _ -> false },
            onApproveCertificate = {},
            onPageLoggedIn = {},
            onLoginErrorDetected = {}
        )
        assertTrue(controller.state.value.autoMapEnabled)
        controller.setAutoMapEnabled(false)
        assertFalse(controller.state.value.autoMapEnabled)
        assertEquals("Auto-map paused", controller.state.value.lastAutoMapNote)
        controller.setAutoMapEnabled(true)
        assertTrue(controller.state.value.autoMapEnabled)
        assertEquals("Auto-map active", controller.state.value.lastAutoMapNote)
    }
}
