package com.example.feature.tools.aiphotostudio

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class AiStudioColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val canvasBackground: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accentPink: Color,
    val accentPurple: Color,
    val accentCyan: Color,
    val accentSuccess: Color,
    val accentWarning: Color,
    val accentError: Color,
    val checkerboardA: Color,
    val checkerboardB: Color
)

private val DarkStudioColors = AiStudioColors(
    isDark = true,
    background = Color(0xFF0B0F1A),
    surface = Color(0xFF131929),
    surfaceElevated = Color(0xFF1C2338),
    canvasBackground = Color(0xFF080B14),
    border = Color.White.copy(alpha = 0.08f),
    textPrimary = Color(0xFFF5F7FF),
    textSecondary = Color(0xFFAEB7D0),
    textMuted = Color(0xFF707B98),
    accentPink = Color(0xFFFF2E93),
    accentPurple = Color(0xFF818CF8),
    accentCyan = Color(0xFF00E5FF),
    accentSuccess = Color(0xFF10B981),
    accentWarning = Color(0xFFF59E0B),
    accentError = Color(0xFFEF4444),
    checkerboardA = Color(0xFF131929),
    checkerboardB = Color(0xFF1C2338)
)

private val LightStudioColors = AiStudioColors(
    isDark = false,
    background = Color(0xFFF4F6FB),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFE9EEF7),
    canvasBackground = Color(0xFFE1E6F0),
    border = Color(0x1A0F172A),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    accentPink = Color(0xFFE11D74),
    accentPurple = Color(0xFF6D28D9),
    accentCyan = Color(0xFF0284C7),
    accentSuccess = Color(0xFF059669),
    accentWarning = Color(0xFFD97706),
    accentError = Color(0xFFDC2626),
    checkerboardA = Color(0xFFDCE2EC),
    checkerboardB = Color(0xFFCBD4E1)
)

val LocalAiStudioColors = staticCompositionLocalOf { DarkStudioColors }

@Composable
fun AiPhotoStudioTheme(
    mode: AiStudioThemeMode,
    content: @Composable () -> Unit
) {
    val target = if (mode == AiStudioThemeMode.DARK) DarkStudioColors else LightStudioColors
    val bg by animateColorAsState(target.background, tween(220), label = "studio_bg")
    val surface by animateColorAsState(target.surface, tween(220), label = "studio_surface")
    val elevated by animateColorAsState(target.surfaceElevated, tween(220), label = "studio_elevated")
    val canvas by animateColorAsState(target.canvasBackground, tween(220), label = "studio_canvas")
    val resolved = target.copy(
        background = bg,
        surface = surface,
        surfaceElevated = elevated,
        canvasBackground = canvas
    )
    CompositionLocalProvider(LocalAiStudioColors provides resolved) {
        content()
    }
}

@Composable
fun StudioGradientIconBadge(
    icon: ImageVector,
    startColor: Color,
    endColor: Color,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    cornerRadius: Dp = 14.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(listOf(startColor, endColor))),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}
