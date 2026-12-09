package com.example.feature.shizuku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsCard
import com.example.core.ui.DsColors
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun AppFreezerToolScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val proLogs by ProActionsLogStore.entries.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) } // 0=Apps, 1=Frozen, 2=Groups, 3=Auto&Tile, 4=ProLog
    var apps by remember { mutableStateOf<List<FreezerAppRow>>(emptyList()) }
    var config by remember { mutableStateOf(AppFreezerStore.load(context)) }
    var selectedGroupFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("Choose Freeze, Hide, or Suspend per app. Long-press an app to assign groups or 'Do not freeze'.") }
    var isBusy by remember { mutableStateOf(false) }

    var editingApp by remember { mutableStateOf<FreezerAppRow?>(null) }
    var shortcutTargetApp by remember { mutableStateOf<FreezerAppRow?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showCreateScheduleDialog by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            config = AppFreezerStore.load(context)
            apps = AppFreezerEngine.loadApps(context)
        }
    }

    LaunchedEffect(Unit) {
        ShizukuManager.initialize(context)
        ProActionsLogStore.ensureLoaded(context)
        reload()
    }

    val frozenApps = remember(apps) { apps.filter { it.isRestrictedNow } }
    val filteredApps = remember(apps, selectedGroupFilter, query) {
        val q = query.trim().lowercase()
        apps.filter { app ->
            val grpOk = selectedGroupFilter == null || app.groupId == selectedGroupFilter
            val queryOk = q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            grpOk && queryOk
        }.take(100)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("shizuku_freezer_screen"),
        contentPadding = PaddingValues(DesignTokens.Spacing),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
    ) {
        item {
            DsCard {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                        Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = DesignTokens.accent(), modifier = Modifier.size(DesignTokens.LargeIconSize))
                        Column(Modifier.weight(1f)) {
                            Text("App Freezer", style = DsType.sectionTitle, fontWeight = DesignTokens.WeightStrong)
                            Text("${frozenApps.size} frozen / hidden / suspended", style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SubtleStatusChip("PRO")
                    }

                    // Prominent warning required for frozen apps
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DesignTokens.ChipShape)
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f))
                            .padding(DesignTokens.SpaceSm),
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Text(
                            "Frozen apps cannot show notifications, sync, or run in the background until woken up.",
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (shizukuStatus != ShizukuStatus.READY) {
                        Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = DsColors.Warning, modifier = Modifier.size(18.dp))
                            Text(
                                if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Authorize Shizuku to freeze, hide, or suspend apps."
                                else "Start Shizuku first to run Freezer commands.",
                                style = DsType.label,
                                color = DsColors.Warning,
                                modifier = Modifier.weight(1f)
                            )
                            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                                Button(onClick = { ShizukuManager.requestPermission() }) { Text("Authorize") }
                            }
                        }
                    }

                    Text(statusText, style = DsType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                FilterChip(selected = activeTab == 0, onClick = { activeTab = 0 }, label = { Text("Apps (${apps.size})") })
                FilterChip(selected = activeTab == 1, onClick = { activeTab = 1 }, label = { Text("Frozen (${frozenApps.size})") })
                FilterChip(selected = activeTab == 2, onClick = { activeTab = 2 }, label = { Text("Groups (${config.groups.size})") })
                FilterChip(selected = activeTab == 3, onClick = { activeTab = 3 }, label = { Text("Auto & Tile") })
                FilterChip(selected = activeTab == 4, onClick = { activeTab = 4 }, label = { Text("Pro Log (${proLogs.size})") })
            }
        }

        when (activeTab) {
            0 -> {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                        FilterChip(
                            selected = selectedGroupFilter == null,
                            onClick = { selectedGroupFilter = null },
                            label = { Text("All") }
                        )
                        config.groups.sortedBy { it.order }.forEach { grp ->
                            FilterChip(
                                selected = selectedGroupFilter == grp.id,
                                onClick = { selectedGroupFilter = if (selectedGroupFilter == grp.id) null else grp.id },
                                leadingIcon = {
                                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(grp.colorArgb)))
                                },
                                label = { Text(grp.name) }
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search apps (long-press any app for group & shortcut)") },
                        singleLine = true,
                        shape = DesignTokens.BoxShape,
                        modifier = Modifier.fillMaxWidth().testTag("freezer_search_input")
                    )
                }
                items(filteredApps, key = { it.packageName }) { app ->
                    FreezerAppCard(
                        app = app,
                        group = config.groups.firstOrNull { it.id == app.groupId },
                        isBusy = isBusy,
                        onLongPress = { editingApp = app },
                        onToggleState = {
                            scope.launch {
                                isBusy = true
                                val (_, msg) = if (app.isRestrictedNow) {
                                    AppFreezerEngine.wakeAllModesIfRestricted(context, app)
                                } else {
                                    AppFreezerEngine.applyStateVerified(context, app.packageName, app.label, true, app.preferredMode)
                                }
                                statusText = msg
                                reload()
                                isBusy = false
                            }
                        },
                        onChangeMode = { newMode ->
                            AppFreezerStore.update(context) { AppFreezerStore.setAppMode(it, app.packageName, newMode) }
                            reload()
                        },
                        onCreateShortcut = { shortcutTargetApp = app },
                        onForceStop = {
                            scope.launch {
                                val res = ShizukuManager.forceStopApp(context, app.packageName)
                                statusText = if (res.isSuccess) "Force-stopped ${app.label}" else formatNotSupportedReason(res.stderr)
                            }
                        }
                    )
                }
            }

            1 -> {
                item {
                    DsCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Frozen / Restricted Apps (${frozenApps.size})", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                Text("Includes Frozen, Hidden & Suspended packages", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (frozenApps.isNotEmpty()) {
                                Button(
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val (_, msg) = AppFreezerEngine.unfreezeAllRestricted(context)
                                            statusText = msg
                                            reload()
                                            isBusy = false
                                        }
                                    },
                                    modifier = Modifier.testTag("freezer_unfreeze_all_btn")
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Unfreeze all")
                                }
                            }
                        }
                    }
                }
                if (frozenApps.isEmpty()) {
                    item { DsCard { Text("No apps are currently frozen, hidden, or suspended.", style = DsType.bodySecondary) } }
                }
                items(frozenApps, key = { "frz_${it.packageName}" }) { app ->
                    FreezerAppCard(
                        app = app,
                        group = config.groups.firstOrNull { it.id == app.groupId },
                        isBusy = isBusy,
                        onLongPress = { editingApp = app },
                        onToggleState = {
                            scope.launch {
                                isBusy = true
                                val (_, msg) = AppFreezerEngine.wakeAllModesIfRestricted(context, app)
                                statusText = msg
                                reload()
                                isBusy = false
                            }
                        },
                        onChangeMode = { newMode ->
                            AppFreezerStore.update(context) { AppFreezerStore.setAppMode(it, app.packageName, newMode) }
                            reload()
                        },
                        onCreateShortcut = { shortcutTargetApp = app },
                        onForceStop = {}
                    )
                }
            }

            2 -> {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        DsSectionHeader("Freeze Groups (long-press apps to assign)")
                        FilledTonalButton(onClick = { showCreateGroupDialog = true }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(DesignTokens.SpaceXs))
                            Text("New group")
                        }
                    }
                }
                val sortedGroups = config.groups.sortedBy { it.order }
                items(sortedGroups, key = { it.id }) { grp ->
                    val memberApps = apps.filter { it.groupId == grp.id }
                    val frozenCount = memberApps.count { it.isRestrictedNow }
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(16.dp).clip(CircleShape).background(Color(grp.colorArgb)))
                                Spacer(Modifier.width(DesignTokens.SpaceSm))
                                Column(Modifier.weight(1f)) {
                                    Text(grp.name, style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                    Text("${memberApps.size} apps • $frozenCount currently frozen", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = {
                                    config = AppFreezerStore.update(context) { AppFreezerStore.reorderGroup(it, grp.id, true) }
                                }) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up") }
                                IconButton(onClick = {
                                    config = AppFreezerStore.update(context) { AppFreezerStore.reorderGroup(it, grp.id, false) }
                                }) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down") }
                                IconButton(onClick = {
                                    config = AppFreezerStore.update(context) { AppFreezerStore.deleteGroup(it, grp.id) }
                                }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete group") }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                Button(
                                    enabled = !isBusy && memberApps.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val (_, msg) = AppFreezerEngine.freezeOrUnfreezeGroup(context, grp.id, true)
                                            statusText = msg
                                            reload()
                                            isBusy = false
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Freeze group")
                                }
                                OutlinedButton(
                                    enabled = !isBusy && memberApps.isNotEmpty(),
                                    onClick = {
                                        scope.launch {
                                            isBusy = true
                                            val (_, msg) = AppFreezerEngine.freezeOrUnfreezeGroup(context, grp.id, false)
                                            statusText = msg
                                            reload()
                                            isBusy = false
                                        }
                                    }
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Unfreeze group")
                                }
                            }
                        }
                    }
                }
            }

            3 -> {
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Text("Auto-Freeze When Screen Turns Off", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                            Text(
                                "Automatically freezes grouped apps (excluding 'Do not freeze') N minutes after screen-off.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                listOf(0 to "Off", 1 to "1 min", 3 to "3 min", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                                    FilterChip(
                                        selected = config.autoFreezeScreenOffMinutes == mins,
                                        onClick = {
                                            config = AppFreezerStore.update(context) { it.copy(autoFreezeScreenOffMinutes = mins) }
                                            statusText = if (mins == 0) "Screen-off auto-freeze turned off." else "Grouped apps auto-freeze $mins min after screen off."
                                        },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Text("Quick Settings Tile: \"Freeze now\"", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                            Text(
                                "Pull down Android Quick Settings, tap Edit, and add \"Freeze now\". Choose which group it freezes:",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                                FilterChip(
                                    selected = config.quickTileGroupId == null,
                                    onClick = {
                                        config = AppFreezerStore.update(context) { it.copy(quickTileGroupId = null) }
                                    },
                                    label = { Text("All grouped apps") }
                                )
                                config.groups.sortedBy { it.order }.forEach { grp ->
                                    FilterChip(
                                        selected = config.quickTileGroupId == grp.id,
                                        onClick = {
                                            config = AppFreezerStore.update(context) { it.copy(quickTileGroupId = grp.id) }
                                        },
                                        label = { Text(grp.name) }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Scheduled Freeze / Unfreeze", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                FilledTonalButton(onClick = { showCreateScheduleDialog = true }) {
                                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(DesignTokens.SpaceXs))
                                    Text("Add rule")
                                }
                            }
                            if (config.schedules.isEmpty()) {
                                Text("No freeze schedules configured yet.", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                config.schedules.forEach { rule ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(rule.label, style = DsType.label, fontWeight = DesignTokens.WeightStrong)
                                            val grpLabel = config.groups.firstOrNull { it.id == rule.groupId }?.name ?: "All grouped"
                                            Text(
                                                "${if (rule.freeze) "Freeze" else "Unfreeze"} $grpLabel at %02d:%02d".format(rule.hour, rule.minute),
                                                style = DsType.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = rule.enabled,
                                            onCheckedChange = { en ->
                                                config = AppFreezerStore.update(context) { c ->
                                                    c.copy(schedules = c.schedules.map { if (it.id == rule.id) it.copy(enabled = en) else it })
                                                }
                                                FreezeScheduler.syncAll(context)
                                            }
                                        )
                                        IconButton(onClick = {
                                            config = AppFreezerStore.update(context) { c ->
                                                c.copy(schedules = c.schedules.filterNot { it.id == rule.id })
                                            }
                                            FreezeScheduler.syncAll(context)
                                        }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove schedule")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Text("'Do Not Freeze' Protection (${config.doNotFreeze.size})", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                            Text(
                                "Long-press any app in the Apps tab to add or remove it from Do Not Freeze. Phone, Messages, Settings, Keyboard, Launcher, System UI & DroidHub are always locked.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            config.doNotFreeze.forEach { pkg ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(apps.firstOrNull { it.packageName == pkg }?.label ?: pkg, style = DsType.label, modifier = Modifier.weight(1f))
                                    TextButton(onClick = {
                                        config = AppFreezerStore.update(context) { AppFreezerStore.toggleDoNotFreeze(it, pkg, false) }
                                        reload()
                                    }) { Text("Remove") }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                item {
                    DsCard {
                        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Pro Actions Log (${proLogs.size})", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                                Row {
                                    TextButton(onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Pro Log", ProActionsLogStore.exportText(context)))
                                        statusText = "Copied Pro log to clipboard."
                                    }) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy")
                                    }
                                    TextButton(onClick = { ProActionsLogStore.clear(context) }) { Text("Clear") }
                                }
                            }
                            HorizontalDivider()
                            val freezerLogs = proLogs.filter { it.toolName == AppFreezerEngine.TOOL_NAME }.ifEmpty { proLogs }.take(30)
                            if (freezerLogs.isEmpty()) {
                                Text("No commands logged yet.", style = DsType.bodySecondary)
                            } else {
                                val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                                freezerLogs.forEach { entry ->
                                    Text(
                                        "[${fmt.format(Date(entry.timestampMs))}] ${entry.command} • exit=${entry.exitCode} • verified=${entry.verified}",
                                        style = DsType.labelSmall,
                                        color = if (entry.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingApp?.let { target ->
        AlertDialog(
            onDismissRequest = { editingApp = null },
            title = { Text(target.label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    Text("Package: ${target.packageName}", style = DsType.labelSmall)
                    Text("Assign to Group", style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                        FilterChip(
                            selected = target.groupId == null,
                            onClick = {
                                config = AppFreezerStore.update(context) { AppFreezerStore.assignAppToGroup(it, target.packageName, null) }
                                reload()
                                editingApp = null
                            },
                            label = { Text("None") }
                        )
                        config.groups.sortedBy { it.order }.forEach { grp ->
                            FilterChip(
                                selected = target.groupId == grp.id,
                                onClick = {
                                    config = AppFreezerStore.update(context) { AppFreezerStore.assignAppToGroup(it, target.packageName, grp.id) }
                                    reload()
                                    editingApp = null
                                },
                                label = { Text(grp.name) }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Add to 'Do not freeze' list", style = DsType.bodySecondary)
                        Switch(
                            checked = target.isDoNotFreeze,
                            onCheckedChange = { checked ->
                                config = AppFreezerStore.update(context) { AppFreezerStore.toggleDoNotFreeze(it, target.packageName, checked) }
                                reload()
                                editingApp = null
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            editingApp = null
                            shortcutTargetApp = target
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Shortcut, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(DesignTokens.SpaceXs))
                        Text("Pin Launch Shortcut")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editingApp = null }) { Text("Close") } }
        )
    }

    shortcutTargetApp?.let { target ->
        var chosenDelay by remember { mutableStateOf(FreezeShortcutDelay.ON_LEAVE) }
        AlertDialog(
            onDismissRequest = { shortcutTargetApp = null },
            title = { Text("Pin Launch Shortcut") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    Text(
                        "Creates a home-screen icon for ${target.label} that unfreezes it via Shizuku, opens it, and automatically re-freezes it:",
                        style = DsType.bodySecondary
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                        FreezeShortcutDelay.entries.forEach { d ->
                            FilterChip(
                                selected = chosenDelay == d,
                                onClick = { chosenDelay = d },
                                label = { Text(d.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val (_, msg) = AppFreezerEngine.pinLaunchShortcut(context, target, chosenDelay)
                    statusText = msg
                    shortcutTargetApp = null
                }) { Text("Pin to Home") }
            },
            dismissButton = { TextButton(onClick = { shortcutTargetApp = null }) { Text("Cancel") } }
        )
    }

    if (showCreateGroupDialog) {
        var newName by remember { mutableStateOf("") }
        var newColor by remember { mutableStateOf(AppFreezerConfig.GROUP_COLOR_PALETTE.first()) }
        AlertDialog(
            onDismissRequest = { showCreateGroupDialog = false },
            title = { Text("Create Freeze Group") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Group name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Pick color", style = DsType.label)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppFreezerConfig.GROUP_COLOR_PALETTE.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(if (newColor == c) 32.dp else 26.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .clickable { newColor = c }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    config = AppFreezerStore.update(context) { AppFreezerStore.createGroup(it, newName, newColor) }
                    showCreateGroupDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateGroupDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCreateScheduleDialog) {
        var ruleName by remember { mutableStateOf("Bedtime Freeze") }
        var groupId by remember { mutableStateOf<String?>(config.groups.firstOrNull()?.id) }
        var freezeAction by remember { mutableStateOf(true) }
        var hourText by remember { mutableStateOf("23") }
        var minText by remember { mutableStateOf("00") }
        AlertDialog(
            onDismissRequest = { showCreateScheduleDialog = false },
            title = { Text("Add Freeze Schedule") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    OutlinedTextField(value = ruleName, onValueChange = { ruleName = it }, label = { Text("Rule name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = freezeAction, onClick = { freezeAction = true }, label = { Text("Freeze") })
                        FilterChip(selected = !freezeAction, onClick = { freezeAction = false }, label = { Text("Unfreeze") })
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = groupId == null, onClick = { groupId = null }, label = { Text("All grouped") })
                        config.groups.forEach { g ->
                            FilterChip(selected = groupId == g.id, onClick = { groupId = g.id }, label = { Text(g.name) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = hourText, onValueChange = { hourText = it.take(2) }, label = { Text("Hour (0-23)") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = minText, onValueChange = { minText = it.take(2) }, label = { Text("Min (0-59)") }, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val rule = FreezeScheduleRule(
                        label = ruleName.trim().ifBlank { "Scheduled Freeze" },
                        groupId = groupId,
                        freeze = freezeAction,
                        hour = (hourText.toIntOrNull() ?: 23).coerceIn(0, 23),
                        minute = (minText.toIntOrNull() ?: 0).coerceIn(0, 59)
                    )
                    config = AppFreezerStore.update(context) { it.copy(schedules = it.schedules + rule) }
                    FreezeScheduler.syncAll(context)
                    showCreateScheduleDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCreateScheduleDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun FreezerAppCard(
    app: FreezerAppRow,
    group: FreezeGroup?,
    isBusy: Boolean,
    onLongPress: () -> Unit,
    onToggleState: () -> Unit,
    onChangeMode: (FreezeMode) -> Unit,
    onCreateShortcut: () -> Unit,
    onForceStop: () -> Unit
) {
    val isProt = app.protectionReason != null
    DsCard(
        modifier = Modifier.combinedClickable(
            onClick = {},
            onLongClick = onLongPress
        )
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(app.label, style = DsType.titleSmall, fontWeight = DesignTokens.WeightStrong)
                        if (group != null) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(group.colorArgb)))
                            Text(group.name, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        "${app.packageName} • Uses: ${app.usageCount}",
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isProt) {
                        Text("Protected (${app.protectionReason})", style = DsType.labelSmall, color = DsColors.Warning)
                    } else if (app.isDoNotFreeze) {
                        Text("Do not freeze enabled", style = DsType.labelSmall, color = DsColors.Warning)
                    }
                }
                if (isProt) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = DsColors.Warning)
                } else {
                    SubtleStatusChip(app.realStateLabel)
                }
            }

            if (!isProt) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FreezeMode.entries.forEach { m ->
                        FilterChip(
                            selected = app.preferredMode == m,
                            onClick = { onChangeMode(m) },
                            label = { Text(m.label) }
                        )
                    }
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                    Button(
                        enabled = !isBusy && (!app.isDoNotFreeze || app.isRestrictedNow),
                        onClick = onToggleState
                    ) {
                        Icon(Icons.Rounded.AcUnit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(DesignTokens.SpaceXs))
                        Text(if (app.isRestrictedNow) "Wake / Unfreeze" else app.preferredMode.label)
                    }
                    OutlinedButton(enabled = !isBusy, onClick = onCreateShortcut) {
                        Icon(Icons.Rounded.Shortcut, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(DesignTokens.SpaceXs))
                        Text("Shortcut")
                    }
                    if (!app.isRestrictedNow) {
                        OutlinedButton(enabled = !isBusy, onClick = onForceStop) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(DesignTokens.SpaceXs))
                            Text("Force Stop")
                        }
                    }
                }
            }
        }
    }
}
