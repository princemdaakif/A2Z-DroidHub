package com.example.features.widgetstudio.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsField
import com.example.features.widgetstudio.model.WsFontChoice
import com.example.features.widgetstudio.model.WsIconStyle
import com.example.features.widgetstudio.model.WsThemeMode
import com.example.features.widgetstudio.model.WsWidgetAction
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.model.WsWidgetSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.wsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "widget_studio_store"
)

/**
 * Isolated Preferences DataStore persisting:
 * - Per-appWidgetId configurations (survives app restarts and reboots)
 * - Saved custom widget templates & favorites
 * - Optional cached weather and real hardware step count
 */
class WidgetStudioStore(private val context: Context) {

    private val keyWidgetConfigs = stringPreferencesKey("ws_widget_configs_by_id_v1")
    private val keySavedTemplates = stringPreferencesKey("ws_saved_templates_v1")
    private val keyLastWeatherJson = stringPreferencesKey("ws_last_weather_v1")
    private val keyLastSteps = intPreferencesKey("ws_last_steps_v1")
    private val keyTorchOn = booleanPreferencesKey("ws_torch_on_v1")

    val savedTemplatesFlow: Flow<List<WsWidgetConfig>> = context.wsDataStore.data.map { prefs ->
        decodeConfigList(prefs[keySavedTemplates].orEmpty())
    }

    val boundWidgetsFlow: Flow<Map<Int, WsWidgetConfig>> = context.wsDataStore.data.map { prefs ->
        decodeBoundMap(prefs[keyWidgetConfigs].orEmpty())
    }

    val torchOnFlow: Flow<Boolean> = context.wsDataStore.data.map { prefs ->
        prefs[keyTorchOn] ?: false
    }

    suspend fun getWidgetConfig(appWidgetId: Int): WsWidgetConfig? {
        val raw = runCatching { context.wsDataStore.data.first()[keyWidgetConfigs].orEmpty() }.getOrDefault("")
        return decodeBoundMap(raw)[appWidgetId]
    }

    suspend fun saveWidgetConfig(appWidgetId: Int, config: WsWidgetConfig) {
        context.wsDataStore.edit { prefs ->
            val current = decodeBoundMap(prefs[keyWidgetConfigs].orEmpty()).toMutableMap()
            current[appWidgetId] = config
            prefs[keyWidgetConfigs] = encodeBoundMap(current)
        }
    }

    suspend fun removeWidgetConfig(appWidgetId: Int) {
        context.wsDataStore.edit { prefs ->
            val current = decodeBoundMap(prefs[keyWidgetConfigs].orEmpty()).toMutableMap()
            current.remove(appWidgetId)
            prefs[keyWidgetConfigs] = encodeBoundMap(current)
        }
    }

    suspend fun getAllBoundWidgets(): Map<Int, WsWidgetConfig> {
        val raw = runCatching { context.wsDataStore.data.first()[keyWidgetConfigs].orEmpty() }.getOrDefault("")
        return decodeBoundMap(raw)
    }

    suspend fun upsertTemplate(config: WsWidgetConfig) {
        context.wsDataStore.edit { prefs ->
            val list = decodeConfigList(prefs[keySavedTemplates].orEmpty()).toMutableList()
            val idx = list.indexOfFirst { it.id == config.id }
            if (idx >= 0) list[idx] = config else list.add(0, config)
            // Unlimited local preset slots inside Widget Studio
            prefs[keySavedTemplates] = encodeConfigList(list)
        }
    }

    suspend fun renameTemplate(id: String, newTitle: String) {
        val clean = newTitle.trim().take(60)
        if (clean.isEmpty()) return
        context.wsDataStore.edit { prefs ->
            val updated = decodeConfigList(prefs[keySavedTemplates].orEmpty()).map { cfg ->
                if (cfg.id == id) cfg.copy(title = clean) else cfg
            }
            prefs[keySavedTemplates] = encodeConfigList(updated)
        }
    }

