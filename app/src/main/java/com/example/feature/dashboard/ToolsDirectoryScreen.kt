package com.example.feature.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.feature.root.RootManager
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.tools.ToolCategory
import kotlinx.coroutines.launch

private const val CATEGORY_FILTER_ALL = "ALL"

/**
 * Dedicated "All Tools" tab featuring:
 * - Pro Access-Tier Switcher (`All` | `Normal` | `Shizuku` | `Root`) + `?` Compare Modes guide button
 * - Dynamic Contextual Mode Explainer Card (collapsible, live readiness actions)
 * - Sticky category pills + Starred toggle + across-all-modes instant search
 * - Elevated grouped tool lists with 120Hz LazyColumn scrolling & Hold-for-info sheet
 */
@OptIn(ExperimentalFoundationApi::class)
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

    var accessMode by rememberSaveable {
        mutableStateOf(
            when (initialFilterKey?.uppercase()) {
                "SHIZUKU", "PRO_SHIZUKU" -> AccessModeTab.SHIZUKU
                "ROOT", "ROOT_SUPERUSER" -> AccessModeTab.ROOT
                "NORMAL", "FREE" -> AccessModeTab.NORMAL
                else -> AccessModeTab.ALL
            }
        )
    }
    var selectedCategoryKey by rememberSaveable {
        mutableStateOf(
            when {
                initialFilterKey.isNullOrBlank() ||
                    initialFilterKey.equals("STARRED", true) ||
                    initialFilterKey.equals("SHIZUKU", true) ||
                    initialFilterKey.equals("ROOT", true) ||
                    initialFilterKey.equals("NORMAL", true) -> CATEGORY_FILTER_ALL
                else -> initialFilterKey
            }
        )
    }
    var starredOnly by rememberSaveable {
        mutableStateOf(initialFilterKey.equals("STARRED", ignoreCase = true))
    }
    var searchAllSections by rememberSaveable { mutableStateOf(true) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var infoSheetToolId by rememberSaveable { mutableStateOf<String?>(null) }
    var explainerCollapsed by rememberSaveable { mutableStateOf(false) }
    var showCompareModesSheet by remember { mutableStateOf(false) }
    var isRecheckingRoot by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ShizukuManager.refreshStatus(context) }
        }
        if (rootEnv.lastCheckedMs == 0L) {
            runCatching { RootManager.refreshRootStatus(context, forceNewShell = false) }
        }
    }

    LaunchedEffect(initialFilterKey) {
        if (!initialFilterKey.isNullOrBlank()) {
            when (initialFilterKey.uppercase()) {
                "STARRED" -> {
                    starredOnly = true
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                "SHIZUKU", "PRO_SHIZUKU" -> {
                    accessMode = AccessModeTab.SHIZUKU
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                "ROOT", "ROOT_SUPERUSER" -> {
                    accessMode = AccessModeTab.ROOT
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                "NORMAL", "FREE" -> {
                    accessMode = AccessModeTab.NORMAL
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                else -> {
                    val cat = ToolCategory.entries.firstOrNull { it.name.equals(initialFilterKey, true) }
                    accessMode = when (cat) {
                        ToolCategory.PRO_SHIZUKU -> AccessModeTab.SHIZUKU
                        ToolCategory.ROOT_SUPERUSER -> AccessModeTab.ROOT
                        else -> AccessModeTab.ALL
                    }
                    selectedCategoryKey = initialFilterKey
                }
            }
        }
    }

    LaunchedEffect(accessMode, selectedCategoryKey, starredOnly) {
        listState.scrollToItem(0)
    }

    var debouncedQuery by remember { mutableStateOf("") }
    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            debouncedQuery = ""
        } else {
            kotlinx.coroutines.delay(400L)
            debouncedQuery = q
        }
    }
    val normalizedQuery = debouncedQuery
    val isSearching = normalizedQuery.isNotBlank()

    val modePoolTools = remember(accessMode) {
        val tier = accessMode.tier
        if (tier == null) ToolRegistry.allTools
        else ToolRegistry.allTools.filter { it.tier == tier }
    }

    val availableCategories = remember(modePoolTools) {
        ToolCategory.entries.filter { cat -> modePoolTools.any { it.category == cat } }
    }

    val selectedCategory: ToolCategory? = remember(selectedCategoryKey, availableCategories) {
        availableCategories.firstOrNull { it.name == selectedCategoryKey }
    }

    val filteredTools: List<ToolRegistryEntry> = remember(
        modePoolTools,
        selectedCategory,
        starredOnly,
        normalizedQuery,
        searchAllSections,
        state.favoriteToolIds
    ) {
        val basePool = if (isSearching && searchAllSections) {
            ToolRegistry.allTools
        } else {
            if (selectedCategory != null) {
                modePoolTools.filter { it.category == selectedCategory }
            } else {
                modePoolTools
            }
        }
        val byStar = if (starredOnly) basePool.filter { it.id in state.favoriteToolIds } else basePool
        if (!isSearching) {
            byStar
        } else {
            val pinnedSet = settings.quickAccessIds.toSet()
            val recentIndexById = settings.recentToolIds.withIndex().associate { it.value to it.index }
            byStar.mapNotNull { tool ->
                val isPinned = tool.id in pinnedSet ||
                    (tool.id == "transfer_hub" && "transfer" in pinnedSet) ||
                    (tool.id == "apps_store" && "apps" in pinnedSet)
                val score = tool.searchScore(
                    normalizedQuery = normalizedQuery,
                    isPinned = isPinned,
                    isFavorite = tool.id in state.favoriteToolIds,
                    recentRankIndex = recentIndexById[tool.id] ?: -1
                )
                if (score > 0) tool to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
    }

    val groupedCategories: List<Pair<ToolCategory, List<ToolRegistryEntry>>> = remember(
        filteredTools,
        selectedCategory,
        isSearching,
        availableCategories
    ) {
        if (selectedCategory == null && !isSearching) {
            availableCategories.mapNotNull { cat ->
                val list = filteredTools.filter { it.category == cat }
                if (list.isEmpty()) null else cat to list
            }
        } else {
            emptyList()
        }
    }

    val groupedBySubCategory: List<Pair<String, List<ToolRegistryEntry>>> = remember(
        filteredTools,
        selectedCategory,
        isSearching
    ) {
        if (selectedCategory != null && !isSearching) {
            val subOrder = ToolRegistry.subCategoriesFor(selectedCategory)
            subOrder.mapNotNull { sub ->
                val items = filteredTools.filter { it.subCategory == sub }
                if (items.isEmpty()) null else sub to items
            }
        } else {
            emptyList()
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
            onOpenShizukuGuide = {
                ToolRegistry.findById("pro_tutorials")?.let(onOpenTool)
            }
        )
    }

    val modeCounts = remember {
        AccessModeTab.entries.associateWith { tab ->
            when (tab.tier) {
                null -> ToolRegistry.allTools.size
                else -> ToolRegistry.allTools.count { it.tier == tab.tier }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        // Compact Header + Search Pill + Pro Access-Tier Switcher
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                        text = "All Tools",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 21.sp,
                            letterSpacing = (-0.3).sp
                        ),
                        color = ObsidianPalette.CatTitle
                    )
                    Surface(
                        shape = CircleShape,
                        color = accessMode.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accessMode.accent.copy(alpha = 0.30f))
                    ) {
                        Text(
                            text = "${filteredTools.size} tools",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                fontFeatureSettings = "tnum"
                            ),
                            color = accessMode.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Hold for info",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = ObsidianPalette.TextMuted
                    )
                    ModesGuideHelpButton(
                        onClick = { showCompareModesSheet = true }
                    )
                }
            }

            ToolsDirectorySearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search across Normal, Shizuku & Root tools...",
                modifier = Modifier.testTag("tools_dir_search_field")
            )

            ProAccessTierSwitcher(
                selectedMode = accessMode,
                modeCounts = modeCounts,
                shizukuStatus = shizukuStatus,
                rootEnv = rootEnv,
                onSelectMode = { newMode ->
                    if (accessMode != newMode) {
                        accessMode = newMode
                        selectedCategoryKey = CATEGORY_FILTER_ALL
                    }
                },
                modifier = Modifier.testTag("tools_access_segmented_switcher")
            )
        }

        // Scrollable Body with Sticky Category Chips + Dynamic Mode Explainer + Tools
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("tools_directory_list"),
            contentPadding = PaddingValues(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            stickyHeader(key = "tools_sticky_filter_bar") {
                Surface(
                    color = ObsidianPalette.Background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isSearching) {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tools_filter_chips_row"),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item(key = "chip_starred") {
                                    SemanticFilterPill(
                                        label = "Starred",
                                        selected = starredOnly,
                                        accent = ObsidianPalette.StarGold,
                                        showStar = true,
                                        count = modePoolTools.count { it.id in state.favoriteToolIds },
                                        onClick = { starredOnly = !starredOnly },
                                        modifier = Modifier.testTag("tools_chip_starred")
                                    )
                                }
                                if (availableCategories.size > 1) {
                                    item(key = "chip_all") {
                                        SemanticFilterPill(
                                            label = if (accessMode == AccessModeTab.ALL) "All Categories" else "All ${accessMode.title}",
                                            selected = selectedCategoryKey == CATEGORY_FILTER_ALL,
                                            accent = accessMode.accent,
                                            onClick = { selectedCategoryKey = CATEGORY_FILTER_ALL },
                                            modifier = Modifier.testTag("tools_chip_all")
                                        )
                                    }
                                    items(availableCategories, key = { "chip_${it.name}" }) { cat ->
                                        val catCount = remember(cat, accessMode) {
                                            val list = ToolRegistry.toolsForCategory(cat)
                                            val tier = accessMode.tier
                                            if (tier == null) list.size else list.count { it.tier == tier }
                                        }
                                        SemanticFilterPill(
                                            label = shortCategoryLabel(cat),
                                            selected = selectedCategoryKey == cat.name,
                                            accent = categoryAccentColor(cat),
                                            count = catCount,
                                            onClick = { selectedCategoryKey = cat.name },
                                            modifier = Modifier.testTag("tools_chip_${cat.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item(key = "search_scope_all") {
                                    SemanticFilterPill(
                                        label = "All Modes (Normal + Shizuku + Root)",
                                        selected = searchAllSections,
                                        accent = ObsidianPalette.CatTransfer,
                                        onClick = { searchAllSections = true },
                                        modifier = Modifier.testTag("search_scope_all_pill")
                                    )
                                }
                                if (accessMode != AccessModeTab.ALL) {
                                    item(key = "search_scope_cur") {
                                        SemanticFilterPill(
                                            label = "${accessMode.title} Only",
                                            selected = !searchAllSections,
                                            accent = accessMode.accent,
                                            onClick = { searchAllSections = false },
                                            modifier = Modifier.testTag("search_scope_cur_pill")
                                        )
                                    }
                                }
                                item(key = "search_starred") {
                                    SemanticFilterPill(
                                        label = "Starred",
                                        selected = starredOnly,
                                        accent = ObsidianPalette.StarGold,
                                        showStar = true,
                                        onClick = { starredOnly = !starredOnly }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Dynamic Contextual Mode Explainer Card (when not searching)
            if (!isSearching) {
                item(key = "tools_mode_explainer_card") {
                    DynamicModeExplainerCard(
                        selectedMode = accessMode,
                        shizukuStatus = shizukuStatus,
                        rootEnv = rootEnv,
                        isCheckingRoot = isRecheckingRoot,
                        collapsed = explainerCollapsed,
                        reduceAnimations = reduceAnimations,
                        onToggleCollapsed = { explainerCollapsed = !explainerCollapsed },
                        onSelectMode = { newMode ->
                            if (accessMode != newMode) {
                                accessMode = newMode
                                selectedCategoryKey = CATEGORY_FILTER_ALL
                            }
                        },
                        onOpenCompareSheet = { showCompareModesSheet = true },
                        onSetupShizuku = { ToolRegistry.findById("pro_tutorials")?.let(onOpenTool) },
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
                        onOpenRootManager = { RootManager.openRootManagerOrLsposed(context) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "tools_empty_state") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                        CleanEmptyState(
                            icon = if (starredOnly && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                            title = if (starredOnly && !isSearching) "No starred tools in ${accessMode.title}" else "No matching tools",
                            subtitle = if (starredOnly && !isSearching) {
                                "Tap the star icon on any tool to pin it to your favorites."
                            } else {
                                "Try another keyword or switch access mode above."
                            }
                        )
                    }
                }
            } else if (isSearching) {
                val searchModes = if (searchAllSections || accessMode == AccessModeTab.ALL) {
                    listOf(AccessModeTab.NORMAL, AccessModeTab.SHIZUKU, AccessModeTab.ROOT).mapNotNull { tab ->
                        val items = filteredTools.filter { it.tier == tab.tier }
                        if (items.isEmpty()) null else tab to items
                    }
                } else {
                    listOf(accessMode to filteredTools)
                }

                searchModes.forEach { (tab, tools) ->
                    item(key = "search_sec_${tab.name}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${tab.title} · ${tab.subtitle}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp
                                    ),
                                    color = tab.accent
                                )
                                Text(
                                    text = "${tools.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = ObsidianPalette.TextMuted
                                )
                            }
                            GroupedToolListCard(
                                tools = tools,
                                favoriteIds = state.favoriteToolIds,
                                onOpenTool = { tool ->
                                    viewModel.recordToolOpened(tool.id)
                                    onOpenTool(tool)
                                },
                                onToggleFavorite = viewModel::toggleFavoriteTool,
                                onLongPressTool = { tool -> infoSheetToolId = tool.id },
                                rowTagPrefix = "tools_dir_row"
                            )
                        }
                    }
                }
            } else if (selectedCategory == null && availableCategories.size > 1) {
                groupedCategories.forEach { (cat, tools) ->
                    item(key = "cat_group_${accessMode.name}_${cat.name}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CategoryDirectorySectionHeader(
                                category = cat,
                                toolCount = tools.size,
                                modifier = Modifier.padding(top = 4.dp, start = 2.dp, end = 2.dp)
                            )
                            GroupedToolListCard(
                                tools = tools,
                                favoriteIds = state.favoriteToolIds,
                                onOpenTool = { tool ->
                                    viewModel.recordToolOpened(tool.id)
                                    onOpenTool(tool)
                                },
                                onToggleFavorite = viewModel::toggleFavoriteTool,
                                onLongPressTool = { tool -> infoSheetToolId = tool.id },
                                rowTagPrefix = "tools_dir_row"
                            )
                        }
                    }
                }
            } else {
                val subGroups = if (selectedCategory != null) {
                    groupedBySubCategory
                } else {
                    val onlyCat = availableCategories.firstOrNull()
                    if (onlyCat != null) {
                        val subOrder = ToolRegistry.subCategoriesFor(onlyCat)
                        subOrder.mapNotNull { sub ->
                            val items = filteredTools.filter { it.subCategory == sub }
                            if (items.isEmpty()) null else sub to items
                        }
                    } else {
                        listOf(accessMode.title to filteredTools)
                    }
                }

                subGroups.forEach { (subName, subTools) ->
                    item(key = "sub_group_${accessMode.name}_$subName") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = subName,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp
                                    ),
                                    color = selectedCategory?.let(::categoryAccentColor) ?: accessMode.accent
                                )
                                Text(
                                    text = "${subTools.size}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = ObsidianPalette.TextMuted
                                )
                            }
                            GroupedToolListCard(
                                tools = subTools,
                                favoriteIds = state.favoriteToolIds,
                                onOpenTool = { tool ->
                                    viewModel.recordToolOpened(tool.id)
                                    onOpenTool(tool)
                                },
                                onToggleFavorite = viewModel::toggleFavoriteTool,
                                onLongPressTool = { tool -> infoSheetToolId = tool.id },
                                rowTagPrefix = "tools_dir_row"
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ToolsDirectorySearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.ElevatedGroupBorder)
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
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = ObsidianPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(ObsidianPalette.CatTransfer),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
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

/**
 * Sleek, compact category filter pill with subtle filled active state in the category's accent color.
 */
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
        color = if (selected) accent.copy(alpha = 0.20f) else ObsidianPalette.Surface,
        border = BorderStroke(
            width = 0.8.dp,
            color = if (selected) accent.copy(alpha = 0.50f) else ObsidianPalette.ElevatedGroupBorder
        )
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
            border = BorderStroke(0.75.dp, ObsidianPalette.CountPillBorder)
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
