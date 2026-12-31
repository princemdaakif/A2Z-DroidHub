package com.example.feature.tools.game_controller_suite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.PhonelinkSetup
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Screen 3 — Controller Settings & Calibration (`CONTROLLER SETTINGS`)
 */
@Composable
fun GameControllerSettingsScreen(
    state: GameControllerUiState,
    onBack: () -> Unit,
    onDone: () -> Unit,
    onUpdateSettings: ((ControllerSettings) -> ControllerSettings) -> Unit,
    onSelectGameProfile: (GameInputProfile) -> Unit,
    onUpdateKeyMap: (KeyMapConfig) -> Unit,
    onOpenLayoutEditor: () -> Unit,
    onResetAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = state.settings
    val scroll = rememberScrollState()
    var showResetConfirm by remember { mutableStateOf(false) }
    var showKeyMapDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GameCtrlPalette.BgDeepNavy)
            .background(GameCtrlPalette.BackgroundMeshBrush)
            .testTag("game_ctrl_settings_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header: Back, CONTROLLER SETTINGS, glowing indigo Done button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("ctrl_settings_back_btn")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = GameCtrlPalette.TextPrimary
                )
            }
            Text(
                text = "CONTROLLER SETTINGS",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    fontSize = 15.5.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(GameCtrlPalette.AccentHorizontalBrush)
                    .clickable(onClick = onDone)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("ctrl_settings_done_btn")
            ) {
                Text(
                    text = "Done",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
            Spacer(Modifier.width(4.dp))
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Device Sub-banner
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .gameGlassCard(cornerRadius = 12.dp, backgroundColor = GameCtrlPalette.ControlRecessed)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DesktopWindows,
                    contentDescription = null,
                    tint = GameCtrlPalette.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "${state.connectedHostName} • Active Controller Config",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = GameCtrlPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Card 1 — Stick & Sensitivity
            SettingsGlassSection(
                icon = Icons.Rounded.Gamepad,
                title = "STICK & SENSITIVITY"
            ) {
                val dzPct = (s.stickDeadzone * 100f).roundToInt()
                SettingsSliderRow(
                    label = "Stick Deadzone",
                    valueLabel = if (dzPct == 8) "8% (Recommended)" else "$dzPct%",
                    value = s.stickDeadzone,
                    range = 0.00f..0.25f,
                    onValueChange = { newVal ->
                        onUpdateSettings { it.copy(stickDeadzone = (newVal * 100f).roundToInt() / 100f) }
                    }
                )

                // Sensitivity Curve Segmented Control
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(GameCtrlPalette.ControlRecessed)
                        .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SensitivityCurve.entries.forEach { curve ->
                        val selected = s.sensitivityCurve == curve
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) GameCtrlPalette.ControlSurfacePressed else Color.Transparent
                                )
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) GameCtrlPalette.AccentGlow.copy(alpha = 0.55f) else Color.Transparent,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { onUpdateSettings { it.copy(sensitivityCurve = curve) } }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                text = if (selected) "• ${curve.label}" else curve.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                ),
                                color = if (selected) GameCtrlPalette.TextPrimary else GameCtrlPalette.TextSecondary
                            )
                        }
                    }
                }

                SettingsHairlineDivider()

                SettingsToggleRow(
                    title = "Invert X/Y Axis",
                    checked = s.invertXYAxis,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(invertXYAxis = checked) } }
                )

                SettingsHairlineDivider()

                SettingsSliderRow(
                    label = "Trigger Threshold (${String.format("%.1f", s.triggerThreshold)})",
                    valueLabel = String.format("%.2f", s.triggerThreshold),
                    value = s.triggerThreshold,
                    range = 0.05f..1.00f,
                    onValueChange = { newVal ->
                        onUpdateSettings { it.copy(triggerThreshold = (newVal * 20f).roundToInt() / 20f) }
                    }
                )
            }

            // Card 2 — Haptics & Gyro
            SettingsGlassSection(
                icon = Icons.Rounded.Vibration,
                title = "HAPTICS & GYRO"
            ) {
                val hPct = (s.hapticIntensity * 100f).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Haptic Rumble",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = GameCtrlPalette.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (hPct == 80) "80% (Dual-Motor)" else "$hPct%",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = GameCtrlPalette.TextSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsSwitch(
                        checked = s.hapticRumbleEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(hapticRumbleEnabled = checked) } }
                    )
                    Slider(
                        value = s.hapticIntensity,
                        onValueChange = { v -> onUpdateSettings { it.copy(hapticIntensity = v.coerceIn(0f, 1f)) } },
                        valueRange = 0f..1f,
                        enabled = s.hapticRumbleEnabled,
                        colors = controllerSliderColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                SettingsHairlineDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Gyro Aiming",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                        color = GameCtrlPalette.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${String.format("%.1f", s.gyroSensitivity)}x",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = GameCtrlPalette.TextSecondary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SettingsSwitch(
                        checked = s.gyroAimingEnabled,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(gyroAimingEnabled = checked) } }
                    )
                    Slider(
                        value = s.gyroSensitivity,
                        onValueChange = { v ->
                            onUpdateSettings { it.copy(gyroSensitivity = ((v * 10f).roundToInt() / 10f).coerceIn(0.2f, 3.0f)) }
                        },
                        valueRange = 0.2f..3.0f,
                        enabled = s.gyroAimingEnabled,
                        colors = controllerSliderColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                SettingsHairlineDivider()

                SettingsSliderRow(
                    label = "Turbo Rate",
                    valueLabel = "${s.turboRateHz} presses/sec",
                    value = s.turboRateHz.toFloat(),
                    range = 5f..30f,
                    onValueChange = { v ->
                        onUpdateSettings { it.copy(turboRateHz = v.roundToInt().coerceIn(5, 30)) }
                    }
                )
            }

            // Card 3 — Compatibility & Display
            SettingsGlassSection(
                icon = Icons.Rounded.PhonelinkSetup,
                title = "COMPATIBILITY & DISPLAY"
            ) {
                Text(
                    text = "1-Tap Game Mode Profile",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = GameCtrlPalette.TextPrimary
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GameInputProfile.entries.forEach { profile ->
                        val selected = s.gameInputProfile == profile
                        Surface(
                            onClick = { onSelectGameProfile(profile) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlRecessed,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) GameCtrlPalette.AccentGlow else GameCtrlPalette.CardHairlineBorder
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("ctrl_profile_${profile.name}")
                        ) {
                            Text(
                                text = profile.shortLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                ),
                                color = if (selected) Color.White else GameCtrlPalette.TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Text(
                    text = s.gameInputProfile.description,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = GameCtrlPalette.AccentGlow
                )

                SettingsHairlineDivider()

                SettingsToggleRow(
                    title = "Auto-Reconnect on Launch",
                    checked = s.autoReconnectOnLaunch,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoReconnectOnLaunch = checked) } },
                    switchTestTag = "ctrl_settings_auto_reconnect_switch"
                )

                SettingsHairlineDivider()

                SettingsToggleRow(
                    title = "Auto-Fit All Screens",
                    checked = s.autoFitAllScreens,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(autoFitAllScreens = checked) } }
                )

                SettingsHairlineDivider()

                SettingsToggleRow(
                    title = "Unsupported Game Key-Map",
                    checked = s.unsupportedGameKeyMap,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(unsupportedGameKeyMap = checked) } }
                )

                AnimatedVisibility(visible = s.unsupportedGameKeyMap) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(GameCtrlPalette.ControlRecessed)
                            .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "LS→${state.keyMapConfig.lsMapping} • RS→${state.keyMapConfig.rsMapping}",
                                style = MaterialTheme.typography.labelSmall,
                                color = GameCtrlPalette.AccentGlow
                            )
                            Text(
                                text = "A=${state.keyMapConfig.aKey} B=${state.keyMapConfig.bKey} X=${state.keyMapConfig.xKey} Y=${state.keyMapConfig.yKey} RT=${state.keyMapConfig.rtKey}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = GameCtrlPalette.TextSecondary
                            )
                        }
                        Text(
                            text = "Edit",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = GameCtrlPalette.AccentGlow,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showKeyMapDialog = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Card 4 — Actions
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .gameGlassCard(cornerRadius = 16.dp)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GameCtrlPalette.AccentHorizontalBrush)
                        .clickable(onClick = onOpenLayoutEditor)
                        .testTag("ctrl_settings_customize_btn"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Customize / Move Buttons",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        ),
                        color = Color.White
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(GameCtrlPalette.ControlSurface)
                        .border(1.dp, GameCtrlPalette.ControlHairlineBorder, RoundedCornerShape(12.dp))
                        .clickable { showResetConfirm = true }
                        .testTag("ctrl_settings_reset_btn")
                ) {
                    Text(
                        text = "Reset All Controller Settings",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        ),
                        color = GameCtrlPalette.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            textContentColor = GameCtrlPalette.TextSecondary,
            title = { Text("Reset Controller Settings?") },
            text = {
                Text("Restores stick calibration, haptics, gyro, key-maps, and layout presets in the 1v1 Game Controller Suite to factory defaults. Your existing DroidHub tools are not touched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetAll()
                        showResetConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.DangerRed)
                ) {
                    Text("Reset", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Cancel", color = GameCtrlPalette.TextSecondary)
                }
            }
        )
    }

    if (showKeyMapDialog) {
        KeyMapEditorDialog(
            initial = state.keyMapConfig,
            onSave = {
                onUpdateKeyMap(it)
                showKeyMapDialog = false
            },
            onDismiss = { showKeyMapDialog = false }
        )
    }
}

