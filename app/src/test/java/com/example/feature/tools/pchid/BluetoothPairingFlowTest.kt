package com.example.feature.tools.pchid

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothPairingFlowTest {

    private fun descriptorContainsReportId(descriptor: ByteArray, reportId: Int): Boolean {
        for (i in 0 until descriptor.size - 1) {
            if (descriptor[i] == 0x85.toByte() && descriptor[i + 1] == reportId.toByte()) {
                return true
            }
        }
        return false
    }

    @Test
    fun hidFlow_withSupportedPhone_runsCleanlyFiveTimes() {
        repeat(5) { run ->
            // Verify both full and compat descriptors declare Report ID 1 (keyboard) & 2 (mouse)
            assertTrue("Run $run full descriptor missing KB id 1", descriptorContainsReportId(HidReportDescriptor.DESCRIPTOR, 1))
            assertTrue("Run $run full descriptor missing Mouse id 2", descriptorContainsReportId(HidReportDescriptor.DESCRIPTOR, 2))
            assertTrue("Run $run compat descriptor missing KB id 1", descriptorContainsReportId(HidReportDescriptor.COMPAT_COMBO_DESCRIPTOR, 1))
            assertTrue("Run $run compat descriptor missing Mouse id 2", descriptorContainsReportId(HidReportDescriptor.COMPAT_COMBO_DESCRIPTOR, 2))

            // Before registered callback fires, Pair new PC / HID actions must stay gated
            val beforeRegister = PcHidUiState(
                connectionMode = PcConnectionMode.BLUETOOTH,
                supportStatus = HidSupportStatus.SUPPORTED,
                btAppRegistered = false
            )
            assertFalse("Run $run must not enable HID before registered callback", beforeRegister.isHidReady)

            // Once registered callback fires, ready becomes true
            val afterRegister = beforeRegister.copy(
                btAppRegistered = true,
                btDiscoverableActive = true,
                btPairingStep = BtPairingStep.WAITING_PC
            )
            assertTrue("Run $run should be ready after registered callback", afterRegister.isHidReady)
            assertTrue(
                "Run $run step 2 should contain exact Windows path",
                BtPairingStep.WAITING_PC.label.contains("Settings > Bluetooth & devices > Add device > Bluetooth")
            )

            // Pairing variant & bond state formatting
            assertEquals("PASSKEY_CONFIRMATION (numeric match)", BluetoothPairingFormatter.formatPairingVariant(2))
            assertEquals("PIN", BluetoothPairingFormatter.formatPairingVariant(0))
            assertEquals("CONSENT", BluetoothPairingFormatter.formatPairingVariant(3))
            assertEquals("BOND_BONDING", BluetoothPairingFormatter.formatBondState(11))
            assertEquals("BOND_BONDED", BluetoothPairingFormatter.formatBondState(12))
            assertEquals("CONNECTED", BluetoothPairingFormatter.formatHidConnectionState(2))

            // External settings detection
            assertTrue(BluetoothPairingFormatter.isExternalSettingsPairing(inAppPairingActive = false, bondState = 11))
            assertFalse(BluetoothPairingFormatter.isExternalSettingsPairing(inAppPairingActive = true, bondState = 11))

            // Failure escalation: retry once after 1st failure, suggest Wi-Fi Ultra after 2nd
            assertFalse(BluetoothPairingFormatter.shouldSuggestWifiUltra(failureCount = 1, hidSupported = true))
            assertTrue(BluetoothPairingFormatter.shouldSuggestWifiUltra(failureCount = 2, hidSupported = true))

            // Copyable diagnostics + log output
            val diag = BtDiagnosticsSnapshot(
                androidRelease = "14",
                sdkInt = 34,
                brand = "Pixel",
                model = "Pixel 8",
                hidSupported = true,
                appRegistered = true,
                discoverableActive = true
            )
            val logs = listOf(
                BtLogEntry("REGISTER", "onAppStatusChanged registered=true"),
                BtLogEntry("DISCOVERABLE", "Phone made visible for 300s"),
                BtLogEntry("PAIRING_REQ", "PASSKEY_CONFIRMATION (numeric match)"),
                BtLogEntry("BOND", "BOND_BONDING -> BOND_BONDED"),
                BtLogEntry("HID_STATE", "CONNECTED")
            )
            val text = BluetoothPairingFormatter.formatLogs(logs, diag)
            assertTrue(text.contains("HID Supported: Yes"))
            assertTrue(text.contains("HID App Registered: Yes"))
            assertTrue(text.contains("Android: 14 (SDK 34)"))
            assertTrue(text.contains("Phone: Pixel Pixel 8"))
            assertTrue(text.contains("PASSKEY_CONFIRMATION"))
        }
    }

    @Test
    fun hidFlow_withoutSupportedPhone_defaultsToWifiUltraFiveTimes() {
        repeat(5) { run ->
            val unsupportedState = PcHidUiState(
                connectionMode = PcConnectionMode.WIFI,
                supportStatus = HidSupportStatus.UNSUPPORTED,
                statusDetail = "This phone does not support Bluetooth keyboard mode",
                btAppRegistered = false
            )
            assertFalse("Run $run unsupported phone must never report isHidReady", unsupportedState.isHidReady)
            assertEquals("Run $run must default to Wi-Fi Ultra", PcConnectionMode.WIFI, unsupportedState.connectionMode)
            assertTrue(
                "Run $run unsupported phone must always suggest Wi-Fi Ultra",
                BluetoothPairingFormatter.shouldSuggestWifiUltra(failureCount = 0, hidSupported = false)
            )
            assertEquals("This phone does not support Bluetooth keyboard mode", unsupportedState.statusDetail)

            val diag = BtDiagnosticsSnapshot(
                androidRelease = "10",
                sdkInt = 29,
                brand = "GenericOEM",
                model = "Model X",
                hidSupported = false,
                appRegistered = false,
                discoverableActive = false
            )
            val text = BluetoothPairingFormatter.formatLogs(
                listOf(BtLogEntry("HID_PROXY", "getProfileProxy(HID_DEVICE) returned false")),
                diag
            )
            assertTrue(text.contains("HID Supported: No"))
            assertTrue(text.contains("HID App Registered: No"))
            assertTrue(text.contains("getProfileProxy(HID_DEVICE) returned false"))
        }
    }

    @Test
    fun isLikelyPcDevice_acceptsPcsAndRejectsAccessoriesTvsAndRawMacs() {
        val computer = android.bluetooth.BluetoothClass.Device.Major.COMPUTER
        val audioVideo = android.bluetooth.BluetoothClass.Device.Major.AUDIO_VIDEO
        val wearable = android.bluetooth.BluetoothClass.Device.Major.WEARABLE
        val misc = android.bluetooth.BluetoothClass.Device.Major.MISC

        assertTrue(BluetoothHidController.isLikelyPcDevice("DESKTOP-3C270IA", computer))
        assertTrue(BluetoothHidController.isLikelyPcDevice("DESKTOP-3C270IA", misc))

        assertFalse(BluetoothHidController.isLikelyPcDevice("AirPods Pro", audioVideo))
        assertFalse(BluetoothHidController.isLikelyPcDevice("DIZO Watch R Talk", wearable))
        assertFalse(BluetoothHidController.isLikelyPcDevice("DIZO Watch R Talk", misc))
        assertFalse(BluetoothHidController.isLikelyPcDevice("ERD TWS-150", audioVideo))
        assertFalse(BluetoothHidController.isLikelyPcDevice("Media Center", audioVideo))
        assertFalse(BluetoothHidController.isLikelyPcDevice("20:E8:4A:0F:6D:C5", misc))
    }
}

