package com.example.feature.store

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SyncModalSystemBars

/**
 * Theme-aware Store palette mapped to [LocalDroidHubColors] (Light, Dark, System default).
 */
object PlayStoreColors {
    val Canvas: Color
        @Composable get() = LocalDroidHubColors.current.background
    val Surface: Color
        @Composable get() = LocalDroidHubColors.current.surface
    val SurfaceElevated: Color
        @Composable get() = LocalDroidHubColors.current.surfaceElevated
    val Border: Color
        @Composable get() = LocalDroidHubColors.current.divider
    val AccentBlue: Color
        @Composable get() = LocalDroidHubColors.current.navSelected
    val AccentBlueSoft: Color
        @Composable get() = LocalDroidHubColors.current.navSelected.copy(
            alpha = LocalDroidHubColors.current.iconBoxAlpha
        )
    val AccentEmerald: Color
        @Composable get() = LocalDroidHubColors.current.catBattery
    val AccentEmeraldSoft: Color
        @Composable get() = LocalDroidHubColors.current.catBattery.copy(
            alpha = LocalDroidHubColors.current.iconBoxAlpha
        )
    val AccentAmber: Color
        @Composable get() = LocalDroidHubColors.current.catStorage
    val AccentRose: Color
        @Composable get() = LocalDroidHubColors.current.catMedia
    val TextPrimary: Color
        @Composable get() = LocalDroidHubColors.current.textPrimary
    val TextSecondary: Color
        @Composable get() = LocalDroidHubColors.current.textSecondary
    val TextTertiary: Color
        @Composable get() = LocalDroidHubColors.current.textMuted

    // Compatibility aliases mapped cleanly to active theme tokens
    val Background: Color
        @Composable get() = Canvas
    val SurfaceHigh: Color
        @Composable get() = SurfaceElevated
    val PrimaryBlue: Color
        @Composable get() = LocalDroidHubColors.current.navSelected
    val OnPrimaryBlue: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF0E1220) else Color.White
    val BlueContainer: Color
        @Composable get() = AccentBlueSoft
    val OnBlueContainer: Color
        @Composable get() = LocalDroidHubColors.current.navSelected
    val Divider: Color
        @Composable get() = Border
    val Track: Color
        @Composable get() = LocalDroidHubColors.current.progressTrack
}

fun formatCompactSizeMb(bytes: Long): String {
    if (bytes <= 0L) return ""
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        mb >= 100.0 -> "${mb.toInt()} MB"
        mb >= 1.0 -> String.format("%.1f MB", mb).replace(".0 MB", " MB")
        else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    }
}

/**
 * Ultra-clean Google Play horizontal shelf card:
 * 72dp rounded-square real icon + App Name (max 2 lines, 13sp Medium) + tiny size only.
 */
