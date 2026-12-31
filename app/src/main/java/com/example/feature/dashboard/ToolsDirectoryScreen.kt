package com.example.feature.dashboard

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.rememberSpringPressInteraction
import com.example.feature.root.RootEnvironmentInfo
import com.example.feature.root.RootManager
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.tools.ToolCategory
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SyncModalSystemBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Redesigned "All tools" directory matching the light & dark A2Z DroidHub designs:
 * - Clean root hub with "All tools", live global search ("Search 130 tools"), and 10 spacious category cards.
 * - Dedicated "PC tools" sub-screen (USB drive 1-4, Control a PC 5-7, Boards 8-9).
 * - Dedicated "Shizuku tools" sub-screen (Setup/Permission/Ready card, numbered 1-4 cards, "What is Shizuku?" sheet, expandable extra tools).
 * - Clean sub-screens for all remaining categories so every tool remains 1-2 taps away at smooth 120Hz.
 */
@Composable
fun ToolsDirectoryScreen(
    viewModel: DashboardViewModel,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    initialFilterKey: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val shizukuStatus by ShizukuManager.status.collectAsStateWithLifecycle()
    val rootEnv by RootManager.envState.collectAsStateWithLifecycle()
    val reduceAnimations = settings.reduceAnimations

    var activeGroupName by rememberSaveable {
        mutableStateOf(DirectoryCatalog.groupForInitialFilterKey(initialFilterKey)?.name)
    }
    var starredOnlyRoot by rememberSaveable {
        mutableStateOf(initialFilterKey.equals("STARRED", ignoreCase = true))
    }
    var rootSearchQuery by rememberSaveable { mutableStateOf("") }
    var pcSearchQuery by rememberSaveable { mutableStateOf("") }
    var groupSearchQuery by rememberSaveable { mutableStateOf("") }
    var groupStarredOnly by rememberSaveable { mutableStateOf(false) }
    var shizukuMoreExpanded by rememberSaveable { mutableStateOf(false) }
    var showWhatIsShizukuSheet by remember { mutableStateOf(false) }
    var isRecheckingRoot by remember { mutableStateOf(false) }
    var infoSheetToolId by rememberSaveable { mutableStateOf<String?>(null) }

    val activeGroup = remember(activeGroupName) {
        activeGroupName?.let { name ->
            DirectoryHubGroupId.entries.firstOrNull { it.name == name }
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            runCatching { ShizukuManager.refreshStatus(context) }
        }
        if (rootEnv.lastCheckedMs == 0L) {
            runCatching { RootManager.refreshRootStatus(context, forceNewShell = false) }
        }
    }

    LaunchedEffect(initialFilterKey) {
        if (!initialFilterKey.isNullOrBlank()) {
            if (initialFilterKey.equals("STARRED", ignoreCase = true)) {
                starredOnlyRoot = true
                activeGroupName = null
            } else {
                DirectoryCatalog.groupForInitialFilterKey(initialFilterKey)?.let { grp ->
                    activeGroupName = grp.name
                    starredOnlyRoot = false
                }
            }
        }
    }

    val openRegisteredTool: (ToolRegistryEntry) -> Unit = { tool ->
        viewModel.recordToolOpened(tool.id)
        onOpenTool(tool)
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
            onOpenTool = { openRegisteredTool(infoSheetTool) },
            onTogglePinToHome = { viewModel.togglePinToHomeFavorites(infoSheetTool.id) },
            onToggleFavorite = { viewModel.toggleFavoriteTool(infoSheetTool.id) }
        )
    }

    if (showWhatIsShizukuSheet) {
        WhatIsShizukuBottomSheet(
            shizukuStatus = shizukuStatus,
            onDismiss = { showWhatIsShizukuSheet = false },
            onOpenSetupGuide = {
                showWhatIsShizukuSheet = false
                ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
            },
            onLaunchOrRequestShizuku = {
                showWhatIsShizukuSheet = false
                when (shizukuStatus) {
                    ShizukuStatus.PERMISSION_REQUIRED -> ShizukuManager.requestPermission()
                    ShizukuStatus.NOT_RUNNING -> {
                        val launch = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                        if (launch != null) {
                            runCatching {
                                context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }.onFailure {
                                ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                            }
                        } else {
                            ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                        }
                    }
                    else -> ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                }
            }
        )
    }

    when (activeGroup) {
        DirectoryHubGroupId.PC_TOOLS -> {
            BackHandler {
                pcSearchQuery = ""
                activeGroupName = null
            }
            PcToolsSubScreen(
                query = pcSearchQuery,
                onQueryChange = { pcSearchQuery = it },
                favoriteIds = state.favoriteToolIds,
                pinnedIds = settings.quickAccessIds.toSet(),
                recentIds = settings.recentToolIds,
                reduceAnimations = reduceAnimations,
                onBack = {
                    pcSearchQuery = ""
                    activeGroupName = null
                },
                onOpenTool = openRegisteredTool,
                onToggleFavorite = viewModel::toggleFavoriteTool,
                onLongPressTool = { infoSheetToolId = it.id },
                modifier = modifier
            )
        }

        DirectoryHubGroupId.SHIZUKU_TOOLS -> {
            BackHandler {
                shizukuMoreExpanded = false
                activeGroupName = null
            }
            ShizukuToolsSubScreen(
                shizukuStatus = shizukuStatus,
                moreExpanded = shizukuMoreExpanded,
                favoriteIds = state.favoriteToolIds,
                reduceAnimations = reduceAnimations,
                onToggleMoreExpanded = { shizukuMoreExpanded = !shizukuMoreExpanded },
                onBack = {
                    shizukuMoreExpanded = false
                    activeGroupName = null
                },
                onSetupOrAllow = {
                    when (shizukuStatus) {
                        ShizukuStatus.PERMISSION_REQUIRED -> ShizukuManager.requestPermission()
                        ShizukuStatus.NOT_RUNNING -> {
                            val launch = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                            if (launch != null) {
                                runCatching {
                                    context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                }.onFailure {
                                    ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                                }
                            } else {
                                ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                            }
                        }
                        ShizukuStatus.NOT_INSTALLED -> ToolRegistry.findById("pro_tutorials")?.let(openRegisteredTool)
                        ShizukuStatus.READY -> {
                            scope.launch {
                                withContext(Dispatchers.IO) { ShizukuManager.refreshStatus(context) }
                            }
                        }
                    }
                },
                onOpenWhatIsShizuku = { showWhatIsShizukuSheet = true },
                onOpenTool = openRegisteredTool,
                onToggleFavorite = viewModel::toggleFavoriteTool,
                onLongPressTool = { infoSheetToolId = it.id },
                modifier = modifier
            )
        }

        null -> {
            AllToolsHubRootScreen(
                query = rootSearchQuery,
                onQueryChange = { rootSearchQuery = it },
                starredOnly = starredOnlyRoot,
                onToggleStarredOnly = { starredOnlyRoot = !starredOnlyRoot },
                favoriteIds = state.favoriteToolIds,
                pinnedIds = settings.quickAccessIds.toSet(),
                recentIds = settings.recentToolIds,
                reduceAnimations = reduceAnimations,
                onSelectGroup = { group ->
                    groupSearchQuery = ""
                    groupStarredOnly = false
                    pcSearchQuery = ""
                    shizukuMoreExpanded = false
                    activeGroupName = group.id.name
                },
                onOpenTool = openRegisteredTool,
                onToggleFavorite = viewModel::toggleFavoriteTool,
                onLongPressTool = { infoSheetToolId = it.id },
                modifier = modifier
            )
        }

        else -> {
            val groupSpec = remember(activeGroup) {
                DirectoryCatalog.hubGroups.first { it.id == activeGroup }
            }
            BackHandler {
                groupSearchQuery = ""
                groupStarredOnly = false
                activeGroupName = null
            }
            DirectoryGroupSubScreen(
                groupSpec = groupSpec,
                query = groupSearchQuery,
                onQueryChange = { groupSearchQuery = it },
                starredOnly = groupStarredOnly,
                onToggleStarredOnly = { groupStarredOnly = !groupStarredOnly },
                rootEnv = rootEnv,
                isCheckingRoot = isRecheckingRoot,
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
                onOpenRootManager = { RootManager.openRootManagerOrLsposed(context) },
                favoriteIds = state.favoriteToolIds,
                pinnedIds = settings.quickAccessIds.toSet(),
                recentIds = settings.recentToolIds,
                onBack = {
                    groupSearchQuery = ""
                    groupStarredOnly = false
                    activeGroupName = null
                },
                onOpenTool = openRegisteredTool,
                onToggleFavorite = viewModel::toggleFavoriteTool,
                onLongPressTool = { infoSheetToolId = it.id },
                modifier = modifier
            )
        }
    }
}

