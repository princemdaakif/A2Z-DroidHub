package com.example.feature.home.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ui.CleanCard
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleShimmerBox
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * In-app Widget Picker driven solely by WidgetRegistry.
 * Renders live previews of every widget across Small, Medium, and Large sizes, and pins them via AppWidgetManager.
 */
@Composable
fun WidgetPickerScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedSize by remember { mutableStateOf(WidgetSizeTier.MEDIUM) }
    var snapshot by remember { mutableStateOf<WidgetSnapshot?>(null) }

    LaunchedEffect(Unit) {
        snapshot = withContext(Dispatchers.IO) {
            WidgetRegistry.collectSnapshot(context, db = null)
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
                .testTag("widget_picker_list"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "widget_picker_intro") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Preview all ${WidgetRegistry.allWidgets.size} responsive widgets in Small, Medium, or Large before adding to your home screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WidgetSizeTier.entries.forEach { tier ->
                            FilterChip(
                                selected = selectedSize == tier,
                                onClick = { selectedSize = tier },
                                label = { Text("${tier.label} (${tier.gridLabel})") },
                                modifier = Modifier.testTag("widget_size_${tier.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            if (snapshot == null) {
                items(4) { SubtleShimmerBox(Modifier.fillMaxWidth().height(120.dp)) }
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
                                    val awm = AppWidgetManager.getInstance(context)
                                    val provider = ComponentName(context, def.receiverClass)
                                    val requested = if (awm.isRequestPinAppWidgetSupported) {
                                        runCatching { awm.requestPinAppWidget(provider, null, null) }.getOrDefault(false)
                                    } else false
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (requested) "Pin prompt sent for ${def.name}"
                                            else "Long-press your home screen -> Widgets -> A2Z DroidHub to add ${def.name}"
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("widget_add_${def.id}")
                            ) {
                                Text("Add")
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        LiveWidgetPreviewFrame(definition = def, tier = selectedSize, snapshot = live)
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveWidgetPreviewFrame(
    definition: WidgetDefinition,
    tier: WidgetSizeTier,
    snapshot: WidgetSnapshot
) {
    val previewHeight = when (tier) {
        WidgetSizeTier.SMALL -> 112.dp
        WidgetSizeTier.MEDIUM -> 122.dp
        WidgetSizeTier.LARGE -> 176.dp
    }
    val previewWidthFraction = if (tier == WidgetSizeTier.SMALL) 0.56f else 1f

    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(previewWidthFraction)
                .height(previewHeight),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(14.dp),
                verticalArrangement = Arrangement.Center
            ) {
                when (definition.id) {
                    WidgetRegistry.ID_BATTERY -> {
                        Text("Battery", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${snapshot.batteryPct}%", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            "${snapshot.batteryStatus} · ${String.format(Locale.US, "%.1f°C", snapshot.batteryTempC)}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Text(
                                "Health: ${snapshot.batteryHealth} · ${snapshot.batteryTimeEstimate}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (tier == WidgetSizeTier.LARGE) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { snapshot.batteryPct / 100f }, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    WidgetRegistry.ID_RAM_STORAGE -> {
                        Text("RAM ${(snapshot.ramUsedPct * 100).toInt()}% · ${formatBytes(snapshot.ramUsedBytes)}/${formatBytes(snapshot.ramTotalBytes)}", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { snapshot.ramUsedPct }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        Text("Storage ${(snapshot.storageUsedPct * 100).toInt()}% · ${formatBytes(snapshot.storageUsedBytes)}/${formatBytes(snapshot.storageTotalBytes)}", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { snapshot.storageUsedPct }, modifier = Modifier.fillMaxWidth())
                    }

                    WidgetRegistry.ID_CPU_TEMP -> {
                        Text("CPU & Thermal", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(String.format(Locale.US, "%.1f°C", snapshot.batteryTempC), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            if (snapshot.cpuCurrentFreqMhz > 0) "${snapshot.cpuCurrentFreqMhz} MHz" else "Scaling active",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Text(snapshot.cpuModel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_NETWORK -> {
                        Text("Network", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(snapshot.networkType, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                        Text("IP: ${snapshot.localIp}", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            Text("Private DNS: ${snapshot.privateDnsHost}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_COMBINED -> {
                        Text("A2Z DroidHub", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("${snapshot.batteryPct}%", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                Text(String.format(Locale.US, "%.1f°C", snapshot.batteryTempC), style = MaterialTheme.typography.labelSmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("RAM ${(snapshot.ramUsedPct * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                                Text("Storage ${(snapshot.storageUsedPct * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (tier == WidgetSizeTier.LARGE) {
                            Spacer(Modifier.height(8.dp))
                            Text("Network: ${snapshot.networkType} · DNS: ${snapshot.privateDnsHost}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }

                    WidgetRegistry.ID_QUICK_ACTIONS -> {
                        Text("Quick Actions", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SubtleStatusChip("Flashlight")
                            SubtleStatusChip("Private DNS")
                        }
                        if (tier != WidgetSizeTier.SMALL) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SubtleStatusChip("Phone Health")
                                SubtleStatusChip("Junk Cleaner")
                            }
                        }
                    }

                    WidgetRegistry.ID_APP_UPDATES -> {
                        Text("App Updates", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (snapshot.appUpdatesCount == 0) "Up to date" else "${snapshot.appUpdatesCount} ready",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (tier != WidgetSizeTier.SMALL) {
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("Update all", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    WidgetRegistry.ID_SCREEN_TIME -> {
                        Text("Screen Time Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(snapshot.screenTimeTodayLabel, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            if (snapshot.topScreenTimeApps.isEmpty()) {
                                Text("Top 3 apps appear once Usage Access is enabled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                snapshot.topScreenTimeApps.take(if (tier == WidgetSizeTier.LARGE) 3 else 2).forEach {
                                    Text("${it.appName} · ${it.durationLabel}", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                }
                            }
                        }
                    }

                    WidgetRegistry.ID_DATA_USAGE -> {
                        Text("Data Usage", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Today: ${snapshot.todayMobileLabel} Mob · ${snapshot.todayWifiLabel} Wi-Fi", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        if (tier != WidgetSizeTier.SMALL) {
                            Text("Month: ${snapshot.monthMobileLabel} Mob · ${snapshot.monthWifiLabel} Wi-Fi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
