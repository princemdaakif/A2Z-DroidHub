package com.example.feature.tools.apps

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AppBlocking
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanCard
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.SectionHeader
import com.example.core.ui.SubtleStatusChip
import com.example.feature.home.formatBytes
import com.example.feature.tools.network.buildQrBitmap
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. BULK UNINSTALLER (Multi-select, Sort by Size/Date/Name, Sequential Queue)
// -----------------------------------------------------------------------------
@Composable
fun BulkUninstallerScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val apps by viewModel.userApps.collectAsStateWithLifecycle()
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var sortBy by remember { mutableStateOf("SIZE") } // SIZE, DATE, NAME
    var queue by remember { mutableStateOf<List<String>>(emptyList()) }
    var queueIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { viewModel.loadUserApps() }

    val uninstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val next = queueIndex + 1
        if (next < queue.size) {
            queueIndex = next
        } else {
            queue = emptyList()
            queueIndex = 0
            selected.clear()
            viewModel.loadUserApps()
        }
    }

    LaunchedEffect(queue, queueIndex) {
        if (queue.isNotEmpty() && queueIndex < queue.size) {
            val pkg = queue[queueIndex]
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
            runCatching { uninstallLauncher.launch(intent) }
        }
    }

    val sortedApps = remember(apps, sortBy) {
        when (sortBy) {
            "SIZE" -> apps.sortedByDescending { it.apkSizeBytes }
            "DATE" -> apps.sortedByDescending { it.firstInstallTimeMs }
            else -> apps.sortedBy { it.name.lowercase() }
        }
    }
    val selectedPkgs = selected.filterValues { it }.keys.toList()

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_bulk_uninstaller"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "bulk_ctrl") {
            CleanCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = sortBy == "SIZE", onClick = { sortBy = "SIZE" }, label = { Text("Size") })
                    FilterChip(selected = sortBy == "DATE", onClick = { sortBy = "DATE" }, label = { Text("Install date") })
                    FilterChip(selected = sortBy == "NAME", onClick = { sortBy = "NAME" }, label = { Text("Name") })
                }
                Spacer(Modifier.height(10.dp))
                if (queue.isNotEmpty()) {
                    Text("Uninstalling ${queueIndex + 1} of ${queue.size}…", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { (queueIndex + 1f) / queue.size }, modifier = Modifier.fillMaxWidth())
                } else {
                    Button(
                        onClick = { queueIndex = 0; queue = selectedPkgs },
                        enabled = selectedPkgs.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Uninstall selected (${selectedPkgs.size})")
                    }
                }
            }
        }

        items(sortedApps, key = { it.packageName }) { app ->
            val checked = selected[app.packageName] == true
            CleanCard(onClick = { selected[app.packageName] = !checked }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = checked, onCheckedChange = { selected[app.packageName] = it })
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${formatBytes(app.apkSizeBytes)} · v${app.versionName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 2. INSTALLED APP TIMELINE (Grouped by Date)
// -----------------------------------------------------------------------------
@Composable
fun AppTimelineScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val items by viewModel.timeline.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadTimeline() }

    val grouped = remember(items) { items.groupBy { it.dateGroup } }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_app_timeline"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (grouped.isEmpty()) {
            item(key = "tl_empty") {
                CleanEmptyState(Icons.Rounded.History, "No timeline entries", "User-installed apps and recent updates will appear here grouped by date.")
            }
        } else {
            grouped.forEach { (date, list) ->
                item(key = "hdr_$date") { SectionHeader(date) }
                items(list, key = { "${it.packageName}_${it.timestampMs}" }) { app ->
                    CleanCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("v${app.versionName} · ${app.packageName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.width(8.dp))
                            SubtleStatusChip(app.eventType)
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 3. DISABLED & HIDDEN APPS VIEWER
// -----------------------------------------------------------------------------
@Composable
fun DisabledHiddenAppsScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val disabled by viewModel.disabledApps.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadDisabledApps() }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_disabled_apps"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (disabled.isEmpty()) {
            item(key = "dis_empty") {
                CleanEmptyState(Icons.Rounded.AppBlocking, "No disabled apps", "All visible apps on this device are currently enabled.")
            }
        } else {
            items(disabled, key = { it.packageName }) { app ->
                CleanCard {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${app.packageName} · ${if (app.isSystem) "System" else "User"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                                        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                )
                            }
                        }) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = "Open app info")
                        }
                    }
                }
            }
        }
    }
}

