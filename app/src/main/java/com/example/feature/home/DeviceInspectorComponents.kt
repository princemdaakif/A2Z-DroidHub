package com.example.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.feature.dashboard.ObsidianPalette
import com.example.feature.dashboard.ProCategoryIconBadge
import com.example.ui.theme.LocalDroidHubColors
import java.util.Locale
import kotlin.math.roundToInt

private val AccentGreen = Color(0xFF4ADE80)

@Composable
fun deviceCategoryAccent(cat: DeviceInfoCategory): Color = when (cat) {
    DeviceInfoCategory.OVERVIEW -> ObsidianPalette.CatApps         // Indigo #818CF8
    DeviceInfoCategory.BATTERY -> ObsidianPalette.CatBattery       // Emerald #34D399
    DeviceInfoCategory.PROCESSOR -> ObsidianPalette.CatGaming      // Orange #FB923C
    DeviceInfoCategory.GPU_GRAPHICS -> ObsidianPalette.CatPro      // Violet #A78BFA
    DeviceInfoCategory.DISPLAY -> ObsidianPalette.CatTransfer      // Cyan #38BDF8
    DeviceInfoCategory.MEMORY_STORAGE -> ObsidianPalette.CatStorage // Amber #FBBF24
    DeviceInfoCategory.CAMERA -> ObsidianPalette.CatMedia          // Rose #FB7185
    DeviceInfoCategory.NETWORK -> ObsidianPalette.CatNetwork       // Blue #60A5FA
    DeviceInfoCategory.SENSORS -> ObsidianPalette.CatDevice        // Teal #2DD4BF
    DeviceInfoCategory.AUDIO_HAPTICS -> ObsidianPalette.CatCustomize // Pink #F472B6
    DeviceInfoCategory.SECURITY -> AccentGreen                     // Green #4ADE80
    DeviceInfoCategory.SYSTEM_FEATURES -> ObsidianPalette.CatUtilities // Slate #94A3B8
}

fun deviceCategoryIcon(cat: DeviceInfoCategory): ImageVector = when (cat) {
    DeviceInfoCategory.OVERVIEW -> Icons.Rounded.PhoneAndroid
    DeviceInfoCategory.BATTERY -> Icons.Rounded.BatteryChargingFull
    DeviceInfoCategory.PROCESSOR -> Icons.Rounded.Memory
    DeviceInfoCategory.GPU_GRAPHICS -> Icons.Rounded.DeveloperBoard
    DeviceInfoCategory.DISPLAY -> Icons.Rounded.Smartphone
    DeviceInfoCategory.MEMORY_STORAGE -> Icons.Rounded.Storage
    DeviceInfoCategory.CAMERA -> Icons.Rounded.CameraAlt
    DeviceInfoCategory.NETWORK -> Icons.Rounded.Wifi
    DeviceInfoCategory.SENSORS -> Icons.Rounded.Sensors
    DeviceInfoCategory.AUDIO_HAPTICS -> Icons.Rounded.GraphicEq
    DeviceInfoCategory.SECURITY -> Icons.Rounded.Security
    DeviceInfoCategory.SYSTEM_FEATURES -> Icons.Rounded.SettingsSuggest
}

fun deviceCategoryShortTitle(cat: DeviceInfoCategory): String = when (cat) {
    DeviceInfoCategory.OVERVIEW -> "Overview"
    DeviceInfoCategory.BATTERY -> "Battery"
    DeviceInfoCategory.PROCESSOR -> "Processor"
    DeviceInfoCategory.GPU_GRAPHICS -> "Graphics"
    DeviceInfoCategory.DISPLAY -> "Display"
    DeviceInfoCategory.MEMORY_STORAGE -> "Memory"
    DeviceInfoCategory.CAMERA -> "Camera"
    DeviceInfoCategory.NETWORK -> "Network"
    DeviceInfoCategory.SENSORS -> "Sensors"
    DeviceInfoCategory.AUDIO_HAPTICS -> "Audio"
    DeviceInfoCategory.SECURITY -> "Security"
    DeviceInfoCategory.SYSTEM_FEATURES -> "System"
}

