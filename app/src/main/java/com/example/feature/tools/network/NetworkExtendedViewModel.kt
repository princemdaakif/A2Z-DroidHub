package com.example.feature.tools.network

import android.Manifest
import android.annotation.SuppressLint
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserSettings
import com.example.feature.tools.ToolsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

@Immutable
data class WifiApRecord(
    val ssid: String,
    val bssid: String,
    val frequencyMhz: Int,
    val channel: Int,
    val band: String, // "2.4 GHz" or "5 GHz"
    val levelDbm: Int
)

@Immutable
data class AppDataUsageItem(
    val uid: Int,
    val appName: String,
    val mobileBytes: Long,
    val wifiBytes: Long
) {
    val totalBytes: Long get() = mobileBytes + wifiBytes
}

@Immutable
data class DataUsageSummary(
    val mobileTotalBytes: Long = 0L,
    val wifiTotalBytes: Long = 0L,
    val dailyMobileBytes: List<Long> = emptyList(),
    val perApp: List<AppDataUsageItem> = emptyList()
)

@Immutable
data class DnsRecordResult(val type: String, val value: String, val ttl: Int)

@Immutable
data class SslCertReport(
    val subject: String,
    val issuer: String,
    val validFrom: String,
    val validUntil: String,
    val daysRemaining: Long,
    val chainSummary: List<String>
)

@Immutable
data class BleDeviceRecord(
    val name: String,
    val address: String,
    val rssi: Int,
    val rssiHistory: List<Int> = emptyList()
)

@Immutable
data class LeakTestReport(
    val publicIp: String = "—",
    val isp: String = "—",
    val activePrivateDnsMode: String = "—",
    val activePrivateDnsHost: String = "—",
    val resolverCheck: String = "—",
    val status: String = "IDLE", // IDLE, GOOD, WARNING
    val detail: String = ""
)

