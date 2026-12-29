package com.example.feature.store

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStoreRedesignComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun topChrome_hidesUpdatesBadgeWhenZeroUpdates() {
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                PlayStoreTopChrome(
                    query = "",
                    onQueryChange = {},
                    isSyncing = false,
                    selectedTab = PlayStoreMainTab.FOR_YOU,
                    totalUpdatesCount = 0,
                    activeDownloadQueueCount = 0,
                    topMenuExpanded = false,
                    onTopMenuExpandedChange = {},
                    onBack = {},
                    onCheckNow = {},
                    onOpenDownloadsQueue = {},
                    onOpenUpdateLog = {},
                    onOpenStoreSettings = {},
                    onSelectTab = {}
                )
            }
        }
        composeRule.onNodeWithText("App Store").assertIsDisplayed()
        composeRule.onNodeWithTag("updates_tab_badge").assertDoesNotExist()
    }

    @Test
    fun topChrome_showsUpdatesBadgeWhenUpdatesExist() {
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                PlayStoreTopChrome(
                    query = "",
                    onQueryChange = {},
                    isSyncing = false,
                    selectedTab = PlayStoreMainTab.FOR_YOU,
                    totalUpdatesCount = 3,
                    activeDownloadQueueCount = 1,
                    topMenuExpanded = false,
                    onTopMenuExpandedChange = {},
                    onBack = {},
                    onCheckNow = {},
                    onOpenDownloadsQueue = {},
                    onOpenUpdateLog = {},
                    onOpenStoreSettings = {},
                    onSelectTab = {}
                )
            }
        }
        composeRule.onNodeWithTag("updates_tab_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun updatesHeroBanner_handlesSingularAndPluralCopy() {
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                StoreUpdatesHeroBanner(
                    updatesCount = 1,
                    onViewUpdates = {},
                    onUpdateAll = {}
                )
            }
        }
        composeRule.onNodeWithText("1 update ready").assertIsDisplayed()
        composeRule.onNodeWithText("View update").assertIsDisplayed()
    }

    @Test
    fun updatesHeroBanner_pluralCopyAndUpdateAllClick() {
        var updateAllClicked = false
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.LIGHT) {
                StoreUpdatesHeroBanner(
                    updatesCount = 3,
                    onViewUpdates = {},
                    onUpdateAll = { updateAllClicked = true }
                )
            }
        }
        composeRule.onNodeWithText("3 updates ready").assertIsDisplayed()
        composeRule.onNodeWithText("View updates").assertIsDisplayed()
        composeRule.onNodeWithTag("apps_update_all_btn").performClick()
        assertTrue(updateAllClicked)
    }

    @Test
    fun offlineBanner_rendersAndRetryTriggersCallback() {
        var retried = false
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                StoreOfflineOrErrorBanner(
                    isOffline = true,
                    errorMessage = null,
                    isSyncing = false,
                    onRetry = { retried = true }
                )
            }
        }
        composeRule.onNodeWithTag("store_offline_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("store_retry_btn").performClick()
        assertTrue(retried)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-port")
    fun topChrome_smallPhoneDoesNotCrash() {
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                PlayStoreTopChrome(
                    query = "",
                    onQueryChange = {},
                    isSyncing = true,
                    selectedTab = PlayStoreMainTab.TOP_CHARTS,
                    totalUpdatesCount = 2,
                    activeDownloadQueueCount = 0,
                    topMenuExpanded = false,
                    onTopMenuExpandedChange = {},
                    onBack = {},
                    onCheckNow = {},
                    onOpenDownloadsQueue = {},
                    onOpenUpdateLog = {},
                    onOpenStoreSettings = {},
                    onSelectTab = {}
                )
            }
        }
        composeRule.onNodeWithText("App Store").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w900dp-h1280dp-port")
    fun updatesHeroBanner_tabletRendersCleanly() {
        composeRule.setContent {
            DroidHubTheme(themeMode = AppThemeMode.DARK) {
                StoreUpdatesHeroBanner(
                    updatesCount = 4,
                    onViewUpdates = {},
                    onUpdateAll = {}
                )
            }
        }
        composeRule.onNodeWithText("4 updates ready").assertIsDisplayed()
    }
}