private val MyDeviceDetailsOrder = listOf(
    DeviceInfoCategory.BATTERY,
    DeviceInfoCategory.PROCESSOR,
    DeviceInfoCategory.MEMORY_STORAGE,
    DeviceInfoCategory.DISPLAY,
    DeviceInfoCategory.CAMERA,
    DeviceInfoCategory.NETWORK,
    DeviceInfoCategory.SENSORS,
    DeviceInfoCategory.SECURITY,
    DeviceInfoCategory.GPU_GRAPHICS,
    DeviceInfoCategory.SYSTEM_FEATURES,
    DeviceInfoCategory.AUDIO_HAPTICS,
    DeviceInfoCategory.OVERVIEW
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MyDeviceCompactHeader(
    isLiveActive: Boolean,
    onExportClick: () -> Unit,
    onAccuracyCheckClick: () -> Unit,
    onSettingsClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val isDark = LocalDroidHubColors.current.isDark
    val liveGreen = if (isDark) Color(0xFF34D399) else Color(0xFF047857)
    val liveBg = if (isDark) Color(0xFF14332C) else Color(0xFFDCFCE7)
    val pulseAlpha = if (isLiveActive) {
        val transition = rememberInfiniteTransition(label = "live_dot_pulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "live_alpha"
        ).value
    } else 0.45f

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianPalette.Background)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 6.dp)
    ) {
        val fontScale = LocalDensity.current.fontScale
        val compactWrap = maxWidth < 360.dp || fontScale >= 1.3f

        if (compactWrap) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Text(
                        text = "My device",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            letterSpacing = (-0.4).sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    LiveStatusPill(
                        isLiveActive = isLiveActive,
                        liveGreen = liveGreen,
                        liveBg = liveBg,
                        pulseAlpha = pulseAlpha
                    )
                }
                HeaderActionIcons(
                    onExportClick = onExportClick,
                    onAccuracyCheckClick = onAccuracyCheckClick,
                    onSettingsClick = onSettingsClick
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "My device",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        letterSpacing = (-0.4).sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    HeaderActionIcons(
                        onExportClick = onExportClick,
                        onAccuracyCheckClick = onAccuracyCheckClick,
                        onSettingsClick = onSettingsClick
                    )
                    Spacer(Modifier.width(2.dp))
                    LiveStatusPill(
                        isLiveActive = isLiveActive,
                        liveGreen = liveGreen,
                        liveBg = liveBg,
                        pulseAlpha = pulseAlpha
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveStatusPill(
    isLiveActive: Boolean,
    liveGreen: Color,
    liveBg: Color,
    pulseAlpha: Float
) {
    Surface(
        shape = CircleShape,
        color = liveBg,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.testTag("my_device_live_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(pulseAlpha)
                    .clip(CircleShape)
                    .background(liveGreen)
            )
            Text(
                text = if (isLiveActive) "Live" else "Paused",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                ),
                color = liveGreen,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun HeaderActionIcons(
    onExportClick: () -> Unit,
    onAccuracyCheckClick: () -> Unit,
    onSettingsClick: (() -> Unit)?
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onExportClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("my_device_export_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.IosShare,
                contentDescription = "Export or share device report",
                tint = ObsidianPalette.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(
            onClick = onAccuracyCheckClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("home_open_accuracy_check_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.Verified,
                contentDescription = "Run specs accuracy check",
                tint = ObsidianPalette.CatBattery,
                modifier = Modifier.size(20.dp)
            )
        }
        if (onSettingsClick != null) {
            IconButton(
                onClick = onSettingsClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("my_device_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = ObsidianPalette.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun FlagshipDeviceHeroCard(
    snapshot: DeviceDashboardSnapshot,
    modifier: Modifier = Modifier
) {
    val dev = snapshot.device
    val ram = snapshot.ram
    val storage = snapshot.storage
    val cpu = snapshot.cpu
    val isDark = LocalDroidHubColors.current.isDark

    val marketingTitle = dev.marketingName.ifBlank { "${dev.brand} ${dev.model}".trim() }.ifBlank { "Android device" }
    val subtitleParts = buildList {
        if (dev.androidVersion.isNotBlank()) add(dev.androidVersion)
        if (cpu.socName.isNotBlank()) add(cpu.socName)
    }
    val heroSubtitle = subtitleParts.joinToString(" • ")

    val storageUsedPct = (storage.internalUsedFraction * 100f).roundToInt().coerceIn(0, 100)
    val ramUsedPct = (ram.usedFraction * 100f).roundToInt().coerceIn(0, 100)
    val cpuTempC = cpu.cpuTempC
    val cpuTempValue = cpuTempC?.let { "${it.roundToInt()}°C" } ?: "N/A"
    val cpuTempFraction = cpuTempC?.let { ((it - 20f) / 70f).coerceIn(0.08f, 1f) } ?: 0f

    val gradientBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFF2855B8), Color(0xFF3A2978))
        } else {
            listOf(Color(0xFF254EDB), Color(0xFF432C8F))
        }
    )

    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(gradientBrush)
            .testTag("flagship_device_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = marketingTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        letterSpacing = (-0.2).sp
                    ),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (heroSubtitle.isNotBlank()) {
                    Text(
                        text = heroSubtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.5.sp,
                            lineHeight = 18.sp
                        ),
                        color = Color.White.copy(alpha = 0.84f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Exactly 3 circular ring meters: Storage used, RAM used, CPU temp (no battery %).
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val ringSize = ((maxWidth - 28.dp) / 3f).coerceIn(60.dp, 92.dp)
                val strokeWidth = if (ringSize < 70.dp) 5.5.dp else 6.5.dp
                val valueFontSize = when {
                    ringSize < 68.dp || fontScale >= 1.35f -> 14.sp
                    ringSize >= 84.dp -> 18.sp
                    else -> 16.sp
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Top
                ) {
                    HeroCircularMeter(
                        progress = storage.internalUsedFraction.coerceIn(0f, 1f),
                        valueText = "$storageUsedPct%",
                        label = "Storage used",
                        ringSize = ringSize,
                        strokeWidth = strokeWidth,
                        valueFontSp = valueFontSize.value,
                        testTag = "hero_meter_storage",
                        modifier = Modifier.weight(1f)
                    )
                    HeroCircularMeter(
                        progress = ram.usedFraction.coerceIn(0f, 1f),
                        valueText = "$ramUsedPct%",
                        label = "RAM used",
                        ringSize = ringSize,
                        strokeWidth = strokeWidth,
                        valueFontSp = valueFontSize.value,
                        testTag = "hero_meter_ram",
                        modifier = Modifier.weight(1f)
                    )
                    HeroCircularMeter(
                        progress = cpuTempFraction,
                        valueText = cpuTempValue,
                        label = "CPU temp",
                        ringSize = ringSize,
                        strokeWidth = strokeWidth,
                        valueFontSp = valueFontSize.value,
                        testTag = "hero_meter_cpu_temp",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroCircularMeter(
    progress: Float,
    valueText: String,
    label: String,
    ringSize: Dp,
    strokeWidth: Dp,
    valueFontSp: Float,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "ring_$testTag"
    )
    Column(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "$label: $valueText"
            }
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier.size(ringSize),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = Color.White.copy(alpha = 0.24f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                if (animatedProgress > 0f) {
                    drawArc(
                        color = Color.White,
                        startAngle = -90f,
                        sweepAngle = (animatedProgress * 360f).coerceIn(0f, 360f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = valueFontSp.sp,
                    fontFeatureSettings = "tnum"
                ),
                color = Color.White,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = strokeWidth + 3.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium
            ),
            color = Color.White.copy(alpha = 0.86f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ObsidianPillSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .testTag("device_info_search_input"),
        shape = CircleShape,
        color = ObsidianPalette.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Search phone details",
                tint = if (query.isNotBlank()) ObsidianPalette.NavSelected else ObsidianPalette.TextSecondary,
                modifier = Modifier.size(19.dp)
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search phone details",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp),
                        color = ObsidianPalette.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = ObsidianPalette.TextPrimary,
                        fontSize = 14.5.sp
                    ),
                    cursorBrush = SolidColor(ObsidianPalette.NavSelected),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = ObsidianPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun QuickMonitorsStrip(
    chargeGuardEnabled: Boolean,
    chargeGuardTargetPct: Int,
    liveMonitorEnabled: Boolean,
    onOpenChargeGuard: () -> Unit,
    onToggleChargeGuard: (Boolean) -> Unit,
    onToggleLiveMonitor: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val stackVertically = maxWidth < 290.dp || fontScale >= 1.7f

        if (stackVertically) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                QuickMonitorChip(
                    title = "Charge Guard",
                    checked = chargeGuardEnabled,
                    accent = ObsidianPalette.CatBattery,
                    onChipClick = onOpenChargeGuard,
                    onCheckedChange = onToggleChargeGuard,
                    switchTestTag = "home_charge_guard_switch",
                    contentDesc = if (chargeGuardEnabled) "Charge Guard on, limit $chargeGuardTargetPct percent" else "Charge Guard off",
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_charge_guard_card")
                )
                QuickMonitorChip(
                    title = "Live Status",
                    checked = liveMonitorEnabled,
                    accent = ObsidianPalette.NavSelected,
                    onChipClick = { onToggleLiveMonitor(!liveMonitorEnabled) },
                    onCheckedChange = onToggleLiveMonitor,
                    switchTestTag = "home_live_monitor_switch",
                    contentDesc = if (liveMonitorEnabled) "Live Status notification on" else "Live Status notification off",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                QuickMonitorChip(
                    title = "Charge Guard",
                    checked = chargeGuardEnabled,
                    accent = ObsidianPalette.CatBattery,
                    onChipClick = onOpenChargeGuard,
                    onCheckedChange = onToggleChargeGuard,
                    switchTestTag = "home_charge_guard_switch",
                    contentDesc = if (chargeGuardEnabled) "Charge Guard on, limit $chargeGuardTargetPct percent" else "Charge Guard off",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .testTag("home_charge_guard_card")
                )
                QuickMonitorChip(
                    title = "Live Status",
                    checked = liveMonitorEnabled,
                    accent = ObsidianPalette.NavSelected,
                    onChipClick = { onToggleLiveMonitor(!liveMonitorEnabled) },
                    onCheckedChange = onToggleLiveMonitor,
                    switchTestTag = "home_live_monitor_switch",
                    contentDesc = if (liveMonitorEnabled) "Live Status notification on" else "Live Status notification off",
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun QuickMonitorChip(
    title: String,
    checked: Boolean,
    accent: Color,
    onChipClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
    contentDesc: String,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .clickable(onClick = onChipClick)
            .semantics { contentDescription = contentDesc },
        shape = shape,
        color = ObsidianPalette.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    lineHeight = 17.sp
                ),
                color = ObsidianPalette.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
            )
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = accent,
                    uncheckedThumbColor = ObsidianPalette.TextSecondary,
                    uncheckedTrackColor = ObsidianPalette.SubCard,
                    uncheckedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag(switchTestTag)
            )
        }
    }
}

@Composable
fun DeviceCategoryGridTwoColumn(
    reports: List<DeviceInfoCategoryReport>,
    onSelectCategory: (DeviceInfoCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val ordered = reports.sortedBy { report ->
        val idx = MyDeviceDetailsOrder.indexOf(report.category)
        if (idx >= 0) idx else Int.MAX_VALUE
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val columns = when {
            maxWidth >= 840.dp && fontScale < 1.3f -> 4
            maxWidth >= 600.dp && fontScale < 1.4f -> 3
            maxWidth < 290.dp && fontScale >= 1.5f -> 1
            else -> 2
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ordered.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { report ->
                        DeviceCategoryGridCard(
                            report = report,
                            onClick = { onSelectCategory(report.category) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCategoryGridCard(
    report: DeviceInfoCategoryReport,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = deviceCategoryAccent(report.category)
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .heightIn(min = 74.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag("device_cat_${report.category.id}"),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = null,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            ProCategoryIconBadge(
                icon = deviceCategoryIcon(report.category),
                accent = accent,
                containerSize = 42.dp,
                iconSize = 20.dp,
                cornerRadius = 14.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = deviceCategoryShortTitle(report.category),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        lineHeight = 18.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = report.gridSummary,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        lineHeight = 15.5.sp
                    ),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun DeviceCategoryDetailContent(
    report: DeviceInfoCategoryReport,
    snapshot: DeviceDashboardSnapshot,
    ramHistory: List<Float>,
    liveSensor: LiveSensorReading?,
    userSettings: com.example.data.local.UserSettings,
    tracking: BatteryTrackingSummary,
    onBack: () -> Unit,
    onCopyRow: (String, String) -> Unit,
    onShowTooltip: (String, String) -> Unit,
    onTapSensor: (Int, String) -> Unit,
    onStopSensor: () -> Unit,
    onOpenBatteryHistory: () -> Unit,
    onSetLevelAlert: (Boolean) -> Unit,
    onSetFullAlert: (Boolean) -> Unit,
    onSetTempAlert: (Boolean) -> Unit,
    rootEnv: com.example.feature.root.RootEnvironmentInfo? = null,
    isCheckingRoot: Boolean = false,
    onRequestRecheckRoot: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = deviceCategoryAccent(report.category)
    val detailListState = rememberSaveable(report.category.id, saver = LazyListState.Saver) {
        LazyListState()
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianPalette.Background)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
    ) {
        // Detail Header with back button, icon badge, full title & item count pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("device_detail_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to device categories",
                    tint = ObsidianPalette.TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            ProCategoryIconBadge(
                icon = deviceCategoryIcon(report.category),
                accent = accent,
                containerSize = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 12.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = report.category.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = report.summary,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = ObsidianPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = CircleShape,
                color = ObsidianPalette.Surface,
                border = null
            ) {
                Text(
                    text = "${report.rows.size} items",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    maxLines = 1
                )
            }
        }

        LazyColumn(
            state = detailListState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("device_detail_list_${report.category.id}"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.Top
        ) {
            if (report.category == DeviceInfoCategory.PROCESSOR) {
                item(key = "detail_cpu_bars") {
                    Box(modifier = Modifier.padding(bottom = 12.dp)) {
                        LiveCpuCoreBarsCard(cpu = snapshot.cpu, accent = accent)
                    }
                }
            }
            if (report.category == DeviceInfoCategory.MEMORY_STORAGE) {
                item(key = "detail_mem_bars") {
                    Box(modifier = Modifier.padding(bottom = 12.dp)) {
                        LiveMemoryAndStorageBars(snapshot = snapshot, ramHistory = ramHistory, accent = accent)
                    }
                }
            }
            if (report.category == DeviceInfoCategory.SECURITY && onRequestRecheckRoot != null) {
                item(key = "detail_sec_root") {
                    Box(modifier = Modifier.padding(bottom = 12.dp)) {
                        SecurityRootCheckCard(
                            rootEnv = rootEnv,
                            isChecking = isCheckingRoot,
                            onRequestRecheck = onRequestRecheckRoot
                        )
                    }
                }
            }

            if (report.rows.isEmpty()) {
                item(key = "detail_loading_rows") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = ObsidianPalette.Surface,
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Loading specifications…",
                            style = MaterialTheme.typography.bodySmall,
                            color = ObsidianPalette.TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = report.rows,
                    key = { idx, row -> "${report.category.id}_${row.label}_$idx" }
                ) { idx, row ->
                    val isFirst = idx == 0
                    val isLast = idx == report.rows.lastIndex
                    val rowShape = RoundedCornerShape(
                        topStart = if (isFirst) 18.dp else 0.dp,
                        topEnd = if (isFirst) 18.dp else 0.dp,
                        bottomStart = if (isLast) 18.dp else 0.dp,
                        bottomEnd = if (isLast) 18.dp else 0.dp
                    )
                    val isSensorRow = report.category == DeviceInfoCategory.SENSORS && row.sensorType != null
                    val isActiveSensor = isSensorRow &&
                        liveSensor != null &&
                        liveSensor.sensorType == row.sensorType &&
                        liveSensor.sensorName == (row.sensorName ?: row.label)

                    Surface(
                        shape = rowShape,
                        color = ObsidianPalette.Surface,
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = if (isFirst) 6.dp else 0.dp,
                                    bottom = if (isLast) 6.dp else 0.dp
                                )
                        ) {
                            SpecKeyValueRow(
                                row = row,
                                highlightQuery = "",
                                accent = accent,
                                isSensorRow = isSensorRow,
                                isSensorExpanded = isActiveSensor,
                                onRowTap = {
                                    if (isSensorRow && row.sensorType != null) {
                                        onTapSensor(row.sensorType, row.sensorName ?: row.label)
                                    } else {
                                        onCopyRow(row.label, row.value)
                                    }
                                },
                                onTooltipTap = row.tooltip?.let { tip ->
                                    { onShowTooltip(row.label, tip) }
                                }
                            )

                            if (isActiveSensor && liveSensor != null) {
                                LiveSensorSparklineBox(
                                    reading = liveSensor,
                                    accent = accent,
                                    onStop = onStopSensor,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                                )
                            }

                            if (!isLast) {
                                HorizontalDivider(
                                    thickness = 0.6.dp,
                                    color = ObsidianPalette.InsetDivider
                                )
                            }
                        }
                    }
                }
            }

            if (report.category == DeviceInfoCategory.BATTERY) {
                item(key = "detail_battery_footer") {
                    Box(modifier = Modifier.padding(top = 12.dp)) {
                        BatteryQuickFooterCard(
                            userSettings = userSettings,
                            tracking = tracking,
                            accent = accent,
                            onSetLevelAlert = onSetLevelAlert,
                            onSetFullAlert = onSetFullAlert,
                            onSetTempAlert = onSetTempAlert,
                            onOpenHistory = onOpenBatteryHistory
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExpandableSpecCategoryCard(
    report: DeviceInfoCategoryReport,
    expanded: Boolean,
    snapshot: DeviceDashboardSnapshot,
    ramHistory: List<Float>,
    liveSensor: LiveSensorReading?,
    userSettings: com.example.data.local.UserSettings,
    tracking: BatteryTrackingSummary,
    onToggleExpand: () -> Unit,
    onCopyRow: (String, String) -> Unit,
    onShowTooltip: (String, String) -> Unit,
    onTapSensor: (Int, String) -> Unit,
    onStopSensor: () -> Unit,
    onOpenBatteryHistory: () -> Unit,
    onSetLevelAlert: (Boolean) -> Unit,
    onSetFullAlert: (Boolean) -> Unit,
    onSetTempAlert: (Boolean) -> Unit,
    rootEnv: com.example.feature.root.RootEnvironmentInfo? = null,
    isCheckingRoot: Boolean = false,
    onRequestRecheckRoot: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val accent = deviceCategoryAccent(report.category)
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(160),
        label = "chevron_rot"
    )
    val shape = RoundedCornerShape(18.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("device_cat_${report.category.id}"),
        shape = shape,
        color = ObsidianPalette.Surface,
        border = null
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ProCategoryIconBadge(
                    icon = deviceCategoryIcon(report.category),
                    accent = accent,
                    containerSize = 40.dp,
                    iconSize = 19.dp,
                    cornerRadius = 11.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = report.category.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.5.sp
                        ),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = report.summary,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = ObsidianPalette.SubCard,
                    border = BorderStroke(1.dp, ObsidianPalette.Border)
                ) {
                    Text(
                        text = "${report.rows.size}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = if (expanded) accent else ObsidianPalette.TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse ${report.category.title}" else "Expand ${report.category.title}",
                    tint = if (expanded) accent else ObsidianPalette.TextMuted,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronAngle)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = ObsidianPalette.Border)

                    // Category-specific live visualizations
                    if (report.category == DeviceInfoCategory.PROCESSOR) {
                        LiveCpuCoreBarsCard(cpu = snapshot.cpu, accent = accent)
                    }
                    if (report.category == DeviceInfoCategory.MEMORY_STORAGE) {
                        LiveMemoryAndStorageBars(snapshot = snapshot, ramHistory = ramHistory, accent = accent)
                    }
                    if (report.category == DeviceInfoCategory.SECURITY && onRequestRecheckRoot != null) {
                        SecurityRootCheckCard(
                            rootEnv = rootEnv,
                            isChecking = isCheckingRoot,
                            onRequestRecheck = onRequestRecheckRoot
                        )
                    }

                    // Spec rows
                    Column(modifier = Modifier.fillMaxWidth()) {
                        report.rows.forEachIndexed { idx, row ->
                            val isSensorRow = report.category == DeviceInfoCategory.SENSORS && row.sensorType != null
                            val isActiveSensor = isSensorRow &&
                                liveSensor != null &&
                                liveSensor.sensorType == row.sensorType &&
                                liveSensor.sensorName == (row.sensorName ?: row.label)

                            SpecKeyValueRow(
                                row = row,
                                highlightQuery = "",
                                accent = accent,
                                isSensorRow = isSensorRow,
                                isSensorExpanded = isActiveSensor,
                                onRowTap = {
                                    if (isSensorRow && row.sensorType != null) {
                                        onTapSensor(row.sensorType, row.sensorName ?: row.label)
                                    } else {
                                        onCopyRow(row.label, row.value)
                                    }
                                },
                                onTooltipTap = row.tooltip?.let { tip ->
                                    { onShowTooltip(row.label, tip) }
                                }
                            )

                            if (isActiveSensor && liveSensor != null) {
                                LiveSensorSparklineBox(
                                    reading = liveSensor,
                                    accent = accent,
                                    onStop = onStopSensor,
                                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                                )
                            }

                            if (idx < report.rows.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.75.dp,
                                    color = ObsidianPalette.Border.copy(alpha = 0.65f)
                                )
                            }
                        }
                    }

                    // Battery Alerts & History inside Battery section
                    if (report.category == DeviceInfoCategory.BATTERY) {
                        BatteryQuickFooterCard(
                            userSettings = userSettings,
                            tracking = tracking,
                            accent = accent,
                            onSetLevelAlert = onSetLevelAlert,
                            onSetFullAlert = onSetFullAlert,
                            onSetTempAlert = onSetTempAlert,
                            onOpenHistory = onOpenBatteryHistory
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityRootCheckCard(
    rootEnv: com.example.feature.root.RootEnvironmentInfo?,
    isChecking: Boolean,
    onRequestRecheck: () -> Unit
) {
    val state = rootEnv?.accessState ?: com.example.feature.root.RootAccessState.NOT_ROOTED
    val badgeAccent = when (state) {
        com.example.feature.root.RootAccessState.ROOT_GRANTED -> Color(0xFF34D399)
        com.example.feature.root.RootAccessState.ROOT_DETECTED_NEEDS_GRANT -> Color(0xFFFBBF24)
        com.example.feature.root.RootAccessState.NOT_ROOTED -> ObsidianPalette.TextSecondary
    }
    val statusTitle = when (state) {
        com.example.feature.root.RootAccessState.ROOT_GRANTED ->
            "${rootEnv?.managerName ?: "Root"} Granted"
        com.example.feature.root.RootAccessState.ROOT_DETECTED_NEEDS_GRANT ->
            "Root Manager Detected — Grant Required"
        com.example.feature.root.RootAccessState.NOT_ROOTED ->
            "No Root Granted"
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = "Root status",
                        tint = badgeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = statusTitle,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ObsidianPalette.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (rootEnv?.managerVersion?.isNotBlank() == true) {
                    Surface(
                        shape = CircleShape,
                        color = badgeAccent.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = rootEnv.managerVersion,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = badgeAccent,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = rootEnv?.diagnosticNote
                    ?: "Tap below to request root permission or re-scan Magisk, KernelSU, or APatch.",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = ObsidianPalette.TextSecondary
            )
            FilledTonalButton(
                onClick = onRequestRecheck,
                enabled = !isChecking,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = badgeAccent.copy(alpha = 0.16f),
                    contentColor = badgeAccent
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("security_recheck_root_btn")
            ) {
                Text(
                    text = if (isChecking) "Checking Root..." else "Request / Re-check Root Access",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
fun SpecKeyValueRow(
    row: DeviceInfoRow,
    highlightQuery: String,
    accent: Color,
    categoryTag: String? = null,
    isSensorRow: Boolean = false,
    isSensorExpanded: Boolean = false,
    onRowTap: () -> Unit,
    onTooltipTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isLongValue = row.value.length > 34
    val isUnavailable = row.value.equals("Not exposed by OEM", ignoreCase = true)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onRowTap)
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (isLongValue || isSensorRow) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = highlightedAnnotatedText(row.label, highlightQuery, accent),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (onTooltipTap != null) {
                        TooltipQuestionButton(accent = accent, onClick = onTooltipTap)
                    }
                }
                if (categoryTag != null) {
                    CategoryMiniTag(categoryTag, accent)
                } else if (isSensorRow) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSensorExpanded) accent.copy(alpha = 0.2f) else ObsidianPalette.SubCard,
                        border = BorderStroke(1.dp, if (isSensorExpanded) accent.copy(alpha = 0.5f) else ObsidianPalette.Border)
                    ) {
                        Text(
                            text = if (isSensorExpanded) "Live" else "Tap",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (isSensorExpanded) accent else ObsidianPalette.TextMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            Text(
                text = highlightedAnnotatedText(row.value, highlightQuery, accent),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                ),
                color = if (isUnavailable) ObsidianPalette.TextMuted else ObsidianPalette.TextPrimary
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = highlightedAnnotatedText(row.label, highlightQuery, accent),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp
                        ),
                        color = ObsidianPalette.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (onTooltipTap != null) {
                        TooltipQuestionButton(accent = accent, onClick = onTooltipTap)
                    }
                    if (categoryTag != null) {
                        CategoryMiniTag(categoryTag, accent)
                    }
                }
                Text(
                    text = highlightedAnnotatedText(row.value, highlightQuery, accent),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = if (isUnavailable) ObsidianPalette.TextMuted else ObsidianPalette.TextPrimary,
                    textAlign = TextAlign.End,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TooltipQuestionButton(
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(accent.copy(alpha = 0.14f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
            contentDescription = "Explain specification",
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
    }
}

@Composable
private fun CategoryMiniTag(label: String, accent: Color) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.14f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun LiveCpuCoreBarsCard(
    cpu: CpuGpuStats,
    accent: Color
) {
    val freqs = cpu.coreFrequenciesMhz
    val maxFreqs = cpu.coreMaxFrequenciesMhz
    val fallbackMax = (maxFreqs.maxOrNull() ?: freqs.maxOrNull() ?: 2400).coerceAtLeast(1000)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Per-Core Clocks",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = cpu.thermalStatusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
            }
            if (freqs.all { it <= 0 }) {
                Text(
                    text = "Real-time cpufreq nodes are restricted by SELinux on this firmware.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = ObsidianPalette.TextMuted
                )
            } else {
                val pairs = freqs.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    pairs.forEachIndexed { rowIdx, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEachIndexed { colIdx, mhz ->
                                val coreIndex = rowIdx * 2 + colIdx
                                val coreMax = maxFreqs.getOrNull(coreIndex)?.takeIf { it > 0 } ?: fallbackMax
                                val ratio = if (mhz > 0) (mhz.toFloat() / coreMax.toFloat()).coerceIn(0.06f, 1f) else 0.04f
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Core $coreIndex",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = ObsidianPalette.TextSecondary
                                        )
                                        Text(
                                            text = if (mhz > 0) "$mhz MHz" else "Idle",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = if (mhz > 0) ObsidianPalette.TextPrimary else ObsidianPalette.TextMuted
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(ObsidianPalette.ProgressTrack)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(ratio)
                                                .height(4.dp)
                                                .clip(CircleShape)
                                                .background(accent)
                                        )
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMemoryAndStorageBars(
    snapshot: DeviceDashboardSnapshot,
    ramHistory: List<Float>,
    accent: Color
) {
    val ram = snapshot.ram
    val st = snapshot.storage

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Live RAM (${(ram.usedFraction * 100f).toInt()}%)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = "${formatUnifiedStorage(ram.usedBytes, 2)} / ${formatUnifiedStorage(ram.totalBytes, 2)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            SparklineCanvas(
                values = ramHistory.ifEmpty { listOf(ram.usedFraction * 100f, ram.usedFraction * 100f) },
                fixedMin = 0f,
                fixedMax = 100f,
                accent = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            )
            HorizontalDivider(thickness = 0.75.dp, color = ObsidianPalette.Border)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Internal Storage",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = "${formatUnifiedStorage(st.internalFreeBytes)} free of ${formatUnifiedStorage(st.internalTotalBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianPalette.CatTransfer
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(ObsidianPalette.ProgressTrack)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(st.internalUsedFraction.coerceIn(0.03f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(ObsidianPalette.CatTransfer)
                )
            }
        }
    }
}

@Composable
private fun LiveSensorSparklineBox(
    reading: LiveSensorReading,
    accent: Color,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.30f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = reading.valuesText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    ),
                    color = ObsidianPalette.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onStop, modifier = Modifier.height(30.dp)) {
                    Text("Stop", color = accent, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (reading.history.size >= 2) {
                SparklineCanvas(
                    values = reading.history,
                    fixedMin = null,
                    fixedMax = null,
                    accent = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                )
            }
            Text(
                text = "Accuracy: ${reading.accuracyText} · Unregisters automatically when collapsed",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ObsidianPalette.TextSecondary
            )
        }
    }
}

@Composable
private fun SparklineCanvas(
    values: List<Float>,
    fixedMin: Float?,
    fixedMax: Float?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val gridColor = ObsidianPalette.Border.copy(alpha = 0.65f)
    Canvas(modifier = modifier) {
        drawLine(gridColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1f)
        if (values.size < 2) return@Canvas
        val minVal = fixedMin ?: (values.minOrNull() ?: 0f)
        val maxVal = fixedMax ?: (values.maxOrNull() ?: 1f)
        val span = (maxVal - minVal).takeIf { it > 0.0001f } ?: 1f
        val linePath = Path()
        val fillPath = Path()
        values.forEachIndexed { idx, v ->
            val x = idx.toFloat() / (values.size - 1) * size.width
            val norm = ((v - minVal) / span).coerceIn(0.04f, 0.96f)
            val y = size.height * (1f - norm)
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(
            fillPath,
            Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent))
        )
        drawPath(linePath, accent, style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
}

@Composable
private fun BatteryQuickFooterCard(
    userSettings: com.example.data.local.UserSettings,
    tracking: BatteryTrackingSummary,
    accent: Color,
    onSetLevelAlert: (Boolean) -> Unit,
    onSetFullAlert: (Boolean) -> Unit,
    onSetTempAlert: (Boolean) -> Unit,
    onOpenHistory: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ObsidianPalette.Surface,
        border = null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Battery Alerts & Sessions",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = ObsidianPalette.TextPrimary
            )
            MiniToggleRow("Alert at ${userSettings.batteryAlertLevelPct}% charge", userSettings.batteryAlertLevelEnabled, accent, onSetLevelAlert)
            MiniToggleRow("Alert at 100% full", userSettings.batteryAlertFullEnabled, accent, onSetFullAlert)
            MiniToggleRow("High temp warning (${userSettings.batteryHighTempThresholdC.toInt()}°C)", userSettings.batteryHighTempAlertEnabled, accent, onSetTempAlert)
            Spacer(Modifier.height(2.dp))
            FilledTonalButton(
                onClick = onOpenHistory,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = accent.copy(alpha = 0.16f),
                    contentColor = accent
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_battery_history_btn")
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "History & Sessions (${tracking.totalChargeSessions})",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MiniToggleRow(
    label: String,
    checked: Boolean,
    accent: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = ObsidianPalette.TextSecondary
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportDeviceReportBottomSheet(
    onDismiss: () -> Unit,
    onExportPdf: () -> Unit = {},
    onExportJson: () -> Unit = {},
    onCopyText: () -> Unit,
    onShareMarkdown: () -> Unit,
    onSaveShareSpecCard: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = ObsidianPalette.Surface,
        contentColor = ObsidianPalette.TextPrimary
    ) {
        com.example.ui.theme.SyncModalSystemBars()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Export & Share Device Report",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = ObsidianPalette.TextPrimary
            )
            Text(
                text = "Save formatted hardware specs offline as PDF, JSON, image card, or text.",
                style = MaterialTheme.typography.bodySmall,
                color = ObsidianPalette.TextSecondary
            )
            Spacer(Modifier.height(2.dp))
            ExportOptionRow(
                icon = Icons.Rounded.PictureAsPdf,
                title = "Export PDF Report",
                subtitle = "Formatted A4 hardware report with bars & spec tables",
                accent = ObsidianPalette.CatMedia,
                testTag = "home_export_pdf_btn",
                onClick = { onDismiss(); onExportPdf() }
            )
            ExportOptionRow(
                icon = Icons.Rounded.Code,
                title = "Export JSON Report",
                subtitle = "Structured hardware, battery, sensor & category data",
                accent = ObsidianPalette.CatDevice,
                testTag = "home_export_json_btn",
                onClick = { onDismiss(); onExportJson() }
            )
            ExportOptionRow(
                icon = Icons.Rounded.Image,
                title = "Save / Share Spec Card Image",
                subtitle = "Dark obsidian A2Z DroidHub summary card",
                accent = ObsidianPalette.CatBattery,
                testTag = "home_export_img",
                onClick = { onDismiss(); onSaveShareSpecCard() }
            )
            ExportOptionRow(
                icon = Icons.Rounded.Description,
                title = "Share Markdown Report",
                subtitle = "Formatted tables ready for GitHub, Reddit, or XDA",
                accent = ObsidianPalette.CatTransfer,
                testTag = "home_share_report_btn",
                onClick = { onDismiss(); onShareMarkdown() }
            )
            ExportOptionRow(
                icon = Icons.Rounded.ContentCopy,
                title = "Copy Text Report",
                subtitle = "Copy all 12 spec categories to clipboard",
                accent = ObsidianPalette.CatApps,
                testTag = "home_copy_all_btn",
                onClick = { onDismiss(); onCopyText() }
            )
        }
    }
}

@Composable
private fun ExportOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = shape,
        color = ObsidianPalette.SurfaceElevated,
        border = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProCategoryIconBadge(
                icon = icon,
                accent = accent,
                containerSize = 38.dp,
                iconSize = 19.dp,
                cornerRadius = 11.dp
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ObsidianPalette.TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = ObsidianPalette.TextSecondary
                )
            }
        }
    }
}

@Composable
fun highlightedAnnotatedText(text: String, query: String, highlightColor: Color): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        var cursor = 0
        val lowerText = text.lowercase(Locale.US)
        val lowerQuery = query.lowercase(Locale.US)
        while (cursor < text.length) {
            val matchIndex = lowerText.indexOf(lowerQuery, startIndex = cursor)
            if (matchIndex < 0) {
                append(text.substring(cursor))
                break
            }
            if (matchIndex > cursor) {
                append(text.substring(cursor, matchIndex))
            }
            withStyle(
                SpanStyle(
                    color = ObsidianPalette.Background,
                    background = highlightColor,
                    fontWeight = FontWeight.Bold
                )
            ) {
                append(text.substring(matchIndex, matchIndex + query.length))
            }
            cursor = matchIndex + query.length
        }
    }
}
