package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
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
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsIcon
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.rememberSpringPressInteraction
import com.example.feature.tools.ToolCategory

/**
 * DroidHub v2.0 Category Tools Screen:
 * - Top bar with back arrow & category title
 * - One-sentence "What you can do here" tonal summary card
 * - Sub-category headers + 2-column grid of rounded 24.dp tonal tool boxes (icon, name, tier badge, favorite star)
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

    val allCategoryTools = remember(activeCategory) { ToolRegistry.toolsForCategory(activeCategory) }
    val filteredTools = remember(allCategoryTools, query, favoritesOnly, state.favoriteToolIds) {
        val q = query.trim().lowercase()
        allCategoryTools.filter { tool ->
            val matchesFav = !favoritesOnly || tool.id in state.favoriteToolIds
            val matchesQuery = q.isEmpty() ||
                tool.name.lowercase().contains(q) ||
                tool.description.lowercase().contains(q)
            matchesFav && matchesQuery
        }
    }

    val grouped = remember(filteredTools, activeCategory) {
        groupToolsForCategory(activeCategory, filteredTools)
    }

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
                        FilterChip(
                            selected = cat == activeCategory,
                            onClick = {
                                activeCategory = cat
                                onSwitchCategory(cat)
                            },
                            label = { Text(shortCategoryLabel(cat)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = dashboardCategoryIcon(cat),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            shape = DesignTokens.ChipShape,
                            modifier = Modifier.testTag("cat_switch_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            // One-sentence "What you can do here" card + quick filter
            item(key = "cat_summary_banner") {
                DsSurfaceCard(containerColor = DesignTokens.tonalSurfaceHigh()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpaceMd)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(DesignTokens.IconTileContainerSize)
                                .clip(DesignTokens.IconContainerShape)
                                .background(DesignTokens.tonalAccentContainer()),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = dashboardCategoryIcon(activeCategory),
                                contentDescription = null,
                                tint = DesignTokens.onTonalAccentContainer(),
                                modifier = Modifier.size(DesignTokens.LargeIconSize)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "What you can do here",
                                style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                                color = DesignTokens.accent()
                            )
                            Text(
                                text = dashboardWhatYouCanDoHere(activeCategory),
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurface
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
                            color = DesignTokens.accent(),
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
                            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing)
                        ) {
                            rowTools.forEach { tool ->
                                CategoryToolBox(
                                    tool = tool,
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
        color = DesignTokens.tonalSurface(),
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 148.dp)
                .padding(DesignTokens.Spacing),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(DesignTokens.IconTileContainerSize)
                        .clip(DesignTokens.IconContainerShape)
                        .background(DesignTokens.tonalAccentContainer().copy(alpha = 0.8f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = tool.icon,
                        contentDescription = null,
                        tint = DesignTokens.accent(),
                        modifier = Modifier.size(DesignTokens.LargeIconSize)
                    )
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = if (isFavorite) "Remove ${tool.name} from favorites" else "Add ${tool.name} to favorites",
                        tint = if (isFavorite) DesignTokens.accent() else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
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
                    color = if (tool.tier == ToolTier.PRO) DesignTokens.tonalAccentContainer()
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = tool.tier.label,
                        style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                        color = if (tool.tier == ToolTier.PRO) DesignTokens.onTonalAccentContainer()
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

private fun groupToolsForCategory(
    category: ToolCategory,
    tools: List<ToolRegistryEntry>
): List<Pair<String, List<ToolRegistryEntry>>> {
    return when (category) {
        ToolCategory.TRANSFER_SHARE -> {
            val wirelessIds = setOf("transfer_hub", "quick_share", "phone_clone")
            listOf(
                "Wireless & Clone" to tools.filter { it.id in wirelessIds },
                "PC & Diagnostics" to tools.filter { it.id !in wirelessIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.APPS_PACKAGES -> {
            val manageIds = setOf("apps_store", "app_manager", "bulk_uninstaller", "disabled_apps")
            val proIds = setOf("shizuku_debloater", "shizuku_freezer")
            val usageIds = setOf("app_timeline", "screen_time", "background_apps")
            listOf(
                "Catalog & Manage" to tools.filter { it.id in manageIds },
                "Pro Controls" to tools.filter { it.id in proIds },
                "Usage & Insights" to tools.filter { it.id in usageIds },
                "APK Backup & Install" to tools.filter { it.id !in manageIds && it.id !in proIds && it.id !in usageIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.NETWORK_PRIVACY -> {
            val firewallIds = setOf("shizuku_firewall", "local_vpn_blocker", "private_dns")
            val privacyIds = setOf("app_lock", "permission_audit", "permission_center", "private_vault")
            listOf(
                "Firewall & DNS" to tools.filter { it.id in firewallIds },
                "Privacy & Vault" to tools.filter { it.id in privacyIds },
                "Wi-Fi & Diagnostics" to tools.filter { it.id !in firewallIds && it.id !in privacyIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.DEVICE_HEALTH -> {
            val infoIds = setOf("phone_health", "phone_specs_lookup", "device_accuracy_check", "signal_info", "export_device")
            val testIds = setOf("used_phone_checker", "hardware_tests", "hardware_diagnostics_suite", "display_info_tests")
            listOf(
                "Health & Specs" to tools.filter { it.id in infoIds },
                "Diagnostics & Display" to tools.filter { it.id in testIds },
                "Sensors & Security" to tools.filter { it.id !in infoIds && it.id !in testIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.BATTERY_POWER -> {
            listOf("Battery, Charging & Thermal" to tools)
        }
        ToolCategory.STORAGE_CLEANER -> {
            val cleanIds = setOf("junk_cleaner", "leftover_cleaner", "secure_delete")
            val findIds = setOf("storage_analyzer", "large_files", "duplicate_files")
            listOf(
                "Clean & Shred" to tools.filter { it.id in cleanIds },
                "Analyze & Find" to tools.filter { it.id in findIds },
                "Files & Archives" to tools.filter { it.id !in cleanIds && it.id !in findIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.MEDIA_DOWNLOADER -> {
            val downloadIds = setOf("video_downloader", "gif_video_trimmer", "bg_remover", "image_compressor", "video_compressor")
            listOf(
                "Download & Edit" to tools.filter { it.id in downloadIds },
                "Camera, Audio & Cast" to tools.filter { it.id !in downloadIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.AUTOMATION_GAMING -> {
            val autoIds = setOf("automation_hub", "automation_builder", "automation_history")
            listOf(
                "Smart Automation" to tools.filter { it.id in autoIds },
                "Gaming" to tools.filter { it.id !in autoIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.PRO_SHIZUKU -> {
            val proIds = tools.filter { it.tier == ToolTier.PRO }.map { it.id }.toSet()
            listOf(
                "Shizuku Pro Tools" to tools.filter { it.id in proIds },
                "Guides" to tools.filter { it.id !in proIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.CUSTOMIZE -> {
            val lookIds = setOf("widgets", "theme_look", "display_look")
            listOf(
                "Widgets & Theme" to tools.filter { it.id in lookIds },
                "Screen & Shortcuts" to tools.filter { it.id !in lookIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.UTILITIES -> {
            val scanIds = setOf("qr_scanner", "ocr_scanner", "document_scanner")
            val textIds = setOf("clipboard", "quick_notes", "text_tools", "password_tools")
            listOf(
                "Scanners" to tools.filter { it.id in scanIds },
                "Notes & Clipboard" to tools.filter { it.id in textIds },
                "Everyday Tools" to tools.filter { it.id !in scanIds && it.id !in textIds }
            ).filter { it.second.isNotEmpty() }
        }
    }
}
