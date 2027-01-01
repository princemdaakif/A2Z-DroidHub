package com.example.feature.tools.battery

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.core.ui.DsHeroCard
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.ChargeGuardDao
import com.example.data.local.ChargeGuardEventEntity
import com.example.feature.home.BatteryStats
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.home.formatDurationShort
import com.example.feature.tools.system.ChargeGuardConfig
import com.example.feature.tools.system.SystemToolsPrefs
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

@HiltViewModel
class ChargeGuardViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: SystemToolsPrefs,
    private val dao: ChargeGuardDao,
    private val collector: DeviceStatsCollector,
    private val rootController: ChargeGuardRootController
) : ViewModel() {

    val config: StateFlow<ChargeGuardConfig> = prefs.chargeGuard

    val history: StateFlow<List<ChargeGuardEventEntity>> = dao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alertWorkedCount: StateFlow<Int> = dao.observeAlertCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val avgTimeAboveTargetMs: StateFlow<Long?> = dao.observeAvgTimeAboveTargetMs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val endedAtOrBelowCount: StateFlow<Int> = dao.observeSessionsAtOrBelowTargetCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _battery = MutableStateFlow(BatteryStats())
    val battery: StateFlow<BatteryStats> = _battery.asStateFlow()

    private val _isRooted = MutableStateFlow(false)
    val isRooted: StateFlow<Boolean> = _isRooted.asStateFlow()

    private val _verifyingRoot = MutableStateFlow(false)
    val verifyingRoot: StateFlow<Boolean> = _verifyingRoot.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _chargingPolicy = MutableStateFlow<String?>(null)
    val chargingPolicy: StateFlow<String?> = _chargingPolicy.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _isRooted.value = rootController.isRootAvailable()
            _chargingPolicy.value = ChargeGuardBrandHelper.readSystemChargingPolicy(context)
        }
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                _battery.value = collector.readBattery()
                delay(2_000L)
            }
        }
    }

    fun setMasterEnabled(enabled: Boolean) {
        prefs.updateChargeGuard { it.copy(enabled = enabled) }
        if (enabled) {
            ChargeGuardService.start(context)
        } else {
            val cfg = prefs.getChargeGuardSnapshot()
            if (cfg.verifiedRootNodePath.isNotBlank()) {
                viewModelScope.launch {
                    rootController.resumeCharging(cfg.verifiedRootNodePath, cfg.verifiedEnableValue, cfg.verifiedOriginalValue)
                }
            }
            ChargeGuardService.stop(context)
        }
    }

    fun updateConfig(transform: (ChargeGuardConfig) -> ChargeGuardConfig) {
        prefs.updateChargeGuard(transform)
        if (prefs.getChargeGuardSnapshot().enabled) {
            ChargeGuardService.start(context)
        }
    }

    fun verifyRootChargeStop() {
        if (_verifyingRoot.value) return
        viewModelScope.launch {
            _verifyingRoot.value = true
            _statusMessage.value = "Testing battery control node (10 seconds)…"
            val res = rootController.probeAndVerifySafeNode { progress ->
                _statusMessage.value = progress
            }
            if (res.supported) {
                prefs.updateChargeGuard {
                    it.copy(
                        verifiedRootNodePath = res.nodePath,
                        verifiedDisableValue = res.disableValue,
                        verifiedEnableValue = res.enableValue,
                        verifiedOriginalValue = res.originalValue,
                        rootChargeStopEnabled = true
                    )
                }
                dao.insert(
                    ChargeGuardEventEntity(
                        levelPct = _battery.value.percentage,
                        targetPct = config.value.targetPct,
                        action = "ROOT_VERIFY_OK",
                        result = res.message
                    )
                )
            } else {
                prefs.updateChargeGuard { it.copy(rootChargeStopEnabled = false) }
                dao.insert(
                    ChargeGuardEventEntity(
                        levelPct = _battery.value.percentage,
                        targetPct = config.value.targetPct,
                        action = "ROOT_VERIFY_FAIL",
                        result = res.message
                    )
                )
            }
            _statusMessage.value = res.message
            _verifyingRoot.value = false
        }
    }

    fun toggleRootChargeStop(enabled: Boolean) {
        val cfg = prefs.getChargeGuardSnapshot()
        if (enabled && cfg.verifiedRootNodePath.isBlank()) {
            verifyRootChargeStop()
            return
        }
        prefs.updateChargeGuard { it.copy(rootChargeStopEnabled = enabled) }
        if (!enabled && cfg.verifiedRootNodePath.isNotBlank()) {
            viewModelScope.launch {
                rootController.resumeCharging(cfg.verifiedRootNodePath, cfg.verifiedEnableValue, cfg.verifiedOriginalValue)
                dao.insert(
                    ChargeGuardEventEntity(
                        levelPct = _battery.value.percentage,
                        targetPct = cfg.targetPct,
                        action = "ROOT_RESUMED",
                        result = "Restored original charging state on disable"
                    )
                )
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch { dao.clearAll() }
    }

    fun computeEstimatedTimeToTarget(bat: BatteryStats, targetPct: Int): String {
        if (!bat.isCharging) return "Plug in charger to estimate"
        if (bat.percentage >= targetPct) return "Target reached (${bat.percentage}%)"
        val fullMah = bat.estimatedFullCapacityMah ?: bat.designCapacityMah
        val currentMa = abs(bat.currentMa)
        if (fullMah != null && currentMa >= 80) {
            val deltaPct = (targetPct - bat.percentage).coerceAtLeast(1)
            val neededMah = fullMah * (deltaPct / 100.0)
            val hours = neededMah / currentMa.toDouble()
            val ms = (hours * 3600_000.0).toLong().coerceIn(60_000L, 24L * 3600_000L)
            return "${formatDurationShort(ms)} (Estimated)"
        }
        val toFullMs = bat.chargeTimeRemainingMs
        if (toFullMs != null && toFullMs > 0 && bat.percentage < 100) {
            val ratio = (targetPct - bat.percentage).toDouble() / (100 - bat.percentage).coerceAtLeast(1).toDouble()
            val ms = (toFullMs * ratio).toLong().coerceAtLeast(60_000L)
            return "${formatDurationShort(ms)} (Estimated)"
        }
        return "Not available on this phone (charge current not reported yet)"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChargeGuardScreen(
    viewModel: ChargeGuardViewModel,
    modifier: Modifier = Modifier
) {
    val cfg by viewModel.config.collectAsStateWithLifecycle()
    val bat by viewModel.battery.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val alertsWorked by viewModel.alertWorkedCount.collectAsStateWithLifecycle()
    val avgOverMs by viewModel.avgTimeAboveTargetMs.collectAsStateWithLifecycle()
    val sessionsUnder by viewModel.endedAtOrBelowCount.collectAsStateWithLifecycle()
    val isRooted by viewModel.isRooted.collectAsStateWithLifecycle()
    val verifyingRoot by viewModel.verifyingRoot.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val chargingPolicy by viewModel.chargingPolicy.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val brandGuide = remember { ChargeGuardBrandHelper.buildGuide() }
    var rootSectionExpanded by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) viewModel.setMasterEnabled(true)
    }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                viewModel.updateConfig { it.copy(alarmSoundUri = uri.toString()) }
            }
        }
    }

    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val isIgnoringBatteryOpt = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val canFullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
        (nm?.canUseFullScreenIntent() == true)

    val timeToTarget = remember(bat, cfg.targetPct) {
        viewModel.computeEstimatedTimeToTarget(bat, cfg.targetPct)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("charge_guard_screen"),
        contentPadding = PaddingValues(DsSpace.lg),
        verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
    ) {
        item(key = "cg_perm_notif") {
            com.example.core.permissions.PermissionGuideBanner(
                kind = com.example.core.permissions.ToolPermissionKind.NOTIFICATIONS,
                customReason = "Required to display live charging speed, temperature, ETA, and the target % alarm notification."
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            item(key = "cg_perm_fullscreen") {
                com.example.core.permissions.PermissionGuideBanner(
                    kind = com.example.core.permissions.ToolPermissionKind.FULL_SCREEN_ALARM,
                    customReason = "Lets the cobalt & emerald charging cockpit and target % alarm appear on your lock screen."
                )
            }
        }
        // 1. Master Hero Card + Time to Target (Estimated)
        item(key = "cg_hero") {
            DsHeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryChargingFull,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(Modifier.width(DsSpace.md))
                    Column(Modifier.weight(1f)) {
                        Text("Charge Guard", style = DsType.screenTitle)
                        Text(
                            text = "${bat.percentage}% · ${bat.statusText} (${bat.plugTypeText})",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.enabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setMasterEnabled(enable)
                            }
                        },
                        modifier = Modifier.testTag("cg_master_switch")
                    )
                }
                Spacer(Modifier.height(DsSpace.md))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Time to ${cfg.targetPct}% target", style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(timeToTarget, style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                    }
                    SubtleStatusChip("Estimated")
                }
                Spacer(Modifier.height(DsSpace.xs))
                Text(
                    text = "Live rate: ${bat.currentMa} mA · ${String.format(Locale.US, "%.2f W", bat.powerWatts)} (Android API)",
                    style = DsType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 2. Alert Mode Target & Lower Resume Reminder
        item(key = "cg_alert_mode") {
            DsSectionHeader("Alert mode (works on every phone)")
            Spacer(Modifier.height(DsSpace.xs))
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Target charge level", style = DsType.sectionTitle)
                    SubtleStatusChip("${cfg.targetPct}%")
                }
                Slider(
                    value = cfg.targetPct.toFloat(),
                    onValueChange = { v -> viewModel.updateConfig { it.copy(targetPct = v.roundToInt()) } },
                    valueRange = 60f..100f,
                    steps = 39
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(60, 70, 80, 85, 90, 100).forEach { pct ->
                        FilterChip(
                            selected = cfg.targetPct == pct,
                            onClick = { viewModel.updateConfig { it.copy(targetPct = pct) } },
                            label = { Text("$pct%") }
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Low-battery plug-in reminder", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                        Text("Remind to plug in at ${cfg.resumePct}%", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.lowResumeReminderEnabled,
                        onCheckedChange = { on -> viewModel.updateConfig { it.copy(lowResumeReminderEnabled = on) } }
                    )
                }
                Slider(
                    value = cfg.resumePct.toFloat(),
                    onValueChange = { v -> viewModel.updateConfig { it.copy(resumePct = v.roundToInt()) } },
                    valueRange = 10f..60f,
                    steps = 49
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.md))

                Text("Alarm sound & volume (${cfg.alarmVolumePct}%)", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                Text(
                    text = "Plays on Alarm stream and repeats every 30s until unplugged, snoozed, or stopped.",
                    style = DsType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = cfg.alarmVolumePct.toFloat(),
                    onValueChange = { v -> viewModel.updateConfig { it.copy(alarmVolumePct = v.roundToInt()) } },
                    valueRange = 20f..100f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose Charge Guard alarm sound")
                                if (cfg.alarmSoundUri.isNotBlank()) {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(cfg.alarmSoundUri))
                                }
                            }
                            runCatching { ringtoneLauncher.launch(intent) }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Choose sound")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Vibrate", style = DsType.label)
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = cfg.vibrateEnabled,
                            onCheckedChange = { v -> viewModel.updateConfig { it.copy(vibrateEnabled = v) } }
                        )
                    }
                }

                if (!canFullScreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    Spacer(Modifier.height(DsSpace.md))
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Allow full-screen charging screen on lock screen")
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Live charging notification", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                        Text(
                            "Always shows temp, speed, watts, time & left ETA on plug-in",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.liveChargingNotifEnabled,
                        onCheckedChange = { on ->
                            viewModel.updateConfig { it.copy(liveChargingNotifEnabled = on) }
                            if (on) ChargeGuardService.start(context)
                        }
                    )
                }
                Spacer(Modifier.height(DsSpace.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Lock screen charging HUD", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                        Text(
                            "Auto-opens on locked screen with Stop (this charger) or permanent disable",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.lockScreenHudEnabled,
                        onCheckedChange = { on ->
                            viewModel.updateConfig {
                                it.copy(lockScreenHudEnabled = on, autoOpenLockScreenHud = on)
                            }
                        }
                    )
                }
                Spacer(Modifier.height(DsSpace.sm))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(context, ChargeGuardAlarmActivity::class.java).apply {
                                    putExtra(ChargeGuardAlarmActivity.EXTRA_LEVEL, bat.percentage)
                                    putExtra(ChargeGuardAlarmActivity.EXTRA_TARGET, cfg.targetPct)
                                    putExtra(ChargeGuardAlarmActivity.EXTRA_ALARM_MODE, false)
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Preview Lock Screen Charging HUD")
                }
            }
        }

        // 3. Schedule, AC-only & Reliability
        item(key = "cg_schedule") {
            DsSectionHeader("Schedule & reliability")
            Spacer(Modifier.height(DsSpace.xs))
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Only when plugged into AC", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                        Text("Ignore slow USB PC ports", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = cfg.acOnly,
                        onCheckedChange = { on -> viewModel.updateConfig { it.copy(acOnly = on) } }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Active hours schedule", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                        Text(
                            if (cfg.scheduleEnabled) "${cfg.scheduleStartHour}:00 to ${cfg.scheduleEndHour}:00"
                            else "Active all day",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.scheduleEnabled,
                        onCheckedChange = { on -> viewModel.updateConfig { it.copy(scheduleEnabled = on) } }
                    )
                }
                if (cfg.scheduleEnabled) {
                    Spacer(Modifier.height(DsSpace.sm))
                    Text("Start hour: ${cfg.scheduleStartHour}:00", style = DsType.label)
                    Slider(
                        value = cfg.scheduleStartHour.toFloat(),
                        onValueChange = { v -> viewModel.updateConfig { it.copy(scheduleStartHour = v.roundToInt()) } },
                        valueRange = 0f..23f,
                        steps = 22
                    )
                    Text("End hour: ${cfg.scheduleEndHour}:00", style = DsType.label)
                    Slider(
                        value = cfg.scheduleEndHour.toFloat(),
                        onValueChange = { v -> viewModel.updateConfig { it.copy(scheduleEndHour = v.roundToInt()) } },
                        valueRange = 0f..23f,
                        steps = 22
                    )
                    val selectedDays = remember(cfg.scheduleDaysCsv) {
                        cfg.scheduleDaysCsv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Sun", 2 to "Mon", 3 to "Tue", 4 to "Wed", 5 to "Thu", 6 to "Fri", 7 to "Sat").forEach { (dayNum, label) ->
                            val active = dayNum in selectedDays
                            FilterChip(
                                selected = active,
                                onClick = {
                                    val next = selectedDays.toMutableSet()
                                    if (active) next.remove(dayNum) else next.add(dayNum)
                                    viewModel.updateConfig { it.copy(scheduleDaysCsv = next.sorted().joinToString(",")) }
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.sm))
                if (!isIgnoringBatteryOpt) {
                    Text(
                        "Allow unrestricted battery usage so Charge Guard keeps watching overnight and after reboot.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(DsSpace.sm))
                    FilledTonalButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Exempt from battery optimization") }
                } else {
                    Text("Battery optimization exemption: Granted", style = DsType.label, color = MaterialTheme.colorScheme.primary)
                }

                if (!cfg.autoStartGuideShown) {
                    Spacer(Modifier.height(DsSpace.md))
                    Text("Auto-start tip (one-time guide)", style = DsType.label, color = MaterialTheme.colorScheme.primary)
                    Text(brandGuide.autoStartSteps, style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(DsSpace.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        OutlinedButton(onClick = { ChargeGuardBrandHelper.openAutoStartSettings(context) }) {
                            Text("Open auto-start")
                        }
                        FilledTonalButton(onClick = { viewModel.updateConfig { it.copy(autoStartGuideShown = true) } }) {
                            Text("Got it")
                        }
                    }
                }
            }
        }

        // 4. Phone's Own Built-in Charge Limit Shortcut
        item(key = "cg_builtin_shortcut") {
            DsSectionHeader("Built-in system charge limit")
            Spacer(Modifier.height(DsSpace.xs))
            DsSurfaceCard {
                Text(brandGuide.title, style = DsType.sectionTitle)
                Spacer(Modifier.height(DsSpace.xs))
                Text(brandGuide.steps, style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(DsSpace.xs))
                Text(brandGuide.note, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!chargingPolicy.isNullOrBlank()) {
                    Spacer(Modifier.height(DsSpace.sm))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("System charging policy:", style = DsType.label)
                        SubtleStatusChip("$chargingPolicy · Android API")
                    }
                }
                Spacer(Modifier.height(DsSpace.md))
                Button(
                    onClick = { ChargeGuardBrandHelper.openBuiltInChargeLimitSettings(context) },
                    modifier = Modifier.fillMaxWidth().testTag("cg_open_builtin_btn")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open phone's charge limit setting")
                }
            }
        }

        // 5. Advanced Mode: Real Charge Stop (Root Only, Off by Default)
        item(key = "cg_root_section") {
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Advanced (root)", style = DsType.sectionTitle)
                    }
                    OutlinedButton(onClick = { rootSectionExpanded = !rootSectionExpanded }) {
                        Icon(
                            if (rootSectionExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (rootSectionExpanded) "Hide" else "Details")
                    }
                }

                if (rootSectionExpanded) {
                    Spacer(Modifier.height(DsSpace.sm))
                    if (!isRooted) {
                        Text(
                            "Root access was not detected on this phone. Stopping charging at the hardware kernel level requires root (su). Alert mode and your phone's built-in charge limit above work safely without root.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Hardware charge stop writes to a verified kernel power_supply node only after a 10-second live test confirms charging actually stops. Original values are always restored when turned off.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(DsSpace.sm))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = cfg.rootWarningAccepted,
                                onCheckedChange = { ok -> viewModel.updateConfig { it.copy(rootWarningAccepted = ok) } }
                            )
                            Text(
                                "I understand hardware charge control uses root and should only run on a verified battery node.",
                                style = DsType.label
                            )
                        }
                        if (cfg.rootWarningAccepted) {
                            Spacer(Modifier.height(DsSpace.sm))
                            if (cfg.verifiedRootNodePath.isNotBlank()) {
                                Text(
                                    "Verified node: ${cfg.verifiedRootNodePath} (System file)",
                                    style = DsType.label,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Enable hardware charge stop", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                                Switch(
                                    checked = cfg.rootChargeStopEnabled,
                                    enabled = !verifyingRoot,
                                    onCheckedChange = viewModel::toggleRootChargeStop
                                )
                            }
                            Spacer(Modifier.height(DsSpace.xs))
                            FilledTonalButton(
                                onClick = viewModel::verifyRootChargeStop,
                                enabled = !verifyingRoot,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (verifyingRoot) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (verifyingRoot) "Verifying (10s)…" else "Run 10-second verification test")
                            }
                        }
                    }
                    if (!statusMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(DsSpace.sm))
                        Text(statusMessage!!, style = DsType.label, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // 6. Charge Guard Stats & History (Room)
        item(key = "cg_stats") {
            DsSectionHeader("Charge Guard stats & history")
            Spacer(Modifier.height(DsSpace.xs))
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Alerts fired", style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$alertsWorked", style = DsType.screenTitle)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Avg over target", style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            avgOverMs?.let { formatDurationShort(it) } ?: "0m",
                            style = DsType.screenTitle
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("At/below target", style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$sessionsUnder", style = DsType.screenTitle)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = DsSpace.md))
                if (history.isEmpty()) {
                    Text(
                        "No Charge Guard events recorded yet.",
                        style = DsType.bodySecondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                    history.take(20).forEach { ev ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${ev.action} · ${ev.levelPct}%", style = DsType.body.copy(fontWeight = FontWeight.Medium))
                                Text(ev.result, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(fmt.format(Date(ev.timestampMs)), style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(DsSpace.sm))
                    OutlinedButton(onClick = viewModel::clearHistory) { Text("Clear history") }
                }
            }
        }
    }
}