@Composable
internal fun AllToolsHubRootScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    starredOnly: Boolean,
    onToggleStarredOnly: () -> Unit,
    favoriteIds: Set<String>,
    pinnedIds: Set<String>,
    recentIds: List<String>,
    reduceAnimations: Boolean,
    onSelectGroup: (DirectoryHubGroupSpec) -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressTool: (ToolRegistryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(320L)
            debouncedQuery = q
        }
    }
    val isSearching = debouncedQuery.isNotBlank()

    val searchResults = remember(debouncedQuery, starredOnly, favoriteIds, pinnedIds, recentIds) {
        val pool = if (starredOnly) ToolRegistry.allTools.filter { it.id in favoriteIds } else ToolRegistry.allTools
        if (debouncedQuery.isBlank()) {
            if (starredOnly) pool else emptyList()
        } else {
            val recentIdx = recentIds.withIndex().associate { it.value to it.index }
            pool.mapNotNull { tool ->
                val isPinned = tool.id in pinnedIds ||
                    (tool.id == "transfer_hub" && "transfer" in pinnedIds) ||
                    (tool.id == "apps_store" && "apps" in pinnedIds)
                val score = tool.searchScore(
                    normalizedQuery = debouncedQuery,
                    isPinned = isPinned,
                    isFavorite = tool.id in favoriteIds,
                    recentRankIndex = recentIdx[tool.id] ?: -1
                )
                if (score > 0) tool to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
    }

    val advancedIds = remember {
        setOf(
            DirectoryHubGroupId.PC_TOOLS,
            DirectoryHubGroupId.SHIZUKU_TOOLS,
            DirectoryHubGroupId.ROOT_TOOLS
        )
    }
    val coreGroups = remember {
        DirectoryCatalog.hubGroups.filterNot { it.id in advancedIds }
    }
    val advancedGroups = remember {
        DirectoryCatalog.hubGroups.filter { it.id in advancedIds }
    }
    val advancedToolCount = remember(advancedGroups) {
        advancedGroups.sumOf { DirectoryCatalog.toolsForGroup(it.id).size }
    }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "All tools",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.4).sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    modifier = Modifier.testTag("tools_hub_title")
                )
                if (starredOnly) {
                    Surface(
                        shape = CircleShape,
                        color = ObsidianPalette.Surface,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onToggleStarredOnly)
                            .testTag("tools_starred_back_to_all")
                    ) {
                        Text(
                            text = "All categories",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ObsidianPalette.NavSelected,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            ToolsDirectorySearchBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = "Search ${ToolRegistry.allTools.size} tools",
                modifier = Modifier.testTag("tools_dir_search_field")
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("tools_directory_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!isSearching && !starredOnly) {
                items(
                    items = coreGroups,
                    key = { "hub_group_${it.id.name}" }
                ) { group ->
                    DirectoryHubGroupCard(
                        group = group,
                        accent = hubGroupAccentColor(group.id),
                        reduceAnimations = reduceAnimations,
                        onClick = { onSelectGroup(group) },
                        modifier = Modifier.testTag("tools_hub_card_${group.id.name.lowercase()}")
                    )
                }

                item(key = "advanced_lab_toggle") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { advancedExpanded = !advancedExpanded }
                            .testTag("tools_advanced_lab_toggle")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianPalette.CatPro.copy(alpha = 0.16f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Security,
                                        contentDescription = null,
                                        tint = ObsidianPalette.CatPro,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Advanced Lab",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ObsidianPalette.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "PC, USB, Shizuku & Root tools · $advancedToolCount tools",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ObsidianPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (advancedExpanded) "Collapse Advanced Lab" else "Expand Advanced Lab",
                                tint = ObsidianPalette.TextSecondary
                            )
                        }
                    }
                }

                if (advancedExpanded) {
                    items(
                        items = advancedGroups,
                        key = { "hub_adv_${it.id.name}" }
                    ) { group ->
                        DirectoryHubGroupCard(
                            group = group,
                            accent = hubGroupAccentColor(group.id),
                            reduceAnimations = reduceAnimations,
                            onClick = { onSelectGroup(group) },
                            modifier = Modifier
                                .padding(start = 10.dp)
                                .testTag("tools_hub_card_${group.id.name.lowercase()}")
                        )
                    }
                }
            } else {
                item(key = "search_starred_filter") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SemanticFilterPill(
                            label = "Starred",
                            selected = starredOnly,
                            accent = ObsidianPalette.StarGold,
                            showStar = true,
                            count = favoriteIds.size,
                            onClick = onToggleStarredOnly
                        )
                        if (searchResults.isNotEmpty()) {
                            Text(
                                text = "${searchResults.size} ${if (searchResults.size == 1) "tool" else "tools"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = ObsidianPalette.TextMuted
                            )
                        }
                    }
                }

                if (searchResults.isEmpty()) {
                    item(key = "tools_empty_state") {
                        CleanEmptyState(
                            icon = if (starredOnly && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                            title = if (starredOnly && !isSearching) "No starred tools yet" else "No matching tools",
                            subtitle = if (starredOnly && !isSearching) {
                                "Tap the star icon on any tool to keep it handy."
                            } else {
                                "Try another keyword or clear your search."
                            }
                        )
                    }
                } else {
                    item(key = "search_results_card") {
                        GroupedToolListCard(
                            tools = searchResults,
                            favoriteIds = favoriteIds,
                            onOpenTool = onOpenTool,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTool = onLongPressTool,
                            rowTagPrefix = "tools_dir_row"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PcToolsSubScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    favoriteIds: Set<String>,
    pinnedIds: Set<String>,
    recentIds: List<String>,
    reduceAnimations: Boolean,
    onBack: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressTool: (ToolRegistryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(260L)
            debouncedQuery = q
        }
    }
    val isSearching = debouncedQuery.isNotBlank()

    val searchMatches = remember(debouncedQuery, favoriteIds, pinnedIds, recentIds) {
        if (debouncedQuery.isBlank()) emptyList()
        else {
            val recentIdx = recentIds.withIndex().associate { it.value to it.index }
            DirectoryCatalog.toolsForGroup(DirectoryHubGroupId.PC_TOOLS).mapNotNull { tool ->
                val isPinned = tool.id in pinnedIds
                val score = tool.searchScore(
                    normalizedQuery = debouncedQuery,
                    isPinned = isPinned,
                    isFavorite = tool.id in favoriteIds,
                    recentRankIndex = recentIdx[tool.id] ?: -1
                )
                if (score > 0) tool to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        SubScreenTopHeader(
            title = "PC tools",
            onBack = onBack,
            backTag = "pc_tools_back_btn"
        )

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            ToolsDirectorySearchBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = "Search PC tools",
                modifier = Modifier.testTag("pc_tools_search_field")
            )
        }

        val usbAccent = ObsidianPalette.CatNetwork
        val controlAccent = ObsidianPalette.CatDevice
        val boardsAccent = ObsidianPalette.CatStorage

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("pc_tools_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isSearching) {
                if (searchMatches.isEmpty()) {
                    item(key = "pc_search_empty") {
                        CleanEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "No matching PC tools",
                            subtitle = "Try 'usb', 'boot', 'serial', 'esp32', 'monitor', or 'screen'."
                        )
                    }
                } else {
                    item(key = "pc_search_results") {
                        GroupedToolListCard(
                            tools = searchMatches,
                            favoriteIds = favoriteIds,
                            onOpenTool = onOpenTool,
                            onToggleFavorite = onToggleFavorite,
                            onLongPressTool = onLongPressTool,
                            rowTagPrefix = "pc_tool_search_row"
                        )
                    }
                }
            } else {
                DirectoryCatalog.pcSections.forEachIndexed { secIdx, section ->
                    item(key = "pc_hdr_${section.tone.name}") {
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            ),
                            color = ObsidianPalette.NavSelected,
                            modifier = Modifier.padding(
                                start = 2.dp,
                                top = if (secIdx == 0) 0.dp else 6.dp,
                                bottom = 2.dp
                            )
                        )
                    }
                    val badgeAccent = when (section.tone) {
                        PcSectionTone.USB_DRIVE -> usbAccent
                        PcSectionTone.CONTROL_PC -> controlAccent
                        PcSectionTone.BOARDS -> boardsAccent
                    }
                    items(
                        items = section.items,
                        key = { "pc_item_${it.toolId}" }
                    ) { spec ->
                        val registryEntry = remember(spec.toolId) { ToolRegistry.findById(spec.toolId) }
                        NumberedDirectoryToolCard(
                            number = spec.number,
                            title = spec.title,
                            subtitle = spec.subtitle,
                            accent = badgeAccent,
                            reduceAnimations = reduceAnimations,
                            onClick = { registryEntry?.let(onOpenTool) },
                            onLongClick = { registryEntry?.let(onLongPressTool) },
                            modifier = Modifier.testTag("pc_tool_card_${spec.toolId}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuToolsSubScreen(
    shizukuStatus: ShizukuStatus,
    moreExpanded: Boolean,
    favoriteIds: Set<String>,
    reduceAnimations: Boolean,
    onToggleMoreExpanded: () -> Unit,
    onBack: () -> Unit,
    onSetupOrAllow: () -> Unit,
    onOpenWhatIsShizuku: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressTool: (ToolRegistryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDroidHubColors.current.isDark
    val isReady = shizukuStatus == ShizukuStatus.READY
    val bannerBorderColor = if (isReady) ObsidianPalette.CatBattery else ObsidianPalette.StarGold
    val buttonContentColor = if (isDark) ObsidianPalette.Background else Color.White

    val moreTools = remember {
        DirectoryCatalog.shizukuMoreToolIds.mapNotNull { ToolRegistry.findById(it) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        SubScreenTopHeader(
            title = "Shizuku tools",
            onBack = onBack,
            backTag = "shizuku_tools_back_btn"
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("shizuku_tools_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "shizuku_status_banner") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = ObsidianPalette.Surface,
                    border = BorderStroke(1.5.dp, bannerBorderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shizuku_setup_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = when (shizukuStatus) {
                                    ShizukuStatus.READY -> "Shizuku ready"
                                    ShizukuStatus.PERMISSION_REQUIRED -> "Permission needed"
                                    ShizukuStatus.NOT_INSTALLED, ShizukuStatus.NOT_RUNNING -> "Setup needed"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                ),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = when (shizukuStatus) {
                                    ShizukuStatus.READY -> "Shizuku is active. Extra controls work without root."
                                    ShizukuStatus.PERMISSION_REQUIRED -> "Allow Shizuku once to use these tools."
                                    ShizukuStatus.NOT_INSTALLED, ShizukuStatus.NOT_RUNNING -> "Start Shizuku once to use these tools."
                                },
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                                color = ObsidianPalette.TextSecondary
                            )
                        }

                        if (!isReady) {
                            Button(
                                onClick = onSetupOrAllow,
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ObsidianPalette.NavSelected,
                                    contentColor = buttonContentColor
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("shizuku_setup_action_btn")
                            ) {
                                Text(
                                    text = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Allow Shizuku" else "Set up Shizuku",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onSetupOrAllow,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ObsidianPalette.CatBattery),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("shizuku_recheck_btn")
                            ) {
                                Text(
                                    text = "Recheck status",
                                    color = ObsidianPalette.CatBattery,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }

            items(
                items = DirectoryCatalog.shizukuFeaturedTools,
                key = { "shizuku_featured_${it.toolId}" }
            ) { spec ->
                val registryEntry = remember(spec.toolId) { ToolRegistry.findById(spec.toolId) }
                NumberedDirectoryToolCard(
                    number = spec.number,
                    title = spec.title,
                    subtitle = spec.subtitle,
                    accent = ObsidianPalette.CatPro,
                    reduceAnimations = reduceAnimations,
                    onClick = { registryEntry?.let(onOpenTool) },
                    onLongClick = { registryEntry?.let(onLongPressTool) },
                    modifier = Modifier.testTag("shizuku_tool_card_${spec.toolId}")
                )
            }

            item(key = "what_is_shizuku_link") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    TextButton(
                        onClick = onOpenWhatIsShizuku,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("what_is_shizuku_btn")
                    ) {
                        Text(
                            text = "What is Shizuku?",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.5.sp
                            ),
                            color = ObsidianPalette.NavSelected
                        )
                    }
                }
            }

            if (moreTools.isNotEmpty()) {
                item(key = "more_shizuku_toggle") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onToggleMoreExpanded)
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .testTag("shizuku_more_tools_toggle"),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (moreExpanded) "Hide extra Shizuku tools" else "More Shizuku tools (${moreTools.size})",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ObsidianPalette.TextSecondary
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (moreExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = ObsidianPalette.TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        AnimatedVisibility(visible = moreExpanded) {
                            GroupedToolListCard(
                                tools = moreTools,
                                favoriteIds = favoriteIds,
                                onOpenTool = onOpenTool,
                                onToggleFavorite = onToggleFavorite,
                                onLongPressTool = onLongPressTool,
                                rowTagPrefix = "shizuku_extra_row"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectoryGroupSubScreen(
    groupSpec: DirectoryHubGroupSpec,
    query: String,
    onQueryChange: (String) -> Unit,
    starredOnly: Boolean,
    onToggleStarredOnly: () -> Unit,
    rootEnv: RootEnvironmentInfo,
    isCheckingRoot: Boolean,
    onRecheckRoot: () -> Unit,
    onOpenRootManager: () -> Unit,
    favoriteIds: Set<String>,
    pinnedIds: Set<String>,
    recentIds: List<String>,
    onBack: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onLongPressTool: (ToolRegistryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = hubGroupAccentColor(groupSpec.id)
    val baseTools = remember(groupSpec.id) { DirectoryCatalog.toolsForGroup(groupSpec.id) }
    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(260L)
            debouncedQuery = q
        }
    }
    val isSearching = debouncedQuery.isNotBlank()

    val filteredTools = remember(baseTools, debouncedQuery, starredOnly, favoriteIds, pinnedIds, recentIds) {
        val starredPool = if (starredOnly) baseTools.filter { it.id in favoriteIds } else baseTools
        if (debouncedQuery.isBlank()) {
            starredPool
        } else {
            val recentIdx = recentIds.withIndex().associate { it.value to it.index }
            starredPool.mapNotNull { tool ->
                val isPinned = tool.id in pinnedIds
                val score = tool.searchScore(
                    normalizedQuery = debouncedQuery,
                    isPinned = isPinned,
                    isFavorite = tool.id in favoriteIds,
                    recentRankIndex = recentIdx[tool.id] ?: -1
                )
                if (score > 0) tool to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
    }

    val groupedSections = remember(filteredTools, isSearching) {
        if (isSearching) {
            listOf("Results" to filteredTools)
        } else {
            val order = filteredTools.map { it.subCategory }.distinct()
            order.mapNotNull { sub ->
                val items = filteredTools.filter { it.subCategory == sub }
                if (items.isEmpty()) null else sub to items
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        SubScreenTopHeader(
            title = groupSpec.title,
            onBack = onBack,
            backTag = "group_back_btn"
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ToolsDirectorySearchBar(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = "Search ${groupSpec.title.lowercase()}",
                modifier = Modifier.testTag("group_search_field")
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SemanticFilterPill(
                    label = "Starred",
                    selected = starredOnly,
                    accent = ObsidianPalette.StarGold,
                    showStar = true,
                    count = baseTools.count { it.id in favoriteIds },
                    onClick = onToggleStarredOnly,
                    modifier = Modifier.testTag("group_starred_pill")
                )
                Text(
                    text = "${filteredTools.size} ${if (filteredTools.size == 1) "tool" else "tools"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ObsidianPalette.TextMuted
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("group_tools_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (groupSpec.id == DirectoryHubGroupId.ROOT_TOOLS && !rootEnv.isGranted) {
                item(key = "root_setup_notice") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.5.dp, ObsidianPalette.CatRoot),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Rooted phones only",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = ObsidianPalette.TextPrimary
                            )
                            Text(
                                text = "Grant superuser permission in Magisk, KernelSU, or APatch to run root tools.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ObsidianPalette.TextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onRecheckRoot,
                                    enabled = !isCheckingRoot,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ObsidianPalette.CatRoot,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Text(
                                        text = if (isCheckingRoot) "Checking..." else "Check root",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = onOpenRootManager,
                                    shape = CircleShape,
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Manager")
                                }
                            }
                        }
                    }
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "group_empty") {
                    CleanEmptyState(
                        icon = if (starredOnly && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                        title = if (starredOnly && !isSearching) "No starred tools here" else "No matching tools",
                        subtitle = if (starredOnly && !isSearching) {
                            "Tap the star icon on a tool to save it here."
                        } else {
                            "Try another keyword or clear filters."
                        }
                    )
                }
            } else {
                groupedSections.forEach { (sectionTitle, tools) ->
                    item(key = "grp_sec_${groupSpec.id.name}_$sectionTitle") {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            if (groupedSections.size > 1) {
                                Text(
                                    text = sectionTitle,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    ),
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            GroupedToolListCard(
                                tools = tools,
                                favoriteIds = favoriteIds,
                                onOpenTool = onOpenTool,
                                onToggleFavorite = onToggleFavorite,
                                onLongPressTool = onLongPressTool,
                                rowTagPrefix = "group_tool_row"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubScreenTopHeader(
    title: String,
    onBack: () -> Unit,
    backTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(backTag)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = ObsidianPalette.TextPrimary
            )
        }
        Spacer(Modifier.width(2.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp,
                letterSpacing = (-0.3).sp
            ),
            color = ObsidianPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DirectoryHubGroupCard(
    group: DirectoryHubGroupSpec,
    accent: Color,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(18.dp)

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
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = palette.iconBoxAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = group.badgeText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (group.badgeText.length > 1) 14.5.sp else 17.sp,
                        letterSpacing = (-0.2).sp
                    ),
                    color = accent,
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = group.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = group.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp
                    ),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumberedDirectoryToolCard(
    number: Int,
    title: String,
    subtitle: String,
    accent: Color,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = "Tool info for $title"
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = palette.iconBoxAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = accent
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp
                    ),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhatIsShizukuBottomSheet(
    shizukuStatus: ShizukuStatus,
    onDismiss: () -> Unit,
    onOpenSetupGuide: () -> Unit,
    onLaunchOrRequestShizuku: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianPalette.SurfaceElevated,
        contentColor = ObsidianPalette.TextPrimary
    ) {
        SyncModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProCategoryIconBadge(
                    icon = Icons.Rounded.Security,
                    accent = ObsidianPalette.CatPro,
                    containerSize = 44.dp,
                    iconSize = 22.dp,
                    cornerRadius = 14.dp
                )
                Column {
                    Text(
                        text = "What is Shizuku?",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = "Extra phone control with no root",
                        style = MaterialTheme.typography.bodySmall,
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            Text(
                text = "Shizuku is a trusted free Android utility that safely shares system permissions with A2Z DroidHub using Wireless Debugging — no rooting or unlocking bootloader required.",
                style = MaterialTheme.typography.bodyMedium,
                color = ObsidianPalette.TextSecondary
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ObsidianPalette.Surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "How it works:",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary
                    )
                    Text(
                        text = "1. Install the official Shizuku app.\n2. Start it once with Wireless Debugging (Android 11+) or a PC.\n3. Allow A2Z DroidHub to unlock App remover, App internet control, Silent installer, and Display tweaks.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenSetupGuide,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Setup guide")
                }
                if (shizukuStatus != ShizukuStatus.READY) {
                    Button(
                        onClick = onLaunchOrRequestShizuku,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ObsidianPalette.HeroCard,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) "Allow now" else "Open Shizuku",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun hubGroupAccentColor(id: DirectoryHubGroupId): Color = when (id) {
    DirectoryHubGroupId.PC_TOOLS -> ObsidianPalette.CatNetwork
    DirectoryHubGroupId.MY_DEVICE -> ObsidianPalette.CatDevice
    DirectoryHubGroupId.FILES_AND_SHARE -> ObsidianPalette.CatTransfer
    DirectoryHubGroupId.INTERNET_AND_PRIVACY -> ObsidianPalette.CatApps
    DirectoryHubGroupId.APPS -> ObsidianPalette.CatPro
    DirectoryHubGroupId.MEDIA -> ObsidianPalette.CatMedia
    DirectoryHubGroupId.GAMING_AND_AUTO -> ObsidianPalette.CatStorage
    DirectoryHubGroupId.SHIZUKU_TOOLS -> ObsidianPalette.CatPro
    DirectoryHubGroupId.ROOT_TOOLS -> ObsidianPalette.CatRoot
    DirectoryHubGroupId.MORE -> ObsidianPalette.CatUtilities
}

@Composable
internal fun ToolsDirectorySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    var textFieldValue by remember {
        mutableStateOf(
            androidx.compose.ui.text.input.TextFieldValue(
                text = query,
                selection = androidx.compose.ui.text.TextRange(query.length)
            )
        )
    }
    val pendingDispatched = remember { ArrayDeque<String>() }
    var lastObservedExternal by remember { mutableStateOf(query) }

    if (query != lastObservedExternal) {
        lastObservedExternal = query
        val matchIdx = pendingDispatched.indexOf(query)
        if (matchIdx >= 0) {
            repeat(matchIdx + 1) { pendingDispatched.removeFirst() }
        } else if (query != textFieldValue.text) {
            pendingDispatched.clear()
            textFieldValue = androidx.compose.ui.text.input.TextFieldValue(
                text = query,
                selection = androidx.compose.ui.text.TextRange(query.length)
            )
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search tools",
                tint = ObsidianPalette.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (textFieldValue.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = ObsidianPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = textFieldValue,
                    onValueChange = { next ->
                        val textChanged = next.text != textFieldValue.text
                        textFieldValue = next
                        if (textChanged) {
                            pendingDispatched.addLast(next.text)
                            while (pendingDispatched.size > 32) {
                                pendingDispatched.removeFirst()
                            }
                            onQueryChange(next.text)
                        }
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(ObsidianPalette.CatTransfer),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (textFieldValue.text.isNotEmpty()) {
                IconButton(
                    onClick = {
                        pendingDispatched.clear()
                        textFieldValue = androidx.compose.ui.text.input.TextFieldValue("")
                        onQueryChange("")
                    },
                    modifier = Modifier.testTag("search_clear_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SemanticFilterPill(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int = 0,
    showStar: Boolean = false
) {
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(
                indication = androidx.compose.material3.ripple(),
                interactionSource = null,
                onClick = onClick
            ),
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.16f) else ObsidianPalette.Surface,
        border = null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showStar) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (selected) accent else ObsidianPalette.StarGold.copy(alpha = 0.7f),
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = if (count > 0) "$label ($count)" else label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.sp
                ),
                color = if (selected) accent else ObsidianPalette.TextSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun CategoryDirectorySectionHeader(
    category: ToolCategory,
    toolCount: Int,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(category)
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        ProCategoryIconBadge(
            icon = dashboardCategoryIcon(category),
            accent = accent,
            containerSize = 30.dp,
            iconSize = 16.dp,
            cornerRadius = 9.dp
        )
        Text(
            text = category.title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp
            ),
            color = ObsidianPalette.CatTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = CircleShape,
            color = ObsidianPalette.CountPillBg,
            border = null
        ) {
            Text(
                text = "$toolCount",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = ObsidianPalette.CountPillText,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
            )
        }
    }
}
