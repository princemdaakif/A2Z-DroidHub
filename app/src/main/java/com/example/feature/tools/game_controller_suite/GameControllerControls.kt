package com.example.feature.tools.game_controller_suite

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Top bar matching Screen 1 blueprint: Back, host + live ping dot, P1/P2 badge + 2P Live + PC/TV toggle,
 * Pair, Edit, Settings gear, Battery %, and Clock.
 */
@Composable
fun GameControllerTopBar(
    state: GameControllerUiState,
    onBack: () -> Unit,
    onReconnectTap: () -> Unit,
    onCyclePlayerSlot: () -> Unit,
    onSelectPlatform: (TargetPlatformMode) -> Unit,
    onOpenPairing: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playerAccent = when (state.activePlayerSlot) {
        2 -> GameCtrlPalette.Player2Emerald
        3 -> GameCtrlPalette.Player3Amber
        4 -> GameCtrlPalette.Player4Purple
        else -> GameCtrlPalette.Player1Blue
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("game_ctrl_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to tools",
                tint = GameCtrlPalette.TextPrimary
            )
        }

        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onReconnectTap)
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .weight(1.1f, fill = false)
        ) {
            Text(
                text = state.connectedHostName,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isConnected) GameCtrlPalette.ConnectedGreen
                            else GameCtrlPalette.AccentGlow
                        )
                )
                Text(
                    text = state.statusBannerText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = if (state.isConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.weight(0.5f))

        // Center Status Capsule: P1 | 2P Live | PC / TV
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(GameCtrlPalette.CardSlateGlass.copy(alpha = 0.92f))
                .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 5.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                color = playerAccent.copy(alpha = 0.25f),
                shape = CircleShape,
                border = BorderStroke(1.dp, playerAccent),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onCyclePlayerSlot)
                    .testTag("game_ctrl_player_badge")
            ) {
                Text(
                    text = "P${state.activePlayerSlot}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp
                    ),
                    color = GameCtrlPalette.TextPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Text(
                text = state.playerCountLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onOpenPairing)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )

            // PC / TV / Tab / Web segmented pill
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(GameCtrlPalette.ControlRecessed)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TargetPlatformMode.entries.forEach { mode ->
                    val active = state.targetPlatform == mode
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (active) GameCtrlPalette.AccentIndigo else Color.Transparent
                            )
                            .clickable { onSelectPlatform(mode) }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.5.sp
                            ),
                            color = if (active) Color.White else GameCtrlPalette.TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(0.5f))

        // Right Action Buttons: Pair, Edit, Settings, Battery & Clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            HeaderActionPill(
                text = "Pair",
                onClick = onOpenPairing,
                tag = "game_ctrl_pair_btn"
            )
            HeaderActionPill(
                text = "Edit",
                onClick = onOpenEditor,
                tag = "game_ctrl_edit_btn"
            )
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("game_ctrl_settings_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Controller Settings",
                    tint = GameCtrlPalette.TextPrimary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.BatteryFull,
                    contentDescription = "Battery",
                    tint = GameCtrlPalette.ConnectedGreen,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${state.telemetry.batteryPercent}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = GameCtrlPalette.TextPrimary
                )
                Text(
                    text = state.telemetry.clockText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = GameCtrlPalette.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun HeaderActionPill(
    text: String,
    onClick: () -> Unit,
    tag: String
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(9.dp),
        color = GameCtrlPalette.ControlSurface,
        border = BorderStroke(1.dp, GameCtrlPalette.ControlHairlineBorder),
        modifier = Modifier.testTag(tag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp
            ),
            color = GameCtrlPalette.TextPrimary,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
        )
    }
}

/**
 * Sculpted analog trigger (LT / RT) with spring-smoothed pressure bar, realistic trigger pull sink, and detent click.
 */
