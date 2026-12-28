package com.example.feature.tools.pchid

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Local-only SharedPreferences store for PC Keyboard & Mouse settings and My Buttons.
 * Privacy guarantee: never stores or logs typed text, clipboard contents, or keystroke history.
 */
class PcHidPreferencesRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): PcHidSettings = PcHidSettings(
        pointerSpeed = prefs.getFloat(KEY_POINTER_SPEED, 1.35f).coerceIn(0.4f, 2.5f),
        scrollSpeed = prefs.getFloat(KEY_SCROLL_SPEED, 1.15f).coerceIn(0.4f, 2.5f),
        naturalScrolling = prefs.getBoolean(KEY_NATURAL_SCROLL, true),
        vibrateOnTap = prefs.getBoolean(KEY_VIBRATE, true),
        keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
        leftHandedMouse = prefs.getBoolean(KEY_LEFT_HANDED, false),
        autoConnect = prefs.getBoolean(KEY_AUTO_CONNECT, true),
        pressEnterAfterSending = prefs.getBoolean(KEY_PRESS_ENTER, true),
        lastConnectedAddress = prefs.getString(KEY_LAST_PC_ADDR, "").orEmpty()
    )

    fun saveSettings(settings: PcHidSettings) {
        prefs.edit()
            .putFloat(KEY_POINTER_SPEED, settings.pointerSpeed.coerceIn(0.4f, 2.5f))
            .putFloat(KEY_SCROLL_SPEED, settings.scrollSpeed.coerceIn(0.4f, 2.5f))
            .putBoolean(KEY_NATURAL_SCROLL, settings.naturalScrolling)
            .putBoolean(KEY_VIBRATE, settings.vibrateOnTap)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_LEFT_HANDED, settings.leftHandedMouse)
            .putBoolean(KEY_AUTO_CONNECT, settings.autoConnect)
            .putBoolean(KEY_PRESS_ENTER, settings.pressEnterAfterSending)
            .putString(KEY_LAST_PC_ADDR, settings.lastConnectedAddress)
            .apply()
    }

    fun loadCustomButtons(): List<CustomHidButton> {
        val raw = prefs.getString(KEY_CUSTOM_BUTTONS, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultButtons()
            saveCustomButtons(defaults)
            return defaults
        }
        return parseButtonsJson(raw) ?: defaultButtons()
    }

    fun saveCustomButtons(buttons: List<CustomHidButton>) {
        prefs.edit().putString(KEY_CUSTOM_BUTTONS, serializeButtonsJson(buttons)).apply()
    }

    companion object {
        private const val PREFS_NAME = "a2z_pc_hid_prefs"
        private const val KEY_POINTER_SPEED = "pointer_speed"
        private const val KEY_SCROLL_SPEED = "scroll_speed"
        private const val KEY_NATURAL_SCROLL = "natural_scrolling"
        private const val KEY_VIBRATE = "vibrate_on_tap"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_LEFT_HANDED = "left_handed_mouse"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_PRESS_ENTER = "press_enter_after_sending"
        private const val KEY_LAST_PC_ADDR = "last_connected_address"
        private const val KEY_CUSTOM_BUTTONS = "custom_buttons_json"

        fun defaultButtons(): List<CustomHidButton> = listOf(
            CustomHidButton(
                id = "def_new_bill",
                name = "New bill",
                modifiers = HidReportDescriptor.MOD_LEFT_CTRL,
                keyUsage = HidReportDescriptor.usageForLetter('N')
            ),
            CustomHidButton(
                id = "def_print",
                name = "Print",
                modifiers = HidReportDescriptor.MOD_LEFT_CTRL,
                keyUsage = HidReportDescriptor.usageForLetter('P')
            ),
            CustomHidButton(
                id = "def_search",
                name = "Search",
                modifiers = HidReportDescriptor.MOD_LEFT_CTRL,
                keyUsage = HidReportDescriptor.usageForLetter('F')
            ),
            CustomHidButton(
                id = "def_calc",
                name = "Calculator",
                consumerUsage = HidReportDescriptor.CONSUMER_CALCULATOR
            ),
            CustomHidButton(
                id = "def_screenshot",
                name = "Screenshot",
                modifiers = HidReportDescriptor.MOD_LEFT_GUI or HidReportDescriptor.MOD_LEFT_SHIFT,
                keyUsage = HidReportDescriptor.usageForLetter('S')
            ),
            CustomHidButton(
                id = "def_files",
                name = "Files",
                modifiers = HidReportDescriptor.MOD_LEFT_GUI,
                keyUsage = HidReportDescriptor.usageForLetter('E')
            )
        )

        fun serializeButtonsJson(buttons: List<CustomHidButton>): String {
            val arr = JSONArray()
            buttons.forEach { btn ->
                arr.put(JSONObject().apply {
                    put("id", btn.id)
                    put("name", btn.name)
                    put("modifiers", btn.modifiers)
                    put("keyUsage", btn.keyUsage)
                    put("consumerUsage", btn.consumerUsage)
                    put("color", btn.color.name)
                })
            }
            return arr.toString()
        }

        fun parseButtonsJson(raw: String): List<CustomHidButton>? = runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<CustomHidButton>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val color = runCatching { CustomButtonColor.valueOf(obj.optString("color")) }
                    .getOrDefault(CustomButtonColor.CARD)
                list += CustomHidButton(
                    id = id,
                    name = name,
                    modifiers = obj.optInt("modifiers", 0),
                    keyUsage = obj.optInt("keyUsage", 0),
                    consumerUsage = obj.optInt("consumerUsage", 0),
                    color = color
                )
            }
            list
        }.getOrNull()
    }
}
