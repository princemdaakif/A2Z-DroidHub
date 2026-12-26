package com.example.feature.tools.network

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.DsEmptyState
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.tools.ToolsUiState
import com.example.feature.tools.ToolsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private enum class NetDiagTab(val label: String, val tag: String) {
    MONITOR("Monitor", "netdiag_tab_monitor"),
    PING("Ping", "netdiag_tab_ping"),
    PORTS("Ports", "netdiag_tab_ports")
}

@Immutable
data class LatencyStats(
    val currentMs: Long? = null,
    val minMs: Long? = null,
    val avgMs: Long? = null,
    val maxMs: Long? = null,
    val jitterMs: Long? = null,
    val packetLossPct: Int = 0
)

@Immutable
data class PingSampleItem(
    val seq: Int,
    val latencyMs: Long?,
    val host: String,
    val port: Int
)

@Immutable
data class PortCheckItem(
    val port: Int,
    val service: String,
    val isOpen: Boolean,
    val latencyMs: Long?
)

@Immutable
data class ActiveConnectionSnapshot(
    val transport: String = "Offline",
    val isOnline: Boolean = false,
    val isValidated: Boolean = false,
    val localIpv4: String = "Unavailable",
    val gatewayIp: String? = null,
    val dnsServers: List<String> = emptyList(),
    val linkSpeedMbps: Int? = null,
    val downstreamKbps: Int? = null,
    val upstreamKbps: Int? = null
)

val DEFAULT_DIAGNOSTIC_PORTS: List<Int> = listOf(
    21, 22, 53, 80, 443, 445, 554, 3306, 3389, 5000, 8080, 8443
)

fun sanitizeDiagnosticHost(raw: String): String {
    var host = raw.trim()
    host = host.removePrefix("https://").removePrefix("http://")
    val slashIdx = host.indexOf('/')
    if (slashIdx >= 0) host = host.substring(0, slashIdx)
    val queryIdx = host.indexOf('?')
    if (queryIdx >= 0) host = host.substring(0, queryIdx)
    // Strip trailing :port for IPv4/hostnames while keeping bare IPv6 addresses intact
    if (host.count { it == ':' } == 1) {
        host = host.substringBefore(':')
    }
    return host.trim()
}

fun parseValidPort(raw: String): Int? {
    val parsed = raw.trim().toIntOrNull() ?: return null
    return parsed.takeIf { it in 1..65535 }
}

fun commonPortLabel(port: Int): String = when (port) {
    21 -> "FTP"
    22 -> "SSH"
    23 -> "Telnet"
    25 -> "SMTP"
    53 -> "DNS"
    80 -> "HTTP"
    110 -> "POP3"
    143 -> "IMAP"
    443 -> "HTTPS"
    445 -> "SMB"
    554 -> "RTSP"
    1883 -> "MQTT"
    3000 -> "Dev HTTP"
    3306 -> "MySQL"
    3389 -> "RDP"
    5000 -> "HTTP Alt"
    5432 -> "PostgreSQL"
    5555 -> "ADB TCP"
    6379 -> "Redis"
    8000 -> "HTTP Alt"
    8080 -> "HTTP Proxy"
    8443 -> "HTTPS Alt"
    else -> "TCP/$port"
}

