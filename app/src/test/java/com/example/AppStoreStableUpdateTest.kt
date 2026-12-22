package com.example

import com.example.feature.store.ReleaseChannelFilter
import com.example.feature.store.VersionComparator
import com.example.feature.store.VersionDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStoreStableUpdateTest {

    @Test
    fun braveNightlyAndChromiumTagsAreStrictlyRejectedOnStableChannel() {
        assertFalse(
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
                tagName = "v1.102.10",
                releaseName = "Nightly v1.102.10",
                assetName = "BraveNightlyarm64Universal.apk",
                extractedVersion = "1.102.10",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
        assertFalse(
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
                tagName = "v160.0.819",
                releaseName = "Brave Beta 1.75.100",
                assetName = "BraveBetaarm64.apk",
                extractedVersion = "160.0.819",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
        assertFalse(
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
                tagName = "v160.0.819",
                releaseName = "Chromium v160.0.819",
                assetName = "BraveMonoarm64.apk",
                extractedVersion = "160.0.819",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
    }

    @Test
    fun braveGenuineStableArm64AndMonoReleasesAreAccepted() {
        assertTrue(
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
                tagName = "v1.74.51",
                releaseName = "Release v1.74.51",
                assetName = "Bravearm64Universal.apk",
                extractedVersion = "1.74.51",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
        assertTrue(
            ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
                tagName = "v1.74.51",
                releaseName = "Release v1.74.51",
                assetName = "BraveMonoarm64.apk",
                extractedVersion = "1.74.51",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
    }

    @Test
    fun microGDevUpdatesBlockedUnlessUserOptsIn() {
        val blockedEval = VersionComparator.evaluate(
            installedRaw = "7.4.0",
            remoteRaw = "7.4.1-dev.8",
            packageName = ReleaseChannelFilter.REVANCED_GMS_PACKAGE,
            assetName = "microg-re-7.4.1-dev.8.apk",
            allowBetaDev = false
        )
        assertEquals(VersionDecision.UP_TO_DATE, blockedEval.decision)

        val optInEval = VersionComparator.evaluate(
            installedRaw = "7.4.0",
            remoteRaw = "7.4.1-dev.8",
            packageName = ReleaseChannelFilter.REVANCED_GMS_PACKAGE,
            assetName = "microg-re-7.4.1-dev.8.apk",
            allowBetaDev = true
        )
        assertEquals(VersionDecision.UPDATE_AVAILABLE, optInEval.decision)
    }

    @Test
    fun abnormalMajorJumpRejectedByVersionComparator() {
        val eval = VersionComparator.evaluate(
            installedRaw = "1.101.67",
            remoteRaw = "160.0.819",
            packageName = ReleaseChannelFilter.BRAVE_PACKAGE,
            assetName = "BraveMonoarm64.apk",
            allowBetaDev = false
        )
        assertEquals(VersionDecision.UNKNOWN, eval.decision)
    }

    @Test
    fun readmeScreenshotExtractionFiltersBadgesAndConvertsBlobUrls() {
        val md = """
            # Sample App
            [![CI](https://github.com/org/app/actions/workflows/ci.yml/badge.svg)](https://example.com)
            ![F-Droid](https://img.shields.io/f-droid/v/org.app.svg)
            ![Logo](docs/logo.png)
            ![Home](https://github.com/org/app/blob/main/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png)
            <img src="./screenshots/player.jpg" width="240" />
            ![Badge](https://f-droid.org/badge/get-it-on.png)
        """.trimIndent()

        val shots = ReleaseChannelFilter.extractReadmeScreenshots(
            markdown = md,
            owner = "org",
            repo = "app"
        )

        assertEquals(2, shots.size)
        assertEquals(
            "https://raw.githubusercontent.com/org/app/main/fastlane/metadata/android/en-US/images/phoneScreenshots/1.png",
            shots[0]
        )
        assertEquals(
            "https://raw.githubusercontent.com/org/app/HEAD/screenshots/player.jpg",
            shots[1]
        )
    }

    @Test
    fun cleanChangelogStripsRawUrlsAndChecksums() {
        val raw = """
            ## What's New
            - **Fixed** dark theme crash on Android 15
            - See details at https://github.com/org/app/compare/v1.0...v1.1
            ![banner](https://example.com/banner.png)
            a3c4f6e8901234567890abcdef1234567890abcdef1234567890abcdef123456
            - Faster startup
        """.trimIndent()

        val cleaned = ReleaseChannelFilter.cleanChangelogText(raw)
        assertFalse(cleaned.contains("https://"))
        assertFalse(cleaned.contains("a3c4f6e890123456"))
        assertTrue(cleaned.contains("Fixed dark theme crash on Android 15"))
        assertTrue(cleaned.contains("Faster startup"))
    }
}
