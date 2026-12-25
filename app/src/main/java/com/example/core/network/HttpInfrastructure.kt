package com.example.core.network

import android.util.LruCache
import com.example.core.logging.LocalStructuredLogger
import com.example.core.perf.PerformanceMonitor
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.pow

/**
 * Bounded in-memory LRU cache with per-entry TTL for fast repeated local/metadata lookups.
 */
class InMemoryLruCache<K : Any, V : Any>(
    maxEntries: Int = 128,
    private val defaultTtlMs: Long = TimeUnit.MINUTES.toMillis(10),
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class Entry<V>(val value: V, val expiresAtMs: Long)

    private val cache = LruCache<K, Entry<V>>(maxEntries.coerceAtLeast(8))

    @Synchronized
    fun get(key: K): V? {
        val entry = cache.get(key) ?: return null
        if (clockMs() > entry.expiresAtMs) {
            cache.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V, ttlMs: Long = defaultTtlMs) {
        cache.put(key, Entry(value, clockMs() + ttlMs.coerceAtLeast(500L)))
    }

    @Synchronized
    fun remove(key: K) {
        cache.remove(key)
    }

    @Synchronized
    fun clear() {
        cache.evictAll()
    }

    @Synchronized
    fun size(): Int = cache.size()
}

/**
 * Client-side per-source circuit breaker with failure threshold, open cooldown, and exponential backoff.
 */
class SourceCircuitBreaker(
    private val failureThreshold: Int = 3,
    private val openCooldownMs: Long = 45_000L,
    private val baseCooldownMs: Long? = null,
    private val maxCooldownMs: Long = 5 * 60_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val initialCooldownMs: Long
        get() = baseCooldownMs ?: openCooldownMs

    enum class State { CLOSED, OPEN, HALF_OPEN }

    data class SourceStatus(
        val sourceId: String,
        val state: State,
        val consecutiveFailures: Int,
        val openUntilMs: Long,
        val lastError: String?
    )

    private data class MutableRecord(
        var failures: Int = 0,
        var openUntilMs: Long = 0L,
        var lastError: String? = null
    )

    private val records = ConcurrentHashMap<String, MutableRecord>()

    fun allowRequest(sourceId: String): Boolean {
        val rec = records[sourceId] ?: return true
        val now = clockMs()
        return rec.openUntilMs <= now
    }

    fun isOpen(sourceId: String): Boolean = !allowRequest(sourceId)

    fun remainingCooldownMs(sourceId: String): Long {
        val rec = records[sourceId] ?: return 0L
        return (rec.openUntilMs - clockMs()).coerceAtLeast(0L)
    }

    fun remainingCooldownSec(sourceId: String): Long =
        ((remainingCooldownMs(sourceId) + 999L) / 1000L).coerceAtLeast(0L)

    fun recordSuccess(sourceId: String) {
        records.remove(sourceId)
    }

    fun recordFailure(sourceId: String, reason: String? = null) {
        val rec = records.getOrPut(sourceId) { MutableRecord() }
        synchronized(rec) {
            rec.failures += 1
            rec.lastError = reason
            if (rec.failures >= failureThreshold) {
                val backoffMultiplier = 2.0.pow((rec.failures - failureThreshold).coerceAtMost(3)).toLong()
                val cooldown = min(initialCooldownMs * backoffMultiplier, maxCooldownMs)
                rec.openUntilMs = clockMs() + cooldown
            }
        }
    }

    fun getStatus(sourceId: String): SourceStatus {
        val rec = records[sourceId] ?: return SourceStatus(sourceId, State.CLOSED, 0, 0L, null)
        val now = clockMs()
        val state = when {
            rec.openUntilMs > now -> State.OPEN
            rec.failures >= failureThreshold -> State.HALF_OPEN
            else -> State.CLOSED
        }
        return SourceStatus(sourceId, state, rec.failures, rec.openUntilMs, rec.lastError)
    }

    fun computeRetryDelayMs(attempt: Int, baseDelayMs: Long = 750L, maxDelayMs: Long = 12_000L): Long {
        val exp = baseDelayMs * (1L shl attempt.coerceIn(0, 5))
        return min(exp, maxDelayMs)
    }

    fun formatUnavailableMessage(sourceLabel: String, sourceId: String): String {
        val remainingSec = ((remainingCooldownMs(sourceId) + 999L) / 1000L).coerceAtLeast(1L)
        return "$sourceLabel temporarily unavailable. Auto-retry in ${remainingSec}s."
    }

    fun reset(sourceId: String) {
        records.remove(sourceId)
    }
}

/**
 * Prevents duplicate downloads, installs, transfers, or background jobs from repeated taps.
 */
object ActionIdempotencyGuard {
    private val activeKeys = ConcurrentHashMap<String, Long>()

    fun tryAcquire(
        key: String,
        minWindowMs: Long = 2_000L,
        cooldownMs: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val effectiveWindowMs = cooldownMs ?: minWindowMs
        val clean = key.trim()
        if (clean.isEmpty()) return true
        val prev = activeKeys[clean]
        if (prev != null && nowMs - prev < effectiveWindowMs) {
            return false
        }
        activeKeys[clean] = nowMs
        if (activeKeys.size > 256) {
            val cutoff = nowMs - 60_000L
            activeKeys.entries.removeIf { it.value < cutoff }
        }
        return true
    }

    fun release(key: String) {
        activeKeys.remove(key.trim())
    }

    fun clearAll() {
        activeKeys.clear()
    }
}

/**
 * Local-only OkHttp tracing & latency interceptor.
 * Logs compact sanitized records `(reqId, method, host + path, durationMs, status)` locally.
 */
class LocalTracingInterceptor : Interceptor {
    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val reqId = UUID.randomUUID().toString().substring(0, 8)
        val tracedReq = req.newBuilder()
            .header("X-Local-Request-Id", reqId)
            .build()
        val target = "${req.url.host}${req.url.encodedPath}"
        val startNs = System.nanoTime()
        return try {
            val resp = chain.proceed(tracedReq)
            val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            PerformanceMonitor.recordHttpLatency(durationMs)
            val status = resp.code
            val msg = "${req.method} $target -> $status (${durationMs}ms)"
            if (status >= 500) {
                LocalStructuredLogger.e("HTTP", msg, requestId = reqId)
            } else if (status >= 400) {
                LocalStructuredLogger.w("HTTP", msg, requestId = reqId)
            } else {
                LocalStructuredLogger.d("HTTP", msg, requestId = reqId)
            }
            resp
        } catch (io: IOException) {
            val durationMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
            PerformanceMonitor.recordHttpLatency(durationMs)
            LocalStructuredLogger.w(
                "HTTP",
                "${req.method} $target -> FAILED (${durationMs}ms): ${io.javaClass.simpleName}",
                requestId = reqId
            )
            throw io
        }
    }
}
