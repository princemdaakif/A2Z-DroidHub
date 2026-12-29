package com.example.features.widgetstudio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.features.widgetstudio.model.WsDesignStyle
import com.example.features.widgetstudio.model.WsField
import com.example.features.widgetstudio.model.WsFontChoice
import com.example.features.widgetstudio.model.WsIconStyle
import com.example.features.widgetstudio.model.WsLiveSnapshot
import com.example.features.widgetstudio.model.WsThemeMode
import com.example.features.widgetstudio.model.WsWidgetAction
import com.example.features.widgetstudio.model.WsWidgetConfig
import com.example.features.widgetstudio.model.WsWidgetKind
import com.example.features.widgetstudio.model.WsWidgetSize
import com.example.features.widgetstudio.render.WidgetCanvasRenderer
import com.example.ui.theme.PoppinsFontFamily

object WsPalette {
    val Background = Color(0xFF070B14)
    val AuroraEmerald = Color(0xFF2EE6A6)
    val AuroraIndigo = Color(0xFF6366F1)
    val AuroraCrimson = Color(0xFFFF2442)
    val AuroraCyan = Color(0xFF38BDF8)
    val Surface = Color(0xB8141B2D)
    val SurfaceElevated = Color(0xCC1E2842)
    val Border = Color(0x36FFFFFF)
    val BorderSoft = Color(0x22FFFFFF)
    val Accent = Color(0xFF2EE6A6)
    val AccentBright = Color(0xFF7DD3FC)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFFCBD5E1)
    val TextMuted = Color(0xFF94A3B8)

    val GlassActionBrush = Brush.horizontalGradient(
        listOf(Color(0xFF2EE6A6), Color(0xFF38BDF8), Color(0xFF818CF8))
    )
    val ActionBarBrush = Brush.linearGradient(
        listOf(Color(0xD8161C34), Color(0xD8152336), Color(0xD8241328))
    )
}