fun computeLatencyStats(samplesMs: List<Long?>, totalAttempts: Int = samplesMs.size): LatencyStats {
    val valid = samplesMs.filterNotNull()
    val denom = max(totalAttempts, samplesMs.size).coerceAtLeast(1)
    val failed = (denom - valid.size).coerceAtLeast(0)
    val lossPct = ((failed.toFloat() / denom.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    if (valid.isEmpty()) {
        return LatencyStats(packetLossPct = lossPct)
    }
    val jitter = if (valid.size >= 2) {
        var diffSum = 0L
        for (i in 1 until valid.size) {
            diffSum += abs(valid[i] - valid[i - 1])
        }
        diffSum / (valid.size - 1)
    } else {
        0L
    }
    return LatencyStats(
        currentMs = valid.last(),
        minMs = valid.minOrNull(),
        avgMs = (valid.average()).roundToInt().toLong(),
        maxMs = valid.maxOrNull(),
        jitterMs = jitter,
        packetLossPct = lossPct
    )
}

@Composable
fun NetworkDiagnosticsScreen(
    state: ToolsUiState,
    viewModel: ToolsViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var connection by remember { mutableStateOf(readActiveConnection(context)) }

    // Monitor state
    var monitorTarget by rememberSaveable { mutableStateOf("1.1.1.1") }
    var isMonitoring by remember { mutableStateOf(false) }
    var monitorJob by remember { mutableStateOf<Job?>(null) }
    val monitorSamples = remember { mutableStateListOf<Long?>() }
    val monitorStats = remember(monitorSamples.size, monitorSamples.lastOrNull()) {
        computeLatencyStats(monitorSamples.toList(), monitorSamples.size)
    }

    // Ping state
    var pingHostInput by rememberSaveable { mutableStateOf(state.pingHost.ifBlank { "1.1.1.1" }) }
    var pingPortInput by rememberSaveable { mutableStateOf("443") }
    var pingCount by rememberSaveable { mutableIntStateOf(4) }
    var isRunningPing by remember { mutableStateOf(false) }
    var pingJob by remember { mutableStateOf<Job?>(null) }
    val pingHistory = remember { mutableStateListOf<PingSampleItem>() }
    val pingStats = remember(pingHistory.size, isRunningPing) {
        if (pingHistory.isEmpty()) LatencyStats()
        else computeLatencyStats(pingHistory.map { it.latencyMs }, pingHistory.size)
    }

    // Port checker state
    var portHostInput by rememberSaveable { mutableStateOf("1.1.1.1") }
    var singlePortInput by rememberSaveable { mutableStateOf("443") }
    var isScanningPorts by remember { mutableStateOf(false) }
    var portScanProgress by remember { mutableStateOf(0f) }
    var portJob by remember { mutableStateOf<Job?>(null) }
    val portResults = remember { mutableStateListOf<PortCheckItem>() }

    DisposableEffect(Unit) {
        onDispose {
            monitorJob?.cancel()
            pingJob?.cancel()
            portJob?.cancel()
        }
    }

    fun startOrStopMonitor() {
        if (isMonitoring) {
            monitorJob?.cancel()
            monitorJob = null
            isMonitoring = false
            return
        }
        val cleanHost = sanitizeDiagnosticHost(monitorTarget)
        if (cleanHost.isBlank()) {
            Toast.makeText(context, "Enter a valid host or IP", Toast.LENGTH_SHORT).show()
            return
        }
        monitorTarget = cleanHost
        isMonitoring = true
        monitorJob = scope.launch {
            while (isActive) {
                connection = readActiveConnection(context)
                val probePort = if (cleanHost == connection.gatewayIp) 80 else 443
                val ms = withContext(Dispatchers.IO) { probeTcpLatencyMs(cleanHost, probePort, 2000) }
                if (monitorSamples.size >= 30) {
                    monitorSamples.removeAt(0)
                }
                monitorSamples.add(ms)
                delay(1200L)
            }
        }
    }

    fun runDetailedPing() {
        if (isRunningPing) {
            pingJob?.cancel()
            pingJob = null
            isRunningPing = false
            return
        }
        val cleanHost = sanitizeDiagnosticHost(pingHostInput)
        val port = parseValidPort(pingPortInput)
        if (cleanHost.isBlank()) {
            Toast.makeText(context, "Enter a valid host or IP address", Toast.LENGTH_SHORT).show()
            return
        }
        if (port == null) {
            Toast.makeText(context, "Port must be between 1 and 65535", Toast.LENGTH_SHORT).show()
            return
        }
        pingHostInput = cleanHost
        viewModel.updatePingHost(cleanHost)
        pingHistory.clear()
        isRunningPing = true
        pingJob = scope.launch {
            try {
                for (seq in 1..pingCount) {
                    if (!isActive) break
                    val rtt = withContext(Dispatchers.IO) { probeTcpLatencyMs(cleanHost, port, 2500) }
                    pingHistory.add(PingSampleItem(seq = seq, latencyMs = rtt, host = cleanHost, port = port))
                    if (seq < pingCount) delay(280L)
                }
            } finally {
                isRunningPing = false
                pingJob = null
            }
        }
    }

    fun checkSinglePort() {
        val cleanHost = sanitizeDiagnosticHost(portHostInput)
        val port = parseValidPort(singlePortInput)
        if (cleanHost.isBlank() || port == null) {
            Toast.makeText(context, "Enter a valid host and port (1–65535)", Toast.LENGTH_SHORT).show()
            return
        }
        portJob?.cancel()
        portHostInput = cleanHost
        isScanningPorts = true
        portScanProgress = 0.2f
        portJob = scope.launch {
            try {
                val rtt = withContext(Dispatchers.IO) { probeTcpLatencyMs(cleanHost, port, 1800) }
                val item = PortCheckItem(
                    port = port,
                    service = commonPortLabel(port),
                    isOpen = rtt != null,
                    latencyMs = rtt
                )
                portResults.removeAll { it.port == port }
                portResults.add(0, item)
                portScanProgress = 1f
            } finally {
                isScanningPorts = false
                portJob = null
            }
        }
    }

    fun scanCommonPorts() {
        if (isScanningPorts) {
            portJob?.cancel()
            portJob = null
            isScanningPorts = false
            return
        }
        val cleanHost = sanitizeDiagnosticHost(portHostInput)
        if (cleanHost.isBlank()) {
            Toast.makeText(context, "Enter a valid host or IP address", Toast.LENGTH_SHORT).show()
            return
        }
        portHostInput = cleanHost
        portResults.clear()
        portScanProgress = 0f
        isScanningPorts = true
        portJob = scope.launch {
            try {
                val semaphore = Semaphore(4)
                var completed = 0
                val results = coroutineScope {
                    DEFAULT_DIAGNOSTIC_PORTS.map { port ->
                        async(Dispatchers.IO) {
                            semaphore.withPermit {
                                val rtt = probeTcpLatencyMs(cleanHost, port, 1300)
                                PortCheckItem(
                                    port = port,
                                    service = commonPortLabel(port),
                                    isOpen = rtt != null,
                                    latencyMs = rtt
                                )
                            }
                        }
                    }.awaitAll()
                }
                completed = results.size
                portResults.addAll(results.sortedWith(compareByDescending<PortCheckItem> { it.isOpen }.thenBy { it.port }))
                portScanProgress = if (completed > 0) 1f else 0f
            } finally {
                isScanningPorts = false
                portJob = null
            }
        }
    }

    val activeTab = NetDiagTab.entries[selectedTab.coerceIn(0, NetDiagTab.entries.lastIndex)]
    val hostPresets = remember(connection.gatewayIp) {
        buildList {
            add("1.1.1.1")
            add("8.8.8.8")
            connection.gatewayIp?.takeIf { it.isNotBlank() }?.let { add(it) }
            add("dns.google")
        }.distinct()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .testTag("tools_network_list")
    ) {
        // Crisp 3-tab segmented switcher
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            shape = RoundedCornerShape(14.dp),
            color = ObsidianPalette.Surface,
            border = BorderStroke(1.dp, ObsidianPalette.Border)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                NetDiagTab.entries.forEachIndexed { index, tab ->
                    val selected = index == selectedTab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedTab = index }
                            .testTag(tab.tag),
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) ObsidianPalette.CatTransfer.copy(alpha = 0.18f) else Color.Transparent,
                        border = if (selected) BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.55f)) else null
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) ObsidianPalette.CatTransfer else ObsidianPalette.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeTab) {
                NetDiagTab.MONITOR -> {
                    item(key = "active_conn") {
                        ActiveConnectionCard(
                            connection = connection,
                            onRefresh = { connection = readActiveConnection(context) }
                        )
                    }
                    item(key = "live_latency") {
                        LiveLatencyMonitorCard(
                            target = monitorTarget,
                            onTargetChange = { monitorTarget = it },
                            presets = hostPresets,
                            isRunning = isMonitoring,
                            samples = monitorSamples.toList(),
                            stats = monitorStats,
                            onToggle = ::startOrStopMonitor,
                            onClear = { monitorSamples.clear() }
                        )
                    }
                    item(key = "speed_test") {
                        SpeedAndIpCard(
                            state = state,
                            onRunSpeedTest = viewModel::runSpeedTest,
                            onRefreshIp = viewModel::refreshPublicIp
                        )
                    }
                }

                NetDiagTab.PING -> {
                    item(key = "ping_controls") {
                        ObsidianDiagCard {
                            Text(
                                text = "IP & Host Ping Test",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = "Measures TCP round-trip latency, jitter, and packet loss.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                hostPresets.forEach { preset ->
                                    FilterChip(
                                        selected = pingHostInput == preset,
                                        onClick = { pingHostInput = preset },
                                        label = { Text(preset, maxLines = 1) },
                                        colors = obsidianFilterChipColors()
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = pingHostInput,
                                    onValueChange = { pingHostInput = it },
                                    label = { Text("Host or IP") },
                                    singleLine = true,
                                    colors = obsidianFieldColors(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("network_ping_input")
                                )
                                OutlinedTextField(
                                    value = pingPortInput,
                                    onValueChange = { if (it.length <= 5) pingPortInput = it.filter(Char::isDigit) },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = obsidianFieldColors(),
                                    modifier = Modifier.width(88.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(4, 8, 16).forEach { count ->
                                        FilterChip(
                                            selected = pingCount == count,
                                            onClick = { pingCount = count },
                                            label = { Text("${count}x") },
                                            colors = obsidianFilterChipColors()
                                        )
                                    }
                                }
                                Button(
                                    onClick = ::runDetailedPing,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRunningPing) ObsidianPalette.CatMedia else ObsidianPalette.CatTransfer,
                                        contentColor = ObsidianPalette.Background
                                    ),
                                    modifier = Modifier.testTag("network_ping_btn")
                                ) {
                                    Icon(
                                        imageVector = if (isRunningPing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isRunningPing) "Stop" else "Ping")
                                }
                            }
                        }
                    }

                    if (pingHistory.isNotEmpty()) {
                        item(key = "ping_summary") {
                            LatencyStatGridCard(
                                stats = pingStats,
                                trailingAction = {
                                    IconButton(onClick = {
                                        val report = buildString {
                                            appendLine("A2Z DroidHub Ping — $pingHostInput:$pingPortInput")
                                            appendLine("Avg: ${pingStats.avgMs ?: "—"} ms | Min: ${pingStats.minMs ?: "—"} ms | Max: ${pingStats.maxMs ?: "—"} ms | Jitter: ${pingStats.jitterMs ?: "—"} ms | Loss: ${pingStats.packetLossPct}%")
                                            pingHistory.forEach { s ->
                                                appendLine("#${s.seq}: ${s.latencyMs?.let { "${it} ms" } ?: "Timeout"}")
                                            }
                                        }
                                        copyToClipboard(context, "Ping Results", report)
                                    }) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy ping results",
                                            tint = ObsidianPalette.TextSecondary
                                        )
                                    }
                                }
                            )
                        }
                        items(pingHistory, key = { "ping_${it.seq}_${it.host}" }) { sample ->
                            PingSampleRow(sample = sample, maxMs = max(100L, pingStats.maxMs ?: 100L))
                        }
                    } else if (!isRunningPing) {
                        item(key = "ping_empty") {
                            DsEmptyState(
                                icon = Icons.Rounded.NetworkCheck,
                                message = "Pick a host or enter an IP address, then tap Ping to measure latency.",
                                actionLabel = "Ping 1.1.1.1",
                                onAction = {
                                    pingHostInput = "1.1.1.1"
                                    runDetailedPing()
                                }
                            )
                        }
                    }
                }

                NetDiagTab.PORTS -> {
                    item(key = "port_controls") {
                        ObsidianDiagCard {
                            Text(
                                text = "TCP Port Checker",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = "Check a single port or scan 12 common service ports in parallel.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                hostPresets.forEach { preset ->
                                    FilterChip(
                                        selected = portHostInput == preset,
                                        onClick = { portHostInput = preset },
                                        label = { Text(preset, maxLines = 1) },
                                        colors = obsidianFilterChipColors()
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = portHostInput,
                                    onValueChange = { portHostInput = it },
                                    label = { Text("Target Host / IP") },
                                    singleLine = true,
                                    colors = obsidianFieldColors(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("port_host_input")
                                )
                                OutlinedTextField(
                                    value = singlePortInput,
                                    onValueChange = { if (it.length <= 5) singlePortInput = it.filter(Char::isDigit) },
                                    label = { Text("Port") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    colors = obsidianFieldColors(),
                                    modifier = Modifier
                                        .width(90.dp)
                                        .testTag("port_number_input")
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = ::checkSinglePort,
                                    enabled = !isScanningPorts,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("port_check_single_btn")
                                ) {
                                    Text("Check Port")
                                }
                                Button(
                                    onClick = ::scanCommonPorts,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isScanningPorts) ObsidianPalette.CatMedia else ObsidianPalette.CatTransfer,
                                        contentColor = ObsidianPalette.Background
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("port_scan_common_btn")
                                ) {
                                    Text(if (isScanningPorts) "Stop" else "Scan Common")
                                }
                            }
                            if (isScanningPorts) {
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = ObsidianPalette.CatTransfer,
                                    trackColor = ObsidianPalette.Border
                                )
                            }
                        }
                    }

                    if (portResults.isNotEmpty()) {
                        val openCount = portResults.count { it.isOpen }
                        item(key = "port_summary") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "$openCount open · ${portResults.size - openCount} closed/timeout",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.TextPrimary
                                    )
                                    Text(
                                        text = portHostInput,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = ObsidianPalette.TextSecondary
                                    )
                                }
                            }
                        }
                        items(portResults, key = { "port_${it.port}" }) { result ->
                            PortResultRow(result)
                        }
                    } else if (!isScanningPorts) {
                        item(key = "ports_empty") {
                            DsEmptyState(
                                icon = Icons.Rounded.Security,
                                message = "Verify a single TCP port or scan 12 common services on any host or router.",
                                actionLabel = "Scan Common",
                                onAction = ::scanCommonPorts
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveConnectionCard(
    connection: ActiveConnectionSnapshot,
    onRefresh: () -> Unit
) {
    ObsidianDiagCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            (if (connection.isOnline) ObsidianPalette.CatBattery else ObsidianPalette.CatMedia)
                                .copy(alpha = 0.16f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (connection.transport.contains("Wi-Fi", true)) Icons.Rounded.Wifi else Icons.Rounded.Lan,
                        contentDescription = null,
                        tint = if (connection.isOnline) ObsidianPalette.CatBattery else ObsidianPalette.CatMedia,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = connection.transport,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = if (connection.isValidated) "Internet validated" else if (connection.isOnline) "Connected (unvalidated)" else "No active internet",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connection.isValidated) ObsidianPalette.CatBattery else ObsidianPalette.TextSecondary
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh connection info", tint = ObsidianPalette.TextSecondary)
            }
        }
        Spacer(Modifier.height(10.dp))
        DiagKeyValueRow("Local IPv4", connection.localIpv4)
        connection.gatewayIp?.let { DiagKeyValueRow("Gateway", it) }
        if (connection.dnsServers.isNotEmpty()) {
            DiagKeyValueRow("DNS", connection.dnsServers.take(2).joinToString(", "))
        }
        connection.linkSpeedMbps?.let { DiagKeyValueRow("Link speed", "$it Mbps") }
    }
}

