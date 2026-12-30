package com.example.feature.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.ClipboardDao
import com.example.data.local.ClipboardEntryEntity
import com.example.data.local.DnsRuleDao
import com.example.data.local.DnsRuleEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ThermalLogDao
import com.example.data.local.ThermalLogEntity
import com.example.data.local.UserSettings
import com.example.data.remote.IpWhoIsDto
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.home.formatBytes
import com.example.feature.tools.device.LiveOverlayService
import com.example.feature.tools.device.ThermalMonitorService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

enum class ToolCategory(
    val title: String,
    val isHero: Boolean = false
) {
    TRANSFER_SHARE("Transfer and Share", isHero = true),
    APPS_PACKAGES("Apps & Manager", isHero = true),
    NETWORK_PRIVACY("Network and Privacy", isHero = true),
    DEVICE_HEALTH("Device and Health"),
    BATTERY_POWER("Battery and Power"),
    STORAGE_CLEANER("Storage and Cleaner"),
    MEDIA_DOWNLOADER("Media and Downloader"),
    AUTOMATION_GAMING("Automation and Gaming"),
    PRO_SHIZUKU("Pro (Shizuku)"),
    ROOT_SUPERUSER("Root & LSPosed"),
    CUSTOMIZE("Customize"),
    UTILITIES("Utilities");

    companion object {
        fun fromRouteOrName(raw: String): ToolCategory {
            val direct = entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
            if (direct != null) return direct
            return when (raw.uppercase()) {
                "DEVICE" -> DEVICE_HEALTH
                "BATTERY_CHARGING" -> BATTERY_POWER
                "APPS" -> APPS_PACKAGES
                "STORAGE_FILES" -> STORAGE_CLEANER
                "MEDIA_CAMERA" -> MEDIA_DOWNLOADER
                "AUTOMATION" -> AUTOMATION_GAMING
                "ROOT" -> ROOT_SUPERUSER
                else -> DEVICE_HEALTH
            }
        }
    }
}

enum class ToolSection(
    val title: String,
    val subtitle: String,
    val category: ToolCategory?
) {
    HUB("Tools", "Device, battery, app, network, storage, media & utility tools", null),

    // DEVICE AND HEALTH
    PHONE_HEALTH("Phone health check", "One-tap score with pass, warning & fail breakdown", ToolCategory.DEVICE_HEALTH),
    USED_PHONE_CHECKER("Used-phone checker", "Buyer inspection report & storage speed benchmark", ToolCategory.DEVICE_HEALTH),
    HARDWARE("Hardware tests", "Display, touch, speaker, mic, vibration, torch & proximity", ToolCategory.DEVICE_HEALTH),
    SENSOR_VIEWER("Sensor viewer", "All hardware sensors with live telemetry readings", ToolCategory.DEVICE_HEALTH),
    LIVE_OVERLAY("Live overlay", "Draggable CPU, RAM, Battery & FPS floating window", ToolCategory.AUTOMATION_GAMING),
    EXPORT_DEVICE("Export device info", "Share clean text report or high-res spec image", ToolCategory.DEVICE_HEALTH),

    // BATTERY AND POWER
    BATTERY_TOOLS("Battery tools", "Live battery telemetry & charge/temperature alerts", ToolCategory.BATTERY_POWER),
    CHARGER_TESTER("Charger tester", "Live 1s voltage, current, wattage graph & rating", ToolCategory.BATTERY_POWER),
    THERMAL_LOG("Thermal log", "Minute-by-minute temperature timeline & hottest moments", ToolCategory.BATTERY_POWER),

    // APPS AND PACKAGES
    APP_MANAGER("App Manager", "Inspect installed apps, extract or share APKs", ToolCategory.APPS_PACKAGES),
    BACKGROUND_APPS("Background app monitor", "Usage stats, standby buckets & quick App Info", ToolCategory.APPS_PACKAGES),
    APK_BACKUP("APK backup", "Back up base + split APKs locally & restore anytime", ToolCategory.APPS_PACKAGES),
    SPLIT_INSTALLER("APK / Split APK installer", "Install local .apk, .apks & .xapk bundles", ToolCategory.APPS_PACKAGES),

    // NETWORK AND PRIVACY
    PRIVATE_DNS("Private DNS", "11 ad-blocking & privacy DNS providers + speed test", ToolCategory.NETWORK_PRIVACY),
    LOCAL_VPN_BLOCKER("Local VPN & ad blocker", "Local on-device DNS VPN with allowlist & exclusions", ToolCategory.NETWORK_PRIVACY),
    APP_LOCK("App lock", "Fingerprint & PIN protection for chosen apps", ToolCategory.NETWORK_PRIVACY),
    PERMISSIONS("App permission audit", "Audit apps holding sensitive runtime permissions", ToolCategory.NETWORK_PRIVACY),
    NETWORK("Speed test, Ping & IP", "TCP ping, 5 MB download speed & public IP lookup", ToolCategory.NETWORK_PRIVACY),
    WIFI_INFO("Wi-Fi info", "Signal dBm, 2.4/5/6 GHz band, channel, link speed & IP", ToolCategory.NETWORK_PRIVACY),
    WIFI_QR("Wi-Fi QR share", "Generate scannable Wi-Fi QR or open system Wi-Fi share", ToolCategory.NETWORK_PRIVACY),
    NETWORK_SCANNER("Network scanner", "Discover local subnet devices & check open TCP ports", ToolCategory.NETWORK_PRIVACY),

    // STORAGE AND CLEANER
    STORAGE_ANALYZER("Storage analyzer", "Breakdown by apps, images, videos, audio & documents", ToolCategory.STORAGE_CLEANER),
    JUNK_CLEANER("Junk cleaner", "Brush clean cache, empty folders, temp files & logs", ToolCategory.STORAGE_CLEANER),
    LARGE_FILES("Large files finder", "Locate, filter, share or remove large files", ToolCategory.STORAGE_CLEANER),
    DUPLICATE_FILES("Duplicate finder", "SHA-256 verified duplicates — keeps newest by default", ToolCategory.STORAGE_CLEANER),
    FILE_MANAGER("File manager (zip / 7z)", "Browse storage, create zip, extract zip/7z & preview", ToolCategory.STORAGE_CLEANER),

    // MEDIA AND DOWNLOADER
    SCREEN_MIRROR("Screen mirror", "Stream screen over local Wi-Fi browser or open Cast", ToolCategory.MEDIA_DOWNLOADER),

    // UTILITIES
    QR_SCANNER("QR scanner & generator", "On-device ML Kit scanner & instant QR code creator", ToolCategory.UTILITIES),
    CLIPBOARD("Clipboard history", "Pin, search, copy & manage saved text snippets", ToolCategory.UTILITIES),
    SHORTCUTS("Quick shortcuts", "Jump straight to hidden Android system settings", ToolCategory.CUSTOMIZE)
}

