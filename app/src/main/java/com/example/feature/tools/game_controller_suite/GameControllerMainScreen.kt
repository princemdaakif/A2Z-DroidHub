package com.example.feature.tools.game_controller_suite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Screen 1 — 1v1 Game Controller (Auto-Landscape Main Screen)
 * Dynamically auto-fits all phone aspect ratios (16:9 to 21:9), isolates every multi-touch zone,
 * and honors custom placements, scale, opacity, and visibility from the Interactive Layout Editor.
 */
@Composable
fun GameControllerMainScreen(
    state: GameControllerUiState,
    onBack: () -> Unit,
    onOpenPairing: () -> Unit,
    onOpenEditor: () -> Unit,
    onOpenSettings: () -> Unit,
    onReconnectTap: () -> Unit,
    onCyclePlayerSlot: () -> Unit,
    onSelectPlatform: (TargetPlatformMode) -> Unit,
    onSetButtonPressed: (Int, Boolean, String) -> Unit,
    onSetLeftStick: (Float, Float) -> Unit,
    onSetRightStick: (Float, Float) -> Unit,
    onSetLeftTrigger: (Float) -> Unit,
    onSetRightTrigger: (Float) -> Unit,
    onTriggerMacro: (ControlPlacement) -> Unit,
    onToggleTurbo: () -> Unit,
    onToggleGyro: () -> Unit,
    onToggleMouse: () -> Unit,
    onCycleGameProfile: () -> Unit,
    onSelectGenrePreset: (String) -> Unit,
    onUtilityAction: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    fun tickHaptic() {
        GameHapticEngine.triggerClick(
            context = context,
            fallback = haptic,
            enabled = state.settings.hapticRumbleEnabled,
            intensity = state.settings.hapticIntensity
        )
    }

    fun rumblePulse() {
        GameHapticEngine.triggerDualMotorRumble(
            context = context,
            enabled = state.settings.hapticRumbleEnabled,
            intensity = state.settings.hapticIntensity,
            pulseMs = 28L
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GameCtrlPalette.BgDeepNavy)
            .background(GameCtrlPalette.BackgroundMeshBrush)
            .testTag("game_ctrl_main_screen")
    ) {
        GameControllerTopBar(
            state = state,
            onBack = onBack,
            onReconnectTap = onReconnectTap,
            onCyclePlayerSlot = onCyclePlayerSlot,
            onSelectPlatform = onSelectPlatform,
            onOpenPairing = onOpenPairing,
            onOpenEditor = onOpenEditor,
            onOpenSettings = onOpenSettings
        )

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            val canvasWidthPx = with(density) { maxWidth.toPx() }
            val canvasHeightPx = with(density) { maxHeight.toPx() }
            val edgePadPx = with(density) { 8.dp.toPx() }

            // Dynamic cross-device scaling across 16:9..21:9 phones, 4:3/16:10 tablets, and foldables
            val autoFitFactor = if (state.settings.autoFitAllScreens) {
                min(maxWidth.value / 800f, maxHeight.value / 380f).coerceIn(0.68f, 1.24f)
            } else 1.0f

            // On large tablets / unfolded foldables (> 880dp), keep left/right clusters within
            // natural outer thumb-reach zones instead of over-stretching horizontally.
            val ergonomicSpanPx = with(density) { 860.dp.toPx() }.coerceAtMost(canvasWidthPx)

            val placements = state.activePreset?.placements
                ?: GameControlId.entries.map { ControlPlacement(it) }

            val isRacingLayout = state.activePresetId == "racing" ||
                state.settings.gameInputProfile == GameInputProfile.BROWSER_RACING
            val isFightingLayout = state.activePresetId == "fighting" ||
                state.settings.gameInputProfile == GameInputProfile.BROWSER_FIGHTING

            // 1-Tap Genre Remote Console Switcher (Pad | Race | Fight | FPS)
            GenreConsoleSelectorStrip(
                activePresetId = state.activePresetId,
                activeProfile = state.settings.gameInputProfile,
                onSelectPreset = onSelectGenrePreset,
                onHapticTick = ::tickHaptic,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
            )

            placements.filter { it.visible }.forEach { placement ->
                var childSize by remember(placement.id) { mutableStateOf(IntSize.Zero) }
                val effectiveScale = (placement.scale * autoFitFactor).coerceIn(0.55f, 1.55f)
                val (centerX, centerY) = computeControlCenterOffset(
                    xFrac = placement.xFrac,
                    yFrac = placement.yFrac,
                    canvasWidthPx = canvasWidthPx,
                    canvasHeightPx = canvasHeightPx,
                    edgePadPx = edgePadPx,
                    ergonomicSpanPx = ergonomicSpanPx
                )

                Box(
                    modifier = Modifier
                        .offset {
                            val maxX = (canvasWidthPx - childSize.width - edgePadPx).roundToInt()
                                .coerceAtLeast(edgePadPx.roundToInt())
                            IntOffset(
                                x = (centerX - childSize.width / 2).coerceIn(edgePadPx.roundToInt().coerceAtMost(maxX), maxX),
                                y = (centerY - childSize.height / 2).coerceIn(0, (canvasHeightPx - childSize.height).roundToInt().coerceAtLeast(0))
                            )
                        }
                        .onSizeChanged { childSize = it }
                        .alpha(placement.opacity.coerceIn(0.20f, 1.0f))
                ) {
                    when (placement.id) {
                        GameControlId.LT -> if (isRacingLayout) {
                            RacingPedalPad(
                                isGas = false,
                                value = state.inputState.lt,
                                scale = effectiveScale,
                                onValueChanged = onSetLeftTrigger,
                                onHapticTick = ::tickHaptic,
                                onRumblePulse = ::rumblePulse
                            )
                        } else {
                            AnalogTriggerPad(
                                label = "LT",
                                subLabel = "",
                                value = state.inputState.lt,
                                scale = effectiveScale,
                                onValueChanged = onSetLeftTrigger,
                                onHapticTick = ::tickHaptic,
                                onRumblePulse = ::rumblePulse
                            )
                        }
                        GameControlId.LB -> BumperButtonPad(
                            label = "LB",
                            subLabel = "",
                            scale = effectiveScale,
                            onPressedChanged = { onSetButtonPressed(GamepadInputState.BTN_LB, it, "LB") },
                            onHapticTick = ::tickHaptic
                        )
                        GameControlId.LEFT_STICK -> AnalogThumbstickPad(
                            label = "LS / L3",
                            scale = effectiveScale,
                            accentHalo = GameCtrlPalette.AccentIndigo,
                            onAxisChanged = onSetLeftStick,
                            onClickStick = { onSetButtonPressed(GamepadInputState.BTN_L3, it, "L3") },
                            onHapticTick = ::tickHaptic,
                            onRumblePulse = ::rumblePulse
                        )
                        GameControlId.DPAD -> if (isRacingLayout) {
                            SteeringPaddlePairPad(
                                activeMask = state.inputState.buttonsMask,
                                scale = effectiveScale,
                                onDirectionMaskChanged = { steerBits ->
                                    val lrAll = GamepadInputState.BTN_DPAD_LEFT or GamepadInputState.BTN_DPAD_RIGHT
                                    val turnOff = lrAll and steerBits.inv()
                                    if (turnOff != 0) onSetButtonPressed(turnOff, false, "")
                                    if (steerBits != 0) {
                                        val lbl = when {
                                            (steerBits and GamepadInputState.BTN_DPAD_LEFT) != 0 &&
                                                (steerBits and GamepadInputState.BTN_DPAD_RIGHT) != 0 -> "Left+Right"
                                            (steerBits and GamepadInputState.BTN_DPAD_LEFT) != 0 -> "Left"
                                            else -> "Right"
                                        }
                                        onSetButtonPressed(steerBits, true, lbl)
                                    }
                                },
                                onHapticTick = ::tickHaptic
                            )
                        } else {
                            ChamferedDPadPad(
                                activeMask = state.inputState.buttonsMask,
                                scale = effectiveScale,
                                onDirectionMaskChanged = { dpadBits ->
                                    val dpadAll = GamepadInputState.BTN_DPAD_UP or
                                        GamepadInputState.BTN_DPAD_DOWN or
                                        GamepadInputState.BTN_DPAD_LEFT or
                                        GamepadInputState.BTN_DPAD_RIGHT
                                    val turnOff = dpadAll and dpadBits.inv()
                                    if (turnOff != 0) onSetButtonPressed(turnOff, false, "")
                                    if (dpadBits != 0) onSetButtonPressed(dpadBits, true, "D-Pad")
                                },
                                onHapticTick = ::tickHaptic
                            )
                        }
                        GameControlId.CENTER_HUB -> CenterFrostedHubCluster(
                            state = state,
                            scale = effectiveScale,
                            onPressSystem = onSetButtonPressed,
                            onToggleTurbo = onToggleTurbo,
                            onToggleGyro = onToggleGyro,
                            onToggleMouse = onToggleMouse,
                            onUtilityAction = onUtilityAction,
                            onHapticTick = ::tickHaptic,
                            onCycleGameProfile = onCycleGameProfile
                        )
                        GameControlId.RB -> BumperButtonPad(
                            label = "RB",
                            subLabel = "",
                            scale = effectiveScale,
                            onPressedChanged = { onSetButtonPressed(GamepadInputState.BTN_RB, it, "RB") },
                            onHapticTick = ::tickHaptic
                        )
                        GameControlId.RT -> if (isRacingLayout) {
                            RacingPedalPad(
                                isGas = true,
                                value = state.inputState.rt,
                                scale = effectiveScale,
                                onValueChanged = onSetRightTrigger,
                                onHapticTick = ::tickHaptic,
                                onRumblePulse = ::rumblePulse
                            )
                        } else {
                            AnalogTriggerPad(
                                label = "RT",
                                subLabel = "",
                                value = state.inputState.rt,
                                scale = effectiveScale,
                                onValueChanged = onSetRightTrigger,
                                onHapticTick = ::tickHaptic,
                                onRumblePulse = ::rumblePulse
                            )
                        }
                        GameControlId.ABXY_CLUSTER -> when {
                            isRacingLayout -> RacingActionClusterPad(
                                activeMask = state.inputState.buttonsMask,
                                scale = effectiveScale,
                                onActionMaskChanged = { bits ->
                                    val allRace = GamepadInputState.BTN_A or GamepadInputState.BTN_B or GamepadInputState.BTN_Y
                                    val turnOff = allRace and bits.inv()
                                    if (turnOff != 0) onSetButtonPressed(turnOff, false, "")
                                    if (bits != 0) {
                                        val lbl = when {
                                            (bits and GamepadInputState.BTN_A) != 0 -> "Drift"
                                            (bits and GamepadInputState.BTN_Y) != 0 -> "Nitro"
                                            else -> "Reset"
                                        }
                                        onSetButtonPressed(bits, true, lbl)
                                    }
                                },
                                onHapticTick = ::tickHaptic
                            )
                            isFightingLayout -> ArcadeFightClusterPad(
                                activeMask = state.inputState.buttonsMask,
                                scale = effectiveScale,
                                onFightMaskChanged = { bits ->
                                    val allFight = GamepadInputState.BTN_X or GamepadInputState.BTN_Y or
                                        GamepadInputState.BTN_RB or GamepadInputState.BTN_A or
                                        GamepadInputState.BTN_B or GamepadInputState.BTN_LB
                                    val turnOff = allFight and bits.inv()
                                    if (turnOff != 0) onSetButtonPressed(turnOff, false, "")
                                    if (bits != 0) {
                                        val lbl = buildString {
                                            if ((bits and GamepadInputState.BTN_X) != 0) append("LP ")
                                            if ((bits and GamepadInputState.BTN_Y) != 0) append("HP ")
                                            if ((bits and GamepadInputState.BTN_RB) != 0) append("SP ")
                                            if ((bits and GamepadInputState.BTN_A) != 0) append("LK ")
                                            if ((bits and GamepadInputState.BTN_B) != 0) append("HK ")
                                            if ((bits and GamepadInputState.BTN_LB) != 0) append("BLK")
                                        }.trim()
                                        onSetButtonPressed(bits, true, lbl)
                                    }
                                },
                                onHapticTick = ::tickHaptic
                            )
                            else -> CrystalAbxyClusterPad(
                                activeMask = state.inputState.buttonsMask,
                                scale = effectiveScale,
                                onAbxyMaskChanged = { faceBits ->
                                    val allFace = GamepadInputState.BTN_A or
                                        GamepadInputState.BTN_B or
                                        GamepadInputState.BTN_X or
                                        GamepadInputState.BTN_Y
                                    val turnOff = allFace and faceBits.inv()
                                    if (turnOff != 0) onSetButtonPressed(turnOff, false, "")
                                    if (faceBits != 0) {
                                        val badge = buildString {
                                            if ((faceBits and GamepadInputState.BTN_A) != 0) append("A")
                                            if ((faceBits and GamepadInputState.BTN_B) != 0) append("B")
                                            if ((faceBits and GamepadInputState.BTN_X) != 0) append("X")
                                            if ((faceBits and GamepadInputState.BTN_Y) != 0) append("Y")
                                        }
                                        onSetButtonPressed(faceBits, true, badge)
                                    }
                                },
                                onHapticTick = ::tickHaptic
                            )
                        }
                        GameControlId.RIGHT_STICK -> AnalogThumbstickPad(
                            label = "RS / R3",
                            scale = effectiveScale,
                            accentHalo = GameCtrlPalette.AccentCyan,
                            onAxisChanged = onSetRightStick,
                            onClickStick = { onSetButtonPressed(GamepadInputState.BTN_R3, it, "R3") },
                            onHapticTick = ::tickHaptic,
                            onRumblePulse = ::rumblePulse
                        )
                        GameControlId.MACRO_M1,
                        GameControlId.MACRO_M2,
                        GameControlId.EXTRA_TRIGGER_L,
                        GameControlId.EXTRA_TRIGGER_R -> ProgrammableMacroPad(
                            placement = placement,
                            scale = effectiveScale,
                            onTrigger = {
                                tickHaptic()
                                onTriggerMacro(placement)
                            }
                        )
                    }
                }
            }

            // Subtle live feedback pill at bottom center when action triggers or Mouse/KeyMap active
            val hudStatus = state.telemetry.lastActionBadge
            androidx.compose.animation.AnimatedVisibility(
                visible = hudStatus.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = GameCtrlPalette.CardSlateGlass.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, GameCtrlPalette.CardHairlineBorder)
                ) {
                    Text(
                        text = hudStatus,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = GameCtrlPalette.AccentGlow,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}
