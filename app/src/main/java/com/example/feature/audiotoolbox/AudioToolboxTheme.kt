package com.example.feature.audiotoolbox

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.rememberSpringPressInteraction
import com.example.ui.theme.LocalDroidHubColors

object AudioToolboxColors {
    val Background: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF0B0F1D) else Color(0xFFEEF1FA)

    val Card: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF181F34) else Color(0xFFFFFFFF)

    val CardSubtle: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF202843) else Color(0xFFF3F6FD)

    val IconBadgeBg: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF242D4B) else Color(0xFFE9EEFC)

    val Accent: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF819EFF) else Color(0xFF1F47D6)

    val PrimaryButtonBg: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF7F9EFF) else Color(0xFF1E43D8)

    val PrimaryButtonText: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF0B1228) else Color(0xFFFFFFFF)

    val SliderTrack: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF283254) else Color(0xFFE0E6F5)

    val TextPrimary: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFFEEF1FB) else Color(0xFF141B34)

    val TextSecondary: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF9BA4C4) else Color(0xFF5B6482)

    val Good: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFF34D399) else Color(0xFF15803D)

    val Warn: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFFFBBF24) else Color(0xFFB45309)

    val Danger: Color
        @Composable get() = if (LocalDroidHubColors.current.isDark) Color(0xFFF87171) else Color(0xFFB91C1C)

    val HeroGradient: Brush
        @Composable get() = if (LocalDroidHubColors.current.isDark) {
            Brush.linearGradient(listOf(Color(0xFF3B58F0), Color(0xFF6D4CF2)))
        } else {
            Brush.linearGradient(listOf(Color(0xFF2845DC), Color(0xFF6246E5)))
        }
}

@Composable
fun AudioToolboxHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                tint = AudioToolboxColors.TextPrimary
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                letterSpacing = (-0.3).sp
            ),
            color = AudioToolboxColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

@Composable
fun AudioSurfaceCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val baseMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        modifier = baseMod,
        shape = shape,
        color = AudioToolboxColors.Card,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
fun AudioGridFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector? = null,
    iconTextBadge: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = false,
        pressedScale = 0.97f
    )
    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "grid_card_scale"
    )
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(animatedScale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = shape,
        color = AudioToolboxColors.Card,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AudioToolboxColors.IconBadgeBg),
                contentAlignment = Alignment.Center
            ) {
                if (iconTextBadge != null) {
                    Text(
                        text = iconTextBadge,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            letterSpacing = 0.6.sp
                        ),
                        color = AudioToolboxColors.Accent
                    )
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = AudioToolboxColors.Accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    ),
                    color = AudioToolboxColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = AudioToolboxColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AudioBadgePill(
    text: String,
    color: Color = AudioToolboxColors.Accent,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            ),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun AudioKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = AudioToolboxColors.TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = AudioToolboxColors.TextSecondary,
            modifier = Modifier.weight(0.44f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.56f)
        )
    }
}
