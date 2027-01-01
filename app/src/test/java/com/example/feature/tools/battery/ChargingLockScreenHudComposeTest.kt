package com.example.feature.tools.battery

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xhdpi")
class ChargingLockScreenHudComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleSnapshot(level: Int = 64) = LiveChargingSnapshot(
        levelPct = level,
        isCharging = true,
        isPlugged = true,
        plugTypeLabel = "AC Fast",
        temperatureC = 34.8f,
        voltageMv = 9220,
        currentMa = 4900,
        powerWatts = 45.2f,
        speedLabel = "Hyper Fast",
        thermalLabel = "Optimal",
        isHot = false,
        etaToFullMinutes = 34L,
        etaToTargetMinutes = 14L
    )

    @Test
    fun liveMode_displaysControlsAndUpdatesTarget() {
        var selectedTarget = 80
        var disabledClicked = false
        var guardClicked = false

        composeTestRule.setContent {
            DroidHubTheme {
                ChargingLockScreenHudContent(
                    snapshot = sampleSnapshot(),
                    targetPct = selectedTarget,
                    alarmEnabled = true,
                    vibrateEnabled = true,
                    rootHoldActive = false,
                    alarmMode = false,
                    peakWatts = 45.2f,
                    peakTempC = 35.1f,
                    onSelectTargetPct = { selectedTarget = it },
                    onStopAlarm = {},
                    onSnooze = {},
                    onOpenChargeGuard = { guardClicked = true },
                    onDisableHudForever = { disabledClicked = true },
                    onClose = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("charging_lock_hud_root").assertIsDisplayed()
        composeTestRule.onNodeWithTag("hud_target_85").performScrollTo().performClick()
        assertEquals(85, selectedTarget)

        composeTestRule.onNodeWithTag("hud_disable_btn").performScrollTo().performClick()
        assertTrue(disabledClicked)

        composeTestRule.onNodeWithTag("hud_open_guard_btn").performScrollTo().performClick()
        assertTrue(guardClicked)
    }

    @Test
    fun alarmMode_displaysStopAndSnoozeButtons() {
        var stopped = false
        var snoozedMin = 0

        composeTestRule.setContent {
            DroidHubTheme {
                ChargingLockScreenHudContent(
                    snapshot = sampleSnapshot(level = 80),
                    targetPct = 80,
                    alarmEnabled = true,
                    vibrateEnabled = true,
                    rootHoldActive = false,
                    alarmMode = true,
                    peakWatts = 45.2f,
                    peakTempC = 36.2f,
                    onSelectTargetPct = {},
                    onStopAlarm = { stopped = true },
                    onSnooze = { snoozedMin = it },
                    onOpenChargeGuard = {},
                    onDisableHudForever = {},
                    onClose = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("hud_stop_alarm_btn").performScrollTo().performClick()
        assertTrue(stopped)

        composeTestRule.onNodeWithTag("hud_snooze_5_btn").performScrollTo().performClick()
        assertEquals(5, snoozedMin)
    }

    @Test
    fun topStopButton_asksForThisChargerOnlyOrPermanentDisable() {
        var stoppedThisCharger = false
        var disabledForever = false

        composeTestRule.setContent {
            DroidHubTheme {
                ChargingLockScreenHudContent(
                    snapshot = sampleSnapshot(level = 58),
                    targetPct = 80,
                    alarmEnabled = true,
                    vibrateEnabled = true,
                    rootHoldActive = false,
                    alarmMode = false,
                    peakWatts = 45.2f,
                    peakTempC = 35.1f,
                    elapsedChargingMs = 12L * 60_000L + 8_000L,
                    onSelectTargetPct = {},
                    onStopAlarm = {},
                    onSnooze = {},
                    onOpenChargeGuard = {},
                    onStopForThisCharger = { stoppedThisCharger = true },
                    onDisableHudForever = { disabledForever = true },
                    onClose = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("hud_top_stop_btn").assertIsDisplayed().performClick()
        composeTestRule.onNodeWithTag("hud_stop_this_session_btn").assertIsDisplayed().performClick()
        assertTrue(stoppedThisCharger)

        composeTestRule.onNodeWithTag("hud_top_stop_btn").performClick()
        composeTestRule.onNodeWithTag("hud_stop_permanent_btn").assertIsDisplayed().performClick()
        assertTrue(disabledForever)
    }
}
