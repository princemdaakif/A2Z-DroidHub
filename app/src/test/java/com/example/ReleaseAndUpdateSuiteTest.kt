package com.example

import com.example.core.network.LanInterfaceType
import com.example.core.network.LanServerRegistry
import com.example.core.network.NetworkAddressResolver
import com.example.core.network.RawInterfaceIp
import com.example.core.version.ReleaseVersioning
import com.example.feature.selfupdate.ActiveOperationGuard
import com.example.feature.selfupdate.SelfUpdateVerifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseAndUpdateSuiteTest {

    @After
    fun tearDown() {
        ActiveOperationGuard.resetForTest()
    }

    @Test
    fun releaseVersioning_producesMonotonicUniqueVersionCodesAcrossAllVectors() {
        val v200 = ReleaseVersioning.parseTagOrNull("v2.0.0")!!
        val v210b12 = ReleaseVersioning.parseTagOrNull("v2.1.0-build.12")!!
        val v210b52 = ReleaseVersioning.parseTagOrNull("v2.1.0-build.52")!!
        val v220 = ReleaseVersioning.parseTagOrNull("v2.2.0")!!
        val v221b3 = ReleaseVersioning.parseTagOrNull("v2.2.1-build.3")!!

        assertEquals(20_000_000, v200.versionCode)
        assertEquals(20_100_012, v210b12.versionCode)
        assertEquals(20_100_052, v210b52.versionCode)
        assertEquals(20_200_000, v220.versionCode)
        assertEquals(20_210_003, v221b3.versionCode)

        assertTrue(v200 < v210b12)
        assertTrue(v210b12 < v210b52)
        assertTrue(v210b52 < v220)
        assertTrue(v220 < v221b3)
    }

    @Test
    fun selfUpdateVerifier_groupsReleaseNotesAndStripsNoiseLinksAndHandles() {
        val rawNotes = """
            ### New
            - feat(updater): Add animated M3 bottom sheet (#142) by @princemdaakif https://github.com/princemdaakif/A2Z-DroidHub/pull/142
            ### Improved
            - perf: Faster LAN file sharing across Wi-Fi and hotspot (abc1234f)
            ### Fixed
            - fix: Prevent duplicate update dialog during calls (#145)
            ### Other changes
            - Sync app documentation and release guide
            - Full Changelog: https://github.com/princemdaakif/A2Z-DroidHub/compare/v2.1.0...v2.2.0
        """.trimIndent()

        val grouped = SelfUpdateVerifier.parseGroupedReleaseNotes(rawNotes)
        assertEquals(listOf("Add animated M3 bottom sheet"), grouped.whatsNew)
        assertEquals(listOf("Faster LAN file sharing across Wi-Fi and hotspot"), grouped.whatsImproved)
        assertTrue(grouped.whatsFixed.single().contains("Prevent duplicate update dialog during calls"))
        assertEquals(listOf("Sync app documentation and release guide"), grouped.otherChanges)

        val md = grouped.toMarkdown()
        assertFalse(md.contains("https://"))
        assertFalse(md.contains("#142"))
        assertFalse(md.contains("@princemdaakif"))
        assertFalse(md.contains("abc1234f"))
    }

    @Test
    fun selfUpdateVerifier_emptyNotesNeverInventFakePointsAndStripMarkdown() {
        val emptyGrouped = SelfUpdateVerifier.parseGroupedReleaseNotes("   \n\n  ")
        assertTrue(emptyGrouped.isEmpty)
        assertTrue(SelfUpdateVerifier.extractUpdateHighlightPoints(emptyGrouped).isEmpty())

        val rawMd = """
            ## Highlights
            - **Cleaner** `Device` screen in light and dark mode
            - > Fixed *rare* crash on startup ![badge](https://example.com/b.png)
            - Improved [speed](https://example.com) across screens
            - Fourth extra bullet that should stay out of top 3
        """.trimIndent()
        val parsed = SelfUpdateVerifier.parseGroupedReleaseNotes(rawMd)
        val top3 = SelfUpdateVerifier.extractUpdateHighlightPoints(parsed, maxPoints = 3)
        assertEquals(3, top3.size)
        top3.forEach { pt ->
            assertFalse(pt.detail.contains("**"))
            assertFalse(pt.detail.contains("`"))
            assertFalse(pt.detail.contains(">"))
            assertFalse(pt.detail.contains("!["))
            assertFalse(pt.detail.contains("https://"))
        }

        val html = """
            <div class="Box-body markdown-body">
              <div class="inner-wrap"><h3>Fixed</h3><ul><li>Crash when opening updater</li></ul></div>
              <p>Improved startup speed</p>
            </div>
        """.trimIndent()
        val extracted = SelfUpdateVerifier.extractChangelogFromReleaseHtml(html)
        assertTrue(extracted.contains("Crash when opening updater"))
        assertTrue(extracted.contains("Improved startup speed"))
    }

    @Test
    fun selfUpdateVerifier_parsesContentRangeEtaAndDeferralGuard() {
        val range = SelfUpdateVerifier.parseContentRangeHeader("bytes 1024-4095/10240")
        assertNotNull(range)
        assertEquals(1024L, range!!.startByte)
        assertEquals(4095L, range.endByte)
        assertEquals(10240L, range.totalBytes)

        assertNull(SelfUpdateVerifier.parseContentRangeHeader("invalid"))
        assertEquals(5L, SelfUpdateVerifier.computeDownloadEtaSeconds(5_000_000L, 10_000_000L, 1_000_000L))
        assertEquals(0L, SelfUpdateVerifier.computeDownloadEtaSeconds(10_000_000L, 10_000_000L, 1_000_000L))
        assertEquals(-1L, SelfUpdateVerifier.computeDownloadEtaSeconds(0L, 0L, 1_000_000L))

        assertFalse(ActiveOperationGuard.hasActiveForegroundWork())
        ActiveOperationGuard.setTransferActive(true)
        assertTrue(ActiveOperationGuard.hasActiveForegroundWork())
        ActiveOperationGuard.setTransferActive(false)
        assertFalse(ActiveOperationGuard.hasActiveForegroundWork())
        ActiveOperationGuard.setDownloadActive(true)
        assertTrue(ActiveOperationGuard.hasActiveForegroundWork())
        ActiveOperationGuard.setDownloadActive(false)
        assertFalse(ActiveOperationGuard.hasActiveForegroundWork())
    }

    @Test
    fun networkAddressResolver_prioritizesWifiHotspotUsbAndFiltersVpnLoopbackCellular() {
        val raw = listOf(
            RawInterfaceIp("lo", "127.0.0.1", 8, isUp = true, isLoopback = true),
            RawInterfaceIp("rmnet_data0", "10.88.12.3", 24, isUp = true, isLoopback = false),
            RawInterfaceIp("tun0", "10.200.0.2", 24, isUp = true, isLoopback = false),
            RawInterfaceIp("rndis0", "192.168.42.129", 24, isUp = true, isLoopback = false),
            RawInterfaceIp("ap0", "192.168.43.1", 24, isUp = true, isLoopback = false),
            RawInterfaceIp("wlan0", "192.168.1.42", 24, isUp = true, isLoopback = false),
            RawInterfaceIp("p2p-wlan0-0", "192.168.49.1", 24, isUp = true, isLoopback = false)
        )
        val entries = NetworkAddressResolver.buildEntriesFromRaw(raw)
        assertEquals(listOf(LanInterfaceType.WIFI, LanInterfaceType.HOTSPOT, LanInterfaceType.USB_TETHER, LanInterfaceType.WIFI_DIRECT), entries.map { it.type })
        assertEquals("http://192.168.1.42:8085", entries.first().httpUrl(8085))
    }

    @Test
    fun lanServerRegistry_bindsZeroAddressWithin8080To8099AndSkipsBusyPort() {
        val (firstSocket, firstPort) = LanServerRegistry.openBoundServerSocket(preferredPort = 8087)
        try {
            assertEquals(8087, firstPort)
            assertEquals("0.0.0.0", firstSocket.inetAddress.hostAddress)
            assertTrue(firstPort in 8080..8099)

            val (secondSocket, secondPort) = LanServerRegistry.openBoundServerSocket(preferredPort = 8087)
            try {
                assertTrue(secondPort in 8080..8099)
                assertTrue(secondPort != firstPort)
            } finally {
                secondSocket.close()
            }
        } finally {
            firstSocket.close()
        }
    }
}
