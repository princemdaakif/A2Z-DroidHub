package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.ui.CleanEmptyState
import com.example.feature.tools.ToolCategory

/**
 * Calm, clutter-free Category Detail screen reached from Home "Browse by Category".
 * Features ONE crisp compact header (Category Name + tool count pill + 1-line summary),
 * sleek horizontal category chips + quick filter toggle, search pill, and grouped
 * tool sections with inset dividers and long-press Quick Tool Info bottom sheet.
 */
@OptIn(
    ExperimentalSharedTransitionApi::class,
    ExperimentalFoundationApi::class
)
@Composable
fun CategoryToolsScreen(
    category: ToolCategory,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val reduceAnimations = settings.reduceAnimations

    var activeCategory by rememberSaveable(category) { mutableStateOf(category) }
    var quickFilter by rememberSaveable { mutableStateOf(ToolQuickFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var infoSheetToolId by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    val allInCategory = remember(activeCategory) { ToolRegistry.toolsForCategory(activeCategory) }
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

    val filteredTools = remember(allInCategory, quickFilter, normalizedQuery, state.favoriteToolIds) {
        val byQuick = when (quickFilter) {
            ToolQuickFilter.ALL -> allInCategory
            ToolQuickFilter.STARRED -> allInCategory.filter { it.id in state.favoriteToolIds }
            ToolQuickFilter.NO_ROOT -> allInCategory.filter { it.tier == ToolTier.FREE }
            ToolQuickFilter.PRO_SHIZUKU -> allInCategory.filter { it.tier == ToolTier.PRO }
            ToolQuickFilter.ROOT -> allInCategory.filter { it.tier == ToolTier.ROOT }
        }
        if (normalizedQuery.isBlank()) byQuick
        else byQuick.filter { it.matchesQuery(normalizedQuery) }
    }

    val subCategoryGroups = remember(activeCategory, filteredTools) {
        val order = ToolRegistry.subCategoriesFor(activeCategory)
        order.mapNotNull { sub ->
            val items = filteredTools.filter { it.subCategory == sub }
            if (items.isEmpty()) null else sub to items
        }
    }

    LaunchedEffect(activeCategory, quickFilter) {
        listState.scrollToItem(0)
    }

    val accent = categoryAccentColor(activeCategory)

    val headerSharedModifier = if (!reduceAnimations && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "category_box_${activeCategory.name}"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else {
        Modifier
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianPalette.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianPalette.Background)
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            // ONE crisp compact header (Category Name + tool count pill + 1-line summary, zero duplicate hero card)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 8.dp)
                    .then(headerSharedModifier)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("category_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = ObsidianPalette.TextPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = activeCategory.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                                letterSpacing = (-0.25).sp
                            ),
                            color = ObsidianPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        ProToolBadgePill(
                            text = "${allInCategory.size} tools",
                            accent = accent
                        )
                    }
                }
                Text(
                    text = dashboardCategorySubtitle(activeCategory),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        lineHeight = 17.5.sp
                    ),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    modifier = Modifier.padding(start = 14.dp, end = 4.dp)
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .imePadding()
                    .testTag("category_tools_list"),
                contentPadding = PaddingValues(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Sticky horizontal category switcher + quick filter toggle
                stickyHeader(key = "cat_switcher_sticky") {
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
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("category_switcher_row"),
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(ToolCategory.entries, key = { "cat_tab_${it.name}" }) { cat ->
                                    SemanticFilterPill(
                                        label = shortCategoryLabel(cat),
                                        selected = cat == activeCategory,
                                        accent = categoryAccentColor(cat),
                                        onClick = {
                                            activeCategory = cat
                                            searchQuery = ""
                                            quickFilter = ToolQuickFilter.ALL
                                        },
                                        modifier = Modifier.testTag("category_switch_${cat.name.lowercase()}")
                                    )
                                }
                            }

                            val starredInCategory = allInCategory.count { it.id in state.favoriteToolIds }
                            QuickFilterToggleBar(
                                selected = quickFilter,
                                starredCount = starredInCategory,
                                onSelect = { quickFilter = it }
                            )
                        }
                    }
                }

                // Category Search Pill (when category has more than 4 tools)
                if (allInCategory.size > 4) {
                    item(key = "cat_search_${activeCategory.name}") {
                        ToolsDirectorySearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "Filter ${shortCategoryLabel(activeCategory).lowercase()} tools...",
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .testTag("category_search_field")
                        )
                    }
                }

                if (filteredTools.isEmpty()) {
                    item(key = "cat_empty") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                            CleanEmptyState(
                                icon = if (quickFilter == ToolQuickFilter.STARRED && normalizedQuery.isBlank()) Icons.Rounded.Star else Icons.Rounded.Search,
                                title = when {
                                    quickFilter == ToolQuickFilter.STARRED && normalizedQuery.isBlank() -> "No starred tools in ${shortCategoryLabel(activeCategory)}"
                                    quickFilter == ToolQuickFilter.PRO_SHIZUKU && normalizedQuery.isBlank() -> "No Shizuku Pro tools here"
                                    quickFilter == ToolQuickFilter.ROOT && normalizedQuery.isBlank() -> "No Root tools here"
                                    else -> "No matching tools"
                                },
                                subtitle = when {
                                    quickFilter == ToolQuickFilter.PRO_SHIZUKU && normalizedQuery.isBlank() ->
                                        "All tools in this category run without Shizuku."
                                    quickFilter == ToolQuickFilter.ROOT && normalizedQuery.isBlank() ->
                                        "All tools in this category run without root access."
                                    else ->
                                        "Try another keyword or switch filters above."
                                }
                            )
                        }
                    }
                } else {
                    subCategoryGroups.forEach { (subName, subTools) ->
                        item(key = "cat_sub_group_${activeCategory.name}_$subName") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                if (subCategoryGroups.size > 1) {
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
                                            color = accent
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
                                    rowTagPrefix = "category_tool_row"
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
