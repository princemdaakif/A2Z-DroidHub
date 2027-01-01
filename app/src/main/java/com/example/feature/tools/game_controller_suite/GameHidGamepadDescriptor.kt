package com.example.feature.tools.game_controller_suite

/**
 * Self-contained USB HID composite descriptor for native Bluetooth HID Gamepad + Keyboard + Mouse + Consumer Control.
 * Zero dependency on any other module in the app.
 *
 * Report ID 1: Keyboard (8 bytes: [modifier, reserved, k0..k5]; 1-byte LED output)
 * Report ID 2: Relative Mouse (4 bytes: [buttons, dx, dy, wheel])
 * Report ID 3: Consumer Media (2 bytes: [usageLow, usageHigh])
 * Report ID 4: Gamepad (9 bytes: [buttonsLow, buttonsHigh, hatAndPad, leftX, leftY, rightX, rightY, lt, rt])
 *
 * Report IDs 1, 2, and 3 intentionally match `pchid/HidReportDescriptor` (and `COMPAT_COMBO_DESCRIPTOR`
 * IDs 1 and 2) byte-for-byte so Windows' per-MAC Bluetooth HID descriptor cache never drops keys.
 */
object GameHidGamepadDescriptor {

    const val REPORT_ID_KEYBOARD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2
    const val REPORT_ID_CONSUMER: Int = 3
    const val REPORT_ID_GAMEPAD: Int = 4

    const val MEDIA_PLAY_PAUSE: Int = 0x00CD
    const val MEDIA_MUTE: Int = 0x00E2
    const val MEDIA_VOLUME_UP: Int = 0x00E9
    const val MEDIA_VOLUME_DOWN: Int = 0x00EA

    val DESCRIPTOR: ByteArray = byteArrayOf(
        // =====================================================================
        // Report ID 1: Standard Keyboard (matches pchid & compat descriptor ID 1)
        // =====================================================================
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x01.toByte(), //   Report ID (1)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0xE0.toByte(), //   Usage Minimum (Left Ctrl)
        0x29.toByte(), 0xE7.toByte(), //   Usage Maximum (Right GUI)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x95.toByte(), 0x08.toByte(), //   Report Count (8)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Var, Abs)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x81.toByte(), 0x01.toByte(), //   Input (Const)
        // LED Output report (Num Lock / Caps Lock / Scroll Lock) required by Windows hidbth.sys
        0x95.toByte(), 0x05.toByte(), //   Report Count (5)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x05.toByte(), 0x08.toByte(), //   Usage Page (LEDs)
        0x19.toByte(), 0x01.toByte(), //   Usage Minimum (Num Lock)
        0x29.toByte(), 0x05.toByte(), //   Usage Maximum (Kana)
        0x91.toByte(), 0x02.toByte(), //   Output (Data, Var, Abs)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x03.toByte(), //   Report Size (3)
        0x91.toByte(), 0x01.toByte(), //   Output (Const)
        0x95.toByte(), 0x06.toByte(), //   Report Count (6)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x65.toByte(), //   Logical Maximum (101)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0x00.toByte(), //   Usage Minimum (0)
        0x29.toByte(), 0x65.toByte(), //   Usage Maximum (101)
        0x81.toByte(), 0x00.toByte(), //   Input (Data, Array)
        0xC0.toByte(),                // End Collection

        // =====================================================================
        // Report ID 2: Relative Mouse (matches pchid & compat descriptor ID 2)
        // =====================================================================
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x02.toByte(), // Usage (Mouse)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x02.toByte(), //   Report ID (2)
        0x09.toByte(), 0x01.toByte(), //   Usage (Pointer)
        0xA1.toByte(), 0x00.toByte(), //   Collection (Physical)
        0x05.toByte(), 0x09.toByte(), //     Usage Page (Button)
        0x19.toByte(), 0x01.toByte(), //     Usage Minimum (Button 1)
        0x29.toByte(), 0x03.toByte(), //     Usage Maximum (Button 3)
        0x15.toByte(), 0x00.toByte(), //     Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), //     Logical Maximum (1)
        0x95.toByte(), 0x03.toByte(), //     Report Count (3)
        0x75.toByte(), 0x01.toByte(), //     Report Size (1)
        0x81.toByte(), 0x02.toByte(), //     Input (Data, Var, Abs)
        0x95.toByte(), 0x01.toByte(), //     Report Count (1)
        0x75.toByte(), 0x05.toByte(), //     Report Size (5)
        0x81.toByte(), 0x01.toByte(), //     Input (Const)
        0x05.toByte(), 0x01.toByte(), //     Usage Page (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //     Usage (X)
        0x09.toByte(), 0x31.toByte(), //     Usage (Y)
        0x09.toByte(), 0x38.toByte(), //     Usage (Wheel)
        0x15.toByte(), 0x81.toByte(), //     Logical Minimum (-127)
        0x25.toByte(), 0x7F.toByte(), //     Logical Maximum (127)
        0x75.toByte(), 0x08.toByte(), //     Report Size (8)
        0x95.toByte(), 0x03.toByte(), //     Report Count (3)
        0x81.toByte(), 0x06.toByte(), //     Input (Data, Var, Rel)
        0xC0.toByte(),                //   End Collection
        0xC0.toByte(),                // End Collection

        // =====================================================================
        // Report ID 3: Consumer Media Controls (matches pchid descriptor ID 3)
        // =====================================================================
        0x05.toByte(), 0x0C.toByte(), // Usage Page (Consumer)
        0x09.toByte(), 0x01.toByte(), // Usage (Consumer Control)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x03.toByte(), //   Report ID (3)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x26.toByte(), 0xFF.toByte(), 0x03.toByte(), // Logical Maximum (0x03FF)
        0x19.toByte(), 0x00.toByte(), //   Usage Minimum (0)
        0x2A.toByte(), 0xFF.toByte(), 0x03.toByte(), // Usage Maximum (0x03FF)
        0x75.toByte(), 0x10.toByte(), //   Report Size (16)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x81.toByte(), 0x00.toByte(), //   Input (Data, Array)
        0xC0.toByte(),                // End Collection

        // =====================================================================
        // Report ID 4: Standard Gamepad (16 buttons, 8-way Hat, LS X/Y, RS X/Y, LT/RT)
        // =====================================================================
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x05.toByte(), // Usage (Game Pad)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x04.toByte(), //   Report ID (4)
        // 16 Buttons (2 bytes)
        0x05.toByte(), 0x09.toByte(), //   Usage Page (Button)
        0x19.toByte(), 0x01.toByte(), //   Usage Minimum (Button 1)
        0x29.toByte(), 0x10.toByte(), //   Usage Maximum (Button 16)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x95.toByte(), 0x10.toByte(), //   Report Count (16)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Var, Abs)
        // Hat Switch (4 bits) + 4-bit padding (1 byte)
        0x05.toByte(), 0x01.toByte(), //   Usage Page (Generic Desktop)
        0x09.toByte(), 0x39.toByte(), //   Usage (Hat switch)
        0x15.toByte(), 0x01.toByte(), //   Logical Minimum (1)
        0x25.toByte(), 0x08.toByte(), //   Logical Maximum (8)
        0x35.toByte(), 0x00.toByte(), //   Physical Minimum (0)
        0x46.toByte(), 0x3B.toByte(), 0x01.toByte(), // Physical Maximum (315)
        0x65.toByte(), 0x14.toByte(), //   Unit (Eng Rot: Angular Pos)
        0x75.toByte(), 0x04.toByte(), //   Report Size (4)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x81.toByte(), 0x42.toByte(), //   Input (Data, Var, Abs, Null)
        0x75.toByte(), 0x04.toByte(), //   Report Size (4)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x81.toByte(), 0x03.toByte(), //   Input (Const, Var, Abs)
        // LS X/Y, RS X/Y (4 signed 8-bit axes: -127..127)
        0x05.toByte(), 0x01.toByte(), //   Usage Page (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //   Usage (X)
        0x09.toByte(), 0x31.toByte(), //   Usage (Y)
        0x09.toByte(), 0x32.toByte(), //   Usage (Z - Right Stick X)
        0x09.toByte(), 0x35.toByte(), //   Usage (Rz - Right Stick Y)
        0x15.toByte(), 0x81.toByte(), //   Logical Minimum (-127)
        0x25.toByte(), 0x7F.toByte(), //   Logical Maximum (127)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x95.toByte(), 0x04.toByte(), //   Report Count (4)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Var, Abs)
        // Analog Triggers LT & RT (2 unsigned 8-bit axes: 0..255 -> Rx, Ry)
        0x09.toByte(), 0x33.toByte(), //   Usage (Rx - Left Trigger)
        0x09.toByte(), 0x34.toByte(), //   Usage (Ry - Right Trigger)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x26.toByte(), 0xFF.toByte(), 0x00.toByte(), // Logical Maximum (255)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x95.toByte(), 0x02.toByte(), //   Report Count (2)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Var, Abs)
        0xC0.toByte()                 // End Collection
    )

