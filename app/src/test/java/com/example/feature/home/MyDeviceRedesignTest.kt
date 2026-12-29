package com.example.feature.home

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.core.display.RefreshRateManager
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MyDeviceRedesignTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleSnapshot(cpuTempC: Float? = 47.4f, batteryPct: Int = 83): DeviceDashboardSnapshot =
        DeviceDashboardSnapshot(
            device = DeviceSpecStats(
                model = "SM-S928B",
                marketingName = "Galaxy S24 Ultra",
                brand = "Samsung",
                androidVersion = "Android 15",
                apiLevel = 35
            ),
            battery = BatteryStats(
                percentage = batteryPct,
                statusText = "Discharging"
            ),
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

    private fun sampleReports(): List<DeviceInfoCategoryReport> =
        DeviceInfoCategory.entries.map { cat ->
            DeviceInfoCategoryReport(
                category = cat,
                summary = "Summary for ${cat.name}",
                rows = listOf(DeviceInfoRow("Sample", "Value", InfoSource.ANDROID_API)),
                gridSummary = when (cat) {
                    DeviceInfoCategory.BATTERY -> "Discharging · 83%"
                    DeviceInfoCategory.PROCESSOR -> "8 cores"
                    DeviceInfoCategory.MEMORY_STORAGE -> "12 GB RAM"
                    DeviceInfoCategory.AUDIO_HAPTICS -> "48 kHz · HD"
                    else -> deviceCategoryShortTitle(cat)
                }
            )
        }

    @Test
    fun `hero card shows three live meters and excludes battery percentage`() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                FlagshipDeviceHeroCard(snapshot = sampleSnapshot(cpuTempC = 47.4f, batteryPct = 83))
            }
        }

        composeTestRule.onNodeWithTag("flagship_device_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_storage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_ram").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_cpu_temp").assertIsDisplayed()

        composeTestRule.onNodeWithText("Galaxy S24 Ultra").assertIsDisplayed()
        composeTestRule.onNodeWithText("Android 15 • Snapdragon 8 Gen 3").assertIsDisplayed()
        composeTestRule.onNodeWithText("25%").assertIsDisplayed()
        composeTestRule.onNodeWithText("50%").assertIsDisplayed()
        composeTestRule.onNodeWithText("47°C").assertIsDisplayed()

        // Ensure battery percentage is NOT rendered anywhere inside the Hero card
        composeTestRule.onAllNodes(
            hasText("83%", substring = true) and hasAnyAncestor(hasTestTag("flagship_device_hero_card"))
        ).assertCountEquals(0)
        composeTestRule.onAllNodes(
            hasText("Battery", substring = true, ignoreCase = true) and hasAnyAncestor(hasTestTag("flagship_device_hero_card"))
        ).assertCountEquals(0)
    }

    @Test
    fun `hero card shows N A when cpu temperature is unavailable`() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.LIGHT) {
                FlagshipDeviceHeroCard(snapshot = sampleSnapshot(cpuTempC = null))
            }
        }

        composeTestRule.onNodeWithTag("hero_meter_cpu_temp").assertIsDisplayed()
        composeTestRule.onNodeWithText("N/A").assertIsDisplayed()
    }

    @Test
    fun `all existing My Device features remain present and accessible`() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    MyDeviceCompactHeader(
                        isLiveActive = true,
                        onExportClick = {},
                        onAccuracyCheckClick = {},
                        onSettingsClick = {}
                    )
                    FlagshipDeviceHeroCard(snapshot = sampleSnapshot())
                    QuickMonitorsStrip(
                        chargeGuardEnabled = false,
                        chargeGuardTargetPct = 80,
                        liveMonitorEnabled = false,
                        onOpenChargeGuard = {},
                        onToggleChargeGuard = {},
                        onToggleLiveMonitor = {}
                    )
                    DeviceCategoryGridTwoColumn(
                        reports = sampleReports(),
                        onSelectCategory = {}
                    )
                    ObsidianPillSearchBar(query = "", onQueryChange = {})
                }
            }
        }

        composeTestRule.onNodeWithText("My device").assertIsDisplayed()
        composeTestRule.onNodeWithTag("my_device_live_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("my_device_export_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_open_accuracy_check_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("my_device_settings_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_charge_guard_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_charge_guard_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_live_monitor_switch").assertIsDisplayed()

        composeTestRule.onNodeWithTag("device_cat_audio").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_battery").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_processor").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_info_search_input").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-port")
    fun `small phone with large font renders without crashing`() {
        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.5f)) {
                DroidHubTheme(themeMode = AppThemeMode.LIGHT) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        MyDeviceCompactHeader(
                            isLiveActive = true,
                            onExportClick = {},
                            onAccuracyCheckClick = {},
                            onSettingsClick = {}
                        )
                        FlagshipDeviceHeroCard(snapshot = sampleSnapshot(cpuTempC = 51f))
                        QuickMonitorsStrip(
                            chargeGuardEnabled = true,
                            chargeGuardTargetPct = 85,
                            liveMonitorEnabled = true,
                            onOpenChargeGuard = {},
                            onToggleChargeGuard = {},
                            onToggleLiveMonitor = {}
                        )
                        DeviceCategoryGridTwoColumn(
                            reports = sampleReports(),
                            onSelectCategory = {}
                        )
                        ObsidianPillSearchBar(query = "", onQueryChange = {})
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("flagship_device_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_storage").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_ram").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hero_meter_cpu_temp").assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_audio").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land")
    fun `landscape screen renders cleanly`() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    MyDeviceCompactHeader(
                        isLiveActive = false,
                        onExportClick = {},
                        onAccuracyCheckClick = {},
                        onSettingsClick = {}
                    )
                    FlagshipDeviceHeroCard(snapshot = sampleSnapshot(cpuTempC = null))
                    DeviceCategoryGridTwoColumn(
                        reports = sampleReports(),
                        onSelectCategory = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Paused").assertIsDisplayed()
        composeTestRule.onNodeWithText("N/A").assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_processor").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w900dp-h1280dp-port")
    fun `tablet screen renders cleanly`() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    MyDeviceCompactHeader(
                        isLiveActive = true,
                        onExportClick = {},
                        onAccuracyCheckClick = {},
                        onSettingsClick = {}
                    )
                    FlagshipDeviceHeroCard(snapshot = sampleSnapshot())
                    QuickMonitorsStrip(
                        chargeGuardEnabled = false,
                        chargeGuardTargetPct = 80,
                        liveMonitorEnabled = false,
                        onOpenChargeGuard = {},
                        onToggleChargeGuard = {},
                        onToggleLiveMonitor = {}
                    )
                    DeviceCategoryGridTwoColumn(
                        reports = sampleReports(),
                        onSelectCategory = {}
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("flagship_device_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_audio").assertIsDisplayed()
        composeTestRule.onNodeWithTag("device_cat_overview").assertIsDisplayed()
    }
}
