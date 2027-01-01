package com.example.feature.tools.game_controller_suite

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Compact 1-tap Genre Remote Console Selector: Pad | Race | Fight | FPS
 * Lets players immediately jump to dedicated layouts without cluttering the screen.
 */
@Composable
fun GenreConsoleSelectorStrip(
    activePresetId: String,
    activeProfile: GameInputProfile,
    onSelectPreset: (String) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val genres = listOf(
        Triple("xbox_default", "Pad", activePresetId == "xbox_default" || activeProfile == GameInputProfile.GAMEPAD_STANDARD),
        Triple("racing", "Race", activePresetId == "racing" || activeProfile == GameInputProfile.BROWSER_RACING),
        Triple("fighting", "Fight", activePresetId == "fighting" || activeProfile == GameInputProfile.BROWSER_FIGHTING),
        Triple("fps_pro", "FPS", activePresetId == "fps_pro" || activeProfile == GameInputProfile.FPS_GYRO_AIM)
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(GameCtrlPalette.ControlRecessed.copy(alpha = 0.94f))
            .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(14.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        genres.forEach { (presetId, label, selected) ->
            val accent = when (presetId) {
                "racing" -> GameCtrlPalette.AccentCyan
                "fighting" -> GameCtrlPalette.BtnBRed
                "fps_pro" -> GameCtrlPalette.BtnYAmber
                else -> GameCtrlPalette.AccentIndigo
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (selected) accent.copy(alpha = 0.28f) else Color.Transparent
                    )
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) accent.copy(alpha = 0.85f) else Color.Transparent,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable {
                        onHapticTick()
                        onSelectPreset(presetId)
                    }
                    .padding(horizontal = 9.dp, vertical = 5.dp)
                    .testTag("genre_chip_$presetId")
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                        fontSize = 10.5.sp
                    ),
                    color = if (selected) Color.White else GameCtrlPalette.TextSecondary,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Dedicated Racing Left/Right Steering Paddles with smooth thumb-slide reversal (no lifting needed)
 * and instant zero-latency multi-touch support.
 */
@Composable
fun SteeringPaddlePairPad(
    activeMask: Int,
    scale: Float,
    onDirectionMaskChanged: (Int) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnDir by rememberUpdatedState(onDirectionMaskChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val totalW = (204.dp * scale).coerceIn(148.dp, 290.dp)
    val totalH = (116.dp * scale).coerceIn(82.dp, 168.dp)
    val leftActive = (activeMask and GamepadInputState.BTN_DPAD_LEFT) != 0
    val rightActive = (activeMask and GamepadInputState.BTN_DPAD_RIGHT) != 0

    val leftPress by animateFloatAsState(
        targetValue = if (leftActive) 1f else 0f,
        animationSpec = spring(0.55f, Spring.StiffnessHigh),
        label = "steer_left"
    )
    val rightPress by animateFloatAsState(
        targetValue = if (rightActive) 1f else 0f,
        animationSpec = spring(0.55f, Spring.StiffnessHigh),
        label = "steer_right"
    )

    Row(
        modifier = modifier
            .width(totalW)
            .height(totalH)
            .testTag("racing_steer_paddles")
            .pointerInput("racing_steer") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val halfW = size.width / 2f
                    var lastMask = -1

                    fun computeSteerMask(positions: List<Offset>): Int {
                        var mask = 0
                        for (p in positions) {
                            if (p.x < halfW) mask = mask or GamepadInputState.BTN_DPAD_LEFT
                            else mask = mask or GamepadInputState.BTN_DPAD_RIGHT
                        }
                        return mask
                    }

                    val initial = computeSteerMask(listOf(down.position))
                    lastMask = initial
                    currentOnDir(initial)
                    if (initial != 0) currentOnHaptic()

                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }.map {
                            it.consume()
                            it.position
                        }
                        if (pressed.isEmpty()) break
                        val next = computeSteerMask(pressed)
                        if (next != lastMask) {
                            lastMask = next
                            currentOnDir(next)
                            if (next != 0) currentOnHaptic()
                        }
                    }
                    if (lastMask != 0) currentOnHaptic()
                    currentOnDir(0)
                }
            },
        horizontalArrangement = Arrangement.spacedBy((10.dp * scale).coerceIn(6.dp, 16.dp))
    ) {
        SteerPaddleVisual(
            isLeft = true,
            press = leftPress,
            active = leftActive,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        SteerPaddleVisual(
            isLeft = false,
            press = rightPress,
            active = rightActive,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun SteerPaddleVisual(
    isLeft: Boolean,
    press: Float,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = GameCtrlPalette.AccentCyan
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                val s = 1f - 0.055f * press
                scaleX = s
                scaleY = s
                translationY = press * 3.dp.toPx()
            }
            .drawBehind {
                if (press > 0.05f) {
                    drawRoundRect(
                        color = accent.copy(alpha = 0.36f * press),
                        topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                        size = Size(size.width + 6.dp.toPx(), size.height + 6.dp.toPx()),
                        cornerRadius = CornerRadius(20.dp.toPx())
                    )
                }
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.55f * (1f - press * 0.5f)),
                    topLeft = Offset(2.dp.toPx(), (4f - 2f * press).dp.toPx()),
                    size = Size(size.width - 4.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(18.dp.toPx())
                )
            }
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (active) {
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.55f), GameCtrlPalette.AccentIndigo.copy(alpha = 0.85f))
                    )
                } else {
                    GameCtrlPalette.ControlKeycapBrush
                }
            )
            .border(
                width = if (active) 1.8.dp else 1.2.dp,
                brush = if (active) {
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.78f), accent))
                } else {
                    GameCtrlPalette.ControlBevelBorderBrush
                },
                shape = RoundedCornerShape(18.dp)
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Canvas(modifier = Modifier.size(34.dp)) {
                val w = size.width
                val h = size.height
                val p = Path().apply {
                    if (isLeft) {
                        moveTo(w * 0.72f, h * 0.14f)
                        lineTo(w * 0.24f, h * 0.50f)
                        lineTo(w * 0.72f, h * 0.86f)
                    } else {
                        moveTo(w * 0.28f, h * 0.14f)
                        lineTo(w * 0.76f, h * 0.50f)
                        lineTo(w * 0.28f, h * 0.86f)
                    }
                }
                drawPath(
                    path = p,
                    color = if (active) Color.White else accent.copy(alpha = 0.85f),
                    style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Text(
                text = if (isLeft) "LEFT" else "RIGHT",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    fontSize = 10.5.sp
                ),
                color = if (active) Color.White else GameCtrlPalette.TextSecondary
            )
        }
    }
}