    const val COMPAT_REPORT_ID_KEYBOARD: Int = 1
    const val COMPAT_REPORT_ID_MOUSE: Int = 2

    /**
     * Windows 10/11 strict fallback HID descriptor (Boot-layout Keyboard with LED Output + Relative Mouse).
     * Used automatically when a paired PC rejects or times out on the full 4-report Gamepad descriptor.
     */
    val COMPAT_COMBO_DESCRIPTOR: ByteArray = byteArrayOf(
        // Report ID 1: Keyboard (8-byte input + 1-byte LED output)
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x06.toByte(),
        0xA1.toByte(), 0x01.toByte(),
        0x85.toByte(), 0x01.toByte(),
        0x05.toByte(), 0x07.toByte(),
        0x19.toByte(), 0xE0.toByte(),
        0x29.toByte(), 0xE7.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x08.toByte(),
        0x81.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x81.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x05.toByte(),
        0x75.toByte(), 0x01.toByte(),
        0x05.toByte(), 0x08.toByte(),
        0x19.toByte(), 0x01.toByte(),
        0x29.toByte(), 0x05.toByte(),
        0x91.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x03.toByte(),
        0x91.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x06.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x65.toByte(),
        0x05.toByte(), 0x07.toByte(),
        0x19.toByte(), 0x00.toByte(),
        0x29.toByte(), 0x65.toByte(),
        0x81.toByte(), 0x00.toByte(),
        0xC0.toByte(),
        // Report ID 2: Relative Mouse (4-byte input)
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x02.toByte(),
        0xA1.toByte(), 0x01.toByte(),
        0x85.toByte(), 0x02.toByte(),
        0x09.toByte(), 0x01.toByte(),
        0xA1.toByte(), 0x00.toByte(),
        0x05.toByte(), 0x09.toByte(),
        0x19.toByte(), 0x01.toByte(),
        0x29.toByte(), 0x03.toByte(),
        0x15.toByte(), 0x00.toByte(),
        0x25.toByte(), 0x01.toByte(),
        0x95.toByte(), 0x03.toByte(),
        0x75.toByte(), 0x01.toByte(),
        0x81.toByte(), 0x02.toByte(),
        0x95.toByte(), 0x01.toByte(),
        0x75.toByte(), 0x05.toByte(),
        0x81.toByte(), 0x01.toByte(),
        0x05.toByte(), 0x01.toByte(),
        0x09.toByte(), 0x30.toByte(),
        0x09.toByte(), 0x31.toByte(),
        0x09.toByte(), 0x38.toByte(),
        0x15.toByte(), 0x81.toByte(),
        0x25.toByte(), 0x7F.toByte(),
        0x75.toByte(), 0x08.toByte(),
        0x95.toByte(), 0x03.toByte(),
        0x81.toByte(), 0x06.toByte(),
        0xC0.toByte(),
        0xC0.toByte()
    )

