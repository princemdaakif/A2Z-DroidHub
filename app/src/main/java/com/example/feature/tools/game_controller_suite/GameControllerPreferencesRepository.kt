package com.example.feature.tools.game_controller_suite

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Isolated preferences store strictly scoped to `game_ctrl_suite_*` keys so zero existing
 * app storage or settings can ever be affected.
 */
@Singleton
class GameControllerPreferencesRepository @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): ControllerSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return ControllerSettings()
        return runCatching {
            val o = JSONObject(raw)
            ControllerSettings(
                stickDeadzone = o.optDouble("deadzone", 0.08).toFloat().coerceIn(0f, 0.25f),
                sensitivityCurve = runCatching {
                    SensitivityCurve.valueOf(o.optString("curve", SensitivityCurve.DYNAMIC.name))
                }.getOrDefault(SensitivityCurve.DYNAMIC),
                invertXYAxis = o.optBoolean("invertXY", false),
                triggerThreshold = o.optDouble("triggerThreshold", 0.10).toFloat().coerceIn(0.05f, 1.0f),
                hapticRumbleEnabled = o.optBoolean("haptics", true),
                hapticIntensity = o.optDouble("hapticIntensity", 0.80).toFloat().coerceIn(0f, 1f),
                gyroAimingEnabled = o.optBoolean("gyro", false),
                gyroSensitivity = o.optDouble("gyroSens", 1.2).toFloat().coerceIn(0.2f, 3.0f),
                turboRateHz = o.optInt("turboHz", 15).coerceIn(5, 30),
                autoFitAllScreens = o.optBoolean("autoFit", true),
                unsupportedGameKeyMap = o.optBoolean("keyMap", false),
                local1v1InputSplit = o.optBoolean("split1v1", false),
                gameInputProfile = runCatching {
                    GameInputProfile.valueOf(o.optString("gameProfile", GameInputProfile.GAMEPAD_STANDARD.name))
                }.getOrDefault(GameInputProfile.GAMEPAD_STANDARD),
                onlineRelayUrl = o.optString("onlineRelayUrl", ""),
                autoReconnectOnLaunch = o.optBoolean("autoReconnect", true),
                showExtraHubTools = o.optBoolean("showExtraHubTools", false)
            )
        }.getOrDefault(ControllerSettings())
    }

    fun saveSettings(settings: ControllerSettings) {
        val o = JSONObject().apply {
            put("deadzone", settings.stickDeadzone.toDouble())
            put("curve", settings.sensitivityCurve.name)
            put("invertXY", settings.invertXYAxis)
            put("triggerThreshold", settings.triggerThreshold.toDouble())
            put("haptics", settings.hapticRumbleEnabled)
            put("hapticIntensity", settings.hapticIntensity.toDouble())
            put("gyro", settings.gyroAimingEnabled)
            put("gyroSens", settings.gyroSensitivity.toDouble())
            put("turboHz", settings.turboRateHz)
            put("autoFit", settings.autoFitAllScreens)
            put("keyMap", settings.unsupportedGameKeyMap)
            put("split1v1", settings.local1v1InputSplit)
            put("gameProfile", settings.gameInputProfile.name)
            put("onlineRelayUrl", settings.onlineRelayUrl)
            put("autoReconnect", settings.autoReconnectOnLaunch)
            put("showExtraHubTools", settings.showExtraHubTools)
        }
        prefs.edit().putString(KEY_SETTINGS, o.toString()).apply()
    }

    fun loadPresets(): List<ControllerLayoutPreset> {
        val builtIns = DefaultLayoutPresets.builtInPresets()
        val raw = prefs.getString(KEY_PRESETS, null) ?: return builtIns
        return runCatching {
            val arr = JSONArray(raw)
            val savedById = linkedMapOf<String, ControllerLayoutPreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name", id)
                val isBuiltIn = obj.optBoolean("builtIn", false)
                val placementsArr = obj.optJSONArray("placements")
                val decoded = mutableListOf<ControlPlacement>()
                if (placementsArr != null) {
                    for (j in 0 until placementsArr.length()) {
                        val pObj = placementsArr.optJSONObject(j) ?: continue
                        val ctrlId = runCatching {
                            GameControlId.valueOf(pObj.optString("id"))
                        }.getOrNull() ?: continue
                        decoded += ControlPlacement(
                            id = ctrlId,
                            xFrac = pObj.optDouble("x", ctrlId.defaultXFrac.toDouble()).toFloat().coerceIn(0.04f, 0.96f),
                            yFrac = pObj.optDouble("y", ctrlId.defaultYFrac.toDouble()).toFloat().coerceIn(0.10f, 0.92f),
                            scale = pObj.optDouble("scale", 1.0).toFloat().coerceIn(0.60f, 1.50f),
                            opacity = pObj.optDouble("opacity", 1.0).toFloat().coerceIn(0.20f, 1.0f),
                            visible = pObj.optBoolean("visible", !ctrlId.isOptionalExtra),
                            macroLabel = pObj.optString("macroLabel", ctrlId.defaultLabel),
                            macroCommand = pObj.optString("macroCmd", "")
                        )
                    }
                }
                val mergedPlacements = GameControlId.entries.map { cid ->
                    decoded.firstOrNull { it.id == cid } ?: ControlPlacement(cid)
                }
                savedById[id] = ControllerLayoutPreset(
                    id = id,
                    name = name,
                    isBuiltIn = isBuiltIn,
                    placements = mergedPlacements
                )
            }
            val combined = builtIns.map { base -> savedById[base.id] ?: base }.toMutableList()
            savedById.values.filter { saved -> combined.none { it.id == saved.id } }.forEach {
                combined += it
            }
            combined
        }.getOrDefault(builtIns)
    }

    fun savePresets(presets: List<ControllerLayoutPreset>) {
        val arr = JSONArray()
        presets.forEach { preset ->
            val pArr = JSONArray()
            preset.placements.forEach { p ->
                pArr.put(
                    JSONObject().apply {
                        put("id", p.id.name)
                        put("x", p.xFrac.toDouble())
                        put("y", p.yFrac.toDouble())
                        put("scale", p.scale.toDouble())
                        put("opacity", p.opacity.toDouble())
                        put("visible", p.visible)
                        put("macroLabel", p.macroLabel)
                        put("macroCmd", p.macroCommand)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", preset.id)
                    put("name", preset.name)
                    put("builtIn", preset.isBuiltIn)
                    put("placements", pArr)
                }
            )
        }
        prefs.edit().putString(KEY_PRESETS, arr.toString()).apply()
    }

    fun loadActivePresetId(): String = prefs.getString(KEY_ACTIVE_PRESET, "xbox_default") ?: "xbox_default"

    fun saveActivePresetId(id: String) {
        prefs.edit().putString(KEY_ACTIVE_PRESET, id).apply()
    }

    fun loadSplitBindings(): Split1v1BindingsConfig {
        val raw = prefs.getString(KEY_SPLIT_BINDINGS, null) ?: return Split1v1BindingsConfig()
        return runCatching {
            val root = JSONObject(raw)
            Split1v1BindingsConfig(
                p1 = decodePlayerBindings(root.optJSONObject("p1"), Split1v1BindingsConfig().p1),
                p2 = decodePlayerBindings(root.optJSONObject("p2"), Split1v1BindingsConfig().p2)
            )
        }.getOrDefault(Split1v1BindingsConfig())
    }

    fun saveSplitBindings(config: Split1v1BindingsConfig) {
        val root = JSONObject().apply {
            put("p1", encodePlayerBindings(config.p1))
            put("p2", encodePlayerBindings(config.p2))
        }
        prefs.edit().putString(KEY_SPLIT_BINDINGS, root.toString()).apply()
    }

    fun loadKeyMapConfig(): KeyMapConfig {
        val raw = prefs.getString(KEY_KEYMAP, null) ?: return KeyMapConfig()
        return runCatching {
            val o = JSONObject(raw)
            KeyMapConfig(
                lsMapping = o.optString("ls", "WASD"),
                rsMapping = o.optString("rs", "Mouse Look"),
                aKey = o.optString("a", "Space"),
                bKey = o.optString("b", "Q"),
                xKey = o.optString("x", "E"),
                yKey = o.optString("y", "Shift"),
                ltKey = o.optString("lt", "Right Click"),
                rtKey = o.optString("rt", "Left Click"),
                lbKey = o.optString("lb", "R"),
                rbKey = o.optString("rb", "F")
            )
        }.getOrDefault(KeyMapConfig())
    }

    fun saveKeyMapConfig(config: KeyMapConfig) {
        val o = JSONObject().apply {
            put("ls", config.lsMapping)
            put("rs", config.rsMapping)
            put("a", config.aKey)
            put("b", config.bKey)
            put("x", config.xKey)
            put("y", config.yKey)
            put("lt", config.ltKey)
            put("rt", config.rtKey)
            put("lb", config.lbKey)
            put("rb", config.rbKey)
        }
        prefs.edit().putString(KEY_KEYMAP, o.toString()).apply()
    }

    fun loadOrGenerateRoomPin(): String {
        val existing = prefs.getString(KEY_ROOM_PIN, null)
        if (!existing.isNullOrBlank() && existing.length == 4) return existing
        val generated = Random.nextInt(1000, 9999).toString()
        prefs.edit().putString(KEY_ROOM_PIN, generated).apply()
        return generated
    }

    fun regenerateRoomPin(): String {
        val generated = Random.nextInt(1000, 9999).toString()
        prefs.edit().putString(KEY_ROOM_PIN, generated).apply()
        return generated
    }

    fun loadLastProtocol(): ConnectionProtocol {
        val raw = prefs.getString(KEY_LAST_PROTOCOL, ConnectionProtocol.WIFI_UDP.name)
        return runCatching { ConnectionProtocol.valueOf(raw ?: "") }.getOrDefault(ConnectionProtocol.WIFI_UDP)
    }

    fun saveLastProtocol(protocol: ConnectionProtocol) {
        prefs.edit().putString(KEY_LAST_PROTOCOL, protocol.name).apply()
    }

    fun loadLastHost(): DiscoveredHost? {
        val raw = prefs.getString(KEY_LAST_HOST, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val addr = o.optString("addr").takeIf { it.isNotBlank() } ?: return null
            DiscoveredHost(
                id = o.optString("id", addr),
                name = o.optString("name", addr),
                address = addr,
                port = o.optInt("port", 42100),
                wsPort = o.optInt("wsPort", 42101),
                protocol = runCatching { ConnectionProtocol.valueOf(o.optString("proto")) }
                    .getOrDefault(ConnectionProtocol.WIFI_UDP),
                platform = runCatching { TargetPlatformMode.valueOf(o.optString("platform")) }
                    .getOrDefault(TargetPlatformMode.PC),
                pingMs = o.optInt("ping", 4),
                isPaired = true
            )
        }.getOrNull()
    }

    fun saveLastHost(host: DiscoveredHost) {
        val o = JSONObject().apply {
            put("id", host.id)
            put("name", host.name)
            put("addr", host.address)
            put("port", host.port)
            put("wsPort", host.wsPort)
            put("proto", host.protocol.name)
            put("platform", host.platform.name)
            put("ping", host.pingMs)
        }
        prefs.edit().putString(KEY_LAST_HOST, o.toString()).apply()
    }

    fun resetAllControllerSettings() {
        prefs.edit()
            .remove(KEY_SETTINGS)
            .remove(KEY_PRESETS)
            .remove(KEY_ACTIVE_PRESET)
            .remove(KEY_SPLIT_BINDINGS)
            .remove(KEY_KEYMAP)
            .apply()
    }

    private fun encodePlayerBindings(b: SplitPlayerBindings): JSONObject = JSONObject().apply {
        put("up", b.up)
        put("down", b.down)
        put("left", b.left)
        put("right", b.right)
        put("a", b.aKey)
        put("b", b.bKey)
        put("x", b.xKey)
        put("y", b.yKey)
        put("rt", b.rtKey)
    }

    private fun decodePlayerBindings(o: JSONObject?, fallback: SplitPlayerBindings): SplitPlayerBindings {
        if (o == null) return fallback
        return SplitPlayerBindings(
            up = o.optString("up", fallback.up),
            down = o.optString("down", fallback.down),
            left = o.optString("left", fallback.left),
            right = o.optString("right", fallback.right),
            aKey = o.optString("a", fallback.aKey),
            bKey = o.optString("b", fallback.bKey),
            xKey = o.optString("x", fallback.xKey),
            yKey = o.optString("y", fallback.yKey),
            rtKey = o.optString("rt", fallback.rtKey)
        )
    }

    companion object {
        const val PREFS_NAME = "game_ctrl_suite_prefs"
        private const val KEY_SETTINGS = "game_ctrl_suite_settings"
        private const val KEY_PRESETS = "game_ctrl_suite_presets"
        private const val KEY_ACTIVE_PRESET = "game_ctrl_suite_active_preset"
        private const val KEY_SPLIT_BINDINGS = "game_ctrl_suite_split_bindings"
        private const val KEY_KEYMAP = "game_ctrl_suite_keymap"
        private const val KEY_LAST_HOST = "game_ctrl_suite_last_host"
        private const val KEY_LAST_PROTOCOL = "game_ctrl_suite_last_protocol"
        private const val KEY_ROOM_PIN = "game_ctrl_suite_room_pin"
    }
}