@Composable
fun AnalogTriggerPad(
    label: String,
    subLabel: String,
    value: Float,
    scale: Float,
    onValueChanged: (Float) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnValue by rememberUpdatedState(onValueChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    var localPressed by remember { mutableStateOf(false) }
    var dragLevel by remember { mutableFloatStateOf(0f) }
    val displayLevel = if (localPressed) dragLevel else value
    val animatedLevel by animateFloatAsState(
        targetValue = displayLevel,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "trigger_level"
    )
    val borderColor by animateColorAsState(
        targetValue = if (displayLevel > 0.08f) GameCtrlPalette.AccentCyan else GameCtrlPalette.ControlHairlineBorder,
        animationSpec = tween(120),
        label = "trigger_border"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .width((78.dp * scale).coerceIn(54.dp, 124.dp))
                .height((37.dp * scale).coerceIn(26.dp, 58.dp))
                .graphicsLayer {
                    val pull = animatedLevel.coerceIn(0f, 1f)
                    scaleX = 1f - (0.06f * pull)
                    scaleY = 1f - (0.11f * pull)
                    translationY = pull * 3.5.dp.toPx()
                }
                .drawBehind {
                    if (animatedLevel > 0.05f) {
                        drawRoundRect(
                            color = GameCtrlPalette.AccentCyan.copy(alpha = 0.28f * animatedLevel),
                            cornerRadius = CornerRadius(12.dp.toPx())
                        )
                    }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (localPressed || displayLevel > 0.05f) GameCtrlPalette.ControlSurfacePressed
                    else GameCtrlPalette.ControlSurface
                )
                .border(
                    width = if (displayLevel > 0.08f) 1.5.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(10.dp)
                )
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        localPressed = true
                        dragLevel = 1f
                        currentOnValue(1f)
                        currentOnHaptic()
                        val startY = down.position.y
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            val dy = change.position.y - startY
                            val level = if (abs(dy) > 6f) {
                                (1f - (dy / (size.height.toFloat() * 1.4f))).coerceIn(0.25f, 1f)
                            } else 1f
                            dragLevel = level
                            currentOnValue(level)
                        }
                        localPressed = false
                        dragLevel = 0f
                        currentOnValue(0f)
                        currentOnHaptic()
                    }
                }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = (11.5f * scale).coerceIn(9f, 15f).sp
                        ),
                        color = if (animatedLevel > 0.2f) Color.White else GameCtrlPalette.TextPrimary
                    )
                    // Embedded cyan pressure indicator bar
                    Box(
                        modifier = Modifier
                            .width((30.dp * scale).coerceIn(18.dp, 48.dp))
                            .height((5.dp * scale).coerceIn(3.5.dp, 7.dp))
                            .clip(CircleShape)
                            .background(GameCtrlPalette.ControlRecessed)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedLevel.coerceIn(0.18f, 1f))
                                .clip(CircleShape)
                                .background(GameCtrlPalette.TriggerFillBrush)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = subLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = (9.5f * scale).coerceIn(8f, 12f).sp),
            color = GameCtrlPalette.TextSecondary,
            maxLines = 1
        )
    }
}

/**
 * Tactile bumper pill (LB / RB) with mechanical spring depress, sink travel, and glow rim.
 */
@Composable
fun BumperButtonPad(
    label: String,
    subLabel: String,
    scale: Float,
    onPressedChanged: (Boolean) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnPressed by rememberUpdatedState(onPressedChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    var isPressed by remember { mutableStateOf(false) }

    val pressAnim by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "bumper_press"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
        animationSpec = tween(90),
        label = "bumper_bg"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width((78.dp * scale).coerceIn(54.dp, 124.dp))
                .height((35.dp * scale).coerceIn(25.dp, 54.dp))
                .graphicsLayer {
                    val s = 1f - 0.09f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = pressAnim * 3.dp.toPx()
                }
                .drawBehind {
                    if (pressAnim > 0.05f) {
                        drawRoundRect(
                            color = GameCtrlPalette.AccentGlow.copy(alpha = 0.35f * pressAnim),
                            cornerRadius = CornerRadius(12.dp.toPx())
                        )
                    }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(bgColor)
                .border(
                    width = if (isPressed) 1.6.dp else 1.dp,
                    color = if (isPressed) GameCtrlPalette.AccentGlow else GameCtrlPalette.ControlHairlineBorder,
                    shape = RoundedCornerShape(10.dp)
                )
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isPressed = true
                        currentOnPressed(true)
                        currentOnHaptic()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                        }
                        isPressed = false
                        currentOnPressed(false)
                        currentOnHaptic()
                    }
                }
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (12f * scale).coerceIn(9f, 16f).sp
                ),
                color = if (isPressed) Color.White else GameCtrlPalette.TextPrimary
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = subLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = (9.5f * scale).coerceIn(8f, 12f).sp),
            color = GameCtrlPalette.TextSecondary,
            maxLines = 1
        )
    }
}

/**
 * Concave 360° analog thumbstick with concentric grip rings, glowing halo ring, smooth spring snap-back,
 * raw unbuffered multi-touch tracking, and click support (L3 / R3).
 */
