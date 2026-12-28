package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.UUID

/**
 * Screen 10 — Lock or sleep PC: Lock PC (Win+L), Sleep (asks confirmation),
 * Show desktop (Win+D), Close window (Alt+F4, asks confirmation).
 */
@Composable
fun LockOrSleepScreen(
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    onTapShortcut: (Int, Int) -> Unit,
    onConfirmSleep: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pendingConfirmAction by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PowerActionRow(
            icon = Icons.Rounded.Lock,
            title = "Lock PC",
            subtitle = "Win + L",
            colors = colors,
            testTag = "power_lock_pc",
            onClick = {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('L'))
            }
        )
        PowerActionRow(
            icon = Icons.Rounded.Brightness3,
            title = "Sleep",
            subtitle = "Asks before sleep",
            colors = colors,
            testTag = "power_sleep_pc",
            onClick = {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                pendingConfirmAction = "sleep"
            }
        )
        PowerActionRow(
            icon = Icons.Rounded.DesktopWindows,
            title = "Show desktop",
            subtitle = "Hide all windows",
            colors = colors,
            testTag = "power_show_desktop",
            onClick = {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('D'))
            }
        )
        PowerActionRow(
            icon = Icons.Rounded.Close,
            title = "Close window",
            subtitle = "Alt + F4, asks first",
            colors = colors,
            testTag = "power_close_window",
            onClick = {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                pendingConfirmAction = "close"
            }
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Sleep uses the Windows power menu and may not work on every PC. A sleeping PC may need its own power button.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(14.dp)
            )
        }
    }

    pendingConfirmAction?.let { action ->
        val isSleep = action == "sleep"
        AlertDialog(
            onDismissRequest = { pendingConfirmAction = null },
            title = {
                Text(if (isSleep) "Put PC to sleep?" else "Close active window?")
            },
            text = {
                Text(
                    if (isSleep) {
                        "This sends Win + X, U, S to put your Windows PC to sleep. Unsaved work could remain open until wake."
                    } else {
                        "This sends Alt + F4 to close the focused window on your PC."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmAction = null
                        if (isSleep) {
                            onConfirmSleep()
                        } else {
                            onTapShortcut(HidReportDescriptor.MOD_LEFT_ALT, HidReportDescriptor.KEY_F4)
                        }
                    }
                ) {
                    Text(if (isSleep) "Sleep PC" else "Close window")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmAction = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PowerActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: PcHidVisualTokens,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primarySoftBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.textSecondary
            )
        }
    }
}

