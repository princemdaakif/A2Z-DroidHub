package com.example.feature.tools.game_controller_suite

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ConnectionProtocol(val label: String) {
    WIFI_UDP("Wi-Fi UDP"),
    BLUETOOTH("Bluetooth"),
    WIRELESS_ADB("Wireless ADB")
}

enum class TargetPlatformMode(val label: String, val fullName: String) {
    PC("PC", "PC (Steam / Installed)"),
    SMART_TV("TV", "Android TV / Google TV"),
    TABLET("Tab", "Tablet / Mobile"),
    BROWSER("Web", "Browser / Cloud Game")
}

enum class GameInputProfile(
    val shortLabel: String,
    val title: String,
    val description: String
) {
    GAMEPAD_STANDARD(
        shortLabel = "Gamepad",
        title = "Standard Gamepad",
        description = "Native Xbox/HID controller for Steam, installed PC, & console games"
    ),
    BROWSER_WASD_MOUSE(
        shortLabel = "Web",
        title = "Browser (WASD + Arrows)",
        description = "Universal CrazyGames & Poki mode (LS/D-Pad=WASD+Arrows, toggle Mouse in hub for FPS)"
    ),
    BROWSER_1V1_SPLIT(
        shortLabel = "1v1 Split",
        title = "1v1 Split Keyboard",
        description = "P1 WASD + P2 Arrows shared keyboard for 2-player browser & local games"
    ),
    TV_TABLET_NAV(
        shortLabel = "TV / Tab",
        title = "Smart TV & Tablet",
        description = "D-Pad & Left Stick navigation with Back, Home & Gamepad hybrid controls"
    ),
    FPS_GYRO_AIM(
        shortLabel = "FPS",
        title = "FPS & Shooter",
        description = "Dual-stick + Gyro aiming with hair-trigger ADS & Fire"
    ),
    BROWSER_RACING(
        shortLabel = "Racing",
        title = "Racing Console",
        description = "Left/Right steer paddles + Gas/Brake pedals (WASD+Arrows + Triggers)"
    ),
    BROWSER_FIGHTING(
        shortLabel = "Fight",
        title = "Fighting Console",
        description = "8-way arcade D-Pad + 6-button fight deck (J/K/L/U/I/O + Gamepad)"
    )
}

enum class SensitivityCurve(val label: String) {
    LINEAR("Linear"),
    DYNAMIC("Dynamic"),
    EXPONENTIAL("Exponential")
}

enum class ControllerScreenRoute {
    MAIN_CONTROLLER,
    PAIRING,
    SETTINGS,
    LAYOUT_EDITOR
}

enum class GameControlId(
    val defaultLabel: String,
    val defaultXFrac: Float,
    val defaultYFrac: Float,
    val isOptionalExtra: Boolean = false
) {
    LT("LT", 0.085f, 0.21f),
    LB("LB", 0.195f, 0.21f),
    LEFT_STICK("LS / L3", 0.145f, 0.48f),
    DPAD("D-Pad", 0.145f, 0.78f),
    CENTER_HUB("Center Hub", 0.50f, 0.55f),
    RB("RB", 0.805f, 0.21f),
    RT("RT", 0.915f, 0.21f),
    ABXY_CLUSTER("ABXY", 0.855f, 0.47f),
    RIGHT_STICK("RS / R3", 0.855f, 0.78f),
    MACRO_M1("M1", 0.305f, 0.24f, isOptionalExtra = true),
    MACRO_M2("M2", 0.695f, 0.24f, isOptionalExtra = true),
    EXTRA_TRIGGER_L("LT2", 0.305f, 0.82f, isOptionalExtra = true),
    EXTRA_TRIGGER_R("RT2", 0.695f, 0.82f, isOptionalExtra = true)
}

data class ControlPlacement(
    val id: GameControlId,
    val xFrac: Float = id.defaultXFrac,
    val yFrac: Float = id.defaultYFrac,
    val scale: Float = 1.0f,
    val opacity: Float = 1.0f,
    val visible: Boolean = !id.isOptionalExtra,
    val macroLabel: String = id.defaultLabel,
    val macroCommand: String = if (id == GameControlId.MACRO_M1) "Win+G" else if (id == GameControlId.MACRO_M2) "Alt+Tab" else ""
)

data class ControllerLayoutPreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean,
    val placements: List<ControlPlacement>
)

