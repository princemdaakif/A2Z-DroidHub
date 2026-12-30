package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Screen 2 — Header matching "SETTINGS • DEVICE & CONTROLS" + glowing indigo Done button.
 */
@Composable
fun PcHidDeviceSettingsHeader(
    colors: PcHidVisualTokens,
    onBack: () -> Unit,
    onDone: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("pc_settings_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = colors.textPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = "SETTINGS • DEVICE & CONTROLS",
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 0.6.sp
            ),
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.accentBrush)
                .clickable(onClick = onDone)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("pc_settings_done_btn")
        ) {
            Text(
                text = "Done",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                ),
                color = colors.onPrimary,
                maxLines = 1
            )
        }
    }
}

/**
 * Screen 2 — Unified Settings • Device & Controls screen with live state binding to Main Remote Tab.
 */
@Composable
fun PcHidDeviceSettingsScreen(
    deviceName: String,
    transportLabel: String,
    settings: PcHidSettings,
    favoriteApps: List<FavoriteApp>,
    colors: PcHidVisualTokens,
    onUpdateSettings: ((PcHidSettings) -> PcHidSettings) -> Unit,
    onOpenFavoriteAppsManager: () -> Unit,
    onResetSizeAndSensitivity: () -> Unit,
    onFactoryResetAll: () -> Unit
) {
    var showFactoryConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active Device Status Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DesktopWindows,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "$deviceName • $transportLabel",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp
                    ),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Card 1: Keyboard Size & Preferences
        SettingsSectionCard(
            icon = Icons.Rounded.Keyboard,
            title = "KEYBOARD SIZE & PREFERENCES",
            colors = colors
        ) {
            val kbPct = (settings.keyboardScale * 100f).roundToInt()
            val kbTag = when {
                kbPct <= 82 -> "Small ($kbPct%)"
                kbPct >= 118 -> "Large ($kbPct%)"
                kbPct == 100 -> "100% (Default)"
                else -> "$kbPct%"
            }
            SettingsSliderBlock(
                label = "Keyboard Height / Size",
                valueLabel = kbTag,
                value = settings.keyboardScale,
                valueRange = 0.75f..1.25f,
                tickCaption = "Small (75%)  •  Medium (100%)  •  Large (125%)",
                colors = colors,
                testTag = "settings_kb_scale_slider",
                onValueChange = { v ->
                    val snapped = (v * 20f).roundToInt() / 20f
                    onUpdateSettings { it.copy(keyboardScale = snapped.coerceIn(0.75f, 1.25f)) }
                }
            )
            SettingsDivider(colors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Key Label Font Size",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                SettingsSegmentedRow(
                    options = KeyLabelSize.entries.map { it.label },
                    selectedIndex = KeyLabelSize.entries.indexOf(settings.keyLabelSize),
                    colors = colors,
                    testTagPrefix = "settings_font_size",
                    onSelect = { idx ->
                        onUpdateSettings { it.copy(keyLabelSize = KeyLabelSize.entries[idx]) }
                    }
                )
            }
            SettingsDivider(colors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Touch Typing Haptics",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                SettingsSwitch(
                    checked = settings.vibrateOnTap,
                    colors = colors,
                    testTag = "settings_haptics_toggle",
                    onCheckedChange = { on -> onUpdateSettings { it.copy(vibrateOnTap = on) } }
                )
                Slider(
                    value = settings.hapticIntensity,
                    enabled = settings.vibrateOnTap,
                    onValueChange = { v -> onUpdateSettings { it.copy(hapticIntensity = v.coerceIn(0.1f, 1.0f)) } },
                    valueRange = 0.1f..1.0f,
                    colors = remoteSliderColors(colors),
                    modifier = Modifier
                        .width(96.dp)
                        .testTag("settings_haptic_intensity_slider")
                )
            }
            SettingsDivider(colors)
            SettingsToggleRow(
                label = "F1-F12 Default Row",
                checked = settings.showFunctionRow,
                colors = colors,
                testTag = "settings_f_row_toggle",
                onCheckedChange = { on -> onUpdateSettings { it.copy(showFunctionRow = on) } }
            )
        }

        // Card 2: Touchpad & Sensitivity Adjustments
        SettingsSectionCard(
            icon = Icons.Rounded.Mouse,
            title = "TOUCHPAD & SENSITIVITY ADJUSTMENTS",
            colors = colors
        ) {
            val padPct = (settings.touchpadScale * 100f).roundToInt()
            val padTag = when {
                padPct <= 46 -> "Compact ($padPct%)"
                padPct >= 94 -> "Expansive ($padPct%)"
                padPct == 70 -> "Default (70%)"
                else -> "$padPct%"
            }
            SettingsSliderBlock(
                label = "Touchpad Height / Size",
                valueLabel = padTag,
                value = settings.touchpadScale,
                valueRange = 0.40f..1.00f,
                tickCaption = "Compact (40%)  •  Default (70%)  •  Expansive (100%)",
                colors = colors,
                testTag = "settings_pad_scale_slider",
                onValueChange = { v ->
                    val snapped = (v * 20f).roundToInt() / 20f
                    onUpdateSettings { it.copy(touchpadScale = snapped.coerceIn(0.40f, 1.00f)) }
                }
            )
            SettingsDivider(colors)
            val ptrDesc = when {
                settings.pointerSpeed < 0.9f -> "Slow"
                settings.pointerSpeed < 1.35f -> "Normal"
                settings.pointerSpeed < 2.1f -> "Fast"
                else -> "Turbo"
            }
            SettingsSliderBlock(
                label = "Pointer Sensitivity / Speed",
                valueLabel = "${String.format(Locale.US, "%.1f", settings.pointerSpeed)}x ($ptrDesc)",
                value = settings.pointerSpeed,
                valueRange = 0.5f..3.0f,
                tickCaption = null,
                colors = colors,
                testTag = "settings_pointer_slider",
                onValueChange = { v ->
                    val snapped = (v * 10f).roundToInt() / 10f
                    onUpdateSettings { it.copy(pointerSpeed = snapped.coerceIn(0.5f, 3.0f)) }
                }
            )
            SettingsDivider(colors)
            val scrDesc = when {
                settings.scrollSpeed < 0.8f -> "Slow"
                settings.scrollSpeed <= 1.3f -> "Normal"
                else -> "Fast"
            }
            SettingsSliderBlock(
                label = "Scroll Track Sensitivity",
                valueLabel = "${String.format(Locale.US, "%.1f", settings.scrollSpeed)}x ($scrDesc)",
                value = settings.scrollSpeed,
                valueRange = 0.5f..2.5f,
                tickCaption = null,
                colors = colors,
                testTag = "settings_scroll_slider",
                onValueChange = { v ->
                    val snapped = (v * 10f).roundToInt() / 10f
                    onUpdateSettings { it.copy(scrollSpeed = snapped.coerceIn(0.5f, 2.5f)) }
                }
            )
            SettingsDivider(colors)
            SettingsToggleRow(
                label = "Two-Finger Gesture Scrolling",
                checked = settings.twoFingerScrollEnabled,
                colors = colors,
                testTag = "settings_two_finger_scroll",
                onCheckedChange = { on -> onUpdateSettings { it.copy(twoFingerScrollEnabled = on) } }
            )
            SettingsDivider(colors)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Drag Lock Delay",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                SettingsSegmentedRow(
                    options = PcHidPreferencesRepository.ALLOWED_DRAG_DELAYS.map { "${it}ms" },
                    selectedIndex = PcHidPreferencesRepository.ALLOWED_DRAG_DELAYS
                        .indexOf(settings.dragLockDelayMs).coerceAtLeast(1),
                    colors = colors,
                    testTagPrefix = "settings_drag_delay",
                    onSelect = { idx ->
                        val ms = PcHidPreferencesRepository.ALLOWED_DRAG_DELAYS[idx]
                        onUpdateSettings { it.copy(dragLockDelayMs = ms) }
                    }
                )
            }
            SettingsDivider(colors)
            SettingsToggleRow(
                label = "Show Middle Mouse Button",
                checked = settings.showMiddleMouseButton,
                colors = colors,
                testTag = "settings_middle_btn_toggle",
                onCheckedChange = { on -> onUpdateSettings { it.copy(showMiddleMouseButton = on) } }
            )
        }

        // Card 3: General Preferences
        SettingsSectionCard(
            icon = Icons.Rounded.Settings,
            title = "GENERAL PREFERENCES",
            colors = colors
        ) {
            val summary = if (favoriteApps.isEmpty()) {
                "None pinned"
            } else {
                "${favoriteApps.size} Pinned (${favoriteApps.joinToString(", ") { it.name }})"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 52.dp)
                    .clickable(onClick = onOpenFavoriteAppsManager)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag("settings_manage_favorites"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Manage Favorite Apps",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = colors.textPrimary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            SettingsDivider(colors)
            SettingsToggleRow(
                label = "Compact Media Bar Layout",
                checked = settings.compactMediaBar,
                colors = colors,
                testTag = "settings_compact_media_toggle",
                onCheckedChange = { on -> onUpdateSettings { it.copy(compactMediaBar = on) } }
            )
        }

        // Card 4: Actions
        SettingsSectionCard(
            icon = Icons.Rounded.Bolt,
            title = "ACTIONS",
            colors = colors
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.dangerBg,
                    border = BorderStroke(1.dp, colors.dangerBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onResetSizeAndSensitivity)
                        .testTag("settings_reset_sizes_btn")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                        Text(
                            text = "Reset Size & Sensitivity to Defaults",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = colors.dangerText
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.keyBg,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showFactoryConfirm = true }
                        .testTag("settings_factory_reset_btn")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 11.dp)) {
                        Text(
                            text = "Factory Reset All Settings",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showFactoryConfirm) {
        AlertDialog(
            onDismissRequest = { showFactoryConfirm = false },
            containerColor = colors.cardBg,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            title = { Text("Factory Reset All Settings?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This resets keyboard and touchpad sizes, sensitivity sliders, toggle preferences, and restores the default favorite apps (Chrome, Explorer, VS Code). Paired PCs will remain connected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showFactoryConfirm = false
                        onFactoryResetAll()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.dangerText,
                        contentColor = Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("settings_factory_confirm_btn")
                ) {
                    Text("Reset All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFactoryConfirm = false }) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    colors: PcHidVisualTokens,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.7.sp
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            content()
        }
    }
}

@Composable
private fun SettingsDivider(colors: PcHidVisualTokens) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp),
        thickness = 0.75.dp,
        color = colors.cardBorder
    )
}

