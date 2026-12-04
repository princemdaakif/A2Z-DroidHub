package com.example.feature.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsCategoryTile
import com.example.core.ui.DsElevation
import com.example.core.ui.DsHeroCard
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsStatChip
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsToolListRow
import com.example.core.ui.DsType
import com.example.core.ui.DsUpdateBadge
import com.example.data.local.UserSettings
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.tools.ToolCategory
import kotlin.math.roundToInt

private data class QuickAccessCandidate(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Clean, single-accent Home Screen for A2Z DroidHub:
 * - Header: App name, subtitle showing only the tool count, optional Pro chip (only when Shizuku Pro is READY), Search icon, Settings icon.
 * - Compact "My phone" card: battery ring with state, and chips for RAM, Storage, Temperature, and Refresh Rate (current / max Hz).
 * - Quick access: one horizontal row of 6 large tiles (Transfer, Apps, Downloader, PC Link, Private DNS, Health) editable with a long-press.
 * - Recent tools row.
 * - Categories: 8 large cards with icon, one-line use, and tool count.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenDeviceInfo: () -> Unit,
    onOpenApps: (updateAll: Boolean) -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenClone: () -> Unit = onOpenTransfer,
    onOpenAutomation: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCategory: (ToolCategory) -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showEditQuickAccess by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        ShizukuManager.initialize(context)
    }

    val reduceAnimations = settings.reduceAnimations

    val batteryPct = if (state.isLoaded) state.snapshot.battery.percentage else (state.cachedSummary?.batteryPct ?: 0)
    val batteryStatus = if (state.isLoaded) {
        state.snapshot.battery.statusText
    } else {
        state.cachedSummary?.batteryStatus?.ifBlank { "Reading…" } ?: "Reading…"
    }
    val ramPct = if (state.isLoaded) {
        (state.snapshot.ram.usedFraction * 100f).roundToInt().coerceIn(0, 100)
    } else {
        state.cachedSummary?.ramUsedPct ?: 0
    }
    val storagePct = if (state.isLoaded) {
        (state.snapshot.storage.internalUsedFraction * 100f).roundToInt().coerceIn(0, 100)
    } else {
        0
    }
    val tempC = if (state.isLoaded) {
        state.snapshot.battery.temperatureC
    } else {
        state.cachedSummary?.batteryTempC ?: 0f
    }
    val currentHz = if (state.isLoaded) {
        state.snapshot.device.refreshInfo.currentHz
    } else {
        state.cachedSummary?.refreshHz ?: 60
    }
    val maxHz = if (state.isLoaded) {
        state.snapshot.device.refreshInfo.maxHz
    } else {
        state.cachedSummary?.maxRefreshHz ?: currentHz
    }

    val allCandidates = remember {
        buildList {
            add(
                QuickAccessCandidate(
                    id = "transfer",
                    label = "Transfer",
                    subtitle = "Quick Share & Phone Clone",
                    icon = Icons.Rounded.NearMe,
                    testTag = "quick_action_transfer"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "apps",
                    label = "Apps",
                    subtitle = "App store & updates",
                    icon = Icons.Rounded.Apps,
                    testTag = "quick_action_apps"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "video_downloader",
                    label = "Downloader",
                    subtitle = "Video & audio saver",
                    icon = Icons.Rounded.Download,
                    testTag = "quick_action_downloader"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "pc_link",
                    label = "PC Link",
                    subtitle = "Wi-Fi browser & FTP server",
                    icon = Icons.Rounded.Lan,
                    testTag = "quick_action_pc_link"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "private_dns",
                    label = "Private DNS",
                    subtitle = "Ad-blocking DNS switcher",
                    icon = Icons.Rounded.Dns,
                    testTag = "quick_action_dns"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "phone_health",
                    label = "Health",
                    subtitle = "One-tap phone health check",
                    icon = Icons.Rounded.HealthAndSafety,
                    testTag = "quick_action_health"
                )
            )
            val preAdded = setOf("transfer", "apps", "video_downloader", "pc_link", "private_dns", "phone_health", "shizuku_pro_tools")
            ToolRegistry.allTools.filterNot { it.id in preAdded }.forEach { tool ->
                add(
                    QuickAccessCandidate(
                        id = tool.id,
                        label = tool.name,
                        subtitle = tool.description,
                        icon = tool.icon,
                        testTag = "quick_action_${tool.id}"
                    )
                )
            }
        }
    }

    val activeQuickTiles = remember(settings.quickAccessIds, allCandidates) {
        val byId = allCandidates.associateBy { it.id }
        val resolved = settings.quickAccessIds.mapNotNull { byId[it] }
        if (resolved.isNotEmpty()) resolved.take(6)
        else UserSettings.DEFAULT_QUICK_ACCESS_IDS.mapNotNull { byId[it] }
    }

    val recentAndFavorites = remember(state.favoriteTools, state.frequentTools) {
        (state.favoriteTools + state.frequentTools).distinctBy { it.id }.take(8)
    }
    val isSearching = state.searchQuery.isNotBlank()

    fun launchQuickTile(id: String) {
        when (id) {
            "transfer" -> onOpenTransfer()
            "apps" -> onOpenApps(false)
            "automation_hub" -> onOpenAutomation()
            else -> {
                ToolRegistry.findById(id)?.let { entry ->
                    viewModel.recordToolOpened(entry.id)
                    onOpenTool(entry)
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                    ) {
                        Column {
                            Text(
                                text = "A2Z DroidHub",
                                style = DsType.screenTitle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${ToolRegistry.allTools.size} tools",
                                style = DsType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        if (shizukuStatus == ShizukuStatus.READY) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable {
                                        ToolRegistry.findById("shizuku_pro_tools")?.let {
                                            viewModel.recordToolOpened(it.id)
                                            onOpenTool(it)
                                        }
                                    }
                                    .testTag("dashboard_pro_ready_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Verified,
                                        contentDescription = "Pro mode ready",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Pro",
                                        style = DsType.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            if (searchExpanded && state.searchQuery.isNotEmpty()) {
                                viewModel.onSearchQueryChange("")
                            }
                            searchExpanded = !searchExpanded
                        },
                        modifier = Modifier.testTag("dashboard_search_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = if (searchExpanded) "Close search" else "Search",
                            modifier = Modifier.size(DsIcon.size)
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("dashboard_settings_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            modifier = Modifier.size(DsIcon.size)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("dashboard_list"),
            contentPadding = PaddingValues(
                start = DsSpace.lg,
                end = DsSpace.lg,
                top = DsSpace.sm,
                bottom = DsSpace.xl
            ),
            verticalArrangement = Arrangement.spacedBy(DsSpace.lg)
        ) {
            if (searchExpanded || isSearching) {
                item(key = "dash_search_bar") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_search_input"),
                        placeholder = {
                            Text(
                                text = "Search tools, categories, apps or settings",
                                style = DsType.bodySecondary
                            )
                        },
                        singleLine = true,
                        shape = DsRadius.shapeLg,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                modifier = Modifier.size(DsIcon.size)
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        modifier = Modifier.size(DsIcon.size)
                                    )
                                }
                            }
                        }
                    )
                }
            }

            if (isSearching) {
                if (state.matchedTools.isNotEmpty()) {
                    val groupedMatches = state.matchedTools.groupBy { it.category }
                    groupedMatches.forEach { (category, tools) ->
                        item(key = "search_cat_${category.name}") {
                            Column(verticalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                                DsSectionHeader("${category.title} (${tools.size})")
                                DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                                    tools.forEachIndexed { idx, entry ->
                                        DsToolListRow(
                                            icon = entry.icon,
                                            name = entry.name,
                                            description = entry.description,
                                            isFavorite = entry.id in state.favoriteToolIds,
                                            onClick = {
                                                viewModel.recordToolOpened(entry.id)
                                                onOpenTool(entry)
                                            },
                                            onToggleFavorite = { viewModel.toggleFavoriteTool(entry.id) }
                                        )
                                        if (idx < tools.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = DsSpace.lg),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.matchedApps.isNotEmpty()) {
                    item(key = "search_apps_hdr") { DsSectionHeader("Apps (${state.matchedApps.size})") }
                    item(key = "search_apps_card") {
                        DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                            state.matchedApps.take(8).forEachIndexed { idx, app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenApps(false) }
                                        .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(DsIcon.boxSize)
                                            .clip(DsRadius.shapeSm)
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = app.entity.iconCode,
                                            style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(Modifier.width(DsSpace.md))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = app.entity.name,
                                            style = DsType.body.copy(fontWeight = FontWeight.Medium),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.entity.description,
                                            style = DsType.bodySecondary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (idx < state.matchedApps.take(8).lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = DsSpace.lg),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.matchedSettings.isNotEmpty()) {
                    item(key = "search_settings_hdr") { DsSectionHeader("Settings (${state.matchedSettings.size})") }
                    item(key = "search_settings_card") {
                        DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                            state.matchedSettings.forEachIndexed { idx, setting ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (setting.route == "widgets") onOpenWidgets() else onOpenSettings()
                                        }
                                        .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(DsSpace.md))
                                    Column(Modifier.weight(1f)) {
                                        Text(setting.title, style = DsType.body.copy(fontWeight = FontWeight.Medium))
                                        Text(
                                            setting.subtitle,
                                            style = DsType.bodySecondary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (idx < state.matchedSettings.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = DsSpace.lg),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.matchedTools.isEmpty() && state.matchedApps.isEmpty() && state.matchedSettings.isEmpty()) {
                    item(key = "search_empty") {
                        DsSurfaceCard {
                            Text(
                                text = "No matching tools, apps, or settings for \"${state.searchQuery.trim()}\".",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // 1. Compact "My phone" Card
                item(key = "hero_device_status") {
                    MyPhoneHeroCard(
                        batteryPct = batteryPct,
                        batteryState = batteryStatus,
                        ramPct = ramPct,
                        storagePct = storagePct,
                        tempC = tempC,
                        currentHz = currentHz,
                        maxHz = maxHz,
                        reduceAnimations = reduceAnimations,
                        onOpenDeviceInfo = onOpenDeviceInfo
                    )
                }

                // 2. Updates Banner (when app updates are available)
                if (state.updatesCount > 0) {
                    item(key = "updates_slim_banner") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DsRadius.shapeLg)
                                .clickable { onOpenApps(false) }
                                .testTag("dashboard_updates_banner"),
                            shape = DsRadius.shapeLg,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            tonalElevation = DsElevation.none
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = DsSpace.lg, vertical = DsSpace.md),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = null,
                                    modifier = Modifier.size(DsIcon.size),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(DsSpace.md))
                                Text(
                                    text = "Updates available",
                                    style = DsType.body.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(Modifier.width(DsSpace.sm))
                                DsUpdateBadge(count = state.updatesCount)
                                Spacer(Modifier.weight(1f))
                                TextButton(
                                    onClick = { onOpenApps(true) },
                                    modifier = Modifier.testTag("dashboard_update_all_btn")
                                ) {
                                    Text("Update all")
                                }
                            }
                        }
                    }
                }

                // 3. Quick Access: one row of 6 large tiles, editable with a long press (no small group headings)
                item(key = "quick_access_single_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                        DsSectionHeader(
                            title = "Quick access",
                            trailing = {
                                TextButton(
                                    onClick = { showEditQuickAccess = true },
                                    modifier = Modifier.testTag("quick_access_edit_btn")
                                ) {
                                    Text("Edit", style = DsType.label.copy(fontWeight = FontWeight.SemiBold))
                                }
                            }
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.md),
                            modifier = Modifier.fillMaxWidth().testTag("quick_access_row")
                        ) {
                            items(activeQuickTiles, key = { it.id }) { tile ->
                                val badge = if (tile.id == "apps") state.updatesCount else 0
                                QuickActionLargeTile(
                                    icon = tile.icon,
                                    label = tile.label,
                                    badgeCount = badge,
                                    reduceAnimations = reduceAnimations,
                                    onClick = { launchQuickTile(tile.id) },
                                    onLongClick = { showEditQuickAccess = true },
                                    modifier = Modifier
                                        .width(108.dp)
                                        .testTag(tile.testTag)
                                )
                            }
                        }
                    }
                }

                // 4. Recent tools row
                if (recentAndFavorites.isNotEmpty()) {
                    item(key = "frequent_tools_section") {
                        Column(verticalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                            DsSectionHeader(title = "Recent tools")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)) {
                                items(recentAndFavorites, key = { it.id }) { tool ->
                                    val isFav = tool.id in state.favoriteToolIds
                                    AssistChip(
                                        onClick = {
                                            viewModel.recordToolOpened(tool.id)
                                            onOpenTool(tool)
                                        },
                                        label = {
                                            Text(
                                                text = tool.name,
                                                style = DsType.label,
                                                maxLines = 1
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isFav) Icons.Rounded.Star else tool.icon,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        },
                                        shape = DsRadius.shapeSm
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Categories: 8 large cards with icon, one-line use, and tool count
                item(key = "categories_header") {
                    DsSectionHeader(title = "Categories")
                }

                items(ToolCategory.entries, key = { "cat_card_${it.name}" }) { cat ->
                    val count = remember(cat) { ToolRegistry.toolsForCategory(cat).size }
                    DsCategoryTile(
                        icon = dashboardCategoryIcon(cat),
                        title = cat.title,
                        subtitle = dashboardCategorySubtitle(cat),
                        count = count,
                        accentVariant = cat.ordinal,
                        reduceAnimations = reduceAnimations,
                        onClick = { onOpenCategory(cat) },
                        modifier = Modifier.testTag("category_tile_${cat.name.lowercase()}")
                    )
                }

                // 6. Developer Footer
                item(key = "dashboard_dev_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = DsSpace.md, bottom = DsSpace.sm),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
                    ) {
                        Text(
                            text = "Developed by Mohammed Aakif",
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "@princemdaakif",
                            style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(DsRadius.shapeSm)
                                .clickable { openInstagramDeveloper(context) }
                                .padding(horizontal = DsSpace.sm, vertical = DsSpace.xs)
                                .testTag("dashboard_developer_handle")
                        )
                    }
                }
            }
        }
    }

    if (showEditQuickAccess) {
        EditQuickAccessDialog(
            allCandidates = allCandidates,
            currentIds = activeQuickTiles.map { it.id },
            onSave = { newIds ->
                viewModel.setQuickAccessIds(newIds)
                showEditQuickAccess = false
            },
            onReset = {
                viewModel.setQuickAccessIds(UserSettings.DEFAULT_QUICK_ACCESS_IDS)
                showEditQuickAccess = false
            },
            onDismiss = { showEditQuickAccess = false }
        )
    }
}

@Composable
private fun MyPhoneHeroCard(
    batteryPct: Int,
    batteryState: String,
    ramPct: Int,
    storagePct: Int,
    tempC: Float,
    currentHz: Int,
    maxHz: Int,
    reduceAnimations: Boolean,
    onOpenDeviceInfo: () -> Unit
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val ringColor = MaterialTheme.colorScheme.primary
    val animatedProgress by animateFloatAsState(
        targetValue = (batteryPct / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "battery_ring_progress"
    )
    val sweepFraction = if (reduceAnimations) (batteryPct / 100f).coerceIn(0f, 1f) else animatedProgress

    val hzText = remember(currentHz, maxHz) {
        if (currentHz <= 0) "—"
        else if (maxHz > 0 && maxHz != currentHz) "${currentHz}/${maxHz}Hz"
        else "${currentHz}Hz (max ${maxHz}Hz)"
    }

    DsHeroCard(
        onClick = onOpenDeviceInfo,
        reduceAnimations = reduceAnimations,
        modifier = Modifier.testTag("hero_device_status_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "My phone",
                style = DsType.sectionTitle,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Open Device Information",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(DsSpace.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(80.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 7.5.dp.toPx()
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * sweepFraction,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = if (batteryPct > 0) "$batteryPct%" else "—",
                    style = DsType.mono,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.width(DsSpace.lg))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
            ) {
                Text(
                    text = batteryState,
                    style = DsType.body.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    DsStatChip(
                        label = "RAM",
                        value = if (ramPct > 0) "$ramPct%" else "—",
                        modifier = Modifier.weight(1f)
                    )
                    DsStatChip(
                        label = "Storage",
                        value = if (storagePct > 0) "$storagePct%" else "—",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
                ) {
                    DsStatChip(
                        label = "Temp",
                        value = if (tempC > 0f) "${"%.1f".format(tempC)}°C" else "—",
                        modifier = Modifier.weight(1f)
                    )
                    DsStatChip(
                        label = "Refresh",
                        value = hzText,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickActionLargeTile(
    icon: ImageVector,
    label: String,
    badgeCount: Int,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reduceAnimations && pressed) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "quick_action_scale"
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .clip(DsRadius.shapeLg)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = DsRadius.shapeLg,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = DsSpace.lg, horizontal = DsSpace.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DsSpace.sm)
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(DsRadius.shapeSm)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (badgeCount > 0) {
                    DsUpdateBadge(
                        count = badgeCount,
                        modifier = Modifier.testTag("quick_action_apps_badge")
                    )
                }
            }
            Text(
                text = label,
                style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun EditQuickAccessDialog(
    allCandidates: List<QuickAccessCandidate>,
    currentIds: List<String>,
    onSave: (List<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(currentIds) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Edit quick access (${selected.size}/6)", style = DsType.sectionTitle)
                Text(
                    text = "Choose up to 6 tiles for your home row",
                    style = DsType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
            ) {
                items(allCandidates, key = { it.id }) { item ->
                    val isChecked = item.id in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DsRadius.shapeSm)
                            .clickable {
                                if (isChecked) {
                                    if (selected.size > 1) selected.remove(item.id)
                                } else if (selected.size < 6) {
                                    selected.add(item.id)
                                }
                            }
                            .padding(horizontal = DsSpace.sm, vertical = DsSpace.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { want ->
                                if (want && !isChecked && selected.size < 6) {
                                    selected.add(item.id)
                                } else if (!want && isChecked && selected.size > 1) {
                                    selected.remove(item.id)
                                }
                            }
                        )
                        Spacer(Modifier.width(DsSpace.sm))
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(DsSpace.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.label, style = DsType.body.copy(fontWeight = FontWeight.Medium), maxLines = 1)
                            Text(
                                item.subtitle,
                                style = DsType.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(selected.toList()) }) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                TextButton(onClick = onReset) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

fun dashboardCategoryIcon(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.DEVICE -> Icons.Rounded.Smartphone
    ToolCategory.BATTERY_CHARGING -> Icons.Rounded.BatteryChargingFull
    ToolCategory.APPS -> Icons.Rounded.Apps
    ToolCategory.NETWORK_PRIVACY -> Icons.Rounded.Security
    ToolCategory.STORAGE_FILES -> Icons.Rounded.Folder
    ToolCategory.MEDIA_CAMERA -> Icons.Rounded.PhotoCamera
    ToolCategory.UTILITIES -> Icons.Rounded.Build
    ToolCategory.AUTOMATION -> Icons.Rounded.AutoAwesome
}

fun dashboardCategorySubtitle(category: ToolCategory): String = when (category) {
    ToolCategory.DEVICE -> "Health check, sensors, display & hardware tests"
    ToolCategory.BATTERY_CHARGING -> "Charger wattage tester, thermal log & battery stats"
    ToolCategory.APPS -> "App manager, APK backup, installer & screen time"
    ToolCategory.NETWORK_PRIVACY -> "Private DNS, ad-block VPN, Wi-Fi & app lock"
    ToolCategory.STORAGE_FILES -> "Junk cleaner, duplicates, analyzer & zip manager"
    ToolCategory.MEDIA_CAMERA -> "Camera specs, compressor, dB meter & cast"
    ToolCategory.UTILITIES -> "QR/OCR scanner, clipboard, torch & converters"
    ToolCategory.AUTOMATION -> "Ready-made smart rules & custom triggers"
}

fun shortCategoryLabel(category: ToolCategory): String = when (category) {
    ToolCategory.DEVICE -> "Device"
    ToolCategory.BATTERY_CHARGING -> "Battery"
    ToolCategory.APPS -> "Apps"
    ToolCategory.NETWORK_PRIVACY -> "Network"
    ToolCategory.STORAGE_FILES -> "Storage"
    ToolCategory.MEDIA_CAMERA -> "Media"
    ToolCategory.UTILITIES -> "Utilities"
    ToolCategory.AUTOMATION -> "Automation"
}

private fun openInstagramDeveloper(context: Context) {
    val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/_u/princemdaakif")).apply {
        setPackage("com.instagram.android")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val launched = runCatching { context.startActivity(appIntent); true }.getOrDefault(false)
    if (!launched) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://instagram.com/princemdaakif"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