@Composable
fun AnalogThumbstickPad(
    label: String,
    scale: Float,
    accentHalo: Color = GameCtrlPalette.AccentIndigo,
    onAxisChanged: (x: Float, y: Float) -> Unit,
    onClickStick: (Boolean) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnAxis by rememberUpdatedState(onAxisChanged)
    val currentOnClick by rememberUpdatedState(onClickStick)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val scope = rememberCoroutineScope()
    val knobAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val clickRingAnim = remember { Animatable(0f) }
    var isTouching by remember { mutableStateOf(false) }
    var isStickClicked by remember { mutableStateOf(false) }
    var lastTapDownMs by remember { mutableStateOf(0L) }
    val touchGlow by animateFloatAsState(
        targetValue = if (isTouching) 1f else 0f,
        animationSpec = tween(140),
        label = "stick_glow"
    )
    val capClickScale by animateFloatAsState(
        targetValue = if (isStickClicked) 0.89f else if (isTouching) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "stick_cap_scale"
    )

    val outerSize = (118.dp * scale).coerceIn(78.dp, 178.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(outerSize)
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        isTouching = true
                        val now = System.currentTimeMillis()
                        val isDoubleTap = now - lastTapDownMs < 240L
                        lastTapDownMs = now
                        if (isDoubleTap) {
                            isStickClicked = true
                            currentOnClick(true)
                            scope.launch {
                                clickRingAnim.snapTo(0.05f)
                                clickRingAnim.animateTo(1f, tween(280))
                            }
                        }
                        currentOnHaptic()

                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = (size.width * 0.34f).coerceAtLeast(12f)

                        fun updateOffset(pos: Offset) {
                            val delta = pos - center
                            val dist = hypot(delta.x, delta.y)
                            val clamped = if (dist > maxRadius) {
                                delta * (maxRadius / dist)
                            } else delta
                            scope.launch { knobAnim.snapTo(clamped) }
                            val nx = (clamped.x / maxRadius).coerceIn(-1f, 1f)
                            val ny = (clamped.y / maxRadius).coerceIn(-1f, 1f)
                            currentOnAxis(nx, ny)
                        }

                        updateOffset(down.position)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            updateOffset(change.position)
                        }

                        isTouching = false
                        if (isDoubleTap) {
                            isStickClicked = false
                            currentOnClick(false)
                        }
                        currentOnAxis(0f, 0f)
                        scope.launch {
                            knobAnim.animateTo(
                                targetValue = Offset.Zero,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessHigh
                                )
                            )
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = size.minDimension * 0.44f
                val knobOffset = center + knobAnim.value
                val knobRadius = size.minDimension * 0.25f * capClickScale

                // Outer glowing halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentHalo.copy(alpha = 0.22f + 0.30f * touchGlow),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.minDimension * (0.48f + 0.04f * touchGlow)
                    ),
                    radius = size.minDimension * (0.48f + 0.04f * touchGlow),
                    center = center
                )

                // L3/R3 Click shockwave ring
                val rProg = clickRingAnim.value
                if (rProg in 0.01f..0.99f) {
                    drawCircle(
                        color = accentHalo.copy(alpha = (1f - rProg) * 0.85f),
                        radius = knobRadius + (baseRadius - knobRadius) * rProg,
                        center = knobOffset,
                        style = Stroke(width = 2.5.dp.toPx())
                    )
                }

                // Recessed circular well
                drawCircle(
                    color = GameCtrlPalette.ControlRecessed,
                    radius = baseRadius,
                    center = center
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.14f),
                    radius = baseRadius,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )

                // Cardinal rim tick marks (top/bottom/left/right)
                for (i in 0 until 12) {
                    val angle = (i * 30.0) * (PI / 180.0)
                    val innerR = baseRadius * 0.87f
                    val outerR = baseRadius * 0.96f
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 3 == 0) 0.42f else 0.14f),
                        start = Offset(
                            center.x + (innerR * cos(angle)).toFloat(),
                            center.y + (innerR * sin(angle)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outerR * cos(angle)).toFloat(),
                            center.y + (outerR * sin(angle)).toFloat()
                        ),
                        strokeWidth = if (i % 3 == 0) 1.8.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Thumbstick glowing stem ring under knob
                drawCircle(
                    color = accentHalo.copy(alpha = if (isTouching) 0.85f else 0.45f),
                    radius = knobRadius * 1.15f,
                    center = knobOffset,
                    style = Stroke(width = 2.dp.toPx())
                )

                // Concave thumbstick cap
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF1A243C),
                            Color(0xFF283656),
                            Color(0xFF131A2D)
                        ),
                        center = knobOffset,
                        radius = knobRadius
                    ),
                    radius = knobRadius,
                    center = knobOffset
                )

                // Concentric grip rings on cap
                drawCircle(
                    color = Color.White.copy(alpha = 0.16f),
                    radius = knobRadius * 0.72f,
                    center = knobOffset,
                    style = Stroke(width = 1.dp.toPx())
                )
                drawCircle(
                    color = accentHalo.copy(alpha = 0.35f),
                    radius = knobRadius * 0.38f,
                    center = knobOffset,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Medium,
                fontSize = (10f * scale).coerceIn(8.5f, 13f).sp
            ),
            color = GameCtrlPalette.TextSecondary
        )
    }
}

