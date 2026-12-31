package com.example.feature.tools.game_controller_suite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GameControllerSuiteTest {

    @Test
    fun binaryPacket16Bytes_packsButtonsAxesAndFlagsAccurately() {
        val state = GamepadInputState(
            buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_RB or GamepadInputState.BTN_DPAD_UP,
            leftX = 1.0f,
            leftY = -1.0f,
            rightX = 0.5f,
            rightY = 0f,
            lt = 0.5f,
            rt = 1.0f,
            playerSlot = 2,
            seq = 42
        )
        val pkt = state.toBinaryPacket16Bytes(
            splitKeyboardMode = true,
            mouseToggleMode = false,
            keyMapMode = true,
            isTvTarget = true
        )
        assertEquals(16, pkt.size)
        assertEquals(0xA2.toByte(), pkt[0])
        assertEquals(0x47.toByte(), pkt[1])
        // Flags: split(0x10) | keyMap(0x40) | tv(0x80) = 0xD0; slot = 2 -> 0xD2
        assertEquals(0xD2.toByte(), pkt[2])
        assertEquals(42.toByte(), pkt[3])
        // buttonsMask = BTN_A(1) | BTN_RB(32) | BTN_DPAD_UP(2048) = 2081 = 0x0821
        assertEquals(0x21.toByte(), pkt[4])
        assertEquals(0x08.toByte(), pkt[5])
        // LT ~ 128, RT = 255
        assertTrue((pkt[14].toInt() and 0xFF) in 127..128)
        assertEquals(255, pkt[15].toInt() and 0xFF)
    }

    @Test
    fun stickCalibration_appliesDeadzoneCurvesAndInvert() {
        // Inside 8% deadzone snaps to 0
        val inside = GamepadInputState.applyStickCalibration(
            rawX = 0.05f,
            rawY = -0.04f,
            deadzone = 0.08f,
            curve = SensitivityCurve.LINEAR,
            invertXY = false
        )
        assertEquals(0f, inside.first, 0.001f)
        assertEquals(0f, inside.second, 0.001f)

        // Exponential produces smaller mid-deflection than Linear
        val linearMid = GamepadInputState.applyStickCalibration(0.55f, 0f, 0.08f, SensitivityCurve.LINEAR, false)
        val expMid = GamepadInputState.applyStickCalibration(0.55f, 0f, 0.08f, SensitivityCurve.EXPONENTIAL, false)
        assertTrue(expMid.first < linearMid.first)

        // Invert X/Y flips sign
        val inverted = GamepadInputState.applyStickCalibration(0.8f, -0.4f, 0.08f, SensitivityCurve.LINEAR, true)
        assertTrue(inverted.first < 0f)
        assertTrue(inverted.second > 0f)

        // Hair trigger activation
        assertEquals(0f, GamepadInputState.applyTriggerThreshold(0.01f, 0.2f), 0.001f)
        assertTrue(GamepadInputState.applyTriggerThreshold(0.25f, 0.2f) >= 0.75f)
    }

    @Test
    fun qrCodec_buildsParsesAndGeneratesQrBitmap() {
        val uri = GameQrCodec.buildRoomInvitePayload(
            hostIp = "192.168.1.25",
            roomPort = 42112,
            pin = "4829",
            roomName = "DESKTOP-3C270IA",
            pcHost = "192.168.1.40",
            pcPort = 42100,
            splitMode = true
        )
        val parsed = GameQrCodec.parseInvitePayload(uri)
        assertNotNull(parsed)
        assertEquals("192.168.1.25", parsed!!.hostIp)
        assertEquals(42112, parsed.port)
        assertEquals("4829", parsed.pin)
        assertEquals("192.168.1.40", parsed.pcHost)
        assertTrue(parsed.splitMode)

        val pinOnly = GameQrCodec.parseInvitePayload("7391")
        assertNotNull(pinOnly)
        assertEquals("7391", pinOnly!!.pin)

        val bmp = GameQrCodec.generateQrBitmap(uri, 128)
        assertNotNull(bmp)
        assertEquals(128, bmp!!.width)
    }

    @Test
    fun hidGamepadDescriptor_buildsGamepadReportAndKeyMappings() {
        val state = GamepadInputState(
            buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_DPAD_RIGHT,
            leftX = -1.0f,
            rightY = 1.0f,
            lt = 0f,
            rt = 1.0f
        )
        val report = GameHidGamepadDescriptor.buildGamepadReport(state)
        assertEquals(9, report.size)
        assertEquals(0x01.toByte(), report[0]) // BTN_A
        assertEquals(3.toByte(), report[2]) // Hat Right = 3
        assertEquals((-127).toByte(), report[3]) // leftX
        assertEquals(127.toByte(), report[6]) // rightY
        assertEquals(255.toByte(), report[8]) // RT

        assertEquals(0 to 0x1A, GameHidGamepadDescriptor.keyLabelToHidUsage("W"))
        assertEquals(0 to 0x2C, GameHidGamepadDescriptor.keyLabelToHidUsage("Space"))
        assertEquals(0 to 0x52, GameHidGamepadDescriptor.keyLabelToHidUsage("Up Arrow"))
    }

    @Test
    fun preferencesRepository_usesIsolatedNamespaceAndResetsCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val unrelatedPrefs = context.getSharedPreferences("a2z_pc_hid_prefs", Context.MODE_PRIVATE)
        unrelatedPrefs.edit().putString("sentinel_key", "keep_me").commit()

        val repo = GameControllerPreferencesRepository(context)
        repo.saveSettings(
            ControllerSettings(
                stickDeadzone = 0.14f,
                sensitivityCurve = SensitivityCurve.EXPONENTIAL,
                turboRateHz = 25,
                local1v1InputSplit = true
            )
        )
        val loaded = repo.loadSettings()
        assertEquals(0.14f, loaded.stickDeadzone, 0.001f)
        assertEquals(SensitivityCurve.EXPONENTIAL, loaded.sensitivityCurve)
        assertEquals(25, loaded.turboRateHz)
        assertTrue(loaded.local1v1InputSplit)

        val presets = repo.loadPresets()
        assertTrue(presets.any { it.name == "Xbox Default" })
        assertTrue(presets.any { it.name == "CrazyGames 1v1" })

        repo.resetAllControllerSettings()
        val afterReset = repo.loadSettings()
        assertEquals(0.08f, afterReset.stickDeadzone, 0.001f)
        assertFalse(afterReset.local1v1InputSplit)
        assertEquals("keep_me", unrelatedPrefs.getString("sentinel_key", null))
    }

    @Test
    fun connectToBluetoothHost_doesNotLeakMacIntoWifiOrAdbManualFields() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        val vm = GameControllerViewModel(context, repo)

        vm.connectToHost(
            DiscoveredHost(
                id = "bt_68:BF:C6:60:13:69",
                name = "DESKTOP-3C270IA",
                address = "68:BF:C6:60:13:69",
                port = 0,
                wsPort = 0,
                protocol = ConnectionProtocol.BLUETOOTH,
                platform = TargetPlatformMode.PC,
                isPaired = true
            )
        )

        vm.selectProtocol(ConnectionProtocol.WIRELESS_ADB)
        assertEquals("", vm.uiState.value.manualHostInput)
        assertEquals("5555", vm.uiState.value.manualPortInput)

        vm.selectProtocol(ConnectionProtocol.WIFI_UDP)
        assertEquals("", vm.uiState.value.manualHostInput)
        assertEquals("42100", vm.uiState.value.manualPortInput)

        // Manually typing a MAC address is caught cleanly without socket DNS errors
        vm.updateManualHost("68:BF:C6:60:13:69")
        vm.connectManualHost()
        assertEquals("", vm.uiState.value.manualHostInput)
        assertFalse(vm.uiState.value.isConnecting)
        assertNotNull(vm.uiState.value.infoMessage)
    }
}
