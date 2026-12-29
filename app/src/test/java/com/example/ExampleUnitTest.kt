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
import org.junit.Assert.assertNull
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
            "Apps & Manager",
            "Network and Privacy",
            "Device and Health",
            "Battery and Power",
            "Storage and Cleaner",
            "Media and Downloader",
            "Automation and Gaming",
            "Pro (Shizuku)",
            "Root & LSPosed",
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
        assertTrue("Every tool must have a non-blank subCategory", tools.all { it.subCategory.isNotBlank() })
        ToolCategory.entries.forEach { cat ->
            assertTrue("Category $cat must not be empty", ToolRegistry.byCategory(cat).isNotEmpty())
            assertTrue("Category $cat must define sub-categories", ToolRegistry.subCategoriesFor(cat).isNotEmpty())
        }
        assertEquals("App Store", ToolRegistry.findById("apps_store")?.name)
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
        assertNull(ToolRegistry.findById("ott_movies"))
        assertEquals(21, com.example.data.local.AppDatabaseMigrations.ALL.size)

        val defaultSettings = UserSettings()
        assertFalse("Recent history must default to OFF for privacy", defaultSettings.saveRecentHistory)
        assertFalse("First-run permissions start incomplete on fresh install", defaultSettings.firstRunPermissionsCompleted)
    }

    @Test
    fun widgetRegistry_andSettingsCategories_haveAllRequiredEntries() {
        assertEquals(13, WidgetRegistry.allWidgets.size)
        assertEquals(13, WidgetRegistry.allWidgets.map { it.id }.toSet().size)
        assertEquals(
            "App Store (Open Source)",
            WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_APP_UPDATES }?.name
        )
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_STORAGE_CLEANER })
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_SCAN_PDF })
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_PRICE_TRACKER })
        assertNotNull(WidgetRegistry.allWidgets.firstOrNull { it.id == WidgetRegistry.ID_EDGE_PANEL })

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

        val sharedUserConflict = com.example.feature.store.ApkDownloadInstallManager.mapInstallerFailure(
            status = android.content.pm.PackageInstaller.STATUS_FAILURE_CONFLICT,
            statusMessage = "INSTALL_FAILED_SHARED_USER_INCOMPATIBLE: Reconcile failed: Package com.termux.api has no signatures that match those in shared user com.termux; ignoring!",
            apkSizeBytes = 4L * 1024 * 1024
        )
        assertEquals(com.example.feature.store.InstallFailureType.CONFLICT, sharedUserConflict.failureType)
        assertEquals("com.termux", sharedUserConflict.sharedUserConflictPackage)
        assertTrue(sharedUserConflict.userMessage.contains("com.termux"))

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
            VersionComparator.evaluate(
                installedRaw = "7.4.1-dev.6",
                remoteRaw = extracted.version,
                allowBetaDev = true
            ).decision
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
    fun vancedToCatalog_matchesAllStableVancedToAndGmsCoreAndPreservesOpenSourceApps() {
        val catalog = com.example.feature.store.StoreRepository.BUNDLED_CATALOG_FALLBACK
        val ytAndMicroG = catalog.filter { it.group == "YOUTUBE" || it.group == "MICROG" || it.isMicroG }
        assertEquals(25, ytAndMicroG.size)
        val vancedToItems = ytAndMicroG.filter { it.githubRepo == "vancedto/vanced.to" && it.repo == "vancedto/vanced.to" }
        assertEquals(24, vancedToItems.size)
        val gmsCoreItem = ytAndMicroG.firstOrNull { it.id == "revanced-gmscore" }
        assertNotNull(gmsCoreItem)
        assertEquals("ReVanced/GmsCore", gmsCoreItem!!.githubRepo)
        assertEquals("app.revanced.android.gms", gmsCoreItem.packageName)

        val ids = ytAndMicroG.map { it.id }.toSet()
        assertTrue(
            ids.containsAll(
                listOf(
                    "vancedto-manager-plus", "vancedto-microg-re", "revanced-gmscore",
                    "morphe-youtube", "morphe-youtube-music",
                    "revanced-youtube", "revanced-youtube-music",
                    "anddea-youtube", "anddea-youtube-music",
                    "reseam-youtube", "reseam-youtube-music",
                    "vancedto-smarttube", "morphe-reddit", "reseam-instagram-clone",
                    "piko-instagram", "reseam-threads", "vancedto-twitter",
                    "vancedto-tiktok", "reseam-twitch", "reseam-messenger",
                    "vancedto-google-photos", "vancedto-discord", "vancedto-maps",
                    "vancedto-solid-explorer", "vancedto-firefox"
                )
            )
        )
        assertEquals(catalog.size, catalog.map { it.packageName }.toSet().size)
        assertTrue(catalog.none { it.githubRepo.contains("j-hc", ignoreCase = true) })
        assertTrue(catalog.none { it.githubRepo.equals("MorpheApp/MicroG-RE", ignoreCase = true) })
        assertTrue(catalog.none { it.githubRepo.equals("microg/GmsCore", ignoreCase = true) })

        val essentialsIds = catalog.filter { it.group == "ESSENTIALS" }.map { it.id }.toSet()
        assertTrue(
            essentialsIds.containsAll(
                listOf("newpipe", "fdroid", "droidify", "obtainium", "aegis", "bitwarden", "brave", "termux", "vlc", "libretube", "seal", "telegram-foss")
            )
        )

        val microGReItem = com.example.feature.store.StoreAppItem(
            entity = com.example.data.local.CatalogAppEntity(
                id = "vancedto-microg-re",
                name = "MicroG-RE (v8+ Morphe)",
                packageName = "app.morphe.android.gms",
                githubRepo = "vancedto/vanced.to",
                category = "System & Core",
                group = "MICROG",
                description = "MicroG-RE from vanced.to",
                iconCode = "MR",
                isMicroG = true,
                latestVersion = "8.0.1"
            ),
            installedVersion = null,
            status = com.example.feature.store.AppInstallStatus.NOT_INSTALLED
        )
        val revancedGmsStoreItem = com.example.feature.store.StoreAppItem(
            entity = com.example.data.local.CatalogAppEntity(
                id = "revanced-gmscore",
                name = "MicroG (ReVanced GmsCore)",
                packageName = "app.revanced.android.gms",
                githubRepo = "ReVanced/GmsCore",
                category = "System & Core",
                group = "MICROG",
                description = "ReVanced GmsCore",
                iconCode = "MG",
                isMicroG = true,
                latestVersion = "0.3.13.2.250932"
            ),
            installedVersion = "7.6.3-dev.6",
            status = com.example.feature.store.AppInstallStatus.UPDATE_AVAILABLE
        )
        val (selectedAuto, _) = com.example.feature.store.MicroGSelector.resolveActiveId(
            allCatalog = listOf(microGReItem, revancedGmsStoreItem),
            pref = com.example.data.local.MicroGPreferenceEntity(selectionMode = "AUTO")
        )
        assertEquals("vancedto-microg-re", selectedAuto)

        val (selectedManualGms, _) = com.example.feature.store.MicroGSelector.resolveActiveId(
            allCatalog = listOf(microGReItem, revancedGmsStoreItem),
            pref = com.example.data.local.MicroGPreferenceEntity(
                selectionMode = "MANUAL",
                selectedMicroGId = "revanced-gmscore"
            )
        )
        assertEquals("revanced-gmscore", selectedManualGms)
    }

    @Test
    fun vancedToReleases_sortNewestFirstAndPickStableHighestPatchApk() {
        val outOfOrder = listOf(
            com.example.data.remote.GitHubReleaseDto(tagName = "2026-9", publishedAt = "2026-02-23T13:11:37Z", assets = emptyList()),
            com.example.data.remote.GitHubReleaseDto(tagName = "2026-44", publishedAt = "2026-10-26T09:53:20Z", assets = emptyList()),
            com.example.data.remote.GitHubReleaseDto(tagName = "2026-52", publishedAt = "2026-12-21T21:11:13Z", assets = emptyList())
        )
        val sorted = com.example.feature.store.MicroGSelector.sortReleasesNewestFirst("vancedto", "vanced.to", outOfOrder)
        assertEquals(listOf("2026-52", "2026-44", "2026-9"), sorted.map { it.tagName })

        val catalogById = com.example.feature.store.StoreRepository.BUNDLED_CATALOG_FALLBACK.associateBy { it.id }
        val release53Assets = listOf(
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.google.android.youtube_arm64v8a_v21.35.448_cli2.8.0_p2.8.0.1_c98a04d887.apk", 118_813_785L, "https://example/1"),
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.google.android.youtube_arm64v8a_v21.35.448_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", 119_161_945L, "https://example/2"),
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.google.android.youtube_arm64v8a_v21.35.448_cli2.9.0.1_p2.8.0.apk", 119_202_905L, "https://example/3"),
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.google.android.apps.youtube.music_arm64v8a_v9.35.54_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", 78_854_212L, "https://example/4"),
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.google.android.apps.youtube.music_armeabiv7a_v9.35.54_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", 73_541_846L, "https://example/5"),
            com.example.data.remote.GitHubAssetDto("vanced.to_morphe_com.reddit.frontpage_arm64v8a_v2026.40.0_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", 92_028_557L, "https://example/6"),
            com.example.data.remote.GitHubAssetDto("vanced.to_vanced_microgre_arm64v8a_v7.6.3-dev.6.apk", 46_270_451L, "https://example/7"),
            com.example.data.remote.GitHubAssetDto("vanced.to_vanced_microgre_arm64v8a_v8.0.2-dev.9.apk", 47_358_705L, "https://example/8"),
            com.example.data.remote.GitHubAssetDto("vanced.to_vanced_microgre_arm64v8a_v8.0.1.apk", 47_358_705L, "https://example/9"),
            com.example.data.remote.GitHubAssetDto("vanced.to_vanced_microgre_armeabiv7a_v8.0.1.apk", 45_126_401L, "https://example/10"),
            com.example.data.remote.GitHubAssetDto("vanced.to_revanced-r_com.google.android.youtube_arm64v8a_v21.35.448_cli6.1.0_p1.2.0.apk", 121_000_000L, "https://example/11"),
            com.example.data.remote.GitHubAssetDto("vanced.to_smarttube_v32.99.apk", 44_000_000L, "https://example/12"),
            com.example.data.remote.GitHubAssetDto("vanced.to_reseam_com.twitter.android_v12.46.1-prod.01_cli5.0.0_p1.0.0.apk", 82_000_000L, "https://example/13"),
            com.example.data.remote.GitHubAssetDto("vanced.to_venusisjaded_com.discord_v351.11_cli5.0.0_p1.0.0.apk", 95_000_000L, "https://example/14")
        )
        val release44Assets = listOf(
            com.example.data.remote.GitHubAssetDto("vanced.to_revanced_manager_plus_v3.6.22.apk", 2_468_272L, "https://example/m1"),
            com.example.data.remote.GitHubAssetDto("vanced.to_revanced_manager_plus_v3.6.25.apk", 2_477_424L, "https://example/m2")
        )

        val ytBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("morphe-youtube").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_morphe_com.google.android.youtube_arm64v8a_v21.35.448_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", ytBest?.name)

        val revancedYtBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("revanced-youtube").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_revanced-r_com.google.android.youtube_arm64v8a_v21.35.448_cli6.1.0_p1.2.0.apk", revancedYtBest?.name)

        val ytmBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("morphe-youtube-music").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_morphe_com.google.android.apps.youtube.music_arm64v8a_v9.35.54_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", ytmBest?.name)

        val microGBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("vancedto-microg-re").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_vanced_microgre_arm64v8a_v8.0.1.apk", microGBest?.name)

        val smartTubeBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("vancedto-smarttube").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_smarttube_v32.99.apk", smartTubeBest?.name)
        val smartTubeVer = VersionComparator.extractVersionFromSource(
            release = com.example.data.remote.GitHubReleaseDto(tagName = "2026-51", assets = release53Assets),
            bestAsset = smartTubeBest,
            versionSource = "asset_name",
            versionRegexPattern = catalogById.getValue("vancedto-smarttube").appVersionRegex,
            allAssets = release53Assets,
            assetNameRegexPattern = catalogById.getValue("vancedto-smarttube").assetNameRegex
        )
        assertEquals("32.99", smartTubeVer.version)

        val redditBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("morphe-reddit").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_morphe_com.reddit.frontpage_arm64v8a_v2026.40.0_cli2.9.0.1_p2.8.0.5_cc94337c44.apk", redditBest?.name)

        val twitterBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("vancedto-twitter").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_reseam_com.twitter.android_v12.46.1-prod.01_cli5.0.0_p1.0.0.apk", twitterBest?.name)

        val discordBest = VersionComparator.selectBestApkAsset(
            assets = release53Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("vancedto-discord").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_venusisjaded_com.discord_v351.11_cli5.0.0_p1.0.0.apk", discordBest?.name)

        val mgrBest = VersionComparator.selectBestApkAsset(
            assets = release44Assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("vancedto-manager-plus").assetNameRegex,
            preferStable = true
        )
        assertEquals("vanced.to_revanced_manager_plus_v3.6.25.apk", mgrBest?.name)

        val mgrExt = VersionComparator.extractVersionFromSource(
            release = com.example.data.remote.GitHubReleaseDto(tagName = "2026-44", assets = release44Assets),
            bestAsset = mgrBest,
            versionSource = "asset_name",
            versionRegexPattern = catalogById.getValue("vancedto-manager-plus").appVersionRegex,
            allAssets = release44Assets,
            assetNameRegexPattern = catalogById.getValue("vancedto-manager-plus").assetNameRegex
        )
        assertEquals("3.6.25", mgrExt.version)

        val microGExt = VersionComparator.extractVersionFromSource(
            release = com.example.data.remote.GitHubReleaseDto(tagName = "2026-53", assets = release53Assets),
            bestAsset = microGBest,
            versionSource = "asset_name",
            versionRegexPattern = catalogById.getValue("vancedto-microg-re").appVersionRegex,
            allAssets = release53Assets,
            assetNameRegexPattern = catalogById.getValue("vancedto-microg-re").assetNameRegex
        )
        assertEquals("8.0.1", microGExt.version)

        // Verify ReVanced/GmsCore filters out prereleases and -hw-signed builds
        val gmsPreRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "v0.3.13.3.250932",
            prerelease = true,
            assets = listOf(
                com.example.data.remote.GitHubAssetDto("app.revanced.android.gms-250932005-signed.apk", 35_000_000L, "https://example/gms-pre")
            )
        )
        val gmsStableRelease = com.example.data.remote.GitHubReleaseDto(
            tagName = "v0.3.13.2.250932",
            prerelease = false,
            assets = listOf(
                com.example.data.remote.GitHubAssetDto("app.revanced.android.gms-250932004-hw-signed.apk", 34_000_000L, "https://example/gms-hw"),
                com.example.data.remote.GitHubAssetDto("app.revanced.android.gms-250932004-signed.apk", 34_500_000L, "https://example/gms-std")
            )
        )
        assertFalse(
            com.example.feature.store.ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = "app.revanced.android.gms",
                tagName = gmsPreRelease.tagName,
                releaseName = gmsPreRelease.name,
                assetName = gmsPreRelease.assets.first().name,
                extractedVersion = "0.3.13.3.250932",
                prerelease = true,
                draft = false,
                allowBetaDev = false
            )
        )
        val gmsBest = VersionComparator.selectBestApkAsset(
            assets = gmsStableRelease.assets,
            supportedAbis = arrayOf("arm64-v8a"),
            assetNameRegex = catalogById.getValue("revanced-gmscore").assetNameRegex,
            preferStable = true
        )
        assertEquals("app.revanced.android.gms-250932004-signed.apk", gmsBest?.name)
    }

    @Test
    fun appDownloaderCategoryFilters_classifyVideoUtilitiesAndOpenSourceCorrectly() {
        val catalog = com.example.feature.store.StoreRepository.BUNDLED_CATALOG_FALLBACK.map { dto ->
            com.example.feature.store.StoreAppItem(
                entity = com.example.data.local.CatalogAppEntity(
                    id = dto.id,
                    name = dto.name,
                    packageName = dto.packageName,
                    githubRepo = dto.githubRepo,
                    category = dto.category,
                    group = dto.group,
                    description = dto.description,
                    iconCode = dto.iconCode,
                    isMicroG = dto.isMicroG
                ),
                installedVersion = null,
                status = com.example.feature.store.AppInstallStatus.NOT_INSTALLED
            )
        }
        val byId = catalog.associateBy { it.entity.id }

        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("morphe-youtube"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-smarttube"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("reseam-twitch"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("newpipe"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vlc"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("termux"), com.example.feature.store.AppDownloaderCategory.VIDEO))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-manager-plus"), com.example.feature.store.AppDownloaderCategory.VIDEO))

        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("termux"), com.example.feature.store.AppDownloaderCategory.UTILITIES))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("droidify"), com.example.feature.store.AppDownloaderCategory.UTILITIES))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-microg-re"), com.example.feature.store.AppDownloaderCategory.UTILITIES))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("revanced-gmscore"), com.example.feature.store.AppDownloaderCategory.UTILITIES))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-manager-plus"), com.example.feature.store.AppDownloaderCategory.UTILITIES))

        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("newpipe"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
        assertTrue(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("bitwarden"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("morphe-youtube"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-microg-re"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("revanced-gmscore"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
        assertFalse(com.example.feature.store.matchesAppDownloaderCategory(byId.getValue("vancedto-smarttube"), com.example.feature.store.AppDownloaderCategory.OPEN_SOURCE))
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
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.CROMA, rules.detectPlatform("https://www.croma.com/sony-wh-1000xm5/p/262563"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.RELIANCE_DIGITAL, rules.detectPlatform("https://www.reliancedigital.in/apple-ipad/p/493665"))
        assertEquals(com.example.feature.tools.pricetracker.ShoppingPlatform.TATA_CLIQ, rules.detectPlatform("https://www.tatacliq.com/watch/p-mp00000001"))
        assertEquals(
            com.example.feature.tools.pricetracker.ShoppingPlatform.OTHER,
            rules.detectPlatform("https://www.nykaa.com/serum/p/123")
        )
        assertTrue(rules.isShoppingUrl("Check this deal: https://amzn.in/d/xyz987!"))
        assertTrue(rules.isShoppingUrl("https://www.croma.com/apple-airpods/p/301222"))
        assertFalse(rules.isShoppingUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(14990.0, rules.parsePriceText("₹14,990") ?: 0.0, 0.01)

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
        assertFalse(rules.shouldNotifyDrop(product, 14000.0, alertsEnabled = true)) // above target
        assertTrue(rules.shouldNotifyDrop(product, 11500.0, alertsEnabled = true)) // at/below target & new price
        assertFalse(rules.shouldNotifyDrop(product, 12000.0, alertsEnabled = true)) // already notified at this exact price
        assertEquals(20, rules.computeDropPercent(15000.0, 12000.0))
    }

    @Test
    fun priceTracker_rangeFiltersAlertModesAndSearchParsing() {
        val rules = com.example.feature.tools.pricetracker.PriceParsingAndAlertRules

        val sigProduct = com.example.data.local.TrackedProductEntity(
            id = "p2",
            url = "https://www.croma.com/p/123",
            resolvedUrl = "https://www.croma.com/p/123",
            platform = "CROMA",
            title = "Croma TV",
            currentPrice = 20000.0,
            significantDropPct = 15,
            alertMode = "SIGNIFICANT_CHANGE"
        )
        assertFalse(rules.evaluateAlert(sigProduct, 19000.0, alertsEnabled = true).shouldNotify) // 5% < 15%
        val bigDrop = rules.evaluateAlert(sigProduct, 16000.0, alertsEnabled = true) // 20% >= 15%
        assertTrue(bigDrop.shouldNotify)
        assertTrue(bigDrop.isSignificantDrop)
        assertEquals(20, rules.computeDropPercent(20000.0, 16000.0))

        val pausedProduct = sigProduct.copy(isPaused = true)
        assertFalse(rules.evaluateAlert(pausedProduct, 14000.0, alertsEnabled = true).shouldNotify)

        val now = 2_000_000_000_000L
        val dayMs = 24L * 60L * 60L * 1000L
        val history = listOf(
            com.example.data.local.PricePointEntity(1L, "p2", 25000.0, now - 40L * dayMs),
            com.example.data.local.PricePointEntity(2L, "p2", 22000.0, now - 10L * dayMs),
            com.example.data.local.PricePointEntity(3L, "p2", 21000.0, now - 3L * dayMs),
            com.example.data.local.PricePointEntity(4L, "p2", 19500.0, now - 2L * 60L * 60L * 1000L)
        )
        assertEquals(1, rules.filterHistoryByRange(history, com.example.feature.tools.pricetracker.PriceHistoryRange.DAILY, now).size)
        assertEquals(2, rules.filterHistoryByRange(history, com.example.feature.tools.pricetracker.PriceHistoryRange.WEEKLY, now).size)
        assertEquals(3, rules.filterHistoryByRange(history, com.example.feature.tools.pricetracker.PriceHistoryRange.MONTHLY, now).size)
        assertEquals(4, rules.filterHistoryByRange(history, com.example.feature.tools.pricetracker.PriceHistoryRange.ALL_TIME, now).size)
    }

    @Test
    fun discountEngine_extractsMrpVerifiesOffersAndCalculatesPayablePrice() {
        val engine = com.example.feature.tools.pricetracker.PriceDiscountEngine
        val html = """
            <html><body>
            <div>M.R.P.: ₹24,990</div>
            <div>Save ₹1,000 coupon on product page</div>
            <div>Flat ₹1,500 instant discount on HDFC Bank Credit Card</div>
            <div>Use code SAVE500</div>
            </body></html>
        """.trimIndent()

        val sellingPrice = 14_990.0
        val mrp = 24_990.0
        val offers = engine.extractOffersFromHtml(
            html = html,
            platform = com.example.feature.tools.pricetracker.ShoppingPlatform.AMAZON,
            currentPrice = sellingPrice,
            originalPrice = mrp
        )
        assertTrue(offers.any { it.verifiedOnPage })
        assertTrue(offers.any { it.couponCode == "SAVE500" })

        val summary = engine.calculateEffectivePrice(
            com.example.feature.tools.pricetracker.EffectivePriceInput(
                mrp = mrp,
                salePrice = sellingPrice,
                couponValue = 1000.0,
                couponIsPercent = false,
                bankDiscountPct = 10.0,
                bankMaxCap = 1500.0
            )
        )
        assertTrue(summary.finalPayablePrice < sellingPrice)
        assertTrue(summary.totalExtraSavings >= 2300.0)

        val json = engine.toJson(offers)
        val roundTrip = engine.fromJson(json)
        assertEquals(offers.size, roundTrip.size)
        assertEquals(offers.first().title, roundTrip.first().title)
    }

    @Test
    fun apkAnalyzer_imageConverter_hashVerifier_websiteSafety_andDiagnosticsWork() {
        // 1. ToolRegistry includes net-new tools without duplicates
        assertEquals(com.example.feature.tools.ToolCategory.APPS_PACKAGES, ToolRegistry.findById("apk_analyzer")?.category)
        assertEquals(com.example.feature.tools.ToolCategory.MEDIA_DOWNLOADER, ToolRegistry.findById("image_converter")?.category)

        // 2. ApkAnalyzerEngine pure helpers
        val hex = com.example.feature.tools.apps.ApkAnalyzerEngine.formatFingerprintHex(byteArrayOf(0x0A, 0xFF.toByte(), 0x10))
        assertEquals("0A:FF:10", hex)
        assertTrue(com.example.feature.tools.apps.ApkAnalyzerEngine.isDangerousPermission("android.permission.CAMERA"))
        assertFalse(com.example.feature.tools.apps.ApkAnalyzerEngine.isDangerousPermission("android.permission.INTERNET"))
        val secFlags = com.example.feature.tools.apps.ApkAnalyzerEngine.decodeSecurityFlags(
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE or android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP
        )
        assertTrue(secFlags.debuggable)
        assertTrue(secFlags.allowBackup)
        assertFalse(secFlags.isSystemApp)

        // 3. ImageConverterEngine size delta
        assertEquals(40, com.example.feature.tools.storage.ImageConverterEngine.computeSizeDeltaPercent(1000L, 600L))
        assertEquals(-25, com.example.feature.tools.storage.ImageConverterEngine.computeSizeDeltaPercent(1000L, 1250L))

        // 4. File Hash Generator & Verifier (CRC32 + MD5 + SHA-1 + SHA-256)
        val payload = "A2Z-DroidHub-Hash-Payload".toByteArray(Charsets.UTF_8)
        val hashReport = UtilitiesExtendedViewModel.computeStreamHashes(
            java.io.ByteArrayInputStream(payload),
            fileName = "test.bin",
            knownSizeBytes = payload.size.toLong()
        )
        assertEquals(8, hashReport.crc32.length)
        assertEquals(32, hashReport.md5.length)
        assertEquals(40, hashReport.sha1.length)
        assertEquals(64, hashReport.sha256.length)
        assertEquals("SHA-256", UtilitiesExtendedViewModel.matchHashAlgorithm(hashReport, hashReport.sha256.uppercase()))
        assertEquals("MD5", UtilitiesExtendedViewModel.matchHashAlgorithm(hashReport, hashReport.md5))
        assertEquals("CRC32", UtilitiesExtendedViewModel.matchHashAlgorithm(hashReport, hashReport.crc32))
        assertEquals(null, UtilitiesExtendedViewModel.matchHashAlgorithm(hashReport, "0000deadbeef"))

        // 5. Website Safety Analyzer
        val riskyWarnings = com.example.feature.tools.network.WebsiteSafetyAnalyzer.inspectUrlHeuristics("http://user@192.168.1.10/login.zip")
        assertTrue(riskyWarnings.size >= 3)
        val (riskyScore, riskyVerdict) = com.example.feature.tools.network.WebsiteSafetyAnalyzer.computeSafetyScore(
            usesHttps = false,
            warnings = riskyWarnings,
            presentHeaders = emptyList(),
            certValidDaysRemaining = -1L
        )
        assertTrue(riskyScore < 45)
        assertEquals("HIGH RISK", riskyVerdict)

        val (safeScore, safeVerdict) = com.example.feature.tools.network.WebsiteSafetyAnalyzer.computeSafetyScore(
            usesHttps = true,
            warnings = emptyList(),
            presentHeaders = listOf("Strict-Transport-Security", "X-Content-Type-Options"),
            certValidDaysRemaining = 90L
        )
        assertEquals(100, safeScore)
        assertEquals("SAFE", safeVerdict)

        // 6. Direct HTTP Download Fallback detection
        assertTrue(com.example.feature.downloader.MediaPlatformDetector.isDirectDownloadFileUrl("https://example.com/builds/app-release.apk?v=2"))
        assertTrue(com.example.feature.downloader.MediaPlatformDetector.isDirectDownloadFileUrl("https://cdn.site.org/archive.zip"))
        assertFalse(com.example.feature.downloader.MediaPlatformDetector.isDirectDownloadFileUrl("https://example.com/article.html"))

        // 7. Diagnostic Dual Temperature & Severity Helpers
        assertEquals(95.0f, com.example.feature.home.DiagnosticTemperatureHelper.celsiusToFahrenheit(35.0f), 0.01f)
        assertEquals("35.0 °C / 95.0 °F", com.example.feature.home.DiagnosticTemperatureHelper.formatTempDual(35.0f))
        assertEquals("Cool", com.example.feature.home.DiagnosticTemperatureHelper.thermalSeverity(22.0f))
        assertEquals("Normal", com.example.feature.home.DiagnosticTemperatureHelper.thermalSeverity(32.0f))
        assertEquals("Warm", com.example.feature.home.DiagnosticTemperatureHelper.thermalSeverity(40.0f))
        assertEquals("Hot", com.example.feature.home.DiagnosticTemperatureHelper.thermalSeverity(46.0f))
        assertEquals("Critical", com.example.feature.home.DiagnosticTemperatureHelper.thermalSeverity(52.0f))
    }

    @Test
    fun morpheSettingsPreset_containsValid57OptionsJson() {
        val moshi = com.squareup.moshi.Moshi.Builder().build()
        val type = com.squareup.moshi.Types.newParameterizedType(
            Map::class.java,
            String::class.java,
            Any::class.java
        )
        val adapter = moshi.adapter<Map<String, Any?>>(type)
        val raw = com.example.feature.store.MorpheSettingsPreset.SETTINGS_JSON
        val json = adapter.fromJson(raw)
        assertNotNull(json)
        val map = json!!
        fun str(key: String) = map.getValue(key) as String
        fun bool(key: String) = map.getValue(key) as Boolean
        fun lng(key: String) = (map.getValue(key) as Number).toLong()
        fun num(key: String) = (map.getValue(key) as Number).toInt()

        assertEquals(57, map.size)
        assertEquals("both_enabled", str("auto_captions_style"))
        assertTrue(bool("auto_translate_additional_languages"))
        assertTrue(bool("bypass_image_region_restrictions"))
        assertTrue(bool("captions_in_pip"))
        assertEquals("large", str("change_form_factor"))
        assertEquals("original", str("custom_branding_icon"))
        assertEquals("original", str("custom_branding_notification_icon"))
        assertEquals("original", str("custom_seekbar_thumb_scale_type"))
        assertTrue(bool("disable_hdr_video"))
        assertTrue(bool("disable_precise_seeking_gesture"))
        assertTrue(bool("disable_shorts_resuming_on_startup"))
        assertTrue(bool("download_force_4k"))
        assertTrue(bool("external_downloader_overlay_button"))
        assertFalse(bool("feed_download_flyout_button"))
        assertFalse(bool("force_original_audio"))
        assertEquals("premium", str("header_logo"))
        assertTrue(bool("hide_autoplay_button"))
        assertTrue(bool("hide_cast_button"))
        assertTrue(bool("hide_clip_button"))
        assertTrue(bool("hide_comments_button"))
        assertTrue(bool("hide_horizontal_shelves"))
        assertTrue(bool("hide_player_flyout_watch_in_vr"))
        assertTrue(bool("hide_remix_button"))
        assertTrue(bool("hide_shorts_ai_button"))
        assertTrue(bool("hide_shorts_auto_dubbed_label"))
        assertFalse(bool("hide_shorts_effect_button"))
        assertFalse(bool("hide_shorts_hashtag_button"))
        assertTrue(bool("hide_shorts_history"))
        assertTrue(bool("hide_shorts_home"))
        assertFalse(bool("hide_shorts_info_panel"))
        assertTrue(bool("hide_shorts_notifications"))
        assertFalse(bool("hide_shorts_preview_comment"))
        assertTrue(bool("hide_shorts_remix_button"))
        assertTrue(bool("hide_shorts_search"))
        assertFalse(bool("hide_shorts_search_suggestions"))
        assertFalse(bool("hide_shorts_tagged_products"))
        assertFalse(bool("hide_shorts_upcoming_button"))
        assertTrue(bool("hide_toolbar_cast_button"))
        assertTrue(bool("playlist_hide_removal_snackbar"))
        assertEquals("morphe", str("queue_type"))
        assertTrue(bool("ryd_dislike_percentage"))
        assertEquals(37242305L, lng("sb_local_time_saved_milliseconds"))
        assertEquals(2139, num("sb_local_time_saved_number_segments"))
        assertEquals("skip", str("sb_music_offtopic"))
        assertTrue(bool("sb_video_length_without_segments"))
        assertFalse(bool("shorts_autoplay_background"))
        assertTrue(bool("shorts_disable_background_playback"))
        assertEquals("morphe_color", str("splash_screen_style"))
        assertTrue(bool("spoof_app_version"))
        assertEquals("android_vr_experimental", str("spoof_video_streams_client_type"))
        assertTrue(bool("swap_create_with_notifications_button"))
        assertEquals("#FFFFFFFF", str("swipe_overlay_progress_brightness_color"))
        assertEquals("#FFFFFFFF", str("swipe_overlay_progress_volume_color"))
        assertEquals(22, num("swipe_text_overlay_size"))
        assertEquals("classic_youtube", str("theme_color_dark"))
        assertEquals("avc", str("video_codec"))
        assertEquals(1080, num("video_quality_default_wifi"))
        assertTrue(raw.contains("\"sb_local_time_saved_milliseconds\": 37242305,"))
        assertTrue(raw.contains("\"sb_local_time_saved_number_segments\": 2139,"))
        assertTrue(raw.contains("\"swipe_text_overlay_size\": 22,"))
        assertTrue(raw.contains("\"video_quality_default_wifi\": 1080"))
    }

    @Test
    fun selfUpdate_modesAndLiteSwitchSelectionWork() {
        assertEquals(4, com.example.feature.selfupdate.SelfUpdateMode.entries.size)
        val defaultState = com.example.feature.selfupdate.SelfUpdateUiState()
        assertEquals(com.example.feature.selfupdate.SelfUpdateMode.DOWNLOAD_WIFI_ASK, defaultState.mode)
        assertTrue(defaultState.wifiOnly)
        assertFalse(defaultState.chargingOnly)
        assertFalse(defaultState.includeBeta)

        val releases = listOf(
            com.example.data.remote.GitHubReleaseDto(
                tagName = "v2.2.0",
                name = "v2.2.0",
                assets = listOf(
                    com.example.data.remote.GitHubAssetDto(
                        name = "A2Z-DroidHub-lite.apk",
                        size = 45_000_000L,
                        browserDownloadUrl = "https://github.com/princemdaakif/A2Z-DroidHub/releases/download/v2.2.0/A2Z-DroidHub-lite.apk"
                    ),
                    com.example.data.remote.GitHubAssetDto(
                        name = "A2Z-DroidHub-full.apk",
                        size = 46_000_000L,
                        browserDownloadUrl = "https://github.com/princemdaakif/A2Z-DroidHub/releases/download/v2.2.0/A2Z-DroidHub-full.apk"
                    ),
                    com.example.data.remote.GitHubAssetDto(
                        name = "SHA256SUMS.txt",
                        size = 200L,
                        browserDownloadUrl = "https://github.com/princemdaakif/A2Z-DroidHub/releases/download/v2.2.0/SHA256SUMS.txt"
                    )
                )
            )
        )

        // Normal update strictly requires higher versionCode
        val sameVerNormal = com.example.feature.selfupdate.SelfUpdateVerifier.selectBestUpdate(
            releases = releases,
            installedVersionCode = 20200000,
            includeBeta = false,
            isFullFlavor = true,
            allowSameVersion = false
        )
        assertEquals(null, sameVerNormal)

        // Switch to Lite allows same versionCode and picks A2Z-DroidHub-lite.apk
        val switchToLite = com.example.feature.selfupdate.SelfUpdateVerifier.selectBestUpdate(
            releases = releases,
            installedVersionCode = 20200000,
            includeBeta = false,
            isFullFlavor = false,
            allowSameVersion = true
        )
        assertNotNull(switchToLite)
        assertEquals("A2Z-DroidHub-lite.apk", switchToLite?.assetName)
        assertEquals("Lite", switchToLite?.flavorLabel)
        assertEquals(20200000, switchToLite?.versionCode)
    }

    @Test
    fun pdfToolkit_hasAllRequiredToolsAndUniqueIds() {
        val allTools = com.example.feature.tools.scanner.PdfToolId.entries
        assertTrue(allTools.size >= 18)
        assertEquals(allTools.size, allTools.map { it.key }.toSet().size)
        assertNotNull(com.example.feature.tools.scanner.PdfToolId.fromKey("merge_pdf"))
        assertNotNull(com.example.feature.tools.scanner.PdfToolId.fromKey("csv_excel_to_pdf"))
        assertNotNull(com.example.feature.tools.scanner.PdfToolId.fromKey("pdf_to_excel"))
        assertNotNull(com.example.feature.tools.scanner.PdfToolId.fromKey("resize_jpg"))
    }

    @Test
    fun storeInstallGuard_releasesImmediatelyForRetryAndMigration21To22Exists() {
        val guard = com.example.core.network.ActionIdempotencyGuard
        val key = "store_install_test_retry"
        guard.clearAll()
        assertTrue(guard.tryAcquire(key, cooldownMs = 2_000L, nowMs = 1_000L))
        assertFalse(guard.tryAcquire(key, cooldownMs = 2_000L, nowMs = 1_500L))
        guard.release(key)
        assertTrue(guard.tryAcquire(key, cooldownMs = 2_000L, nowMs = 1_500L))
        guard.release(key)

        val mig = com.example.data.local.AppDatabaseMigrations.MIGRATION_21_22
        assertEquals(21, mig.startVersion)
        assertEquals(22, mig.endVersion)
    }

    @Test
    fun storeFixes_termuxStableAllowed_aliasesPresent_andInstallActionAligned() {
        // Termux official GitHub stable APKs carry "+github-debug_" in their filename
        assertTrue(
            com.example.feature.store.ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = "com.termux",
                tagName = "v0.118.3",
                releaseName = "v0.118.3",
                assetName = "termux-app_v0.118.3+github-debug_arm64-v8a.apk",
                extractedVersion = "0.118.3",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
        // Termux add-ons on GitHub (e.g. com.termux.api) carry "+github.debug" in stable APKs
        assertTrue(
            com.example.feature.store.ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = "com.termux.api",
                tagName = "v0.54.1",
                releaseName = "v0.54.1",
                assetName = "termux-api-app_v0.54.1+github.debug.apk",
                extractedVersion = "0.54.1",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )
        // Real Termux prereleases/beta must still be rejected on the stable channel
        assertFalse(
            com.example.feature.store.ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = "com.termux",
                tagName = "v0.119.0-beta.2",
                releaseName = "v0.119.0-beta.2",
                assetName = "termux-app_v0.119.0-beta.2+github-debug_arm64-v8a.apk",
                extractedVersion = "0.119.0-beta.2",
                prerelease = true,
                draft = false,
                allowBetaDev = false
            )
        )
        // Other apps with "debug" APK filenames must still be blocked on stable channel
        assertFalse(
            com.example.feature.store.ReleaseChannelFilter.isReleaseAllowedForPackage(
                packageName = "org.schabi.newpipe",
                tagName = "v0.27.5",
                releaseName = "v0.27.5",
                assetName = "NewPipe_v0.27.5-debug.apk",
                extractedVersion = "0.27.5",
                prerelease = false,
                draft = false,
                allowBetaDev = false
            )
        )

        // MicroG-RE (app.morphe.android.gms) must NOT alias legacy app.revanced.android.gms
        // so MicroG-RE can install side-by-side without marking legacy MicroG as already satisfying it.
        val microGAliases = com.example.feature.store.PackageAliasHelper.aliasesFor("app.morphe.android.gms")
        assertFalse(microGAliases.contains("app.revanced.android.gms"))
        assertFalse(com.example.feature.store.PackageAliasHelper.aliasesFor("app.revanced.android.gms").contains("app.morphe.android.gms"))

        // Obtainium F-Droid alias is covered
        assertTrue(
            com.example.feature.store.PackageAliasHelper.aliasesFor("dev.imranr.obtainium")
                .contains("dev.imranr.obtainium.fdroid")
        )

        // InstallResultReceiver action matches the app's package prefix
        assertTrue(
            com.example.feature.store.InstallResultReceiver.ACTION_INSTALL_RESULT
                .startsWith("com.deviceinfo.yfrxwb.")
        )
    }
}

