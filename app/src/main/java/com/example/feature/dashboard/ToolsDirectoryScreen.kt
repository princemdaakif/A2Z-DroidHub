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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.feature.tools.ToolCategory

private const val CATEGORY_FILTER_ALL = "ALL"

/**
 * Dedicated "All Tools" tab — calm, flagship grouped directory of all 109 tools.
 * Features sleek horizontal category chips, orthogonal quick-filter toggles
 * (All | Starred | No Root | Pro · Shizuku), plain-English search, grouped section
 * containers with inset dividers, and long-press Quick Tool Info bottom sheets.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolsDirectoryScreen(
    viewModel: DashboardViewModel,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    initialFilterKey: String? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()

    var selectedCategoryKey by rememberSaveable {
        mutableStateOf(
            when {
                initialFilterKey.isNullOrBlank() || initialFilterKey == "STARRED" -> CATEGORY_FILTER_ALL
                else -> initialFilterKey
            }
        )
    }
    var quickFilter by rememberSaveable {
        mutableStateOf(
            if (initialFilterKey == "STARRED") ToolQuickFilter.STARRED else ToolQuickFilter.ALL
        )
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var infoSheetToolId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(initialFilterKey) {
        if (!initialFilterKey.isNullOrBlank()) {
            if (initialFilterKey == "STARRED") {
                quickFilter = ToolQuickFilter.STARRED
                selectedCategoryKey = CATEGORY_FILTER_ALL
            } else {
                selectedCategoryKey = initialFilterKey
            }
        }
    }

    LaunchedEffect(selectedCategoryKey, quickFilter) {
        listState.scrollToItem(0)
    }

    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val isSearching = normalizedQuery.isNotBlank()

    val selectedCategory: ToolCategory? = remember(selectedCategoryKey) {
        ToolCategory.entries.firstOrNull { it.name == selectedCategoryKey }
    }

    val filteredTools: List<ToolRegistryEntry> = remember(
        selectedCategory,
        quickFilter,
        normalizedQuery,
        state.favoriteToolIds
    ) {
        val byCat = if (selectedCategory != null) {
            ToolRegistry.toolsForCategory(selectedCategory)
        } else {
            ToolRegistry.allTools
        }
        val byQuick = when (quickFilter) {
            ToolQuickFilter.ALL -> byCat
            ToolQuickFilter.STARRED -> byCat.filter { it.id in state.favoriteToolIds }
            ToolQuickFilter.NO_ROOT -> byCat.filter { it.tier != ToolTier.PRO }
            ToolQuickFilter.PRO_SHIZUKU -> byCat.filter { it.tier == ToolTier.PRO }
        }
        if (normalizedQuery.isBlank()) byQuick else byQuick.filter { it.matchesQuery(normalizedQuery) }
    }

    val groupedCategories: List<Pair<ToolCategory, List<ToolRegistryEntry>>> = remember(
        filteredTools,
        selectedCategory,
        isSearching
    ) {
        if (selectedCategory == null && !isSearching) {
            ToolCategory.entries.mapNotNull { cat ->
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        // Compact Header + Search Pill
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
                        color = ObsidianPalette.Surface,
                        border = BorderStroke(1.dp, ObsidianPalette.GroupBorder)
                    ) {
                        Text(
                            text = "${filteredTools.size} tools",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = ObsidianPalette.TextSecondary,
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
                placeholder = "Search any tool, e.g. 'block ads', 'clean junk', 'clone'...",
                modifier = Modifier.testTag("tools_dir_search_field")
            )
        }

        // Scrollable Body with Sticky Sleek Category Chips & Quick Filter Toggle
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
                            .padding(top = 2.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Horizontal Semantic Category Chips
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tools_filter_chips_row"),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item(key = "chip_all") {
                                SemanticFilterPill(
                                    label = "All",
                                    selected = selectedCategoryKey == CATEGORY_FILTER_ALL,
                                    accent = ObsidianPalette.CatTransfer,
                                    onClick = { selectedCategoryKey = CATEGORY_FILTER_ALL },
                                    modifier = Modifier.testTag("tools_chip_all")
                                )
                            }
                            items(ToolCategory.entries, key = { "chip_${it.name}" }) { cat ->
                                SemanticFilterPill(
                                    label = shortCategoryLabel(cat),
                                    selected = selectedCategoryKey == cat.name,
                                    accent = categoryAccentColor(cat),
                                    onClick = { selectedCategoryKey = cat.name },
                                    modifier = Modifier.testTag("tools_chip_${cat.name.lowercase()}")
                                )
                            }
                        }

                        // Clean Quick Filter Toggle: All | Starred | No Root | Pro · Shizuku
                        QuickFilterToggleBar(
                            selected = quickFilter,
                            starredCount = state.favoriteToolIds.size,
                            onSelect = { quickFilter = it }
                        )
                    }
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "tools_empty_state") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                        CleanEmptyState(
                            icon = if (quickFilter == ToolQuickFilter.STARRED && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                            title = when {
                                quickFilter == ToolQuickFilter.STARRED && !isSearching -> "No starred tools yet"
                                quickFilter == ToolQuickFilter.PRO_SHIZUKU && !isSearching -> "No Shizuku Pro tools here"
                                else -> "No matching tools"
                            },
                            subtitle = when {
                                quickFilter == ToolQuickFilter.STARRED && !isSearching ->
                                    "Tap the star icon on any tool to keep your go-to utilities here."
                                quickFilter == ToolQuickFilter.PRO_SHIZUKU && !isSearching ->
                                    "Every tool in this section works cleanly without Shizuku or root."
                                else ->
                                    "Try another keyword or reset the quick filter above."
                            }
                        )
                    }
                }
            } else if (selectedCategory == null && !isSearching) {
                // Grouped category-wise directory with calm grouped section cards
                groupedCategories.forEach { (cat, tools) ->
                    item(key = "cat_group_${cat.name}") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CategoryDirectorySectionHeader(
                                category = cat,
                                toolCount = tools.size,
                                modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp)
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
            } else if (selectedCategory != null && !isSearching) {
                // Single category selected -> crisp compact caption + grouped sub-category cards (no bulky hero box)
                item(key = "single_cat_summary_${selectedCategory.name}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = selectedCategory.title,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.5.sp
                                ),
                                color = ObsidianPalette.TextPrimary
                            )
                            ProToolBadgePill(
                                text = "${filteredTools.size} tools",
                                accent = categoryAccentColor(selectedCategory)
                            )
                        }
                        Text(
                            text = dashboardCategorySubtitle(selectedCategory),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            ),
                            color = ObsidianPalette.TextSecondary
                        )
                    }
                }

                groupedBySubCategory.forEach { (subName, subTools) ->
                    item(key = "sub_group_${selectedCategory.name}_$subName") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (groupedBySubCategory.size > 1) {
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
                                        color = categoryAccentColor(selectedCategory)
                                    )
                                    Text(
                                        text = "${subTools.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ObsidianPalette.TextMuted
                                    )
                                }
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
            } else {
                // Search results in a single calm grouped container
                item(key = "search_results_group") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Results (${filteredTools.size})",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            ),
                            color = ObsidianPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                        GroupedToolListCard(
                            tools = filteredTools,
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
