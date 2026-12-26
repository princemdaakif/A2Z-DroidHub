package com.example.feature.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.AppSymbols
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsType
import com.example.core.ui.rememberSpringPressInteraction
import com.example.data.local.UserSettings
import com.example.feature.root.RootManager
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.tools.ToolCategory
import kotlinx.coroutines.launch

private data class QuickAccessCandidate(
    val id: String,
    val label: String,
    val shortHint: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String
)

/**
 * Flagship Obsidian Home Dashboard for A2Z DroidHub:
 * 1) Compact header ("A2Z DroidHub" + tool count pill + Widgets & Settings) + plain-English pill search
 * 2) Sleek Live Phone Strip (My Phone + live Hz pill + 4-stat horizontal bar with thin progress bars)
 * 3) Quick Start 2x3 Favorites Grid with semantic category colors & 2-word action hints
 * 4) Clean Featured Modules (Price Tracker & Wallpaper Studio) without dead zero counters
 * 5) Full-width Pro Category List Rows (zero orphan grid cards) with plain-English explanations
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onOpenDeviceInfo: () -> Unit,
    onOpenApps: (updateAllNow: Boolean) -> Unit,
    onOpenTransfer: () -> Unit,
    onOpenClone: () -> Unit,
    onOpenAutomation: () -> Unit,
    onOpenWidgets: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCategory: (ToolCategory) -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onOpenRoute: (String) -> Unit,
    onOpenAllToolsTab: () -> Unit = {},
    inBottomNavShell: Boolean = false,
    showFirstRunRestore: Boolean = false,
    onRestoreBackupClick: () -> Unit = {},
    onDismissRestorePrompt: () -> Unit = {},
    selfUpdateCandidate: com.example.feature.selfupdate.SelfUpdateCandidate? = null,
    selfUpdateStage: com.example.feature.selfupdate.SelfUpdateStage = com.example.feature.selfupdate.SelfUpdateStage.IDLE,
    selfUpdateSnoozed: Boolean = false,
    onOpenSelfUpdate: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snap = state.snapshot
    val cached = state.cachedSummary
    val simpleMode = settings.simpleModeEnabled
    val reduceAnimations = settings.reduceAnimations
    var showEditQuickAccess by remember { mutableStateOf(false) }
    var infoSheetToolId by remember { mutableStateOf<String?>(null) }
    var homeAccessMode by rememberSaveable { mutableStateOf(AccessModeTab.ALL) }
    var explainerCollapsed by rememberSaveable { mutableStateOf(true) }
    var showCompareModesSheet by remember { mutableStateOf(false) }
    var isRecheckingRoot by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        viewModel.setDashboardActive(true)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setDashboardActive(true)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.setDashboardActive(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setDashboardActive(false)
        }
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ShizukuManager.refreshStatus(context) }
        }
        if (rootEnv.lastCheckedMs == 0L) {
            runCatching { RootManager.refreshRootStatus(context, forceNewShell = false) }
        }
    }

    val modeToolCounts = remember {
        AccessModeTab.entries.associateWith { tab ->
            when (tab.tier) {
                null -> ToolRegistry.allTools.size
                else -> ToolRegistry.allTools.count { it.tier == tab.tier }
            }
        }
    }

    val ramPct = if (state.isLoaded) (snap.ram.usedFraction * 100).toInt().coerceIn(0, 100) else (cached?.ramUsedPct ?: 0)
    val storagePct = if (state.isLoaded) (snap.storage.internalUsedFraction * 100).toInt().coerceIn(0, 100) else (cached?.storageUsedPct ?: 0)
    val tempC = if (state.isLoaded) snap.battery.temperatureC else (cached?.batteryTempC ?: 0f)
    val cpuPct = remember(state.isLoaded, snap.cpu.coreFrequenciesMhz) {
        if (!state.isLoaded) 0
        else {
            val active = snap.cpu.coreFrequenciesMhz.filter { it > 0 }
            if (active.isEmpty()) 0
            else {
                val maxMhz = maxOf(active.max(), 2_400)
                ((active.average() / maxMhz.toDouble()) * 100.0).toInt().coerceIn(5, 100)
            }
        }
    }
    val liveHz = if (state.liveRefreshInfo.currentHz > 0) state.liveRefreshInfo.currentHz else (cached?.refreshHz ?: 60)
    val maxHz = if (state.liveRefreshInfo.maxHz > 0) state.liveRefreshInfo.maxHz else (cached?.maxRefreshHz ?: liveHz)

    val allCandidates = remember {
        buildList {
            add(
                QuickAccessCandidate(
                    id = "transfer",
                    label = "Transfer",
                    shortHint = "Send files",
                    subtitle = "Quick Share & Phone Clone",
                    icon = Icons.Rounded.NearMe,
                    accent = ObsidianPalette.CatTransfer,
                    testTag = "quick_action_transfer"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "apps",
                    label = "App Store",
                    shortHint = "Open source",
                    subtitle = "Open-source catalog & updates",
                    icon = AppSymbols.Apps,
                    accent = ObsidianPalette.CatApps,
                    testTag = "quick_action_apps"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "video_downloader",
                    label = "Downloader",
                    shortHint = "Save videos",
                    subtitle = "Save videos, reels & audio",
                    icon = Icons.Rounded.Download,
                    accent = ObsidianPalette.CatMedia,
                    testTag = "quick_action_downloader"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "pc_link",
                    label = "PC Link",
                    shortHint = "Phone to PC",
                    subtitle = "Wi-Fi browser & FTP server",
                    icon = Icons.Rounded.Lan,
                    accent = ObsidianPalette.CatTransfer,
                    testTag = "quick_action_pc_link"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "private_dns",
                    label = "Private DNS",
                    shortHint = "Block ads",
                    subtitle = "Ad-blocking DNS switcher",
                    icon = Icons.Rounded.Dns,
                    accent = ObsidianPalette.CatNetwork,
                    testTag = "quick_action_dns"
                )
            )
            add(
                QuickAccessCandidate(
                    id = "phone_health",
                    label = "Health",
                    shortHint = "Phone check",
                    subtitle = "One-tap phone health check",
                    icon = Icons.Rounded.HealthAndSafety,
                    accent = ObsidianPalette.CatDevice,
                    testTag = "quick_action_health"
                )
            )
            val preAdded = setOf(
                "transfer", "apps", "transfer_hub", "apps_store",
                "video_downloader", "pc_link", "private_dns", "phone_health"
            )
            ToolRegistry.allTools.filterNot { it.id in preAdded }.forEach { tool ->
                add(
                    QuickAccessCandidate(
                        id = tool.id,
                        label = tool.name,
                        shortHint = tool.shortHint.ifBlank { shortCategoryLabel(tool.category) },
                        subtitle = tool.description,
                        icon = tool.icon,
                        accent = categoryAccentColor(tool.category),
                        testTag = "quick_action_${tool.id}"
                    )
                )
            }
        }
    }

    val activeQuickTiles = remember(settings.quickAccessIds, allCandidates) {
        val byId = allCandidates.associateBy { it.id }
        val resolved = settings.quickAccessIds.mapNotNull { raw ->
            byId[raw] ?: when (raw) {
                "transfer_hub" -> byId["transfer"]
                "apps_store" -> byId["apps"]
                else -> null
            }
        }
        if (resolved.isNotEmpty()) resolved.take(6)
        else UserSettings.DEFAULT_QUICK_ACCESS_IDS.mapNotNull { byId[it] }
    }

    val visibleCategories = remember(simpleMode, homeAccessMode) {
        val base = if (simpleMode) {
            listOf(
                ToolCategory.TRANSFER_SHARE,
                ToolCategory.APPS_PACKAGES,
                ToolCategory.NETWORK_PRIVACY,
                ToolCategory.DEVICE_HEALTH,
                ToolCategory.STORAGE_CLEANER,
                ToolCategory.UTILITIES
            )
        } else {
            ToolCategory.entries
        }
        when (val tier = homeAccessMode.tier) {
            null -> base
            else -> base.filter { cat -> ToolRegistry.toolsForCategory(cat).any { it.tier == tier } }
        }
    }

    val isSearching = state.searchQuery.isNotBlank()

    fun launchQuickTile(id: String) {
        when (id) {
            "transfer", "transfer_hub" -> onOpenTransfer()
            "apps", "apps_store" -> onOpenApps(false)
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
        containerColor = ObsidianPalette.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        val listModifier = Modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .padding(innerPadding)
            .statusBarsPadding()
            .let { mod -> if (inBottomNavShell) mod else mod.windowInsetsPadding(WindowInsets.navigationBars) }
            .testTag("dashboard_list")

        LazyColumn(
            modifier = listModifier,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = if (inBottomNavShell) 20.dp else 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1) Compact Header + Sleek Plain-English Search Bar
            item(key = "home_header_and_search") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "A2Z DroidHub",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 21.sp,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = ObsidianPalette.TextPrimary
                            )
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border)
                            ) {
                                Text(
                                    text = "${ToolRegistry.allTools.size} tools",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp
                                    ),
                                    color = ObsidianPalette.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = onOpenWidgets,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_widgets_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Widgets,
                                    contentDescription = "Home screen widgets",
                                    tint = ObsidianPalette.TextSecondary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_settings_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Settings",
                                    tint = ObsidianPalette.TextPrimary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    ToolsDirectorySearchBar(
                        query = state.searchQuery,
                        onQueryChange = viewModel::onSearchQueryChange,
                        placeholder = "Search any tool, e.g. 'block ads', 'clean junk', 'clone phone'...",
                        modifier = Modifier.testTag("dashboard_search_field")
                    )
                }
            }

            if (isSearching) {
                // Global Search Results
                val totalMatches = state.matchedTools.size + state.matchedApps.size + state.matchedSettings.size
                if (totalMatches == 0) {
                    item(key = "home_search_empty") {
                        CleanEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "No matching tools",
                            subtitle = "Try 'block ads', 'clean junk', 'clone phone', 'battery', or 'wallpaper'."
                        )
                    }
                } else {
                    if (state.matchedTools.isNotEmpty()) {
                        item(key = "home_search_tools_group") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Tools (${state.matchedTools.size})",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                GroupedToolListCard(
                                    tools = state.matchedTools,
                                    favoriteIds = state.favoriteToolIds,
                                    onOpenTool = { tool ->
                                        viewModel.recordToolOpened(tool.id)
                                        onOpenTool(tool)
                                    },
                                    onToggleFavorite = viewModel::toggleFavoriteTool,
                                    onLongPressTool = { tool -> infoSheetToolId = tool.id },
                                    rowTagPrefix = "search_tool"
                                )
                            }
                        }
                    }

                    if (state.matchedApps.isNotEmpty()) {
                        item(key = "home_search_apps_hdr") {
                            Text(
                                text = "App Store (${state.matchedApps.size})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianPalette.TextSecondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(state.matchedApps.take(5), key = { "search_app_${it.entity.id}" }) { app ->
                            SearchSimpleRow(
                                title = app.entity.name,
                                subtitle = app.entity.description,
                                icon = AppSymbols.Apps,
                                accent = ObsidianPalette.CatApps,
                                onClick = { onOpenApps(false) }
                            )
                        }
                    }

                    if (state.matchedSettings.isNotEmpty()) {
                        item(key = "home_search_settings_hdr") {
                            Text(
                                text = "Settings (${state.matchedSettings.size})",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianPalette.TextSecondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(state.matchedSettings, key = { "search_setting_${it.id}" }) { item ->
                            SearchSimpleRow(
                                title = item.title,
                                subtitle = item.subtitle,
                                icon = Icons.Rounded.Settings,
                                accent = ObsidianPalette.CatUtilities,
                                onClick = { onOpenRoute(item.route) }
                            )
                        }
                    }
                }
            } else {
                // Animated Self-Update Alert Banner (visible when an update is available, including when snoozed)
                item(key = "home_self_update_banner") {
                    AnimatedVisibility(
                        visible = selfUpdateCandidate != null,
                        enter = if (reduceAnimations) fadeIn(tween(0)) else fadeIn(tween(220)) + expandVertically(),
                        exit = if (reduceAnimations) fadeOut(tween(0)) else fadeOut(tween(180)) + shrinkVertically()
                    ) {
                        val available = selfUpdateCandidate
                        if (available != null) {
                            com.example.feature.selfupdate.DashboardUpdateBanner(
                                candidate = available,
                                stage = selfUpdateStage,
                                isSnoozed = selfUpdateSnoozed,
                                reduceAnimations = reduceAnimations,
                                onClick = onOpenSelfUpdate,
                                modifier = Modifier.testTag("dashboard_self_update_card")
                            )
                        }
                    }
                }

                // First-Run Backup Restore Prompt (dismissible)
                if (showFirstRunRestore) {
                    item(key = "home_first_run_restore") {
                        CompactBannerCard(
                            icon = Icons.Rounded.Restore,
                            accent = ObsidianPalette.CatDevice,
                            title = "Restoring from a previous install?",
                            subtitle = "Import your saved A2Z DroidHub backup JSON in one tap.",
                            actionLabel = "Restore",
                            onAction = onRestoreBackupClick,
                            onDismiss = onDismissRestorePrompt,
                            modifier = Modifier.testTag("dashboard_restore_backup_card")
                        )
                    }
                }

                // 2) Sleek Compact Live Phone Strip
                item(key = "home_live_phone_strip") {
                    CompactLivePhoneStrip(
                        ramPct = ramPct,
                        storagePct = storagePct,
                        cpuPct = cpuPct,
                        tempC = tempC,
                        currentHz = liveHz,
                        maxHz = maxHz,
                        updatesCount = state.updatesCount,
                        reduceAnimations = reduceAnimations,
                        onOpenDeviceInfo = onOpenDeviceInfo,
                        onOpenAppsUpdates = { onOpenApps(true) }
                    )
                }

                // 3) Quick Start / Pinned Favorites (2x3 semantic color tiles + 2-word hints)
                item(key = "home_quick_start") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Quick Start",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                ),
                                color = ObsidianPalette.TextPrimary
                            )
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { showEditQuickAccess = true }
                                    .testTag("dashboard_edit_quick_access_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit Quick Start",
                                        tint = ObsidianPalette.TextSecondary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Edit",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.TextSecondary
                                    )
                                }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_access_row")
                        ) {
                            activeQuickTiles.chunked(3).forEach { rowTiles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    rowTiles.forEach { tile ->
                                        val badge = if (tile.id == "apps") state.updatesCount else 0
                                        QuickStartSemanticTile(
                                            tile = tile,
                                            badgeCount = badge,
                                            reduceAnimations = reduceAnimations,
                                            onClick = { launchQuickTile(tile.id) },
                                            onLongClick = { showEditQuickAccess = true },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag(tile.testTag)
                                        )
                                    }
                                    repeat(3 - rowTiles.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        // Compact Recent Chips Strip (when history exists)
                        AnimatedVisibility(visible = settings.saveRecentHistory && !simpleMode && state.recentTools.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp)
                            ) {
                                Text(
                                    text = "Recent",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextMuted
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("recent_tools_row")
                                ) {
                                    items(state.recentTools, key = { "recent_${it.id}" }) { tool ->
                                        val accent = categoryAccentColor(tool.category)
                                        val isFav = tool.id in state.favoriteToolIds
                                        AssistChip(
                                            onClick = {
                                                viewModel.recordToolOpened(tool.id)
                                                onOpenTool(tool)
                                            },
                                            label = {
                                                Text(
                                                    text = tool.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ObsidianPalette.TextPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (isFav) Icons.Rounded.Star else tool.icon,
                                                    contentDescription = null,
                                                    tint = if (isFav) ObsidianPalette.StarGold else accent,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            },
                                            shape = CircleShape,
                                            colors = AssistChipDefaults.assistChipColors(
                                                containerColor = ObsidianPalette.Surface
                                            ),
                                            border = BorderStroke(1.dp, ObsidianPalette.Border)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3b) Clean 1-Tap Quick Utilities (Ping/Ports, QR Maker, Device Report)
                item(key = "home_quick_utilities_strip") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_quick_utilities_strip"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickItems = listOf(
                            Triple("Network Diag", Icons.Rounded.NetworkCheck, "tool/network_speed" to ObsidianPalette.CatTransfer),
                            Triple("QR Maker", Icons.Rounded.QrCode2, "tool/wifi_qr" to ObsidianPalette.CatDevice),
                            Triple("Device Report", Icons.Rounded.Description, "device_info" to ObsidianPalette.CatBattery)
                        )
                        quickItems.forEach { (label, icon, routeAndColor) ->
                            val (route, accent) = routeAndColor
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (route == "device_info") {
                                            onOpenDeviceInfo()
                                        } else {
                                            val toolId = route.removePrefix("tool/")
                                            viewModel.recordToolOpened(toolId)
                                            onOpenRoute(route)
                                        }
                                    }
                                    .testTag("home_quick_${label.lowercase().replace(" ", "_")}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 4) Cleaner Featured Modules (Price Tracker & Wallpaper Studio — zero dead "0" boxes)
                item(key = "home_featured_modules") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FeaturedModuleBanner(
                            icon = Icons.Rounded.ShoppingBag,
                            accent = ObsidianPalette.CatBattery,
                            title = "Price Tracker",
                            badgeText = if (state.priceTrackerSummary.droppedCount > 0) {
                                "${state.priceTrackerSummary.droppedCount} drop${if (state.priceTrackerSummary.droppedCount > 1) "s" else ""}"
                            } else {
                                null
                            },
                            subtitle = when {
                                !state.priceTrackerSummary.topDropTitle.isNullOrBlank() ->
                                    "${state.priceTrackerSummary.topDropTitle} • -${state.priceTrackerSummary.topDropPct}%"
                                state.priceTrackerSummary.trackedCount > 0 ->
                                    "Tracking ${state.priceTrackerSummary.trackedCount} product${if (state.priceTrackerSummary.trackedCount > 1) "s" else ""} across Indian stores"
                                else ->
                                    "Track price drops on Amazon, Flipkart & Myntra"
                            },
                            buttonLabel = "Open",
                            reduceAnimations = reduceAnimations,
                            onClick = {
                                viewModel.recordToolOpened("price_tracker")
                                onOpenRoute("tool/price_tracker")
                            },
                            modifier = Modifier.testTag("dashboard_price_tracker_card")
                        )

                        FeaturedModuleBanner(
                            icon = Icons.Rounded.Wallpaper,
                            accent = ObsidianPalette.CatCustomize,
                            title = "Wallpaper Studio",
                            badgeText = if (state.wallpapersSummary.dailyNewCount > 0) {
                                "${state.wallpapersSummary.dailyNewCount} new"
                            } else {
                                "4K · AMOLED"
                            },
                            subtitle = if (state.wallpapersSummary.cachedCount > 0) {
                                "Daily 4K & AMOLED wallpapers • ${state.wallpapersSummary.cachedCount} ready"
                            } else {
                                "Daily 4K & AMOLED wallpapers curated for your screen"
                            },
                            buttonLabel = "Explore",
                            reduceAnimations = reduceAnimations,
                            onClick = {
                                viewModel.recordToolOpened("wallpapers_hub")
                                onOpenRoute("tool/wallpapers_hub")
                            },
                            modifier = Modifier.testTag("dashboard_wallpapers_card")
                        )
                    }
                }

                // 5) Browse by Category — Pro Access-Tier Switcher + Dynamic Mode Explainer + Elevated Grouped List
                item(key = "home_categories_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val displayedToolCount = modeToolCounts[homeAccessMode] ?: ToolRegistry.allTools.size
                                Text(
                                    text = if (simpleMode) "Essential Categories" else "Browse by Category",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.5.sp
                                    ),
                                    color = ObsidianPalette.CatTitle
                                )
                                Text(
                                    text = "${visibleCategories.size} categories • $displayedToolCount ${if (homeAccessMode == AccessModeTab.ALL) "tools" else "${homeAccessMode.title.lowercase()} tools"}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                                    color = ObsidianPalette.CatDescription
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ModesGuideHelpButton(
                                    onClick = { showCompareModesSheet = true }
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = ObsidianPalette.CatTransfer.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, ObsidianPalette.CatTransfer.copy(alpha = 0.3f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable(onClick = onOpenAllToolsTab)
                                        .testTag("dashboard_see_all_tools_btn")
                                ) {
                                    Text(
                                        text = "See all",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = ObsidianPalette.CatTransfer,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        ProAccessTierSwitcher(
                            selectedMode = homeAccessMode,
                            modeCounts = modeToolCounts,
                            shizukuStatus = shizukuStatus,
                            rootEnv = rootEnv,
                            onSelectMode = { homeAccessMode = it },
                            modifier = Modifier.testTag("home_access_filter_row")
                        )

                        DynamicModeExplainerCard(
                            selectedMode = homeAccessMode,
                            shizukuStatus = shizukuStatus,
                            rootEnv = rootEnv,
                            isCheckingRoot = isRecheckingRoot,
                            collapsed = explainerCollapsed,
                            reduceAnimations = reduceAnimations,
                            onToggleCollapsed = { explainerCollapsed = !explainerCollapsed },
                            onSelectMode = { homeAccessMode = it },
                            onOpenCompareSheet = { showCompareModesSheet = true },
                            onSetupShizuku = { onOpenRoute("tool/pro_tutorials") },
                            onGrantShizuku = { ShizukuManager.requestPermission() },
                            onRecheckShizuku = { ShizukuManager.refreshStatus(context) },
                            onRecheckRoot = {
                                if (!isRecheckingRoot) {
                                    scope.launch {
                                        isRecheckingRoot = true
                                        try {
                                            RootManager.refreshRootStatus(context, forceNewShell = true)
                                        } finally {
                                            isRecheckingRoot = false
                                        }
                                    }
                                }
                            },
                            onOpenRootManager = { RootManager.openRootManagerOrLsposed(context) }
                        )
                    }
                }

                item(key = "home_categories_grouped_card") {
                    ObsidianGroupedSectionCard(modifier = Modifier.testTag("home_categories_group")) {
                        visibleCategories.forEachIndexed { index, cat ->
                            val count = remember(cat, homeAccessMode) {
                                val list = ToolRegistry.toolsForCategory(cat)
                                val tier = homeAccessMode.tier
                                if (tier == null) list.size else list.count { it.tier == tier }
                            }
                            val sharedMod = sharedBoundsModifier(
                                key = "category_box_${cat.name}",
                                reduceAnimations = reduceAnimations,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                            GroupedCategoryRow(
                                category = cat,
                                toolCount = count,
                                badgeCount = if (cat == ToolCategory.APPS_PACKAGES) state.updatesCount else 0,
                                showMixedModeHint = homeAccessMode == AccessModeTab.ALL,
                                onClick = { onOpenCategory(cat) },
                                modifier = sharedMod.testTag("category_tile_${cat.name.lowercase()}")
                            )
                            if (index < visibleCategories.lastIndex) {
                                ObsidianInsetDivider(startInset = 76.dp, endInset = 16.dp)
                            }
                        }
                    }
                }

                // 6) Clean Developer Footer
                item(key = "dashboard_dev_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Developed by Mohammed Aakif",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianPalette.TextMuted,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "@princemdaakif",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianPalette.CatTransfer,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { openInstagramDeveloper(context) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("dashboard_developer_handle")
                        )
                    }
                }
            }
        }
    }

    val infoSheetTool = remember(infoSheetToolId) { infoSheetToolId?.let { ToolRegistry.findById(it) } }
    if (infoSheetTool != null) {
        val normalizedPinId = when (infoSheetTool.id) {
            "transfer_hub" -> "transfer"
            "apps_store" -> "apps"
            else -> infoSheetTool.id
        }
        val isPinned = infoSheetTool.id in settings.quickAccessIds || normalizedPinId in settings.quickAccessIds
        ToolQuickInfoSheet(
            tool = infoSheetTool,
            isFavorite = infoSheetTool.id in state.favoriteToolIds,
            isPinnedToHome = isPinned,
            onDismiss = { infoSheetToolId = null },
            onOpenTool = {
                viewModel.recordToolOpened(infoSheetTool.id)
                onOpenTool(infoSheetTool)
            },
            onTogglePinToHome = { viewModel.togglePinToHomeFavorites(infoSheetTool.id) },
            onToggleFavorite = { viewModel.toggleFavoriteTool(infoSheetTool.id) }
        )
    }

    if (showCompareModesSheet) {
        CompareModesBottomSheet(
            shizukuStatus = shizukuStatus,
            rootEnv = rootEnv,
            onDismiss = { showCompareModesSheet = false },
            onOpenShizukuGuide = { onOpenRoute("tool/pro_tutorials") }
        )
    }

    if (showEditQuickAccess) {
        EditQuickStartDialog(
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

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun sharedBoundsModifier(
    key: String,
    reduceAnimations: Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?
): Modifier {
    if (reduceAnimations || sharedTransitionScope == null || animatedVisibilityScope == null) {
        return Modifier
    }
    return with(sharedTransitionScope) {
        Modifier.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope
        )
    }
}

/**
 * Sleek Compact Live Phone Strip:
 * Top row: My Phone + live 120Hz pill + optional Updates pill + Details >
 * Bottom row: Tight 4-stat horizontal bar (RAM | Storage | CPU | Temp) with thin color-coded mini progress bars.
 */
