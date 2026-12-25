package com.example.core.security

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPOutputStream

enum class WebAccessRole(val label: String) {
    READ_ONLY("Read-Only"),
    READ_WRITE("Read & Write")
}

data class WebSessionRecord(
    val token: String,
    val role: WebAccessRole,
    val clientIp: String,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

/**
 * Disk-backed CSPRNG session store for built-in local HTTP servers (PC Link, Web Receive).
 * Persists active sessions so server/app restarts don't drop authenticated browser tabs.
 */
object WebSessionManager {
    private const val TOKEN_BYTES = 32
    private const val DEFAULT_TTL_MS = 60L * 60L * 1000L // 1 hour

    private val rng = SecureRandom()
    private val sessions = ConcurrentHashMap<String, WebSessionRecord>()

    @Volatile
    private var persistenceFile: File? = null

    fun init(context: Context) {
        val file = File(context.applicationContext.filesDir, "web_sessions.json")
        if (persistenceFile?.absolutePath == file.absolutePath && sessions.isNotEmpty()) return
        persistenceFile = file
        loadFromDisk(file)
    }

    @Synchronized
    fun createSession(
        role: WebAccessRole,
        clientIp: String,
        ttlMs: Long = DEFAULT_TTL_MS,
        nowMs: Long = System.currentTimeMillis()
    ): WebSessionRecord {
        pruneExpired(nowMs)
        val raw = ByteArray(TOKEN_BYTES)
        rng.nextBytes(raw)
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
        val record = WebSessionRecord(
            token = token,
            role = role,
            clientIp = clientIp,
            createdAtMs = nowMs,
            expiresAtMs = nowMs + ttlMs
        )
        sessions[token] = record
        persistToDisk()
        return record
    }

    fun validate(token: String?, nowMs: Long = System.currentTimeMillis()): WebSessionRecord? {
        val clean = token?.trim()?.takeIf { it.length >= 16 } ?: return null
        val rec = sessions[clean] ?: return null
        if (nowMs > rec.expiresAtMs) {
            sessions.remove(clean)
            persistToDisk()
            return null
        }
        return rec
    }

    @Synchronized
    fun revoke(token: String?) {
        val clean = token?.trim() ?: return
        if (sessions.remove(clean) != null) {
            persistToDisk()
        }
    }

    @Synchronized
    fun revokeAll() {
        sessions.clear()
        persistToDisk()
    }

    @Synchronized
    fun pruneExpired(nowMs: Long = System.currentTimeMillis()) {
        val removed = sessions.entries.removeIf { it.value.expiresAtMs <= nowMs }
        if (removed) persistToDisk()
    }

    fun buildSessionCookieHeader(
        cookieName: String,
        token: String,
        maxAgeSeconds: Long = DEFAULT_TTL_MS / 1000L
    ): String = "$cookieName=$token; Path=/; Max-Age=$maxAgeSeconds; HttpOnly; SameSite=Lax"

    fun buildClearCookieHeader(cookieName: String): String =
        "$cookieName=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax"

    private fun loadFromDisk(file: File) {
        if (!file.exists()) return
        runCatching {
            val arr = JSONArray(file.readText())
            val now = System.currentTimeMillis()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val expires = obj.optLong("expiresAtMs", 0L)
                if (expires <= now) continue
                val token = obj.optString("token", "")
                val role = runCatching { WebAccessRole.valueOf(obj.optString("role", "READ_WRITE")) }
                    .getOrDefault(WebAccessRole.READ_WRITE)
                if (token.length >= 16) {
                    sessions[token] = WebSessionRecord(
                        token = token,
                        role = role,
                        clientIp = obj.optString("clientIp", "local"),
                        createdAtMs = obj.optLong("createdAtMs", now),
                        expiresAtMs = expires
                    )
                }
            }
        }
    }

    private fun persistToDisk() {
        val file = persistenceFile ?: return
        runCatching {
            val arr = JSONArray()
            sessions.values.forEach { rec ->
                arr.put(
                    JSONObject().apply {
                        put("token", rec.token)
                        put("role", rec.role.name)
                        put("clientIp", rec.clientIp)
                        put("createdAtMs", rec.createdAtMs)
                        put("expiresAtMs", rec.expiresAtMs)
                    }
                )
            }
            file.writeText(arr.toString())
        }
    }
}

/**
 * Sliding-window per-IP rate limiter + brute-force PIN lockout guard for local servers.
 */
