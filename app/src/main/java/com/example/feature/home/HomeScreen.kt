package com.example.feature.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeveloperBoard
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsHeroCard
import com.example.core.ui.DsRadius
import com.example.core.ui.DsStatChip
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.SubtleShimmerBox
import com.example.core.ui.SubtleStatusChip
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenChargeGuard: () -> Unit = {},
    onOpenAccuracyCheck: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val tracking by viewModel.batteryTracking.collectAsStateWithLifecycle()
    val liveMonitor by viewModel.liveMonitorEnabled.collectAsStateWithLifecycle()
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val chargeGuard by viewModel.chargeGuardConfig.collectAsStateWithLifecycle()
    val liveSensor by viewModel.liveSensor.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showNotifRationale by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setLiveMonitorEnabled(true)
    }

    if (state.showBatteryHistoryScreen) {
        BackHandler { viewModel.openBatteryHistory(false) }
        BatteryHistoryScreen(
            tracking = tracking,
            onBack = { viewModel.openBatteryHistory(false) },
            modifier = modifier
        )
        return
    }

    val selectedCat = state.selectedCategory
    if (selectedCat != null) {
        BackHandler { viewModel.selectCategory(null) }
        val report = state.reports.firstOrNull { it.category == selectedCat }
        DeviceCategoryDetailView(
            report = report,
            liveSensor = liveSensor,
            userSettings = userSettings,
            tracking = tracking,
            onBack = { viewModel.selectCategory(null) },
            onCopyRow = { label, value ->
                viewModel.copySingleValue(label, value)
                Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
            },
            onTapSensor = { type, name -> viewModel.startLiveSensor(type, name) },
            onStopSensor = viewModel::stopLiveSensor,
            onOpenBatteryHistory = { viewModel.openBatteryHistory(true) },
            onSetLevelAlert = viewModel::setBatteryLevelAlert,
            onSetFullAlert = viewModel::setBatteryFullAlert,
            onSetTempAlert = viewModel::setBatteryTempAlert,
            modifier = modifier
        )
        return
    }

    if (!state.isLoaded) {
        Column(
            modifier = modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SubtleShimmerBox(Modifier.fillMaxWidth().height(160.dp))
            SubtleShimmerBox(Modifier.fillMaxWidth().height(92.dp))
            SubtleShimmerBox(Modifier.fillMaxWidth().height(92.dp))
        }
        return
    }

    val snap = state.snapshot
    val bat = snap.battery
    val query = state.searchQuery.trim()
    val searchResults = remember(state.reports, query) {
        if (query.isBlank()) emptyList()
        else state.reports.flatMap { cat ->
            cat.rows.filter {
                it.label.contains(query, ignoreCase = true) ||
                    it.value.contains(query, ignoreCase = true) ||
                    cat.category.title.contains(query, ignoreCase = true)
            }.map { cat.category.title to it }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("home_device_info_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Phone Summary Card
        item(key = "phone_summary_card") {
            DsHeroCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "${snap.device.brand} ${snap.device.model}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${snap.device.androidVersion} (API ${snap.device.apiLevel}) · ${snap.cpu.socName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    SubtleStatusChip("${snap.device.refreshInfo.currentHz} Hz")
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DsStatChip(
                        label = "Battery",
                        value = "${bat.percentage}% · ${String.format(Locale.US, "%.1f°C", bat.temperatureC)}",
                        modifier = Modifier.weight(1f)
                    )
                    DsStatChip(
                        label = "RAM used",
                        value = "${(snap.ram.usedFraction * 100).toInt()}%",
                        modifier = Modifier.weight(1f)
                    )
                    DsStatChip(
                        label = "Free",
                        value = formatBytes(snap.storage.internalFreeBytes),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Charge Guard card on Device Information with master switch
        item(key = "home_charge_guard_card") {
            DsSurfaceCard(
                modifier = Modifier
                    .clickable(onClick = onOpenChargeGuard)
                    .testTag("home_charge_guard_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Charge Guard",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (chargeGuard.enabled) {
                                "Active · Alert at ${chargeGuard.targetPct}% · Tap for limit settings"
                            } else {
                                "Off · Protect battery by alerting at ${chargeGuard.targetPct}%"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = chargeGuard.enabled,
                        onCheckedChange = viewModel::toggleChargeGuard,
                        modifier = Modifier.testTag("home_charge_guard_switch")
                    )
                }
            }
        }

        // Search field + Copy All / Share Report row
        item(key = "home_search_and_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::setSearchQuery,
                    placeholder = { Text("Search all specs (model, Widevine, UFS, camera, OIS...)") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("device_info_search_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            if (viewModel.copyAllReport()) {
                                Toast.makeText(context, "Copied full device report", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("home_copy_all_btn")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy all")
                    }
                    FilledTonalButton(
                        onClick = viewModel::shareFullTextReport,
                        modifier = Modifier.weight(1f).testTag("home_share_report_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share report")
                    }
                    OutlinedButton(
                        onClick = viewModel::exportAsImage,
                        modifier = Modifier.testTag("home_export_img")
                    ) {
                        Icon(Icons.Default.Image, contentDescription = "Share image card", modifier = Modifier.size(16.dp))
                    }
                }
                FilledTonalButton(
                    onClick = onOpenAccuracyCheck,
                    modifier = Modifier.fillMaxWidth().testTag("home_open_accuracy_check_btn")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Accuracy check (Cross-check phone specs)")
                }
            }
        }

        if (query.isNotBlank()) {
            item(key = "search_results_header") {
                Text(
                    text = "${searchResults.size} matches across all categories",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (searchResults.isEmpty()) {
                item(key = "search_empty") {
                    CleanCard {
                        Text(
                            text = "No specifications matched \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(searchResults, key = { (cat, row) -> "${cat}_${row.label}_${row.value.hashCode()}" }) { (catTitle, row) ->
                    DeviceInfoSpecRowCard(
                        row = row,
                        categoryBadge = catTitle,
                        onCopy = {
                            viewModel.copySingleValue(row.label, row.value)
                            Toast.makeText(context, "Copied ${row.label}", Toast.LENGTH_SHORT).show()
                        },
                        onClick = null
                    )
                }
            }
        } else {
            // 12-Category Clean List
            items(state.reports, key = { it.category.id }) { report ->
                DsSurfaceCard(
                    modifier = Modifier
                        .clickable { viewModel.selectCategory(report.category) }
                        .testTag("device_cat_${report.category.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = categoryIcon(report.category),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = report.category.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = report.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SubtleStatusChip("${report.rows.size}")
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open ${report.category.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Live status notification toggle
            item(key = "section_live_monitor") {
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Live status notification", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Show live battery temperature and RAM in notification shade",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = liveMonitor,
                            onCheckedChange = { enable ->
                                if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val ok = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (ok) viewModel.setLiveMonitorEnabled(true)
                                    else showNotifRationale = true
                                } else {
                                    viewModel.setLiveMonitorEnabled(enable)
                                }
                            },
                            modifier = Modifier.testTag("home_live_monitor_switch")
                        )
                    }
                }
            }
        }
    }

    if (showNotifRationale) {
        AlertDialog(
            onDismissRequest = { showNotifRationale = false },
            title = { Text("Allow notifications") },
            text = {
                Text("Notification permission is needed to keep the live battery temperature and RAM monitor visible in your status bar.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showNotifRationale = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showNotifRationale = false }) { Text("Not now") }
            }
        )
    }
}

@Composable
private fun DeviceCategoryDetailView(
    report: DeviceInfoCategoryReport?,
    liveSensor: LiveSensorReading?,
    userSettings: com.example.data.local.UserSettings,
    tracking: BatteryTrackingSummary,
    onBack: () -> Unit,
    onCopyRow: (String, String) -> Unit,
    onTapSensor: (Int, String) -> Unit,
    onStopSensor: () -> Unit,
    onOpenBatteryHistory: () -> Unit,
    onSetLevelAlert: (Boolean) -> Unit,
    onSetFullAlert: (Boolean) -> Unit,
    onSetTempAlert: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    if (report == null) return
    var localSearch by remember { mutableStateOf("") }
    val filteredRows = remember(report.rows, localSearch) {
        if (localSearch.isBlank()) report.rows
        else report.rows.filter {
            it.label.contains(localSearch, ignoreCase = true) ||
                it.value.contains(localSearch, ignoreCase = true)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("device_cat_detail_${report.category.id}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "cat_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("cat_detail_back_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to categories")
                }
                Column(Modifier.weight(1f)) {
                    Text(report.category.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(report.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (liveSensor != null && report.category == DeviceInfoCategory.SENSORS) {
            item(key = "live_sensor_banner") {
                DsHeroCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Live: ${liveSensor.sensorName}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onStopSensor) { Text("Stop") }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(liveSensor.valuesText, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Accuracy: ${liveSensor.accuracyText} · Source: Android API",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item(key = "cat_filter") {
            OutlinedTextField(
                value = localSearch,
                onValueChange = { localSearch = it },
                placeholder = { Text("Filter ${report.category.title.lowercase(Locale.US)}...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(filteredRows, key = { "${it.label}_${it.value.hashCode()}" }) { row ->
            DeviceInfoSpecRowCard(
                row = row,
                categoryBadge = null,
                onCopy = { onCopyRow(row.label, row.value) },
                onClick = if (report.category == DeviceInfoCategory.SENSORS && row.sensorType != null) {
                    { onTapSensor(row.sensorType, row.sensorName ?: row.label) }
                } else null
            )
        }

        // Preserve existing Battery History & Alerts inside Battery Category
        if (report.category == DeviceInfoCategory.BATTERY) {
            item(key = "battery_alerts_and_history") {
                CleanCard {
                    Text("Battery alerts", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Notify at ${userSettings.batteryAlertLevelPct}% charge", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = userSettings.batteryAlertLevelEnabled, onCheckedChange = onSetLevelAlert)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Notify at 100% full", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = userSettings.batteryAlertFullEnabled, onCheckedChange = onSetFullAlert)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("High temperature warning (${userSettings.batteryHighTempThresholdC.toInt()}°C)", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = userSettings.batteryHighTempAlertEnabled, onCheckedChange = onSetTempAlert)
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        "Tracked: ${tracking.totalChargeSessions} sessions · ${
                            if (tracking.totalTimeChargedMs > 0L) formatDurationShort(tracking.totalTimeChargedMs) else "0m"
                        }",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = onOpenBatteryHistory,
                        modifier = Modifier.fillMaxWidth().testTag("open_battery_history_btn")
                    ) {
                        Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Battery history & sessions")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceInfoSpecRowCard(
    row: DeviceInfoRow,
    categoryBadge: String?,
    onCopy: () -> Unit,
    onClick: (() -> Unit)?
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = DsRadius.shapeSm,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = row.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    SourceTagPill(row.source.label)
                    if (categoryBadge != null) {
                        SourceTagPill(categoryBadge)
                    }
                }
                Text(
                    text = row.value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!row.secondaryValue.isNullOrBlank()) {
                    Text(
                        text = "Secondary (${row.secondarySource?.label ?: "System"}): ${row.secondaryValue}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
                if (row.differs || !row.differenceNote.isNullOrBlank()) {
                    Surface(
                        shape = DsRadius.shapeSm,
                        color = DsColors.Warning.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "Differs: ${row.differenceNote ?: "value differs from secondary check by >5%"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = DsColors.Warning,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (onClick != null) {
                    Text(
                        text = "Tap to view live sensor values",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag("copy_row_${row.label.lowercase(Locale.US).replace(" ", "_")}")
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copy ${row.label}",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SourceTagPill(text: String) {
    val (containerColor, contentColor) = when (text) {
        "Android API" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "System file" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        "Shell" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        "Estimated" -> DsColors.Warning.copy(alpha = 0.2f) to DsColors.Warning
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = DsRadius.shapeSm,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (text == "Estimated") FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

private fun categoryIcon(cat: DeviceInfoCategory): ImageVector = when (cat) {
    DeviceInfoCategory.OVERVIEW -> Icons.Default.PhoneAndroid
    DeviceInfoCategory.BATTERY -> Icons.Default.BatteryChargingFull
    DeviceInfoCategory.PROCESSOR -> Icons.Default.Memory
    DeviceInfoCategory.GPU_GRAPHICS -> Icons.Default.DeveloperBoard
    DeviceInfoCategory.DISPLAY -> Icons.Default.DisplaySettings
    DeviceInfoCategory.MEMORY_STORAGE -> Icons.Default.Storage
    DeviceInfoCategory.CAMERA -> Icons.Default.CameraAlt
    DeviceInfoCategory.NETWORK -> Icons.Default.Wifi
    DeviceInfoCategory.SENSORS -> Icons.Default.Sensors
    DeviceInfoCategory.AUDIO_HAPTICS -> Icons.Default.GraphicEq
    DeviceInfoCategory.SECURITY -> Icons.Default.Security
    DeviceInfoCategory.SYSTEM_FEATURES -> Icons.Default.Smartphone
}