@Composable
private fun LiveLatencyMonitorCard(
    target: String,
    onTargetChange: (String) -> Unit,
    presets: List<String>,
    isRunning: Boolean,
    samples: List<Long?>,
    stats: LatencyStats,
    onToggle: () -> Unit,
    onClear: () -> Unit
) {
    ObsidianDiagCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Live Latency Monitor",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = if (isRunning) "Monitoring $target every 1.2s" else "Continuous RTT sparkline (last 30 samples)",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianPalette.TextSecondary
                )
            }
            val latestColor = latencyColor(stats.currentMs)
            Surface(
                shape = CircleShape,
                color = latestColor.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, latestColor.copy(alpha = 0.45f))
            ) {
                Text(
                    text = stats.currentMs?.let { "$it ms" } ?: "— ms",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    ),
                    color = latestColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        // Fixed-height sparkline canvas prevents layout shift at 120Hz
        LatencySparklineCanvas(
            samples = samples,
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianPalette.SurfaceElevated)
        )

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniMetricPill("Avg", stats.avgMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Min/Max", if (stats.minMs != null && stats.maxMs != null) "${stats.minMs}/${stats.maxMs}" else "—", Modifier.weight(1f))
            MiniMetricPill("Jitter", stats.jitterMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Loss", "${stats.packetLossPct}%", Modifier.weight(1f))
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            presets.forEach { preset ->
                FilterChip(
                    selected = target == preset,
                    onClick = { onTargetChange(preset) },
                    label = { Text(preset, maxLines = 1) },
                    colors = obsidianFilterChipColors()
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = target,
                onValueChange = onTargetChange,
                label = { Text("Monitor target") },
                singleLine = true,
                colors = obsidianFieldColors(),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onToggle,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRunning) ObsidianPalette.CatMedia else ObsidianPalette.CatBattery,
                    contentColor = ObsidianPalette.Background
                ),
                modifier = Modifier.testTag("latency_monitor_toggle_btn")
            ) {
                Icon(
                    imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isRunning) "Stop" else "Start")
            }
        }
        if (samples.isNotEmpty() && !isRunning) {
            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = onClear) {
                    Text("Clear chart")
                }
            }
        }
    }
}

