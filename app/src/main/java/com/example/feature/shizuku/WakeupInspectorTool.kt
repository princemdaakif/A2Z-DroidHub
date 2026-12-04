package com.example.feature.shizuku

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class AppWakeupStat(
    val packageName: String,
    val appLabel: String,
    val alarms: Int,
    val wakeups: Int,
    val wakelockMinutes: Long,
    val protectionReason: String? = null
)

data class WakeupReport(
    val items: List<AppWakeupStat>,
    val limitedStatsNote: String?,
    val statusNote: String? = null
)

object WakeupInspectorEngine {
    private const val TOOL_NAME = "Wakeup Inspector"
    private const val PREFS = "wakeup_inspector_weekly"
    private const val KEY_HISTORY = "snapshots_json"

    suspend fun collectReport(context: Context): WakeupReport = withContext(Dispatchers.IO) {
        if (ShizukuManager.refreshStatus(context) != ShizukuStatus.READY) {
            return@withContext WakeupReport(
                items = emptyList(),
                limitedStatsNote = null,
                statusNote = "Authorize Shizuku to read alarm and wakelock system reports."
            )
        }

        val pm = context.packageManager
        val protected = ProtectedAppsGuard.getProtectedPackages(context)

        val alarmRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "dumpsys alarm", timeoutSec = 25L, verified = true)
        val powerRes = ShizukuManager.runLoggedShellCommand(context, TOOL_NAME, "dumpsys power", timeoutSec = 20L, verified = true)

        if (!alarmRes.isSuccess && !powerRes.isSuccess) {
            return@withContext WakeupReport(
                items = emptyList(),
                limitedStatsNote = null,
                statusNote = formatNotSupportedReason(alarmRes.stderr.ifBlank { powerRes.stderr })
            )
        }

        val alarmsByPkg = mutableMapOf<String, Int>()
        val wakeupsByPkg = mutableMapOf<String, Int>()
        val wakelockMinByPkg = mutableMapOf<String, Long>()

