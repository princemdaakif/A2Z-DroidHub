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
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DroidHubCard
import com.example.core.ui.DroidHubChip
import com.example.core.ui.DroidHubDialog
import com.example.core.ui.DroidHubEmptyState
import com.example.core.ui.DroidHubErrorState
import com.example.core.ui.DroidHubPrimaryButton
import com.example.core.ui.DroidHubProgressCard
import com.example.core.ui.DroidHubSearchBar
import com.example.core.ui.DroidHubSecondaryButton
import com.example.core.ui.DroidHubSetupBanner
import com.example.core.ui.DroidHubShapes
import com.example.core.ui.DroidHubSwitchRow
import com.example.core.ui.DroidHubToolHeaderCard
import com.example.core.ui.DroidHubType
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.delay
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
    val t = droidHubTokens()
    val scope = rememberCoroutineScope()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val proLogs by ProActionsLogStore.entries.collectAsStateWithLifecycle()

    var activeTab by remember { mutableIntStateOf(0) } // 0=Apps, 1=Frozen, 2=Groups, 3=Auto&Tile, 4=ProLog
    var apps by remember { mutableStateOf<List<FreezerAppRow>>(emptyList()) }
    var config by remember { mutableStateOf(AppFreezerStore.load(context)) }
    var selectedGroupFilter by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("Pick Freeze, Hide, or Suspend per app. Tap or long-press an app for groups and shortcuts.") }
    var isBusy by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var editingApp by remember { mutableStateOf<FreezerAppRow?>(null) }
    var shortcutTargetApp by remember { mutableStateOf<FreezerAppRow?>(null) }
    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showCreateScheduleDialog by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            isLoading = true
            loadError = null
            runCatching {
                config = AppFreezerStore.load(context)
                AppFreezerEngine.loadApps(context)
            }.onSuccess { apps = it }
                .onFailure { loadError = it.localizedMessage ?: "Could not load apps for freezing." }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        ShizukuManager.initialize(context)
        ProActionsLogStore.ensureLoaded(context)
        reload()
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(400L)
            debouncedQuery = q
        }
    }

    val frozenApps = remember(apps) { apps.filter { it.isRestrictedNow } }
    val filteredApps = remember(apps, selectedGroupFilter, debouncedQuery) {
        val q = debouncedQuery.lowercase()
        apps.filter { app ->
            val grpOk = selectedGroupFilter == null || app.groupId == selectedGroupFilter
            val queryOk = q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
            grpOk && queryOk
        }.take(100)
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("shizuku_freezer_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "frz_header") {
            DroidHubToolHeaderCard(
                icon = Icons.Rounded.AcUnit,
                title = "App Freezer",
                description = "Pause battery-hungry apps so they stop running in the background (${frozenApps.size} frozen now).",
                primaryButtonLabel = if (frozenApps.isNotEmpty()) "Unfreeze all (${frozenApps.size})" else "Refresh app list",
                primaryButtonIcon = if (frozenApps.isNotEmpty()) Icons.Rounded.Restore else null,
                primaryButtonLoading = isBusy || isLoading,
                onPrimaryClick = {
                    if (frozenApps.isNotEmpty()) {
                        scope.launch {
                            isBusy = true
                            val (_, msg) = AppFreezerEngine.unfreezeAllRestricted(context)
                            statusText = msg
                            reload()
                            isBusy = false
                        }
                    } else {
                        reload()
                    }
                },
                extraContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DroidHubShapes.InnerCard)
                                .background(t.error.copy(alpha = t.iconBoxAlpha))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = t.error, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Frozen apps cannot show notifications, sync, or run in the background until woken up.",
                                style = DroidHubType.caption,
                                color = t.textPrimary
                            )
                        }
                        Text(statusText, style = DroidHubType.caption, color = t.textSecondary)
                    }
                }
            )
        }

        if (shizukuStatus != ShizukuStatus.READY) {
            item(key = "frz_shizuku") {
                DroidHubSetupBanner(
                    title = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Shizuku permission needed" else "Shizuku setup required",
                    description = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                        "Grant Shizuku permission to freeze, hide, or suspend apps."
                    } else {
                        "Install and start Shizuku via Wireless Debugging, then return here to freeze apps."
                    },
                    actionLabel = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Authorize Shizuku" else "Check Shizuku status",
                    icon = Icons.Rounded.Security,
                    accent = t.warning,
                    onAction = {
                        if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                            ShizukuManager.requestPermission()
                        } else {
                            ShizukuManager.refreshStatus(context)
                        }
                    }
                )
            }
        }

        item(key = "frz_tabs") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DroidHubChip(label = "Apps (${apps.size})", selected = activeTab == 0, onClick = { activeTab = 0 })
                DroidHubChip(label = "Frozen (${frozenApps.size})", selected = activeTab == 1, onClick = { activeTab = 1 })
                DroidHubChip(label = "Groups (${config.groups.size})", selected = activeTab == 2, onClick = { activeTab = 2 })
                DroidHubChip(label = "Auto & Tile", selected = activeTab == 3, onClick = { activeTab = 3 })
                DroidHubChip(label = "Pro Log (${proLogs.size})", selected = activeTab == 4, onClick = { activeTab = 4 })
            }
        }

        when (activeTab) {
            0 -> {
                item(key = "frz_group_filters") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DroidHubChip(label = "All", selected = selectedGroupFilter == null, onClick = { selectedGroupFilter = null })
                        config.groups.sortedBy { it.order }.forEach { grp ->
                            DroidHubChip(
                                label = grp.name,
                                selected = selectedGroupFilter == grp.id,
                                onClick = { selectedGroupFilter = if (selectedGroupFilter == grp.id) null else grp.id }
                            )
                        }
                    }
                }
                item(key = "frz_search") {
                    DroidHubSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search apps to freeze",
                        testTag = "freezer_search_input"
                    )
                }
                when {
                    loadError != null -> {
                        item(key = "frz_err") {
                            DroidHubErrorState(message = loadError ?: "Could not load apps.", onRetry = ::reload)
                        }
                    }
                    isLoading && apps.isEmpty() -> {
                        item(key = "frz_loading") {
                            DroidHubProgressCard(
                                title = "Loading installed apps…",
                                subtitle = "Checking freeze, hide, and suspend states."
                            )
                        }
                    }
                    filteredApps.isEmpty() -> {
                        item(key = "frz_empty") {
                            DroidHubEmptyState(
                                icon = Icons.Rounded.AcUnit,
                                title = "No matching apps",
                                description = "Try clearing the search or picking another group.",
                                actionLabel = "Reset filter",
                                onAction = { selectedGroupFilter = null; query = "" }
                            )
                        }
                    }
                    else -> {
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
                }
            }

            1 -> {
                item(key = "frz_frozen_hdr") {
                    DroidHubCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Frozen & restricted (${frozenApps.size})", style = DroidHubType.itemTitle, color = t.textPrimary)
                                Text("Includes frozen, hidden, and suspended apps", style = DroidHubType.caption, color = t.textSecondary)
                            }
                            if (frozenApps.isNotEmpty()) {
                                DroidHubPrimaryButton(
                                    label = "Unfreeze all",
                                    icon = Icons.Rounded.Restore,
                                    loading = isBusy,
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
                                )
                            }
                        }
                    }
                }
                if (frozenApps.isEmpty()) {
                    item(key = "frz_none_frozen") {
                        DroidHubEmptyState(
                            icon = Icons.Rounded.AcUnit,
                            title = "No frozen apps",
                            description = "Apps you freeze, hide, or suspend will show up here so you can wake them in one tap."
                        )
                    }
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
                item(key = "frz_groups_hdr") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Freeze groups", style = DroidHubType.sectionLabel, color = t.textSecondary, modifier = Modifier.padding(start = 4.dp))
                        DroidHubSecondaryButton(
                            label = "New group",
                            icon = Icons.Rounded.Add,
                            contentColor = t.accent,
                            onClick = { showCreateGroupDialog = true }
                        )
                    }
                }
                val sortedGroups = config.groups.sortedBy { it.order }
                if (sortedGroups.isEmpty()) {
                    item(key = "frz_groups_empty") {
                        DroidHubEmptyState(
                            icon = Icons.Rounded.Add,
                            title = "No groups yet",
                            description = "Create a group to freeze or wake related apps together.",
                            actionLabel = "Create group",
                            onAction = { showCreateGroupDialog = true }
                        )
                    }
                }
                items(sortedGroups, key = { it.id }) { grp ->
                    val memberApps = apps.filter { it.groupId == grp.id }
                    val frozenCount = memberApps.count { it.isRestrictedNow }
                    DroidHubCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color(grp.colorArgb)))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(grp.name, style = DroidHubType.itemTitle, color = t.textPrimary)
                                Text("${memberApps.size} apps · $frozenCount frozen", style = DroidHubType.caption, color = t.textSecondary)
                            }
                            IconButton(
                                onClick = { config = AppFreezerStore.update(context) { AppFreezerStore.reorderGroup(it, grp.id, true) } },
                                modifier = Modifier.size(48.dp)
                            ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = t.textSecondary) }
                            IconButton(
                                onClick = { config = AppFreezerStore.update(context) { AppFreezerStore.reorderGroup(it, grp.id, false) } },
                                modifier = Modifier.size(48.dp)
                            ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = t.textSecondary) }
                            IconButton(
                                onClick = { config = AppFreezerStore.update(context) { AppFreezerStore.deleteGroup(it, grp.id) } },
                                modifier = Modifier.size(48.dp)
                            ) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete group", tint = t.error) }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DroidHubPrimaryButton(
                                label = "Freeze group",
                                icon = Icons.Rounded.AcUnit,
                                enabled = !isBusy && memberApps.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        val (_, msg) = AppFreezerEngine.freezeOrUnfreezeGroup(context, grp.id, true)
                                        statusText = msg
                                        reload()
                                        isBusy = false
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                            DroidHubSecondaryButton(
                                label = "Unfreeze",
                                icon = Icons.Rounded.PlayArrow,
                                enabled = !isBusy && memberApps.isNotEmpty(),
                                onClick = {
                                    scope.launch {
                                        isBusy = true
                                        val (_, msg) = AppFreezerEngine.freezeOrUnfreezeGroup(context, grp.id, false)
                                        statusText = msg
                                        reload()
                                        isBusy = false
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            3 -> {
                item(key = "frz_auto_screen_off") {
                    DroidHubCard {
                        Text("Auto-freeze when screen turns off", style = DroidHubType.itemTitle, color = t.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Freezes grouped apps (except Do Not Freeze) after your screen stays off.",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(0 to "Off", 1 to "1 min", 3 to "3 min", 5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                                DroidHubChip(
                                    label = label,
                                    selected = config.autoFreezeScreenOffMinutes == mins,
                                    onClick = {
                                        config = AppFreezerStore.update(context) { it.copy(autoFreezeScreenOffMinutes = mins) }
                                        statusText = if (mins == 0) "Screen-off auto-freeze turned off." else "Grouped apps auto-freeze $mins min after screen off."
                                    }
                                )
                            }
                        }
                    }
                }

                item(key = "frz_quick_tile") {
                    DroidHubCard {
                        Text("Quick Settings tile: Freeze now", style = DroidHubType.itemTitle, color = t.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Pull down Android Quick Settings, tap Edit, and add \"Freeze now\". Choose which group it freezes:",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DroidHubChip(
                                label = "All grouped apps",
                                selected = config.quickTileGroupId == null,
                                onClick = { config = AppFreezerStore.update(context) { it.copy(quickTileGroupId = null) } }
                            )
                            config.groups.sortedBy { it.order }.forEach { grp ->
                                DroidHubChip(
                                    label = grp.name,
                                    selected = config.quickTileGroupId == grp.id,
                                    onClick = { config = AppFreezerStore.update(context) { it.copy(quickTileGroupId = grp.id) } }
                                )
                            }
                        }
                    }
                }

                item(key = "frz_schedules") {
                    DroidHubCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Scheduled freeze / wake", style = DroidHubType.itemTitle, color = t.textPrimary)
                            DroidHubSecondaryButton(
                                label = "Add rule",
                                icon = Icons.Rounded.Schedule,
                                contentColor = t.accent,
                                onClick = { showCreateScheduleDialog = true }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        if (config.schedules.isEmpty()) {
                            Text("No freeze schedules set yet.", style = DroidHubType.caption, color = t.textSecondary)
                        } else {
                            config.schedules.forEach { rule ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(rule.label, style = DroidHubType.itemTitle, color = t.textPrimary)
                                        val grpLabel = config.groups.firstOrNull { it.id == rule.groupId }?.name ?: "All grouped"
                                        Text(
                                            "${if (rule.freeze) "Freeze" else "Unfreeze"} $grpLabel at %02d:%02d".format(rule.hour, rule.minute),
                                            style = DroidHubType.caption,
                                            color = t.textSecondary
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
                                    IconButton(
                                        onClick = {
                                            config = AppFreezerStore.update(context) { c ->
                                                c.copy(schedules = c.schedules.filterNot { it.id == rule.id })
                                            }
                                            FreezeScheduler.syncAll(context)
                                        },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove schedule", tint = t.error)
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "frz_dnf") {
                    DroidHubCard {
                        Text("Do Not Freeze list (${config.doNotFreeze.size})", style = DroidHubType.itemTitle, color = t.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap or long-press any app to protect it. Phone, Messages, Settings, Keyboard, Launcher, System UI, and DroidHub are always locked.",
                            style = DroidHubType.caption,
                            color = t.textSecondary
                        )
                        if (config.doNotFreeze.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            config.doNotFreeze.forEach { pkg ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        apps.firstOrNull { it.packageName == pkg }?.label ?: pkg,
                                        style = DroidHubType.body,
                                        color = t.textPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        config = AppFreezerStore.update(context) { AppFreezerStore.toggleDoNotFreeze(it, pkg, false) }
                                        reload()
                                    }) { Text("Remove", color = t.error) }
                                }
                            }
                        }
                    }
                }
            }

            4 -> {
                item(key = "frz_logs") {
                    DroidHubCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pro actions log (${proLogs.size})", style = DroidHubType.itemTitle, color = t.textPrimary)
                            Row {
                                TextButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Pro Log", ProActionsLogStore.exportText(context)))
                                    statusText = "Copied Pro log to clipboard."
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp), tint = t.accent)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy", color = t.accent)
                                }
                                TextButton(onClick = { ProActionsLogStore.clear(context) }) { Text("Clear", color = t.textSecondary) }
                            }
                        }
                        HorizontalDivider(color = t.divider, modifier = Modifier.padding(vertical = 8.dp))
                        val freezerLogs = proLogs.filter { it.toolName == AppFreezerEngine.TOOL_NAME }.ifEmpty { proLogs }.take(30)
                        if (freezerLogs.isEmpty()) {
                            Text("No commands logged yet.", style = DroidHubType.caption, color = t.textSecondary)
                        } else {
                            val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                            freezerLogs.forEach { entry ->
                                Text(
                                    text = "[${fmt.format(Date(entry.timestampMs))}] ${entry.command} · exit=${entry.exitCode} · verified=${entry.verified}",
                                    style = DroidHubType.caption,
                                    color = if (entry.supported) t.textPrimary else t.error,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    editingApp?.let { target ->
        DroidHubDialog(
            title = target.label,
            icon = Icons.Rounded.AcUnit,
            onDismissRequest = { editingApp = null },
            confirmLabel = "Close",
            onConfirm = { editingApp = null }
        ) {
            Text(target.packageName, style = DroidHubType.caption, color = t.textSecondary)
            Text("Assign to group", style = DroidHubType.sectionLabel, color = t.textPrimary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DroidHubChip(
                    label = "None",
                    selected = target.groupId == null,
                    onClick = {
                        config = AppFreezerStore.update(context) { AppFreezerStore.assignAppToGroup(it, target.packageName, null) }
                        reload()
                        editingApp = null
                    }
                )
                config.groups.sortedBy { it.order }.forEach { grp ->
                    DroidHubChip(
                        label = grp.name,
                        selected = target.groupId == grp.id,
                        onClick = {
                            config = AppFreezerStore.update(context) { AppFreezerStore.assignAppToGroup(it, target.packageName, grp.id) }
                            reload()
                            editingApp = null
                        }
                    )
                }
            }
            DroidHubSwitchRow(
                title = "Do not freeze",
                subtitle = "Keep this app safe from group and auto-freeze rules",
                checked = target.isDoNotFreeze,
                onCheckedChange = { checked ->
                    config = AppFreezerStore.update(context) { AppFreezerStore.toggleDoNotFreeze(it, target.packageName, checked) }
                    reload()
                    editingApp = null
                }
            )
            DroidHubSecondaryButton(
                label = "Pin launch shortcut",
                icon = Icons.Rounded.Shortcut,
                contentColor = t.accent,
                onClick = {
                    editingApp = null
                    shortcutTargetApp = target
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    shortcutTargetApp?.let { target ->
        var chosenDelay by remember { mutableStateOf(FreezeShortcutDelay.ON_LEAVE) }
        DroidHubDialog(
            title = "Pin launch shortcut",
            icon = Icons.Rounded.Shortcut,
            onDismissRequest = { shortcutTargetApp = null },
            confirmLabel = "Pin to Home",
            onConfirm = {
                val (_, msg) = AppFreezerEngine.pinLaunchShortcut(context, target, chosenDelay)
                statusText = msg
                shortcutTargetApp = null
            },
            dismissLabel = "Cancel"
        ) {
            Text(
                text = "Creates a home-screen icon for ${target.label} that wakes it, opens it, and re-freezes it automatically:",
                style = DroidHubType.body,
                color = t.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FreezeShortcutDelay.entries.forEach { d ->
                    DroidHubChip(
                        label = d.label,
                        selected = chosenDelay == d,
                        onClick = { chosenDelay = d }
                    )
                }
            }
        }
    }

    if (showCreateGroupDialog) {
        var newName by remember { mutableStateOf("") }
        var newColor by remember { mutableStateOf(AppFreezerConfig.GROUP_COLOR_PALETTE.first()) }
        DroidHubDialog(
            title = "Create freeze group",
            icon = Icons.Rounded.Add,
            onDismissRequest = { showCreateGroupDialog = false },
            confirmLabel = "Create",
            onConfirm = {
                config = AppFreezerStore.update(context) { AppFreezerStore.createGroup(it, newName, newColor) }
                showCreateGroupDialog = false
            },
            dismissLabel = "Cancel"
        ) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Group name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Pick color", style = DroidHubType.sectionLabel, color = t.textSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AppFreezerConfig.GROUP_COLOR_PALETTE.forEach { c ->
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { newColor = c },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (newColor == c) 32.dp else 24.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                        )
                    }
                }
            }
        }
    }

    if (showCreateScheduleDialog) {
        var ruleName by remember { mutableStateOf("Bedtime Freeze") }
        var groupId by remember { mutableStateOf<String?>(config.groups.firstOrNull()?.id) }
        var freezeAction by remember { mutableStateOf(true) }
        var hourText by remember { mutableStateOf("23") }
        var minText by remember { mutableStateOf("00") }
        DroidHubDialog(
            title = "Add freeze schedule",
            icon = Icons.Rounded.Schedule,
            onDismissRequest = { showCreateScheduleDialog = false },
            confirmLabel = "Save",
            onConfirm = {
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
            },
            dismissLabel = "Cancel"
        ) {
            OutlinedTextField(
                value = ruleName,
                onValueChange = { ruleName = it },
                label = { Text("Rule name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DroidHubChip(label = "Freeze", selected = freezeAction, onClick = { freezeAction = true })
                DroidHubChip(label = "Unfreeze", selected = !freezeAction, onClick = { freezeAction = false })
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DroidHubChip(label = "All grouped", selected = groupId == null, onClick = { groupId = null })
                config.groups.forEach { g ->
                    DroidHubChip(label = g.name, selected = groupId == g.id, onClick = { groupId = g.id })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hourText,
                    onValueChange = { hourText = it.filter(Char::isDigit).take(2) },
                    label = { Text("Hour (0-23)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = minText,
                    onValueChange = { minText = it.filter(Char::isDigit).take(2) },
                    label = { Text("Min (0-59)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }
        }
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
    val t = droidHubTokens()
    val isProt = app.protectionReason != null
    val statusColor = when {
        isProt -> t.warning
        app.isRestrictedNow -> t.accent
        else -> t.success
    }
    DroidHubCard(
        contentPadding = PaddingValues(14.dp),
        modifier = Modifier.combinedClickable(
            onClick = onLongPress,
            onLongClick = onLongPress
        )
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = app.label,
                        style = DroidHubType.itemTitle,
                        color = t.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (group != null) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(Color(group.colorArgb)))
                        Text(group.name, style = DroidHubType.caption, color = t.textSecondary)
                    }
                }
                Text(
                    text = "${app.packageName} · Uses: ${app.usageCount}",
                    style = DroidHubType.caption,
                    color = t.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isProt) {
                    Text("Protected (${app.protectionReason})", style = DroidHubType.caption, color = t.warning)
                } else if (app.isDoNotFreeze) {
                    Text("Do not freeze enabled", style = DroidHubType.caption, color = t.warning)
                }
            }
            Spacer(Modifier.width(8.dp))
            if (isProt) {
                Icon(Icons.Rounded.Lock, contentDescription = "Protected", tint = t.warning, modifier = Modifier.size(20.dp))
            } else {
                Surface(
                    shape = DroidHubShapes.Pill,
                    color = statusColor.copy(alpha = t.iconBoxAlpha)
                ) {
                    Text(
                        text = app.realStateLabel,
                        style = DroidHubType.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }

        if (!isProt) {
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FreezeMode.entries.forEach { m ->
                    DroidHubChip(
                        label = m.label,
                        selected = app.preferredMode == m,
                        onClick = { onChangeMode(m) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DroidHubPrimaryButton(
                    label = if (app.isRestrictedNow) "Wake" else app.preferredMode.label,
                    icon = Icons.Rounded.AcUnit,
                    enabled = !isBusy && (!app.isDoNotFreeze || app.isRestrictedNow),
                    onClick = onToggleState
                )
                DroidHubSecondaryButton(
                    label = "Shortcut",
                    icon = Icons.Rounded.Shortcut,
                    enabled = !isBusy,
                    onClick = onCreateShortcut
                )
                if (!app.isRestrictedNow) {
                    DroidHubSecondaryButton(
                        label = "Force Stop",
                        icon = Icons.Rounded.StopCircle,
                        enabled = !isBusy,
                        onClick = onForceStop
                    )
                }
            }
        }
    }
}

