package com.example.core.logging

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val label: String, val priority: Int) {
    DEBUG("DEBUG", 0),
    INFO("INFO", 1),
    WARN("WARN", 2),
    ERROR("ERROR", 3)
}

@Immutable
data class StructuredLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val requestId: String? = null
)

/**
 * Offline local structured logger:
 * - Bounded in-memory ring buffer (400 entries)
 * - Rotating JSONL log file under filesDir/logs/ (max 512 KB, keeps 1 rotated file)
 * - Automatic redaction of bearer tokens, auth headers, PINs, emails, phone numbers, and full IPs
 */
object LocalStructuredLogger {
    private const val MAX_MEMORY_ENTRIES = 400
    private const val MAX_FILE_BYTES = 512L * 1024L

    private val lock = Any()
    private val ringBuffer = ArrayDeque<StructuredLogEntry>(MAX_MEMORY_ENTRIES + 8)
    private var nextId = 1L
    private val requestSeq = AtomicLong(1L)

    @Volatile
    private var logDir: File? = null

    private val _logsFlow = MutableStateFlow<List<StructuredLogEntry>>(emptyList())
    val logsFlow: StateFlow<List<StructuredLogEntry>> = _logsFlow.asStateFlow()

    private val bearerRegex = Regex("""(?i)(Authorization:\s*Bearer\s+|Bearer\s+)[A-Za-z0-9._~+/=-]{8,}""")
    private val tokenParamRegex = Regex("""(?i)((?:^|[\s?&,;])(?:pin|token|key|password|secret|session|cookie|auth)=)[^&\s;]+""")
    private val headerPinRegex = Regex("""(?i)(X-DroidHub-Pin:\s*|Cookie:\s*|Set-Cookie:\s*)[^\r\n;]+""")
    private val ipv4Regex = Regex("""\b(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})\b""")
    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val phoneRegex = Regex("""(?<!\d)(\+?\d[\d\s-]{8,14}\d)(?!\d)""")

    fun init(context: Context) {
        val dir = File(context.applicationContext.filesDir, "logs")
        runCatching { if (!dir.exists()) dir.mkdirs() }
        synchronized(lock) {
            logDir = dir
            if (ringBuffer.isEmpty()) {
                loadTailFromDiskLocked(dir)
                _logsFlow.value = ringBuffer.toList().asReversed()
            }
        }
    }

    fun redactSensitiveText(raw: String): String {
        if (raw.isBlank()) return raw
        var out = raw
        out = bearerRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = tokenParamRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = headerPinRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = emailRegex.replace(out, "[email-redacted]")
        out = ipv4Regex.replace(out) { m ->
            val first = m.groupValues[1]
            val second = m.groupValues[2]
            if (first == "127" && second == "0") "127.0.0.x" else "$first.$second.x.x"
        }
        out = phoneRegex.replace(out, "[phone-redacted]")
        return out
    }

    fun d(tag: String, message: String, requestId: String? = null) =
        log(LogLevel.DEBUG, tag, message, requestId)

    fun i(tag: String, message: String, requestId: String? = null) =
        log(LogLevel.INFO, tag, message, requestId)

    fun w(tag: String, message: String, requestId: String? = null) =
        log(LogLevel.WARN, tag, message, requestId)

    fun e(tag: String, message: String, requestId: String? = null, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) {
            "$message (${throwable.javaClass.simpleName}: ${throwable.message ?: "error"})"
        } else {
            message
        }
        log(LogLevel.ERROR, tag, fullMsg, requestId)
    }

    fun nextRequestId(prefix: String = "req"): String = "$prefix-${requestSeq.getAndIncrement()}"

    fun record(level: LogLevel, tag: String, message: String, reqId: String? = null) =
        log(level, tag, message, reqId)

    fun log(level: LogLevel, tag: String, message: String, requestId: String? = null) {
        val cleanTag = tag.trim().ifBlank { "App" }.take(32)
        val redactedMessage = redactSensitiveText(message).take(600)
        val cleanReqId = requestId?.trim()?.takeIf { it.isNotEmpty() }?.take(24)
        val now = System.currentTimeMillis()
        val entry = synchronized(lock) {
            val e = StructuredLogEntry(
                id = nextId++,
                timestampMs = now,
                level = level,
                tag = cleanTag,
                message = redactedMessage,
                requestId = cleanReqId
            )
            if (ringBuffer.size >= MAX_MEMORY_ENTRIES) {
                ringBuffer.removeFirst()
            }
            ringBuffer.addLast(e)
            _logsFlow.value = ringBuffer.toList().asReversed()
            appendDiskLocked(e)
            e
        }
        val _unused = entry
    }

    fun snapshot(): List<StructuredLogEntry> = _logsFlow.value

    fun exportFormattedText(entries: List<StructuredLogEntry> = _logsFlow.value): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return buildString {
            appendLine("=== A2Z DroidHub Local Logs (${entries.size} entries) ===")
            entries.forEach { e ->
                val ts = fmt.format(Date(e.timestampMs))
                val req = e.requestId?.let { " [req:$it]" }.orEmpty()
                appendLine("$ts [${e.level.label}] [${e.tag}]$req ${e.message}")
            }
        }.trim()
    }

    fun clear() {
        synchronized(lock) {
            ringBuffer.clear()
            _logsFlow.value = emptyList()
            val dir = logDir
            if (dir != null) {
                runCatching { File(dir, "droidhub.jsonl").delete() }
                runCatching { File(dir, "droidhub.prev.jsonl").delete() }
            }
        }
    }

    private fun appendDiskLocked(entry: StructuredLogEntry) {
        val dir = logDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val activeFile = File(dir, "droidhub.jsonl")
            if (activeFile.exists() && activeFile.length() >= MAX_FILE_BYTES) {
                val backup = File(dir, "droidhub.prev.jsonl")
                if (backup.exists()) backup.delete()
                activeFile.renameTo(backup)
            }
            val obj = JSONObject().apply {
                put("id", entry.id)
                put("ts", entry.timestampMs)
                put("lvl", entry.level.name)
                put("tag", entry.tag)
                put("msg", entry.message)
                if (entry.requestId != null) put("reqId", entry.requestId)
            }
            activeFile.appendText(obj.toString() + "\n")
        }
    }

    private fun loadTailFromDiskLocked(dir: File) {
        val activeFile = File(dir, "droidhub.jsonl")
        if (!activeFile.exists()) return
        runCatching {
            val lines = activeFile.readLines().takeLast(MAX_MEMORY_ENTRIES)
            lines.forEach { line ->
                if (line.isBlank()) return@forEach
                runCatching {
                    val obj = JSONObject(line)
                    val level = runCatching { LogLevel.valueOf(obj.optString("lvl", "INFO")) }
                        .getOrDefault(LogLevel.INFO)
                    val entry = StructuredLogEntry(
                        id = nextId++,
                        timestampMs = obj.optLong("ts", System.currentTimeMillis()),
                        level = level,
                        tag = obj.optString("tag", "App"),
                        message = obj.optString("msg", ""),
                        requestId = obj.optString("reqId", "").ifBlank { null }
                    )
                    if (ringBuffer.size >= MAX_MEMORY_ENTRIES) ringBuffer.removeFirst()
                    ringBuffer.addLast(entry)
                }
            }
        }
    }
}
