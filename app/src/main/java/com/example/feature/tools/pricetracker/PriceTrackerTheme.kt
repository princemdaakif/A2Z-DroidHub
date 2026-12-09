package com.example.feature.tools.pricetracker

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.example.core.ui.DsType
import com.example.ui.theme.DroidHubShapes
import com.example.ui.theme.DroidHubTypography
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.round

object PtPalette {
    val Background = Color(0xFF060D14)
    val SurfaceLow = Color(0xFF0B1420)
    val Surface = Color(0xFF101C2B)
    val SurfaceHigh = Color(0xFF162538)
    val SurfaceHighest = Color(0xFF1E324A)
    val Border = Color(0xFF233852)

    val Teal = Color(0xFF14B8A6)
    val TealBright = Color(0xFF2DD4BF)
    val TealContainer = Color(0xFF0C383B)
    val OnTealContainer = Color(0xFF8EF5E8)

    val Blue = Color(0xFF38BDF8)
    val BlueContainer = Color(0xFF10324D)
    val OnBlueContainer = Color(0xFFBAE6FD)

    val DropGreen = Color(0xFF10B981)
    val WarnAmber = Color(0xFFF59E0B)
    val ErrorCoral = Color(0xFFFB7185)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)

    val HeroGradient = Brush.linearGradient(
        colors = listOf(Color(0xFF0D2538), Color(0xFF0A3336), Color(0xFF0E1D2F))
    )
    val TealBlueGradient = Brush.horizontalGradient(
        colors = listOf(Color(0xFF14B8A6), Color(0xFF0EA5E9))
    )
}

private val PtDarkColorScheme = darkColorScheme(
    primary = PtPalette.Teal,
    onPrimary = Color(0xFF022623),
    primaryContainer = PtPalette.TealContainer,
    onPrimaryContainer = PtPalette.OnTealContainer,
    secondary = PtPalette.Blue,
    onSecondary = Color(0xFF042437),
    secondaryContainer = PtPalette.BlueContainer,
    onSecondaryContainer = PtPalette.OnBlueContainer,
    tertiary = PtPalette.TealBright,
    onTertiary = Color(0xFF032320),
    tertiaryContainer = Color(0xFF10373A),
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = PtPalette.Background,
    onBackground = PtPalette.TextPrimary,
    surface = PtPalette.SurfaceLow,
    onSurface = PtPalette.TextPrimary,
    surfaceVariant = PtPalette.SurfaceHigh,
    onSurfaceVariant = PtPalette.TextSecondary,
    surfaceContainerLowest = PtPalette.Background,
    surfaceContainerLow = PtPalette.SurfaceLow,
    surfaceContainer = PtPalette.Surface,
    surfaceContainerHigh = PtPalette.SurfaceHigh,
    surfaceContainerHighest = PtPalette.SurfaceHighest,
    outline = PtPalette.Border,
    outlineVariant = Color(0xFF1A2B3F),
    error = PtPalette.ErrorCoral,
    onError = Color(0xFF3F0712),
    errorContainer = Color(0xFF4C1120),
    onErrorContainer = Color(0xFFFECDD3)
)

@Composable
fun PriceTrackerDarkTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PtDarkColorScheme,
        typography = DroidHubTypography,
        shapes = DroidHubShapes,
        content = content
    )
}

