package com.example.feature.audiotoolbox

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioToolboxPrefs @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class SavedEqSnapshot(
        val presetName: String,
        val bandsMb: List<Int>,
        val bassStrength: Int,
        val surroundStrength: Int,
        val volumeBoostDb: Float,
        val enabled: Boolean
    )

    fun saveCustomEqPreset(
        bandsMb: List<Int>,
        bassStrength: Int,
        surroundStrength: Int,
        volumeBoostDb: Float,
        enabled: Boolean
    ) {
        val obj = JSONObject().apply {
            put("preset", EqualizerPreset.CUSTOM.name)
            put("bands", JSONArray(bandsMb))
            put("bass", bassStrength.coerceIn(0, 1000))
            put("surround", surroundStrength.coerceIn(0, 1000))
            put("boostDb", volumeBoostDb.coerceIn(0f, EqualizerUiState.MAX_SAFE_BOOST_DB).toDouble())
            put("enabled", enabled)
        }
        prefs.edit().putString(KEY_CUSTOM_EQ, obj.toString()).apply()
    }

    fun loadCustomEqPreset(): SavedEqSnapshot? {
        val raw = prefs.getString(KEY_CUSTOM_EQ, null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("bands") ?: JSONArray()
            val bands = buildList {
                for (i in 0 until arr.length()) add(arr.optInt(i, 0))
            }
            SavedEqSnapshot(
                presetName = obj.optString("preset", EqualizerPreset.CUSTOM.name),
                bandsMb = bands,
                bassStrength = obj.optInt("bass", 0).coerceIn(0, 1000),
                surroundStrength = obj.optInt("surround", 0).coerceIn(0, 1000),
                volumeBoostDb = obj.optDouble("boostDb", 0.0).toFloat()
                    .coerceIn(0f, EqualizerUiState.MAX_SAFE_BOOST_DB),
                enabled = obj.optBoolean("enabled", true)
            )
        }.getOrNull()
    }

    fun loadAutomationConfig(): AudioAutomationConfig {
        return AudioAutomationConfig(
            autoVolumeEnabled = prefs.getBoolean("auto_vol_on", false),
            autoVolumePercent = prefs.getInt("auto_vol_pct", 60).coerceIn(10, 100),
            autoOpenAppEnabled = prefs.getBoolean("auto_open_on", false),
            autoOpenPackageName = prefs.getString("auto_open_pkg", "").orEmpty(),
            autoOpenAppLabel = prefs.getString("auto_open_label", "").orEmpty(),
            sleepTimerMinutes = prefs.getInt("sleep_timer_min", 30).coerceIn(5, 240),
            lowBatteryAlertEnabled = prefs.getBoolean("low_batt_on", false),
            lowBatteryThresholdPct = prefs.getInt("low_batt_pct", 20).coerceIn(5, 50),
            disconnectAlertEnabled = prefs.getBoolean("disconnect_alert_on", false),
            listeningReminderEnabled = prefs.getBoolean("listening_rem_on", false),
            listeningReminderMinutes = prefs.getInt("listening_rem_min", 60).coerceIn(15, 240)
        )
    }

    fun saveAutomationConfig(config: AudioAutomationConfig) {
        prefs.edit()
            .putBoolean("auto_vol_on", config.autoVolumeEnabled)
            .putInt("auto_vol_pct", config.autoVolumePercent.coerceIn(10, 100))
            .putBoolean("auto_open_on", config.autoOpenAppEnabled)
            .putString("auto_open_pkg", config.autoOpenPackageName)
            .putString("auto_open_label", config.autoOpenAppLabel)
            .putInt("sleep_timer_min", config.sleepTimerMinutes.coerceIn(5, 240))
            .putBoolean("low_batt_on", config.lowBatteryAlertEnabled)
            .putInt("low_batt_pct", config.lowBatteryThresholdPct.coerceIn(5, 50))
            .putBoolean("disconnect_alert_on", config.disconnectAlertEnabled)
            .putBoolean("listening_rem_on", config.listeningReminderEnabled)
            .putInt("listening_rem_min", config.listeningReminderMinutes.coerceIn(15, 240))
            .apply()
    }

    fun hasAnyBackgroundAutomation(config: AudioAutomationConfig = loadAutomationConfig()): Boolean {
        return config.autoVolumeEnabled ||
            config.autoOpenAppEnabled ||
            config.lowBatteryAlertEnabled ||
            config.disconnectAlertEnabled ||
            config.listeningReminderEnabled
    }

    fun saveShopDefaults(shopName: String, technicianName: String) {
        prefs.edit()
            .putString("shop_name", shopName.take(64))
            .putString("tech_name", technicianName.take(48))
            .apply()
    }

    fun loadShopName(): String = prefs.getString("shop_name", "").orEmpty()
    fun loadTechnicianName(): String = prefs.getString("tech_name", "").orEmpty()

    companion object {
        private const val PREFS_NAME = "a2z_audio_toolbox_prefs"
        private const val KEY_CUSTOM_EQ = "custom_eq_snapshot_v1"
    }
}
