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
    fun toolRegistry_hasUniqueIdsAcrossAllSevenOrderedCategories() {
        val expectedOrder = listOf(
            "Device",
            "Battery and Charging",
            "Apps",
            "Network and Privacy",
            "Storage and Files",
            "Media and Camera",
            "Utilities",
            "Automation"
        )
        assertEquals(expectedOrder, ToolCategory.entries.map { it.title })

        val tools = ToolRegistry.allTools
        assertTrue(tools.size >= 60)
        assertEquals(tools.size, tools.map { it.id }.toSet().size)
        ToolCategory.entries.forEach { cat ->
            assertTrue("Category $cat must not be empty", ToolRegistry.byCategory(cat).isNotEmpty())
        }
        assertNotNull(ToolRegistry.findById("private_dns"))
        assertNotNull(ToolRegistry.findById("video_compressor"))
        assertNotNull(ToolRegistry.findById("ocr_scanner"))
    }

    @Test
    fun widgetRegistry_andSettingsCategories_haveAllRequiredEntries() {
        assertEquals(9, WidgetRegistry.allWidgets.size)
        assertEquals(9, WidgetRegistry.allWidgets.map { it.id }.toSet().size)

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
        assertEquals(17, com.example.feature.automation.AutomationRegistry.actions.size)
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
}
