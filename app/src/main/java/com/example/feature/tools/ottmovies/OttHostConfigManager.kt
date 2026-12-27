package com.example.feature.tools.ottmovies

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Declarative remote configuration for OTT & Movies catalog hosts, addon manifests,
 * and M3U playlists. Only parses plain JSON URLs (never downloads or executes code).
 */
@Immutable
data class OttHostConfig(
    val version: Int = 1,
    val label: String = "Built-in defaults",
    val cinemetaBaseUrl: String = OttGenres.CINEMETA_BASE,
    val jikanBaseUrl: String = OttGenres.JIKAN_BASE,
    val archiveBaseUrl: String = OttGenres.ARCHIVE_BASE,
    val iptvM3uUrl: String = OttGenres.IPTV_ORG_PUBLIC_M3U,
    val addonManifestUrls: List<String> = emptyList(),
    val playlistUrls: List<NamedUrlEntry> = emptyList(),
    val lastSyncedAtMs: Long = 0L,
    val configSourceUrl: String = "",
    val autoSyncEnabled: Boolean = true,
    val lastStatusMessage: String? = null
)

@Immutable
data class NamedUrlEntry(
    val name: String,
    val url: String
)

object OttHostConfigParser {

    /**
     * Expected JSON format (all fields optional; omitted fields keep defaults/existing values):
     * {
     *   "version": 2,
     *   "label": "My Mirror Config",
     *   "hosts": {
     *     "cinemeta": "https://v3-cinemeta.strem.io",
     *     "jikan": "https://api.jikan.moe/v4",
     *     "archive": "https://archive.org",
     *     "iptv": "https://iptv-org.github.io/iptv/index.m3u"
     *   },
     *   "addons": ["https://example.com/manifest.json"],
     *   "playlists": [{ "name": "News", "url": "https://example.com/list.m3u8" }]
     * }
     */
    fun parse(
        json: String,
        fallback: OttHostConfig = OttHostConfig(),
        sourceUrl: String = fallback.configSourceUrl,
        nowMs: Long = System.currentTimeMillis()
    ): Result<OttHostConfig> = runCatching {
        val root = JSONObject(json)
        val hosts = root.optJSONObject("hosts")

        val cinemeta = sanitizeBaseUrl(
            raw = hosts?.optString("cinemeta").orEmpty().ifBlank { root.optString("cinemetaBaseUrl") },
            fallback = fallback.cinemetaBaseUrl
        )
        val jikan = sanitizeBaseUrl(
            raw = hosts?.optString("jikan").orEmpty().ifBlank { root.optString("jikanBaseUrl") },
            fallback = fallback.jikanBaseUrl
        )
        val archive = sanitizeBaseUrl(
            raw = hosts?.optString("archive").orEmpty().ifBlank { root.optString("archiveBaseUrl") },
            fallback = fallback.archiveBaseUrl
        )
        val iptv = sanitizeFullUrl(
            raw = hosts?.optString("iptv").orEmpty().ifBlank { root.optString("iptvM3uUrl") },
            fallback = fallback.iptvM3uUrl
        )

        val addonUrls = parseStringList(root.optJSONArray("addons"))
            .mapNotNull { candidate ->
                val normalized = OttParsers.normalizeManifestUrl(candidate)
                normalized.takeIf { isValidHttpsOrHttpUrl(it) }
            }
            .distinct()
            .take(20)

        val playlists = parseNamedUrlList(root.optJSONArray("playlists"))

        val version = root.optInt("version", fallback.version).coerceAtLeast(1)
        val label = root.optString("label").trim().ifBlank { "Remote config v$version" }

        OttHostConfig(
            version = version,
            label = label,
            cinemetaBaseUrl = cinemeta,
            jikanBaseUrl = jikan,
            archiveBaseUrl = archive,
            iptvM3uUrl = iptv,
            addonManifestUrls = addonUrls,
            playlistUrls = playlists,
            lastSyncedAtMs = nowMs,
            configSourceUrl = sourceUrl.trim(),
            autoSyncEnabled = fallback.autoSyncEnabled,
            lastStatusMessage = "Synced $label"
        )
    }

    fun isValidHttpsOrHttpUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        return (trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)) &&
            !trimmed.contains(' ') &&
            trimmed.length <= 512
    }

    private fun sanitizeBaseUrl(raw: String, fallback: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return fallback
        return if (clean.startsWith("https://", ignoreCase = true) && !clean.contains(' ')) {
            clean
        } else {
            fallback
        }
    }

    private fun sanitizeFullUrl(raw: String, fallback: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return fallback
        return if (clean.startsWith("https://", ignoreCase = true) && !clean.contains(' ')) {
            clean
        } else {
            fallback
        }
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i).trim()
            if (s.isNotEmpty() && s != "null") out.add(s)
        }
        return out
    }

    private fun parseNamedUrlList(arr: JSONArray?): List<NamedUrlEntry> {
        if (arr == null) return emptyList()
        val out = ArrayList<NamedUrlEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").trim()
            if (!url.startsWith("https://", ignoreCase = true) || url.contains(' ')) continue
            val name = obj.optString("name").trim().ifBlank { "Playlist ${i + 1}" }
            out.add(NamedUrlEntry(name = name, url = url))
        }
        return out.distinctBy { it.url }.take(15)
    }
}

