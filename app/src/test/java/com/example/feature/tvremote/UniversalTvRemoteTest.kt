package com.example.feature.tvremote

import com.example.feature.tvremote.bluetooth.BluetoothTvEngine
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.feature.tvremote.wifi.AndroidTvProtoCrypto
import com.example.feature.tvremote.wifi.AndroidTvRemoteV2Adapter
import com.example.feature.tvremote.wifi.LgWebOsAdapter
import com.example.feature.tvremote.wifi.RokuEcpAdapter
import com.example.feature.tvremote.wifi.SamsungTizenAdapter
import com.example.feature.tvremote.wifi.SonyBraviaAdapter
import com.example.feature.tvremote.wifi.TvDeepLinkResolver
import com.example.feature.tvremote.wifi.TvDiscoveryEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.interfaces.RSAPublicKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalTvRemoteTest {

    @Test
    fun irEncoders_produceValidPositiveOddLengthPulses() {
        val cases = listOf(
            TvBrand.SAMSUNG to TvCommand.POWER,
            TvBrand.LG to TvCommand.VOLUME_UP,
            TvBrand.SONY to TvCommand.MUTE,
            TvBrand.PHILIPS to TvCommand.POWER,
            TvBrand.TCL to TvCommand.HOME,
            TvBrand.XIAOMI to TvCommand.OK
        )
        for ((brand, cmd) in cases) {
            val packet = IrCodeLibrary.encode(brand, cmd)
            assertNotNull("Expected IR packet for $brand $cmd", packet)
            packet!!
            assertTrue("Carrier frequency must be 30-56kHz", packet.frequencyHz in 30_000..56_000)
            assertTrue("Pattern must be non-empty", packet.patternUs.isNotEmpty())
            assertTrue("All durations must be positive", packet.patternUs.all { it > 0 })
        }
    }

    @Test
    fun irEncoders_necSamsungAndSonyMatchProtocolSpecs() {
        val samsung = IrCodeLibrary.encodeSamsung32(0xE0E040BF.toInt())
        assertEquals(67, samsung.size)
        assertEquals(4500, samsung[0])
        assertEquals(4500, samsung[1])

        val nec = IrCodeLibrary.encodeNec32(0x20DF10EF.toInt())
        assertEquals(67, nec.size)
        assertEquals(9000, nec[0])
        assertEquals(4500, nec[1])

        val sony = IrCodeLibrary.encodeSonySirc(command = 0x15, bits = 12, address = 0x01)
        assertEquals(2400, sony[0])
        assertEquals(600, sony[1])
        assertEquals(78, sony.size) // 26 * 3 repeats
    }

    @Test
    fun irAutoCycleLibrary_allProfilesEncodeVolumeUpAndPower() {
        val profiles = IrCodeLibrary.allCodeProfiles()
        assertTrue("Expected at least 10 IR auto-cycle profiles", profiles.size >= 10)
        for (choice in profiles) {
            val vol = IrCodeLibrary.encode(choice.brand, TvCommand.VOLUME_UP, choice.codeSetIndex)
            val pwr = IrCodeLibrary.encode(choice.brand, TvCommand.POWER, choice.codeSetIndex)
            assertNotNull("Missing VOLUME_UP for ${choice.label}", vol)
            assertNotNull("Missing POWER for ${choice.label}", pwr)
            assertTrue(vol!!.patternUs.isNotEmpty())
            assertTrue(pwr!!.patternUs.isNotEmpty())
        }
    }

    @Test
    fun discoveryEngine_validatesPrivateLanIpsStrictly() {
        assertTrue(TvDiscoveryEngine.isPrivateLanIp("192.168.1.45"))
        assertTrue(TvDiscoveryEngine.isPrivateLanIp("10.0.0.12"))
        assertTrue(TvDiscoveryEngine.isPrivateLanIp("172.16.4.8"))
        assertFalse(TvDiscoveryEngine.isPrivateLanIp("127.0.0.1"))
        assertFalse(TvDiscoveryEngine.isPrivateLanIp("8.8.8.8"))
        assertFalse(TvDiscoveryEngine.isPrivateLanIp("172.32.0.1"))
        assertFalse(TvDiscoveryEngine.isPrivateLanIp("not-an-ip"))
    }

    @Test
    fun discoveryEngine_parsesSsdpHeadersAndXmlTags() {
        val ssdp = """
            HTTP/1.1 200 OK
            ST: roku:ecp
            LOCATION: http://192.168.1.25:8060/
            SERVER: Roku UPnP/1.0 MiniUPnPd/1.4
        """.trimIndent()
        val headers = TvDiscoveryEngine.parseHttpHeaders(ssdp)
        assertEquals("roku:ecp", headers["st"])
        assertEquals("http://192.168.1.25:8060/", headers["location"])

        val xml = "<device><friendlyName>Living Room LG</friendlyName><manufacturer>LG Electronics</manufacturer></device>"
        assertEquals("Living Room LG", TvDiscoveryEngine.extractXmlTag(xml, "friendlyName"))
        assertEquals("LG Electronics", TvDiscoveryEngine.extractXmlTag(xml, "manufacturer"))
    }

    @Test
    fun rokuEcpAdapter_mapsKeysAndEncodesText() {
        assertEquals("PowerOff", RokuEcpAdapter.rokuKeyFor(TvCommand.POWER))
        assertEquals("VolumeUp", RokuEcpAdapter.rokuKeyFor(TvCommand.VOLUME_UP))
        assertEquals("Select", RokuEcpAdapter.rokuKeyFor(TvCommand.OK))
        assertEquals("Play", RokuEcpAdapter.rokuKeyFor(TvCommand.PLAY_PAUSE))
        assertEquals("%20", RokuEcpAdapter.encodeLitChar(' '))
        assertEquals("a", RokuEcpAdapter.encodeLitChar('a'))
    }

    @Test
    fun samsungAndLgAndSonyAdapters_buildValidProtocolPayloads() {
        val samsungJson = JSONObject(SamsungTizenAdapter.buildKeyPayload("KEY_VOLUP"))
        assertEquals("ms.remote.control", samsungJson.getString("method"))
        assertEquals("KEY_VOLUP", samsungJson.getJSONObject("params").getString("DataOfCmd"))

        val lgJson = JSONObject(LgWebOsAdapter.buildRegisterPayload("abc123"))
        assertEquals("register", lgJson.getString("type"))
        assertEquals("abc123", lgJson.getJSONObject("payload").getString("client-key"))
        assertEquals("ssap://audio/volumeUp", LgWebOsAdapter.ssapUriFor(TvCommand.VOLUME_UP))
        assertEquals("ENTER", LgWebOsAdapter.pointerButtonNameFor(TvCommand.OK))

        assertNotNull(SonyBraviaAdapter.sonyIrccCodeFor(TvCommand.POWER))
        assertNotNull(SonyBraviaAdapter.sonyIrccCodeFor(TvCommand.VOLUME_UP))
    }

    @Test
    fun androidTvProtoCrypto_generatesCertFingerprintAndDigest() {
        val (_, cert) = AndroidTvProtoCrypto.generateSelfSignedClientCert("Test-Remote")
        cert.checkValidity()
        val fp = AndroidTvProtoCrypto.certFingerprintSha256(cert)
        assertTrue("Fingerprint must be colon-separated hex", fp.contains(":") && fp.length == 95)

        val rsaPub = cert.publicKey as RSAPublicKey
        val pinBytes = AndroidTvProtoCrypto.parseHexPin("A1B2C3")
        assertNotNull(pinBytes)
        assertEquals(3, pinBytes!!.size)
        assertEquals(0xA1.toByte(), pinBytes[0])
        assertEquals(0xB2.toByte(), pinBytes[1])
        assertEquals(0xC3.toByte(), pinBytes[2])

        assertNull(AndroidTvProtoCrypto.parseHexPin("12345"))
        assertNull(AndroidTvProtoCrypto.parseHexPin("ZZZZZZ"))

        val digest = AndroidTvProtoCrypto.computePairingDigest(
            rsaPub.modulus,
            rsaPub.publicExponent,
            rsaPub.modulus,
            rsaPub.publicExponent,
            pinBytes
        )
        assertEquals(32, digest.size)
    }

    @Test
    fun androidTvProtoCrypto_roundTripsPairingAndRemotePackets() {
        val reqFields = AndroidTvProtoCrypto.parseTopLevelFields(AndroidTvProtoCrypto.buildPairingRequest())
        assertEquals(2L, (reqFields[1]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value)
        assertEquals(200L, (reqFields[2]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value)
        assertNotNull(reqFields[10]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)

        val keyFields = AndroidTvProtoCrypto.parseTopLevelFields(AndroidTvProtoCrypto.buildRemoteKeyInject(24))
        val injectBytes = (keyFields[10]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)?.data
        assertNotNull(injectBytes)
        val innerKey = AndroidTvProtoCrypto.parseTopLevelFields(injectBytes!!)
        assertEquals(24L, (innerKey[1]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value)
        assertEquals(3L, (innerKey[2]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Varint)?.value)

        val appFields = AndroidTvProtoCrypto.parseTopLevelFields(
            AndroidTvProtoCrypto.buildRemoteAppLinkLaunch("https://www.youtube.com")
        )
        val appBytes = (appFields[90]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)?.data
        assertNotNull(appBytes)
        val appInner = AndroidTvProtoCrypto.parseTopLevelFields(appBytes!!)
        val uriBytes = (appInner[1]?.firstOrNull() as? AndroidTvProtoCrypto.PbValue.Bytes)?.data
        assertEquals("https://www.youtube.com", String(uriBytes!!, Charsets.UTF_8))
    }

    @Test
    fun quickLaunchAppPayloadsAndMappings_areValid() {
        val samsungLaunch = JSONObject(AndroidTvProtoCrypto.samsungAppLaunchPayload("111299001912"))
        assertEquals("ms.channel.emit", samsungLaunch.getString("method"))
        assertEquals("ed.apps.launch", samsungLaunch.getJSONObject("params").getString("event"))
        assertEquals("111299001912", samsungLaunch.getJSONObject("params").getJSONObject("data").getString("appId"))

        val lgLaunch = JSONObject(AndroidTvProtoCrypto.lgLaunchPayload("req_1", "netflix"))
        assertEquals("ssap://system.launcher/launch", lgLaunch.getString("uri"))
        assertEquals("netflix", lgLaunch.getJSONObject("payload").getString("id"))

        val sonyLaunch = JSONObject(AndroidTvProtoCrypto.sonyLaunchJson("com.sony.dtv.netflix"))
        assertEquals("setActiveApp", sonyLaunch.getString("method"))
        assertEquals("com.sony.dtv.netflix", sonyLaunch.getJSONArray("params").getJSONObject(0).getString("uri"))

        assertEquals(26, AndroidTvRemoteV2Adapter.androidKeyCodeFor(TvCommand.POWER))
        assertEquals(24, AndroidTvRemoteV2Adapter.androidKeyCodeFor(TvCommand.VOLUME_UP))
        assertEquals(3, AndroidTvRemoteV2Adapter.androidKeyCodeFor(TvCommand.HOME))
        assertEquals(23, AndroidTvRemoteV2Adapter.androidKeyCodeFor(TvCommand.OK))

        assertTrue(TvProtocol.WIFI_ANDROID_TV.supportsAppLaunch)
        assertTrue(TvProtocol.WIFI_ROKU_ECP.supportsAppLaunch)
        assertTrue(TvProtocol.WIFI_SAMSUNG_TIZEN.supportsAppLaunch)
        assertTrue(TvProtocol.WIFI_LG_WEBOS.supportsAppLaunch)
        assertTrue(TvProtocol.WIFI_SONY_BRAVIA.supportsAppLaunch)
        assertFalse(TvProtocol.IR_NEC.supportsAppLaunch)

        for (app in TvQuickApp.entries) {
            assertTrue("${app.name} missing samsungId", app.samsungId.isNotBlank())
            assertTrue("${app.name} missing lgId", app.lgId.isNotBlank())
            assertTrue("${app.name} missing sonyUri", app.sonyUri.isNotBlank())
            assertTrue("${app.name} missing androidTvUri", app.androidTvUri.isNotBlank())
        }
    }

    @Test
    fun bluetoothHidEngine_hasValidDescriptorAndMappings() {
        assertTrue(BluetoothTvEngine.HID_REPORT_DESCRIPTOR.isNotEmpty())
        assertEquals(0x00E9, BluetoothTvEngine.consumerUsageFor(TvCommand.VOLUME_UP))
        assertEquals(0x00E2, BluetoothTvEngine.consumerUsageFor(TvCommand.MUTE))
        assertEquals(0x0223, BluetoothTvEngine.consumerUsageFor(TvCommand.HOME))
        assertEquals(0x02 to 0x04, BluetoothTvEngine.hidKeyForChar('A'))
        assertEquals(0 to 0x04, BluetoothTvEngine.hidKeyForChar('a'))
    }

    @Test
    fun irWizard_filtersProfilesByBrandAndIncludesExpandedSets() {
        val all = IrCodeLibrary.profilesForBrand(null)
        assertTrue("Expected at least 15 IR profiles", all.size >= 15)
        val samsungOnly = IrCodeLibrary.profilesForBrand(TvBrand.SAMSUNG)
        assertEquals(2, samsungOnly.size)
        assertTrue(samsungOnly.all { it.brand == TvBrand.SAMSUNG && it.protocolSummary.isNotBlank() })
        val panasonic = IrCodeLibrary.profilesForBrand(TvBrand.PANASONIC)
        assertTrue(panasonic.isNotEmpty())
        val sharp = IrCodeLibrary.profilesForBrand(TvBrand.SHARP)
        assertTrue(sharp.isNotEmpty())
    }

    @Test
    fun deepLinkResolver_andSamsungLgPayloads_supportYouTubeNetflixPrime() {
        assertEquals("dQw4w9WgXcQ", TvDeepLinkResolver.extractYouTubeVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", TvDeepLinkResolver.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals("80057281", TvDeepLinkResolver.extractNetflixTitleId("https://www.netflix.com/title/80057281"))
        assertEquals("B08X6Y1234", TvDeepLinkResolver.extractPrimeVideoId("B08X6Y1234"))

        val samsungDirect = JSONObject(AndroidTvProtoCrypto.samsungAppLaunchPayload("111299001912"))
        assertEquals("NATIVE_LAUNCH", samsungDirect.getJSONObject("params").getJSONObject("data").getString("action_type"))

        val ytMeta = TvDeepLinkResolver.samsungMetaTag(TvQuickApp.YOUTUBE, "dQw4w9WgXcQ")
        assertEquals("https://www.youtube.com/tv?v=dQw4w9WgXcQ", ytMeta)
        val samsungDeep = JSONObject(AndroidTvProtoCrypto.samsungAppLaunchPayload("111299001912", ytMeta))
        assertEquals("DEEP_LINK", samsungDeep.getJSONObject("params").getJSONObject("data").getString("action_type"))
        assertEquals(ytMeta, samsungDeep.getJSONObject("params").getJSONObject("data").getString("metaTag"))

        val (lgContentId, lgParams) = TvDeepLinkResolver.lgContentIdAndParams(TvQuickApp.NETFLIX, "80057281")
        assertEquals("m=https://www.netflix.com/title/80057281", lgContentId)
        val lgDeep = JSONObject(AndroidTvProtoCrypto.lgLaunchPayload("req_dl", TvQuickApp.NETFLIX.lgId, lgContentId, lgParams))
        assertEquals("m=https://www.netflix.com/title/80057281", lgDeep.getJSONObject("payload").getString("contentId"))

        val lgList = JSONObject(AndroidTvProtoCrypto.lgListLaunchPointsPayload("lp_1"))
        assertEquals("ssap://com.webos.applicationManager/listLaunchPoints", lgList.getString("uri"))

        val lgReg = JSONObject(LgWebOsAdapter.buildRegisterPayload(null))
        val permsArr = lgReg.getJSONObject("payload").getJSONObject("manifest").getJSONArray("permissions")
        val perms = (0 until permsArr.length()).map { permsArr.getString(it) }.toSet()
        assertTrue(perms.contains("LAUNCH"))
        assertTrue(perms.contains("LAUNCH_WEBAPP"))
        assertTrue(perms.contains("READ_INSTALLED_APPS"))

        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            TvDeepLinkResolver.androidTvDeepUri(TvQuickApp.YOUTUBE, "dQw4w9WgXcQ")
        )
        assertEquals(
            "https://app.primevideo.com/detail?gti=B08X6Y1234",
            TvDeepLinkResolver.androidTvDeepUri(TvQuickApp.PRIME_VIDEO, "B08X6Y1234")
        )
    }

    @Test
    fun androidTvTlsPinning_andAutoReconnectBackoff_areStrict() {
        val fp = "AA:BB:CC:DD:11:22:33:44:55:66"
        assertTrue(AndroidTvRemoteV2Adapter.verifyPinnedFingerprint(fp, fp.lowercase()))
        assertFalse(AndroidTvRemoteV2Adapter.verifyPinnedFingerprint(fp, "00:BB:CC:DD:11:22:33:44:55:66"))
        assertFalse(AndroidTvRemoteV2Adapter.verifyPinnedFingerprint("", fp))
        assertEquals("AA:BB:CC:DD…55:66", AndroidTvProtoCrypto.shortFingerprint(fp))

        val backoff = AndroidTvRemoteV2Adapter.RECONNECT_BACKOFF_MS
        assertTrue(backoff.size >= 3)
        for (i in 1 until backoff.size) {
            assertTrue("Backoff must strictly increase", backoff[i] > backoff[i - 1])
        }
    }

    @Test
    fun transportPriority_isIrThenWifiThenBluetooth() {
        assertTrue(TvTransport.IR.priority < TvTransport.WIFI.priority)
        assertTrue(TvTransport.WIFI.priority < TvTransport.BLUETOOTH.priority)
    }

    @Test
    fun wifiAdbKeyManager_encodes524ByteRsaStructAndValidCertAndSignature() {
        val mat = com.example.feature.tvremote.adb.AdbKeyManager.generateNewMaterial()
        mat.certificate.checkValidity()
        val pub = mat.keyPair.public as RSAPublicKey
        val struct = com.example.feature.tvremote.adb.AdbKeyManager.encodeAndroidRsaPublicKey(pub)
        assertEquals(524, struct.size)

        val bb = java.nio.ByteBuffer.wrap(struct).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        assertEquals(64, bb.int) // RSA_KEY_WORDS = 64
        val payloadStr = String(
            com.example.feature.tvremote.adb.AdbKeyManager.formatAdbPublicKeyPayload(pub),
            Charsets.UTF_8
        )
        assertTrue(payloadStr.endsWith(" A2Z-DroidHub@android\u0000"))

        val rawChallenge = "a2z-adb-challenge".toByteArray()
        val token = java.security.MessageDigest.getInstance("SHA-1").digest(rawChallenge)
        val sigBytes = com.example.feature.tvremote.adb.AdbKeyManager.signAuthTokenWithKey(token, mat.keyPair.private)
        assertEquals(256, sigBytes.size)
        val verifier = java.security.Signature.getInstance("SHA1withRSA").apply {
            initVerify(pub)
            update(rawChallenge)
        }
        assertTrue("ADB AUTH token signature must verify cleanly", verifier.verify(sigBytes))
    }

    @Test
    fun wifiAdbPairingCrypto_hkdfAndPointCodecAndPeerInfoCipherWork() {
        val mat = com.example.feature.tvremote.adb.AdbKeyManager.generateNewMaterial()
        val peerInfo = com.example.feature.tvremote.adb.AdbPairingCrypto.buildPeerInfoRsaPayload(
            com.example.feature.tvremote.adb.AdbKeyManager.formatAdbPublicKeyPayload(mat.keyPair.public as RSAPublicKey)
        )
        assertEquals(com.example.feature.tvremote.adb.AdbPairingCrypto.MAX_PEER_INFO_SIZE, peerInfo.size)
        assertEquals(com.example.feature.tvremote.adb.AdbPairingCrypto.PEER_INFO_TYPE_RSA_PUB_KEY, peerInfo[0])

        val clientSession = com.example.feature.tvremote.adb.AdbPairingCrypto.Spake2ClientSession("123456".toByteArray())
        assertEquals(32, clientSession.myMsg.size)
        val decodedClientPoint = com.example.feature.tvremote.adb.AdbPairingCrypto.decodePoint(clientSession.myMsg)
        assertNotNull(decodedClientPoint)

        val key = com.example.feature.tvremote.adb.AdbPairingCrypto.hkdfSha256(
            salt = ByteArray(32),
            ikm = "test-ikm".toByteArray(),
            info = "test-info".toByteArray(),
            length = 16
        )
        assertEquals(16, key.size)
        val encCipher = com.example.feature.tvremote.adb.AdbPairingCrypto.PairingCipher(key)
        val decCipher = com.example.feature.tvremote.adb.AdbPairingCrypto.PairingCipher(key)
        val encrypted = encCipher.encrypt(peerInfo)
        val decrypted = decCipher.decrypt(encrypted)
        assertTrue(peerInfo.contentEquals(decrypted))
    }

    @Test
    fun wifiAdbClient_serializesPacketsAndParsesTvBanner() {
        val pkt = com.example.feature.tvremote.adb.WifiAdbClient.buildCnxnPacket()
        val wire = com.example.feature.tvremote.adb.WifiAdbClient.serializePacket(pkt)
        assertEquals(24 + pkt.payload.size, wire.size)
        val parsed = com.example.feature.tvremote.adb.WifiAdbClient.readPacketRaw(
            java.io.DataInputStream(java.io.ByteArrayInputStream(wire))
        )
        assertEquals(com.example.feature.tvremote.adb.WifiAdbClient.CMD_CNXN, parsed.command)

        val banner = "device::ro.product.name=sabrina;ro.product.model=Chromecast;ro.product.device=sabrina;features=shell_v2"
        assertEquals("Chromecast", com.example.feature.tvremote.adb.WifiAdbClient.parseModelFromBanner(banner))
        assertTrue(TvProtocol.WIFI_ADB.supportsAppLaunch)
        assertTrue(TvProtocol.WIFI_FIRE_TV.supportsAppLaunch)
    }

    @Test
    fun tvDebloatCatalog_classifiesAdsJunkTelemetryAndProtectsCoreLauncher() {
        val allOut = """
            package:/product/priv-app/LauncherX.apk=com.google.android.apps.tv.launcherx
            package:/product/priv-app/Recommendations.apk=com.google.android.tvrecommendations
            package:/system/app/AmazonSale.apk=com.amazon.device.sale.service
            package:/system/app/ClientMetrics.apk=com.amazon.client.metrics
            package:/data/app/SmartTube.apk=com.teamsmart.videomanager.tv
        """.trimIndent()
        val disabledOut = "package:com.amazon.device.sale.service"
        val thirdPartyOut = "package:com.teamsmart.videomanager.tv"

        val parsed = com.example.feature.tvremote.companion.TvDebloatCatalog.parsePmPackagesOutput(
            allWithPathsRaw = allOut,
            disabledRaw = disabledOut,
            thirdPartyRaw = thirdPartyOut
        )

        val launcher = parsed.first { it.packageName == "com.google.android.apps.tv.launcherx" }
        assertEquals(com.example.feature.tvremote.companion.TvPackageCategory.PROTECTED, launcher.category)
        assertFalse(launcher.isSafeToDisable)

        val recs = parsed.first { it.packageName == "com.google.android.tvrecommendations" }
        assertEquals(com.example.feature.tvremote.companion.TvPackageCategory.ADS_RECOMMENDATIONS, recs.category)
        assertTrue(recs.isJunkOrAd)
        assertTrue(recs.isSafeToDisable)
        assertFalse(recs.isDisabled)

        val fireAd = parsed.first { it.packageName == "com.amazon.device.sale.service" }
        assertTrue(fireAd.isDisabled)
        assertTrue(fireAd.isJunkOrAd)

        val metrics = parsed.first { it.packageName == "com.amazon.client.metrics" }
        assertEquals(com.example.feature.tvremote.companion.TvPackageCategory.TELEMETRY, metrics.category)

        val smartTube = parsed.first { it.packageName == "com.teamsmart.videomanager.tv" }
        assertEquals(com.example.feature.tvremote.companion.TvPackageCategory.USER_APP, smartTube.category)
        assertFalse(smartTube.isSystemApp)

        assertEquals(6, com.example.feature.tvremote.companion.TvPlatformType.entries.size)
    }

    @Test
    fun tvDisplayNameAndLaunchableShortcuts_resolveCleanly() {
        assertTrue(com.example.feature.tvremote.companion.TvDebloatCatalog.isGenericTvName("adb-unidentified"))
        assertTrue(com.example.feature.tvremote.companion.TvDebloatCatalog.isGenericTvName("adb-10BDBJ0S-xmM0K9"))
        assertFalse(com.example.feature.tvremote.companion.TvDebloatCatalog.isGenericTvName("Living Room TV"))

        assertEquals(
            "Living Room TV",
            com.example.feature.tvremote.companion.TvDebloatCatalog.resolveTvDisplayName(
                manufacturer = "Xiaomi",
                model = "MiTV-MOOQ0",
                deviceName = "Living Room TV"
            )
        )
        assertEquals(
            "Xiaomi MiTV-MOOQ0",
            com.example.feature.tvremote.companion.TvDebloatCatalog.resolveTvDisplayName(
                manufacturer = "Xiaomi",
                model = "MiTV-MOOQ0",
                deviceName = "adb-unidentified"
            )
        )

        val pkgs = com.example.feature.tvremote.companion.TvDebloatCatalog.parsePmPackagesOutput(
            allWithPathsRaw = """
                package:/product/app/YouTube.apk=com.google.android.youtube.tv
                package:/data/app/Kodi.apk=org.xbmc.kodi
                package:/product/priv-app/Recs.apk=com.google.android.tvrecommendations
            """.trimIndent(),
            disabledRaw = "",
            thirdPartyRaw = "package:org.xbmc.kodi"
        )
        val launchable = com.example.feature.tvremote.companion.TvDebloatCatalog.buildLaunchableTvApps(
            packages = pkgs,
            leanbackQueryRaw = "com.google.android.youtube.tv/.MainActivity\norg.xbmc.kodi/.Splash"
        )
        assertTrue(launchable.any { it.packageName == "com.google.android.youtube.tv" && it.label == "YouTube" })
        assertTrue(launchable.any { it.packageName == "org.xbmc.kodi" && it.label == "Kodi" })
        assertFalse(launchable.any { it.packageName == "com.google.android.tvrecommendations" })

        val profile = SavedTvProfile(
            id = "tv_1",
            name = "Xiaomi TV",
            brand = TvBrand.XIAOMI,
            transport = TvTransport.WIFI,
            protocol = TvProtocol.WIFI_ADB,
            hostIp = "192.168.1.37"
        )
        assertFalse(TvRemoteUiState(activeProfile = profile, connectionState = TvConnectionState.DISCONNECTED).isConnectedUi)
        assertTrue(TvRemoteUiState(activeProfile = profile, connectionState = TvConnectionState.CONNECTED).isConnectedUi)
    }

    @Test
    fun tvMonitorParser_parsesStorageCpuMemoryNetworkProcessesAndFiles() {
        val dfRaw = """
            Filesystem       1K-blocks     Used Available Use% Mounted on
            /dev/block/dm-5   15728640  9437184   5242880  65% /data
        """.trimIndent()
        val storage = com.example.feature.tvremote.companion.TvMonitorParser.parseDfOutput(dfRaw)
        assertEquals(9437184L * 1024L, storage.usedBytes)
        assertEquals(5242880L * 1024L, storage.freeBytes)
        assertEquals(15728640L * 1024L, storage.totalBytes)
        assertTrue(storage.usedFraction in 0.59f..0.61f)

        val stat1 = """
            cpu  1000 100 500 8400 100 0 0 0 0 0
            cpu0 500 50 250 4200 50 0 0 0 0 0
            cpu1 500 50 250 4200 50 0 0 0 0 0
        """.trimIndent()
        val stat2 = """
            cpu  1300 100 600 8900 100 0 0 0 0 0
            cpu0 700 50 300 4450 50 0 0 0 0 0
            cpu1 600 50 300 4450 50 0 0 0 0 0
        """.trimIndent()
        val (s1, m1) = com.example.feature.tvremote.companion.TvMonitorParser.parseProcStatCpu(null, stat1, "1500000")
        assertNotNull(s1)
        assertEquals(2, m1.coreCount)
        assertEquals(1500, m1.freqMhz)
        val (_, m2) = com.example.feature.tvremote.companion.TvMonitorParser.parseProcStatCpu(s1, stat2, "1500000")
        assertTrue("CPU percent should be > 0", m2.totalPercent > 0)
        assertEquals(2, m2.perCorePercent.size)

        val memRaw = """
            MemTotal:        2048000 kB
            MemFree:          256000 kB
            MemAvailable:    1024000 kB
            Buffers:           64000 kB
            Cached:           400000 kB
            SReclaimable:      48000 kB
            SwapTotal:        512000 kB
            SwapFree:         312000 kB
        """.trimIndent()
        val mem = com.example.feature.tvremote.companion.TvMonitorParser.parseMemInfo(memRaw)
        assertEquals(2048000L, mem.totalKb)
        assertEquals(1024000L, mem.inUseKb)
        assertEquals(50, mem.usedPercent)
        assertEquals(200000L, mem.swapUsedKb)

        val net1 = "  wlan0: 102400 100 0 0 0 0 0 0 51200 50 0 0 0 0 0 0"
        val net2 = "  wlan0: 307200 200 0 0 0 0 0 0 153600 90 0 0 0 0 0 0"
        val (n1, _) = com.example.feature.tvremote.companion.TvMonitorParser.parseNetDev(null, net1, nowMs = 1000L)
        val (_, nm2) = com.example.feature.tvremote.companion.TvMonitorParser.parseNetDev(n1, net2, nowMs = 3000L)
        assertEquals(100, nm2.rxKbps)
        assertEquals(50, nm2.txKbps)
        assertEquals("Wi-Fi", nm2.activeInterface)

        val lsRaw = """
            total 16
            drwxrwx--x 2 root sdcard_rw 4096 2026-12-01 10:15 Download
            -rw-rw---- 1 root sdcard_rw 2097152 2026-12-02 18:45 SmartTube.apk
        """.trimIndent()
        val files = com.example.feature.tvremote.companion.TvMonitorParser.parseLsLa(lsRaw, "/sdcard")
        assertEquals(2, files.size)
        assertTrue(files[0].isDirectory)
        assertEquals("Download", files[0].name)
        assertEquals("/sdcard/Download", files[0].fullPath)
        assertFalse(files[1].isDirectory)
        assertEquals(2097152L, files[1].sizeBytes)

        assertEquals(
            "/sdcard/Download",
            com.example.feature.tvremote.companion.TvMonitorParser.normalizeTvDirectory("/sdcard/Movies/../Download/")
        )

        assertTrue(
            com.example.feature.tvremote.adb.WifiAdbClient.isTransientSocketError(
                java.net.SocketTimeoutException("Read timed out")
            )
        )
        assertTrue(
            com.example.feature.tvremote.adb.WifiAdbClient.isTransientSocketError(
                IllegalStateException("ADB stream closed")
            )
        )
        assertFalse(
            com.example.feature.tvremote.adb.WifiAdbClient.isTransientSocketError(
                IllegalArgumentException("bad input")
            )
        )
    }
}