    enum class BtDeviceCategory {
        PC,
        TV,
        OTHER_ACCESSORY
    }

    /**
     * Classifies paired/discovered Bluetooth devices accurately so headphones, earbuds,
     * and smartwatches are never mislabeled as PCs or Smart TVs.
     */
    fun classifyBluetoothDevice(
        name: String?,
        majorClass: Int?,
        deviceClass: Int? = null
    ): BtDeviceCategory {
        val lower = name.orEmpty().trim().lowercase()
        val isExplicitAccessoryName = lower.contains("airpod") ||
            lower.contains("tws") ||
            lower.contains("buds") ||
            lower.contains("earbud") ||
            lower.contains("headphone") ||
            lower.contains("headset") ||
            lower.contains("earphone") ||
            lower.contains("watch") ||
            lower.contains("band") ||
            lower.contains("neckband") ||
            lower.contains("speaker") ||
            lower.contains("soundbar") ||
            lower.contains("jbl") ||
            lower.contains("boat") ||
            lower.contains("rockerz") ||
            lower.contains("airdopes") ||
            lower.contains("enc") ||
            lower.contains("car ") ||
            lower.contains("obd")

        if (isExplicitAccessoryName) return BtDeviceCategory.OTHER_ACCESSORY

        val isExplicitTvName = lower.contains("tv") ||
            lower.contains("media center") ||
            lower.contains("bravia") ||
            lower.contains("roku") ||
            lower.contains("fire stick") ||
            lower.contains("firetv") ||
            lower.contains("fire tv") ||
            lower.contains("shield") ||
            lower.contains("mi box") ||
            lower.contains("chromecast") ||
            lower.contains("webos") ||
            lower.contains("tizen") ||
            lower.contains("android tv") ||
            lower.contains("google tv") ||
            lower.contains("projector")

        if (isExplicitTvName) return BtDeviceCategory.TV

        val isExplicitPcName = lower.startsWith("desktop-") ||
            lower.startsWith("laptop-") ||
            lower.startsWith("win-") ||
            lower.contains("macbook") ||
            lower.contains("imac") ||
            lower.contains("thinkpad") ||
            lower.contains("pavilion") ||
            lower.contains("inspiron") ||
            lower.contains("legion") ||
            lower.contains("surface") ||
            lower.contains("windows") ||
            lower.contains("ubuntu") ||
            lower.contains("linux") ||
            lower.contains(" pc")

        if (isExplicitPcName) return BtDeviceCategory.PC

        // Bluetooth Class of Device (Major & Minor) constants without Android SDK dependency
        return when (majorClass) {
            0x0100 /* Major.COMPUTER */ -> BtDeviceCategory.PC
            0x0400 /* Major.AUDIO_VIDEO */ -> when (deviceClass) {
                0x043C /* VIDEO_DISPLAY_AND_LOUDSPEAKER */,
                0x0424 /* SET_TOP_BOX */,
                0x0434 /* VIDEO_CONFERENCING */,
                0x042C /* VIDEO_MONITOR */ -> BtDeviceCategory.TV
                else -> BtDeviceCategory.OTHER_ACCESSORY
            }
            0x0200 /* Major.PHONE */,
            0x0700 /* Major.WEARABLE */,
            0x0900 /* Major.HEALTH */,
            0x0500 /* Major.PERIPHERAL */,
            0x0600 /* Major.IMAGING */,
            0x0800 /* Major.TOY */ -> BtDeviceCategory.OTHER_ACCESSORY
            else -> if (lower.isBlank() || lower.matches(Regex("^[0-9a-f]{2}(:[0-9a-f]{2}){5}$"))) {
                BtDeviceCategory.OTHER_ACCESSORY
            } else {
                BtDeviceCategory.OTHER_ACCESSORY
            }
        }
    }

    /**
     * Unique, <= 32-char SDP name per phone so Windows/Mac/Linux hosts cache cleanly.
     */
    fun buildUniqueSdpName(deviceLabel: String?): String {
        val clean = deviceLabel
            ?.replace(Regex("""[^A-Za-z0-9 _-]"""), " ")
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return "DroidHub Gamepad"
        val candidate = "DroidHub Pad - $clean"
        return if (candidate.length <= 32) candidate else candidate.take(32).trimEnd()
    }

