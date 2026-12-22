package com.example.feature.pclink

import android.content.Context
import android.os.Environment
import android.webkit.MimeTypeMap
import java.io.File
import java.util.Locale

enum class PcLinkRootPreset(val id: String, val label: String, val subtitle: String) {
    INTERNAL_STORAGE("internal", "Internal Storage", "Full phone storage"),
    DOWNLOADS("downloads", "Downloads", "Shared downloads folder"),
    DCIM("dcim", "Camera & DCIM", "Photos and videos"),
    DOCUMENTS("documents", "Documents", "PDFs and office files"),
    CUSTOM("custom", "Custom Folder", "Any chosen directory")
}

enum class PcLinkIdleTimeout(val minutes: Int, val label: String) {
    MIN_15(15, "15 min"),
    MIN_30(30, "30 min"),
    MIN_60(60, "1 hr"),
    OFF(0, "Never")
}

data class PcLinkActivityItem(
    val id: Long,
    val timestampMs: Long,
    val kind: String,
    val message: String
)

data class PcLinkClipboardItem(
    val id: Long,
    val timestampMs: Long,
    val source: String,
    val text: String
)

data class PcLinkState(
    val isRunning: Boolean = false,
    val isStarting: Boolean = false,
    val httpUrl: String = "",
    val httpPort: Int = 0,
    val ftpEnabled: Boolean = false,
    val ftpUrl: String = "",
    val ftpPort: Int = 2121,
    val ftpActiveClients: Int = 0,
    val pinLockEnabled: Boolean = true,
    val readOnlyEnabled: Boolean = false,
    val pin4: String = "",
    val hostIp: String = "",
    val isUsbConnected: Boolean = false,
    val isUsbOnlyMode: Boolean = false,
    val mDnsServiceName: String = "",
    val selfCheckOk: Boolean? = null,
    val selfCheckSummary: String = "",
    val rootPreset: PcLinkRootPreset = PcLinkRootPreset.INTERNAL_STORAGE,
    val customRootPath: String = "",
    val rootPath: String = "",
    val rootLabel: String = "Internal Storage",
    val idleTimeoutMinutes: Int = 30,
    val idleRemainingSeconds: Int = 0,
    val startedAtMs: Long = 0L,
    val lastClientActivityMs: Long = 0L,
    val transferEventsCount: Int = 0,
    val lastActivity: String = "",
    val activityLog: List<PcLinkActivityItem> = emptyList(),
    val clipboardHistory: List<PcLinkClipboardItem> = emptyList(),
    val currentPhoneClipboard: String = "",
    val errorMessage: String? = null
)

object PcLinkPrefs {
    private const val PREF_NAME = "a2z_pclink_prefs"
    private const val KEY_PIN_LOCK = "pin_lock"
    private const val KEY_FTP = "ftp_enabled"
    private const val KEY_READ_ONLY = "read_only"
    private const val KEY_IDLE_MIN = "idle_timeout_min"
    private const val KEY_ROOT_PRESET = "root_preset"
    private const val KEY_CUSTOM_ROOT = "custom_root_path"

    data class Snapshot(
        val pinLockEnabled: Boolean,
        val ftpEnabled: Boolean,
        val readOnlyEnabled: Boolean,
        val idleTimeoutMinutes: Int,
        val rootPreset: PcLinkRootPreset,
        val customRootPath: String
    )

    fun read(context: Context): Snapshot {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val presetId = sp.getString(KEY_ROOT_PRESET, PcLinkRootPreset.INTERNAL_STORAGE.id).orEmpty()
        val preset = PcLinkRootPreset.entries.firstOrNull { it.id == presetId }
            ?: PcLinkRootPreset.INTERNAL_STORAGE
        return Snapshot(
            pinLockEnabled = sp.getBoolean(KEY_PIN_LOCK, true),
            ftpEnabled = sp.getBoolean(KEY_FTP, false),
            readOnlyEnabled = sp.getBoolean(KEY_READ_ONLY, false),
            idleTimeoutMinutes = sp.getInt(KEY_IDLE_MIN, 30),
            rootPreset = preset,
            customRootPath = sp.getString(KEY_CUSTOM_ROOT, "").orEmpty()
        )
    }

