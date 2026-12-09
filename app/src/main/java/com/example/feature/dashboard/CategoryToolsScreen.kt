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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
 * Category detail screen reached when tapping a Category row on Home.
 * Displays an Obsidian semantic category banner, sticky category switcher pills,
 * search within category, and detailed full-width ProToolListRow cards grouped by sub-category.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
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
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val allInCategory = remember(activeCategory) { ToolRegistry.toolsForCategory(activeCategory) }
    val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase() }
    val filteredTools = remember(allInCategory, normalizedQuery) {
        if (normalizedQuery.isBlank()) allInCategory
        else allInCategory.filter { it.matchesQuery(normalizedQuery) }
    }

    val subCategoryGroups = remember(activeCategory, filteredTools) {
        val order = ToolRegistry.subCategoriesFor(activeCategory)
        order.mapNotNull { sub ->
            val items = filteredTools.filter { it.subCategory == sub }
            if (items.isEmpty()) null else sub to items
        }
    }

    LaunchedEffect(activeCategory) {
        listState.scrollToItem(0)
    }

    val accent = categoryAccentColor(activeCategory)

    val heroSharedModifier = if (!reduceAnimations && sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "category_box_${activeCategory.name}"),
                animatedVisibilityScope = animatedVisibilityScope
            )
        }
    } else {
        Modifier
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ObsidianPalette.Background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = activeCategory.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = ObsidianPalette.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${allInCategory.size} tools",
                            style = MaterialTheme.typography.labelSmall,
                            color = accent
                        )
                    }
                },
                navigationIcon = {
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
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianPalette.Background
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianPalette.Background)
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("category_tools_list"),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Sticky horizontal category switcher
            stickyHeader(key = "cat_switcher_sticky") {
                Surface(
                    color = ObsidianPalette.Background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, bottom = 10.dp)
                            .testTag("category_switcher_row"),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        items(ToolCategory.entries, key = { "cat_tab_${it.name}" }) { cat ->
                            SemanticFilterPill(
                                label = shortCategoryLabel(cat),
                                selected = cat == activeCategory,
                                accent = categoryAccentColor(cat),
                                onClick = {
                                    activeCategory = cat
                                    searchQuery = ""
                                },
                                modifier = Modifier.testTag("category_switch_${cat.name.lowercase()}")
                            )
                        }
                    }
                }
            }

            // Semantic Category Summary Banner
            item(key = "cat_hero_${activeCategory.name}") {
                CategoryDirectoryHeroCard(
                    category = activeCategory,
                    toolCount = allInCategory.size,
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .then(heroSharedModifier)
                )
            }

            // Category Search Bar (show when category has more than 4 tools)
            if (allInCategory.size > 4) {
                item(key = "cat_search_${activeCategory.name}") {
                    ToolsDirectorySearchBar(
                        query = searchQuery,
                        onQueryChange = { searchQuery = it },
                        placeholder = "Filter ${shortCategoryLabel(activeCategory).lowercase()} tools...",
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 2.dp)
                            .testTag("category_search_field")
                    )
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "cat_empty") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                        CleanEmptyState(
                            icon = Icons.Rounded.Search,
                            title = "No matching tools",
                            subtitle = "Try another keyword or switch category above."
                        )
                    }
                }
            } else {
                subCategoryGroups.forEach { (subName, subTools) ->
                    if (subCategoryGroups.size > 1) {
                        item(key = "sub_hdr_${activeCategory.name}_$subName") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp),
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
                    }

                    items(subTools, key = { "cat_tool_${it.id}" }) { tool ->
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
                                .testTag("category_tool_row_${tool.id}")
                        )
                    }
                }
            }
        }
    }
}
