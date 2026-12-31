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
import androidx.compose.material.icons.rounded.Wifi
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
import androidx.compose.ui.graphics.Shadow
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
            .padding(horizontal = 10.dp, vertical = 4.dp),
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
                .clip(RoundedCornerShape(10.dp))
                .minimumInteractiveComponentSize()
                .clickable(onClick = onReconnectTap)
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .weight(1.1f, fill = false)
        ) {
            Text(
                text = state.connectedHostName,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.2.sp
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
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (state.isConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.weight(0.55f))

        // Center Floating Glass Capsule: P1 glowing ring | Solo • 1P | PC / TV switch
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF1A2238).copy(alpha = 0.94f),
                            Color(0xFF111728).copy(alpha = 0.96f)
                        )
                    )
                )
                .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .drawBehind {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    playerAccent.copy(alpha = 0.45f),
                                    Color.Transparent
                                )
                            ),
                            radius = size.minDimension * 0.72f
                        )
                    }
                    .clip(CircleShape)
                    .background(playerAccent.copy(alpha = 0.22f))
                    .border(1.5.dp, playerAccent, CircleShape)
                    .clickable(onClick = onCyclePlayerSlot)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("game_ctrl_player_badge")
            ) {
                Text(
                    text = "P${state.activePlayerSlot}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.5.sp
                    ),
                    color = GameCtrlPalette.TextPrimary
                )
            }

            Text(
                text = state.playerCountLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                ),
                color = GameCtrlPalette.TextPrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onOpenPairing)
                    .padding(horizontal = 4.dp, vertical = 3.dp)
            )

            // Clean PC | TV segmented toggle matching mockup
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(GameCtrlPalette.ControlRecessed)
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
                    .padding(2.5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryModes = listOf(TargetPlatformMode.PC, TargetPlatformMode.SMART_TV)
                primaryModes.forEach { mode ->
                    val active = state.targetPlatform == mode ||
                        (mode == TargetPlatformMode.PC &&
                            state.targetPlatform != TargetPlatformMode.SMART_TV)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (active) {
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            GameCtrlPalette.ControlSurfaceTop,
                                            GameCtrlPalette.ControlSurface
                                        )
                                    )
                                } else {
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                }
                            )
                            .border(
                                width = if (active) 1.dp else 0.dp,
                                color = if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                                shape = RoundedCornerShape(11.dp)
                            )
                            .minimumInteractiveComponentSize()
                            .clickable { onSelectPlatform(mode) }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        val displayText = if (mode == TargetPlatformMode.PC &&
                            state.targetPlatform != TargetPlatformMode.PC &&
                            state.targetPlatform != TargetPlatformMode.SMART_TV
                        ) {
                            state.targetPlatform.label
                        } else {
                            mode.label
                        }
                        Text(
                            text = displayText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = if (active) Color.White else GameCtrlPalette.TextSecondary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(0.55f))

        // Right Action Buttons: Pair, Edit, Settings, Wi-Fi + Battery & Clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                    modifier = Modifier.size(20.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = "Wi-Fi Signal",
                    tint = if (state.isConnected) GameCtrlPalette.ConnectedGreen else GameCtrlPalette.TextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Icon(
                    imageVector = Icons.Rounded.BatteryFull,
                    contentDescription = "Battery ${state.telemetry.batteryPercent}%",
                    tint = GameCtrlPalette.ConnectedGreen,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${state.telemetry.batteryPercent}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = GameCtrlPalette.TextSecondary
                )
                Text(
                    text = state.telemetry.clockText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    ),
                    color = GameCtrlPalette.TextPrimary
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
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(GameCtrlPalette.ControlKeycapBrush)
            .border(1.dp, GameCtrlPalette.ControlBevelBorderBrush, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            ),
            color = GameCtrlPalette.TextPrimary
        )
    }
}

/**
 * Sculpted curved analog trigger (LT / RT) with realistic 3D rocker contour, embossed grip micro-ridges,
 * recessed cyan pressure progress fill, physical depression scale 0.96x + downward travel, and detent rumble.
 */
