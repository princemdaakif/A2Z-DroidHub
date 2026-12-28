package com.example.feature.tools.pchid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Screen 2 — Mouse: Trackpad with multi-touch (move, tap click, tap-and-hold drag,
 * two-finger right click, two-finger scroll, pinch zoom), vertical scroll strip,
 * split Left/Right buttons (honoring left-handed mode), and phone keyboard IME bar.
 */
@Composable
fun MouseTabContent(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onMoveScaled: (Float, Float) -> Unit,
    onMotionEnd: () -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onScrollStep: (Int) -> Unit,
    onZoomWheel: (Int) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onMouseButtonDown: (Int) -> Unit,
    onMouseButtonUp: (Int) -> Unit,
    onTypeTextChunk: (String) -> Unit,
    onTapKey: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val vibrate = state.settings.vibrateOnTap
    var isDragHolding by remember { mutableStateOf(false) }

    val currentMove by rememberUpdatedState(onMoveScaled)
    val currentMotionEnd by rememberUpdatedState(onMotionEnd)
    val currentScrollSmooth by rememberUpdatedState(onScrollSmooth)
    val currentZoomWheel by rememberUpdatedState(onZoomWheel)
    val currentLeftClick by rememberUpdatedState(onLeftClick)
    val currentRightClick by rememberUpdatedState(onRightClick)
    val currentBtnDown by rememberUpdatedState(onMouseButtonDown)
    val currentBtnUp by rememberUpdatedState(onMouseButtonUp)
    val currentVibrate by rememberUpdatedState(vibrate)

    DisposableEffect(Unit) {
        onDispose {
            if (isDragHolding) {
                currentBtnUp(HidReportDescriptor.MOUSE_LEFT)
                isDragHolding = false
            }
            currentMotionEnd()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.cardBg,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .heightIn(min = 210.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    // Main trackpad surface
                    var lastTapUpMs by remember { mutableLongStateOf(0L) }
                    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val nowMs = System.currentTimeMillis()
                                    val startPos = firstDown.position
                                    val isDoubleTapHold =
                                        (nowMs - lastTapUpMs) <= 270L &&
                                            hypot(startPos.x - lastTapPos.x, startPos.y - lastTapPos.y) <= 72f

                                    if (isDoubleTapHold) {
                                        isDragHolding = true
                                        currentBtnDown(HidReportDescriptor.MOUSE_LEFT)
                                        if (currentVibrate) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    }

                                    var twoFingerUsed = false
                                    var totalSingleMovePx = 0f
                                    var totalTwoFingerMovePx = 0f
                                    var pinchAccum = 0f
                                    var prevSpan = 0f
                                    var prevCentroid: Offset? = null
                                    firstDown.consume()

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val pressed = event.changes.filter { it.pressed }
                                            if (pressed.isEmpty()) break

                                            if (pressed.size >= 2) {
                                                if (!twoFingerUsed) {
                                                    twoFingerUsed = true
                                                    if (isDragHolding) {
                                                        currentBtnUp(HidReportDescriptor.MOUSE_LEFT)
                                                        isDragHolding = false
                                                    }
                                                }
                                                val p0 = pressed[0].position
                                                val p1 = pressed[1].position
                                                val centroid = Offset((p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f)
                                                val span = hypot(p1.x - p0.x, p1.y - p0.y)

                                                val cPrev = prevCentroid
                                                if (cPrev != null && prevSpan > 0f) {
                                                    val dy = centroid.y - cPrev.y
                                                    val dx = centroid.x - cPrev.x
                                                    totalTwoFingerMovePx += hypot(dx, dy)
                                                    val dSpan = span - prevSpan
                                                    pinchAccum += dSpan
                                                    if (abs(pinchAccum) > 36f && abs(dSpan) > abs(dy) * 1.1f) {
                                                        currentZoomWheel(if (pinchAccum > 0f) 1 else -1)
                                                        pinchAccum = 0f
                                                    } else if (abs(dy) > 0.6f) {
                                                        currentScrollSmooth(dy)
                                                    }
                                                }
                                                prevCentroid = centroid
                                                prevSpan = span
                                            } else {
                                                prevCentroid = null
                                                prevSpan = 0f
                                                if (!twoFingerUsed) {
                                                    val ch = pressed.first()
                                                    val dx = ch.position.x - ch.previousPosition.x
                                                    val dy = ch.position.y - ch.previousPosition.y
                                                    totalSingleMovePx += hypot(dx, dy)
                                                    if (dx != 0f || dy != 0f) {
                                                        currentMove(dx * 1.25f, dy * 1.25f)
                                                    }
                                                }
                                            }
                                            pressed.forEach { it.consume() }
                                        }

                                        val upMs = System.currentTimeMillis()
                                        val duration = upMs - nowMs
                                        if (isDragHolding) {
                                            // Double-tap-and-hold drag finished on release.
                                            lastTapUpMs = 0L
                                        } else if (twoFingerUsed) {
                                            if (totalTwoFingerMovePx < 24f && duration < 280L) {
                                                if (currentVibrate) haptic.performLightTapIfEnabled(true)
                                                currentRightClick()
                                            }
                                        } else if (totalSingleMovePx < 20f && duration < 250L) {
                                            if (currentVibrate) haptic.performLightTapIfEnabled(true)
                                            currentLeftClick()
                                            lastTapUpMs = upMs
                                            lastTapPos = startPos
                                        }
                                    } finally {
                                        if (isDragHolding) {
                                            currentBtnUp(HidReportDescriptor.MOUSE_LEFT)
                                            isDragHolding = false
                                        }
                                        currentMotionEnd()
                                    }
                                }
                            }
                            .testTag("pc_hid_trackpad")
                    ) {
                        Text(
                            text = if (isDragHolding) "Dragging..." else "Slide to move, tap to click",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isDragHolding) colors.primary else colors.textSecondary
                        )
                    }

                    // Dashed divider + vertical Scroll strip (48.dp+ touch target)
                    val dividerColor = colors.cardBorder
                    Canvas(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .padding(vertical = 10.dp)
                    ) {
                        drawLine(
                            color = dividerColor,
                            start = Offset(0f, 0f),
                            end = Offset(0f, size.height),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                        )
                    }

                    VerticalScrollStrip(
                        colors = colors,
                        vibrate = vibrate,
                        onScrollStep = onScrollStep,
                        onScrollSmooth = onScrollSmooth,
                        onScrollEnd = onMotionEnd
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.cardBorder)
                )

                // Split Left / Right buttons (honors Left-handed mouse setting)
                val primaryMask = if (state.settings.leftHandedMouse) {
                    HidReportDescriptor.MOUSE_RIGHT
                } else {
                    HidReportDescriptor.MOUSE_LEFT
                }
                val secondaryMask = if (state.settings.leftHandedMouse) {
                    HidReportDescriptor.MOUSE_LEFT
                } else {
                    HidReportDescriptor.MOUSE_RIGHT
                }
                val primaryLabel = if (state.settings.leftHandedMouse) "Right" else "Left"
                val secondaryLabel = if (state.settings.leftHandedMouse) "Left" else "Right"

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    MouseSplitButton(
                        label = primaryLabel,
                        colors = colors,
                        vibrate = vibrate,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("mouse_left_btn"),
                        onDown = { onMouseButtonDown(primaryMask) },
                        onUp = { onMouseButtonUp(primaryMask) }
                    )
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(colors.cardBorder)
                    )
                    MouseSplitButton(
                        label = secondaryLabel,
                        colors = colors,
                        vibrate = vibrate,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("mouse_right_btn"),
                        onDown = { onMouseButtonDown(secondaryMask) },
                        onUp = { onMouseButtonUp(secondaryMask) }
                    )
                }
            }
        }

        PhoneKeyboardImeBar(
            placeholder = "Tap to type with your phone keyboard",
            colors = colors,
            onTypeTextChunk = onTypeTextChunk,
            onBackspace = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
            onEnter = { onTapKey(HidReportDescriptor.KEY_ENTER) }
        )
    }
}

