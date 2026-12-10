package com.example.core.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DisplaySettings
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Shortcut
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.feature.tools.ToolCategory

/**
 * Paired idle (outlined) and selected (filled rounded) Material Symbols Rounded definitions.
 */
@Immutable
data class SymbolStatePair(
    val idle: ImageVector,
    val selected: ImageVector
)

/**
 * Unified Material Symbols Rounded icon set for A2Z DroidHub v2.1.
 * All UI screens reference icons through here rather than mixing Icons.Default / Icons.Filled.
 */
object AppSymbols {
    val ArrowBack: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack
    val ChevronRight: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight
    val Sort: ImageVector = Icons.AutoMirrored.Rounded.Sort
    val Search: ImageVector = Icons.Rounded.Search
    val Close: ImageVector = Icons.Rounded.Close
    val Add: ImageVector = Icons.Rounded.Add
    val MoreVert: ImageVector = Icons.Rounded.MoreVert
    val Refresh: ImageVector = Icons.Rounded.Refresh
    val ExpandMore: ImageVector = Icons.Rounded.ExpandMore
    val ExpandLess: ImageVector = Icons.Rounded.ExpandLess
    val CheckCircle: ImageVector = Icons.Rounded.CheckCircle
    val ErrorOutline: ImageVector = Icons.Rounded.ErrorOutline
    val ErrorIdle: ImageVector = Icons.Outlined.ErrorOutline
    val ContentCopy: ImageVector = Icons.Rounded.ContentCopy
    val ContentPaste: ImageVector = Icons.Rounded.ContentPaste
    val Share: ImageVector = Icons.Rounded.Share
    val OpenInNew: ImageVector = Icons.Rounded.OpenInNew
    val Image: ImageVector = Icons.Rounded.Image
    val History: ImageVector = Icons.Rounded.History
    val PlayArrow: ImageVector = Icons.Rounded.PlayArrow
    val Pause: ImageVector = Icons.Rounded.Pause

    // Common device / tool rounded symbols
    val Apps: ImageVector = Icons.Rounded.Apps
    val Backup: ImageVector = Icons.Rounded.Download
    val Battery: ImageVector = Icons.Rounded.BatteryChargingFull
    val Build: ImageVector = Icons.Rounded.Build
    val Camera: ImageVector = Icons.Rounded.CameraAlt
    val Cast: ImageVector = Icons.Rounded.PhonelinkSetup
    val Cleaning: ImageVector = Icons.Rounded.CleaningServices
    val Delete: ImageVector = Icons.Rounded.Delete
    val DeleteIdle: ImageVector = Icons.Outlined.Delete
    val DeveloperBoard: ImageVector = Icons.Rounded.DeveloperBoard
    val Devices: ImageVector = Icons.Rounded.Devices
    val DisplaySettings: ImageVector = Icons.Rounded.DisplaySettings
    val Dns: ImageVector = Icons.Rounded.Dns
    val Download: ImageVector = Icons.Rounded.Download
    val Folder: ImageVector = Icons.Rounded.Folder
    val GraphicEq: ImageVector = Icons.Rounded.GraphicEq
    val Health: ImageVector = Icons.Rounded.HealthAndSafety
    val InstallMobile: ImageVector = Icons.Rounded.InstallMobile
    val Lan: ImageVector = Icons.Rounded.Lan
    val Layers: ImageVector = Icons.Rounded.Layers
    val Lock: ImageVector = Icons.Rounded.Lock
    val Memory: ImageVector = Icons.Rounded.Memory
    val NetworkCheck: ImageVector = Icons.Rounded.NetworkCheck
    val Notifications: ImageVector = Icons.Rounded.Notifications
    val NotificationsIdle: ImageVector = Icons.Outlined.Notifications
    val Palette: ImageVector = Icons.Rounded.Palette
    val PhoneAndroid: ImageVector = Icons.Rounded.PhoneAndroid
    val PhonelinkSetup: ImageVector = Icons.Rounded.PhonelinkSetup
    val QrCode2: ImageVector = Icons.Rounded.QrCode2
    val QrCodeScanner: ImageVector = Icons.Rounded.QrCodeScanner
    val Security: ImageVector = Icons.Rounded.Security
    val Sensors: ImageVector = Icons.Rounded.Sensors
    val Settings: ImageVector = Icons.Rounded.Settings
    val Shield: ImageVector = Icons.Rounded.Shield
    val Shortcut: ImageVector = Icons.Rounded.Shortcut
    val Smartphone: ImageVector = Icons.Rounded.Smartphone
    val Speed: ImageVector = Icons.Rounded.Speed
    val Star: ImageVector = Icons.Rounded.Star
    val StarOutline: ImageVector = Icons.Rounded.StarOutline
    val Storage: ImageVector = Icons.Rounded.Storage
    val SwapHoriz: ImageVector = Icons.Rounded.SwapHoriz
    val Thermostat: ImageVector = Icons.Rounded.Thermostat
    val VerifiedUser: ImageVector = Icons.Rounded.VerifiedUser
    val Wifi: ImageVector = Icons.Rounded.Wifi
    val AutoAwesome: ImageVector = Icons.Rounded.AutoAwesome

