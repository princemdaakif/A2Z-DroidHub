package com.example.feature.tools.storage

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.example.data.local.PreferencesRepository
import com.example.data.local.StorageScanSnapshotDao
import com.example.feature.home.formatBytes
import com.example.feature.home.widget.WidgetRefreshWorker
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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

enum class AppSortOrder { SIZE, LAST_USED }

@Immutable
data class StorageCleanerUiState(
    val isScanning: Boolean = false,
    val isCleaning: Boolean = false,
    val isLoadingApps: Boolean = false,
    val scanResult: StorageCleanerScanResult = StorageCleanerScanResult(),
    val selectedIds: Set<String> = emptySet(),
    val apps: List<AppStorageEntry> = emptyList(),
    val appSortOrder: AppSortOrder = AppSortOrder.SIZE,
    val showSystemApps: Boolean = false,
    val useRecycleBinWhenSupported: Boolean = true,
    val linkedFolderUris: List<Uri> = emptyList(),
    val pendingMediaDeleteIntent: PendingIntent? = null,
    val pendingBatchItems: List<CleanerCandidateItem> = emptyList(),
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val bannerMessage: String? = null
)

@HiltViewModel
class StorageCleanerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: StorageCleanerEngine,
    private val preferencesRepository: PreferencesRepository,
    private val snapshotDao: StorageScanSnapshotDao,
    private val workManager: WorkManager
) : ViewModel() {

    val settings = preferencesRepository.settingsFlow
        .catch { emit(com.example.data.local.UserSettings()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.data.local.UserSettings())

    private val _uiState = MutableStateFlow(StorageCleanerUiState())
    val uiState: StateFlow<StorageCleanerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { loadPersistedSafFolders() }
        }
        refreshShizukuStatus()
        runFullScan()
        refreshApps()
    }

    private fun loadPersistedSafFolders() {
        val uris = runCatching {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission && it.isWritePermission }
                .map { it.uri }
        }.getOrDefault(emptyList())
        _uiState.update { it.copy(linkedFolderUris = uris) }
    }

    fun refreshShizukuStatus() {
        viewModelScope.launch {
            val st = withContext(Dispatchers.IO) { ShizukuManager.refreshStatus(context) }
            _uiState.update { it.copy(shizukuStatus = st) }
        }
    }

    fun onSafFolderGranted(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        loadPersistedSafFolders()
        runFullScan()
    }

    fun setAgeThresholdDays(days: Int) {
        viewModelScope.launch {
            preferencesRepository.setCleanerSettings(ageDays = days)
            runFullScan(explicitDays = days)
        }
    }

    fun setWeeklyNotifEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setCleanerSettings(weeklyNotifEnabled = enabled)
            if (enabled) {
                StorageCleanerWorker.scheduleWeekly(workManager)
            } else {
                StorageCleanerWorker.cancelWeekly(workManager)
            }
        }
    }

    fun setUseRecycleBin(useTrash: Boolean) {
        _uiState.update { it.copy(useRecycleBinWhenSupported = useTrash) }
    }

    fun runFullScan(explicitDays: Int? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            try {
                val (result, safeDefaultSelected) = withContext(Dispatchers.IO) {
                    val days = explicitDays ?: runCatching { preferencesRepository.getSnapshot().cleanerAgeThresholdDays }.getOrDefault(30)
                    val extraFolders = _uiState.value.linkedFolderUris
                    val scanned = engine.scanAll(ageThresholdDays = days, extraTreeUris = extraFolders, quickOnly = false)
                    runCatching { snapshotDao.upsert(engine.toSnapshotEntity(scanned)) }
                    runCatching { WidgetRefreshWorker.updateAllWidgets(context) }

                    val defaults = scanned.items
                        .filter { item ->
                            !item.isKeepOneProtected && item.category in setOf(
                                CleanerItemCategory.APP_CACHE,
                                CleanerItemCategory.JUNK_TEMP,
                                CleanerItemCategory.EMPTY_FOLDER,
                                CleanerItemCategory.DUPLICATE,
                                CleanerItemCategory.OLD_APK
                            )
                        }
                        .map { it.id }
                        .toSet()
                    scanned to defaults
                }

                _uiState.update {
                    it.copy(
                        isScanning = false,
                        scanResult = result,
                        selectedIds = safeDefaultSelected
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        bannerMessage = "Scan interrupted on this device. Tap Scan to retry."
                    )
                }
            }
        }
    }

    fun refreshApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val (hasUsage, list) = withContext(Dispatchers.IO) {
                val usage = runCatching { engine.hasUsageAccess() }.getOrDefault(false)
                val apps = runCatching { engine.loadInstalledApps(usage) }.getOrDefault(emptyList())
                usage to apps
            }
            _uiState.update {
                it.copy(
                    isLoadingApps = false,
                    apps = list,
                    scanResult = it.scanResult.copy(hasUsageAccess = hasUsage)
                )
            }
        }
    }

    fun setAppSortOrder(order: AppSortOrder) {
        _uiState.update { it.copy(appSortOrder = order) }
    }

    fun setShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(showSystemApps = show) }
    }

    fun toggleItemSelected(id: String) {
        val item = _uiState.value.scanResult.items.firstOrNull { it.id == id } ?: return
        if (item.isKeepOneProtected) {
            _uiState.update { it.copy(bannerMessage = "Keep One enabled: newest copy is protected.") }
            return
        }
        _uiState.update { state ->
            val next = state.selectedIds.toMutableSet()
            if (!next.add(id)) next.remove(id)
            state.copy(selectedIds = next)
        }
    }

    fun selectCategory(category: CleanerItemCategory, selected: Boolean) {
        _uiState.update { state ->
            val next = state.selectedIds.toMutableSet()
            state.scanResult.items
                .filter { it.category == category && !it.isKeepOneProtected }
                .forEach { if (selected) next.add(it.id) else next.remove(it.id) }
            state.copy(selectedIds = next)
        }
    }

    fun selectSmartCleanSafePreset() {
        _uiState.update { state ->
            val next = state.scanResult.items
                .filter {
                    !it.isKeepOneProtected && it.category in setOf(
                        CleanerItemCategory.APP_CACHE,
                        CleanerItemCategory.JUNK_TEMP,
                        CleanerItemCategory.EMPTY_FOLDER,
                        CleanerItemCategory.OLD_APK,
                        CleanerItemCategory.DUPLICATE
                    )
                }
                .map { it.id }
                .toSet()
            state.copy(selectedIds = next)
        }
    }

    fun executeConfirmedClean(targets: List<CleanerCandidateItem>) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaning = true) }
            var freedDirect = 0L
            var removedDirect = 0

            val mediaUris = mutableListOf<Uri>()
            withContext(Dispatchers.IO) {
                targets.forEach { item ->
                    if (item.isKeepOneProtected) return@forEach
                    if (item.filePath != null && !StorageCleanerRules.isProtectedSystemPath(item.filePath)) {
                        val f = File(item.filePath)
                        val sz = item.sizeBytes
                        if (runCatching { f.deleteRecursively() }.getOrDefault(false)) {
                            freedDirect += sz
                            removedDirect++
                        }
                    } else if (item.docUri != null) {
                        val doc = DocumentFile.fromSingleUri(context, item.docUri)
                        val sz = item.sizeBytes
                        if (doc != null && runCatching { doc.delete() }.getOrDefault(false)) {
                            freedDirect += sz
                            removedDirect++
                        }
                    } else if (item.contentUri != null) {
                        mediaUris += item.contentUri
                    }
                }
            }

            if (mediaUris.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pending = runCatching {
                    val uris = mediaUris.distinct().take(250)
                    if (_uiState.value.useRecycleBinWhenSupported) {
                        MediaStore.createTrashRequest(context.contentResolver, uris, true)
                    } else {
                        MediaStore.createDeleteRequest(context.contentResolver, uris)
                    }
                }.getOrNull()
                if (pending != null) {
                    _uiState.update {
                        it.copy(
                            isCleaning = false,
                            pendingMediaDeleteIntent = pending,
                            pendingBatchItems = targets.filter { t -> t.contentUri != null },
                            bannerMessage = if (removedDirect > 0) "Cleaned ${formatBytes(freedDirect)} directly. Confirm system prompt for ${mediaUris.size} media items." else null
                        )
                    }
                    return@launch
                }
            } else if (mediaUris.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    mediaUris.forEach { uri ->
                        runCatching {
                            if (context.contentResolver.delete(uri, null, null) > 0) removedDirect++
                        }
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isCleaning = false,
                    bannerMessage = "Cleaned $removedDirect item(s) (${formatBytes(freedDirect)} freed)."
                )
            }
            runFullScan()
        }
    }

    fun onMediaDeleteResult(ok: Boolean) {
        val count = _uiState.value.pendingBatchItems.size
        val bytes = _uiState.value.pendingBatchItems.sumOf { it.sizeBytes }
        _uiState.update {
            it.copy(
                pendingMediaDeleteIntent = null,
                pendingBatchItems = emptyList(),
                bannerMessage = if (ok) {
                    val mode = if (it.useRecycleBinWhenSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        "Moved to 7-day trash"
                    } else "Deleted"
                    "$mode $count item(s) (${formatBytes(bytes)})."
                } else "System delete prompt cancelled."
            )
        }
        runFullScan()
    }

    fun trimAllCachesWithShizuku() {
        viewModelScope.launch {
            val st = withContext(Dispatchers.IO) { ShizukuManager.refreshStatus(context) }
            if (st != ShizukuStatus.READY) {
                if (st == ShizukuStatus.PERMISSION_REQUIRED) ShizukuManager.requestPermission()
                _uiState.update { it.copy(shizukuStatus = st, bannerMessage = "Authorize Shizuku to run pm trim-caches.") }
                return@launch
            }
            val res = withContext(Dispatchers.IO) {
                ShizukuManager.runLoggedShellCommand(
                    context = context,
                    toolName = "Storage Cleaner",
                    command = "pm trim-caches 999999999999",
                    verified = true
                )
            }
            _uiState.update {
                it.copy(
                    bannerMessage = if (res.isSuccess) "System trim-caches completed via Shizuku." else "trim-caches failed: ${res.stderr.ifBlank { res.stdout }}"
                )
            }
            runFullScan()
            refreshApps()
        }
    }

    fun openAppSystemStoragePage(packageName: String) {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun openUsageAccessSettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }
}
