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
import java.util.Locale
import kotlin.math.abs

/**
 * Flagship Obsidian Material 3 palette for A2Z DroidHub's Price Tracker module.
 * Unified with the main app's deep obsidian surfaces (#0B0C10 / #14161D / #222634)
 * and crisp semantic accents (Emerald, Cyan, Amber, Rose, Indigo).
 */
object PtPalette {
    // Core Obsidian Surfaces
    val Background = Color(0xFF0B0C10)
    val BackgroundTop = Color(0xFF0B0C10)
    val BackgroundBottom = Color(0xFF0B0C10)
    val Surface = Color(0xFF14161D)
    val SurfaceAlt = Color(0xFF191C26)
    val SurfaceHigh = Color(0xFF1F2330)
    val NavBarBg = Color(0xFF101218)
    val CardBg = Surface
    val Border = Color(0xFF222634)
    val SurfaceBorder = Border
    val Divider = Color(0xFF1F2330)

    // Typography
    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)

    // Semantic Accents
    val Emerald = Color(0xFF34D399)
    val EmeraldDeep = Color(0xFF10B981)
    val EmeraldContainer = Color(0xFF0C2A21)

    val Cyan = Color(0xFF38BDF8)
    val CyanContainer = Color(0xFF0E2638)

    val Amber = Color(0xFFFBBF24)
    val AmberContainer = Color(0xFF2D2109)

    val Rose = Color(0xFFFB7185)
    val RoseContainer = Color(0xFF31141C)

    val Indigo = Color(0xFF818CF8)
    val IndigoContainer = Color(0xFF1D1F3B)

    // Backward-compatible semantic aliases
    val TealBright = Emerald
    val BlueBright = Cyan
    val DropGreen = Emerald
    val WarnAmber = Amber
    val ErrorCoral = Rose
    val TealContainer = EmeraldContainer
    val OnTealContainer = Emerald
    val BlueContainer = CyanContainer
    val OnBlueContainer = Cyan
    val PurpleBadge = Indigo

    fun storeAccent(platform: ShoppingPlatform): Color = when (platform) {
        ShoppingPlatform.AMAZON -> Color(0xFFF59E0B)
        ShoppingPlatform.FLIPKART -> Color(0xFF38BDF8)
        ShoppingPlatform.MYNTRA -> Color(0xFFF472B6)
        ShoppingPlatform.CROMA -> Color(0xFF34D399)
        ShoppingPlatform.RELIANCE_DIGITAL -> Color(0xFF60A5FA)
        ShoppingPlatform.TATA_CLIQ -> Color(0xFFA78BFA)
        ShoppingPlatform.AJIO -> Color(0xFF2DD4BF)
        ShoppingPlatform.MEESHO -> Color(0xFFFB7185)
        ShoppingPlatform.JIOMART -> Color(0xFF22D3EE)
        ShoppingPlatform.OTHER -> TextSecondary
    }
}

@Composable
fun PtGlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = PtPalette.Border,
    containerColor: Color = PtPalette.Surface,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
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
