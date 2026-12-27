package com.example.feature.tools.wallpapers

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.data.local.WallpaperCollectionEntity
import com.example.data.local.WallpaperEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class LivePreviewMode(val label: String) {
    CLEAN("Clean"),
    HOME("Home"),
    LOCK("Lock")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WallpaperViewerScreen(
    wallpapers: List<WallpaperEntity>,
    currentWallpaper: WallpaperEntity,
    similarWallpapers: List<WallpaperEntity>,
    downloadProgressMap: Map<String, Float>,
    isApplying: Boolean,
    isPreparingAction: Boolean,
    collections: List<WallpaperCollectionEntity>,
    onPageChanged: (WallpaperEntity) -> Unit,
    onClose: () -> Unit,
    onToggleFavorite: (WallpaperEntity) -> Unit,
    onDownload: (WallpaperEntity) -> Unit,
    onApply: (WallpaperEntity, WallpaperTarget, WallpaperCropSpec?) -> Unit,
    onReport: (WallpaperEntity) -> Unit,
    onOpenCredits: () -> Unit,
    onShare: (WallpaperEntity) -> Unit,
    onCropAndSet: (WallpaperEntity) -> Unit,
    onOpenSimilar: (WallpaperEntity) -> Unit,
    onCreateCollection: (String) -> Unit,
    onAssignCollection: (WallpaperEntity, String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val imageLoader = remember(context) { WallpaperNetworkAndImageCache.getImageLoader(context) }

    val safeList = remember(wallpapers, currentWallpaper) {
        wallpapers.ifEmpty { listOf(currentWallpaper) }
    }
    val targetIndex = remember(safeList, currentWallpaper.id) {
        safeList.indexOfFirst { it.id == currentWallpaper.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = targetIndex, pageCount = { safeList.size })

    var chromeVisible by remember { mutableStateOf(true) }
    var previewMode by remember { mutableStateOf(LivePreviewMode.CLEAN) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var showApplySheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var showSimilarSheet by remember { mutableStateOf(false) }
    var showCollectionDialog by remember { mutableStateOf(false) }
    var showReportConfirmDialog by remember { mutableStateOf(false) }
    val hdLoadingMap = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(targetIndex, safeList.size) {
        if (targetIndex in safeList.indices && pagerState.currentPage != targetIndex) {
            pagerState.scrollToPage(targetIndex)
        }
    }

    LaunchedEffect(pagerState.currentPage, safeList) {
        scale = 1f
        offset = Offset.Zero
        val active = safeList.getOrNull(pagerState.currentPage)
        if (active != null) {
            onPageChanged(active)
        }
        listOf(pagerState.currentPage + 1, pagerState.currentPage + 2, pagerState.currentPage - 1)
            .filter { it in safeList.indices }
            .forEach { idx ->
                val adj = safeList[idx]
                if (adj.thumbUrl.isNotBlank()) {
                    val req = ImageRequest.Builder(context)
                        .data(adj.thumbUrl)
                        .allowHardware(true)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .build()
                    imageLoader.enqueue(req)
                }
            }
    }

    val activeWallpaper = safeList.getOrNull(pagerState.currentPage) ?: currentWallpaper
    val activeDownloadProgress = downloadProgressMap[activeWallpaper.id]
    val isActiveHdLoading = hdLoadingMap[activeWallpaper.id] == true
    val heartScale by animateFloatAsState(
        targetValue = if (activeWallpaper.isFavorite) 1.18f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "viewer_heart_scale"
    )

    val hasCustomCrop = scale > 1.02f || abs(offset.x) > 8f || abs(offset.y) > 8f
    val activeCropSpec: WallpaperCropSpec? = if (hasCustomCrop && viewportWidthPx > 0 && viewportHeightPx > 0) {
        WallpaperCropSpec(
            scale = scale,
            panFractionX = offset.x / viewportWidthPx.toFloat(),
            panFractionY = offset.y / viewportHeightPx.toFloat()
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { size ->
                viewportWidthPx = size.width
                viewportHeightPx = size.height
            }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = scale <= 1.02f,
            beyondViewportPageCount = 1,
            key = { idx -> safeList[idx].id },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val pageWallpaper = safeList[page]
            val isCurrentPage = page == pagerState.currentPage

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pageWallpaper.id) {
                        detectTapGestures(
                            onTap = { chromeVisible = !chromeVisible },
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
                    .pointerInput(pageWallpaper.id) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pointerCount = event.changes.count { it.pressed }
                                if (pointerCount >= 2 || scale > 1.02f) {
                                    val zoomChange = event.calculateZoom()
                                    val panChange = event.calculatePan()
                                    val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                                    scale = nextScale
                                    offset = if (nextScale <= 1.02f) {
                                        Offset.Zero
                                    } else {
                                        Offset(
                                            x = (offset.x + panChange.x).coerceIn(-620f * nextScale, 620f * nextScale),
                                            y = (offset.y + panChange.y).coerceIn(-920f * nextScale, 920f * nextScale)
                                        )
                                    }
                                    if (pointerCount >= 2 || nextScale > 1.02f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                WpProgressiveFullImage(
                    thumbUrl = pageWallpaper.thumbUrl,
                    previewUrl = pageWallpaper.previewUrl,
                    fullUrl = pageWallpaper.fullUrl,
                    localUri = pageWallpaper.localFileUri,
                    contentDescription = pageWallpaper.title,
                    onHdLoadingChanged = { loading ->
                        hdLoadingMap[pageWallpaper.id] = loading
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = if (isCurrentPage) scale else 1f,
                            scaleY = if (isCurrentPage) scale else 1f,
                            translationX = if (isCurrentPage) offset.x else 0f,
                            translationY = if (isCurrentPage) offset.y else 0f
                        )
                )
            }
        }

        when (previewMode) {
            LivePreviewMode.HOME -> HomeScreenMockupOverlay(Modifier.fillMaxSize())
            LivePreviewMode.LOCK -> LockScreenMockupOverlay(Modifier.fillMaxSize())
            LivePreviewMode.CLEAN -> Unit
        }

        AnimatedVisibility(
            visible = isActiveHdLoading,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 70.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = WpPalette.GlassPill,
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 2.dp,
                        color = WpPalette.Cyan
                    )
                    Text(
                        text = "Loading HD...",
                        style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                        color = WpPalette.TextPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Top Floating Overlay
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xB80B0C10), Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = WpPalette.GlassDark,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("viewer_back_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close viewer",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = WpPalette.GlassDark,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = WallpaperParsingAndValidation.qualityBadgeLabel(activeWallpaper.qualityTier),
                                style = DsType.monoLabel.copy(fontWeight = DesignTokens.WeightStrong),
                                color = if (activeWallpaper.qualityTier == "UHD_4K") WpPalette.Gold4K else WpPalette.Cyan,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text("•", style = DsType.labelSmall, color = Color.White.copy(alpha = 0.5f))
                            Text(
                                text = WallpaperParsingAndValidation.formatResolutionLabel(activeWallpaper.width, activeWallpaper.height),
                                style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (scale > 1.05f) {
                            Surface(
                                shape = CircleShape,
                                color = WpPalette.GlassDark,
                                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                            ) {
                                IconButton(
                                    onClick = { scale = 1f; offset = Offset.Zero }
                                ) {
                                    Icon(
                                        Icons.Rounded.RestartAlt,
                                        contentDescription = "Reset zoom",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = WpPalette.GlassDark,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            IconButton(
                                onClick = { showReportConfirmDialog = true },
                                modifier = Modifier.testTag("viewer_report_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Flag,
                                    contentDescription = "Report this wallpaper",
                                    tint = WpPalette.CoralErr,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = WpPalette.GlassDark,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            IconButton(
                                onClick = { showCollectionDialog = true },
                                modifier = Modifier.testTag("viewer_collection_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.BookmarkAdd,
                                    contentDescription = "Save to collection",
                                    tint = if (activeWallpaper.collectionId.isNotBlank()) WpPalette.Cyan else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = WpPalette.GlassDark,
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f))
                        ) {
                            IconButton(
                                onClick = { showInfoSheet = true },
                                modifier = Modifier.testTag("viewer_info_btn")
                            ) {
                                Icon(
                                    Icons.Rounded.Info,
                                    contentDescription = "Wallpaper info & credit",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Live Preview Mode Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = WpPalette.GlassDark,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f))
                    ) {
                        Row(
                            modifier = Modifier.padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            LivePreviewMode.entries.forEach { mode ->
                                val selected = previewMode == mode
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) WpPalette.Iris else Color.Transparent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { previewMode = mode }
                                        .testTag("viewer_preview_${mode.name.lowercase()}")
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Glass Dock
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0B0C10))))
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Per-image Attribution & License Pill
                Surface(
                    shape = CircleShape,
                    color = WpPalette.GlassDark,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showInfoSheet = true }
                        .testTag("viewer_credit_pill")
                ) {
                    val creditText = activeWallpaper.author.ifBlank { "Public Archive" }
                    val licenseText = activeWallpaper.licenseName.ifBlank { "Open License" }
                    Text(
                        text = "$creditText · $licenseText",
                        style = DsType.labelSmall,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                if (similarWallpapers.isNotEmpty()) {
                    Surface(
                        shape = CircleShape,
                        color = WpPalette.GlassDark,
                        border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { showSimilarSheet = true }
                            .testTag("viewer_similar_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowUp,
                                contentDescription = null,
                                tint = WpPalette.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Similar Wallpapers",
                                style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Signature 4-Control Floating Glass Pill Bar
                Surface(
                    shape = CircleShape,
                    color = Color(0xE014161D),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(activeWallpaper) },
                            modifier = Modifier.testTag("viewer_favorite_btn")
                        ) {
                            Icon(
                                imageVector = if (activeWallpaper.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (activeWallpaper.isFavorite) Color(0xFFF43F5E) else Color.White,
                                modifier = Modifier
                                    .size(23.dp)
                                    .scale(heartScale)
                            )
                        }

                        val isDownloaded = !activeWallpaper.localFileUri.isNullOrBlank()
                        IconButton(
                            onClick = { onDownload(activeWallpaper) },
                            enabled = activeDownloadProgress == null,
                            modifier = Modifier.testTag("viewer_download_btn")
                        ) {
                            when {
                                activeDownloadProgress != null -> {
                                    Box(contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(
                                            progress = { activeDownloadProgress.coerceIn(0f, 1f) },
                                            modifier = Modifier.size(26.dp),
                                            strokeWidth = 2.5.dp,
                                            color = WpPalette.Cyan,
                                            trackColor = WpPalette.SurfaceHighest
                                        )
                                        Text(
                                            text = "${(activeDownloadProgress * 100).toInt()}",
                                            style = DsType.monoLabel.copy(fontSize = 8.sp),
                                            color = Color.White
                                        )
                                    }
                                }
                                isDownloaded -> {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Downloaded",
                                        tint = WpPalette.EmeraldOk,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        Icons.Rounded.Download,
                                        contentDescription = "Download HD",
                                        tint = Color.White,
                                        modifier = Modifier.size(23.dp)
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { showApplySheet = true },
                            enabled = !isApplying && !isPreparingAction,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF0B0C10)
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 6.dp)
                                .testTag("viewer_apply_btn")
                        ) {
                            if (isApplying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = Color(0xFF0B0C10)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Applying...", maxLines = 1, softWrap = false)
                            } else {
                                Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    if (hasCustomCrop) "Apply Crop" else "Set Wallpaper",
                                    style = DsType.label.copy(fontWeight = DesignTokens.WeightStrong),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        IconButton(
                            onClick = { onShare(activeWallpaper) },
                            enabled = !isPreparingAction,
                            modifier = Modifier.testTag("viewer_share_btn")
                        ) {
                            if (isPreparingAction) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = WpPalette.Cyan
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = "Share wallpaper",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Set Wallpaper Bottom Sheet (Home, Lock, Both with Live Pinch/Pan Crop Framing, + System Crop)
    if (showApplySheet) {
        ModalBottomSheet(
            onDismissRequest = { showApplySheet = false },
            modifier = Modifier.statusBarsPadding(),
            containerColor = WpPalette.Surface
        ) {
            com.example.ui.theme.SyncModalSystemBars()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Set Wallpaper", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                Text(
                    if (activeCropSpec != null) {
                        "Using your current zoom (${String.format(Locale.US, "%.1fx", activeCropSpec.scale)}) & pan framing"
                    } else {
                        "Pinch or drag the wallpaper behind this sheet to crop, or apply centered"
                    },
                    style = DsType.bodySecondary,
                    color = if (activeCropSpec != null) WpPalette.Cyan else WpPalette.TextSecondary
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Home,
                    iconTint = WpPalette.IrisBright,
                    title = "Set Home Screen",
                    subtitle = if (activeCropSpec != null) "Apply cropped framing to Home screen" else "Apply to your home launcher backdrop",
                    tag = "apply_home_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(activeWallpaper, WallpaperTarget.HOME, activeCropSpec)
                    }
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Lock,
                    iconTint = WpPalette.Cyan,
                    title = "Set Lock Screen",
                    subtitle = if (activeCropSpec != null) "Apply cropped framing to Lock screen" else "Apply to your lock screen",
                    tag = "apply_lock_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(activeWallpaper, WallpaperTarget.LOCK, activeCropSpec)
                    }
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Smartphone,
                    iconTint = WpPalette.EmeraldOk,
                    title = "Set Both",
                    subtitle = if (activeCropSpec != null) "Apply cropped framing to Home & Lock" else "Apply uniformly to Home & Lock screens",
                    tag = "apply_both_btn",
                    onClick = {
                        showApplySheet = false
                        onApply(activeWallpaper, WallpaperTarget.BOTH, activeCropSpec)
                    }
                )
                ApplyOptionRow(
                    icon = Icons.Rounded.Crop,
                    iconTint = WpPalette.Gold4K,
                    title = "System Adjust & Crop",
                    subtitle = "Open Android's native cropper tool",
                    tag = "apply_crop_btn",
                    onClick = {
                        showApplySheet = false
                        onCropAndSet(activeWallpaper)
                    }
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    // Rich Info, Credit, License & Report Bottom Sheet
    if (showInfoSheet) {
        val paletteColors = remember(activeWallpaper.id, activeWallpaper.tagsCsv) {
            WallpaperParsingAndValidation.extractPaletteColors(activeWallpaper)
        }
        val aspectRatio = remember(activeWallpaper.width, activeWallpaper.height) {
            WallpaperParsingAndValidation.formatAspectRatio(activeWallpaper.width, activeWallpaper.height)
        }
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            modifier = Modifier.statusBarsPadding(),
            containerColor = WpPalette.Surface
        ) {
            com.example.ui.theme.SyncModalSystemBars()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            activeWallpaper.title,
                            style = DsType.titleMedium,
                            color = WpPalette.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${activeWallpaper.category} • ${activeWallpaper.sourceProvider}",
                            style = DsType.labelSmall,
                            color = WpPalette.TextSecondary
                        )
                    }
                    IconButton(onClick = { showInfoSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close info", tint = WpPalette.TextSecondary)
                    }
                }

                if (paletteColors.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Color Palette", style = DsType.label, color = WpPalette.TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            paletteColors.forEach { hex ->
                                val surfaceFallback = WpPalette.SurfaceHigh
                                val parsed = remember(hex, surfaceFallback) {
                                    runCatching { Color(android.graphics.Color.parseColor(hex)) }
                                        .getOrDefault(surfaceFallback)
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(parsed)
                                            .padding(1.dp)
                                    )
                                    Text(hex, style = DsType.monoLabel.copy(fontSize = 9.sp), color = WpPalette.TextSecondary)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = WpPalette.BorderSubtle)

                InfoRow("Resolution", WallpaperParsingAndValidation.formatResolutionLabel(activeWallpaper.width, activeWallpaper.height))
                InfoRow("Quality", WallpaperParsingAndValidation.qualityDetailedBadgeLabel(activeWallpaper.qualityTier))
                InfoRow("Aspect Ratio", aspectRatio)
                InfoRow("File Size", WallpaperParsingAndValidation.formatFileSizeLabel(activeWallpaper.fileSizeBytes))
                InfoRow("Source", activeWallpaper.sourceProvider)
                InfoRow("Credit", activeWallpaper.author.ifBlank { "Public Contributor" })
                InfoRow("License", activeWallpaper.licenseName.ifBlank { "Open License" })

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeWallpaper.sourcePageUrl.startsWith("http")) {
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(activeWallpaper.sourcePageUrl) } },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, WpPalette.Border)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Source Page", color = WpPalette.TextPrimary)
                        }
                    }
                    if (activeWallpaper.licenseUrl.startsWith("http")) {
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(activeWallpaper.licenseUrl) } },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, WpPalette.Border)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("License", color = WpPalette.TextPrimary)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            showInfoSheet = false
                            onOpenCredits()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, WpPalette.Border)
                    ) {
                        Text("All Credits", color = WpPalette.Cyan)
                    }
                    OutlinedButton(
                        onClick = {
                            showInfoSheet = false
                            showReportConfirmDialog = true
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, WpPalette.CoralErr.copy(alpha = 0.55f))
                    ) {
                        Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(15.dp), tint = WpPalette.CoralErr)
                        Spacer(Modifier.width(6.dp))
                        Text("Report this wallpaper", color = WpPalette.CoralErr)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showReportConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showReportConfirmDialog = false },
            containerColor = WpPalette.Surface,
            title = { Text("Report this wallpaper", color = WpPalette.TextPrimary) },
            text = {
                Text(
                    "This will permanently hide \"${activeWallpaper.title}\" from your feeds, search results, and local cache on this device.",
                    style = DsType.bodySecondary,
                    color = WpPalette.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showReportConfirmDialog = false
                        onReport(activeWallpaper)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WpPalette.CoralErr),
                    modifier = Modifier.testTag("viewer_report_confirm_btn")
                ) {
                    Text("Hide Permanently", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReportConfirmDialog = false }) {
                    Text("Cancel", color = WpPalette.TextSecondary)
                }
            }
        )
    }

    if (showSimilarSheet) {
        val simRows = remember(similarWallpapers) { similarWallpapers.chunked(3) }
        ModalBottomSheet(
            onDismissRequest = { showSimilarSheet = false },
            modifier = Modifier.statusBarsPadding(),
            containerColor = WpPalette.Surface
        ) {
            com.example.ui.theme.SyncModalSystemBars()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Similar Wallpapers", style = DsType.titleMedium, color = WpPalette.TextPrimary)
                        Text("More from ${activeWallpaper.category}", style = DsType.labelSmall, color = WpPalette.TextSecondary)
                    }
                    IconButton(onClick = { showSimilarSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close similar", tint = WpPalette.TextSecondary)
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(simRows, key = { row -> "sim_${row.first().id}_${row.size}" }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { sim ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(9f / 16f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            showSimilarSheet = false
                                            onOpenSimilar(sim)
                                        }
                                ) {
                                    WpGridThumbImage(
                                        url = sim.thumbUrl,
                                        contentDescription = sim.title,
                                        fallbackHex = sim.dominantColorHex,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(5.dp)
                                    ) {
                                        WpQualityBadge(sim.qualityTier, compactGlass = true)
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }

    if (showCollectionDialog) {
        CollectionPickerDialog(
            collections = collections,
            currentCollectionId = activeWallpaper.collectionId,
            onDismiss = { showCollectionDialog = false },
            onSelectCollection = { cid ->
                onAssignCollection(activeWallpaper, cid)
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
    Box(modifier = modifier.padding(top = 120.dp, bottom = 108.dp, start = 20.dp, end = 20.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopStart),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(nowTime, fontSize = 44.sp, fontWeight = DesignTokens.WeightRegular, color = Color.White)
            Text(nowDate, style = DsType.titleSmall, color = Color.White.copy(alpha = 0.9f))
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x9914161D),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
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
                    Color(0xFF34D399),
                    Color(0xFF38BDF8),
                    Color(0xFF818CF8),
                    Color(0xFFFBBF24)
                ).forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(46.dp)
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
    Box(modifier = modifier.padding(top = 128.dp, bottom = 114.dp, start = 24.dp, end = 24.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
            Text(nowTime, fontSize = 66.sp, fontWeight = DesignTokens.WeightRegular, color = Color.White)
            Text(nowDate, style = DsType.titleSmall, color = Color.White.copy(alpha = 0.9f))
        }
        Column(
            modifier = Modifier.align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = Color(0x8814161D),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            Text("Swipe up to unlock", style = DsType.labelSmall, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun ApplyOptionRow(
    icon: ImageVector,
    iconTint: Color,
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
        color = WpPalette.SurfaceHigh,
        border = BorderStroke(1.dp, WpPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint)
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
        containerColor = WpPalette.Surface,
        title = { Text("Save to Collection", color = WpPalette.TextPrimary) },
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
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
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
                OutlinedTextField(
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
                    colors = ButtonDefaults.buttonColors(containerColor = WpPalette.Iris),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Create Collection", color = Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
