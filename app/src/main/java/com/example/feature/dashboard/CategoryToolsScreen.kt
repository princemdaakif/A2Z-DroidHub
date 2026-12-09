package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.AnimatedSymbolIcon
import com.example.core.ui.AppSymbols
import com.example.core.ui.CategoryTonalScheme
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsIcon
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.TonalIconTile
import com.example.core.ui.categoryTonalScheme
import com.example.core.ui.rememberSpringPressInteraction
import com.example.feature.tools.ToolCategory

/**
 * DroidHub v2.1 Category Tools Screen:
 * - Top bar with back arrow & category title
 * - One-line description tonal summary card + sub-category filter chips
 * - Sub-category headers + 2-column grid of rounded 24.dp tonal tool boxes
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun CategoryToolsScreen(
    category: ToolCategory,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onSwitchCategory: (ToolCategory) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.userSettings.collectAsStateWithLifecycle()
    val reduceAnimations = settings.reduceAnimations

    var activeCategory by rememberSaveable(category) { mutableStateOf(category) }
    var query by rememberSaveable(activeCategory) { mutableStateOf("") }
    var favoritesOnly by rememberSaveable(activeCategory) { mutableStateOf(false) }
    var selectedSubCategory by rememberSaveable(activeCategory) { mutableStateOf<String?>(null) }

    val allCategoryTools = remember(activeCategory) { ToolRegistry.toolsForCategory(activeCategory) }
    val subCategories = remember(activeCategory) { ToolRegistry.subCategoriesFor(activeCategory) }

    val filteredTools = remember(
        allCategoryTools,
        query,
        favoritesOnly,
        selectedSubCategory,
        state.favoriteToolIds
    ) {
        val q = query.trim().lowercase()
        allCategoryTools.filter { tool ->
            val matchesSub = selectedSubCategory == null || tool.subCategory == selectedSubCategory
            val matchesFav = !favoritesOnly || tool.id in state.favoriteToolIds
            val matchesQuery = q.isEmpty() ||
                tool.name.lowercase().contains(q) ||
                tool.description.lowercase().contains(q)
            matchesSub && matchesFav && matchesQuery
        }
    }

    val grouped = remember(filteredTools) {
        filteredTools.groupBy { it.subCategory }.toList()
    }
    val categoryScheme = categoryTonalScheme(activeCategory)
    val categorySymbolPair = remember(activeCategory) { AppSymbols.categoryPair(activeCategory) }

    val sharedRootMod = if (!reduceAnimations && sharedTransitionScope != null && animatedVisibilityScope != null) {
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
        modifier = modifier.fillMaxSize().then(sharedRootMod),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = activeCategory.title,
                        style = DsType.screenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("category_back_btn")) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(DsIcon.size)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("category_tools_list"),
            contentPadding = PaddingValues(
                start = DesignTokens.Spacing,
                end = DesignTokens.Spacing,
                top = DesignTokens.SpaceSm,
                bottom = DesignTokens.SpaceLg
            ),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing)
        ) {
            // Instant horizontal category switcher
            item(key = "cat_switcher_bar") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)
                ) {
                    items(ToolCategory.entries, key = { it.name }) { cat ->
                        val catPair = AppSymbols.categoryPair(cat)
                        FilterChip(
                            selected = cat == activeCategory,
                            onClick = {
                                activeCategory = cat
                                selectedSubCategory = null
                                onSwitchCategory(cat)
                            },
                            label = { Text(shortCategoryLabel(cat)) },
                            leadingIcon = {
                                AnimatedSymbolIcon(
                                    pair = catPair,
                                    selected = cat == activeCategory,
                                    contentDescription = null,
                                    tint = if (cat == activeCategory) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    size = 18.dp
                                )
                            },
                            shape = DesignTokens.ChipShape,
                            modifier = Modifier.testTag("cat_switch_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            // One-line description summary card + quick filter
            item(key = "cat_summary_banner") {
                DsSurfaceCard(containerColor = categoryScheme.cardContainer) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
                    ) {
                        TonalIconTile(
                            idleIcon = categorySymbolPair.idle,
                            selectedIcon = categorySymbolPair.selected,
                            selected = true,
                            tileSize = DesignTokens.IconTileContainerSize,
                            iconSize = DesignTokens.LargeIconSize,
                            containerColor = categoryScheme.tileContainer,
                            selectedContainerColor = categoryScheme.tileContainer,
                            iconTint = categoryScheme.iconTint,
                            selectedIconTint = categoryScheme.iconTint
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceXs)
                        ) {
                            Text(
                                text = activeCategory.title,
                                style = DsType.sectionTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = dashboardCategorySubtitle(activeCategory),
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(Modifier.height(DesignTokens.SpaceMd))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("category_search_field"),
                            placeholder = {
                                Text(
                                    text = "Filter ${shortCategoryLabel(activeCategory)}",
                                    style = DsType.bodySecondary
                                )
                            },
                            singleLine = true,
                            shape = DesignTokens.BoxShape,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = {
                                if (query.isNotEmpty()) {
                                    IconButton(onClick = { query = "" }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear search",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        )
                        FilterChip(
                            selected = favoritesOnly,
                            onClick = { favoritesOnly = !favoritesOnly },
                            label = { Text("Starred") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = DesignTokens.ChipShape,
                            modifier = Modifier.testTag("category_favorites_filter")
                        )
                    }
                }
            }

            // Sub-category Filter Chips
            if (subCategories.size > 1) {
                item(key = "cat_subcategory_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm),
                        modifier = Modifier.testTag("category_subcategory_chips")
                    ) {
                        item(key = "subchip_all") {
                            FilterChip(
                                selected = selectedSubCategory == null,
                                onClick = { selectedSubCategory = null },
                                label = { Text("All (${allCategoryTools.size})") },
                                shape = DesignTokens.ChipShape,
                                modifier = Modifier.testTag("subcat_chip_all")
                            )
                        }
                        items(subCategories, key = { "subchip_$it" }) { subCat ->
                            FilterChip(
                                selected = selectedSubCategory == subCat,
                                onClick = {
                                    selectedSubCategory = if (selectedSubCategory == subCat) null else subCat
                                },
                                label = { Text(subCat) },
                                shape = DesignTokens.ChipShape,
                                modifier = Modifier.testTag("subcat_chip_${subCat.lowercase().replace(' ', '_')}")
                            )
                        }
                    }
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "cat_empty") {
                    DsSurfaceCard {
                        Text(
                            text = if (favoritesOnly) "No starred tools in ${activeCategory.title} yet."
                            else "No tools found",
                            style = DsType.sectionTitle,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(DesignTokens.SpaceXs))
                        Text(
                            text = if (favoritesOnly) "Tap the star icon on any tool box to pin it here."
                            else "Try a different keyword in ${activeCategory.title}.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                grouped.forEach { (sectionTitle, tools) ->
                    item(key = "subhdr_${activeCategory.name}_$sectionTitle") {
                        Text(
                            text = sectionTitle,
                            style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                            color = categoryScheme.iconTint,
                            modifier = Modifier
                                .padding(horizontal = DesignTokens.SpaceXs)
                                .testTag("subgroup_header_${sectionTitle.lowercase().replace(' ', '_')}")
                        )
                    }
                    val toolRows = tools.chunked(2)
                    items(
                        items = toolRows,
                        key = { pair -> "tool_grid_${activeCategory.name}_${sectionTitle}_${pair.first().id}" }
                    ) { rowTools ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
                        ) {
                            rowTools.forEach { tool ->
                                CategoryToolBox(
                                    tool = tool,
                                    scheme = categoryScheme,
                                    isFavorite = tool.id in state.favoriteToolIds,
                                    reduceAnimations = reduceAnimations,
                                    onClick = {
                                        viewModel.recordToolOpened(tool.id)
                                        onOpenTool(tool)
                                    },
                                    onToggleFavorite = { viewModel.toggleFavoriteTool(tool.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("category_tool_row_${tool.id}")
                                )
                            }
                            if (rowTools.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryToolBox(
    tool: ToolRegistryEntry,
    scheme: CategoryTonalScheme,
    isFavorite: Boolean,
    reduceAnimations: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.96f
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .clip(DesignTokens.BoxShape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = DesignTokens.BoxShape,
        color = scheme.cardContainer,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 152.dp)
                .padding(DesignTokens.Spacing),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                TonalIconTile(
                    idleIcon = tool.icon,
                    tileSize = DesignTokens.IconTileContainerSize,
                    iconSize = DesignTokens.LargeIconSize,
                    containerColor = scheme.tileContainer,
                    iconTint = scheme.iconTint
                )
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(48.dp)
                ) {
                    AnimatedSymbolIcon(
                        pair = AppSymbols.FavoriteStar,
                        selected = isFavorite,
                        contentDescription = if (isFavorite) "Remove ${tool.name} from favorites" else "Add ${tool.name} to favorites",
                        tint = if (isFavorite) scheme.iconTint else MaterialTheme.colorScheme.onSurfaceVariant,
                        size = DesignTokens.StandardIconSize
                    )
                }
            }

            Spacer(Modifier.height(DesignTokens.SpaceSm))

            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpaceSm)) {
                Text(
                    text = tool.name,
                    style = DsType.sectionTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Surface(
                    shape = DesignTokens.ChipShape,
                    color = if (tool.tier == ToolTier.PRO) scheme.tileContainer
                    else MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = tool.tier.label,
                        style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                        color = if (tool.tier == ToolTier.PRO) scheme.iconTint
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