@HiltViewModel
class NetworkExtendedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    val toolsRepository: ToolsRepository,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _wifiAps = MutableStateFlow<List<WifiApRecord>>(emptyList())
    val wifiAps: StateFlow<List<WifiApRecord>> = _wifiAps.asStateFlow()

    private val _best24Channel = MutableStateFlow(1)
    val best24Channel: StateFlow<Int> = _best24Channel.asStateFlow()

    private val _dataUsage = MutableStateFlow(DataUsageSummary())
    val dataUsage: StateFlow<DataUsageSummary> = _dataUsage.asStateFlow()

    private val _traceHops = MutableStateFlow<List<String>>(emptyList())
    val traceHops: StateFlow<List<String>> = _traceHops.asStateFlow()

    private val _dnsRecords = MutableStateFlow<List<DnsRecordResult>>(emptyList())
    val dnsRecords: StateFlow<List<DnsRecordResult>> = _dnsRecords.asStateFlow()

    private val _whoisText = MutableStateFlow("")
    val whoisText: StateFlow<String> = _whoisText.asStateFlow()

    private val _sslReport = MutableStateFlow<SslCertReport?>(null)
    val sslReport: StateFlow<SslCertReport?> = _sslReport.asStateFlow()

    private val _bleDevices = MutableStateFlow<List<BleDeviceRecord>>(emptyList())
    val bleDevices: StateFlow<List<BleDeviceRecord>> = _bleDevices.asStateFlow()

    private val _isScanningBle = MutableStateFlow(false)
    val isScanningBle: StateFlow<Boolean> = _isScanningBle.asStateFlow()

    private val _leakReport = MutableStateFlow(LeakTestReport())
    val leakReport: StateFlow<LeakTestReport> = _leakReport.asStateFlow()

    private var activeScanCallback: ScanCallback? = null

    @SuppressLint("MissingPermission")
    fun scanWifiAnalyzer() {
        viewModelScope.launch {
            val aps = withContext(Dispatchers.IO) {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                    ?: return@withContext emptyList()
                @Suppress("DEPRECATION")
                runCatching { wm.startScan() }
                val list = runCatching { wm.scanResults.orEmpty() }.getOrDefault(emptyList())
                list.map { sr ->
                    val freq = sr.frequency
                    val band = if (freq >= 4900) "5 GHz" else "2.4 GHz"
                    val ch = freqToChannel(freq)
                    @Suppress("DEPRECATION")
                    val ssid = sr.SSID.orEmpty().ifBlank { "<Hidden SSID>" }
                    WifiApRecord(ssid, sr.BSSID.orEmpty(), freq, ch, band, sr.level)
                }.sortedByDescending { it.levelDbm }
            }
            _wifiAps.value = aps
            // Pick least congested non-overlapping 2.4 GHz channel (1, 6, or 11)
            val counts = mapOf(
                1 to aps.count { it.band == "2.4 GHz" && it.channel in 1..3 },
                6 to aps.count { it.band == "2.4 GHz" && it.channel in 4..8 },
                11 to aps.count { it.band == "2.4 GHz" && it.channel in 9..13 }
            )
            _best24Channel.value = counts.minByOrNull { it.value }?.key ?: 1
        }
    }

    @SuppressLint("MissingPermission")
    fun loadDataUsage() {
        viewModelScope.launch {
            _dataUsage.value = withContext(Dispatchers.IO) {
                val nsm = context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
                    ?: return@withContext DataUsageSummary()
                val now = System.currentTimeMillis()
                val cal = Calendar.getInstance().apply {
                    set(Calendar.DAY_OF_MONTH, settings.value.dataUsageCycleStartDay.coerceIn(1, 28))
                    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
                    if (timeInMillis > now) add(Calendar.MONTH, -1)
                }
                val startMs = cal.timeInMillis

                val mobileTotal = runCatching {
                    @Suppress("DEPRECATION")
                    val b = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, startMs, now)
                    b.rxBytes + b.txBytes
                }.getOrDefault(0L)

                val wifiTotal = runCatching {
                    @Suppress("DEPRECATION")
                    val b = nsm.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, startMs, now)
                    b.rxBytes + b.txBytes
                }.getOrDefault(0L)

                val daily = (6 downTo 0).map { d ->
                    val dEnd = now - d * 86_400_000L
                    val dStart = dEnd - 86_400_000L
                    runCatching {
                        @Suppress("DEPRECATION")
                        val b = nsm.querySummaryForDevice(ConnectivityManager.TYPE_WIFI, null, dStart, dEnd)
                        @Suppress("DEPRECATION")
                        val m = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, dStart, dEnd)
                        b.rxBytes + b.txBytes + m.rxBytes + m.txBytes
                    }.getOrDefault(0L)
                }

                val uidMap = mutableMapOf<Int, Pair<Long, Long>>()
                @Suppress("DEPRECATION")
                collectUidStats(nsm, ConnectivityManager.TYPE_MOBILE, startMs, now) { uid, bytes ->
                    val prev = uidMap[uid] ?: (0L to 0L)
                    uidMap[uid] = (prev.first + bytes) to prev.second
                }
                @Suppress("DEPRECATION")
                collectUidStats(nsm, ConnectivityManager.TYPE_WIFI, startMs, now) { uid, bytes ->
                    val prev = uidMap[uid] ?: (0L to 0L)
                    uidMap[uid] = prev.first to (prev.second + bytes)
                }

                val pm = context.packageManager
                val apps = uidMap.entries.mapNotNull { (uid, pair) ->
                    if (pair.first + pair.second < 10_000L) return@mapNotNull null
                    val pkg = pm.getPackagesForUid(uid)?.firstOrNull()
                    val label = if (pkg != null) {
                        runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                    } else "System UID $uid"
                    AppDataUsageItem(uid, label, pair.first, pair.second)
                }.sortedByDescending { it.totalBytes }.take(25)

                DataUsageSummary(mobileTotal, wifiTotal, daily, apps)
            }
        }
    }

    private fun collectUidStats(
        nsm: NetworkStatsManager,
        type: Int,
        start: Long,
        end: Long,
        onUid: (Int, Long) -> Unit
    ) {
        runCatching {
            val stats = nsm.querySummary(type, null, start, end)
            val bucket = NetworkStats.Bucket()
            while (stats.hasNextBucket()) {
                stats.getNextBucket(bucket)
                onUid(bucket.uid, bucket.rxBytes + bucket.txBytes)
            }
            stats.close()
        }
    }

    fun updateDataUsageConfig(cycleDay: Int, limitGb: Float) {
        viewModelScope.launch {
            preferencesRepository.setDataUsageConfig(cycleDay, limitGb)
            loadDataUsage()
        }
    }

    fun runTracerouteAndDns(host: String) {
        val clean = host.trim().removePrefix("https://").removePrefix("http://").substringBefore("/")
        if (clean.isBlank()) return
        viewModelScope.launch {
            _traceHops.value = listOf("Resolving $clean…")
            _dnsRecords.value = emptyList()
            withContext(Dispatchers.IO) {
                val hops = mutableListOf<String>()
                runCatching {
                    val addrs = InetAddress.getAllByName(clean)
                    addrs.forEachIndexed { idx, a ->
                        val t0 = System.currentTimeMillis()
                        val ok = runCatching {
                            Socket().use { s -> s.connect(InetSocketAddress(a, 443), 1500) }
                            true
                        }.getOrDefault(false)
                        val rtt = System.currentTimeMillis() - t0
                        hops += "Endpoint ${idx + 1}: ${a.hostAddress} (${if (ok) "${rtt} ms TCP/443" else "timeout"})"
                    }
                    // Attempt standard Android ping with incremental TTL for hop discovery where allowed
                    for (ttl in 1..6) {
                        val proc = runCatching {
                            Runtime.getRuntime().exec(arrayOf("/system/bin/ping", "-c", "1", "-t", "$ttl", "-W", "1", clean))
                        }.getOrNull() ?: break
                        val out = proc.inputStream.bufferedReader().readText()
                        proc.waitFor()
                        val from = Regex("From ([^\\s:]+)").find(out)?.groupValues?.getOrNull(1)
                        val time = Regex("time=([0-9.]+)\\s*ms").find(out)?.groupValues?.getOrNull(1)
                        if (from != null) hops += "Hop $ttl: $from"
                        else if (time != null) {
                            hops += "Hop $ttl: $clean ($time ms — reached)"
                            break
                        }
                    }
                }.onFailure { hops += "Trace error: ${it.localizedMessage}" }
                _traceHops.value = hops

                val records = mutableListOf<DnsRecordResult>()
                listOf("A", "AAAA", "MX", "TXT", "NS").forEach { type ->
                    runCatching {
                        val req = Request.Builder()
                            .url("https://cloudflare-dns.com/dns-query?name=$clean&type=$type")
                            .header("Accept", "application/dns-json")
                            .build()
                        okHttpClient.newCall(req).execute().use { resp ->
                            val body = resp.body?.string().orEmpty()
                            val arr = JSONObject(body).optJSONArray("Answer")
                            if (arr != null) {
                                for (i in 0 until arr.length()) {
                                    val o = arr.getJSONObject(i)
                                    records += DnsRecordResult(type, o.optString("data"), o.optInt("TTL"))
                                }
                            }
                        }
                    }
                }
                _dnsRecords.value = records
            }
        }
    }

    fun runWhoisAndSsl(domain: String) {
        val clean = domain.trim().removePrefix("https://").removePrefix("http://").substringBefore("/").lowercase()
        if (clean.isBlank()) return
        viewModelScope.launch {
            _whoisText.value = "Querying WHOIS for $clean…"
            _sslReport.value = null
            withContext(Dispatchers.IO) {
                // 1. WHOIS over TCP port 43 (IANA referral -> registrar server)
                val whois = runCatching {
                    val iana = queryWhoisServer("whois.iana.org", clean)
                    val refer = iana.lineSequence().firstOrNull { it.startsWith("refer:", ignoreCase = true) }
                        ?.substringAfter(":")?.trim()
                    val full = if (!refer.isNullOrBlank()) queryWhoisServer(refer, clean) else iana
                    full.lineSequence()
                        .filter { it.isNotBlank() && !it.startsWith("%") && !it.startsWith(">>>") }
                        .take(32)
                        .joinToString("\n")
                }.getOrElse { "WHOIS lookup failed: ${it.localizedMessage}" }
                _whoisText.value = whois

                // 2. SSL Certificate Inspector via SSLSocket
                val certReport = runCatching {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    val socket = factory.createSocket() as SSLSocket
                    socket.connect(InetSocketAddress(clean, 443), 4000)
                    socket.soTimeout = 4000
                    socket.startHandshake()
                    val certs = socket.session.peerCertificates.filterIsInstance<X509Certificate>()
                    socket.close()
                    val leaf = certs.first()
                    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val daysLeft = ((leaf.notAfter.time - Date().time) / 86_400_000L)
                    SslCertReport(
                        subject = leaf.subjectX500Principal.name,
                        issuer = leaf.issuerX500Principal.name,
                        validFrom = fmt.format(leaf.notBefore),
                        validUntil = fmt.format(leaf.notAfter),
                        daysRemaining = daysLeft,
                        chainSummary = certs.mapIndexed { idx, c -> "${idx + 1}. ${c.subjectX500Principal.name}" }
                    )
                }.getOrNull()
                _sslReport.value = certReport
            }
        }
    }

    private fun queryWhoisServer(server: String, query: String): String {
        Socket().use { sock ->
            sock.connect(InetSocketAddress(server, 43), 4000)
            sock.soTimeout = 4000
            sock.getOutputStream().write("$query\r\n".toByteArray())
            sock.getOutputStream().flush()
            return BufferedReader(InputStreamReader(sock.getInputStream())).readText()
        }
    }

    @SuppressLint("MissingPermission")
    fun startBleScan() {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return
        val adapter = bm.adapter ?: return
        if (!adapter.isEnabled) return
        val scanner = adapter.bluetoothLeScanner ?: return
        stopBleScan()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val addr = result.device?.address ?: return
                val name = runCatching { result.device?.name }.getOrNull().orEmpty().ifBlank { "BLE Device" }
                val rssi = result.rssi
                val current = _bleDevices.value.toMutableList()
                val idx = current.indexOfFirst { it.address == addr }
                if (idx >= 0) {
                    val prev = current[idx]
                    current[idx] = prev.copy(name = if (name != "BLE Device") name else prev.name, rssi = rssi, rssiHistory = (prev.rssiHistory + rssi).takeLast(24))
                } else {
                    current.add(BleDeviceRecord(name, addr, rssi, listOf(rssi)))
                }
                _bleDevices.value = current.sortedByDescending { it.rssi }
            }
        }
        activeScanCallback = cb
        runCatching {
            scanner.startScan(cb)
            _isScanningBle.value = true
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBleScan() {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val cb = activeScanCallback
        if (cb != null) {
            runCatching { bm?.adapter?.bluetoothLeScanner?.stopScan(cb) }
            activeScanCallback = null
        }
        _isScanningBle.value = false
    }

    fun runIpDnsLeakTest() {
        viewModelScope.launch {
            _leakReport.value = LeakTestReport(status = "RUNNING", detail = "Checking public IP & Private DNS…")
            val report = withContext(Dispatchers.IO) {
                val ipDto = toolsRepository.fetchPublicIpInfo().getOrNull()
                val mode = runCatching { Settings.Global.getString(context.contentResolver, "private_dns_mode") }.getOrNull() ?: "opportunistic"
                val host = runCatching { Settings.Global.getString(context.contentResolver, "private_dns_specifier") }.getOrNull().orEmpty()
                val dohReachable = runCatching {
                    val req = Request.Builder()
                        .url("https://cloudflare-dns.com/dns-query?name=whoami.cloudflare&type=TXT")
                        .header("Accept", "application/dns-json")
                        .build()
                    okHttpClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)

                val isProtected = mode == "hostname" && host.isNotBlank()
                LeakTestReport(
                    publicIp = ipDto?.ip ?: "Offline",
                    isp = ipDto?.connection?.isp ?: ipDto?.connection?.org ?: "Unavailable",
                    activePrivateDnsMode = mode,
                    activePrivateDnsHost = host.ifBlank { "None (Automatic/Off)" },
                    resolverCheck = if (dohReachable) "Encrypted DNS reachable" else "Offline / blocked",
                    status = if (isProtected) "GOOD" else "WARNING",
                    detail = if (isProtected) {
                        "System Private DNS is active using $host — DNS queries are encrypted over TLS."
                    } else {
                        "No custom Private DNS hostname is active. Set a Private DNS provider to prevent ISP DNS snooping."
                    }
                )
            }
            _leakReport.value = report
        }
    }

    override fun onCleared() {
        stopBleScan()
        super.onCleared()
    }

    private fun freqToChannel(freq: Int): Int = when {
        freq == 2484 -> 14
        freq in 2412..2472 -> (freq - 2407) / 5
        freq in 5170..5825 -> (freq - 5000) / 5
        else -> 0
    }
}