@Immutable
data class ToolsUiState(
    val activeSection: ToolSection = ToolSection.HUB,
    val hubSearchQuery: String = "",
    val apps: List<InstalledAppRecord> = emptyList(),
    val showSystemApps: Boolean = false,
    val appSearchQuery: String = "",
    val isLoadingApps: Boolean = false,
    val selectedPermissionFilter: String = "ALL",
    val pingHost: String = "1.1.1.1",
    val pingResult: PingResult? = null,
    val isPinging: Boolean = false,
    val speedTestProgress: Float = 0f,
    val isTestingSpeed: Boolean = false,
    val speedTestResult: SpeedTestResult? = null,
    val ipInfo: IpWhoIsDto? = null,
    val isLoadingIp: Boolean = false,
    val storageSummary: StorageScanSummary = StorageScanSummary(),
    val isScanningStorage: Boolean = false,
    val qrInputText: String = "https://github.com/ReVanced",
    val scannedQrValue: String? = null,
    val statusBanner: String? = null
)

@HiltViewModel
class ToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val toolsRepository: ToolsRepository,
    val deviceStatsCollector: DeviceStatsCollector,
    private val exportHelper: DeviceExportHelper,
    private val clipboardDao: ClipboardDao,
    private val thermalLogDao: ThermalLogDao,
    private val dnsRuleDao: DnsRuleDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolsUiState())
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .catch { emit(UserSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val clipboardEntries: StateFlow<List<ClipboardEntryEntity>> = clipboardDao.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val thermalLogs: StateFlow<List<ThermalLogEntity>> = thermalLogDao
        .observeSince(System.currentTimeMillis() - 24L * 3600_000L)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val hottestThermalLogs: StateFlow<List<ThermalLogEntity>> = thermalLogDao
        .observeHottestMoments()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dnsRules: StateFlow<List<DnsRuleEntity>> = dnsRuleDao.observeAll()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateHubSearch(q: String) {
        _uiState.update { it.copy(hubSearchQuery = q) }
    }

    fun selectExpandedCategory(cat: ToolCategory) {
        viewModelScope.launch {
            preferencesRepository.setLastExpandedToolCategory(cat.name)
        }
    }

    fun openSection(section: ToolSection) {
        _uiState.update { it.copy(activeSection = section, statusBanner = null) }
        if (section != ToolSection.HUB) {
            viewModelScope.launch { preferencesRepository.recordRecentTool(section.name) }
        }
        when (section) {
            ToolSection.APP_MANAGER,
            ToolSection.PERMISSIONS,
            ToolSection.APK_BACKUP,
            ToolSection.APP_LOCK,
            ToolSection.LOCAL_VPN_BLOCKER -> if (_uiState.value.apps.isEmpty()) refreshApps()
            ToolSection.NETWORK -> if (_uiState.value.ipInfo == null) refreshPublicIp()
            ToolSection.CLIPBOARD -> captureCurrentClipboard()
            else -> Unit
        }
    }

    fun navigateBackToHub() {
        _uiState.update { it.copy(activeSection = ToolSection.HUB, statusBanner = null) }
    }

    fun postBanner(message: String) {
        _uiState.update { it.copy(statusBanner = message) }
    }

    fun refreshApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val list = runCatching {
                kotlinx.coroutines.withTimeoutOrNull(18_000L) {
                    toolsRepository.loadInstalledApps()
                }.orEmpty()
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(apps = list, isLoadingApps = false) }
        }
    }

    fun toggleShowSystemApps(show: Boolean) { _uiState.update { it.copy(showSystemApps = show) } }
    fun updateAppSearchQuery(q: String) { _uiState.update { it.copy(appSearchQuery = q) } }
    fun setPermissionFilter(filter: String) { _uiState.update { it.copy(selectedPermissionFilter = filter) } }

    fun extractApk(app: InstalledAppRecord, shareImmediately: Boolean) {
        viewModelScope.launch {
            val res = exportHelper.extractApk(app.sourceApkPath, app.name, app.versionName)
            res.onSuccess { file ->
                if (shareImmediately) {
                    exportHelper.shareFile(file, "application/vnd.android.package-archive", "Share ${app.name} APK")
                } else {
                    postBanner("Extracted APK to ${file.name}")
                }
            }.onFailure { err ->
                postBanner("Extract failed: ${err.localizedMessage}")
            }
        }
    }

    fun exportDeviceTextReport() {
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.Default) { deviceStatsCollector.collectSnapshot() }
                val file = exportHelper.exportTextFile(snap)
                exportHelper.shareFile(file, "text/plain", "Share device report")
            }.onFailure { postBanner("Export failed: ${it.localizedMessage}") }
        }
    }

    fun exportDeviceImageReport() {
        viewModelScope.launch {
            runCatching {
                val snap = withContext(Dispatchers.Default) { deviceStatsCollector.collectSnapshot() }
                val file = exportHelper.exportShareImage(snap)
                exportHelper.shareFile(file, "image/png", "Share device spec image")
            }.onFailure { postBanner("Image export failed: ${it.localizedMessage}") }
        }
    }

    fun updateBatteryAlerts(levelPct: Int?, levelOn: Boolean?, fullOn: Boolean?, tempOn: Boolean?, tempC: Float?) {
        viewModelScope.launch {
            preferencesRepository.setBatteryAlerts(levelPct, levelOn, fullOn, tempOn, tempC)
        }
    }

    fun toggleThermalMonitor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setThermalMonitorEnabled(enabled)
            if (enabled) ThermalMonitorService.start(context) else ThermalMonitorService.stop(context)
            postBanner(if (enabled) "Thermal logger started" else "Thermal logger stopped")
        }
    }

    fun toggleOverlay(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setOverlayConfig(enabled = enabled)
            if (enabled) LiveOverlayService.start(context) else LiveOverlayService.stop(context)
        }
    }

    fun updateOverlayStyle(scale: Float, alpha: Float) {
        viewModelScope.launch { preferencesRepository.setOverlayConfig(scale = scale, alpha = alpha) }
    }

    fun updateAppLockConfig(enabled: Boolean?, pin: String?, delaySeconds: Int?, lockedPackages: Set<String>?) {
        viewModelScope.launch { preferencesRepository.setAppLockConfig(enabled, pin, delaySeconds, lockedPackages) }
    }

    fun setVpnEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setVpnConfig(enabled = enabled) }
    }

    fun setVpnExcludedApps(packages: Set<String>) {
        viewModelScope.launch { preferencesRepository.setVpnConfig(excludedPackages = packages) }
    }

    fun addAllowDomain(domain: String) {
        viewModelScope.launch {
            dnsRuleDao.upsert(DnsRuleEntity(domain = domain, ruleType = "ALLOW"))
            postBanner("Added $domain to allowlist")
        }
    }

    fun deleteDnsRule(domain: String) {
        viewModelScope.launch { dnsRuleDao.delete(domain) }
    }

    fun updatePingHost(host: String) { _uiState.update { it.copy(pingHost = host) } }

    fun runPing() {
        viewModelScope.launch {
            _uiState.update { it.copy(isPinging = true) }
            val result = toolsRepository.runPing(_uiState.value.pingHost)
            _uiState.update { it.copy(pingResult = result, isPinging = false) }
        }
    }

    fun runSpeedTest() {
        if (_uiState.value.isTestingSpeed) return
        viewModelScope.launch {
            _uiState.update { it.copy(isTestingSpeed = true, speedTestProgress = 0f, speedTestResult = null) }
            val res = toolsRepository.runDownloadSpeedTest { prog ->
                _uiState.update { it.copy(speedTestProgress = prog) }
            }
            res.onSuccess { speed ->
                _uiState.update { it.copy(speedTestResult = speed, isTestingSpeed = false, speedTestProgress = 1f) }
            }.onFailure { err ->
                _uiState.update { it.copy(isTestingSpeed = false, statusBanner = "Speed test error: ${err.localizedMessage}") }
            }
        }
    }

    fun refreshPublicIp() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingIp = true) }
            val res = runCatching {
                kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                    toolsRepository.fetchPublicIpInfo()
                } ?: Result.failure(java.net.SocketTimeoutException("Request timed out"))
            }.getOrElse { Result.failure(it) }
            res.onSuccess { dto -> _uiState.update { it.copy(ipInfo = dto, isLoadingIp = false) } }
                .onFailure { _uiState.update { it.copy(isLoadingIp = false, statusBanner = "Public IP lookup unavailable offline.") } }
        }
    }

    fun scanStorage() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningStorage = true) }
            val summary = runCatching {
                kotlinx.coroutines.withTimeoutOrNull(25_000L) {
                    toolsRepository.scanStorage()
                } ?: StorageScanSummary()
            }.getOrDefault(StorageScanSummary())
            _uiState.update { it.copy(storageSummary = summary, isScanningStorage = false) }
        }
    }

    fun clearAppCache() {
        viewModelScope.launch {
            val freed = runCatching { toolsRepository.clearAppCache() }.getOrDefault(0L)
            val summary = runCatching { toolsRepository.scanStorage() }.getOrDefault(StorageScanSummary())
            _uiState.update { it.copy(storageSummary = summary, statusBanner = "Cleared ${formatBytes(freed)} from app cache.") }
        }
    }

    fun deleteFile(file: File) {
        viewModelScope.launch {
            val ok = runCatching { file.delete() }.getOrDefault(false)
            if (ok) {
                val summary = runCatching { toolsRepository.scanStorage() }.getOrDefault(StorageScanSummary())
                _uiState.update { it.copy(storageSummary = summary, statusBanner = "Deleted ${file.name}") }
            }
        }
    }

    fun captureCurrentClipboard() {
        viewModelScope.launch {
            runCatching {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return@runCatching
                val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (!text.isNullOrBlank()) {
                    val existingTop = clipboardEntries.value.firstOrNull()?.content
                    if (existingTop != text) clipboardDao.insert(ClipboardEntryEntity(content = text))
                }
            }
        }
    }

    fun saveManualClipboard(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            runCatching { clipboardDao.insert(ClipboardEntryEntity(content = clean)) }
            copyToSystemClipboard(clean)
        }
    }

    fun copyToSystemClipboard(text: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            cm.setPrimaryClip(ClipData.newPlainText("A2Z DroidHub", text))
            postBanner("Copied to clipboard")
        }
    }

    fun togglePinClipboard(entry: ClipboardEntryEntity) {
        viewModelScope.launch { clipboardDao.setPinned(entry.id, !entry.pinned) }
    }

    fun deleteClipboard(id: Long) {
        viewModelScope.launch { clipboardDao.deleteById(id) }
    }

    fun clearUnpinnedClipboard() {
        viewModelScope.launch { clipboardDao.clearUnpinned() }
    }

    fun onQrInputChanged(value: String) { _uiState.update { it.copy(qrInputText = value) } }

    fun onQrScanned(value: String) {
        _uiState.update { it.copy(scannedQrValue = value, statusBanner = "QR decoded") }
        saveManualClipboard(value)
    }

    fun dismissBanner() { _uiState.update { it.copy(statusBanner = null) } }
}
