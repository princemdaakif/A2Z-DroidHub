package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ui.rememberSpringPressInteraction
import com.example.feature.tools.ToolCategory
import com.example.ui.theme.LocalDroidHubColors

/**
 * Theme-aware visual tokens shared across Home, Tools, Store, Device, and all tool screens.
 * Resolves dynamically from [LocalDroidHubColors] for Light, Dark, and System Default themes.
 */
object ObsidianPalette {
    val Background: Color
        @Composable get() = LocalDroidHubColors.current.background
    val Surface: Color
        @Composable get() = LocalDroidHubColors.current.surface
    val SurfaceElevated: Color
        @Composable get() = LocalDroidHubColors.current.surfaceElevated
    val SubCard: Color
        @Composable get() = LocalDroidHubColors.current.subCard
    val GroupBorder: Color
        @Composable get() = LocalDroidHubColors.current.border
    val Border: Color
        @Composable get() = LocalDroidHubColors.current.border
    val InsetDivider: Color
        @Composable get() = LocalDroidHubColors.current.divider
    val BorderStrong: Color
        @Composable get() = LocalDroidHubColors.current.borderStrong
    val ElevatedGroupSurface: Color
        @Composable get() = LocalDroidHubColors.current.surface
    val ElevatedGroupBorderTop: Color
        @Composable get() = Color.Transparent
    val ElevatedGroupBorder: Color
        @Composable get() = Color.Transparent
    val CategoryDivider: Color
        @Composable get() = LocalDroidHubColors.current.divider
    val CountPillBg: Color
        @Composable get() = LocalDroidHubColors.current.countPillBg
    val CountPillBorder: Color
        @Composable get() = Color.Transparent
    val CountPillText: Color
        @Composable get() = LocalDroidHubColors.current.countPillText
    val CatTitle: Color
        @Composable get() = LocalDroidHubColors.current.textPrimary
    val CatDescription: Color
        @Composable get() = LocalDroidHubColors.current.textSecondary

    val TextPrimary: Color
        @Composable get() = LocalDroidHubColors.current.textPrimary
    val TextSecondary: Color
        @Composable get() = LocalDroidHubColors.current.textSecondary
    val TextMuted: Color
        @Composable get() = LocalDroidHubColors.current.textMuted

    val HeroCard: Color
        @Composable get() = LocalDroidHubColors.current.heroCard
    val HeroText: Color
        @Composable get() = LocalDroidHubColors.current.heroText
    val HeroTextMuted: Color
        @Composable get() = LocalDroidHubColors.current.heroTextMuted

    val NavBarBg: Color
        @Composable get() = LocalDroidHubColors.current.navBarBg
    val NavIndicator: Color
        @Composable get() = LocalDroidHubColors.current.navSelected.copy(alpha = 0.14f)
    val NavSelected: Color
        @Composable get() = LocalDroidHubColors.current.navSelected

    val ActiveChipBg: Color
        @Composable get() = LocalDroidHubColors.current.activeChipBg
    val ActiveChipText: Color
        @Composable get() = LocalDroidHubColors.current.activeChipText

    // Semantic category accents tuned per theme
    val CatTransfer: Color
        @Composable get() = LocalDroidHubColors.current.catTransfer
    val CatApps: Color
        @Composable get() = LocalDroidHubColors.current.catApps
    val CatNetwork: Color
        @Composable get() = LocalDroidHubColors.current.catNetwork
    val CatDevice: Color
        @Composable get() = LocalDroidHubColors.current.catDevice
    val CatBattery: Color
        @Composable get() = LocalDroidHubColors.current.catBattery
    val CatStorage: Color
        @Composable get() = LocalDroidHubColors.current.catStorage
    val CatMedia: Color
        @Composable get() = LocalDroidHubColors.current.catMedia
    val CatGaming: Color
        @Composable get() = LocalDroidHubColors.current.catGaming
    val CatPro: Color
        @Composable get() = LocalDroidHubColors.current.catPro
    val CatRoot: Color
        @Composable get() = LocalDroidHubColors.current.catRoot
    val CatRootWarm: Color
        @Composable get() = LocalDroidHubColors.current.catGaming
    val CatCustomize: Color
        @Composable get() = LocalDroidHubColors.current.catCustomize
    val CatUtilities: Color
        @Composable get() = LocalDroidHubColors.current.catUtilities

