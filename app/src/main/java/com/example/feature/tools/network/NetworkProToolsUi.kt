package com.example.feature.tools.network

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.DnsRuleEntity
import com.example.data.local.UserSettings
import com.example.feature.tools.InstalledAppRecord
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

// -----------------------------------------------------------------------------
// 1. LOCAL AD & TRACKER BLOCKER (Local-only VpnService)
// -----------------------------------------------------------------------------
@Composable
fun LocalAdBlockVpnSection(
    settings: UserSettings,
    rules: List<DnsRuleEntity>,
    installedApps: List<InstalledAppRecord>,
    onToggleVpn: (Boolean) -> Unit,
    onAddAllowDomain: (String) -> Unit,
    onDeleteRule: (String) -> Unit,
    onUpdateExcludedApps: (Set<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var allowInput by remember { mutableStateOf("") }
    var showAppExclude by remember { mutableStateOf(false) }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            onToggleVpn(true)
            LocalAdBlockVpnService.start(context)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_local_vpn_blocker"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "vpn_hero") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Local ad & tracker blocker", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "100% on-device DNS filter via Android VpnService. Zero traffic goes to any DroidHub server.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.adBlockVpnEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                val prepIntent = VpnService.prepare(context)
                                if (prepIntent != null) {
                                    vpnPrepareLauncher.launch(prepIntent)
                                } else {
                                    onToggleVpn(true)
                                    LocalAdBlockVpnService.start(context)
                                }
                            } else {
                                onToggleVpn(false)
                                LocalAdBlockVpnService.stop(context)
                            }
                        },
                        modifier = Modifier.testTag("vpn_blocker_switch")
                    )
                }
                Spacer(Modifier.height(10.dp))
                InfoKeyValueRow("Queries blocked", settings.vpnBlockedCount.toString())
                InfoKeyValueRow("Allowlisted domains", rules.count { it.ruleType == "ALLOW" }.toString())
                InfoKeyValueRow("Excluded apps", settings.vpnExcludedPackages.size.toString())
            }
        }

        item(key = "vpn_allowlist") {
            CleanCard {
                Text("Domain allowlist", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = allowInput,
                        onValueChange = { allowInput = it },
                        placeholder = { Text("example.com") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        enabled = allowInput.contains('.'),
                        onClick = {
                            onAddAllowDomain(allowInput.trim().lowercase())
                            allowInput = ""
                        }
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Allow")
                    }
                }
                if (rules.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    rules.forEach { rule ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(rule.domain, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            SubtleStatusChip(rule.ruleType)
                            IconButton(onClick = { onDeleteRule(rule.domain) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove rule")
                            }
                        }
                    }
                }
            }
        }

        item(key = "vpn_exclude_toggle") {
            CleanCard(onClick = { showAppExclude = !showAppExclude }) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Per-app exclude list", style = MaterialTheme.typography.titleMedium)
                        Text("Bypass local DNS filtering for selected apps", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SubtleStatusChip(if (showAppExclude) "Hide" else "Choose")
                }
            }
        }

        if (showAppExclude) {
            val userApps = installedApps.filter { !it.isSystemApp && it.packageName != context.packageName }
            items(userApps, key = { it.packageName }) { app ->
                val excluded = app.packageName in settings.vpnExcludedPackages
                CleanCard(onClick = {
                    val next = if (excluded) settings.vpnExcludedPackages - app.packageName else settings.vpnExcludedPackages + app.packageName
                    onUpdateExcludedApps(next)
                }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(
                            checked = excluded,
                            onCheckedChange = { chk ->
                                val next = if (chk) settings.vpnExcludedPackages + app.packageName else settings.vpnExcludedPackages - app.packageName
                                onUpdateExcludedApps(next)
                            }
                        )
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 2. WI-FI INFO
// -----------------------------------------------------------------------------
private data class WifiDetailSnapshot(
    val connected: Boolean = false,
    val signalDbm: Int? = null,
    val band: String = "Unavailable",
    val channel: String = "Unavailable",
    val linkSpeedMbps: Int = 0,
    val rxSpeedMbps: Int? = null,
    val txSpeedMbps: Int? = null,
    val ipAddress: String = "Unavailable",
    val gateway: String = "Unavailable",
    val dnsServers: String = "Unavailable"
)

@Composable
fun WifiInfoSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var info by remember { mutableStateOf(readWifiSnapshot(context)) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_wifi_info"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wifi_card") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(if (info.connected) "Wi-Fi connected" else "Wi-Fi disconnected", style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = { info = readWifiSnapshot(context) }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Wi-Fi info")
                    }
                }
                Spacer(Modifier.height(8.dp))
                InfoKeyValueRow("Signal strength", info.signalDbm?.let { "$it dBm (${signalQuality(it)})" } ?: "Not reported")
                InfoKeyValueRow("Frequency band", info.band)
                InfoKeyValueRow("Channel", info.channel)
                InfoKeyValueRow("Link speed", if (info.linkSpeedMbps > 0) "${info.linkSpeedMbps} Mbps" else "Unavailable")
                info.rxSpeedMbps?.let { InfoKeyValueRow("Max Rx link", "$it Mbps") }
                info.txSpeedMbps?.let { InfoKeyValueRow("Max Tx link", "$it Mbps") }
                InfoKeyValueRow("Local IPv4", info.ipAddress)
                InfoKeyValueRow("Gateway", info.gateway)
                InfoKeyValueRow("DNS servers", info.dnsServers)
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun readWifiSnapshot(context: Context): WifiDetailSnapshot {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    val active = cm?.activeNetwork
    val caps = active?.let { cm.getNetworkCapabilities(it) }
    val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    if (!isWifi) return WifiDetailSnapshot(connected = false)

    val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    val conn = runCatching { wm?.connectionInfo }.getOrNull()
    val freq = conn?.frequency ?: 0
    val band = when {
        freq in 2400..2500 -> "2.4 GHz ($freq MHz)"
        freq in 4900..5900 -> "5 GHz ($freq MHz)"
        freq in 5925..7125 -> "6 GHz ($freq MHz)"
        else -> "Not reported"
    }
    val channel = when {
        freq in 2412..2472 -> "Ch ${(freq - 2407) / 5}"
        freq == 2484 -> "Ch 14"
        freq in 5180..5885 -> "Ch ${(freq - 5000) / 5}"
        freq in 5955..7115 -> "Ch ${(freq - 5950) / 5}"
        else -> "Not reported"
    }
    val linkProps = active?.let { cm.getLinkProperties(it) }
    val ipv4 = linkProps?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address }?.hostAddress ?: resolveLocalIpv4()
    val gateway = linkProps?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }?.gateway?.hostAddress ?: "Unavailable"
    val dns = linkProps?.dnsServers?.mapNotNull { it.hostAddress }?.joinToString(", ").orEmpty().ifBlank { "System default" }

    val rssi = conn?.rssi?.takeIf { it in -120..-1 }
    val rx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) conn?.rxLinkSpeedMbps?.takeIf { it > 0 } else null
    val tx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) conn?.txLinkSpeedMbps?.takeIf { it > 0 } else null

    return WifiDetailSnapshot(
        connected = true,
        signalDbm = rssi,
        band = band,
        channel = channel,
        linkSpeedMbps = conn?.linkSpeed ?: 0,
        rxSpeedMbps = rx,
        txSpeedMbps = tx,
        ipAddress = ipv4,
        gateway = gateway,
        dnsServers = dns
    )
}

