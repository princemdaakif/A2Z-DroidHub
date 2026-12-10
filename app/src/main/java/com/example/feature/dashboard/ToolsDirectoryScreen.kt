package com.example.feature.dashboard

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.feature.root.RootAccessState
import com.example.feature.root.RootEnvironmentInfo
import com.example.feature.root.RootManager
import com.example.feature.shizuku.ShizukuManager
import com.example.feature.shizuku.ShizukuStatus
import com.example.feature.tools.ToolCategory
import kotlinx.coroutines.launch

private const val CATEGORY_FILTER_ALL = "ALL"

enum class ToolAccessSection(
    val title: String,
    val subtitle: String,
    val tier: ToolTier,
    val accent: Color
) {
    NORMAL("Normal", "No Root Needed", ToolTier.FREE, ObsidianPalette.CatBattery),
    SHIZUKU("Shizuku", "No-Root ADB Pro", ToolTier.PRO, ObsidianPalette.CatPro),
    ROOT("Root", "Superuser & LSPosed", ToolTier.ROOT, ObsidianPalette.CatRoot)
}

/**
 * Dedicated "All Tools" tab organized into THREE clear access sections:
 * - Normal (No Root Needed)
 * - Shizuku (No-Root ADB Pro) with live Shizuku Status Banner
 * - Root (Superuser & LSPosed) with live Root Environment Card & Re-check button
 * Keeps category chips, Starred toggle, and instant across-all-3-sections search.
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

    var accessSection by rememberSaveable {
        mutableStateOf(
            when (initialFilterKey?.uppercase()) {
                "SHIZUKU", "PRO_SHIZUKU" -> ToolAccessSection.SHIZUKU
                "ROOT", "ROOT_SUPERUSER" -> ToolAccessSection.ROOT
                else -> ToolAccessSection.NORMAL
            }
        )
    }
    var selectedCategoryKey by rememberSaveable {
        mutableStateOf(
            when {
                initialFilterKey.isNullOrBlank() ||
                    initialFilterKey.equals("STARRED", true) ||
                    initialFilterKey.equals("SHIZUKU", true) ||
                    initialFilterKey.equals("ROOT", true) -> CATEGORY_FILTER_ALL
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
    var isRecheckingRoot by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        ShizukuManager.refreshStatus(context)
        if (rootEnv.lastCheckedMs == 0L) {
            RootManager.refreshRootStatus(context, forceNewShell = false)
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
                    accessSection = ToolAccessSection.SHIZUKU
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                "ROOT", "ROOT_SUPERUSER" -> {
                    accessSection = ToolAccessSection.ROOT
                    selectedCategoryKey = CATEGORY_FILTER_ALL
                }
                else -> {
                    val cat = ToolCategory.entries.firstOrNull { it.name.equals(initialFilterKey, true) }
                    if (cat == ToolCategory.PRO_SHIZUKU) accessSection = ToolAccessSection.SHIZUKU
                    else if (cat == ToolCategory.ROOT_SUPERUSER) accessSection = ToolAccessSection.ROOT
                    selectedCategoryKey = initialFilterKey
                }
            }
        }
    }

    LaunchedEffect(accessSection, selectedCategoryKey, starredOnly) {
        listState.scrollToItem(0)
    }

    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val isSearching = normalizedQuery.isNotBlank()

    val sectionTools = remember(accessSection) {
        ToolRegistry.allTools.filter { it.tier == accessSection.tier }
    }

    val availableCategories = remember(sectionTools) {
        ToolCategory.entries.filter { cat -> sectionTools.any { it.category == cat } }
    }

    val selectedCategory: ToolCategory? = remember(selectedCategoryKey, availableCategories) {
        availableCategories.firstOrNull { it.name == selectedCategoryKey }
    }

    val filteredTools: List<ToolRegistryEntry> = remember(
        sectionTools,
        selectedCategory,
        starredOnly,
        normalizedQuery,
        searchAllSections,
        state.favoriteToolIds
    ) {
        val basePool = if (isSearching && searchAllSections) {
            ToolRegistry.allTools
        } else {
            val byCat = if (selectedCategory != null) {
                sectionTools.filter { it.category == selectedCategory }
            } else {
                sectionTools
            }
            byCat
        }
        val byStar = if (starredOnly) basePool.filter { it.id in state.favoriteToolIds } else basePool
        if (!isSearching) byStar else byStar.filter { it.matchesQuery(normalizedQuery) }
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

    val sectionCounts = remember {
        ToolAccessSection.entries.associateWith { sec ->
            ToolRegistry.allTools.count { it.tier == sec.tier }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        // Compact Header + Search Pill + 3-Mode Access Segmented Switcher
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
                        color = ObsidianPalette.TextPrimary
                    )
                    Surface(
                        shape = CircleShape,
                        color = accessSection.accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accessSection.accent.copy(alpha = 0.30f))
                    ) {
                        Text(
                            text = "${filteredTools.size} tools",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = accessSection.accent,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Text(
                    text = "Hold for info",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = ObsidianPalette.TextMuted
                )
            }

            ToolsDirectorySearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search across Normal, Shizuku & Root tools...",
                modifier = Modifier.testTag("tools_dir_search_field")
            )

            // Prominent 3-mode Segmented Switcher: Normal | Shizuku | Root
            AccessSectionSegmentedSwitcher(
                selected = accessSection,
                counts = sectionCounts,
                onSelect = { newSection ->
                    if (accessSection != newSection) {
                        accessSection = newSection
                        selectedCategoryKey = CATEGORY_FILTER_ALL
                    }
                }
            )
        }

        // Scrollable Body with Sticky Category Chips + Section Banner + Tools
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
                                        count = sectionTools.count { it.id in state.favoriteToolIds },
                                        onClick = { starredOnly = !starredOnly },
                                        modifier = Modifier.testTag("tools_chip_starred")
                                    )
                                }
                                if (availableCategories.size > 1) {
                                    item(key = "chip_all") {
                                        SemanticFilterPill(
                                            label = "All ${accessSection.title}",
                                            selected = selectedCategoryKey == CATEGORY_FILTER_ALL,
                                            accent = accessSection.accent,
                                            onClick = { selectedCategoryKey = CATEGORY_FILTER_ALL },
                                            modifier = Modifier.testTag("tools_chip_all")
                                        )
                                    }
                                    items(availableCategories, key = { "chip_${it.name}" }) { cat ->
                                        SemanticFilterPill(
                                            label = shortCategoryLabel(cat),
                                            selected = selectedCategoryKey == cat.name,
                                            accent = categoryAccentColor(cat),
                                            onClick = { selectedCategoryKey = cat.name },
                                            modifier = Modifier.testTag("tools_chip_${cat.name.lowercase()}")
                                        )
                                    }
                                }
                            }
                        } else {
                            // Search Scope Switcher: All 3 Sections vs Current Section
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item(key = "search_scope_all") {
                                    SemanticFilterPill(
                                        label = "All Sections (Normal + Shizuku + Root)",
                                        selected = searchAllSections,
                                        accent = ObsidianPalette.CatTransfer,
                                        onClick = { searchAllSections = true },
                                        modifier = Modifier.testTag("search_scope_all_pill")
                                    )
                                }
                                item(key = "search_scope_cur") {
                                    SemanticFilterPill(
                                        label = "${accessSection.title} Only",
                                        selected = !searchAllSections,
                                        accent = accessSection.accent,
                                        onClick = { searchAllSections = false },
                                        modifier = Modifier.testTag("search_scope_cur_pill")
                                    )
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

            // Section Status Banner when NOT searching
            if (!isSearching) {
                when (accessSection) {
                    ToolAccessSection.SHIZUKU -> {
                        item(key = "shizuku_status_banner") {
                            ShizukuAccessStatusBanner(
                                status = shizukuStatus,
                                onRequestPermission = { ShizukuManager.requestPermission() },
                                onOpenShizukuApp = {
                                    val launch = context.packageManager.getLaunchIntentForPackage(ShizukuManager.SHIZUKU_PACKAGE)
                                    if (launch != null) {
                                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(launch) }
                                    } else {
                                        ToolRegistry.findById("pro_tutorials")?.let(onOpenTool)
                                    }
                                },
                                onOpenSetupGuide = {
                                    ToolRegistry.findById("pro_tutorials")?.let(onOpenTool)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                    ToolAccessSection.ROOT -> {
                        item(key = "root_env_card") {
                            RootEnvironmentStatusCard(
                                rootEnv = rootEnv,
                                isChecking = isRecheckingRoot,
                                onRequestRecheck = {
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
                    ToolAccessSection.NORMAL -> Unit
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "tools_empty_state") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                        CleanEmptyState(
                            icon = if (starredOnly && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                            title = if (starredOnly && !isSearching) "No starred tools in ${accessSection.title}" else "No matching tools",
                            subtitle = if (starredOnly && !isSearching) {
                                "Tap the star icon on any tool to pin it to your favorites."
                            } else {
                                "Try another keyword or switch access mode above."
                            }
                        )
                    }
                }
            } else if (isSearching) {
                // Grouped Search Results across All 3 Modes (or current mode)
                val sectionsToShow = if (searchAllSections) {
                    ToolAccessSection.entries.mapNotNull { sec ->
                        val items = filteredTools.filter { it.tier == sec.tier }
                        if (items.isEmpty()) null else sec to items
                    }
                } else {
                    listOf(accessSection to filteredTools)
                }

                sectionsToShow.forEach { (sec, tools) ->
                    item(key = "search_sec_${sec.name}") {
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
                                    text = "${sec.title} · ${sec.subtitle}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp
                                    ),
                                    color = sec.accent
                                )
                                Text(
                                    text = "${tools.size}",
                                    style = MaterialTheme.typography.labelSmall,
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
                // Grouped category-wise directory inside the selected Access Section
                groupedCategories.forEach { (cat, tools) ->
                    item(key = "cat_group_${accessSection.name}_${cat.name}") {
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
                // Single category (e.g. Root & LSPosed, or filtered Normal/Shizuku category) -> sub-category groups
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
                        listOf(accessSection.title to filteredTools)
                    }
                }

                subGroups.forEach { (subName, subTools) ->
                    item(key = "sub_group_${accessSection.name}_$subName") {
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
                                    color = selectedCategory?.let(::categoryAccentColor) ?: accessSection.accent
                                )
                                Text(
                                    text = "${subTools.size}",
                                    style = MaterialTheme.typography.labelSmall,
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
private fun AccessSectionSegmentedSwitcher(
    selected: ToolAccessSection,
    counts: Map<ToolAccessSection, Int>,
    onSelect: (ToolAccessSection) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tools_access_segmented_switcher")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ToolAccessSection.entries.forEach { section ->
                val isSelected = selected == section
                val count = counts[section] ?: 0
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(section) }
                        .testTag("access_tab_${section.name.lowercase()}"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) section.accent.copy(alpha = 0.18f) else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, section.accent.copy(alpha = 0.45f)) else null
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 7.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = "${section.title} ($count)",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = if (isSelected) section.accent else ObsidianPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = section.subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = if (isSelected) section.accent.copy(alpha = 0.85f) else ObsidianPalette.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShizukuAccessStatusBanner(
    status: ShizukuStatus,
    onRequestPermission: () -> Unit,
    onOpenShizukuApp: () -> Unit,
    onOpenSetupGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (title, subtitle, buttonText, accent) = when (status) {
        ShizukuStatus.READY -> Quad(
            "Shizuku Connected & Ready",
            "No-root ADB shell permissions are active for Debloater, App Freezer, Firewall & Doze controls.",
            "Guide",
            ObsidianPalette.CatBattery
        )
        ShizukuStatus.PERMISSION_REQUIRED -> Quad(
            "Shizuku Running — Grant Access",
            "Tap below to authorize A2Z DroidHub in Shizuku so ADB Pro tools can run.",
            "Grant",
            ObsidianPalette.CatStorage
        )
        ShizukuStatus.NOT_RUNNING -> Quad(
            "Shizuku Not Running",
            "Start Shizuku via Wireless Debugging (Android 11+) to unlock no-root ADB Pro tools.",
            "Open App",
            ObsidianPalette.CatPro
        )
        ShizukuStatus.NOT_INSTALLED -> Quad(
            "Shizuku Not Installed",
            "Install the free Shizuku app and pair with Wireless Debugging for no-root Pro tools.",
            "Setup Guide",
            ObsidianPalette.CatPro
        )
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("shizuku_status_banner"),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = if (status == ShizukuStatus.READY) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                accent = accent,
                containerSize = 40.dp,
                iconSize = 20.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = ObsidianPalette.TextSecondary
                )
            }
            FilledTonalButton(
                onClick = {
                    when (status) {
                        ShizukuStatus.PERMISSION_REQUIRED -> onRequestPermission()
                        ShizukuStatus.NOT_RUNNING -> onOpenShizukuApp()
                        ShizukuStatus.NOT_INSTALLED, ShizukuStatus.READY -> onOpenSetupGuide()
                    }
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = accent.copy(alpha = 0.16f),
                    contentColor = accent
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("shizuku_banner_action_btn")
            ) {
                Text(
                    text = buttonText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RootEnvironmentStatusCard(
    rootEnv: RootEnvironmentInfo,
    isChecking: Boolean,
    onRequestRecheck: () -> Unit,
    onOpenRootManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> ObsidianPalette.CatBattery
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> ObsidianPalette.CatStorage
        RootAccessState.NOT_ROOTED -> ObsidianPalette.CatRoot
    }
    val statusHeadline = when (rootEnv.accessState) {
        RootAccessState.ROOT_GRANTED -> "Root Granted · ${rootEnv.managerName}"
        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> "Root Detected · Grant Required"
        RootAccessState.NOT_ROOTED -> "Device Not Rooted (Preview Mode)"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("root_environment_card"),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.36f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ProCategoryIconBadge(
                    icon = when (rootEnv.accessState) {
                        RootAccessState.ROOT_GRANTED -> Icons.Rounded.CheckCircle
                        RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> Icons.Rounded.WarningAmber
                        RootAccessState.NOT_ROOTED -> Icons.Rounded.Shield
                    },
                    accent = accent,
                    containerSize = 40.dp,
                    iconSize = 20.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = statusHeadline,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = rootEnv.diagnosticNote,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = ObsidianPalette.TextSecondary
                    )
                }
            }

            // Live Chips: Manager Version, SELinux, Zygisk, LSPosed
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (rootEnv.managerVersion.isNotBlank()) {
                    ToolMicroTagChip(ToolMicroTag(rootEnv.managerVersion, accent))
                }
                if (rootEnv.selinuxMode.isNotBlank() && rootEnv.selinuxMode != "Unknown") {
                    ToolMicroTagChip(ToolMicroTag("SELinux: ${rootEnv.selinuxMode}"))
                }
                if (rootEnv.zygiskEnabled != null) {
                    ToolMicroTagChip(
                        ToolMicroTag(
                            if (rootEnv.zygiskEnabled) "Zygisk On" else "Zygisk Off",
                            if (rootEnv.zygiskEnabled) ObsidianPalette.CatBattery else null
                        )
                    )
                }
                if (rootEnv.lsposedInstalled) {
                    ToolMicroTagChip(ToolMicroTag(rootEnv.lsposedVariant, ObsidianPalette.CatPro))
                }
            }

            if (rootEnv.accessState != RootAccessState.ROOT_GRANTED) {
                Text(
                    text = "Tip: KernelSU & APatch hide `su` by default until you open KernelSU / APatch Manager -> Superuser tab and enable A2Z DroidHub.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = ObsidianPalette.TextMuted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onRequestRecheck,
                    enabled = !isChecking,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = accent.copy(alpha = 0.16f),
                        contentColor = accent
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("root_section_recheck_btn")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = accent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Request or re-check root access",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isChecking) "Checking..." else "Request / Re-check Root",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (rootEnv.detectedManagers.isNotEmpty() || rootEnv.lsposedInstalled) {
                    FilledTonalButton(
                        onClick = onOpenRootManager,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = ObsidianPalette.SurfaceElevated,
                            contentColor = ObsidianPalette.TextPrimary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("root_section_open_mgr_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HelpOutline,
                            contentDescription = "Open Root or LSPosed manager",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Manager",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

private data class Quad(
    val title: String,
    val subtitle: String,
    val action: String,
    val accent: Color
)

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
            .height(44.dp),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.GroupBorder)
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
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(17.dp)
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
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.20f) else ObsidianPalette.Surface,
        border = BorderStroke(
            width = 0.8.dp,
            color = if (selected) accent.copy(alpha = 0.50f) else ObsidianPalette.GroupBorder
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
            containerSize = 28.dp,
            iconSize = 15.dp,
            cornerRadius = 8.dp
        )
        Text(
            text = category.title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp
            ),
            color = ObsidianPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = CircleShape,
            color = accent.copy(alpha = 0.14f)
        ) {
            Text(
                text = "$toolCount",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}
