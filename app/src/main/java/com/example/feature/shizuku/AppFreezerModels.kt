package com.example.feature.shizuku

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class FreezeMode(val id: String, val label: String, val shortVerb: String) {
    FREEZE("FREEZE", "Freeze", "Frozen"),
    HIDE("HIDE", "Hide", "Hidden"),
    SUSPEND("SUSPEND", "Suspend", "Suspended");

    companion object {
        fun fromId(id: String?): FreezeMode = entries.firstOrNull { it.id == id } ?: FREEZE
    }
}

enum class FreezeShortcutDelay(val id: String, val label: String, val minutes: Int) {
    ON_LEAVE("ON_LEAVE", "When leaving app", 0),
    MIN_1("MIN_1", "After 1 min", 1),
    MIN_5("MIN_5", "After 5 min", 5),
    MIN_15("MIN_15", "After 15 min", 15),
    MIN_30("MIN_30", "After 30 min", 30);

    companion object {
        fun fromId(id: String?): FreezeShortcutDelay = entries.firstOrNull { it.id == id } ?: MIN_5
    }
}

data class FreezeGroup(
    val id: String,
    val name: String,
    val colorArgb: Long,
    val order: Int
)

data class FreezeScheduleRule(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val groupId: String?, // null = all grouped apps (except Do Not Freeze)
    val freeze: Boolean,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true
)

data class AppFreezerConfig(
    val groups: List<FreezeGroup> = defaultGroups(),
    val appGroups: Map<String, String> = emptyMap(), // packageName -> groupId
    val appModes: Map<String, FreezeMode> = emptyMap(),
    val doNotFreeze: Set<String> = emptySet(),
    val autoFreezeScreenOffMinutes: Int = 0, // 0 = disabled
    val quickTileGroupId: String? = null, // null = all grouped apps
    val schedules: List<FreezeScheduleRule> = emptyList(),
    val shortcutLaunchCounts: Map<String, Int> = emptyMap()
) {
    companion object {
        val GROUP_COLOR_PALETTE = listOf(
            0xFF3B82F6L, // Blue
            0xFFEF4444L, // Red
            0xFF10B981L, // Emerald
            0xFFF59E0BL, // Amber
            0xFF8B5CF6L, // Violet
            0xFFEC4899L, // Pink
            0xFF06B6D4L, // Cyan
            0xFF64748BL  // Slate
        )

        fun defaultGroups(): List<FreezeGroup> = listOf(
            FreezeGroup("grp_social", "Social", 0xFF3B82F6L, 0),
            FreezeGroup("grp_games", "Games", 0xFFEF4444L, 1),
            FreezeGroup("grp_work", "Work", 0xFF10B981L, 2)
        )
    }
}

object AppFreezerStore {
    private const val PREFS = "droidhub_app_freezer_prefs"
    private const val KEY_CONFIG = "config_json"

