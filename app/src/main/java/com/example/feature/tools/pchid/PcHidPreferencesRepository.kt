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

    fun loadSettings(): PcHidSettings {
        val labelName = prefs.getString(KEY_LABEL_SIZE, KeyLabelSize.NORMAL.name)
        val labelSize = runCatching {
            if (labelName != null) KeyLabelSize.valueOf(labelName) else KeyLabelSize.NORMAL
        }.getOrDefault(KeyLabelSize.NORMAL)
        val dragDelay = prefs.getInt(KEY_DRAG_LOCK_DELAY, 300).let {
            if (it in ALLOWED_DRAG_DELAYS) it else 300
        }
        return PcHidSettings(
            pointerSpeed = prefs.getFloat(KEY_POINTER_SPEED, 1.5f).coerceIn(0.5f, 3.0f),
            scrollSpeed = prefs.getFloat(KEY_SCROLL_SPEED, 1.0f).coerceIn(0.5f, 2.5f),
            naturalScrolling = prefs.getBoolean(KEY_NATURAL_SCROLL, true),
            vibrateOnTap = prefs.getBoolean(KEY_VIBRATE, true),
            hapticIntensity = prefs.getFloat(KEY_HAPTIC_INTENSITY, 0.7f).coerceIn(0.1f, 1.0f),
            keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true),
            leftHandedMouse = prefs.getBoolean(KEY_LEFT_HANDED, false),
            autoConnect = prefs.getBoolean(KEY_AUTO_CONNECT, true),
            pressEnterAfterSending = prefs.getBoolean(KEY_PRESS_ENTER, true),
            lastConnectedAddress = prefs.getString(KEY_LAST_PC_ADDR, "").orEmpty(),
            keyboardScale = prefs.getFloat(KEY_KEYBOARD_SCALE, 1.0f).coerceIn(0.75f, 1.25f),
            keyLabelSize = labelSize,
            showFunctionRow = prefs.getBoolean(KEY_SHOW_F_ROW, true),
            touchpadScale = prefs.getFloat(KEY_TOUCHPAD_SCALE, 0.70f).coerceIn(0.40f, 1.0f),
            twoFingerScrollEnabled = prefs.getBoolean(KEY_TWO_FINGER_SCROLL, true),
            dragLockDelayMs = dragDelay,
            showMiddleMouseButton = prefs.getBoolean(KEY_SHOW_MIDDLE_BTN, true),
            compactMediaBar = prefs.getBoolean(KEY_COMPACT_MEDIA_BAR, true)
        )
    }

    fun saveSettings(settings: PcHidSettings) {
        val safeDrag = if (settings.dragLockDelayMs in ALLOWED_DRAG_DELAYS) settings.dragLockDelayMs else 300
        prefs.edit()
            .putFloat(KEY_POINTER_SPEED, settings.pointerSpeed.coerceIn(0.5f, 3.0f))
            .putFloat(KEY_SCROLL_SPEED, settings.scrollSpeed.coerceIn(0.5f, 2.5f))
            .putBoolean(KEY_NATURAL_SCROLL, settings.naturalScrolling)
            .putBoolean(KEY_VIBRATE, settings.vibrateOnTap)
            .putFloat(KEY_HAPTIC_INTENSITY, settings.hapticIntensity.coerceIn(0.1f, 1.0f))
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_LEFT_HANDED, settings.leftHandedMouse)
            .putBoolean(KEY_AUTO_CONNECT, settings.autoConnect)
            .putBoolean(KEY_PRESS_ENTER, settings.pressEnterAfterSending)
            .putString(KEY_LAST_PC_ADDR, settings.lastConnectedAddress)
            .putFloat(KEY_KEYBOARD_SCALE, settings.keyboardScale.coerceIn(0.75f, 1.25f))
            .putString(KEY_LABEL_SIZE, settings.keyLabelSize.name)
            .putBoolean(KEY_SHOW_F_ROW, settings.showFunctionRow)
            .putFloat(KEY_TOUCHPAD_SCALE, settings.touchpadScale.coerceIn(0.40f, 1.0f))
            .putBoolean(KEY_TWO_FINGER_SCROLL, settings.twoFingerScrollEnabled)
            .putInt(KEY_DRAG_LOCK_DELAY, safeDrag)
            .putBoolean(KEY_SHOW_MIDDLE_BTN, settings.showMiddleMouseButton)
            .putBoolean(KEY_COMPACT_MEDIA_BAR, settings.compactMediaBar)
            .apply()
    }

    fun loadFavoriteApps(): List<FavoriteApp> {
        val raw = prefs.getString(KEY_FAVORITE_APPS, null)
        if (raw.isNullOrBlank()) {
            val defaults = defaultFavoriteApps()
            saveFavoriteApps(defaults)
            return defaults
        }
        return parseFavoriteAppsJson(raw)?.take(MAX_FAVORITE_APPS) ?: defaultFavoriteApps()
    }

    fun saveFavoriteApps(apps: List<FavoriteApp>) {
        prefs.edit()
            .putString(KEY_FAVORITE_APPS, serializeFavoriteAppsJson(apps.take(MAX_FAVORITE_APPS)))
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
        const val MAX_FAVORITE_APPS = 4
        val ALLOWED_DRAG_DELAYS = listOf(200, 300, 500)

        private const val PREFS_NAME = "a2z_pc_hid_prefs"
        private const val KEY_POINTER_SPEED = "pointer_speed"
        private const val KEY_SCROLL_SPEED = "scroll_speed"
        private const val KEY_NATURAL_SCROLL = "natural_scrolling"
        private const val KEY_VIBRATE = "vibrate_on_tap"
        private const val KEY_HAPTIC_INTENSITY = "haptic_intensity"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_LEFT_HANDED = "left_handed_mouse"
        private const val KEY_AUTO_CONNECT = "auto_connect"
        private const val KEY_PRESS_ENTER = "press_enter_after_sending"
        private const val KEY_LAST_PC_ADDR = "last_connected_address"
        private const val KEY_KEYBOARD_SCALE = "keyboard_scale"
        private const val KEY_LABEL_SIZE = "key_label_size"
        private const val KEY_SHOW_F_ROW = "show_function_row"
        private const val KEY_TOUCHPAD_SCALE = "touchpad_scale"
        private const val KEY_TWO_FINGER_SCROLL = "two_finger_scroll_enabled"
        private const val KEY_DRAG_LOCK_DELAY = "drag_lock_delay_ms"
        private const val KEY_SHOW_MIDDLE_BTN = "show_middle_mouse_btn"
        private const val KEY_COMPACT_MEDIA_BAR = "compact_media_bar"
        private const val KEY_FAVORITE_APPS = "favorite_apps_json"
        private const val KEY_CUSTOM_BUTTONS = "custom_buttons_json"
        private const val KEY_CONNECTION_MODE = "connection_mode"
        private const val KEY_SAVED_LAN_PCS = "saved_lan_pcs_json"

        fun defaultFavoriteApps(): List<FavoriteApp> = listOf(
            FavoriteApp(id = "fav_chrome", name = "Chrome", command = "chrome", iconKey = "chrome"),
            FavoriteApp(id = "fav_explorer", name = "Explorer", command = "explorer", iconKey = "explorer"),
            FavoriteApp(id = "fav_vscode", name = "VS Code", command = "code", iconKey = "vscode")
        )

        fun popularFavoriteApps(): List<FavoriteApp> = listOf(
            FavoriteApp(id = "pop_youtube", name = "YouTube", command = "youtube", iconKey = "youtube"),
            FavoriteApp(id = "pop_whatsapp", name = "WhatsApp", command = "whatsapp", iconKey = "whatsapp"),
            FavoriteApp(id = "pop_chrome", name = "Chrome", command = "chrome", iconKey = "chrome"),
            FavoriteApp(id = "pop_explorer", name = "Explorer", command = "explorer", iconKey = "explorer"),
            FavoriteApp(id = "pop_vscode", name = "VS Code", command = "code", iconKey = "vscode"),
            FavoriteApp(id = "pop_spotify", name = "Spotify", command = "spotify", iconKey = "spotify"),
            FavoriteApp(id = "pop_instagram", name = "Instagram", command = "instagram", iconKey = "instagram"),
            FavoriteApp(id = "pop_telegram", name = "Telegram", command = "telegram", iconKey = "telegram"),
            FavoriteApp(id = "pop_netflix", name = "Netflix", command = "netflix", iconKey = "netflix"),
            FavoriteApp(id = "pop_discord", name = "Discord", command = "discord", iconKey = "discord"),
            FavoriteApp(id = "pop_gmail", name = "Gmail", command = "gmail", iconKey = "gmail"),
            FavoriteApp(id = "pop_notepad", name = "Notepad", command = "notepad", iconKey = "notepad"),
            FavoriteApp(id = "pop_terminal", name = "Terminal", command = "wt", iconKey = "terminal"),
            FavoriteApp(id = "pop_calc", name = "Calculator", command = "calc", iconKey = "calc"),
            FavoriteApp(id = "pop_settings", name = "Settings", command = "ms-settings:", iconKey = "settings"),
            FavoriteApp(id = "pop_taskmgr", name = "Task Mgr", command = "taskmgr", iconKey = "taskmgr"),
            FavoriteApp(id = "pop_cmd", name = "Cmd", command = "cmd", iconKey = "terminal"),
            FavoriteApp(id = "pop_paint", name = "Paint", command = "mspaint", iconKey = "paint"),
            FavoriteApp(id = "pop_edge", name = "Edge", command = "msedge", iconKey = "edge")
        )

        fun serializeFavoriteAppsJson(apps: List<FavoriteApp>): String {
            val arr = JSONArray()
            apps.forEach { app ->
                arr.put(JSONObject().apply {
                    put("id", app.id)
                    put("name", app.name)
                    put("command", app.command)
                    put("iconKey", app.iconKey)
                })
            }
            return arr.toString()
        }

        fun parseFavoriteAppsJson(raw: String): List<FavoriteApp>? = runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    val command = obj.optString("command").trim()
                    if (name.isBlank() || command.isBlank()) continue
                    val rawIcon = obj.optString("iconKey").ifBlank { "app" }
                    add(
                        FavoriteApp(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            name = name.take(18),
                            command = command.take(160),
                            iconKey = PcQuickLaunchHelper.inferIconKey(name, command, rawIcon)
                        )
                    )
                }
            }
        }.getOrNull()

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
                    if (pc.savedPin.isNotBlank()) put("savedPin", pc.savedPin)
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
                    val savedPin = obj.optString("savedPin").filter { it.isDigit() }.take(6)
                    add(LanPcInfo(name = name, host = host, tcpPort = tcp, udpPort = udp, isSaved = true, savedPin = savedPin))
                }
            }
        }.getOrDefault(emptyList())
    }
}
