package com.example.feature.tvremote

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PoppinsFontFamily

object TvPalette {
    val Background = Color(0xFF090B14)
    val BackgroundGlow = Color(0xFF10152B)
    val Surface = Color(0xFF121626)
    val SurfaceElevated = Color(0xFF1A2036)
    val KeySurface = Color(0xFF1E2540)
    val KeyPressed = Color(0xFF2B355C)
    val Border = Color(0xFF283152)
    val ElectricBlue = Color(0xFF38BDF8)
    val RoyalBlue = Color(0xFF2563EB)
    val Violet = Color(0xFF8B5CF6)
    val VioletSoft = Color(0xFFA78BFA)
    val Connected = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val PowerRed = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val AccentGradient = Brush.linearGradient(listOf(RoyalBlue, Violet))
    val DpadRingGradient = Brush.sweepGradient(
        listOf(
            Color(0xFF1E2540),
            Color(0xFF2A3461),
            Color(0xFF1E2540),
            Color(0xFF2B2457),
            Color(0xFF1E2540)
        )
    )
}

@Composable
fun TactileRemoteKey(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    label: String? = null,
    contentDesc: String,
    testTag: String,
    shape: Shape = RoundedCornerShape(18.dp),
    containerColor: Color = TvPalette.KeySurface,
    contentColor: Color = TvPalette.TextPrimary,
    borderColor: Color = TvPalette.Border,
    iconSize: Dp = 24.dp,
    strongHaptic: Boolean = false
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "key_scale"
    )

    Surface(
        shape = shape,
        color = if (pressed) TvPalette.KeyPressed else containerColor,
        border = BorderStroke(1.dp, if (pressed) TvPalette.ElectricBlue.copy(alpha = 0.65f) else borderColor),
        shadowElevation = if (pressed) 1.dp else 4.dp,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .scale(scale)
            .clip(shape)
            .testTag(testTag)
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = TvPalette.ElectricBlue),
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(
                        if (strongHaptic) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
                    )
                    onClick()
                }
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
            }
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    color = contentColor,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun TransportBadge(
    transport: TvTransport,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (transport) {
        TvTransport.IR -> TvPalette.Warning.copy(alpha = 0.16f) to TvPalette.Warning
        TvTransport.WIFI -> TvPalette.ElectricBlue.copy(alpha = 0.16f) to TvPalette.ElectricBlue
        TvTransport.BLUETOOTH -> TvPalette.VioletSoft.copy(alpha = 0.18f) to TvPalette.VioletSoft
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = transport.label,
            color = fg,
            fontFamily = PoppinsFontFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun StatusDot(
    state: TvConnectionState,
    modifier: Modifier = Modifier
) {
    val color = when (state) {
        TvConnectionState.CONNECTED, TvConnectionState.READY_IR -> TvPalette.Connected
        TvConnectionState.CONNECTING, TvConnectionState.PAIRING -> TvPalette.Warning
        TvConnectionState.UNSUPPORTED, TvConnectionState.ERROR -> TvPalette.PowerRed
        TvConnectionState.DISCONNECTED -> TvPalette.TextMuted
    }
    Box(
        modifier = modifier
            .size(9.dp)
            .clip(CircleShape)
            .background(color)
    )
}
