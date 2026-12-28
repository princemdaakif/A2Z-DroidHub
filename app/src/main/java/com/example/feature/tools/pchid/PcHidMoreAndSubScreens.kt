package com.example.feature.tools.pchid

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDroidHubColors
import com.example.ui.theme.SemanticWarn
import com.example.ui.theme.SemanticWarnDark

/**
 * Screen 5 — More options: lists Screens 6-12 (hides Air mouse if device lacks gyroscope).
 */
@Composable
fun MoreOptionsScreen(
    hasGyroscope: Boolean,
    colors: PcHidVisualTokens,
    onOpenSubScreen: (PcHidSubScreen) -> Unit,
    onOpenShortcutsTab: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MoreOptionRow(
            icon = Icons.Rounded.Devices,
            title = "Swarm controller",
            subtitle = "Manage up to 5 phones synced",
            colors = colors,
            testTag = "more_swarm_controller",
            onClick = { onOpenSubScreen(PcHidSubScreen.SWARM) }
        )
        MoreOptionRow(
            icon = Icons.AutoMirrored.Rounded.Send,
            title = "Send text",
            subtitle = "Type a message on the PC",
            colors = colors,
            testTag = "more_send_text",
            onClick = { onOpenSubScreen(PcHidSubScreen.SEND_TEXT) }
        )
        MoreOptionRow(
            icon = Icons.Rounded.Dialpad,
            title = "Number pad",
            subtitle = "Fast billing entry",
            colors = colors,
            testTag = "more_number_pad",
            onClick = { onOpenSubScreen(PcHidSubScreen.NUMBER_PAD) }
        )
        MoreOptionRow(
            icon = Icons.Rounded.Apps,
            title = "Shortcuts",
            subtitle = "Windows actions",
            colors = colors,
            testTag = "more_shortcuts",
            onClick = onOpenShortcutsTab
        )
        MoreOptionRow(
            icon = Icons.Rounded.PlayArrow,
            title = "Presentation",
            subtitle = "Slides and pointer",
            colors = colors,
            testTag = "more_presentation",
            onClick = { onOpenSubScreen(PcHidSubScreen.PRESENTATION) }
        )
        if (hasGyroscope) {
            MoreOptionRow(
                icon = Icons.Rounded.RadioButtonChecked,
                title = "Air mouse",
                subtitle = "Move the phone to point",
                colors = colors,
                testTag = "more_air_mouse",
                onClick = { onOpenSubScreen(PcHidSubScreen.AIR_MOUSE) }
            )
        }
        MoreOptionRow(
            icon = Icons.Rounded.PowerSettingsNew,
            title = "Lock or sleep PC",
            subtitle = "Asks before sleep",
            colors = colors,
            testTag = "more_lock_sleep",
            onClick = { onOpenSubScreen(PcHidSubScreen.LOCK_SLEEP) }
        )
        MoreOptionRow(
            icon = Icons.Rounded.Star,
            title = "My buttons",
            subtitle = "Make your own shortcuts",
            colors = colors,
            testTag = "more_my_buttons",
            onClick = { onOpenSubScreen(PcHidSubScreen.MY_BUTTONS) }
        )
        MoreOptionRow(
            icon = Icons.Rounded.Settings,
            title = "Settings",
            subtitle = "Speed, scroll, vibration",
            colors = colors,
            testTag = "more_settings",
            onClick = { onOpenSubScreen(PcHidSubScreen.SETTINGS) }
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MoreOptionRow(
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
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
 * Screen 6 — Number pad: Num / * -, 7 8 9 +, 4 5 6 Backspace, 1 2 3 Tab, wide 0 . Enter.
 */
@Composable
fun NumberPadScreen(
    numLockState: Boolean?,
    vibrate: Boolean,
    colors: PcHidVisualTokens,
    onPressKey: (Int) -> Unit,
    onReleaseKey: (Int) -> Unit,
    onTapKey: (Int) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isShortScreen = maxHeight < 420.dp
        val rootModifier = if (isShortScreen) {
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        } else {
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        }
        Column(
            modifier = rootModifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val numLockLabel = when (numLockState) {
                true -> "Num Lock: On"
                false -> "Num Lock: Off"
                null -> null
            }
            if (numLockLabel != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (numLockState == true) colors.primarySoftBg else colors.cardBg,
                    border = BorderStroke(1.dp, if (numLockState == true) colors.primary else colors.cardBorder),
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("numpad_numlock_badge")
                ) {
                    Text(
                        text = numLockLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (numLockState == true) colors.primary else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            val gridModifier = if (isShortScreen) {
                Modifier.fillMaxWidth()
            } else {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            }

            Column(
                modifier = gridModifier,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val rowModifier = if (isShortScreen) {
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                }
                // Row 1: Num / * -
                Row(
                    modifier = rowModifier,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                NumpadKey(
                    label = "Num",
                    usage = HidReportDescriptor.KEY_NUM_LOCK,
                    selected = numLockState == true,
                    colors = colors,
                    vibrate = vibrate,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                    onPress = onPressKey,
                    onRelease = onReleaseKey,
                    onRepeat = onTapKey
                )
                NumpadKey("/", HidReportDescriptor.KEY_KP_DIVIDE, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("*", HidReportDescriptor.KEY_KP_MULTIPLY, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("-", HidReportDescriptor.KEY_KP_MINUS, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
            }
            // Row 2: 7 8 9 +
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NumpadKey("7", HidReportDescriptor.KEY_KP_7, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("8", HidReportDescriptor.KEY_KP_8, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("9", HidReportDescriptor.KEY_KP_9, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("+", HidReportDescriptor.KEY_KP_PLUS, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
            }
            // Row 3: 4 5 6 Backspace
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NumpadKey("4", HidReportDescriptor.KEY_KP_4, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("5", HidReportDescriptor.KEY_KP_5, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("6", HidReportDescriptor.KEY_KP_6, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                RaisedKeyCap(
                    colors = colors,
                    cornerRadius = 16.dp,
                    vibrateOnTap = vibrate,
                    repeatable = true,
                    onPress = { onPressKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("numpad_backspace")
                ) { tint ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Backspace",
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            // Row 4: 1 2 3 Tab
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NumpadKey("1", HidReportDescriptor.KEY_KP_1, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("2", HidReportDescriptor.KEY_KP_2, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("3", HidReportDescriptor.KEY_KP_3, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey("Tab", HidReportDescriptor.KEY_TAB, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
            }
            // Row 5: wide 0, ., Enter (blue)
            Row(
                modifier = rowModifier,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NumpadKey("0", HidReportDescriptor.KEY_KP_0, false, colors, vibrate, Modifier.weight(2.05f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                NumpadKey(".", HidReportDescriptor.KEY_KP_DOT, false, colors, vibrate, Modifier.weight(1f).fillMaxSize(), onPressKey, onReleaseKey, onTapKey)
                RaisedKeyCap(
                    colors = colors,
                    accentFill = true,
                    cornerRadius = 16.dp,
                    vibrateOnTap = vibrate,
                    onPress = { onPressKey(HidReportDescriptor.KEY_KP_ENTER) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_KP_ENTER) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("numpad_enter")
                ) { tint ->
                    Text(
                        text = "Enter",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = tint
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun NumpadKey(
    label: String,
    usage: Int,
    selected: Boolean,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier,
    onPress: (Int) -> Unit,
    onRelease: (Int) -> Unit,
    onRepeat: (Int) -> Unit
) {
    RaisedKeyCap(
        colors = colors,
        selected = selected,
        cornerRadius = 16.dp,
        vibrateOnTap = vibrate,
        repeatable = usage != HidReportDescriptor.KEY_NUM_LOCK,
        onPress = { onPress(usage) },
        onRelease = { onRelease(usage) },
        onRepeat = { onRepeat(usage) },
        modifier = modifier.testTag("numpad_$label")
    ) { tint ->
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = if (label.length > 2) 15.sp else 20.sp
            ),
            color = tint
        )
    }
}

/**
 * Screen 7 — Send text: ephemeral local draft only (never logged or saved),
 * warns about non-US characters, supports clipboard paste and Enter toggle.
 */
@Composable
fun SendTextScreen(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onSendText: (String) -> Unit,
    onCancelSend: () -> Unit,
    onTogglePressEnter: (Boolean) -> Unit
) {
    val palette = LocalDroidHubColors.current
    val warnColor = if (palette.isDark) SemanticWarnDark else SemanticWarn
    val clipboardManager = LocalClipboardManager.current
    var draftText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            draftText = ""
            onCancelSend()
        }
    }

    val unsupportedChars = remember(draftText) {
        HidReportDescriptor.findUnsupportedUsChars(draftText)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = draftText,
            onValueChange = { draftText = it },
            placeholder = {
                Text(
                    text = "Type or paste text here",
                    color = colors.textSecondary
                )
            },
            shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.cardBg,
                unfocusedContainerColor = colors.cardBg,
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.cardBorder,
                focusedTextColor = colors.textPrimary,
                unfocusedTextColor = colors.textPrimary
            ),
            minLines = 6,
            maxLines = 9,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("send_text_field")
        )

        if (unsupportedChars.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = warnColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, warnColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("send_text_unsupported_warn")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = warnColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Some characters aren't supported on US keyboard layout (${unsupportedChars.joinToString(" ")}) and will be skipped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textPrimary
                    )
                }
            }
        }

        Button(
            onClick = {
                if (state.isSendingText) {
                    onCancelSend()
                } else if (draftText.isNotEmpty()) {
                    val toSend = draftText
                    draftText = ""
                    onSendText(toSend)
                }
            },
            enabled = state.isSendingText || draftText.isNotEmpty(),
            shape = RoundedCornerShape(26.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary,
                disabledContainerColor = colors.cardBorder,
                disabledContentColor = colors.textSecondary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("send_text_submit_btn")
        ) {
            Text(
                text = if (state.isSendingText) "Stop typing" else "Type on PC",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
            )
        }

        Surface(
            shape = RoundedCornerShape(26.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(26.dp))
                .clickable {
                    val clip = clipboardManager.getText()?.text.orEmpty()
                    if (clip.isNotEmpty()) {
                        draftText = if (draftText.isEmpty()) clip else "$draftText$clip"
                    }
                }
                .testTag("send_text_paste_btn")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Paste from phone",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Keyboard,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Press Enter after sending",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Useful for chat and search",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = state.settings.pressEnterAfterSending,
                    onCheckedChange = onTogglePressEnter
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Make sure the PC cursor is in a text box. English US keyboard layout works best. Typed text is never saved or logged.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

/**
 * Screen 8 — Presentation: live timer, big Next slide, Previous, Start/Pause, Black screen,
 * End, and Hold for pointer (tracks gyroscope tilt when available + finger movement).
 */
@Composable
fun PresentationScreen(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onTapKey: (Int) -> Unit,
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onMovePointer: (Float, Float) -> Unit,
    onMotionEnd: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vibrate = state.settings.vibrateOnTap
    var pointerHeld by remember { mutableStateOf(false) }

    GyroscopePointerEffect(
        enabled = pointerHeld && state.hasGyroscope,
        context = context,
        scrollMode = false,
        biasX = 0f,
        biasY = 0f,
        biasZ = 0f,
        onBiasSampled = { _, _, _ -> },
        onMove = onMovePointer,
        onScroll = {}
    )

    val mins = state.presentationTimerSeconds / 60
    val secs = state.presentationTimerSeconds % 60
    val timerText = "%02d:%02d".format(mins, secs)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .clickable(enabled = !state.presentationTimerRunning && state.presentationTimerSeconds > 0L) {
                    onResetTimer()
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = timerText,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp
                    ),
                    color = colors.textPrimary
                )
                Text(
                    text = if (!state.presentationTimerRunning && state.presentationTimerSeconds > 0L) {
                        "Timer (tap to reset)"
                    } else {
                        "Timer"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }

        // Next slide primary button
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.primary,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .clickable {
                    if (vibrate) haptic.performLightTapIfEnabled(true)
                    onTapKey(HidReportDescriptor.KEY_RIGHT)
                }
                .testTag("pres_next_slide")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "Next slide ▶",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.onPrimary
                )
            }
        }

        // Previous slide card
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable {
                    if (vibrate) haptic.performLightTapIfEnabled(true)
                    onTapKey(HidReportDescriptor.KEY_LEFT)
                }
                .testTag("pres_prev_slide")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "◀ Previous",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary
                )
            }
        }

        // Start / Black screen / End row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PresentationActionPill(
                label = if (state.presentationTimerRunning) "Pause" else "Start",
                colors = colors,
                vibrate = vibrate,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pres_timer_toggle"),
                onClick = onToggleTimer
            )
            PresentationActionPill(
                label = "Black screen",
                colors = colors,
                vibrate = vibrate,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pres_black_screen"),
                onClick = { onTapKey(HidReportDescriptor.usageForLetter('B')) }
            )
            PresentationActionPill(
                label = "End",
                colors = colors,
                vibrate = vibrate,
                modifier = Modifier
                    .weight(1f)
                    .testTag("pres_end"),
                onClick = { onTapKey(HidReportDescriptor.KEY_ESCAPE) }
            )
        }

        // Hold for pointer
        val currentMove by rememberUpdatedState(onMovePointer)
        val currentEnd by rememberUpdatedState(onMotionEnd)
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = if (pointerHeld) colors.primarySoftBg else colors.primary,
            border = if (pointerHeld) BorderStroke(1.5.dp, colors.primary) else null,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(26.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pointerHeld = true
                        if (vibrate) haptic.performLightTapIfEnabled(true)
                        try {
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.pressed } ?: break
                                val d = ch.position - ch.previousPosition
                                if (d.x != 0f || d.y != 0f) {
                                    currentMove(d.x * 1.4f, d.y * 1.4f)
                                }
                                ch.consume()
                            }
                        } finally {
                            pointerHeld = false
                            currentEnd()
                        }
                    }
                }
                .testTag("pres_hold_pointer")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = if (pointerHeld) "Moving pointer..." else "Hold for pointer",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (pointerHeld) colors.primary else colors.onPrimary
                )
            }
        }
    }
}

@Composable
private fun PresentationActionPill(
    label: String,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                onClick()
            }
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Screen 9 — Air mouse: gyroscope pointer movement while Hold is pressed, Recentre calibration,
 * Left/Right clicks, and Scroll mode toggle.
 */
@Composable
fun AirMouseScreen(
    vibrate: Boolean,
    colors: PcHidVisualTokens,
    onMovePointer: (Float, Float) -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onMotionEnd: () -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var isHolding by remember { mutableStateOf(false) }
    var scrollMode by remember { mutableStateOf(false) }
    var recentreRequested by remember { mutableStateOf(false) }
    var biasX by remember { mutableFloatStateOf(0f) }
    var biasZ by remember { mutableFloatStateOf(0f) }

    GyroscopePointerEffect(
        enabled = isHolding,
        context = context,
        scrollMode = scrollMode,
        biasX = biasX,
        biasY = 0f,
        biasZ = biasZ,
        onBiasSampled = { x, _, z ->
            if (recentreRequested) {
                biasX = x
                biasZ = z
                recentreRequested = false
            }
        },
        onMove = onMovePointer,
        onScroll = onScrollSmooth
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(Modifier.height(12.dp))

        // Concentric circle with Hold target
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(218.dp)
                .clip(CircleShape)
                .background(colors.cardBg)
                .border(1.dp, colors.cardBorder, CircleShape)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(if (isHolding) colors.primarySoftBg else colors.primary)
                    .border(
                        width = if (isHolding) 2.dp else 0.dp,
                        color = if (isHolding) colors.primary else Color.Transparent,
                        shape = CircleShape
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            isHolding = true
                            if (vibrate) haptic.performLightTapIfEnabled(true)
                            try {
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.none { it.pressed }) break
                                }
                            } finally {
                                isHolding = false
                                onMotionEnd()
                            }
                        }
                    }
                    .testTag("air_mouse_hold_btn")
            ) {
                Text(
                    text = if (isHolding) "Active" else "Hold",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (isHolding) colors.primary else colors.onPrimary
                )
            }
        }

        Text(
            text = when {
                isHolding && scrollMode -> "Tilt up/down to scroll"
                isHolding -> "Move your phone to point"
                else -> "Hold and move your phone"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isHolding) colors.primary else colors.textSecondary
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AirMouseActionButton("Left click", false, colors, vibrate, Modifier.weight(1f), onLeftClick)
                AirMouseActionButton("Right click", false, colors, vibrate, Modifier.weight(1f), onRightClick)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AirMouseActionButton("Recentre", false, colors, vibrate, Modifier.weight(1f)) {
                    recentreRequested = true
                    biasX = 0f
                    biasZ = 0f
                    onMotionEnd()
                }
                AirMouseActionButton("Scroll", scrollMode, colors, vibrate, Modifier.weight(1f)) {
                    scrollMode = !scrollMode
                }
            }
        }
    }
}

@Composable
private fun AirMouseActionButton(
    label: String,
    active: Boolean,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (active) colors.primarySoftBg else colors.cardBg,
        border = BorderStroke(1.dp, if (active) colors.primary else colors.cardBorder),
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                onClick()
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (active) colors.primary else colors.textPrimary
            )
        }
    }
}

