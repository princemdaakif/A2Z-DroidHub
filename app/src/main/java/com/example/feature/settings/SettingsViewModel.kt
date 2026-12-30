package com.example.feature.settings

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.core.display.DisplayRefreshInfo
import com.example.core.display.RefreshRateManager
import com.example.data.local.ClipboardDao
import com.example.data.local.PreferencesRepository
import com.example.data.local.QrHistoryDao
import com.example.data.local.RecentSearchDao
import com.example.data.local.UserSettings
import com.example.feature.home.LiveMonitorService
import com.example.feature.home.formatBytes
import com.example.feature.home.widget.WidgetRefreshWorker
import com.example.feature.store.ApkDownloadInstallManager
import com.example.feature.store.AppUpdateNotificationManager
import com.example.feature.store.StoreRepository
import com.example.feature.store.UpdateCheckWorker
import com.example.feature.tools.ToolsRepository
import com.example.feature.tools.device.LiveOverlayService
import com.example.ui.theme.AppAccent
import com.example.ui.theme.AppThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class NotificationDiagnostics(
    val updateNotificationsEnabled: Boolean = true,
    val hasPermission: Boolean = true,
    val systemNotificationsEnabled: Boolean = true,
    val channelImportance: Int = NotificationManager.IMPORTANCE_DEFAULT,
    val ignoringBatteryOptimizations: Boolean = true,
    val wifiOnlySetting: Boolean = true,
    val isUnmeteredWifiConnected: Boolean = true,
    val chargingOnlySetting: Boolean = false,
    val isCharging: Boolean = false,
    val workerStateLabel: String = "Scheduled",
    val pendingUpdatesCount: Int = 0,
    val quietHoursActive: Boolean = false,
    val intervalHours: Int = 6
) {
    val isChannelBlocked: Boolean
        get() = channelImportance == NotificationManager.IMPORTANCE_NONE

    val hasAnyBlocker: Boolean
        get() = !updateNotificationsEnabled ||
            !hasPermission ||
            !systemNotificationsEnabled ||
            isChannelBlocked ||
            !ignoringBatteryOptimizations ||
            (wifiOnlySetting && !isUnmeteredWifiConnected) ||
            (chargingOnlySetting && !isCharging) ||
            quietHoursActive
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val workManager: WorkManager,
    private val toolsRepository: ToolsRepository,
    private val apkDownloadInstallManager: ApkDownloadInstallManager,
    private val storeRepository: StoreRepository,
    private val updateNotificationManager: AppUpdateNotificationManager,
    private val clipboardDao: ClipboardDao,
    private val qrHistoryDao: QrHistoryDao,
    private val recentSearchDao: RecentSearchDao,
    private val selfUpdateManager: com.example.feature.selfupdate.SelfUpdateManager,
    private val migrationBackupManager: com.example.feature.selfupdate.MigrationBackupManager,
    private val autoBackupManager: com.example.feature.settings.backup.AutoBackupManager
) : ViewModel() {

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val selfUpdateState: StateFlow<com.example.feature.selfupdate.SelfUpdateUiState> =
        selfUpdateManager.uiState

    private val _refreshInfo = MutableStateFlow(RefreshRateManager.readRefreshInfo(context))
    val refreshInfo: StateFlow<DisplayRefreshInfo> = _refreshInfo.asStateFlow()

    private val _cacheSizeFormatted = MutableStateFlow("0 B")
    val cacheSizeFormatted: StateFlow<String> = _cacheSizeFormatted.asStateFlow()

    private val _isCheckingUpdates = MutableStateFlow(false)
    val isCheckingUpdates: StateFlow<Boolean> = _isCheckingUpdates.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _diagnosticRefreshTick = MutableStateFlow(0)
    private val _pendingUpdatesCount = MutableStateFlow(0)

    val notificationDiagnostics: StateFlow<NotificationDiagnostics> = combine(
        preferencesRepository.settingsFlow,
        workManager.getWorkInfosForUniqueWorkFlow(UpdateCheckWorker.WORK_NAME),
        _pendingUpdatesCount,
        _diagnosticRefreshTick
    ) { userSettings, workInfos, pendingCount, _ ->
        collectNotificationDiagnostics(userSettings, workInfos, pendingCount)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), NotificationDiagnostics())

    private val _autoBackupUiState = MutableStateFlow(com.example.feature.settings.backup.AutoBackupUiState())
    val autoBackupUiState: StateFlow<com.example.feature.settings.backup.AutoBackupUiState> =
        _autoBackupUiState.asStateFlow()

    init {
        viewModelScope.launch {
            RefreshRateManager.observeRefreshInfo(context).collect { info ->
                _refreshInfo.value = info
            }
        }
        refreshCacheSize()
        refreshNotificationDiagnostics()
        refreshAutoBackups()
    }

    fun refreshNotificationDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            _pendingUpdatesCount.value = runCatching {
                updateNotificationManager.collectPendingUpdates().size
            }.getOrDefault(0)
            _diagnosticRefreshTick.value += 1
        }
    }

    private fun collectNotificationDiagnostics(
        userSettings: UserSettings,
        workInfos: List<WorkInfo>,
        pendingCount: Int
    ): NotificationDiagnostics {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeCaps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val isWifiConnected = activeCaps != null &&
            activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = batIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isCharging = plugged != 0

        val workerStateLabel = when {
            userSettings.updateIntervalHours <= 0 -> "Disabled (Manual only)"
            workInfos.isEmpty() -> "Not scheduled yet"
            else -> when (workInfos.first().state) {
                WorkInfo.State.ENQUEUED -> "Scheduled (every ${userSettings.updateIntervalHours}h)"
                WorkInfo.State.RUNNING -> "Running now"
                WorkInfo.State.SUCCEEDED -> "Completed (rescheduling)"
                WorkInfo.State.FAILED -> "Failed"
                WorkInfo.State.BLOCKED -> "Blocked by system constraints"
                WorkInfo.State.CANCELLED -> "Cancelled"
            }
        }

        return NotificationDiagnostics(
            updateNotificationsEnabled = userSettings.updateNotificationsEnabled,
            hasPermission = updateNotificationManager.hasNotificationPermission(),
            systemNotificationsEnabled = updateNotificationManager.areNotificationsEnabledInSystem(),
            channelImportance = updateNotificationManager.getChannelImportance(),
            ignoringBatteryOptimizations = ignoringBattery,
            wifiOnlySetting = userSettings.updateWifiOnly,
            isUnmeteredWifiConnected = isWifiConnected,
            chargingOnlySetting = userSettings.updateChargingOnly,
            isCharging = isCharging,
            workerStateLabel = workerStateLabel,
            pendingUpdatesCount = pendingCount,
            quietHoursActive = AppUpdateNotificationManager.isWithinQuietHours(userSettings),
            intervalHours = userSettings.updateIntervalHours
        )
    }

    fun sendTestNotification() {
        val res = updateNotificationManager.sendTestNotification()
        _statusMessage.value = res.getOrElse { it.message ?: "Could not post test notification" }
        refreshNotificationDiagnostics()
    }

    fun refreshDisplayModes(ctx: Context) {
        viewModelScope.launch(Dispatchers.IO) {
            _refreshInfo.value = RefreshRateManager.readRefreshInfo(ctx)
        }
    }

    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val bytes = toolsRepository.dirSize(context.cacheDir) +
                toolsRepository.dirSize(context.externalCacheDir) +
                toolsRepository.dirSize(apkDownloadInstallManager.getApkCacheDir())
            _cacheSizeFormatted.value = formatBytes(bytes)
        }
    }

    // 1. Appearance
    fun setThemeMode(mode: AppThemeMode) { viewModelScope.launch { preferencesRepository.setThemeMode(mode) } }
    fun setDynamicColorEnabled(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setDynamicColorEnabled(enabled) } }
    fun setAccent(accent: AppAccent) {
        viewModelScope.launch {
            preferencesRepository.setDynamicColorEnabled(false)
            preferencesRepository.setAccent(accent)
        }
    }
    fun setTextScaleLevel(level: String) { viewModelScope.launch { preferencesRepository.setTextScaleLevel(level) } }
    fun setIconStyle(style: String) { viewModelScope.launch { preferencesRepository.setIconStyle(style) } }

    // 2. Display & Performance
    fun setPreferredRefreshRateHz(hz: Int) {
        viewModelScope.launch {
            preferencesRepository.setPreferredRefreshRateHz(hz)
            _statusMessage.value = if (hz <= 0) "Refresh rate set to Auto" else "Refresh rate set to $hz Hz"
        }
    }
    fun setReduceAnimations(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setReduceAnimations(enabled) } }
    fun setDataSaverLists(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setDataSaverLists(enabled) } }
    fun setSimpleModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSimpleModeEnabled(enabled)
            _statusMessage.value = if (enabled) {
                "Simple mode on — Home shows compact essential tools"
            } else {
                "Simple mode off — full Home layout enabled"
            }
        }
    }

    // 3. Updates & Notifications
    fun setUpdateNotifications(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setUpdateNotificationsEnabled(enabled)
            if (!enabled) updateNotificationManager.cancelNotification()
            refreshNotificationDiagnostics()
        }
    }

    fun setUpdateIntervalHours(hours: Int) {
        viewModelScope.launch {
            preferencesRepository.setUpdateIntervalHours(hours)
            val snap = preferencesRepository.getSnapshot()
            UpdateCheckWorker.schedule(workManager, hours, snap.updateWifiOnly, snap.updateChargingOnly)
            _statusMessage.value = if (hours > 0) {
                "Background update checks every ${hours}h"
            } else {
                "Background update checks disabled"
            }
            refreshNotificationDiagnostics()
        }
    }

    fun setUpdateConstraints(wifiOnly: Boolean, chargingOnly: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setUpdateConstraints(wifiOnly, chargingOnly)
            val snap = preferencesRepository.getSnapshot()
            UpdateCheckWorker.schedule(workManager, snap.updateIntervalHours, wifiOnly, chargingOnly)
            refreshNotificationDiagnostics()
        }
    }

    fun setQuietHours(enabled: Boolean? = null, startHour: Int? = null, endHour: Int? = null) {
        viewModelScope.launch {
            preferencesRepository.setQuietHours(enabled, startHour, endHour)
            refreshNotificationDiagnostics()
        }
    }

    fun checkUpdatesNow() {
        if (_isCheckingUpdates.value) return
        viewModelScope.launch {
            _isCheckingUpdates.value = true
            val result = storeRepository.checkForUpdatesUnified(
                forceAll = true,
                notifyIfUpdates = true,
                forceNotify = true
            )
            _statusMessage.value = when {
                result.hadSyncError -> "Update check failed offline"
                result.totalUpdatesCount == 0 -> "All apps are up to date"
                else -> "${result.totalUpdatesCount} app update${if (result.totalUpdatesCount == 1) "" else "s"} available"
            }
            refreshNotificationDiagnostics()
            _isCheckingUpdates.value = false
        }
    }

    // 4. Apps & Downloads
    fun setDownloadLocation(location: String) {
        viewModelScope.launch {
            preferencesRepository.setDownloadLocation(location)
            _statusMessage.value = "Download location updated"
        }
    }
    fun setAskBeforeInstall(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setAskBeforeInstall(enabled) } }
    fun setDeleteApkAfterInstall(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setDeleteApkAfterInstall(enabled) } }
    fun saveGitHubToken(token: String) {
        viewModelScope.launch {
            preferencesRepository.setGitHubToken(token)
            _statusMessage.value = if (token.isBlank()) {
                "Personal GitHub token cleared"
            } else {
                "Personal GitHub token encrypted & saved"
            }
        }
    }

    // 5. Battery & Device
    fun setBatteryAlerts(
        levelPct: Int? = null,
        levelEnabled: Boolean? = null,
        fullEnabled: Boolean? = null,
        highTempEnabled: Boolean? = null,
        highTempThresholdC: Float? = null
    ) {
        viewModelScope.launch {
            preferencesRepository.setBatteryAlerts(
                levelPct = levelPct,
                levelEnabled = levelEnabled,
                fullEnabled = fullEnabled,
                highTempEnabled = highTempEnabled,
                highTempThresholdC = highTempThresholdC
            )
        }
    }

    fun setOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setOverlayConfig(enabled = enabled)
            runCatching {
                if (enabled) LiveOverlayService.start(context) else LiveOverlayService.stop(context)
            }
        }
    }

    fun setLiveMonitor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setLiveMonitorEnabled(enabled)
            runCatching {
                if (enabled) LiveMonitorService.start(context) else LiveMonitorService.stop(context)
            }
        }
    }

    fun setWidgetRefreshMinutes(minutes: Int) {
        viewModelScope.launch {
            val snap = preferencesRepository.getSnapshot()
            preferencesRepository.setWidgetConfig(minutes, snap.widgetThemeMode)
            runCatching { WidgetRefreshWorker.schedule(workManager, minutes) }
            _statusMessage.value = "Widgets refresh every $minutes min"
        }
    }

    // 6. Network & Privacy
    fun setAdBlockVpnPreference(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setVpnConfig(enabled = enabled) }
    }

    fun setSaveRecentHistory(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSaveRecentHistory(enabled)
            if (!enabled) {
                withContext(Dispatchers.IO) {
                    runCatching { recentSearchDao.clearAll() }
                }
            }
            _statusMessage.value = if (enabled) {
                "Recent history enabled locally"
            } else {
                "Recent history off — cleared existing recent tools and searches"
            }
        }
    }

    fun setOfflineModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setOfflineModeEnabled(enabled)
            _statusMessage.value = if (enabled) {
                "Offline mode on — Scanner & PDF and Storage Cleaner run 100% locally; background Price Tracker & remote fetches are paused"
            } else {
                "Offline mode off — Price Tracker and app catalog checks enabled"
            }
        }
    }

    fun setCleanerSettings(ageDays: Int? = null, weeklyNotifEnabled: Boolean? = null) {
        viewModelScope.launch {
            preferencesRepository.setCleanerSettings(ageDays = ageDays, weeklyNotifEnabled = weeklyNotifEnabled)
            if (weeklyNotifEnabled != null) {
                if (weeklyNotifEnabled) {
                    com.example.feature.tools.storage.StorageCleanerWorker.scheduleWeekly(workManager)
                } else {
                    com.example.feature.tools.storage.StorageCleanerWorker.cancelWeekly(workManager)
                }
            }
            ageDays?.let { _statusMessage.value = "Old media threshold set to $it days" }
        }
    }

    fun setPdfSettings(defaultQuality: String? = null, defaultFolder: String? = null) {
        viewModelScope.launch {
            preferencesRepository.setPdfSettings(defaultQuality = defaultQuality, defaultFolder = defaultFolder)
            defaultQuality?.let { _statusMessage.value = "Default PDF quality set to $it" }
            defaultFolder?.let { _statusMessage.value = "Default PDF save folder updated" }
        }
    }

    fun setPriceTrackerInterval(minutes: Int) {
        viewModelScope.launch {
            preferencesRepository.setPriceTrackerSettings(intervalMinutes = minutes)
            com.example.feature.tools.pricetracker.PriceTrackerWorker.schedule(workManager, minutes)
            _statusMessage.value = "Price Tracker interval set to ${if (minutes >= 60) "${minutes / 60}h" else "${minutes}m"}"
        }
    }

    fun toggleFavoriteDns(hostname: String) {
        viewModelScope.launch { preferencesRepository.toggleFavoriteDnsHostname(hostname) }
    }

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { clipboardDao.clearUnpinned() }
            runCatching { qrHistoryDao.clearAll() }
            runCatching { recentSearchDao.clearAll() }
            preferencesRepository.clearToolHistory()
            _statusMessage.value = "Cleared clipboard, QR scan & recent tool history"
        }
    }

    // 7. Storage & Data
    fun clearAllCaches() {
        viewModelScope.launch(Dispatchers.IO) {
            val freedCache = toolsRepository.clearAppCache()
            val apkDir = apkDownloadInstallManager.getApkCacheDir()
            val freedApks = toolsRepository.dirSize(apkDir)
            apkDir.listFiles()?.forEach { it.deleteRecursively() }
            refreshCacheSize()
            _statusMessage.value = "Cleared ${formatBytes(freedCache + freedApks)} of cached files"
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val res = migrationBackupManager.exportToUri(uri)
            _statusMessage.value = res.getOrElse { "Backup export failed: ${it.localizedMessage}" }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = migrationBackupManager.importFromUri(uri)
            _statusMessage.value = res.fold(
                onSuccess = { it.formatMessage() },
                onFailure = { "Restore failed: ${it.localizedMessage}" }
            )
        }
    }

    fun refreshAutoBackups() {
        viewModelScope.launch(Dispatchers.IO) {
            val cfg = autoBackupManager.getConfig()
            val snaps = autoBackupManager.listSnapshots()
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                config = cfg,
                snapshots = snaps
            )
        }
    }

    fun setAutoBackupFrequency(frequency: com.example.feature.settings.backup.AutoBackupFrequency) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = autoBackupManager.saveConfig { it.copy(frequency = frequency) }
            com.example.feature.settings.backup.AutoBackupWorker.schedule(workManager, updated)
            refreshAutoBackups()
            _statusMessage.value = if (frequency == com.example.feature.settings.backup.AutoBackupFrequency.OFF) {
                "Automatic backups paused"
            } else {
                "Automatic backups scheduled: ${frequency.label}"
            }
        }
    }

    fun setAutoBackupRetention(count: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            autoBackupManager.saveConfig { it.copy(retentionCount = count) }
            autoBackupManager.enforceRetention(count)
            refreshAutoBackups()
            _statusMessage.value = "Keeping last $count automatic backups"
        }
    }

    fun setAutoBackupChargingOnly(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = autoBackupManager.saveConfig { it.copy(onlyWhileCharging = enabled) }
            if (updated.enabled) {
                com.example.feature.settings.backup.AutoBackupWorker.schedule(workManager, updated)
            }
            refreshAutoBackups()
        }
    }

    fun runAutoBackupNow() {
        if (_autoBackupUiState.value.isBusy) return
        viewModelScope.launch(Dispatchers.IO) {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(isBusy = true)
            val json = runCatching { migrationBackupManager.buildBackupJsonSuspend() }
            val result = json.mapCatching { payload ->
                autoBackupManager.saveBackupJson(payload).getOrThrow()
            }
            _autoBackupUiState.value = _autoBackupUiState.value.copy(
                isBusy = false,
                config = autoBackupManager.getConfig(),
                snapshots = autoBackupManager.listSnapshots()
            )
            _statusMessage.value = result.fold(
                onSuccess = { "Saved local backup snapshot" },
                onFailure = { "Backup failed: ${it.localizedMessage}" }
            )
        }
    }

    fun restoreAutoBackup(fileName: String) {
        if (_autoBackupUiState.value.isBusy) return
        viewModelScope.launch(Dispatchers.IO) {
            _autoBackupUiState.value = _autoBackupUiState.value.copy(isBusy = true)
            val res = autoBackupManager.readSnapshotJson(fileName).mapCatching { raw ->
                migrationBackupManager.importFromJsonString(raw)
            }
            _autoBackupUiState.value = _autoBackupUiState.value.copy(isBusy = false)
            _statusMessage.value = res.fold(
                onSuccess = { it.formatMessage() },
                onFailure = { "Restore failed: ${it.localizedMessage}" }
            )
        }
    }

    fun deleteAutoBackup(fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val deleted = autoBackupManager.deleteSnapshot(fileName)
            refreshAutoBackups()
            _statusMessage.value = if (deleted) "Deleted backup snapshot" else "Could not delete snapshot"
        }
    }

    fun resetApp() {
        viewModelScope.launch(Dispatchers.IO) {
            preferencesRepository.resetAllPreferences()
            runCatching { clipboardDao.clearUnpinned() }
            runCatching { qrHistoryDao.clearAll() }
            runCatching { recentSearchDao.clearAll() }
            toolsRepository.clearAppCache()
            apkDownloadInstallManager.getApkCacheDir().listFiles()?.forEach { it.deleteRecursively() }
            updateNotificationManager.cancelNotification()
            UpdateCheckWorker.schedule(workManager, 6, wifiOnly = true, chargingOnly = false)
            refreshCacheSize()
            _statusMessage.value = "All settings and caches reset to defaults"
        }
    }

    // 8. Language
    fun setLanguage(code: String) {
        viewModelScope.launch {
            preferencesRepository.setLanguage(code)
            _statusMessage.value = "Language preference saved (${code.uppercase()})"
        }
    }

    // Self-Updater & Signing-Key Migration
    fun checkSelfUpdateNow() {
        viewModelScope.launch {
            val candidate = selfUpdateManager.checkNow(manual = true)
            val state = selfUpdateManager.uiState.value
            if (candidate == null && state.statusMessage.isNotBlank()) {
                _statusMessage.value = state.statusMessage
            }
        }
    }

    fun setSelfUpdateMode(mode: com.example.feature.selfupdate.SelfUpdateMode) {
        selfUpdateManager.setMode(mode)
        _statusMessage.value = "App update mode: ${mode.title}"
    }

    fun setSelfUpdateWifiOnly(enabled: Boolean) {
        selfUpdateManager.setWifiOnly(enabled)
        _statusMessage.value = if (enabled) "App updates restricted to Wi-Fi" else "App updates allowed on any network"
    }

    fun setSelfUpdateChargingOnly(enabled: Boolean) {
        selfUpdateManager.setChargingOnly(enabled)
        _statusMessage.value = if (enabled) "App updates will wait until charging" else "App updates allowed on battery"
    }

    fun setSelfUpdateIncludeBeta(enabled: Boolean) {
        selfUpdateManager.setIncludeBeta(enabled)
        _statusMessage.value = if (enabled) {
            "Beta builds included for A2Z DroidHub updates"
        } else {
            "Stable channel only for A2Z DroidHub updates"
        }
    }

    fun setSelfUpdateAutoCheckEnabled(enabled: Boolean) {
        selfUpdateManager.setAutoCheckEnabled(enabled)
        _statusMessage.value = if (enabled) {
            "Automatic background update checks enabled"
        } else {
            "Automatic background update checks paused"
        }
    }

    fun setSelfUpdateCheckIntervalHours(hours: Int) {
        selfUpdateManager.setCheckIntervalHours(hours)
        _statusMessage.value = "Update check schedule set to every ${hours}h"
    }

    fun previewSelfUpdateMessage() {
        selfUpdateManager.previewUpdateMessage()
    }

    fun openSelfUpdateMigrationAssistant() {
        selfUpdateManager.openMigrationAssistant()
    }

    fun clearSelfUpdateInstallLog() {
        selfUpdateManager.clearInstallLog()
        _statusMessage.value = "Cleared self-update install log"
    }

    fun suggestedMigrationFileName(): String = selfUpdateManager.suggestedMigrationFileName()

    fun exportMigrationBackupToUri(uri: Uri) {
        viewModelScope.launch {
            val res = migrationBackupManager.exportToUri(uri)
            _statusMessage.value = res.getOrElse { it.message ?: "Migration backup export failed" }
        }
    }

    fun importMigrationBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            val res = migrationBackupManager.importFromUri(uri)
            _statusMessage.value = res.fold(
                onSuccess = { it.formatMessage() },
                onFailure = { it.message ?: "Migration restore failed" }
            )
        }
    }

    fun dismissMessage() {
        _statusMessage.value = null
    }
}
