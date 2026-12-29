package com.example.feature.home

import android.content.Context
import android.os.PowerManager
import androidx.test.core.app.ApplicationProvider
import com.example.core.display.RefreshRateManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class MyDeviceCompatMatrixTest {

    private fun sampleSnapshot(cpuTempC: Float? = 47.4f, batteryPct: Int = 83): DeviceDashboardSnapshot =
        DeviceDashboardSnapshot(
            device = DeviceSpecStats(
                model = "SM-S928B",
                marketingName = "Galaxy S24 Ultra",
                brand = "Samsung",
                androidVersion = "Android 15",
                apiLevel = 35
            ),
            battery = BatteryStats(percentage = batteryPct, statusText = "Discharging"),
            ram = RamStats(
                usedBytes = 6L * 1024 * 1024 * 1024,
                totalBytes = 12L * 1024 * 1024 * 1024,
                availableBytes = 6L * 1024 * 1024 * 1024
            ),
            storage = StorageStats(
                internalUsedBytes = 64L * 1024 * 1024 * 1024,
                internalTotalBytes = 256L * 1024 * 1024 * 1024,
                internalFreeBytes = 192L * 1024 * 1024 * 1024
            ),
            cpu = CpuGpuStats(
                cores = 8,
                socName = "Snapdragon 8 Gen 3",
                cpuTempC = cpuTempC
            )
        )

    @Test
    @Config(sdk = [23, 29, 33, 35, 36])
    fun `detailed collector and refresh manager work safely across Android 6 to 16`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val collector = DetailedDeviceInfoCollector(context, DeviceStatsCollector(context))
        val reports = collector.collectAll(sampleSnapshot(), BatteryTrackingSummary())
        assertTrue(reports.size == DeviceInfoCategory.entries.size)

        val refreshInfo = RefreshRateManager.readRefreshInfo(context)
        assertTrue(refreshInfo.maxHz >= 30)
        assertTrue(refreshInfo.supportedRatesHz.isNotEmpty())
    }

    @Test
    @Config(sdk = [23])
    fun `Android 6 hides unsupported newer API rows`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val collector = DetailedDeviceInfoCollector(context, DeviceStatsCollector(context))
        val allLabels = collector.collectAll(sampleSnapshot(), BatteryTrackingSummary())
            .flatMap { it.rows }
            .map { it.label }
            .toSet()

        assertFalse("Vulkan API should be hidden on API 23", allLabels.contains("Vulkan API"))
        assertFalse("HDR Formats should be hidden on API 23", allLabels.contains("HDR Formats"))
        assertFalse("Wide Color Gamut should be hidden on API 23", allLabels.contains("Wide Color Gamut"))
        assertFalse("Display Cutout should be hidden on API 23", allLabels.contains("Display Cutout"))
        assertFalse("Rounded Corners should be hidden on API 23", allLabels.contains("Rounded Corners"))
        assertFalse("Wi-Fi Standard should be hidden on API 23", allLabels.contains("Wi-Fi Standard"))
        assertFalse("UWB should be hidden on API 23", allLabels.contains("UWB"))
        assertFalse("eSIM should be hidden on API 23", allLabels.contains("eSIM"))
        assertFalse("Spatial Audio should be hidden on API 23", allLabels.contains("Spatial Audio"))
        assertFalse("StrongBox should be hidden on API 23", allLabels.contains("StrongBox"))
        assertFalse("APEX / Mainline Modules should be hidden on API 23", allLabels.contains("APEX / Mainline Modules"))
        assertFalse("Manufacturing date should be hidden on API 23", allLabels.contains("Manufacturing date"))
        assertFalse("First use date should be hidden on API 23", allLabels.contains("First use date"))
        assertFalse("State of health (HAL) should be hidden on API 23", allLabels.contains("State of health (HAL)"))
    }

    @Test
    @Config(sdk = [23, 29, 33, 35, 36])
    fun `refresh rate manager detects battery saver mode`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        shadowOf(pm).setIsPowerSaveMode(false)
        assertFalse(RefreshRateManager.isBatterySaverEnabled(context))
        shadowOf(pm).setIsPowerSaveMode(true)
        assertTrue(RefreshRateManager.isBatterySaverEnabled(context))
    }
}
