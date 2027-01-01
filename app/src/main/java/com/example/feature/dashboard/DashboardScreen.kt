package com.example.feature.dashboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Computer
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
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SportsEsports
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

// QuickAccessCandidate now lives in HomeQuickToolsCatalog.kt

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
    isTabActive: Boolean = true,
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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberSaveable(saver = androidx.compose.foundation.lazy.LazyListState.Saver) {
        androidx.compose.foundation.lazy.LazyListState()
    }
    val snap = state.snapshot
    val cached = state.cachedSummary
    val simpleMode = settings.simpleModeEnabled
    val reduceAnimations = settings.reduceAnimations
    var showEditQuickAccess by remember { mutableStateOf(false) }
    var infoSheetToolId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner, isTabActive) {
        viewModel.setDashboardActive(
            isTabActive && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        )
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.setDashboardActive(isTabActive)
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

    val ramPct = if (state.isLoaded) (snap.ram.usedFraction * 100).toInt().coerceIn(0, 100) else (cached?.ramUsedPct ?: 0)
    val storagePct = if (state.isLoaded) (snap.storage.internalUsedFraction * 100).toInt().coerceIn(0, 100) else (cached?.storageUsedPct ?: 0)
    val tempC = if (state.isLoaded) snap.battery.temperatureC else (cached?.batteryTempC ?: 0f)
    val cpuPct = if (state.isLoaded) {
        (snap.cpu.cpuLoadPercent ?: cached?.cpuUsedPct ?: 0).coerceIn(0, 100)
    } else {
        cached?.cpuUsedPct ?: 0
    }
    val liveHz = if (state.liveRefreshInfo.currentHz > 0) state.liveRefreshInfo.currentHz else (cached?.refreshHz ?: 60)
    val maxHz = if (state.liveRefreshInfo.maxHz > 0) state.liveRefreshInfo.maxHz else (cached?.maxRefreshHz ?: liveHz)

    val palette = com.example.ui.theme.LocalDroidHubColors.current
    val allCandidates = remember(palette) {
        HomeQuickToolsCatalog.buildCandidates(ToolRegistry.allTools) { cat ->
            when (cat) {
                ToolCategory.TRANSFER_SHARE -> palette.catTransfer
                ToolCategory.APPS_PACKAGES -> palette.catApps
                ToolCategory.NETWORK_PRIVACY -> palette.catNetwork
                ToolCategory.DEVICE_HEALTH -> palette.catDevice
                ToolCategory.BATTERY_POWER -> palette.catBattery
                ToolCategory.STORAGE_CLEANER -> palette.catStorage
                ToolCategory.MEDIA_DOWNLOADER -> palette.catMedia
                ToolCategory.AUTOMATION_GAMING -> palette.catGaming
                ToolCategory.PRO_SHIZUKU -> palette.catPro
                ToolCategory.ROOT_SUPERUSER -> palette.catRoot
                ToolCategory.CUSTOMIZE -> palette.catCustomize
                ToolCategory.UTILITIES -> palette.catUtilities
            }
        }
    }

    val activeQuickTiles = remember(settings.quickAccessIds, allCandidates) {
        HomeQuickToolsCatalog.resolveActiveUsefulTools(settings.quickAccessIds, allCandidates)
    }
    val chunkedQuickTiles = remember(activeQuickTiles) {
        activeQuickTiles.chunked(3)
    }

    val isSearching = state.searchQuery.isNotBlank()

    fun launchQuickTile(id: String) {
        runCatching {
            when (id) {
                "transfer", "transfer_hub" -> onOpenTransfer()
                "apps", "apps_store" -> onOpenApps(false)
                "automation_hub" -> onOpenAutomation()
                "device_info" -> onOpenDeviceInfo()
                else -> {
                    ToolRegistry.findById(id)?.let { entry ->
                        viewModel.recordToolOpened(entry.id)
                        onOpenTool(entry)
                    } ?: onOpenAllToolsTab()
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
            .let { mod ->
                if (inBottomNavShell) mod
                else mod.navigationBarsPadding().imePadding()
            }
            .testTag("dashboard_list")

        LazyColumn(
            state = listState,
            modifier = listModifier,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = if (inBottomNavShell) 20.dp else 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1) Header ("A2Z DroidHub" + existing widgets & settings icons) + Pill Search Bar
            item(key = "home_header_and_search") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "A2Z DroidHub",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                        letterSpacing = (-0.5).sp
                                    ),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    onClick = onOpenAllToolsTab,
                                    shape = CircleShape,
                                    color = Color(0xFF10B981).copy(alpha = 0.14f),
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(
                                        text = "${ToolRegistry.allTools.size}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = Color(0xFF10B981),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border)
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
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = ObsidianPalette.Surface,
                                border = BorderStroke(1.dp, ObsidianPalette.Border)
                            ) {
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
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    ToolsDirectorySearchBar(
                        query = state.searchQuery,
                        onQueryChange = viewModel::onSearchQueryChange,
                        placeholder = "Search ${ToolRegistry.allTools.size} tools",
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
                        enter = if (reduceAnimations) fadeIn(tween(0)) else fadeIn(tween(160)) + expandVertically(tween(180)),
                        exit = if (reduceAnimations) fadeOut(tween(0)) else fadeOut(tween(140)) + shrinkVertically(tween(160))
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

                // 2) Flagship Cobalt-Emerald Gradient Phone Hero Card
                item(key = "home_live_phone_strip") {
                    RedesignedPhoneHeroCard(
                        ramPct = ramPct,
                        storagePct = storagePct,
                        cpuPct = cpuPct,
                        tempC = tempC,
                        currentHz = liveHz,
                        updatesCount = state.updatesCount,
                        reduceAnimations = reduceAnimations,
                        onOpenDeviceInfo = onOpenDeviceInfo,
                        onOpenAppsUpdates = { onOpenApps(true) }
                    )
                }

                // 3) Useful tools — strictly shows only user-added tools, or a big editable card when empty
                item(key = "home_quick_start") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        UsefulToolsSectionHeader(
                            count = activeQuickTiles.size,
                            maxCount = HomeQuickToolsCatalog.MAX_USEFUL_TOOLS,
                            onEditClick = { showEditQuickAccess = true }
                        )

                        if (activeQuickTiles.isEmpty()) {
                            EmptyUsefulToolsCard(
                                reduceAnimations = reduceAnimations,
                                onAddClick = { showEditQuickAccess = true },
                                modifier = Modifier.testTag("quick_access_empty_card")
                            )
                        } else {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(11.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quick_access_row")
                            ) {
                                chunkedQuickTiles.forEach { rowTiles ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(11.dp)
                                    ) {
                                        rowTiles.forEach { tile ->
                                            val liveBadge: String? = when (tile.id) {
                                                "price_tracker" -> state.priceTrackerSummary.droppedCount
                                                    .takeIf { it > 0 }?.let { if (it > 9) "9+" else "$it↓" }
                                                "wallpapers_hub" -> state.wallpapersSummary.dailyNewCount
                                                    .takeIf { it > 0 }?.let { "NEW" }
                                                "apps" -> state.updatesCount
                                                    .takeIf { it > 0 }?.let { if (it > 9) "9+" else "$it" }
                                                else -> null
                                            }
                                            UsefulToolBentoTile(
                                                tile = tile,
                                                liveBadgeText = liveBadge,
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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

                // 4) Clean single card to open All tools tab (no un-added flagship banners on Home)
                item(key = "home_all_tools_shortcut") {
                    val (interactionSource, scale) = rememberSpringPressInteraction(
                        reduceAnimations = reduceAnimations,
                        pressedScale = 0.985f
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .scale(scale)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = androidx.compose.material3.ripple(),
                                role = Role.Button,
                                onClick = { runCatching { onOpenAllToolsTab() } }
                            )
                            .testTag("dashboard_see_all_tools_btn"),
                        shape = RoundedCornerShape(20.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border),
                        tonalElevation = 0.dp,
                        shadowElevation = 0.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            HomeFlagshipIconBadge(
                                icon = AppSymbols.Apps,
                                accent = Color(0xFF38BDF8),
                                accentSecondary = Color(0xFF10B981),
                                containerSize = 46.dp,
                                iconSize = 22.dp,
                                cornerRadius = 14.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Explore all ${ToolRegistry.allTools.size} tools",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.5.sp
                                    ),
                                    color = ObsidianPalette.TextPrimary
                                )
                                Text(
                                    text = "Transfer, PC tools, Shizuku, root & everyday utilities",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.2.sp),
                                    color = ObsidianPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Open all tools",
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // 8) Footer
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
                            color = ObsidianPalette.NavSelected,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .clickable { openInstagramDeveloper(context) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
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

    if (showEditQuickAccess) {
        EditTopUsefulToolsSheet(
            allCandidates = allCandidates,
            currentIds = activeQuickTiles.map { it.id },
            onSave = { newIds ->
                viewModel.setQuickAccessIds(newIds)
                showEditQuickAccess = false
            },
            onReset = {
                viewModel.setQuickAccessIds(emptyList())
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
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = icon,
                accent = accent,
                containerSize = 40.dp,
                iconSize = 20.dp,
                cornerRadius = 14.dp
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
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .clickable(onClick = onAction)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
            if (onDismiss != null) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("banner_dismiss_btn")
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
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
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