// -----------------------------------------------------------------------------
// 4. SCREEN-TIME STATS (Per-App Daily Bar Chart + Daily Limits in Room)
// -----------------------------------------------------------------------------
@Composable
fun ScreenTimeStatsScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val items by viewModel.screenTime.collectAsStateWithLifecycle()
    val limits by viewModel.usageLimits.collectAsStateWithLifecycle()
    val hasUsage = remember { viewModel.toolsRepository.hasUsageStatsPermission() }
    var editingLimitFor by remember { mutableStateOf<DailyScreenTimeItem?>(null) }

    LaunchedEffect(hasUsage) { if (hasUsage) viewModel.loadScreenTimeToday() }

    val limitsMap = remember(limits) { limits.associateBy { it.packageName } }
    val maxMinutes = remember(items) { (items.maxOfOrNull { it.minutesToday } ?: 1).coerceAtLeast(1) }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_screen_time"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!hasUsage) {
            item(key = "st_perm") {
                CleanCard {
                    Text("Usage Access required", style = MaterialTheme.typography.titleMedium)
                    Text("Grant Usage Access so A2Z DroidHub can chart daily screen time and enforce per-app reminder limits.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }) }
                    }) { Text("Open Usage Access") }
                }
            }
        } else if (items.isEmpty()) {
            item(key = "st_empty") {
                CleanEmptyState(Icons.Rounded.HourglassTop, "No screen-time data yet", "Use apps on your device and check back shortly.")
            }
        } else {
            item(key = "st_total") {
                val totalMin = items.sumOf { it.minutesToday }
                CleanCard {
                    Text("Today's screen time", style = MaterialTheme.typography.titleMedium)
                    Text("${totalMin / 60}h ${totalMin % 60}m across ${items.size} apps", style = MaterialTheme.typography.headlineSmall)
                }
            }
            items(items, key = { it.packageName }) { app ->
                val lim = limitsMap[app.packageName]
                val exceeded = lim != null && app.minutesToday >= lim.dailyLimitMinutes
                CleanCard(onClick = { editingLimitFor = app }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(app.appName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        SubtleStatusChip(
                            text = if (lim != null) "${app.minutesToday}m / ${lim.dailyLimitMinutes}m" else "${app.minutesToday}m",
                            containerColor = if (exceeded) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (exceeded) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { (app.minutesToday.toFloat() / maxMinutes).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp)
                    )
                }
            }
        }
    }

    editingLimitFor?.let { app ->
        val existing = limitsMap[app.packageName]
        var mins by remember(app.packageName) { mutableFloatStateOf((existing?.dailyLimitMinutes ?: 60).toFloat()) }
        var overlayWarn by remember(app.packageName) { mutableStateOf(existing?.overlayWarningEnabled ?: false) }

        AlertDialog(
            onDismissRequest = { editingLimitFor = null },
            title = { Text("Daily limit · ${app.appName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Limit: ${mins.roundToInt()} min/day")
                    Slider(value = mins, onValueChange = { mins = it }, valueRange = 10f..240f)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Overlay warning")
                        Switch(checked = overlayWarn, onCheckedChange = { overlayWarn = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveUsageLimit(app.packageName, app.appName, mins.roundToInt(), overlayWarn)
                    editingLimitFor = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (existing != null) {
                        TextButton(onClick = { viewModel.removeUsageLimit(app.packageName); editingLimitFor = null }) { Text("Remove") }
                    }
                    TextButton(onClick = { editingLimitFor = null }) { Text("Cancel") }
                }
            }
        )
    }
}

