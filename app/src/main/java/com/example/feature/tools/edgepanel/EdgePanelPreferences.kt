package com.example.feature.tools.edgepanel

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.edgePanelDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "a2z_edge_panel_prefs"
)

enum class EdgeHandleSide(val label: String) {
    LEFT("Left"),
    RIGHT("Right")
}

enum class EdgePanelTheme(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED"),
    MATERIAL_YOU("Material You")
}

@Immutable
data class FloatingToolWindowBounds(
    val xPx: Int = 80,
    val yPx: Int = 220,
    val widthDp: Int = 280,
    val heightDp: Int = 340,
    val alpha: Float = 0.94f,
    val minimized: Boolean = false
)

@Immutable
data class EdgePanelSettings(
    val enabled: Boolean = false,
    val paused: Boolean = false,
    val handleSide: EdgeHandleSide = EdgeHandleSide.RIGHT,
    val handleWidthDp: Int = 8, // 4..16 dp
    val handleHeightDp: Int = 132, // 64..240 dp
    val handleVerticalPct: Int = 42, // 10..85%
    val handleOpacity: Float = 0.78f, // 0.25..1.0
    val hapticsEnabled: Boolean = true,
    val autoHideInFullscreen: Boolean = true,
    val startOnBoot: Boolean = false,
    val theme: EdgePanelTheme = EdgePanelTheme.AMOLED,
    val panelWidthDp: Int = 292, // 230..360 dp
    val cornerRadiusDp: Int = 22, // 8..32 dp
    val iconSizeDp: Int = 46, // 36..56 dp
    val blurEnabled: Boolean = true,
    val lastActiveTabIndex: Int = 0, // 0=Apps, 1=Contacts, 2=Tools, 3=Clipboard, 4=Quick Settings
    val floatingBounds: Map<String, FloatingToolWindowBounds> = emptyMap()
)

