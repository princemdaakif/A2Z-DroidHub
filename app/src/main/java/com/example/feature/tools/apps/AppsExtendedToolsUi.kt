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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubProgressCard
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubSwitchRow
import com.example.core.ui.DroidHubToolHeaderCard
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import com.example.feature.home.formatBytes
import com.example.feature.tools.network.buildQrBitmap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// -----------------------------------------------------------------------------
// 1. BULK UNINSTALLER (Multi-select, Sort by Size/Date/Name, Sequential Queue)
// -----------------------------------------------------------------------------
@Composable
fun BulkUninstallerScreen(
    viewModel: AppsExtendedViewModel,
    modifier: Modifier = Modifier
) {
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val apps by viewModel.userApps.collectAsStateWithLifecycle()
    val selected = remember { mutableStateMapOf<String, Boolean>() }
    var sortBy by remember { mutableStateOf("SIZE") } // SIZE, DATE, NAME
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var queue by remember { mutableStateOf<List<String>>(emptyList()) }
    var queueIndex by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching { viewModel.loadUserApps() }
                .onFailure { loadError = it.localizedMessage ?: "Could not load installed apps." }
            delay(150L)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(400L)
            debouncedQuery = q
        }
    }

    val uninstallLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val next = queueIndex + 1
        if (next < queue.size) {
            queueIndex = next
        } else {
            queue = emptyList()
            queueIndex = 0
            selected.clear()
            reload()
        }
    }

    LaunchedEffect(queue, queueIndex) {
        if (queue.isNotEmpty() && queueIndex < queue.size) {
            val pkg = queue[queueIndex]
            val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
            runCatching { uninstallLauncher.launch(intent) }
                .onFailure {
                    loadError = "Could not open the system uninstaller for $pkg."
                    queue = emptyList()
                    queueIndex = 0
                }
        }
    }

    val sortedApps = remember(apps, sortBy, debouncedQuery) {
        val q = debouncedQuery.lowercase()
        val matching = if (q.isBlank()) apps else apps.filter {
            it.name.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
        when (sortBy) {
            "SIZE" -> matching.sortedByDescending { it.apkSizeBytes }
            "DATE" -> matching.sortedByDescending { it.firstInstallTimeMs }
            else -> matching.sortedBy { it.name.lowercase() }
        }
    }
    val selectedPkgs = selected.filterValues { it }.keys.toList()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_bulk_uninstaller"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "bulk_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.DeleteSweep,
                title = "Bulk Uninstaller",
                description = "Pick multiple unused apps by size or date and remove them one by one.",
                accent = t.error,
                primaryButtonLabel = if (queue.isNotEmpty()) {
                    "Uninstalling ${queueIndex + 1} of ${queue.size}…"
                } else {
                    "Uninstall selected (${selectedPkgs.size})"
                },
                primaryButtonIcon = Icons.Rounded.DeleteSweep,
                primaryButtonLoading = queue.isNotEmpty(),
                primaryButtonEnabled = selectedPkgs.isNotEmpty() && queue.isEmpty(),
                primaryButtonColor = t.error,
                onPrimaryClick = {
                    queueIndex = 0
                    queue = selectedPkgs
                }
            )
        }

        if (queue.isNotEmpty()) {
            item(key = "bulk_progress") {
                DroidHubProgressCard(
                    title = "Removing selected apps",
                    subtitle = "Confirm each app prompt to continue (${queueIndex + 1} of ${queue.size}).",
                    progress = (queueIndex + 1f) / queue.size,
                    accent = t.error
                )
            }
        }

        item(key = "bulk_ctrl") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DroidHubSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "Search user apps",
                    testTag = "bulk_uninstaller_search"
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DroidHubChip(label = "Size", selected = sortBy == "SIZE", onClick = { sortBy = "SIZE" })
                    DroidHubChip(label = "Install date", selected = sortBy == "DATE", onClick = { sortBy = "DATE" })
                    DroidHubChip(label = "Name", selected = sortBy == "NAME", onClick = { sortBy = "NAME" })
                    Spacer(Modifier.weight(1f))
                    if (selectedPkgs.isNotEmpty()) {
                        TextButton(onClick = { selected.clear() }) {
                            Text("Clear", style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold), color = t.accent)
                        }
                    }
                }
            }
        }

        when {
            loadError != null -> {
                item(key = "bulk_error") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not load user apps.",
                        onRetry = { reload() }
                    )
                }
            }
            isLoading && apps.isEmpty() -> {
                item(key = "bulk_loading") {
                    DroidHubProgressCard(
                        title = "Loading your apps…",
                        subtitle = "Sorting installed user apps by size and install date."
                    )
                }
            }
            sortedApps.isEmpty() -> {
                item(key = "bulk_empty") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "No apps found",
                        description = if (debouncedQuery.isNotBlank()) "No user apps match \"$debouncedQuery\"." else "No removable user apps were found on this phone.",
                        actionLabel = if (query.isNotEmpty()) "Clear search" else null,
                        onAction = if (query.isNotEmpty()) ({ query = "" }) else null
                    )
                }
            }
            else -> {
                items(sortedApps, key = { it.packageName }) { app ->
                    val checked = selected[app.packageName] == true
                    DroidHubCard(
                        onClick = { selected[app.packageName] = !checked },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { selected[app.packageName] = it }
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = app.name,
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatBytes(app.apkSizeBytes)} · v${app.versionName}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary
                                )
                            }
                        }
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
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val items by viewModel.timeline.collectAsStateWithLifecycle()
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching { viewModel.loadTimeline() }
                .onFailure { loadError = it.localizedMessage ?: "Could not load app timeline." }
            delay(150L)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val grouped = remember(items) { items.groupBy { it.dateGroup } }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_app_timeline"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "tl_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.History,
                title = "App Timeline",
                description = "See which apps were recently installed or updated, grouped by date.",
                primaryButtonLabel = if (isLoading) "Refreshing…" else "Refresh timeline",
                primaryButtonLoading = isLoading,
                onPrimaryClick = { reload() }
            )
        }

        when {
            loadError != null -> {
                item(key = "tl_err") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not read app history.",
                        onRetry = { reload() }
                    )
                }
            }
            isLoading && grouped.isEmpty() -> {
                item(key = "tl_loading") {
                    DroidHubProgressCard(
                        title = "Reading install dates…",
                        subtitle = "Grouping your installed and updated apps by date."
                    )
                }
            }
            grouped.isEmpty() -> {
                item(key = "tl_empty") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.History,
                        title = "No timeline entries",
                        description = "User-installed apps and recent updates will appear here grouped by date."
                    )
                }
            }
            else -> {
                grouped.forEach { (date, list) ->
                    item(key = "hdr_$date") {
                        Text(
                            text = date,
                            style = DroidHubType.sectionLabel,
                            color = t.textSecondary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp, start = 4.dp)
                        )
                    }
                    items(list, key = { "${it.packageName}_${it.timestampMs}" }) { app ->
                        val isUpdate = app.eventType.equals("Updated", ignoreCase = true)
                        val badgeColor = if (isUpdate) t.accent else t.success
                        DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = app.name,
                                        style = DroidHubType.itemTitle,
                                        color = t.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "v${app.versionName} · ${app.packageName}",
                                        style = DroidHubType.caption,
                                        color = t.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = DroidHubShapes.Pill,
                                    color = badgeColor.copy(alpha = t.iconBoxAlpha)
                                ) {
                                    Text(
                                        text = app.eventType,
                                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                        color = badgeColor,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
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
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val disabled by viewModel.disabledApps.collectAsStateWithLifecycle()
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching { viewModel.loadDisabledApps() }
                .onFailure { loadError = it.localizedMessage ?: "Could not check disabled apps." }
            delay(150L)
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_disabled_apps"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "dis_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.AppBlocking,
                title = "Disabled & Hidden Apps",
                description = "Find disabled apps on this phone and open their App Info page to turn them back on.",
                primaryButtonLabel = if (isLoading) "Scanning…" else "Scan disabled apps",
                primaryButtonLoading = isLoading,
                onPrimaryClick = { reload() }
            )
        }

        when {
            loadError != null -> {
                item(key = "dis_err") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not list disabled apps.",
                        onRetry = { reload() }
                    )
                }
            }
            isLoading && disabled.isEmpty() -> {
                item(key = "dis_loading") {
                    DroidHubProgressCard(
                        title = "Checking installed packages…",
                        subtitle = "Looking for apps turned off in Android settings."
                    )
                }
            }
            disabled.isEmpty() -> {
                item(key = "dis_empty") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.AppBlocking,
                        title = "No disabled apps",
                        description = "All visible apps on this phone are currently enabled."
                    )
                }
            }
            else -> {
                items(disabled, key = { it.packageName }) { app ->
                    DroidHubCard(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                                        .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                )
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = app.name,
                                    style = DroidHubType.itemTitle,
                                    color = t.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${app.packageName} · ${if (app.isSystem) "System" else "User"}",
                                    style = DroidHubType.caption,
                                    color = t.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
                                                .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                                        )
                                    }
                                },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open app info", tint = t.accent)
                            }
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val items by viewModel.screenTime.collectAsStateWithLifecycle()
    val limits by viewModel.usageLimits.collectAsStateWithLifecycle()
    var hasUsage by remember { mutableStateOf(viewModel.toolsRepository.hasUsageStatsPermission()) }
    var editingLimitFor by remember { mutableStateOf<DailyScreenTimeItem?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun reloadStats() {
        hasUsage = viewModel.toolsRepository.hasUsageStatsPermission()
        if (!hasUsage) return
        scope.launch {
            isLoading = true
            loadError = null
            runCatching { viewModel.loadScreenTimeToday() }
                .onFailure { loadError = it.localizedMessage ?: "Could not load screen-time stats." }
            delay(150L)
            isLoading = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = viewModel.toolsRepository.hasUsageStatsPermission()
                val changed = granted != hasUsage
                hasUsage = granted
                if (granted && (changed || items.isEmpty())) {
                    reloadStats()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hasUsage) {
        if (hasUsage) reloadStats()
    }

    val limitsMap = remember(limits) { limits.associateBy { it.packageName } }
    val maxMinutes = remember(items) { (items.maxOfOrNull { it.minutesToday } ?: 1).coerceAtLeast(1) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tool_screen_time"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "st_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.HourglassTop,
                title = "Screen-Time Stats",
                description = "Track daily app usage and set simple reminder limits saved on this phone.",
                primaryButtonLabel = if (hasUsage) {
                    if (isLoading) "Refreshing…" else "Refresh usage"
                } else {
                    "Allow Usage Access"
                },
                primaryButtonLoading = isLoading,
                onPrimaryClick = {
                    if (hasUsage) {
                        reloadStats()
                    } else {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                            )
                        }
                    }
                }
            )
        }

        when {
            !hasUsage -> {
                item(key = "st_perm") {
                    DroidHubCard {
                        Text("Usage Access required", style = DroidHubType.cardTitle, color = t.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Android protects screen-time data behind Usage Access. Turn it on for A2Z DroidHub to see daily charts and reminders locally.",
                            style = DroidHubType.body,
                            color = t.textSecondary
                        )
                    }
                }
            }
            loadError != null -> {
                item(key = "st_err") {
                    DroidHubErrorState(
                        message = loadError ?: "Could not load screen-time data.",
                        onRetry = { reloadStats() }
                    )
                }
            }
            isLoading && items.isEmpty() -> {
                item(key = "st_loading") {
                    DroidHubProgressCard(
                        title = "Reading today's usage…",
                        subtitle = "Gathering foreground screen time from Android."
                    )
                }
            }
            items.isEmpty() -> {
                item(key = "st_empty") {
                    DroidHubEmptyState(
                        icon = Icons.Rounded.HourglassTop,
                        title = "No screen-time data yet",
                        description = "Use apps on your phone and refresh shortly."
                    )
                }
            }
            else -> {
                item(key = "st_total") {
                    val totalMin = items.sumOf { it.minutesToday }
                    DroidHubCard {
                        Text("Today's screen time", style = DroidHubType.caption, color = t.textSecondary)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${totalMin / 60}h ${totalMin % 60}m",
                            style = DroidHubType.pageTitle,
                            color = t.textPrimary
                        )
                        Text(
                            text = "Across ${items.size} active apps · Tap an app to set a daily limit",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                    }
                }
                items(items, key = { it.packageName }) { app ->
                    val lim = limitsMap[app.packageName]
                    val exceeded = lim != null && app.minutesToday >= lim.dailyLimitMinutes
                    val badgeColor = if (exceeded) t.error else t.accent
                    DroidHubCard(onClick = { editingLimitFor = app }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = app.appName,
                                style = DroidHubType.itemTitle,
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = DroidHubShapes.Pill,
                                color = badgeColor.copy(alpha = t.iconBoxAlpha)
                            ) {
                                Text(
                                    text = if (lim != null) "${app.minutesToday}m / ${lim.dailyLimitMinutes}m" else "${app.minutesToday}m",
                                    style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (app.minutesToday.toFloat() / maxMinutes).coerceIn(0f, 1f) },
                            color = badgeColor,
                            trackColor = t.progressTrack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(DroidHubShapes.Pill)
                        )
                    }
                }
            }
        }
    }

    editingLimitFor?.let { app ->
        val existing = limitsMap[app.packageName]
        var mins by remember(app.packageName) { mutableFloatStateOf((existing?.dailyLimitMinutes ?: 60).toFloat()) }
        var overlayWarn by remember(app.packageName) { mutableStateOf(existing?.overlayWarningEnabled ?: false) }

        DroidHubDialog(
            title = "Daily limit · ${app.appName}",
            icon = Icons.Rounded.HourglassTop,
            onDismissRequest = { editingLimitFor = null },
            confirmLabel = "Save",
            onConfirm = {
                viewModel.saveUsageLimit(app.packageName, app.appName, mins.roundToInt(), overlayWarn)
                editingLimitFor = null
            },
            dismissLabel = if (existing != null) "Remove" else "Cancel",
            onDismissButton = {
                if (existing != null) viewModel.removeUsageLimit(app.packageName)
                editingLimitFor = null
            }
        ) {
            Text(
                text = "Limit: ${mins.roundToInt()} min/day",
                style = DroidHubType.itemTitle,
                color = t.textPrimary
            )
            Slider(
                value = mins,
                onValueChange = { mins = it },
                valueRange = 10f..240f,
                colors = SliderDefaults.colors(
                    thumbColor = t.heroCard,
                    activeTrackColor = t.heroCard,
                    inactiveTrackColor = t.progressTrack
                )
            )
            DroidHubSwitchRow(
                title = "Overlay warning",
                subtitle = "Show a reminder when you hit this limit",
                checked = overlayWarn,
                onCheckedChange = { overlayWarn = it }
            )
        }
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
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val t = com.example.core.ui.droidHubTokens()
    val apps by viewModel.userApps.collectAsStateWithLifecycle()
    val share by viewModel.lanShare.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var permRev by remember { mutableIntStateOf(0) }

    val missingPerms = remember(permRev) {
        com.example.core.network.LanServerRegistry.missingLanPermissions(context)
    }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permRev++
        com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                permRev++
                com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }

    val filteredApps = remember(apps, debouncedQuery) {
        if (debouncedQuery.isBlank()) apps else apps.filter {
            it.name.contains(debouncedQuery, ignoreCase = true) ||
                it.packageName.contains(debouncedQuery, ignoreCase = true)
        }
    }

    LaunchedEffect(Unit) {
        isLoadingApps = true
        loadError = null
        runCatching { viewModel.loadUserApps() }
            .onFailure { loadError = it.localizedMessage ?: "Could not load installed apps." }
        isLoadingApps = false
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(t.background)
            .testTag("tool_apk_lan_share"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "lan_tool_header") {
            com.example.core.ui.DroidHubToolHeaderCard(
                icon = androidx.compose.material.icons.Icons.Rounded.Share,
                title = "APK Share over Wi-Fi",
                description = "Share any installed app as a download link or QR code on your Wi-Fi.",
                accent = t.accent,
                primaryButtonLabel = if (share.isRunning) "Stop server" else null,
                primaryButtonColor = if (share.isRunning) t.error else null,
                onPrimaryClick = if (share.isRunning) {
                    {
                        statusNotice = null
                        viewModel.stopApkLanShare()
                    }
                } else null
            )
        }

        if (missingPerms.isNotEmpty()) {
            item(key = "lan_perms") {
                com.example.core.network.LanPermissionBanner(
                    missingPermissions = missingPerms,
                    onRequestPermissions = { permLauncher.launch(missingPerms.toTypedArray()) }
                )
            }
        }

        if (share.isRunning) {
            item(key = "lan_active_header") {
                com.example.core.ui.DroidHubCard {
                    Text(
                        text = "Sharing ${share.appName}",
                        style = com.example.core.ui.DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = t.success
                    )
                    Text(
                        text = "${share.downloadsServed} download(s) served",
                        style = com.example.core.ui.DroidHubType.cardTitle,
                        color = t.textPrimary
                    )
                    statusNotice?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = com.example.core.ui.DroidHubType.caption, color = t.accent)
                    }
                }
            }
            item(key = "lan_active_card") {
                com.example.core.network.LanServerControlCard(
                    serviceId = com.example.core.network.LanServerRegistry.SERVICE_APK_SHARE,
                    serviceLabel = "APK Share (${share.appName})",
                    activePort = share.port,
                    qrGenerator = { url -> buildQrBitmap(url) },
                    onNotify = { statusNotice = it }
                )
            }
        } else if (share.error != null) {
            item(key = "lan_err") {
                com.example.core.ui.DroidHubErrorState(
                    title = "Could not start APK share",
                    message = share.error.orEmpty(),
                    onRetry = {
                        com.example.core.network.LanServerRegistry.refreshNetworkSnapshot(context)
                        viewModel.stopApkLanShare()
                    }
                )
            }
        }

        item(key = "lan_search") {
            com.example.core.ui.DroidHubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search installed apps (${apps.size})…",
                testTag = "apk_share_search_input"
            )
        }

        when {
            loadError != null -> item(key = "lan_load_err") {
                com.example.core.ui.DroidHubErrorState(
                    message = loadError.orEmpty(),
                    onRetry = {
                        loadError = null
                        viewModel.loadUserApps()
                    }
                )
            }
            isLoadingApps && apps.isEmpty() -> item(key = "lan_loading") {
                com.example.core.ui.DroidHubProgressCard(
                    title = "Loading installed apps…",
                    subtitle = "Reading app names and APK sizes."
                )
            }
            filteredApps.isEmpty() -> item(key = "lan_empty") {
                com.example.core.ui.DroidHubEmptyState(
                    icon = Icons.Rounded.Search,
                    title = if (debouncedQuery.isNotBlank()) "No apps found" else "No shareable apps",
                    description = if (debouncedQuery.isNotBlank()) {
                        "No app matches \"$debouncedQuery\"."
                    } else {
                        "User-installed apps appear here ready to share over Wi-Fi."
                    },
                    actionLabel = if (debouncedQuery.isNotBlank()) "Clear search" else null,
                    onAction = if (debouncedQuery.isNotBlank()) { { query = "" } } else null
                )
            }
            else -> items(filteredApps, key = { it.packageName }) { app ->
                com.example.core.ui.DroidHubCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        com.example.core.ui.DroidHubIconBox(
                            icon = Icons.Rounded.Share,
                            tint = t.accent,
                            size = 42.dp,
                            iconSize = 20.dp
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = app.name,
                                style = com.example.core.ui.DroidHubType.itemTitle,
                                color = t.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatBytes(app.apkSizeBytes)} · v${app.versionName}",
                                style = com.example.core.ui.DroidHubType.caption,
                                color = t.textSecondary
                            )
                        }
                        com.example.core.ui.DroidHubSecondaryButton(
                            label = "Share",
                            icon = Icons.Rounded.Share,
                            contentColor = t.accent,
                            onClick = {
                                statusNotice = null
                                viewModel.startApkLanShare(app)
                            },
                            modifier = Modifier.testTag("apk_share_btn_${app.packageName}")
                        )
                    }
                }
            }
        }
    }
}

