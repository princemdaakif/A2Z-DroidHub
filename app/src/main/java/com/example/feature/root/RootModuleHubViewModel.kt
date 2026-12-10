package com.example.feature.root

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.feature.store.DownloadTaskState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RootModuleHubViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: RootModuleHubRepository
) : ViewModel() {

    val items: StateFlow<List<HubReleaseItemState>> = repository.items
    val apkDownloads: StateFlow<Map<String, DownloadTaskState>> = repository.apkDownloads
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    val rootEnv: StateFlow<RootEnvironmentInfo> = RootManager.envState

    private val _isCheckingRoot = MutableStateFlow(false)
    val isCheckingRoot: StateFlow<Boolean> = _isCheckingRoot.asStateFlow()

    private val _isSyncingAll = MutableStateFlow(false)
    val isSyncingAll: StateFlow<Boolean> = _isSyncingAll.asStateFlow()

    init {
        viewModelScope.launch {
            if (RootManager.envState.value.lastCheckedMs == 0L) {
                RootManager.refreshRootStatus(context)
            }
            syncAll()
        }
    }

    fun recheckRoot() {
        viewModelScope.launch {
            _isCheckingRoot.value = true
            RootManager.refreshRootStatus(context, forceNewShell = true)
            repository.refreshLocalInstalledStates()
            _isCheckingRoot.value = false
        }
    }

    fun syncAll() {
        viewModelScope.launch {
            _isSyncingAll.value = true
            repository.syncAllReleases()
            _isSyncingAll.value = false
        }
    }

    fun canRequestPackageInstalls(): Boolean = repository.canRequestPackageInstalls()
    fun createInstallPermissionIntent(): Intent = repository.createInstallPermissionIntent()

    fun installApk(item: HubReleaseItemState) {
        repository.startApkDownloadAndInstall(item)
    }

    fun installApkViaRoot(item: HubReleaseItemState, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val res = repository.installApkSilentlyViaRoot(item)
            onResult(
                if (res.isSuccess) "${item.spec.name} installed silently via root"
                else res.combinedOutput.ifBlank { "Root APK install failed" }
            )
        }
    }

    fun downloadModuleZip(item: HubReleaseItemState, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val res = repository.downloadModuleZip(item)
            res.onSuccess { file ->
                onResult("Saved ${file.name} to ${file.parentFile?.name ?: "Modules"}/")
            }.onFailure { err ->
                onResult("Download failed: ${err.localizedMessage ?: "unknown error"}")
            }
        }
    }

    fun flashModuleZipViaRoot(zipPath: String, onResult: (String) -> Unit) {
        viewModelScope.launch {
            val res = repository.flashModuleZipViaRoot(zipPath)
            onResult(
                if (res.isSuccess) "Module flashed! Reboot to activate."
                else res.combinedOutput.ifBlank { "Flash failed" }
            )
        }
    }
}