    val StarGold: Color
        @Composable get() = LocalDroidHubColors.current.starGold
    val ProgressTrack: Color
        @Composable get() = LocalDroidHubColors.current.progressTrack
}

@Composable
fun categoryAccentColor(category: ToolCategory): Color = when (category) {
    ToolCategory.TRANSFER_SHARE -> ObsidianPalette.CatTransfer
    ToolCategory.APPS_PACKAGES -> ObsidianPalette.CatApps
    ToolCategory.NETWORK_PRIVACY -> ObsidianPalette.CatNetwork
    ToolCategory.DEVICE_HEALTH -> ObsidianPalette.CatDevice
    ToolCategory.BATTERY_POWER -> ObsidianPalette.CatBattery
    ToolCategory.STORAGE_CLEANER -> ObsidianPalette.CatStorage
    ToolCategory.MEDIA_DOWNLOADER -> ObsidianPalette.CatMedia
    ToolCategory.AUTOMATION_GAMING -> ObsidianPalette.CatGaming
    ToolCategory.PRO_SHIZUKU -> ObsidianPalette.CatPro
    ToolCategory.ROOT_SUPERUSER -> ObsidianPalette.CatRoot
    ToolCategory.CUSTOMIZE -> ObsidianPalette.CatCustomize
    ToolCategory.UTILITIES -> ObsidianPalette.CatUtilities
}

fun dashboardCategoryIcon(category: ToolCategory): ImageVector = when (category) {
    ToolCategory.TRANSFER_SHARE -> Icons.Rounded.SwapHoriz
    ToolCategory.APPS_PACKAGES -> Icons.Rounded.Apps
    ToolCategory.NETWORK_PRIVACY -> Icons.Rounded.Shield
    ToolCategory.DEVICE_HEALTH -> Icons.Rounded.Devices
    ToolCategory.BATTERY_POWER -> Icons.Rounded.BatteryChargingFull
    ToolCategory.STORAGE_CLEANER -> Icons.Rounded.CleaningServices
    ToolCategory.MEDIA_DOWNLOADER -> Icons.Rounded.Download
    ToolCategory.AUTOMATION_GAMING -> Icons.Rounded.AutoAwesome
    ToolCategory.PRO_SHIZUKU -> Icons.Rounded.Security
    ToolCategory.ROOT_SUPERUSER -> Icons.Rounded.Shield
    ToolCategory.CUSTOMIZE -> Icons.Rounded.Palette
    ToolCategory.UTILITIES -> Icons.Rounded.Build
}

fun dashboardCategoryDisplayTitle(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Transfer and Share"
    ToolCategory.APPS_PACKAGES -> "Apps and Manager"
    ToolCategory.NETWORK_PRIVACY -> "Network and Privacy"
    ToolCategory.DEVICE_HEALTH -> "Device and Health"
    ToolCategory.BATTERY_POWER -> "Battery and Power"
    ToolCategory.STORAGE_CLEANER -> "Storage and Cleaner"
    ToolCategory.MEDIA_DOWNLOADER -> "Media and Downloader"
    ToolCategory.AUTOMATION_GAMING -> "Automation and Gaming"
    ToolCategory.PRO_SHIZUKU -> "Pro (Shizuku)"
    ToolCategory.ROOT_SUPERUSER -> "Root and LSPosed"
    ToolCategory.CUSTOMIZE -> "Customize"
    ToolCategory.UTILITIES -> "Utilities"
}