    fun buildGamepadReport(state: GamepadInputState): ByteArray {
        val m = state.buttonsMask
        var hidButtons = 0
        if ((m and GamepadInputState.BTN_A) != 0) hidButtons = hidButtons or (1 shl 0)
        if ((m and GamepadInputState.BTN_B) != 0) hidButtons = hidButtons or (1 shl 1)
        if ((m and GamepadInputState.BTN_X) != 0) hidButtons = hidButtons or (1 shl 2)
        if ((m and GamepadInputState.BTN_Y) != 0) hidButtons = hidButtons or (1 shl 3)
        if ((m and GamepadInputState.BTN_LB) != 0) hidButtons = hidButtons or (1 shl 4)
        if ((m and GamepadInputState.BTN_RB) != 0) hidButtons = hidButtons or (1 shl 5)
        if ((m and GamepadInputState.BTN_VIEW) != 0) hidButtons = hidButtons or (1 shl 6)
        if ((m and GamepadInputState.BTN_MENU) != 0) hidButtons = hidButtons or (1 shl 7)
        if ((m and GamepadInputState.BTN_L3) != 0) hidButtons = hidButtons or (1 shl 8)
        if ((m and GamepadInputState.BTN_R3) != 0) hidButtons = hidButtons or (1 shl 9)
        if ((m and GamepadInputState.BTN_GUIDE) != 0) hidButtons = hidButtons or (1 shl 10)
        if ((m and GamepadInputState.BTN_M1) != 0) hidButtons = hidButtons or (1 shl 11)

        val up = (m and GamepadInputState.BTN_DPAD_UP) != 0
        val down = (m and GamepadInputState.BTN_DPAD_DOWN) != 0
        val left = (m and GamepadInputState.BTN_DPAD_LEFT) != 0
        val right = (m and GamepadInputState.BTN_DPAD_RIGHT) != 0
        val hat = when {
            up && right -> 2
            right && down -> 4
            down && left -> 6
            left && up -> 8
            up -> 1
            right -> 3
            down -> 5
            left -> 7
            else -> 0
        }

        return byteArrayOf(
            (hidButtons and 0xFF).toByte(),
            ((hidButtons ushr 8) and 0xFF).toByte(),
            (hat and 0x0F).toByte(),
            (state.leftX.coerceIn(-1f, 1f) * 127f).toInt().coerceIn(-127, 127).toByte(),
            (state.leftY.coerceIn(-1f, 1f) * 127f).toInt().coerceIn(-127, 127).toByte(),
            (state.rightX.coerceIn(-1f, 1f) * 127f).toInt().coerceIn(-127, 127).toByte(),
            (state.rightY.coerceIn(-1f, 1f) * 127f).toInt().coerceIn(-127, 127).toByte(),
            (state.lt.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255).toByte(),
            (state.rt.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255).toByte()
        )
    }

