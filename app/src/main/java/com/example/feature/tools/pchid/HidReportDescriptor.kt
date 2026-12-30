package com.example.feature.tools.pchid

/**
 * Pure-Kotlin composite USB HID descriptor, usage codes, US keyboard mapper, and report encoders.
 * Works directly with Android's BluetoothHidDevice API without any PC software.
 *
 * Report ID 1: Keyboard (8-byte Input: [modifier, reserved, k0..k5]; 1-byte Output: LED bits)
 * Report ID 2: Relative Mouse (4-byte Input: [buttons, dx, dy, wheel])
 * Report ID 3: Consumer Media Control (2-byte Input: [usageLow, usageHigh])
 */
object HidReportDescriptor {

    const val REPORT_ID_KEYBOARD: Int = 1
    const val REPORT_ID_MOUSE: Int = 2
    const val REPORT_ID_CONSUMER: Int = 3

    // Modifier bitmask (byte 0 of Keyboard report)
    const val MOD_LEFT_CTRL: Int = 0x01
    const val MOD_LEFT_SHIFT: Int = 0x02
    const val MOD_LEFT_ALT: Int = 0x04
    const val MOD_LEFT_GUI: Int = 0x08 // Windows / Super / Command
    const val MOD_RIGHT_CTRL: Int = 0x10
    const val MOD_RIGHT_SHIFT: Int = 0x20
    const val MOD_RIGHT_ALT: Int = 0x40
    const val MOD_RIGHT_GUI: Int = 0x80

    // Keyboard Output LED bitmask (from host via onSetReport)
    const val LED_NUM_LOCK: Int = 0x01
    const val LED_CAPS_LOCK: Int = 0x02
    const val LED_SCROLL_LOCK: Int = 0x04

    // Mouse button bitmask (byte 0 of Mouse report)
    const val MOUSE_LEFT: Int = 0x01
    const val MOUSE_RIGHT: Int = 0x02
    const val MOUSE_MIDDLE: Int = 0x04

    // Standard HID Keyboard Usage IDs (Usage Page 0x07)
    const val KEY_ENTER: Int = 0x28
    const val KEY_ESCAPE: Int = 0x29
    const val KEY_BACKSPACE: Int = 0x2A
    const val KEY_TAB: Int = 0x2B
    const val KEY_SPACE: Int = 0x2C
    const val KEY_MINUS: Int = 0x2D
    const val KEY_EQUAL: Int = 0x2E
    const val KEY_LEFT_BRACKET: Int = 0x2F
    const val KEY_RIGHT_BRACKET: Int = 0x30
    const val KEY_BACKSLASH: Int = 0x31
    const val KEY_SEMICOLON: Int = 0x33
    const val KEY_APOSTROPHE: Int = 0x34
    const val KEY_GRAVE: Int = 0x35
    const val KEY_COMMA: Int = 0x36
    const val KEY_PERIOD: Int = 0x37
    const val KEY_SLASH: Int = 0x38
    const val KEY_CAPS_LOCK: Int = 0x39

    const val KEY_F1: Int = 0x3A
    const val KEY_F2: Int = 0x3B
    const val KEY_F3: Int = 0x3C
    const val KEY_F4: Int = 0x3D
    const val KEY_F5: Int = 0x3E
    const val KEY_F6: Int = 0x3F
    const val KEY_F7: Int = 0x40
    const val KEY_F8: Int = 0x41
    const val KEY_F9: Int = 0x42
    const val KEY_F10: Int = 0x43
    const val KEY_F11: Int = 0x44
    const val KEY_F12: Int = 0x45

    const val KEY_PRINT_SCREEN: Int = 0x46
    const val KEY_INSERT: Int = 0x49
    const val KEY_HOME: Int = 0x4A
    const val KEY_PAGE_UP: Int = 0x4B
    const val KEY_DELETE: Int = 0x4C
    const val KEY_END: Int = 0x4D
    const val KEY_PAGE_DOWN: Int = 0x4E
    const val KEY_RIGHT: Int = 0x4F
    const val KEY_LEFT: Int = 0x50
    const val KEY_DOWN: Int = 0x51
    const val KEY_UP: Int = 0x52