/**
 * Tall sculpted 3D Gas / Brake pedal pad for Racing Remote Console.
 * Sends instant 100% analog pull on touch down (0ms lag) with smooth metal grip ridges and pressure fill.
 */
@Composable
fun RacingPedalPad(
    isGas: Boolean,
    value: Float,
    scale: Float,
    onValueChanged: (Float) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier,
    onRumblePulse: () -> Unit = {}
) {
    val currentOnValue by rememberUpdatedState(onValueChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val currentOnRumble by rememberUpdatedState(onRumblePulse)
    var localPressed by remember { mutableStateOf(false) }
    var dragLevel by remember { mutableFloatStateOf(0f) }
    val displayLevel = if (localPressed) dragLevel else value
    val animatedLevel by animateFloatAsState(
        targetValue = displayLevel,
        animationSpec = spring(0.60f, Spring.StiffnessHigh),
        label = if (isGas) "gas_pedal" else "brake_pedal"
    )
    val accent = if (isGas) GameCtrlPalette.BtnAGreen else GameCtrlPalette.BtnBRed
    val pedalW = ((if (isGas) 88.dp else 78.dp) * scale).coerceIn(64.dp, 134.dp)
    val pedalH = ((if (isGas) 152.dp else 124.dp) * scale).coerceIn(96.dp, 210.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .width(pedalW)
            .height(pedalH)
            .minimumInteractiveComponentSize()
            .testTag(if (isGas) "racing_gas_pedal" else "racing_brake_pedal")
            .graphicsLayer {
                val pull = animatedLevel.coerceIn(0f, 1f)
                val s = 1f - 0.055f * pull
                scaleX = s
                scaleY = s
                translationY = pull * 4.dp.toPx()
            }
            .pointerInput(isGas) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    localPressed = true
                    var lastEmitted = 1f
                    dragLevel = 1f
                    currentOnValue(1f)
                    currentOnHaptic()
                    if (isGas) currentOnRumble()
                    val startY = down.position.y
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id }
                        if (ch == null || !ch.pressed) {
                            ch?.consume()
                            break
                        }
                        ch.consume()
                        val dy = ch.position.y - startY
                        val level = if (abs(dy) > 20.dp.toPx()) {
                            (1f - ((dy - 20.dp.toPx()) / (size.height.toFloat() * 1.6f))).coerceIn(0.45f, 1f)
                        } else 1f
                        dragLevel = level
                        if (abs(level - lastEmitted) >= 0.04f || level == 0f || level == 1f) {
                            if (level != lastEmitted) {
                                lastEmitted = level
                                currentOnValue(level)
                            }
                        }
                    }
                    localPressed = false
                    dragLevel = 0f
                    if (lastEmitted != 0f) {
                        currentOnValue(0f)
                    }
                    currentOnHaptic()
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pull = animatedLevel.coerceIn(0f, 1f)

            if (pull > 0.05f) {
                drawRoundRect(
                    color = accent.copy(alpha = 0.34f * pull),
                    topLeft = Offset(-3.dp.toPx(), -3.dp.toPx()),
                    size = Size(w + 6.dp.toPx(), h + 6.dp.toPx()),
                    cornerRadius = CornerRadius(20.dp.toPx())
                )
            }

            // 3D pedal base shadow
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.60f * (1f - pull * 0.5f)),
                topLeft = Offset(3.dp.toPx(), (5f - 2.5f * pull).dp.toPx()),
                size = Size(w - 6.dp.toPx(), h),
                cornerRadius = CornerRadius(18.dp.toPx())
            )

            // Brushed aluminum/carbon pedal body
            drawRoundRect(
                brush = if (pull > 0.08f) {
                    Brush.verticalGradient(listOf(accent.copy(alpha = 0.52f), Color(0xFF141C2E)))
                } else {
                    Brush.verticalGradient(listOf(Color(0xFF2B3754), Color(0xFF182034), Color(0xFF0E1422)))
                },
                cornerRadius = CornerRadius(18.dp.toPx())
            )

            // Live vertical pressure bar fill rising from bottom
            if (pull > 0.02f) {
                val fillH = h * pull
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = 0.58f), accent.copy(alpha = 0.16f)),
                        startY = h - fillH,
                        endY = h
                    ),
                    topLeft = Offset(3.dp.toPx(), (h - fillH + 3.dp.toPx()).coerceAtLeast(3.dp.toPx())),
                    size = Size(w - 6.dp.toPx(), (fillH - 6.dp.toPx()).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(15.dp.toPx())
                )
            }

            // Tactile metallic grip slats
            val slatCount = if (isGas) 5 else 4
            for (i in 0 until slatCount) {
                val sy = h * (0.24f + i * 0.11f)
                drawRoundRect(
                    color = if (pull > 0.15f) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.11f),
                    topLeft = Offset(w * 0.16f, sy),
                    size = Size(w * 0.68f, 4.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }

            drawRoundRect(
                brush = if (pull > 0.08f) {
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.72f), accent))
                } else {
                    GameCtrlPalette.ControlBevelBorderBrush
                },
                cornerRadius = CornerRadius(18.dp.toPx()),
                style = Stroke(width = if (pull > 0.08f) 1.8.dp.toPx() else 1.2.dp.toPx())
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isGas) "GAS" else "BRAKE",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.8.sp,
                    fontSize = (12.5f * scale).coerceIn(10f, 16f).sp,
                    shadow = Shadow(color = accent.copy(alpha = 0.8f), blurRadius = if (displayLevel > 0.2f) 12f else 4f)
                ),
                color = if (displayLevel > 0.2f) Color.White else accent
            )
        }
    }
}