@Composable
private fun SettingsSliderBlock(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    tickCaption: String?,
    colors: PcHidVisualTokens,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                ),
                color = colors.textPrimary
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp
                ),
                color = colors.textSecondary
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = remoteSliderColors(colors),
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .testTag(testTag)
        )
        if (!tickCaption.isNullOrBlank()) {
            Text(
                text = tickCaption,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.textSecondary.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    colors: PcHidVisualTokens,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp
            ),
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        SettingsSwitch(
            checked = checked,
            colors = colors,
            testTag = testTag,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun SettingsSwitch(
    checked: Boolean,
    colors: PcHidVisualTokens,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = colors.primary,
            uncheckedThumbColor = Color(0xFFE2E8F0),
            uncheckedTrackColor = Color(0xFF283249),
            uncheckedBorderColor = Color.White.copy(alpha = 0.14f)
        ),
        modifier = Modifier
            .scale(0.84f)
            .testTag(testTag)
    )
}

@Composable
private fun SettingsSegmentedRow(
    options: List<String>,
    selectedIndex: Int,
    colors: PcHidVisualTokens,
    testTagPrefix: String,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.recessedBg)
            .border(1.dp, colors.cardBorder, RoundedCornerShape(8.dp))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) colors.primarySoftBg else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) colors.primary.copy(alpha = 0.55f) else Color.Transparent,
                        shape = RoundedCornerShape(6.dp)
                    )
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 9.dp, vertical = 6.dp)
                    .testTag("${testTagPrefix}_$idx")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(colors.primaryGlow)
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.sp
                        ),
                        color = if (selected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun remoteSliderColors(colors: PcHidVisualTokens) = SliderDefaults.colors(
    thumbColor = colors.primaryGlow,
    activeTrackColor = colors.primary,
    inactiveTrackColor = Color(0xFF283249),
    disabledThumbColor = colors.textSecondary,
    disabledActiveTrackColor = colors.cardBorder
)