/**
 * Chamfered 8-way D-Pad supporting simultaneous cardinal & diagonal directions with mechanical rocker tilt & glowing arms.
 */
@Composable
fun ChamferedDPadPad(
    activeMask: Int,
    scale: Float,
    onDirectionMaskChanged: (Int) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnDir by rememberUpdatedState(onDirectionMaskChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val padSize = (114.dp * scale).coerceIn(76.dp, 172.dp)

    val upActive = (activeMask and GamepadInputState.BTN_DPAD_UP) != 0
    val downActive = (activeMask and GamepadInputState.BTN_DPAD_DOWN) != 0
    val leftActive = (activeMask and GamepadInputState.BTN_DPAD_LEFT) != 0
    val rightActive = (activeMask and GamepadInputState.BTN_DPAD_RIGHT) != 0
    val anyActive = upActive || downActive || leftActive || rightActive

    val targetTiltX = (if (rightActive) 1f else 0f) - (if (leftActive) 1f else 0f)
    val targetTiltY = (if (downActive) 1f else 0f) - (if (upActive) 1f else 0f)
    val tiltX by animateFloatAsState(targetTiltX, spring(0.55f, Spring.StiffnessHigh), label = "dpad_tx")
    val tiltY by animateFloatAsState(targetTiltY, spring(0.55f, Spring.StiffnessHigh), label = "dpad_ty")
    val pressScale by animateFloatAsState(
        targetValue = if (anyActive) 0.955f else 1f,
        animationSpec = spring(0.55f, Spring.StiffnessHigh),
        label = "dpad_scale"
    )

    Box(
        modifier = modifier
            .size(padSize)
            .pointerInput("dpad") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    var lastDirMask = -1

                    fun resolveDirection(pos: Offset): Int {
                        val dx = pos.x - center.x
                        val dy = pos.y - center.y
                        val dist = hypot(dx, dy)
                        val minDim = min(size.width, size.height).toFloat()
                        if (dist < minDim * 0.10f) return 0
                        val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
                        var mask = 0
                        if (deg in -157.5..-22.5) mask = mask or GamepadInputState.BTN_DPAD_UP
                        if (deg in 22.5..157.5) mask = mask or GamepadInputState.BTN_DPAD_DOWN
                        if (deg > 112.5 || deg < -112.5) mask = mask or GamepadInputState.BTN_DPAD_LEFT
                        if (deg in -67.5..67.5) mask = mask or GamepadInputState.BTN_DPAD_RIGHT
                        return mask
                    }

                    val initial = resolveDirection(down.position)
                    lastDirMask = initial
                    currentOnDir(initial)
                    if (initial != 0) currentOnHaptic()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            change?.consume()
                            break
                        }
                        change.consume()
                        val mask = resolveDirection(change.position)
                        if (mask != lastDirMask) {
                            lastDirMask = mask
                            currentOnDir(mask)
                            if (mask != 0) currentOnHaptic()
                        }
                    }
                    if (lastDirMask != 0) currentOnHaptic()
                    currentOnDir(0)
                }
            }
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                    translationX = tiltX * 2.5.dp.toPx()
                    translationY = tiltY * 2.5.dp.toPx()
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension * 0.46f

            // Subtle circular backing ring
            drawCircle(
                color = GameCtrlPalette.ControlRecessed.copy(alpha = 0.85f),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White.copy(alpha = if (anyActive) 0.22f else 0.10f),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2.dp.toPx())
            )

            val armHalf = outerR * 0.27f
            val armLen = outerR * 0.82f

            // Cross arm body
            drawRoundRect(
                color = GameCtrlPalette.ControlSurface,
                topLeft = Offset(cx - armHalf, cy - armLen),
                size = Size(armHalf * 2f, armLen * 2f),
                cornerRadius = CornerRadius(10.dp.toPx())
            )
            drawRoundRect(
                color = GameCtrlPalette.ControlSurface,
                topLeft = Offset(cx - armLen, cy - armHalf),
                size = Size(armLen * 2f, armHalf * 2f),
                cornerRadius = CornerRadius(10.dp.toPx())
            )

            // Active directional arm glow
            if (anyActive) {
                val glowCenter = Offset(cx + tiltX * armLen * 0.55f, cy + tiltY * armLen * 0.55f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(GameCtrlPalette.AccentGlow.copy(alpha = 0.42f), Color.Transparent),
                        center = glowCenter,
                        radius = armHalf * 1.9f
                    ),
                    radius = armHalf * 1.9f,
                    center = glowCenter
                )
            }

            // Center dish
            drawCircle(
                color = GameCtrlPalette.ControlRecessed,
                radius = armHalf * 0.56f,
                center = Offset(cx, cy)
            )

            fun drawArrow(dx: Float, dy: Float, active: Boolean) {
                val tipX = cx + dx * armLen * 0.72f
                val tipY = cy + dy * armLen * 0.72f
                val baseX = cx + dx * armLen * 0.48f
                val baseY = cy + dy * armLen * 0.48f
                val perpX = -dy * armHalf * 0.36f
                val perpY = dx * armHalf * 0.36f
                val path = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(baseX + perpX, baseY + perpY)
                    lineTo(baseX - perpX, baseY - perpY)
                    close()
                }
                drawPath(
                    path = path,
                    color = if (active) Color.White else Color(0xFF94A3B8).copy(alpha = 0.75f)
                )
            }

            drawArrow(0f, -1f, upActive)
            drawArrow(0f, 1f, downActive)
            drawArrow(-1f, 0f, leftActive)
            drawArrow(1f, 0f, rightActive)
        }
    }
}

