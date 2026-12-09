package com.example.feature.gaming

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.abs

enum class CrosshairStyle(val label: String) {
    DOT("Dot"),
    PLUS("Plus"),
    CIRCLE("Circle"),
    TACTICAL("Tactical")
}

@Immutable
data class GamingToolsState(
    // 13. Auto Game Mode Booster
    val gameModeEnabled: Boolean = false,
    val selectedGames: Set<String> = emptySet(),
    val gameDndEnabled: Boolean = true,
    val gameLockBrightness: Boolean = true,
    val gameBrightnessPct: Int = 85,
    val gameTrimRamPro: Boolean = true,
    val gameRestoreOnExit: Boolean = true,
    // 14. Per-Game Refresh Rate Locker (Pro/Shizuku)
    val refreshLockerEnabled: Boolean = false,
    val perGameRefreshHz: Map<String, Int> = emptyMap(),
    val defaultRevertHz: Int = 60,
    // 15. Live Ping & Network Monitor
    val pingMonitorEnabled: Boolean = false,
    val pingHost: String = "1.1.1.1",
    val pingFloatingBadge: Boolean = false,
    // 16. Thermal & Overheat Guard
    val thermalGuardEnabled: Boolean = false,
    val thermalThresholdC: Float = 42.0f,
    val thermalAutoDim: Boolean = true,
    val thermalAlertEnabled: Boolean = true,
    // 17. Floating Crosshair & AFK Touch Lock
    val crosshairEnabled: Boolean = false,
    val crosshairStyle: CrosshairStyle = CrosshairStyle.TACTICAL,
    val crosshairColorHex: String = "#22D3EE",
    val crosshairSizeDp: Int = 28,
    val crosshairOpacity: Float = 0.88f,
    val afkTouchLockActive: Boolean = false,
    // 18. In-Game Edge Quick Sidebar
    val edgeSidebarEnabled: Boolean = false,
    val edgeSidebarRight: Boolean = true,
    val sidebarShowFps: Boolean = true,
    val sidebarShowTemp: Boolean = true,
    val sidebarShowPing: Boolean = true
)

@Immutable
data class GamingLiveTelemetry(
    val activeGamePkg: String? = null,
    val pingMs: Int = -1,
    val packetLossPct: Int = 0,
    val jitterMs: Int = 0,
    val pingHistory: List<Int> = emptyList(),
    val batteryTempC: Float = 0f,
    val thermalWarningActive: Boolean = false,
    val sessionStartMs: Long = 0L,
    val lastActionNote: String = "Ready"
)

object GamingToolsPrefs {
    private const val PREF_NAME = "a2z_gaming_tools_v1"
    private const val KEY_JSON = "gaming_state_json"

    private val _state = MutableStateFlow(GamingToolsState())
    val state: StateFlow<GamingToolsState> = _state.asStateFlow()