    fun write(
        context: Context,
        pinLockEnabled: Boolean? = null,
        ftpEnabled: Boolean? = null,
        readOnlyEnabled: Boolean? = null,
        idleTimeoutMinutes: Int? = null,
        rootPreset: PcLinkRootPreset? = null,
        customRootPath: String? = null
    ) {
        val sp = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        sp.edit().apply {
            pinLockEnabled?.let { putBoolean(KEY_PIN_LOCK, it) }
            ftpEnabled?.let { putBoolean(KEY_FTP, it) }
            readOnlyEnabled?.let { putBoolean(KEY_READ_ONLY, it) }
            idleTimeoutMinutes?.let { putInt(KEY_IDLE_MIN, it) }
            rootPreset?.let { putString(KEY_ROOT_PRESET, it.id) }
            customRootPath?.let { putString(KEY_CUSTOM_ROOT, it) }
        }.apply()
    }
}

object PcLinkLogic {
    private val imageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "svg", "heic", "heif")
    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "oga", "wav", "flac", "opus")
    private val textExts = setOf(
        "txt", "md", "json", "xml", "csv", "log", "kt", "java", "py", "js", "ts",
        "html", "htm", "css", "yml", "yaml", "ini", "conf", "sh", "gradle", "properties"
    )

    const val MAX_ZIP_FILES = 250
    const val MAX_ZIP_BYTES = 512L * 1024L * 1024L // 512 MB safety ceiling
    const val MAX_TEXT_PREVIEW_BYTES = 256L * 1024L // 256 KB
    const val MAX_CLIPBOARD_HISTORY = 20

    fun sanitizeName(raw: String, fallback: String = "item"): String {
        val leaf = File(raw.replace('\\', '/')).name
            .replace(Regex("[\\u0000-\\u001F<>:\"/\\\\|?*]"), "_")
            .trim()
        return when {
            leaf.isBlank() || leaf == "." || leaf == ".." -> fallback
            else -> leaf.take(180)
        }
    }

    fun previewKindOf(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            ext in imageExts -> "image"
            ext in videoExts -> "video"
            ext in audioExts -> "audio"
            ext in textExts -> "text"
            ext == "pdf" -> "pdf"
            else -> "file"
        }
    }

    fun mimeTypeOf(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext.isNotEmpty()) {
            val androidMime = runCatching {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            }.getOrNull()
            if (!androidMime.isNullOrBlank()) return androidMime
        }
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "ogg", "oga", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            "json" -> "application/json; charset=utf-8"
            "txt", "md", "log", "csv", "kt", "java", "py", "js", "ts", "xml", "yml", "yaml", "ini", "sh" ->
                "text/plain; charset=utf-8"
            else -> "application/octet-stream"
        }
    }

    fun isMutationAllowed(readOnly: Boolean): Boolean = !readOnly

    fun computeIdleRemainingSeconds(
        lastActivityMs: Long,
        nowMs: Long,
        timeoutMinutes: Int
    ): Int {
        if (timeoutMinutes <= 0 || lastActivityMs <= 0L) return 0
        val timeoutMs = timeoutMinutes * 60_000L
        val elapsed = (nowMs - lastActivityMs).coerceAtLeast(0L)
        return ((timeoutMs - elapsed).coerceAtLeast(0L) / 1000L).toInt()
    }

    fun isIdleExpired(
        lastActivityMs: Long,
        nowMs: Long,
        timeoutMinutes: Int
    ): Boolean {
        if (timeoutMinutes <= 0 || lastActivityMs <= 0L) return false
        return (nowMs - lastActivityMs) >= timeoutMinutes * 60_000L
    }

    fun resolveRootDirectory(
        context: Context,
        preset: PcLinkRootPreset,
        customPath: String
    ): Pair<File, String> {
        val extRoot = Environment.getExternalStorageDirectory()
            ?.takeIf { it.exists() && it.canRead() }
        val fallback = context.getExternalFilesDir(null) ?: context.filesDir
        return when (preset) {
            PcLinkRootPreset.INTERNAL_STORAGE -> (extRoot ?: fallback) to "Internal Storage"
            PcLinkRootPreset.DOWNLOADS -> {
                val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    ?.takeIf { it.exists() && it.canRead() }
                    ?: extRoot?.let { File(it, "Download").takeIf { d -> d.exists() && d.canRead() } }
                (dl ?: extRoot ?: fallback) to "Downloads"
            }
            PcLinkRootPreset.DCIM -> {
                val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
                    ?.takeIf { it.exists() && it.canRead() }
                    ?: extRoot?.let { File(it, "DCIM").takeIf { d -> d.exists() && d.canRead() } }
                (dcim ?: extRoot ?: fallback) to "Camera & DCIM"
            }
            PcLinkRootPreset.DOCUMENTS -> {
                val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                    ?.takeIf { it.exists() && it.canRead() }
                    ?: extRoot?.let { File(it, "Documents").takeIf { d -> d.exists() && d.canRead() } }
                (docs ?: extRoot ?: fallback) to "Documents"
            }
            PcLinkRootPreset.CUSTOM -> {
                val custom = customPath.takeIf { it.isNotBlank() }?.let { File(it) }
                    ?.takeIf { it.exists() && it.isDirectory && it.canRead() }
                if (custom != null) custom to custom.name.ifBlank { "Custom Folder" }
                else (extRoot ?: fallback) to "Internal Storage"
            }
        }
    }

    fun parseHttpRange(rangeHeader: String?, fileLength: Long): LongRange? {
        if (rangeHeader.isNullOrBlank() || fileLength <= 0L) return null
        val match = Regex("^bytes=(\\d*)-(\\d*)$", RegexOption.IGNORE_CASE).matchEntire(rangeHeader.trim())
            ?: return null
        val startStr = match.groupValues[1]
        val endStr = match.groupValues[2]
        return when {
            startStr.isNotEmpty() && endStr.isNotEmpty() -> {
                val s = startStr.toLongOrNull() ?: return null
                val e = endStr.toLongOrNull()?.coerceAtMost(fileLength - 1L) ?: return null
                if (s > e || s >= fileLength) null else s..e
            }
            startStr.isNotEmpty() -> {
                val s = startStr.toLongOrNull() ?: return null
                if (s >= fileLength) null else s..(fileLength - 1L)
            }
            endStr.isNotEmpty() -> {
                val suffix = endStr.toLongOrNull() ?: return null
                if (suffix <= 0L) return null
                val s = (fileLength - suffix).coerceAtLeast(0L)
                s..(fileLength - 1L)
            }
            else -> null
        }
    }

    fun escapeJson(input: String): String = buildString(input.length + 8) {
        for (ch in input) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') {
                    append(String.format(Locale.US, "\\u%04x", ch.code))
                } else {
                    append(ch)
                }
            }
        }
    }

    fun escapeHtml(input: String): String = buildString(input.length) {
        for (ch in input) {
            when (ch) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    fun formatDurationShort(totalSeconds: Int): String {
        if (totalSeconds <= 0) return "0s"
        val m = totalSeconds / 60
        val s = totalSeconds % 60
        return when {
            m >= 60 -> "${m / 60}h ${m % 60}m"
            m > 0 -> "${m}m ${s.toString().padStart(2, '0')}s"
            else -> "${s}s"
        }
    }

    fun buildUsbReverseCommand(port: Int): String = "adb reverse tcp:$port tcp:$port"

    fun buildUsbLocalhostUrl(port: Int, pin4: String, requirePin: Boolean): String {
        val suffix = if (requirePin && pin4.isNotBlank()) "/?pin=$pin4" else ""
        return "http://localhost:$port$suffix"
    }
}
