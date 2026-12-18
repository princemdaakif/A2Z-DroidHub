package com.example.feature.selfupdate

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private val Context.selfUpdateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "a2z_self_update_prefs"
)

@Immutable
data class SelfUpdatePrefsSnapshot(
    val mode: SelfUpdateMode = SelfUpdateMode.DOWNLOAD_WIFI_ASK,
    val autoCheckEnabled: Boolean = true,
    val checkIntervalHours: Int = 6,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val includeBeta: Boolean = false,
    val autoInstallViaShizuku: Boolean = false,
    val skippedVersionCode: Int = 0,
    val snoozedVersionCode: Int = 0,
    val snoozedUntilMs: Long = 0L,
    val lastCheckMs: Long = 0L,
    val lastResumeCheckMs: Long = 0L,
    val etag: String = "",
    val cachedReleasesJson: String = "",
    val installLog: List<SelfUpdateInstallLogEntry> = emptyList(),
    val firstRunRestoreDismissed: Boolean = false,
    val migrationExportedAtMs: Long = 0L,
    val wasInUpdateScreen: Boolean = false,
    val pendingUpdatedVersionName: String = "",
    val pendingUpdatedReleaseNotes: String = "",
    val lastSeenWhatsNewVersionCode: Int = 0,
    val readyVersionCode: Int = 0,
    val readyVersionName: String = "",
    val readyAssetName: String = "",
    val readyApkPath: String = "",
    val readyReleaseNotes: String = "",
    val readyReleaseUrl: String = ""
)

