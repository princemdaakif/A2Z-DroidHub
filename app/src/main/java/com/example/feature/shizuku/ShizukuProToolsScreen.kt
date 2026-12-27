package com.example.feature.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExtensionOff
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.WorkHistory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.feature.root.RootEnvironmentInfo
import com.example.feature.root.RootManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class ManageableAppRow(
    val packageName: String,
    val label: String,
    val isEnabled: Boolean,
    val isSystem: Boolean,
    val protectionReason: String?,
    val requestedRuntimePermissions: List<String>
)

data class ShizukuProUiState(
    val status: ShizukuStatus = ShizukuStatus.NOT_RUNNING,
    val rootEnv: RootEnvironmentInfo = RootEnvironmentInfo(),
    val isCheckingRoot: Boolean = false,
    val isApplyingPreset: Boolean = false,
    val batterySaverEnabled: Boolean = false,
    val autoChargeEnabled: Boolean = false,
    val autoChargeLimit: Int = 80,
    val lastChargeAction: String = "Idle",
    val isTestingChargeStop: Boolean = false,
    val searchQuery: String = "",
    val apps: List<ManageableAppRow> = emptyList(),
    val loadingApps: Boolean = false,
    val consoleOutput: String = "Ready. Choose Shizuku, Root, or a safety-backed Tweak Preset."
)

