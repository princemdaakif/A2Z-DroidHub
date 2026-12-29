package com.example.feature.audiotoolbox

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AudioFindDeviceScreen(
    deviceInfo: ConnectedAudioDeviceInfo,
    isScanning: Boolean,
    statusMessage: String,
    bleDevices: List<BleSignalDevice>,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val requiredPerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    var permDeniedNote by remember { mutableStateOf(false) }

    val scanPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val allGranted = result.values.all { it }
        if (allGranted) {
            permDeniedNote = false
            onStartScan()
        } else {
            permDeniedNote = true
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopScan() }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_find_device_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "find_header") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BLE Signal Meter",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = if (isScanning) "Scanning" else "Idle",
                        color = if (isScanning) AudioToolboxColors.Good else AudioToolboxColors.TextSecondary
                    )
                }

                Text(
                    text = "Signal meter only works when your earbuds or speaker actively send a Bluetooth Low Energy (BLE) signal. Many classic earbuds stop advertising inside a closed case. No GPS or map location is promised.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )

                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = AudioToolboxColors.Accent
                )

                if (permDeniedNote) {
                    Text(
                        text = "Permission is needed only while you scan for BLE signals.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.Danger
                    )
                }

                Button(
                    onClick = {
                        if (isScanning) {
                            onStopScan()
                        } else {
                            val missing = requiredPerms.any {
                                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                            }
                            if (missing) {
                                scanPermLauncher.launch(requiredPerms)
                            } else {
                                onStartScan()
                            }
                        }
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isScanning) AudioToolboxColors.Danger else AudioToolboxColors.PrimaryButtonBg,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("find_scan_btn")
                ) {
                    Icon(
                        imageVector = if (isScanning) Icons.Rounded.Stop else Icons.Rounded.BluetoothSearching,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(if (isScanning) "Stop BLE scan" else "Scan BLE signal")
                }
            }
        }

        if (bleDevices.isEmpty()) {
            item(key = "find_empty") {
                AudioSurfaceCard {
                    Text(
                        text = if (isScanning) {
                            "Searching for nearby BLE beacons… If \"${deviceInfo.deviceName}\" does not appear after 10–15 seconds, it may not transmit a BLE signal while paired or boxed."
                        } else {
                            "Tap Scan BLE signal to measure RSSI signal strength."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = AudioToolboxColors.TextSecondary
                    )
                }
            }
        } else {
            items(bleDevices, key = { it.address }) { dev ->
                val accent = when {
                    dev.smoothedRssiDbm >= -58f -> AudioToolboxColors.Good
                    dev.smoothedRssiDbm >= -75f -> AudioToolboxColors.Accent
                    else -> AudioToolboxColors.Warn
                }
                AudioSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = dev.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AudioToolboxColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (dev.isLikelyConnectedDevice) {
                                    AudioBadgePill("Matched", AudioToolboxColors.Good)
                                }
                            }
                            Text(
                                text = "${dev.proximityLabel} · ${dev.address}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AudioToolboxColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "${dev.smoothedRssiDbm.roundToInt()} dBm",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                    }

                    LinearProgressIndicator(
                        progress = { dev.strengthFraction },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                        color = accent,
                        trackColor = AudioToolboxColors.SliderTrack
                    )

                    if (dev.rssiHistory.size >= 2) {
                        BleRssiSparkline(
                            history = dev.rssiHistory,
                            lineColor = accent,
                            modifier = Modifier.fillMaxWidth().height(42.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BleRssiSparkline(
    history: List<Int>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (history.size < 2) return@Canvas
        val path = Path()
        val stepX = size.width / (history.size - 1).coerceAtLeast(1)
        history.forEachIndexed { idx, rssi ->
            val norm = ((rssi + 100f) / 60f).coerceIn(0f, 1f)
            val x = idx * stepX
            val y = size.height - norm * size.height
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }
}

@Composable
fun AudioAutomationScreen(
    config: AudioAutomationConfig,
    sleepRemainingMs: Long,
    listeningSessionSeconds: Long,
    monitorRunning: Boolean,
    launchableApps: List<LaunchableAudioApp>,
    onLoadApps: () -> Unit,
    onUpdateConfig: ((AudioAutomationConfig) -> AudioAutomationConfig) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onCancelSleepTimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showAppPicker by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        onLoadApps()
    }

    if (showAppPicker) {
        AlertDialog(
            onDismissRequest = { showAppPicker = false },
            title = { Text("Choose app to open on connect") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(launchableApps, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    onUpdateConfig {
                                        it.copy(
                                            autoOpenAppEnabled = true,
                                            autoOpenPackageName = app.packageName,
                                            autoOpenAppLabel = app.label
                                        )
                                    }
                                    showAppPicker = false
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
                                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAppPicker = false }) { Text("Close") }
            }
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_automation_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Sleep Timer Card
        item(key = "sleep_timer_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Timer, contentDescription = null, tint = AudioToolboxColors.Accent)
                        Text(
                            text = "Sleep Timer",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.TextPrimary
                        )
                    }
                    if (sleepRemainingMs > 0L) {
                        val m = sleepRemainingMs / 60_000L
                        val s = (sleepRemainingMs % 60_000L) / 1000L
                        AudioBadgePill("${m}m ${s}s left", AudioToolboxColors.Good)
                    }
                }
                Text(
                    text = "Pauses music/video playback automatically when the timer ends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(15, 30, 45, 60).forEach { mins ->
                        FilledTonalButton(
                            onClick = {
                                ensureNotificationPermissionIfNeeded()
                                onStartSleepTimer(mins)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("${mins}m")
                        }
                    }
                }
                if (sleepRemainingMs > 0L) {
                    OutlinedButton(
                        onClick = onCancelSleepTimer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel sleep timer")
                    }
                }
            }
        }

        // 2. Auto Volume & Open App on Connect
        item(key = "on_connect_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "On Bluetooth Connect",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AudioToolboxColors.TextPrimary
                    )
                    AudioBadgePill(
                        text = if (monitorRunning) "Monitor on" else "Standby",
                        color = if (monitorRunning) AudioToolboxColors.Good else AudioToolboxColors.TextSecondary
                    )
                }

                // Auto Volume
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto set media volume", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
                        Text("Sets media volume to ${config.autoVolumePercent}% on connect", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }
                    Switch(
                        checked = config.autoVolumeEnabled,
                        onCheckedChange = { checked ->
                            if (checked) ensureNotificationPermissionIfNeeded()
                            onUpdateConfig { it.copy(autoVolumeEnabled = checked) }
                        }
                    )
                }
                if (config.autoVolumeEnabled) {
                    Slider(
                        value = config.autoVolumePercent.toFloat(),
                        onValueChange = { pct ->
                            onUpdateConfig { it.copy(autoVolumePercent = pct.roundToInt()) }
                        },
                        valueRange = 10f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = AudioToolboxColors.PrimaryButtonBg,
                            activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                            inactiveTrackColor = AudioToolboxColors.SliderTrack
                        )
                    )
                }

                // Auto Open App
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto open music / audio app", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
                        Text(
                            text = if (config.autoOpenAppLabel.isNotBlank()) "Selected: ${config.autoOpenAppLabel}" else "Choose an app to open when earbuds connect",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.autoOpenAppEnabled,
                        onCheckedChange = { checked ->
                            if (checked) {
                                ensureNotificationPermissionIfNeeded()
                                if (config.autoOpenPackageName.isBlank()) {
                                    showAppPicker = true
                                } else {
                                    onUpdateConfig { it.copy(autoOpenAppEnabled = true) }
                                }
                            } else {
                                onUpdateConfig { it.copy(autoOpenAppEnabled = false) }
                            }
                        }
                    )
                }
                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (config.autoOpenAppLabel.isBlank()) "Select music / audio app" else "Change app (${config.autoOpenAppLabel})")
                }
                Text(
                    text = "Android restricts background app launches when the screen is locked; a 1-tap launch notification is also posted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
            }
        }

        // 3. Alerts & Ear Care Card
        item(key = "alerts_card") {
            AudioSurfaceCard {
                Text(
                    text = "Battery, Disconnect & Listening Alerts",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Low battery alert", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
                        Text("Notify at ≤ ${config.lowBatteryThresholdPct}% (when device reports battery)", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }
                    Switch(
                        checked = config.lowBatteryAlertEnabled,
                        onCheckedChange = { checked ->
                            if (checked) ensureNotificationPermissionIfNeeded()
                            onUpdateConfig { it.copy(lowBatteryAlertEnabled = checked) }
                        }
                    )
                }
                if (config.lowBatteryAlertEnabled) {
                    Slider(
                        value = config.lowBatteryThresholdPct.toFloat(),
                        onValueChange = { thr ->
                            onUpdateConfig { it.copy(lowBatteryThresholdPct = thr.roundToInt()) }
                        },
                        valueRange = 10f..35f,
                        colors = SliderDefaults.colors(
                            thumbColor = AudioToolboxColors.PrimaryButtonBg,
                            activeTrackColor = AudioToolboxColors.PrimaryButtonBg,
                            inactiveTrackColor = AudioToolboxColors.SliderTrack
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Disconnect alert", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
                        Text("Alert with short vibration if earbuds disconnect unexpectedly", style = MaterialTheme.typography.bodySmall, color = AudioToolboxColors.TextSecondary)
                    }
                    Switch(
                        checked = config.disconnectAlertEnabled,
                        onCheckedChange = { checked ->
                            if (checked) ensureNotificationPermissionIfNeeded()
                            onUpdateConfig { it.copy(disconnectAlertEnabled = checked) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Listening break reminder", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = AudioToolboxColors.TextPrimary)
                        val activeMin = (listeningSessionSeconds / 60L)
                        Text(
                            text = if (listeningSessionSeconds > 0L) "Every ${config.listeningReminderMinutes} min · Active: ${activeMin}m" else "Remind every ${config.listeningReminderMinutes} min",
                            style = MaterialTheme.typography.bodySmall,
                            color = AudioToolboxColors.TextSecondary
                        )
                    }
                    Switch(
                        checked = config.listeningReminderEnabled,
                        onCheckedChange = { checked ->
                            if (checked) ensureNotificationPermissionIfNeeded()
                            onUpdateConfig { it.copy(listeningReminderEnabled = checked) }
                        }
                    )
                }
                if (config.listeningReminderEnabled) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 90, 120).forEach { mins ->
                            val selected = config.listeningReminderMinutes == mins
                            OutlinedButton(
                                onClick = { onUpdateConfig { it.copy(listeningReminderMinutes = mins) } },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text(if (selected) "✓${mins}m" else "${mins}m")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioTestReportScreen(
    deviceInfo: ConnectedAudioDeviceInfo,
    results: AudioTestSessionResults,
    shopName: String,
    technicianName: String,
    savedReports: List<SavedReportItem>,
    onUpdateShopInfo: (String, String) -> Unit,
    onMarkLeft: (AudioTestStatus) -> Unit,
    onMarkRight: (AudioTestStatus) -> Unit,
    onMarkMic: (AudioTestStatus) -> Unit,
    onMarkButton: (AudioTestStatus) -> Unit,
    onGenerateAndSharePdf: (String, String) -> Unit,
    onOpenReport: (SavedReportItem) -> Unit,
    onShareReport: (SavedReportItem) -> Unit,
    onDeleteReport: (SavedReportItem) -> Unit,
    onPinWidget: () -> Unit,
    modifier: Modifier = Modifier
) {
    var localShop by remember(shopName) { mutableStateOf(shopName) }
    var localTech by remember(technicianName) { mutableStateOf(technicianName) }
    var customerLabel by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    fun cycleStatus(cur: AudioTestStatus): AudioTestStatus = when (cur) {
        AudioTestStatus.NOT_RUN -> AudioTestStatus.PASS
        AudioTestStatus.PASS -> AudioTestStatus.ISSUE
        AudioTestStatus.ISSUE, AudioTestStatus.PARTIAL -> AudioTestStatus.NOT_RUN
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("audio_test_report_screen"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "widget_pin_card") {
            AudioSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Widgets, contentDescription = null, tint = AudioToolboxColors.Accent)
                        Text(
                            text = "Home Screen Widget",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AudioToolboxColors.TextPrimary
                        )
                    }
                    AudioBadgePill("Glance")
                }
                Text(
                    text = "Shows real connected device name, reported battery %, codec, and 1-tap Equalizer shortcut right on your launcher.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AudioToolboxColors.TextSecondary
                )
                FilledTonalButton(
                    onClick = onPinWidget,
                    modifier = Modifier.fillMaxWidth().testTag("report_pin_widget_btn")
                ) {
                    Text("Add Audio Toolbox Widget")
                }
            }
        }

        item(key = "shop_checklist") {
            AudioSurfaceCard {
                Text(
                    text = "Shop & Customer Diagnostic Summary",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )
                AudioKeyValueRow("Device", deviceInfo.deviceName)
                AudioKeyValueRow("Battery", deviceInfo.batteryDisplay)
                AudioKeyValueRow("Codec", deviceInfo.codec.summaryLabel)

                Spacer(Modifier.height(4.dp))
                Text("Tap a check below to cycle Pass / Issue:", style = MaterialTheme.typography.labelMedium, color = AudioToolboxColors.TextSecondary)

                ChecklistToggleRow("Left speaker / bud", results.leftChannelStatus) {
                    onMarkLeft(cycleStatus(results.leftChannelStatus))
                }
                ChecklistToggleRow("Right speaker / bud", results.rightChannelStatus) {
                    onMarkRight(cycleStatus(results.rightChannelStatus))
                }
                ChecklistToggleRow("Mic (${results.micSourceUsed})", results.micStatus) {
                    onMarkMic(cycleStatus(results.micStatus))
                }
                ChecklistToggleRow("Media / earbud buttons", results.mediaButtonStatus) {
                    onMarkButton(cycleStatus(results.mediaButtonStatus))
                }
                AudioKeyValueRow(
                    label = "Approx. delay",
                    value = results.delayApproxMs?.let { "~${it} ms" } ?: results.delayMethodNote
                )
                AudioKeyValueRow(
                    label = "Frequency sweep",
                    value = results.sweepNotes
                )
            }
        }

        item(key = "report_fields") {
            AudioSurfaceCard {
                Text(
                    text = "Export Shareable PDF Report",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary
                )
                OutlinedTextField(
                    value = localShop,
                    onValueChange = {
                        localShop = it
                        onUpdateShopInfo(it, localTech)
                    },
                    label = { Text("Shop / Store name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = localTech,
                    onValueChange = {
                        localTech = it
                        onUpdateShopInfo(localShop, it)
                    },
                    label = { Text("Technician name (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerLabel,
                    onValueChange = { customerLabel = it },
                    label = { Text("Customer name / Serial / SKU (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Condition & remarks") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { onGenerateAndSharePdf(customerLabel, notes) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AudioToolboxColors.PrimaryButtonBg,
                        contentColor = AudioToolboxColors.PrimaryButtonText
                    ),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("generate_pdf_btn")
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Generate & share PDF report")
                }
            }
        }

        if (savedReports.isNotEmpty()) {
            item(key = "saved_pdfs_header") {
                Text(
                    text = "Saved PDF reports (${savedReports.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AudioToolboxColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            items(savedReports, key = { it.filePath }) { pdf ->
                AudioSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pdf.fileName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = AudioToolboxColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${dateFmt.format(Date(pdf.createdAtMs))} · ${(pdf.sizeBytes / 1024).coerceAtLeast(1)} KB",
                                style = MaterialTheme.typography.bodySmall,
                                color = AudioToolboxColors.TextSecondary
                            )
                        }
                        Row {
                            IconButton(
                                onClick = { onOpenReport(pdf) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open PDF", tint = AudioToolboxColors.Accent)
                            }
                            IconButton(
                                onClick = { onShareReport(pdf) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = AudioToolboxColors.Accent)
                            }
                            IconButton(
                                onClick = { onDeleteReport(pdf) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete PDF", tint = AudioToolboxColors.Danger)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChecklistToggleRow(
    label: String,
    status: AudioTestStatus,
    onClick: () -> Unit
) {
    val badgeColor = when (status) {
        AudioTestStatus.PASS -> AudioToolboxColors.Good
        AudioTestStatus.ISSUE -> AudioToolboxColors.Danger
        AudioTestStatus.PARTIAL -> AudioToolboxColors.Accent
        AudioTestStatus.NOT_RUN -> AudioToolboxColors.TextSecondary
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = AudioToolboxColors.CardSubtle,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = AudioToolboxColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            AudioBadgePill(status.label, badgeColor)
        }
    }
}
