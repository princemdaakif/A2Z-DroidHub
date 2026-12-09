package com.example.feature.shizuku

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager
import com.example.core.flavor.PlatformBridge
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ProActionLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val toolName: String,
    val command: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val verified: Boolean,
    val supported: Boolean,
    val note: String = ""
)

object ProActionsLogStore {
    private const val PREFS = "shizuku_pro_actions_log"
    private const val KEY_JSON = "entries_json"
    private const val MAX_ENTRIES = 250

    private val _entries = MutableStateFlow<List<ProActionLogEntry>>(emptyList())
    val entries: StateFlow<List<ProActionLogEntry>> = _entries.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val raw = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null)
            _entries.value = parseEntries(raw)
            loaded = true
        }
    }

    fun append(context: Context, entry: ProActionLogEntry) {
        ensureLoaded(context)
        val updated = (listOf(entry) + _entries.value).take(MAX_ENTRIES)
        _entries.value = updated
        persist(context, updated)
    }

    fun clear(context: Context) {
        _entries.value = emptyList()
        loaded = true
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_JSON)
            .apply()
    }

    fun exportText(context: Context): String {
        ensureLoaded(context)
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return _entries.value.joinToString("\n---\n") { e ->
            buildString {
                appendLine("[${fmt.format(Date(e.timestampMs))}] ${e.toolName}")
                appendLine("CMD: ${e.command}")
                appendLine("EXIT: ${e.exitCode} | VERIFIED: ${e.verified} | SUPPORTED: ${e.supported}")
                if (e.note.isNotBlank()) appendLine("NOTE: ${e.note}")
                if (e.stdout.isNotBlank()) appendLine("OUT: ${e.stdout.take(400)}")
                if (e.stderr.isNotBlank()) appendLine("ERR: ${e.stderr.take(400)}")
            }.trimEnd()
        }.ifBlank { "No Pro actions logged yet." }
    }

    private fun persist(context: Context, list: List<ProActionLogEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ts", e.timestampMs)
                    put("tool", e.toolName)
                    put("cmd", e.command)
                    put("code", e.exitCode)
                    put("out", e.stdout.take(1500))
                    put("err", e.stderr.take(1500))
                    put("ver", e.verified)
                    put("sup", e.supported)
                    put("note", e.note)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, arr.toString())
            .apply()
    }

    private fun parseEntries(raw: String?): List<ProActionLogEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                ProActionLogEntry(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    timestampMs = obj.optLong("ts", 0L),
                    toolName = obj.optString("tool", "Pro Tool"),
                    command = obj.optString("cmd", ""),
                    exitCode = obj.optInt("code", -1),
                    stdout = obj.optString("out", ""),
                    stderr = obj.optString("err", ""),
                    verified = obj.optBoolean("ver", false),
                    supported = obj.optBoolean("sup", true),
                    note = obj.optString("note", "")
                )
            }
        }.getOrDefault(emptyList())
    }
}

data class UndoSnapshot(
    val key: String,
    val toolName: String,
    val title: String,
    val timestampMs: Long,
    val items: Map<String, String>
)

object UndoSnapshotStore {
    private const val PREFS = "shizuku_pro_undo_snapshots"
    private const val KEY_MAP = "snapshots_json"

    private val _snapshots = MutableStateFlow<Map<String, UndoSnapshot>>(emptyMap())
    val snapshots: StateFlow<Map<String, UndoSnapshot>> = _snapshots.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val raw = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MAP, null)
            _snapshots.value = parse(raw)
            loaded = true
        }
    }

    fun saveSnapshot(
        context: Context,
        key: String,
        toolName: String,
        title: String,
        items: Map<String, String>,
        preserveExisting: Boolean = true
    ) {
        ensureLoaded(context)
        val current = _snapshots.value
        val existing = current[key]
        val mergedItems = if (preserveExisting && existing != null) {
            // Keep earliest captured original values per item key so Restore always returns to pre-Pro state
            items + existing.items
        } else {
            items
        }
        val snap = UndoSnapshot(
            key = key,
            toolName = toolName,
            title = title,
            timestampMs = existing?.timestampMs ?: System.currentTimeMillis(),
            items = mergedItems
        )
        val updated = current + (key to snap)
        _snapshots.value = updated
        persist(context, updated)
    }

    fun getSnapshot(context: Context, key: String): UndoSnapshot? {
        ensureLoaded(context)
        return _snapshots.value[key]
    }

    fun removeSnapshot(context: Context, key: String) {
        ensureLoaded(context)
        val updated = _snapshots.value - key
        _snapshots.value = updated
        persist(context, updated)
    }

    private fun persist(context: Context, map: Map<String, UndoSnapshot>) {
        val root = JSONObject()
        map.forEach { (key, snap) ->
            val itemsObj = JSONObject()
            snap.items.forEach { (k, v) -> itemsObj.put(k, v) }
            root.put(
                key,
                JSONObject().apply {
                    put("tool", snap.toolName)
                    put("title", snap.title)
                    put("ts", snap.timestampMs)
                    put("items", itemsObj)
                }
            )
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MAP, root.toString())
            .apply()
    }

    private fun parse(raw: String?): Map<String, UndoSnapshot> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = linkedMapOf<String, UndoSnapshot>()
            root.keys().forEach { key ->
                val obj = root.optJSONObject(key) ?: return@forEach
                val itemsObj = obj.optJSONObject("items") ?: JSONObject()
                val items = linkedMapOf<String, String>()
                itemsObj.keys().forEach { k -> items[k] = itemsObj.optString(k, "") }
                result[key] = UndoSnapshot(
                    key = key,
                    toolName = obj.optString("tool", ""),
                    title = obj.optString("title", ""),
                    timestampMs = obj.optLong("ts", 0L),
                    items = items
                )
            }
            result
        }.getOrDefault(emptyMap())
    }
}