    // Outlined when idle, filled when selected pairs
    val TabHome = SymbolStatePair(Icons.Outlined.Home, Icons.Rounded.Home)
    val TabStore = SymbolStatePair(Icons.Outlined.Apps, Icons.Rounded.Apps)
    val TabTransfer = SymbolStatePair(Icons.Outlined.SwapHoriz, Icons.Rounded.SwapHoriz)
    val TabTools = SymbolStatePair(Icons.Outlined.Build, Icons.Rounded.Build)
    val TabSettings = SymbolStatePair(Icons.Outlined.Settings, Icons.Rounded.Settings)
    val FavoriteStar = SymbolStatePair(Icons.Outlined.StarOutline, Icons.Rounded.Star)
    val Heart = SymbolStatePair(Icons.Outlined.FavoriteBorder, Icons.Rounded.Favorite)
    val ExpandChevron = SymbolStatePair(Icons.Rounded.ExpandMore, Icons.Rounded.ExpandLess)

    fun categoryPair(category: ToolCategory): SymbolStatePair = when (category) {
        ToolCategory.TRANSFER_SHARE -> SymbolStatePair(Icons.Outlined.SwapHoriz, Icons.Rounded.SwapHoriz)
        ToolCategory.APPS_PACKAGES -> SymbolStatePair(Icons.Outlined.Apps, Icons.Rounded.Apps)
        ToolCategory.NETWORK_PRIVACY -> SymbolStatePair(Icons.Outlined.Shield, Icons.Rounded.Shield)
        ToolCategory.DEVICE_HEALTH -> SymbolStatePair(Icons.Outlined.Devices, Icons.Rounded.Devices)
        ToolCategory.BATTERY_POWER -> SymbolStatePair(Icons.Outlined.BatteryChargingFull, Icons.Rounded.BatteryChargingFull)
        ToolCategory.STORAGE_CLEANER -> SymbolStatePair(Icons.Outlined.CleaningServices, Icons.Rounded.CleaningServices)
        ToolCategory.MEDIA_DOWNLOADER -> SymbolStatePair(Icons.Outlined.Download, Icons.Rounded.Download)
        ToolCategory.AUTOMATION_GAMING -> SymbolStatePair(Icons.Outlined.AutoAwesome, Icons.Rounded.AutoAwesome)
        ToolCategory.PRO_SHIZUKU -> SymbolStatePair(Icons.Outlined.Security, Icons.Rounded.Security)
        ToolCategory.ROOT_SUPERUSER -> SymbolStatePair(Icons.Outlined.Shield, Icons.Rounded.Shield)
        ToolCategory.CUSTOMIZE -> SymbolStatePair(Icons.Outlined.Palette, Icons.Rounded.Palette)
        ToolCategory.UTILITIES -> SymbolStatePair(Icons.Outlined.Build, Icons.Rounded.Build)
    }
}

/**
 * Renders an outlined symbol when idle and a filled rounded symbol when selected,
 * with a crisp sub-250ms crossfade + scale transition.
 */
@Composable
fun AnimatedSymbolIcon(
    pair: SymbolStatePair,
    selected: Boolean,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = DesignTokens.StandardIconSize
) {
    AnimatedContent(
        targetState = selected,
        transitionSpec = {
            (fadeIn(tween(170)) + scaleIn(initialScale = 0.84f, animationSpec = tween(190)))
                .togetherWith(fadeOut(tween(130)) + scaleOut(targetScale = 0.90f, animationSpec = tween(130)))
        },
        label = "symbol_state_anim",
        modifier = modifier
    ) { isSelected ->
        Icon(
            imageVector = if (isSelected) pair.selected else pair.idle,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size)
        )
    }
}