@Composable
private fun LatencySparklineCanvas(
    samples: List<Long?>,
    modifier: Modifier = Modifier
) {
    val gridColor = ObsidianPalette.Border
    val lineColor = ObsidianPalette.CatTransfer
    val goodColor = ObsidianPalette.CatBattery
    val warnColor = ObsidianPalette.StarGold
    val badColor = ObsidianPalette.CatMedia
    val emptyHintColor = ObsidianPalette.TextSecondary

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (samples.isEmpty()) {
            Text(
                text = "Tap Start to plot live latency",
                style = MaterialTheme.typography.bodySmall,
                color = emptyHintColor
            )
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            ) {
                val maxLatency = max(120L, samples.filterNotNull().maxOrNull() ?: 120L).toFloat()
                // Subtle horizontal reference lines
                listOf(0.25f, 0.5f, 0.75f).forEach { ratio ->
                    val y = size.height * ratio
                    drawLine(
                        color = gridColor.copy(alpha = 0.6f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                val stepX = if (samples.size <= 1) size.width else size.width / (samples.size - 1).coerceAtLeast(1)
                val linePath = Path()
                val fillPath = Path()
                var started = false
                var firstX = 0f
                var lastX = 0f

                samples.forEachIndexed { idx, value ->
                    val x = idx * stepX
                    if (value != null) {
                        val norm = (value.toFloat() / maxLatency).coerceIn(0f, 1f)
                        val y = size.height * (1f - norm)
                        if (!started) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, size.height)
                            fillPath.lineTo(x, y)
                            firstX = x
                            started = true
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                        lastX = x
                        val dotColor = when {
                            value < 60L -> goodColor
                            value < 150L -> warnColor
                            else -> badColor
                        }
                        drawCircle(color = dotColor, radius = 3.2.dp.toPx(), center = Offset(x, y))
                    } else {
                        // Draw small red X tick at bottom for packet loss
                        drawCircle(color = badColor, radius = 3.dp.toPx(), center = Offset(x, size.height - 2.dp.toPx()))
                    }
                }

                if (started) {
                    fillPath.lineTo(lastX, size.height)
                    fillPath.lineTo(firstX, size.height)
                    fillPath.close()
                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
                        )
                    )
                    drawPath(
                        path = linePath,
                        color = lineColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedAndIpCard(
    state: ToolsUiState,
    onRunSpeedTest: () -> Unit,
    onRefreshIp: () -> Unit
) {
    ObsidianDiagCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Speed Test & Public IP",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = "5 MB download test · Offline-safe IP check",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianPalette.TextSecondary
                )
            }
            FilledTonalButton(
                onClick = onRunSpeedTest,
                enabled = !state.isTestingSpeed,
                modifier = Modifier.testTag("network_speed_btn")
            ) {
                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isTestingSpeed) "Testing" else "Speed")
            }
        }
        if (state.isTestingSpeed) {
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { state.speedTestProgress },
                modifier = Modifier.fillMaxWidth(),
                color = ObsidianPalette.CatTransfer,
                trackColor = ObsidianPalette.Border
            )
        }
        state.speedTestResult?.let { spd ->
            Spacer(Modifier.height(8.dp))
            DiagKeyValueRow("Download", String.format(Locale.US, "%.2f Mbps", spd.downloadMbps))
            DiagKeyValueRow("Elapsed", "${spd.elapsedMs} ms")
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Public, contentDescription = null, tint = ObsidianPalette.CatDevice, modifier = Modifier.size(16.dp))
                Text(
                    text = "Public IP",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
            }
            IconButton(onClick = onRefreshIp, enabled = !state.isLoadingIp) {
                if (state.isLoadingIp) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh public IP", tint = ObsidianPalette.TextSecondary)
                }
            }
        }
        val ip = state.ipInfo
        if (ip != null) {
            DiagKeyValueRow("Address", ip.ip ?: "Unavailable")
            val location = listOfNotNull(ip.city, ip.region, ip.country).joinToString(", ")
            if (location.isNotBlank()) DiagKeyValueRow("Location", location)
            val ispLabel = ip.connection?.isp ?: ip.connection?.org
            if (!ispLabel.isNullOrBlank()) DiagKeyValueRow("ISP / Org", ispLabel)
        } else {
            Text(
                text = "Tap refresh to check your public IP & ISP.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianPalette.TextSecondary
            )
        }
    }
}