/**
 * Screen 11 — My buttons: 2-column custom shortcut cards (long-press to edit/delete),
 * + Add button dialog, saved locally on the phone.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyButtonsScreen(
    buttons: List<CustomHidButton>,
    vibrate: Boolean,
    colors: PcHidVisualTokens,
    onTriggerButton: (CustomHidButton) -> Unit,
    onSaveButton: (CustomHidButton) -> Unit,
    onDeleteButton: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var editingButton by remember { mutableStateOf<CustomHidButton?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val rows = buttons.chunked(2)
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { btn ->
                    val (bg, border, textCol) = resolveCustomButtonPalette(btn.color, colors)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = bg,
                        border = BorderStroke(1.dp, border),
                        modifier = Modifier
                            .weight(1f)
                            .height(82.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .combinedClickable(
                                onClick = {
                                    if (vibrate) haptic.performLightTapIfEnabled(true)
                                    onTriggerButton(btn)
                                },
                                onLongClick = {
                                    editingButton = btn
                                }
                            )
                            .testTag("custom_btn_${btn.id}")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = btn.name,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = textCol,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        Button(
            onClick = { creatingNew = true },
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("my_buttons_add_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Add button",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        Text(
            text = "Choose keys, a name and a colour. Hold a button to edit.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(Modifier.height(8.dp))
    }

    if (creatingNew || editingButton != null) {
        EditCustomButtonDialog(
            initial = editingButton,
            colors = colors,
            onDismiss = {
                creatingNew = false
                editingButton = null
            },
            onSave = { saved ->
                onSaveButton(saved)
                creatingNew = false
                editingButton = null
            },
            onDelete = editingButton?.let { existing ->
                {
                    onDeleteButton(existing.id)
                    editingButton = null
                }
            }
        )
    }
}

private fun resolveCustomButtonPalette(
    choice: CustomButtonColor,
    colors: PcHidVisualTokens
): Triple<Color, Color, Color> = when (choice) {
    CustomButtonColor.CARD -> Triple(colors.cardBg, colors.cardBorder, colors.textPrimary)
    CustomButtonColor.BLUE -> Triple(
        colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
        colors.primary.copy(alpha = 0.55f),
        colors.primary
    )
    CustomButtonColor.TEAL -> {
        val c = if (colors.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
        Triple(c.copy(alpha = 0.14f), c.copy(alpha = 0.45f), c)
    }
    CustomButtonColor.AMBER -> {
        val c = if (colors.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        Triple(c.copy(alpha = 0.14f), c.copy(alpha = 0.45f), c)
    }
    CustomButtonColor.ROSE -> {
        val c = if (colors.isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
        Triple(c.copy(alpha = 0.14f), c.copy(alpha = 0.45f), c)
    }
}

private data class ShortcutTargetOption(
    val label: String,
    val keyUsage: Int = 0,
    val consumerUsage: Int = 0
)

private val availableShortcutTargets = buildList {
    ('A'..'Z').forEach { ch ->
        add(ShortcutTargetOption(ch.toString(), keyUsage = HidReportDescriptor.usageForLetter(ch)))
    }
    (1..12).forEach { n ->
        add(ShortcutTargetOption("F$n", keyUsage = HidReportDescriptor.KEY_F1 + (n - 1)))
    }
    add(ShortcutTargetOption("Enter", keyUsage = HidReportDescriptor.KEY_ENTER))
    add(ShortcutTargetOption("Tab", keyUsage = HidReportDescriptor.KEY_TAB))
    add(ShortcutTargetOption("Space", keyUsage = HidReportDescriptor.KEY_SPACE))
    add(ShortcutTargetOption("Esc", keyUsage = HidReportDescriptor.KEY_ESCAPE))
    add(ShortcutTargetOption("Del", keyUsage = HidReportDescriptor.KEY_DELETE))
    add(ShortcutTargetOption("PrtSc", keyUsage = HidReportDescriptor.KEY_PRINT_SCREEN))
    add(ShortcutTargetOption("Calc", consumerUsage = HidReportDescriptor.CONSUMER_CALCULATOR))
    add(ShortcutTargetOption("Play", consumerUsage = HidReportDescriptor.MEDIA_PLAY_PAUSE))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditCustomButtonDialog(
    initial: CustomHidButton?,
    colors: PcHidVisualTokens,
    onDismiss: () -> Unit,
    onSave: (CustomHidButton) -> Unit,
    onDelete: (() -> Unit)?
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var mods by remember { mutableIntStateOf(initial?.modifiers ?: HidReportDescriptor.MOD_LEFT_CTRL) }
    var colorChoice by remember { mutableStateOf(initial?.color ?: CustomButtonColor.CARD) }
    val initialIdx = remember(initial) {
        val idx = availableShortcutTargets.indexOfFirst { opt ->
            (initial?.consumerUsage ?: 0) != 0 && opt.consumerUsage == initial?.consumerUsage ||
                (initial?.keyUsage ?: 0) != 0 && opt.keyUsage == initial?.keyUsage
        }
        if (idx >= 0) idx else 0
    }
    var selectedTargetIndex by remember { mutableIntStateOf(initialIdx) }
    val chosenTarget = availableShortcutTargets[selectedTargetIndex]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add button" else "Edit button") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 28) name = it },
                    label = { Text("Button name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Colour", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CustomButtonColor.entries.forEach { option ->
                        val (_, border, dotColor) = resolveCustomButtonPalette(option, colors)
                        val selected = colorChoice == option
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (option == CustomButtonColor.CARD) colors.cardBorder else dotColor)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) colors.textPrimary else border,
                                    shape = CircleShape
                                )
                                .clickable { colorChoice = option }
                        )
                    }
                }

                if (chosenTarget.consumerUsage == 0) {
                    Text("Modifier keys", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "Ctrl" to HidReportDescriptor.MOD_LEFT_CTRL,
                            "Shift" to HidReportDescriptor.MOD_LEFT_SHIFT,
                            "Alt" to HidReportDescriptor.MOD_LEFT_ALT,
                            "Win" to HidReportDescriptor.MOD_LEFT_GUI
                        ).forEach { (label, mask) ->
                            FilterChip(
                                selected = (mods and mask) != 0,
                                onClick = { mods = mods xor mask },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Text("Target key", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    availableShortcutTargets.forEachIndexed { idx, opt ->
                        FilterChip(
                            selected = idx == selectedTargetIndex,
                            onClick = { selectedTargetIndex = idx },
                            label = { Text(opt.label) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.trim().isNotEmpty(),
                onClick = {
                    val trimmed = name.trim()
                    onSave(
                        CustomHidButton(
                            id = initial?.id ?: UUID.randomUUID().toString(),
                            name = trimmed,
                            modifiers = if (chosenTarget.consumerUsage != 0) 0 else mods,
                            keyUsage = chosenTarget.keyUsage,
                            consumerUsage = chosenTarget.consumerUsage,
                            color = colorChoice
                        )
                    )
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

/**
 * Screen 12 — Settings: Pointer speed, Scroll speed, Natural scrolling, Vibrate on tap,
 * Keep screen on, Left-handed mouse, Auto connect.
 */
