package com.example.feature.tools.pricetracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsType
import com.example.core.ui.droidHubTokens
import java.util.Locale
import kotlin.math.abs

/**
 * Theme-aware palette for A2Z DroidHub's Price Tracker module.
 * Resolves dynamically from [droidHubTokens] for Light, Dark, and System Default themes.
 */
object PtPalette {
    val Background: Color @Composable get() = droidHubTokens().background
    val BackgroundTop: Color @Composable get() = droidHubTokens().background
    val BackgroundBottom: Color @Composable get() = droidHubTokens().background
    val Surface: Color @Composable get() = droidHubTokens().card
    val SurfaceAlt: Color @Composable get() = droidHubTokens().cardSub
    val SurfaceHigh: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF1C2338) else Color(0xFFE5EAF6)
    val NavBarBg: Color @Composable get() = droidHubTokens().card
    val CardBg: Color @Composable get() = droidHubTokens().card
    val Border: Color @Composable get() = droidHubTokens().divider
    val SurfaceBorder: Color @Composable get() = if (droidHubTokens().isDark) Color.White.copy(alpha = 0.08f) else droidHubTokens().divider
    val Divider: Color @Composable get() = droidHubTokens().divider

    // Typography
    val TextPrimary: Color @Composable get() = droidHubTokens().textPrimary
    val TextSecondary: Color @Composable get() = droidHubTokens().textSecondary
    val TextMuted: Color @Composable get() = droidHubTokens().textMuted

    // Semantic Accents tuned for both Light and Dark contrast
    val Emerald: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
    val EmeraldDeep: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF10B981) else Color(0xFF16A34A)
    val EmeraldContainer: Color @Composable get() = Emerald.copy(alpha = droidHubTokens().iconBoxAlpha)

    val Cyan: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
    val CyanContainer: Color @Composable get() = Cyan.copy(alpha = droidHubTokens().iconBoxAlpha)

    val Amber: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
    val AmberContainer: Color @Composable get() = Amber.copy(alpha = droidHubTokens().iconBoxAlpha)

    val Rose: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFFF87171) else Color(0xFFDC2626)
    val RoseContainer: Color @Composable get() = Rose.copy(alpha = droidHubTokens().iconBoxAlpha)

    val Indigo: Color @Composable get() = if (droidHubTokens().isDark) Color(0xFF9198FF) else Color(0xFF5B4BDB)
    val IndigoContainer: Color @Composable get() = Indigo.copy(alpha = droidHubTokens().iconBoxAlpha)

    // Backward-compatible semantic aliases
    val TealBright: Color @Composable get() = Emerald
    val BlueBright: Color @Composable get() = Cyan
    val DropGreen: Color @Composable get() = Emerald
    val WarnAmber: Color @Composable get() = Amber
    val ErrorCoral: Color @Composable get() = Rose
    val TealContainer: Color @Composable get() = EmeraldContainer
    val OnTealContainer: Color @Composable get() = Emerald
    val BlueContainer: Color @Composable get() = CyanContainer
    val OnBlueContainer: Color @Composable get() = Cyan
    val PurpleBadge: Color @Composable get() = Indigo

    @Composable
    fun storeAccent(platform: ShoppingPlatform): Color = when (platform) {
        ShoppingPlatform.AMAZON -> if (droidHubTokens().isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
        ShoppingPlatform.FLIPKART -> if (droidHubTokens().isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
        ShoppingPlatform.MYNTRA -> if (droidHubTokens().isDark) Color(0xFFF472B6) else Color(0xFFBE185D)
        ShoppingPlatform.CROMA -> if (droidHubTokens().isDark) Color(0xFF34D399) else Color(0xFF15803D)
        ShoppingPlatform.RELIANCE_DIGITAL -> if (droidHubTokens().isDark) Color(0xFF7C9BFF) else Color(0xFF2447D5)
        ShoppingPlatform.TATA_CLIQ -> if (droidHubTokens().isDark) Color(0xFFA78BFA) else Color(0xFF6D28D9)
        ShoppingPlatform.AJIO -> if (droidHubTokens().isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
        ShoppingPlatform.MEESHO -> if (droidHubTokens().isDark) Color(0xFFFB7185) else Color(0xFFBE123C)
        ShoppingPlatform.JIOMART -> if (droidHubTokens().isDark) Color(0xFF22D3EE) else Color(0xFF0E7490)
        ShoppingPlatform.OTHER -> TextSecondary
    }
}

@Composable
fun PtGlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = PtPalette.SurfaceBorder,
    containerColor: Color = PtPalette.Surface,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = if (borderColor == Color.Transparent) null else BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun PtPillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(containerColor, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact sparkline trend graph rendered inside Tracked Product cards.
 */
@Composable
fun PtMiniSparkline(
    values: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val pts = when {
            values.size >= 2 -> values.takeLast(16)
            values.size == 1 -> listOf(values.first(), values.first())
            else -> return@Canvas
        }
        val minV = pts.minOrNull() ?: return@Canvas
        val maxV = pts.maxOrNull() ?: return@Canvas
        val span = (maxV - minV).coerceAtLeast(1.0)
        val padY = size.height * 0.14f
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
        val stepX = size.width / (pts.size - 1).coerceAtLeast(1)

        val linePath = Path()
        val fillPath = Path()
        pts.forEachIndexed { idx, v ->
            val x = idx * stepX
            val norm = ((v - minV) / span).toFloat().coerceIn(0f, 1f)
            val y = if (maxV - minV < 0.5) size.height * 0.5f else padY + (1f - norm) * usableH
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            if (idx == pts.lastIndex) {
                fillPath.lineTo(x, size.height)
                fillPath.close()
            }
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)
            )
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        val lastNorm = ((pts.last() - minV) / span).toFloat().coerceIn(0f, 1f)
        val lastY = if (maxV - minV < 0.5) size.height * 0.5f else padY + (1f - lastNorm) * usableH
        drawCircle(color = lineColor, radius = 2.6.dp.toPx(), center = Offset(size.width, lastY))
    }
}

/**
 * Formats numbers using Indian numbering style (e.g. ₹1,24,999 or ₹14,499).
 */
fun formatInr(value: Double, symbol: String = "₹"): String {
    val cleanSym = symbol.ifBlank { "₹" }
    val negative = value < 0
    val absVal = abs(value)
    val whole = absVal.toLong()
    val hasFraction = abs(absVal - whole) >= 0.01
    val formattedWhole = formatIndianInteger(whole)
    val suffix = if (hasFraction) {
        val frac = ((absVal - whole) * 100.0).toInt().coerceIn(0, 99)
        String.format(Locale.US, ".%02d", frac)
    } else ""
    return "${if (negative) "-" else ""}$cleanSym$formattedWhole$suffix"
}

private fun formatIndianInteger(number: Long): String {
    val str = number.toString()
    if (str.length <= 3) return str
    val lastThree = str.takeLast(3)
    val rest = str.dropLast(3)
    val grouped = StringBuilder()
    var count = 0
    for (i in rest.length - 1 downTo 0) {
        grouped.append(rest[i])
        count++
        if (count == 2 && i > 0) {
            grouped.append(',')
            count = 0
        }
    }
    return "${grouped.reverse()},$lastThree"
}

fun formatRelativeTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return "Not checked yet"
    val diffSec = ((nowMs - timestampMs).coerceAtLeast(0L)) / 1000L
    return when {
        diffSec < 45 -> "Checked just now"
        diffSec < 3600 -> "Checked ${diffSec / 60}m ago"
        diffSec < 86_400 -> "Checked ${diffSec / 3600}h ago"
        else -> "Checked ${diffSec / 86_400}d ago"
    }
}
