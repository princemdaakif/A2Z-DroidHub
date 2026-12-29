package com.example.feature.tvremote

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Input
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.PoppinsFontFamily

@Composable
fun RemoteMainTab(
    state: TvRemoteUiState,
    onCommand: (TvCommand) -> Unit,
    onOpenKeypad: (Boolean) -> Unit,
    onOpenTouchpad: (Boolean) -> Unit,
    onOpenKeyboard: (Boolean) -> Unit,
    onTextChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onVoiceClick: () -> Unit,
    onPointerDelta: (Float, Float) -> Unit,
    onPointerClick: () -> Unit,
    onLaunchApp: (TvQuickApp) -> Unit,
    onLaunchInstalledApp: (TvAppShortcut) -> Unit = {},
    onRemovePinnedShortcut: (TvAppShortcut) -> Unit = {},
    onOpenAddShortcut: () -> Unit = {},
    onOpenScreenMirror: () -> Unit = {},
    onToggleDeepLink: (Boolean) -> Unit,
    onSelectDeepLinkApp: (TvQuickApp) -> Unit,
    onDeepLinkInputChange: (String) -> Unit,
    onLaunchDeepLink: () -> Unit,
    onGoScan: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (state.activeProfile == null) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = TvPalette.SurfaceElevated,
                border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tv_empty_banner")
                    .clickable(onClick = onGoScan)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "No TV paired yet",
                            color = TvPalette.TextPrimary,
                            fontFamily = PoppinsFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "Tap here to connect your TV over Wi-Fi.",
                            color = TvPalette.TextSecondary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "Connect",
                        color = TvPalette.ElectricBlue,
                        fontFamily = PoppinsFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Pro Hardware-Style Unibody Remote Chassis
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, TvPalette.Border.copy(alpha = 0.9f)),
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF171D33),
                            Color(0xFF111526),
                            Color(0xFF0E1220)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Top Hardware Deck: Power | Mirror | Source | Mute
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.POWER) },
                        icon = Icons.Rounded.PowerSettingsNew,
                        label = "Power",
                        contentDesc = "Power TV on or off",
                        testTag = "tv_btn_power",
                        shape = CircleShape,
                        containerColor = TvPalette.PowerRed.copy(alpha = 0.16f),
                        contentColor = TvPalette.PowerRed,
                        borderColor = TvPalette.PowerRed.copy(alpha = 0.55f),
                        iconSize = 22.dp,
                        strongHaptic = true,
                        modifier = Modifier.size(64.dp)
                    )
                    TactileRemoteKey(
                        onClick = onOpenScreenMirror,
                        icon = Icons.Rounded.ScreenShare,
                        label = if (state.isScreenMirrorActive) "Live" else "Mirror",
                        contentDesc = "Mobile screen mirroring to TV",
                        testTag = "tv_btn_mirror",
                        shape = RoundedCornerShape(20.dp),
                        containerColor = if (state.isScreenMirrorActive) {
                            TvPalette.Connected.copy(alpha = 0.22f)
                        } else {
                            TvPalette.ElectricBlue.copy(alpha = 0.12f)
                        },
                        contentColor = if (state.isScreenMirrorActive) TvPalette.Connected else TvPalette.ElectricBlue,
                        borderColor = if (state.isScreenMirrorActive) {
                            TvPalette.Connected.copy(alpha = 0.6f)
                        } else {
                            TvPalette.ElectricBlue.copy(alpha = 0.4f)
                        },
                        iconSize = 20.dp,
                        modifier = Modifier
                            .width(74.dp)
                            .height(60.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.SOURCE) },
                        icon = Icons.Rounded.Input,
                        label = "Input",
                        contentDesc = "Change TV input source",
                        testTag = "tv_btn_source",
                        shape = RoundedCornerShape(20.dp),
                        contentColor = TvPalette.TextPrimary,
                        iconSize = 20.dp,
                        modifier = Modifier
                            .width(74.dp)
                            .height(60.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.MUTE) },
                        icon = Icons.AutoMirrored.Rounded.VolumeMute,
                        label = "Mute",
                        contentDesc = "Mute or unmute volume",
                        testTag = "tv_btn_mute",
                        shape = CircleShape,
                        iconSize = 22.dp,
                        modifier = Modifier.size(64.dp)
                    )
                }

                // Sculpted Precision D-Pad Ring
                CircularDpad(
                    onCommand = onCommand,
                    modifier = Modifier
                        .fillMaxWidth(0.74f)
                        .aspectRatio(1f)
                )

                // Ergonomic Navigation Trio: Back | Home | Menu
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.BACK) },
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = "Back",
                        contentDesc = "Back button",
                        testTag = "tv_btn_back",
                        shape = RoundedCornerShape(20.dp),
                        iconSize = 20.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.HOME) },
                        icon = Icons.Rounded.Home,
                        label = "Home",
                        contentDesc = "Home button",
                        testTag = "tv_btn_home",
                        shape = RoundedCornerShape(20.dp),
                        containerColor = TvPalette.RoyalBlue.copy(alpha = 0.24f),
                        contentColor = TvPalette.ElectricBlue,
                        borderColor = TvPalette.ElectricBlue.copy(alpha = 0.55f),
                        iconSize = 22.dp,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(54.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.MENU) },
                        icon = Icons.Rounded.Menu,
                        label = "Menu",
                        contentDesc = "Menu button",
                        testTag = "tv_btn_menu",
                        shape = RoundedCornerShape(20.dp),
                        iconSize = 20.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                    )
                }

                // Dual Vertical Rockers (VOL & CH) + Precision Mode Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RockerPillar(
                        topLabel = "VOL",
                        onUp = { onCommand(TvCommand.VOLUME_UP) },
                        onDown = { onCommand(TvCommand.VOLUME_DOWN) },
                        upTag = "tv_btn_vol_up",
                        downTag = "tv_btn_vol_down",
                        accent = TvPalette.ElectricBlue,
                        modifier = Modifier.weight(1f)
                    )

                    Column(
                        modifier = Modifier.weight(1.05f),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        TactileRemoteKey(
                            onClick = { onOpenKeypad(!state.showKeypadSheet) },
                            icon = Icons.Rounded.Dialpad,
                            label = "123",
                            contentDesc = "Toggle number keypad",
                            testTag = "tv_btn_toggle_keypad",
                            shape = RoundedCornerShape(16.dp),
                            containerColor = if (state.showKeypadSheet) TvPalette.RoyalBlue.copy(alpha = 0.35f) else TvPalette.KeySurface,
                            iconSize = 19.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        )
                        TactileRemoteKey(
                            onClick = { onOpenTouchpad(!state.showTouchpadSheet) },
                            icon = Icons.Rounded.TouchApp,
                            label = "Pad",
                            contentDesc = "Toggle touchpad mode",
                            testTag = "tv_btn_toggle_touchpad",
                            shape = RoundedCornerShape(16.dp),
                            containerColor = if (state.showTouchpadSheet) TvPalette.Violet.copy(alpha = 0.35f) else TvPalette.KeySurface,
                            contentColor = if (state.capabilities.touchpad) TvPalette.VioletSoft else TvPalette.TextSecondary,
                            iconSize = 19.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        )
                        TactileRemoteKey(
                            onClick = { onOpenKeyboard(!state.showKeyboardSheet) },
                            icon = Icons.Rounded.Keyboard,
                            label = "Type",
                            contentDesc = "Toggle keyboard text input",
                            testTag = "tv_btn_toggle_keyboard",
                            shape = RoundedCornerShape(16.dp),
                            containerColor = if (state.showKeyboardSheet) TvPalette.RoyalBlue.copy(alpha = 0.35f) else TvPalette.KeySurface,
                            contentColor = if (state.capabilities.textInput) TvPalette.ElectricBlue else TvPalette.TextSecondary,
                            iconSize = 19.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        )
                    }

                    RockerPillar(
                        topLabel = "CH",
                        onUp = { onCommand(TvCommand.CHANNEL_UP) },
                        onDown = { onCommand(TvCommand.CHANNEL_DOWN) },
                        upTag = "tv_btn_ch_up",
                        downTag = "tv_btn_ch_down",
                        accent = TvPalette.VioletSoft,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Media Transport Bar + Voice Search
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.REWIND) },
                        icon = Icons.Rounded.FastRewind,
                        contentDesc = "Rewind",
                        testTag = "tv_btn_rewind",
                        shape = RoundedCornerShape(16.dp),
                        iconSize = 21.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.PLAY_PAUSE) },
                        icon = Icons.Rounded.PlayArrow,
                        label = "Play/Pause",
                        contentDesc = "Play or pause media",
                        testTag = "tv_btn_play_pause",
                        shape = RoundedCornerShape(16.dp),
                        containerColor = TvPalette.SurfaceElevated,
                        borderColor = TvPalette.ElectricBlue.copy(alpha = 0.45f),
                        iconSize = 21.dp,
                        modifier = Modifier
                            .weight(1.5f)
                            .height(50.dp)
                    )
                    TactileRemoteKey(
                        onClick = { onCommand(TvCommand.FAST_FORWARD) },
                        icon = Icons.Rounded.FastForward,
                        contentDesc = "Fast forward",
                        testTag = "tv_btn_ffwd",
                        shape = RoundedCornerShape(16.dp),
                        iconSize = 21.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    )
                    TactileRemoteKey(
                        onClick = onVoiceClick,
                        icon = Icons.Rounded.Mic,
                        contentDesc = "Voice search and control",
                        testTag = "tv_btn_voice",
                        shape = RoundedCornerShape(16.dp),
                        containerColor = TvPalette.Violet.copy(alpha = 0.24f),
                        contentColor = TvPalette.VioletSoft,
                        borderColor = TvPalette.Violet.copy(alpha = 0.5f),
                        iconSize = 21.dp,
                        modifier = Modifier
                            .weight(0.95f)
                            .height(50.dp)
                    )
                }
            }
        }

        // Expandable Number Keypad / Touchpad / Keyboard right beneath the chassis
        if (state.showKeypadSheet) {
            NumberKeypadCard(
                onCommand = onCommand,
                onClose = { onOpenKeypad(false) }
            )
        }

        if (state.showTouchpadSheet) {
            TouchpadCard(
                supported = state.capabilities.touchpad,
                onMove = onPointerDelta,
                onClick = onPointerClick,
                onClose = { onOpenTouchpad(false) }
            )
        }

        if (state.showKeyboardSheet) {
            KeyboardInputCard(
                supported = state.capabilities.textInput,
                value = state.textInputBuffer,
                onValueChange = onTextChanged,
                onSend = onSendText,
                onClose = { onOpenKeyboard(false) }
            )
        }

        // Customizable TV App Shortcuts Strip (Pinned TV-Installed Apps + Quick Defaults + "+ Add Shortcut")
        TvAppShortcutsBar(
            supported = state.activeProfile?.protocol?.supportsAppLaunch == true,
            isAdbConnected = state.isAdbConnected,
            pinnedShortcuts = state.pinnedTvShortcuts,
            showDeepLink = state.showDeepLinkPanel,
            onLaunchQuickApp = onLaunchApp,
            onLaunchInstalledApp = onLaunchInstalledApp,
            onRemovePinned = onRemovePinnedShortcut,
            onOpenAddShortcut = onOpenAddShortcut,
            onToggleDeepLink = { onToggleDeepLink(!state.showDeepLinkPanel) }
        )

        if (state.showDeepLinkPanel && state.activeProfile?.protocol?.supportsAppLaunch == true) {
            DeepLinkLaunchCard(
                selectedApp = state.deepLinkApp,
                input = state.deepLinkInput,
                onSelectApp = onSelectDeepLinkApp,
                onInputChange = onDeepLinkInputChange,
                onLaunch = onLaunchDeepLink,
                onClose = { onToggleDeepLink(false) }
            )
        }

        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun TvAppShortcutsBar(
    supported: Boolean,
    isAdbConnected: Boolean,
    pinnedShortcuts: List<TvAppShortcut>,
    showDeepLink: Boolean,
    onLaunchQuickApp: (TvQuickApp) -> Unit,
    onLaunchInstalledApp: (TvAppShortcut) -> Unit,
    onRemovePinned: (TvAppShortcut) -> Unit,
    onOpenAddShortcut: () -> Unit,
    onToggleDeepLink: () -> Unit
) {
    var editPinned by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TV App Shortcuts",
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pinnedShortcuts.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { editPinned = !editPinned }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit shortcuts",
                            tint = if (editPinned) TvPalette.Warning else TvPalette.TextMuted,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (editPinned) "Done" else "Edit",
                            color = if (editPinned) TvPalette.Warning else TvPalette.TextMuted,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                if (supported) {
                    Text(
                        text = if (showDeepLink) "Hide Link" else "Deep Link ▾",
                        color = TvPalette.ElectricBlue,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .testTag("tv_toggle_deep_link")
                            .clickable(onClick = onToggleDeepLink)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // "+ Add Shortcut" button for apps already available on the TV
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = TvPalette.RoyalBlue.copy(alpha = 0.2f),
                border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.55f)),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("tv_add_shortcut_chip")
                    .clickable(onClick = onOpenAddShortcut)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add TV app shortcut",
                        tint = TvPalette.ElectricBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (isAdbConnected) "Add App" else "TV Apps",
                        color = TvPalette.ElectricBlue,
                        fontFamily = PoppinsFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // User-pinned apps already installed on the TV
            pinnedShortcuts.forEach { sc ->
                val accent = Color(sc.accentHex)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = TvPalette.SurfaceElevated,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("tv_pinned_${sc.packageName}")
                        .clickable {
                            if (editPinned) onRemovePinned(sc) else onLaunchInstalledApp(sc)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = sc.label.take(1).uppercase(),
                                color = accent,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = sc.label,
                            color = TvPalette.TextPrimary,
                            fontFamily = PoppinsFontFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (editPinned) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove ${sc.label}",
                                tint = TvPalette.PowerRed,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }

            // Built-in quick apps (skip any duplicate label already pinned above)
            val pinnedLabels = pinnedShortcuts.map { it.label.lowercase() }.toSet()
            TvQuickApp.entries
                .filterNot { it.displayName.lowercase() in pinnedLabels }
                .forEach { app ->
                    val accent = Color(app.accentHex)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = TvPalette.SurfaceElevated,
                        border = BorderStroke(1.dp, accent.copy(alpha = if (supported) 0.5f else 0.22f)),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("tv_app_${app.name.lowercase()}")
                            .clickable { onLaunchQuickApp(app) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                text = app.displayName,
                                color = if (supported) TvPalette.TextPrimary else TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
        }
    }
}

@Composable
private fun DeepLinkLaunchCard(
    selectedApp: TvQuickApp,
    input: String,
    onSelectApp: (TvQuickApp) -> Unit,
    onInputChange: (String) -> Unit,
    onLaunch: () -> Unit,
    onClose: () -> Unit
) {
    val deepApps = listOf(TvQuickApp.YOUTUBE, TvQuickApp.NETFLIX, TvQuickApp.PRIME_VIDEO, TvQuickApp.BROWSER)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tv_deep_link_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Direct App Deep Link",
                    color = TvPalette.TextPrimary,
                    fontFamily = PoppinsFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close deep link panel", tint = TvPalette.TextSecondary)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                deepApps.forEach { app ->
                    val selected = app == selectedApp
                    val accent = Color(app.accentHex)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) accent.copy(alpha = 0.22f) else TvPalette.SurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) accent else TvPalette.Border),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("tv_dl_app_${app.name.lowercase()}")
                            .clickable { onSelectApp(app) }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = app.displayName,
                                color = if (selected) TvPalette.TextPrimary else TvPalette.TextSecondary,
                                fontFamily = PoppinsFontFamily,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = onInputChange,
                    placeholder = {
                        val hint = when (selectedApp) {
                            TvQuickApp.YOUTUBE -> "Video URL, ID, or search..."
                            TvQuickApp.NETFLIX -> "Title ID, URL, or search..."
                            TvQuickApp.PRIME_VIDEO -> "Prime URL, ID, or search..."
                            else -> "https:// URL or search..."
                        }
                        Text(hint, color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily, fontSize = 12.sp)
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TvPalette.TextPrimary,
                        unfocusedTextColor = TvPalette.TextPrimary,
                        focusedBorderColor = TvPalette.ElectricBlue,
                        unfocusedBorderColor = TvPalette.Border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tv_deep_link_input")
                )
                Button(
                    onClick = onLaunch,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("tv_deep_link_launch")
                ) {
                    Text("Open", color = Color.White, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun CircularDpad(
    onCommand: (TvCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier
            .shadow(16.dp, CircleShape, ambientColor = TvPalette.ElectricBlue.copy(alpha = 0.28f))
            .clip(CircleShape)
            .background(TvPalette.DpadRingGradient)
            .padding(2.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF1D243E), Color(0xFF121728))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Subtle etched inner compass ring
        Box(
            modifier = Modifier
                .fillMaxSize(0.72f)
                .border(1.dp, TvPalette.Border.copy(alpha = 0.45f), CircleShape)
        )

        // Directional Zones
        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCommand(TvCommand.UP)
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
                .size(60.dp)
                .testTag("tv_btn_up")
        ) {
            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Navigate Up", tint = TvPalette.TextPrimary, modifier = Modifier.size(34.dp))
        }

        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCommand(TvCommand.DOWN)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .size(60.dp)
                .testTag("tv_btn_down")
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Navigate Down", tint = TvPalette.TextPrimary, modifier = Modifier.size(34.dp))
        }

        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCommand(TvCommand.LEFT)
            },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
                .size(60.dp)
                .testTag("tv_btn_left")
        ) {
            Icon(Icons.Rounded.KeyboardArrowLeft, contentDescription = "Navigate Left", tint = TvPalette.TextPrimary, modifier = Modifier.size(34.dp))
        }

        IconButton(
            onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCommand(TvCommand.RIGHT)
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp)
                .size(60.dp)
                .testTag("tv_btn_right")
        ) {
            Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = "Navigate Right", tint = TvPalette.TextPrimary, modifier = Modifier.size(34.dp))
        }

        // OK Center Dome
        Box(
            modifier = Modifier
                .size(86.dp)
                .shadow(14.dp, CircleShape, ambientColor = TvPalette.ElectricBlue.copy(alpha = 0.55f))
                .clip(CircleShape)
                .background(TvPalette.AccentGradient)
                .border(1.5.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                .testTag("tv_btn_ok")
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCommand(TvCommand.OK)
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "OK",
                color = Color.White,
                fontFamily = PoppinsFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        }
    }
}

