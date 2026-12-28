package com.example.feature.tools.pchid

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDroidHubColors
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun TouchpadTabContent(
    state: PcHidUiState,
    accentColor: Color,
    activeKeyText: Color,
    onMove: (Int, Int) -> Unit,
    onScroll: (Int) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onTapKey: (Int) -> Unit,
    onToggleModifier: (Int) -> Unit
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    val latestOnMove by rememberUpdatedState(onMove)
    val latestOnScroll by rememberUpdatedState(onScroll)
    val latestOnLeftClick by rememberUpdatedState(onLeftClick)
    val latestOnRightClick by rememberUpdatedState(onRightClick)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Large smooth 120Hz touchpad surface
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(22.dp))
                .testTag("hid_touchpad_surface")
                .pointerInput(Unit) {
                    val sensitivity = 1.35f
                    val scrollDivisor = 26f
                    val tapMoveSlop = 14f
                    val tapMaxMillis = 230L
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startTime = System.currentTimeMillis()
                        var maxPointers = 1
                        var movedDistance = 0f
                        var accumX = 0f
                        var accumY = 0f
                        var accumScroll = 0f
                        var lastSinglePos = down.position
                        var lastTwoFingerY: Float? = null

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > maxPointers) maxPointers = pressed.size

                            if (pressed.size == 1 && maxPointers == 1) {
                                val p = pressed[0].position
                                val dx = p.x - lastSinglePos.x
                                val dy = p.y - lastSinglePos.y
                                lastSinglePos = p
                                movedDistance += abs(dx) + abs(dy)
                                accumX += dx * sensitivity
                                accumY += dy * sensitivity
                                val sendX = accumX.toInt()
                                val sendY = accumY.toInt()
                                if (sendX != 0 || sendY != 0) {
                                    accumX -= sendX
                                    accumY -= sendY
                                    latestOnMove(sendX.coerceIn(-127, 127), sendY.coerceIn(-127, 127))
                                }
                                pressed[0].consume()
                            } else if (pressed.size >= 2) {
                                val avgY = (pressed[0].position.y + pressed[1].position.y) / 2f
                                val prevY = lastTwoFingerY
                                if (prevY != null) {
                                    val dy = avgY - prevY
                                    movedDistance += abs(dy)
                                    accumScroll += dy
                                    val steps = (accumScroll / scrollDivisor).roundToInt()
                                    if (steps != 0) {
                                        accumScroll -= steps * scrollDivisor
                                        // Natural drag: dragging fingers up scrolls down (-1)
                                        latestOnScroll((-steps).coerceIn(-127, 127))
                                    }
                                }
                                lastTwoFingerY = avgY
                                pressed.forEach { it.consume() }
                            }
                        }

                        val elapsed = System.currentTimeMillis() - startTime
                        if (elapsed <= tapMaxMillis && movedDistance <= tapMoveSlop) {
                            if (maxPointers >= 2) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnRightClick()
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                latestOnLeftClick()
                            }
                        }
                    }
                }
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Slide to move",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Tap to click",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Two fingers: tap right-click • slide scroll",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textMuted
                    )
                }
            }
        }

        // Left / Right click buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onLeftClick()
                    }
                    .testTag("hid_left_click_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Left click",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onRightClick()
                    }
                    .testTag("hid_right_click_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Right click",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.textPrimary
                    )
                }
            }
        }

        // Compact QWERTY keyboard directly matching pc_control_light/dark
        CompactQwertyKeyboard(
            ctrlActive = state.hasModifier(HidReportDescriptor.MOD_LEFT_CTRL),
            accentColor = accentColor,
            activeKeyText = activeKeyText,
            onTapKey = onTapKey,
            onToggleCtrl = { onToggleModifier(HidReportDescriptor.MOD_LEFT_CTRL) }
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun CompactQwertyKeyboard(
    ctrlActive: Boolean,
    accentColor: Color,
    activeKeyText: Color,
    onTapKey: (Int) -> Unit,
    onToggleCtrl: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LetterKeyRow("QWERTYUIOP", onTapKey)
        LetterKeyRow("ASDFGHJKL", onTapKey)
        LetterKeyRow("ZXCVBNM", onTapKey)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCap(
                label = "Ctrl",
                weight = 1.2f,
                highlighted = ctrlActive,
                accentColor = accentColor,
                activeTextColor = activeKeyText,
                onClick = onToggleCtrl,
                modifier = Modifier.testTag("hid_compact_ctrl")
            )
            KeyCap(
                label = "Space",
                weight = 4.2f,
                onClick = { onTapKey(HidReportDescriptor.KEY_SPACE) },
                modifier = Modifier.testTag("hid_compact_space")
            )
            KeyIconCap(
                icon = Icons.AutoMirrored.Rounded.Backspace,
                contentDesc = "Backspace",
                weight = 1.2f,
                onClick = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
                modifier = Modifier.testTag("hid_compact_backspace")
            )
            KeyCap(
                label = "Enter",
                weight = 1.7f,
                onClick = { onTapKey(HidReportDescriptor.KEY_ENTER) },
                modifier = Modifier.testTag("hid_compact_enter")
            )
        }
    }
}