@HiltViewModel
class ShizukuProViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ShizukuProUiState(
            status = ShizukuManager.refreshStatus(context),
            rootEnv = RootManager.envState.value,
            autoChargeEnabled = AutoChargeLimitPrefs.isEnabled(context),
            autoChargeLimit = SystemTweaksPolicy.clampChargeLimitPercent(AutoChargeLimitPrefs.getLimitPercent(context)),
            lastChargeAction = AutoChargeLimitPrefs.getLastAction(context)
        )
    )
    val uiState: StateFlow<ShizukuProUiState> = _uiState.asStateFlow()

    val proLogs: StateFlow<List<ProActionLogEntry>> = ProActionsLogStore.entries
    val undoSnapshots: StateFlow<Map<String, UndoSnapshot>> = UndoSnapshotStore.snapshots

    init {
        ShizukuManager.initialize(context)
        viewModelScope.launch {
            ShizukuManager.status.collect { st ->
                _uiState.update { it.copy(status = st) }
            }
        }
        viewModelScope.launch {
            RootManager.envState.collect { env ->
                _uiState.update { it.copy(rootEnv = env) }
            }
        }
        refreshRootStatus(forceNewShell = false)
        loadApps()
    }

    fun refreshStatus() {
        val status = ShizukuManager.refreshStatus(context)
        _uiState.update {
            it.copy(
                status = status,
                autoChargeEnabled = AutoChargeLimitPrefs.isEnabled(context),
                lastChargeAction = AutoChargeLimitPrefs.getLastAction(context)
            )
        }
    }

    fun refreshRootStatus(forceNewShell: Boolean = true) {
        if (_uiState.value.isCheckingRoot) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingRoot = true) }
            try {
                val env = RootManager.refreshRootStatus(context, forceNewShell = forceNewShell)
                _uiState.update { it.copy(rootEnv = env, isCheckingRoot = false) }
            } catch (_: Throwable) {
                _uiState.update { it.copy(isCheckingRoot = false) }
            }
        }
    }

    fun openRootManagerApp() {
        RootManager.openRootManagerOrLsposed(context)
    }

    fun requestShizukuPermission() {
        val started = ShizukuManager.requestPermission()
        if (!started) {
            _uiState.update {
                it.copy(consoleOutput = "Shizuku service is not active. Open Shizuku and start via Wireless Debugging first.")
            }
        }
    }

    fun toggleRealBatterySaver(enabled: Boolean) {
        viewModelScope.launch {
            val res = ShizukuManager.setRealBatterySaver(context, enabled)
            _uiState.update {
                it.copy(
                    batterySaverEnabled = if (res.isSuccess) enabled else it.batterySaverEnabled,
                    consoleOutput = if (res.isSuccess) {
                        "Real Battery Saver ${if (enabled) "ENABLED" else "DISABLED"} via Shizuku."
                    } else {
                        formatNotSupportedReason(res.stderr)
                    }
                )
            }
        }
    }

    fun setAutoChargeEnabled(enabled: Boolean) {
        AutoChargeLimitPrefs.setEnabled(context, enabled)
        if (!enabled) {
            AutoChargeLimitPrefs.setTriggered(context, false)
            viewModelScope.launch { ShizukuManager.resetChargingState(context) }
        }
        _uiState.update {
            it.copy(
                autoChargeEnabled = enabled,
                consoleOutput = if (enabled) {
                    "Auto Charge Turn-off armed at ${it.autoChargeLimit}%. Verified over 10s when limit hits."
                } else {
                    "Auto Charge Turn-off disabled and charging node restored."
                }
            )
        }
    }

    fun setAutoChargeLimit(limit: Int) {
        val clamped = SystemTweaksPolicy.clampChargeLimitPercent(limit)
        AutoChargeLimitPrefs.setLimitPercent(context, clamped)
        AutoChargeLimitPrefs.setTriggered(context, false)
        _uiState.update { it.copy(autoChargeLimit = clamped) }
    }

    fun testStopChargingNow() {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isTestingChargeStop = true,
                    consoleOutput = "Testing charge stop via hardware power control and waiting 10 seconds to verify..."
                )
            }
            val result = ShizukuManager.stopChargingVerified(context)
            _uiState.update {
                it.copy(
                    isTestingChargeStop = false,
                    autoChargeEnabled = AutoChargeLimitPrefs.isEnabled(context),
                    lastChargeAction = AutoChargeLimitPrefs.getLastAction(context),
                    consoleOutput = result.message + if (!result.verified && !result.supported) {
                        " Auto Charge Turn-off was turned off and Alert Mode is now active."
                    } else ""
                )
            }
        }
    }

    fun resetChargingNow() {
        viewModelScope.launch {
            val res = ShizukuManager.resetChargingState(context)
            _uiState.update {
                it.copy(
                    lastChargeAction = AutoChargeLimitPrefs.getLastAction(context),
                    consoleOutput = if (res.isSuccess) "Charging state restored to normal." else formatNotSupportedReason(res.stderr)
                )
            }
        }
    }

    fun applyTweakPreset(preset: TweakPresetSpec) {
        if (_uiState.value.isApplyingPreset) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isApplyingPreset = true,
                    consoleOutput = "Capturing pre-change snapshot for ${preset.title}..."
                )
            }
            val snapshotItems = linkedMapOf<String, String>()
            preset.snapshotTargets.forEach { target ->
                val cur = ShizukuManager.runShellCommand("settings get ${target.namespace} ${target.key}")
                val valStr = if (cur.isSuccess) cur.stdout.trim().ifBlank { "null" } else "null"
                snapshotItems["${target.namespace}:${target.key}"] = valStr
            }
            UndoSnapshotStore.saveSnapshot(
                context = context,
                key = preset.id,
                toolName = "System Tweaks",
                title = preset.title,
                items = snapshotItems,
                preserveExisting = true
            )

            var okCount = 0
            var firstErr = ""
            preset.commands.forEach { cmd ->
                val res = ShizukuManager.runLoggedShellCommand(
                    context = context,
                    toolName = preset.title,
                    command = cmd,
                    verified = true
                )
                if (res.isSuccess) okCount++ else if (firstErr.isBlank()) firstErr = res.stderr
            }

            _uiState.update {
                it.copy(
                    isApplyingPreset = false,
                    batterySaverEnabled = when (preset) {
                        TweakPresetSpec.BATTERY_SAVER_PRO -> okCount > 0
                        TweakPresetSpec.SMOOTH_PERFORMANCE, TweakPresetSpec.STOCK_RESTORE -> false
                        else -> it.batterySaverEnabled
                    },
                    consoleOutput = if (okCount == preset.commands.size) {
                        "Applied ${preset.title} ($okCount/${preset.commands.size} commands) with Undo Snapshot saved."
                    } else if (okCount > 0) {
                        "Applied $okCount/${preset.commands.size} commands for ${preset.title}. ${formatNotSupportedReason(firstErr)}"
                    } else {
                        formatNotSupportedReason(firstErr)
                    }
                )
            }
        }
    }

    fun restoreUndoSnapshot(snapshot: UndoSnapshot) {
        viewModelScope.launch {
            val cmds = SystemTweaksPolicy.buildUndoCommandsFromSnapshot(snapshot)
            if (cmds.isEmpty()) {
                UndoSnapshotStore.removeSnapshot(context, snapshot.key)
                _uiState.update { it.copy(consoleOutput = "Snapshot ${snapshot.title} cleared.") }
                return@launch
            }
            var ok = 0
            var firstErr = ""
            cmds.forEach { cmd ->
                val res = ShizukuManager.runLoggedShellCommand(
                    context = context,
                    toolName = "Undo Restore",
                    command = cmd,
                    verified = true
                )
                if (res.isSuccess) ok++ else if (firstErr.isBlank()) firstErr = res.stderr
            }
            if (ok == cmds.size) {
                UndoSnapshotStore.removeSnapshot(context, snapshot.key)
            }
            _uiState.update {
                it.copy(
                    consoleOutput = if (ok == cmds.size) {
                        "Restored ${snapshot.title} to pre-tweak state."
                    } else {
                        "Restored $ok/${cmds.size} items from ${snapshot.title}. ${formatNotSupportedReason(firstErr)}"
                    }
                )
            }
        }
    }

    fun updateSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun loadApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingApps = true) }
            val list = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val protected = ProtectedAppsGuard.getProtectedPackages(context)
                val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
                val runtimePrefixes = listOf(
                    "android.permission.CAMERA",
                    "android.permission.RECORD_AUDIO",
                    "android.permission.ACCESS_FINE_LOCATION",
                    "android.permission.ACCESS_COARSE_LOCATION",
                    "android.permission.READ_CONTACTS",
                    "android.permission.POST_NOTIFICATIONS",
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO"
                )
                packages.mapNotNull { pkg ->
                    val appInfo = pkg.applicationInfo ?: return@mapNotNull null
                    val isSys = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                    if (isSys && appInfo.enabled) return@mapNotNull null
                    val requested = (pkg.requestedPermissions ?: emptyArray())
                        .filter { it in runtimePrefixes }
                        .distinct()
                    val reason = protected[pkg.packageName]
                        ?: if (SystemTweaksPolicy.isCriticalSystemPackage(pkg.packageName)) "Core OS" else null
                    ManageableAppRow(
                        packageName = pkg.packageName,
                        label = appInfo.loadLabel(pm).toString(),
                        isEnabled = appInfo.enabled,
                        isSystem = isSys,
                        protectionReason = reason,
                        requestedRuntimePermissions = requested
                    )
                }.sortedWith(compareBy<ManageableAppRow> { it.protectionReason != null }.thenBy { !it.isEnabled }.thenBy { it.label.lowercase() })
            }
            _uiState.update { it.copy(apps = list, loadingApps = false) }
        }
    }

    fun forceStop(app: ManageableAppRow) {
        if (SystemTweaksPolicy.isCriticalSystemPackage(app.packageName)) {
            _uiState.update { it.copy(consoleOutput = "Blocked: ${app.label} is protected from Force Stop.") }
            return
        }
        viewModelScope.launch {
            val res = ShizukuManager.forceStopApp(context, app.packageName)
            _uiState.update {
                it.copy(consoleOutput = if (res.isSuccess) "Force-stopped ${app.label}" else formatNotSupportedReason(res.stderr))
            }
        }
    }

    fun toggleFreeze(app: ManageableAppRow) {
        if (app.isEnabled && SystemTweaksPolicy.isCriticalSystemPackage(app.packageName)) {
            _uiState.update { it.copy(consoleOutput = "Blocked: ${app.label} is protected from Freeze.") }
            return
        }
        viewModelScope.launch {
            if (app.isEnabled) {
                UndoSnapshotStore.saveSnapshot(
                    context = context,
                    key = "freeze_${app.packageName}",
                    toolName = "App Freezer",
                    title = "Unfreeze ${app.label}",
                    items = mapOf("pkg:${app.packageName}" to "enabled"),
                    preserveExisting = true
                )
            }
            val res = ShizukuManager.setAppFrozen(context, app.packageName, freeze = app.isEnabled)
            if (res.isSuccess) loadApps()
            _uiState.update {
                it.copy(
                    consoleOutput = if (res.isSuccess) {
                        "${if (app.isEnabled) "Frozen" else "Unfrozen"} ${app.label}"
                    } else {
                        formatNotSupportedReason(res.stderr)
                    }
                )
            }
        }
    }

    fun batchGrant(app: ManageableAppRow) {
        viewModelScope.launch {
            if (app.requestedRuntimePermissions.isEmpty()) {
                _uiState.update { it.copy(consoleOutput = "${app.label} has no common runtime permissions to grant.") }
                return@launch
            }
            val results = ShizukuManager.batchGrantPermissions(context, app.packageName, app.requestedRuntimePermissions)
            val ok = results.count { it.second.isSuccess }
            _uiState.update {
                it.copy(consoleOutput = "Granted $ok/${results.size} runtime permissions to ${app.label}.")
            }
        }
    }

    fun clearProLog() = ProActionsLogStore.clear(context)
}