        // Parse Alarm Stats section from `dumpsys alarm`
        // Patterns include: "u0a123:com.pkg +12ms running, 18 wakeups:" and "- 123 alarms: act=..."
        var currentAlarmPkg: String? = null
        alarmRes.stdout.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            val headerMatch = Regex("""(?:u\d+a\d+|system|\d+):([a-zA-Z0-9._]+)\s.*?(?:(\d+)\s+wakeups)?""").find(line)
            if (headerMatch != null) {
                val pkg = headerMatch.groupValues[1]
                currentAlarmPkg = pkg
                val wakeups = headerMatch.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
                if (wakeups > 0) {
                    wakeupsByPkg[pkg] = (wakeupsByPkg[pkg] ?: 0) + wakeups
                }
            } else if (currentAlarmPkg != null && line.contains("alarms", ignoreCase = true)) {
                val cnt = Regex("""(\d+)\s+alarms""").find(line)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
                alarmsByPkg[currentAlarmPkg!!] = (alarmsByPkg[currentAlarmPkg!!] ?: 0) + cnt
            } else if (line.startsWith("RTC_WAKEUP") || line.startsWith("ELAPSED_WAKEUP")) {
                val pkgMatch = Regex("""([a-zA-Z0-9_]+\.[a-zA-Z0-9._]+)""").find(line)?.groupValues?.getOrNull(1)
                if (pkgMatch != null) {
                    wakeupsByPkg[pkgMatch] = (wakeupsByPkg[pkgMatch] ?: 0) + 1
                    alarmsByPkg[pkgMatch] = (alarmsByPkg[pkgMatch] ?: 0) + 1
                }
            }
        }

        // Parse active/recent Wake Locks from `dumpsys power`
        powerRes.stdout.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.contains("WAKE_LOCK") || line.contains("PARTIAL_WAKE_LOCK")) {
                val pkg = Regex("""packageName=([a-zA-Z0-9._]+)""").find(line)?.groupValues?.getOrNull(1)
                    ?: Regex("""\b([a-zA-Z0-9_]+\.[a-zA-Z0-9._]+)\b""").find(line)?.groupValues?.getOrNull(1)
                if (!pkg.isNullOrBlank()) {
                    val mins = Regex("""ACQ=-?(?:(\d+)h)?(?:(\d+)m)?""").find(line)?.let { m ->
                        val h = m.groupValues[1].toLongOrNull() ?: 0L
                        val min = m.groupValues[2].toLongOrNull() ?: 0L
                        (h * 60L + min).coerceAtLeast(1L)
                    } ?: 1L
                    wakelockMinByPkg[pkg] = (wakelockMinByPkg[pkg] ?: 0L) + mins
                }
            }
        }

        val allPkgs = (alarmsByPkg.keys + wakeupsByPkg.keys + wakelockMinByPkg.keys).distinct()
        val stats = allPkgs.map { pkg ->
            val label = runCatching {
                val ai = pm.getApplicationInfo(pkg, 0)
                pm.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)
            AppWakeupStat(
                packageName = pkg,
                appLabel = label,
                alarms = alarmsByPkg[pkg] ?: 0,
                wakeups = wakeupsByPkg[pkg] ?: 0,
                wakelockMinutes = wakelockMinByPkg[pkg] ?: 0L,
                protectionReason = protected[pkg]
            )
        }.sortedByDescending { it.wakeups * 10 + it.alarms * 2 + it.wakelockMinutes.toInt() }

        saveWeeklySnapshot(context, stats)

        val limitedNote = when {
            stats.isEmpty() -> "This phone's ROM returned empty or restricted alarm/wakelock stats."
            wakeupsByPkg.isEmpty() -> "Your phone exposed scheduled alarms and active wakelocks, while historical per-app wakeup counts are restricted by Android/OEM."
            else -> null
        }
        WakeupReport(items = stats, limitedStatsNote = limitedNote)
    }

    private fun saveWeeklySnapshot(context: Context, items: List<AppWakeupStat>) {
        if (items.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_HISTORY, "[]")) }.getOrDefault(JSONArray())
        val now = System.currentTimeMillis()
        val sevenDaysAgo = now - 7L * 24 * 60 * 60 * 1000
        val kept = JSONArray()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optLong("ts", 0L) >= sevenDaysAgo) kept.put(obj)
        }
        val itemsArr = JSONArray()
        items.take(25).forEach { s ->
            itemsArr.put(
                JSONObject().apply {
                    put("pkg", s.packageName)
                    put("lbl", s.appLabel)
                    put("al", s.alarms)
                    put("wk", s.wakeups)
                    put("wl", s.wakelockMinutes)
                }
            )
        }
        kept.put(JSONObject().apply {
            put("ts", now)
            put("items", itemsArr)
        })
        prefs.edit().putString(KEY_HISTORY, kept.toString()).apply()
    }

    fun loadWeeklyAggregated(context: Context): List<AppWakeupStat> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = runCatching { JSONArray(prefs.getString(KEY_HISTORY, "[]")) }.getOrDefault(JSONArray())
        val protected = ProtectedAppsGuard.getProtectedPackages(context)
        val map = linkedMapOf<String, AppWakeupStat>()
        for (i in 0 until arr.length()) {
            val snap = arr.optJSONObject(i) ?: continue
            val items = snap.optJSONArray("items") ?: continue
            for (j in 0 until items.length()) {
                val obj = items.optJSONObject(j) ?: continue
                val pkg = obj.optString("pkg")
                if (pkg.isBlank()) continue
                val cur = map[pkg]
                map[pkg] = AppWakeupStat(
                    packageName = pkg,
                    appLabel = obj.optString("lbl", pkg),
                    alarms = (cur?.alarms ?: 0) + obj.optInt("al", 0),
                    wakeups = (cur?.wakeups ?: 0) + obj.optInt("wk", 0),
                    wakelockMinutes = (cur?.wakelockMinutes ?: 0L) + obj.optLong("wl", 0L),
                    protectionReason = protected[pkg]
                )
            }
        }
        return map.values.sortedByDescending { it.wakeups * 10 + it.alarms * 2 + it.wakelockMinutes.toInt() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WakeupInspectorToolScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shizukuStatus by remember { mutableStateOf(ShizukuManager.refreshStatus(context)) }
    var periodIndex by remember { mutableStateOf(0) } // 0 = Recent, 1 = Weekly report
    var report by remember { mutableStateOf<WakeupReport?>(null) }
    var weeklyItems by remember { mutableStateOf<List<AppWakeupStat>>(emptyList()) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    fun load() {
        scope.launch {
            busy = true
            report = WakeupInspectorEngine.collectReport(context)
            weeklyItems = withContext(Dispatchers.IO) { WakeupInspectorEngine.loadWeeklyAggregated(context) }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        shizukuStatus = ShizukuManager.refreshStatus(context)
        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
            ShizukuManager.requestPermission()
        }
        load()
    }

    val shownItems = if (periodIndex == 0) report?.items.orEmpty() else weeklyItems

    Column(modifier = modifier.fillMaxSize().testTag("wakeup_inspector_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Wakeup Inspector", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text("Top alarms, wakeups & wakelock holders draining idle battery", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { load() }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh")
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (shizukuStatus != ShizukuStatus.READY) {
                item {
                    DsCard {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning)
                            Text("Authorize Shizuku to read alarm and power stats.", style = DsType.bodySmall, modifier = Modifier.weight(1f))
                            OutlinedButton(onClick = {
                                ShizukuManager.requestPermission()
                                shizukuStatus = ShizukuManager.refreshStatus(context)
                            }) { Text("Authorize") }
                        }
                    }
                }
            }

            item {
                DsCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Why this matters", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Every wakeup alarm and partial wakelock wakes the CPU while your screen is off. Restricting noisy apps saves overnight battery drain without uninstalling them.",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = periodIndex == 0, onClick = { periodIndex = 0 }, label = { Text("Last report") })
                    FilterChip(selected = periodIndex == 1, onClick = { periodIndex = 1 }, label = { Text("Weekly report") })
                }
            }

            report?.limitedStatsNote?.let { note ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(note, style = DsType.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            actionFeedback?.let { msg ->
                item {
                    Surface(
                        color = if (msg.startsWith("Not supported", true) || msg.contains("Protected", true))
                            MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(msg, style = DsType.bodySmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (shownItems.isNotEmpty()) {
                item {
                    DsSectionHeader("Top Impact Graph")
                    Spacer(Modifier.height(6.dp))
                    WakeupBarGraphCard(shownItems.take(6))
                }
                item { DsSectionHeader("Apps by Wakeups & Alarms (${shownItems.size})") }
                items(shownItems.take(40), key = { it.packageName }) { item ->
                    val isProt = item.protectionReason != null
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.appLabel, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(item.packageName, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "Wakeups: ${item.wakeups} • Alarms: ${item.alarms} • Wakelock: ${item.wakelockMinutes}m",
                                        style = DsType.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (isProt) {
                                    Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning)
                                } else {
                                    Icon(Icons.Rounded.Alarm, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!isProt) {
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                val (_, msg) = DozeStandbyEngine.setRunInBackground(context, item.packageName, false)
                                                actionFeedback = msg
                                                busy = false
                                            }
                                        }
                                    ) { Text("Restrict BG") }
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                val (_, msg) = DozeStandbyEngine.setAppStandbyBucketVerified(context, item.packageName, StandbyBucketLevel.RARE)
                                                actionFeedback = msg
                                                busy = false
                                            }
                                        }
                                    ) { Text("Set Rare") }
                                    OutlinedButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                val res = ShizukuManager.forceStopApp(context, item.packageName)
                                                actionFeedback = if (res.isSuccess) "Force-stopped ${item.appLabel}." else formatNotSupportedReason(res.stderr)
                                                busy = false
                                            }
                                        }
                                    ) { Text("Force Stop") }
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${item.packageName}"))
                                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    }
                                ) { Text("App Info") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WakeupBarGraphCard(topItems: List<AppWakeupStat>) {
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val maxScore = remember(topItems) {
        topItems.maxOfOrNull { (it.wakeups + it.alarms + it.wakelockMinutes.toInt()).coerceAtLeast(1) } ?: 1
    }
    DsCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            topItems.forEach { stat ->
                val score = (stat.wakeups + stat.alarms + stat.wakelockMinutes.toInt()).coerceAtLeast(1)
                val fraction = (score.toFloat() / maxScore.toFloat()).coerceIn(0.05f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stat.appLabel, style = DsType.labelSmall, modifier = Modifier.weight(1f))
                        Text("${stat.wakeups}w / ${stat.alarms}a / ${stat.wakelockMinutes}m", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset.Zero,
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset.Zero,
                            size = Size(size.width * fraction, size.height),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                }
            }
        }
    }
}
