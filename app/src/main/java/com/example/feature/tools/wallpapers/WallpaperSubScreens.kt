package com.example.feature.tools.wallpapers

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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

@Composable
fun WallpaperCategoriesTab(
    cachedByCategory: Map<String, Int>,
    onSelectCategory: (WallpaperCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = remember { WallpaperCategory.browsableCategories.chunked(2) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wp_categories_header") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Explore Categories", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                Text(
                    "Curated 4K, AMOLED, automotive, anime, space & photography feeds",
                    style = DsType.bodySecondary,
                    color = WpPalette.TextSecondary
                )
            }
        }
        items(rows, key = { pair -> "wp_cat_row_${pair.first().name}" }) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { cat ->
                    val count = cachedByCategory[cat.displayName] ?: 0
                    val grad = Brush.linearGradient(
                        listOf(Color(cat.gradientColors.first), Color(cat.gradientColors.second))
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(104.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { onSelectCategory(cat) }
                            .testTag("wp_cat_card_${cat.name.lowercase()}"),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(grad)
                                .padding(14.dp)
                        ) {
                            Column(
                                modifier = Modifier.align(Alignment.BottomStart),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = cat.displayName,
                                    style = DsType.titleMedium,
                                    color = Color.White,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (count > 0) "$count cached" else "Tap to explore",
                                    style = DsType.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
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

@Composable
fun WallpaperCollectionsTab(
    favorites: List<WallpaperEntity>,
    collections: List<WallpaperCollectionEntity>,
    onOpenWallpaper: (WallpaperEntity) -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCollectionId by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }

    val visibleItems = remember(favorites, selectedCollectionId) {
        if (selectedCollectionId.isBlank()) favorites
        else favorites.filter { it.collectionId == selectedCollectionId }
    }
    val rows = remember(visibleItems) { visibleItems.chunked(2) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wp_col_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Favorites & Collections", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                    Text("${favorites.size} saved wallpapers", style = DsType.bodySecondary, color = WpPalette.TextSecondary)
                }
                OutlinedButton(
                    onClick = { showCreateDialog = true },
                    shape = CircleShape,
                    modifier = Modifier.testTag("wp_new_collection_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Collection")
                }
            }
        }

        item(key = "wp_col_chips") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "wp_col_chip_all") {
                    FilterChip(
                        selected = selectedCollectionId.isBlank(),
                        onClick = { selectedCollectionId = "" },
                        label = { Text("All Favorites (${favorites.size})") }
                    )
                }
                items(collections, key = { it.id }) { col ->
                    val colCount = favorites.count { it.collectionId == col.id }
                    FilterChip(
                        selected = selectedCollectionId == col.id,
                        onClick = { selectedCollectionId = col.id },
                        label = { Text("${col.name} ($colCount)") },
                        trailingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete collection",
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable {
                                        if (selectedCollectionId == col.id) selectedCollectionId = ""
                                        onDeleteCollection(col.id)
                                    }
                            )
                        }
                    )
                }
            }
        }

        if (visibleItems.isEmpty()) {
            item(key = "wp_col_empty") {
                CleanEmptyState(
                    icon = Icons.Rounded.Bookmark,
                    title = "No saved wallpapers yet",
                    subtitle = "Tap the heart or bookmark icon on any wallpaper to build your collection."
                )
            }
        } else {
            items(rows, key = { pair -> "wp_col_row_${pair.first().id}" }) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { wp ->
                        WallpaperGridCard(
                            wallpaper = wp,
                            onClick = { onOpenWallpaper(wp) },
                            onToggleFavorite = { onToggleFavorite(wp) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Collection") },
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
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun WallpaperHistoryTab(
    downloaded: List<WallpaperEntity>,
    recentlyViewed: List<WallpaperEntity>,
    historyEvents: List<WallpaperHistoryEntity>,
    onOpenWallpaper: (WallpaperEntity) -> Unit,
    onDeleteDownload: (WallpaperEntity) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableIntStateOf(0) } // 0 = Downloaded, 1 = Recently Viewed, 2 = Activity Log
    val viewedRows = remember(recentlyViewed) { recentlyViewed.chunked(2) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wp_hist_tabs") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Downloaded (${downloaded.size})",
                    "Viewed (${recentlyViewed.size})",
                    "Log (${historyEvents.size})"
                ).forEachIndexed { idx, label ->
                    FilterChip(
                        selected = mode == idx,
                        onClick = { mode = idx },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }

        when (mode) {
            0 -> {
                if (downloaded.isEmpty()) {
                    item(key = "wp_dl_empty") {
                        CleanEmptyState(
                            icon = Icons.Rounded.DownloadDone,
                            title = "No downloaded wallpapers",
                            subtitle = "Save any wallpaper to store an offline copy inside Pictures/A2Z DroidHub Wallpapers."
                        )
                    }
                } else {
                    items(downloaded, key = { "dl_${it.id}" }) { wp ->
                        WpGlassCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenWallpaper(wp) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                WpAsyncImage(
                                    url = wp.localFileUri ?: wp.thumbUrl,
                                    contentDescription = wp.title,
                                    fallbackHex = wp.dominantColorHex,
                                    modifier = Modifier.size(64.dp)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(wp.title, style = DsType.titleSmall, color = WpPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        wp.localFileName ?: wp.category,
                                        style = DsType.labelSmall,
                                        color = WpPalette.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    WpQualityBadge(wp.qualityTier)
                                }
                                IconButton(onClick = { onDeleteDownload(wp) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete download", tint = WpPalette.CoralErr)
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                if (recentlyViewed.isEmpty()) {
                    item(key = "wp_viewed_empty") {
                        CleanEmptyState(
                            icon = Icons.Rounded.Visibility,
                            title = "Nothing viewed yet",
                            subtitle = "Open any wallpaper in full-screen preview to see it here."
                        )
                    }
                } else {
                    items(viewedRows, key = { pair -> "wp_viewed_row_${pair.first().id}" }) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { wp ->
                                WallpaperGridCard(
                                    wallpaper = wp,
                                    onClick = { onOpenWallpaper(wp) },
                                    onToggleFavorite = {},
                                    showFavoriteButton = false,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            else -> {
                if (historyEvents.isEmpty()) {
                    item(key = "wp_ev_empty") {
                        CleanEmptyState(
                            icon = Icons.Rounded.History,
                            title = "No activity yet",
                            subtitle = "Downloads and Home/Lock screen wallpaper applications are recorded here."
                        )
                    }
                } else {
                    item(key = "wp_ev_clear") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onClearHistory) { Text("Clear Log") }
                        }
                    }
                    items(historyEvents, key = { "ev_${it.id}" }) { ev ->
                        WpGlassCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                WpAsyncImage(
                                    url = ev.thumbUrl,
                                    contentDescription = ev.title,
                                    modifier = Modifier.size(46.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ev.title, style = DsType.body, color = WpPalette.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${ev.eventType} · ${ev.detail} · ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ev.timestampMs))}",
                                        style = DsType.labelSmall,
                                        color = WpPalette.TextSecondary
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

@Composable
fun WallpaperSettingsTab(
    settings: UserSettings,
    sourceHealth: List<SourceHealthStatus>,
    cachedCount: Int,
    onUpdateSettings: (
        dailySync: Boolean?,
        dailyNotif: Boolean?,
        wifiOnly: Boolean?,
        defaultQuality: String?,
        autoApply: String?,
        lowDataMode: Boolean?,
        enabledSourcesCsv: String?
    ) -> Unit,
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "wp_set_sync") {
            WpGlassCard {
                Text("Daily Sync & Fast Data Mode", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Low Data Mode (Fast Thumbnails)", style = DsType.body, color = WpPalette.TextPrimary)
                        Text("Loads ~25 KB grid thumbnails for instant scrolling on slow networks", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperLowDataMode,
                        onCheckedChange = { onUpdateSettings(null, null, null, null, null, it, null) }
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Automatic daily wallpaper updates", style = DsType.body, color = WpPalette.TextPrimary)
                        Text("Fetches fresh Daily New & Trending wallpapers every 24h", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperDailySyncEnabled,
                        onCheckedChange = { onUpdateSettings(it, null, null, null, null, null, null) }
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Daily wallpaper notifications", style = DsType.body, color = WpPalette.TextPrimary)
                        Text(if (hasNotifPerm) "Sends daily spotlight preview notification" else "Tap to grant notification permission", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperDailyNotifEnabled && hasNotifPerm,
                        onCheckedChange = { checked ->
                            if (checked && !hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateSettings(null, checked, null, null, null, null, null)
                            }
                        }
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sync on Wi-Fi only", style = DsType.body, color = WpPalette.TextPrimary)
                        Text("Conserves mobile data during background refresh", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    Switch(
                        checked = settings.wallpaperWifiOnly,
                        onCheckedChange = { onUpdateSettings(null, null, it, null, null, null, null) }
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
                    shape = CircleShape
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Preview Daily Notification")
                }
            }
        }

        item(key = "wp_set_quality") {
            WpGlassCard {
                Text("Preferred Resolution & Auto-Apply", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                Text("Default feed quality filter", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val options = listOf("ALL" to "All", "FHD" to "Full HD+", "QHD_2K" to "2K QHD+", "UHD_4K" to "4K UHD")
                    items(options, key = { it.first }) { (key, label) ->
                        FilterChip(
                            selected = settings.wallpaperDefaultQuality == key,
                            onClick = { onUpdateSettings(null, null, null, key, null, null, null) },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Auto-apply daily spotlight wallpaper", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val targets = listOf("NONE" to "Off", "HOME" to "Home", "LOCK" to "Lock", "BOTH" to "Both")
                    items(targets, key = { it.first }) { (key, label) ->
                        FilterChip(
                            selected = settings.wallpaperAutoApplyTarget == key,
                            onClick = { onUpdateSettings(null, null, null, null, key, null, null) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        item(key = "wp_set_sources") {
            WpGlassCard {
                Column(Modifier.fillMaxWidth()) {
                    Text("Free Keyless Wallpaper Sources", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                    Text("100% open & free APIs — no API keys or tokens required", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                }
                sourceHealth.forEach { st ->
                    val statusColor = when (st.state) {
                        SourceState.OK, SourceState.READY -> WpPalette.EmeraldOk
                        SourceState.DISABLED -> WpPalette.TextSecondary
                        SourceState.RATE_LIMITED -> WpPalette.Gold4K
                        SourceState.ERROR -> WpPalette.CoralErr
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(st.source.displayName, style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong), color = WpPalette.TextPrimary)
                            Text(st.message, style = DsType.labelSmall, color = WpPalette.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        WpPillBadge(
                            text = st.state.name,
                            containerColor = statusColor.copy(alpha = 0.16f),
                            contentColor = statusColor
                        )
                    }
                }
            }
        }

        item(key = "wp_set_cache") {
            WpGlassCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cached Wallpapers ($cachedCount)", style = DsType.titleSmall, color = WpPalette.TextPrimary)
                        Text("Keep favorites & downloaded wallpapers, clear temporary feed & image cache", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    OutlinedButton(onClick = onClearCache, shape = CircleShape) {
                        Text("Clear Cache")
                    }
                }
            }
        }
    }
}
