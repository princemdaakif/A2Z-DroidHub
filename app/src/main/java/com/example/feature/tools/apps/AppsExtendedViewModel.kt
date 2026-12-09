package com.example.feature.tools.apps

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppUsageLimitDao
import com.example.data.local.AppUsageLimitEntity
import com.example.feature.tools.InstalledAppRecord
import com.example.feature.tools.ToolsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@Immutable
data class TimelineAppItem(
    val packageName: String,
    val name: String,
    val versionName: String,
    val eventType: String, // Installed or Updated
    val timestampMs: Long,
    val dateGroup: String
)

@Immutable
data class DisabledAppItem(
    val packageName: String,
    val name: String,
    val isSystem: Boolean
)

@Immutable
data class DailyScreenTimeItem(
    val packageName: String,
    val appName: String,
    val minutesToday: Int
)

@Immutable
data class LanShareState(
    val isRunning: Boolean = false,
    val appName: String = "",
    val url: String = "",
    val downloadsServed: Int = 0,
    val error: String? = null
)

@HiltViewModel
class AppsExtendedViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val toolsRepository: ToolsRepository,
    private val appUsageLimitDao: AppUsageLimitDao
) : ViewModel() {

    private val _userApps = MutableStateFlow<List<InstalledAppRecord>>(emptyList())
    val userApps: StateFlow<List<InstalledAppRecord>> = _userApps.asStateFlow()

    private val _timeline = MutableStateFlow<List<TimelineAppItem>>(emptyList())
    val timeline: StateFlow<List<TimelineAppItem>> = _timeline.asStateFlow()

    private val _disabledApps = MutableStateFlow<List<DisabledAppItem>>(emptyList())
    val disabledApps: StateFlow<List<DisabledAppItem>> = _disabledApps.asStateFlow()

    private val _screenTime = MutableStateFlow<List<DailyScreenTimeItem>>(emptyList())
    val screenTime: StateFlow<List<DailyScreenTimeItem>> = _screenTime.asStateFlow()

    val usageLimits: StateFlow<List<AppUsageLimitEntity>> = appUsageLimitDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _lanShare = MutableStateFlow(LanShareState())
    val lanShare: StateFlow<LanShareState> = _lanShare.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    fun loadUserApps() {
        viewModelScope.launch {
            val all = toolsRepository.loadInstalledApps()
            _userApps.value = all.filterNot { it.isSystemApp }
        }
    }

    fun loadTimeline() {
        viewModelScope.launch {
            _timeline.value = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val fmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.US)
                pm.getInstalledPackages(0).mapNotNull { pkg ->
                    val ai = pkg.applicationInfo ?: return@mapNotNull null
                    if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
                    val updated = pkg.lastUpdateTime > pkg.firstInstallTime + 60_000L
                    val ts = maxOf(pkg.firstInstallTime, pkg.lastUpdateTime)
                    TimelineAppItem(
                        packageName = pkg.packageName,
                        name = pm.getApplicationLabel(ai).toString(),
                        versionName = pkg.versionName ?: "—",
                        eventType = if (updated) "Updated" else "Installed",
                        timestampMs = ts,
                        dateGroup = fmt.format(Date(ts))
                    )
                }.sortedByDescending { it.timestampMs }
            }
        }
    }

    fun loadDisabledApps() {
        viewModelScope.launch {
            _disabledApps.value = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
                    .filter { !it.enabled }
                    .map { ai ->
                        DisabledAppItem(
                            packageName = ai.packageName,
                            name = pm.getApplicationLabel(ai).toString(),
                            isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        )
                    }.sortedBy { it.name.lowercase() }
            }
        }
    }

    fun loadScreenTimeToday() {
        viewModelScope.launch {
            _screenTime.value = withContext(Dispatchers.IO) {
                val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                    ?: return@withContext emptyList()
                val now = System.currentTimeMillis()
                val startOfDay = now - 24L * 3600_000L
                val pm = context.packageManager
                usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now)
                    .orEmpty()
                    .groupBy { it.packageName }
                    .mapNotNull { (pkg, stats) ->
                        val totalMs = stats.sumOf { it.totalTimeInForeground }
                        val mins = (totalMs / 60_000L).toInt()
                        if (mins <= 0) return@mapNotNull null
                        val label = runCatching {
                            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                        }.getOrDefault(pkg)
                        DailyScreenTimeItem(pkg, label, mins)
                    }
                    .sortedByDescending { it.minutesToday }
                    .take(30)
            }
        }
    }

    fun saveUsageLimit(packageName: String, appName: String, limitMinutes: Int, overlayWarn: Boolean) {
        viewModelScope.launch {
            appUsageLimitDao.upsert(AppUsageLimitEntity(packageName, appName, limitMinutes.coerceIn(5, 600), overlayWarn))
        }
    }

    fun removeUsageLimit(packageName: String) {
        viewModelScope.launch { appUsageLimitDao.delete(packageName) }
    }

    fun startApkLanShare(app: InstalledAppRecord) {
        stopApkLanShare()
        val apkFile = File(app.sourceApkPath)
        if (!apkFile.exists() || !apkFile.canRead()) {
            _lanShare.value = LanShareState(error = "Cannot read APK for ${app.name}")
            return
        }
        val ip = findLocalIpv4()
        if (ip == null) {
            _lanShare.value = LanShareState(error = "Connect to Wi-Fi or hotspot first to share over LAN.")
            return
        }
        serverJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val ss = ServerSocket(0)
                serverSocket = ss
                val port = ss.localPort
                val baseUrl = "http://$ip:$port/"
                val safeName = app.name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".apk"
                _lanShare.value = LanShareState(isRunning = true, appName = app.name, url = baseUrl)

                while (isActive && !ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        client.use { sock ->
                            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                            val reqLine = reader.readLine().orEmpty()
                            val out = sock.getOutputStream()
                            if (reqLine.startsWith("GET /download")) {
                                val header = "HTTP/1.1 200 OK\r\n" +
                                    "Content-Type: application/vnd.android.package-archive\r\n" +
                                    "Content-Disposition: attachment; filename=\"$safeName\"\r\n" +
                                    "Content-Length: ${apkFile.length()}\r\n" +
                                    "Connection: close\r\n\r\n"
                                out.write(header.toByteArray())
                                apkFile.inputStream().use { it.copyTo(out) }
                                out.flush()
                                _lanShare.value = _lanShare.value.copy(downloadsServed = _lanShare.value.downloadsServed + 1)
                            } else {
                                val html = """
                                    <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                                    <title>${app.name} - A2Z DroidHub</title>
                                    <style>body{font-family:sans-serif;max-width:480px;margin:40px auto;padding:16px;text-align:center}
                                    a.btn{display:inline-block;padding:14px 24px;background:#006A6A;color:#fff;text-decoration:none;border-radius:12px;font-weight:600}</style></head>
                                    <body><h2>${app.name}</h2><p>Version ${app.versionName}</p>
                                    <a class="btn" href="/download">Download APK</a>
                                    <p style="color:#666;font-size:13px;margin-top:24px">Shared locally via A2Z DroidHub</p></body></html>
                                """.trimIndent().toByteArray()
                                val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${html.size}\r\nConnection: close\r\n\r\n"
                                out.write(header.toByteArray())
                                out.write(html)
                                out.flush()
                            }
                        }
                    }
                }
            }.onFailure { err ->
                _lanShare.value = LanShareState(error = err.localizedMessage ?: "LAN share error")
            }
        }
    }

    fun stopApkLanShare() {
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _lanShare.value = LanShareState()
    }

    override fun onCleared() {
        stopApkLanShare()
        super.onCleared()
    }

    private fun findLocalIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress
    }.getOrNull()
}