    // Standard HID Keypad Usage IDs (Usage Page 0x07, all <= 0x65)
    const val KEY_NUM_LOCK: Int = 0x53
    const val KEY_KP_DIVIDE: Int = 0x54
    const val KEY_KP_MULTIPLY: Int = 0x55
    const val KEY_KP_MINUS: Int = 0x56
    const val KEY_KP_PLUS: Int = 0x57
    const val KEY_KP_ENTER: Int = 0x58
    const val KEY_KP_1: Int = 0x59
    const val KEY_KP_2: Int = 0x5A
    const val KEY_KP_3: Int = 0x5B
    const val KEY_KP_4: Int = 0x5C
    const val KEY_KP_5: Int = 0x5D
    const val KEY_KP_6: Int = 0x5E
    const val KEY_KP_7: Int = 0x5F
    const val KEY_KP_8: Int = 0x60
    const val KEY_KP_9: Int = 0x61
    const val KEY_KP_0: Int = 0x62
    const val KEY_KP_DOT: Int = 0x63

    // Standard Consumer Control Usage IDs (Usage Page 0x0C)
    const val MEDIA_NEXT_TRACK: Int = 0x00B5
    const val MEDIA_PREV_TRACK: Int = 0x00B6
    const val MEDIA_STOP: Int = 0x00B7
    const val MEDIA_PLAY_PAUSE: Int = 0x00CD
    const val MEDIA_MUTE: Int = 0x00E2
    const val MEDIA_VOLUME_UP: Int = 0x00E9
    const val MEDIA_VOLUME_DOWN: Int = 0x00EA
    const val CONSUMER_CALCULATOR: Int = 0x0192

    val DESCRIPTOR: ByteArray = byteArrayOf(
        // =====================================================================
        // Keyboard (Report ID 1) — 8-byte input + 1-byte LED output report
        // =====================================================================
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x01.toByte(), //   Report ID (1)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0xE0.toByte(), //   Usage Minimum (Left Control)
        0x29.toByte(), 0xE7.toByte(), //   Usage Maximum (Right GUI)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x95.toByte(), 0x08.toByte(), //   Report Count (8)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Variable, Absolute) — Modifiers
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x81.toByte(), 0x01.toByte(), //   Input (Constant) — Reserved byte
        // LED Output report so PC host updates Num Lock / Caps Lock / Scroll Lock
        0x95.toByte(), 0x05.toByte(), //   Report Count (5)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x05.toByte(), 0x08.toByte(), //   Usage Page (LEDs)
        0x19.toByte(), 0x01.toByte(), //   Usage Minimum (Num Lock)
        0x29.toByte(), 0x05.toByte(), //   Usage Maximum (Kana)
        0x91.toByte(), 0x02.toByte(), //   Output (Data, Variable, Absolute)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x03.toByte(), //   Report Size (3)
        0x91.toByte(), 0x01.toByte(), //   Output (Constant) — Padding
        0x95.toByte(), 0x06.toByte(), //   Report Count (6)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x65.toByte(), //   Logical Maximum (101)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0x00.toByte(), //   Usage Minimum (0)
        0x29.toByte(), 0x65.toByte(), //   Usage Maximum (101)
        0x81.toByte(), 0x00.toByte(), //   Input (Data, Array) — 6 keys
        0xC0.toByte(),                // End Collection

        // =====================================================================
        // Relative Mouse (Report ID 2) — 4-byte input report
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
        0x81.toByte(), 0x02.toByte(), //     Input (Data, Variable, Absolute)
        0x95.toByte(), 0x01.toByte(), //     Report Count (1)
        0x75.toByte(), 0x05.toByte(), //     Report Size (5)
        0x81.toByte(), 0x01.toByte(), //     Input (Constant) — Padding
        0x05.toByte(), 0x01.toByte(), //     Usage Page (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //     Usage (X)
        0x09.toByte(), 0x31.toByte(), //     Usage (Y)
        0x09.toByte(), 0x38.toByte(), //     Usage (Wheel)
        0x15.toByte(), 0x81.toByte(), //     Logical Minimum (-127)
        0x25.toByte(), 0x7F.toByte(), //     Logical Maximum (127)
        0x75.toByte(), 0x08.toByte(), //     Report Size (8)
        0x95.toByte(), 0x03.toByte(), //     Report Count (3)
        0x81.toByte(), 0x06.toByte(), //     Input (Data, Variable, Relative)
        0xC0.toByte(),                //   End Collection
        0xC0.toByte(),                // End Collection

        // =====================================================================
        // Consumer Media Control (Report ID 3) — 2-byte input report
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
        0xC0.toByte()                 // End Collection
    )

