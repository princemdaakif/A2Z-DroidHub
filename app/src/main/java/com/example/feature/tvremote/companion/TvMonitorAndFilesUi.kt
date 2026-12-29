package com.example.feature.tvremote.companion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConnectedTv
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.feature.tvremote.TvPalette
import com.example.feature.tvremote.TvRemoteUiState
import com.example.ui.theme.PoppinsFontFamily
import java.util.Locale

@Composable
fun TvAdvancedMonitorTab(
    state: TvRemoteUiState,
    onSelectSubTab: (TvMonitorSubTab) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenShell: () -> Unit
) {
    val profile = state.activeProfile
    val snap = state.systemSnapshot
    val endpointLabel = if (!profile?.hostIp.isNullOrBlank()) {
        val port = if (profile?.useAdbTls == true && profile.adbTlsPort > 0) profile.adbTlsPort else (profile?.adbPort ?: 5555)
        "${profile?.hostIp}:$port"
    } else {
        "Not connected"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Card with TV name + IP:Port + Shell button
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvPalette.RoyalBlue.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ConnectedTv, contentDescription = null, tint = TvPalette.ElectricBlue, modifier = Modifier.size(26.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = profile?.name ?: "Smart TV",
                        color = TvPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = endpointLabel,
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                }
                Button(
                    onClick = onOpenShell,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.TextPrimary),
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("tv_monitor_shell_button")
                ) {
                    Icon(Icons.Rounded.Terminal, contentDescription = null, tint = TvPalette.Background, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Shell", color = TvPalette.Background, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        // Subtabs: This TV | CPU | Memory | Network
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TvMonitorSubTab.entries.forEach { tab ->
                val selected = state.monitorSubTab == tab
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("tv_monitor_subtab_${tab.name.lowercase()}")
                        .clickable { onSelectSubTab(tab) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) TvPalette.ElectricBlue else TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) TvPalette.ElectricBlue else Color.Transparent)
                    )
                }
            }
        }

        when (state.monitorSubTab) {
            TvMonitorSubTab.THIS_TV -> {
                MonitorSummarySpecsCard(snap = snap, onRefresh = onRefreshTelemetry)
                RunningAppsCard(
                    processes = snap.runningProcesses,
                    modeLabel = "memory",
                    totalMemKb = snap.memory.totalKb
                )
            }

            TvMonitorSubTab.CPU -> {
                MonitorCpuCard(snap = snap, history = state.cpuHistory)
                RunningAppsCard(
                    processes = snap.runningProcesses.sortedByDescending { it.cpuPercent },
                    modeLabel = "cpu",
                    totalMemKb = snap.memory.totalKb
                )
            }

            TvMonitorSubTab.MEMORY -> {
                MonitorMemoryCard(snap = snap, history = state.memHistory)
                RunningAppsCard(
                    processes = snap.runningProcesses.sortedByDescending { it.rssKb },
                    modeLabel = "memory",
                    totalMemKb = snap.memory.totalKb
                )
            }

            TvMonitorSubTab.NETWORK -> {
                MonitorNetworkCard(snap = snap, historyKbps = state.netHistoryKbps)
                RunningAppsCard(
                    processes = snap.runningProcesses,
                    modeLabel = "net",
                    totalMemKb = snap.memory.totalKb
                )
            }
        }
    }
}

@Composable
private fun MonitorSummarySpecsCard(
    snap: TvSystemSnapshot,
    onRefresh: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("TV Hardware & Live Health", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh telemetry", tint = TvPalette.ElectricBlue)
                }
            }
            SpecRow("Chipset / Board", snap.chipset.ifBlank { "Android TV SoC" })
            SpecRow("Manufacturer", snap.manufacturer.ifBlank { "Smart TV" })
            SpecRow("Android OS", snap.androidVersion.ifBlank { "Android TV" })
            SpecRow("Security Patch", snap.securityPatch.ifBlank { "N/A" })
            SpecRow("CPU Load", "${snap.cpu.totalPercent}% (${snap.cpu.coreCount.coerceAtLeast(1)} cores)")
            SpecRow("RAM Used", "${TvMonitorParser.formatKb(snap.memory.inUseKb)} / ${TvMonitorParser.formatKb(snap.memory.totalKb)} (${snap.memory.usedPercent}%)")
            SpecRow("Internal Storage", "${TvMonitorParser.formatBytes(snap.storage.freeBytes)} free of ${TvMonitorParser.formatBytes(snap.storage.totalBytes)}")
            SpecRow("Network Link", "${snap.network.activeInterface} • ↓ ${snap.network.rxKbps} KB/s  ↑ ${snap.network.txKbps} KB/s")
        }
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
        Text(value, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
    }
}