@Composable
private fun CompactLivePhoneStrip(
    ramPct: Int,
    storagePct: Int,
    cpuPct: Int,
    tempC: Float,
    currentHz: Int,
    maxHz: Int,
    updatesCount: Int,
    reduceAnimations: Boolean,
    onOpenDeviceInfo: () -> Unit,
    onOpenAppsUpdates: () -> Unit
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val safeTemp = if (tempC > 0f) tempC else 29.5f
    val hzLabel = "${if (currentHz > 0) currentHz else maxOf(maxHz, 60)}Hz"
    val tempFraction = ((safeTemp - 20f) / 30f).coerceIn(0.12f, 1f)
    val tempColor = when {
        safeTemp >= 42f -> ObsidianPalette.CatMedia
        safeTemp >= 37f -> ObsidianPalette.CatStorage
        else -> ObsidianPalette.CatBattery
    }

    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onOpenDeviceInfo
            )
            .testTag("hero_device_status_card"),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // Top bar: My Phone + 120Hz pill + Details >
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProCategoryIconBadge(
                        icon = Icons.Rounded.Devices,
                        accent = ObsidianPalette.CatDevice,
                        containerSize = 28.dp,
                        iconSize = 15.dp,
                        cornerRadius = 8.dp
                    )
                    Text(
                        text = "My Phone",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        ),
                        color = ObsidianPalette.TextPrimary
                    )
                    ProToolBadgePill(
                        text = hzLabel,
                        accent = ObsidianPalette.CatTransfer
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (updatesCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = ObsidianPalette.CatApps.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, ObsidianPalette.CatApps.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenAppsUpdates)
                                .testTag("dashboard_updates_banner")
                        ) {
                            Text(
                                text = "$updatesCount updates",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp
                                ),
                                color = ObsidianPalette.CatApps,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Details",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = ObsidianPalette.CatTransfer
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = "Open Device Details",
                            tint = ObsidianPalette.CatTransfer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Tight 4-stat horizontal bar: RAM | Storage | CPU | Temp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiveMiniStatCell(
                    label = "RAM",
                    value = "$ramPct%",
                    progress = ramPct / 100f,
                    color = ObsidianPalette.CatApps,
                    modifier = Modifier.weight(1f)
                )
                LiveMiniStatCell(
                    label = "Storage",
                    value = "$storagePct%",
                    progress = storagePct / 100f,
                    color = ObsidianPalette.CatStorage,
                    modifier = Modifier.weight(1f)
                )
                LiveMiniStatCell(
                    label = "CPU",
                    value = "$cpuPct%",
                    progress = cpuPct / 100f,
                    color = ObsidianPalette.CatPro,
                    modifier = Modifier.weight(1f)
                )
                LiveMiniStatCell(
                    label = "Temp",
                    value = "${"%.1f".format(safeTemp)}°C",
                    progress = tempFraction,
                    color = tempColor,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun LiveMiniStatCell(
    label: String,
    value: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = ObsidianPalette.SubCard,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ObsidianPalette.TextMuted,
                maxLines = 1
            )
            Text(
                text = value,
                style = DsType.mono.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            LinearProgressIndicator(
                progress = { progress.coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape),
                color = color,
                trackColor = ObsidianPalette.ProgressTrack
            )
        }
    }
}