    fun load(context: Context): AppFreezerConfig {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_CONFIG, null)
            .orEmpty()
        return parseConfigJson(raw)
    }

    fun save(context: Context, config: AppFreezerConfig) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CONFIG, serializeConfigJson(config))
            .apply()
    }

    fun update(context: Context, transform: (AppFreezerConfig) -> AppFreezerConfig): AppFreezerConfig {
        val updated = transform(load(context))
        save(context, updated)
        return updated
    }

    fun createGroup(config: AppFreezerConfig, name: String, colorArgb: Long): AppFreezerConfig {
        val clean = name.trim().ifBlank { "Group ${config.groups.size + 1}" }
        val nextOrder = (config.groups.maxOfOrNull { it.order } ?: -1) + 1
        val newGroup = FreezeGroup(
            id = "grp_${UUID.randomUUID().toString().take(8)}",
            name = clean,
            colorArgb = colorArgb,
            order = nextOrder
        )
        return config.copy(groups = (config.groups + newGroup).sortedBy { it.order })
    }

    fun reorderGroup(config: AppFreezerConfig, groupId: String, moveUp: Boolean): AppFreezerConfig {
        val sorted = config.groups.sortedBy { it.order }.toMutableList()
        val idx = sorted.indexOfFirst { it.id == groupId }
        if (idx < 0) return config
        val swapIdx = if (moveUp) idx - 1 else idx + 1
        if (swapIdx !in sorted.indices) return config
        val tmp = sorted[idx]
        sorted[idx] = sorted[swapIdx]
        sorted[swapIdx] = tmp
        val reindexed = sorted.mapIndexed { i, g -> g.copy(order = i) }
        return config.copy(groups = reindexed)
    }

    fun deleteGroup(config: AppFreezerConfig, groupId: String): AppFreezerConfig {
        val remaining = config.groups.filterNot { it.id == groupId }
            .sortedBy { it.order }
            .mapIndexed { i, g -> g.copy(order = i) }
        return config.copy(
            groups = remaining,
            appGroups = config.appGroups.filterValues { it != groupId },
            quickTileGroupId = if (config.quickTileGroupId == groupId) null else config.quickTileGroupId
        )
    }

    fun assignAppToGroup(config: AppFreezerConfig, packageName: String, groupId: String?): AppFreezerConfig {
        val nextMap = if (groupId.isNullOrBlank()) config.appGroups - packageName
        else config.appGroups + (packageName to groupId)
        return config.copy(appGroups = nextMap)
    }

    fun setAppMode(config: AppFreezerConfig, packageName: String, mode: FreezeMode): AppFreezerConfig =
        config.copy(appModes = config.appModes + (packageName to mode))

    fun toggleDoNotFreeze(config: AppFreezerConfig, packageName: String, protectedFlag: Boolean): AppFreezerConfig {
        val next = if (protectedFlag) config.doNotFreeze + packageName else config.doNotFreeze - packageName
        return config.copy(doNotFreeze = next)
    }

    fun serializeConfigJson(config: AppFreezerConfig): String = JSONObject().apply {
        put("autoScreenOffMin", config.autoFreezeScreenOffMinutes)
        put("quickTileGroupId", config.quickTileGroupId ?: "")
        put("groups", JSONArray().apply {
            config.groups.sortedBy { it.order }.forEach { g ->
                put(JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("color", g.colorArgb)
                    put("order", g.order)
                })
            }
        })
        put("appGroups", JSONObject().apply { config.appGroups.forEach { (k, v) -> put(k, v) } })
        put("appModes", JSONObject().apply { config.appModes.forEach { (k, v) -> put(k, v.id) } })
        put("doNotFreeze", JSONArray(config.doNotFreeze.toList()))
        put("schedules", JSONArray().apply {
            config.schedules.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("label", s.label)
                    put("groupId", s.groupId ?: "")
                    put("freeze", s.freeze)
                    put("hour", s.hour)
                    put("minute", s.minute)
                    put("enabled", s.enabled)
                })
            }
        })
        put("counts", JSONObject().apply { config.shortcutLaunchCounts.forEach { (k, v) -> put(k, v) } })
    }.toString()

    fun parseConfigJson(raw: String): AppFreezerConfig {
        if (raw.isBlank()) return AppFreezerConfig()
        return runCatching {
            val obj = JSONObject(raw)
            val groups = obj.optJSONArray("groups")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    val g = arr.optJSONObject(i) ?: return@mapNotNull null
                    FreezeGroup(
                        id = g.optString("id"),
                        name = g.optString("name"),
                        colorArgb = g.optLong("color", 0xFF3B82F6L),
                        order = g.optInt("order", i)
                    )
                }.sortedBy { it.order }
            }?.takeIf { it.isNotEmpty() } ?: AppFreezerConfig.defaultGroups()

            val appGroups = linkedMapOf<String, String>()
            obj.optJSONObject("appGroups")?.let { ag -> ag.keys().forEach { k -> appGroups[k] = ag.optString(k) } }

            val appModes = linkedMapOf<String, FreezeMode>()
            obj.optJSONObject("appModes")?.let { am -> am.keys().forEach { k -> appModes[k] = FreezeMode.fromId(am.optString(k)) } }

            val dnf = linkedSetOf<String>()
            obj.optJSONArray("doNotFreeze")?.let { arr ->
                for (i in 0 until arr.length()) dnf += arr.optString(i)
            }

            val schedules = mutableListOf<FreezeScheduleRule>()
            obj.optJSONArray("schedules")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    schedules += FreezeScheduleRule(
                        id = s.optString("id", UUID.randomUUID().toString()),
                        label = s.optString("label", "Rule"),
                        groupId = s.optString("groupId").takeIf { it.isNotBlank() },
                        freeze = s.optBoolean("freeze", true),
                        hour = s.optInt("hour", 23),
                        minute = s.optInt("minute", 0),
                        enabled = s.optBoolean("enabled", true)
                    )
                }
            }

            val counts = linkedMapOf<String, Int>()
            obj.optJSONObject("counts")?.let { c -> c.keys().forEach { k -> counts[k] = c.optInt(k, 0) } }

            AppFreezerConfig(
                groups = groups,
                appGroups = appGroups,
                appModes = appModes,
                doNotFreeze = dnf,
                autoFreezeScreenOffMinutes = obj.optInt("autoScreenOffMin", 0),
                quickTileGroupId = obj.optString("quickTileGroupId").takeIf { it.isNotBlank() },
                schedules = schedules,
                shortcutLaunchCounts = counts
            )
        }.getOrDefault(AppFreezerConfig())
    }
}
