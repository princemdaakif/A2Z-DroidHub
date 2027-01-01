package com.example.feature.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xhdpi")
class HomeUsefulToolsComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun heroCardHeaderAndBentoTile_renderAndHandleClicks() {
        var deviceClicked = false
        var editClicked = false
        var tileClicked = false
        val candidates = HomeQuickToolsCatalog.buildCandidates(ToolRegistry.allTools) { Color(0xFF10B981) }
        val sampleTile = candidates.first { it.id == "price_tracker" }

        composeTestRule.setContent {
            DroidHubTheme {
                Column {
                    RedesignedPhoneHeroCard(
                        ramPct = 58,
                        storagePct = 44,
                        cpuPct = 21,
                        tempC = 33.4f,
                        currentHz = 120,
                        updatesCount = 0,
                        reduceAnimations = true,
                        onOpenDeviceInfo = { deviceClicked = true },
                        onOpenAppsUpdates = {}
                    )
                    UsefulToolsSectionHeader(
                        count = 9,
                        maxCount = 9,
                        onEditClick = { editClicked = true }
                    )
                    UsefulToolBentoTile(
                        tile = sampleTile,
                        liveBadgeText = "2↓",
                        reduceAnimations = true,
                        onClick = { tileClicked = true },
                        onLongClick = {},
                        modifier = Modifier.testTag("test_tile_price_tracker")
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("hero_device_status_card").assertIsDisplayed().performClick()
        assertTrue(deviceClicked)

        composeTestRule.onNodeWithTag("dashboard_edit_quick_access_btn").assertIsDisplayed().performClick()
        assertTrue(editClicked)

        composeTestRule.onNodeWithTag("test_tile_price_tracker").assertIsDisplayed().performClick()
        assertTrue(tileClicked)
    }

    @Test
    fun emptyUsefulToolsCard_rendersEditableCardAndHandlesClick() {
        var addHeaderClicked = false
        var cardClicked = false
        var editButtonClicked = false

        composeTestRule.setContent {
            DroidHubTheme {
                Column {
                    UsefulToolsSectionHeader(
                        count = 0,
                        maxCount = 9,
                        onEditClick = { addHeaderClicked = true }
                    )
                    EmptyUsefulToolsCard(
                        reduceAnimations = true,
                        onAddClick = {
                            cardClicked = true
                            editButtonClicked = true
                        }
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("dashboard_edit_quick_access_btn").assertIsDisplayed().performClick()
        assertTrue(addHeaderClicked)

        composeTestRule.onNodeWithTag("empty_useful_tools_card").assertIsDisplayed().performClick()
        assertTrue(cardClicked)

        composeTestRule.onNodeWithTag("empty_useful_tools_edit_btn").assertIsDisplayed().performClick()
        assertTrue(editButtonClicked)
    }
}