@Composable
internal fun FullKeysTabContent(
    state: PcHidUiState,
    accentColor: Color,
    activeKeyText: Color,
    onTapKey: (Int) -> Unit,
    onToggleModifier: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Modifiers row: Ctrl, Alt, Shift, Win
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCap(
                label = "Ctrl",
                weight = 1f,
                highlighted = state.hasModifier(HidReportDescriptor.MOD_LEFT_CTRL),
                accentColor = accentColor,
                activeTextColor = activeKeyText,
                onClick = { onToggleModifier(HidReportDescriptor.MOD_LEFT_CTRL) },
                modifier = Modifier.testTag("hid_mod_ctrl")
            )
            KeyCap(
                label = "Alt",
                weight = 1f,
                highlighted = state.hasModifier(HidReportDescriptor.MOD_LEFT_ALT),
                accentColor = accentColor,
                activeTextColor = activeKeyText,
                onClick = { onToggleModifier(HidReportDescriptor.MOD_LEFT_ALT) },
                modifier = Modifier.testTag("hid_mod_alt")
            )
            KeyCap(
                label = "Shift",
                weight = 1f,
                highlighted = state.hasModifier(HidReportDescriptor.MOD_LEFT_SHIFT),
                accentColor = accentColor,
                activeTextColor = activeKeyText,
                onClick = { onToggleModifier(HidReportDescriptor.MOD_LEFT_SHIFT) },
                modifier = Modifier.testTag("hid_mod_shift")
            )
            KeyCap(
                label = "Win",
                weight = 1f,
                highlighted = state.hasModifier(HidReportDescriptor.MOD_LEFT_GUI),
                accentColor = accentColor,
                activeTextColor = activeKeyText,
                onClick = { onToggleModifier(HidReportDescriptor.MOD_LEFT_GUI) },
                modifier = Modifier.testTag("hid_mod_win")
            )
        }

        // Esc + Function keys F1–F12 (horizontally scrollable for generous 48dp touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FixedKeyCap("Esc") { onTapKey(HidReportDescriptor.KEY_ESCAPE) }
            FixedKeyCap("F1") { onTapKey(HidReportDescriptor.KEY_F1) }
            FixedKeyCap("F2") { onTapKey(HidReportDescriptor.KEY_F2) }
            FixedKeyCap("F3") { onTapKey(HidReportDescriptor.KEY_F3) }
            FixedKeyCap("F4") { onTapKey(HidReportDescriptor.KEY_F4) }
            FixedKeyCap("F5") { onTapKey(HidReportDescriptor.KEY_F5) }
            FixedKeyCap("F6") { onTapKey(HidReportDescriptor.KEY_F6) }
            FixedKeyCap("F7") { onTapKey(HidReportDescriptor.KEY_F7) }
            FixedKeyCap("F8") { onTapKey(HidReportDescriptor.KEY_F8) }
            FixedKeyCap("F9") { onTapKey(HidReportDescriptor.KEY_F9) }
            FixedKeyCap("F10") { onTapKey(HidReportDescriptor.KEY_F10) }
            FixedKeyCap("F11") { onTapKey(HidReportDescriptor.KEY_F11) }
            FixedKeyCap("F12") { onTapKey(HidReportDescriptor.KEY_F12) }
        }

        // Numbers row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            "1234567890".forEach { ch ->
                KeyCap(
                    label = ch.toString(),
                    weight = 1f,
                    onClick = { onTapKey(HidReportDescriptor.usageForDigit(ch)) }
                )
            }
        }

        // QWERTY
        LetterKeyRow("QWERTYUIOP", onTapKey)
        LetterKeyRow("ASDFGHJKL", onTapKey)
        LetterKeyRow("ZXCVBNM", onTapKey)

        // Punctuation & system keys
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            KeyCap("Tab", 1.2f) { onTapKey(HidReportDescriptor.KEY_TAB) }
            KeyCap("-", 0.8f) { onTapKey(HidReportDescriptor.KEY_MINUS) }
            KeyCap("=", 0.8f) { onTapKey(HidReportDescriptor.KEY_EQUAL) }
            KeyCap("[", 0.8f) { onTapKey(HidReportDescriptor.KEY_LEFT_BRACKET) }
            KeyCap("]", 0.8f) { onTapKey(HidReportDescriptor.KEY_RIGHT_BRACKET) }
            KeyCap("/", 0.8f) { onTapKey(HidReportDescriptor.KEY_SLASH) }
            KeyCap(".", 0.8f) { onTapKey(HidReportDescriptor.KEY_PERIOD) }
            KeyCap(",", 0.8f) { onTapKey(HidReportDescriptor.KEY_COMMA) }
        }

        // Space + Backspace + Enter
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCap("Caps", 1.2f) { onTapKey(HidReportDescriptor.KEY_CAPS_LOCK) }
            KeyCap("Space", 3.2f) { onTapKey(HidReportDescriptor.KEY_SPACE) }
            KeyIconCap(
                icon = Icons.AutoMirrored.Rounded.Backspace,
                contentDesc = "Backspace",
                weight = 1.2f,
                onClick = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) }
            )
            KeyCap("Enter", 1.6f) { onTapKey(HidReportDescriptor.KEY_ENTER) }
        }

        // Navigation & Arrow Keys
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyCap("Home", 1f) { onTapKey(HidReportDescriptor.KEY_HOME) }
            KeyIconCap(Icons.Rounded.KeyboardArrowUp, "Arrow Up", 1f) { onTapKey(HidReportDescriptor.KEY_UP) }
            KeyCap("End", 1f) { onTapKey(HidReportDescriptor.KEY_END) }
            KeyCap("PgUp", 1f) { onTapKey(HidReportDescriptor.KEY_PAGE_UP) }
            KeyCap("Del", 1f) { onTapKey(HidReportDescriptor.KEY_DELETE) }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            KeyIconCap(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Arrow Left", 1f) { onTapKey(HidReportDescriptor.KEY_LEFT) }
            KeyIconCap(Icons.Rounded.KeyboardArrowDown, "Arrow Down", 1f) { onTapKey(HidReportDescriptor.KEY_DOWN) }
            KeyIconCap(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Arrow Right", 1f) { onTapKey(HidReportDescriptor.KEY_RIGHT) }
            KeyCap("PgDn", 1f) { onTapKey(HidReportDescriptor.KEY_PAGE_DOWN) }
            KeyCap("Ins", 1f) { onTapKey(HidReportDescriptor.KEY_INSERT) }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
internal fun MediaTabContent(
    accentColor: Color,
    onTapMedia: (Int) -> Unit
) {
    val palette = LocalDroidHubColors.current
    val badgeBg = accentColor.copy(alpha = if (palette.isDark) 0.16f else 0.11f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Playback",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MediaActionCard(
                icon = Icons.Rounded.SkipPrevious,
                label = "Previous",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_PREV_TRACK) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_prev")
            )
            MediaActionCard(
                icon = Icons.Rounded.PlayArrow,
                label = "Play / Pause",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_PLAY_PAUSE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_play_pause")
            )
            MediaActionCard(
                icon = Icons.Rounded.SkipNext,
                label = "Next",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_NEXT_TRACK) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_next")
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = "Volume",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MediaActionCard(
                icon = Icons.AutoMirrored.Rounded.VolumeDown,
                label = "Vol −",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_DOWN) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_vol_down")
            )
            MediaActionCard(
                icon = Icons.AutoMirrored.Rounded.VolumeOff,
                label = "Mute",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_MUTE) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_mute")
            )
            MediaActionCard(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = "Vol +",
                badgeBg = badgeBg,
                accentColor = accentColor,
                onClick = { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_UP) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("hid_media_vol_up")
            )
        }
    }
}