    private val _telemetry = MutableStateFlow(GamingLiveTelemetry())
    val telemetry: StateFlow<GamingLiveTelemetry> = _telemetry.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context): GamingToolsState {
        if (!loaded) {
            synchronized(this) {
                if (!loaded) {
                    val raw = context.applicationContext
                        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .getString(KEY_JSON, null)
                    if (!raw.isNullOrBlank()) {
                        _state.value = decode(raw)
                    }
                    loaded = true
                }
            }
        }
        return _state.value
    }

    fun update(context: Context, transform: (GamingToolsState) -> GamingToolsState): GamingToolsState {
        ensureLoaded(context)
        val next = transform(_state.value)
        _state.value = next
        context.applicationContext
            .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_JSON, encode(next))
            .apply()
        syncService(context.applicationContext, next)
        return next
    }

    fun updateTelemetry(transform: (GamingLiveTelemetry) -> GamingLiveTelemetry) {
        _telemetry.value = transform(_telemetry.value)
    }

    fun needsOverlayOrWatcher(s: GamingToolsState): Boolean {
        return s.gameModeEnabled ||
            s.refreshLockerEnabled ||
            s.pingMonitorEnabled ||
            s.pingFloatingBadge ||
            s.thermalGuardEnabled ||
            s.crosshairEnabled ||
            s.afkTouchLockActive ||
            s.edgeSidebarEnabled
    }

    fun syncService(context: Context, s: GamingToolsState = ensureLoaded(context)) {
        if (needsOverlayOrWatcher(s)) {
            GamingOverlayService.start(context)
        } else {
            GamingOverlayService.stopIfIdle(context)
        }
    }

    private fun encode(s: GamingToolsState): String {
        val o = JSONObject()
        o.put("gameModeEnabled", s.gameModeEnabled)
        o.put("selectedGames", JSONArray(s.selectedGames.toList()))
        o.put("gameDndEnabled", s.gameDndEnabled)
        o.put("gameLockBrightness", s.gameLockBrightness)
        o.put("gameBrightnessPct", s.gameBrightnessPct)
        o.put("gameTrimRamPro", s.gameTrimRamPro)
        o.put("gameRestoreOnExit", s.gameRestoreOnExit)
        o.put("refreshLockerEnabled", s.refreshLockerEnabled)
        o.put("perGameRefreshHz", JSONObject().apply { s.perGameRefreshHz.forEach { (k, v) -> put(k, v) } })
        o.put("defaultRevertHz", s.defaultRevertHz)
        o.put("pingMonitorEnabled", s.pingMonitorEnabled)
        o.put("pingHost", s.pingHost)
        o.put("pingFloatingBadge", s.pingFloatingBadge)
        o.put("thermalGuardEnabled", s.thermalGuardEnabled)
        o.put("thermalThresholdC", s.thermalThresholdC.toDouble())
        o.put("thermalAutoDim", s.thermalAutoDim)
        o.put("thermalAlertEnabled", s.thermalAlertEnabled)
        o.put("crosshairEnabled", s.crosshairEnabled)
        o.put("crosshairStyle", s.crosshairStyle.name)
        o.put("crosshairColorHex", s.crosshairColorHex)
        o.put("crosshairSizeDp", s.crosshairSizeDp)
        o.put("crosshairOpacity", s.crosshairOpacity.toDouble())
        o.put("afkTouchLockActive", s.afkTouchLockActive)
        o.put("edgeSidebarEnabled", s.edgeSidebarEnabled)
        o.put("edgeSidebarRight", s.edgeSidebarRight)
        o.put("sidebarShowFps", s.sidebarShowFps)
        o.put("sidebarShowTemp", s.sidebarShowTemp)
        o.put("sidebarShowPing", s.sidebarShowPing)
        return o.toString()
    }

    private fun decode(raw: String): GamingToolsState = runCatching {
        val o = JSONObject(raw)
        val games = buildSet {
            val arr = o.optJSONArray("selectedGames")
            if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i))
        }
        val hzMap = buildMap {
            val obj = o.optJSONObject("perGameRefreshHz")
            if (obj != null) obj.keys().forEach { k -> put(k, obj.optInt(k, 120)) }
        }
        val style = runCatching {
            CrosshairStyle.valueOf(o.optString("crosshairStyle", CrosshairStyle.TACTICAL.name))
        }.getOrDefault(CrosshairStyle.TACTICAL)

        GamingToolsState(
            gameModeEnabled = o.optBoolean("gameModeEnabled", false),
            selectedGames = games,
            gameDndEnabled = o.optBoolean("gameDndEnabled", true),
            gameLockBrightness = o.optBoolean("gameLockBrightness", true),
            gameBrightnessPct = o.optInt("gameBrightnessPct", 85),
            gameTrimRamPro = o.optBoolean("gameTrimRamPro", true),
            gameRestoreOnExit = o.optBoolean("gameRestoreOnExit", true),
            refreshLockerEnabled = o.optBoolean("refreshLockerEnabled", false),
            perGameRefreshHz = hzMap,
            defaultRevertHz = o.optInt("defaultRevertHz", 60),
            pingMonitorEnabled = o.optBoolean("pingMonitorEnabled", false),
            pingHost = o.optString("pingHost", "1.1.1.1"),
            pingFloatingBadge = o.optBoolean("pingFloatingBadge", false),
            thermalGuardEnabled = o.optBoolean("thermalGuardEnabled", false),
            thermalThresholdC = o.optDouble("thermalThresholdC", 42.0).toFloat(),
            thermalAutoDim = o.optBoolean("thermalAutoDim", true),
            thermalAlertEnabled = o.optBoolean("thermalAlertEnabled", true),
            crosshairEnabled = o.optBoolean("crosshairEnabled", false),
            crosshairStyle = style,
            crosshairColorHex = o.optString("crosshairColorHex", "#22D3EE"),
            crosshairSizeDp = o.optInt("crosshairSizeDp", 28),
            crosshairOpacity = o.optDouble("crosshairOpacity", 0.88).toFloat(),
            afkTouchLockActive = false,
            edgeSidebarEnabled = o.optBoolean("edgeSidebarEnabled", false),
            edgeSidebarRight = o.optBoolean("edgeSidebarRight", true),
            sidebarShowFps = o.optBoolean("sidebarShowFps", true),
            sidebarShowTemp = o.optBoolean("sidebarShowTemp", true),
            sidebarShowPing = o.optBoolean("sidebarShowPing", true)
        )
    }.getOrDefault(GamingToolsState())
}

