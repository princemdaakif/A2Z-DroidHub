package com.example.feature.tools.wallpapers

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.ui.theme.DroidHubShapes
import com.example.ui.theme.DroidHubTypography
import com.example.core.ui.droidHubTokens
import kotlinx.coroutines.delay

object WpPalette {
    val Background: Color @Composable get() = droidHubTokens().background
    val SurfaceLow: Color @Composable get() = droidHubTokens().card
    val Surface: Color @Composable get() = droidHubTokens().card
    val SurfaceHigh: Color @Composable get() = droidHubTokens().cardSub
    val SurfaceHighest: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF28314D) else Color(0xFFDFE5F3)
    val Border: Color @Composable get() = Color.Transparent
    val BorderSubtle: Color @Composable get() = droidHubTokens().divider

    val Iris: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
    val IrisBright: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
    val IrisContainer: Color @Composable get() = Iris.copy(alpha = droidHubTokens().iconBoxAlpha)
    val OnIrisContainer: Color @Composable get() = Iris

    val Cyan: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val CyanContainer: Color @Composable get() = Cyan.copy(alpha = droidHubTokens().iconBoxAlpha)
    val OnCyanContainer: Color @Composable get() = Cyan

    val Gold4K: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val EmeraldOk: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
    val SfwEmeraldFill: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF059669) else Color(0xFF15803D)
    val SfwEmeraldAccent: Color @Composable get() = EmeraldOk
    val CoralErr: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFF87171) else Color(0xFFDC2626)

    val TextPrimary: Color @Composable get() = droidHubTokens().textPrimary
    val TextSecondary: Color @Composable get() = droidHubTokens().textSecondary

    val GlassDark = Color(0xB80B0C10)
    val GlassPill = Color(0xCC14161D)

    val HeroGradient: Brush @Composable get() = Brush.verticalGradient(
        colors = listOf(droidHubTokens().heroCard, droidHubTokens().heroCard)
    )
    val BottomScrim = Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color(0x880B0C10), Color(0xE80B0C10))
    )
}

@Composable
fun WallpaperDarkTheme(content: @Composable () -> Unit) {
    // Inherit the active DroidHub Light/Dark/System theme so Wallpaper Studio matches the rest of the app.
    content()
}