    /**
     * Strict Windows 10/11 compatibility descriptor (Keyboard + Mouse only, no Consumer Control).
     * Used automatically when a PC rejects the full composite SDP descriptor on initial connect.
     */
    val COMPAT_COMBO_DESCRIPTOR: ByteArray = byteArrayOf(
        // Keyboard (Report ID 1) — standard 8-byte boot-layout input + 1-byte LED output
        0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
        0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
        0xA1.toByte(), 0x01.toByte(), // Collection (Application)
        0x85.toByte(), 0x01.toByte(), //   Report ID (1)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0xE0.toByte(), //   Usage Minimum (Left Control)
        0x29.toByte(), 0xE7.toByte(), //   Usage Maximum (Right GUI)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x01.toByte(), //   Logical Maximum (1)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x95.toByte(), 0x08.toByte(), //   Report Count (8)
        0x81.toByte(), 0x02.toByte(), //   Input (Data, Variable, Absolute)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x81.toByte(), 0x01.toByte(), //   Input (Constant)
        0x95.toByte(), 0x05.toByte(), //   Report Count (5)
        0x75.toByte(), 0x01.toByte(), //   Report Size (1)
        0x05.toByte(), 0x08.toByte(), //   Usage Page (LEDs)
        0x19.toByte(), 0x01.toByte(), //   Usage Minimum (Num Lock)
        0x29.toByte(), 0x05.toByte(), //   Usage Maximum (Kana)
        0x91.toByte(), 0x02.toByte(), //   Output (Data, Variable, Absolute)
        0x95.toByte(), 0x01.toByte(), //   Report Count (1)
        0x75.toByte(), 0x03.toByte(), //   Report Size (3)
        0x91.toByte(), 0x01.toByte(), //   Output (Constant)
        0x95.toByte(), 0x06.toByte(), //   Report Count (6)
        0x75.toByte(), 0x08.toByte(), //   Report Size (8)
        0x15.toByte(), 0x00.toByte(), //   Logical Minimum (0)
        0x25.toByte(), 0x65.toByte(), //   Logical Maximum (101)
        0x05.toByte(), 0x07.toByte(), //   Usage Page (Keyboard/Keypad)
        0x19.toByte(), 0x00.toByte(), //   Usage Minimum (0)
        0x29.toByte(), 0x65.toByte(), //   Usage Maximum (101)
        0x81.toByte(), 0x00.toByte(), //   Input (Data, Array)
        0xC0.toByte(),                // End Collection

        // Relative Mouse (Report ID 2) — standard 4-byte input report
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
        0x81.toByte(), 0x02.toByte(), //     Input (Data, Variable, Absolute)
        0x95.toByte(), 0x01.toByte(), //     Report Count (1)
        0x75.toByte(), 0x05.toByte(), //     Report Size (5)
        0x81.toByte(), 0x01.toByte(), //     Input (Constant)
        0x05.toByte(), 0x01.toByte(), //     Usage Page (Generic Desktop)
        0x09.toByte(), 0x30.toByte(), //     Usage (X)
        0x09.toByte(), 0x31.toByte(), //     Usage (Y)
        0x09.toByte(), 0x38.toByte(), //     Usage (Wheel)
        0x15.toByte(), 0x81.toByte(), //     Logical Minimum (-127)
        0x25.toByte(), 0x7F.toByte(), //     Logical Maximum (127)
        0x75.toByte(), 0x08.toByte(), //     Report Size (8)
        0x95.toByte(), 0x03.toByte(), //     Report Count (3)
        0x81.toByte(), 0x06.toByte(), //     Input (Data, Variable, Relative)
        0xC0.toByte(),                //   End Collection
        0xC0.toByte()                 // End Collection
    )

    fun usageForLetter(ch: Char): Int {
        val upper = ch.uppercaseChar()
        return if (upper in 'A'..'Z') 0x04 + (upper - 'A') else 0
    }

    fun usageForDigit(ch: Char): Int = when (ch) {
        '1' -> 0x1E
        '2' -> 0x1F
        '3' -> 0x20
        '4' -> 0x21
        '5' -> 0x22
        '6' -> 0x23
        '7' -> 0x24
        '8' -> 0x25
        '9' -> 0x26
        '0' -> 0x27
        else -> 0
    }