@Composable
private fun RockerPillar(
    topLabel: String,
    onUp: () -> Unit,
    onDown: () -> Unit,
    upTag: String,
    downTag: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = TvPalette.KeySurface,
        border = BorderStroke(1.dp, TvPalette.Border),
        shadowElevation = 6.dp,
        modifier = modifier.height(162.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onUp,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(upTag)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "$topLabel Up", tint = accent, modifier = Modifier.size(26.dp))
            }
            Text(
                text = topLabel,
                color = TvPalette.TextSecondary,
                fontFamily = PoppinsFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            IconButton(
                onClick = onDown,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(downTag)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "$topLabel Down", tint = accent, modifier = Modifier.size(26.dp))
            }
        }
    }
}

@Composable
private fun NumberKeypadCard(
    onCommand: (TvCommand) -> Unit,
    onClose: () -> Unit
) {
    val rows = listOf(
        listOf(TvCommand.NUM_1, TvCommand.NUM_2, TvCommand.NUM_3),
        listOf(TvCommand.NUM_4, TvCommand.NUM_5, TvCommand.NUM_6),
        listOf(TvCommand.NUM_7, TvCommand.NUM_8, TvCommand.NUM_9)
    )
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Number Keypad", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close keypad", tint = TvPalette.TextSecondary)
                }
            }
            rows.forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { cmd ->
                        TactileRemoteKey(
                            onClick = { onCommand(cmd) },
                            label = cmd.label,
                            contentDesc = "Digit ${cmd.label}",
                            testTag = "tv_key_${cmd.label}",
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TactileRemoteKey(
                    onClick = { onCommand(TvCommand.INFO) },
                    label = "INFO",
                    contentDesc = "Show TV info",
                    testTag = "tv_key_info",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                )
                TactileRemoteKey(
                    onClick = { onCommand(TvCommand.NUM_0) },
                    label = "0",
                    contentDesc = "Digit 0",
                    testTag = "tv_key_0",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                )
                TactileRemoteKey(
                    onClick = { onCommand(TvCommand.SOURCE) },
                    label = "INPUT",
                    contentDesc = "Input source",
                    testTag = "tv_key_input",
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                )
            }
        }
    }
}