/**
 * Simple, uncluttered 3-button Racing Action Row: DRIFT (A/Space), NITRO (Y/Shift), RESET (B/R).
 */
@Composable
fun RacingActionClusterPad(
    activeMask: Int,
    scale: Float,
    onActionButtonChanged: (Int, Boolean, String) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = listOf(
        Triple(GamepadInputState.BTN_A, "DRIFT", GameCtrlPalette.BtnAGreen),
        Triple(GamepadInputState.BTN_Y, "NITRO", GameCtrlPalette.BtnYAmber),
        Triple(GamepadInputState.BTN_B, "RESET", GameCtrlPalette.BtnBRed)
    )
    val currentOnButton by rememberUpdatedState(onActionButtonChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)

    Row(
        modifier = modifier.testTag("racing_action_cluster"),
        horizontalArrangement = Arrangement.spacedBy((8.dp * scale).coerceIn(5.dp, 12.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        actions.forEach { (bit, label, color) ->
            val pressed = (activeMask and bit) != 0
            val pAnim by animateFloatAsState(
                targetValue = if (pressed) 1f else 0f,
                animationSpec = spring(0.55f, Spring.StiffnessHigh),
                label = "race_act_$label"
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width((62.dp * scale).coerceIn(48.dp, 88.dp))
                    .height((46.dp * scale).coerceIn(38.dp, 62.dp))
                    .minimumInteractiveComponentSize()
                    .graphicsLayer {
                        val s = 1f - 0.08f * pAnim
                        scaleX = s
                        scaleY = s
                        translationY = pAnim * 2.dp.toPx()
                    }
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        if (pressed) color.copy(alpha = 0.65f) else color.copy(alpha = 0.16f)
                    )
                    .border(
                        width = if (pressed) 1.6.dp else 1.dp,
                        color = if (pressed) Color.White else color.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(13.dp)
                    )
                    .pointerInput(bit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val actionTitle = label.lowercase().replaceFirstChar { it.uppercase() }
                            currentOnButton(bit, true, actionTitle)
                            currentOnHaptic()
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == down.id }
                                if (ch == null || !ch.pressed) {
                                    ch?.consume()
                                    break
                                }
                                ch.consume()
                            }
                            currentOnButton(bit, false, "")
                        }
                    }
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = (10.5f * scale).coerceIn(8.5f, 13f).sp,
                        letterSpacing = 0.5.sp
                    ),
                    color = if (pressed) Color.White else color
                )
            }
        }
    }
}

