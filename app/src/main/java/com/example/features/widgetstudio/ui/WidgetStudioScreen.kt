package com.example.features.widgetstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddToHomeScreen
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsStudioUiState
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun WidgetStudioScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WidgetStudioViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    BackHandler {
        if (state.activeTab != 0) {
            viewModel.selectTab(0)
        } else {
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WsPalette.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ws_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = WsPalette.TextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Widget Studio",
                        color = WsPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        text = "12 original styles • 8 live Android widgets",
                        color = WsPalette.TextSecondary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp
                    )
                }
                IconButton(
                    onClick = viewModel::refreshAllHomeWidgets,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ws_refresh_all_button")
                ) {
                    if (state.isRefreshing) {
                        CircularProgressIndicator(color = WsPalette.AccentBright, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh all widgets", tint = WsPalette.AccentBright)
                    }
                }
            }

            // Inline Feedback Banner
            state.feedbackMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = WsPalette.Success.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, WsPalette.Success.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clickable(onClick = viewModel::clearFeedback)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = WsPalette.Success, modifier = Modifier.size(16.dp))
                        Text(msg, color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    }
                }
            }

            // Main Content
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                AnimatedContent(
                    targetState = state.activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "ws_tab_anim"
                ) { tab ->
                    when (tab) {
                        0 -> GalleryTab(
                            state = state,
                            onSelectCategory = viewModel::selectCategory,
                            onOpenEditor = viewModel::openInEditor
                        )
                        1 -> EditorTab(
                            state = state,
                            onConfigChange = viewModel::updateEditorConfig,
                            onSave = { viewModel.saveEditorDesign(favorite = false) },
                            onFavorite = { viewModel.saveEditorDesign(favorite = true) },
                            onPin = viewModel::addEditorWidgetToHomeScreen
                        )
                        2 -> MyWidgetsTab(
                            state = state,
                            onEdit = viewModel::editExistingConfig,
                            onPin = viewModel::pinSavedWidget,
                            onToggleFav = viewModel::toggleFavorite,
                            onDelete = viewModel::deleteTemplate,
                            onRefreshAll = viewModel::refreshAllHomeWidgets
                        )
                        else -> FavoritesTab(
                            state = state,
                            onEdit = viewModel::editExistingConfig,
                            onPin = viewModel::pinSavedWidget,
                            onToggleFav = viewModel::toggleFavorite
                        )
                    }
                }
            }

            // Floating Bottom Navigation
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = WsPalette.Surface,
                border = BorderStroke(1.dp, WsPalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    WsTabButton("Gallery", Icons.Rounded.GridView, state.activeTab == 0, "ws_tab_gallery", { viewModel.selectTab(0) }, Modifier.weight(1f))
                    WsTabButton("Customize", Icons.Rounded.Tune, state.activeTab == 1, "ws_tab_editor", { viewModel.selectTab(1) }, Modifier.weight(1f))
                    WsTabButton("My Widgets", Icons.Rounded.Widgets, state.activeTab == 2, "ws_tab_my", { viewModel.selectTab(2) }, Modifier.weight(1f))
                    WsTabButton("Favorites", Icons.Rounded.Bookmark, state.activeTab == 3, "ws_tab_fav", { viewModel.selectTab(3) }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GalleryTab(
    state: WsStudioUiState,
    onSelectCategory: (WsWidgetKind?) -> Unit,
    onOpenEditor: (WsWidgetKind, WsDesignStyle) -> Unit
) {
    val showcased = if (state.selectedCategory != null) {
        listOf(state.selectedCategory)
    } else {
        WsWidgetKind.entries
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Category Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CategoryPill("All", state.selectedCategory == null) { onSelectCategory(null) }
            WsWidgetKind.entries.forEach { kind ->
                CategoryPill(kind.title.substringBefore(" "), state.selectedCategory == kind) {
                    onSelectCategory(kind)
                }
            }
        }

        // Featured 12 Style Previews
        val featuredStyles = listOf(
            WsDesignStyle.NOTHING_OS,
            WsDesignStyle.ONE_UI,
            WsDesignStyle.COLOR_OS,
            WsDesignStyle.OXYGEN_OS,
            WsDesignStyle.PIXEL_UI,
            WsDesignStyle.HYPER_OS,
            WsDesignStyle.IOS_INSPIRED,
            WsDesignStyle.CYBERPUNK,
            WsDesignStyle.AMOLED_BLACK,
            WsDesignStyle.GLASSMORPHISM,
            WsDesignStyle.MINIMAL,
            WsDesignStyle.CLASSIC
        )

        showcased.forEachIndexed { idx, kind ->
            val previewStyle = featuredStyles[idx % featuredStyles.size]
            val previewCfg = WsWidgetConfig(
                id = "gallery_${kind.name}_${previewStyle.name}",
                title = "${kind.title} · ${previewStyle.displayName}",
                kind = kind,
                style = previewStyle,
                size = kind.defaultSize,
                font = previewStyle.defaultFont,
                cornerRadiusDp = previewStyle.defaultCornerDp
            )
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = WsPalette.Surface,
                border = BorderStroke(1.dp, WsPalette.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ws_gallery_card_${kind.name}")
                    .clickable { onOpenEditor(kind, previewStyle) }
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(kind.title, color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("${kind.subtitle} • ${previewStyle.displayName} (${kind.defaultSize.label})", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                        }
                        Text("Customize →", color = WsPalette.AccentBright, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                    WsLiveWidgetPreview(config = previewCfg, snapshot = state.liveSnapshot, compact = true)
                }
            }
        }

        // Add-to-Home-Screen Instructions Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = WsPalette.SurfaceElevated,
            border = BorderStroke(1.dp, WsPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("How to add widgets to your Home Screen", color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("1. Open any widget above, pick your style & fields, then tap Add to Home Screen.", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                Text("2. Or long-press your home screen → Widgets → A2Z DroidHub → drag any Widget Studio widget.", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                Text("3. Resize freely by dragging widget edges. Metrics unavailable on your Android version display honestly as N/A or Perm.", color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun EditorTab(
    state: WsStudioUiState,
    onConfigChange: (WsWidgetConfig) -> Unit,
    onSave: () -> Unit,
    onFavorite: () -> Unit,
    onPin: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        WsLiveWidgetPreview(config = state.editorConfig, snapshot = state.liveSnapshot)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPin,
                colors = ButtonDefaults.buttonColors(containerColor = WsPalette.Accent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1.4f)
                    .height(52.dp)
                    .testTag("ws_add_home_button")
            ) {
                Icon(Icons.Rounded.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add to Home", color = Color.White, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = onSave,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, WsPalette.Border),
                modifier = Modifier
                    .weight(0.9f)
                    .height(52.dp)
                    .testTag("ws_save_design_button")
            ) {
                Text("Save", color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = WsPalette.SurfaceElevated,
                border = BorderStroke(1.dp, WsPalette.Border),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("ws_fav_design_button")
                    .clickable(onClick = onFavorite)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (state.editorConfig.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Save as favorite",
                        tint = if (state.editorConfig.isFavorite) Color(0xFFEF4444) else WsPalette.TextSecondary
                    )
                }
            }
        }

        WsEditorControls(config = state.editorConfig, onConfigChange = onConfigChange)
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun MyWidgetsTab(
    state: WsStudioUiState,
    onEdit: (WsWidgetConfig) -> Unit,
    onPin: (WsWidgetConfig) -> Unit,
    onToggleFav: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRefreshAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = WsPalette.Surface,
            border = BorderStroke(1.dp, WsPalette.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pinned on Home Screen: ${state.pinnedWidgetIds.size}", color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Saved designs: ${state.savedDesigns.size} • Auto-updates via WorkManager & power broadcasts", color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                }
                OutlinedButton(onClick = onRefreshAll, shape = RoundedCornerShape(12.dp)) {
                    Text("Refresh", color = WsPalette.AccentBright, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                }
            }
        }

        if (state.savedDesigns.isEmpty()) {
            Text(
                text = "No saved custom designs yet. Customize any widget and tap Save or Add to Home.",
                color = WsPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            state.savedDesigns.forEach { cfg ->
                SavedDesignCard(
                    cfg = cfg,
                    state = state,
                    onEdit = { onEdit(cfg) },
                    onPin = { onPin(cfg) },
                    onToggleFav = { onToggleFav(cfg.id) },
                    onDelete = { onDelete(cfg.id) }
                )
            }
        }
    }
}

@Composable
private fun FavoritesTab(
    state: WsStudioUiState,
    onEdit: (WsWidgetConfig) -> Unit,
    onPin: (WsWidgetConfig) -> Unit,
    onToggleFav: (String) -> Unit
) {
    val favs = state.savedDesigns.filter { it.isFavorite }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (favs.isEmpty()) {
            Text(
                text = "Tap the heart icon on any saved widget design to pin it here for quick access.",
                color = WsPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp)
            )
        } else {
            favs.forEach { cfg ->
                SavedDesignCard(
                    cfg = cfg,
                    state = state,
                    onEdit = { onEdit(cfg) },
                    onPin = { onPin(cfg) },
                    onToggleFav = { onToggleFav(cfg.id) },
                    onDelete = null
                )
            }
        }
    }
}

@Composable
private fun SavedDesignCard(
    cfg: WsWidgetConfig,
    state: WsStudioUiState,
    onEdit: () -> Unit,
    onPin: () -> Unit,
    onToggleFav: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = WsPalette.Surface,
        border = BorderStroke(1.dp, WsPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(cfg.title, color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${cfg.style.displayName} • ${cfg.size.label} • ${cfg.refreshMinutes}m", color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
                }
                IconButton(onClick = onToggleFav, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (cfg.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Toggle favorite",
                        tint = if (cfg.isFavorite) Color(0xFFEF4444) else WsPalette.TextMuted
                    )
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete design", tint = WsPalette.TextMuted)
                    }
                }
            }
            WsLiveWidgetPreview(config = cfg, snapshot = state.liveSnapshot, compact = true)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Edit", color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily)
                }
                Button(onClick = onPin, colors = ButtonDefaults.buttonColors(containerColor = WsPalette.Accent), shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Add to Home", color = Color.White, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CategoryPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) WsPalette.Accent.copy(alpha = 0.25f) else WsPalette.Surface,
        border = BorderStroke(1.dp, if (selected) WsPalette.AccentBright else WsPalette.Border),
        modifier = Modifier
            .height(48.dp)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(label, color = if (selected) WsPalette.AccentBright else WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun WsTabButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) WsPalette.Accent.copy(alpha = 0.22f) else Color.Transparent)
            .testTag(tag)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = if (selected) WsPalette.AccentBright else WsPalette.TextSecondary, modifier = Modifier.size(20.dp))
        Text(label, color = if (selected) WsPalette.AccentBright else WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}