@Composable
private fun MonitorCpuCard(
    snap: TvSystemSnapshot,
    history: List<Float>
) {
    val cpu = snap.cpu
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("${cpu.totalPercent}%", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp)
                    Text(
                        text = listOfNotNull(
                            snap.chipset.takeIf { it.isNotBlank() },
                            "${cpu.coreCount.coerceAtLeast(1)} cores"
                        ).joinToString(" • "),
                        color = TvPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Apps  ${cpu.appsPercent}%", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                    Text("System  ${cpu.systemPercent}%", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                    Text("I/O Wait  ${cpu.ioWaitPercent}%", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                }
            }

            SparklineTelemetryChart(
                values = history,
                maxValue = 100f,
                strokeColor = TvPalette.ElectricBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("60 s ago", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
                Text("now", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
            }

            val cores = if (cpu.perCorePercent.isNotEmpty()) cpu.perCorePercent else listOf(0, 0, 0, 0)
            cores.chunked(2).forEachIndexed { rowIdx, pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    pair.forEachIndexed { colIdx, pct ->
                        val coreNum = rowIdx * 2 + colIdx + 1
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Core $coreNum", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                                Text("$pct%", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                            }
                            LinearProgressIndicator(
                                progress = { (pct / 100f).coerceIn(0f, 1f) },
                                color = TvPalette.ElectricBlue,
                                trackColor = TvPalette.SurfaceElevated,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (cpu.freqMhz > 0) {
                Text(
                    text = String.format(Locale.US, "%.2f GHz", cpu.freqMhz / 1000f),
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun MonitorMemoryCard(
    snap: TvSystemSnapshot,
    history: List<Float>
) {
    val mem = snap.memory
    val usedFrac = if (mem.totalKb > 0L) (mem.inUseKb.toFloat() / mem.totalKb.toFloat()).coerceIn(0f, 1f) else 0f
    val cachedFrac = if (mem.totalKb > 0L) (mem.cachedKb.toFloat() / mem.totalKb.toFloat()).coerceIn(0f, 1f - usedFrac) else 0f

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${mem.usedPercent}%", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp)
            Text(
                text = "${TvMonitorParser.formatKb(mem.inUseKb)} of ${TvMonitorParser.formatKb(mem.totalKb)}",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 12.sp
            )

            SparklineTelemetryChart(
                values = history,
                maxValue = 100f,
                strokeColor = TvPalette.VioletSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("60 s ago", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
                Text("now", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
            }

            // Segmented Memory Composition Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(TvPalette.SurfaceElevated)
            ) {
                if (usedFrac > 0.01f) {
                    Box(modifier = Modifier.weight(usedFrac).height(10.dp).background(TvPalette.ElectricBlue))
                }
                if (cachedFrac > 0.01f) {
                    Box(modifier = Modifier.weight(cachedFrac).height(10.dp).background(TvPalette.VioletSoft))
                }
                val rem = (1f - usedFrac - cachedFrac).coerceAtLeast(0.01f)
                Box(modifier = Modifier.weight(rem).height(10.dp).background(Color.Transparent))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MemoryLegendItem("In use", TvMonitorParser.formatKb(mem.inUseKb), TvPalette.ElectricBlue)
                MemoryLegendItem("Cached", TvMonitorParser.formatKb(mem.cachedKb), TvPalette.VioletSoft)
                MemoryLegendItem("Free", TvMonitorParser.formatKb(mem.freeKb), TvPalette.TextMuted)
            }

            if (mem.swapTotalKb > 0L) {
                Text(
                    text = "Swap ${TvMonitorParser.formatKb(mem.swapUsedKb)} of ${TvMonitorParser.formatKb(mem.swapTotalKb)}",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun MemoryLegendItem(label: String, valStr: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text("$label $valStr", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
    }
}

@Composable
private fun MonitorNetworkCard(
    snap: TvSystemSnapshot,
    historyKbps: List<Float>
) {
    val net = snap.network
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("↓ ${net.rxKbps} KB/s", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("↑ ${net.txKbps} KB/s", color = TvPalette.ElectricBlue, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
            Text(
                text = listOfNotNull(net.activeInterface, net.wifiSsid.takeIf { it.isNotBlank() }).joinToString(" • "),
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 12.sp
            )

            val peak = (historyKbps.maxOrNull() ?: 64f).coerceAtLeast(32f)
            SparklineTelemetryChart(
                values = historyKbps,
                maxValue = peak,
                strokeColor = TvPalette.Connected,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("60 s ago", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
                Text("now", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
            }

            Text(
                text = "Since boot ↓ ${TvMonitorParser.formatBytes(net.totalRxBytes)}  ↑ ${TvMonitorParser.formatBytes(net.totalTxBytes)}",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun SparklineTelemetryChart(
    values: List<Float>,
    maxValue: Float,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val pts = if (values.size >= 2) values else listOf(0f, values.firstOrNull() ?: 0f)
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = w / (pts.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        pts.forEachIndexed { idx, v ->
            val x = idx * stepX
            val frac = (v / safeMax).coerceIn(0f, 1f)
            val y = h - (frac * (h - 6f)) - 3f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(strokeColor.copy(alpha = 0.28f), strokeColor.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = linePath,
            color = strokeColor,
            style = Stroke(width = 4f, cap = StrokeCap.Round)
        )
        drawLine(
            color = TvPalette.Border,
            start = Offset(0f, h - 1f),
            end = Offset(w, h - 1f),
            strokeWidth = 1.5f
        )
    }
}

@Composable
private fun RunningAppsCard(
    processes: List<TvRunningProcessStat>,
    modeLabel: String,
    totalMemKb: Long
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "${processes.size} active app groups",
            color = TvPalette.ElectricBlue,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp
        )
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (processes.isEmpty()) {
                Text(
                    text = "Connecting telemetry stream...",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    processes.forEach { p ->
                        val rightText = when (modeLabel) {
                            "cpu" -> "${p.cpuPercent.toInt()}%"
                            "net" -> TvMonitorParser.formatKb(p.rssKb)
                            else -> TvMonitorParser.formatKb(p.rssKb)
                        }
                        val barFraction = when (modeLabel) {
                            "cpu" -> (p.cpuPercent / 100f).coerceIn(0.02f, 1f)
                            else -> if (totalMemKb > 0L) (p.rssKb.toFloat() / totalMemKb.toFloat()).coerceIn(0.02f, 1f) else 0.1f
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(TvPalette.SurfaceElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = p.name.take(1).uppercase(),
                                    color = TvPalette.ElectricBlue,
                                    fontFamily = PoppinsFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.name, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${p.processCount} process${if (p.processCount == 1) "" else "es"}", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(88.dp)) {
                                Text(rightText, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { barFraction },
                                    color = TvPalette.ElectricBlue,
                                    trackColor = TvPalette.SurfaceElevated,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvAdbShellDialog(
    state: TvRemoteUiState,
    onCommandChange: (String) -> Unit,
    onRunCommand: (String?) -> Unit,
    onClearOutput: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 600.dp)
                .testTag("tv_adb_shell_dialog")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, tint = TvPalette.ElectricBlue)
                        Text("TV ADB Shell", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Row {
                        IconButton(onClick = onClearOutput, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear shell output", tint = TvPalette.TextSecondary)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close shell", tint = TvPalette.TextSecondary)
                        }
                    }
                }

                // Quick Preset Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("getprop ro.product.model", "df -h /data", "ip addr show wlan0", "pm list packages -3", "dumpsys battery").forEach { preset ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, TvPalette.Border),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable { onRunCommand(preset) }
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                                Text(preset.substringBefore(" "), color = TvPalette.ElectricBlue, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Monospace Console Output Box
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF070910),
                    border = BorderStroke(1.dp, TvPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (state.shellOutputLines.isEmpty()) {
                            Text(
                                text = "$ Connected over Wi-Fi ADB. Enter any shell command or tap a preset above.",
                                color = TvPalette.TextMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        } else {
                            state.shellOutputLines.forEach { line ->
                                Text(
                                    text = line,
                                    color = if (line.startsWith("$ ")) TvPalette.ElectricBlue else TvPalette.TextPrimary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = state.shellCommandInput,
                        onValueChange = onCommandChange,
                        placeholder = { Text("getprop, wm size, ls /sdcard...", color = TvPalette.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TvPalette.TextPrimary,
                            unfocusedTextColor = TvPalette.TextPrimary,
                            focusedBorderColor = TvPalette.ElectricBlue,
                            unfocusedBorderColor = TvPalette.Border
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tv_shell_command_input")
                    )
                    IconButton(
                        onClick = { onRunCommand(null) },
                        enabled = !state.isRunningShellCmd,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(TvPalette.RoyalBlue)
                            .testTag("tv_shell_run_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Run command", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
fun TvFilesBrowserTab(
    state: TvRemoteUiState,
    onNavigateDir: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onRefreshDir: () -> Unit,
    onDeleteFile: (TvFileEntry) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onNavigateUp, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder", tint = TvPalette.ElectricBlue)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("TV Storage Browser", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                    Text(state.currentTvDir, color = TvPalette.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onRefreshDir, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh directory", tint = TvPalette.ElectricBlue)
                }
            }
        }

        // Quick Bookmarks
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "/sdcard" to "Home",
                "/sdcard/Download" to "Download",
                "/sdcard/Movies" to "Movies",
                "/sdcard/Pictures" to "Pictures"
            ).forEach { (dir, label) ->
                val selected = state.currentTvDir == dir
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) TvPalette.RoyalBlue.copy(alpha = 0.28f) else TvPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, if (selected) TvPalette.ElectricBlue else TvPalette.Border),
                    modifier = Modifier
                        .height(48.dp)
                        .clickable { onNavigateDir(dir) }
                ) {
                    Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(label, color = if (selected) TvPalette.ElectricBlue else TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        if (state.isLoadingTvFiles) {
            LinearProgressIndicator(color = TvPalette.ElectricBlue, trackColor = TvPalette.SurfaceElevated, modifier = Modifier.fillMaxWidth())
        }

        if (state.tvFiles.isEmpty() && !state.isLoadingTvFiles) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = TvPalette.Surface,
                border = BorderStroke(1.dp, TvPalette.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (state.isAdbConnected) "This folder is empty." else "Connect Wi-Fi ADB to browse TV files.",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            state.tvFiles.forEach { entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = TvPalette.Surface,
                    border = BorderStroke(1.dp, TvPalette.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (entry.isDirectory) onNavigateDir(entry.fullPath) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (entry.isDirectory) TvPalette.ElectricBlue else TvPalette.TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.name, color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = if (entry.isDirectory) "Folder" else "${TvMonitorParser.formatBytes(entry.sizeBytes)} • ${entry.modifiedLabel}".trimEnd(' ', '•'),
                                color = TvPalette.TextMuted,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.sp
                            )
                        }
                        if (!entry.isDirectory) {
                            IconButton(onClick = { onDeleteFile(entry) }, modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${entry.name}", tint = TvPalette.PowerRed)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvTweaksTab(
    state: TvRemoteUiState,
    onSetAnimationScale: (Float) -> Unit,
    onToggleStayAwake: (Boolean) -> Unit,
    onSetScreenTimeout: (Long) -> Unit,
    onRefreshTweaks: () -> Unit,
    onOpenResetDebloat: () -> Unit
) {
    val tweaks = state.tweaksState
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Animation Speed Optimizer
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, tint = TvPalette.ElectricBlue)
                        Text("TV UI Animation Speed", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                    IconButton(onClick = onRefreshTweaks, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh tweaks", tint = TvPalette.ElectricBlue)
                    }
                }
                Text("Reduce animations to 0.5x or Off to make older/low-RAM Android & Google TVs feel noticeably faster.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0f to "Off (Instant)", 0.5f to "0.5x (Snappy)", 1f to "1.0x (Default)").forEach { (scale, label) ->
                        val active = kotlin.math.abs(tweaks.animatorDurationScale - scale) < 0.05f
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) TvPalette.RoyalBlue.copy(alpha = 0.35f) else TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) TvPalette.ElectricBlue else TvPalette.Border),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { onSetAnimationScale(scale) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(label, color = if (active) TvPalette.ElectricBlue else TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // Stay Awake + Sleep Timeout
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stay awake while on AC", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Prevents Wi-Fi ADB sleep drops while TV is powered on.", color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                    }
                    Switch(
                        checked = tweaks.stayAwakeOnPlugged,
                        onCheckedChange = onToggleStayAwake,
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = TvPalette.ElectricBlue)
                    )
                }

                Text("Inactivity Sleep Timeout", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        600_000L to "10 min",
                        1_200_000L to "20 min",
                        3_600_000L to "1 hour",
                        2_147_483_647L to "Never"
                    ).forEach { (ms, label) ->
                        val active = tweaks.screenOffTimeoutMs == ms
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) TvPalette.RoyalBlue.copy(alpha = 0.35f) else TvPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) TvPalette.ElectricBlue else TvPalette.Border),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable { onSetScreenTimeout(ms) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(label, color = if (active) TvPalette.ElectricBlue else TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        // Private DNS & Reset Apps
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = TvPalette.Surface,
            border = BorderStroke(1.dp, TvPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = TvPalette.ElectricBlue)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private DNS Mode", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(tweaks.privateDnsMode.ifBlank { "Automatic" }, color = TvPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            }
        }

        OutlinedButton(
            onClick = onOpenResetDebloat,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, TvPalette.Warning.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, tint = TvPalette.Warning, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Reset TV Debloat Changes (Re-enable All)", color = TvPalette.Warning, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}