@Composable
private fun TouchpadCard(
    supported: Boolean,
    onMove: (Float, Float) -> Unit,
    onClick: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.Violet.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Touchpad Pointer", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close touchpad", tint = TvPalette.TextSecondary)
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(TvPalette.SurfaceElevated, Color(0xFF14182D))
                        )
                    )
                    .testTag("tv_touchpad_surface")
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onMove(dragAmount.x * 1.4f, dragAmount.y * 1.4f)
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { onClick() }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (supported) "Drag to move cursor • Tap to click" else "Pointer available on LG webOS Smart TVs",
                    color = TvPalette.TextSecondary,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun KeyboardInputCard(
    supported: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = TvPalette.Surface,
        border = BorderStroke(1.dp, TvPalette.ElectricBlue.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("TV Keyboard & Text", color = TvPalette.TextPrimary, fontFamily = PoppinsFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close keyboard", tint = TvPalette.TextSecondary)
                }
            }
            if (!supported) {
                Text(
                    text = "Text typing works on Wi-Fi ADB, Roku, Samsung Tizen, and LG webOS TVs.",
                    color = TvPalette.Warning,
                    fontFamily = PoppinsFontFamily,
                    fontSize = 12.sp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = value,
                    onValueChange = onValueChange,
                    placeholder = { Text("Type text for TV...", color = TvPalette.TextMuted, fontFamily = PoppinsFontFamily) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TvPalette.TextPrimary,
                        unfocusedTextColor = TvPalette.TextPrimary,
                        focusedBorderColor = TvPalette.ElectricBlue,
                        unfocusedBorderColor = TvPalette.Border
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tv_keyboard_input")
                )
                Button(
                    onClick = onSend,
                    colors = ButtonDefaults.buttonColors(containerColor = TvPalette.RoyalBlue),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("tv_keyboard_send")
                ) {
                    Icon(Icons.Rounded.Send, contentDescription = "Send text to TV", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}
