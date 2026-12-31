package com.example.feature.tools.aiphotostudio

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AiPhotoStudioHubScreen(
    state: WorkspaceUiState,
    modelsState: Map<AiModelId, AiModelState>,
    capabilities: HardwareCapabilities,
    themeMode: AiStudioThemeMode,
    onBack: () -> Unit,
    onToggleTheme: () -> Unit,
    onPickPhoto: () -> Unit,
    onBrowseFiles: () -> Unit,
    onTrySample: () -> Unit,
    onPickCollage: () -> Unit,
    onOpenTool: (AiToolId) -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenModelManager: () -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    var filterSection by remember { mutableStateOf<AiStudioSection?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val installedCount = remember(modelsState) {
        modelsState.values.count {
            it.status == ModelInstallStatus.INSTALLED || it.status == ModelInstallStatus.UPDATE_AVAILABLE
        }
    }

    val displayedSectionsWithTools = remember(filterSection, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val allToolSections = AiStudioSection.entries.filter { it != AiStudioSection.AI_MODEL_MANAGER }
        val baseSections = if (filterSection == null || filterSection == AiStudioSection.AI_MODEL_MANAGER) {
            allToolSections
        } else {
            listOf(filterSection!!)
        }
        baseSections.mapNotNull { sec ->
            val tools = AiToolId.forSection(sec).filter { tool ->
                q.isBlank() ||
                    tool.displayName.lowercase().contains(q) ||
                    tool.shortLabel.lowercase().contains(q) ||
                    tool.description.lowercase().contains(q)
            }
            if (tools.isEmpty()) null else sec to tools
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        bottomBar = {
            StudioBottomNavBar(
                currentDestination = StudioDestination.HUB,
                hasActivePhoto = state.previewBitmap != null,
                onSelectHub = {},
                onSelectWorkspace = onOpenWorkspace,
                onSelectModels = onOpenModelManager
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .testTag("ai_studio_hub_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "hub_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_studio_back_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = colors.textPrimary
                                )
                            }
                            Column {
                                Text(
                                    text = "AI Photo Studio",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.4).sp
                                    ),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${AiToolId.entries.size} Offline Tools • ${installedCount}/${AiModelId.entries.size} AI Models",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(
                                onClick = onToggleTheme,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_studio_theme_toggle_btn")
                            ) {
                                Icon(
                                    imageVector = if (themeMode == AiStudioThemeMode.DARK) {
                                        Icons.Rounded.LightMode
                                    } else {
                                        Icons.Rounded.DarkMode
                                    },
                                    contentDescription = "Switch studio theme",
                                    tint = colors.textPrimary
                                )
                            }
                            IconButton(
                                onClick = onOpenModelManager,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_studio_hub_models_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Downloading,
                                    contentDescription = "AI Model Manager",
                                    tint = colors.accentCyan
                                )
                            }
                        }
                    }
                }

                item(key = "hub_hero_launcher") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            colors.accentPink.copy(alpha = 0.18f),
                                            colors.accentPurple.copy(alpha = 0.16f),
                                            colors.accentCyan.copy(alpha = 0.10f)
                                        )
                                    )
                                )
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                StudioGradientIconBadge(
                                    icon = Icons.Rounded.AutoAwesome,
                                    startColor = colors.accentPink,
                                    endColor = colors.accentPurple,
                                    size = 48.dp,
                                    iconSize = 24.dp,
                                    cornerRadius = 15.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Pro Layered AI Studio",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "Runs locally on ${capabilities.totalRamMb / 1024}GB RAM • ${if (capabilities.tfliteGpuAvailable) "GPU + NNAPI Ready" else "CPU/NNAPI Ready"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onPickPhoto,
                                    modifier = Modifier
                                        .weight(1.1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_studio_pick_photo_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.accentPink,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddPhotoAlternate,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Gallery", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                OutlinedButton(
                                    onClick = onBrowseFiles,
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_studio_browse_files_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, colors.border),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary)
                                ) {
                                    Text("Files", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                OutlinedButton(
                                    onClick = onTrySample,
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_studio_try_sample_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, colors.accentPurple.copy(alpha = 0.7f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoFixHigh,
                                        contentDescription = null,
                                        tint = colors.accentPurple,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sample", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                OutlinedButton(
                                    onClick = onPickCollage,
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_studio_pick_collage_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, colors.accentCyan.copy(alpha = 0.55f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GridView,
                                        contentDescription = null,
                                        tint = colors.accentCyan,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Collage", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }

                            if (!state.errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.accentError.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, colors.accentError.copy(alpha = 0.45f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = state.errorMessage,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.accentError,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedButton(
                                            onClick = onBrowseFiles,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text("Files", fontSize = 11.sp)
                                        }
                                        IconButton(
                                            onClick = onClearMessages,
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Dismiss error",
                                                tint = colors.accentError,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (state.previewBitmap != null) {
                                Surface(
                                    onClick = onOpenWorkspace,
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.surfaceElevated,
                                    border = BorderStroke(1.dp, colors.accentSuccess.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_studio_resume_btn")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = colors.accentSuccess
                                        )
                                        Text(
                                            text = "Resume Active Canvas (${state.previewBitmap.width}x${state.previewBitmap.height} • ${state.layers.size} layer(s))",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Tool Search Field
                item(key = "hub_search_bar") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search 33 AI tools (e.g. Upscaler, LaMa, Sky, Retouch)...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = colors.textMuted
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search tools",
                                tint = colors.accentCyan
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = colors.textSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accentPink,
                            unfocusedBorderColor = colors.border,
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_studio_search_input")
                    )
                }

                // 9-Section Horizontal Category Strip
                item(key = "hub_section_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("ai_studio_hub_sections_row")
                    ) {
                        item(key = "sec_all") {
                            SectionFilterChip(
                                label = "All 9 Sections",
                                icon = Icons.Rounded.AutoAwesome,
                                selected = filterSection == null,
                                accent = colors.accentPink,
                                onClick = { filterSection = null }
                            )
                        }
                        items(AiStudioSection.entries, key = { it.id }) { sec ->
                            SectionFilterChip(
                                label = sec.title,
                                icon = sec.icon,
                                selected = filterSection == sec,
                                accent = sec.accentStart,
                                onClick = {
                                    if (sec == AiStudioSection.AI_MODEL_MANAGER) {
                                        onOpenModelManager()
                                    } else {
                                        filterSection = if (filterSection == sec) null else sec
                                    }
                                }
                            )
                        }
                    }
                }

                // AI Model Manager quick status card
                item(key = "hub_model_manager_card") {
                    Surface(
                        onClick = onOpenModelManager,
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.accentCyan.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("ai_studio_model_manager_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            StudioGradientIconBadge(
                                icon = AiStudioSection.AI_MODEL_MANAGER.icon,
                                startColor = AiStudioSection.AI_MODEL_MANAGER.accentStart,
                                endColor = AiStudioSection.AI_MODEL_MANAGER.accentEnd,
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AiStudioSection.AI_MODEL_MANAGER.title,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "$installedCount of ${AiModelId.entries.size} offline models installed (MI-GAN, LaMa, Real-ESRGAN, SwinIR, U²-Net, MODNet...)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Manage",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.accentCyan
                            )
                        }
                    }
                }

                if (displayedSectionsWithTools.isEmpty()) {
                    item(key = "hub_no_matches") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(1.dp, colors.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No studio tools match \"$searchQuery\". Clear search or pick another category.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(18.dp)
                            )
                        }
                    }
                }

                // Sections 1..8 with filtered tools
                items(displayedSectionsWithTools, key = { it.first.id }) { (section, tools) ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surface,
                        border = BorderStroke(1.dp, colors.border)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StudioGradientIconBadge(
                                    icon = section.icon,
                                    startColor = section.accentStart,
                                    endColor = section.accentEnd,
                                    size = 34.dp,
                                    iconSize = 18.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = section.title,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = section.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            tools.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { tool ->
                                        val modelReady = tool.supportedModels.any { m ->
                                            modelsState[m]?.status == ModelInstallStatus.INSTALLED
                                        }
                                        HubToolTile(
                                            tool = tool,
                                            modelReady = modelReady,
                                            onClick = { onOpenTool(tool) },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("ai_studio_tool_${tool.name.lowercase()}")
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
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

@Composable
private fun SectionFilterChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val colors = LocalAiStudioColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.22f) else colors.surface,
        border = BorderStroke(1.dp, if (selected) accent else colors.border),
        modifier = Modifier.minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else colors.textSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) colors.textPrimary else colors.textSecondary
            )
        }
    }
}

@Composable
private fun HubToolTile(
    tool: AiToolId,
    modelReady: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceElevated,
        border = BorderStroke(1.dp, colors.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudioGradientIconBadge(
                icon = tool.icon,
                startColor = tool.accentStart,
                endColor = tool.accentEnd,
                size = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.displayName,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (modelReady) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Offline neural model ready",
                            tint = colors.accentSuccess,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Neural Ready",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = colors.accentSuccess
                        )
                    }
                } else {
                    Text(
                        text = tool.shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun StudioBottomNavBar(
    currentDestination: StudioDestination,
    hasActivePhoto: Boolean,
    onSelectHub: () -> Unit,
    onSelectWorkspace: () -> Unit,
    onSelectModels: () -> Unit
) {
    val colors = LocalAiStudioColors.current
    NavigationBar(
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.navigationBarsPadding()
    ) {
        NavigationBarItem(
            selected = currentDestination == StudioDestination.HUB,
            onClick = onSelectHub,
            icon = { Icon(Icons.Rounded.Home, contentDescription = "Studio Hub") },
            label = { Text("Studio Hub") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = colors.accentPink,
                selectedTextColor = colors.accentPink,
                indicatorColor = colors.accentPink.copy(alpha = 0.14f),
                unselectedIconColor = colors.textSecondary,
                unselectedTextColor = colors.textSecondary
            )
        )
        NavigationBarItem(
            selected = currentDestination == StudioDestination.WORKSPACE,
            onClick = onSelectWorkspace,
            icon = { Icon(Icons.Rounded.Layers, contentDescription = "Workspace") },
            label = { Text(if (hasActivePhoto) "Workspace" else "Canvas") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = colors.accentPurple,
                selectedTextColor = colors.accentPurple,
                indicatorColor = colors.accentPurple.copy(alpha = 0.14f),
                unselectedIconColor = colors.textSecondary,
                unselectedTextColor = colors.textSecondary
            )
        )
        NavigationBarItem(
            selected = currentDestination == StudioDestination.MODEL_MANAGER,
            onClick = onSelectModels,
            icon = { Icon(Icons.Rounded.Downloading, contentDescription = "AI Models") },
            label = { Text("AI Models") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = colors.accentCyan,
                selectedTextColor = colors.accentCyan,
                indicatorColor = colors.accentCyan.copy(alpha = 0.14f),
                unselectedIconColor = colors.textSecondary,
                unselectedTextColor = colors.textSecondary
            )
        )
    }
}