@Composable
private fun LatencyStatGridCard(
    stats: LatencyStats,
    trailingAction: @Composable () -> Unit = {}
) {
    ObsidianDiagCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Summary",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = ObsidianPalette.TextPrimary
            )
            trailingAction()
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniMetricPill("Min", stats.minMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Avg", stats.avgMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Max", stats.maxMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Jitter", stats.jitterMs?.let { "${it}ms" } ?: "—", Modifier.weight(1f))
            MiniMetricPill("Loss", "${stats.packetLossPct}%", Modifier.weight(1f))
        }
    }
}

@Composable
private fun PingSampleRow(sample: PingSampleItem, maxMs: Long) {
    val color = latencyColor(sample.latencyMs)
    val fraction = if (sample.latencyMs != null && maxMs > 0L) {
        (sample.latencyMs.toFloat() / maxMs.toFloat()).coerceIn(0.06f, 1f)
    } else 0f
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "#${sample.seq}",
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = ObsidianPalette.TextSecondary,
                modifier = Modifier.width(28.dp)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(ObsidianPalette.SurfaceElevated)
            ) {
                if (sample.latencyMs != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }
            Text(
                text = sample.latencyMs?.let { "$it ms" } ?: "Timeout",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                color = color,
                modifier = Modifier.width(64.dp)
            )
        }
    }
}