data class ConnectedPlayerInfo(
    val slot: Int,
    val displayName: String,
    val isSelf: Boolean,
    val isHost: Boolean,
    val pingMs: Int,
    val signalBars: Int,
    val protocolLabel: String
)

data class DiscoveredHost(
    val id: String,
    val name: String,
    val address: String,
    val port: Int,
    val wsPort: Int,
    val protocol: ConnectionProtocol,
    val platform: TargetPlatformMode = TargetPlatformMode.PC,
    val pingMs: Int = 4,
    val isPaired: Boolean = false,
    val requiresPairingCode: Boolean = false,
    val isAccessory: Boolean = false
)

data class SplitPlayerBindings(
    val up: String,
    val down: String,
    val left: String,
    val right: String,
    val aKey: String,
    val bKey: String,
    val xKey: String,
    val yKey: String,
    val rtKey: String
)

data class Split1v1BindingsConfig(
    val p1: SplitPlayerBindings = SplitPlayerBindings(
        up = "W",
        down = "S",
        left = "A",
        right = "D",
        aKey = "Space",
        bKey = "F",
        xKey = "G",
        yKey = "E",
        rtKey = "Left Shift"
    ),
    val p2: SplitPlayerBindings = SplitPlayerBindings(
        up = "Up Arrow",
        down = "Down Arrow",
        left = "Left Arrow",
        right = "Right Arrow",
        aKey = "Enter",
        bKey = "Right Shift",
        xKey = "Right Ctrl",
        yKey = "M",
        rtKey = "/"
    )
)

data class KeyMapConfig(
    val lsMapping: String = "WASD",
    val rsMapping: String = "Mouse Look",
    val aKey: String = "Space",
    val bKey: String = "Q",
    val xKey: String = "E",
    val yKey: String = "Shift",
    val ltKey: String = "Right Click",
    val rtKey: String = "Left Click",
    val lbKey: String = "R",
    val rbKey: String = "F"
)

data class ControllerSettings(
    val stickDeadzone: Float = 0.08f,
    val sensitivityCurve: SensitivityCurve = SensitivityCurve.DYNAMIC,
    val invertXYAxis: Boolean = false,
    val triggerThreshold: Float = 0.10f,
    val hapticRumbleEnabled: Boolean = true,
    val hapticIntensity: Float = 0.80f,
    val gyroAimingEnabled: Boolean = false,
    val gyroSensitivity: Float = 1.2f,
    val turboRateHz: Int = 15,
    val autoFitAllScreens: Boolean = true,
    val unsupportedGameKeyMap: Boolean = false,
    val local1v1InputSplit: Boolean = false,
    val gameInputProfile: GameInputProfile = GameInputProfile.GAMEPAD_STANDARD,
    val onlineRelayUrl: String = "",
    val autoReconnectOnLaunch: Boolean = true,
    val showExtraHubTools: Boolean = false
)

data class ControllerLiveTelemetry(
    val batteryPercent: Int = 85,
    val clockText: String = "08:25",
    val lastActionBadge: String = ""
)