object GamingToolsActions {

    suspend fun measureTcpPingMs(host: String, timeoutMs: Int = 1200): Int = withContext(Dispatchers.IO) {
        val cleanHost = host.trim().ifBlank { "1.1.1.1" }
        val ports = if (cleanHost == "1.1.1.1" || cleanHost == "8.8.8.8") intArrayOf(53, 443) else intArrayOf(443, 80)
        for (port in ports) {
            val startNs = System.nanoTime()
            val ok = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                }
                true
            }.getOrDefault(false)
            if (ok) {
                return@withContext ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
            }
        }
        -1
    }

    fun readBatteryTempC(context: Context): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return tenths / 10f
    }

    suspend fun applyRefreshRatePro(context: Context, hz: Int): String = withContext(Dispatchers.IO) {
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext "Shizuku inactive — activate Shizuku in Pro Hub to lock system refresh rate to ${hz}Hz."
        }
        val f = "${hz.coerceIn(60, 165)}.0"
        val cmd = "settings put system peak_refresh_rate $f && settings put system min_refresh_rate $f"
        val res = ShizukuManager.runLoggedShellCommand(context, "Per-Game Refresh Locker", cmd, verified = true)
        val msg = if (res.isSuccess) "Display refresh locked to ${hz}Hz" else "Device ROM rejected ${hz}Hz override"
        GamingToolsPrefs.updateTelemetry { it.copy(lastActionNote = msg) }
        msg
    }

    suspend fun boostGameSessionNow(context: Context): String = withContext(Dispatchers.IO) {
        val cfg = GamingToolsPrefs.ensureLoaded(context)
        val notes = mutableListOf<String>()

        if (cfg.gameDndEnabled) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm?.isNotificationPolicyAccessGranted == true) {
                runCatching {
                    nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
                    notes += "DND ON"
                }
            }
        }
        if (cfg.gameLockBrightness && Settings.System.canWrite(context)) {
            runCatching {
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                val b = ((cfg.gameBrightnessPct.coerceIn(10, 100) / 100f) * 255f).toInt().coerceIn(20, 255)
                Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, b)
                notes += "Brightness ${cfg.gameBrightnessPct}%"
            }
        }
        if (cfg.gameTrimRamPro && ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
            val res = ShizukuManager.runLoggedShellCommand(context, "Game Mode Booster", "am kill-all")
            if (res.isSuccess) notes += "Background apps trimmed (Pro)"
        } else {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                notes += "Free RAM ${mi.availMem / (1024 * 1024)} MB"
            }
        }
        val summary = notes.ifEmpty { listOf("Game Boost ready") }.joinToString(" • ")
        GamingToolsPrefs.updateTelemetry {
            it.copy(
                sessionStartMs = if (it.sessionStartMs == 0L) System.currentTimeMillis() else it.sessionStartMs,
                lastActionNote = summary
            )
        }
        summary
    }

    suspend fun trimRamQuick(context: Context): String = withContext(Dispatchers.IO) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val before = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }.availMem
        if (ShizukuManager.refreshStatus(context) == ShizukuStatus.READY) {
            ShizukuManager.runLoggedShellCommand(context, "Gaming Edge RAM Trim", "am kill-all")
        }
        System.gc()
        val after = ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }.availMem
        val deltaMb = ((after - before) / (1024 * 1024)).coerceAtLeast(0L)
        val availMb = after / (1024 * 1024)
        val msg = if (deltaMb > 0) "Freed +$deltaMb MB (${availMb} MB free)" else "${availMb} MB RAM free"
        GamingToolsPrefs.updateTelemetry { it.copy(lastActionNote = msg) }
        msg
    }

    fun computeJitter(history: List<Int>): Int {
        val valid = history.filter { it > 0 }
        if (valid.size < 2) return 0
        var sum = 0
        for (i in 1 until valid.size) sum += abs(valid[i] - valid[i - 1])
        return sum / (valid.size - 1)
    }
}