/**
 * Classic 6-Button Arcade Fighting Deck with multi-touch & slide support:
 * Top row:    LP (X/J)  |  HP (Y/K)  |  SP (RB/L)
 * Bottom row: LK (A/U)  |  HK (B/I)  |  BLK (LB/O)
 */
@Composable
fun ArcadeFightClusterPad(
    activeMask: Int,
    scale: Float,
    onFightMaskChanged: (Int) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnMask by rememberUpdatedState(onFightMaskChanged)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val deckW = (242.dp * scale).coerceIn(176.dp, 340.dp)
    val deckH = (156.dp * scale).coerceIn(114.dp, 224.dp)
    val btnSize = (64.dp * scale).coerceIn(48.dp, 90.dp)

    val buttons = listOf(
        FightBtnSpec(GamepadInputState.BTN_X, "LP", "P1", GameCtrlPalette.BtnXCyan, 0.19f, 0.34f),
        FightBtnSpec(GamepadInputState.BTN_Y, "HP", "P2", GameCtrlPalette.BtnYAmber, 0.50f, 0.25f),
        FightBtnSpec(GamepadInputState.BTN_RB, "SP", "EX", GameCtrlPalette.Player4Purple, 0.81f, 0.32f),
        FightBtnSpec(GamepadInputState.BTN_A, "LK", "K1", GameCtrlPalette.BtnAGreen, 0.19f, 0.74f),
        FightBtnSpec(GamepadInputState.BTN_B, "HK", "K2", GameCtrlPalette.BtnBRed, 0.50f, 0.65f),
        FightBtnSpec(GamepadInputState.BTN_LB, "BLK", "G", GameCtrlPalette.AccentIndigo, 0.81f, 0.72f)
    )

    Box(
        modifier = modifier
            .width(deckW)
            .height(deckH)
            .testTag("arcade_fight_cluster")
            .pointerInput("fight_deck") {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val hitR = (w * 0.165f).coerceAtLeast(32f)

                    fun computeMask(pointers: List<Offset>): Int {
                        var mask = 0
                        for (pt in pointers) {
                            for (b in buttons) {
                                val cx = b.xFrac * w
                                val cy = b.yFrac * h
                                if (hypot(pt.x - cx, pt.y - cy) <= hitR) {
                                    mask = mask or b.bit
                                }
                            }
                        }
                        return mask
                    }

                    var lastMask = computeMask(listOf(down.position))
                    currentOnMask(lastMask)
                    if (lastMask != 0) currentOnHaptic()

                    while (true) {
                        val ev = awaitPointerEvent()
                        val pressedPts = ev.changes.filter { it.pressed }.map {
                            it.consume()
                            it.position
                        }
                        if (pressedPts.isEmpty()) break
                        val next = computeMask(pressedPts)
                        if (next != lastMask) {
                            lastMask = next
                            currentOnMask(next)
                            if (next != 0) currentOnHaptic()
                        }
                    }
                    if (lastMask != 0) currentOnHaptic()
                    currentOnMask(0)
                }
            }
    ) {
        buttons.forEach { b ->
            val pressed = (activeMask and b.bit) != 0
            ArcadeFightButtonVisual(
                label = b.label,
                color = b.color,
                pressed = pressed,
                size = btnSize,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(
                        x = deckW * b.xFrac - btnSize / 2,
                        y = deckH * b.yFrac - btnSize / 2
                    )
            )
        }
    }
}