class WebServerRateLimiter(
    private val maxRequestsPerMinute: Int = 180,
    private val maxFailedAuthAttempts: Int = 5,
    private val authLockoutMs: Long = 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    data class RateDecision(
        val allowed: Boolean,
        val retryAfterSeconds: Long = 0L,
        val reason: String = ""
    )

    private data class ClientBucket(
        val requestTimestamps: ArrayDeque<Long> = ArrayDeque(),
        var failedAuthCount: Int = 0,
        var lockedUntilMs: Long = 0L
    )

    private val buckets = ConcurrentHashMap<String, ClientBucket>()

    fun checkRequestAllowed(clientIp: String): RateDecision {
        val key = clientIp.ifBlank { "unknown" }
        val now = clockMs()
        val bucket = buckets.getOrPut(key) { ClientBucket() }
        synchronized(bucket) {
            if (bucket.lockedUntilMs > now) {
                val sec = ((bucket.lockedUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                return RateDecision(false, sec, "Too many failed PIN attempts. Retry after ${sec}s.")
            }
            val windowStart = now - 60_000L
            while (bucket.requestTimestamps.isNotEmpty() && bucket.requestTimestamps.first() < windowStart) {
                bucket.requestTimestamps.removeFirst()
            }
            if (bucket.requestTimestamps.size >= maxRequestsPerMinute) {
                val oldest = bucket.requestTimestamps.first()
                val sec = (((oldest + 60_000L) - now + 999L) / 1000L).coerceAtLeast(1L)
                return RateDecision(false, sec, "Rate limit exceeded. Retry after ${sec}s.")
            }
            bucket.requestTimestamps.addLast(now)
            return RateDecision(true)
        }
    }

    fun checkAuthAllowed(clientIp: String): RateDecision {
        val key = clientIp.ifBlank { "unknown" }
        val now = clockMs()
        val bucket = buckets[key] ?: return RateDecision(true)
        synchronized(bucket) {
            if (bucket.lockedUntilMs > now) {
                val sec = ((bucket.lockedUntilMs - now + 999L) / 1000L).coerceAtLeast(1L)
                return RateDecision(false, sec, "PIN temporarily locked for ${sec}s.")
            }
            return RateDecision(true)
        }
    }

    fun recordAuthResult(clientIp: String, success: Boolean) {
        val key = clientIp.ifBlank { "unknown" }
        val bucket = buckets.getOrPut(key) { ClientBucket() }
        val now = clockMs()
        synchronized(bucket) {
            if (success) {
                bucket.failedAuthCount = 0
                bucket.lockedUntilMs = 0L
            } else {
                bucket.failedAuthCount += 1
                if (bucket.failedAuthCount >= maxFailedAuthAttempts) {
                    bucket.lockedUntilMs = now + authLockoutMs
                    bucket.failedAuthCount = 0
                }
            }
        }
    }

    fun reset(clientIp: String? = null) {
        if (clientIp == null) buckets.clear() else buckets.remove(clientIp)
    }
}

/**
 * Canonical filesystem boundary confinement preventing path traversal (`../`, `%2e%2e`, NUL, symlinks).
 */
object SafePathResolver {
    fun sanitizeRelativeSegments(rawPath: String?): List<String>? {
        val raw = (rawPath ?: "").replace('\\', '/').trim()
        if (raw.contains('\u0000')) return null
        val lower = raw.lowercase()
        if (lower.contains("%2e%2e") || lower.contains("%00")) return null
        val clean = raw.trim('/')
        if (clean.isEmpty()) return emptyList()
        val parts = clean.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." || it.contains("..") }) return null
        return parts
    }

    fun resolveConfinedChildFile(rootDir: File, rawRelativePath: String?): File? {
        val segments = sanitizeRelativeSegments(rawRelativePath) ?: return null
        val rootCanonical = runCatching { rootDir.canonicalFile }.getOrNull() ?: return null
        var current = rootCanonical
        for (seg in segments) {
            if (seg.contains('\u0000') || seg.contains('/') || seg.contains('\\')) return null
            current = File(current, seg)
        }
        val targetCanonical = runCatching { current.canonicalFile }.getOrNull() ?: return null
        val rootPath = rootCanonical.path.trimEnd(File.separatorChar)
        val targetPath = targetCanonical.path
        val inside = targetPath == rootPath || targetPath.startsWith(rootPath + File.separatorChar)
        return if (inside) targetCanonical else null
    }

    fun sanitizeSingleFileName(rawName: String?, fallback: String = "file.bin"): String {
        val trimmed = (rawName ?: "")
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F<>:\"|?*]"), "_")
            .trim()
        if (trimmed.isBlank() || trimmed == "." || trimmed == "..") return fallback
        return trimmed.take(180)
    }
}

/**
 * Shared GZIP response helper for built-in HTTP servers.
 */
object GzipResponseHelper {
    fun acceptsGzip(acceptEncodingHeader: String?): Boolean =
        acceptEncodingHeader?.contains("gzip", ignoreCase = true) == true

    fun shouldCompressMime(mimeType: String, byteLength: Int): Boolean {
        if (byteLength < 512) return false
        val lower = mimeType.lowercase()
        return lower.startsWith("text/") ||
            lower.contains("json") ||
            lower.contains("javascript") ||
            lower.contains("svg") ||
            lower.contains("xml")
    }

    fun gzipBytes(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream(raw.size / 2 + 32)
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }
}
