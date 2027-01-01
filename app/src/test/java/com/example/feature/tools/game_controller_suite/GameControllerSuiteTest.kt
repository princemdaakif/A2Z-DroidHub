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

    @Test
    fun hidDescriptor_supportsMouseClicksAndMacroCombos() {
        assertEquals(0x01, GameHidGamepadDescriptor.mouseButtonMaskForLabel("Left Click"))
        assertEquals(0x02, GameHidGamepadDescriptor.mouseButtonMaskForLabel("Right Click"))
        assertEquals(0x04, GameHidGamepadDescriptor.mouseButtonMaskForLabel("Middle Click"))

        val winG = GameHidGamepadDescriptor.parseMacroSequence("Win+G")
        assertEquals(0x08, winG.first) // Left GUI modifier
        assertTrue(winG.second.contains(0x0A)) // 'G' HID usage

        val altTab = GameHidGamepadDescriptor.parseMacroSequence("Alt+Tab")
        assertEquals(0x04, altTab.first) // Left Alt modifier
        assertTrue(altTab.second.contains(0x2B)) // Tab HID usage
    }

    @Test
    fun qrCodec_parsesOnlineRelayUrlsAndEmbedsRelayInInvite() {
        val relayUri = "wss://relay.example.com/room#4829"
        val parsedShort = GameQrCodec.parseInvitePayload(relayUri)
        assertNotNull(parsedShort)
        assertEquals("4829", parsedShort!!.pin)
        assertEquals("wss://relay.example.com/room", parsedShort.relayUrl)

        val fullUri = GameQrCodec.buildRoomInvitePayload(
            hostIp = "192.168.1.25",
            roomPort = 42112,
            pin = "9123",
            roomName = "HostPhone",
            pcHost = "192.168.1.40",
            pcPort = 42100,
            splitMode = false,
            relayUrl = "wss://relay.example.com/ws"
        )
        val parsedFull = GameQrCodec.parseInvitePayload(fullUri)
        assertNotNull(parsedFull)
        assertEquals("9123", parsedFull!!.pin)
        assertEquals("wss://relay.example.com/ws", parsedFull.relayUrl)
    }

    @Test
    fun viewModel_switchesTargetPlatformAndGameInputProfilesCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        vm.setTargetPlatform(TargetPlatformMode.BROWSER)
        assertEquals(TargetPlatformMode.BROWSER, vm.uiState.value.targetPlatform)
        assertEquals(GameInputProfile.BROWSER_WASD_MOUSE, vm.uiState.value.settings.gameInputProfile)
        assertTrue(vm.uiState.value.settings.unsupportedGameKeyMap)
        assertFalse(vm.uiState.value.mouseToggleEnabled)

        vm.selectGameInputProfile(GameInputProfile.BROWSER_1V1_SPLIT)
        assertTrue(vm.uiState.value.settings.local1v1InputSplit)
        assertFalse(vm.uiState.value.settings.unsupportedGameKeyMap)

        vm.selectGameInputProfile(GameInputProfile.FPS_GYRO_AIM)
        assertTrue(vm.uiState.value.settings.gyroAimingEnabled)

        // Verify persistence round-trip
        repo.saveSettings(
            repo.loadSettings().copy(
                gameInputProfile = GameInputProfile.TV_TABLET_NAV,
                onlineRelayUrl = "wss://relay.example.com/ws"
            )
        )
        val reloaded = repo.loadSettings()
        assertEquals(GameInputProfile.TV_TABLET_NAV, reloaded.gameInputProfile)
        assertEquals("wss://relay.example.com/ws", reloaded.onlineRelayUrl)

        val script = GamePcCompanionScript.buildPythonReceiverScript()
        assertTrue(script.contains("42100"))
        assertTrue(script.contains("42110"))
        assertTrue(script.contains("release_all_mouse"))
        assertTrue(script.contains("release_all_keys"))
        assertTrue(script.contains("sync_key(\"UP\", gas)"))
    }

    @Test
    fun racingProfile_emitsWasdAndArrowsSimultaneouslyWithoutMouseClickTrap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        assertFalse(vm.uiState.value.settings.showExtraHubTools)

        vm.switchPreset("racing")
        assertEquals("racing", vm.uiState.value.activePresetId)
        assertEquals(GameInputProfile.BROWSER_RACING, vm.uiState.value.settings.gameInputProfile)
        assertTrue(vm.uiState.value.settings.unsupportedGameKeyMap)
        assertFalse(vm.uiState.value.mouseToggleEnabled)

        // RT (Gas) + Left Stick Left (Steer) + Y (Nitro) -> W + Up Arrow + A + Left Arrow + LShift mod
        val report = GameHidGamepadDescriptor.buildRacingKeyboardReport(
            state = GamepadInputState(
                buttonsMask = GamepadInputState.BTN_Y,
                leftX = -0.8f,
                rt = 1.0f
            ),
            triggerThreshold = 0.10f
        )
        assertEquals(0x02, report[0].toInt() and 0xFF) // Left Shift modifier
        val keyUsages = report.drop(2).map { it.toInt() and 0xFF }
        assertTrue(keyUsages.contains(0x1A)) // W
        assertTrue(keyUsages.contains(0x52)) // Up Arrow
        assertTrue(keyUsages.contains(0x04)) // A
        assertTrue(keyUsages.contains(0x50)) // Left Arrow

        // Verify Drift (Space) + Nitro (Left Shift) + Gas + Steer all fit simultaneously in 6KRO
        val driftReport = GameHidGamepadDescriptor.buildRacingKeyboardReport(
            state = GamepadInputState(
                buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_Y or
                    GamepadInputState.BTN_DPAD_LEFT or GamepadInputState.BTN_DPAD_RIGHT,
                rt = 1.0f,
                lt = 1.0f
            ),
            triggerThreshold = 0.10f
        )
        assertEquals(0x02, driftReport[0].toInt() and 0xFF) // Left Shift (Nitro)
        val driftKeys = driftReport.drop(2).map { it.toInt() and 0xFF }
        assertTrue(driftKeys.contains(0x2C)) // Space (Drift) never dropped by opposing overlap

        // Verify Report IDs 1-3 match pchid descriptor so Windows' per-MAC cache never drops keys
        assertEquals(1, GameHidGamepadDescriptor.REPORT_ID_KEYBOARD)
        assertEquals(2, GameHidGamepadDescriptor.REPORT_ID_MOUSE)
        assertEquals(3, GameHidGamepadDescriptor.REPORT_ID_CONSUMER)
        assertEquals(4, GameHidGamepadDescriptor.REPORT_ID_GAMEPAD)

        // Released -> empty zero report
        val released = GameHidGamepadDescriptor.buildRacingKeyboardReport(
            state = GamepadInputState(),
            triggerThreshold = 0.10f
        )
        assertArrayEquals(ByteArray(8), released)
    }

    @Test
    fun layoutEditor_supportsMoveMakeFillAndCommitUpdate() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        vm.navigateTo(ControllerScreenRoute.LAYOUT_EDITOR)
        vm.selectEditorControl(GameControlId.RT)
        vm.moveControlPlacement(GameControlId.RT, 0.88f, 0.22f)
        vm.makeFillSelectedControl()

        val rtAfterFill = vm.uiState.value.activePreset?.placements?.first { it.id == GameControlId.RT }
        assertNotNull(rtAfterFill)
        assertEquals(0.88f, rtAfterFill!!.xFrac, 0.001f)
        assertTrue(rtAfterFill.scale >= 1.35f)
        assertEquals(1.0f, rtAfterFill.opacity, 0.001f)

        vm.makeFillScreenLayout()
        assertTrue(vm.uiState.value.settings.autoFitAllScreens)

        vm.toggleExtraHubTools()
        assertTrue(vm.uiState.value.settings.showExtraHubTools)

        vm.commitLayoutUpdate()
        assertEquals(ControllerScreenRoute.MAIN_CONTROLLER, vm.uiState.value.currentScreen)
        assertEquals("Controller layout updated", vm.uiState.value.infoMessage)
    }

    @Test
    fun fightingProfile_switchesCleanlyAndEmitsArcadeKeys() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        vm.selectGenreConsole("fighting")
        assertEquals("fighting", vm.uiState.value.activePresetId)
        assertEquals(GameInputProfile.BROWSER_FIGHTING, vm.uiState.value.settings.gameInputProfile)
        assertTrue(vm.uiState.value.settings.unsupportedGameKeyMap)
        assertFalse(vm.uiState.value.mouseToggleEnabled)

        val report = GameHidGamepadDescriptor.buildFightingKeyboardReport(
            state = GamepadInputState(
                buttonsMask = GamepadInputState.BTN_DPAD_RIGHT or
                    GamepadInputState.BTN_X or
                    GamepadInputState.BTN_Y or
                    GamepadInputState.BTN_RB or
                    GamepadInputState.BTN_A
            ),
            triggerThreshold = 0.10f
        )
        val usages = report.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }
        assertTrue(usages.contains(0x07)) // D
        assertTrue(usages.contains(0x4F)) // Right Arrow
        assertTrue(usages.contains(0x0D)) // J (LP)
        assertTrue(usages.contains(0x0E)) // K (HP)
        assertTrue(usages.contains(0x0F)) // L (SP)
        assertTrue(usages.contains(0x18)) // U (LK)

        val released = GameHidGamepadDescriptor.buildFightingKeyboardReport(
            state = GamepadInputState(),
            triggerThreshold = 0.10f
        )
        assertArrayEquals(ByteArray(8), released)
    }

    @Test
    fun universalBrowserReport_emitsWasdAndArrowsAndIgnoresMouseClicks() {
        val report = GameHidGamepadDescriptor.buildUniversalBrowserKeyboardReport(
            state = GamepadInputState(
                leftY = -0.9f,
                leftX = 0.9f,
                lt = 1.0f,
                rt = 1.0f
            ),
            triggerThreshold = 0.10f,
            keyMapConfig = KeyMapConfig(ltKey = "Right Click", rtKey = "Left Click")
        )
        val usages = report.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }
        assertTrue(usages.contains(0x1A)) // W
        assertTrue(usages.contains(0x52)) // Up Arrow
        assertTrue(usages.contains(0x07)) // D
        assertTrue(usages.contains(0x4F)) // Right Arrow
    }

    @Test
    fun pythonReceiverScript_usesWindowsHardwareScanCodesAndGenreModes() {
        val script = GamePcCompanionScript.buildPythonReceiverScript()
        assertTrue(script.contains("MapVirtualKeyW"))
        assertTrue(script.contains("0x0008"))
        assertTrue(script.contains("0x0001"))
        assertTrue(script.contains("A2Z_MODE|"))
        assertTrue(script.contains("active_genre == \"FIGHT\""))
    }

    @Test
    fun disconnectedButtonPress_surfacesTapPairHintInActionBadge() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        vm.setButtonPressed(GamepadInputState.BTN_A, true, "A")
        assertTrue(vm.uiState.value.telemetry.lastActionBadge.contains("Tap Pair"))
    }

    @Test
    fun hidDescriptor_declaresLedOutputReportAndCompatFallbackReportIds() {
        // Full composite descriptor must include LED Usage Page (0x05, 0x08) for Windows hidbth.sys
        val hasLedOutputPage = GameHidGamepadDescriptor.DESCRIPTOR.indices.any { i ->
            i + 1 < GameHidGamepadDescriptor.DESCRIPTOR.size &&
                GameHidGamepadDescriptor.DESCRIPTOR[i] == 0x05.toByte() &&
                GameHidGamepadDescriptor.DESCRIPTOR[i + 1] == 0x08.toByte()
        }
        assertTrue("Full HID descriptor must include LED Output page", hasLedOutputPage)

        // Windows compat fallback descriptor must declare Report ID 1 (KB) & Report ID 2 (Mouse)
        val compat = GameHidGamepadDescriptor.COMPAT_COMBO_DESCRIPTOR
        val hasReportId1 = compat.indices.any { i ->
            i + 1 < compat.size && compat[i] == 0x85.toByte() && compat[i + 1] == 0x01.toByte()
        }
        val hasReportId2 = compat.indices.any { i ->
            i + 1 < compat.size && compat[i] == 0x85.toByte() && compat[i + 1] == 0x02.toByte()
        }
        assertTrue("Compat descriptor missing Report ID 1", hasReportId1)
        assertTrue("Compat descriptor missing Report ID 2", hasReportId2)
    }

    @Test
    fun classifyBluetoothDevice_filtersAccessoriesAndRecognizesPcsAndTvs() {
        // Real PC and TV
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.PC,
            GameHidGamepadDescriptor.classifyBluetoothDevice("DESKTOP-3C270IA", 0x0100, 0x0104)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.TV,
            GameHidGamepadDescriptor.classifyBluetoothDevice("Media Center", 0x0400, 0x043C)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.TV,
            GameHidGamepadDescriptor.classifyBluetoothDevice("Samsung TV", 0x0400, 0x043C)
        )

        // Misclassified accessories from user screenshot must be OTHER_ACCESSORY
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY,
            GameHidGamepadDescriptor.classifyBluetoothDevice("AirPods Pro", 0x0400, 0x0418)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY,
            GameHidGamepadDescriptor.classifyBluetoothDevice("ERD TWS-150", 0x0400, 0x0418)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY,
            GameHidGamepadDescriptor.classifyBluetoothDevice("DIZO Watch R Talk", 0x0700, 0x0704)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY,
            GameHidGamepadDescriptor.classifyBluetoothDevice("BGT-109", 0x0400, 0x0414)
        )
        assertEquals(
            GameHidGamepadDescriptor.BtDeviceCategory.OTHER_ACCESSORY,
            GameHidGamepadDescriptor.classifyBluetoothDevice("20:E8:4A:0F:6D:C5", 0x0000, 0x0000)
        )
    }

    @Test
    fun buildUniqueSdpName_capsLengthAt32Characters() {
        assertEquals("DroidHub Gamepad", GameHidGamepadDescriptor.buildUniqueSdpName(null))
        assertEquals("DroidHub Gamepad", GameHidGamepadDescriptor.buildUniqueSdpName("   "))
        val shortName = GameHidGamepadDescriptor.buildUniqueSdpName("Pixel 8")
        assertTrue(shortName.length <= 32)
        assertTrue(shortName.contains("Pixel 8"))
        val longName = GameHidGamepadDescriptor.buildUniqueSdpName("Samsung Galaxy S25 Ultra International Edition")
        assertTrue(longName.length <= 32)
    }

    @Test
    fun split1v1_isolatesPlayer1AndPlayer2KeysWithZeroOverlapAcrossAllBrowserModes() {
        val actionState = GamepadInputState(
            buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_B or GamepadInputState.BTN_X or GamepadInputState.BTN_Y,
            leftX = 0.9f,
            leftY = -0.9f,
            rt = 1.0f
        )

        // Racing P1 vs P2
        val raceP1 = GameHidGamepadDescriptor.buildRacingKeyboardReport(actionState, 0.10f, splitPlayerSlot = 1)
        val raceP2 = GameHidGamepadDescriptor.buildRacingKeyboardReport(actionState, 0.10f, splitPlayerSlot = 2)
        val raceP1Keys = raceP1.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        val raceP2Keys = raceP2.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        assertTrue(raceP1Keys.contains(0x1A)) // W
        assertTrue(raceP1Keys.contains(0x07)) // D
        assertFalse(raceP1Keys.contains(0x52)) // NO Up Arrow
        assertFalse(raceP1Keys.contains(0x4F)) // NO Right Arrow
        assertTrue(raceP2Keys.contains(0x52)) // Up Arrow
        assertTrue(raceP2Keys.contains(0x4F)) // Right Arrow
        assertFalse(raceP2Keys.contains(0x1A)) // NO W
        assertFalse(raceP2Keys.contains(0x07)) // NO D
        assertTrue(raceP1Keys.intersect(raceP2Keys).isEmpty())
        assertEquals(0x02, raceP1[0].toInt() and 0xFF) // Left Shift (P1 Nitro)
        assertEquals(0x30, raceP2[0].toInt() and 0xFF) // Right Shift (0x20) | Right Ctrl (0x10)

        // Fighting P1 vs P2
        val fightP1 = GameHidGamepadDescriptor.buildFightingKeyboardReport(actionState, 0.10f, splitPlayerSlot = 1)
        val fightP2 = GameHidGamepadDescriptor.buildFightingKeyboardReport(actionState, 0.10f, splitPlayerSlot = 2)
        val fightP1Keys = fightP1.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        val fightP2Keys = fightP2.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        assertTrue(fightP1Keys.intersect(fightP2Keys).isEmpty())
        assertTrue(fightP1Keys.contains(0x1A)) // W
        assertTrue(fightP2Keys.contains(0x52)) // Up Arrow

        // Universal Browser P1 vs P2
        val webP1 = GameHidGamepadDescriptor.buildUniversalBrowserKeyboardReport(
            actionState, 0.10f, KeyMapConfig(), splitPlayerSlot = 1
        )
        val webP2 = GameHidGamepadDescriptor.buildUniversalBrowserKeyboardReport(
            actionState, 0.10f, KeyMapConfig(), splitPlayerSlot = 2
        )
        val webP1Keys = webP1.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        val webP2Keys = webP2.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        assertTrue(webP1Keys.intersect(webP2Keys).isEmpty())
    }

    @Test
    fun mergedSplit1v1_preservesBothPlayersSimultaneouslyIn6Kro() {
        val p1 = GamepadInputState(
            buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_Y,
            leftX = -0.9f,
            rt = 1.0f,
            playerSlot = 1
        )
        val p2 = GamepadInputState(
            buttonsMask = GamepadInputState.BTN_A or GamepadInputState.BTN_Y,
            leftX = 0.9f,
            rt = 1.0f,
            playerSlot = 2
        )
        val merged = GameHidGamepadDescriptor.buildMergedSplit1v1KeyboardReport(
            players = listOf(p1, p2),
            splitBindings = Split1v1BindingsConfig(),
            triggerThreshold = 0.10f,
            profile = GameInputProfile.BROWSER_RACING
        )
        val keys = merged.drop(2).map { it.toInt() and 0xFF }.filter { it != 0 }.toSet()
        // Modifiers carry both P1 Left Shift (0x02) and P2 Right Shift (0x20)
        assertEquals(0x22, merged[0].toInt() and 0xFF)
        // P1: W (0x1A), A (0x04), Space (0x2C) AND P2: Up (0x52), Right (0x4F), Enter (0x28)
        assertTrue(keys.contains(0x1A))
        assertTrue(keys.contains(0x04))
        assertTrue(keys.contains(0x2C))
        assertTrue(keys.contains(0x52))
        assertTrue(keys.contains(0x4F))
        assertTrue(keys.contains(0x28))
    }

    @Test
    fun pythonReceiverAndViewModel_keepMultiplePlayersIndependent() {
        val script = GamePcCompanionScript.buildPythonReceiverScript()
        assertTrue(script.contains("slot_keys = {}"))
        assertTrue(script.contains("addr_to_slot = {}"))
        assertTrue(script.contains("def resolve_player_slot("))
        assertTrue(script.contains("def apply_slot_keys("))
        assertTrue(script.contains("def build_player_keys("))
        assertTrue(script.contains("multi_player = len(slot_last_seen) >= 2"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = GameControllerPreferencesRepository(context)
        repo.resetAllControllerSettings()
        val vm = GameControllerViewModel(context, repo)

        vm.selectGameInputProfile(GameInputProfile.BROWSER_RACING)
        assertEquals(1, vm.uiState.value.activePlayerSlot)
        vm.switchLocalPlayerSlot()
        assertEquals(2, vm.uiState.value.activePlayerSlot)
        assertTrue(vm.uiState.value.settings.local1v1InputSplit)
        assertTrue(vm.uiState.value.infoMessage.orEmpty().contains("P2"))
    }
}