// -----------------------------------------------------------------------------
// 5. APK SHARE OVER LOCAL NETWORK (Local HTTP Server + QR Code & URL)
// -----------------------------------------------------------------------------
@Composable
fun ApkLanShareScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val apps by viewModel.userApps.collectAsStateWithLifecycle()
    val share by viewModel.lanShare.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }

    val filteredApps = remember(apps, query) {
        val q = query.trim()
        if (q.isBlank()) apps else apps.filter {
            it.name.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }

    LaunchedEffect(Unit) { viewModel.loadUserApps() }
    DisposableEffect(Unit) { onDispose { viewModel.stopApkLanShare() } }

    val obsidianBg = com.example.feature.dashboard.ObsidianPalette.Background
    val obsidianCard = com.example.feature.dashboard.ObsidianPalette.Surface
    val obsidianBorder = com.example.feature.dashboard.ObsidianPalette.Border
    val cyan = com.example.feature.dashboard.ObsidianPalette.CatTransfer
    val emerald = com.example.feature.dashboard.ObsidianPalette.CatBattery

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(obsidianBg)
            .testTag("tool_apk_lan_share"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (share.isRunning) {
            item(key = "lan_active") {
                val qr = remember(share.url) { buildQrBitmap(share.url) }
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = obsidianCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, emerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "SHARING APK OVER WI-FI",
                            style = MaterialTheme.typography.labelSmall,
                            color = emerald
                        )
                        Text(
                            share.appName,
                            style = MaterialTheme.typography.titleLarge,
                            color = com.example.feature.dashboard.ObsidianPalette.TextPrimary
                        )
                        Text(
                            "Scan this QR code with any phone camera or open the link in a browser — no app needed on the receiving phone.",
                            style = MaterialTheme.typography.bodySmall,
                            color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                        )
                        if (qr != null) {
                            Spacer(Modifier.height(4.dp))
                            Image(
                                bitmap = qr.asImageBitmap(),
                                contentDescription = "APK LAN Share QR Code",
                                modifier = Modifier
                                    .size(196.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Color.White)
                                    .padding(10.dp)
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(share.url, style = MaterialTheme.typography.titleMedium, color = cyan)
                            androidx.compose.material3.IconButton(
                                onClick = {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("APK URL", share.url))
                                    copiedNotice = true
                                }
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy APK URL", tint = cyan)
                            }
                        }
                        if (copiedNotice) {
                            Text("Link copied to clipboard", style = MaterialTheme.typography.labelSmall, color = emerald)
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SubtleStatusChip("${share.downloadsServed} download(s)")
                            OutlinedButton(onClick = {
                                copiedNotice = false
                                viewModel.stopApkLanShare()
                            }) { Text("Stop server") }
                        }
                    }
                }
            }
        } else if (share.error != null) {
            item(key = "lan_err") {
                androidx.compose.material3.Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = obsidianCard,
                    border = androidx.compose.foundation.BorderStroke(1.dp, com.example.feature.dashboard.ObsidianPalette.CatMedia.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        share.error!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = com.example.feature.dashboard.ObsidianPalette.CatMedia,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        item(key = "lan_search") {
            androidx.compose.material3.OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search installed apps (${apps.size})…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("apk_share_search_input")
            )
        }

        items(filteredApps, key = { it.packageName }) { app ->
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(16.dp),
                color = obsidianCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, obsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            app.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = com.example.feature.dashboard.ObsidianPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${formatBytes(app.apkSizeBytes)} · v${app.versionName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = com.example.feature.dashboard.ObsidianPalette.TextSecondary
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            copiedNotice = false
                            viewModel.startApkLanShare(app)
                        },
                        modifier = Modifier.testTag("apk_share_btn_${app.packageName}")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("QR Share")
                    }
                }
            }
        }
    }
}
