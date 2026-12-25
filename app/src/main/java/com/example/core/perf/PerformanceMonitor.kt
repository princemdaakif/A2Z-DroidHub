package com.example.core.perf

import androidx.compose.runtime.Immutable
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@Immutable
data class PerformanceSnapshot(
    val coldStartMs: Long,
    val totalFrames: Int,
    val slowFrames: Int,
    val slowFramePercent: Float,
    val medianRequestLatencyMs: Long,
    val p95RequestLatencyMs: Long,
    val totalNetworkRequests: Int,
    val slowRoutes: List<RouteFrameStats>,
    val allRouteStats: List<RouteFrameStats>,
    val hasSlowScreenWarning: Boolean
) {
    fun toFormattedReport(): String = buildString {
        appendLine("=== A2Z DroidHub Local Performance Report ===")
        appendLine("Cold startup: ${if (coldStartMs > 0) "${coldStartMs}ms" else "Measuring"}")
        appendLine("Frames rendered: $totalFrames | Slow frames: $slowFrames (${String.format("%.1f", slowFramePercent)}%)")
        appendLine("HTTP latency: median ${medianRequestLatencyMs}ms | p95 ${p95RequestLatencyMs}ms ($totalNetworkRequests calls)")
        if (hasSlowScreenWarning) {
            appendLine("Warning: Slow screen or high latency detected.")
        }
        if (allRouteStats.isNotEmpty()) {
            appendLine("--- Routes ---")
            allRouteStats.forEach { st ->
                val pct = if (st.totalFrames > 0) (st.jankFrames * 100f / st.totalFrames) else 0f
                appendLine("${st.route}: ${st.jankFrames}/${st.totalFrames} slow (${String.format("%.1f", pct)}%, max ${st.maxFrameMs}ms)")
            }
        }
    }.trim()
}

/**
 * Local-only performance tracker (no cloud telemetry):
 * - Cold startup timing (App process start -> first rendered frame)
 * - Per-route JankStats slow frame percentage
 * - OkHttp request latency percentiles (median & p95)
 */
object PerformanceMonitor {
    private const val MAX_LATENCY_SAMPLES = 250

    private val appStartMs = AtomicLong(0L)
    private val firstFrameMs = AtomicLong(0L)
    private val latencyLock = Any()
    private val httpLatenciesMs = ArrayDeque<Long>(MAX_LATENCY_SAMPLES + 8)
    private val routeStatsMap = ConcurrentHashMap<String, RouteFrameStats>()

    fun markAppProcessStart(nowMs: Long = System.currentTimeMillis()) {
        appStartMs.compareAndSet(0L, nowMs)
    }

    fun markFirstFrameRendered(nowMs: Long = System.currentTimeMillis()) {
        if (appStartMs.get() == 0L) appStartMs.set(nowMs)
        firstFrameMs.compareAndSet(0L, nowMs)
    }

    fun coldStartDurationMs(): Long {
        val start = appStartMs.get()
        val first = firstFrameMs.get()
        if (start <= 0L || first <= 0L) return 0L
        return (first - start).coerceAtLeast(1L)
    }

    fun recordHttpLatency(durationMs: Long) {
        synchronized(latencyLock) {
            if (httpLatenciesMs.size >= MAX_LATENCY_SAMPLES) {
                httpLatenciesMs.removeFirst()
            }
            httpLatenciesMs.addLast(durationMs.coerceAtLeast(1L))
        }
    }

    fun updateRouteStats(stats: List<RouteFrameStats>) {
        stats.forEach { st ->
            routeStatsMap[st.route] = st
        }
    }

    fun snapshot(overrideRoutes: List<RouteFrameStats>? = null): PerformanceSnapshot {
        val routes = (overrideRoutes ?: routeStatsMap.values.toList())
            .sortedByDescending { it.jankFrames }
        val totalFrames = routes.sumOf { it.totalFrames }
        val slowFrames = routes.sumOf { it.jankFrames }
        val slowPct = if (totalFrames > 0) (slowFrames * 100f / totalFrames) else 0f

        val sortedLatencies = synchronized(latencyLock) { httpLatenciesMs.toList().sorted() }
        val medianMs = percentile(sortedLatencies, 0.50)
        val p95Ms = percentile(sortedLatencies, 0.95)
        val slowRoutes = routes.filter {
            it.totalFrames >= 10 && (it.jankFrames * 100f / it.totalFrames) > 10f
        }
        val slowWarning = slowPct > 10f || p95Ms > 1_200L || slowRoutes.isNotEmpty()

        return PerformanceSnapshot(
            coldStartMs = coldStartDurationMs(),
            totalFrames = totalFrames,
            slowFrames = slowFrames,
            slowFramePercent = slowPct,
            medianRequestLatencyMs = medianMs,
            p95RequestLatencyMs = p95Ms,
            totalNetworkRequests = sortedLatencies.size,
            slowRoutes = slowRoutes,
            allRouteStats = routes,
            hasSlowScreenWarning = slowWarning
        )
    }

    fun clearMetrics() {
        synchronized(latencyLock) {
            httpLatenciesMs.clear()
        }
        routeStatsMap.clear()
    }

    private fun percentile(sorted: List<Long>, p: Double): Long {
        if (sorted.isEmpty()) return 0L
        val idx = ((sorted.size - 1) * p).toInt().coerceIn(0, sorted.size - 1)
        return sorted[idx]
    }
}
