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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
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

private const val FILTER_ALL = "ALL"
private const val FILTER_STARRED = "STARRED"

/**
 * Dedicated "Tools" tab — category-wise directory of all 109 tools with sticky semantic
 * category filter bar, plain-English search, grouped headers, and full-width Pro tool rows.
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
    val reduceAnimations = settings.reduceAnimations

    var selectedFilter by rememberSaveable { mutableStateOf(initialFilterKey ?: FILTER_ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(initialFilterKey) {
        if (!initialFilterKey.isNullOrBlank()) {
            selectedFilter = initialFilterKey
        }
    }

    LaunchedEffect(selectedFilter) {
        listState.scrollToItem(0)
    }

    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val isSearching = normalizedQuery.isNotBlank()

    val selectedCategory: ToolCategory? = remember(selectedFilter) {
        ToolCategory.entries.firstOrNull { it.name == selectedFilter }
    }

    val filteredTools: List<ToolRegistryEntry> = remember(
        selectedFilter,
        selectedCategory,
        normalizedQuery,
        state.favoriteToolIds
    ) {
        val base = when {
            selectedFilter == FILTER_STARRED -> ToolRegistry.allTools.filter { it.id in state.favoriteToolIds }
            selectedCategory != null -> ToolRegistry.toolsForCategory(selectedCategory)
            else -> ToolRegistry.allTools
        }
        if (normalizedQuery.isBlank()) base else base.filter { it.matchesQuery(normalizedQuery) }
    }

    val groupedCategories: List<Pair<ToolCategory, List<ToolRegistryEntry>>> = remember(
        filteredTools,
        selectedFilter,
        isSearching
    ) {
        if (selectedFilter == FILTER_ALL && !isSearching) {
            ToolCategory.entries.mapNotNull { cat ->
                val list = ToolRegistry.toolsForCategory(cat)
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .statusBarsPadding()
    ) {
        // Compact Header + Search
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
                        border = BorderStroke(1.dp, ObsidianPalette.Border)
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
            }

            // Sleek Pill Search Bar
            ToolsDirectorySearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search any tool, e.g. 'block ads', 'clean junk', 'clone phone'...",
                modifier = Modifier.testTag("tools_dir_search_field")
            )
        }

        // Scrollable Body with Sticky Category Filter Bar
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("tools_directory_list"),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            stickyHeader(key = "tools_sticky_filter_bar") {
                Surface(
                    color = ObsidianPalette.Background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 10.dp)
                            .testTag("tools_filter_chips_row"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        item(key = "chip_all") {
                            SemanticFilterPill(
                                label = "All",
                                selected = selectedFilter == FILTER_ALL,
                                accent = ObsidianPalette.CatTransfer,
                                onClick = { selectedFilter = FILTER_ALL },
                                modifier = Modifier.testTag("tools_chip_all")
                            )
                        }
                        item(key = "chip_starred") {
                            SemanticFilterPill(
                                label = "Starred",
                                count = state.favoriteToolIds.size,
                                selected = selectedFilter == FILTER_STARRED,
                                accent = ObsidianPalette.StarGold,
                                showStar = true,
                                onClick = { selectedFilter = FILTER_STARRED },
                                modifier = Modifier.testTag("tools_chip_starred")
                            )
                        }
                        items(ToolCategory.entries, key = { "chip_${it.name}" }) { cat ->
                            SemanticFilterPill(
                                label = shortCategoryLabel(cat),
                                selected = selectedFilter == cat.name,
                                accent = categoryAccentColor(cat),
                                onClick = { selectedFilter = cat.name },
                                modifier = Modifier.testTag("tools_chip_${cat.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Empty states
            if (filteredTools.isEmpty()) {
                item(key = "tools_empty_state") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)) {
                        CleanEmptyState(
                            icon = if (selectedFilter == FILTER_STARRED && !isSearching) Icons.Rounded.Star else Icons.Rounded.Search,
                            title = if (selectedFilter == FILTER_STARRED && !isSearching) {
                                "No starred tools yet"
                            } else {
                                "No matching tools"
                            },
                            subtitle = if (selectedFilter == FILTER_STARRED && !isSearching) {
                                "Tap the star icon on any tool to keep your go-to utilities here."
                            } else {
                                "Try searching for 'block ads', 'clean junk', 'clone phone', or 'battery'."
                            }
                        )
                    }
                }
            } else if (selectedFilter == FILTER_ALL && !isSearching) {
                // Grouped category-wise directory
                groupedCategories.forEach { (cat, tools) ->
                    item(key = "cat_hdr_${cat.name}") {
                        CategoryDirectorySectionHeader(
                            category = cat,
                            toolCount = tools.size,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(tools, key = { "dir_tool_${it.id}" }) { tool ->
                        ProToolListRow(
                            tool = tool,
                            isFavorite = tool.id in state.favoriteToolIds,
                            reduceAnimations = reduceAnimations,
                            onClick = {
                                viewModel.recordToolOpened(tool.id)
                                onOpenTool(tool)
                            },
                            onToggleFavorite = { viewModel.toggleFavoriteTool(tool.id) },
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("tools_dir_row_${tool.id}")
                        )
                    }
                }
            } else if (selectedCategory != null && !isSearching) {
                // Single category selected -> show colored category banner + sub-category groups
                item(key = "single_cat_banner_${selectedCategory.name}") {
                    CategoryDirectoryHeroCard(
                        category = selectedCategory,
                        toolCount = filteredTools.size,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                    )
                }
                groupedBySubCategory.forEach { (subName, subTools) ->
                    item(key = "sub_hdr_${selectedCategory.name}_$subName") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 2.dp),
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
                    items(subTools, key = { "sub_tool_${it.id}" }) { tool ->
                        ProToolListRow(
                            tool = tool,
                            isFavorite = tool.id in state.favoriteToolIds,
                            reduceAnimations = reduceAnimations,
                            onClick = {
                                viewModel.recordToolOpened(tool.id)
                                onOpenTool(tool)
                            },
                            onToggleFavorite = { viewModel.toggleFavoriteTool(tool.id) },
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("tools_dir_row_${tool.id}")
                        )
                    }
                }
            } else {
                // Search results or Starred list
                item(key = "flat_results_hdr") {
                    Text(
                        text = if (isSearching) {
                            "Results (${filteredTools.size})"
                        } else {
                            "Starred tools (${filteredTools.size})"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                    )
                }
                items(filteredTools, key = { "flat_tool_${it.id}" }) { tool ->
                    ProToolListRow(
                        tool = tool,
                        isFavorite = tool.id in state.favoriteToolIds,
                        reduceAnimations = reduceAnimations,
                        onClick = {
                            viewModel.recordToolOpened(tool.id)
                            onOpenTool(tool)
                        },
                        onToggleFavorite = { viewModel.toggleFavoriteTool(tool.id) },
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .testTag("tools_dir_row_${tool.id}")
                    )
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
            .height(46.dp),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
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
                modifier = Modifier.size(19.dp)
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
        color = if (selected) accent.copy(alpha = 0.18f) else ObsidianPalette.Surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent.copy(alpha = 0.55f) else ObsidianPalette.Border
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showStar) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (selected) accent else ObsidianPalette.StarGold.copy(alpha = 0.7f),
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = if (count > 0) "$label ($count)" else label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 12.5.sp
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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProCategoryIconBadge(
                icon = dashboardCategoryIcon(category),
                accent = accent,
                containerSize = 32.dp,
                iconSize = 16.dp,
                cornerRadius = 9.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = "$toolCount",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                        )
                    }
                }
                Text(
                    text = dashboardCategorySubtitle(category),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun CategoryDirectoryHeroCard(
    category: ToolCategory,
    toolCount: Int,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(category)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = dashboardCategoryIcon(category),
                accent = accent,
                containerSize = 46.dp,
                iconSize = 23.dp,
                cornerRadius = 13.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        ),
                        color = ObsidianPalette.TextPrimary
                    )
                    ProToolBadgePill(
                        text = "$toolCount tools",
                        accent = accent
                    )
                }
                Text(
                    text = dashboardCategorySubtitle(category),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    ),
                    color = ObsidianPalette.TextSecondary
                )
            }
        }
    }
}