private data class FightBtnSpec(
    val bit: Int,
    val label: String,
    val sub: String,
    val color: Color,
    val xFrac: Float,
    val yFrac: Float
)

@Composable
private fun ArcadeFightButtonVisual(
    label: String,
    color: Color,
    pressed: Boolean,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val pressAnim by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(0.50f, Spring.StiffnessHigh),
        label = "fight_btn_$label"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = 1f - 0.09f * pressAnim
                scaleX = s
                scaleY = s
                translationY = pressAnim * 3.dp.toPx()
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val c = Offset(this.size.width / 2f, this.size.height / 2f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = 0.34f + 0.44f * pressAnim), Color.Transparent),
                    center = c,
                    radius = r * (1.35f + 0.18f * pressAnim)
                ),
                radius = r * (1.35f + 0.18f * pressAnim),
                center = c
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.65f),
                radius = r,
                center = c + Offset(0f, (3f - 1.5f * pressAnim).dp.toPx())
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.62f + 0.25f * pressAnim), Color(0xFF101624)),
                    startY = c.y - r,
                    endY = c.y + r
                ),
                radius = r,
                center = c
            )
            drawCircle(
                color = if (pressed) Color.White.copy(alpha = 0.85f) else color.copy(alpha = 0.78f),
                radius = r * 0.88f,
                center = c,
                style = Stroke(width = (1.5f + 0.8f * pressAnim).dp.toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF151C2C), color.copy(alpha = 0.28f + 0.30f * pressAnim)),
                    center = c,
                    radius = r * 0.76f
                ),
                radius = r * 0.76f,
                center = c
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.26f).coerceIn(11f, 18f).sp,
                letterSpacing = 0.5.sp,
                shadow = Shadow(color = color.copy(alpha = 0.9f), blurRadius = if (pressed) 12f else 6f)
            ),
            color = Color.White
        )
    }
}
