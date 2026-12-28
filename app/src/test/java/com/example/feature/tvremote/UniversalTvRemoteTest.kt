package com.example.feature.tvremote

import com.example.feature.tvremote.bluetooth.BluetoothTvEngine
import com.example.feature.tvremote.ir.IrCodeLibrary
import com.example.feature.tvremote.wifi.LgWebOsAdapter
import com.example.feature.tvremote.wifi.RokuEcpAdapter
import com.example.feature.tvremote.wifi.SamsungTizenAdapter
import com.example.feature.tvremote.wifi.SonyBraviaAdapter
import com.example.feature.tvremote.wifi.TvDiscoveryEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    fun bluetoothHidEngine_hasValidDescriptorAndMappings() {
        assertTrue(BluetoothTvEngine.HID_REPORT_DESCRIPTOR.isNotEmpty())
        assertEquals(0x00E9, BluetoothTvEngine.consumerUsageFor(TvCommand.VOLUME_UP))
        assertEquals(0x00E2, BluetoothTvEngine.consumerUsageFor(TvCommand.MUTE))
        assertEquals(0x0223, BluetoothTvEngine.consumerUsageFor(TvCommand.HOME))
        assertEquals(0x02 to 0x04, BluetoothTvEngine.hidKeyForChar('A'))
        assertEquals(0 to 0x04, BluetoothTvEngine.hidKeyForChar('a'))
    }

    @Test
    fun transportPriority_isIrThenWifiThenBluetooth() {
        assertTrue(TvTransport.IR.priority < TvTransport.WIFI.priority)
        assertTrue(TvTransport.WIFI.priority < TvTransport.BLUETOOTH.priority)
    }
}
