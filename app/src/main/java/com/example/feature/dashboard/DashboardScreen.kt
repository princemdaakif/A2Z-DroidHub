package com.example.feature.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.AppSymbols
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsColors
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsToolListRow
import com.example.core.ui.DsType
import com.example.core.ui.DsUpdateBadge
import com.example.core.ui.rememberSpringPressInteraction
import com.example.data.local.UserSettings
import com.example.feature.tools.ToolCategory
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Play Store / Material 3 Midnight Palette Tokens
// ---------------------------------------------------------------------------
private object DashPalette {
    val Background = Color(0xFF0D0E11)
    val CardSurface = Color(0xFF171922)
    val CardSurfaceElevated = Color(0xFF1A1C26)
    val SubCardSurface = Color(0xFF12141C)
    val SearchBarSurface = Color(0xFF1C1F2B)
    val CardBorder = Color.White.copy(alpha = 0.06f)
    val SubCardBorder = Color.White.copy(alpha = 0.05f)
    val TextPrimary = Color(0xFFE3E3E3)
    val TextSecondary = Color(0xFFC4C7C5)
    val AccentBlue = Color(0xFFA8C7FA)
    val AccentIndigo = Color(0xFF818CF8)
    val AccentViolet = Color(0xFFA78BFA)
    val AccentCyan = Color(0xFF7DD3FC)
    val AccentEmerald = Color(0xFF6EE7B7)
    val CapsuleButtonBg = Color(0xFF282C3E)
    val CapsuleButtonActiveBg = Color(0xFF333952)
    val ProgressTrack = Color(0xFF262938)
}

private data class QuickAccessCandidate(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val testTag: String
)