private data class ProSubToolDescriptor(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
)

private data class HiddenSettingShortcut(
    val title: String,
    val subtitle: String,
    val intentProvider: () -> Intent
)

@Composable
fun ShizukuProToolsScreen(
    initialTab: Int = 0,
    initialToolKey: String? = null,
    onOpenToolRoute: (String) -> Unit = {},
    viewModel: ShizukuProViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.proLogs.collectAsStateWithLifecycle()
    val snapshots by viewModel.undoSnapshots.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedMode by remember(initialTab) {
        mutableStateOf(
            when (initialTab) {
                1 -> SystemHubMode.SHIZUKU
                2 -> SystemHubMode.TWEAKS
                else -> SystemHubMode.SHIZUKU
            }
        )
    }
    var activeToolKey by remember(initialToolKey) { mutableStateOf(initialToolKey) }
    var pendingPresetConfirm by remember { mutableStateOf<TweakPresetSpec?>(null) }
    var pendingRestoreSnap by remember { mutableStateOf<UndoSnapshot?>(null) }
    var pendingForceStopApp by remember { mutableStateOf<ManageableAppRow?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshStatus()
        viewModel.refreshRootStatus(forceNewShell = false)
    }

    when (activeToolKey) {
        "component_blocker" -> {
            ComponentBlockerToolScreen(onBack = { activeToolKey = null })
            return
        }
        "advanced_installer" -> {
            AdvancedInstallerToolScreen(onBack = { activeToolKey = null })
            return
        }
        "doze_standby" -> {
            DozeStandbyManagerToolScreen(onBack = { activeToolKey = null })
            return
        }
        "wakeup_inspector" -> {
            WakeupInspectorToolScreen(onBack = { activeToolKey = null })
            return
        }
        "job_manager" -> {
            BackgroundJobManagerToolScreen(onBack = { activeToolKey = null })
            return
        }
        "debloater", "freezer", "firewall" -> {
            val targetRoute = "tool/shizuku_${activeToolKey}"
            LaunchedEffect(activeToolKey) {
                activeToolKey = null
                onOpenToolRoute(targetRoute)
            }
        }
    }

    pendingPresetConfirm?.let { preset ->
        QuickConfirmTweakDialog(
            preset = preset,
            onConfirm = {
                pendingPresetConfirm = null
                viewModel.applyTweakPreset(preset)
            },
            onDismiss = { pendingPresetConfirm = null }
        )
    }

    pendingRestoreSnap?.let { snap ->
        AlertDialog(
            onDismissRequest = { pendingRestoreSnap = null },
            containerColor = ObsidianSysPalette.Card,
            title = { Text("Restore ${snap.title}?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary) },
            text = {
                Text(
                    "Re-applies ${snap.items.size} saved original settings and clears this snapshot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianSysPalette.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreSnap = null
                        viewModel.restoreUndoSnapshot(snap)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.Emerald, contentColor = Color.Black)
                ) { Text("Restore Now") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestoreSnap = null }) { Text("Cancel", color = ObsidianSysPalette.TextSecondary) }
            }
        )
    }

    pendingForceStopApp?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingForceStopApp = null },
            containerColor = ObsidianSysPalette.Card,
            title = { Text("Force Stop ${app.label}?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary) },
            text = { Text("Terminates background processes for ${app.packageName}.", style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        pendingForceStopApp = null
                        viewModel.forceStop(app)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ObsidianSysPalette.Rose, contentColor = Color.White)
                ) { Text("Force Stop") }
            },
            dismissButton = {
                TextButton(onClick = { pendingForceStopApp = null }) { Text("Cancel", color = ObsidianSysPalette.TextSecondary) }
            }
        )
    }

    val cCyan = ObsidianSysPalette.Cyan
    val cIndigo = ObsidianSysPalette.Indigo
    val cAmber = ObsidianSysPalette.Amber
    val cViolet = ObsidianSysPalette.Violet
    val cEmerald = ObsidianSysPalette.Emerald
    val cRose = ObsidianSysPalette.Rose
    val proToolsCards = remember(cCyan, cIndigo, cAmber, cViolet, cEmerald, cRose) {
        listOf(
            ProSubToolDescriptor("advanced_installer", "Advanced Installer", "Batch .apk/.apks/.xapk/.apkm installs & scan bypass", Icons.Rounded.InstallMobile, cCyan),
            ProSubToolDescriptor("doze_standby", "Doze & Standby Manager", "Standby buckets, whitelist, presets & deep sleep", Icons.Rounded.Bedtime, cIndigo),
            ProSubToolDescriptor("wakeup_inspector", "Wakeup Inspector", "Alarm, wakelock & battery wakeup report", Icons.Rounded.Alarm, cAmber),
            ProSubToolDescriptor("job_manager", "Background Job Manager", "Inspect, cancel, run now or restrict jobs", Icons.Rounded.WorkHistory, cViolet),
            ProSubToolDescriptor("firewall", "App Firewall", "Block per-app background Wi-Fi & mobile data", Icons.Rounded.Security, cEmerald),
            ProSubToolDescriptor("debloater", "Debloater", "Disable or uninstall preloaded bloatware safely", Icons.Rounded.DeleteOutline, cRose),
            ProSubToolDescriptor("freezer", "App Freezer", "Freeze background apps & batch wake cleanly", Icons.Rounded.Apps, cCyan),
            ProSubToolDescriptor("component_blocker", "Component Blocker", "Block auto-start receivers, services & trackers", Icons.Rounded.ExtensionOff, cViolet)
        )
    }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filteredApps = remember(state.apps, debouncedQuery) {
        val q = debouncedQuery
        if (q.isEmpty()) state.apps.take(30)
        else state.apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }.take(30)
    }

    val hiddenShortcuts = remember {
        listOf(
            HiddenSettingShortcut("Wireless Debugging", "Pair & start Shizuku over Wi-Fi without a PC") {
                Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            },
            HiddenSettingShortcut("Battery Usage & History", "Detailed per-app battery drain breakdown") {
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            },
            HiddenSettingShortcut("Usage Access Permissions", "Grant or inspect app usage stats access") {
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
            },
            HiddenSettingShortcut("Radio Info / Phone Testing", "Inspect cellular LTE/5G band, signal & IMS status") {
                Intent(Intent.ACTION_MAIN).apply {
                    component = ComponentName("com.android.phone", "com.android.phone.settings.RadioInfo")
                }
            },
            HiddenSettingShortcut("Private DNS & Network Settings", "Quick jump to system network configuration") {
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ObsidianSysPalette.Bg, ObsidianSysPalette.BgAlt)))
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("shizuku_pro_tools_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dual_readiness_header") {
            DualReadinessHeaderCard(
                shizukuStatus = state.status,
                rootEnv = state.rootEnv,
                isCheckingRoot = state.isCheckingRoot,
                consoleOutput = state.consoleOutput,
                onGrantShizuku = viewModel::requestShizukuPermission,
                onRefreshShizuku = viewModel::refreshStatus,
                onRecheckRoot = { viewModel.refreshRootStatus(forceNewShell = true) },
                onOpenRootManager = viewModel::openRootManagerApp,
                onOpenTutorials = { onOpenToolRoute("tool/pro_tutorials") }
            )
        }

        item(key = "sys_hub_mode_switcher") {
            SystemHubModeSwitcher(
                selectedMode = selectedMode,
                snapshotCount = snapshots.size,
                onSelect = { selectedMode = it }
            )
        }

        when (selectedMode) {
            SystemHubMode.SHIZUKU -> {
                item(key = "shizuku_section_title") {
                    Text("Shizuku Power Suite (No Root)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.Cyan)
                }

                items(proToolsCards, key = { it.key }) { card ->
                    ObsidianProToolLaunchCard(card = card, onClick = { activeToolKey = card.key })
                }

                item(key = "battery_guard_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianSysPalette.Card,
                        border = BorderStroke(1.dp, ObsidianSysPalette.Emerald.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = ObsidianSysPalette.Emerald)
                                    Column {
                                        Text("Real Battery Saver", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                                        Text("Enable Android system low_power mode via Shizuku.", style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                                    }
                                }
                                Switch(
                                    checked = state.batterySaverEnabled,
                                    onCheckedChange = viewModel::toggleRealBatterySaver,
                                    modifier = Modifier.testTag("shizuku_battery_saver_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = ObsidianSysPalette.Amber)
                                    Column {
                                        Text("Auto Charge Guard (${state.autoChargeLimit}%)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                                        Text("Pauses hardware charging at limit (10s verified).", style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                                    }
                                }
                                Switch(
                                    checked = state.autoChargeEnabled,
                                    onCheckedChange = viewModel::setAutoChargeEnabled,
                                    modifier = Modifier.testTag("shizuku_auto_charge_switch")
                                )
                            }

                            Slider(
                                value = state.autoChargeLimit.toFloat(),
                                onValueChange = { viewModel.setAutoChargeLimit(it.toInt()) },
                                valueRange = SystemTweaksPolicy.MIN_CHARGE_LIMIT.toFloat()..SystemTweaksPolicy.MAX_CHARGE_LIMIT.toFloat(),
                                steps = 6,
                                colors = SliderDefaults.colors(thumbColor = ObsidianSysPalette.Amber, activeTrackColor = ObsidianSysPalette.Amber)
                            )
                            Text("Last status: ${state.lastChargeAction}", style = MaterialTheme.typography.labelSmall, color = ObsidianSysPalette.TextSecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !state.isTestingChargeStop,
                                    onClick = viewModel::testStopChargingNow,
                                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("shizuku_stop_charge_now")
                                ) {
                                    Text(if (state.isTestingChargeStop) "Verifying (10s)…" else "Verify & Stop", color = ObsidianSysPalette.TextPrimary, maxLines = 1)
                                }
                                OutlinedButton(
                                    enabled = !state.isTestingChargeStop,
                                    onClick = viewModel::resetChargingNow,
                                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("shizuku_reset_charge_now")
                                ) {
                                    Text("Restore Charge", color = ObsidianSysPalette.Cyan, maxLines = 1)
                                }
                            }
                        }
                    }
                }

                item(key = "quick_app_control_header") {
                    Text("Quick App Control & Batch Grant", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                }

                item(key = "shizuku_app_search_field") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::updateSearch,
                        placeholder = { Text("Search installed apps…", color = ObsidianSysPalette.TextSecondary) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = ObsidianSysPalette.PillTrack,
                            unfocusedContainerColor = ObsidianSysPalette.PillTrack,
                            focusedTextColor = ObsidianSysPalette.TextPrimary,
                            unfocusedTextColor = ObsidianSysPalette.TextPrimary,
                            focusedBorderColor = ObsidianSysPalette.Cyan,
                            unfocusedBorderColor = ObsidianSysPalette.Border
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("shizuku_app_search")
                    )
                }

                items(filteredApps, key = { it.packageName }) { app ->
                    val isProt = app.protectionReason != null
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianSysPalette.Card,
                        border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ObsidianSysPalette.TextPrimary)
                                    Text(
                                        "${app.packageName} • ${if (app.isEnabled) "Active" else "Frozen"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (app.isEnabled) ObsidianSysPalette.TextSecondary else ObsidianSysPalette.Amber
                                    )
                                    if (isProt) {
                                        Text("Protected (${app.protectionReason})", style = MaterialTheme.typography.labelSmall, color = ObsidianSysPalette.Amber)
                                    }
                                }
                                if (isProt) Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = ObsidianSysPalette.Amber)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !isProt,
                                    onClick = { pendingForceStopApp = app },
                                    border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.StopCircle, contentDescription = null, tint = ObsidianSysPalette.Rose, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Force Stop", color = ObsidianSysPalette.TextPrimary)
                                }
                                if (app.requestedRuntimePermissions.isNotEmpty()) {
                                    OutlinedButton(
                                        onClick = { viewModel.batchGrant(app) },
                                        border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = ObsidianSysPalette.Cyan, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Grant (${app.requestedRuntimePermissions.size})", color = ObsidianSysPalette.Cyan)
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "hidden_settings_header") {
                    Text("System & Wireless ADB Shortcuts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                }

                itemsIndexed(hiddenShortcuts, key = { idx, item -> "hidden_${idx}_${item.title}" }) { _, item ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ObsidianSysPalette.Card,
                        border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = ObsidianSysPalette.TextPrimary)
                                Text(item.subtitle, style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(item.intentProvider()) }
                                        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                                },
                                border = BorderStroke(1.dp, ObsidianSysPalette.Border),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Launch, contentDescription = "Open ${item.title}", tint = ObsidianSysPalette.Cyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            SystemHubMode.ROOT -> {
                item(key = "root_suite_section") {
                    RootSuiteCardList(
                        rootEnv = state.rootEnv,
                        isCheckingRoot = state.isCheckingRoot,
                        onRecheckRoot = { viewModel.refreshRootStatus(forceNewShell = true) },
                        onOpenRootManager = viewModel::openRootManagerApp,
                        onOpenToolRoute = onOpenToolRoute
                    )
                }
            }

            SystemHubMode.TWEAKS -> {
                item(key = "tweaks_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("One-Tap Tweak Presets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.Indigo)
                        Text("Every preset automatically saves an Undo Snapshot before applying changes.", style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
                    }
                }
                items(TweakPresetSpec.entries, key = { it.id }) { preset ->
                    TweakPresetCard(
                        preset = preset,
                        isRunning = state.isApplyingPreset,
                        onRequestApply = { selected ->
                            if (SystemTweaksPolicy.requiresConfirmation(selected.riskLevel)) {
                                pendingPresetConfirm = selected
                            } else {
                                viewModel.applyTweakPreset(selected)
                            }
                        }
                    )
                }
            }

            SystemHubMode.SAFETY -> {
                item(key = "safety_section") {
                    SafetySnapshotsAndLogSection(
                        snapshots = snapshots,
                        logs = logs,
                        onRestoreSnapshot = { pendingRestoreSnap = it },
                        onClearLogs = viewModel::clearProLog
                    )
                }
            }
        }

        item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ObsidianProToolLaunchCard(
    card: ProSubToolDescriptor,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSysPalette.Card,
        border = BorderStroke(1.dp, card.accent.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("pro_tool_card_${card.key}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(card.accent.copy(alpha = 0.08f), Color.Transparent)))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(card.accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(card.icon, contentDescription = card.title, tint = card.accent, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(card.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = ObsidianSysPalette.TextPrimary)
                    Surface(shape = CircleShape, color = card.accent.copy(alpha = 0.16f)) {
                        Text("SHIZUKU", style = MaterialTheme.typography.labelSmall, color = card.accent, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
                Text(card.subtitle, style = MaterialTheme.typography.bodySmall, color = ObsidianSysPalette.TextSecondary)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Open ${card.title}", tint = ObsidianSysPalette.TextSecondary)
        }
    }
}
