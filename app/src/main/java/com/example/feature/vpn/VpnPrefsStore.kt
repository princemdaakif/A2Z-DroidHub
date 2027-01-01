package com.example.feature.vpn

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-safe lightweight JSON + SharedPreferences store shared cleanly between
 * `:main` and `:openvpn` child processes without DataStore multi-process lock exceptions.
 */
@Singleton
class VpnPrefsStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val metaFile: File
        get() = File(context.filesDir, META_FILE_NAME)

    private val settingsFile: File
        get() = File(context.filesDir, SETTINGS_FILE_NAME)

    private val lock = Any()

    fun saveActiveMeta(meta: VpnActiveMeta) {
        synchronized(lock) {
            runCatching {
                val json = JSONObject().apply {
                    put("serverId", meta.serverId)
                    put("hostName", meta.hostName)
                    put("countryName", meta.countryName)
                    put("countryCode", meta.countryCode)
                    put("flagEmoji", meta.flagEmoji)
                    put("ip", meta.ip)
                    put("port", meta.port)
                    put("proto", meta.proto)
                    put("pingMs", meta.pingMs)
                    put("stageName", meta.stageName)
                    put("connectedSinceMs", meta.connectedSinceMs)
                    put("rxBytesPerSec", meta.rxBytesPerSec)
                    put("txBytesPerSec", meta.txBytesPerSec)
                }
                writeAtomic(metaFile, json.toString())
            }
        }
    }

    fun readActiveMeta(): VpnActiveMeta = readMetaFromContext(context)

    fun isNotificationToggleEnabled(): Boolean {
        val json = readSettingsJson()
        return if (json.has("notificationToggleEnabledV2")) {
            json.optBoolean("notificationToggleEnabledV2", false)
        } else {
            false
        }
    }

    fun setNotificationToggleEnabled(enabled: Boolean) {
        updateSettings {
            put("notificationToggleEnabledV2", enabled)
            put("notificationToggleEnabled", enabled)
        }
    }

    fun isAutoFailoverEnabled(): Boolean {
        val json = readSettingsJson()
        return if (json.has("autoFailoverV3")) {
            json.optBoolean("autoFailoverV3", true)
        } else {
            true
        }
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        updateSettings {
            put("autoFailoverV3", enabled)
            put("autoFailoverV2", enabled)
            put("autoFailover", enabled)
        }
    }

    fun isAutoReconnectEnabled(): Boolean {
        val json = readSettingsJson()
        return if (json.has("autoReconnectV3")) {
            json.optBoolean("autoReconnectV3", true)
        } else {
            true
        }
    }

    fun setAutoReconnectEnabled(enabled: Boolean) {
        updateSettings {
            put("autoReconnectV3", enabled)
            put("autoReconnectV2", enabled)
            put("autoReconnect", enabled)
        }
    }

    fun getSplitTunnelMode(): VpnSplitTunnelMode {
        val raw = readSettingsJson().optString("splitTunnelMode", VpnSplitTunnelMode.ALL_APPS.name)
        return VpnSplitTunnelMode.entries.firstOrNull { it.name == raw } ?: VpnSplitTunnelMode.ALL_APPS
    }

    fun setSplitTunnelMode(mode: VpnSplitTunnelMode) {
        updateSettings { put("splitTunnelMode", mode.name) }
    }

    fun getSplitTunnelPackages(): Set<String> {
        val arr = readSettingsJson().optJSONArray("splitTunnelPackages") ?: return emptySet()
        return buildSet(arr.length()) {
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i)
                if (pkg.isNotBlank()) add(pkg)
            }
        }
    }

    fun setSplitTunnelPackages(packages: Set<String>) {
        updateSettings {
            put("splitTunnelPackages", JSONArray(packages.sorted()))
        }
    }

    fun getSelectedServerId(): String? {
        return readSettingsJson().optString("selectedServerId", "").takeIf { it.isNotBlank() }
    }

    fun setSelectedServerId(serverId: String) {
        updateSettings { put("selectedServerId", serverId) }
    }

    fun getFavoriteIds(): Set<String> {
        val arr = readSettingsJson().optJSONArray("favorites") ?: return emptySet()
        return buildSet(arr.length()) {
            for (i in 0 until arr.length()) {
                val v = arr.optString(i)
                if (v.isNotBlank()) add(v)
            }
        }
    }

    fun toggleFavoriteId(serverId: String): Set<String> {
        val current = getFavoriteIds().toMutableSet()
        if (!current.add(serverId)) current.remove(serverId)
        updateSettings {
            put("favorites", JSONArray(current.toList()))
        }
        return current
    }

    fun getCustomServers(): List<VpnServer> {
        val arr = readSettingsJson().optJSONArray("customServers") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parseServerJson(obj)?.let(::add)
            }
        }
    }

    fun addCustomServer(server: VpnServer): List<VpnServer> {
        val list = getCustomServers().filterNot { it.id == server.id } + server
        updateSettings {
            val arr = JSONArray()
            list.forEach { arr.put(serverToJson(it)) }
            put("customServers", arr)
        }
        return list
    }

    fun removeCustomServer(serverId: String): List<VpnServer> {
        val list = getCustomServers().filterNot { it.id == serverId }
        updateSettings {
            val arr = JSONArray()
            list.forEach { arr.put(serverToJson(it)) }
            put("customServers", arr)
        }
        return list
    }

    private fun readSettingsJson(): JSONObject {
        synchronized(lock) {
            return runCatching {
                if (!settingsFile.exists()) JSONObject()
                else JSONObject(settingsFile.readText())
            }.getOrElse { JSONObject() }
        }
    }

    private inline fun updateSettings(block: JSONObject.() -> Unit) {
        synchronized(lock) {
            val obj = runCatching {
                if (!settingsFile.exists()) JSONObject()
                else JSONObject(settingsFile.readText())
            }.getOrElse { JSONObject() }
            obj.block()
            runCatching { writeAtomic(settingsFile, obj.toString()) }
        }
    }

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.writeText(text)
            tmp.delete()
        }
    }

    companion object {
        private const val META_FILE_NAME = "vpn_active_meta.json"
        private const val SETTINGS_FILE_NAME = "vpn_user_settings.json"

        fun readMetaFromContext(context: Context): VpnActiveMeta {
            return runCatching {
                val file = File(context.filesDir, META_FILE_NAME)
                if (!file.exists()) return VpnActiveMeta()
                val obj = JSONObject(file.readText())
                VpnActiveMeta(
                    serverId = obj.optString("serverId", ""),
                    hostName = obj.optString("hostName", ""),
                    countryName = obj.optString("countryName", ""),
                    countryCode = obj.optString("countryCode", ""),
                    flagEmoji = obj.optString("flagEmoji", "🌐"),
                    ip = obj.optString("ip", ""),
                    port = obj.optInt("port", 443),
                    proto = obj.optString("proto", "TCP"),
                    pingMs = obj.optInt("pingMs", 0),
                    stageName = obj.optString("stageName", VpnConnectionStage.DISCONNECTED.name),
                    connectedSinceMs = obj.optLong("connectedSinceMs", 0L),
                    rxBytesPerSec = obj.optLong("rxBytesPerSec", 0L),
                    txBytesPerSec = obj.optLong("txBytesPerSec", 0L)
                )
            }.getOrElse { VpnActiveMeta() }
        }

        fun serverToJson(s: VpnServer): JSONObject = JSONObject().apply {
            put("id", s.id)
            put("hostName", s.hostName)
            put("ip", s.ip)
            put("score", s.score)
            put("reportedPingMs", s.reportedPingMs)
            put("speedBps", s.speedBps)
            put("countryLong", s.countryLong)
            put("countryShort", s.countryShort)
            put("numVpnSessions", s.numVpnSessions)
            put("uptimeMs", s.uptimeMs)
            put("totalUsers", s.totalUsers)
            put("totalTrafficBytes", s.totalTrafficBytes)
            put("logType", s.logType)
            put("operator", s.operator)
            put("message", s.message)
            put("ovpnConfigBase64", s.ovpnConfigBase64)
            put("proto", s.proto)
            put("port", s.port)
            if (s.livePingMs != null) put("livePingMs", s.livePingMs)
            if (s.isReachable != null) put("isReachable", s.isReachable)
            put("isCustom", s.isCustom)
        }

        fun parseServerJson(obj: JSONObject): VpnServer? {
            val id = obj.optString("id", "")
            val ip = obj.optString("ip", "")
            val b64 = obj.optString("ovpnConfigBase64", "")
            if (id.isBlank() || ip.isBlank() || b64.isBlank()) return null
            return VpnServer(
                id = id,
                hostName = obj.optString("hostName", ip),
                ip = ip,
                score = obj.optLong("score", 0L),
                reportedPingMs = obj.optInt("reportedPingMs", 999),
                speedBps = obj.optLong("speedBps", 0L),
                countryLong = obj.optString("countryLong", "Unknown"),
                countryShort = obj.optString("countryShort", "XX"),
                numVpnSessions = obj.optInt("numVpnSessions", 0),
                uptimeMs = obj.optLong("uptimeMs", 0L),
                totalUsers = obj.optLong("totalUsers", 0L),
                totalTrafficBytes = obj.optLong("totalTrafficBytes", 0L),
                logType = obj.optString("logType", ""),
                operator = obj.optString("operator", ""),
                message = obj.optString("message", ""),
                ovpnConfigBase64 = b64,
                proto = obj.optString("proto", "TCP"),
                port = obj.optInt("port", 443),
                livePingMs = if (obj.has("livePingMs")) obj.optInt("livePingMs") else null,
                isReachable = if (obj.has("isReachable")) obj.optBoolean("isReachable") else null,
                isCustom = obj.optBoolean("isCustom", false)
            )
        }
    }
}