    fun buildMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-127, 127).toByte(),
        dy.coerceIn(-127, 127).toByte(),
        wheel.coerceIn(-127, 127).toByte()
    )

    fun buildConsumerReport(usage: Int): ByteArray = byteArrayOf(
        (usage and 0xFF).toByte(),
        ((usage ushr 8) and 0xFF).toByte()
    )

    fun buildKeyboardReport(modifierMask: Int, keys: IntArray): ByteArray {
        val out = ByteArray(8)
        out[0] = (modifierMask and 0xFF).toByte()
        for (i in 0 until minOf(6, keys.size)) {
            out[2 + i] = (keys[i] and 0xFF).toByte()
        }
        return out
    }

    fun mouseButtonMaskForLabel(label: String): Int {
        return when (label.trim().uppercase()) {
            "LEFT CLICK", "LMB", "MOUSE 1", "CLICK" -> 0x01
            "RIGHT CLICK", "RMB", "MOUSE 2" -> 0x02
            "MIDDLE CLICK", "MMB", "MOUSE 3" -> 0x04
            else -> 0
        }
    }

    fun parseMacroSequence(command: String): Pair<Int, IntArray> {
        val tokens = command.split("+").map { it.trim() }.filter { it.isNotEmpty() }
        var mod = 0
        val keys = mutableListOf<Int>()
        for (token in tokens) {
            val (m, k) = keyLabelToHidUsage(token)
            mod = mod or m
            if (k != 0 && keys.size < 6) keys += k
        }
        return mod to keys.toIntArray()
    }

    /**
     * Builds a composite 6KRO keyboard report for CrazyGames & browser racing games.
     * In solo mode (`splitPlayerSlot == null`), emits BOTH WASD and Arrow keys so any HTML5 racer responds.
     * When `splitPlayerSlot != null` (1v1 multiplayer), isolates each player to non-overlapping keys:
     *   P1 -> WASD + Space / Left Shift / R / E
     *   P2 -> Arrow Keys + Enter / Right Shift / Right Ctrl / M
     */
    fun buildRacingKeyboardReport(
        state: GamepadInputState,
        triggerThreshold: Float,
        splitPlayerSlot: Int? = null
    ): ByteArray {
        val keys = mutableListOf<Int>()
        var mod = 0
        fun addUsage(label: String) {
            val (m, k) = keyLabelToHidUsage(label)
            mod = mod or m
            if (k != 0 && keys.size < 6 && !keys.contains(k)) keys += k
        }
        val steerDeadzone = 0.24f
        val gas = state.rt >= triggerThreshold || state.leftY < -steerDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_UP) != 0
        val brake = state.lt >= triggerThreshold || state.leftY > steerDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_DOWN) != 0
        val steerLeft = state.leftX < -steerDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_LEFT) != 0
        val steerRight = state.leftX > steerDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_RIGHT) != 0

        if (splitPlayerSlot != null) {
            val (upKey, downKey, leftKey, rightKey) = splitDirKeysForSlot(splitPlayerSlot)
            if (gas && brake) addUsage(downKey)
            else if (gas) addUsage(upKey)
            else if (brake) addUsage(downKey)
            if (steerLeft && !steerRight) addUsage(leftKey)
            else if (steerRight && !steerLeft) addUsage(rightKey)
            appendSlotActionKeys(splitPlayerSlot, state, racingMode = true, fightingMode = false, ::addUsage)
            return buildKeyboardReport(mod, keys.toIntArray())
        }

        if (gas && brake) {
            // Brake override avoids wasting 2 HID slots when thumbs briefly overlap pedals
            addUsage("S")
            addUsage("Down Arrow")
        } else if (gas) {
            addUsage("W")
            addUsage("Up Arrow")
        } else if (brake) {
            addUsage("S")
            addUsage("Down Arrow")
        }
        // Only emit steering when left and right are not simultaneously conflicting, keeping 6KRO clear for Drift/Reset
        if (steerLeft && !steerRight) {
            addUsage("A")
            addUsage("Left Arrow")
        } else if (steerRight && !steerLeft) {
            addUsage("D")
            addUsage("Right Arrow")
        }
        // Core actions: Drift (Space) and Nitro (Left Shift modifier, uses 0 slots) fit reliably in 6KRO
        if ((state.buttonsMask and GamepadInputState.BTN_A) != 0) addUsage("Space")
        if ((state.buttonsMask and GamepadInputState.BTN_Y) != 0) addUsage("Left Shift")
        if ((state.buttonsMask and GamepadInputState.BTN_B) != 0) addUsage("R")
        if ((state.buttonsMask and GamepadInputState.BTN_X) != 0) addUsage("E")
        if ((state.buttonsMask and GamepadInputState.BTN_LB) != 0) addUsage("Q")
        if ((state.buttonsMask and GamepadInputState.BTN_RB) != 0) addUsage("C")
        if ((state.buttonsMask and GamepadInputState.BTN_VIEW) != 0) addUsage("Tab")
        if ((state.buttonsMask and GamepadInputState.BTN_MENU) != 0) addUsage("Esc")

        return buildKeyboardReport(mod, keys.toIntArray())
    }

    /**
     * Builds a composite 6KRO keyboard report for Arcade & Browser Fighting games.
     * In solo mode (`splitPlayerSlot == null`), emits both WASD and Arrow keys; 6 fight buttons emit J/K/L/U/I/O.
     * When `splitPlayerSlot != null` (1v1 multiplayer), isolates each player to non-overlapping keys.
     */
    fun buildFightingKeyboardReport(
        state: GamepadInputState,
        triggerThreshold: Float,
        splitPlayerSlot: Int? = null
    ): ByteArray {
        val keys = mutableListOf<Int>()
        var mod = 0
        fun addUsage(label: String) {
            val (m, k) = keyLabelToHidUsage(label)
            mod = mod or m
            if (k != 0 && keys.size < 6 && !keys.contains(k)) keys += k
        }
        val moveDeadzone = 0.24f
        val up = state.leftY < -moveDeadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_UP) != 0
        val down = state.leftY > moveDeadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_DOWN) != 0
        val left = state.leftX < -moveDeadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_LEFT) != 0
        val right = state.leftX > moveDeadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_RIGHT) != 0

        if (splitPlayerSlot != null) {
            val (upKey, downKey, leftKey, rightKey) = splitDirKeysForSlot(splitPlayerSlot)
            if (up) addUsage(upKey)
            if (down) addUsage(downKey)
            if (left) addUsage(leftKey)
            if (right) addUsage(rightKey)
            appendSlotActionKeys(splitPlayerSlot, state, racingMode = false, fightingMode = true, ::addUsage)
            return buildKeyboardReport(mod, keys.toIntArray())
        }

        if (up) { addUsage("W"); addUsage("Up Arrow") }
        if (down) { addUsage("S"); addUsage("Down Arrow") }
        if (left) { addUsage("A"); addUsage("Left Arrow") }
        if (right) { addUsage("D"); addUsage("Right Arrow") }

        // 6-button arcade mapping: LP(X)=J, HP(Y)=K, SP(RB)=L, LK(A)=U, HK(B)=I, BLK(LB)=O
        if ((state.buttonsMask and GamepadInputState.BTN_X) != 0) addUsage("J")
        if ((state.buttonsMask and GamepadInputState.BTN_Y) != 0) addUsage("K")
        if ((state.buttonsMask and GamepadInputState.BTN_RB) != 0) addUsage("L")
        if ((state.buttonsMask and GamepadInputState.BTN_A) != 0) addUsage("U")
        if ((state.buttonsMask and GamepadInputState.BTN_B) != 0) addUsage("I")
        if ((state.buttonsMask and GamepadInputState.BTN_LB) != 0) addUsage("O")
        if (state.rt >= triggerThreshold) addUsage("Space")
        if (state.lt >= triggerThreshold) addUsage("Left Shift")
        if ((state.buttonsMask and GamepadInputState.BTN_VIEW) != 0) addUsage("Tab")
        if ((state.buttonsMask and GamepadInputState.BTN_MENU) != 0) addUsage("Esc")

        return buildKeyboardReport(mod, keys.toIntArray())
    }

    /**
     * Universal browser keyboard report for CrazyGames/Poki when Mouse Look toggle is OFF.
     * In solo mode (`splitPlayerSlot == null`), emits WASD + Arrows simultaneously.
     * When `splitPlayerSlot != null`, isolates each player to non-overlapping keys.
     */
    fun buildUniversalBrowserKeyboardReport(
        state: GamepadInputState,
        triggerThreshold: Float,
        keyMapConfig: KeyMapConfig,
        splitPlayerSlot: Int? = null
    ): ByteArray {
        val keys = mutableListOf<Int>()
        var mod = 0
        fun addUsage(label: String) {
            if (mouseButtonMaskForLabel(label) != 0) return
            val (m, k) = keyLabelToHidUsage(label)
            mod = mod or m
            if (k != 0 && keys.size < 6 && !keys.contains(k)) keys += k
        }
        val moveDeadzone = 0.24f
        val up = state.rt >= triggerThreshold || state.leftY < -moveDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_UP) != 0
        val down = state.lt >= triggerThreshold || state.leftY > moveDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_DOWN) != 0
        val left = state.leftX < -moveDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_LEFT) != 0
        val right = state.leftX > moveDeadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_RIGHT) != 0

        if (splitPlayerSlot != null) {
            val (upKey, downKey, leftKey, rightKey) = splitDirKeysForSlot(splitPlayerSlot)
            if (up) addUsage(upKey)
            if (down) addUsage(downKey)
            if (left) addUsage(leftKey)
            if (right) addUsage(rightKey)
            if (splitPlayerSlot == 1) {
                if ((state.buttonsMask and GamepadInputState.BTN_A) != 0) addUsage(keyMapConfig.aKey)
                if ((state.buttonsMask and GamepadInputState.BTN_B) != 0) addUsage(keyMapConfig.bKey)
                if ((state.buttonsMask and GamepadInputState.BTN_X) != 0) addUsage(keyMapConfig.xKey)
                if ((state.buttonsMask and GamepadInputState.BTN_Y) != 0) addUsage(keyMapConfig.yKey)
                if ((state.buttonsMask and GamepadInputState.BTN_LB) != 0) addUsage(keyMapConfig.lbKey)
                if ((state.buttonsMask and GamepadInputState.BTN_RB) != 0) addUsage(keyMapConfig.rbKey)
            } else {
                appendSlotActionKeys(splitPlayerSlot, state, racingMode = false, fightingMode = false, ::addUsage)
            }
            if ((state.buttonsMask and GamepadInputState.BTN_VIEW) != 0) addUsage("Tab")
            if ((state.buttonsMask and GamepadInputState.BTN_MENU) != 0) addUsage("Esc")
            return buildKeyboardReport(mod, keys.toIntArray())
        }

        if (up) { addUsage("W"); addUsage("Up Arrow") }
        if (down) { addUsage("S"); addUsage("Down Arrow") }
        if (left) { addUsage("A"); addUsage("Left Arrow") }
        if (right) { addUsage("D"); addUsage("Right Arrow") }
        if ((state.buttonsMask and GamepadInputState.BTN_A) != 0) addUsage(keyMapConfig.aKey)
        if ((state.buttonsMask and GamepadInputState.BTN_B) != 0) addUsage(keyMapConfig.bKey)
        if ((state.buttonsMask and GamepadInputState.BTN_X) != 0) addUsage(keyMapConfig.xKey)
        if ((state.buttonsMask and GamepadInputState.BTN_Y) != 0) addUsage(keyMapConfig.yKey)
        if ((state.buttonsMask and GamepadInputState.BTN_LB) != 0) addUsage(keyMapConfig.lbKey)
        if ((state.buttonsMask and GamepadInputState.BTN_RB) != 0) addUsage(keyMapConfig.rbKey)
        if ((state.buttonsMask and GamepadInputState.BTN_VIEW) != 0) addUsage("Tab")
        if ((state.buttonsMask and GamepadInputState.BTN_MENU) != 0) addUsage("Esc")

        return buildKeyboardReport(mod, keys.toIntArray())
    }

    /**
     * Collects non-overlapping key labels for a single player slot in 1v1 / 4P split keyboard mode.
     */
    fun collectSplitPlayerKeys(
        state: GamepadInputState,
        bindings: SplitPlayerBindings,
        triggerThreshold: Float,
        profile: GameInputProfile = GameInputProfile.BROWSER_1V1_SPLIT,
        includeTriggersAsDir: Boolean = true
    ): List<String> {
        val out = mutableListOf<String>()
        val deadzone = 0.24f
        val slot = state.playerSlot.coerceIn(1, 4)
        val useDir = when (slot) {
            1, 2 -> listOf(bindings.up, bindings.down, bindings.left, bindings.right)
            3 -> listOf("I", "K", "J", "L")
            else -> listOf("T", "G", "F", "H")
        }
        val isRacing = profile == GameInputProfile.BROWSER_RACING
        val isFighting = profile == GameInputProfile.BROWSER_FIGHTING
        val rtAsGas = includeTriggersAsDir && (isRacing || profile == GameInputProfile.BROWSER_1V1_SPLIT || profile == GameInputProfile.BROWSER_WASD_MOUSE)
        val up = (rtAsGas && state.rt >= triggerThreshold) || state.leftY < -deadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_UP) != 0
        val down = (rtAsGas && state.lt >= triggerThreshold) || state.leftY > deadzone ||
            (state.buttonsMask and GamepadInputState.BTN_DPAD_DOWN) != 0
        val left = state.leftX < -deadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_LEFT) != 0
        val right = state.leftX > deadzone || (state.buttonsMask and GamepadInputState.BTN_DPAD_RIGHT) != 0

        if (up) out += useDir[0]
        if (down) out += useDir[1]
        if (left) out += useDir[2]
        if (right) out += useDir[3]

        if (isFighting || isRacing) {
            appendSlotActionKeys(slot, state, racingMode = isRacing, fightingMode = isFighting) { label ->
                out += label
            }
        } else if (slot == 1 || slot == 2) {
            if ((state.buttonsMask and GamepadInputState.BTN_A) != 0) out += bindings.aKey
            if ((state.buttonsMask and GamepadInputState.BTN_B) != 0) out += bindings.bKey
            if ((state.buttonsMask and GamepadInputState.BTN_X) != 0) out += bindings.xKey
            if ((state.buttonsMask and GamepadInputState.BTN_Y) != 0) out += bindings.yKey
            if (state.rt >= triggerThreshold && !rtAsGas) out += bindings.rtKey
        } else {
            appendSlotActionKeys(slot, state, racingMode = false, fightingMode = false) { label ->
                out += label
            }
        }
        return out
    }

    /**
     * Merges up to 4 players into a single Bluetooth HID 6KRO keyboard report with fair per-player
     * allocation so Player 1 holding multiple buttons never locks out Player 2's steering or actions.
     */
    fun buildMergedSplit1v1KeyboardReport(
        players: List<GamepadInputState>,
        splitBindings: Split1v1BindingsConfig,
        triggerThreshold: Float,
        profile: GameInputProfile = GameInputProfile.BROWSER_1V1_SPLIT
    ): ByteArray {
        val activePlayers = players.sortedBy { it.playerSlot }
        val perPlayerLists = activePlayers.map { p ->
            val b = if (p.playerSlot == 2) splitBindings.p2 else splitBindings.p1
            collectSplitPlayerKeys(p, b, triggerThreshold, profile)
        }
        var mod = 0
        val keys = mutableListOf<Int>()
        fun addLabel(label: String) {
            if (mouseButtonMaskForLabel(label) != 0) return
            val (m, k) = keyLabelToHidUsage(label)
            mod = mod or m
            if (k != 0 && keys.size < 6 && !keys.contains(k)) keys += k
        }
        // First pass: apply all zero-slot modifiers (Shift/Ctrl/Alt) across every player
        perPlayerLists.forEach { list ->
            list.forEach { label ->
                val (m, k) = keyLabelToHidUsage(label)
                if (m != 0 && k == 0) mod = mod or m
            }
        }
        // Second pass: round-robin non-modifier keys so P1 and P2 share the 6KRO slots fairly
        val maxLen = perPlayerLists.maxOfOrNull { it.size } ?: 0
        for (idx in 0 until maxLen) {
            for (list in perPlayerLists) {
                if (idx < list.size) {
                    val label = list[idx]
                    val (m, k) = keyLabelToHidUsage(label)
                    if (k != 0) addLabel(label) else mod = mod or m
                }
            }
            if (keys.size >= 6) break
        }
        return buildKeyboardReport(mod, keys.toIntArray())
    }

    private data class DirKeys(val up: String, val down: String, val left: String, val right: String)

    private fun splitDirKeysForSlot(slot: Int): DirKeys = when (slot) {
        2 -> DirKeys("Up Arrow", "Down Arrow", "Left Arrow", "Right Arrow")
        3 -> DirKeys("I", "K", "J", "L")
        4 -> DirKeys("T", "G", "F", "H")
        else -> DirKeys("W", "S", "A", "D")
    }

    private fun appendSlotActionKeys(
        slot: Int,
        state: GamepadInputState,
        racingMode: Boolean,
        fightingMode: Boolean,
        add: (String) -> Unit
    ) {
        val m = state.buttonsMask
        when (slot) {
            2 -> {
                if (fightingMode) {
                    if ((m and GamepadInputState.BTN_X) != 0) add("1")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("2")
                    if ((m and GamepadInputState.BTN_RB) != 0) add("3")
                    if ((m and GamepadInputState.BTN_A) != 0) add("4")
                    if ((m and GamepadInputState.BTN_B) != 0) add("5")
                    if ((m and GamepadInputState.BTN_LB) != 0) add("6")
                } else if (racingMode) {
                    if ((m and GamepadInputState.BTN_A) != 0) add("Enter")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("Right Shift")
                    if ((m and GamepadInputState.BTN_B) != 0) add("M")
                    if ((m and GamepadInputState.BTN_X) != 0) add("Right Ctrl")
                    if ((m and GamepadInputState.BTN_LB) != 0) add(",")
                    if ((m and GamepadInputState.BTN_RB) != 0) add(".")
                } else {
                    if ((m and GamepadInputState.BTN_A) != 0) add("Enter")
                    if ((m and GamepadInputState.BTN_B) != 0) add("Right Shift")
                    if ((m and GamepadInputState.BTN_X) != 0) add("Right Ctrl")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("M")
                    if ((m and GamepadInputState.BTN_LB) != 0) add(",")
                    if ((m and GamepadInputState.BTN_RB) != 0) add(".")
                }
            }
            3 -> {
                if ((m and GamepadInputState.BTN_A) != 0) add("7")
                if ((m and GamepadInputState.BTN_B) != 0) add("8")
                if ((m and GamepadInputState.BTN_X) != 0) add("9")
                if ((m and GamepadInputState.BTN_Y) != 0) add("0")
            }
            4 -> {
                if ((m and GamepadInputState.BTN_A) != 0) add("Z")
                if ((m and GamepadInputState.BTN_B) != 0) add("X")
                if ((m and GamepadInputState.BTN_X) != 0) add("C")
                if ((m and GamepadInputState.BTN_Y) != 0) add("V")
            }
            else -> {
                if (fightingMode) {
                    if ((m and GamepadInputState.BTN_X) != 0) add("J")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("K")
                    if ((m and GamepadInputState.BTN_RB) != 0) add("L")
                    if ((m and GamepadInputState.BTN_A) != 0) add("U")
                    if ((m and GamepadInputState.BTN_B) != 0) add("I")
                    if ((m and GamepadInputState.BTN_LB) != 0) add("O")
                } else if (racingMode) {
                    if ((m and GamepadInputState.BTN_A) != 0) add("Space")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("Left Shift")
                    if ((m and GamepadInputState.BTN_B) != 0) add("R")
                    if ((m and GamepadInputState.BTN_X) != 0) add("E")
                    if ((m and GamepadInputState.BTN_LB) != 0) add("Q")
                    if ((m and GamepadInputState.BTN_RB) != 0) add("C")
                } else {
                    if ((m and GamepadInputState.BTN_A) != 0) add("Space")
                    if ((m and GamepadInputState.BTN_B) != 0) add("F")
                    if ((m and GamepadInputState.BTN_X) != 0) add("G")
                    if ((m and GamepadInputState.BTN_Y) != 0) add("E")
                    if ((m and GamepadInputState.BTN_LB) != 0) add("Q")
                    if ((m and GamepadInputState.BTN_RB) != 0) add("Left Shift")
                }
            }
        }
    }

    fun keyLabelToHidUsage(label: String): Pair<Int, Int> {
        val trimmed = label.trim()
        return when (trimmed.uppercase()) {
            "W" -> 0 to 0x1A
            "A" -> 0 to 0x04
            "S" -> 0 to 0x16
            "D" -> 0 to 0x07
            "E" -> 0 to 0x08
            "F" -> 0 to 0x09
            "G" -> 0 to 0x0A
            "M" -> 0 to 0x10
            "Q" -> 0 to 0x14
            "R" -> 0 to 0x15
            "C" -> 0 to 0x06
            "1" -> 0 to 0x1E
            "2" -> 0 to 0x1F
            "3" -> 0 to 0x20
            "4" -> 0 to 0x21
            "5" -> 0 to 0x22
            "6" -> 0 to 0x23
            "7" -> 0 to 0x24
            "8" -> 0 to 0x25
            "9" -> 0 to 0x26
            "0" -> 0 to 0x27
            "SPACE" -> 0 to 0x2C
            "ENTER", "RETURN" -> 0 to 0x28
            "ESC", "ESCAPE" -> 0 to 0x29
            "BACKSPACE", "BS" -> 0 to 0x2A
            "TAB" -> 0 to 0x2B
            "LEFT SHIFT", "SHIFT", "L-SHIFT", "LSHIFT" -> 0x02 to 0x00
            "RIGHT SHIFT", "R-SHIFT", "RSHIFT" -> 0x20 to 0x00
            "LEFT CTRL", "CTRL", "L-CTRL", "LCTRL" -> 0x01 to 0x00
            "RIGHT CTRL", "R-CTRL", "RCTRL" -> 0x10 to 0x00
            "LEFT ALT", "ALT", "L-ALT", "LALT" -> 0x04 to 0x00
            "RIGHT ALT", "R-ALT", "RALT" -> 0x40 to 0x00
            "WIN", "META", "SUPER", "GUI", "LWIN" -> 0x08 to 0x00
            "UP ARROW", "UP" -> 0 to 0x52
            "DOWN ARROW", "DOWN" -> 0 to 0x51
            "LEFT ARROW", "LEFT" -> 0 to 0x50
            "RIGHT ARROW", "RIGHT" -> 0 to 0x4F
            "-" -> 0 to 0x2D
            "=" -> 0 to 0x2E
            "[" -> 0 to 0x2F
            "]" -> 0 to 0x30
            ";" -> 0 to 0x33
            "'" -> 0 to 0x34
            "," -> 0 to 0x36
            "." -> 0 to 0x37
            "/" -> 0 to 0x38
            "F1" -> 0 to 0x3A
            "F2" -> 0 to 0x3B
            "F3" -> 0 to 0x3C
            "F4" -> 0 to 0x3D
            "F5" -> 0 to 0x3E
            "F6" -> 0 to 0x3F
            "F7" -> 0 to 0x40
            "F8" -> 0 to 0x41
            "F9" -> 0 to 0x42
            "F10" -> 0 to 0x43
            "F11" -> 0 to 0x44
            "F12" -> 0 to 0x45
            else -> {
                val c = trimmed.firstOrNull()?.uppercaseChar()
                when {
                    c != null && c in 'A'..'Z' -> 0 to (0x04 + (c - 'A'))
                    c != null && c in '1'..'9' -> 0 to (0x1E + (c - '1'))
                    c == '0' -> 0 to 0x27
                    else -> 0 to 0x00
                }
            }
        }
    }
}