@Composable
private fun VerticalScrollStrip(
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    onScrollStep: (Int) -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onScrollEnd: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentScrollStep by rememberUpdatedState(onScrollStep)

    Column(
        modifier = Modifier
            .width(50.dp)
            .fillMaxHeight()
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        if (vibrate) haptic.performLightTapIfEnabled(true)
                        currentScrollStep(2)
                        val job = scope.launch {
                            delay(280L)
                            while (isActive) {
                                currentScrollStep(1)
                                delay(65L)
                            }
                        }
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            job.cancel()
                        }
                    }
                }
                .testTag("mouse_scroll_up_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDropUp,
                contentDescription = "Scroll up",
                tint = colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(48.dp)
                .weight(1f)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = { onScrollEnd() },
                        onDragCancel = { onScrollEnd() }
                    ) { _, dragAmount ->
                        onScrollSmooth(dragAmount)
                    }
                }
        ) {
            Text(
                text = "Scroll",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.rotate(90f),
                maxLines = 1
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        if (vibrate) haptic.performLightTapIfEnabled(true)
                        currentScrollStep(-2)
                        val job = scope.launch {
                            delay(280L)
                            while (isActive) {
                                currentScrollStep(-1)
                                delay(65L)
                            }
                        }
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            job.cancel()
                        }
                    }
                }
                .testTag("mouse_scroll_down_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = "Scroll down",
                tint = colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun MouseSplitButton(
    label: String,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val currentDown by rememberUpdatedState(onDown)
    val currentUp by rememberUpdatedState(onUp)
    val currentVibrate by rememberUpdatedState(vibrate)

    DisposableEffect(Unit) {
        onDispose {
            if (pressed) {
                currentUp()
                pressed = false
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(if (pressed) colors.primarySoftBg else Color.Transparent)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    if (currentVibrate) haptic.performLightTapIfEnabled(true)
                    currentDown()
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        pressed = false
                        currentUp()
                    }
                }
            }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (pressed) colors.primary else colors.textPrimary
        )
    }
}