private fun signalQuality(dbm: Int): String = when {
    dbm >= -55 -> "Excellent"
    dbm >= -70 -> "Good"
    dbm >= -85 -> "Fair"
    else -> "Weak"
}

// -----------------------------------------------------------------------------
// 3. WI-FI QR SHARE
// -----------------------------------------------------------------------------
@Composable
fun WifiQrShareSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var ssid by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var security by remember { mutableStateOf("WPA") }

    val payload = remember(ssid, password, security) {
        if (ssid.isBlank()) ""
        else "WIFI:T:$security;S:${escapeWifiQr(ssid)};P:${if (security == "nopass") "" else escapeWifiQr(password)};;"
    }
    val qrBitmap = remember(payload) {
        if (payload.isBlank()) null else buildQrBitmap(payload)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_wifi_qr"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wifi_qr_card") {
            CleanCard {
                Text("Generate Wi-Fi QR code", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android keeps saved Wi-Fi passwords private from third-party apps. Enter your network name & password below, or tap 'Open System Wi-Fi Settings' to use Android's built-in QR share.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Wi-Fi network name (SSID)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("WPA" to "WPA/WPA2/WPA3", "WEP" to "WEP", "nopass" to "Open").forEach { (key, label) ->
                        FilterChip(
                            selected = security == key,
                            onClick = { security = key },
                            label = { Text(label) }
                        )
                    }
                }
                if (security != "nopass") {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Wi-Fi password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (qrBitmap != null) {
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Wi-Fi QR code",
                            modifier = Modifier
                                .size(210.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .padding(10.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open System Wi-Fi Settings")
                }
            }
        }
    }
}

private fun escapeWifiQr(v: String): String =
    v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")

