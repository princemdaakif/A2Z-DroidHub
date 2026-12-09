package com.example.feature.tools.network

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. WI-FI ANALYZER (Nearby APs, 2.4/5 GHz Channel Graph, Best Channel)
// -----------------------------------------------------------------------------
@Composable
fun WifiAnalyzerScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val aps by viewModel.wifiAps.collectAsStateWithLifecycle()
    val bestCh by viewModel.best24Channel.collectAsStateWithLifecycle()
    var bandFilter by remember { mutableStateOf("2.4 GHz") }
    var showRationale by remember { mutableStateOf(false) }

    val hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) viewModel.scanWifiAnalyzer()
    }

    LaunchedEffect(hasLoc) { if (hasLoc) viewModel.scanWifiAnalyzer() }
    val filtered = remember(aps, bandFilter) { aps.filter { it.band == bandFilter } }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_wifi_analyzer"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasLoc) {
            item(key = "wa_perm") {
                CleanCard {
                    Text("Location permission required", style = MaterialTheme.typography.titleMedium)
                    Text("Android requires Fine Location to list nearby Wi-Fi access points and channels.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = { showRationale = true }) { Text("Grant Location") }
                }
            }
        }

        item(key = "wa_ctrl") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = bandFilter == "2.4 GHz", onClick = { bandFilter = "2.4 GHz" }, label = { Text("2.4 GHz") })
                        FilterChip(selected = bandFilter == "5 GHz", onClick = { bandFilter = "5 GHz" }, label = { Text("5 GHz") })
                    }
                    IconButton(onClick = viewModel::scanWifiAnalyzer) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan Wi-Fi")
                    }
                }
                Spacer(Modifier.height(8.dp))
                InfoKeyValueRow("Best 2.4 GHz channel", "Channel $bestCh (least congested)")
                Spacer(Modifier.height(8.dp))
                // Channel bell-curve graph
                val primary = MaterialTheme.colorScheme.primary
                val secondary = MaterialTheme.colorScheme.tertiary
                val grid = MaterialTheme.colorScheme.outlineVariant
                Canvas(Modifier.fillMaxWidth().height(130.dp)) {
                    drawLine(grid, Offset(0f, size.height - 4f), Offset(size.width, size.height - 4f), 2f)
                    val maxCh = if (bandFilter == "2.4 GHz") 14f else 165f
                    val minCh = if (bandFilter == "2.4 GHz") 1f else 36f
                    filtered.take(12).forEachIndexed { idx, ap ->
                        val normX = ((ap.channel - minCh) / (maxCh - minCh)).coerceIn(0.05f, 0.95f)
                        val cx = normX * size.width
                        val strength = ((ap.levelDbm + 100f) / 60f).coerceIn(0.1f, 0.95f)
                        val topY = size.height * (1f - strength)
                        val halfW = size.width * 0.08f
                        val p = Path().apply {
                            moveTo(cx - halfW, size.height - 4f)
                            quadraticTo(cx, topY, cx + halfW, size.height - 4f)
                        }
                        drawPath(p, if (idx % 2 == 0) primary else secondary, style = Stroke(3f))
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item(key = "wa_empty") {
                CleanEmptyState(Icons.Rounded.WifiFind, "No $bandFilter networks found", "Tap refresh to scan nearby Wi-Fi channels.")
            }
        } else {
            items(filtered, key = { "${it.bssid}_${it.frequencyMhz}" }) { ap ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(ap.ssid, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Ch ${ap.channel} · ${ap.frequencyMhz} MHz · ${ap.bssid}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SubtleStatusChip("${ap.levelDbm} dBm")
                    }
                }
            }
        }
    }

    if (showRationale) {
        PermissionRationaleDialog(
            title = "Location permission",
            message = "Wi-Fi Analyzer reads local Wi-Fi scan results to chart channel congestion. Location data is never stored or uploaded.",
            confirmLabel = "Allow",
            onConfirm = { showRationale = false; locLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
            onDismiss = { showRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 2. DATA USAGE MONITOR (Mobile & Wi-Fi, Billing Cycle, Limit Alert)
// -----------------------------------------------------------------------------
@Composable
fun DataUsageMonitorScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val usage by viewModel.dataUsage.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val hasUsage = remember { viewModel.toolsRepository.hasUsageStatsPermission() }
    var limitGb by remember(settings.dataUsageMonthlyLimitGb) { mutableFloatStateOf(settings.dataUsageMonthlyLimitGb) }

    LaunchedEffect(hasUsage) { if (hasUsage) viewModel.loadDataUsage() }

    val limitBytes = (settings.dataUsageMonthlyLimitGb * 1024L * 1024L * 1024L).toLong().coerceAtLeast(1L)
    val exceeded = usage.mobileTotalBytes >= limitBytes

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_data_usage"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasUsage) {
            item(key = "du_perm") {
                CleanCard {
                    Text("Usage Access required", style = MaterialTheme.typography.titleMedium)
                    Text("Grant Usage Access to read per-app mobile and Wi-Fi data counters via NetworkStatsManager.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
                    }) { Text("Open Usage Access") }
                }
            }
        }

        item(key = "du_summary") {
            CleanCard(containerColor = if (exceeded) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cycle usage (Day ${settings.dataUsageCycleStartDay})", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = viewModel::loadDataUsage) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                }
                InfoKeyValueRow("Mobile data", formatBytes(usage.mobileTotalBytes))
                InfoKeyValueRow("Wi-Fi data", formatBytes(usage.wifiTotalBytes))
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (usage.mobileTotalBytes.toFloat() / limitBytes).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text("Monthly mobile limit alert: ${limitGb.roundToInt()} GB", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = limitGb,
                    onValueChange = { limitGb = it },
                    onValueChangeFinished = { viewModel.updateDataUsageConfig(settings.dataUsageCycleStartDay, limitGb) },
                    valueRange = 2f..150f
                )
            }
        }

        if (usage.perApp.isNotEmpty()) {
            item(key = "du_apps_hdr") { SectionHeader("Top apps this cycle") }
            items(usage.perApp, key = { it.uid }) { app ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Mobile ${formatBytes(app.mobileBytes)} · Wi-Fi ${formatBytes(app.wifiBytes)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SubtleStatusChip(formatBytes(app.totalBytes))
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. TRACEROUTE & DNS LOOKUP (A, AAAA, MX, TXT, NS via DoH)
// -----------------------------------------------------------------------------
@Composable
fun TracerouteDnsLookupScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    var host by remember { mutableStateOf("cloudflare.com") }
    val hops by viewModel.traceHops.collectAsStateWithLifecycle()
    val records by viewModel.dnsRecords.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_traceroute_dns"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "td_input") {
            CleanCard {
                Text("Traceroute & DNS lookup", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Domain or IP") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = { viewModel.runTracerouteAndDns(host) }) { Text("Run") }
                }
            }
        }
        if (hops.isNotEmpty()) {
            item(key = "td_hops") {
                CleanCard {
                    Text("Route & latency", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    hops.forEach { h -> Text(h, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
        if (records.isNotEmpty()) {
            item(key = "td_dns_hdr") { SectionHeader("DNS records (${records.size})") }
            items(records, key = { "${it.type}_${it.value}" }) { rec ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        SubtleStatusChip(rec.type)
                        Text("TTL ${rec.ttl}s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(rec.value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 4. WEBSITE SAFETY, SSL & WHOIS CHECKER
// -----------------------------------------------------------------------------
@Composable
fun WhoisSslCheckerScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    var domain by remember { mutableStateOf("https://github.com") }
    val whois by viewModel.whoisText.collectAsStateWithLifecycle()
    val ssl by viewModel.sslReport.collectAsStateWithLifecycle()
    val safety by viewModel.websiteSafetyReport.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_whois_ssl"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "ws_input") {
            CleanCard {
                Text("Website Safety, SSL & WHOIS Checker", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Audit URL phishing heuristics, HTTP redirects, security headers, TLS certificates & WHOIS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("URL or domain") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("website_safety_input")
                    )
                    Button(
                        onClick = { viewModel.runWhoisAndSsl(domain) },
                        modifier = Modifier.testTag("website_safety_check_btn")
                    ) { Text("Check") }
                }
            }
        }

        safety?.let { s ->
            item(key = "ws_safety") {
                val badgeBg = when (s.verdict) {
                    "SAFE" -> com.example.core.ui.DsColors.Success.copy(alpha = 0.18f)
                    "CAUTION" -> com.example.core.ui.DsColors.Warning.copy(alpha = 0.18f)
                    else -> com.example.core.ui.DsColors.Error.copy(alpha = 0.18f)
                }
                val badgeFg = when (s.verdict) {
                    "SAFE" -> com.example.core.ui.DsColors.Success
                    "CAUTION" -> com.example.core.ui.DsColors.Warning
                    else -> com.example.core.ui.DsColors.Error
                }
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Website Safety Score", style = MaterialTheme.typography.titleMedium)
                        SubtleStatusChip(
                            text = "${s.verdict} · ${s.safetyScore}/100",
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    InfoKeyValueRow("Host", s.host)
                    InfoKeyValueRow("HTTPS", if (s.usesHttps) "Encrypted (HTTPS)" else "Unencrypted HTTP")
                    InfoKeyValueRow("HTTP Status", s.httpStatusCode?.toString() ?: "Unreachable / blocked")
                    InfoKeyValueRow("Redirects", "${s.redirectCount} hop(s)")
                    if (s.finalUrl != s.normalizedUrl) {
                        InfoKeyValueRow("Final URL", s.finalUrl)
                    }
                    if (s.heuristicsWarnings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("URL Heuristic Warnings", style = MaterialTheme.typography.labelMedium, color = com.example.core.ui.DsColors.Warning)
                        s.heuristicsWarnings.forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall, color = com.example.core.ui.DsColors.Warning)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Security Headers (${s.presentSecurityHeaders.size}/5 present)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (s.presentSecurityHeaders.isNotEmpty()) {
                        Text("Present: ${s.presentSecurityHeaders.joinToString()}", style = MaterialTheme.typography.bodySmall, color = com.example.core.ui.DsColors.Success)
                    }
                    if (s.missingSecurityHeaders.isNotEmpty()) {
                        Text("Missing: ${s.missingSecurityHeaders.joinToString()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        ssl?.let { cert ->
            item(key = "ws_ssl") {
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("SSL / TLS certificate", style = MaterialTheme.typography.titleMedium)
                        SubtleStatusChip("${cert.daysRemaining}d left")
                    }
                    Spacer(Modifier.height(8.dp))
                    InfoKeyValueRow("Valid from", cert.validFrom)
                    InfoKeyValueRow("Valid until", cert.validUntil)
                    InfoKeyValueRow("Subject", cert.subject)
                    InfoKeyValueRow("Issuer", cert.issuer)
                    Spacer(Modifier.height(6.dp))
                    Text("Certificate chain:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    cert.chainSummary.forEach { c -> Text(c, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }

        if (whois.isNotBlank()) {
            item(key = "ws_whois") {
                CleanCard {
                    Text("WHOIS details", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(whois, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 5. BLUETOOTH SCANNER (BLE Devices + RSSI History Graph)
// -----------------------------------------------------------------------------
@Composable
fun BluetoothScannerScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val devices by viewModel.bleDevices.collectAsStateWithLifecycle()
    val scanning by viewModel.isScanningBle.collectAsStateWithLifecycle()
    var showRationale by remember { mutableStateOf(false) }

    val requiredPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) viewModel.startBleScan()
    }

    DisposableEffect(Unit) { onDispose { viewModel.stopBleScan() } }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_bluetooth_scanner"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "ble_ctrl") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bluetooth LE scanner", style = MaterialTheme.typography.titleMedium)
                        Text("${devices.size} nearby device(s) detected", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(onClick = {
                        if (scanning) viewModel.stopBleScan()
                        else {
                            val ok = requiredPerms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
                            if (ok) viewModel.startBleScan() else showRationale = true
                        }
                    }) { Text(if (scanning) "Stop" else "Scan") }
                }
            }
        }

        if (devices.isEmpty()) {
            item(key = "ble_empty") {
                CleanEmptyState(Icons.Rounded.BluetoothSearching, "No Bluetooth devices yet", "Tap Scan to discover nearby BLE peripherals and watch their RSSI signal over time.")
            }
        } else {
            items(devices, key = { it.address }) { dev ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(dev.name, style = MaterialTheme.typography.titleMedium)
                            Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SubtleStatusChip("${dev.rssi} dBm")
                    }
                    if (dev.rssiHistory.size >= 2) {
                        Spacer(Modifier.height(6.dp))
                        val c = MaterialTheme.colorScheme.primary
                        Canvas(Modifier.fillMaxWidth().height(36.dp)) {
                            val p = Path()
                            dev.rssiHistory.forEachIndexed { i, rssi ->
                                val x = i.toFloat() / (dev.rssiHistory.size - 1) * size.width
                                val y = size.height * (1f - ((rssi + 100f) / 65f).coerceIn(0f, 1f))
                                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                            }
                            drawPath(p, c, style = Stroke(3f))
                        }
                    }
                }
            }
        }
    }

    if (showRationale) {
        PermissionRationaleDialog(
            title = "Bluetooth scan permission",
            message = "A2Z DroidHub needs Bluetooth Scan access to discover nearby BLE devices and measure their signal strength.",
            confirmLabel = "Allow",
            onConfirm = { showRationale = false; permLauncher.launch(requiredPerms) },
            onDismiss = { showRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 6. IP & DNS LEAK TEST
// -----------------------------------------------------------------------------
@Composable
fun IpDnsLeakTestScreen(
    viewModel: NetworkExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val report by viewModel.leakReport.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.runIpDnsLeakTest() }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_ip_dns_leak"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "leak_card") {
            val isGood = report.status == "GOOD"
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("IP & DNS privacy check", style = MaterialTheme.typography.titleMedium)
                    SubtleStatusChip(
                        text = report.status,
                        containerColor = if (isGood) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = if (isGood) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                Spacer(Modifier.height(10.dp))
                InfoKeyValueRow("Public IP", report.publicIp)
                InfoKeyValueRow("ISP / Network", report.isp)
                InfoKeyValueRow("Private DNS mode", report.activePrivateDnsMode)
                InfoKeyValueRow("Private DNS host", report.activePrivateDnsHost)
                InfoKeyValueRow("Encrypted DNS", report.resolverCheck)
                Spacer(Modifier.height(10.dp))
                Text(report.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = viewModel::runIpDnsLeakTest, modifier = Modifier.fillMaxWidth()) {
                    Text("Run test again")
                }
            }
        }
    }
}
