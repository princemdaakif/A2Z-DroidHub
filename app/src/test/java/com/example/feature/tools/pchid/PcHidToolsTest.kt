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
            pointerSpeed = 2.0f,
            scrollSpeed = 1.6f,
            naturalScrolling = false,
            vibrateOnTap = false,
            keepScreenOn = false,
            leftHandedMouse = true,
            autoConnect = false,
            pressEnterAfterSending = false,
            lastConnectedAddress = "AA:BB:CC:11:22:33"
        )
        repo.saveSettings(updated)
        val loaded = repo.loadSettings()
        assertEquals(2.0f, loaded.pointerSpeed, 0.01f)
        assertEquals(1.6f, loaded.scrollSpeed, 0.01f)
        assertFalse(loaded.naturalScrolling)
        assertFalse(loaded.vibrateOnTap)
        assertFalse(loaded.keepScreenOn)
        assertTrue(loaded.leftHandedMouse)
        assertFalse(loaded.autoConnect)
        assertFalse(loaded.pressEnterAfterSending)
        assertEquals("AA:BB:CC:11:22:33", loaded.lastConnectedAddress)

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
    }
}
