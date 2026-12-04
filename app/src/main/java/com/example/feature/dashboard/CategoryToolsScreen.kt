package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsIcon
import com.example.core.ui.DsRadius
import com.example.core.ui.DsSpace
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsToolListRow
import com.example.core.ui.DsType
import com.example.feature.tools.ToolCategory

/**
 * Category Tools Screen with Collapsible Sub-Groups:
 * - Instant horizontal category switcher bar
 * - Category summary card with search & Favorites-only filter
 * - Tools split into collapsible sub-groups with small headers (e.g. Device: Info, Tests, Sensors;
 *   Storage: Clean, Find, Files; Network: DNS, Speed, Security)
 * - Each tool row has its icon, name, one-line use and a favorite star
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryToolsScreen(
    category: ToolCategory,
    viewModel: DashboardViewModel,
    onBack: () -> Unit,
    onOpenTool: (ToolRegistryEntry) -> Unit,
    onSwitchCategory: (ToolCategory) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var activeCategory by rememberSaveable(category) { mutableStateOf(category) }
    var query by rememberSaveable(activeCategory) { mutableStateOf("") }
    var favoritesOnly by rememberSaveable(activeCategory) { mutableStateOf(false) }
    val collapsedGroups = remember(activeCategory) { mutableStateMapOf<String, Boolean>() }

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(activeCategory.title, style = DsType.screenTitle)
                        Text(
                            text = "${allCategoryTools.size} tools",
                            style = DsType.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
            contentPadding = PaddingValues(bottom = DsSpace.xl),
            verticalArrangement = Arrangement.spacedBy(DsSpace.md)
        ) {
            // Instant horizontal category switcher
            item(key = "cat_switcher_bar") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = DsSpace.lg, vertical = DsSpace.xs),
                    horizontalArrangement = Arrangement.spacedBy(DsSpace.sm)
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
                            modifier = Modifier.testTag("cat_switch_${cat.name.lowercase()}")
                        )
                    }
                }
            }

            // Category header summary + Favorites filter
            item(key = "cat_summary_banner") {
                Box(modifier = Modifier.padding(horizontal = DsSpace.lg)) {
                    DsSurfaceCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(DsRadius.shapeSm)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = dashboardCategoryIcon(activeCategory),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(DsSpace.md))
                            Column(Modifier.weight(1f)) {
                                Text(activeCategory.title, style = DsType.sectionTitle)
                                Text(
                                    text = dashboardCategorySubtitle(activeCategory),
                                    style = DsType.bodySecondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(DsSpace.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(DsSpace.sm),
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
                                shape = DsRadius.shapeLg,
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
                                modifier = Modifier.testTag("category_favorites_filter")
                            )
                        }
                    }
                }
            }

            if (filteredTools.isEmpty()) {
                item(key = "cat_empty") {
                    Box(modifier = Modifier.padding(horizontal = DsSpace.lg)) {
                        DsSurfaceCard {
                            Text(
                                text = if (favoritesOnly) "No starred tools in ${activeCategory.title} yet."
                                else "No tools found",
                                style = DsType.sectionTitle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(DsSpace.xs))
                            Text(
                                text = if (favoritesOnly) "Tap the star icon on any tool to pin it here."
                                else "Try a different keyword in ${activeCategory.title}.",
                                style = DsType.bodySecondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                grouped.forEach { (sectionTitle, tools) ->
                    item(key = "group_card_${activeCategory.name}_$sectionTitle") {
                        val isCollapsed = collapsedGroups[sectionTitle] == true
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = DsSpace.lg),
                            verticalArrangement = Arrangement.spacedBy(DsSpace.xs)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(DsRadius.shapeSm)
                                    .clickable(role = Role.Button) {
                                        collapsedGroups[sectionTitle] = !isCollapsed
                                    }
                                    .padding(horizontal = DsSpace.xs, vertical = 6.dp)
                                    .testTag("subgroup_header_${sectionTitle.lowercase().replace(' ', '_')}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$sectionTitle (${tools.size})",
                                    style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (isCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                                    contentDescription = if (isCollapsed) "Expand $sectionTitle" else "Collapse $sectionTitle",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            AnimatedVisibility(visible = !isCollapsed) {
                                DsSurfaceCard(contentPadding = PaddingValues(vertical = DsSpace.xs)) {
                                    tools.forEachIndexed { idx, tool ->
                                        DsToolListRow(
                                            icon = tool.icon,
                                            name = tool.name,
                                            description = tool.description,
                                            isFavorite = tool.id in state.favoriteToolIds,
                                            onClick = {
                                                viewModel.recordToolOpened(tool.id)
                                                onOpenTool(tool)
                                            },
                                            onToggleFavorite = { viewModel.toggleFavoriteTool(tool.id) },
                                            modifier = Modifier.testTag("category_tool_row_${tool.id}")
                                        )
                                        if (idx < tools.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(
                                                    start = DsSpace.lg + DsIcon.boxSize + DsSpace.md,
                                                    end = DsSpace.lg
                                                ),
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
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
        ToolCategory.DEVICE -> {
            val infoIds = setOf("phone_health", "phone_specs_lookup", "signal_info", "export_device")
            val testIds = setOf("used_phone_checker", "hardware_tests", "display_info_tests", "hardware_diagnostics_suite")
            listOf(
                "Info" to tools.filter { it.id in infoIds },
                "Tests" to tools.filter { it.id in testIds },
                "Sensors" to tools.filter { it.id !in infoIds && it.id !in testIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.BATTERY_CHARGING -> {
            val powerIds = setOf("battery_tools", "charger_tester")
            val proPowerIds = setOf("shizuku_doze_standby", "shizuku_wakeup_inspector", "shizuku_job_manager")
            listOf(
                "Power" to tools.filter { it.id in powerIds },
                "Pro Power (Shizuku)" to tools.filter { it.id in proPowerIds },
                "Thermal" to tools.filter { it.id !in powerIds && it.id !in proPowerIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.APPS -> {
            val manageIds = setOf("app_manager", "bulk_uninstaller", "disabled_apps", "shizuku_component_blocker")
            val usageIds = setOf("app_timeline", "screen_time", "background_apps")
            listOf(
                "Manage" to tools.filter { it.id in manageIds },
                "Usage" to tools.filter { it.id in usageIds },
                "APK" to tools.filter { it.id !in manageIds && it.id !in usageIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.NETWORK_PRIVACY -> {
            val dnsIds = setOf("private_dns", "local_vpn_blocker", "traceroute_dns", "ip_dns_leak")
            val speedIds = setOf("network_speed", "wifi_info", "wifi_analyzer", "wifi_qr", "data_usage", "transfer_diagnostics")
            listOf(
                "DNS" to tools.filter { it.id in dnsIds },
                "Speed" to tools.filter { it.id in speedIds },
                "Security" to tools.filter { it.id !in dnsIds && it.id !in speedIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.STORAGE_FILES -> {
            val cleanIds = setOf("junk_cleaner", "leftover_cleaner", "secure_delete")
            val findIds = setOf("storage_analyzer", "large_files", "duplicate_files")
            listOf(
                "Clean" to tools.filter { it.id in cleanIds },
                "Find" to tools.filter { it.id in findIds },
                "Files" to tools.filter { it.id !in cleanIds && it.id !in findIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.MEDIA_CAMERA -> {
            val captureIds = setOf("camera_info", "color_picker", "screen_mirror")
            val audioIds = setOf("audio_tools", "decibel_meter")
            listOf(
                "Camera" to tools.filter { it.id in captureIds },
                "Audio" to tools.filter { it.id in audioIds },
                "Edit & Download" to tools.filter { it.id !in captureIds && it.id !in audioIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.UTILITIES -> {
            val scanIds = setOf("qr_scanner", "ocr_scanner", "document_scanner")
            val textIds = setOf("clipboard", "quick_notes", "text_tools", "password_tools")
            listOf(
                "Scan" to tools.filter { it.id in scanIds },
                "Text & Notes" to tools.filter { it.id in textIds },
                "Everyday" to tools.filter { it.id !in scanIds && it.id !in textIds }
            ).filter { it.second.isNotEmpty() }
        }
        ToolCategory.AUTOMATION -> {
            val ruleIds = setOf("automation_hub", "automation_builder")
            listOf(
                "Rules" to tools.filter { it.id in ruleIds },
                "Logs" to tools.filter { it.id !in ruleIds }
            ).filter { it.second.isNotEmpty() }
        }
    }
}
