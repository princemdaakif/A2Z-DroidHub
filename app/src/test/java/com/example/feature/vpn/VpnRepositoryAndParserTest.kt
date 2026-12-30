package com.example.feature.vpn

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VpnRepositoryAndParserTest {

    @Test
    fun countryCodeToFlagEmoji_convertsIsoCodesAndFallbacksCleanly() {
        assertEquals("🇯🇵", VpnCountryUtils.countryCodeToFlagEmoji("JP"))
        assertEquals("🇺🇸", VpnCountryUtils.countryCodeToFlagEmoji("us"))
        assertEquals("🇩🇪", VpnCountryUtils.countryCodeToFlagEmoji("DE"))
        assertEquals("🌐", VpnCountryUtils.countryCodeToFlagEmoji("XX"))
        assertEquals("🌐", VpnCountryUtils.countryCodeToFlagEmoji(""))
        assertEquals("🌐", VpnCountryUtils.countryCodeToFlagEmoji("INVALID"))
    }

    @Test
    fun normalizeCountryName_shortensLongNamesAndPreservesStandardNames() {
        assertEquals("South Korea", VpnCountryUtils.normalizeCountryName("KR", "Korea Republic of"))
        assertEquals("Vietnam", VpnCountryUtils.normalizeCountryName("VN", "Viet Nam"))
        assertEquals("United States", VpnCountryUtils.normalizeCountryName("US", "United States"))
        assertEquals("Japan", VpnCountryUtils.normalizeCountryName("JP", "Japan"))
    }

    @Test
    fun sanitizeForOpenVpn3_stripsDesktopDirectivesPreservesCertsAndAddsDnsFallback() {
        val raw = """
            client
            dev tun
            proto tcp
            remote 203.0.113.10 443
            resolv-retry infinite
            nobind
            persist-key
            persist-tun
            block-outside-dns
            up /etc/openvpn/update-resolv-conf
            down /etc/openvpn/update-resolv-conf
            <ca>
            -----BEGIN CERTIFICATE-----
            MIIFakeCertBody==
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent().replace("\n", "\r\n")

        val sanitized = VpnConfigSanitizer.sanitizeForOpenVpn3(raw)

        assertFalse(sanitized.contains("block-outside-dns"))
        assertFalse(sanitized.contains("update-resolv-conf"))
        assertFalse(sanitized.contains("persist-key"))
        assertFalse(sanitized.contains("\r"))
        assertTrue(sanitized.contains("resolv-retry 10"))
        assertTrue(sanitized.contains("dhcp-option DNS 1.1.1.1"))
        assertTrue(sanitized.contains("<ca>"))
        assertTrue(sanitized.contains("MIIFakeCertBody=="))
        assertTrue(sanitized.contains("remote 203.0.113.10 443"))
    }

    @Test
    fun buildCustomServerFromOvpn_extractsEndpointAndRejectsIncompleteProfiles() {
        val validOvpn = """
            client
            dev tun
            proto udp
            remote 198.51.100.42 1194
            <ca>
            -----BEGIN CERTIFICATE-----
            ABC
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()

        val parsed = VpnConfigSanitizer.buildCustomServerFromOvpn(validOvpn, "work_SG_node.ovpn")
        assertNotNull(parsed)
        assertEquals("198.51.100.42", parsed!!.ip)
        assertEquals(1194, parsed.port)
        assertEquals("UDP", parsed.proto)
        assertEquals("SG", parsed.countryShort)
        assertTrue(parsed.isCustom)

        val invalid = VpnConfigSanitizer.buildCustomServerFromOvpn("client\ndev tun\n", "broken.ovpn")
        assertNull(invalid)
    }

    @Test
    fun parseVpnGateCsv_parsesCountriesFlagsDeduplicatesIpsAndSkipsComments() {
        val jpOvpnB64 = VpnConfigSanitizer.encodeConfigToBase64(
            "client\ndev tun\nproto tcp\nremote 192.0.2.10 443\n<ca>\nCERT\n</ca>"
        )
        val usOvpnB64 = VpnConfigSanitizer.encodeConfigToBase64(
            "client\ndev tun\nproto udp\nremote 198.51.100.20 1195\n<ca>\nCERT\n</ca>"
        )

        val csv = """
            *vpn_servers
            #HostName,IP,Score,Ping,Speed,CountryLong,CountryShort,NumVpnSessions,Uptime,TotalUsers,TotalTraffic,LogType,Operator,Message,OpenVPN_ConfigData_Base64
            vpn-jp-1,192.0.2.10,500000,18,120000000,Japan,JP,42,3600000,1000,99999999,2weeks,UnivJP,,$jpOvpnB64
            vpn-jp-dup,192.0.2.10,100000,25,10000000,Japan,JP,10,100000,100,1000,2weeks,DupOp,,$jpOvpnB64
            vpn-us-1,198.51.100.20,400000,45,85000000,United States,US,19,2000000,800,8888888,2weeks,OpUS,,$usOvpnB64
            bad-short-row,1.2.3.4,10
            *
        """.trimIndent()

        val parsed = VpnServerRepository.parseVpnGateCsv(csv)
        assertEquals(2, parsed.size)

        val jp = parsed.first { it.countryShort == "JP" }
        assertEquals(500000L, jp.score)
        assertEquals("🇯🇵", jp.flagEmoji)
        assertEquals(443, jp.port)
        assertEquals("TCP", jp.proto)

        val us = parsed.first { it.countryShort == "US" }
        assertEquals("🇺🇸", us.flagEmoji)
        assertEquals(1195, us.port)
        assertEquals("UDP", us.proto)
    }

    @Test
    fun groupByCountry_groupsAndFiltersBySearchRegionAndFavorites() {
        val b64 = VpnConfigSanitizer.encodeConfigToBase64("client\nremote 1.1.1.1 443\n<ca>\nX\n</ca>")
        val servers = listOf(
            sampleServer("jp1", "10.0.0.1", "Japan", "JP", ping = 14, speed = 90_000_000L, b64 = b64),
            sampleServer("jp2", "10.0.0.2", "Japan", "JP", ping = 35, speed = 150_000_000L, b64 = b64),
            sampleServer("de1", "10.0.0.3", "Germany", "DE", ping = 60, speed = 110_000_000L, b64 = b64),
            sampleServer("us1", "10.0.0.4", "United States", "US", ping = 80, speed = 70_000_000L, b64 = b64)
        )

        val repo = createTestRepo()
        val allGroups = repo.groupByCountry(
            servers = servers,
            filterMode = VpnFilterMode.ALL,
            favoriteIds = setOf("de1"),
            searchQuery = "",
            regionFilter = VpnRegion.ALL
        )
        assertEquals(3, allGroups.size)
        assertEquals("JP", allGroups.first().countryCode)
        assertEquals(2, allGroups.first().servers.size)

        val europeOnly = repo.groupByCountry(
            servers = servers,
            filterMode = VpnFilterMode.ALL,
            favoriteIds = emptySet(),
            searchQuery = "",
            regionFilter = VpnRegion.EUROPE
        )
        assertEquals(1, europeOnly.size)
        assertEquals("DE", europeOnly.single().countryCode)

        val favOnly = repo.groupByCountry(
            servers = servers,
            filterMode = VpnFilterMode.FAVORITES,
            favoriteIds = setOf("de1"),
            searchQuery = "germ",
            regionFilter = VpnRegion.ALL
        )
        assertEquals(1, favOnly.size)
        assertEquals("🇩🇪", favOnly.single().flagEmoji)
    }

    @Test
    fun sanitizeForOpenVpn3_injectsLegacyCbcFallbackBeforeInlineCerts() {
        val raw = """
            client
            dev tun
            proto tcp
            remote 198.51.100.77 443
            cipher AES-128-CBC
            auth SHA1
            <ca>
            CERTBODY
            </ca>
        """.trimIndent()

        val sanitized = VpnConfigSanitizer.sanitizeForOpenVpn3(raw)
        val dataCiphersLine = sanitized.lineSequence().firstOrNull { it.startsWith("data-ciphers ") }
        val fallbackLine = sanitized.lineSequence().firstOrNull { it.startsWith("data-ciphers-fallback ") }
        assertNotNull(dataCiphersLine)
        assertTrue(dataCiphersLine!!.contains("AES-128-CBC"))
        assertEquals("data-ciphers-fallback AES-128-CBC", fallbackLine)
        assertTrue(sanitized.indexOf("data-ciphers ") < sanitized.indexOf("<ca>"))
    }

    @Test
    fun parseVpnGateCsv_preservesDifferentPortAndProtoOnSameIp() {
        val tcpB64 = VpnConfigSanitizer.encodeConfigToBase64(
            "client\ndev tun\nproto tcp\nremote 192.0.2.55 443\n<ca>\nX\n</ca>"
        )
        val udpB64 = VpnConfigSanitizer.encodeConfigToBase64(
            "client\ndev tun\nproto udp\nremote 192.0.2.55 1194\n<ca>\nX\n</ca>"
        )
        val csv = """
            *vpn_servers
            vpn-a,192.0.2.55,1000,15,100000000,Singapore,SG,10,1000,10,100,2weeks,OpA,,$tcpB64
            vpn-b,192.0.2.55,2000,18,120000000,Singapore,SG,12,1000,10,100,2weeks,OpA,,$udpB64
            *
        """.trimIndent()

        val parsed = VpnServerRepository.parseVpnGateCsv(csv)
        assertEquals(2, parsed.size)
        assertTrue(parsed.any { it.port == 443 && it.proto == "TCP" })
        assertTrue(parsed.any { it.port == 1194 && it.proto == "UDP" })
    }

    @Test
    fun vpnRoutePlanner_subtractsRemoteAndLanSubnetsFromDefaultRoute() {
        val planner = VpnRoutePlanner().apply {
            addInclude("0.0.0.0", 0)
            addExclude("192.168.0.0", 16)
            addExclude("203.0.113.10", 32)
        }
        val cidrs = planner.resolveRoutes()
        assertTrue(cidrs.isNotEmpty())

        // Verify none of the emitted CIDR blocks contain excluded IPs 192.168.1.5 or 203.0.113.10
        val lanIp = VpnRoutePlanner.ipv4ToLong("192.168.1.5")!!
        val vpnServerIp = VpnRoutePlanner.ipv4ToLong("203.0.113.10")!!
        val publicIp = VpnRoutePlanner.ipv4ToLong("8.8.8.8")!!

        var publicCovered = false
        for ((cidrIp, prefix) in cidrs) {
            val base = VpnRoutePlanner.ipv4ToLong(cidrIp)!!
            val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
            assertFalse((lanIp and mask) == base)
            assertFalse((vpnServerIp and mask) == base)
            if ((publicIp and mask) == base) publicCovered = true
        }
        assertTrue(publicCovered)
    }

    @Test
    fun vpnPrefsStore_persistsAutoReconnectAndSplitTunneling() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = VpnPrefsStore(ctx)
        assertFalse(store.isAutoReconnectEnabled())
        assertEquals(VpnSplitTunnelMode.ALL_APPS, store.getSplitTunnelMode())
        assertTrue(store.getSplitTunnelPackages().isEmpty())

        store.setAutoReconnectEnabled(true)
        assertTrue(store.isAutoReconnectEnabled())

        store.setAutoReconnectEnabled(false)
        store.setSplitTunnelMode(VpnSplitTunnelMode.BYPASS_SELECTED)
        store.setSplitTunnelPackages(setOf("com.example.banking", "com.example.game"))

        assertFalse(store.isAutoReconnectEnabled())
        assertEquals(VpnSplitTunnelMode.BYPASS_SELECTED, store.getSplitTunnelMode())
        assertEquals(setOf("com.example.banking", "com.example.game"), store.getSplitTunnelPackages())
    }

    private fun sampleServer(
        id: String,
        ip: String,
        countryLong: String,
        countryShort: String,
        ping: Int,
        speed: Long,
        b64: String
    ) = VpnServer(
        id = id,
        hostName = id,
        ip = ip,
        score = 1000L,
        reportedPingMs = ping,
        speedBps = speed,
        countryLong = countryLong,
        countryShort = countryShort,
        numVpnSessions = 5,
        uptimeMs = 10000L,
        totalUsers = 50L,
        totalTrafficBytes = 100000L,
        logType = "2weeks",
        operator = "Community",
        message = "",
        ovpnConfigBase64 = b64
    )

    private fun createTestRepo(): VpnServerRepository {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vpn_test_${System.nanoTime()}")
        tempDir.mkdirs()
        val fakeCtx = object : android.content.ContextWrapper(null) {
            override fun getFilesDir(): File = tempDir
        }
        return VpnServerRepository(
            context = fakeCtx as Context,
            okHttpClient = OkHttpClient(),
            prefsStore = VpnPrefsStore(fakeCtx)
        )
    }
}