@Composable
private fun SettingsGlassSection(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gameGlassCard(cornerRadius = 16.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = GameCtrlPalette.TextSecondary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    fontSize = 11.5.sp
                ),
                color = GameCtrlPalette.TextPrimary
            )
        }
        content()
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = GameCtrlPalette.TextSecondary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = controllerSliderColors(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
            color = GameCtrlPalette.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        SettingsSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (switchTestTag != null) Modifier.testTag(switchTestTag) else Modifier
        )
    }
}

@Composable
private fun SettingsSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = GameCtrlPalette.AccentIndigo,
            uncheckedThumbColor = GameCtrlPalette.TextSecondary,
            uncheckedTrackColor = GameCtrlPalette.ControlRecessed
        )
    )
}

@Composable
private fun SettingsHairlineDivider() {
    HorizontalDivider(color = GameCtrlPalette.CardHairlineBorder, thickness = 1.dp)
}

@Composable
private fun controllerSliderColors() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = GameCtrlPalette.AccentIndigo,
    inactiveTrackColor = GameCtrlPalette.ControlRecessed
)

@Composable
private fun KeyMapEditorDialog(
    initial: KeyMapConfig,
    onSave: (KeyMapConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var aKey by remember { mutableStateOf(initial.aKey) }
    var bKey by remember { mutableStateOf(initial.bKey) }
    var xKey by remember { mutableStateOf(initial.xKey) }
    var yKey by remember { mutableStateOf(initial.yKey) }
    var ltKey by remember { mutableStateOf(initial.ltKey) }
    var rtKey by remember { mutableStateOf(initial.rtKey) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GameCtrlPalette.CardSlateGlass,
        titleContentColor = GameCtrlPalette.TextPrimary,
        textContentColor = GameCtrlPalette.TextSecondary,
        title = { Text("Unsupported Game Key-Map") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Maps gamepad controls to standard PC keyboard/mouse inputs.", style = MaterialTheme.typography.bodySmall)
                KeyField("A Button", aKey) { aKey = it }
                KeyField("B Button", bKey) { bKey = it }
                KeyField("X Button", xKey) { xKey = it }
                KeyField("Y Button", yKey) { yKey = it }
                KeyField("LT Trigger", ltKey) { ltKey = it }
                KeyField("RT Trigger", rtKey) { rtKey = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            aKey = aKey.ifBlank { "Space" },
                            bKey = bKey.ifBlank { "Q" },
                            xKey = xKey.ifBlank { "E" },
                            yKey = yKey.ifBlank { "Shift" },
                            ltKey = ltKey.ifBlank { "Right Click" },
                            rtKey = rtKey.ifBlank { "Left Click" }
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = GameCtrlPalette.TextSecondary)
            }
        }
    )
}

@Composable
private fun KeyField(label: String, value: String, onValueChange: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, color = GameCtrlPalette.TextPrimary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(74.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = GameCtrlPalette.TextPrimary,
                unfocusedTextColor = GameCtrlPalette.TextPrimary,
                focusedBorderColor = GameCtrlPalette.AccentIndigo,
                unfocusedBorderColor = GameCtrlPalette.ControlHairlineBorder
            ),
            modifier = Modifier.weight(1f)
        )
    }
}