/**
 * Standard tonal rounded icon tile:
 * - Use iconSize = 24.dp inside list rows (tileSize = 44.dp)
 * - Use iconSize = 32.dp inside Home/Category boxes (tileSize = 54.dp)
 */
@Composable
fun TonalIconTile(
    idleIcon: ImageVector,
    modifier: Modifier = Modifier,
    selectedIcon: ImageVector = idleIcon,
    selected: Boolean = false,
    contentDescription: String? = null,
    tileSize: Dp = DesignTokens.ListIconTileSize,
    iconSize: Dp = DesignTokens.StandardIconSize,
    cornerRadius: Dp = DesignTokens.IconContainerRadius,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
    selectedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    selectedIconTint: Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    val bg by animateColorAsState(
        targetValue = if (selected) selectedContainerColor else containerColor,
        animationSpec = tween(190),
        label = "tile_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) selectedIconTint else iconTint,
        animationSpec = tween(190),
        label = "tile_fg"
    )
    Box(
        modifier = modifier
            .size(tileSize)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        AnimatedSymbolIcon(
            pair = SymbolStatePair(idle = idleIcon, selected = selectedIcon),
            selected = selected,
            contentDescription = contentDescription,
            tint = fg,
            size = iconSize
        )
    }
}

@Immutable
data class CategoryTonalScheme(
    val cardContainer: Color,
    val tileContainer: Color,
    val iconTint: Color
)

/**
 * Generates 11 distinct tonal card + tile colors derived solely from the active theme palette
 * (Light, Dark, AMOLED, Dynamic Color) with balanced contrast and zero hardcoded off-theme colors.
 */
@Composable
fun categoryTonalScheme(category: ToolCategory): CategoryTonalScheme {
    val cs = MaterialTheme.colorScheme
    val base = cs.surfaceContainerLow
    val (accentContainer, accentTint, mixFraction) = when (category) {
        ToolCategory.TRANSFER_SHARE -> Triple(cs.primaryContainer, cs.primary, 0.24f)
        ToolCategory.APPS_PACKAGES -> Triple(cs.tertiaryContainer, cs.tertiary, 0.28f)
        ToolCategory.NETWORK_PRIVACY -> Triple(cs.secondaryContainer, cs.secondary, 0.28f)
        ToolCategory.DEVICE_HEALTH -> Triple(
            lerp(cs.primaryContainer, cs.secondaryContainer, 0.38f),
            lerp(cs.primary, cs.secondary, 0.35f),
            0.26f
        )
        ToolCategory.BATTERY_POWER -> Triple(
            lerp(cs.tertiaryContainer, cs.primaryContainer, 0.35f),
            lerp(cs.tertiary, cs.primary, 0.35f),
            0.25f
        )
        ToolCategory.STORAGE_CLEANER -> Triple(
            lerp(cs.secondaryContainer, cs.tertiaryContainer, 0.45f),
            lerp(cs.secondary, cs.tertiary, 0.45f),
            0.24f
        )
        ToolCategory.MEDIA_DOWNLOADER -> Triple(
            lerp(cs.primaryContainer, cs.tertiaryContainer, 0.6f),
            lerp(cs.primary, cs.tertiary, 0.6f),
            0.26f
        )
        ToolCategory.AUTOMATION_GAMING -> Triple(
            lerp(cs.tertiaryContainer, cs.secondaryContainer, 0.3f),
            cs.tertiary,
            0.25f
        )
        ToolCategory.PRO_SHIZUKU -> Triple(
            lerp(cs.errorContainer, cs.tertiaryContainer, 0.55f),
            lerp(cs.error, cs.tertiary, 0.55f),
            0.20f
        )
        ToolCategory.ROOT_SUPERUSER -> Triple(
            cs.errorContainer,
            cs.error,
            0.24f
        )
        ToolCategory.CUSTOMIZE -> Triple(
            lerp(cs.primaryContainer, cs.tertiaryContainer, 0.42f),
            cs.primary,
            0.27f
        )
        ToolCategory.UTILITIES -> Triple(
            lerp(cs.secondaryContainer, cs.primaryContainer, 0.28f),
            cs.secondary,
            0.24f
        )
    }
    return CategoryTonalScheme(
        cardContainer = lerp(base, accentContainer, mixFraction),
        tileContainer = lerp(cs.surfaceContainerHigh, accentContainer, 0.68f),
        iconTint = accentTint
    )
}
