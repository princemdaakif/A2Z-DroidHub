package com.example.feature.home.widget

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanCard
import com.example.core.ui.SubtleShimmerBox
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.WidgetConfigEntity
import com.example.feature.home.formatBytes
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

/**
 * In-app Widget Picker driven solely by WidgetRegistry.
 * Renders live previews of all 12 widgets across Small, Medium, Large + v2.0 styles,
 * and pins them to the home screen via WidgetPinHelper.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WidgetPickerScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedSize by remember { mutableStateOf(WidgetSizeTier.MEDIUM) }
    var stylePreset by remember { mutableStateOf("SOLID") }
    var transparencyPct by remember { mutableIntStateOf(35) }
    var textColorMode by remember { mutableStateOf("AUTO") }
    var cornerRadiusDp by remember { mutableIntStateOf(20) }
    var refreshMinutes by remember { mutableIntStateOf(30) }
    var snapshot by remember { mutableStateOf<WidgetSnapshot?>(null) }
    var manualPinDialogText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        snapshot = withContext(Dispatchers.IO) {
            val ep = runCatching {
                EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    WidgetHiltEntryPoint::class.java
                )
            }.getOrNull()
            WidgetRegistry.collectSnapshot(context, db = ep?.database(), prefs = ep?.preferences())
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .testTag("widget_picker_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "widget_picker_intro") {
                CleanCard {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Preview all ${WidgetRegistry.allWidgets.size} responsive widgets in Small, Medium, or Large and pick a v2.0 style before adding to your home screen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Size", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            WidgetSizeTier.entries.forEach { tier ->
                                FilterChip(
                                    selected = selectedSize == tier,
                                    onClick = { selectedSize = tier },
                                    label = { Text("${tier.label} (${tier.gridLabel})") },
                                    modifier = Modifier.testTag("widget_size_${tier.name.lowercase()}")
                                )
                            }
                        }

                        Text("Widget style (v2.0)", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "TRANSPARENT" to "Transparent",
                                "GLASS" to "Glass",
                                "SOLID" to "Solid",
                                "OUTLINE" to "Outline",
                                "DYNAMIC" to "Dynamic"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = stylePreset == key,
                                    onClick = { stylePreset = key },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (stylePreset == "TRANSPARENT") {
                            Text("Transparency: $transparencyPct%", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = transparencyPct.toFloat(),
                                onValueChange = { transparencyPct = it.roundToInt().coerceIn(0, 100) },
                                valueRange = 0f..100f
                            )
                        }

                        Text("Text color & Corners (${cornerRadiusDp}dp)", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("AUTO" to "Text: Auto", "LIGHT" to "Text: Light", "DARK" to "Text: Dark").forEach { (key, label) ->
                                FilterChip(
                                    selected = textColorMode == key,
                                    onClick = { textColorMode = key },
                                    label = { Text(label) }
                                )
                            }
                            listOf(15, 30, 60).forEach { mins ->
                                FilterChip(
                                    selected = refreshMinutes == mins,
                                    onClick = { refreshMinutes = mins },
                                    label = { Text("${mins}m refresh") }
                                )
                            }
                        }
                        Slider(
                            value = cornerRadiusDp.toFloat(),
                            onValueChange = { cornerRadiusDp = it.roundToInt().coerceIn(8, 28) },
                            valueRange = 8f..28f
                        )
                    }
                }
            }

            if (snapshot == null) {
                items(count = 4, key = { "widget_shimmer_$it" }) { SubtleShimmerBox(Modifier.fillMaxWidth().height(120.dp)) }
            } else {
                val live = snapshot!!
                items(WidgetRegistry.allWidgets, key = { it.id }) { def ->
                    CleanCard(modifier = Modifier.testTag("widget_card_${def.id}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(def.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    def.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            FilledTonalButton(
                                onClick = {
                                    val template = WidgetConfigEntity(
                                        appWidgetId = -1,
                                        widgetTypeId = def.id,
                                        refreshMinutes = refreshMinutes,
                                        stylePreset = stylePreset,
                                        transparencyPct = transparencyPct,
                                        textColorMode = textColorMode,
                                        cornerRadiusDp = cornerRadiusDp
                                    )
                                    val outcome = WidgetPinHelper.requestPin(context, def, template)
                                    if (outcome.pinnedRequestSent) {
                                        scope.launch { snackbarHostState.showSnackbar(outcome.message) }
                                    } else {
                                        manualPinDialogText = outcome.manualSteps ?: outcome.message
                                    }
                                },
                                modifier = Modifier.testTag("widget_add_${def.id}")
                            ) {
                                Text("Add")
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        LiveWidgetPreviewFrame(
                            definition = def,
                            tier = selectedSize,
                            snapshot = live,
                            stylePreset = stylePreset,
                            transparencyPct = transparencyPct,
                            textColorMode = textColorMode,
                            cornerRadiusDp = cornerRadiusDp
                        )
                    }
                }
            }
        }
    }

    manualPinDialogText?.let { steps ->
        AlertDialog(
            onDismissRequest = { manualPinDialogText = null },
            title = { Text("Add widget manually") },
            text = { Text(steps) },
            confirmButton = {
                TextButton(onClick = { manualPinDialogText = null }) { Text("Got it") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveWidgetPreviewFrame(
    definition: WidgetDefinition,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot,
    stylePreset: String,
    transparencyPct: Int,
    textColorMode: String,
    cornerRadiusDp: Int
) {
    val previewHeight = when (tier) {
        WidgetSizeTier.SMALL -> 118.dp
        WidgetSizeTier.MEDIUM -> 128.dp
        WidgetSizeTier.LARGE -> 196.dp
    }
    val previewWidthFraction = if (tier == WidgetSizeTier.SMALL) 0.58f else 1f
    val alpha = ((100 - transparencyPct.coerceIn(0, 100)) / 100f).coerceIn(0.08f, 1f)

    val bgColor = when (stylePreset) {
        "TRANSPARENT" -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha)
        "GLASS" -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        "OUTLINE" -> Color.Transparent
        "DYNAMIC" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val textOverride = when (textColorMode) {
        "LIGHT" -> Color(0xFFF8FAFC)
        "DARK" -> Color(0xFF111827)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val subTextColor = when (textColorMode) {
        "LIGHT" -> Color(0xFFCBD5E1)
        "DARK" -> Color(0xFF4B5563)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(previewWidthFraction)
                .height(previewHeight),
            shape = RoundedCornerShape(cornerRadiusDp.dp),
            color = bgColor,
            border = if (stylePreset == "OUTLINE") BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline) else null
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                when (definition.id) {
                    WidgetRegistry.ID_BATTERY -> {
                        Text("Battery", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text("${snapshot.batteryPct}%", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "${snapshot.batteryStatus} · ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textOverride,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Text(
                                "Health: ${snapshot.batteryHealth} · ${snapshot.batteryTimeEstimate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = subTextColor,
                                maxLines = 1
                            )
                        }
                        if (tier == WidgetSizeTier.LARGE) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { snapshot.batteryPct / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    WidgetRegistry.ID_RAM_STORAGE -> {
                        Text("RAM ${snapshot.ramUsedPct.toInt()}% · ${formatBytes(snapshot.ramUsedBytes)}/${formatBytes(snapshot.ramTotalBytes)}", style = MaterialTheme.typography.labelMedium, color = textOverride, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { snapshot.ramUsedPct / 100f }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text("Storage ${snapshot.storageUsedPct.toInt()}% · ${formatBytes(snapshot.storageUsedBytes)}/${formatBytes(snapshot.storageTotalBytes)}", style = MaterialTheme.typography.labelMedium, color = textOverride, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { snapshot.storageUsedPct / 100f }, modifier = Modifier.fillMaxWidth())
                    }

                    WidgetRegistry.ID_CPU_TEMP -> {
                        Text("CPU & Thermal", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text(String.format(Locale.US, "%.1f°C", snapshot.batteryTempC), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            if (snapshot.cpuCurrentFreqMhz > 0) "${snapshot.cpuCurrentFreqMhz} MHz" else "Scaling active",
                            style = MaterialTheme.typography.bodyMedium,
                            color = textOverride
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Text(snapshot.cpuModel, style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_NETWORK -> {
                        Text("Network", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text(snapshot.networkType, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        Text("IP: ${snapshot.localIp}", style = MaterialTheme.typography.bodyMedium, color = textOverride, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            Text("Private DNS: ${snapshot.privateDnsHost}", style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_COMBINED -> {
                        Text("A2Z DroidHub", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("${snapshot.batteryPct}%", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                Text(String.format(Locale.US, "%.1f°C", snapshot.batteryTempC), style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("RAM ${snapshot.ramUsedPct.toInt()}%", style = MaterialTheme.typography.bodyMedium, color = textOverride)
                                Text("Storage ${snapshot.storageUsedPct.toInt()}%", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            }
                        }
                        if (tier == WidgetSizeTier.LARGE) {
                            Spacer(Modifier.height(8.dp))
                            Text("Network: ${snapshot.networkType} · DNS: ${snapshot.privateDnsHost}", style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_QUICK_ACTIONS -> {
                        Text("Quick Actions", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubtleStatusChip("Flashlight")
                            SubtleStatusChip("Private DNS")
                        }
                        if (tier != WidgetSizeTier.SMALL) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SubtleStatusChip("Phone Health")
                                SubtleStatusChip("Cleaner")
                            }
                        }
                    }

                    WidgetRegistry.ID_APP_UPDATES -> {
                        Text("App Store (Open Source)", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text(
                            if (snapshot.appUpdatesCount == 0) "Up to date" else "${snapshot.appUpdatesCount} ready",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    WidgetRegistry.ID_SCREEN_TIME -> {
                        Text("Screen Time Today", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text(snapshot.screenTimeTodayLabel, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            if (snapshot.topScreenTimeApps.isEmpty()) {
                                Text("Top 3 apps appear once Usage Access is enabled", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            } else {
                                snapshot.topScreenTimeApps.take(if (tier == WidgetSizeTier.LARGE) 3 else 2).forEach {
                                    Text("${it.appName} · ${it.durationLabel}", style = MaterialTheme.typography.labelSmall, color = textOverride, maxLines = 1)
                                }
                            }
                        }
                    }

                    WidgetRegistry.ID_DATA_USAGE -> {
                        Text("Data Usage", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Text("Today: ${snapshot.todayMobileLabel} Mob · ${snapshot.todayWifiLabel} Wi-Fi", style = MaterialTheme.typography.bodyMedium, color = textOverride, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            Text("Month: ${snapshot.monthMobileLabel} Mob · ${snapshot.monthWifiLabel} Wi-Fi", style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_STORAGE_CLEANER -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text("Storage Cleaner", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                                Text("${snapshot.storageFreeLabel} free", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            if (tier != WidgetSizeTier.SMALL) SubtleStatusChip("Clean")
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { snapshot.storageUsedPct / 100f }, modifier = Modifier.fillMaxWidth())
                        if (tier == WidgetSizeTier.LARGE) {
                            Spacer(Modifier.height(6.dp))
                            val canFree = if (snapshot.storageCanFreeBytes > 0L) "Can free ${formatBytes(snapshot.storageCanFreeBytes)}" else "Tap Clean to scan"
                            Text(canFree, style = MaterialTheme.typography.labelMedium, color = textOverride)
                        }
                    }

                    WidgetRegistry.ID_SCAN_PDF -> {
                        Text("Scan & PDF", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Spacer(Modifier.height(6.dp))
                        if (tier == WidgetSizeTier.SMALL) {
                            SubtleStatusChip("Scan document")
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SubtleStatusChip("Scan")
                                SubtleStatusChip("ID card")
                                SubtleStatusChip("Images -> PDF")
                                SubtleStatusChip("Merge")
                            }
                            if (tier == WidgetSizeTier.LARGE) {
                                Spacer(Modifier.height(6.dp))
                                val scans = snapshot.recentScans.take(3)
                                if (scans.isEmpty()) {
                                    Text("Last 3 scans appear here", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                                } else {
                                    scans.forEach { (name, meta) ->
                                        Text("$name · $meta", style = MaterialTheme.typography.labelSmall, color = textOverride, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    WidgetRegistry.ID_PRICE_TRACKER -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Price Tracker", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            if (tier == WidgetSizeTier.LARGE) SubtleStatusChip("Check now")
                        }
                        Spacer(Modifier.height(4.dp))
                        if (snapshot.topTrackedProducts.isEmpty()) {
                            Text("Add or share product URLs to track drops", style = MaterialTheme.typography.bodySmall, color = textOverride)
                        } else {
                            val count = when (tier) {
                                WidgetSizeTier.SMALL -> 1
                                WidgetSizeTier.MEDIUM -> 3
                                WidgetSizeTier.LARGE -> 5
                            }
                            snapshot.topTrackedProducts.take(count).forEach { p ->
                                val priceStr = p.currentPrice?.let { "${p.currencySymbol}${it.toInt()}" } ?: "—"
                                Text("${p.title.take(24)} · $priceStr", style = MaterialTheme.typography.labelSmall, color = textOverride, maxLines = 1)
                            }
                        }
                    }

                    WidgetRegistry.ID_EDGE_PANEL -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Edge Panel", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            SubtleStatusChip(if (snapshot.edgePanelActive) "ACTIVE" else "OFF")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${snapshot.edgePanelSide} Edge · ${snapshot.edgePanelPinnedCount} Apps",
                            style = MaterialTheme.typography.titleSmall,
                            color = textOverride,
                            maxLines = 1
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${snapshot.edgePanelContactsCount} Contacts · ${snapshot.edgePanelClipsCount} Clips · Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = subTextColor,
                                maxLines = 1
                            )
                        }
                    }

                    WidgetRegistry.ID_USEFUL_TOOLS -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Useful Tools", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            if (tier != WidgetSizeTier.SMALL) SubtleStatusChip("Editable")
                        }
                        Spacer(Modifier.height(6.dp))
                        val limit = when (tier) {
                            WidgetSizeTier.SMALL -> 3
                            WidgetSizeTier.MEDIUM -> 6
                            WidgetSizeTier.LARGE -> 9
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            snapshot.usefulTools.take(limit).forEach { tool ->
                                SubtleStatusChip(tool.label)
                            }
                        }
                    }

                    WidgetRegistry.ID_CHARGE_GUARD -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Charge Guard HUD", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            SubtleStatusChip(if (snapshot.chargeGuardEnabled) "${snapshot.chargeGuardTargetPct}% ON" else "OFF")
                        }
                        Text("${snapshot.batteryPct}% · ${snapshot.chargeSpeedLabel}", style = MaterialTheme.typography.titleMedium, color = textOverride, fontWeight = FontWeight.Bold)
                        val tempTxt = if (snapshot.batteryTempC > 0f) String.format(Locale.US, "%.1f°C", snapshot.batteryTempC) else "N/A"
                        Text("${snapshot.chargeWattsLabel} · ${snapshot.chargeCurrentMaLabel} · $tempTxt", style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                    }

                    WidgetRegistry.ID_VPN_DNS -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("VPN & Private DNS", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            SubtleStatusChip(snapshot.vpnStageLabel.uppercase(Locale.US))
                        }
                        Text(snapshot.vpnCountryLabel, style = MaterialTheme.typography.titleSmall, color = textOverride, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("DNS: ${snapshot.privateDnsHost}", style = MaterialTheme.typography.labelSmall, color = subTextColor, maxLines = 1)
                    }

                    WidgetRegistry.ID_DOWNLOADER_QUEUE -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Downloader Queue", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                            SubtleStatusChip(if (snapshot.activeDownloadsCount > 0) "${snapshot.activeDownloadsCount} active" else "Idle")
                        }
                        Spacer(Modifier.height(4.dp))
                        if (snapshot.recentDownloads.isEmpty()) {
                            Text("Tap Paste to save a link fast", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        } else {
                            snapshot.recentDownloads.take(if (tier == WidgetSizeTier.SMALL) 1 else 2).forEach { dl ->
                                Text("${dl.title} · ${dl.statusLabel}", style = MaterialTheme.typography.labelSmall, color = textOverride, maxLines = 1)
                            }
                        }
                    }

                    WidgetRegistry.ID_REMOTE_TRANSFER -> {
                        Text("TV Remote & Transfer", style = MaterialTheme.typography.labelSmall, color = subTextColor)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SubtleStatusChip("TV Remote")
                            SubtleStatusChip("Send")
                            if (tier != WidgetSizeTier.SMALL) {
                                SubtleStatusChip("Receive")
                                SubtleStatusChip("Clone")
                            }
                        }
                    }
                }
            }
        }
    }
}
