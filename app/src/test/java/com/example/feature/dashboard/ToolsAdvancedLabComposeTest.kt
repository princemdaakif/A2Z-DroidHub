package com.example.feature.dashboard

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DroidHubTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolsAdvancedLabComposeTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun advancedLab_startsCollapsedAndExpandsToShowNicheGroups() {
        composeTestRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                AllToolsHubRootScreen(
                    query = "",
                    onQueryChange = {},
                    starredOnly = false,
                    onToggleStarredOnly = {},
                    favoriteIds = emptySet(),
                    pinnedIds = emptySet(),
                    recentIds = emptyList(),
                    reduceAnimations = true,
                    onSelectGroup = {},
                    onOpenTool = {},
                    onToggleFavorite = {},
                    onLongPressTool = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_directory_list")
            .performScrollToNode(hasTestTag("tools_advanced_lab_toggle"))
        composeTestRule.onNodeWithTag("tools_advanced_lab_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_hub_card_pc_tools").assertDoesNotExist()
        composeTestRule.onNodeWithTag("tools_hub_card_shizuku_tools").assertDoesNotExist()
        composeTestRule.onNodeWithTag("tools_hub_card_root_tools").assertDoesNotExist()

        composeTestRule.onNodeWithTag("tools_advanced_lab_toggle").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("tools_directory_list")
            .performScrollToNode(hasTestTag("tools_hub_card_pc_tools"))
        composeTestRule.onNodeWithTag("tools_hub_card_pc_tools").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_directory_list")
            .performScrollToNode(hasTestTag("tools_hub_card_shizuku_tools"))
        composeTestRule.onNodeWithTag("tools_hub_card_shizuku_tools").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tools_directory_list")
            .performScrollToNode(hasTestTag("tools_hub_card_root_tools"))
        composeTestRule.onNodeWithTag("tools_hub_card_root_tools").assertIsDisplayed()
    }
}