@Composable
fun AnalogTriggerPad(
    label: String,
    subLabel: String,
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
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessHigh),
        label = "trigger_level"
    )
    val isRightTrigger = label.startsWith("R", ignoreCase = true)
    val padW = (92.dp * scale).coerceIn(66.dp, 140.dp)
    val padH = (42.dp * scale).coerceIn(30.dp, 64.dp)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .width(padW)
                .height(padH)
                .minimumInteractiveComponentSize()
                .graphicsLayer {
                    val pull = animatedLevel.coerceIn(0f, 1f)
                    val s = 1f - (0.045f * pull)
                    scaleX = s
                    scaleY = s
                    translationY = pull * 3.dp.toPx()
                }
                .pointerInput(label) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        localPressed = true
                        dragLevel = 1f
                        currentOnValue(1f)
                        currentOnHaptic()
                        currentOnRumble()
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
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val pull = animatedLevel.coerceIn(0f, 1f)

                // Sculpted curved ergonomic trigger silhouette (tapers gently with concave grip arch)
                fun buildTriggerPath(inset: Float = 0f): Path {
                    val l = inset
                    val r = w - inset
                    val topY = inset
                    val botOuter = h - inset
                    val botInner = h * 0.80f - inset
                    val cr = 11.dp.toPx()
                    return Path().apply {
                        if (!isRightTrigger) {
                            moveTo(l + cr, topY)
                            lineTo(r - cr, topY + 2.dp.toPx())
                            quadraticTo(r, topY + 2.dp.toPx(), r, topY + cr + 2.dp.toPx())
                            lineTo(r, botInner - cr * 0.6f)
                            quadraticTo(r, botInner, r - cr, botInner)
                            cubicTo(
                                w * 0.58f, botInner - 1.dp.toPx(),
                                w * 0.42f, botOuter,
                                l + cr, botOuter
                            )
                            quadraticTo(l, botOuter, l, botOuter - cr)
                            lineTo(l, topY + cr)
                            quadraticTo(l, topY, l + cr, topY)
                        } else {
                            moveTo(l + cr, topY + 2.dp.toPx())
                            lineTo(r - cr, topY)
                            quadraticTo(r, topY, r, topY + cr)
                            lineTo(r, botOuter - cr)
                            quadraticTo(r, botOuter, r - cr, botOuter)
                            cubicTo(
                                w * 0.58f, botOuter,
                                w * 0.42f, botInner - 1.dp.toPx(),
                                l + cr, botInner
                            )
                            quadraticTo(l, botInner, l, botInner - cr * 0.6f)
                            lineTo(l, topY + cr + 2.dp.toPx())
                            quadraticTo(l, topY + 2.dp.toPx(), l + cr, topY + 2.dp.toPx())
                        }
                        close()
                    }
                }

                val triggerPath = buildTriggerPath()

                // 3D cast drop shadow underneath trigger rocker
                if (pull < 0.7f) {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.55f * (1f - pull * 0.6f)),
                        topLeft = Offset(3.dp.toPx(), 4.dp.toPx()),
                        size = Size(w - 6.dp.toPx(), h - 2.dp.toPx()),
                        cornerRadius = CornerRadius(12.dp.toPx())
                    )
                }

                // Ambient cyan glow when pulled
                if (pull > 0.05f) {
                    drawRoundRect(
                        color = GameCtrlPalette.AccentCyan.copy(alpha = 0.30f * pull),
                        topLeft = Offset(-2.dp.toPx(), -2.dp.toPx()),
                        size = Size(w + 4.dp.toPx(), h + 4.dp.toPx()),
                        cornerRadius = CornerRadius(14.dp.toPx())
                    )
                }

                // Sculpted 3D gradient body
                drawPath(
                    path = triggerPath,
                    brush = if (localPressed || pull > 0.05f) GameCtrlPalette.ControlKeycapPressedBrush
                    else GameCtrlPalette.ControlKeycapBrush
                )

                // Top specular bevel & bottom dark lip
                drawPath(
                    path = triggerPath,
                    brush = if (pull > 0.08f) {
                        Brush.verticalGradient(
                            colors = listOf(
                                GameCtrlPalette.AccentCyan.copy(alpha = 0.85f),
                                GameCtrlPalette.AccentIndigo.copy(alpha = 0.60f)
                            )
                        )
                    } else {
                        GameCtrlPalette.ControlBevelBorderBrush
                    },
                    style = Stroke(width = if (pull > 0.08f) 1.5.dp.toPx() else 1.1.dp.toPx())
                )

                // Embossed tactile grip micro-ridges on bottom outer shoulder
                val ridgeBaseX = if (!isRightTrigger) w * 0.14f else w * 0.66f
                val ridgeCount = 6
                val ridgeStep = (w * 0.20f) / ridgeCount
                for (i in 0 until ridgeCount) {
                    val rx = ridgeBaseX + i * ridgeStep
                    drawLine(
                        color = Color.White.copy(alpha = 0.08f),
                        start = Offset(rx, h * 0.72f),
                        end = Offset(rx, h * 0.88f),
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp)
                    .padding(bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = (12f * scale).coerceIn(9.5f, 15.5f).sp
                    ),
                    color = if (animatedLevel > 0.2f) Color.White else GameCtrlPalette.TextPrimary
                )
                // Embedded recessed cyan pressure indicator bar
                Box(
                    modifier = Modifier
                        .width((36.dp * scale).coerceIn(22.dp, 54.dp))
                        .height((7.dp * scale).coerceIn(5.dp, 9.dp))
                        .clip(CircleShape)
                        .background(GameCtrlPalette.ControlRecessed)
                        .border(0.75.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                        .padding(1.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedLevel.coerceIn(0.45f, 1f))
                            .clip(CircleShape)
                            .background(GameCtrlPalette.TriggerFillBrush)
                    )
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
 * Tactile 3D beveled shoulder bumper pill (LB / RB) with top specular lighting, mechanical spring depress,
 * physical scale 0.96x + downward travel, and periwinkle glow rim.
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width((84.dp * scale).coerceIn(58.dp, 132.dp))
                .height((37.dp * scale).coerceIn(26.dp, 56.dp))
                .minimumInteractiveComponentSize()
                .drawBehind {
                    // Subtle resting 3D drop shadow
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.52f * (1f - pressAnim * 0.7f)),
                        topLeft = Offset(2.dp.toPx(), (3.5f - 2f * pressAnim).dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(12.dp.toPx())
                    )
                    if (pressAnim > 0.05f) {
                        drawRoundRect(
                            color = GameCtrlPalette.AccentGlow.copy(alpha = 0.36f * pressAnim),
                            cornerRadius = CornerRadius(13.dp.toPx())
                        )
                    }
                }
                .graphicsLayer {
                    val s = 1f - 0.05f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = pressAnim * 2.5.dp.toPx()
                }
                .clip(RoundedCornerShape(11.dp))
                .background(
                    if (isPressed) {
                        Brush.verticalGradient(
                            colors = listOf(GameCtrlPalette.AccentIndigo, Color(0xFF4F5EE0))
                        )
                    } else {
                        GameCtrlPalette.ControlKeycapBrush
                    }
                )
                .border(
                    width = if (isPressed) 1.5.dp else 1.1.dp,
                    brush = if (isPressed) {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.65f), GameCtrlPalette.AccentGlow))
                    } else {
                        GameCtrlPalette.ControlBevelBorderBrush
                    },
                    shape = RoundedCornerShape(11.dp)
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
                    fontSize = (12.5f * scale).coerceIn(9.5f, 16.5f).sp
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
 * Deep concave ergonomic 360° analog thumbstick with concentric rubberized grip ridges,
 * luminous glowing halo ring, smooth spring snap-back, raw unbuffered multi-touch tracking,
 * and click support (L3 / R3) with dual-motor pulse.
 */