@Composable
private fun GyroscopePointerEffect(
    enabled: Boolean,
    context: Context,
    scrollMode: Boolean,
    biasX: Float,
    biasY: Float,
    biasZ: Float,
    onBiasSampled: (Float, Float, Float) -> Unit,
    onMove: (Float, Float) -> Unit,
    onScroll: (Float) -> Unit
) {
    val currentMove by rememberUpdatedState(onMove)
    val currentScroll by rememberUpdatedState(onScroll)
    val currentBiasSampled by rememberUpdatedState(onBiasSampled)
    val currentScrollMode by rememberUpdatedState(scrollMode)
    val currentBiasX by rememberUpdatedState(biasX)
    val currentBiasZ by rememberUpdatedState(biasZ)
    val rotation = LocalView.current.display?.rotation ?: android.view.Surface.ROTATION_0
    val currentRotation by rememberUpdatedState(rotation)

    DisposableEffect(enabled) {
        if (!enabled) return@DisposableEffect onDispose {}
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val gyro = manager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
        if (manager == null || gyro == null) return@DisposableEffect onDispose {}

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = event.values.getOrNull(0) ?: 0f
                val gy = event.values.getOrNull(1) ?: 0f
                val gz = event.values.getOrNull(2) ?: 0f
                currentBiasSampled(gx, gy, gz)
                val adjX = gx - currentBiasX
                val adjZ = gz - currentBiasZ
                // Remap pitch/yaw axes according to current display rotation for portrait & landscape
                val (pitchRate, yawRate) = when (currentRotation) {
                    android.view.Surface.ROTATION_90 -> -gy to adjZ
                    android.view.Surface.ROTATION_180 -> -adjX to -adjZ
                    android.view.Surface.ROTATION_270 -> gy to adjZ
                    else -> adjX to adjZ
                }
                if (currentScrollMode) {
                    currentScroll(pitchRate * 16f)
                } else {
                    currentMove(-yawRate * 10.5f, -pitchRate * 10.5f)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        manager.registerListener(listener, gyro, SensorManager.SENSOR_DELAY_GAME)
        onDispose {
            manager.unregisterListener(listener)
        }
    }
}