@Composable
internal fun WpGlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = WpPalette.Surface,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
internal fun WpQualityBadge(
    tier: String,
    compactGlass: Boolean = false,
    modifier: Modifier = Modifier
) {
    val label = WallpaperParsingAndValidation.qualityBadgeLabel(tier)
    val (bg, fg) = if (compactGlass) {
        when (tier) {
            "UHD_4K" -> Color(0xB80B0C10) to WpPalette.Gold4K
            "QHD_2K" -> Color(0xB80B0C10) to WpPalette.Cyan
            else -> Color(0xA60B0C10) to Color.White.copy(alpha = 0.92f)
        }
    } else {
        when (tier) {
            "UHD_4K" -> WpPalette.Gold4K.copy(alpha = 0.18f) to WpPalette.Gold4K
            "QHD_2K" -> WpPalette.Cyan.copy(alpha = 0.18f) to WpPalette.Cyan
            "FULL_HD" -> WpPalette.IrisBright.copy(alpha = 0.20f) to WpPalette.OnIrisContainer
            else -> WpPalette.SurfaceHighest to WpPalette.TextSecondary
        }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = bg,
        border = if (compactGlass) BorderStroke(0.5.dp, Color.White.copy(alpha = 0.14f)) else null
    ) {
        Text(
            text = label,
            style = DsType.monoLabel.copy(fontWeight = DesignTokens.WeightStrong),
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun WpPillBadge(
    text: String,
    containerColor: Color = WpPalette.SurfaceHigh,
    contentColor: Color = WpPalette.TextSecondary,
    borderColor: Color? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        border = borderColor?.let { BorderStroke(0.75.dp, it) }
    ) {
        Text(
            text = text,
            style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun WpShimmerBox(
    modifier: Modifier = Modifier,
    baseColor: Color = WpPalette.Surface
) {
    val transition = rememberInfiniteTransition(label = "wp_shimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wp_shimmer_shift"
    )
    val brush = Brush.linearGradient(
        colors = listOf(
            baseColor,
            WpPalette.SurfaceHighest.copy(alpha = 0.85f),
            baseColor
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 320f, 320f)
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(brush)
    )
}

/**
 * Ultra-fast grid thumbnail image loader:
 * - Strictly uses WallpaperNetworkAndImageCache.getImageLoader(context) (150MB disk cache, 25% RAM, max 3 req/host)
 * - Downsamples explicitly to the exact rendered card pixel dimensions (never decodes 4K bitmaps in grid!)
 * - Animated dark shimmer placeholder while loading
 * - Auto-retries once on failure, then invokes [onBroken] so broken items are gracefully skipped
 */
@Composable
internal fun WpGridThumbImage(
    url: String,
    contentDescription: String,
    fallbackHex: String = "#14161D",
    shape: Shape = RoundedCornerShape(14.dp),
    contentScale: ContentScale = ContentScale.Crop,
    onBroken: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imageLoader = remember(context) { WallpaperNetworkAndImageCache.getImageLoader(context) }
    val surfaceFallback = WpPalette.Surface
    val fallbackColor = remember(fallbackHex, surfaceFallback) {
        runCatching {
            Color(android.graphics.Color.parseColor(fallbackHex))
        }.getOrDefault(surfaceFallback)
    }

    var retryAttempt by remember(url) { mutableIntStateOf(0) }
    var loadState by remember(url, retryAttempt) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    var notifiedBroken by remember(url) { mutableStateOf(false) }

    LaunchedEffect(loadState) {
        if (loadState is AsyncImagePainter.State.Error) {
            if (retryAttempt == 0) {
                delay(350)
                retryAttempt = 1
            } else if (!notifiedBroken) {
                notifiedBroken = true
                onBroken?.invoke()
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(WpPalette.Surface)
    ) {
        val targetW = with(density) { maxWidth.roundToPx() }.coerceIn(180, 720)
        val targetH = with(density) { maxHeight.roundToPx() }.coerceIn(180, 1280)

        val modelData: Any = remember(url) {
            if (url.startsWith("android.resource://")) android.net.Uri.parse(url) else url
        }
        val request = remember(context, modelData, targetW, targetH, retryAttempt) {
            ImageRequest.Builder(context)
                .data(modelData)
                .size(targetW, targetH)
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(200)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(if (retryAttempt == 0) CachePolicy.ENABLED else CachePolicy.WRITE_ONLY)
                .setParameter("retry_attempt", retryAttempt, memoryCacheKey = null)
                .build()
        }

        if (loadState !is AsyncImagePainter.State.Success) {
            WpShimmerBox(
                baseColor = fallbackColor.copy(alpha = 0.42f).compositeOverSafe(WpPalette.Surface)
            )
        }

        AsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = contentDescription,
            contentScale = contentScale,
            onState = { loadState = it },
            modifier = Modifier.fillMaxSize()
        )

        if (loadState is AsyncImagePainter.State.Error && retryAttempt >= 1) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WpPalette.SurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = WpPalette.TextSecondary.copy(alpha = 0.45f)
                )
            }
        }
    }
}

/**
 * Progressive Zedge-style Full-Screen Wallpaper Renderer:
 * 1. Immediately renders the already-cached thumbnail as base layer (ZERO blank flash on open).
 * 2. Streams the HD / full-res image on top asynchronously and fades it in smoothly.
 * 3. Automatically falls back from fullUrl -> previewUrl if fullUrl fails on slow networks.
 */
@Composable
internal fun WpProgressiveFullImage(
    thumbUrl: String,
    previewUrl: String,
    fullUrl: String,
    localUri: String?,
    contentDescription: String,
    onHdLoadingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { WallpaperNetworkAndImageCache.getImageLoader(context) }

    val primaryHdUrl = remember(localUri, fullUrl, previewUrl) {
        localUri?.takeIf { it.isNotBlank() }
            ?: fullUrl.takeIf { it.isNotBlank() }
            ?: previewUrl
    }
    var useFallbackPreview by remember(primaryHdUrl) { mutableStateOf(false) }
    val activeHdUrl = if (useFallbackPreview && previewUrl.isNotBlank() && previewUrl != primaryHdUrl) {
        previewUrl
    } else {
        primaryHdUrl
    }

    var hdLoaded by remember(activeHdUrl) { mutableStateOf(false) }

    val thumbModel: Any = remember(thumbUrl) {
        if (thumbUrl.startsWith("android.resource://")) android.net.Uri.parse(thumbUrl) else thumbUrl
    }
    val hdModel: Any = remember(activeHdUrl) {
        if (activeHdUrl.startsWith("android.resource://")) android.net.Uri.parse(activeHdUrl) else activeHdUrl
    }

    val thumbRequest = remember(context, thumbModel) {
        ImageRequest.Builder(context)
            .data(thumbModel)
            .allowHardware(true)
            .crossfade(false)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    val hdRequest = remember(context, hdModel) {
        ImageRequest.Builder(context)
            .data(hdModel)
            .allowHardware(true)
            .crossfade(300)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        // Base layer: instant cached thumbnail (zero blank wait!)
        if (!hdLoaded && thumbUrl.isNotBlank()) {
            AsyncImage(
                model = thumbRequest,
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top layer: crisp HD / 4K progressive image
        AsyncImage(
            model = hdRequest,
            imageLoader = imageLoader,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            onState = { state ->
                when (state) {
                    is AsyncImagePainter.State.Loading -> {
                        onHdLoadingChanged(true)
                    }
                    is AsyncImagePainter.State.Success -> {
                        hdLoaded = true
                        onHdLoadingChanged(false)
                    }
                    is AsyncImagePainter.State.Error -> {
                        if (!useFallbackPreview && previewUrl.isNotBlank() && previewUrl != primaryHdUrl) {
                            useFallbackPreview = true
                        } else {
                            onHdLoadingChanged(false)
                        }
                    }
                    else -> Unit
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun Color.compositeOverSafe(background: Color): Color {
    val a = alpha.coerceIn(0f, 1f)
    val inv = 1f - a
    return Color(
        red = red * a + background.red * inv,
        green = green * a + background.green * inv,
        blue = blue * a + background.blue * inv,
        alpha = 1f
    )
}

@Composable
internal fun WpAsyncImage(
    url: String,
    contentDescription: String,
    fallbackHex: String = "#14161D",
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier
) {
    WpGridThumbImage(
        url = url,
        contentDescription = contentDescription,
        fallbackHex = fallbackHex,
        contentScale = contentScale,
        modifier = modifier
    )
}