/**
 * Glowing translucent crystal ABXY diamond cluster supporting independent taps and thumb slides.
 */
@Composable
fun CrystalAbxyClusterPad(
    activeMask: Int,
    scale: Float,
    onAbxyMaskChanged: (Int) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnMask by rememberUpdatedState(onAbxyMaskChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val clusterSize = (138.dp * scale).coerceIn(92.dp, 206.dp)
    val btnRadiusFraction = 0.195f

    Box(
        modifier = modifier
            .size(clusterSize)
            .pointerInput("abxy") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val centers = listOf(
                        GamepadInputState.BTN_Y to Offset(w * 0.50f, h * 0.21f),
                        GamepadInputState.BTN_X to Offset(w * 0.21f, h * 0.50f),
                        GamepadInputState.BTN_B to Offset(w * 0.79f, h * 0.50f),
                        GamepadInputState.BTN_A to Offset(w * 0.50f, h * 0.79f)
                    )
                    val hitRadius = min(size.width, size.height).toFloat() * 0.28f

                    fun computeMask(pointers: List<Offset>): Int {
                        var mask = 0
                        for (pt in pointers) {
                            for ((bit, c) in centers) {
                                if (hypot(pt.x - c.x, pt.y - c.y) <= hitRadius) {
                                    mask = mask or bit
                                }
                            }
                        }
                        return mask
                    }

                    var lastMask = computeMask(listOf(down.position))
                    currentOnMask(lastMask)
                    if (lastMask != 0) currentOnHaptic()

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedPts = event.changes.filter { it.pressed }.map {
                            it.consume()
                            it.position
                        }
                        if (pressedPts.isEmpty()) break
                        val newMask = computeMask(pressedPts)
                        if (newMask != lastMask) {
                            lastMask = newMask
                            currentOnMask(newMask)
                            if (newMask != 0) currentOnHaptic()
                        }
                    }
                    if (lastMask != 0) currentOnHaptic()
                    currentOnMask(0)
                }
            }
    ) {
        val btnSize = clusterSize * (btnRadiusFraction * 2f)
        val offsetAmt = clusterSize * 0.29f

        CrystalFaceButton(
            letter = "Y",
            color = GameCtrlPalette.BtnYAmber,
            pressed = (activeMask and GamepadInputState.BTN_Y) != 0,
            size = btnSize,
            modifier = Modifier.align(Alignment.Center).offset(y = -offsetAmt)
        )
        CrystalFaceButton(
            letter = "X",
            color = GameCtrlPalette.BtnXCyan,
            pressed = (activeMask and GamepadInputState.BTN_X) != 0,
            size = btnSize,
            modifier = Modifier.align(Alignment.Center).offset(x = -offsetAmt)
        )
        CrystalFaceButton(
            letter = "B",
            color = GameCtrlPalette.BtnBRed,
            pressed = (activeMask and GamepadInputState.BTN_B) != 0,
            size = btnSize,
            modifier = Modifier.align(Alignment.Center).offset(x = offsetAmt)
        )
        CrystalFaceButton(
            letter = "A",
            color = GameCtrlPalette.BtnAGreen,
            pressed = (activeMask and GamepadInputState.BTN_A) != 0,
            size = btnSize,
            modifier = Modifier.align(Alignment.Center).offset(y = offsetAmt)
        )
    }
}

