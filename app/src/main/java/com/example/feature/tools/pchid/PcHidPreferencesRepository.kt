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

    fun loadConnectionMode(): PcConnectionMode {
        val raw = prefs.getString(KEY_CONNECTION_MODE, null)
        return runCatching { if (raw != null) PcConnectionMode.valueOf(raw) else PcConnectionMode.WIFI }
            .getOrDefault(PcConnectionMode.WIFI)
    }

    fun saveConnectionMode(mode: PcConnectionMode) {
        prefs.edit().putString(KEY_CONNECTION_MODE, mode.name).apply()
    }

    fun loadSavedLanPcs(): List<LanPcInfo> {
        val raw = prefs.getString(KEY_SAVED_LAN_PCS, null) ?: return emptyList()
        return parseLanPcsJson(raw)
    }

    fun saveLanPc(pc: LanPcInfo) {
        val existing = loadSavedLanPcs().filterNot { it.host == pc.host }
        val updated = (listOf(pc.copy(isSaved = true)) + existing).take(5)
        prefs.edit().putString(KEY_SAVED_LAN_PCS, serializeLanPcsJson(updated)).apply()
    }

    fun removeSavedLanPc(host: String) {
        val updated = loadSavedLanPcs().filterNot { it.host == host }
        prefs.edit().putString(KEY_SAVED_LAN_PCS, serializeLanPcsJson(updated)).apply()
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
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_SAVED_LAN_PCS = "saved_lan_pcs_json"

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

        fun serializeLanPcsJson(pcs: List<LanPcInfo>): String {
            val arr = JSONArray()
            pcs.forEach { pc ->
                arr.put(JSONObject().apply {
                    put("name", pc.name)
                    put("host", pc.host)
                    put("tcpPort", pc.tcpPort)
                    put("udpPort", pc.udpPort)
                })
            }
            return arr.toString()
        }

        fun parseLanPcsJson(raw: String): List<LanPcInfo> = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val host = obj.optString("host").trim()
                    if (!LanProtocol.isAllowedPrivateHost(host)) continue
                    val name = obj.optString("name").trim().ifBlank { host }
                    val tcp = obj.optInt("tcpPort", LanProtocol.DEFAULT_TCP_PORT).coerceIn(1024, 65535)
                    val udp = obj.optInt("udpPort", LanProtocol.DEFAULT_UDP_PORT).coerceIn(1024, 65535)
                    add(LanPcInfo(name = name, host = host, tcpPort = tcp, udpPort = udp, isSaved = true))
                }
            }
        }.getOrDefault(emptyList())
    }
}