fun dashboardCategoryCountLabel(category: ToolCategory, count: Int): String {
    val noun = if (count == 1) "tool" else "tools"
    return when (category) {
        ToolCategory.PRO_SHIZUKU -> "$count $noun, no root"
        ToolCategory.ROOT_SUPERUSER -> "$count $noun, needs root"
        else -> "$count $noun"
    }
}

fun dashboardCategorySubtitle(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Send files fast, clone phones, or connect to PC wirelessly"
    ToolCategory.APPS_PACKAGES -> "Install open-source apps, remove bloatware, and back up APKs"
    ToolCategory.NETWORK_PRIVACY -> "Block ads with Private DNS, control app internet, and test Wi-Fi"
    ToolCategory.DEVICE_HEALTH -> "Check hardware specs, run screen/speaker tests, and view sensors"
    ToolCategory.BATTERY_POWER -> "Monitor charging speed, battery health, and temperature logs"
    ToolCategory.STORAGE_CLEANER -> "Clear junk files, find large duplicates, and manage folders"
    ToolCategory.MEDIA_DOWNLOADER -> "Download online videos/audio, trim clips, and edit media"
    ToolCategory.AUTOMATION_GAMING -> "Auto-run daily phone routines, boost games, and track FPS/ping"
    ToolCategory.PRO_SHIZUKU -> "Advanced system controls powered by Shizuku — no root needed"
    ToolCategory.ROOT_SUPERUSER -> "Superuser tools for Magisk, KernelSU & APatch plus LSPosed module hub"
    ToolCategory.CUSTOMIZE -> "Personalize wallpapers, home widgets, display, and shortcuts"
    ToolCategory.UTILITIES -> "Everyday helpers: price tracker, QR scanner, text OCR & calculator"
}

fun shortCategoryLabel(category: ToolCategory): String = when (category) {
    ToolCategory.TRANSFER_SHARE -> "Transfer"
    ToolCategory.APPS_PACKAGES -> "Apps"
    ToolCategory.NETWORK_PRIVACY -> "Network"
    ToolCategory.DEVICE_HEALTH -> "Device"
    ToolCategory.BATTERY_POWER -> "Battery"
    ToolCategory.STORAGE_CLEANER -> "Storage"
    ToolCategory.MEDIA_DOWNLOADER -> "Media"
    ToolCategory.AUTOMATION_GAMING -> "Gaming"
    ToolCategory.PRO_SHIZUKU -> "Pro"
    ToolCategory.ROOT_SUPERUSER -> "Root"
    ToolCategory.CUSTOMIZE -> "Customize"
    ToolCategory.UTILITIES -> "Utilities"
}

/**
 * Clean flat soft-tinted icon container (14dp corner radius by default, no borders, no gradients).
 */
