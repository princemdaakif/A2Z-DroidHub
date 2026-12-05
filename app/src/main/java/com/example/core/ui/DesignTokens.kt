package com.example.core.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * DroidHub v2.0 Design Tokens:
 * - 24.dp box radius
 * - Pure M3 tonal surfaces (no gradients, no heavy borders)
 * - Single accent derived from the active theme (Light, Dark, AMOLED, Dynamic Color)
 * - Large 32.dp box icons
 * - 16.dp primary grid/card spacing
 * - Strictly two font weights: Normal & SemiBold
 */
object DesignTokens {
    val BoxRadius: Dp = 24.dp
    val ChipRadius: Dp = 14.dp
    val IconContainerRadius: Dp = 16.dp

    val BoxShape: RoundedCornerShape = RoundedCornerShape(BoxRadius)
    val ChipShape: RoundedCornerShape = RoundedCornerShape(ChipRadius)
    val IconContainerShape: RoundedCornerShape = RoundedCornerShape(IconContainerRadius)

    val SpaceXs: Dp = 4.dp
    val SpaceSm: Dp = 8.dp
    val SpaceMd: Dp = 12.dp
    val Spacing: Dp = 16.dp
    val SpaceLg: Dp = 24.dp

    val LargeIconSize: Dp = 32.dp
    val StandardIconSize: Dp = 24.dp
    val IconTileContainerSize: Dp = 52.dp

    val WeightRegular: FontWeight = FontWeight.Normal
    val WeightStrong: FontWeight = FontWeight.SemiBold

    @Composable
    fun accent(): Color = MaterialTheme.colorScheme.primary

    @Composable
    fun onAccent(): Color = MaterialTheme.colorScheme.onPrimary

    @Composable
    fun tonalSurfaceLow(): Color = MaterialTheme.colorScheme.surfaceContainerLow

    @Composable
    fun tonalSurface(): Color = MaterialTheme.colorScheme.surfaceContainer

    @Composable
    fun tonalSurfaceHigh(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

    @Composable
    fun tonalAccentContainer(): Color = MaterialTheme.colorScheme.primaryContainer

    @Composable
    fun onTonalAccentContainer(): Color = MaterialTheme.colorScheme.onPrimaryContainer

    @Composable
    fun heroCardSurface(): Color = MaterialTheme.colorScheme.surfaceContainerHigh
}

@Composable
fun rememberSpringPressInteraction(
    reduceAnimations: Boolean = false,
    pressedScale: Float = 0.96f
): Pair<MutableInteractionSource, Float> {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reduceAnimations && pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "v2_spring_press_scale"
    )
    return interactionSource to scale
}
