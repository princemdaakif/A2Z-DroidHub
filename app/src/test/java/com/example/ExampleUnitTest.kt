package com.example

import com.example.data.local.AppUpdateStateEntity
import com.example.data.local.UserSettings
import com.example.feature.dashboard.ToolRegistry
import com.example.feature.dns.DnsPresets
import com.example.feature.home.widget.WidgetRegistry
import com.example.feature.settings.SettingsCategory
import com.example.feature.store.AppUpdateNotificationManager
import com.example.feature.store.PendingAppUpdate
import com.example.feature.store.VersionComparator
import com.example.feature.tools.ToolCategory
import com.example.feature.tools.utilities.UtilitiesExtendedViewModel
import com.example.feature.transfer.TransferCrypto
import com.example.feature.transfer.TransferPairingPayload
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun versionComparator_detectsNewerReleases() {
        assertTrue(VersionComparator.isNewer("19.16.39", "19.47.53"))
        assertTrue(VersionComparator.isNewer("2.0.9", "v2.1.0"))
        assertFalse(VersionComparator.isNewer("1.0.0", "1.0.0"))
        assertFalse(VersionComparator.isNewer("1.3.0", "1.2.0"))

        // Prerelease suffixes: dev < alpha < beta < rc < stable
        assertTrue(VersionComparator.isNewer("7.4.0", "7.4.1-dev.7"))
        assertTrue(VersionComparator.isNewer("7.4.1-dev.7", "7.4.1-dev.8"))
        assertTrue(VersionComparator.isNewer("7.4.1-dev.7", "7.4.1-alpha.1"))
        assertTrue(VersionComparator.isNewer("7.4.1-alpha.1", "7.4.1-beta.1"))
        assertTrue(VersionComparator.isNewer("7.4.1-beta.1", "7.4.1-rc.1"))
        assertTrue(VersionComparator.isNewer("7.4.1-rc.1", "7.4.1"))
        assertFalse(VersionComparator.isNewer("7.4.1", "7.4.1-dev.7"))

        // Date-style normalization
        assertTrue(VersionComparator.isNewer("2026-11-26", "20261127"))
        assertFalse(VersionComparator.isNewer("2026.11.26", "2026-11-26"))

        // VersionCode fallback on scheme mismatch
        val schemeEval = VersionComparator.evaluate(
            installedRaw = "21.30.216",
            remoteRaw = "20261128",
            installedVersionCode = 100L,
            remoteVersionCode = 105L
        )
        assertEquals(com.example.feature.store.VersionDecision.UPDATE_AVAILABLE, schemeEval.decision)

        // Unparseable returns UNKNOWN
        val unknownEval = VersionComparator.evaluate(
            installedRaw = "nightly-custom",
            remoteRaw = "latest-build"
        )
        assertEquals(com.example.feature.store.VersionDecision.UNKNOWN, unknownEval.decision)

        // Patched app: extract real app version from asset_name and compare buildTag when app version matches
        val release = com.example.data.remote.GitHubReleaseDto(
            tagName = "v2.4.0",
            name = "Patches v2.4.0",
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "morphe-youtube-v21.35.448-arm64-v8a.apk",
                    size = 1234L,
                    browserDownloadUrl = "https://example.com/yt.apk"
                )
            )
        )
        val extracted = VersionComparator.extractVersionFromSource(
            release = release,
            bestAsset = release.assets.first(),
            versionSource = "asset_name",
            versionRegexPattern = "v?(\\d+\\.\\d+(?:\\.\\d+)+)"
        )
        assertEquals("21.35.448", extracted.version)
        assertEquals("v2.4.0", extracted.buildTag)
        assertEquals("asset_name", extracted.sourceUsed)

        val buildBumpEval = VersionComparator.evaluate(
            installedRaw = "21.35.448",
            remoteRaw = "21.35.448",
            installedBuildTag = "2.3.0",
            remoteBuildTag = "v2.4.0"
        )
        assertEquals(com.example.feature.store.VersionDecision.UPDATE_AVAILABLE, buildBumpEval.decision)
    }

    @Test
    fun dnsHostnameValidation_acceptsExactProvidersAndRejectsInvalid() {
        assertTrue(DnsPresets.isValidHostname("dns.adguard-dns.com"))
        assertTrue(DnsPresets.isValidHostname("security-filter-dns.cleanbrowsing.org"))
        assertTrue(DnsPresets.isValidHostname("dns.mullvad.net"))
        assertTrue(DnsPresets.isValidHostname("one.one.one.one"))
        assertFalse(DnsPresets.isValidHostname("https://dns.adguard.com"))
        assertFalse(DnsPresets.isValidHostname("1.1.1.1"))
        assertFalse(DnsPresets.isValidHostname("invalid host"))
        assertEquals(11, DnsPresets.all.size)
    }

    @Test
    fun transferPairingPayload_roundTripsCleanly() {
        val original = TransferPairingPayload(
            host = "192.168.49.1",
            port = 49152,
            base64Key = "QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVowMTIzNDU=",
            pinCode6 = "482910",
            transport = "WIFI_DIRECT",
            ssid = "DIRECT-A2Z",
            passphrase = "secret",
            mode = "PHONE_CLONE"
        )
        val encoded = original.toQrString()
        val parsed = TransferPairingPayload.parse(encoded)
        assertNotNull(parsed)
        assertEquals(original, parsed)
    }

    @Test
    fun transferCrypto_aes256GcmRoundTrip() {
        val key = TransferCrypto.generateAes256Key()
        val sample = "A2Z DroidHub Encrypted Offline Transfer Payload".toByteArray(Charsets.UTF_8)
        val (iv, cipherText) = TransferCrypto.encryptChunk(sample, sample.size, key)
        val decrypted = TransferCrypto.decryptChunk(iv, cipherText, key)
        assertArrayEquals(sample, decrypted)
    }

    @Test
    fun toolRegistry_hasUniqueIdsAcrossAllElevenOrderedCategories() {
        val expectedOrder = listOf(
            "Transfer and Share",
            "Apps and Packages",
            "Network and Privacy",
            "Device and Health",
            "Battery and Power",
            "Storage and Cleaner",
            "Media and Downloader",
            "Automation and Gaming",
            "Pro (Shizuku)",
            "Customize",
            "Utilities"
        )
        assertEquals(expectedOrder, ToolCategory.entries.map { it.title })
        assertEquals(
            listOf(ToolCategory.TRANSFER_SHARE, ToolCategory.APPS_PACKAGES, ToolCategory.NETWORK_PRIVACY),
            ToolCategory.entries.filter { it.isHero }
        )

        val tools = ToolRegistry.allTools
        assertTrue(tools.size >= 64)
        assertEquals(tools.size, tools.map { it.id }.toSet().size)
        ToolCategory.entries.forEach { cat ->
            assertTrue("Category $cat must not be empty", ToolRegistry.byCategory(cat).isNotEmpty())
        }
        assertEquals(ToolCategory.APPS_PACKAGES, ToolRegistry.findById("shizuku_debloater")?.category)
        assertEquals(ToolCategory.APPS_PACKAGES, ToolRegistry.findById("shizuku_freezer")?.category)
        assertEquals(ToolCategory.STORAGE_CLEANER, ToolRegistry.findById("junk_cleaner")?.category)
        assertEquals(ToolCategory.UTILITIES, ToolRegistry.findById("document_scanner")?.category)
        assertEquals(ToolCategory.UTILITIES, ToolRegistry.findById("price_tracker")?.category)
        assertEquals(ToolCategory.NETWORK_PRIVACY, ToolRegistry.findById("shizuku_firewall")?.category)
        assertEquals(ToolCategory.NETWORK_PRIVACY, ToolRegistry.findById("local_vpn_blocker")?.category)
        assertEquals(ToolCategory.CUSTOMIZE, ToolRegistry.findById("widgets")?.category)
        assertEquals(com.example.feature.dashboard.ToolTier.PRO, ToolRegistry.findById("shizuku_debloater")?.tier)
        assertEquals(com.example.feature.dashboard.ToolTier.PRO, ToolRegistry.findById("shizuku_freezer")?.tier)
        assertEquals(com.example.feature.dashboard.ToolTier.PRO, ToolRegistry.findById("shizuku_firewall")?.tier)
        assertEquals(13, com.example.data.local.AppDatabaseMigrations.ALL.size)
    }

    @Test
    fun widgetRegistry_andSettingsCategories_haveAllRequiredEntries() {
        assertEquals(12, WidgetRegistry.allWidgets.size)
        assertEquals(12, WidgetRegistry.allWidgets.map { it.id }.toSet().size)
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_STORAGE_CLEANER })
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_SCAN_PDF })
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_PRICE_TRACKER })

        val expectedSettings = listOf(
            "Appearance",
            "Display and performance",
            "Updates and notifications",
            "Apps and downloads",
            "Battery and device",
            "Network and privacy",
            "Storage and data",
            "Language",
            "About and community"
        )
        assertEquals(expectedSettings, SettingsCategory.entries.map { it.title })
    }

    @Test
    fun updateNotification_deduplicationIgnoreMuteAndQuietHoursWork() {
        val update = PendingAppUpdate(
            appId = "revanced-gmscore",
            packageName = "app.revanced.android.gms",
            appName = "ReVanced GmsCore",
            installedVersion = "0.3.1",
            latestVersion = "v0.3.2"
        )
        // First time: should notify
        assertTrue(AppUpdateNotificationManager.shouldNotifyForPending(listOf(update), emptyMap()))

        // Same version already notified: must NOT send duplicate
        val alreadyNotified = mapOf(
            update.packageName to AppUpdateStateEntity(
                packageName = update.packageName,
                appId = update.appId,
                appName = update.appName,
                lastNotifiedVersion = "0.3.2"
            )
        )
        assertFalse(AppUpdateNotificationManager.shouldNotifyForPending(listOf(update), alreadyNotified))

        // Newer version appears: should notify again
        val newerUpdate = update.copy(latestVersion = "v0.3.3")
        assertTrue(AppUpdateNotificationManager.shouldNotifyForPending(listOf(newerUpdate), alreadyNotified))

        // Ignored version & muted app suppression
        val ignoredState = AppUpdateStateEntity(
            packageName = update.packageName,
            appId = update.appId,
            appName = update.appName,
            ignoredVersion = "0.3.2"
        )
        assertTrue(AppUpdateNotificationManager.isSuppressed(ignoredState, "v0.3.2"))
        assertFalse(AppUpdateNotificationManager.isSuppressed(ignoredState, "v0.3.3"))

        val mutedState = ignoredState.copy(ignoredVersion = null, muted = true)
        assertTrue(AppUpdateNotificationManager.isSuppressed(mutedState, "v0.3.3"))

        // Overnight quiet hours (22:00 - 07:00)
        val quietSettings = UserSettings(quietHoursEnabled = true, quietHoursStartHour = 22, quietHoursEndHour = 7)
        assertTrue(AppUpdateNotificationManager.isWithinQuietHours(quietSettings, currentHour = 23))
        assertTrue(AppUpdateNotificationManager.isWithinQuietHours(quietSettings, currentHour = 3))
        assertFalse(AppUpdateNotificationManager.isWithinQuietHours(quietSettings, currentHour = 14))
    }

    @Test
    fun utilitiesHelpers_unitConversionAndHashingAreAccurate() {
        val f = UtilitiesExtendedViewModel.convertUnit(100.0, "Temperature", "°C", "°F")
        assertEquals(212.0, f, 0.01)

        val gbToMb = UtilitiesExtendedViewModel.convertUnit(1.0, "Data", "GB", "MB")
        assertEquals(1024.0, gbToMb, 0.01)

        val sha256 = UtilitiesExtendedViewModel.computeHash("A2Z DroidHub", "SHA-256")
        assertEquals(64, sha256.length)

        val (strength, bits) = UtilitiesExtendedViewModel.passwordStrengthLabel("A2z!9xQ#7LmP2@kR")
        assertTrue(bits >= 80)
        assertTrue(strength.contains("strong", ignoreCase = true))
    }

    @Test
    fun apkInstaller_mapsAllStatusesAndRanksAbisCleanly() {
        val conflict = com.example.feature.store.ApkDownloadInstallManager.mapInstallerFailure(
            status = android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT,
            statusMessage = "INSTALL_FAILED_UPDATE_INCOMPATIBLE",
            apkSizeBytes = 20L * 1024 * 1024
        )
        assertEquals(com.example.feature.store.InstallFailureType.CONFLICT, conflict.failureType)
        assertTrue(conflict.userMessage.contains("signature", ignoreCase = true))

        val downgrade = com.example.feature.store.ApkDownloadInstallManager.mapInstallerFailure(
            status = android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT,
            statusMessage = "INSTALL_FAILED_VERSION_DOWNGRADE",
            apkSizeBytes = 20L * 1024 * 1024
        )
        assertEquals(com.example.feature.store.InstallFailureType.VERSION_DOWNGRADE, downgrade.failureType)

        val storage = com.example.feature.store.ApkDownloadInstallManager.mapInstallerFailure(
            status = android.content.pm.PackageInstaller.STATUS_FAILURE_STORAGE,
            statusMessage = "INSTALL_FAILED_INSUFFICIENT_STORAGE",
            apkSizeBytes = 40L * 1024 * 1024
        )
        assertEquals(com.example.feature.store.InstallFailureType.STORAGE, storage.failureType)
        assertTrue(storage.neededStorageMb >= 80L)
        assertTrue(storage.userMessage.contains("MB"))

        val cancelled = com.example.feature.store.ApkDownloadInstallManager.mapInstallerFailure(
            status = android.content.pm.PackageInstaller.STATUS_FAILURE_ABORTED,
            statusMessage = null,
            apkSizeBytes = 10L * 1024 * 1024
        )
        assertEquals(com.example.feature.store.InstallFailureType.CANCELLED, cancelled.failureType)
        assertEquals("Install cancelled", cancelled.userMessage)

        val assets = listOf(
            com.example.data.remote.GitHubAssetDto(name = "app-x86_64.apk", size = 1000L, browserDownloadUrl = "https://github.com/a/b/x86_64.apk"),
            com.example.data.remote.GitHubAssetDto(name = "app-universal.apk", size = 2000L, browserDownloadUrl = "https://github.com/a/b/universal.apk"),
            com.example.data.remote.GitHubAssetDto(name = "app-arm64-v8a.apk", size = 1500L, browserDownloadUrl = "https://github.com/a/b/arm64.apk"),
            com.example.data.remote.GitHubAssetDto(name = "app-bundle.apks", size = 1800L, browserDownloadUrl = "https://github.com/a/b/bundle.apks")
        )
        val ranked = VersionComparator.rankApkAssets(assets, supportedAbis = arrayOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("app-arm64-v8a.apk", ranked[0].name)
        assertEquals("app-universal.apk", ranked[1].name)
        assertTrue(VersionComparator.isInstallableAssetName("release.apks"))
        assertTrue(VersionComparator.isInstallableAssetName("release.xapk"))
        assertTrue(VersionComparator.isInstallableAssetName("release.apkm"))
    }

    @Test
    fun transferPlainEta_andStateMachine_coverAllRequiredStates() {
        assertEquals("Almost done", com.example.feature.transfer.formatPlainEta(0L))
        assertEquals("Less than a minute left", com.example.feature.transfer.formatPlainEta(35L))
        assertEquals("About 2 minutes left", com.example.feature.transfer.formatPlainEta(110L))
        assertEquals(10, com.example.feature.transfer.TransferStage.entries.size)
        assertEquals(9, com.example.feature.transfer.CloneCategory.entries.size)
        assertEquals(5, com.example.feature.transfer.SendPickerTab.entries.size)
    }

    @Test
    fun automationRegistry_hasAllTriggersConditionsActionsTemplatesAndRoundTripsJson() {
        assertEquals(15, com.example.feature.automation.AutomationRegistry.triggers.size)
        assertEquals(6, com.example.feature.automation.AutomationRegistry.conditions.size)
        assertEquals(18, com.example.feature.automation.AutomationRegistry.actions.size)
        assertEquals(12, com.example.feature.automation.AutomationRegistry.readyMadeTemplates.size)

        val rule = com.example.feature.automation.AutomationRule(
            name = "Low battery saver",
            triggers = listOf(com.example.feature.automation.TriggerInstance("battery_level", mapOf("op" to "BELOW", "level" to "20"))),
            conditions = listOf(com.example.feature.automation.ConditionInstance("cond_charging", mapOf("charging" to "false"))),
            actions = listOf(com.example.feature.automation.ActionInstance("battery_saver", mapOf("enabled" to "true")))
        )
        val sentence = com.example.feature.automation.AutomationSerializer.buildPlainSentence(rule)
        assertTrue(sentence.contains("battery is below 20%"))
        assertTrue(sentence.contains("turn on Battery saver"))

        val exported = com.example.feature.automation.AutomationSerializer.exportRulesJson(listOf(rule))
        val imported = com.example.feature.automation.AutomationSerializer.importRulesJson(exported).getOrThrow()
        assertEquals(1, imported.size)
        assertEquals("Low battery saver", imported.first().name)
        assertEquals("battery_level", imported.first().triggers.first().typeId)
        assertEquals("battery_saver", imported.first().actions.first().typeId)
    }

    @Test
    fun transferNetworkUtils_filtersCellularAndVpnAndValidatesDirectSsid() {
        // Must ignore rmnet0 cellular & tun0 VPN and pick wlan0
        val mixed = listOf(
            "lo" to "127.0.0.1",
            "rmnet_data0" to "10.84.22.19",
            "tun0" to "10.0.0.2",
            "wlan0" to "192.168.1.45"
        )
        assertEquals("192.168.1.45", com.example.feature.transfer.TransferNetworkUtils.selectBestLocalWifiIp(mixed))

        // Cellular-only must return null so Quick Share automatically creates Direct Wi-Fi / Hotspot
        val cellularOnly = listOf(
            "rmnet_data0" to "10.84.22.19",
            "ccmni0" to "100.64.0.5",
            "tun0" to "10.8.0.2"
        )
        assertEquals(null, com.example.feature.transfer.TransferNetworkUtils.selectBestLocalWifiIp(cellularOnly))

        // Android 10+ Wi-Fi Direct SSID requires exactly 2 chars after DIRECT-
        assertTrue(com.example.feature.transfer.TransferNetworkUtils.isValidWifiDirectSsid("DIRECT-A2-DroidHub"))
        assertFalse(com.example.feature.transfer.TransferNetworkUtils.isValidWifiDirectSsid("DIRECT-A2Z-DroidHub"))
    }

    @Test
    fun acceptance_morpheYouTube_and_music_extractAssetVersionsNeverTag_andDetectUpdates() {
        val multiAssetRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "v2.4.0",
            name = "Patches v2.4.0",
            body = "Updated Morphe patches bundle.",
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "morphe-youtube-v21.35.448-arm64-v8a.apk",
                    size = 150_000_000L,
                    browserDownloadUrl = "https://github.com/MorpheApp/morphe-patches/releases/download/v2.4.0/morphe-youtube-v21.35.448-arm64-v8a.apk"
                ),
                com.example.data.remote.GitHubAssetDto(
                    name = "morphe-music-v9.35.54-arm64-v8a.apk",
                    size = 62_000_000L,
                    browserDownloadUrl = "https://github.com/MorpheApp/morphe-patches/releases/download/v2.4.0/morphe-music-v9.35.54-arm64-v8a.apk"
                )
            )
        )

        val appVersionRegex = "v?(\\d+\\.\\d+(?:\\.\\d+)+)"
        val ytAssetRegex = "(?i).*youtube(?!.*music).*\\.(?:apk|apks|xapk|apkm)$"
        val musicAssetRegex = "(?i).*(?:youtube[._-]?music|music).*\\.(?:apk|apks|xapk|apkm)$"

        val bestYt = VersionComparator.selectBestApkAsset(
            assets = multiAssetRelease.assets,
            keyword = "youtube",
            assetNameRegex = ytAssetRegex,
            supportedAbis = arrayOf("arm64-v8a")
        )
        assertEquals("morphe-youtube-v21.35.448-arm64-v8a.apk", bestYt?.name)

        val ytExtracted = VersionComparator.extractVersionFromSource(
            release = multiAssetRelease,
            bestAsset = bestYt,
            versionSource = "asset_name",
            versionRegexPattern = appVersionRegex,
            allAssets = multiAssetRelease.assets,
            assetNameRegexPattern = ytAssetRegex
        )
        assertEquals("21.35.448", ytExtracted.version)
        assertEquals(
            com.example.feature.store.VersionDecision.UPDATE_AVAILABLE,
            VersionComparator.evaluate(installedRaw = "21.30.216", remoteRaw = ytExtracted.version).decision
        )

        val bestMusic = VersionComparator.selectBestApkAsset(
            assets = multiAssetRelease.assets,
            keyword = "music",
            assetNameRegex = musicAssetRegex,
            supportedAbis = arrayOf("arm64-v8a")
        )
        assertEquals("morphe-music-v9.35.54-arm64-v8a.apk", bestMusic?.name)

        val musicExtracted = VersionComparator.extractVersionFromSource(
            release = multiAssetRelease,
            bestAsset = bestMusic,
            versionSource = "asset_name",
            versionRegexPattern = appVersionRegex,
            allAssets = multiAssetRelease.assets,
            assetNameRegexPattern = musicAssetRegex
        )
        assertEquals("9.35.54", musicExtracted.version)
        assertEquals(
            com.example.feature.store.VersionDecision.UPDATE_AVAILABLE,
            VersionComparator.evaluate(installedRaw = "9.30.53", remoteRaw = musicExtracted.version).decision
        )

        // Never use release.tagName as app version fallback when asset/title/notes have no match
        val tagOnlyRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "v2.4.0",
            name = "Automated build",
            body = "No app version here.",
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "morphe-youtube-release-arm64.apk",
                    size = 1000L,
                    browserDownloadUrl = "https://github.com/MorpheApp/morphe-patches/releases/download/v2.4.0/app.apk"
                )
            )
        )
        val noVersionExtracted = VersionComparator.extractVersionFromSource(
            release = tagOnlyRelease,
            bestAsset = tagOnlyRelease.assets.first(),
            versionSource = "asset_name",
            versionRegexPattern = appVersionRegex,
            allAssets = tagOnlyRelease.assets,
            assetNameRegexPattern = ytAssetRegex
        )
        assertEquals(null, noVersionExtracted.version)
        assertEquals("v2.4.0", noVersionExtracted.buildTag)
    }

    @Test
    fun acceptance_microGRe_devVersionParsingComparison_andChildNotificationIds() {
        val semverWithDevRegex = "v?(\\d+\\.\\d+(?:\\.\\d+)*(?:-(?:dev|devel|alpha|beta|rc|pre)[A-Za-z0-9.]*)?)"
        val microGRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "v7.4.1-dev.8",
            name = "MicroG RE 7.4.1-dev.8",
            prerelease = true,
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "MicroG-RE-v7.4.1-dev.8.apk",
                    size = 18_500_000L,
                    browserDownloadUrl = "https://github.com/MorpheApp/MicroG-RE/releases/download/v7.4.1-dev.8/MicroG-RE-v7.4.1-dev.8.apk"
                )
            )
        )
        val extracted = VersionComparator.extractVersionFromSource(
            release = microGRelease,
            bestAsset = microGRelease.assets.first(),
            versionSource = "asset_name",
            versionRegexPattern = semverWithDevRegex,
            allAssets = microGRelease.assets,
            assetNameRegexPattern = "(?i).*\\.apk$"
        )
        assertEquals("7.4.1-dev.8", extracted.version)
        assertEquals(
            com.example.feature.store.VersionDecision.UPDATE_AVAILABLE,
            VersionComparator.evaluate(installedRaw = "7.4.1-dev.6", remoteRaw = extracted.version).decision
        )
        assertEquals(
            com.example.feature.store.VersionDecision.UP_TO_DATE,
            VersionComparator.evaluate(installedRaw = "7.4.1-dev.8", remoteRaw = extracted.version).decision
        )
        assertEquals(
            com.example.feature.store.VersionDecision.UP_TO_DATE,
            VersionComparator.evaluate(installedRaw = "7.4.1", remoteRaw = extracted.version).decision
        )

        val id1 = AppUpdateNotificationManager.notificationIdForPackage("app.morphe.android.youtube")
        val id2 = AppUpdateNotificationManager.notificationIdForPackage("app.morphe.android.apps.youtube.music")
        assertTrue(id1 != id2)
        assertTrue(id1 != 5042 && id2 != 5042)
    }

    @Test
    fun jhcMorpheReleases_matchExactApkAssetsAndVersions() {
        val jhcYtRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "20261204",
            name = "YouTube Morphe v21.35.448",
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "youtube-morphe-v21.35.448-all.apk",
                    size = 152_000_000L,
                    browserDownloadUrl = "https://github.com/j-hc/revanced-magisk-module/releases/download/20261204/youtube-morphe-v21.35.448-all.apk"
                ),
                com.example.data.remote.GitHubAssetDto(
                    name = "youtube-revanced-v20.14.43-all.apk",
                    size = 148_000_000L,
                    browserDownloadUrl = "https://github.com/j-hc/revanced-magisk-module/releases/download/20261204/youtube-revanced-v20.14.43-all.apk"
                )
            )
        )
        val jhcMusicRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "20261204-music",
            name = "YT Music Morphe v9.35.54",
            assets = listOf(
                com.example.data.remote.GitHubAssetDto(
                    name = "music-morphe-v9.35.54-arm64-v8a.apk",
                    size = 64_000_000L,
                    browserDownloadUrl = "https://github.com/j-hc/revanced-magisk-module/releases/download/20261204-music/music-morphe-v9.35.54-arm64-v8a.apk"
                ),
                com.example.data.remote.GitHubAssetDto(
                    name = "music-morphe-v9.35.54-armeabi-v7a.apk",
                    size = 58_000_000L,
                    browserDownloadUrl = "https://github.com/j-hc/revanced-magisk-module/releases/download/20261204-music/music-morphe-v9.35.54-armeabi-v7a.apk"
                )
            )
        )

        val ytRegex = "(?i).*(?:youtube.*morphe|morphe.*youtube)(?!.*music).*\\.(?:apk|apks|xapk|apkm)$"
        val musicRegex = "(?i).*(?:music.*morphe|morphe.*music).*\\.(?:apk|apks|xapk|apkm)$"
        val verRegex = "v?(\\d+\\.\\d+(?:\\.\\d+)+)"

        val ytBest = VersionComparator.selectBestApkAsset(
            assets = jhcYtRelease.assets,
            keyword = "youtube-morphe",
            assetNameRegex = ytRegex,
            supportedAbis = arrayOf("arm64-v8a")
        )
        assertEquals("youtube-morphe-v21.35.448-all.apk", ytBest?.name)
        val ytVer = VersionComparator.extractVersionFromSource(
            release = jhcYtRelease,
            bestAsset = ytBest,
            versionSource = "asset_name",
            versionRegexPattern = verRegex,
            allAssets = jhcYtRelease.assets,
            assetNameRegexPattern = ytRegex
        )
        assertEquals("21.35.448", ytVer.version)
        assertEquals(
            com.example.feature.store.VersionDecision.UPDATE_AVAILABLE,
            VersionComparator.evaluate(installedRaw = "21.30.216", remoteRaw = ytVer.version).decision
        )

        val musicBest = VersionComparator.selectBestApkAsset(
            assets = jhcMusicRelease.assets,
            keyword = "music-morphe",
            assetNameRegex = musicRegex,
            supportedAbis = arrayOf("arm64-v8a")
        )
        assertEquals("music-morphe-v9.35.54-arm64-v8a.apk", musicBest?.name)
        val musicVer = VersionComparator.extractVersionFromSource(
            release = jhcMusicRelease,
            bestAsset = musicBest,
            versionSource = "asset_name",
            versionRegexPattern = verRegex,
            allAssets = jhcMusicRelease.assets,
            assetNameRegexPattern = musicRegex
        )
        assertEquals("9.35.54", musicVer.version)
    }

    @Test
    fun microGSelector_detectsMorpheMicroGReFromDevVersion() {
        val revancedEntity = com.example.data.local.CatalogAppEntity(
            id = "revanced-gmscore",
            name = "ReVanced GmsCore",
            packageName = "app.revanced.android.gms",
            githubRepo = "ReVanced/GmsCore",
            category = "MICROG",
            group = "MICROG",
            description = "ReVanced GmsCore",
            iconCode = "RG",
            isMicroG = true,
            latestVersion = "0.3.1.4.240913"
        )
        val morpheEntity = com.example.data.local.CatalogAppEntity(
            id = "morphe-microg-re",
            name = "Morphe MicroG-RE",
            packageName = "app.revanced.android.gms",
            githubRepo = "MorpheApp/MicroG-RE",
            category = "MICROG",
            group = "MICROG",
            description = "Morphe MicroG-RE",
            iconCode = "MR",
            isMicroG = true,
            latestVersion = "7.4.1-dev.8"
        )
        val catalogWithDev6 = listOf(
            com.example.feature.store.StoreAppItem(
                entity = revancedEntity,
                installedVersion = "7.4.1-dev.6",
                status = com.example.feature.store.AppInstallStatus.INSTALLED
            ),
            com.example.feature.store.StoreAppItem(
                entity = morpheEntity,
                installedVersion = "7.4.1-dev.6",
                status = com.example.feature.store.AppInstallStatus.UPDATE_AVAILABLE
            )
        )
        val (selectedId, _) = com.example.feature.store.MicroGSelector.resolveActiveId(
            allCatalog = catalogWithDev6,
            pref = com.example.data.local.MicroGPreferenceEntity(selectionMode = "AUTO")
        )
        assertEquals("morphe-microg-re", selectedId)

        val catalogWith03 = listOf(
            com.example.feature.store.StoreAppItem(
                entity = revancedEntity,
                installedVersion = "0.3.1.4.240913",
                status = com.example.feature.store.AppInstallStatus.INSTALLED
            ),
            com.example.feature.store.StoreAppItem(
                entity = morpheEntity,
                installedVersion = "0.3.1.4.240913",
                status = com.example.feature.store.AppInstallStatus.INSTALLED
            )
        )
        val (selectedRevancedId, _) = com.example.feature.store.MicroGSelector.resolveActiveId(
            allCatalog = catalogWith03,
            pref = com.example.data.local.MicroGPreferenceEntity(selectionMode = "AUTO")
        )
        assertEquals("revanced-gmscore", selectedRevancedId)
    }

    @Test
    fun storageCleanerRules_whatsappAgeDuplicatesAndProtectedPathsWork() {
        val rules = com.example.feature.tools.storage.StorageCleanerRules
        assertEquals(
            com.example.feature.tools.storage.CleanerItemCategory.WHATSAPP_VOICE,
            rules.classifyWhatsAppSubfolder("/storage/emulated/0/android/media/com.whatsapp/whatsapp/media/whatsapp voice notes/202601/ptt.opus")
        )
        assertEquals(
            com.example.feature.tools.storage.CleanerItemCategory.WHATSAPP_STATUS,
            rules.classifyWhatsAppSubfolder("/storage/emulated/0/whatsapp/media/.statuses/img.jpg")
        )
        val now = 1_800_000_000_000L
        assertTrue(rules.isOlderThanDays(now - 95L * rules.MS_PER_DAY, 90, now))
        assertFalse(rules.isOlderThanDays(now - 10L * rules.MS_PER_DAY, 90, now))

        val dupCandidates = listOf(
            com.example.feature.tools.storage.CleanerCandidateItem("1", "copy_old.jpg", "/a", 50_000L, 1000L, com.example.feature.tools.storage.CleanerItemCategory.DUPLICATE),
            com.example.feature.tools.storage.CleanerCandidateItem("2", "copy_new.jpg", "/b", 50_000L, 2000L, com.example.feature.tools.storage.CleanerItemCategory.DUPLICATE)
        )
        val grouped = rules.buildDuplicateGroups(dupCandidates) { "sha256-same" }
        assertEquals(2, grouped.size)
        // Newest copy stays locked/protected ("keep one")
        assertTrue(grouped.first { it.id == "2" }.isKeepOneProtected)
        assertFalse(grouped.first { it.id == "1" }.isKeepOneProtected)
    }

    @Test
    fun pdfRangeParser_validatesRangesAndRejectsInvalidInput() {
        val ok = com.example.feature.tools.scanner.PdfRangeParser.parsePageRanges("1-3, 5", totalPages = 6).getOrThrow()
        assertEquals(listOf(0, 1, 2, 4), ok)
        assertTrue(com.example.feature.tools.scanner.PdfRangeParser.parsePageRanges("4-2", totalPages = 6).isFailure)
        assertTrue(com.example.feature.tools.scanner.PdfRangeParser.parsePageRanges("8", totalPages = 6).isFailure)
    }

    @Test
    fun priceParsingAndAlertRules_parsesAllStoresAndPreventsDuplicateAlerts() {
        val rules = com.example.feature.tools.pricetracker.PriceParsingAndAlertRules
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.AMAZON, rules.detectPlatform("https://amzn.in/d/abc123"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.FLIPKART, rules.detectPlatform("https://www.flipkart.com/item/p/123"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.MEESHO, rules.detectPlatform("https://www.meesho.com/item/p/123"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.MYNTRA, rules.detectPlatform("https://www.myntra.com/shoes/123/buy"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.AJIO, rules.detectPlatform("https://www.ajio.com/item/p/123"))
        assertTrue(rules.isShoppingUrl("Check this deal: https://amzn.in/d/xyz987!"))
        assertFalse(rules.isShoppingUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))

        val fakeHtml = """
            <html><head>
            <script type="application/ld+json">
            {"@type":"Product","name":"Sony Headphones","offers":{"@type":"Offer","price":"14,990","priceCurrency":"INR","availability":"https://schema.org/InStock"}}
            </script>
            </head></html>
        """.trimIndent()
        val parsed = rules.parseFromHtmlDocument(fakeHtml, "https://www.amazon.in/dp/B001", com.example.feature.tools.pricetracker.ShoppingPlatform.AMAZON)
        assertNotNull(parsed)
        assertEquals("Sony Headphones", parsed?.title)
        assertEquals(14990.0, parsed?.price ?: 0.0, 0.01)

        val product = com.example.data.local.TrackedProductEntity(
            id = "p1",
            url = "https://www.amazon.in/dp/B001",
            resolvedUrl = "https://www.amazon.in/dp/B001",
            platform = "AMAZON",
            title = "Sony Headphones",
            currentPrice = 15000.0,
            targetPrice = 12000.0,
            alertMode = "TARGET_ONLY",
            lastNotifiedPrice = 12000.0
        )
        assertFalse(rules.shouldNotifyDrop(product, 14000.0)) // above target
        assertTrue(rules.shouldNotifyDrop(product, 11500.0)) // at/below target & new price
        assertFalse(rules.shouldNotifyDrop(product, 12000.0)) // already notified at this exact price
        assertEquals(20, rules.computeDropPercent(15000.0, 12000.0))
    }
}
