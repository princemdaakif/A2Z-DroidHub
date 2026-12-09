package com.example.feature.tools.wallpapers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.core.ui.DesignTokens
import com.example.core.ui.DsType
import com.example.ui.theme.DroidHubShapes
import com.example.ui.theme.DroidHubTypography

object WpPalette {
    val Background = Color(0xFF05070E)
    val SurfaceLow = Color(0xFF0A0E1B)
    val Surface = Color(0xFF101628)
    val SurfaceHigh = Color(0xFF18213A)
    val SurfaceHighest = Color(0xFF212D4E)
    val Border = Color(0xFF283559)

    val Iris = Color(0xFF8B5CF6)
    val IrisBright = Color(0xFFA78BFA)
    val IrisContainer = Color(0xFF241748)
    val OnIrisContainer = Color(0xFFDDD6FE)

    val Cyan = Color(0xFF22D3EE)
    val CyanContainer = Color(0xFF0D3548)
    val OnCyanContainer = Color(0xFFA5F3FC)

    val Gold4K = Color(0xFFFBBF24)
    val EmeraldOk = Color(0xFF10B981)
    val CoralErr = Color(0xFFFB7185)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)

    val HeroGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF171338), Color(0xFF112640), Color(0xFF0B1120))
    )
    val BottomScrim = Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color(0xAA05070E), Color(0xEC05070E))
    )
}

private val WpDarkColorScheme = darkColorScheme(
    primary = WpPalette.IrisBright,
    onPrimary = Color(0xFF1A0B3C),
    primaryContainer = WpPalette.IrisContainer,
    onPrimaryContainer = WpPalette.OnIrisContainer,
    secondary = WpPalette.Cyan,
    onSecondary = Color(0xFF04222B),
    secondaryContainer = WpPalette.CyanContainer,
    onSecondaryContainer = WpPalette.OnCyanContainer,
    tertiary = WpPalette.Gold4K,
    onTertiary = Color(0xFF2E1E00),
    background = WpPalette.Background,
    onBackground = WpPalette.TextPrimary,
    surface = WpPalette.SurfaceLow,
    onSurface = WpPalette.TextPrimary,
    surfaceVariant = WpPalette.SurfaceHigh,
    onSurfaceVariant = WpPalette.TextSecondary,
    surfaceContainerLowest = WpPalette.Background,
    surfaceContainerLow = WpPalette.SurfaceLow,
    surfaceContainer = WpPalette.Surface,
    surfaceContainerHigh = WpPalette.SurfaceHigh,
    surfaceContainerHighest = WpPalette.SurfaceHighest,
    outline = WpPalette.Border,
    outlineVariant = Color(0xFF1D2742),
    error = WpPalette.CoralErr,
    onError = Color(0xFF3E0815)
)

@Composable
fun WallpaperDarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WpDarkColorScheme,
        typography = DroidHubTypography,
        shapes = DroidHubShapes,
        content = content
    )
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
        shape = RoundedCornerShape(24.dp),
        color = containerColor
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
internal fun WpQualityBadge(
    tier: String,
    modifier: Modifier = Modifier
) {
    val label = WallpaperParsingAndValidation.qualityBadgeLabel(tier)
    val (bg, fg) = when (tier) {
        "UHD_4K" -> WpPalette.Gold4K.copy(alpha = 0.22f) to WpPalette.Gold4K
        "QHD_2K" -> WpPalette.Cyan.copy(alpha = 0.20f) to WpPalette.Cyan
        "FULL_HD" -> WpPalette.IrisBright.copy(alpha = 0.22f) to WpPalette.OnIrisContainer
        else -> WpPalette.SurfaceHighest to WpPalette.TextSecondary
    }
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = bg
    ) {
        Text(
            text = label,
            style = DsType.monoLabel.copy(fontWeight = DesignTokens.WeightStrong),
            color = fg,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun WpPillBadge(
    text: String,
    containerColor: Color = WpPalette.SurfaceHigh,
    contentColor: Color = WpPalette.TextSecondary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = DsType.labelSmall.copy(fontWeight = DesignTokens.WeightStrong),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun WpAsyncImage(
    url: String,
    contentDescription: String,
    fallbackHex: String = "#161B26",
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fallbackColor = remember(fallbackHex) {
        runCatching {
            Color(android.graphics.Color.parseColor(fallbackHex))
        }.getOrDefault(WpPalette.SurfaceHigh)
    }
    val imageRequest = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .build()
    }

    SubcomposeAsyncImage(
        model = imageRequest,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(fallbackColor.copy(alpha = 0.85f), WpPalette.SurfaceHighest)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wallpaper,
                    contentDescription = null,
                    tint = WpPalette.TextSecondary.copy(alpha = 0.35f)
                )
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(WpPalette.SurfaceHigh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.BrokenImage,
                    contentDescription = null,
                    tint = WpPalette.TextSecondary.copy(alpha = 0.5f)
                )
            }
        }
    )
}
