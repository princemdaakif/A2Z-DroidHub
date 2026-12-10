package com.example.feature.dashboard

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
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
import androidx.compose.material.icons.rounded.Apps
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
import androidx.compose.ui.graphics.Brush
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

/**
 * High-Contrast Obsidian visual tokens shared across Home, Tools, and Category screens.
 */
object ObsidianPalette {
    val Background = Color(0xFF0B0C10)
    val Surface = Color(0xFF14161D)
    val SurfaceElevated = Color(0xFF1A1D26)
    val SubCard = Color(0xFF101218)
    val GroupBorder = Color(0xFF1F2330)
    val Border = Color(0xFF222634)
    val InsetDivider = Color(0xFF222634)
    val BorderStrong = Color(0xFF2E3446)
    val ElevatedGroupSurface = Color(0xFF13161E)
    val ElevatedGroupBorderTop = Color(0xFF2B3246)
    val ElevatedGroupBorder = Color(0xFF232838)
    val CategoryDivider = Color(0xFF1F2432)
    val CountPillBg = Color(0xFF1C212E)
    val CountPillBorder = Color(0xFF2B3245)
    val CountPillText = Color(0xFFCBD5E1)
    val CatTitle = Color(0xFFF5F7FA)
    val CatDescription = Color(0xFF94A3B8)

    val TextPrimary = Color(0xFFF3F4F6)
    val TextSecondary = Color(0xFF9CA3AF)
    val TextMuted = Color(0xFF6B7280)

    val NavBarBg = Color(0xFF0F1117)
    val NavIndicator = Color(0xFF1E2433)

    // Semantic category accents
    val CatTransfer = Color(0xFF38BDF8)    // Cyan
    val CatApps = Color(0xFF818CF8)        // Indigo
    val CatNetwork = Color(0xFF60A5FA)     // Blue
    val CatDevice = Color(0xFF2DD4BF)      // Teal
    val CatBattery = Color(0xFF34D399)     // Emerald
    val CatStorage = Color(0xFFFBBF24)     // Amber
    val CatMedia = Color(0xFFFB7185)       // Rose
    val CatGaming = Color(0xFFFB923C)      // Orange
    val CatPro = Color(0xFFA78BFA)         // Violet
    val CatRoot = Color(0xFFFB7185)        // Rose / Superuser
    val CatRootWarm = Color(0xFFFB923C)    // Warm Red-Orange accent
    val CatCustomize = Color(0xFFF472B6)   // Pink
    val CatUtilities = Color(0xFF94A3B8)   // Sky/Slate

    val StarGold = Color(0xFFFBBF24)
    val ProgressTrack = Color(0xFF222634)
}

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
 * Refined dual-layer glowing semantic icon container:
 * soft vertical gradient fill (20% -> 8% opacity) + crisp 1dp accent border (30% opacity) + centered vector icon.
 */
@Composable
fun ProCategoryIconBadge(
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    containerSize: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    cornerRadius: Dp = 12.dp,
    contentDescription: String? = null
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(containerSize)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        accent.copy(alpha = 0.20f),
                        accent.copy(alpha = 0.08f)
                    )
                )
            )
            .border(1.dp, accent.copy(alpha = 0.30f), shape),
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
 * Full-width Pro Category list row — eliminates orphan grid cards and explains each section clearly.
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
    val shape = RoundedCornerShape(16.dp)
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
                iconSize = 21.dp,
                cornerRadius = 13.dp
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
                        text = category.title,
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
                            color = accent.copy(alpha = 0.16f)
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
                    color = ObsidianPalette.SubCard,
                    border = BorderStroke(1.dp, ObsidianPalette.Border)
                ) {
                    Text(
                        text = toolCount.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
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
 * Full-width Pro Tool row with 42dp semantic icon container, bold title + plain-English description,
 * optional Pro · Shizuku or Popular badge (never Free), star favorite toggle, and chevron.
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
    val shape = RoundedCornerShape(15.dp)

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
                containerSize = 42.dp,
                iconSize = 20.dp,
                cornerRadius = 12.dp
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
                            text = "Requires Root",
                            accent = ObsidianPalette.CatRoot
                        )
                    } else if (tool.tier == ToolTier.PRO) {
                        ProToolBadgePill(
                            text = "Pro · Shizuku",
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
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.28f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = accent,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * Plain-English beginner tip for technical tools (Shizuku, Firewall, DNS, Debloater, Automation).
 */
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
            shape = RoundedCornerShape(12.dp),
            color = accent.copy(alpha = 0.11f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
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
                        .size(34.dp)
                        .testTag("beginner_guide_dismiss_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss tip",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