@Composable
private fun PortResultRow(result: PortCheckItem) {
    val statusColor = if (result.isOpen) ObsidianPalette.CatBattery else ObsidianPalette.TextSecondary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(
            1.dp,
            if (result.isOpen) ObsidianPalette.CatBattery.copy(alpha = 0.45f) else ObsidianPalette.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (result.isOpen) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = if (result.isOpen) "Open" else "Closed",
                tint = statusColor,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Port ${result.port} · ${result.service}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = result.latencyMs?.let { "Responded in $it ms" } ?: "Closed or filtered",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianPalette.TextSecondary
                )
            }
            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = if (result.isOpen) "OPEN" else "CLOSED",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                    color = statusColor,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ObsidianDiagCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@Composable
private fun MiniMetricPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianPalette.SurfaceElevated,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ObsidianPalette.TextSecondary,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DiagKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = ObsidianPalette.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            ),
            color = ObsidianPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun obsidianFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ObsidianPalette.CatTransfer,
    unfocusedBorderColor = ObsidianPalette.Border,
    focusedTextColor = ObsidianPalette.TextPrimary,
    unfocusedTextColor = ObsidianPalette.TextPrimary,
    focusedLabelColor = ObsidianPalette.CatTransfer,
    unfocusedLabelColor = ObsidianPalette.TextSecondary,
    cursorColor = ObsidianPalette.CatTransfer
)