@Composable
fun WsLiveWidgetPreview(
    config: WsWidgetConfig,
    snapshot: WsLiveSnapshot,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    torchOn: Boolean = false
) {
    val context = LocalContext.current
    val aspect = (config.size.widthDp.toFloat() / config.size.heightDp.toFloat()).coerceIn(0.85f, 3.2f)
    val bitmap = remember(config, snapshot) {
        val baseW = if (compact) 460 else 720
        val baseH = (baseW / aspect).toInt().coerceIn(190, 720)
        WidgetCanvasRenderer.render(
            context = context,
            config = config,
            snapshot = snapshot,
            widthPx = baseW,
            heightPx = baseH,
            omitLiveClockText = false
        ).asImageBitmap()
    }
    val showBar = config.showActionBar && config.enabledActions.isNotEmpty() && config.size != WsWidgetSize.S_1X1

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color(0x990D1426),
        border = BorderStroke(1.dp, WsPalette.Border),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (compact) 10.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = "${config.title} live widget preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(if (aspect < 1.3f && !compact) 0.68f else 1f)
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(config.cornerRadiusDp.dp.coerceAtMost(32.dp)))
            )
            if (showBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth(if (aspect < 1.3f && !compact) 0.68f else 1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(WsPalette.ActionBarBrush)
                        .border(1.dp, WsPalette.Border, RoundedCornerShape(18.dp))
                        .padding(horizontal = 6.dp, vertical = if (compact) 5.dp else 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WsWidgetAction.entries.filter { it in config.enabledActions }.forEach { action ->
                        val isTorchActive = action == WsWidgetAction.TORCH && torchOn
                        Box(
                            modifier = Modifier
                                .size(if (compact) 26.dp else 32.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isTorchActive) WsPalette.GlassActionBrush
                                    else Brush.linearGradient(listOf(Color(0x28FFFFFF), Color(0x14FFFFFF)))
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = actionIcon(action),
                                contentDescription = action.label,
                                tint = if (isTorchActive) Color(0xFF07111A) else Color.White,
                                modifier = Modifier.size(if (compact) 14.dp else 17.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun actionIcon(action: WsWidgetAction): ImageVector = when (action) {
    WsWidgetAction.REFRESH -> Icons.Rounded.Refresh
    WsWidgetAction.TORCH -> Icons.Rounded.FlashlightOn
    WsWidgetAction.WIFI -> Icons.Rounded.Wifi
    WsWidgetAction.MEDIA_PREV -> Icons.Rounded.SkipPrevious
    WsWidgetAction.MEDIA_PLAY_PAUSE -> Icons.Rounded.PlayArrow
    WsWidgetAction.MEDIA_NEXT -> Icons.Rounded.SkipNext
}

@Composable
fun WsEditorControls(
    config: WsWidgetConfig,
    onConfigChange: (WsWidgetConfig) -> Unit
) {
    val accentPresets = listOf(
        0xFF38BDF8L, 0xFF8B5CF6L, 0xFF22C55EL, 0xFFE53935L,
        0xFFF59E0BL, 0xFFFF2E97L, 0xFF00F0FFL, 0xFFFFFFFFL
    )
    val bgPresets = listOf(
        0xFF0A0A0AL to 0xFF050505L,
        0xFF161B26L to 0xFF101520L,
        0xFF1E1B4BL to 0xFF0F766EL,
        0xFF090418L to 0xFF260934L,
        0xFF000000L to 0xFF000000L,
        0xFF1E293BL to 0xFF0F172AL
    )

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Preset Name (unlimited local slots)
        EditorSection("Preset Slot Name") {
            OutlinedTextField(
                value = config.title,
                onValueChange = { next ->
                    onConfigChange(config.copy(title = next.take(60)))
                },
                singleLine = true,
                placeholder = { Text("Name this preset slot", color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 13.sp) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = WsPalette.AccentBright,
                    unfocusedBorderColor = WsPalette.Border,
                    focusedTextColor = WsPalette.TextPrimary,
                    unfocusedTextColor = WsPalette.TextPrimary,
                    cursorColor = WsPalette.Accent
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ws_preset_title_input")
            )
            Text(
                text = "Unlimited local preset slots are saved privately on this device.",
                color = WsPalette.TextMuted,
                fontFamily = PoppinsFontFamily,
                fontSize = 10.sp
            )
        }

        // Interactive Home-Screen Quick Buttons
        EditorSection("Interactive Home-Screen Buttons") {
            ToggleRow(
                title = "Show Quick Action Bar",
                subtitle = "Tap Refresh, Torch, Wi-Fi, or Media right from your home screen",
                checked = config.showActionBar
            ) { enabled ->
                onConfigChange(config.copy(showActionBar = enabled))
            }
            if (config.showActionBar) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WsWidgetAction.entries.forEach { action ->
                        val active = action in config.enabledActions
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) WsPalette.Accent.copy(alpha = 0.22f) else WsPalette.SurfaceElevated,
                            border = BorderStroke(1.dp, if (active) WsPalette.Accent else WsPalette.BorderSoft),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("ws_action_chip_${action.name}")
                                .clickable {
                                    val next = if (active) config.enabledActions - action else config.enabledActions + action
                                    onConfigChange(config.copy(enabledActions = next))
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = actionIcon(action),
                                    contentDescription = action.label,
                                    tint = if (active) WsPalette.Accent else WsPalette.TextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = action.label,
                                    color = if (active) WsPalette.TextPrimary else WsPalette.TextSecondary,
                                    fontFamily = PoppinsFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Widget Kind
        EditorSection("Widget Type") {
            ChipRow(
                items = WsWidgetKind.entries,
                selected = config.kind,
                labelOf = { it.title },
                tagPrefix = "ws_kind_",
                onSelect = { kind ->
                    onConfigChange(
                        config.copy(
                            kind = kind,
                            title = kind.title,
                            size = kind.defaultSize,
                            enabledFields = kind.defaultFields,
                            showActionBar = WsWidgetAction.defaultBarEnabledFor(kind),
                            tapRoute = kind.defaultRoute
                        )
                    )
                }
            )
        }

        // 12 Original Design Collections
        EditorSection("Design Style (12 Original Collections)") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WsDesignStyle.entries.forEach { style ->
                    val selected = config.style == style
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) WsPalette.Accent.copy(alpha = 0.24f) else WsPalette.SurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) WsPalette.AccentBright else WsPalette.Border),
                        modifier = Modifier
                            .testTag("ws_style_${style.name}")
                            .clickable {
                                onConfigChange(
                                    config.copy(
                                        style = style,
                                        font = style.defaultFont,
                                        cornerRadiusDp = style.defaultCornerDp,
                                        useCustomColors = false
                                    )
                                )
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(Color(style.accentHex))
                                        .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
                                )
                                Text(
                                    text = style.displayName,
                                    color = if (selected) WsPalette.AccentBright else WsPalette.TextPrimary,
                                    fontFamily = PoppinsFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp
                                )
                            }
                            Text(
                                text = style.tagline,
                                color = WsPalette.TextMuted,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        // Size & Theme Mode
        EditorSection("Size & Theme") {
            ChipRow(
                items = WsWidgetSize.entries,
                selected = config.size,
                labelOf = { it.label },
                tagPrefix = "ws_size_",
                onSelect = { onConfigChange(config.copy(size = it)) }
            )
            ChipRow(
                items = WsThemeMode.entries,
                selected = config.themeMode,
                labelOf = { it.label },
                tagPrefix = "ws_theme_",
                onSelect = { onConfigChange(config.copy(themeMode = it)) }
            )
        }

        // Custom Colors & Gradient Swatches
        EditorSection("Colors & Gradients") {
            Text("Accent Color", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                accentPresets.forEach { hex ->
                    val selected = config.useCustomColors && config.customAccentHex == hex
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) Color.White else WsPalette.Border,
                                shape = CircleShape
                            )
                            .clickable {
                                onConfigChange(config.copy(useCustomColors = true, customAccentHex = hex))
                            }
                    )
                }
            }
            Text("Background Gradient", color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 11.sp)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                bgPresets.forEach { (topHex, botHex) ->
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(topHex))
                            .border(1.dp, WsPalette.Border, RoundedCornerShape(12.dp))
                            .clickable {
                                onConfigChange(
                                    config.copy(
                                        useCustomColors = true,
                                        customBgTopHex = topHex,
                                        customBgBottomHex = botHex
                                    )
                                )
                            }
                    )
                }
            }
        }

        // Font, Icon Style, Sliders
        EditorSection("Typography & Geometry") {
            ChipRow(
                items = WsFontChoice.entries,
                selected = config.font,
                labelOf = { it.label },
                tagPrefix = "ws_font_",
                onSelect = { onConfigChange(config.copy(font = it)) }
            )
            ChipRow(
                items = WsIconStyle.entries,
                selected = config.iconStyle,
                labelOf = { it.label },
                tagPrefix = "ws_icon_",
                onSelect = { onConfigChange(config.copy(iconStyle = it)) }
            )
            SliderRow("Transparency", "${config.alphaPercent}%", config.alphaPercent.toFloat(), 25f..100f) {
                onConfigChange(config.copy(alphaPercent = it.toInt()))
            }
            SliderRow("Corner Radius", "${config.cornerRadiusDp} dp", config.cornerRadiusDp.toFloat(), 0f..36f) {
                onConfigChange(config.copy(cornerRadiusDp = it.toInt()))
            }
            SliderRow("Padding / Spacing", "${config.spacingDp} dp", config.spacingDp.toFloat(), 6f..22f) {
                onConfigChange(config.copy(spacingDp = it.toInt()))
            }
            SliderRow("Font Size", "${(config.fontSizeScale * 100).toInt()}%", config.fontSizeScale, 0.8f..1.3f) {
                onConfigChange(config.copy(fontSizeScale = it))
            }
        }

        // Refresh & Clock / Weather Toggles
        EditorSection("Updates & Modes") {
            val intervals = listOf(15, 30, 60, 120)
            ChipRow(
                items = intervals,
                selected = config.refreshMinutes,
                labelOf = { "${it}m" },
                tagPrefix = "ws_refresh_",
                onSelect = { onConfigChange(config.copy(refreshMinutes = it)) }
            )
            if (config.kind == WsWidgetKind.CLOCK) {
                ToggleRow("Analog Clock Dial", "Switch between live TextClock & analog dial", config.useAnalogClock) {
                    onConfigChange(config.copy(useAnalogClock = it))
                }
            }
            ToggleRow("Weather Lookup (Optional)", "Uses keyless Open-Meteo API with coarse location", config.enableWeatherLookup) {
                onConfigChange(
                    config.copy(
                        enableWeatherLookup = it,
                        enabledFields = if (it) config.enabledFields + WsField.WEATHER else config.enabledFields - WsField.WEATHER
                    )
                )
            }
        }

        // Individual Fields
        EditorSection("Visible Information Fields") {
            WsField.entries.forEach { field ->
                val checked = field in config.enabledFields
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable {
                            val next = if (checked) config.enabledFields - field else config.enabledFields + field
                            if (next.isNotEmpty()) onConfigChange(config.copy(enabledFields = next))
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = { on ->
                            val next = if (on) config.enabledFields + field else config.enabledFields - field
                            if (next.isNotEmpty()) onConfigChange(config.copy(enabledFields = next))
                        },
                        colors = CheckboxDefaults.colors(checkedColor = WsPalette.Accent)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(field.label, color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp)
                        if (field.requiresNote.isNotBlank()) {
                            Text(field.requiresNote, color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorSection(title: String, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = WsPalette.Surface,
        border = BorderStroke(1.dp, WsPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = WsPalette.TextPrimary,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            content()
        }
    }
}

@Composable
private fun <T> ChipRow(
    items: List<T>,
    selected: T,
    labelOf: (T) -> String,
    tagPrefix: String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            val isSel = item == selected
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSel) WsPalette.Accent.copy(alpha = 0.25f) else WsPalette.SurfaceElevated,
                border = BorderStroke(1.dp, if (isSel) WsPalette.AccentBright else WsPalette.Border),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("$tagPrefix${labelOf(item)}")
                    .clickable { onSelect(item) }
            ) {
                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = labelOf(item),
                        color = if (isSel) WsPalette.AccentBright else WsPalette.TextPrimary,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = WsPalette.TextSecondary, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
            Text(valueLabel, color = WsPalette.AccentBright, fontFamily = PoppinsFontFamily, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = WsPalette.AccentBright, activeTrackColor = WsPalette.Accent)
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = WsPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = WsPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 10.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = WsPalette.Accent)
        )
    }
}