@Singleton
class OttHostConfigManager @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext context: Context,
    okHttpClient: OkHttpClient
) {
    private val prefs = context.getSharedPreferences("ott_host_config_prefs", Context.MODE_PRIVATE)
    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val syncIntervalMs = 6L * 60L * 60L * 1000L // 6 hours
    private val failoverCooldownMs = 60L * 1000L // 1 minute cooldown on request failure
    @Volatile
    private var lastFailoverAttemptMs = 0L

    @Volatile
    private var cached: OttHostConfig = loadFromPrefs()

    fun current(): OttHostConfig = cached

    fun setAutoSyncEnabled(enabled: Boolean): OttHostConfig {
        prefs.edit().putBoolean("auto_sync_enabled", enabled).apply()
        cached = cached.copy(autoSyncEnabled = enabled)
        return cached
    }

    fun setConfigSourceUrl(rawUrl: String): Result<OttHostConfig> {
        val clean = rawUrl.trim()
        if (clean.isNotEmpty() && !clean.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("Use a valid https:// JSON config URL."))
        }
        prefs.edit().putString("config_source_url", clean).apply()
        cached = cached.copy(configSourceUrl = clean, lastStatusMessage = if (clean.isEmpty()) "Auto-sync URL cleared" else null)
        return Result.success(cached)
    }

    fun resetToDefaults(): OttHostConfig {
        prefs.edit().clear().apply()
        cached = OttHostConfig()
        return cached
    }

    suspend fun syncIfDue(isFailover: Boolean = false): Result<OttHostConfig>? {
        val cfg = cached
        if (!cfg.autoSyncEnabled || cfg.configSourceUrl.isBlank()) return null
        val now = System.currentTimeMillis()
        if (isFailover) {
            if (now - lastFailoverAttemptMs < failoverCooldownMs) return null
            lastFailoverAttemptMs = now
        } else {
            if (now - cfg.lastSyncedAtMs < syncIntervalMs) return null
        }
        return syncNow(cfg.configSourceUrl)
    }

    suspend fun syncNow(urlOverride: String? = null): Result<OttHostConfig> = withContext(Dispatchers.IO) {
        val targetUrl = (urlOverride ?: cached.configSourceUrl).trim()
        if (!targetUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Config URL must start with https://"))
        }
        runCatching {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "A2Z-DroidHub/2.1 (Android)")
                .header("Accept", "application/json, text/plain")
                .build()
            val bodyText = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val text = resp.body?.string().orEmpty()
                if (text.length > 250_000) error("Config JSON too large")
                text
            }
            val parsed = OttHostConfigParser.parse(
                json = bodyText,
                fallback = cached.copy(configSourceUrl = targetUrl),
                sourceUrl = targetUrl
            ).getOrThrow()
            saveToPrefs(parsed)
            cached = parsed
            parsed
        }
    }

    private fun loadFromPrefs(): OttHostConfig {
        val version = prefs.getInt("version", 1)
        val label = prefs.getString("label", "Built-in defaults").orEmpty().ifBlank { "Built-in defaults" }
        val cinemeta = prefs.getString("cinemeta", OttGenres.CINEMETA_BASE).orEmpty().ifBlank { OttGenres.CINEMETA_BASE }
        val jikan = prefs.getString("jikan", OttGenres.JIKAN_BASE).orEmpty().ifBlank { OttGenres.JIKAN_BASE }
        val archive = prefs.getString("archive", OttGenres.ARCHIVE_BASE).orEmpty().ifBlank { OttGenres.ARCHIVE_BASE }
        val iptv = prefs.getString("iptv", OttGenres.IPTV_ORG_PUBLIC_M3U).orEmpty().ifBlank { OttGenres.IPTV_ORG_PUBLIC_M3U }
        val sourceUrl = prefs.getString("config_source_url", "").orEmpty()
        val autoSync = prefs.getBoolean("auto_sync_enabled", true)
        val lastSync = prefs.getLong("last_synced_at_ms", 0L)
        val status = prefs.getString("last_status", null)
        return OttHostConfig(
            version = version,
            label = label,
            cinemetaBaseUrl = cinemeta,
            jikanBaseUrl = jikan,
            archiveBaseUrl = archive,
            iptvM3uUrl = iptv,
            lastSyncedAtMs = lastSync,
            configSourceUrl = sourceUrl,
            autoSyncEnabled = autoSync,
            lastStatusMessage = status
        )
    }

    private fun saveToPrefs(cfg: OttHostConfig) {
        prefs.edit()
            .putInt("version", cfg.version)
            .putString("label", cfg.label)
            .putString("cinemeta", cfg.cinemetaBaseUrl)
            .putString("jikan", cfg.jikanBaseUrl)
            .putString("archive", cfg.archiveBaseUrl)
            .putString("iptv", cfg.iptvM3uUrl)
            .putString("config_source_url", cfg.configSourceUrl)
            .putBoolean("auto_sync_enabled", cfg.autoSyncEnabled)
            .putLong("last_synced_at_ms", cfg.lastSyncedAtMs)
            .putString("last_status", cfg.lastStatusMessage)
            .apply()
    }
}