data class GamepadInputState(
    val buttonsMask: Int = 0,
    val leftX: Float = 0f,
    val leftY: Float = 0f,
    val rightX: Float = 0f,
    val rightY: Float = 0f,
    val lt: Float = 0f,
    val rt: Float = 0f,
    val playerSlot: Int = 1,
    val seq: Int = 0
) {
    /**
     * Compact 16-byte bit-packed controller frame for unbuffered UDP & WebSocket streaming:
     * [0..1]   Magic 0xA2 0x47
     * [2]      Version/Flags (high nibble: flags, low nibble: player slot 1..4)
     * [3]      Sequence byte (0..255)
     * [4..5]   buttonsMask uint16 LE
     * [6..7]   leftX int16 LE (-32767..32767)
     * [8..9]   leftY int16 LE (-32767..32767)
     * [10..11] rightX int16 LE (-32767..32767)
     * [12..13] rightY int16 LE (-32767..32767)
     * [14]     lt uint8 (0..255)
     * [15]     rt uint8 (0..255)
     */
    fun toBinaryPacket16Bytes(
        splitKeyboardMode: Boolean = false,
        mouseToggleMode: Boolean = false,
        keyMapMode: Boolean = false,
        isTvTarget: Boolean = false
    ): ByteArray {
        val out = ByteArray(16)
        out[0] = 0xA2.toByte()
        out[1] = 0x47.toByte()
        var flags = 0
        if (splitKeyboardMode) flags = flags or 0x10
        if (mouseToggleMode) flags = flags or 0x20
        if (keyMapMode) flags = flags or 0x40
        if (isTvTarget) flags = flags or 0x80
        out[2] = (flags or (playerSlot.coerceIn(1, 4) and 0x0F)).toByte()
        out[3] = (seq and 0xFF).toByte()

        val mask = buttonsMask and 0xFFFF
        out[4] = (mask and 0xFF).toByte()
        out[5] = ((mask ushr 8) and 0xFF).toByte()

        writeInt16Le(out, 6, floatToInt16(leftX))
        writeInt16Le(out, 8, floatToInt16(leftY))
        writeInt16Le(out, 10, floatToInt16(rightX))
        writeInt16Le(out, 12, floatToInt16(rightY))

        out[14] = (lt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
        out[15] = (rt.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(0, 255).toByte()
        return out
    }

    companion object {
        const val BTN_A = 1 shl 0
        const val BTN_B = 1 shl 1
        const val BTN_X = 1 shl 2
        const val BTN_Y = 1 shl 3
        const val BTN_LB = 1 shl 4
        const val BTN_RB = 1 shl 5
        const val BTN_VIEW = 1 shl 6
        const val BTN_GUIDE = 1 shl 7
        const val BTN_MENU = 1 shl 8
        const val BTN_L3 = 1 shl 9
        const val BTN_R3 = 1 shl 10
        const val BTN_DPAD_UP = 1 shl 11
        const val BTN_DPAD_DOWN = 1 shl 12
        const val BTN_DPAD_LEFT = 1 shl 13
        const val BTN_DPAD_RIGHT = 1 shl 14
        const val BTN_M1 = 1 shl 15

        private fun floatToInt16(v: Float): Int =
            (v.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32767, 32767)

        private fun writeInt16Le(buf: ByteArray, offset: Int, value: Int) {
            buf[offset] = (value and 0xFF).toByte()
            buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        }

        fun applyStickCalibration(
            rawX: Float,
            rawY: Float,
            deadzone: Float,
            curve: SensitivityCurve,
            invertXY: Boolean
        ): Pair<Float, Float> {
            val dz = deadzone.coerceIn(0f, 0.40f)
            val mag = hypot(rawX, rawY)
            if (mag <= dz || mag < 1e-4f) return 0f to 0f

            val clampedMag = mag.coerceAtMost(1f)
            val normalizedMag = ((clampedMag - dz) / (1f - dz).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
            val curvedMag = when (curve) {
                SensitivityCurve.LINEAR -> normalizedMag
                SensitivityCurve.DYNAMIC -> {
                    // S-curve responsiveness: precise fine aim near center, snappy full deflection
                    val t = normalizedMag
                    (t * t * (3f - 2f * t) * 0.45f) + (t * 0.55f)
                }
                SensitivityCurve.EXPONENTIAL -> normalizedMag.pow(1.85f)
            }.coerceIn(0f, 1f)

            val angle = atan2(rawY, rawX)
            var outX = cos(angle) * curvedMag
            var outY = sin(angle) * curvedMag
            if (invertXY) {
                outX = -outX
                outY = -outY
            }
            return outX.coerceIn(-1f, 1f) to outY.coerceIn(-1f, 1f)
        }

        fun applyTriggerThreshold(rawValue: Float, threshold: Float): Float {
            val clamped = rawValue.coerceIn(0f, 1f)
            val t = threshold.coerceIn(0.05f, 1.0f)
            if (clamped < t * 0.25f) return 0f
            return if (clamped >= t) {
                // Hair trigger boosts quickly once activation point is crossed
                val frac = ((clamped - t) / (1f - t).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                (0.75f + 0.25f * frac).coerceIn(0f, 1f)
            } else {
                (clamped / t * 0.75f).coerceIn(0f, 1f)
            }
        }
    }
}

data class GameControllerUiState(
    val currentScreen: ControllerScreenRoute = ControllerScreenRoute.MAIN_CONTROLLER,
    val protocol: ConnectionProtocol = ConnectionProtocol.WIFI_UDP,
    val targetPlatform: TargetPlatformMode = TargetPlatformMode.PC,
    val isConnecting: Boolean = false,
    val isConnected: Boolean = false,
    val isFallbackWebSocket: Boolean = false,
    val isOnlineRelayConnected: Boolean = false,
    val connectedHostName: String = "No Host • Standalone Ready",
    val connectedHostAddress: String = "",
    val lastPairedHost: DiscoveredHost? = null,
    val latencyMs: Int = 3,
    val statusBannerText: String = "Wi-Fi UDP • Ready",
    val activePlayerSlot: Int = 1,
    val roomPin: String = "4829",
    val isHostingRoom: Boolean = true,
    val roomInvitePayload: String = "",
    val connectedPlayers: List<ConnectedPlayerInfo> = emptyList(),
    val discoveredHosts: List<DiscoveredHost> = emptyList(),
    val isScanning: Boolean = false,
    val manualHostInput: String = "",
    val manualPortInput: String = "42100",
    val adbPairingCodeInput: String = "",
    val adbPairingPortInput: String = "",
    val showAdbPairingFields: Boolean = false,
    val bluetoothSupported: Boolean = true,
    val bluetoothRegistered: Boolean = false,
    val bluetoothDiscoverable: Boolean = false,
    val bluetoothCompatModeActive: Boolean = false,
    val bluetoothNeedsRepairPrompt: Boolean = false,
    val turboEnabled: Boolean = false,
    val mouseToggleEnabled: Boolean = false,
    val micMuted: Boolean = false,
    val recordingActive: Boolean = false,
    val settings: ControllerSettings = ControllerSettings(),
    val splitBindings: Split1v1BindingsConfig = Split1v1BindingsConfig(),
    val keyMapConfig: KeyMapConfig = KeyMapConfig(),
    val presets: List<ControllerLayoutPreset> = emptyList(),
    val activePresetId: String = "xbox_default",
    val selectedEditorControlId: GameControlId? = GameControlId.LEFT_STICK,
    val inputState: GamepadInputState = GamepadInputState(),
    val telemetry: ControllerLiveTelemetry = ControllerLiveTelemetry(),
    val infoMessage: String? = null,
    val errorMessage: String? = null
) {
    val activePreset: ControllerLayoutPreset?
        get() = presets.firstOrNull { it.id == activePresetId } ?: presets.firstOrNull()

    val playerCountLabel: String
        get() = if (connectedPlayers.size <= 1) "Solo • 1P" else "${connectedPlayers.size}P Live"
}

object DefaultLayoutPresets {
    fun builtInPresets(): List<ControllerLayoutPreset> {
        val xbox = ControllerLayoutPreset(
            id = "xbox_default",
            name = "Xbox Default",
            isBuiltIn = true,
            placements = GameControlId.entries.map { ControlPlacement(it) }
        )

        val fpsPro = ControllerLayoutPreset(
            id = "fps_pro",
            name = "FPS Pro",
            isBuiltIn = true,
            placements = GameControlId.entries.map { id ->
                when (id) {
                    GameControlId.LEFT_STICK -> ControlPlacement(id, xFrac = 0.14f, yFrac = 0.56f, scale = 1.12f)
                    GameControlId.RIGHT_STICK -> ControlPlacement(id, xFrac = 0.84f, yFrac = 0.66f, scale = 1.18f)
                    GameControlId.ABXY_CLUSTER -> ControlPlacement(id, xFrac = 0.86f, yFrac = 0.36f, scale = 0.92f)
                    GameControlId.MACRO_M1 -> ControlPlacement(id, visible = true, macroLabel = "Slide", macroCommand = "C")
                    GameControlId.MACRO_M2 -> ControlPlacement(id, visible = true, macroLabel = "Reload", macroCommand = "R")
                    else -> ControlPlacement(id)
                }
            }
        )

        val crazyGames1v1 = ControllerLayoutPreset(
            id = "crazygames_1v1",
            name = "CrazyGames 1v1",
            isBuiltIn = true,
            placements = GameControlId.entries.map { id ->
                when (id) {
                    GameControlId.RIGHT_STICK,
                    GameControlId.LT,
                    GameControlId.LB,
                    GameControlId.RB -> ControlPlacement(id, visible = false)
                    GameControlId.LEFT_STICK -> ControlPlacement(id, xFrac = 0.16f, yFrac = 0.44f, scale = 1.15f)
                    GameControlId.DPAD -> ControlPlacement(id, xFrac = 0.16f, yFrac = 0.77f, scale = 1.08f)
                    GameControlId.ABXY_CLUSTER -> ControlPlacement(id, xFrac = 0.84f, yFrac = 0.56f, scale = 1.18f)
                    GameControlId.RT -> ControlPlacement(id, xFrac = 0.87f, yFrac = 0.24f, scale = 1.10f)
                    else -> ControlPlacement(id)
                }
            }
        )

        val racing = ControllerLayoutPreset(
            id = "racing",
            name = "Racing",
            isBuiltIn = true,
            placements = GameControlId.entries.map { id ->
                when (id) {
                    GameControlId.RIGHT_STICK,
                    GameControlId.LB,
                    GameControlId.RB,
                    GameControlId.LEFT_STICK -> ControlPlacement(id, visible = false)
                    GameControlId.LT -> ControlPlacement(id, xFrac = 0.72f, yFrac = 0.68f, scale = 1.15f)
                    GameControlId.RT -> ControlPlacement(id, xFrac = 0.89f, yFrac = 0.64f, scale = 1.25f)
                    GameControlId.DPAD -> ControlPlacement(id, xFrac = 0.19f, yFrac = 0.65f, scale = 1.22f)
                    GameControlId.CENTER_HUB -> ControlPlacement(id, xFrac = 0.50f, yFrac = 0.54f, scale = 0.92f)
                    GameControlId.ABXY_CLUSTER -> ControlPlacement(id, xFrac = 0.83f, yFrac = 0.28f, scale = 0.94f)
                    else -> ControlPlacement(id)
                }
            }
        )

        val fighting = ControllerLayoutPreset(
            id = "fighting",
            name = "Fighting",
            isBuiltIn = true,
            placements = GameControlId.entries.map { id ->
                when (id) {
                    GameControlId.LEFT_STICK,
                    GameControlId.RIGHT_STICK,
                    GameControlId.LT,
                    GameControlId.RT,
                    GameControlId.LB,
                    GameControlId.RB -> ControlPlacement(id, visible = false)
                    GameControlId.DPAD -> ControlPlacement(id, xFrac = 0.17f, yFrac = 0.62f, scale = 1.32f)
                    GameControlId.CENTER_HUB -> ControlPlacement(id, xFrac = 0.50f, yFrac = 0.54f, scale = 0.90f)
                    GameControlId.ABXY_CLUSTER -> ControlPlacement(id, xFrac = 0.80f, yFrac = 0.60f, scale = 1.16f)
                    else -> ControlPlacement(id)
                }
            }
        )

        val smartTv = ControllerLayoutPreset(
            id = "smart_tv",
            name = "Smart TV",
            isBuiltIn = true,
            placements = GameControlId.entries.map { id ->
                when (id) {
                    GameControlId.LT, GameControlId.RT -> ControlPlacement(id, visible = false)
                    GameControlId.DPAD -> ControlPlacement(id, xFrac = 0.18f, yFrac = 0.56f, scale = 1.25f)
                    GameControlId.LEFT_STICK -> ControlPlacement(id, xFrac = 0.16f, yFrac = 0.24f, scale = 0.85f)
                    GameControlId.ABXY_CLUSTER -> ControlPlacement(id, xFrac = 0.84f, yFrac = 0.56f, scale = 1.18f)
                    else -> ControlPlacement(id)
                }
            }
        )

        val custom1 = ControllerLayoutPreset(
            id = "custom_1",
            name = "Custom 1",
            isBuiltIn = false,
            placements = GameControlId.entries.map { ControlPlacement(it) }
        )

        return listOf(xbox, racing, fighting, fpsPro, crazyGames1v1, smartTv, custom1)
    }
}

internal fun computeControlCenterOffset(
    xFrac: Float,
    yFrac: Float,
    canvasWidthPx: Float,
    canvasHeightPx: Float,
    edgePadPx: Float,
    ergonomicSpanPx: Float
): Pair<Int, Int> {
    val cx = when {
        canvasWidthPx > ergonomicSpanPx && xFrac < 0.36f -> {
            (edgePadPx + xFrac * (ergonomicSpanPx - edgePadPx * 2f)).roundToInt()
        }
        canvasWidthPx > ergonomicSpanPx && xFrac > 0.64f -> {
            (canvasWidthPx - edgePadPx - (1f - xFrac) * (ergonomicSpanPx - edgePadPx * 2f)).roundToInt()
        }
        else -> (xFrac * canvasWidthPx).roundToInt()
    }
    val cy = (yFrac * canvasHeightPx).roundToInt()
    return cx to cy
}

