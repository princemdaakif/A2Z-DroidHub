package com.example.feature.wififreedom

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.PoppinsFontFamily
import kotlin.math.roundToInt

internal data class WiFiFreedomVisualTokens(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val fieldBg: Color,
    val iconBadgeBg: Color,
    val accent: Color,
    val onAccent: Color,
    val secondaryBtnBg: Color,
    val secondaryBtnText: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val gaugeTrack: Color,
    val danger: Color,
    val warn: Color
)

@Composable
internal fun rememberWiFiFreedomTokens(): WiFiFreedomVisualTokens {
    val isDark = LocalDroidHubColors.current.isDark
    return if (isDark) {
        WiFiFreedomVisualTokens(
            isDark = true,
            bg = Color(0xFF0E1220),
            card = Color(0xFF192036),
            fieldBg = Color(0xFF242C47),
            iconBadgeBg = Color(0xFF242D4A),
            accent = Color(0xFF86A7FF),
            onAccent = Color(0xFF0E1220),
            secondaryBtnBg = Color(0xFF242C47),
            secondaryBtnText = Color(0xFFEEF1FB),
            textPrimary = Color(0xFFEEF1FB),
            textSecondary = Color(0xFF9BA5C4),
            divider = Color(0xFF27314F),
            gaugeTrack = Color(0xFF242C47),
            danger = Color(0xFFF87171),
            warn = Color(0xFFFBBF24)
        )
    } else {
        WiFiFreedomVisualTokens(
            isDark = false,
            bg = Color(0xFFEEF1F8),
            card = Color(0xFFFFFFFF),
            fieldBg = Color(0xFFE7ECF7),
            iconBadgeBg = Color(0xFFEAF0FF),
            accent = Color(0xFF1D3ED8),
            onAccent = Color(0xFFFFFFFF),
            secondaryBtnBg = Color(0xFFE5EAF6),
            secondaryBtnText = Color(0xFF141B34),
            textPrimary = Color(0xFF141B34),
            textSecondary = Color(0xFF5F6886),
            divider = Color(0xFFE1E6F2),
            gaugeTrack = Color(0xFFE5EAF5),
            danger = Color(0xFFDC2626),
            warn = Color(0xFFD97706)
        )
    }
}

internal val WiFiHeroBrush = Brush.linearGradient(
    colors = listOf(
        Color(0xFF1B3EC7),
        Color(0xFF136BC4),
        Color(0xFF0E90B5)
    )
)

@Composable
internal fun HeroGradientCard(
    title: String,
    subtitle: String,
    metrics: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    centeredMetrics: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(WiFiHeroBrush)
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = Color(0xFFE1ECFF),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (metrics.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (centeredMetrics) Arrangement.SpaceEvenly else Arrangement.SpaceBetween
                ) {
                    metrics.forEach { (value, label) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = value,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = label,
                                fontFamily = PoppinsFontFamily,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                color = Color(0xFFD6E6FF),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeGridTileCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tokens: WiFiFreedomVisualTokens,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = tokens.card,
        modifier = modifier
            .heightIn(min = 126.dp)
            .testTag("wifi_tile_${title.lowercase().replace(' ', '_')}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.iconBadgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = tokens.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(14.dp))
            Column {
                Text(
                    text = title,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun RoundedRowCard(
    title: String,
    subtitle: String,
    tokens: WiFiFreedomVisualTokens,
    modifier: Modifier = Modifier,
    leadingBadgeText: String? = null,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = tokens.accent,
    trailingText: String? = null,
    trailingAccent: Boolean = false,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tokens.iconBadgeBg),
                contentAlignment = Alignment.Center
            ) {
                when {
                    leadingIcon != null -> Icon(
                        imageVector = leadingIcon,
                        contentDescription = title,
                        tint = leadingIconTint,
                        modifier = Modifier.size(20.dp)
                    )
                    leadingBadgeText != null -> Text(
                        text = leadingBadgeText,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = tokens.accent
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.5.sp,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!trailingText.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = if (trailingAccent) tokens.accent else tokens.textSecondary
                )
            } else if (showChevron) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "›",
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 18.sp,
                    color = tokens.textSecondary
                )
            }
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            color = tokens.card,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = tokens.card,
            modifier = modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
        ) {
            content()
        }
    }
}

@Composable
internal fun PillPrimaryButton(
    text: String,
    tokens: WiFiFreedomVisualTokens,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = tokens.accent,
            contentColor = tokens.onAccent,
            disabledContainerColor = tokens.accent.copy(alpha = 0.5f),
            disabledContentColor = tokens.onAccent.copy(alpha = 0.7f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = tokens.onAccent
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = text,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
internal fun PillSecondaryButton(
    text: String,
    tokens: WiFiFreedomVisualTokens,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = tokens.secondaryBtnBg,
            contentColor = tokens.secondaryBtnText
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
    ) {
        Text(
            text = text,
            fontFamily = PoppinsFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
internal fun CircularSpeedGauge(
    mbps: Double?,
    isRunning: Boolean,
    tokens: WiFiFreedomVisualTokens,
    modifier: Modifier = Modifier
) {
    val targetFraction = if (mbps == null) 0f else (mbps / 100.0).toFloat().coerceIn(0.05f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "speed_gauge_sweep"
    )
    val displayNumber = if (mbps != null) mbps.roundToInt().toString() else "--"

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = tokens.card,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(214.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(214.dp)) {
                    val strokePx = 15.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    val topLeft = Offset(strokePx / 2f, strokePx / 2f)
                    val arcSize = Size(diameter, diameter)

                    drawArc(
                        color = tokens.gaugeTrack,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = tokens.accent,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedFraction,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = displayNumber,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 44.sp,
                        color = tokens.textPrimary
                    )
                    Text(
                        text = if (isRunning) "Testing download..." else "Mbps download",
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        color = tokens.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
internal fun StateNoticeCard(
    title: String,
    message: String,
    tokens: WiFiFreedomVisualTokens,
    actionLabel: String? = "Try again",
    onAction: (() -> Unit)? = null,
    isLoading: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.divider),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), color = tokens.accent, strokeWidth = 2.5.dp)
                Spacer(Modifier.height(12.dp))
            }
            Text(
                text = title,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = tokens.textPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = message,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                color = tokens.textSecondary
            )
            if (actionLabel != null && onAction != null && !isLoading) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(
                        text = actionLabel,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = tokens.accent
                    )
                }
            }
        }
    }
}
