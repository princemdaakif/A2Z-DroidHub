package com.example.feature.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.ExtensionOff
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WorkHistory
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    val batterySaverEnabled: Boolean = false,
    val autoChargeEnabled: Boolean = false,
    val autoChargeLimit: Int = 80,
    val lastChargeAction: String = "Idle",
    val isTestingChargeStop: Boolean = false,
    val searchQuery: String = "",
    val apps: List<ManageableAppRow> = emptyList(),
    val loadingApps: Boolean = false,
    val consoleOutput: String = "Ready. Open any Pro tool to authorize Shizuku when needed."
)

@HiltViewModel
class ShizukuProViewModel @Inject constructor(
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ShizukuProUiState(
            status = ShizukuManager.refreshStatus(context),
            autoChargeEnabled = AutoChargeLimitPrefs.isEnabled(context),
            autoChargeLimit = AutoChargeLimitPrefs.getLimitPercent(context),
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
        val clamped = limit.coerceIn(50, 100)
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
                    ManageableAppRow(
                        packageName = pkg.packageName,
                        label = appInfo.loadLabel(pm).toString(),
                        isEnabled = appInfo.enabled,
                        isSystem = isSys,
                        protectionReason = protected[pkg.packageName],
                        requestedRuntimePermissions = requested
                    )
                }.sortedWith(compareBy<ManageableAppRow> { it.protectionReason != null }.thenBy { !it.isEnabled }.thenBy { it.label.lowercase() })
            }
            _uiState.update { it.copy(apps = list, loadingApps = false) }
        }
    }

    fun forceStop(pkg: String) {
        viewModelScope.launch {
            val res = ShizukuManager.forceStopApp(context, pkg)
            _uiState.update {
                it.copy(consoleOutput = if (res.isSuccess) "Force-stopped $pkg" else formatNotSupportedReason(res.stderr))
            }
        }
    }

    fun toggleFreeze(app: ManageableAppRow) {
        viewModelScope.launch {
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
    val tabIndex: Int
)

private data class HiddenSettingShortcut(
    val title: String,
    val subtitle: String,
    val intentProvider: () -> Intent
)

@OptIn(ExperimentalLayoutApi::class)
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

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    var activeToolKey by remember(initialToolKey) { mutableStateOf(initialToolKey) }
    var showLogSheet by remember { mutableStateOf(false) }

    val tabs = listOf("Pro Tools", "Apps & Freeze", "Developer Tools")

    LaunchedEffect(Unit) {
        viewModel.refreshStatus()
    }

    // Active sub-tool view (each sub-tool asks for Shizuku ONLY when opened)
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

    BackHandler(enabled = showLogSheet) { showLogSheet = false }

    val proToolsCards = remember {
        listOf(
            ProSubToolDescriptor("advanced_installer", "Advanced Installer", "Batch .apk/.apks/.xapk/.apkm installs, permissions & scan bypass", Icons.Rounded.InstallMobile, 0),
            ProSubToolDescriptor("doze_standby", "Doze & Standby Manager", "Standby buckets, whitelist, presets, deep sleep test & schedules", Icons.Rounded.Bedtime, 0),
            ProSubToolDescriptor("wakeup_inspector", "Wakeup Inspector", "Alarm, wakelock & battery wakeup report + chart", Icons.Rounded.Alarm, 0),
            ProSubToolDescriptor("job_manager", "Background Job Manager", "Inspect, cancel, run now or restrict scheduled jobs", Icons.Rounded.WorkHistory, 0),
            ProSubToolDescriptor("firewall", "App Firewall", "Block per-app background Wi-Fi & mobile data via netpolicy", Icons.Rounded.Security, 0),
            ProSubToolDescriptor("debloater", "Debloater", "Disable or uninstall preloaded bloatware for current user", Icons.Rounded.DeleteOutline, 1),
            ProSubToolDescriptor("freezer", "App Freezer", "Freeze background apps or batch wake them up cleanly", Icons.Rounded.Apps, 1),
            ProSubToolDescriptor("component_blocker", "Component Blocker", "Block auto-start receivers, background services & ad trackers", Icons.Rounded.ExtensionOff, 1)
        )
    }

    val filteredApps = remember(state.apps, state.searchQuery) {
        val q = state.searchQuery.trim().lowercase()
        if (q.isEmpty()) state.apps.take(40)
        else state.apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }.take(40)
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
            HiddenSettingShortcut("Notification History", "System-level dismissed notification log") {
                Intent("android.settings.NOTIFICATION_HISTORY")
            },
            HiddenSettingShortcut("Private DNS & Network Settings", "Quick jump to system network configuration") {
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("shizuku_pro_tools_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = "Shizuku Status",
                                tint = when (state.status) {
                                    ShizukuStatus.READY -> DsColors.Success
                                    ShizukuStatus.PERMISSION_REQUIRED -> DsColors.Warning
                                    else -> MaterialTheme.colorScheme.error
                                }
                            )
                            Column {
                                Text("Shizuku Engine", style = DsType.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    when (state.status) {
                                        ShizukuStatus.READY -> "Connected & Authorized"
                                        ShizukuStatus.PERMISSION_REQUIRED -> "Running — tap any Pro tool or Authorize when ready"
                                        ShizukuStatus.NOT_RUNNING -> "Installed, but Shizuku service is stopped"
                                        ShizukuStatus.NOT_INSTALLED -> "Shizuku app not installed on this device"
                                    },
                                    style = DsType.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.refreshStatus() },
                            modifier = Modifier.testTag("shizuku_refresh_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.status == ShizukuStatus.PERMISSION_REQUIRED) {
                            Button(onClick = { viewModel.requestShizukuPermission() }, modifier = Modifier.testTag("shizuku_grant_button")) {
                                Text("Grant Shizuku")
                            }
                        }
                        if (state.status == ShizukuStatus.NOT_INSTALLED) {
                            Button(onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))) }
                            }) { Text("Get Shizuku") }
                        } else if (state.status == ShizukuStatus.NOT_RUNNING) {
                            OutlinedButton(onClick = {
                                runCatching {
                                    context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)?.let { context.startActivity(it) }
                                }
                            }) { Text("Open Shizuku App") }
                        }
                        OutlinedButton(onClick = { showLogSheet = !showLogSheet }) {
                            Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Actions Log (${logs.size})")
                        }
                        OutlinedButton(onClick = { onOpenToolRoute("tool/pro_tutorials") }) {
                            Icon(Icons.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Tutorials")
                        }
                    }

                    Text(
                        state.consoleOutput,
                        style = DsType.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (showLogSheet) {
            item {
                DsCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Pro Actions Log & Snapshots (${snapshots.size})", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Pro Actions Log", ProActionsLogStore.exportText(context)))
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Copy")
                                }
                                TextButton(onClick = { viewModel.clearProLog() }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Clear")
                                }
                            }
                        }
                        if (logs.isEmpty()) {
                            Text("No commands run yet.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                            logs.take(15).forEach { e ->
                                Text(
                                    "[${fmt.format(Date(e.timestampMs))}] ${e.toolName}: ${e.command} (exit=${e.exitCode}, verified=${e.verified})",
                                    style = DsType.labelSmall,
                                    color = if (e.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tabs.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(label) },
                        modifier = Modifier.testTag("shizuku_tab_$idx")
                    )
                }
            }
        }

        when (selectedTab) {
            0 -> {
                item { DsSectionHeader("Shizuku Pro Tools") }
                items(proToolsCards.filter { it.tabIndex == 0 }, key = { it.key }) { card ->
                    ProToolLaunchCard(card = card, onClick = { activeToolKey = card.key })
                }

                item { DsSectionHeader("Power & Battery Pro Tools") }
                item {
                    DsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Real Battery Saver", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                        SubtleStatusChip("PRO")
                                    }
                                    Text("Enable Android system low_power mode directly via Shizuku.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = state.batterySaverEnabled,
                                onCheckedChange = { viewModel.toggleRealBatterySaver(it) },
                                modifier = Modifier.testTag("shizuku_battery_saver_switch")
                            )
                        }
                    }
                }

                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("Auto Charge Turn-off (${state.autoChargeLimit}%)", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                            SubtleStatusChip("PRO")
                                        }
                                        Text(
                                            "Monitors battery level and pauses hardware charging when limit is reached (10s verified; switches to Alert Mode if unsupported).",
                                            style = DsType.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Switch(
                                    checked = state.autoChargeEnabled,
                                    onCheckedChange = { viewModel.setAutoChargeEnabled(it) },
                                    modifier = Modifier.testTag("shizuku_auto_charge_switch")
                                )
                            }

                            Slider(
                                value = state.autoChargeLimit.toFloat(),
                                onValueChange = { viewModel.setAutoChargeLimit(it.toInt()) },
                                valueRange = 60f..95f,
                                steps = 6
                            )
                            Text("Last status: ${state.lastChargeAction}", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !state.isTestingChargeStop,
                                    onClick = { viewModel.testStopChargingNow() },
                                    modifier = Modifier.testTag("shizuku_stop_charge_now")
                                ) {
                                    Text(if (state.isTestingChargeStop) "Verifying (10s)…" else "Stop Charging Now")
                                }
                                OutlinedButton(
                                    enabled = !state.isTestingChargeStop,
                                    onClick = { viewModel.resetChargingNow() },
                                    modifier = Modifier.testTag("shizuku_reset_charge_now")
                                ) {
                                    Text("Restore Charging")
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                item { DsSectionHeader("Apps & Package Pro Tools") }
                items(proToolsCards.filter { it.tabIndex == 1 }, key = { it.key }) { card ->
                    ProToolLaunchCard(card = card, onClick = { activeToolKey = card.key })
                }

                item { DsSectionHeader("Quick Force Stop & Batch Permission Grant") }
                item {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { viewModel.updateSearch(it) },
                        label = { Text("Search installed apps") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("shizuku_app_search")
                    )
                }
                items(filteredApps, key = { it.packageName }) { app ->
                    val isProt = app.protectionReason != null
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.label, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${app.packageName} • ${if (app.isEnabled) "Active" else "Frozen"}",
                                        style = DsType.bodySmall,
                                        color = if (app.isEnabled) MaterialTheme.colorScheme.onSurfaceVariant else DsColors.Warning
                                    )
                                    if (isProt) {
                                        Text("Protected (${app.protectionReason})", style = DsType.labelSmall, color = DsColors.Warning)
                                    }
                                }
                                if (isProt) Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = !isProt, onClick = { viewModel.forceStop(app.packageName) }) {
                                    Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Force Stop")
                                }
                                if (app.requestedRuntimePermissions.isNotEmpty()) {
                                    OutlinedButton(onClick = { viewModel.batchGrant(app) }) {
                                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                        Text("Grant (${app.requestedRuntimePermissions.size})")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                item { DsSectionHeader("Wireless ADB Pairing Helper") }
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Start Shizuku via Wireless Debugging", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Text(
                                "1. Enable Developer Options (Settings > About Phone > tap Build Number 7 times).\n" +
                                    "2. Turn on Wireless Debugging while on Wi-Fi.\n" +
                                    "3. Tap 'Pair device with pairing code' and enter it in Shizuku.\n" +
                                    "4. Return here or open any Pro tool to authorize.",
                                style = DsType.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                                    .onFailure { context.startActivity(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) }
                            }) {
                                Icon(Icons.Rounded.DeveloperMode, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Open Developer Options")
                            }
                        }
                    }
                }
                item { DsSectionHeader("Hidden Settings Launcher") }
                itemsIndexed(
                    items = hiddenShortcuts,
                    key = { idx, item -> "hidden_${idx}_${item.title}" }
                ) { _, item ->
                    DsCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(item.subtitle, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            OutlinedButton(onClick = {
                                runCatching { context.startActivity(item.intentProvider()) }
                                    .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
                            }) {
                                Icon(Icons.Rounded.Launch, contentDescription = "Open ${item.title}", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ProToolLaunchCard(
    card: ProSubToolDescriptor,
    onClick: () -> Unit
) {
    DsCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("pro_tool_card_${card.key}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(card.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(card.title, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                    SubtleStatusChip("PRO")
                }
                Text(card.subtitle, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = "Open ${card.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
