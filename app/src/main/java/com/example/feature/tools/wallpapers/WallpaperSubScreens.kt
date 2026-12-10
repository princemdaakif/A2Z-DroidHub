package com.example.feature.tools.wallpapers

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.data.local.UserSettings
import com.example.data.local.WallpaperCollectionEntity
import com.example.data.local.WallpaperEntity
import com.example.data.local.WallpaperHistoryEntity
import java.text.DateFormat
import java.util.Date

/**
 * Zedge-Style 2-Column Visual Categories Grid (12 Curated Categories with Live Preview Artwork)
 */
@Composable
fun WallpaperCategoriesTab(
    cachedByCategory: Map<String, Int>,
    categoryPreviewThumbs: Map<WallpaperCategory, String>,
    onOpenCategoryDetail: (WallpaperCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val rows = remember { WallpaperCategory.browsableCategories.chunked(2) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "wp_categories_header") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Explore Categories", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                Text(
                    "12 curated 100% SFW collections ready to browse",
                    style = DsType.bodySecondary,
                    color = WpPalette.TextSecondary
                )
            }
        }
        items(rows, key = { pair -> "wp_cat_row_${pair.first().name}" }) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { cat ->
                    val count = cachedByCategory[cat.displayName] ?: 0
                    val previewUrl = if (cat == WallpaperCategory.ANIME) {
                        cat.resolvedFallbackThumbUrl(context.packageName)
                    } else {
                        categoryPreviewThumbs[cat] ?: cat.resolvedFallbackThumbUrl(context.packageName)
                    }
                    val tintGrad = Brush.linearGradient(
                        listOf(
                            Color(cat.gradientColors.first).copy(alpha = 0.40f),
                            Color(cat.gradientColors.second).copy(alpha = 0.25f)
                        )
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(142.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onOpenCategoryDetail(cat) }
                            .testTag("wp_cat_card_${cat.name.lowercase()}"),
                        shape = RoundedCornerShape(16.dp),
                        color = WpPalette.Surface,
                        border = BorderStroke(1.dp, WpPalette.Border)
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            WpGridThumbImage(
                                url = previewUrl,
                                contentDescription = cat.fullTitle,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxSize()
                            )
                            // Subtle category color tint + smooth dark gradient scrim
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(tintGrad)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0x220B0C10),
                                                Color(0x7A0B0C10),
                                                Color(0xEE0B0C10)
                                            )
                                        )
                                    )
                            )
                            // Top-right badge
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xA60B0C10),
                                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                            ) {
                                Text(
                                    text = if (count > 0) "$count+" else cat.tagBadge,
                                    style = DsType.monoLabel,
                                    color = WpPalette.TextPrimary.copy(alpha = 0.9f),
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            // Bottom-left category title & subtitle
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = cat.fullTitle,
                                    style = DsType.titleSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = cat.subtitle,
                                    style = DsType.labelSmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Streamlined Saved Tab: Favorites | Downloaded | History
 */
@Composable
fun WallpaperSavedTab(
    activeSection: SavedSectionTab,
    favorites: List<WallpaperEntity>,
    collections: List<WallpaperCollectionEntity>,
    downloaded: List<WallpaperEntity>,
    recentlyViewed: List<WallpaperEntity>,
    historyEvents: List<WallpaperHistoryEntity>,
    onSelectSection: (SavedSectionTab) -> Unit,
    onOpenWallpaper: (WallpaperEntity, List<WallpaperEntity>) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onMarkBroken: (String) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onDeleteDownload: (WallpaperEntity) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCollectionId by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    val visibleFavorites = remember(favorites, selectedCollectionId) {
        if (selectedCollectionId.isBlank()) favorites
        else favorites.filter { it.collectionId == selectedCollectionId }
    }
    val favoriteRows = remember(visibleFavorites) { visibleFavorites.chunked(2) }
    val viewedRows = remember(recentlyViewed) { recentlyViewed.chunked(2) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Segmented Filter Pills (Favorites / Downloaded / History)
        item(key = "wp_saved_segment") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(SavedSectionTab.entries, key = { it.name }) { section ->
                    val count = when (section) {
                        SavedSectionTab.FAVORITES -> favorites.size
                        SavedSectionTab.DOWNLOADED -> downloaded.size
                        SavedSectionTab.HISTORY -> recentlyViewed.size
                    }
                    WpSelectPill(
                        label = if (count > 0) "${section.label} ($count)" else section.label,
                        selected = activeSection == section,
                        accentColor = WpPalette.IrisBright,
                        onClick = { onSelectSection(section) },
                        testTag = "wp_saved_${section.name.lowercase()}"
                    )
                }
            }
        }

        when (activeSection) {
            SavedSectionTab.FAVORITES -> {
                item(key = "wp_fav_collections_row") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item(key = "wp_col_all") {
                            WpSelectPill(
                                label = "All (${favorites.size})",
                                selected = selectedCollectionId.isBlank(),
                                accentColor = WpPalette.Cyan,
                                compact = true,
                                onClick = { selectedCollectionId = "" }
                            )
                        }
                        items(collections, key = { it.id }) { col ->
                            val colCount = favorites.count { it.collectionId == col.id }
                            Surface(
                                shape = CircleShape,
                                color = if (selectedCollectionId == col.id) WpPalette.Cyan.copy(alpha = 0.18f) else WpPalette.Surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedCollectionId == col.id) WpPalette.Cyan.copy(alpha = 0.65f) else WpPalette.Border
                                ),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { selectedCollectionId = col.id }
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "${col.name} ($colCount)",
                                        style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                        color = WpPalette.TextPrimary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = "Delete collection",
                                        tint = WpPalette.TextSecondary,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable {
                                                if (selectedCollectionId == col.id) selectedCollectionId = ""
                                                onDeleteCollection(col.id)
                                            }
                                    )
                                }
                            }
                        }
                        item(key = "wp_col_add_btn") {
                            Surface(
                                shape = CircleShape,
                                color = WpPalette.SurfaceHigh,
                                border = BorderStroke(1.dp, WpPalette.Border),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { showCreateDialog = true }
                                    .testTag("wp_new_collection_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = WpPalette.IrisBright, modifier = Modifier.size(15.dp))
                                    Text("New", style = DsType.labelSmall, color = WpPalette.TextPrimary)
                                }
                            }
                        }
                    }
                }

                if (visibleFavorites.isEmpty()) {
                    item(key = "wp_fav_empty") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            CleanEmptyState(
                                icon = Icons.Rounded.Bookmark,
                                title = "No favorites yet",
                                subtitle = "Tap the heart icon on any wallpaper to save it here for instant access."
                            )
                        }
                    }
                } else {
                    items(favoriteRows, key = { pair -> "wp_fav_row_${pair.first().id}_${pair.size}" }) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { wp ->
                                WallpaperGridCard(
                                    wallpaper = wp,
                                    onClick = { onOpenWallpaper(wp, visibleFavorites) },
                                    onToggleFavorite = { onToggleFavorite(wp) },
                                    onBroken = { onMarkBroken(wp.id) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            SavedSectionTab.DOWNLOADED -> {
                if (downloaded.isEmpty()) {
                    item(key = "wp_dl_empty") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            CleanEmptyState(
                                icon = Icons.Rounded.DownloadDone,
                                title = "No downloaded wallpapers",
                                subtitle = "Download HD or 4K wallpapers to store them inside ${WallpaperManagerHelper.GALLERY_RELATIVE_PATH}."
                            )
                        }
                    }
                } else {
                    items(downloaded, key = { "dl_${it.id}" }) { wp ->
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            WpGlassCard(contentPadding = PaddingValues(12.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenWallpaper(wp, downloaded) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    WpGridThumbImage(
                                        url = wp.localFileUri ?: wp.thumbUrl,
                                        contentDescription = wp.title,
                                        fallbackHex = wp.dominantColorHex,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.size(62.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            wp.title,
                                            style = DsType.titleSmall,
                                            color = WpPalette.TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            wp.localFileName ?: wp.category,
                                            style = DsType.labelSmall,
                                            color = WpPalette.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            WpQualityBadge(wp.qualityTier)
                                            Text(
                                                WallpaperParsingAndValidation.formatResolutionLabel(wp.width, wp.height),
                                                style = DsType.labelSmall,
                                                color = WpPalette.TextSecondary
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteDownload(wp) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete download", tint = WpPalette.CoralErr)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SavedSectionTab.HISTORY -> {
                if (recentlyViewed.isEmpty() && historyEvents.isEmpty()) {
                    item(key = "wp_hist_empty") {
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            CleanEmptyState(
                                icon = Icons.Rounded.History,
                                title = "No recent history",
                                subtitle = "Wallpapers you view, download, or apply will appear here."
                            )
                        }
                    }
                } else {
                    if (recentlyViewed.isNotEmpty()) {
                        item(key = "wp_hist_viewed_header") {
                            Text(
                                text = "Recently Viewed",
                                style = DsType.titleSmall,
                                color = WpPalette.TextPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                        items(viewedRows.take(6), key = { pair -> "wp_vrow_${pair.first().id}_${pair.size}" }) { pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { wp ->
                                    WallpaperGridCard(
                                        wallpaper = wp,
                                        onClick = { onOpenWallpaper(wp, recentlyViewed) },
                                        onToggleFavorite = { onToggleFavorite(wp) },
                                        onBroken = { onMarkBroken(wp.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    if (historyEvents.isNotEmpty()) {
                        item(key = "wp_hist_log_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Activity Log", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                                TextButton(onClick = onClearHistory) {
                                    Text("Clear Log", color = WpPalette.CoralErr)
                                }
                            }
                        }
                        items(historyEvents.take(25), key = { "ev_${it.id}" }) { ev ->
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                WpGlassCard(contentPadding = PaddingValues(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        WpGridThumbImage(
                                            url = ev.thumbUrl,
                                            contentDescription = ev.title,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.size(44.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                ev.title,
                                                style = DsType.body,
                                                color = WpPalette.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${ev.eventType.replace('_', ' ')} · ${ev.detail} · ${
                                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                                        .format(Date(ev.timestampMs))
                                                }",
                                                style = DsType.labelSmall,
                                                color = WpPalette.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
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

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = WpPalette.Surface,
            title = { Text("New Collection", color = WpPalette.TextPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Collection name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateCollection(name)
                        showCreateDialog = false
                    },
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = WpPalette.Iris)
                ) { Text("Create", color = Color.White) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Clean Obsidian Settings Tab:
 * - Preferred Download Quality, Fast Load / Low Data Mode, Auto-Apply Daily Spotlight
 * - Interactive Free Keyless Source Toggles (all 6 APIs)
 * - Live Disk Cache Size + Safe Clear Cache
 */
@Composable
fun WallpaperSettingsTab(
    settings: UserSettings,
    sourceHealth: List<SourceHealthStatus>,
    cachedCount: Int,
    cacheSizeBytes: Long,
    onUpdateSettings: (
        dailySync: Boolean?,
        dailyNotif: Boolean?,
        wifiOnly: Boolean?,
        defaultQuality: String?,
        autoApply: String?,
        lowDataMode: Boolean?,
        enabledSourcesCsv: String?
    ) -> Unit,
    onToggleSource: (WallpaperSourceId, Boolean) -> Unit,
    onTestNotification: () -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var hasNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotifPerm = granted
        if (granted) onUpdateSettings(null, true, null, null, null, null, null)
    }

    val enabledSourceSet = remember(settings.wallpaperEnabledSourcesCsv) {
        val tokens = settings.wallpaperEnabledSourcesCsv
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .toSet()
        val parsed = WallpaperSourceId.entries.filter { it.name in tokens }.toSet()
        parsed.ifEmpty { WallpaperSourceId.entries.toSet() }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Permanently Locked 100% SFW Content Curation Guard Card
        item(key = "wp_set_sfw_guard") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("wp_sfw_locked_card"),
                shape = RoundedCornerShape(18.dp),
                color = WpPalette.Surface,
                border = BorderStroke(1.dp, WpPalette.SfwEmeraldAccent.copy(alpha = 0.42f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(WpPalette.SfwEmeraldFill.copy(alpha = 0.10f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "SFW Content Curation Guard",
                                style = DsType.titleSmall,
                                color = WpPalette.TextPrimary
                            )
                            Text(
                                text = "Permanently locked for safe, family-friendly results",
                                style = DsType.labelSmall,
                                color = WpPalette.SfwEmeraldAccent
                            )
                        }
                        WpSfwSafeBadge()
                    }

                    HorizontalDivider(thickness = 0.5.dp, color = WpPalette.SfwEmeraldAccent.copy(alpha = 0.22f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).padding(end = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Content Filtering: Enabled",
                                style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                color = WpPalette.TextPrimary
                            )
                            Text(
                                text = "Strictly SFW mode",
                                style = DsType.labelSmall,
                                color = WpPalette.SfwEmeraldAccent
                            )
                            Text(
                                text = "Categories: Safely Curated",
                                style = DsType.labelSmall,
                                color = WpPalette.TextSecondary
                            )
                        }
                        Switch(
                            checked = true,
                            onCheckedChange = null,
                            enabled = false,
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = WpPalette.SfwEmeraldFill,
                                checkedThumbColor = Color.White,
                                disabledCheckedTrackColor = WpPalette.SfwEmeraldFill.copy(alpha = 0.85f),
                                disabledCheckedThumbColor = Color.White,
                                disabledCheckedBorderColor = WpPalette.SfwEmeraldAccent
                            ),
                            modifier = Modifier.testTag("wp_sfw_locked_switch")
                        )
                    }
                }
            }
        }

        // Quality & Fast Load
        item(key = "wp_set_quality") {
            WpGlassCard {
                Text("Quality & Performance", style = DsType.titleSmall, color = WpPalette.TextPrimary)

                Text("Preferred Download Quality", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf(
                        "ALL" to "Auto HD",
                        "FHD" to "Full HD+",
                        "QHD_2K" to "2K QHD+",
                        "UHD_4K" to "4K UHD"
                    )
                    items(options, key = { it.first }) { (key, label) ->
                        WpSelectPill(
                            label = label,
                            selected = settings.wallpaperDefaultQuality == key,
                            accentColor = WpPalette.IrisBright,
                            compact = true,
                            onClick = { onUpdateSettings(null, null, null, key, null, null, null) }
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)

                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Fast Load / Low Data Mode", style = DsType.body, color = WpPalette.TextPrimary)
                        Text(
                            "Loads ultra-light ~25 KB grid thumbnails for instant scrolling; downloads full HD/4K on demand",
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.wallpaperLowDataMode,
                        onCheckedChange = { onUpdateSettings(null, null, null, null, null, it, null) },
                        colors = SwitchDefaults.colors(checkedTrackColor = WpPalette.Iris)
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)

                Text("Auto-Apply Daily Spotlight", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val targets = listOf("NONE" to "Off", "HOME" to "Home", "LOCK" to "Lock", "BOTH" to "Both")
                    items(targets, key = { it.first }) { (key, label) ->
                        WpSelectPill(
                            label = label,
                            selected = settings.wallpaperAutoApplyTarget == key,
                            accentColor = WpPalette.Cyan,
                            compact = true,
                            onClick = { onUpdateSettings(null, null, null, null, key, null, null) }
                        )
                    }
                }
            }
        }

        // Daily Sync & Notifications
        item(key = "wp_set_sync") {
            WpGlassCard {
                Text("Daily Spotlight Refresh", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Automatic daily refresh", style = DsType.body, color = WpPalette.TextPrimary)
                        Text("Refreshes Daily Trending & Spotlight picks every 24 hours", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperDailySyncEnabled,
                        onCheckedChange = { onUpdateSettings(it, null, null, null, null, null, null) },
                        colors = SwitchDefaults.colors(checkedTrackColor = WpPalette.Iris)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Daily spotlight notification", style = DsType.body, color = WpPalette.TextPrimary)
                        Text(
                            if (hasNotifPerm) "Preview today's featured wallpaper" else "Tap to allow notifications",
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.wallpaperDailyNotifEnabled && hasNotifPerm,
                        onCheckedChange = { checked ->
                            if (checked && !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateSettings(null, checked, null, null, null, null, null)
                            }
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = WpPalette.Iris)
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Background sync on Wi-Fi only", style = DsType.body, color = WpPalette.TextPrimary)
                        Text("Saves mobile data during overnight syncs", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperWifiOnly,
                        onCheckedChange = { onUpdateSettings(null, null, it, null, null, null, null) },
                        colors = SwitchDefaults.colors(checkedTrackColor = WpPalette.Iris)
                    )
                }
                OutlinedButton(
                    onClick = {
                        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onTestNotification()
                        }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, WpPalette.Border)
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp), tint = WpPalette.Cyan)
                    Spacer(Modifier.width(6.dp))
                    Text("Test Daily Notification", color = WpPalette.TextPrimary)
                }
            }
        }

        // Interactive Free Keyless Sources
        item(key = "wp_set_sources") {
            WpGlassCard {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Free Keyless Sources", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                    Text(
                        "100% open wallpaper APIs — zero API keys or logins required",
                        style = DsType.labelSmall,
                        color = WpPalette.TextSecondary
                    )
                }
                sourceHealth.forEachIndexed { idx, st ->
                    if (idx > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)
                    }
                    val isEnabled = st.source in enabledSourceSet
                    val statusColor = when {
                        !isEnabled -> WpPalette.TextSecondary
                        st.state == SourceState.OK || st.state == SourceState.READY -> WpPalette.EmeraldOk
                        st.state == SourceState.RATE_LIMITED -> WpPalette.Gold4K
                        else -> WpPalette.CoralErr
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    st.source.displayName,
                                    style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
                                    color = if (isEnabled) WpPalette.TextPrimary else WpPalette.TextSecondary
                                )
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                            }
                            Text(
                                st.message,
                                style = DsType.labelSmall,
                                color = WpPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { onToggleSource(st.source, it) },
                            colors = SwitchDefaults.colors(checkedTrackColor = WpPalette.EmeraldOk),
                            modifier = Modifier.testTag("wp_source_toggle_${st.source.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Live Cache Storage Card
        item(key = "wp_set_cache") {
            val formattedSize = remember(cacheSizeBytes) {
                if (cacheSizeBytes <= 0L) "0 KB" else WallpaperParsingAndValidation.formatFileSizeLabel(cacheSizeBytes)
            }
            WpGlassCard {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Disk Image Cache", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                        Text(
                            "$formattedSize used · $cachedCount cached entries",
                            style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                            color = WpPalette.Cyan
                        )
                        Text(
                            "Clears temporary thumbnails & feed cache (favorites & downloads stay safe)",
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary
                        )
                    }
                    OutlinedButton(
                        onClick = onClearCache,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, WpPalette.Border),
                        modifier = Modifier.testTag("wp_clear_cache_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp), tint = WpPalette.CoralErr)
                        Spacer(Modifier.width(5.dp))
                        Text("Clear", color = WpPalette.TextPrimary, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}
