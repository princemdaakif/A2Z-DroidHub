package com.example.feature.tools.device

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.CleanProgressRing
import com.example.core.ui.InfoKeyValueRow
import com.example.core.ui.PermissionRationaleDialog
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.ThermalLogEntity
import com.example.data.local.UserSettings
import com.example.feature.home.BatteryStats
import com.example.feature.home.DeviceDashboardSnapshot
import com.example.feature.home.DeviceStatsCollector
import com.example.feature.home.DiagnosticTemperatureHelper
import com.example.feature.home.MetricProvenance
import com.example.feature.home.NOT_SUPPORTED
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. BATTERY TOOLS
// -----------------------------------------------------------------------------
@Composable
fun BatteryToolsSection(
    collector: DeviceStatsCollector,
    settings: UserSettings,
    onUpdateAlerts: (levelPct: Int?, levelOn: Boolean?, fullOn: Boolean?, tempOn: Boolean?, tempC: Float?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var battery by remember { mutableStateOf(collector.readBattery()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            battery = withContext(Dispatchers.Default) { collector.readBattery() }
            delay(1500L)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_battery_tools"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "bat_live") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("${battery.percentage}% · ${battery.statusText}", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "${battery.plugTypeText} · ${DiagnosticTemperatureHelper.formatTempDual(battery.temperatureC)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleStatusChip(battery.healthText)
                        SubtleStatusChip(DiagnosticTemperatureHelper.thermalSeverity(battery.temperatureC))
                    }
                }
                Spacer(Modifier.height(10.dp))
                InfoKeyValueRow("Voltage (${MetricProvenance.MEASURED.label})", "${battery.voltageMv} mV")
                InfoKeyValueRow("Live current (${MetricProvenance.MEASURED.label})", "${battery.currentMa} mA")
                InfoKeyValueRow("Power (${MetricProvenance.CALCULATED.label})", String.format(Locale.US, "%.2f W", battery.powerWatts))
                InfoKeyValueRow("Design capacity (${MetricProvenance.MEASURED.label})", battery.designCapacityMah?.let { "$it mAh" } ?: NOT_SUPPORTED)
                InfoKeyValueRow("Est. full capacity (${MetricProvenance.ESTIMATED.label})", battery.estimatedFullCapacityMah?.let { "$it mAh" } ?: NOT_SUPPORTED)
                InfoKeyValueRow("Health estimate (${MetricProvenance.CALCULATED.label})", battery.healthPercentEstimate?.let { "$it%" } ?: NOT_SUPPORTED)
                InfoKeyValueRow("Cycle count (${MetricProvenance.MEASURED.label})", battery.cycleCount?.toString() ?: NOT_SUPPORTED)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Android battery usage")
                }
            }
        }

        item(key = "bat_alerts") {
            CleanCard {
                Text("Battery alerts", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Charge limit reminder (${settings.batteryAlertLevelPct}%)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Notify when battery reaches ${settings.batteryAlertLevelPct}% while charging",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.batteryAlertLevelEnabled,
                        onCheckedChange = { onUpdateAlerts(null, it, null, null, null) }
                    )
                }
                Slider(
                    value = settings.batteryAlertLevelPct.toFloat(),
                    onValueChange = { onUpdateAlerts(it.roundToInt(), null, null, null, null) },
                    valueRange = 60f..95f,
                    steps = 6
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Full charge alert (100%)", style = MaterialTheme.typography.bodyMedium)
                        Text("Alert when charging completes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.batteryAlertFullEnabled,
                        onCheckedChange = { onUpdateAlerts(null, null, it, null, null) }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("High temperature alert (${settings.batteryHighTempThresholdC.roundToInt()} °C)", style = MaterialTheme.typography.bodyMedium)
                        Text("Alert if battery exceeds threshold", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.batteryHighTempAlertEnabled,
                        onCheckedChange = { onUpdateAlerts(null, null, null, it, null) }
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 2. CHARGER TESTER
// -----------------------------------------------------------------------------
@Composable
fun ChargerTesterSection(
    collector: DeviceStatsCollector,
    modifier: Modifier = Modifier
) {
    var liveBat by remember { mutableStateOf(collector.readBattery()) }
    val wattSamples = remember { mutableStateListOf<Float>() }
    var peakWatts by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val b = withContext(Dispatchers.Default) { collector.readBattery() }
            liveBat = b
            val w = b.powerWatts.coerceAtLeast(0f)
            wattSamples.add(w)
            if (wattSamples.size > 60) wattSamples.removeAt(0)
            if (w > peakWatts) peakWatts = w
            delay(1000L)
        }
    }

    val avgWatts = if (wattSamples.isNotEmpty()) wattSamples.average().toFloat() else 0f
    val rating = when {
        !liveBat.isCharging -> "Not charging — plug in a charger to test"
        peakWatts <= 0.1f -> "Device does not expose live charging current"
        peakWatts >= 25f -> "Super fast charging (${String.format(Locale.US, "%.1f W", peakWatts)} peak)"
        peakWatts >= 15f -> "Fast charging (${String.format(Locale.US, "%.1f W", peakWatts)} peak)"
        peakWatts >= 7.5f -> "Standard charging (${String.format(Locale.US, "%.1f W", peakWatts)} peak)"
        else -> "Slow charger or cable (${String.format(Locale.US, "%.1f W", peakWatts)} peak)"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_charger_tester"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "charger_summary") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = String.format(Locale.US, "%.2f W", liveBat.powerWatts),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = rating,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SubtleStatusChip(liveBat.plugTypeText)
                        SubtleStatusChip(DiagnosticTemperatureHelper.thermalSeverity(liveBat.temperatureC))
                    }
                }
                Spacer(Modifier.height(12.dp))
                InfoKeyValueRow("Voltage (${MetricProvenance.MEASURED.label})", String.format(Locale.US, "%.2f V (%d mV)", liveBat.voltageMv / 1000f, liveBat.voltageMv))
                InfoKeyValueRow("Current (${MetricProvenance.MEASURED.label})", "${abs(liveBat.currentMa)} mA")
                InfoKeyValueRow("Average power (${MetricProvenance.CALCULATED.label})", String.format(Locale.US, "%.2f W", avgWatts))
                InfoKeyValueRow("Peak power (${MetricProvenance.CALCULATED.label})", String.format(Locale.US, "%.2f W", peakWatts))
                InfoKeyValueRow(
                    "Temperature (${MetricProvenance.MEASURED.label})",
                    "${DiagnosticTemperatureHelper.formatTempDual(liveBat.temperatureC)} (${DiagnosticTemperatureHelper.thermalSeverity(liveBat.temperatureC)})"
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        wattSamples.clear()
                        peakWatts = 0f
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Reset session peak & graph")
                }
            }
        }

        item(key = "charger_graph") {
            CleanCard {
                Text("Live wattage (1s interval)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                LineSparkGraph(
                    values = wattSamples.toList(),
                    minFloor = 0f,
                    unitSuffix = "W"
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Note: Android reports battery-side voltage & current. Fast-charging adapters using proprietary dual-cell protocols may show lower or unexposed readings if restricted by the device kernel.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. THERMAL LOG
// -----------------------------------------------------------------------------
@Composable
fun ThermalLogSection(
    logs: List<ThermalLogEntity>,
    hottestMoments: List<ThermalLogEntity>,
    settings: UserSettings,
    onToggleThermalMonitor: (Boolean) -> Unit,
    onToggleHighTempAlert: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val timeFmt = remember { SimpleDateFormat("HH:mm · MMM d", Locale.US) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_thermal_log"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "thermal_ctrl") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Background thermal logger", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Logs battery temp, thermal throttling state & active app every minute",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.thermalMonitorEnabled,
                        onCheckedChange = onToggleThermalMonitor,
                        modifier = Modifier.testTag("thermal_logger_switch")
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Overheat alert (${settings.batteryHighTempThresholdC.roundToInt()} °C)", style = MaterialTheme.typography.bodyMedium)
                        Text("Notify when temperature crosses threshold", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.batteryHighTempAlertEnabled,
                        onCheckedChange = onToggleHighTempAlert
                    )
                }
            }
        }

        item(key = "thermal_graph") {
            CleanCard {
                Text("Temperature timeline (${logs.size} samples)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                if (logs.size < 2) {
                    Text(
                        "Enable the thermal logger above to record minute-by-minute temperature readings.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LineSparkGraph(
                        values = logs.map { it.batteryTempC },
                        minFloor = 20f,
                        unitSuffix = "°C"
                    )
                }
            }
        }

        item(key = "thermal_hot_header") {
            SectionHeader("Hottest moments")
        }

        if (hottestMoments.isEmpty()) {
            item(key = "thermal_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Thermostat,
                    title = "No thermal logs yet",
                    subtitle = "Turn on the background thermal logger to track heat spikes and foreground apps."
                )
            }
        } else {
            items(hottestMoments, key = { it.id }) { entry ->
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.foregroundApp, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${timeFmt.format(Date(entry.timestampMs))} · ${entry.thermalStatusLabel} · ${DiagnosticTemperatureHelper.thermalSeverity(entry.batteryTempC)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SubtleStatusChip(DiagnosticTemperatureHelper.formatTempDual(entry.batteryTempC))
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 4. PHONE HEALTH CHECK
// -----------------------------------------------------------------------------
private enum class CheckStatus { PASS, WARN, FAIL }

private data class HealthCheckItem(
    val title: String,
    val detail: String,
    val status: CheckStatus
)

@Composable
fun PhoneHealthCheckSection(
    collector: DeviceStatsCollector,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var isRunning by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<HealthCheckItem>>(emptyList()) }
    var score by remember { mutableStateOf<Int?>(null) }

    fun runHealthCheck() {
        if (isRunning) return
        scope.launch {
            isRunning = true
            delay(350L)
            val snap = withContext(Dispatchers.Default) { collector.collectSnapshot() }
            val list = mutableListOf<HealthCheckItem>()

            // 1. Battery health & temperature
            val batStatus = when {
                snap.battery.healthText == "Dead" || snap.battery.healthText == "Overheat" || snap.battery.temperatureC >= 45f -> CheckStatus.FAIL
                snap.battery.temperatureC >= 40f || (snap.battery.healthPercentEstimate != null && snap.battery.healthPercentEstimate < 80) -> CheckStatus.WARN
                else -> CheckStatus.PASS
            }
            list += HealthCheckItem(
                "Battery & thermals",
                "${snap.battery.healthText} · ${String.format(Locale.US, "%.1f °C", snap.battery.temperatureC)} · ${snap.battery.percentage}%",
                batStatus
            )

            // 2. Storage free space
            val freePct = (100 - (snap.storage.internalUsedFraction * 100).toInt()).coerceIn(0, 100)
            val storageStatus = when {
                freePct < 8 -> CheckStatus.FAIL
                freePct < 18 -> CheckStatus.WARN
                else -> CheckStatus.PASS
            }
            list += HealthCheckItem(
                "Internal storage",
                "${formatBytes(snap.storage.internalFreeBytes)} free ($freePct%)",
                storageStatus
            )

            // 3. RAM pressure
            val ramPct = (snap.ram.usedFraction * 100).toInt()
            val ramStatus = when {
                ramPct >= 92 -> CheckStatus.FAIL
                ramPct >= 82 -> CheckStatus.WARN
                else -> CheckStatus.PASS
            }
            list += HealthCheckItem(
                "Memory pressure",
                "$ramPct% used (${formatBytes(snap.ram.availableBytes)} available)",
                ramStatus
            )

            // 4. Security patch recency
            val patchYear = snap.device.securityPatch.take(4).toIntOrNull() ?: 2020
            val patchStatus = when {
                patchYear < 2022 -> CheckStatus.FAIL
                patchYear < 2024 -> CheckStatus.WARN
                else -> CheckStatus.PASS
            }
            list += HealthCheckItem(
                "Security patch",
                "${snap.device.securityPatch} · ${snap.device.androidVersion}",
                patchStatus
            )

            // 5. System integrity
            val rootEnv = com.example.feature.root.RootManager.envState.value
            val rootOk = if (rootEnv.lastCheckedMs > 0L) {
                rootEnv.accessState == com.example.feature.root.RootAccessState.NOT_ROOTED
            } else {
                snap.device.rootStatus.equals("Not rooted", ignoreCase = true)
            }
            list += HealthCheckItem(
                "System integrity",
                if (rootEnv.lastCheckedMs > 0L) rootEnv.summaryLabel else snap.device.rootStatus,
                if (rootOk) CheckStatus.PASS else CheckStatus.WARN
            )

            // 6. Hardware sensors
            val sensorStatus = if (snap.sensors.size >= 5) CheckStatus.PASS else CheckStatus.WARN
            list += HealthCheckItem(
                "Hardware sensors",
                "${snap.sensors.size} sensors active",
                sensorStatus
            )

            // 7. Display refresh
            list += HealthCheckItem(
                "Display & refresh rate",
                "${snap.device.resolution} · ${snap.device.refreshInfo.currentHz}/${snap.device.refreshInfo.maxHz} Hz",
                CheckStatus.PASS
            )

            val earned = list.sumOf {
                when (it.status) {
                    CheckStatus.PASS -> 100
                    CheckStatus.WARN -> 65
                    CheckStatus.FAIL -> 20
                }
            }
            score = if (list.isNotEmpty()) earned / list.size else 0
            results = list
            isRunning = false
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_phone_health"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "health_hero") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CleanProgressRing(
                        progress = (score ?: 0) / 100f,
                        centerTitle = score?.let { "$it%" } ?: "—",
                        centerSubtitle = "Score",
                        size = 86.dp,
                        strokeWidth = 8.dp
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Phone health check", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Runs automated battery, storage, RAM, security patch, integrity, sensor & display checks.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = ::runHealthCheck,
                            enabled = !isRunning,
                            modifier = Modifier.testTag("run_health_check_btn")
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(if (isRunning) "Checking…" else "Run check")
                        }
                    }
                }
            }
        }

        items(results, key = { it.title }) { item ->
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val (icon, tint, label) = when (item.status) {
                        CheckStatus.PASS -> Triple(Icons.Rounded.CheckCircle, MaterialTheme.colorScheme.primary, "Pass")
                        CheckStatus.WARN -> Triple(Icons.Rounded.WarningAmber, MaterialTheme.colorScheme.tertiary, "Warn")
                        CheckStatus.FAIL -> Triple(Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.error, "Fail")
                    }
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium)
                        Text(item.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    SubtleStatusChip(label)
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 5. USED-PHONE CHECKER (NO IMEI, STORAGE SPEED BENCHMARK, TEXT & IMAGE EXPORT)
// -----------------------------------------------------------------------------
@Composable
fun UsedPhoneCheckerSection(
    collector: DeviceStatsCollector,
    onExportText: () -> Unit,
    onExportImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<DeviceDashboardSnapshot?>(null) }
    var isBenchmarking by remember { mutableStateOf(false) }
    var writeMbps by remember { mutableStateOf<Double?>(null) }
    var readMbps by remember { mutableStateOf<Double?>(null) }

    LaunchedEffect(Unit) {
        snapshot = withContext(Dispatchers.Default) { collector.collectSnapshot() }
    }

    fun runStorageSpeedTest() {
        if (isBenchmarking) return
        scope.launch {
            isBenchmarking = true
            val (w, r) = withContext(Dispatchers.IO) {
                val testFile = File(context.cacheDir, "a2z_storage_bench.tmp")
                val totalBytes = 16 * 1024 * 1024 // 16 MB sequential test
                val chunk = ByteArray(256 * 1024) { (it % 251).toByte() }
                var wSpeed = 0.0
                var rSpeed = 0.0
                runCatching {
                    val t0 = System.nanoTime()
                    FileOutputStream(testFile).use { fos ->
                        var written = 0
                        while (written < totalBytes) {
                            fos.write(chunk)
                            written += chunk.size
                        }
                        fos.fd.sync()
                    }
                    val writeSec = ((System.nanoTime() - t0) / 1_000_000_000.0).coerceAtLeast(0.001)
                    wSpeed = (totalBytes / (1024.0 * 1024.0)) / writeSec

                    val t1 = System.nanoTime()
                    FileInputStream(testFile).use { fis ->
                        val buf = ByteArray(256 * 1024)
                        while (fis.read(buf) > 0) { /* read all */ }
                    }
                    val readSec = ((System.nanoTime() - t1) / 1_000_000.0 / 1000.0).coerceAtLeast(0.001)
                    rSpeed = (totalBytes / (1024.0 * 1024.0)) / readSec
                }
                runCatching { testFile.delete() }
                wSpeed to rSpeed
            }
            writeMbps = w
            readMbps = r
            isBenchmarking = false
        }
    }

    val snap = snapshot
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_used_phone_checker"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "used_header") {
            CleanCard {
                Text("Second-hand buyer inspection", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Verify hardware specs, battery wear, system integrity, sensors, and flash storage speed before buying a used phone. No IMEI or personal identifiers are read.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (snap != null) {
            item(key = "used_report") {
                CleanCard {
                    Text("Hardware & system summary", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    InfoKeyValueRow("Model", "${snap.device.brand} ${snap.device.model}")
                    InfoKeyValueRow("SoC / GPU", "${snap.cpu.socName} · ${snap.cpu.gpuRenderer}")
                    InfoKeyValueRow("RAM", formatBytes(snap.ram.totalBytes))
                    InfoKeyValueRow("Storage", "${formatBytes(snap.storage.internalTotalBytes)} total (${formatBytes(snap.storage.internalFreeBytes)} free)")
                    InfoKeyValueRow("Display", "${snap.device.resolution} · Max ${snap.device.refreshInfo.maxHz} Hz")
                    InfoKeyValueRow("Battery health", snap.battery.healthPercentEstimate?.let { "$it% (${snap.battery.healthText})" } ?: "${snap.battery.healthText} · $NOT_SUPPORTED")
                    InfoKeyValueRow("Battery cycles", snap.battery.cycleCount?.toString() ?: NOT_SUPPORTED)
                    InfoKeyValueRow("Root / Bootloader", snap.device.rootStatus)
                    InfoKeyValueRow("Security patch", snap.device.securityPatch)
                    InfoKeyValueRow("Active sensors", "${snap.sensors.size} detected")
                }
            }
        }

        item(key = "used_bench") {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Storage speed test", style = MaterialTheme.typography.titleMedium)
                        Text("16 MB sequential write & read check", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilledTonalButton(
                        onClick = ::runStorageSpeedTest,
                        enabled = !isBenchmarking,
                        modifier = Modifier.testTag("storage_bench_btn")
                    ) {
                        Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isBenchmarking) "Testing…" else "Run")
                    }
                }
                if (writeMbps != null && readMbps != null) {
                    Spacer(Modifier.height(10.dp))
                    InfoKeyValueRow("Sequential write", String.format(Locale.US, "%.1f MB/s", writeMbps))
                    InfoKeyValueRow("Sequential read", String.format(Locale.US, "%.1f MB/s", readMbps))
                }
            }
        }

        item(key = "used_export") {
            CleanCard {
                Text("Export buyer report", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExportText, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Text report")
                    }
                    FilledTonalButton(onClick = onExportImage, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share image")
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 6. LIVE OVERLAY CONTROLS
// -----------------------------------------------------------------------------
@Composable
fun LiveOverlayControlSection(
    settings: UserSettings,
    onToggleOverlay: (Boolean) -> Unit,
    onUpdateStyle: (scale: Float, alpha: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showOverlayRationale by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_live_overlay"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "overlay_card") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Layers, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Floating live stats overlay", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Draggable window showing live FPS, CPU clock, RAM %, battery temp & mA",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.overlayEnabled,
                        onCheckedChange = { enable ->
                            if (enable && !Settings.canDrawOverlays(context)) {
                                showOverlayRationale = true
                            } else {
                                onToggleOverlay(enable)
                            }
                        },
                        modifier = Modifier.testTag("overlay_enable_switch")
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                Text("Text size (${(settings.overlayScale * 100).roundToInt()}%)", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.overlayScale,
                    onValueChange = { onUpdateStyle(it, settings.overlayAlpha) },
                    valueRange = 0.75f..1.4f
                )
                Spacer(Modifier.height(6.dp))
                Text("Opacity (${(settings.overlayAlpha * 100).roundToInt()}%)", style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.overlayAlpha,
                    onValueChange = { onUpdateStyle(settings.overlayScale, it) },
                    valueRange = 0.4f..1.0f
                )
            }
        }

        item(key = "perf_live_and_history") {
            val sysVm: com.example.feature.tools.system.SystemToolsViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            val samples by LiveOverlayService.liveSamples.collectAsStateWithLifecycle()
            val sessions by sysVm.perfSessions.collectAsStateWithLifecycle()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CleanCard {
                    Text("Live FPS & thermal trace (${samples.size} samples)", style = MaterialTheme.typography.titleMedium)
                    val latest = samples.lastOrNull()
                    if (latest != null) {
                        Text(
                            "Now: ${latest.fps} FPS · ${latest.cpuMhz} MHz · RAM ${latest.ramPct}% · ${String.format(Locale.US, "%.1f°C", latest.tempC)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Turn on the overlay to record a live FPS, CPU clock, and temperature session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                CleanCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Saved performance sessions (${sessions.size})", style = MaterialTheme.typography.titleMedium)
                        if (sessions.isNotEmpty()) {
                            TextButton(onClick = sysVm::clearPerformanceSessions) { Text("Clear") }
                        }
                    }
                    if (sessions.isEmpty()) {
                        Text("Sessions save automatically when you turn the overlay off.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        sessions.take(8).forEach { s ->
                            val durSec = ((s.endTimeMs - s.startTimeMs) / 1000L).coerceAtLeast(1L)
                            Text(
                                "${durSec}s · Avg ${s.avgFpsEstimate} FPS · Peak ${String.format(Locale.US, "%.1f°C", s.peakTempC)} · Peak ${s.peakCpuMhz} MHz · -${s.batteryUsedPct}% bat",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showOverlayRationale) {
        PermissionRationaleDialog(
            title = "Display over other apps",
            message = "A2Z DroidHub needs the 'Appear on top' permission to draw the draggable live FPS, CPU, RAM, and battery overlay over other apps.",
            confirmLabel = "Open permission",
            onConfirm = {
                showOverlayRationale = false
                runCatching {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${context.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    )
                }
            },
            onDismiss = { showOverlayRationale = false }
        )
    }
}

// -----------------------------------------------------------------------------
// 7. SENSOR VIEWER
// -----------------------------------------------------------------------------
@Composable
fun SensorViewerSection(
    collector: DeviceStatsCollector,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sensors = remember { collector.collectSnapshot().sensors }
    var accel by remember { mutableStateOf("Waiting…") }
    var gyro by remember { mutableStateOf("Not available") }
    var mag by remember { mutableStateOf("Not available") }
    var light by remember { mutableStateOf("Not available") }
    var proximity by remember { mutableStateOf("Not available") }
    var pressure by remember { mutableStateOf("Not available") }

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                when (e.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> accel = String.format(Locale.US, "%.2f, %.2f, %.2f m/s²", e.values[0], e.values[1], e.values[2])
                    Sensor.TYPE_GYROSCOPE -> gyro = String.format(Locale.US, "%.2f, %.2f, %.2f rad/s", e.values[0], e.values[1], e.values[2])
                    Sensor.TYPE_MAGNETIC_FIELD -> mag = String.format(Locale.US, "%.1f, %.1f, %.1f µT", e.values[0], e.values[1], e.values[2])
                    Sensor.TYPE_LIGHT -> light = String.format(Locale.US, "%.1f lux", e.values[0])
                    Sensor.TYPE_PROXIMITY -> proximity = String.format(Locale.US, "%.1f cm", e.values[0])
                    Sensor.TYPE_PRESSURE -> pressure = String.format(Locale.US, "%.1f hPa", e.values[0])
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        listOf(
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD,
            Sensor.TYPE_LIGHT,
            Sensor.TYPE_PROXIMITY,
            Sensor.TYPE_PRESSURE
        ).forEach { type ->
            sm?.getDefaultSensor(type)?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }
        onDispose { sm?.unregisterListener(listener) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_sensor_viewer"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "live_readings") {
            CleanCard {
                Text("Live sensor telemetry", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                InfoKeyValueRow("Accelerometer", accel)
                InfoKeyValueRow("Gyroscope", gyro)
                InfoKeyValueRow("Magnetometer", mag)
                InfoKeyValueRow("Ambient light", light)
                InfoKeyValueRow("Proximity", proximity)
                InfoKeyValueRow("Barometer", pressure)
            }
        }
        item(key = "sensor_list_hdr") {
            SectionHeader("All hardware sensors (${sensors.size})")
        }
        if (sensors.isEmpty()) {
            item(key = "no_sensors") {
                CleanEmptyState(Icons.Rounded.Sensors, "No sensors reported", "This device did not expose standard Android sensors.")
            }
        } else {
            items(sensors, key = { "${it.name}_${it.typeName}_${it.vendor}" }) { s ->
                CleanCard {
                    Text(s.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${s.typeName} · ${s.vendor} · ${String.format(Locale.US, "%.2f mA", s.powerMa)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 8. EXPORT DEVICE INFO (TEXT & SHARE-READY IMAGE ONLY — NO PDF)
// -----------------------------------------------------------------------------
@Composable
fun ExportDeviceInfoSection(
    collector: DeviceStatsCollector,
    onExportText: () -> Unit,
    onExportImage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val snap = remember { collector.collectSnapshot() }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_export_device"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "exp_card") {
            CleanCard {
                Text("Export device report", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Share a clean plain-text spec sheet or a high-resolution summary image card.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                InfoKeyValueRow("Device", "${snap.device.brand} ${snap.device.model}")
                InfoKeyValueRow("Android", "${snap.device.androidVersion} (API ${snap.device.apiLevel})")
                InfoKeyValueRow("SoC", snap.cpu.socName)
                InfoKeyValueRow("RAM / Storage", "${formatBytes(snap.ram.totalBytes)} / ${formatBytes(snap.storage.internalTotalBytes)}")
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExportText, modifier = Modifier.weight(1f).testTag("export_device_text_btn")) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Text report")
                    }
                    FilledTonalButton(onClick = onExportImage, modifier = Modifier.weight(1f).testTag("export_device_img_btn")) {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share image")
                    }
                }
            }
        }
    }
}

@Composable
private fun LineSparkGraph(
    values: List<Float>,
    minFloor: Float,
    unitSuffix: String
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxVal = (values.maxOrNull() ?: 10f).coerceAtLeast(minFloor + 5f)
    val minVal = (values.minOrNull() ?: minFloor).coerceAtMost(minFloor)
    val span = (maxVal - minVal).coerceAtLeast(1f)

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                String.format(Locale.US, "Min %.1f %s", values.minOrNull() ?: 0f, unitSuffix),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                String.format(Locale.US, "Max %.1f %s", values.maxOrNull() ?: 0f, unitSuffix),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(6.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp)) {
            val h = size.height
            val w = size.width
            drawLine(gridColor, Offset(0f, h * 0.5f), Offset(w, h * 0.5f), strokeWidth = 1f)
            drawLine(gridColor, Offset(0f, h - 2f), Offset(w, h - 2f), strokeWidth = 1f)
            if (values.size >= 2) {
                val path = Path()
                values.forEachIndexed { idx, v ->
                    val x = (idx.toFloat() / (values.size - 1)) * w
                    val y = h - (((v - minVal) / span) * (h - 12f)) - 6f
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = lineColor, style = Stroke(width = 5f, cap = StrokeCap.Round))
            }
        }
    }
}
