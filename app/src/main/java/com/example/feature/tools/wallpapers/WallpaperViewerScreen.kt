package com.example.feature.tools.wallpapers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.data.local.WallpaperCollectionEntity
import com.example.data.local.WallpaperEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class LivePreviewMode(val label: String) {
    CLEAN("Clean"),
    HOME("Home Preview"),
    LOCK("Lock Preview")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WallpaperViewerScreen(
    wallpaper: WallpaperEntity,
    downloadProgress: Float?,
    isApplying: Boolean,
    collections: List<WallpaperCollectionEntity>,
    onClose: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onApply: (WallpaperTarget) -> Unit,
    onCreateCollection: (String) -> Unit,
    onAssignCollection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var previewMode by remember(wallpaper.id) { mutableStateOf(LivePreviewMode.CLEAN) }
    var scale by remember(wallpaper.id) { mutableFloatStateOf(1f) }
    var offset by remember(wallpaper.id) { mutableStateOf(Offset.Zero) }
    var showApplySheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showCollectionDialog by remember { mutableStateOf(false) }

    val displayUrl = remember(wallpaper) {
        wallpaper.localFileUri?.takeIf { it.isNotBlank() }
            ?: wallpaper.previewUrl.ifBlank { wallpaper.fullUrl }
    }
    val viewerImageRequest = remember(context, displayUrl) {
        ImageRequest.Builder(context)
            .data(displayUrl)
            .crossfade(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Pinch-to-zoom & pan interactive image canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(wallpaper.id) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.4f
                            }
                        }
                    )
                }
                .pointerInput(wallpaper.id) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offset = if (nextScale <= 1.02f) {
                            Offset.Zero
                        } else {
                            Offset(
                                x = (offset.x + pan.x).coerceIn(-600f * nextScale, 600f * nextScale),
                                y = (offset.y + pan.y).coerceIn(-900f * nextScale, 900f * nextScale)
                            )
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            SubcomposeAsyncImage(
                model = viewerImageRequest,
                contentDescription = wallpaper.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    ),
                loading = {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = WpPalette.IrisBright)
                    }
                }
            )
        }

        // Realistic Live Preview Overlays (Home Screen / Lock Screen)
        when (previewMode) {
            LivePreviewMode.HOME -> HomeScreenMockupOverlay(Modifier.fillMaxSize())
            LivePreviewMode.LOCK -> LockScreenMockupOverlay(Modifier.fillMaxSize())
            LivePreviewMode.CLEAN -> Unit
        }

        // Top Bar overlay
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color(0xCC05070E), Color.Transparent)))
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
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
                    Surface(
                        shape = CircleShape,
                        color = Color(0x99101628)
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("viewer_back_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close viewer",
                                tint = Color.White
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = wallpaper.title,
                            style = DsType.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WpQualityBadge(wallpaper.qualityTier)
                            Text(
                                text = WallpaperParsingAndValidation.formatResolutionLabel(wallpaper.width, wallpaper.height),
                                style = DsType.labelSmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (scale > 1.05f) {
                        Surface(shape = CircleShape, color = Color(0x99101628)) {
                            IconButton(onClick = { scale = 1f; offset = Offset.Zero }) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset zoom", tint = Color.White)
                            }
                        }
                    }
                    Surface(shape = CircleShape, color = Color(0x99101628)) {
                        IconButton(
                            onClick = { showInfoSheet = true },
                            modifier = Modifier.testTag("viewer_info_btn")
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = "Wallpaper info", tint = Color.White)
                        }
                    }
                }
            }

            // Live Preview Toggle Strip
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LivePreviewMode.entries.forEach { mode ->
                    val selected = previewMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = { previewMode = mode },
                        label = { Text(mode.label, style = DsType.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0x88101628),
                            selectedContainerColor = WpPalette.Iris,
                            labelColor = Color.White,
                            selectedLabelColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.testTag("viewer_preview_${mode.name.lowercase()}")
                    )
                }
            }
        }

        // Bottom Controls Bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xDD101628)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("viewer_favorite_btn")
                ) {
                    Icon(
                        imageVector = if (wallpaper.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (wallpaper.isFavorite) Color(0xFFF43F5E) else Color.White
                    )
                }

                IconButton(
                    onClick = { showCollectionDialog = true },
                    modifier = Modifier.testTag("viewer_collection_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BookmarkAdd,
                        contentDescription = "Save to collection",
                        tint = if (wallpaper.collectionId.isNotBlank()) WpPalette.Cyan else Color.White
                    )
                }

                val isDownloaded = !wallpaper.localFileUri.isNullOrBlank()
                OutlinedButton(
                    onClick = onDownload,
                    enabled = downloadProgress == null,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("viewer_download_btn")
                ) {
                    when {
                        downloadProgress != null -> {
                            CircularProgressIndicator(
                                progress = { downloadProgress },
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = WpPalette.Cyan
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("${(downloadProgress * 100).toInt()}%", color = Color.White)
                        }
                        isDownloaded -> {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = WpPalette.EmeraldOk, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Saved", color = Color.White)
                        }
                        else -> {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save")
                        }
                    }
                }

                Button(
                    onClick = { showApplySheet = true },
                    enabled = !isApplying,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("viewer_apply_btn")
                ) {
                    if (isApplying) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = WpPalette.Background)
                        Spacer(Modifier.width(6.dp))
                        Text("Applying")
                    } else {
                        Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Set Wallpaper")
                    }
                }
            }
        }
    }

    if (showApplySheet) {
        ModalBottomSheet(
            onDismissRequest = { showApplySheet = false },
            containerColor = WpPalette.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Set Wallpaper As", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                Text(
                    "Choose where to apply \"${wallpaper.title}\"",
                    style = DsType.bodySecondary,
                    color = WpPalette.TextSecondary
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Home,
                    title = "Home Screen",
                    subtitle = "Update your app launcher backdrop",
                    tag = "apply_home_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(WallpaperTarget.HOME)
                    }
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Lock,
                    title = "Lock Screen",
                    subtitle = "Set as your lock screen wallpaper",
                    tag = "apply_lock_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(WallpaperTarget.LOCK)
                    }
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Smartphone,
                    title = "Both Home & Lock",
                    subtitle = "Apply uniformly across both screens",
                    tag = "apply_both_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(WallpaperTarget.BOTH)
                    }
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            containerColor = WpPalette.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .windowInsetsPadding(WindowInsets.navigationBars),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Wallpaper Details & License", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                    IconButton(onClick = { showInfoSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close info")
                    }
                }
                InfoRow("Category", wallpaper.category)
                InfoRow("Quality", "${WallpaperParsingAndValidation.qualityBadgeLabel(wallpaper.qualityTier)} (${WallpaperParsingAndValidation.formatResolutionLabel(wallpaper.width, wallpaper.height)})")
                InfoRow("File Size", WallpaperParsingAndValidation.formatFileSizeLabel(wallpaper.fileSizeBytes))
                InfoRow("Source", wallpaper.sourceProvider)
                InfoRow("Creator", wallpaper.author.ifBlank { "Community Contributor" })
                InfoRow("License", wallpaper.licenseName.ifBlank { "Open License" })
                if (wallpaper.appliedTarget.isNotBlank()) {
                    InfoRow("Last Applied", wallpaper.appliedTarget)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (wallpaper.sourcePageUrl.startsWith("http")) {
                        OutlinedButton(onClick = { runCatching { uriHandler.openUri(wallpaper.sourcePageUrl) } }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Source Page")
                        }
                    }
                    if (wallpaper.licenseUrl.startsWith("http")) {
                        OutlinedButton(onClick = { runCatching { uriHandler.openUri(wallpaper.licenseUrl) } }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("View License")
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showCollectionDialog) {
        CollectionPickerDialog(
            collections = collections,
            currentCollectionId = wallpaper.collectionId,
            onDismiss = { showCollectionDialog = false },
            onSelectCollection = { cid ->
                onAssignCollection(cid)
                showCollectionDialog = false
            },
            onCreateCollection = onCreateCollection
        )
    }
}

@Composable
private fun HomeScreenMockupOverlay(modifier: Modifier = Modifier) {
    val nowTime = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
    val nowDate = remember { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()) }
    Box(modifier = modifier.padding(top = 112.dp, bottom = 94.dp, start = 20.dp, end = 20.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(nowTime, fontSize = 44.sp, fontWeight = DesignTokens.WeightRegular, color = Color.White)
            Text(nowDate, style = DsType.titleSmall, color = Color.White.copy(alpha = 0.9f))
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x9918213A),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                        Text("Search apps & web", style = DsType.bodySecondary, color = Color.White.copy(alpha = 0.75f))
                    }
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                listOf(
                    Color(0xFF10B981),
                    Color(0xFF3B82F6),
                    Color(0xFF8B5CF6),
                    Color(0xFFF59E0B)
                ).forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(color.copy(alpha = 0.9f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LockScreenMockupOverlay(modifier: Modifier = Modifier) {
    val nowTime = remember { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()) }
    val nowDate = remember { SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(Date()) }
    Box(modifier = modifier.padding(top = 122.dp, bottom = 104.dp, start = 24.dp, end = 24.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
            Text(nowTime, fontSize = 68.sp, fontWeight = DesignTokens.WeightRegular, color = Color.White)
            Text(nowDate, style = DsType.titleSmall, color = Color.White.copy(alpha = 0.9f))
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x88101628),
                modifier = Modifier.size(58.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }
            Text("Swipe up to unlock", style = DsType.labelSmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun ApplyOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(16.dp),
        color = WpPalette.SurfaceHigh
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(WpPalette.IrisContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = WpPalette.IrisBright)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = DsType.titleSmall, color = WpPalette.TextPrimary)
                Text(subtitle, style = DsType.bodySecondary, color = WpPalette.TextSecondary)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = DsType.label, color = WpPalette.TextSecondary)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = DsType.body.copy(fontWeight = DesignTokens.WeightStrong),
            color = WpPalette.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun CollectionPickerDialog(
    collections: List<WallpaperCollectionEntity>,
    currentCollectionId: String,
    onDismiss: () -> Unit,
    onSelectCollection: (String) -> Unit,
    onCreateCollection: (String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save to Collection") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                collections.forEach { col ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (col.id == currentCollectionId) WpPalette.IrisContainer else WpPalette.SurfaceHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelectCollection(col.id) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(col.name, style = DsType.body, color = WpPalette.TextPrimary)
                            if (col.id == currentCollectionId) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = WpPalette.IrisBright, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New collection name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateCollection(newName)
                            newName = ""
                        }
                    },
                    enabled = newName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create Collection")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