@Composable
fun AnalogThumbstickPad(
    label: String,
    scale: Float,
    accentHalo: Color = GameCtrlPalette.AccentIndigo,
    onAxisChanged: (x: Float, y: Float) -> Unit,
    onClickStick: (Boolean) -> Unit,
    onHapticTick: () -> Unit,
    modifier: Modifier = Modifier,
    onRumblePulse: () -> Unit = {}
) {
    val currentOnAxis by rememberUpdatedState(onAxisChanged)
    val currentOnClick by rememberUpdatedState(onClickStick)
    val currentOnHaptic by rememberUpdatedState(onHapticTick)
    val currentOnRumble by rememberUpdatedState(onRumblePulse)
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
        targetValue = if (isStickClicked) 0.90f else if (isTouching) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh),
        label = "stick_cap_scale"
    )

    val outerSize = (124.dp * scale).coerceIn(82.dp, 186.dp)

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
                            currentOnRumble()
                            scope.launch {
                                clickRingAnim.snapTo(0.05f)
                                clickRingAnim.animateTo(1f, tween(280))
                            }
                        }
                        currentOnHaptic()

                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = (size.width * 0.33f).coerceAtLeast(12f)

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
                val baseRadius = size.minDimension * 0.43f
                val knobOffset = center + knobAnim.value
                val knobRadius = size.minDimension * 0.255f * capClickScale

                // Soft outer ambient halo + crisp luminous ring matching mockup
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            accentHalo.copy(alpha = 0.28f + 0.36f * touchGlow),
                            accentHalo.copy(alpha = 0.12f + 0.18f * touchGlow),
                            Color.Transparent
                        ),
                        center = center,
                        radius = size.minDimension * (0.50f + 0.03f * touchGlow)
                    ),
                    radius = size.minDimension * (0.50f + 0.03f * touchGlow),
                    center = center
                )

                // L3/R3 Click shockwave ring
                val rProg = clickRingAnim.value
                if (rProg in 0.01f..0.99f) {
                    drawCircle(
                        color = accentHalo.copy(alpha = (1f - rProg) * 0.90f),
                        radius = knobRadius + (baseRadius - knobRadius) * rProg,
                        center = knobOffset,
                        style = Stroke(width = 2.6.dp.toPx())
                    )
                }

                // Deep recessed thumbstick housing well
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF060912),
                            Color(0xFF0B101D),
                            Color(0xFF141C30)
                        ),
                        center = center,
                        radius = baseRadius
                    ),
                    radius = baseRadius,
                    center = center
                )

                // Luminous glowing outer perimeter ring
                drawCircle(
                    color = accentHalo.copy(alpha = 0.55f + 0.40f * touchGlow),
                    radius = baseRadius,
                    center = center,
                    style = Stroke(width = (1.8f + 0.8f * touchGlow).dp.toPx())
                )

                // Subtle cardinal ticks inside housing rim
                for (i in 0 until 12) {
                    val angle = (i * 30.0) * (PI / 180.0)
                    val innerR = baseRadius * 0.88f
                    val outerR = baseRadius * 0.96f
                    drawLine(
                        color = Color.White.copy(alpha = if (i % 3 == 0) 0.30f else 0.10f),
                        start = Offset(
                            center.x + (innerR * cos(angle)).toFloat(),
                            center.y + (innerR * sin(angle)).toFloat()
                        ),
                        end = Offset(
                            center.x + (outerR * cos(angle)).toFloat(),
                            center.y + (outerR * sin(angle)).toFloat()
                        ),
                        strokeWidth = if (i % 3 == 0) 1.5.dp.toPx() else 0.9.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // Cast shadow beneath rubber cap inside well
                drawCircle(
                    color = Color.Black.copy(alpha = 0.65f),
                    radius = knobRadius * 1.07f,
                    center = knobOffset + Offset(0f, 3.dp.toPx())
                )

                // Subtle luminous stem glow ring around cap rim
                drawCircle(
                    color = accentHalo.copy(alpha = if (isTouching) 0.78f else 0.28f),
                    radius = knobRadius * 1.08f,
                    center = knobOffset,
                    style = Stroke(width = 1.6.dp.toPx())
                )

                // Outer chamfered rubber rim of thumbstick cap (top-down lighting)
                drawCircle(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF39445E),
                            Color(0xFF232B3E),
                            Color(0xFF141A29)
                        ),
                        startY = knobOffset.y - knobRadius,
                        endY = knobOffset.y + knobRadius
                    ),
                    radius = knobRadius,
                    center = knobOffset
                )

                // Deep concave central thumbwell depression
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF171D2B),
                            Color(0xFF222B40),
                            Color(0xFF2E3850)
                        ),
                        center = knobOffset + Offset(0f, knobRadius * 0.12f),
                        radius = knobRadius * 0.80f
                    ),
                    radius = knobRadius * 0.80f,
                    center = knobOffset
                )

                // 4 Concentric rubberized tactile grip ridges
                val ridgeFracs = floatArrayOf(0.86f, 0.74f, 0.62f, 0.48f)
                ridgeFracs.forEachIndexed { idx, frac ->
                    drawCircle(
                        color = Color.White.copy(alpha = if (idx == 0) 0.20f else 0.08f),
                        radius = knobRadius * frac,
                        center = knobOffset,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

                // Subtle top specular highlight along upper rim of rubber cap
                drawArc(
                    color = Color.White.copy(alpha = 0.24f),
                    startAngle = 215f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(knobOffset.x - knobRadius * 0.88f, knobOffset.y - knobRadius * 0.88f),
                    size = Size(knobRadius * 1.76f, knobRadius * 1.76f),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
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
 * Contoured physical 8-way D-Pad dish with central concave thumb well, bevelled cross arms,
 * embossed directional triangles, pivot-point rocker tilt physics, and glowing directional highlight.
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
    val padSize = (118.dp * scale).coerceIn(80.dp, 178.dp)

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
        targetValue = if (anyActive) 0.96f else 1f,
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
                    translationX = tiltX * 2.2.dp.toPx()
                    translationY = tiltY * 2.2.dp.toPx() + (if (anyActive) 1.5.dp.toPx() else 0f)
                }
        ) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = size.minDimension * 0.47f

            // Outer recessed mounting shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.55f),
                radius = outerR * 1.03f,
                center = Offset(cx, cy + 2.5.dp.toPx())
            )

            // Contoured circular dish backing (like Xbox Elite / Pro dish)
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF28334C),
                        Color(0xFF1A2236),
                        Color(0xFF121828)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )
            // Inner concave bevel shading inside circular dish
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF141B2D),
                        Color(0xFF212B42).copy(alpha = 0.85f),
                        Color(0xFF182034)
                    ),
                    center = Offset(cx, cy),
                    radius = outerR * 0.90f
                ),
                radius = outerR * 0.90f,
                center = Offset(cx, cy)
            )
            // Circular dish specular top rim
            drawCircle(
                brush = GameCtrlPalette.ControlBevelBorderBrush,
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.3.dp.toPx())
            )

            val armHalf = outerR * 0.25f
            val armLen = outerR * 0.80f

            // Raised beveled cross arms inside the contoured dish
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF33405E), Color(0xFF212B42), Color(0xFF171F31)),
                    startY = cy - armLen,
                    endY = cy + armLen
                ),
                topLeft = Offset(cx - armHalf, cy - armLen),
                size = Size(armHalf * 2f, armLen * 2f),
                cornerRadius = CornerRadius(9.dp.toPx())
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF2E3A56), Color(0xFF20293F), Color(0xFF161D2E)),
                    startY = cy - armHalf,
                    endY = cy + armHalf
                ),
                topLeft = Offset(cx - armLen, cy - armHalf),
                size = Size(armLen * 2f, armHalf * 2f),
                cornerRadius = CornerRadius(9.dp.toPx())
            )

            // Active directional rocker glow
            if (anyActive) {
                val glowCenter = Offset(cx + tiltX * armLen * 0.56f, cy + tiltY * armLen * 0.56f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            GameCtrlPalette.AccentCyan.copy(alpha = 0.45f),
                            GameCtrlPalette.AccentGlow.copy(alpha = 0.20f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = armHalf * 2.1f
                    ),
                    radius = armHalf * 2.1f,
                    center = glowCenter
                )
            }

            // Deep circular central concave thumbwell depression
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0E1422),
                        Color(0xFF1B2336),
                        Color(0xFF2C3752)
                    ),
                    center = Offset(cx, cy + 1.5.dp.toPx()),
                    radius = armHalf * 0.78f
                ),
                radius = armHalf * 0.78f,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = armHalf * 0.78f,
                center = Offset(cx, cy),
                style = Stroke(width = 0.9.dp.toPx())
            )

            fun drawArrow(dx: Float, dy: Float, active: Boolean) {
                val tipX = cx + dx * armLen * 0.72f
                val tipY = cy + dy * armLen * 0.72f
                val baseX = cx + dx * armLen * 0.48f
                val baseY = cy + dy * armLen * 0.48f
                val perpX = -dy * armHalf * 0.34f
                val perpY = dx * armHalf * 0.34f
                val path = Path().apply {
                    moveTo(tipX, tipY)
                    lineTo(baseX + perpX, baseY + perpY)
                    lineTo(baseX - perpX, baseY - perpY)
                    close()
                }
                drawPath(
                    path = path,
                    color = if (active) Color.White else Color(0xFF94A3B8).copy(alpha = 0.72f)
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
            .graphicsLayer {
                val s = 1f - (0.08f * pressProgress)
                scaleX = s
                scaleY = s
                translationY = pressProgress * 2.5.dp.toPx()
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Ambient radial glow under acrylic dome
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.36f + 0.44f * pressProgress),
                        Color.Transparent
                    ),
                    center = center,
                    radius = r * (1.42f + 0.24f * pressProgress)
                ),
                radius = r * (1.42f + 0.24f * pressProgress),
                center = center
            )

            // Expanding radial haptic pulse ring
            val p = rippleExpand.value
            if (p < 0.99f) {
                drawCircle(
                    color = color.copy(alpha = (1f - p) * 0.78f),
                    radius = r * (1.0f + 0.65f * p),
                    center = center,
                    style = Stroke(width = 2.2.dp.toPx())
                )
            }

            // 3D Base drop shadow
            drawCircle(
                color = Color.Black.copy(alpha = 0.62f * (1f - pressProgress * 0.5f)),
                radius = r,
                center = center + Offset(0f, (2.8f - 1.5f * pressProgress).dp.toPx())
            )

            // Dual-molded translucent acrylic outer shell
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = 0.65f + 0.25f * pressProgress),
                        color.copy(alpha = 0.28f),
                        Color(0xFF0B101D).copy(alpha = 0.94f)
                    ),
                    startY = center.y - r,
                    endY = center.y + r
                ),
                radius = r,
                center = center
            )

            // Deep refractive colored core inside crystal dome
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        color.copy(alpha = 0.55f + 0.35f * pressProgress),
                        color.copy(alpha = 0.22f + 0.20f * pressProgress),
                        Color(0xFF0E1422).copy(alpha = 0.88f)
                    ),
                    center = center + Offset(0f, r * 0.14f),
                    radius = r * 0.86f
                ),
                radius = r * 0.86f,
                center = center
            )

            // Internal refractive glass rim ring
            drawCircle(
                color = color.copy(alpha = 0.55f + 0.35f * pressProgress),
                radius = r * 0.80f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Convex top crescent specular dome reflection
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.42f - 0.14f * pressProgress),
                        Color.Transparent
                    ),
                    startY = center.y - r * 0.88f,
                    endY = center.y - r * 0.18f
                ),
                topLeft = Offset(center.x - r * 0.56f, center.y - r * 0.84f),
                size = Size(r * 1.12f, r * 0.56f)
            )

            // Outer chamfered glass rim highlight
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        color.copy(alpha = 0.88f)
                    )
                ),
                radius = r,
                center = center,
                style = Stroke(width = (1.4f + 0.8f * pressProgress).dp.toPx())
            )
        }
        Text(
            text = letter,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.42f).coerceIn(13f, 23f).sp,
                shadow = Shadow(
                    color = color.copy(alpha = 0.90f),
                    offset = Offset.Zero,
                    blurRadius = if (pressed) 14f else 8f
                )
            ),
            color = Color.White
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
    val hubWidth = (288.dp * scale).coerceIn(220.dp, 376.dp)
    val presetName = state.activePreset?.name ?: "Xbox Default"
    val turboTransition = rememberInfiniteTransition(label = "turbo_pulse")
    val turboAlpha by turboTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse),
        label = "turbo_dot"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.width(hubWidth)
    ) {
        // Frosted Glass Hub Card (#131929 + 1px rgba(255,255,255,0.08) hairline border)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.42f),
                        topLeft = Offset(2.dp.toPx(), 6.dp.toPx()),
                        size = Size(size.width - 4.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(20.dp.toPx())
                    )
                }
                .clip(RoundedCornerShape(18.dp))
                .background(GameCtrlPalette.CardGlassBrush)
                .border(1.dp, GameCtrlPalette.CardHairlineBorder, RoundedCornerShape(18.dp))
                .padding(horizontal = 13.dp, vertical = 11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            // Top Recessed Status Pill: "Preset: Xbox Default • Latency: 3ms"
            // Tapping still cycles universal game input compatibility mode cleanly!
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(GameCtrlPalette.ControlRecessed.copy(alpha = 0.92f))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .clickable {
                        onHapticTick()
                        onCycleGameProfile()
                    }
                    .padding(horizontal = 13.dp, vertical = 5.dp)
            ) {
                val badgeText = if (state.settings.gameInputProfile == GameInputProfile.GAMEPAD_STANDARD) {
                    "Preset: $presetName • Latency: ${state.latencyMs}ms"
                } else {
                    "Preset: $presetName (${state.settings.gameInputProfile.shortLabel}) • ${state.latencyMs}ms"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = (10.5f * scale).coerceIn(9f, 12.5f).sp
                    ),
                    color = GameCtrlPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // System Row: View, Guide, Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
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
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // Turbo Toggle (with periwinkle glowing dot)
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
                            .size(11.dp)
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            GameCtrlPalette.AccentGlow.copy(alpha = if (state.turboEnabled) 0.90f else 0.45f),
                                            Color.Transparent
                                        )
                                    ),
                                    radius = size.minDimension * 1.1f
                                )
                            }
                            .clip(CircleShape)
                            .background(
                                if (state.turboEnabled) Color.White.copy(alpha = turboAlpha)
                                else GameCtrlPalette.AccentIndigo
                            )
                    )
                }

                // Gyro Aiming Toggle (vibrant glowing periwinkle #6C7BFF/#818CF8 when active)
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
                        modifier = Modifier.size(17.dp)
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
                        tint = if (state.mouseToggleEnabled) Color.White else GameCtrlPalette.TextPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Utility Bar: Capture | Record | Mic Mute | Vol - / +
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UtilityTile(
                icon = Icons.Rounded.CameraAlt,
                label = "Capture",
                active = false,
                scale = scale,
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
                scale = scale,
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
                scale = scale,
                onClick = {
                    onHapticTick()
                    onUtilityAction("MIC_MUTE", "Mic Mute")
                },
                modifier = Modifier.weight(1f)
            )
            // Split Vol - / + 3D beveled tile
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height((36.dp * scale).coerceIn(28.dp, 46.dp))
                        .drawBehind {
                            drawRoundRect(
                                color = Color.Black.copy(alpha = 0.45f),
                                topLeft = Offset(1.dp.toPx(), 2.5.dp.toPx()),
                                size = Size(size.width - 2.dp.toPx(), size.height),
                                cornerRadius = CornerRadius(11.dp.toPx())
                            )
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(GameCtrlPalette.ControlKeycapBrush)
                        .border(1.dp, GameCtrlPalette.ControlBevelBorderBrush, RoundedCornerShape(10.dp)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .minimumInteractiveComponentSize()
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
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .minimumInteractiveComponentSize()
                            .clickable {
                                onHapticTick()
                                onUtilityAction("VOL_UP", "Volume +")
                            }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Volume Up",
                            tint = GameCtrlPalette.TextPrimary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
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

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height((36.dp * scale).coerceIn(28.dp, 48.dp))
                .minimumInteractiveComponentSize()
                .drawBehind {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.48f * (1f - pressAnim * 0.6f)),
                        topLeft = Offset(1.dp.toPx(), (2.5f - 1.5f * pressAnim).dp.toPx()),
                        size = Size(size.width - 2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(11.dp.toPx())
                    )
                }
                .graphicsLayer {
                    val s = 1f - 0.045f * pressAnim
                    scaleX = s
                    scaleY = s
                    translationY = pressAnim * 2.dp.toPx()
                }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (pressed) Brush.verticalGradient(listOf(GameCtrlPalette.AccentIndigo, Color(0xFF4F5EE0)))
                    else GameCtrlPalette.ControlKeycapBrush
                )
                .border(
                    width = 1.dp,
                    brush = if (pressed) {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), GameCtrlPalette.AccentGlow))
                    } else {
                        GameCtrlPalette.ControlBevelBorderBrush
                    },
                    shape = RoundedCornerShape(10.dp)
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
        Spacer(Modifier.height(3.dp))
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
    val activeScale by animateFloatAsState(
        targetValue = if (active) 0.96f else 1f,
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
                .height((36.dp * scale).coerceIn(28.dp, 48.dp))
                .minimumInteractiveComponentSize()
                .drawBehind {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.48f),
                        topLeft = Offset(1.dp.toPx(), 2.5.dp.toPx()),
                        size = Size(size.width - 2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(11.dp.toPx())
                    )
                    if (active) {
                        drawRoundRect(
                            color = GameCtrlPalette.AccentGlow.copy(alpha = 0.44f),
                            topLeft = Offset(-2.dp.toPx(), -2.dp.toPx()),
                            size = Size(size.width + 4.dp.toPx(), size.height + 4.dp.toPx()),
                            cornerRadius = CornerRadius(13.dp.toPx())
                        )
                    }
                }
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                    translationY = if (active) 1.dp.toPx() else 0f
                }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (active) {
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF939CFF), GameCtrlPalette.AccentIndigo)
                        )
                    } else {
                        GameCtrlPalette.ControlKeycapBrush
                    }
                )
                .border(
                    width = 1.dp,
                    brush = if (active) {
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), GameCtrlPalette.AccentGlow))
                    } else {
                        GameCtrlPalette.ControlBevelBorderBrush
                    },
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable(onClick = onClick)
        ) {
            iconContent()
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 9.sp
            ),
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
    scale: Float = 1f,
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
                .height((36.dp * scale).coerceIn(28.dp, 46.dp))
                .minimumInteractiveComponentSize()
                .drawBehind {
                    drawRoundRect(
                        color = Color.Black.copy(alpha = 0.45f),
                        topLeft = Offset(1.dp.toPx(), 2.5.dp.toPx()),
                        size = Size(size.width - 2.dp.toPx(), size.height),
                        cornerRadius = CornerRadius(11.dp.toPx())
                    )
                }
                .graphicsLayer {
                    scaleX = activeScale
                    scaleY = activeScale
                }
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (active) Brush.verticalGradient(listOf(activeTint.copy(alpha = 0.35f), activeTint.copy(alpha = 0.18f)))
                    else GameCtrlPalette.ControlKeycapBrush
                )
                .border(
                    width = 1.dp,
                    brush = if (active) {
                        Brush.verticalGradient(listOf(activeTint, activeTint.copy(alpha = 0.5f)))
                    } else {
                        GameCtrlPalette.ControlBevelBorderBrush
                    },
                    shape = RoundedCornerShape(10.dp)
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
        Spacer(Modifier.height(3.dp))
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
