package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.display.DisplayRefreshInfo
import com.example.feature.home.BatteryStats
import com.example.feature.home.CpuGpuStats
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.DeviceInfoCategory
import com.example.feature.home.DeviceInfoCategoryReport
import com.example.feature.home.DeviceInfoRow
import com.example.feature.home.DeviceSpecStats
import com.example.feature.home.ExportDeviceReportBottomSheet
import com.example.feature.home.InfoSource
import com.example.feature.home.NetworkStats
import com.example.feature.home.RamStats
import com.example.feature.home.SensorItem
import com.example.feature.home.StorageStats
import com.example.feature.tools.DeviceExportHelper
import com.example.feature.tools.network.DEFAULT_DIAGNOSTIC_PORTS
import com.example.feature.tools.network.QrGeneratorMode
import com.example.feature.tools.network.QrGeneratorScreen
import com.example.feature.tools.network.buildWifiQrPayload
import com.example.feature.tools.network.commonPortLabel
import com.example.feature.tools.network.computeLatencyStats
import com.example.feature.tools.network.escapeWifiQrValue
import com.example.feature.tools.network.generateQrBitmapWithHints
import com.example.feature.tools.network.isLikelyValidUrl
import com.example.feature.tools.network.normalizeQrUrl
import com.example.feature.tools.network.parseValidPort
import com.example.feature.tools.network.sanitizeDiagnosticHost
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportNetworkQrUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleSnapshot(): DeviceDashboardSnapshot = DeviceDashboardSnapshot(
        battery = BatteryStats(
            percentage = 84,
            statusText = "Discharging",
            plugTypeText = "Battery",
            temperatureC = 32.5f,
            voltageMv = 4150,
            currentMa = -320,
            powerWatts = 1.33f,
            healthText = "Good",
            technology = "Li-ion",
            designCapacityMah = 5000,
            cycleCount = 42
        ),
        ram = RamStats(
            usedBytes = 5_000_000_000L,
            totalBytes = 12_000_000_000L
        ),
        storage = StorageStats(
            internalUsedBytes = 90_000_000_000L,
            internalTotalBytes = 256_000_000_000L,
            internalFreeBytes = 166_000_000_000L
        ),
        cpu = CpuGpuStats(
            socName = "Snapdragon 8 Gen 3",
            cores = 8,
            architecture = "arm64-v8a",
            gpuRenderer = "Adreno 750",
            gpuVendor = "Qualcomm",
            coreFrequenciesMhz = listOf(1200, 1400, 1800, 2200)
        ),
        device = DeviceSpecStats(
            marketingName = "Test Flagship",
            brand = "A2Z",
            model = "X100",
            androidVersion = "Android 15",
            apiLevel = 35,
            securityPatch = "2026-12-01",
            buildNumber = "BUILD-42",
            kernelVersion = "6.1.0",
            resolution = "1080x2400",
            densityDpi = 420,
            refreshInfo = DisplayRefreshInfo(currentHz = 120, maxHz = 120, supportedRatesHz = listOf(60, 120)),
            rootStatus = "Not rooted"
        ),
        network = NetworkStats(
            transportType = "Wi-Fi",
            signalStrengthText = "Excellent",
            localIpAddress = "192.168.1.42",
            privateDnsMode = "hostname",
            privateDnsHost = "dns.quad9.net"
        ),
        sensors = listOf(
            SensorItem(name = "Accelerometer", vendor = "Bosch", typeName = "TYPE_ACCELEROMETER", powerMa = 0.1f)
        ),
        uptimeFormatted = "2h 14m",
        uptimeMs = 8_040_000L
    )

    private fun sampleReports(): List<DeviceInfoCategoryReport> = listOf(
        DeviceInfoCategoryReport(
            category = DeviceInfoCategory.OVERVIEW,
            summary = "A2Z X100",
            rows = listOf(
                DeviceInfoRow("Model", "A2Z X100", InfoSource.ANDROID_API),
                DeviceInfoRow("Refresh Rate", "120 Hz", InfoSource.ANDROID_API)
            )
        )
    )

    @Test
    fun deviceJsonExportContainsAllCoreSections() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = DeviceExportHelper(context)
        val jsonStr = helper.buildJsonReport(sampleSnapshot(), sampleReports())
        val obj = JSONObject(jsonStr)

        assertEquals("A2Z DroidHub", obj.getString("app"))
        assertEquals("X100", obj.getJSONObject("device").getString("model"))
        assertEquals(120, obj.getJSONObject("device").getInt("refreshRateMaxHz"))
        assertEquals(84, obj.getJSONObject("battery").getInt("percentage"))
        assertEquals(5000, obj.getJSONObject("battery").getInt("designCapacityMah"))
        assertEquals("Snapdragon 8 Gen 3", obj.getJSONObject("cpuGpu").getString("socName"))
        assertEquals("192.168.1.42", obj.getJSONObject("network").getString("localIpAddress"))
        assertEquals(1, obj.getJSONArray("sensors").length())
        assertEquals(1, obj.getJSONArray("categories").length())
    }

    @Test
    fun devicePdfReportSectionsIncludeFallbackAndFullCategories() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val helper = DeviceExportHelper(context)

        val fallbackSections = helper.buildReportSections(sampleSnapshot())
        assertEquals(5, fallbackSections.size)
        assertEquals("Device & Display", fallbackSections.first().first)
        assertTrue(fallbackSections.any { it.first == "Battery" })
        assertTrue(fallbackSections.any { it.first == "CPU & GPU" })
        assertTrue(fallbackSections.any { it.first == "Network & DNS" })
        assertTrue(fallbackSections.any { it.first.startsWith("Sensors") })

        val fullSections = helper.buildReportSections(sampleSnapshot(), sampleReports())
        assertEquals(1, fullSections.size)
        assertEquals(DeviceInfoCategory.OVERVIEW.title, fullSections.first().first)
        assertEquals("A2Z X100", fullSections.first().second.first().second)
    }

    @Test
    fun networkDiagnosticHelpersValidateHostsPortsAndStats() {
        assertEquals("1.1.1.1", sanitizeDiagnosticHost("https://1.1.1.1:443/path?a=1"))
        assertEquals("example.com", sanitizeDiagnosticHost("http://example.com/status"))
        assertEquals(443, parseValidPort("443"))
        assertNull(parseValidPort("0"))
        assertNull(parseValidPort("70000"))
        assertNull(parseValidPort("abc"))
        assertEquals("HTTPS", commonPortLabel(443))
        assertEquals("SSH", commonPortLabel(22))
        assertTrue(DEFAULT_DIAGNOSTIC_PORTS.contains(443))
        assertTrue(DEFAULT_DIAGNOSTIC_PORTS.contains(80))

        val stats = computeLatencyStats(listOf(20L, 40L, null, 30L), totalAttempts = 4)
        assertEquals(30L, stats.currentMs)
        assertEquals(20L, stats.minMs)
        assertEquals(30L, stats.avgMs)
        assertEquals(40L, stats.maxMs)
        assertEquals(15L, stats.jitterMs)
        assertEquals(25, stats.packetLossPct)
    }

    @Test
    fun qrHelpersBuildValidPayloadsAndBitmaps() {
        assertEquals("My\\;Net\\:1", escapeWifiQrValue("My;Net:1"))
        val wifi = buildWifiQrPayload("Home;WiFi", "pass:123", "WPA", hidden = true)
        assertEquals("WIFI:T:WPA;S:Home\\;WiFi;P:pass\\:123;H:true;;", wifi)
        assertEquals("WIFI:T:nopass;S:Guest;P:;;", buildWifiQrPayload("Guest", "ignored", "nopass", hidden = false))
        assertEquals("", buildWifiQrPayload("   ", "1234", "WPA"))

        assertEquals("https://example.com", normalizeQrUrl("example.com"))
        assertEquals("http://192.168.1.1", normalizeQrUrl("http://192.168.1.1"))
        assertTrue(isLikelyValidUrl("https://example.com"))
        assertFalse(isLikelyValidUrl("https://notadomain"))

        val bmp = generateQrBitmapWithHints("https://example.com", sizePx = 256)
        assertNotNull(bmp)
        assertEquals(256, bmp!!.width)
        assertEquals(256, bmp.height)
    }

    @Test
    fun exportBottomSheetShowsPdfAndJsonActions() {
        var pdfClicked = false
        var jsonClicked = false
        composeRule.setContent {
            ExportDeviceReportBottomSheet(
                onDismiss = {},
                onExportPdf = { pdfClicked = true },
                onExportJson = { jsonClicked = true },
                onCopyText = {},
                onShareMarkdown = {},
                onSaveShareSpecCard = {}
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_export_pdf_btn").assertIsDisplayed().performClick()
        assertTrue(pdfClicked)
        composeRule.onNodeWithTag("home_export_json_btn").assertIsDisplayed().performClick()
        assertTrue(jsonClicked)
    }

    @Test
    fun qrGeneratorScreenSwitchesModesAndAcceptsInput() {
        composeRule.setContent {
            QrGeneratorScreen(initialMode = QrGeneratorMode.TEXT)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("qr_mode_text").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_save_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_share_btn").assertIsDisplayed()
        composeRule.onNodeWithTag("qr_mode_url").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("tool_wifi_qr").performScrollToKey("qr_inputs_card")
        composeRule.onNodeWithTag("qr_url_input").assertIsDisplayed().performTextInput("example.com")
        composeRule.onNodeWithTag("tool_wifi_qr").performScrollToKey("qr_mode_switcher")
        composeRule.onNodeWithTag("qr_mode_wifi").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("tool_wifi_qr").performScrollToKey("qr_inputs_card")
        composeRule.onNodeWithTag("qr_wifi_ssid_input").assertIsDisplayed().performTextInput("OfficeWiFi")
    }
}