@Composable
private fun MediaActionCard(
    icon: ImageVector,
    label: String,
    badgeBg: Color,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .height(104.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun LetterKeyRow(
    letters: String,
    onTapKey: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        letters.forEach { ch ->
            KeyCap(
                label = ch.toString(),
                weight = 1f,
                onClick = { onTapKey(HidReportDescriptor.usageForLetter(ch)) }
            )
        }
    }
}

@Composable
private fun RowScope.KeyCap(
    label: String,
    weight: Float,
    highlighted: Boolean = false,
    accentColor: Color = Color.Unspecified,
    activeTextColor: Color = Color.White,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    val bg = if (highlighted && accentColor != Color.Unspecified) accentColor else palette.surface
    val fg = if (highlighted && accentColor != Color.Unspecified) activeTextColor else palette.textPrimary
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, if (highlighted) bg else palette.border),
        modifier = modifier
            .weight(weight)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (label.length > 1) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = if (label.length > 2) 13.sp else 15.sp
                ),
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun RowScope.KeyIconCap(
    icon: ImageVector,
    contentDesc: String,
    weight: Float,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier
            .weight(weight)
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics { contentDescription = contentDesc }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = palette.textPrimary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun FixedKeyCap(
    label: String,
    onClick: () -> Unit
) {
    val palette = LocalDroidHubColors.current
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .size(width = 52.dp, height = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textPrimary
            )
        }
    }
}
