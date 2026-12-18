package com.example

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.core.startup.AppBootstrapInitializer
import com.example.core.version.ReleaseVersioning
import com.example.feature.home.LiveMonitorService
import com.example.feature.selfupdate.SelfUpdateCandidate
import com.example.feature.selfupdate.SelfUpdateVerifier
import com.example.feature.settings.AppSecurityVerificationHelper
import com.example.feature.settings.LastCrashReportScreen
import com.example.feature.settings.LocalAppIntegrityInfo
import com.example.feature.settings.SecurityHelpScreen
import com.example.feature.settings.VerifyAppScreen
import com.example.ui.theme.DroidHubTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReleaseSecurityAndStartupTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun manifestDisablesBackupAndBootstrapInitializesCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appInfo = context.applicationInfo
        assertEquals(0, appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)

        val initializer = AppBootstrapInitializer()
        assertTrue(initializer.dependencies().isEmpty())
        initializer.create(context)
    }

    @Test
    fun verifyAppScreenComposesWithoutCrash() {
        composeTestRule.setContent {
            DroidHubTheme {
                VerifyAppScreen(
                    onBack = {},
                    onOpenSecurityHelp = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("verify_app_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("verify_app_list").performScrollToNode(hasTestTag("verify_app_copy_cert_btn"))
        composeTestRule.onNodeWithTag("verify_app_copy_cert_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("verify_app_list").performScrollToNode(hasTestTag("verify_app_compare_github_btn"))
        composeTestRule.onNodeWithTag("verify_app_compare_github_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("verify_app_list").performScrollToNode(hasTestTag("verify_app_open_security_help_btn"))
        composeTestRule.onNodeWithTag("verify_app_open_security_help_btn").assertIsDisplayed()
    }

    @Test
    fun securityHelpScreenComposesWithoutCrash() {
        composeTestRule.setContent {
            DroidHubTheme {
                SecurityHelpScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("security_help_screen").assertIsDisplayed()
        composeTestRule.onNodeWithTag("security_help_list").performScrollToNode(hasTestTag("security_help_copy_sha_btn"))
        composeTestRule.onNodeWithTag("security_help_copy_sha_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("security_help_list").performScrollToNode(hasTestTag("security_help_copy_report_btn"))
        composeTestRule.onNodeWithTag("security_help_copy_report_btn").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun lastCrashReportScreenComposesWithoutCrash() {
        composeTestRule.setContent {
            DroidHubTheme {
                LastCrashReportScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun checksumParserAndFalsePositiveReportWorkCorrectly() {
        val sampleSums = """
            0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef  A2Z-DroidHub-v2.1.0-release.apk
            fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210 *A2Z-DroidHub-latest.apk
        """.trimIndent()
        val entries = AppSecurityVerificationHelper.parseChecksumsText(sampleSums)
        assertEquals(2, entries.size)
        assertEquals("A2Z-DroidHub-v2.1.0-release.apk", entries[0].first)
        assertEquals("a".repeat(64).replace('a', '0').let {
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        }, entries[0].second)

        val report = AppSecurityVerificationHelper.buildFalsePositiveReport(
            LocalAppIntegrityInfo(
                packageName = "com.deviceinfo.yfrxwb",
                versionName = "2.1.0",
                versionCode = 20100,
                apkFileSha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
                signingCertSha256 = "AA:BB:CC:DD"
            )
        )
        assertTrue(report.contains("com.deviceinfo.yfrxwb"))
        assertTrue(report.contains("0123456789abcdef"))
        assertTrue(report.contains("https://github.com/princemdaakif/A2Z-DroidHub/releases/latest"))
    }

    @Test
    fun selfUpdateVersionCheckEnforcesStrictUpgradeOrder() {
        val newer = SelfUpdateCandidate(
            tagName = "v9.9.9",
            releaseName = "A2Z DroidHub v9.9.9",
            versionName = "9.9.9",
            versionCode = ReleaseVersioning.computeVersionCode(9, 9, 9),
            isPrerelease = false,
            releaseNotes = "",
            releaseUrl = "",
            publishedAt = "",
            assetName = "A2Z-DroidHub-release.apk",
            assetDownloadUrl = "",
            assetSizeBytes = 100L,
            expectedSha256 = null,
            checksumsUrl = "",
            flavorLabel = "Release"
        )
        assertTrue(SelfUpdateVerifier.isCandidateNewer(newer, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))

        val same = newer.copy(versionName = BuildConfig.VERSION_NAME, versionCode = BuildConfig.VERSION_CODE)
        assertFalse(SelfUpdateVerifier.isCandidateNewer(same, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME))
    }

    @Test
    fun liveMonitorServiceUsesNotStickyWhenStopped() {
        val service = Robolectric.setupService(LiveMonitorService::class.java)
        val stopIntent = Intent(ApplicationProvider.getApplicationContext(), LiveMonitorService::class.java).apply {
            action = LiveMonitorService.ACTION_STOP
        }
        val flag = service.onStartCommand(stopIntent, 0, 1)
        assertEquals(Service.START_NOT_STICKY, flag)
    }

    @Test
    fun globalCrashHandlerWritesToFilesDirAndGuardsCrashLoop() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        com.example.core.crash.GlobalCrashHandler.clearCrashReport(context)

        val ex = IllegalStateException("Boom on release startup")
        val report = com.example.core.crash.GlobalCrashHandler.recordHandledCrash(context, ex)
        assertTrue(report.contains("IllegalStateException"))
        assertTrue(report.contains("Boom on release startup"))

        val filesTarget = java.io.File(context.filesDir, "last_crash.txt")
        assertTrue(filesTarget.exists())
        assertTrue(filesTarget.readText().contains("Boom on release startup"))
        assertTrue(com.example.core.crash.GlobalCrashHandler.hasUnreadCrash(context))

        // Crash loop protection (< 3s must not relaunch CrashReportActivity)
        assertTrue(com.example.core.crash.GlobalCrashHandler.shouldLaunchCrashActivity(10_000L, 0L, false))
        assertFalse(com.example.core.crash.GlobalCrashHandler.shouldLaunchCrashActivity(10_000L, 8_500L, false))
        assertTrue(com.example.core.crash.GlobalCrashHandler.shouldLaunchCrashActivity(13_500L, 10_000L, false))
        assertFalse(com.example.core.crash.GlobalCrashHandler.shouldLaunchCrashActivity(20_000L, 0L, inCrashProcess = true))

        com.example.core.crash.GlobalCrashHandler.clearCrashReport(context)
        assertFalse(filesTarget.exists())
    }

    @Test
    fun signingKeyMismatchDisplaysUninstallOnceGuidance() {
        val msg = com.example.feature.selfupdate.SelfUpdateFailureType.DIFFERENT_SIGNING_KEY.plainFix
        assertTrue(msg.contains("Signing key changed"))
        assertTrue(msg.contains("uninstall current version once"))
    }
}