@Composable
private fun obsidianFilterChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = ObsidianPalette.SurfaceElevated,
    labelColor = ObsidianPalette.TextSecondary,
    selectedContainerColor = ObsidianPalette.CatTransfer.copy(alpha = 0.18f),
    selectedLabelColor = ObsidianPalette.CatTransfer
)

@Composable
private fun latencyColor(ms: Long?): Color = when {
    ms == null -> ObsidianPalette.CatMedia
    ms < 60L -> ObsidianPalette.CatBattery
    ms < 150L -> ObsidianPalette.StarGold
    else -> ObsidianPalette.CatMedia
}

private fun probeTcpLatencyMs(host: String, port: Int, timeoutMs: Int): Long? {
    val startNs = System.nanoTime()
    return runCatching {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
        }
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
    }.getOrNull()
}

@Suppress("DEPRECATION")
private fun readActiveConnection(context: Context): ActiveConnectionSnapshot {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return ActiveConnectionSnapshot()
    val network = cm.activeNetwork ?: return ActiveConnectionSnapshot()
    val caps = cm.getNetworkCapabilities(network) ?: return ActiveConnectionSnapshot()
    val linkProps = cm.getLinkProperties(network)

    val transport = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
        else -> "Connected"
    }

    val dnsServers = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
    val gateway = linkProps?.routes
        ?.firstOrNull { it.isDefaultRoute && it.gateway != null && it.gateway?.isAnyLocalAddress == false }
        ?.gateway?.hostAddress

    val wifiMgr = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val linkSpeed = if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
        runCatching { wifiMgr?.connectionInfo?.linkSpeed?.takeIf { it > 0 } }.getOrNull()
    } else null

    val localIp = resolveLocalIpv4().takeIf { it != "Unavailable" }
        ?: runCatching {
            val rawIp = wifiMgr?.connectionInfo?.ipAddress ?: 0
            if (rawIp != 0) Formatter.formatIpAddress(rawIp) else "Unavailable"
        }.getOrDefault("Unavailable")

    return ActiveConnectionSnapshot(
        transport = transport,
        isOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        localIpv4 = localIp,
        gatewayIp = gateway,
        dnsServers = dnsServers,
        linkSpeedMbps = linkSpeed,
        downstreamKbps = caps.linkDownstreamBandwidthKbps.takeIf { it > 0 },
        upstreamKbps = caps.linkUpstreamBandwidthKbps.takeIf { it > 0 }
    )
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