/**
 * Refactored A2Z DroidHub Dashboard — Material 3 & Google Play Store Design Language:
 * 1) Editorial header ("A2Z DroidHub" + "Control Center • 91 tools ready") & 28.dp pill search bar
 *    with search, app store, and voice/search action icons.
 * 2) Symmetric "My phone" Telemetry Grid (NO circular battery gauge):
 *    - Row 1, Col 1: RAM (icon, label "RAM", "77%" text, sleek horizontal progress bar)
 *    - Row 1, Col 2: Storage (icon, label "Storage", "93%" text, sleek horizontal progress bar)
 *    - Row 2, Col 1: CPU (micro-chip icon, label "CPU", "35%" utilization text, no progress bar)
 *    - Row 2, Col 2: System Temp (thermometer icon, label "System Temp", "29.5°C • 85°F")
 *    - Row 2, Col 3 / inline strip: Display (refresh icon, label "Display", "60/60Hz")
 * 3) 3-Column Favorites Grid with glassmorphic indigo/violet rounded-square icon containers & M3 pill "Edit" button.
 * 4) Simplified Feature Cards (Price Tracker & Wallpaper Studio with dark gradient backdrop and inline metadata chips).
 * 5) 2-Column Categories Grid (16.dp radius, 0.06f alpha border, purple-to-blue gradient icon boxes, top-right count badge).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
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
    onOpenRoute: (String) -> Unit = {},
    showFirstRunRestore: Boolean = false,
    onRestoreBackupClick: () -> Unit = {},
    onDismissRestorePrompt: () -> Unit = {},
    selfUpdateCandidate: com.example.feature.selfupdate.SelfUpdateCandidate? = null,
    selfUpdateStage: com.example.feature.selfupdate.SelfUpdateStage = com.example.feature.selfupdate.SelfUpdateStage.IDLE,
    onOpenSelfUpdate: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showEditQuickAccess by remember { mutableStateOf(false) }

    val reduceAnimations = settings.reduceAnimations
    val simpleMode = settings.simpleModeEnabled

    val ramPct = if (state.isLoaded) {
        (state.snapshot.ram.usedFraction * 100f).roundToInt().coerceIn(0, 100)
    } else {
        state.cachedSummary?.ramUsedPct ?: 77
    }
    val storagePct = if (state.isLoaded) {
        (state.snapshot.storage.internalUsedFraction * 100f).roundToInt().coerceIn(0, 100)
    } else {
        state.cachedSummary?.storageUsedPct ?: 93
    }
    val cpuPct = remember(state.isLoaded, state.snapshot.cpu.coreFrequenciesMhz, ramPct) {
        if (state.isLoaded) {
            val activeFreqs = state.snapshot.cpu.coreFrequenciesMhz.filter { it > 0L }
            if (activeFreqs.isNotEmpty()) {
                val avgMhz = activeFreqs.average()
                ((avgMhz / 2800.0) * 100.0).roundToInt().coerceIn(12, 96)
            } else {
                (ramPct * 0.45f).roundToInt().coerceIn(18, 65)
            }
        } else {
            35
        }
    }
    val tempC = if (state.isLoaded && state.snapshot.battery.temperatureC > 0f) {
        state.snapshot.battery.temperatureC
    } else {
        state.cachedSummary?.batteryTempC?.takeIf { it > 0f } ?: 29.5f
    }
    val currentHz = state.liveRefreshInfo.currentHz.takeIf { it > 0 }
        ?: if (state.isLoaded && state.snapshot.device.refreshInfo.currentHz > 0) {
            state.snapshot.device.refreshInfo.currentHz
        } else {
            state.cachedSummary?.refreshHz?.takeIf { it > 0 } ?: 60
        }
    val maxHz = state.liveRefreshInfo.maxHz.takeIf { it > 0 }
        ?: if (state.isLoaded && state.snapshot.device.refreshInfo.maxHz > 0) {
            state.snapshot.device.refreshInfo.maxHz
        } else {
            state.cachedSummary?.maxRefreshHz?.takeIf { it > 0 } ?: currentHz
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
                    label = "App Store",
                    subtitle = "Open Source · catalog & updates",
                    icon = AppSymbols.Apps,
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
            val preAdded = setOf(
                "transfer",
                "apps",
                "transfer_hub",
                "apps_store",
                "video_downloader",
                "pc_link",
                "private_dns",
                "phone_health"
            )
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

    val categoryRows = remember(simpleMode) {
        val cats = if (simpleMode) {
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
        cats.chunked(2)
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
        containerColor = DashPalette.Background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("dashboard_list"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1) Header + 28.dp Pill Search Bar
            item(key = "dash_editorial_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "A2Z DroidHub",
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.3).sp
                                ),
                                color = DashPalette.TextPrimary
                            )
                            Spacer(Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(DashPalette.AccentIndigo)
                                )
                                Text(
                                    text = if (state.updatesCount > 0) {
                                        "${state.updatesCount} app updates ready • ${ToolRegistry.allTools.size} tools ready"
                                    } else {
                                        "Control Center • ${ToolRegistry.allTools.size} tools ready"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = DashPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = DashPalette.CardSurface,
                                border = BorderStroke(1.dp, DashPalette.CardBorder)
                            ) {
                                IconButton(
                                    onClick = onOpenWidgets,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("dashboard_widgets_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Widgets,
                                        contentDescription = "Widgets",
                                        tint = DashPalette.TextPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = DashPalette.CardSurface,
                                border = BorderStroke(1.dp, DashPalette.CardBorder)
                            ) {
                                IconButton(
                                    onClick = onOpenSettings,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .testTag("dashboard_settings_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "Settings",
                                        tint = DashPalette.TextPrimary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Pill-shaped (28.dp radius) slightly tinted search bar with search, app store & voice icons
                    if (!searchExpanded && !isSearching) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .clickable { searchExpanded = true }
                                .testTag("dashboard_search_toggle_btn"),
                            shape = RoundedCornerShape(28.dp),
                            color = DashPalette.SearchBarSurface,
                            border = BorderStroke(1.dp, DashPalette.CardBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Search",
                                    tint = DashPalette.AccentBlue,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Search tools, App Store or settings…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = DashPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (state.updatesCount > 0) {
                                    DsUpdateBadge(count = state.updatesCount)
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Apps,
                                    contentDescription = "Open App Store",
                                    tint = DashPalette.AccentIndigo,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .clickable { onOpenApps(false) }
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Voice search",
                                    tint = DashPalette.TextSecondary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                }
            }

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
                                text = "Search tools, App Store or settings",
                                style = MaterialTheme.typography.bodyMedium,
                                color = DashPalette.TextSecondary
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = DashPalette.SearchBarSurface,
                            unfocusedContainerColor = DashPalette.SearchBarSurface,
                            focusedTextColor = DashPalette.TextPrimary,
                            unfocusedTextColor = DashPalette.TextPrimary,
                            focusedBorderColor = DashPalette.AccentIndigo.copy(alpha = 0.5f),
                            unfocusedBorderColor = DashPalette.CardBorder
                        ),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = DashPalette.AccentBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (state.searchQuery.isNotEmpty()) {
                                        viewModel.onSearchQueryChange("")
                                    } else {
                                        searchExpanded = false
                                    }
                                },
                                modifier = Modifier.testTag("dashboard_search_close_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = DashPalette.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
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
                            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)) {
                                DsSectionHeader("${category.title} (${tools.size})")
                                DsSurfaceCard(contentPadding = PaddingValues(vertical = DesignTokens.SpaceXs)) {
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
                                                modifier = Modifier.padding(horizontal = DesignTokens.Spacing),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.matchedApps.isNotEmpty()) {
                    item(key = "search_apps_hdr") { DsSectionHeader("App Store (${state.matchedApps.size})") }
                    item(key = "search_apps_card") {
                        DsSurfaceCard(contentPadding = PaddingValues(vertical = DesignTokens.SpaceXs)) {
                            state.matchedApps.take(8).forEachIndexed { idx, app ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenApps(false) }
                                        .padding(horizontal = DesignTokens.Spacing, vertical = DesignTokens.SpaceMd),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(DsIcon.boxSize)
                                            .clip(DesignTokens.IconContainerShape)
                                            .background(DesignTokens.tonalAccentContainer().copy(alpha = 0.75f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = app.entity.iconCode,
                                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                            color = DesignTokens.accent()
                                        )
                                    }
                                    Spacer(Modifier.width(DesignTokens.SpaceMd))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = app.entity.name,
                                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                            color = DashPalette.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.entity.description,
                                            style = DsType.bodySecondary,
                                            color = DashPalette.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = DashPalette.TextSecondary
                                    )
                                }
                                if (idx < state.matchedApps.take(8).lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = DesignTokens.Spacing),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.matchedSettings.isNotEmpty()) {
                    item(key = "search_settings_hdr") { DsSectionHeader("Settings (${state.matchedSettings.size})") }
                    item(key = "search_settings_card") {
                        DsSurfaceCard(contentPadding = PaddingValues(vertical = DesignTokens.SpaceXs)) {
                            state.matchedSettings.forEachIndexed { idx, setting ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            when (setting.route) {
                                                "widgets" -> onOpenWidgets()
                                                "settings" -> onOpenSettings()
                                                else -> onOpenRoute(setting.route)
                                            }
                                        }
                                        .padding(horizontal = DesignTokens.Spacing, vertical = DesignTokens.SpaceMd),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = DashPalette.AccentBlue
                                    )
                                    Spacer(Modifier.width(DesignTokens.SpaceMd))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            setting.title,
                                            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                            color = DashPalette.TextPrimary
                                        )
                                        Text(
                                            setting.subtitle,
                                            style = DsType.bodySecondary,
                                            color = DashPalette.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = null,
                                        modifier = Modifier.size(DsIcon.size),
                                        tint = DashPalette.TextSecondary
                                    )
                                }
                                if (idx < state.matchedSettings.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = DesignTokens.Spacing),
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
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
                                color = DashPalette.TextSecondary
                            )
                        }
                    }
                }
            } else {
                if (selfUpdateCandidate != null) {
                    item(key = "dashboard_self_update_banner") {
                        com.example.feature.selfupdate.DashboardUpdateBanner(
                            candidate = selfUpdateCandidate,
                            stage = selfUpdateStage,
                            onClick = onOpenSelfUpdate
                        )
                    }
                }

                if (showFirstRunRestore) {
                    item(key = "first_run_restore_card") {
                        com.example.feature.selfupdate.FirstRunRestoreCard(
                            onRestoreClick = onRestoreBackupClick,
                            onDismissClick = onDismissRestorePrompt
                        )
                    }
                }

                // 2) Symmetric "My phone" Telemetry Card (Battery gauge completely removed)
                if (!simpleMode) {
                    item(key = "hero_device_status") {
                        MyPhoneSymmetricTelemetryCard(
                            ramPct = ramPct,
                            storagePct = storagePct,
                            cpuPct = cpuPct,
                            tempC = tempC,
                            currentHz = currentHz,
                            maxHz = maxHz,
                            updatesCount = state.updatesCount,
                            reduceAnimations = reduceAnimations,
                            onOpenDeviceInfo = onOpenDeviceInfo,
                            onOpenApps = { onOpenApps(true) }
                        )
                    }
                }

                // 2b) Spotlight App Updates Banner when updates exist
                if (state.updatesCount > 0) {
                    item(key = "dashboard_updates_spotlight") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenApps(false) },
                            shape = RoundedCornerShape(16.dp),
                            color = DashPalette.CardSurfaceElevated,
                            border = BorderStroke(1.dp, DashPalette.AccentBlue.copy(alpha = 0.22f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    DashPalette.AccentIndigo.copy(alpha = 0.25f),
                                                    DashPalette.AccentBlue.copy(alpha = 0.18f)
                                                )
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdate,
                                        contentDescription = null,
                                        tint = DashPalette.AccentBlue,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "${state.updatesCount} app updates available",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = DashPalette.TextPrimary
                                    )
                                    Text(
                                        text = "Review releases or update all in App Store",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DashPalette.TextSecondary
                                    )
                                }
                                CapsuleActionButton(
                                    text = "Update",
                                    onClick = { onOpenApps(true) },
                                    highlighted = true
                                )
                            }
                        }
                    }
                }

                // 3) Favorites Section (3-Column Grid + Glassmorphic Rounded Squares + Pill Edit Button)
                item(key = "favorites_row_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Favorites",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = DashPalette.TextPrimary
                                )
                                Text(
                                    text = "Hold any tile to customize",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DashPalette.TextSecondary
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = DashPalette.CapsuleButtonBg,
                                border = BorderStroke(1.dp, DashPalette.CardBorder),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { showEditQuickAccess = true }
                                    .testTag("quick_access_edit_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = null,
                                        tint = DashPalette.AccentBlue,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Edit",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = DashPalette.TextPrimary
                                    )
                                }
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quick_access_row")
                        ) {
                            val tileRows = activeQuickTiles.chunked(3)
                            tileRows.forEachIndexed { rowIdx, rowTiles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowTiles.forEachIndexed { colIdx, tile ->
                                        val badge = if (tile.id == "apps") state.updatesCount else 0
                                        val toneIdx = rowIdx * 3 + colIdx
                                        BentoFavoriteTile(
                                            icon = tile.icon,
                                            label = tile.label,
                                            badgeCount = badge,
                                            toneIndex = toneIdx,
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

                        AnimatedVisibility(visible = settings.saveRecentHistory && !simpleMode && state.recentTools.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Recent",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = DashPalette.TextSecondary
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("recent_tools_row")
                                    ) {
                                        items(state.recentTools, key = { it.id }) { tool ->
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
                                                        color = DashPalette.TextPrimary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (isFav) Icons.Rounded.Star else tool.icon,
                                                        contentDescription = null,
                                                        tint = DashPalette.AccentIndigo,
                                                        modifier = Modifier.size(15.dp)
                                                    )
                                                },
                                                shape = CircleShape,
                                                colors = AssistChipDefaults.assistChipColors(
                                                    containerColor = DashPalette.CardSurface
                                                ),
                                                border = BorderStroke(1.dp, DashPalette.CardBorder)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3b) Dedicated Price Tracker Card (Simplified with inline metadata chips & capsule button)
                item(key = "dashboard_price_tracker_card") {
                    PriceTrackerDashboardCard(
                        summary = state.priceTrackerSummary,
                        reduceAnimations = reduceAnimations,
                        onOpenPriceTracker = {
                            viewModel.recordToolOpened("price_tracker")
                            onOpenRoute("tool/price_tracker")
                        },
                        modifier = Modifier.testTag("dashboard_price_tracker_card")
                    )
                }

                // 3c) Dedicated Wallpaper Studio Card (Subtle dark gradient backdrop & inline metadata chips)
                item(key = "dashboard_wallpapers_card") {
                    WallpapersDashboardCard(
                        summary = state.wallpapersSummary,
                        reduceAnimations = reduceAnimations,
                        onOpenWallpapers = {
                            viewModel.recordToolOpened("wallpapers_hub")
                            onOpenRoute("tool/wallpapers_hub")
                        },
                        modifier = Modifier.testTag("dashboard_wallpapers_card")
                    )
                }

                // 4) Categories: 2-Column Material 3 Grid
                item(key = "categories_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (simpleMode) "Essential categories" else "Categories",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = DashPalette.TextPrimary
                        )
                        if (!simpleMode) {
                            Text(
                                text = "Organized by capability",
                                style = MaterialTheme.typography.labelSmall,
                                color = DashPalette.TextSecondary
                            )
                        }
                    }
                }

                items(categoryRows, key = { pair -> "grid_row_${pair.first().name}" }) { rowCats ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowCats.forEach { cat ->
                            val count = remember(cat) { ToolRegistry.toolsForCategory(cat).size }
                            val sharedMod = sharedBoundsModifier(
                                key = "category_box_${cat.name}",
                                reduceAnimations = reduceAnimations,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope
                            )
                            GridCategoryBox(
                                category = cat,
                                title = cat.title,
                                subtitleTag = null,
                                subtitle = dashboardCategorySubtitle(cat),
                                count = count,
                                badgeCount = if (cat == ToolCategory.APPS_PACKAGES) state.updatesCount else 0,
                                reduceAnimations = reduceAnimations,
                                onClick = { onOpenCategory(cat) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(sharedMod)
                                    .testTag("category_tile_${cat.name.lowercase()}")
                            )
                        }
                        if (rowCats.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                // 5) Developer Footer
                item(key = "dashboard_dev_footer") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Developed by Mohammed Aakif",
                            style = MaterialTheme.typography.labelSmall,
                            color = DashPalette.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "@princemdaakif",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = DashPalette.AccentBlue,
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

    if (showEditQuickAccess) {
        EditFavoritesDialog(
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

// ---------------------------------------------------------------------------
// SECTION 1: SYMMETRIC "MY PHONE" TELEMETRY CARD (NO BATTERY GAUGE)
// ---------------------------------------------------------------------------
@Composable
private fun MyPhoneSymmetricTelemetryCard(
    ramPct: Int,
    storagePct: Int,
    cpuPct: Int,
    tempC: Float,
    currentHz: Int,
    maxHz: Int,
    updatesCount: Int,
    reduceAnimations: Boolean,
    onOpenDeviceInfo: () -> Unit,
    onOpenApps: () -> Unit
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )

    val tempFormatted = remember(tempC) {
        val safeC = if (tempC > 0f) tempC else 29.5f
        val tempF = safeC * 9f / 5f + 32f
        "${"%.1f".format(safeC)}°C • ${"%.0f".format(tempF)}°F"
    }
    val hzText = remember(currentHz, maxHz) {
        val cur = if (currentHz > 0) currentHz else 60
        val mx = if (maxHz > 0) maxOf(maxHz, cur) else cur
        "$cur / ${mx}Hz"
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onOpenDeviceInfo
            )
            .testTag("hero_device_status_card"),
        shape = RoundedCornerShape(18.dp),
        color = DashPalette.CardSurface,
        border = BorderStroke(1.dp, DashPalette.CardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Header: "My phone" on the left and small "Details ->" pill button on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        DashPalette.AccentIndigo.copy(alpha = 0.24f),
                                        DashPalette.AccentViolet.copy(alpha = 0.16f)
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = DashPalette.AccentBlue,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = "My phone",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = DashPalette.TextPrimary
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (updatesCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = DashPalette.AccentIndigo.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, DashPalette.AccentIndigo.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onOpenApps)
                                .testTag("dashboard_updates_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.SystemUpdate,
                                    contentDescription = "Updates available",
                                    tint = DashPalette.AccentBlue,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "$updatesCount updates",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = DashPalette.AccentBlue
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = DashPalette.CapsuleButtonBg,
                        border = BorderStroke(1.dp, DashPalette.CardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Details",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = DashPalette.AccentBlue
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Open Device Information",
                                modifier = Modifier.size(13.dp),
                                tint = DashPalette.AccentBlue
                            )
                        }
                    }
                }
            }

            // Balanced 2-Column Symmetrical Telemetry Grid (12.dp rounded sub-cards)
            // Row 1: RAM (Col 1) | Storage (Col 2)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TelemetrySubCard(
                    icon = Icons.Rounded.Memory,
                    iconTint = DashPalette.AccentIndigo,
                    label = "RAM",
                    value = "$ramPct%",
                    progress = (ramPct / 100f).coerceIn(0f, 1f),
                    progressColor = DashPalette.AccentIndigo,
                    modifier = Modifier.weight(1f)
                )
                TelemetrySubCard(
                    icon = Icons.Rounded.Storage,
                    iconTint = DashPalette.AccentBlue,
                    label = "Storage",
                    value = "$storagePct%",
                    progress = (storagePct / 100f).coerceIn(0f, 1f),
                    progressColor = DashPalette.AccentBlue,
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 2: CPU (Col 1) | System Temp (Col 2)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TelemetrySubCard(
                    icon = Icons.Rounded.DeveloperBoard,
                    iconTint = DashPalette.AccentViolet,
                    label = "CPU",
                    value = "$cpuPct%",
                    progress = null,
                    modifier = Modifier.weight(1f)
                )
                TelemetrySubCard(
                    icon = Icons.Rounded.DeviceThermostat,
                    iconTint = DashPalette.AccentEmerald,
                    label = "System Temp",
                    value = tempFormatted,
                    progress = null,
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 3 / Compact Display Refresh Rate Sub-Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = DashPalette.SubCardSurface,
                border = BorderStroke(1.dp, DashPalette.SubCardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            tint = DashPalette.AccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Display",
                            style = MaterialTheme.typography.labelMedium,
                            color = DashPalette.TextSecondary
                        )
                    }
                    Text(
                        text = hzText,
                        style = DsType.mono.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = DashPalette.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetrySubCard(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    progress: Float?,
    modifier: Modifier = Modifier,
    progressColor: Color = DashPalette.AccentBlue
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = DashPalette.SubCardSurface,
        border = BorderStroke(1.dp, DashPalette.SubCardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = DashPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = value,
                style = DsType.mono.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = DashPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .clip(CircleShape),
                    color = progressColor,
                    trackColor = DashPalette.ProgressTrack
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// SECTION 2.3: FAVORITES 3-COLUMN GRID TILE (GLASSMORPHIC ROUNDED SQUARES)
// ---------------------------------------------------------------------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BentoFavoriteTile(
    icon: ImageVector,
    label: String,
    badgeCount: Int,
    toneIndex: Int,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.94f
    )
    val gradientColors = when (toneIndex % 3) {
        0 -> listOf(
            DashPalette.AccentIndigo.copy(alpha = 0.24f),
            DashPalette.AccentViolet.copy(alpha = 0.14f)
        )
        1 -> listOf(
            DashPalette.AccentBlue.copy(alpha = 0.24f),
            DashPalette.AccentIndigo.copy(alpha = 0.14f)
        )
        else -> listOf(
            DashPalette.AccentViolet.copy(alpha = 0.24f),
            DashPalette.AccentBlue.copy(alpha = 0.14f)
        )
    }
    val iconTint = when (toneIndex % 3) {
        0 -> DashPalette.AccentIndigo
        1 -> DashPalette.AccentBlue
        else -> DashPalette.AccentViolet
    }

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(14.dp),
        color = DashPalette.CardSurface,
        border = BorderStroke(1.dp, DashPalette.CardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brush.linearGradient(gradientColors))
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = iconTint,
                        modifier = Modifier.size(21.dp)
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
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = DashPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ---------------------------------------------------------------------------
// SECTION 2.5: 2-COLUMN CATEGORIES GRID CARD (16.dp radius, 0.06f border)
// ---------------------------------------------------------------------------
@Composable
private fun GridCategoryBox(
    category: ToolCategory,
    title: String,
    subtitleTag: String? = null,
    subtitle: String,
    count: Int,
    badgeCount: Int = 0,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.96f
    )
    val symbolPair = remember(category) { AppSymbols.categoryPair(category) }

    Surface(
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = RoundedCornerShape(16.dp),
        color = DashPalette.CardSurface,
        border = BorderStroke(1.dp, DashPalette.CardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 144.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Category icon encased in translucent rounded square with smooth purple-to-blue gradient
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    DashPalette.AccentViolet.copy(alpha = 0.25f),
                                    DashPalette.AccentBlue.copy(alpha = 0.18f)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = symbolPair.idle,
                        contentDescription = title,
                        tint = DashPalette.AccentBlue,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Number count in a small rounded badge in the top-right of each card
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (badgeCount > 0) {
                        DsUpdateBadge(
                            count = badgeCount,
                            modifier = Modifier.testTag("dashboard_apps_category_badge")
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = DashPalette.SubCardSurface,
                        border = BorderStroke(1.dp, DashPalette.SubCardBorder)
                    ) {
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = DashPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = DashPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!subtitleTag.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = DashPalette.AccentIndigo.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = subtitleTag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                color = DashPalette.AccentBlue,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = DashPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun EditFavoritesDialog(
    allCandidates: List<QuickAccessCandidate>,
    currentIds: List<String>,
    onSave: (List<String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(currentIds) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DashPalette.CardSurfaceElevated,
        title = {
            Column {
                Text(
                    "Edit quick actions (${selected.size}/6)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = DashPalette.TextPrimary
                )
                Text(
                    text = "Choose up to 6 tiles for your home grid",
                    style = MaterialTheme.typography.bodySmall,
                    color = DashPalette.TextSecondary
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
                            tint = DashPalette.AccentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(DsSpace.sm))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = DashPalette.TextPrimary,
                                maxLines = 1
                            )
                            Text(
                                item.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = DashPalette.TextSecondary,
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
                    containerColor = DashPalette.AccentBlue,
                    contentColor = Color(0xFF0D0E11)
                )
            ) {
                Text("Save", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(DsSpace.xs)) {
                TextButton(onClick = onReset) { Text("Reset", color = DashPalette.TextSecondary) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = DashPalette.TextSecondary) }
            }
        }
    )
}

fun dashboardCategoryIcon(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.TRANSFER_SHARE -> Icons.Rounded.SwapHoriz
    ToolCategory.APPS_PACKAGES -> Icons.Rounded.Apps
    ToolCategory.NETWORK_PRIVACY -> Icons.Rounded.Shield
    ToolCategory.DEVICE_HEALTH -> Icons.Rounded.Devices
    ToolCategory.BATTERY_POWER -> Icons.Rounded.BatteryChargingFull
    ToolCategory.STORAGE_CLEANER -> Icons.Rounded.CleaningServices
    ToolCategory.MEDIA_DOWNLOADER -> Icons.Rounded.Download
    ToolCategory.AUTOMATION_GAMING -> Icons.Rounded.AutoAwesome
    ToolCategory.PRO_SHIZUKU -> Icons.Rounded.Security
    ToolCategory.CUSTOMIZE -> Icons.Rounded.Palette
    ToolCategory.UTILITIES -> Icons.Rounded.Build
}

fun dashboardCategorySubtitle(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Quick Share, Phone Clone & PC Link"
    ToolCategory.APPS_PACKAGES -> "App Store, Debloater, Freezer & APK"
    ToolCategory.NETWORK_PRIVACY -> "Firewall, Local VPN, DNS & Wi-Fi"
    ToolCategory.DEVICE_HEALTH -> "Health check, specs & hardware tests"
    ToolCategory.BATTERY_POWER -> "Charger wattage, battery & thermal log"
    ToolCategory.STORAGE_CLEANER -> "Junk cleaner, duplicates & file manager"
    ToolCategory.MEDIA_DOWNLOADER -> "Downloader, trimmer, audio & camera"
    ToolCategory.AUTOMATION_GAMING -> "Smart automation rules & FPS overlay"
    ToolCategory.PRO_SHIZUKU -> "Shizuku system & background power tools"
    ToolCategory.CUSTOMIZE -> "Widgets, themes, screen & shortcuts"
    ToolCategory.UTILITIES -> "Price Tracker, QR, OCR, clipboard & calc"
}

fun dashboardWhatYouCanDoHere(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Send files wirelessly at full Wi-Fi speed, clone a whole phone, or browse storage from your PC."
    ToolCategory.APPS_PACKAGES -> "Update apps, inspect packages, freeze background apps, or safely debloat unwanted preloads."
    ToolCategory.NETWORK_PRIVACY -> "Block background data with App Firewall or Local VPN, switch Private DNS, and analyze Wi-Fi."
    ToolCategory.DEVICE_HEALTH -> "Run hardware diagnostics, check device health, compare specs, and test displays or sensors."
    ToolCategory.BATTERY_POWER -> "Measure real charger wattage, monitor battery health, and track thermal temperatures over time."
    ToolCategory.STORAGE_CLEANER -> "Clean junk and leftovers, deduplicate files, manage archives, and shred sensitive items."
    ToolCategory.MEDIA_DOWNLOADER -> "Save videos and audio, trim GIFs, remove photo backgrounds, compress media, and check cameras."
    ToolCategory.AUTOMATION_GAMING -> "Build 3-step WHEN-IF-THEN phone rules and monitor live FPS, CPU, and RAM while gaming."
    ToolCategory.PRO_SHIZUKU -> "Unlock ADB-level controls when opened, with Pro badges, undo snapshots, and safety guards."
    ToolCategory.CUSTOMIZE -> "Add home screen widgets, pick themes or AMOLED dark mode, switch Simple Mode, and tweak display."
    ToolCategory.UTILITIES -> "Scan QR codes and text offline, manage clipboard snippets, take quick notes, and convert units."
}

fun shortCategoryLabel(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Transfer"
    ToolCategory.APPS_PACKAGES -> "Apps & Manager"
    ToolCategory.NETWORK_PRIVACY -> "Network"
    ToolCategory.DEVICE_HEALTH -> "Device"
    ToolCategory.BATTERY_POWER -> "Battery"
    ToolCategory.STORAGE_CLEANER -> "Storage"
    ToolCategory.MEDIA_DOWNLOADER -> "Media"
    ToolCategory.AUTOMATION_GAMING -> "Automation"
    ToolCategory.PRO_SHIZUKU -> "Pro"
    ToolCategory.CUSTOMIZE -> "Customize"
    ToolCategory.UTILITIES -> "Utilities"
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

// ---------------------------------------------------------------------------
// SECTION 2.4: SIMPLIFIED FEATURE CARDS (PRICE TRACKER & WALLPAPER STUDIO)
// ---------------------------------------------------------------------------
@Composable
private fun PriceTrackerDashboardCard(
    summary: PriceTrackerDashboardSummary,
    reduceAnimations: Boolean,
    onOpenPriceTracker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onOpenPriceTracker
            ),
        shape = RoundedCornerShape(16.dp),
        color = DashPalette.CardSurface,
        border = BorderStroke(1.dp, DashPalette.CardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    DashPalette.AccentIndigo.copy(alpha = 0.25f),
                                    DashPalette.AccentBlue.copy(alpha = 0.16f)
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ShoppingBag,
                        contentDescription = "Price Tracker",
                        tint = DashPalette.AccentBlue,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Price Tracker",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = DashPalette.TextPrimary
                        )
                        if (summary.targetReachedCount > 0) {
                            InlineBadgePill(
                                text = "${summary.targetReachedCount} TARGET HIT",
                                textColor = DsColors.Success,
                                containerColor = DsColors.Success.copy(alpha = 0.14f)
                            )
                        } else if (summary.droppedCount > 0) {
                            InlineBadgePill(
                                text = "${summary.droppedCount} DROP${if (summary.droppedCount > 1) "S" else ""}",
                                textColor = DashPalette.AccentEmerald,
                                containerColor = DashPalette.AccentEmerald.copy(alpha = 0.14f)
                            )
                        }
                    }
                    Text(
                        text = "Amazon IN • Flipkart • Myntra • Croma • Reliance",
                        style = MaterialTheme.typography.bodySmall,
                        color = DashPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                CapsuleActionButton(
                    text = if (summary.trackedCount > 0) "View" else "Open",
                    onClick = onOpenPriceTracker,
                    modifier = Modifier.testTag("dashboard_price_tracker_open_btn")
                )
            }

            // Subtle inline metadata text chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                InlineMetadataChip(label = "Tracked", value = summary.trackedCount.toString())
                InlineMetadataChip(label = "Watchlist", value = summary.watchlistCount.toString())
                InlineMetadataChip(
                    label = "Drops",
                    value = summary.droppedCount.toString(),
                    highlightColor = if (summary.droppedCount > 0) DashPalette.AccentEmerald else null
                )
            }

            if (!summary.topDropTitle.isNullOrBlank() && summary.topDropPct > 0) {
                Text(
                    text = "Top drop: ${summary.topDropTitle} (-${summary.topDropPct}% • ${summary.topDropPriceLabel.orEmpty()})",
                    style = MaterialTheme.typography.labelSmall,
                    color = DashPalette.AccentEmerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WallpapersDashboardCard(
    summary: WallpapersDashboardSummary,
    reduceAnimations: Boolean,
    onOpenWallpapers: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onOpenWallpapers
            ),
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, DashPalette.CardBorder)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFF171924),
                            Color(0xFF1D1B2E),
                            Color(0xFF161B28)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(15.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        DashPalette.AccentViolet.copy(alpha = 0.28f),
                                        DashPalette.AccentIndigo.copy(alpha = 0.18f)
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wallpaper,
                            contentDescription = "Wallpaper Studio",
                            tint = DashPalette.AccentViolet,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Wallpaper Studio",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = DashPalette.TextPrimary
                            )
                            InlineBadgePill(
                                text = if (summary.dailyNewCount > 0) "${summary.dailyNewCount} DAILY" else "4K • AMOLED",
                                textColor = DashPalette.AccentViolet,
                                containerColor = DashPalette.AccentViolet.copy(alpha = 0.16f)
                            )
                        }
                        Text(
                            text = "Nature • AMOLED • Cars • Anime • Space • Live",
                            style = MaterialTheme.typography.bodySmall,
                            color = DashPalette.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    CapsuleActionButton(
                        text = if (summary.cachedCount > 0) "Explore" else "Open",
                        onClick = onOpenWallpapers,
                        modifier = Modifier.testTag("dashboard_wallpapers_open_btn")
                    )
                }

                // Subtle inline metadata text chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineMetadataChip(label = "Cached", value = summary.cachedCount.toString())
                    InlineMetadataChip(label = "Favorites", value = summary.favoritesCount.toString())
                    InlineMetadataChip(
                        label = "Saved",
                        value = summary.downloadedCount.toString(),
                        highlightColor = if (summary.downloadedCount > 0) DashPalette.AccentBlue else null
                    )
                }

                if (!summary.spotlightTitle.isNullOrBlank()) {
                    Text(
                        text = "Spotlight: ${summary.spotlightTitle}",
                        style = MaterialTheme.typography.labelSmall,
                        color = DashPalette.AccentViolet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineMetadataChip(
    label: String,
    value: String,
    highlightColor: Color? = null
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = DashPalette.SubCardSurface,
        border = BorderStroke(1.dp, DashPalette.SubCardBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = DashPalette.TextSecondary
            )
            Text(
                text = value,
                style = DsType.mono.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = highlightColor ?: DashPalette.TextPrimary
            )
        }
    }
}

@Composable
private fun InlineBadgePill(
    text: String,
    textColor: Color,
    containerColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun CapsuleActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false
) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (highlighted) DashPalette.AccentBlue else DashPalette.CapsuleButtonActiveBg,
        border = if (highlighted) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (highlighted) Color(0xFF0D0E11) else DashPalette.AccentBlue,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