@Singleton
class EdgePanelPreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ENABLED = booleanPreferencesKey("edge_enabled")
        val PAUSED = booleanPreferencesKey("edge_paused")
        val SIDE = stringPreferencesKey("edge_handle_side")
        val HANDLE_WIDTH_DP = intPreferencesKey("edge_handle_width_dp")
        val HANDLE_HEIGHT_DP = intPreferencesKey("edge_handle_height_dp")
        val HANDLE_Y_PCT = intPreferencesKey("edge_handle_y_pct")
        val HANDLE_OPACITY = floatPreferencesKey("edge_handle_opacity")
        val HAPTICS = booleanPreferencesKey("edge_haptics")
        val AUTO_HIDE_FS = booleanPreferencesKey("edge_auto_hide_fullscreen")
        val START_ON_BOOT = booleanPreferencesKey("edge_start_on_boot")
        val THEME = stringPreferencesKey("edge_theme")
        val PANEL_WIDTH_DP = intPreferencesKey("edge_panel_width_dp")
        val CORNER_RADIUS_DP = intPreferencesKey("edge_corner_radius_dp")
        val ICON_SIZE_DP = intPreferencesKey("edge_icon_size_dp")
        val BLUR_ENABLED = booleanPreferencesKey("edge_blur_enabled")
        val LAST_TAB_INDEX = intPreferencesKey("edge_last_tab_index")
        val FLOATING_BOUNDS_JSON = stringPreferencesKey("edge_floating_bounds_json")
    }

    val settingsFlow: Flow<EdgePanelSettings> = context.edgePanelDataStore.data.map { p ->
        EdgePanelSettings(
            enabled = p[Keys.ENABLED] ?: false,
            paused = p[Keys.PAUSED] ?: false,
            handleSide = runCatching {
                EdgeHandleSide.valueOf(p[Keys.SIDE] ?: "RIGHT")
            }.getOrDefault(EdgeHandleSide.RIGHT),
            handleWidthDp = (p[Keys.HANDLE_WIDTH_DP] ?: 8).coerceIn(4, 16),
            handleHeightDp = (p[Keys.HANDLE_HEIGHT_DP] ?: 132).coerceIn(64, 240),
            handleVerticalPct = (p[Keys.HANDLE_Y_PCT] ?: 42).coerceIn(10, 85),
            handleOpacity = (p[Keys.HANDLE_OPACITY] ?: 0.78f).coerceIn(0.25f, 1.0f),
            hapticsEnabled = p[Keys.HAPTICS] ?: true,
            autoHideInFullscreen = p[Keys.AUTO_HIDE_FS] ?: true,
            startOnBoot = p[Keys.START_ON_BOOT] ?: false,
            theme = runCatching {
                EdgePanelTheme.valueOf(p[Keys.THEME] ?: "AMOLED")
            }.getOrDefault(EdgePanelTheme.AMOLED),
            panelWidthDp = (p[Keys.PANEL_WIDTH_DP] ?: 292).coerceIn(230, 360),
            cornerRadiusDp = (p[Keys.CORNER_RADIUS_DP] ?: 22).coerceIn(8, 32),
            iconSizeDp = (p[Keys.ICON_SIZE_DP] ?: 46).coerceIn(36, 56),
            blurEnabled = p[Keys.BLUR_ENABLED] ?: true,
            lastActiveTabIndex = (p[Keys.LAST_TAB_INDEX] ?: 0).coerceIn(0, 4),
            floatingBounds = parseFloatingBounds(p[Keys.FLOATING_BOUNDS_JSON])
        )
    }

    suspend fun getSnapshot(): EdgePanelSettings = settingsFlow.first()

    suspend fun update(transform: (EdgePanelSettings) -> EdgePanelSettings) {
        val current = getSnapshot()
        val next = transform(current)
        context.edgePanelDataStore.edit { p ->
            p[Keys.ENABLED] = next.enabled
            p[Keys.PAUSED] = next.paused
            p[Keys.SIDE] = next.handleSide.name
            p[Keys.HANDLE_WIDTH_DP] = next.handleWidthDp.coerceIn(4, 16)
            p[Keys.HANDLE_HEIGHT_DP] = next.handleHeightDp.coerceIn(64, 240)
            p[Keys.HANDLE_Y_PCT] = next.handleVerticalPct.coerceIn(10, 85)
            p[Keys.HANDLE_OPACITY] = next.handleOpacity.coerceIn(0.25f, 1.0f)
            p[Keys.HAPTICS] = next.hapticsEnabled
            p[Keys.AUTO_HIDE_FS] = next.autoHideInFullscreen
            p[Keys.START_ON_BOOT] = next.startOnBoot
            p[Keys.THEME] = next.theme.name
            p[Keys.PANEL_WIDTH_DP] = next.panelWidthDp.coerceIn(230, 360)
            p[Keys.CORNER_RADIUS_DP] = next.cornerRadiusDp.coerceIn(8, 32)
            p[Keys.ICON_SIZE_DP] = next.iconSizeDp.coerceIn(36, 56)
            p[Keys.BLUR_ENABLED] = next.blurEnabled
            p[Keys.LAST_TAB_INDEX] = next.lastActiveTabIndex.coerceIn(0, 4)
            p[Keys.FLOATING_BOUNDS_JSON] = encodeFloatingBounds(next.floatingBounds)
        }
    }

    suspend fun setFloatingBounds(toolKey: String, bounds: FloatingToolWindowBounds) {
        update { s ->
            s.copy(floatingBounds = s.floatingBounds + (toolKey to bounds))
        }
    }

    fun exportToJsonObject(s: EdgePanelSettings): JSONObject = JSONObject().apply {
        put("enabled", s.enabled)
        put("handleSide", s.handleSide.name)
        put("handleWidthDp", s.handleWidthDp)
        put("handleHeightDp", s.handleHeightDp)
        put("handleVerticalPct", s.handleVerticalPct)
        put("handleOpacity", s.handleOpacity.toDouble())
        put("hapticsEnabled", s.hapticsEnabled)
        put("autoHideInFullscreen", s.autoHideInFullscreen)
        put("startOnBoot", s.startOnBoot)
        put("theme", s.theme.name)
        put("panelWidthDp", s.panelWidthDp)
        put("cornerRadiusDp", s.cornerRadiusDp)
        put("iconSizeDp", s.iconSizeDp)
        put("blurEnabled", s.blurEnabled)
    }

    suspend fun importFromJsonObject(obj: JSONObject) {
        update { cur ->
            cur.copy(
                handleSide = obj.optString("handleSide").takeIf { it.isNotBlank() }?.let {
                    runCatching { EdgeHandleSide.valueOf(it) }.getOrNull()
                } ?: cur.handleSide,
                handleWidthDp = obj.optInt("handleWidthDp", cur.handleWidthDp).coerceIn(4, 16),
                handleHeightDp = obj.optInt("handleHeightDp", cur.handleHeightDp).coerceIn(64, 240),
                handleVerticalPct = obj.optInt("handleVerticalPct", cur.handleVerticalPct).coerceIn(10, 85),
                handleOpacity = obj.optDouble("handleOpacity", cur.handleOpacity.toDouble()).toFloat().coerceIn(0.25f, 1.0f),
                hapticsEnabled = if (obj.has("hapticsEnabled")) obj.optBoolean("hapticsEnabled", cur.hapticsEnabled) else cur.hapticsEnabled,
                autoHideInFullscreen = if (obj.has("autoHideInFullscreen")) obj.optBoolean("autoHideInFullscreen", cur.autoHideInFullscreen) else cur.autoHideInFullscreen,
                startOnBoot = if (obj.has("startOnBoot")) obj.optBoolean("startOnBoot", cur.startOnBoot) else cur.startOnBoot,
                theme = obj.optString("theme").takeIf { it.isNotBlank() }?.let {
                    runCatching { EdgePanelTheme.valueOf(it) }.getOrNull()
                } ?: cur.theme,
                panelWidthDp = obj.optInt("panelWidthDp", cur.panelWidthDp).coerceIn(230, 360),
                cornerRadiusDp = obj.optInt("cornerRadiusDp", cur.cornerRadiusDp).coerceIn(8, 32),
                iconSizeDp = obj.optInt("iconSizeDp", cur.iconSizeDp).coerceIn(36, 56),
                blurEnabled = if (obj.has("blurEnabled")) obj.optBoolean("blurEnabled", cur.blurEnabled) else cur.blurEnabled
            )
        }
    }

    private fun parseFloatingBounds(raw: String?): Map<String, FloatingToolWindowBounds> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, FloatingToolWindowBounds>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val o = root.optJSONObject(k) ?: continue
                result[k] = FloatingToolWindowBounds(
                    xPx = o.optInt("x", 80),
                    yPx = o.optInt("y", 220),
                    widthDp = o.optInt("w", 280).coerceIn(180, 420),
                    heightDp = o.optInt("h", 340).coerceIn(180, 560),
                    alpha = o.optDouble("a", 0.94).toFloat().coerceIn(0.35f, 1.0f),
                    minimized = o.optBoolean("min", false)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeFloatingBounds(map: Map<String, FloatingToolWindowBounds>): String {
        val root = JSONObject()
        map.forEach { (k, v) ->
            root.put(k, JSONObject().apply {
                put("x", v.xPx)
                put("y", v.yPx)
                put("w", v.widthDp)
                put("h", v.heightDp)
                put("a", v.alpha.toDouble())
                put("min", v.minimized)
            })
        }
        return root.toString()
    }
}
