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
import kotlinx.coroutines.flow.catch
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
    val port: Int = 0,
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
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val lanShare: StateFlow<LanShareState> = ApkLanShareController.state

    fun loadUserApps() {
        viewModelScope.launch {
            val all = runCatching { toolsRepository.loadInstalledApps() }.getOrDefault(emptyList())
            _userApps.value = all.filterNot { it.isSystemApp }
        }
    }

    fun loadTimeline() {
        viewModelScope.launch {
            _timeline.value = withContext(Dispatchers.IO) {
                runCatching {
                    val pm = context.packageManager
                    val fmt = SimpleDateFormat("EEE, MMM d, yyyy", Locale.US)
                    pm.getInstalledPackages(0).mapNotNull { pkg ->
                        val ai = pkg.applicationInfo ?: return@mapNotNull null
                        if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return@mapNotNull null
                        val updated = pkg.lastUpdateTime > pkg.firstInstallTime + 60_000L
                        val ts = maxOf(pkg.firstInstallTime, pkg.lastUpdateTime)
                        TimelineAppItem(
                            packageName = pkg.packageName,
                            name = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(pkg.packageName),
                            versionName = pkg.versionName ?: "—",
                            eventType = if (updated) "Updated" else "Installed",
                            timestampMs = ts,
                            dateGroup = fmt.format(Date(ts))
                        )
                    }.sortedByDescending { it.timestampMs }
                }.getOrDefault(emptyList())
            }
        }
    }

    fun loadDisabledApps() {
        viewModelScope.launch {
            _disabledApps.value = withContext(Dispatchers.IO) {
                runCatching {
                    val pm = context.packageManager
                    pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
                        .filter { !it.enabled }
                        .map { ai ->
                            DisabledAppItem(
                                packageName = ai.packageName,
                                name = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName),
                                isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                            )
                        }.sortedBy { it.name.lowercase() }
                }.getOrDefault(emptyList())
            }
        }
    }

    fun loadScreenTimeToday() {
        viewModelScope.launch {
            _screenTime.value = withContext(Dispatchers.IO) {
                runCatching {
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
                }.getOrDefault(emptyList())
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
        val apkFile = File(app.sourceApkPath)
        if (!apkFile.exists() || !apkFile.canRead()) {
            ApkLanShareController.reportError("Cannot read APK for ${app.name}")
            return
        }
        val snap = com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
        if (snap.preferred == null) {
            ApkLanShareController.reportError("Connect to Wi-Fi, turn on Hotspot, or plug in USB tethering first.")
            return
        }
        ApkLanShareService.start(context, app)
    }

    fun stopApkLanShare() {
        ApkLanShareService.stop(context)
    }
}