// -----------------------------------------------------------------------------
// 4. NETWORK SCANNER (LOCAL SUBNET DISCOVERY + TCP PORT SCAN)
// -----------------------------------------------------------------------------
private data class DiscoveredHost(
    val ip: String,
    val hostname: String,
    val latencyMs: Long,
    val openPorts: List<Int> = emptyList()
)

@Composable
fun NetworkScannerSection(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val localIp = remember { resolveLocalIpv4() }
    var isScanning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var hosts by remember { mutableStateOf<List<DiscoveredHost>>(emptyList()) }
    var portScanningIp by remember { mutableStateOf<String?>(null) }

    fun scanSubnet() {
        if (isScanning || !localIp.contains('.')) return
        val prefix = localIp.substringBeforeLast('.')
        scope.launch {
            isScanning = true
            progress = 0f
            hosts = emptyList()
            val found = withContext(Dispatchers.IO) {
                val results = mutableListOf<DiscoveredHost>()
                val batchSize = 32
                for (start in 1..254 step batchSize) {
                    val end = (start + batchSize - 1).coerceAtMost(254)
                    val batch = coroutineScope {
                        (start..end).map { octet ->
                            async {
                                val ip = "$prefix.$octet"
                                val t0 = System.nanoTime()
                                val reachable = runCatching {
                                    InetAddress.getByName(ip).isReachable(220)
                                }.getOrDefault(false) || probePort(ip, 80, 140) || probePort(ip, 443, 140)
                                if (reachable) {
                                    val ms = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                                    val hostName = runCatching {
                                        val h = InetAddress.getByName(ip).canonicalHostName
                                        if (h == ip) "Local device" else h
                                    }.getOrDefault("Local device")
                                    DiscoveredHost(ip, hostName, ms)
                                } else null
                            }
                        }.awaitAll().filterNotNull()
                    }
                    results.addAll(batch)
                    withContext(Dispatchers.Main) {
                        progress = end / 254f
                        hosts = results.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
                    }
                }
                results
            }
            hosts = found.sortedBy { it.ip.substringAfterLast('.').toIntOrNull() ?: 0 }
            isScanning = false
            progress = 1f
        }
    }

    fun scanPortsForHost(targetIp: String) {
        if (portScanningIp != null) return
        scope.launch {
            portScanningIp = targetIp
            val commonPorts = listOf(22, 53, 80, 443, 445, 554, 3389, 5000, 8080, 8088)
            val open = withContext(Dispatchers.IO) {
                coroutineScope {
                    commonPorts.map { port ->
                        async { if (probePort(targetIp, port, 320)) port else null }
                    }.awaitAll().filterNotNull().sorted()
                }
            }
            hosts = hosts.map { if (it.ip == targetIp) it.copy(openPorts = open) else it }
            portScanningIp = null
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_network_scanner"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "net_scan_hdr") {
            CleanCard {
                Text("Local network scanner", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Scan devices on your own Wi-Fi subnet ($localIp/24). Only use on networks you own or have permission to inspect.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = ::scanSubnet,
                    enabled = !isScanning && localIp.contains('.'),
                    modifier = Modifier.fillMaxWidth().testTag("net_scan_start_btn")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isScanning) "Scanning subnet…" else "Scan local Wi-Fi")
                }
                if (isScanning) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
            }
        }

        if (hosts.isEmpty() && !isScanning) {
            item(key = "net_scan_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Lan,
                    title = "No hosts scanned yet",
                    subtitle = "Tap Scan local Wi-Fi to discover active devices on your subnet."
                )
            }
        } else {
            items(hosts, key = { it.ip }) { host ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(host.ip, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${host.hostname} · ${host.latencyMs} ms",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (host.openPorts.isNotEmpty()) {
                                Text(
                                    "Open ports: ${host.openPorts.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        FilledTonalButton(
                            enabled = portScanningIp == null,
                            onClick = { scanPortsForHost(host.ip) }
                        ) {
                            if (portScanningIp == host.ip) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Ports")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun probePort(ip: String, port: Int, timeoutMs: Int): Boolean = runCatching {
    Socket().use { s ->
        s.connect(InetSocketAddress(ip, port), timeoutMs)
        true
    }
}.getOrDefault(false)

fun resolveLocalIpv4(): String = runCatching {
    NetworkInterface.getNetworkInterfaces()?.toList()
        ?.filter { it.isUp && !it.isLoopback }
        ?.flatMap { it.inetAddresses.toList() }
        ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        ?.hostAddress ?: "Unavailable"
}.getOrDefault("Unavailable")

fun buildQrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    for (x in 0 until sizePx) {
        for (y in 0 until sizePx) {
            bmp.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    bmp
}.getOrNull()