/**
 * Compact 2x3 Quick Start tile using semantic category accent color + 2-word action hint.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickStartSemanticTile(
    tile: QuickAccessCandidate,
    badgeCount: Int,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.95f
    )
    val shape = RoundedCornerShape(15.dp)

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProCategoryIconBadge(
                    icon = tile.icon,
                    accent = tile.accent,
                    containerSize = 40.dp,
                    iconSize = 20.dp,
                    cornerRadius = 12.dp
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = tile.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = tile.shortHint,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (badgeCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = tile.accent,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ObsidianPalette.Background,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

/**
 * Clean compact featured module banner (Price Tracker & Wallpaper Studio) without dead zero counters.
 */
@Composable
private fun FeaturedModuleBanner(
    icon: ImageVector,
    accent: Color,
    title: String,
    badgeText: String?,
    subtitle: String,
    buttonLabel: String,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(16.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accent.copy(alpha = 0.08f),
                            Color.Transparent
                        )
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProCategoryIconBadge(
                    icon = icon,
                    accent = accent,
                    containerSize = 42.dp,
                    iconSize = 20.dp,
                    cornerRadius = 12.dp
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            ),
                            color = ObsidianPalette.TextPrimary,
                            maxLines = 1
                        )
                        if (!badgeText.isNullOrBlank()) {
                            ProToolBadgePill(text = badgeText, accent = accent)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.32f))
                ) {
                    Text(
                        text = buttonLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        ),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactBannerCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(15.dp),
        color = accent.copy(alpha = 0.11f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.32f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProCategoryIconBadge(
                icon = icon,
                accent = accent,
                containerSize = 36.dp,
                iconSize = 18.dp,
                cornerRadius = 10.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.Background,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                )
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("banner_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchSimpleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = icon,
                accent = accent,
                containerSize = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = ObsidianPalette.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun EditQuickStartDialog(
    allCandidates: List<QuickAccessCandidate>,
    currentIds: List<String>,
    onSave: (List<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(currentIds) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianPalette.SurfaceElevated,
        title = {
            Column {
                Text(
                    text = "Edit Quick Start (${selected.size}/6)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = "Pin up to 6 favorite tools to your Home grid",
                    style = MaterialTheme.typography.bodySmall,
                    color = ObsidianPalette.TextSecondary
                )
            }
        },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(allCandidates, key = { it.id }) { item ->
                    val isChecked = item.id in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                if (isChecked) {
                                    if (selected.size > 1) selected.remove(item.id)
                                } else if (selected.size < 6) {
                                    selected.add(item.id)
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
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
                        Spacer(Modifier.width(6.dp))
                        ProCategoryIconBadge(
                            icon = item.icon,
                            accent = item.accent,
                            containerSize = 32.dp,
                            iconSize = 16.dp,
                            cornerRadius = 9.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(selected.toList()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ObsidianPalette.CatTransfer,
                    contentColor = ObsidianPalette.Background
                )
            ) {
                Text("Save", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onReset) { Text("Reset", color = ObsidianPalette.TextSecondary) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = ObsidianPalette.TextSecondary) }
            }
        }
    )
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
