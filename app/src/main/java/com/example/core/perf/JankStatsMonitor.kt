package com.example.core.perf

import android.app.Activity
import android.util.Log
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import com.example.BuildConfig
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class RouteFrameStats(
    val route: String,
    val totalFrames: Int,
    val jankFrames: Int,
    val maxFrameMs: Long
)

/**
 * Lightweight JankStats monitor that tags frames with the active Navigation Compose route.
 * Zero allocations on smooth frames; records per-route totals and logs severe jank in debug builds.
 */
class JankStatsMonitor {

    private val counters = ConcurrentHashMap<String, RouteCounter>()
    private var jankStats: JankStats? = null
    private var stateHolder: PerformanceMetricsState.Holder? = null
    @Volatile private var activeRoute: String = "dashboard"

    private class RouteCounter {
        val total = AtomicInteger(0)
        val jank = AtomicInteger(0)
        @Volatile var maxMs: Long = 0L
    }

    fun attach(activity: Activity) {
        if (jankStats != null) return
        val decorView = activity.window?.decorView ?: return
        stateHolder = PerformanceMetricsState.getHolderForHierarchy(decorView).also {
            it.state?.putState("route", activeRoute)
        }
        jankStats = JankStats.createAndTrack(activity.window) { frameData ->
            val route = frameData.states.firstOrNull { it.key == "route" }?.value ?: activeRoute
            val counter = counters.getOrPut(route) { RouteCounter() }
            counter.total.incrementAndGet()
            val durationMs = frameData.frameDurationUiNanos / 1_000_000L
            if (durationMs > counter.maxMs) {
                counter.maxMs = durationMs
            }
            if (frameData.isJank) {
                counter.jank.incrementAndGet()
                if (BuildConfig.DEBUG && durationMs >= 32L) {
                    Log.w("DroidHubJank", "Slow frame (${durationMs}ms) on route=$route")
                }
            }
            PerformanceMonitor.updateRouteStats(snapshot())
        }
    }

    fun setRoute(route: String) {
        val clean = route.ifBlank { "dashboard" }
        activeRoute = clean
        stateHolder?.state?.putState("route", clean)
    }

    fun setTrackingEnabled(enabled: Boolean) {
        jankStats?.isTrackingEnabled = enabled
    }

    fun snapshot(): List<RouteFrameStats> =
        counters.entries.map { (route, c) ->
            RouteFrameStats(
                route = route,
                totalFrames = c.total.get(),
                jankFrames = c.jank.get(),
                maxFrameMs = c.maxMs
            )
        }.sortedByDescending { it.jankFrames }

    fun detach() {
        jankStats?.isTrackingEnabled = false
        jankStats = null
        stateHolder = null
    }
}