@Composable
internal fun PtGlassCard(
    modifier: Modifier = Modifier,
    containerColor: Color = PtPalette.Surface,
    borderColor: Color = PtPalette.Border.copy(alpha = 0.72f),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
internal fun PtOverviewCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = PtPalette.Surface,
        border = BorderStroke(1.dp, PtPalette.Border.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = value,
                    style = DsType.screenTitle.copy(fontFamily = DsType.mono.fontFamily),
                    color = PtPalette.TextPrimary
                )
            }
            Text(
                text = title,
                style = DsType.titleSmall,
                color = PtPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = DsType.labelSmall,
                color = PtPalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun PtPillBadge(
    text: String,
    containerColor: Color = PtPalette.SurfaceHigh,
    contentColor: Color = PtPalette.TextSecondary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor
    ) {
        Text(
            text = text,
            style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun PtVerificationBadge(status: OfferVerificationStatus) {
    val (bg, fg, icon) = when (status) {
        OfferVerificationStatus.VERIFIED -> Triple(
            PtPalette.DropGreen.copy(alpha = 0.18f),
            PtPalette.DropGreen,
            Icons.Rounded.CheckCircle
        )
        OfferVerificationStatus.UNVERIFIED -> Triple(
            PtPalette.WarnAmber.copy(alpha = 0.18f),
            PtPalette.WarnAmber,
            Icons.Rounded.HelpOutline
        )
        OfferVerificationStatus.EXPIRED -> Triple(
            PtPalette.ErrorCoral.copy(alpha = 0.18f),
            PtPalette.ErrorCoral,
            Icons.Rounded.ErrorOutline
        )
    }
    Surface(
        shape = CircleShape,
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
            Text(
                text = status.label,
                style = DsType.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PtOfferCard(
    offer: ProductOffer,
    sellingPrice: Double?,
    currencySymbol: String,
    modifier: Modifier = Modifier
) {
    var expandedGuide by remember(offer.id) { mutableStateOf(false) }
    val savings = remember(offer, sellingPrice) { offer.computedSavingsOn(sellingPrice) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { expandedGuide = !expandedGuide },
        shape = RoundedCornerShape(14.dp),
        color = PtPalette.SurfaceLow,
        border = BorderStroke(
            1.dp,
            when (offer.verificationStatus) {
                OfferVerificationStatus.VERIFIED -> PtPalette.DropGreen.copy(alpha = 0.35f)
                OfferVerificationStatus.UNVERIFIED -> PtPalette.WarnAmber.copy(alpha = 0.3f)
                OfferVerificationStatus.EXPIRED -> PtPalette.ErrorCoral.copy(alpha = 0.3f)
            }
        )
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalOffer,
                        contentDescription = null,
                        tint = if (offer.verificationStatus == OfferVerificationStatus.EXPIRED) {
                            PtPalette.ErrorCoral
                        } else {
                            PtPalette.Blue
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = offer.title,
                        style = DsType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = PtPalette.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                PtVerificationBadge(offer.verificationStatus)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PtPillBadge(
                    text = offer.category.displayName,
                    containerColor = PtPalette.BlueContainer,
                    contentColor = PtPalette.OnBlueContainer
                )
                if (offer.code.isNotBlank()) {
                    PtPillBadge(
                        text = "CODE: ${offer.code}",
                        containerColor = PtPalette.TealContainer,
                        contentColor = PtPalette.OnTealContainer
                    )
                }
                if (savings > 0.0 && offer.verificationStatus != OfferVerificationStatus.EXPIRED) {
                    PtPillBadge(
                        text = "Save ${formatInr(savings, currencySymbol)}",
                        containerColor = PtPalette.DropGreen.copy(alpha = 0.16f),
                        contentColor = PtPalette.DropGreen
                    )
                }
                if (offer.expiresAtText.isNotBlank()) {
                    PtPillBadge(
                        text = "Until ${offer.expiresAtText}",
                        containerColor = PtPalette.SurfaceHigh,
                        contentColor = PtPalette.TextSecondary
                    )
                }
            }

            if (offer.verificationReason.isNotBlank()) {
                Text(
                    text = offer.verificationReason,
                    style = DsType.labelSmall,
                    color = PtPalette.TextSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expandedGuide) "Hide how to apply" else "How to apply",
                    style = DsType.label.copy(fontWeight = FontWeight.SemiBold),
                    color = PtPalette.TealBright
                )
                Icon(
                    imageVector = if (expandedGuide) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expandedGuide) "Collapse guide" else "Expand guide",
                    tint = PtPalette.TealBright,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (expandedGuide && offer.howToApply.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PtPalette.SurfaceHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = offer.howToApply,
                        style = DsType.bodySecondary,
                        color = PtPalette.TextPrimary,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProductThumbnail(
    imageUrl: String?,
    title: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    if (imageUrl.isNullOrBlank()) {
        Box(
            modifier = modifier
                .clip(shape)
                .background(PtPalette.SurfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ShoppingBag,
                contentDescription = title,
                tint = PtPalette.TealBright,
                modifier = Modifier.size(28.dp)
            )
        }
    } else {
        SubcomposeAsyncImage(
            model = imageUrl,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
            error = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PtPalette.SurfaceHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ShoppingBag,
                        contentDescription = null,
                        tint = PtPalette.TealBright
                    )
                }
            }
        )
    }
}

internal fun formatInr(amount: Double?, symbol: String = "₹"): String {
    if (amount == null) return "—"
    val nf = NumberFormat.getNumberInstance(Locale.Builder().setLanguage("en").setRegion("IN").build()).apply {
        maximumFractionDigits = 0
    }
    return "$symbol${nf.format(round(amount))}"
}