@Composable
fun PcHidSettingsScreen(
    settings: PcHidSettings,
    colors: PcHidVisualTokens,
    onUpdateSettings: ((PcHidSettings) -> PcHidSettings) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Pointer speed",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "%.1fx".format(settings.pointerSpeed),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
                Slider(
                    value = settings.pointerSpeed,
                    onValueChange = { v -> onUpdateSettings { it.copy(pointerSpeed = v) } },
                    valueRange = 0.5f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.cardBorder
                    ),
                    modifier = Modifier.testTag("settings_pointer_slider")
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Scroll speed",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "%.1fx".format(settings.scrollSpeed),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                }
                Slider(
                    value = settings.scrollSpeed,
                    onValueChange = { v -> onUpdateSettings { it.copy(scrollSpeed = v) } },
                    valueRange = 0.5f..2.5f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.cardBorder
                    ),
                    modifier = Modifier.testTag("settings_scroll_slider")
                )
            }
        }

        SettingsSwitchCard(
            icon = Icons.Rounded.SwapVert,
            title = "Natural scrolling",
            subtitle = "Like a phone",
            checked = settings.naturalScrolling,
            colors = colors,
            testTag = "settings_natural_scroll",
            onCheckedChange = { on -> onUpdateSettings { it.copy(naturalScrolling = on) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.Vibration,
            title = "Vibrate on tap",
            subtitle = "Key feedback",
            checked = settings.vibrateOnTap,
            colors = colors,
            testTag = "settings_vibrate",
            onCheckedChange = { on -> onUpdateSettings { it.copy(vibrateOnTap = on) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.WbSunny,
            title = "Keep screen on",
            subtitle = "While connected",
            checked = settings.keepScreenOn,
            colors = colors,
            testTag = "settings_keep_screen_on",
            onCheckedChange = { on -> onUpdateSettings { it.copy(keepScreenOn = on) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.SwapHoriz,
            title = "Left-handed mouse",
            subtitle = "Swap buttons",
            checked = settings.leftHandedMouse,
            colors = colors,
            testTag = "settings_left_handed",
            onCheckedChange = { on -> onUpdateSettings { it.copy(leftHandedMouse = on) } }
        )
        SettingsSwitchCard(
            icon = Icons.Rounded.NearMe,
            title = "Auto connect",
            subtitle = "Last used computer",
            checked = settings.autoConnect,
            colors = colors,
            testTag = "settings_auto_connect",
            onCheckedChange = { on -> onUpdateSettings { it.copy(autoConnect = on) } }
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SettingsSwitchCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: PcHidVisualTokens,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.primarySoftBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag)
            )
        }
    }
}
