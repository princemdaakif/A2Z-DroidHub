package com.example.feature.tools.pchid

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PcHidToolsTest {

    @Test
    fun usKeyboardMapper_mapsAsciiShiftedCharsAndFlagsUnsupportedCharacters() {
        assertEquals(0 to 0x04, HidReportDescriptor.mapUsCharToHid('a'))
        assertEquals(HidReportDescriptor.MOD_LEFT_SHIFT to 0x04, HidReportDescriptor.mapUsCharToHid('A'))
        assertEquals(HidReportDescriptor.MOD_LEFT_SHIFT to 0x1E, HidReportDescriptor.mapUsCharToHid('!'))
        assertEquals(HidReportDescriptor.MOD_LEFT_SHIFT to HidReportDescriptor.KEY_SLASH, HidReportDescriptor.mapUsCharToHid('?'))
        assertEquals(0 to HidReportDescriptor.KEY_SPACE, HidReportDescriptor.mapUsCharToHid(' '))
        assertEquals(0 to HidReportDescriptor.KEY_ENTER, HidReportDescriptor.mapUsCharToHid('\n'))
        assertNull(HidReportDescriptor.mapUsCharToHid('₹'))
        assertNull(HidReportDescriptor.mapUsCharToHid('é'))

        val unsupported = HidReportDescriptor.findUnsupportedUsChars("Bill ₹500 café!")
        assertEquals(listOf('₹', 'é'), unsupported)
    }

    @Test
    fun hidReportEncoders_encodeNumpadModifiersAndEmptyReleaseReportsCleanly() {
        val kpReport = HidReportDescriptor.buildKeyboardReport(
            modifiers = HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_ALT,
            keyUsages = listOf(HidReportDescriptor.KEY_KP_7, HidReportDescriptor.KEY_KP_ENTER)
        )
        assertEquals(8, kpReport.size)
        assertEquals((HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_ALT).toByte(), kpReport[0])
        assertEquals(HidReportDescriptor.KEY_KP_7.toByte(), kpReport[2])
        assertEquals(HidReportDescriptor.KEY_KP_ENTER.toByte(), kpReport[3])

        assertArrayEquals(ByteArray(8), HidReportDescriptor.emptyKeyboardReport())
        assertArrayEquals(ByteArray(4), HidReportDescriptor.emptyMouseReport())
        assertArrayEquals(ByteArray(2), HidReportDescriptor.emptyConsumerReport())
    }

    @Test
    fun preferencesRepository_persistsSettingsAndCustomButtonsWithoutAnyTypedText() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PcHidPreferencesRepository(context)

        val updated = PcHidSettings(
            pointerSpeed = 2.6f,
            scrollSpeed = 1.9f,
            naturalScrolling = false,
            vibrateOnTap = false,
            hapticIntensity = 0.45f,
            keepScreenOn = false,
            leftHandedMouse = true,
            autoConnect = false,
            pressEnterAfterSending = false,
            lastConnectedAddress = "AA:BB:CC:11:22:33",
            keyboardScale = 1.2f,
            keyLabelSize = KeyLabelSize.LARGE,
            showFunctionRow = false,
            touchpadScale = 0.95f,
            twoFingerScrollEnabled = false,
            dragLockDelayMs = 500,
            showMiddleMouseButton = false,
            compactMediaBar = false
        )
        repo.saveSettings(updated)
        val loaded = repo.loadSettings()
        assertEquals(2.6f, loaded.pointerSpeed, 0.01f)
        assertEquals(1.9f, loaded.scrollSpeed, 0.01f)
        assertFalse(loaded.naturalScrolling)
        assertFalse(loaded.vibrateOnTap)
        assertEquals(0.45f, loaded.hapticIntensity, 0.01f)
        assertFalse(loaded.keepScreenOn)
        assertTrue(loaded.leftHandedMouse)
        assertFalse(loaded.autoConnect)
        assertFalse(loaded.pressEnterAfterSending)
        assertEquals("AA:BB:CC:11:22:33", loaded.lastConnectedAddress)
        assertEquals(1.2f, loaded.keyboardScale, 0.01f)
        assertEquals(KeyLabelSize.LARGE, loaded.keyLabelSize)
        assertFalse(loaded.showFunctionRow)
        assertEquals(0.95f, loaded.touchpadScale, 0.01f)
        assertFalse(loaded.twoFingerScrollEnabled)
        assertEquals(500, loaded.dragLockDelayMs)
        assertFalse(loaded.showMiddleMouseButton)
        assertFalse(loaded.compactMediaBar)

        val defaultFavs = repo.loadFavoriteApps()
        assertEquals(3, defaultFavs.size)
        assertEquals(listOf("Chrome", "Explorer", "VS Code"), defaultFavs.map { it.name })
        val customFavs = listOf(
            FavoriteApp("1", "Spotify", "spotify", "spotify"),
            FavoriteApp("2", "Terminal", "wt", "terminal"),
            FavoriteApp("3", "Notepad", "notepad", "notepad")
        )
        repo.saveFavoriteApps(customFavs)
        val reloadedFavs = repo.loadFavoriteApps()
        assertEquals(listOf("Spotify", "Terminal", "Notepad"), reloadedFavs.map { it.name })

        val defaults = repo.loadCustomButtons()
        assertTrue(defaults.size >= 6)
        val custom = CustomHidButton(
            id = "custom_1",
            name = "Task Mgr",
            modifiers = HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_SHIFT,
            keyUsage = HidReportDescriptor.KEY_ESCAPE,
            color = CustomButtonColor.BLUE
        )
        repo.saveCustomButtons(defaults + custom)
        val reloadedButtons = repo.loadCustomButtons()
        assertTrue(reloadedButtons.any { it.id == "custom_1" && it.name == "Task Mgr" && it.color == CustomButtonColor.BLUE })
    }

    @Test
    fun buildUniqueSdpName_producesDistinctShortNamesForMultiplePhones() {
        assertEquals("DroidHub Input", BluetoothHidController.buildUniqueSdpName(null))
        assertEquals("DroidHub Input", BluetoothHidController.buildUniqueSdpName("   "))

        val names = listOf(
            BluetoothHidController.buildUniqueSdpName("Pixel 8"),
            BluetoothHidController.buildUniqueSdpName("vivo T2 Pro 5G"),
            BluetoothHidController.buildUniqueSdpName("Samsung S24 Ultra"),
            BluetoothHidController.buildUniqueSdpName("OnePlus 12"),
            BluetoothHidController.buildUniqueSdpName("Redmi Note 13 Pro Plus 5G Edition")
        )
        assertEquals(5, names.toSet().size)
        names.forEach { name ->
            assertTrue("Expected SDP name <= 32 chars, got ${name.length}: $name", name.length <= 32)
            assertTrue(name.startsWith("DroidHub - "))
        }
    }

    @Test
    fun uiState_isConnectingAny_tracksComputersAndOtherDevices() {
        val idle = PcHidUiState(
            localDeviceName = "Phone 1",
            pairedComputers = listOf(PairedPcInfo("PC", "00:11:22:33:44:55"))
        )
        assertFalse(idle.isConnectingAny)
        assertEquals("Phone 1", idle.localDeviceName)

        val connectingComputer = idle.copy(
            pairedComputers = listOf(PairedPcInfo("PC", "00:11:22:33:44:55", isConnecting = true))
        )
        assertTrue(connectingComputer.isConnectingAny)

        val connectingOther = idle.copy(
            otherPairedDevices = listOf(PairedPcInfo("Laptop", "AA:BB:CC:DD:EE:FF", isConnecting = true))
        )
        assertTrue(connectingOther.isConnectingAny)

        val connectingLan = idle.copy(lanConnecting = true)
        assertTrue(connectingLan.isConnectingAny)
    }

    @Test
    fun lanProtocol_validatesPrivateHostsAndFormatsPacketsSafely() {
        assertTrue(LanProtocol.isAllowedPrivateHost("192.168.1.10"))
        assertTrue(LanProtocol.isAllowedPrivateHost("10.0.0.5"))
        assertTrue(LanProtocol.isAllowedPrivateHost("172.16.4.2"))
        assertTrue(LanProtocol.isAllowedPrivateHost("169.254.12.34"))
        assertTrue(LanProtocol.isAllowedPrivateHost("127.0.0.1"))
        assertFalse(LanProtocol.isAllowedPrivateHost("8.8.8.8"))
        assertFalse(LanProtocol.isAllowedPrivateHost("172.32.0.1"))
        assertFalse(LanProtocol.isAllowedPrivateHost("999.1.1.1"))
        assertFalse(LanProtocol.isAllowedPrivateHost("example.com"))
        assertFalse(LanProtocol.isAllowedPrivateHost(""))

        val reply = LanProtocol.formatDiscoveryReply("DESKTOP-3C270IA", 45887, 45888)
        val parsed = LanProtocol.parseDiscoveryReply(reply, "192.168.1.25")
        assertEquals("DESKTOP-3C270IA", parsed?.name)
        assertEquals("192.168.1.25", parsed?.host)
        assertEquals(45887, parsed?.tcpPort)
        assertEquals(45888, parsed?.udpPort)
        assertNull(LanProtocol.parseDiscoveryReply(reply, "8.8.8.8"))

        val mouse = String(LanProtocol.formatMouseDatagram("abc|123", 0xFF, 200, -300, 5), Charsets.US_ASCII)
        assertEquals("M|abc123|7|127|-127|5", mouse)

        assertEquals(
            "K|3|4,40",
            LanProtocol.formatKeyboardLine(
                HidReportDescriptor.MOD_LEFT_CTRL or HidReportDescriptor.MOD_LEFT_SHIFT,
                listOf(4, HidReportDescriptor.KEY_ENTER, 999)
            )
        )
        assertEquals("C|205", LanProtocol.formatConsumerLine(HidReportDescriptor.MEDIA_PLAY_PAUSE))
    }

    @Test
    fun pcReceiverScript_loadsAndBuildsValidSelfExtractingCmdLauncher() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ps = PcReceiverScript.loadPowerShellScript(context)
        assertFalse(ps.contains("__TCP_PORT__"))
        assertFalse(ps.contains("__UDP_PORT__"))
        assertFalse(ps.contains("__DISC_PORT__"))
        assertTrue(ps.contains("\$tcpPort = ${LanProtocol.DEFAULT_TCP_PORT}"))

        val cmd = PcReceiverScript.buildCmdLauncher(ps)
        val lines = cmd.split("\r\n")
        assertEquals("@echo off", lines[0])
        assertTrue(lines[4].startsWith("more +7 "))
        assertEquals("pause & exit /b", lines[6])
        assertEquals("\$ErrorActionPreference = 'Stop'", lines[7])
    }

    @Test
    fun preferencesRepository_persistsConnectionModeAndPrivateLanPcsOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PcHidPreferencesRepository(context)

        repo.saveConnectionMode(PcConnectionMode.BLUETOOTH)
        assertEquals(PcConnectionMode.BLUETOOTH, repo.loadConnectionMode())
        repo.saveConnectionMode(PcConnectionMode.WIFI)
        assertEquals(PcConnectionMode.WIFI, repo.loadConnectionMode())

        repo.saveLanPc(LanPcInfo("Office PC", "192.168.1.42", 45887, 45888))
        repo.saveLanPc(LanPcInfo("Home PC", "192.168.43.10", 45887, 45888))
        val saved = repo.loadSavedLanPcs()
        assertEquals(2, saved.size)
        assertEquals("Home PC", saved[0].name)
        assertEquals("192.168.43.10", saved[0].host)

        val filtered = PcHidPreferencesRepository.parseLanPcsJson(
            """[{"name":"Bad","host":"8.8.8.8"},{"name":"Good","host":"10.0.0.8"}]"""
        )
        assertEquals(1, filtered.size)
        assertEquals("10.0.0.8", filtered[0].host)
    }

    @Test
    fun swarmProtocol_parsesSnapshotSyncPulseAndFormatsCommandsSafely() {
        assertEquals(5, LanProtocol.MAX_SWARM_DEVICES)

        val snapshot = LanProtocol.parseSwarmSnapshot(
            "SWARM|5|abc12345~Pixel 8~192.168.1.21~0~240~3~95~0;def67890~vivo T2~192.168.1.22~1~18~-1~12~1"
        )
        assertEquals(5, snapshot?.first)
        val devices = snapshot?.second.orEmpty()
        assertEquals(2, devices.size)
        // Self phone always sorted first
        assertTrue(devices[0].isSelf)
        assertEquals("vivo T2", devices[0].name)
        assertTrue(devices[0].isPaused)
        assertNull(devices[0].latencyMs)
        assertEquals(18L, devices[0].eventCount)

        assertFalse(devices[1].isSelf)
        assertEquals("Pixel 8", devices[1].name)
        assertEquals(3, devices[1].latencyMs)
        assertEquals(95L, devices[1].connectedSeconds)

        val sync = LanProtocol.parseSyncEvent("SYNC|Play/Pause|Pixel 8|1700000000123")
        assertEquals("Play/Pause", sync?.label)
        assertEquals("Pixel 8", sync?.fromDevice)
        assertEquals(1700000000123L, sync?.timestampMs)

        assertEquals("SWARM_PAUSE|abc123|1", LanProtocol.formatSwarmPause("abc|123", true))
        assertEquals("SWARM_PAUSE|abc123|0", LanProtocol.formatSwarmPause("abc123", false))
        assertEquals("SWARM_PAUSE_ALL|1", LanProtocol.formatSwarmPauseAll(true))
        assertEquals("SWARM_KICK|deadbeef", LanProtocol.formatSwarmKick("dead-beef"))
        assertEquals("SWARM_SYNC_PULSE|Swarm paused", LanProtocol.formatSwarmSyncPulse("Swarm|paused\n"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val ps = PcReceiverScript.loadPowerShellScript(context)
        assertTrue(ps.contains("\$maxPhones = 5"))
        assertTrue(ps.contains("SWARM_FULL"))
        assertTrue(ps.contains("SWARM_LIST"))
        assertTrue(ps.contains("SWARM_PAUSE_ALL|"))
        assertTrue(ps.contains("SWARM_KICK|"))
    }
}