    suspend fun duplicateTemplate(source: WsWidgetConfig): WsWidgetConfig {
        val copy = source.copy(
            id = "ws_tpl_${System.currentTimeMillis()}_${(100..999).random()}",
            title = "${source.title.take(48)} Copy",
            createdAtMs = System.currentTimeMillis()
        )
        upsertTemplate(copy)
        return copy
    }

    suspend fun deleteTemplate(id: String) {
        context.wsDataStore.edit { prefs ->
            val updated = decodeConfigList(prefs[keySavedTemplates].orEmpty()).filterNot { it.id == id }
            prefs[keySavedTemplates] = encodeConfigList(updated)
        }
    }

    suspend fun toggleFavoriteTemplate(id: String) {
        context.wsDataStore.edit { prefs ->
            val updated = decodeConfigList(prefs[keySavedTemplates].orEmpty()).map { cfg ->
                if (cfg.id == id) cfg.copy(isFavorite = !cfg.isFavorite) else cfg
            }
            prefs[keySavedTemplates] = encodeConfigList(updated)
        }
    }

    suspend fun saveTorchOn(enabled: Boolean) {
        context.wsDataStore.edit { prefs -> prefs[keyTorchOn] = enabled }
    }

    suspend fun loadTorchOn(): Boolean = runCatching {
        context.wsDataStore.data.first()[keyTorchOn] ?: false
    }.getOrDefault(false)

    suspend fun saveLastSteps(steps: Int) {
        context.wsDataStore.edit { prefs -> prefs[keyLastSteps] = steps }
    }

    suspend fun loadLastSteps(): Int? = runCatching {
        context.wsDataStore.data.first()[keyLastSteps]
    }.getOrNull()

    suspend fun saveWeatherCache(tempC: Float, summary: String) {
        val obj = JSONObject().apply {
            put("tempC", tempC.toDouble())
            put("summary", summary)
            put("ts", System.currentTimeMillis())
        }.toString()
        context.wsDataStore.edit { prefs -> prefs[keyLastWeatherJson] = obj }
    }

    suspend fun loadWeatherCache(maxAgeMs: Long = 3 * 60 * 60 * 1000L): Pair<Float, String>? = runCatching {
        val raw = context.wsDataStore.data.first()[keyLastWeatherJson] ?: return@runCatching null
        val obj = JSONObject(raw)
        val ts = obj.optLong("ts", 0L)
        if (System.currentTimeMillis() - ts > maxAgeMs) return@runCatching null
        obj.optDouble("tempC").toFloat() to obj.optString("summary")
    }.getOrNull()