@Composable
private fun CrystalFaceButton(
    letter: String,
    color: Color,
    pressed: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessHigh),
        label = "face_press_$letter"
    )
    val rippleExpand = remember { Animatable(1f) }
    LaunchedEffect(pressed) {
        if (pressed) {
            rippleExpand.snapTo(0f)
            rippleExpand.animateTo(1f, animationSpec = tween(240))
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .drawBehind {
                // Resting + active radial glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            color.copy(alpha = 0.34f + 0.44f * pressProgress),
                            Color.Transparent
                        )
                    ),
                    radius = this.size.minDimension * (0.72f + 0.14f * pressProgress)
                )
                // Expanding neon press shockwave ring
                val p = rippleExpand.value
                if (p < 0.99f) {
                    drawCircle(
                        color = color.copy(alpha = (1f - p) * 0.72f),
                        radius = this.size.minDimension * (0.50f + 0.34f * p),
                        style = Stroke(width = 2.2.dp.toPx())
                    )
                }
            }
            .graphicsLayer {
                val s = 1f - (0.14f * pressProgress)
                scaleX = s
                scaleY = s
                translationY = pressProgress * 3.5.dp.toPx()
            }
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.38f + 0.44f * pressProgress),
                        Color(0xFF141C2E).copy(alpha = 0.92f)
                    )
                )
            )
            .border(
                width = (1.3f + 0.9f * pressProgress).dp,
                color = color.copy(alpha = 0.85f + 0.15f * pressProgress),
                shape = CircleShape
            )
    ) {
        Text(
            text = letter,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.40f).coerceIn(12f, 22f).sp
            ),
            color = if (pressed) Color.White else GameCtrlPalette.TextPrimary
        )
    }
}

/**
 * Center Frosted Glass Hub:
 * - Quick Mode / Preset & Latency pill (tap to switch Gamepad / Browser / 1v1 Split / TV-Tab / FPS Gyro)
 * - System Row: View, Guide, Menu
 * - Mode Row: Turbo (pulsing dot), Gyro Aiming, Mouse Toggle
 * - Utility Bar below: Capture, Record, Mic Mute, Vol - / +
 */