@Composable
fun PlayStoreShelfCard(
    packageName: String,
    name: String,
    sizeBytes: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconUrl: String? = null,
    githubRepo: String? = null,
    downloadState: DownloadTaskState? = null
) {
    val sizeText = remember(sizeBytes) { formatCompactSizeMb(sizeBytes) }
    Column(
        modifier = modifier
            .width(86.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        StoreAnimatedRealIcon(
            packageName = packageName,
            appName = name,
            downloadState = downloadState,
            iconUrl = iconUrl,
            githubRepo = githubRepo,
            size = 72.dp,
            cornerRadius = 16.dp
        )
        Spacer(Modifier.height(7.dp))
        Text(
            text = name,
            color = PlayStoreColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (sizeText.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sizeText,
                color = PlayStoreColors.TextTertiary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Clean 2-column category grid tile matching Google Play's Categories tab.
 */
@Composable
fun PlayStoreCategoryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("category_tile_${title.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"),
        shape = RoundedCornerShape(18.dp),
        color = PlayStoreColors.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = if (LocalDroidHubColors.current.isDark) 0.18f else 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = PlayStoreColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = PlayStoreColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Full-screen swipeable pinch-to-zoom screenshot viewer invoked from AppDetailScreen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullscreenScreenshotViewer(
    screenshots: List<String>,
    initialIndex: Int,
    appName: String,
    onDismiss: () -> Unit
) {
    if (screenshots.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, screenshots.lastIndex),
        pageCount = { screenshots.size }
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        SyncModalSystemBars(isDark = true)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .testTag("fullscreen_screenshot_viewer")
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(page) {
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
                        .pointerInput(page) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                offset = if (nextScale > 1.05f) {
                                    Offset(
                                        x = (offset.x + pan.x).coerceIn(-600f, 600f),
                                        y = (offset.y + pan.y).coerceIn(-900f, 900f)
                                    )
                                } else {
                                    Offset.Zero
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = screenshots[page],
                        contentDescription = "$appName screenshot ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 64.dp, horizontal = 8.dp)
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
            }

            // Top bar with page counter & close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.65f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${screenshots.size}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .testTag("close_screenshot_viewer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close screenshot viewer",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Subtle dot indicator at bottom
            if (screenshots.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(screenshots.size) { index ->
                        val active = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .size(if (active) 8.dp else 6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) PlayStoreColors.AccentBlue else Color.White.copy(alpha = 0.4f)
                                )
                        )
                    }
                }
            }
        }
    }
}

/**
 * High-level category filter system for the app downloader section.
 */
enum class AppDownloaderCategory(
    val id: String,
    val label: String,
    val icon: ImageVector
) {
    ALL("all", "All", Icons.Rounded.Apps),
    VIDEO("video", "Video", Icons.Rounded.PlayArrow),
    UTILITIES("utilities", "Utilities", Icons.Rounded.Build),
    OPEN_SOURCE("open_source", "Open Source", Icons.Rounded.Code)
}

internal fun matchesAppDownloaderCategory(
    item: StoreAppItem,
    category: AppDownloaderCategory
): Boolean {
    if (category == AppDownloaderCategory.ALL) return true
    val repo = item.entity.githubRepo
    val isVancedOrMicroG = repo.equals("vancedto/vanced.to", ignoreCase = true) ||
        repo.equals("ReVanced/GmsCore", ignoreCase = true) ||
        item.entity.isMicroG ||
        item.entity.group.equals("MICROG", ignoreCase = true)
    val id = item.entity.id.lowercase()
    val rawCat = item.entity.category.lowercase()
    val isManagerOrMicroG = id == "vancedto-manager-plus" ||
        item.entity.isMicroG ||
        item.entity.group.equals("MICROG", ignoreCase = true)
    val isVideoMedia = !isManagerOrMicroG && (
        rawCat.contains("media") ||
            rawCat.contains("video") ||
            rawCat.contains("music") ||
            rawCat.contains("audio") ||
            rawCat.contains("social") ||
            id.contains("youtube") ||
            id.contains("smarttube") ||
            id.contains("twitch") ||
            id.contains("tiktok") ||
            id in setOf("newpipe", "vlc", "seal", "libretube")
        )
    return when (category) {
        AppDownloaderCategory.ALL -> true
        AppDownloaderCategory.VIDEO -> isVideoMedia
        AppDownloaderCategory.UTILITIES -> !isVideoMedia || isManagerOrMicroG
        AppDownloaderCategory.OPEN_SOURCE -> !isVancedOrMicroG
    }
}

internal fun matchesOnlineAppDownloaderCategory(
    app: OnlineSearchAppResult,
    category: AppDownloaderCategory
): Boolean {
    if (category == AppDownloaderCategory.ALL || category == AppDownloaderCategory.OPEN_SOURCE) return true
    val text = (app.categories.joinToString(" ") + " " + app.name + " " + app.description).lowercase()
    val looksLikeVideo = text.contains("video") ||
        text.contains("youtube") ||
        text.contains("stream") ||
        text.contains("player") ||
        text.contains("music") ||
        text.contains("media")
    return when (category) {
        AppDownloaderCategory.VIDEO -> looksLikeVideo
        AppDownloaderCategory.UTILITIES -> !looksLikeVideo
        AppDownloaderCategory.ALL, AppDownloaderCategory.OPEN_SOURCE -> true
    }
}

/**
 * Neo-brutalist category filter bar with crisp hard-offset shadows, bold borders,
 * live item counts, and 48dp minimum touch targets.
 */
@Composable
fun AppDownloaderCategoryBar(
    selected: AppDownloaderCategory,
    counts: Map<AppDownloaderCategory, Int>,
    onSelect: (AppDownloaderCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val isDark = palette.isDark
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("app_downloader_category_bar"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(vertical = 6.dp)
    ) {
        items(AppDownloaderCategory.entries, key = { it.id }) { cat ->
            val isSelected = selected == cat
            val accent = when (cat) {
                AppDownloaderCategory.ALL -> PlayStoreColors.AccentBlue
                AppDownloaderCategory.VIDEO -> PlayStoreColors.AccentRose
                AppDownloaderCategory.UTILITIES -> PlayStoreColors.AccentAmber
                AppDownloaderCategory.OPEN_SOURCE -> PlayStoreColors.AccentEmerald
            }
            val bgColor by animateColorAsState(
                targetValue = if (isSelected) accent else PlayStoreColors.Surface,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "catBg_${cat.id}"
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) Color.White else PlayStoreColors.TextPrimary,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "catFg_${cat.id}"
            )
            val borderColor by animateColorAsState(
                targetValue = when {
                    isSelected -> if (isDark) Color.White.copy(alpha = 0.85f) else palette.textPrimary
                    else -> Color.Transparent
                },
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "catBorder_${cat.id}"
            )
            val liftOffset by animateDpAsState(
                targetValue = if (isSelected) (-1).dp else 0.dp,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "catLift_${cat.id}"
            )
            val count = counts[cat] ?: 0
            val shape = RoundedCornerShape(14.dp)

            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .drawBehind {
                        if (isSelected) {
                            drawRoundRect(
                                color = if (isDark) Color.Black.copy(alpha = 0.7f) else accent.copy(alpha = 0.25f),
                                topLeft = Offset(2.dp.toPx(), 3.dp.toPx()),
                                size = Size(size.width, size.height),
                                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                            )
                        }
                    }
                    .graphicsLayer {
                        translationY = liftOffset.toPx()
                    }
                    .clip(shape)
                    .background(bgColor)
                    .let { base ->
                        if (isSelected) base.border(BorderStroke(1.dp, borderColor.copy(alpha = 0.25f)), shape)
                        else base
                    }
                    .clickable { onSelect(cat) }
                    .padding(horizontal = 13.dp, vertical = 10.dp)
                    .testTag("downloader_category_${cat.id}")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = if (isSelected) contentColor else accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = cat.label,
                        color = contentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (count > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) Color.White.copy(alpha = 0.22f)
                                    else PlayStoreColors.Track
                                )
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = count.toString(),
                                color = contentColor,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Animated neo-brutalist app version status badge with a GPU-accelerated glowing pulse halo
 * and hard offset border shadow (zero layout shift at 120Hz).
 */
@Composable
fun NeoBrutalistVersionStatusBadge(
    status: AppInstallStatus,
    versionText: String?,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val cleanVersion = remember(versionText) {
        val raw = versionText?.trim().orEmpty()
        if (raw.isBlank()) "" else "v${VersionComparator.normalize(raw)}"
    }

    val palette = LocalDroidHubColors.current
    val isDark = palette.isDark
    val (label, accent, shouldPulse) = when (status) {
        AppInstallStatus.UPDATE_AVAILABLE -> Triple(
            if (cleanVersion.isNotBlank()) "UPDATE $cleanVersion" else "UPDATE",
            palette.catStorage,
            true
        )
        AppInstallStatus.INSTALLED -> Triple(
            if (cleanVersion.isNotBlank()) "$cleanVersion · LIVE" else "UP TO DATE",
            palette.catBattery,
            true
        )
        AppInstallStatus.SYSTEM_CONFLICT -> Triple(
            "CONFLICT",
            palette.catMedia,
            false
        )
        AppInstallStatus.VERSION_UNKNOWN -> Triple(
            cleanVersion.ifBlank { "CHECK" },
            palette.textSecondary,
            false
        )
        AppInstallStatus.NOT_INSTALLED -> Triple(
            cleanVersion.ifBlank { "LATEST" },
            palette.navSelected,
            true
        )
    }
    val bgColor = accent.copy(alpha = if (isDark) 0.20f else 0.12f)

    val pulseTransition = rememberInfiniteTransition(label = "versionBadgeGlow")
    val glowAlpha by pulseTransition.animateFloat(
        initialValue = if (status == AppInstallStatus.UPDATE_AVAILABLE) 0.22f else 0.12f,
        targetValue = if (status == AppInstallStatus.UPDATE_AVAILABLE) 0.72f else 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AppInstallStatus.UPDATE_AVAILABLE) 900 else 1600,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "glowAlpha"
    )
    val dotScale by pulseTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = if (status == AppInstallStatus.UPDATE_AVAILABLE) 1.32f else 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AppInstallStatus.UPDATE_AVAILABLE) 900 else 1600,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotScale"
    )

    val corner = if (compact) 6.dp else 8.dp
    val shape = RoundedCornerShape(corner)

    Box(
        modifier = modifier
            .drawBehind {
                if (shouldPulse) {
                    val spread = if (compact) 2.5.dp.toPx() else 3.5.dp.toPx()
                    drawRoundRect(
                        color = accent.copy(alpha = glowAlpha * 0.45f),
                        topLeft = Offset(-spread, -spread),
                        size = Size(size.width + spread * 2f, size.height + spread * 2f),
                        cornerRadius = CornerRadius((corner + 3.dp).toPx(), (corner + 3.dp).toPx())
                    )
                }
                // Crisp neo-brutalist hard offset shadow
                val shadowOffset = if (compact) 1.5.dp.toPx() else 2.dp.toPx()
                drawRoundRect(
                    color = accent.copy(alpha = if (shouldPulse) 0.65f else 0.35f),
                    topLeft = Offset(shadowOffset, shadowOffset),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(corner.toPx(), corner.toPx())
                )
            }
            .clip(shape)
            .background(bgColor)
            .border(BorderStroke(1.25.dp, accent), shape)
            .padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            )
            .testTag("version_status_badge_${status.name.lowercase()}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 5.dp else 6.dp)
                    .graphicsLayer {
                        val s = if (shouldPulse) dotScale else 1f
                        scaleX = s
                        scaleY = s
                        alpha = if (shouldPulse) (0.65f + glowAlpha * 0.35f).coerceIn(0f, 1f) else 0.9f
                    }
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                color = accent,
                fontSize = if (compact) 9.sp else 10.sp,
                lineHeight = if (compact) 11.sp else 12.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.3.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

