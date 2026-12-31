package com.example.feature.tools.game_controller_suite

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Strictly isolated visual theme tokens for the PC & Smart TV 1v1 Game Controller Suite.
 * Deep matte midnight navy (#0B0F1A), slate glassmorphic cards (#131929), and glowing
 * periwinkle-indigo accents (#6C7BFF -> #818CF8).
 */
@Immutable
object GameCtrlPalette {
    val BgDeepNavy = Color(0xFF0B0F1A)
    val BgDeepNavyAlt = Color(0xFF070A12)
    val CardSlateGlass = Color(0xFF131929)
    val CardElevated = Color(0xFF182034)
    val ControlSurface = Color(0xFF1D263D)
    val ControlSurfaceTop = Color(0xFF283350)
    val ControlSurfaceBottom = Color(0xFF141B2D)
    val ControlSurfacePressed = Color(0xFF263354)
    val ControlRecessed = Color(0xFF0C111E)
    val CardHairlineBorder = Color(0xFFFFFFFF).copy(alpha = 0.08f)
    val ControlHairlineBorder = Color(0xFFFFFFFF).copy(alpha = 0.14f)
    val BevelTopHighlight = Color(0xFFFFFFFF).copy(alpha = 0.20f)
    val BevelBottomShadow = Color(0xFF03050A).copy(alpha = 0.65f)

    val AccentIndigo = Color(0xFF6C7BFF)
    val AccentGlow = Color(0xFF818CF8)
    val AccentCyan = Color(0xFF38BDF8)

    val Player1Blue = Color(0xFF5B7FFF)
    val Player1Bg = Color(0xFF172347)
    val Player2Emerald = Color(0xFF10B981)
    val Player2Bg = Color(0xFF0F2D27)
    val Player3Amber = Color(0xFFF59E0B)
    val Player4Purple = Color(0xFFA855F7)

    val ConnectedGreen = Color(0xFF34D399)
    val ConnectedBannerBg = Color(0xFF0D2822)
    val ConnectedBannerBorder = Color(0xFF10B981).copy(alpha = 0.45f)

    val DangerRed = Color(0xFFEF4444)
    val DangerBg = Color(0xFF2A141A)
    val DangerBorder = Color(0xFFEF4444).copy(alpha = 0.35f)

    val BtnYAmber = Color(0xFFF59E0B)
    val BtnXCyan = Color(0xFF38BDF8)
    val BtnBRed = Color(0xFFEF4444)
    val BtnAGreen = Color(0xFF10B981)

    val TextPrimary = Color(0xFFF3F6FC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val AccentHorizontalBrush: Brush = Brush.horizontalGradient(
        colors = listOf(AccentIndigo, AccentGlow)
    )

    val AccentVerticalBrush: Brush = Brush.verticalGradient(
        colors = listOf(AccentGlow, AccentIndigo)
    )

    val TriggerFillBrush: Brush = Brush.horizontalGradient(
        colors = listOf(AccentCyan, AccentIndigo)
    )

    val ControlKeycapBrush: Brush = Brush.verticalGradient(
        colors = listOf(ControlSurfaceTop, ControlSurface, ControlSurfaceBottom)
    )

    val ControlKeycapPressedBrush: Brush = Brush.verticalGradient(
        colors = listOf(Color(0xFF121829), Color(0xFF1A233B), Color(0xFF222E4D))
    )

    val ControlBevelBorderBrush: Brush = Brush.verticalGradient(
        colors = listOf(BevelTopHighlight, Color(0xFFFFFFFF).copy(alpha = 0.06f), BevelBottomShadow)
    )

    val CardGlassBrush: Brush = Brush.verticalGradient(
        colors = listOf(
            Color(0xFF171F33).copy(alpha = 0.94f),
            Color(0xFF101626).copy(alpha = 0.96f)
        )
    )

    val BackgroundMeshBrush: Brush = Brush.radialGradient(
        colors = listOf(
            Color(0xFF192446).copy(alpha = 0.50f),
            BgDeepNavy,
            BgDeepNavyAlt
        )
    )
}

fun Modifier.gameGlassCard(
    cornerRadius: Dp = 16.dp,
    borderColor: Color = GameCtrlPalette.CardHairlineBorder,
    borderWidth: Dp = 1.dp,
    backgroundColor: Color = GameCtrlPalette.CardSlateGlass
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .clip(shape)
        .background(backgroundColor)
        .border(BorderStroke(borderWidth, borderColor), shape)
}

/**
 * Dual-motor tactile & rumble haptic engine safe across API 23..37+.
 */
object GameHapticEngine {

    private fun resolveVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    fun triggerClick(
        context: Context,
        fallback: HapticFeedback?,
        enabled: Boolean,
        intensity: Float,
        heavy: Boolean = false
    ) {
        if (!enabled || intensity <= 0.02f) return
        val clamped = intensity.coerceIn(0f, 1f)
        val durationMs = if (heavy) (16L + (clamped * 18L).toLong()) else (7L + (clamped * 10L).toLong())
        val vibrator = resolveVibrator(context)
        if (vibrator != null && vibrator.hasVibrator()) {
            val handled = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val amp = ((if (heavy) 255 else 195) * clamped).toInt().coerceIn(24, 255)
                    vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amp))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
            }.isSuccess
            if (handled) return
        }
        fallback?.performHapticFeedback(
            if (heavy) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
        )
    }

    fun triggerDualMotorRumble(
        context: Context,
        enabled: Boolean,
        intensity: Float,
        pulseMs: Long = 36L
    ) {
        if (!enabled || intensity <= 0.05f) return
        val clamped = intensity.coerceIn(0f, 1f)
        val vibrator = resolveVibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ampHigh = (255 * clamped).toInt().coerceIn(32, 255)
                val ampLow = (160 * clamped).toInt().coerceIn(20, 220)
                val half = (pulseMs / 2L).coerceAtLeast(10L)
                vibrator.vibrate(
                    VibrationEffect.createWaveform(
                        longArrayOf(0L, half, half),
                        intArrayOf(0, ampHigh, ampLow),
                        -1
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pulseMs)
            }
        }
    }
}