/**
 * Guards core system and essential apps so Pro tools (Component Blocker, Doze Manager,
 * Wakeup Inspector, Job Manager, Freeze/Force-Stop) can never break Phone, Messages,
 * Settings, Keyboard, Launcher, DroidHub, or Shizuku.
 */
object ProtectedAppsGuard {

    private val coreStaticProtected = mapOf(
        "android" to "Android System",
        "com.android.systemui" to "System UI",
        "com.android.settings" to "System Settings",
        "com.android.phone" to "Phone / Telephony",
        "com.android.server.telecom" to "Telecom Service",
        "com.android.providers.telephony" to "SMS / Telephony Provider",
        "com.android.providers.settings" to "Settings Provider",
        "com.android.providers.contacts" to "Contacts Storage",
        "com.android.providers.media" to "Media Storage",
        "com.android.providers.media.module" to "Media Storage Module",
        "com.android.externalstorage" to "External Storage Provider",
        "com.android.documentsui" to "System File Picker",
        "com.google.android.documentsui" to "System File Picker",
        "com.android.keychain" to "System KeyChain",
        "com.android.permissioncontroller" to "Permission Controller",
        "com.google.android.permissioncontroller" to "Permission Controller",
        "com.android.webview" to "Android System WebView",
        "com.google.android.webview" to "Android System WebView",
        "com.android.shell" to "System Shell",
        "com.android.bluetooth" to "System Bluetooth",
        "com.android.nfc" to "System NFC Service",
        "com.android.se" to "Secure Element Service",
        "com.android.mms" to "Messages",
        "com.google.android.apps.messaging" to "Messages",
        "com.google.android.dialer" to "Phone",
        "com.android.dialer" to "Phone",
        "com.samsung.android.dialer" to "Phone",
        "com.samsung.android.messaging" to "Messages",
        "com.samsung.android.honeyboard" to "Keyboard",
        "com.google.android.inputmethod.latin" to "Keyboard (Gboard)",
        "com.android.inputmethod.latin" to "Keyboard",
        "com.google.android.packageinstaller" to "Package Installer",
        "com.android.packageinstaller" to "Package Installer",
        "com.google.android.gms" to "Google Play Services",
        "com.google.android.gsf" to "Google Services Framework",
        ShizukuManager.SHIZUKU_PACKAGE to "Shizuku"
    )

    fun getProtectedPackages(context: Context): Map<String, String> {
        val map = linkedMapOf<String, String>()
        map.putAll(coreStaticProtected)
        map[context.packageName] = "A2Z DroidHub (this app)"

        val pm = context.packageManager

        // Default Dialer / Phone
        runCatching {
            val tm = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            tm?.defaultDialerPackage?.takeIf { it.isNotBlank() }?.let {
                map[it] = "Default Phone app"
            }
        }
        runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { map.putIfAbsent(it, "Phone dialer") }
        }

        // Default Messages / SMS
        runCatching {
            PlatformBridge.getDefaultSmsPackage(context)?.takeIf { it.isNotBlank() }?.let {
                map[it] = "Default Messages app"
            }
        }

        // Settings handler
        runCatching {
            pm.resolveActivity(Intent(android.provider.Settings.ACTION_SETTINGS), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { map[it] = "System Settings" }
        }

        // Default & available Home Launchers
        runCatching {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.let { map[it] = "Default Launcher" }
            pm.queryIntentActivities(homeIntent, 0)
                .mapNotNull { it.activityInfo?.packageName }
                .forEach { map.putIfAbsent(it, "Home Launcher") }
        }

        // Active & enabled Input Method Keyboards
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.enabledInputMethodList?.forEach { imi ->
                map[imi.packageName] = "Active Keyboard (${imi.loadLabel(pm)})"
            }
        }

        return map
    }

    fun isProtected(context: Context, packageName: String): Boolean =
        packageName in getProtectedPackages(context)

    fun protectionReason(context: Context, packageName: String): String? =
        getProtectedPackages(context)[packageName]
}

fun formatNotSupportedReason(rawError: String?, fallbackDetail: String = "This command is blocked by your phone's Android version or manufacturer ROM."): String {
    val err = rawError.orEmpty().trim()
    val lower = err.lowercase()
    val reason = when {
        err.isBlank() -> fallbackDetail
        lower.contains("shizuku is not running") || lower.contains("permission has not been granted") ->
            "Shizuku is not active or permission was not granted."
        lower.contains("securityexception") || lower.contains("permission denial") || lower.contains("neither user") ->
            "Android or the phone maker blocked shell permission for this action."
        lower.contains("unknown command") || lower.contains("inaccessible or not found") ->
            "This Android version or ROM does not include the required system command."
        lower.contains("selinux") || lower.contains("avc:") || lower.contains("operation not permitted") ->
            "Blocked by SELinux / device kernel protection."
        lower.contains("not writable") || lower.contains("read-only") ->
            "Device hardware file is read-only without kernel/root support."
        else -> err.lineSequence().firstOrNull()?.take(180).orEmpty().ifBlank { fallbackDetail }
    }
    return "Not supported on this phone: $reason"
}