    companion object {
        fun encodeConfig(c: WsWidgetConfig): JSONObject = JSONObject().apply {
            put("id", c.id)
            put("title", c.title)
            put("kind", c.kind.name)
            put("style", c.style.name)
            put("size", c.size.name)
            put("themeMode", c.themeMode.name)
            put("font", c.font.name)
            put("fontSizeScale", c.fontSizeScale.toDouble())
            put("iconStyle", c.iconStyle.name)
            put("alphaPercent", c.alphaPercent)
            put("cornerRadiusDp", c.cornerRadiusDp)
            put("spacingDp", c.spacingDp)
            put("useCustomColors", c.useCustomColors)
            put("customBgTopHex", c.customBgTopHex)
            put("customBgBottomHex", c.customBgBottomHex)
            put("customAccentHex", c.customAccentHex)
            put("refreshMinutes", c.refreshMinutes)
            put("enabledFields", JSONArray(c.enabledFields.map { it.name }))
            put("useAnalogClock", c.useAnalogClock)
            put("enableWeatherLookup", c.enableWeatherLookup)
            put("showActionBar", c.showActionBar)
            put("enabledActions", JSONArray(c.enabledActions.map { it.name }))
            put("tapRoute", c.tapRoute)
            put("isFavorite", c.isFavorite)
            put("createdAtMs", c.createdAtMs)
        }

        fun decodeConfig(o: JSONObject): WsWidgetConfig {
            val kind = enumOrDefault(o.optString("kind"), WsWidgetKind.DASHBOARD)
            val style = enumOrDefault(o.optString("style"), WsDesignStyle.COLOR_OS)
            val fieldsArr = o.optJSONArray("enabledFields")
            val fields = if (fieldsArr != null) {
                buildSet {
                    for (i in 0 until fieldsArr.length()) {
                        runCatching { WsField.valueOf(fieldsArr.optString(i)) }.getOrNull()?.let(::add)
                    }
                }.ifEmpty { kind.defaultFields }
            } else {
                kind.defaultFields
            }
            val actionsArr = o.optJSONArray("enabledActions")
            val actions = if (actionsArr != null) {
                buildSet {
                    for (i in 0 until actionsArr.length()) {
                        runCatching { WsWidgetAction.valueOf(actionsArr.optString(i)) }.getOrNull()?.let(::add)
                    }
                }
            } else {
                WsWidgetAction.ALL_DEFAULT
            }
            val defaultShowBar = WsWidgetAction.defaultBarEnabledFor(kind)
            return WsWidgetConfig(
                id = o.optString("id", "ws_${System.currentTimeMillis()}"),
                title = o.optString("title", kind.title),
                kind = kind,
                style = style,
                size = enumOrDefault(o.optString("size"), kind.defaultSize),
                themeMode = enumOrDefault(o.optString("themeMode"), WsThemeMode.DARK),
                font = enumOrDefault(o.optString("font"), style.defaultFont),
                fontSizeScale = o.optDouble("fontSizeScale", 1.0).toFloat().coerceIn(0.75f, 1.4f),
                iconStyle = enumOrDefault(o.optString("iconStyle"), WsIconStyle.ROUNDED),
                alphaPercent = o.optInt("alphaPercent", 94).coerceIn(25, 100),
                cornerRadiusDp = o.optInt("cornerRadiusDp", style.defaultCornerDp).coerceIn(0, 40),
                spacingDp = o.optInt("spacingDp", 12).coerceIn(4, 24),
                useCustomColors = o.optBoolean("useCustomColors", false),
                customBgTopHex = o.optLong("customBgTopHex", style.bgTopHex),
                customBgBottomHex = o.optLong("customBgBottomHex", style.bgBottomHex),
                customAccentHex = o.optLong("customAccentHex", style.accentHex),
                refreshMinutes = o.optInt("refreshMinutes", 30).coerceIn(15, 240),
                enabledFields = fields,
                useAnalogClock = o.optBoolean("useAnalogClock", false),
                enableWeatherLookup = o.optBoolean("enableWeatherLookup", false),
                showActionBar = if (o.has("showActionBar")) o.optBoolean("showActionBar", defaultShowBar) else defaultShowBar,
                enabledActions = actions,
                tapRoute = o.optString("tapRoute", kind.defaultRoute),
                isFavorite = o.optBoolean("isFavorite", false),
                createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
            )
        }

        private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T =
            runCatching { enumValueOf<T>(name) }.getOrDefault(default)

        private fun encodeConfigList(list: List<WsWidgetConfig>): String =
            JSONArray().apply { list.forEach { put(encodeConfig(it)) } }.toString()

        private fun decodeConfigList(raw: String): List<WsWidgetConfig> {
            if (raw.isBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { add(decodeConfig(it)) }
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun encodeBoundMap(map: Map<Int, WsWidgetConfig>): String =
            JSONObject().apply {
                map.forEach { (k, v) -> put(k.toString(), encodeConfig(v)) }
            }.toString()

        private fun decodeBoundMap(raw: String): Map<Int, WsWidgetConfig> {
            if (raw.isBlank()) return emptyMap()
            return runCatching {
                val obj = JSONObject(raw)
                buildMap {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val id = k.toIntOrNull() ?: continue
                        obj.optJSONObject(k)?.let { put(id, decodeConfig(it)) }
                    }
                }
            }.getOrDefault(emptyMap())
        }
    }
}