@Composable
fun CenterFrostedHubCluster(
    state: GameControllerUiState,
    scale: Float,
    onPressSystem: (Int, Boolean, String) -> Unit,
    onToggleTurbo: () -> Unit,
    onToggleGyro: () -> Unit,
    onToggleMouse: () -> Unit,
    onUtilityAction: (command: String, label: String) -> Unit,
    onHapticTick: () -> Unit,
    onCycleGameProfile: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val hubWidth = (272.dp * scale).coerceIn(210.dp, 360.dp)
    val presetName = state.activePreset?.name ?: "Xbox Default"
    val turboTransition = rememberInfiniteTransition(label = "turbo_pulse")
    val turboAlpha by turboTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "turbo_dot"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.width(hubWidth)
    ) {
        // Frosted Glass Hub Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(GameCtrlPalette.CardGlassBrush)
                .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top Status + 1-Tap Universal Game Compatibility Mode Pill
            Surface(
                onClick = {
                    onHapticTick()
                    onCycleGameProfile()
                },
                color = GameCtrlPalette.ControlRecessed.copy(alpha = 0.9f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, GameCtrlPalette.AccentGlow.copy(alpha = 0.35f))
            ) {
                val modeTag = state.settings.gameInputProfile.shortLabel
                Text(
                    text = "$modeTag • $presetName • ${state.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (10.5f * scale).coerceIn(9f, 12.5f).sp
                    ),
                    color = GameCtrlPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            // System Row: View, Guide, Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HubHoldButton(
                    icon = Icons.Rounded.FilterNone,
                    label = "View",
                    scale = scale,
                    onHold = { onPressSystem(GamepadInputState.BTN_VIEW, it, "View") },
                    onHapticTick = onHapticTick,
                    modifier = Modifier.weight(1f)
                )
                HubHoldButton(
                    icon = Icons.Rounded.SportsEsports,
                    label = "Guide",
                    scale = scale,
                    onHold = { onPressSystem(GamepadInputState.BTN_GUIDE, it, "Guide") },
                    onHapticTick = onHapticTick,
                    modifier = Modifier.weight(1f)
                )
                HubHoldButton(
                    icon = Icons.Rounded.Menu,
                    label = "Menu",
                    scale = scale,
                    onHold = { onPressSystem(GamepadInputState.BTN_MENU, it, "Menu") },
                    onHapticTick = onHapticTick,
                    modifier = Modifier.weight(1f)
                )
            }

            // Mode Toggles Row: Turbo | Gyro Aiming | Mouse Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Turbo Toggle (with pulsing active indicator dot)
                HubModeToggleTile(
                    label = "Turbo",
                    active = state.turboEnabled,
                    scale = scale,
                    onClick = {
                        onHapticTick()
                        onToggleTurbo()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.turboEnabled) Color.White.copy(alpha = turboAlpha)
                                else GameCtrlPalette.AccentGlow
                            )
                    )
                }

                // Gyro Aiming Toggle
                HubModeToggleTile(
                    label = "Gyro Aiming",
                    active = state.settings.gyroAimingEnabled,
                    scale = scale,
                    onClick = {
                        onHapticTick()
                        onToggleGyro()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GpsFixed,
                        contentDescription = "Gyro Aiming",
                        tint = if (state.settings.gyroAimingEnabled) Color.White else GameCtrlPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Mouse Toggle
                HubModeToggleTile(
                    label = "Mouse Toggle",
                    active = state.mouseToggleEnabled,
                    scale = scale,
                    onClick = {
                        onHapticTick()
                        onToggleMouse()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mouse,
                        contentDescription = "Mouse Toggle",
                        tint = if (state.mouseToggleEnabled) Color.White else GameCtrlPalette.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Utility Bar: Capture | Record | Mic Mute | Vol - / +
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UtilityTile(
                icon = Icons.Rounded.CameraAlt,
                label = "Capture",
                active = false,
                onClick = {
                    onHapticTick()
                    onUtilityAction("CAPTURE", "Screenshot")
                },
                modifier = Modifier.weight(1f)
            )
            UtilityTile(
                icon = Icons.Rounded.FiberManualRecord,
                label = "Record",
                active = state.recordingActive,
                activeTint = GameCtrlPalette.DangerRed,
                onClick = {
                    onHapticTick()
                    onUtilityAction("RECORD", "Record")
                },
                modifier = Modifier.weight(1f)
            )
            UtilityTile(
                icon = if (state.micMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                label = "Mic Mute",
                active = state.micMuted,
                activeTint = GameCtrlPalette.AccentAmberOrCyan(),
                onClick = {
                    onHapticTick()
                    onUtilityAction("MIC_MUTE", "Mic Mute")
                },
                modifier = Modifier.weight(1f)
            )
            // Split Vol - / + tile
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(GameCtrlPalette.ControlSurface)
                        .border(1.dp, GameCtrlPalette.ControlHairlineBorder, RoundedCornerShape(9.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable {
                                onHapticTick()
                                onUtilityAction("VOL_DOWN", "Volume -")
                            }
                    ) {
                        Text(
                            text = "−",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = GameCtrlPalette.TextPrimary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(16.dp)
                            .background(GameCtrlPalette.CardHairlineBorder)
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable {
                                onHapticTick()
                                onUtilityAction("VOL_UP", "Volume +")
                            }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Volume",
                            tint = GameCtrlPalette.TextPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Vol -/+",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = GameCtrlPalette.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

private fun GameCtrlPalette.AccentAmberOrCyan(): Color = BtnYAmber

@Composable
private fun HubHoldButton(
    icon: ImageVector,
    label: String,
    scale: Float,
    onHold: (Boolean) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnHold by rememberUpdatedState(onHold)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    var pressed by remember { mutableStateOf(false) }
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "hub_hold_$label"
    )
    val bgColor by animateColorAsState(
        targetValue = if (pressed) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
        animationSpec = tween(90),
        label = "hub_hold_bg_$label"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height((34.dp * scale).coerceIn(26.dp, 46.dp))
                .graphicsLayer {
                    val s = 1f - 0.09f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = pressAnim * 2.2.dp.toPx()
                }
                .clip(RoundedCornerShape(10.dp))
                .background(bgColor)
                .border(
                    1.dp,
                    if (pressed) GameCtrlPalette.AccentGlow else GameCtrlPalette.ControlHairlineBorder,
                    RoundedCornerShape(10.dp)
                )
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        pressed = true
                        currentOnHold(true)
                        currentOnHaptic()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val c = ev.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed) {
                                c?.consume()
                                break
                            }
                            c.consume()
                        }
                        pressed = false
                        currentOnHold(false)
                        currentOnHaptic()
                    }
                }
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (pressed) Color.White else GameCtrlPalette.TextPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = GameCtrlPalette.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun HubModeToggleTile(
    label: String,
    active: Boolean,
    scale: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (active) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
        label = "mode_tile_bg"
    )
    val activeScale by animateFloatAsState(
        targetValue = if (active) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "mode_tile_scale"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height((34.dp * scale).coerceIn(26.dp, 46.dp))
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .drawBehind {
                    if (active) {
                        drawRoundRect(
                            color = GameCtrlPalette.AccentGlow.copy(alpha = 0.30f),
                            cornerRadius = CornerRadius(12.dp.toPx())
                        )
                    }
                }
                .clip(RoundedCornerShape(10.dp))
                .background(bgColor)
                .border(
                    width = 1.dp,
                    color = if (active) GameCtrlPalette.AccentGlow else GameCtrlPalette.ControlHairlineBorder,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onClick)
        ) {
            iconContent()
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = if (active) GameCtrlPalette.TextPrimary else GameCtrlPalette.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UtilityTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeTint: Color = GameCtrlPalette.AccentIndigo,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeScale by animateFloatAsState(
        targetValue = if (active) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "util_scale_$label"
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .clip(RoundedCornerShape(9.dp))
                .background(if (active) activeTint.copy(alpha = 0.25f) else GameCtrlPalette.ControlSurface)
                .border(
                    1.dp,
                    if (active) activeTint else GameCtrlPalette.ControlHairlineBorder,
                    RoundedCornerShape(9.dp)
                )
                .clickable(onClick = onClick)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) activeTint else GameCtrlPalette.TextPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = GameCtrlPalette.TextSecondary,
            maxLines = 1
        )
    }
}

/**
 * Programmable macro pill (M1, M2, LT2, RT2) with spring press depress & glow rim.
 */
@Composable
fun ProgrammableMacroPad(
    placement: ControlPlacement,
    scale: Float,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnTrigger by rememberUpdatedState(onTrigger)
    var pressed by remember { mutableStateOf(false) }
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "macro_press_${placement.id.name}"
    )

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (pressed) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
        border = BorderStroke(
            width = if (pressed) 1.5.dp else 1.dp,
            color = if (pressed) Color.White else GameCtrlPalette.AccentGlow.copy(alpha = 0.6f)
        ),
        modifier = modifier
            .graphicsLayer {
                val s = 1f - 0.10f * pressAnim
                scaleX = s
                scaleY = s
                translationY = pressAnim * 2.5.dp.toPx()
            }
            .pointerInput(placement.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    currentOnTrigger()
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed) {
                            c?.consume()
                            break
                        }
                        c.consume()
                    }
                    pressed = false
                }
            }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(
                horizontal = (12.dp * scale).coerceIn(8.dp, 20.dp),
                vertical = (6.dp * scale).coerceIn(4.dp, 12.dp)
            )
        ) {
            Text(
                text = placement.macroLabel,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = (11.5f * scale).coerceIn(9f, 15f).sp
                ),
                color = if (pressed) Color.White else GameCtrlPalette.AccentGlow
            )
            if (placement.macroCommand.isNotBlank()) {
                Text(
                    text = placement.macroCommand,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = if (pressed) Color.White.copy(alpha = 0.85f) else GameCtrlPalette.TextSecondary
                )
            }
        }
    }
}