@Composable
fun ProCategoryIconBadge(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    containerSize: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    cornerRadius: Dp = 14.dp,
    contentDescription: String? = null
) {
    val iconAlpha = LocalDroidHubColors.current.iconBoxAlpha
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(RoundedCornerShape(cornerRadius))
            .background(accent.copy(alpha = iconAlpha)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accent,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Signature 2-column category grid card matching Home "Browse by category" and All Tools:
 * - Flat borderless 18dp rounded card
 * - Soft tinted 14dp icon box at top-left
 * - Bold Poppins title (never clips even on 2 lines!)
 * - Clear live tool count ("X tools", "X tools, no root", "X tools, needs root")
 */
@Composable
fun DroidHubCategoryGridCard(
    category: ToolCategory,
    toolCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    reduceAnimations: Boolean = false
) {
    val accent = categoryAccentColor(category)
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.97f
    )
    val shape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .heightIn(min = 128.dp)
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ProCategoryIconBadge(
                    icon = dashboardCategoryIcon(category),
                    accent = accent,
                    containerSize = 44.dp,
                    iconSize = 22.dp,
                    cornerRadius = 14.dp
                )
                if (badgeCount > 0) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = LocalDroidHubColors.current.iconBoxAlpha)
                    ) {
                        Text(
                            text = if (badgeCount > 9) "9+ new" else "$badgeCount new",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = dashboardCategoryDisplayTitle(category),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        lineHeight = 19.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = dashboardCategoryCountLabel(category, toolCount),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Equal-height 2-column category grid helper shared by Home and All Tools.
 */
@Composable
fun DroidHubCategoryTwoColumnGrid(
    categories: List<ToolCategory>,
    countProvider: (ToolCategory) -> Int,
    onOpenCategory: (ToolCategory) -> Unit,
    modifier: Modifier = Modifier,
    badgeProvider: (ToolCategory) -> Int = { 0 },
    reduceAnimations: Boolean = false,
    tagPrefix: String = "category_tile",
    rowModifierProvider: (@Composable (ToolCategory) -> Modifier)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        categories.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { cat ->
                    val extra = rowModifierProvider?.invoke(cat) ?: Modifier
                    DroidHubCategoryGridCard(
                        category = cat,
                        toolCount = countProvider(cat),
                        badgeCount = badgeProvider(cat),
                        reduceAnimations = reduceAnimations,
                        onClick = { onOpenCategory(cat) },
                        modifier = Modifier
                            .weight(1f)
                            .then(extra)
                            .testTag("${tagPrefix}_${cat.name.lowercase()}")
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * Full-width category list row (flat borderless 18dp card).
 */
@Composable
fun ProCategoryListRow(
    category: ToolCategory,
    toolCount: Int,
    badgeCount: Int = 0,
    reduceAnimations: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(category)
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = dashboardCategoryIcon(category),
                accent = accent,
                containerSize = 44.dp,
                iconSize = 22.dp,
                cornerRadius = 14.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = dashboardCategoryDisplayTitle(category),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (badgeCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = accent.copy(alpha = LocalDroidHubColors.current.iconBoxAlpha)
                        ) {
                            Text(
                                text = "$badgeCount new",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = dashboardCategorySubtitle(category),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp
                    ),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = ObsidianPalette.CountPillBg
                ) {
                    Text(
                        text = toolCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = ObsidianPalette.CountPillText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Open ${category.title}",
                    tint = ObsidianPalette.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Full-width Pro Tool row (flat borderless 18dp card with 14dp soft tinted icon box).
 */
@Composable
fun ProToolListRow(
    tool: ToolRegistryEntry,
    isFavorite: Boolean,
    reduceAnimations: Boolean = false,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = categoryAccentColor(tool.category)
    val (interactionSource, scale) = rememberSpringPressInteraction(
        reduceAnimations = reduceAnimations,
        pressedScale = 0.985f
    )
    val shape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                role = Role.Button,
                onClick = onClick
            ),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = BorderStroke(1.dp, ObsidianPalette.Border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProCategoryIconBadge(
                icon = tool.icon,
                accent = accent,
                containerSize = 44.dp,
                iconSize = 21.dp,
                cornerRadius = 14.dp
            )

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tool.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tool.tier == ToolTier.ROOT) {
                        ProToolBadgePill(
                            text = "Needs root",
                            accent = ObsidianPalette.CatRoot
                        )
                    } else if (tool.tier == ToolTier.PRO) {
                        ProToolBadgePill(
                            text = "Shizuku",
                            accent = ObsidianPalette.CatPro
                        )
                    } else if (tool.isPopular) {
                        ProToolBadgePill(
                            text = "Popular",
                            accent = accent
                        )
                    }
                }
                Text(
                    text = tool.description,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("tool_fav_${tool.id}")
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (isFavorite) "Remove ${tool.name} from starred" else "Star ${tool.name}",
                    tint = if (isFavorite) ObsidianPalette.StarGold else ObsidianPalette.TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = ObsidianPalette.TextMuted,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(18.dp)
            )
        }
    }
}

@Composable
fun ProToolBadgePill(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = accent.copy(alpha = LocalDroidHubColors.current.iconBoxAlpha)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.5.dp)
        )
    }
}

/**
 * Plain-English beginner tip for technical tools (Shizuku, Firewall, DNS, Debloater, Automation).
 */
@Composable
fun beginnerGuideForTool(toolId: String): Pair<String, Color>? = when (toolId) {
    "shizuku_debloater" ->
        "Safely remove pre-installed apps for your user profile with 1-tap restore. Uses Shizuku (No Root needed)." to ObsidianPalette.CatPro
    "shizuku_freezer" ->
        "Pause rarely used apps so they stop draining battery in the background. Uses Shizuku (No Root needed)." to ObsidianPalette.CatPro
    "shizuku_firewall" ->
        "Block specific apps from using Wi-Fi or mobile data in the background. Uses Shizuku (No Root needed)." to ObsidianPalette.CatPro
    "shizuku_pro_tools",
    "shizuku_component_blocker",
    "shizuku_advanced_installer",
    "shizuku_doze_standby",
    "shizuku_wakeup_inspector",
    "shizuku_job_manager" ->
        "Advanced Android system controls powered by Shizuku — no root access required." to ObsidianPalette.CatPro
    "private_dns" ->
        "Block ads & trackers system-wide across apps and browsers using Android's built-in Private DNS — no root or Shizuku needed." to ObsidianPalette.CatNetwork
    "vpn" ->
        "Connect free with zero registration across global countries. Enable the Notification Quick Toggle or Quick Settings Tile to connect without opening the app." to ObsidianPalette.CatNetwork
    "local_vpn_blocker" ->
        "Filters ads and trackers locally on your phone using a private on-device VPN — no external server or root needed." to ObsidianPalette.CatNetwork
    "automation_hub", "automation_builder", "automation_history" ->
        "Set simple WHEN -> THEN rules so your phone handles daily tasks automatically. Most rules work without Shizuku." to ObsidianPalette.CatGaming
    "auto_lock_privacy_flip", "auto_smart_network", "auto_hibernate_apps", "gaming_refresh_locker" ->
        "Automates deep system toggles automatically. Uses Shizuku (No Root needed) for background control." to ObsidianPalette.CatPro
    "auto_battery_guard", "auto_sleep_routine", "auto_bluetooth_play", "auto_per_app_profiles",
    "auto_notification_filter", "auto_gesture_triggers", "auto_focus_blocker", "auto_scheduled_cleaner", "auto_qs_tiles" ->
        "Runs automatically in the background once enabled — works on any Android phone without root." to ObsidianPalette.CatGaming
    "root_shell", "root_module_manager", "root_hosts_blocker", "root_app_backup", "root_debloater",
    "root_cpu_thermal", "root_wifi_passwords", "root_power_menu", "root_build_props" ->
        "Requires root access granted via Magisk, KernelSU, or APatch. Destructive actions require explicit confirmation." to ObsidianPalette.CatRoot
    "root_module_hub" ->
        "Browse official GitHub releases for WaEnhancer, LSPosed, AdAway, Neo Backup, App Manager, Magisk, KernelSU & APatch." to ObsidianPalette.CatRoot
    "audio_toolbox" ->
        "Check Bluetooth earbuds, neckbands & speakers: battery & codec info (when supported), 5-band EQ, stereo/mic/delay/sweep tests, BLE signal meter, automation & shop PDF reports." to ObsidianPalette.CatMedia
    else -> null
}

@Composable
fun BeginnerToolGuideBanner(
    visible: Boolean,
    message: String,
    accent: Color,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("beginner_tool_guide_banner"),
            shape = RoundedCornerShape(14.dp),
            color = accent.copy(alpha = LocalDroidHubColors.current.iconBoxAlpha)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Tool info",
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("beginner_guide_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss tip",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