@Singleton
class SelfUpdatePreferences @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val UPDATE_MODE = stringPreferencesKey("su_update_mode")
        val AUTO_CHECK_ENABLED = booleanPreferencesKey("su_auto_check_enabled")
        val CHECK_INTERVAL_HOURS = intPreferencesKey("su_check_interval_hours")
        val WIFI_ONLY = booleanPreferencesKey("su_wifi_only")
        val CHARGING_ONLY = booleanPreferencesKey("su_charging_only")
        val INCLUDE_BETA = booleanPreferencesKey("su_include_beta")
        val AUTO_INSTALL_SHIZUKU = booleanPreferencesKey("su_auto_install_shizuku")
        val SKIPPED_VERSION_CODE = intPreferencesKey("su_skipped_version_code")
        val SNOOZED_VERSION_CODE = intPreferencesKey("su_snoozed_version_code")
        val SNOOZED_UNTIL_MS = longPreferencesKey("su_snoozed_until_ms")
        val LAST_CHECK_MS = longPreferencesKey("su_last_check_ms")
        val LAST_RESUME_CHECK_MS = longPreferencesKey("su_last_resume_check_ms")
        val ETAG = stringPreferencesKey("su_etag")
        val CACHED_RELEASES_JSON = stringPreferencesKey("su_cached_releases_json")
        val INSTALL_LOG_JSON = stringPreferencesKey("su_install_log_json")
        val FIRST_RUN_RESTORE_DISMISSED = booleanPreferencesKey("su_first_run_restore_dismissed")
        val MIGRATION_EXPORTED_AT_MS = longPreferencesKey("su_migration_exported_at_ms")
        val WAS_IN_UPDATE_SCREEN = booleanPreferencesKey("su_was_in_update_screen")
        val PENDING_UPDATED_VERSION = stringPreferencesKey("su_pending_updated_version")
        val PENDING_UPDATED_NOTES = stringPreferencesKey("su_pending_updated_notes")
        val LAST_SEEN_WHATS_NEW_VERSION_CODE = intPreferencesKey("su_last_seen_whats_new_vc")
        val READY_VERSION_CODE = intPreferencesKey("su_ready_version_code")
        val READY_VERSION_NAME = stringPreferencesKey("su_ready_version_name")
        val READY_ASSET_NAME = stringPreferencesKey("su_ready_asset_name")
        val READY_APK_PATH = stringPreferencesKey("su_ready_apk_path")
        val READY_RELEASE_NOTES = stringPreferencesKey("su_ready_release_notes")
        val READY_RELEASE_URL = stringPreferencesKey("su_ready_release_url")
    }

    val snapshotFlow: Flow<SelfUpdatePrefsSnapshot> = context.selfUpdateDataStore.data.map { p ->
        val mode = runCatching {
            SelfUpdateMode.valueOf(p[Keys.UPDATE_MODE] ?: SelfUpdateMode.DOWNLOAD_WIFI_ASK.name)
        }.getOrDefault(SelfUpdateMode.DOWNLOAD_WIFI_ASK)
        val interval = (p[Keys.CHECK_INTERVAL_HOURS] ?: 6).let {
            if (it in setOf(3, 6, 12)) it else 6
        }
        SelfUpdatePrefsSnapshot(
            mode = mode,
            autoCheckEnabled = p[Keys.AUTO_CHECK_ENABLED] ?: (mode != SelfUpdateMode.OFF),
            checkIntervalHours = interval,
            wifiOnly = p[Keys.WIFI_ONLY] ?: true,
            chargingOnly = p[Keys.CHARGING_ONLY] ?: false,
            includeBeta = p[Keys.INCLUDE_BETA] ?: false,
            autoInstallViaShizuku = p[Keys.AUTO_INSTALL_SHIZUKU] ?: false,
            skippedVersionCode = p[Keys.SKIPPED_VERSION_CODE] ?: 0,
            snoozedVersionCode = p[Keys.SNOOZED_VERSION_CODE] ?: 0,
            snoozedUntilMs = p[Keys.SNOOZED_UNTIL_MS] ?: 0L,
            lastCheckMs = p[Keys.LAST_CHECK_MS] ?: 0L,
            lastResumeCheckMs = p[Keys.LAST_RESUME_CHECK_MS] ?: 0L,
            etag = p[Keys.ETAG].orEmpty(),
            cachedReleasesJson = p[Keys.CACHED_RELEASES_JSON].orEmpty(),
            installLog = decodeLog(p[Keys.INSTALL_LOG_JSON]),
            firstRunRestoreDismissed = p[Keys.FIRST_RUN_RESTORE_DISMISSED] ?: false,
            migrationExportedAtMs = p[Keys.MIGRATION_EXPORTED_AT_MS] ?: 0L,
            wasInUpdateScreen = p[Keys.WAS_IN_UPDATE_SCREEN] ?: false,
            pendingUpdatedVersionName = p[Keys.PENDING_UPDATED_VERSION].orEmpty(),
            pendingUpdatedReleaseNotes = p[Keys.PENDING_UPDATED_NOTES].orEmpty(),
            lastSeenWhatsNewVersionCode = p[Keys.LAST_SEEN_WHATS_NEW_VERSION_CODE] ?: 0,
            readyVersionCode = p[Keys.READY_VERSION_CODE] ?: 0,
            readyVersionName = p[Keys.READY_VERSION_NAME].orEmpty(),
            readyAssetName = p[Keys.READY_ASSET_NAME].orEmpty(),
            readyApkPath = p[Keys.READY_APK_PATH].orEmpty(),
            readyReleaseNotes = p[Keys.READY_RELEASE_NOTES].orEmpty(),
            readyReleaseUrl = p[Keys.READY_RELEASE_URL].orEmpty()
        )
    }

    suspend fun getSnapshot(): SelfUpdatePrefsSnapshot = snapshotFlow.first()

    suspend fun setMode(mode: SelfUpdateMode) {
        context.selfUpdateDataStore.edit {
            it[Keys.UPDATE_MODE] = mode.name
            if (mode == SelfUpdateMode.OFF) {
                it[Keys.AUTO_CHECK_ENABLED] = false
            } else {
                it[Keys.AUTO_CHECK_ENABLED] = true
            }
        }
    }

    suspend fun setAutoCheckEnabled(enabled: Boolean) {
        context.selfUpdateDataStore.edit {
            it[Keys.AUTO_CHECK_ENABLED] = enabled
            if (!enabled) {
                it[Keys.UPDATE_MODE] = SelfUpdateMode.OFF.name
            } else if ((it[Keys.UPDATE_MODE] ?: SelfUpdateMode.OFF.name) == SelfUpdateMode.OFF.name) {
                it[Keys.UPDATE_MODE] = SelfUpdateMode.DOWNLOAD_WIFI_ASK.name
            }
        }
    }

    suspend fun setCheckIntervalHours(hours: Int) {
        val sanitized = if (hours in setOf(3, 6, 12)) hours else 6
        context.selfUpdateDataStore.edit { it[Keys.CHECK_INTERVAL_HOURS] = sanitized }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        context.selfUpdateDataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setChargingOnly(enabled: Boolean) {
        context.selfUpdateDataStore.edit { it[Keys.CHARGING_ONLY] = enabled }
    }

    suspend fun setIncludeBeta(enabled: Boolean) {
        context.selfUpdateDataStore.edit { it[Keys.INCLUDE_BETA] = enabled }
    }

    suspend fun setAutoInstallViaShizuku(enabled: Boolean) {
        context.selfUpdateDataStore.edit { it[Keys.AUTO_INSTALL_SHIZUKU] = enabled }
    }

    suspend fun setSkippedVersionCode(versionCode: Int) {
        context.selfUpdateDataStore.edit { it[Keys.SKIPPED_VERSION_CODE] = versionCode }
    }

    suspend fun setSnooze(versionCode: Int, untilMs: Long) {
        context.selfUpdateDataStore.edit {
            it[Keys.SNOOZED_VERSION_CODE] = versionCode
            it[Keys.SNOOZED_UNTIL_MS] = untilMs
        }
    }

    suspend fun clearSnooze() {
        context.selfUpdateDataStore.edit {
            it.remove(Keys.SNOOZED_VERSION_CODE)
            it.remove(Keys.SNOOZED_UNTIL_MS)
        }
    }

    suspend fun saveResumeCheckMs(ms: Long) {
        context.selfUpdateDataStore.edit { it[Keys.LAST_RESUME_CHECK_MS] = ms }
    }

    suspend fun saveFetchCache(checkMs: Long, etag: String?, cachedJson: String?) {
        context.selfUpdateDataStore.edit { p ->
            p[Keys.LAST_CHECK_MS] = checkMs
            if (etag != null) p[Keys.ETAG] = etag
            if (cachedJson != null) p[Keys.CACHED_RELEASES_JSON] = cachedJson
        }
    }

    suspend fun markPendingInstallMetadata(
        wasInUpdateScreen: Boolean,
        versionName: String,
        releaseNotes: String
    ) {
        context.selfUpdateDataStore.edit { p ->
            p[Keys.WAS_IN_UPDATE_SCREEN] = wasInUpdateScreen
            p[Keys.PENDING_UPDATED_VERSION] = versionName
            p[Keys.PENDING_UPDATED_NOTES] = releaseNotes.take(4000)
        }
    }

    suspend fun consumePostUpdateState(): Triple<Boolean, String, String> {
        val snap = getSnapshot()
        context.selfUpdateDataStore.edit { p ->
            p[Keys.WAS_IN_UPDATE_SCREEN] = false
            p.remove(Keys.READY_VERSION_CODE)
            p.remove(Keys.READY_VERSION_NAME)
            p.remove(Keys.READY_ASSET_NAME)
            p.remove(Keys.READY_APK_PATH)
            p.remove(Keys.READY_RELEASE_NOTES)
            p.remove(Keys.READY_RELEASE_URL)
            p.remove(Keys.SNOOZED_VERSION_CODE)
            p.remove(Keys.SNOOZED_UNTIL_MS)
        }
        return Triple(snap.wasInUpdateScreen, snap.pendingUpdatedVersionName, snap.pendingUpdatedReleaseNotes)
    }

    suspend fun markWhatsNewSeen(versionCode: Int) {
        context.selfUpdateDataStore.edit { p ->
            p[Keys.LAST_SEEN_WHATS_NEW_VERSION_CODE] = versionCode
            p.remove(Keys.PENDING_UPDATED_VERSION)
            p.remove(Keys.PENDING_UPDATED_NOTES)
        }
    }

    suspend fun saveReadyDownloadedApk(candidate: SelfUpdateCandidate, apkPath: String) {
        context.selfUpdateDataStore.edit { p ->
            p[Keys.READY_VERSION_CODE] = candidate.versionCode
            p[Keys.READY_VERSION_NAME] = candidate.versionName
            p[Keys.READY_ASSET_NAME] = candidate.assetName
            p[Keys.READY_APK_PATH] = apkPath
            p[Keys.READY_RELEASE_NOTES] = candidate.releaseNotes.take(4000)
            p[Keys.READY_RELEASE_URL] = candidate.releaseUrl
        }
    }

    suspend fun clearReadyDownloadedApk() {
        context.selfUpdateDataStore.edit { p ->
            p.remove(Keys.READY_VERSION_CODE)
            p.remove(Keys.READY_VERSION_NAME)
            p.remove(Keys.READY_ASSET_NAME)
            p.remove(Keys.READY_APK_PATH)
            p.remove(Keys.READY_RELEASE_NOTES)
            p.remove(Keys.READY_RELEASE_URL)
        }
    }

    suspend fun setFirstRunRestoreDismissed(dismissed: Boolean) {
        context.selfUpdateDataStore.edit { it[Keys.FIRST_RUN_RESTORE_DISMISSED] = dismissed }
    }

    suspend fun markMigrationExported(timestampMs: Long = System.currentTimeMillis()) {
        context.selfUpdateDataStore.edit { it[Keys.MIGRATION_EXPORTED_AT_MS] = timestampMs }
    }

    suspend fun appendLog(entry: SelfUpdateInstallLogEntry) {
        context.selfUpdateDataStore.edit { p ->
            val current = decodeLog(p[Keys.INSTALL_LOG_JSON])
            val updated = (listOf(entry) + current).take(40)
            p[Keys.INSTALL_LOG_JSON] = encodeLog(updated)
        }
    }

    suspend fun clearLog() {
        context.selfUpdateDataStore.edit { it.remove(Keys.INSTALL_LOG_JSON) }
    }

    private fun decodeLog(raw: String?): List<SelfUpdateInstallLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ft = runCatching {
                        SelfUpdateFailureType.valueOf(o.optString("failureType", "NONE"))
                    }.getOrDefault(SelfUpdateFailureType.NONE)
                    add(
                        SelfUpdateInstallLogEntry(
                            timestampMs = o.optLong("timestampMs", 0L),
                            versionName = o.optString("versionName"),
                            versionCode = o.optInt("versionCode", 0),
                            status = o.optString("status"),
                            failureType = ft,
                            detail = o.optString("detail")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeLog(entries: List<SelfUpdateInstallLogEntry>): String {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().apply {
                put("timestampMs", e.timestampMs)
                put("versionName", e.versionName)
                put("versionCode", e.versionCode)
                put("status", e.status)
                put("failureType", e.failureType.name)
                put("detail", e.detail)
            })
        }
        return arr.toString()
    }
}
