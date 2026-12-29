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
}