    /**
     * Maps US-English printable ASCII characters, space, tab, and newline to (modifier, hidUsage).
     * Returns null for characters not directly representable on a standard US QWERTY layout.
     */
    fun mapUsCharToHid(ch: Char): Pair<Int, Int>? = when (ch) {
        in 'a'..'z' -> 0 to usageForLetter(ch)
        in 'A'..'Z' -> MOD_LEFT_SHIFT to usageForLetter(ch)
        in '1'..'9', '0' -> 0 to usageForDigit(ch)
        '!' -> MOD_LEFT_SHIFT to 0x1E
        '@' -> MOD_LEFT_SHIFT to 0x1F
        '#' -> MOD_LEFT_SHIFT to 0x20
        '$' -> MOD_LEFT_SHIFT to 0x21
        '%' -> MOD_LEFT_SHIFT to 0x22
        '^' -> MOD_LEFT_SHIFT to 0x23
        '&' -> MOD_LEFT_SHIFT to 0x24
        '*' -> MOD_LEFT_SHIFT to 0x25
        '(' -> MOD_LEFT_SHIFT to 0x26
        ')' -> MOD_LEFT_SHIFT to 0x27
        '\n', '\r' -> 0 to KEY_ENTER
        '\t' -> 0 to KEY_TAB
        ' ' -> 0 to KEY_SPACE
        '-' -> 0 to KEY_MINUS
        '_' -> MOD_LEFT_SHIFT to KEY_MINUS
        '=' -> 0 to KEY_EQUAL
        '+' -> MOD_LEFT_SHIFT to KEY_EQUAL
        '[' -> 0 to KEY_LEFT_BRACKET
        '{' -> MOD_LEFT_SHIFT to KEY_LEFT_BRACKET
        ']' -> 0 to KEY_RIGHT_BRACKET
        '}' -> MOD_LEFT_SHIFT to KEY_RIGHT_BRACKET
        '\\' -> 0 to KEY_BACKSLASH
        '|' -> MOD_LEFT_SHIFT to KEY_BACKSLASH
        ';' -> 0 to KEY_SEMICOLON
        ':' -> MOD_LEFT_SHIFT to KEY_SEMICOLON
        '\'' -> 0 to KEY_APOSTROPHE
        '"' -> MOD_LEFT_SHIFT to KEY_APOSTROPHE
        '`' -> 0 to KEY_GRAVE
        '~' -> MOD_LEFT_SHIFT to KEY_GRAVE
        ',' -> 0 to KEY_COMMA
        '<' -> MOD_LEFT_SHIFT to KEY_COMMA
        '.' -> 0 to KEY_PERIOD
        '>' -> MOD_LEFT_SHIFT to KEY_PERIOD
        '/' -> 0 to KEY_SLASH
        '?' -> MOD_LEFT_SHIFT to KEY_SLASH
        else -> null
    }

    fun findUnsupportedUsChars(text: String): List<Char> {
        val out = mutableListOf<Char>()
        val seen = mutableSetOf<Char>()
        for (ch in text) {
            if (ch == '\r') continue
            if (mapUsCharToHid(ch) == null && seen.add(ch)) {
                out += ch
                if (out.size >= 8) break
            }
        }
        return out
    }

    fun buildKeyboardReport(modifiers: Int, keyUsages: Collection<Int>): ByteArray {
        val report = ByteArray(8)
        report[0] = (modifiers and 0xFF).toByte()
        report[1] = 0
        var slot = 2
        for (usage in keyUsages) {
            if (usage in 1..0x65 && slot < 8) {
                report[slot] = usage.toByte()
                slot++
            }
        }
        return report
    }

    fun buildMouseReport(buttons: Int, dx: Int, dy: Int, wheel: Int = 0): ByteArray {
        return byteArrayOf(
            (buttons and 0x07).toByte(),
            dx.coerceIn(-127, 127).toByte(),
            dy.coerceIn(-127, 127).toByte(),
            wheel.coerceIn(-127, 127).toByte()
        )
    }

    fun buildConsumerReport(usageCode: Int): ByteArray {
        val clamped = usageCode.coerceIn(0, 0x03FF)
        return byteArrayOf(
            (clamped and 0xFF).toByte(),
            ((clamped ushr 8) and 0xFF).toByte()
        )
    }

    fun emptyKeyboardReport(): ByteArray = ByteArray(8)
    fun emptyMouseReport(): ByteArray = ByteArray(4)
    fun emptyConsumerReport(): ByteArray = ByteArray(2)
}