/**
 * Ephemeral phone-keyboard IME bar: forwards each typed character and Backspace straight to PC
 * without ever retaining or logging typed content.
 */
@Composable
fun PhoneKeyboardImeBar(
    placeholder: String,
    colors: PcHidVisualTokens,
    onTypeTextChunk: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val sentinel = "\u200B"
    var fieldValue by remember { mutableStateOf(TextFieldValue(sentinel, TextRange(1))) }

    DisposableEffect(Unit) {
        onDispose {
            fieldValue = TextFieldValue(sentinel, TextRange(1))
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .testTag("pc_hid_ime_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { incoming ->
                        val nextText = incoming.text
                        when {
                            nextText.isEmpty() -> {
                                onBackspace()
                            }
                            nextText.startsWith(sentinel) -> {
                                val added = nextText.substring(sentinel.length)
                                if (added.isNotEmpty()) {
                                    onTypeTextChunk(added)
                                }
                            }
                            else -> {
                                // Replaced sentinel directly (e.g., autocorrect/swipe word)
                                onTypeTextChunk(nextText.replace(sentinel, ""))
                            }
                        }
                        fieldValue = TextFieldValue(sentinel, TextRange(1))
                    },
                    textStyle = TextStyle(color = Color.Transparent, fontSize = 14.sp),
                    cursorBrush = SolidColor(Color.Transparent),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            onEnter()
                            fieldValue = TextFieldValue(sentinel, TextRange(1))
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = "IME",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { keyboardController?.show() }
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * Screen 3 — Keyboard: raised physical keycaps, instant key press, multi-touch modifiers,
 * hold-to-repeat, F1-F12 drawer, arrow keys, shortcuts, and wider landscape layout.
 */
@Composable
fun KeyboardTabContent(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onPressKey: (Int) -> Unit,
    onReleaseKey: (Int) -> Unit,
    onTapKey: (Int) -> Unit,
    onToggleModifier: (Int) -> Unit,
    onSetHeldModifier: (Int, Boolean) -> Unit,
    onTapShortcut: (Int, Int) -> Unit,
    onTypeTextChunk: (String) -> Unit
) {
    var showFunctionKeys by remember { mutableStateOf(false) }
    val vibrate = state.settings.vibrateOnTap

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWide = maxWidth >= 560.dp
        val keyHeight = if (isWide) 42.dp else 44.dp
        val keyGap = if (isWide) 5.dp else 4.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PhoneKeyboardImeBar(
                placeholder = "Use phone keyboard",
                colors = colors,
                onTypeTextChunk = onTypeTextChunk,
                onBackspace = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
                onEnter = { onTapKey(HidReportDescriptor.KEY_ENTER) }
            )

            // Top function / editing row: Esc, Tab, Home, End, Del (+ Ins in landscape)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                val topRow = buildList {
                    add("Esc" to HidReportDescriptor.KEY_ESCAPE)
                    add("Tab" to HidReportDescriptor.KEY_TAB)
                    if (isWide) add("Ins" to HidReportDescriptor.KEY_INSERT)
                    add("Home" to HidReportDescriptor.KEY_HOME)
                    add("End" to HidReportDescriptor.KEY_END)
                    add("Del" to HidReportDescriptor.KEY_DELETE)
                }
                topRow.forEach { (label, usage) ->
                    RepeatableKeyButton(
                        label = label,
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
            }

            // Number row: 1..0 (plus - and = in wide/landscape)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0').forEach { ch ->
                    val usage = HidReportDescriptor.usageForDigit(ch)
                    RepeatableKeyButton(
                        label = ch.toString(),
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
                if (isWide) {
                    RepeatableKeyButton(
                        label = "-",
                        usage = HidReportDescriptor.KEY_MINUS,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_MINUS) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_MINUS) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_MINUS) }
                    )
                    RepeatableKeyButton(
                        label = "=",
                        usage = HidReportDescriptor.KEY_EQUAL,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_EQUAL) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_EQUAL) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_EQUAL) }
                    )
                }
            }

            // QWERTY row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                "QWERTYUIOP".forEach { ch ->
                    val usage = HidReportDescriptor.usageForLetter(ch)
                    RepeatableKeyButton(
                        label = ch.toString(),
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
                if (isWide) {
                    RepeatableKeyButton(
                        label = "[",
                        usage = HidReportDescriptor.KEY_LEFT_BRACKET,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_LEFT_BRACKET) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_LEFT_BRACKET) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_LEFT_BRACKET) }
                    )
                    RepeatableKeyButton(
                        label = "]",
                        usage = HidReportDescriptor.KEY_RIGHT_BRACKET,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_RIGHT_BRACKET) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_RIGHT_BRACKET) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_RIGHT_BRACKET) }
                    )
                }
            }

            // ASDF row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isWide) 0.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                "ASDFGHJKL".forEach { ch ->
                    val usage = HidReportDescriptor.usageForLetter(ch)
                    RepeatableKeyButton(
                        label = ch.toString(),
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
                if (isWide) {
                    RepeatableKeyButton(
                        label = ";",
                        usage = HidReportDescriptor.KEY_SEMICOLON,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_SEMICOLON) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_SEMICOLON) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_SEMICOLON) }
                    )
                    RepeatableKeyButton(
                        label = "'",
                        usage = HidReportDescriptor.KEY_APOSTROPHE,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_APOSTROPHE) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_APOSTROPHE) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_APOSTROPHE) }
                    )
                }
            }

            // Shift + ZXCVBNM + Backspace row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                ModifierHoldOrLatchKey(
                    label = "⇧",
                    mask = HidReportDescriptor.MOD_LEFT_SHIFT,
                    selected = state.hasModifier(HidReportDescriptor.MOD_LEFT_SHIFT),
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(1.35f),
                    onToggleLatch = onToggleModifier,
                    onSetHeld = onSetHeldModifier
                )
                "ZXCVBNM".forEach { ch ->
                    val usage = HidReportDescriptor.usageForLetter(ch)
                    RepeatableKeyButton(
                        label = ch.toString(),
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
                if (isWide) {
                    RepeatableKeyButton(
                        label = "/",
                        usage = HidReportDescriptor.KEY_SLASH,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(HidReportDescriptor.KEY_SLASH) },
                        onRelease = { onReleaseKey(HidReportDescriptor.KEY_SLASH) },
                        onRepeat = { onTapKey(HidReportDescriptor.KEY_SLASH) }
                    )
                }
                RaisedKeyCap(
                    colors = colors,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    repeatable = true,
                    onPress = { onPressKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("key_backspace")
                ) { tint ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Backspace",
                        tint = tint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Bottom modifier + Space + punctuation + Enter row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                ModifierHoldOrLatchKey(
                    label = "Ctrl",
                    mask = HidReportDescriptor.MOD_LEFT_CTRL,
                    selected = state.hasModifier(HidReportDescriptor.MOD_LEFT_CTRL),
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(1.1f),
                    onToggleLatch = onToggleModifier,
                    onSetHeld = onSetHeldModifier
                )
                ModifierHoldOrLatchKey(
                    label = "Win",
                    mask = HidReportDescriptor.MOD_LEFT_GUI,
                    selected = state.hasModifier(HidReportDescriptor.MOD_LEFT_GUI),
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(1.1f),
                    onToggleLatch = onToggleModifier,
                    onSetHeld = onSetHeldModifier
                )
                ModifierHoldOrLatchKey(
                    label = "Alt",
                    mask = HidReportDescriptor.MOD_LEFT_ALT,
                    selected = state.hasModifier(HidReportDescriptor.MOD_LEFT_ALT),
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(1f),
                    onToggleLatch = onToggleModifier,
                    onSetHeld = onSetHeldModifier
                )
                RepeatableKeyButton(
                    label = "Space",
                    usage = HidReportDescriptor.KEY_SPACE,
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(if (isWide) 3.4f else 2.2f),
                    onPress = { onPressKey(HidReportDescriptor.KEY_SPACE) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_SPACE) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_SPACE) }
                )
                RepeatableKeyButton(
                    label = ",",
                    usage = HidReportDescriptor.KEY_COMMA,
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(0.8f),
                    onPress = { onPressKey(HidReportDescriptor.KEY_COMMA) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_COMMA) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_COMMA) }
                )
                RepeatableKeyButton(
                    label = ".",
                    usage = HidReportDescriptor.KEY_PERIOD,
                    colors = colors,
                    vibrate = vibrate,
                    minHeight = keyHeight,
                    modifier = Modifier.weight(0.8f),
                    onPress = { onPressKey(HidReportDescriptor.KEY_PERIOD) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_PERIOD) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_PERIOD) }
                )
                RaisedKeyCap(
                    colors = colors,
                    accentFill = true,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    onPress = { onPressKey(HidReportDescriptor.KEY_ENTER) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_ENTER) },
                    modifier = Modifier
                        .weight(1.45f)
                        .testTag("key_enter")
                ) { tint ->
                    Text(
                        text = "Enter",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = tint,
                        maxLines = 1
                    )
                }
            }

            // F1-F12 toggle + Arrow cluster
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RaisedKeyCap(
                    colors = colors,
                    selected = showFunctionKeys,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    onTap = { showFunctionKeys = !showFunctionKeys },
                    modifier = Modifier
                        .width(96.dp)
                        .testTag("key_f1_f12_toggle")
                ) { tint ->
                    Text(
                        text = "F1-F12",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = tint
                    )
                }
                Spacer(Modifier.weight(0.5f))
                listOf(
                    "←" to HidReportDescriptor.KEY_LEFT,
                    "↑" to HidReportDescriptor.KEY_UP,
                    "↓" to HidReportDescriptor.KEY_DOWN,
                    "→" to HidReportDescriptor.KEY_RIGHT
                ).forEach { (arrow, usage) ->
                    RepeatableKeyButton(
                        label = arrow,
                        usage = usage,
                        colors = colors,
                        vibrate = vibrate,
                        minHeight = keyHeight,
                        modifier = Modifier.weight(1f),
                        onPress = { onPressKey(usage) },
                        onRelease = { onReleaseKey(usage) },
                        onRepeat = { onTapKey(usage) }
                    )
                }
            }

            AnimatedVisibility(visible = showFunctionKeys) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (1..6).forEach { idx ->
                            val usage = HidReportDescriptor.KEY_F1 + (idx - 1)
                            RepeatableKeyButton(
                                label = "F$idx",
                                usage = usage,
                                colors = colors,
                                vibrate = vibrate,
                                minHeight = 42.dp,
                                modifier = Modifier.weight(1f),
                                onPress = { onPressKey(usage) },
                                onRelease = { onReleaseKey(usage) },
                                onRepeat = { onTapKey(usage) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        (7..12).forEach { idx ->
                            val usage = HidReportDescriptor.KEY_F1 + (idx - 1)
                            RepeatableKeyButton(
                                label = "F$idx",
                                usage = usage,
                                colors = colors,
                                vibrate = vibrate,
                                minHeight = 42.dp,
                                modifier = Modifier.weight(1f),
                                onPress = { onPressKey(usage) },
                                onRelease = { onReleaseKey(usage) },
                                onRepeat = { onTapKey(usage) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            "`" to HidReportDescriptor.KEY_GRAVE,
                            "-" to HidReportDescriptor.KEY_MINUS,
                            "=" to HidReportDescriptor.KEY_EQUAL,
                            "[" to HidReportDescriptor.KEY_LEFT_BRACKET,
                            "]" to HidReportDescriptor.KEY_RIGHT_BRACKET,
                            "\\" to HidReportDescriptor.KEY_BACKSLASH,
                            "PgUp" to HidReportDescriptor.KEY_PAGE_UP,
                            "PgDn" to HidReportDescriptor.KEY_PAGE_DOWN
                        ).forEach { (lbl, usage) ->
                            RepeatableKeyButton(
                                label = lbl,
                                usage = usage,
                                colors = colors,
                                vibrate = vibrate,
                                minHeight = 42.dp,
                                modifier = Modifier.weight(1f),
                                onPress = { onPressKey(usage) },
                                onRelease = { onReleaseKey(usage) },
                                onRepeat = { onTapKey(usage) }
                            )
                        }
                    }
                }
            }

            // Shortcuts section matching screenshot
            Text(
                text = "Shortcuts",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShortcutKeyPill("Copy", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('C'))
                }
                ShortcutKeyPill("Paste", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('V'))
                }
                ShortcutKeyPill("Undo", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('Z'))
                }
                ShortcutKeyPill("Save", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('S'))
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ShortcutKeyPill("Desktop", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('D'))
                }
                ShortcutKeyPill("Switch app", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_ALT, HidReportDescriptor.KEY_TAB)
                }
                ShortcutKeyPill("Lock PC", colors, vibrate, Modifier.weight(1f)) {
                    onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('L'))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun RepeatableKeyButton(
    label: String,
    usage: Int,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    minHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onRepeat: () -> Unit
) {
    RaisedKeyCap(
        colors = colors,
        minHeight = minHeight,
        vibrateOnTap = vibrate,
        repeatable = true,
        onPress = onPress,
        onRelease = onRelease,
        onRepeat = onRepeat,
        modifier = modifier.testTag("key_$usage")
    ) { tint ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = if (label.length >= 3) 11.sp else 14.sp
            ),
            color = tint,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun ModifierHoldOrLatchKey(
    label: String,
    mask: Int,
    selected: Boolean,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    minHeight: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onToggleLatch: (Int) -> Unit,
    onSetHeld: (Int, Boolean) -> Unit
) {
    var downAt by remember { mutableLongStateOf(0L) }
    RaisedKeyCap(
        colors = colors,
        selected = selected,
        minHeight = minHeight,
        vibrateOnTap = vibrate,
        onPress = {
            downAt = System.currentTimeMillis()
            onSetHeld(mask, true)
        },
        onRelease = {
            val heldMs = System.currentTimeMillis() - downAt
            onSetHeld(mask, false)
            if (heldMs < 210L) {
                onToggleLatch(mask)
            }
        },
        modifier = modifier.testTag("mod_$label")
    ) { tint ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun ShortcutKeyPill(
    label: String,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier = Modifier,
    onTrigger: () -> Unit
) {
    RaisedKeyCap(
        colors = colors,
        minHeight = 46.dp,
        vibrateOnTap = vibrate,
        onTap = onTrigger,
        modifier = modifier
    ) { tint ->
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Screen 4 — Media: circular volume/track D-pad with central Play/Pause button,
 * plus 2x2 Mute, Full screen, Slide back, Slide next controls.
 */
@Composable
fun MediaTabContent(
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    onTapMedia: (Int) -> Unit,
    onTapKey: (Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dialSize = if (maxHeight < 520.dp) 216.dp else 252.dp
        val centerSize = if (maxHeight < 520.dp) 78.dp else 92.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            Surface(
                shape = CircleShape,
                color = colors.cardBg,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.size(dialSize)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Volume Up (+) — repeatable when held
                    DialHoldButton(
                        icon = Icons.Rounded.Add,
                        contentDescription = "Volume up",
                        tint = colors.textPrimary,
                        vibrate = vibrate,
                        repeatable = true,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp)
                            .size(56.dp)
                            .testTag("media_vol_up"),
                        onTrigger = { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_UP) }
                    )

                    // Volume Down (-) — repeatable when held
                    DialHoldButton(
                        icon = Icons.Rounded.Remove,
                        contentDescription = "Volume down",
                        tint = colors.textPrimary,
                        vibrate = vibrate,
                        repeatable = true,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 14.dp)
                            .size(56.dp)
                            .testTag("media_vol_down"),
                        onTrigger = { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_DOWN) }
                    )

                    // Previous track
                    DialHoldButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = colors.textPrimary,
                        vibrate = vibrate,
                        repeatable = false,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 14.dp)
                            .size(56.dp)
                            .testTag("media_prev"),
                        onTrigger = { onTapMedia(HidReportDescriptor.MEDIA_PREV_TRACK) }
                    )

                    // Next track
                    DialHoldButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = colors.textPrimary,
                        vibrate = vibrate,
                        repeatable = false,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 14.dp)
                            .size(56.dp)
                            .testTag("media_next"),
                        onTrigger = { onTapMedia(HidReportDescriptor.MEDIA_NEXT_TRACK) }
                    )

                    // Center Play/Pause circle
                    Surface(
                        shape = CircleShape,
                        color = colors.primary,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(centerSize)
                            .clip(CircleShape)
                            .clickable {
                                if (vibrate) haptic.performLightTapIfEnabled(true)
                                onTapMedia(HidReportDescriptor.MEDIA_PLAY_PAUSE)
                            }
                            .testTag("media_play_pause")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play or pause",
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(30.dp)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2x2 grid: Mute, Full screen, Slide back, Slide next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaTileCard(
                    icon = Icons.AutoMirrored.Rounded.VolumeOff,
                    label = "Mute",
                    colors = colors,
                    vibrate = vibrate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("media_mute"),
                    onClick = { onTapMedia(HidReportDescriptor.MEDIA_MUTE) }
                )
                MediaTileCard(
                    icon = Icons.Rounded.Fullscreen,
                    label = "Full screen",
                    colors = colors,
                    vibrate = vibrate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("media_fullscreen"),
                    onClick = { onTapKey(HidReportDescriptor.usageForLetter('F')) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MediaTileCard(
                    icon = Icons.Rounded.SkipPrevious,
                    label = "Slide back",
                    colors = colors,
                    vibrate = vibrate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("media_slide_back"),
                    onClick = { onTapKey(HidReportDescriptor.KEY_LEFT) }
                )
                MediaTileCard(
                    icon = Icons.Rounded.SkipNext,
                    label = "Slide next",
                    colors = colors,
                    vibrate = vibrate,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("media_slide_next"),
                    onClick = { onTapKey(HidReportDescriptor.KEY_RIGHT) }
                )
            }
        }
    }
}

@Composable
private fun DialHoldButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    vibrate: Boolean,
    repeatable: Boolean,
    modifier: Modifier = Modifier,
    onTrigger: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val currentTrigger by rememberUpdatedState(onTrigger)
    var pressed by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(if (pressed) tint.copy(alpha = 0.1f) else Color.Transparent)
            .pointerInput(repeatable) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    if (vibrate) haptic.performLightTapIfEnabled(true)
                    currentTrigger()
                    val job = if (repeatable) {
                        scope.launch {
                            delay(340L)
                            while (isActive) {
                                currentTrigger()
                                delay(75L)
                            }
                        }
                    } else null
                    try {
                        var active = true
                        while (active) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.none { it.pressed }) active = false
                        }
                    } finally {
                        job?.cancel()
                        pressed = false
                    }
                }
            }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun MediaTileCard(
    icon: ImageVector,
    label: String,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                if (vibrate) haptic.performLightTapIfEnabled(true)
                onClick()
            }
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = colors.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary
            )
        }
    }
}
