package com.example.feature.tools.pchid

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Screen 1 — Unified Main Remote Tab combining Quick Launch Favorites, full scaled PC Keyboard,
 * Media & Shortcuts, and Precision Touchpad with machined Scroll Track.
 */
@Composable
fun PcHidMainRemoteScreen(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onLaunchFavorite: (FavoriteApp) -> Unit,
    onOpenAddFavorite: () -> Unit,
    onOpenEditFavorites: () -> Unit,
    onPressKey: (Int) -> Unit,
    onReleaseKey: (Int) -> Unit,
    onTapKey: (Int) -> Unit,
    onToggleModifier: (Int) -> Unit,
    onTapShortcut: (Int, Int) -> Unit,
    onTapMedia: (Int) -> Unit,
    onSendImeText: (String, Boolean) -> Unit,
    onMoveScaled: (Float, Float) -> Unit,
    onMotionEnd: () -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onScrollStep: (Int) -> Unit,
    onZoomWheel: (Int) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onMouseButtonDown: (Int) -> Unit,
    onMouseButtonUp: (Int) -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 10.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        QuickLaunchFavoritesCard(
            favorites = state.favoriteApps,
            colors = colors,
            vibrate = state.settings.vibrateOnTap,
            hapticIntensity = state.settings.hapticIntensity,
            onLaunch = onLaunchFavorite,
            onAdd = onOpenAddFavorite,
            onEdit = onOpenEditFavorites
        )

        PcKeyboardCard(
            state = state,
            colors = colors,
            onPressKey = onPressKey,
            onReleaseKey = onReleaseKey,
            onTapKey = onTapKey,
            onToggleModifier = onToggleModifier,
            onSendImeText = onSendImeText
        )

        MediaAndShortcutsCard(
            colors = colors,
            compact = state.settings.compactMediaBar,
            vibrate = state.settings.vibrateOnTap,
            hapticIntensity = state.settings.hapticIntensity,
            onTapMedia = onTapMedia,
            onTapKey = onTapKey,
            onTapShortcut = onTapShortcut
        )

        PrecisionTouchpadCard(
            settings = state.settings,
            colors = colors,
            onMoveScaled = onMoveScaled,
            onMotionEnd = onMotionEnd,
            onScrollSmooth = onScrollSmooth,
            onScrollStep = onScrollStep,
            onZoomWheel = onZoomWheel,
            onLeftClick = onLeftClick,
            onRightClick = onRightClick,
            onMouseButtonDown = onMouseButtonDown,
            onMouseButtonUp = onMouseButtonUp
        )

        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun QuickLaunchFavoritesCard(
    favorites: List<FavoriteApp>,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    hapticIntensity: Float,
    onLaunch: (FavoriteApp) -> Unit,
    onAdd: () -> Unit,
    onEdit: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    RemoteGlassCard(colors = colors, contentPadding = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WindowsGlyph(tint = colors.textSecondary, size = 12.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = "QUICK LAUNCH • FAVORITES",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.5.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("fav_edit_btn")
            ) {
                Text(
                    text = "Edit",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    ),
                    color = colors.primaryGlow
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val slots = favorites.take(PcHidPreferencesRepository.MAX_FAVORITE_APPS)
            slots.forEach { app ->
                val resolvedIcon = PcQuickLaunchHelper.inferIconKey(app.name, app.command, app.iconKey)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.keyBg,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                            onLaunch(app)
                        }
                        .testTag("fav_tile_${app.command}")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 3.dp, vertical = 4.dp)
                    ) {
                        FavoriteAppIcon(iconKey = resolvedIcon, size = 22.dp)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.sp
                            ),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val remaining = (PcHidPreferencesRepository.MAX_FAVORITE_APPS - slots.size).coerceAtLeast(0)
            repeat(remaining) { idx ->
                DashedAddTile(
                    colors = colors,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .let { if (idx == 0) it.testTag("fav_add_btn") else it },
                    onClick = onAdd
                )
            }
        }
    }
}

@Composable
private fun DashedAddTile(
    colors: PcHidVisualTokens,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val dashColor = Color.White.copy(alpha = 0.20f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(colors.recessedBg.copy(alpha = 0.55f))
            .drawBehind {
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                    )
                )
            }
            .clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Add favorite app",
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Add",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp
                ),
                color = colors.textSecondary
            )
        }
    }
}

@Composable
private fun PcKeyboardCard(
    state: PcHidUiState,
    colors: PcHidVisualTokens,
    onPressKey: (Int) -> Unit,
    onReleaseKey: (Int) -> Unit,
    onTapKey: (Int) -> Unit,
    onToggleModifier: (Int) -> Unit,
    onSendImeText: (String, Boolean) -> Unit
) {
    val settings = state.settings
    val kbScale = settings.keyboardScale.coerceIn(0.75f, 1.25f)
    val fontScale = settings.keyLabelSize.scale
    val keyHeight = (31f * kbScale).dp
    val fnKeyHeight = (24f * kbScale).dp
    val rowGap = (3f * kbScale.coerceAtLeast(0.88f)).dp
    val keyGap = 2.5.dp
    val vibrate = settings.vibrateOnTap
    val hapticIntensity = settings.hapticIntensity

    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var imeText by remember { mutableStateOf("") }

    RemoteGlassCard(colors = colors, contentPadding = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "PC KEYBOARD • Tap to type",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.4.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(5.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.recessedBg)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(9.dp))
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Keyboard,
                contentDescription = null,
                tint = colors.textSecondary.copy(alpha = 0.8f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (imeText.isEmpty()) {
                    Text(
                        text = "Type text to send to PC...",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = colors.textSecondary.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = imeText,
                    onValueChange = { next ->
                        if (next.length == imeText.length + 1 && next.startsWith(imeText)) {
                            onSendImeText(next.last().toString(), false)
                            imeText = next
                        } else if (next.length == imeText.length - 1 && imeText.startsWith(next)) {
                            onTapKey(HidReportDescriptor.KEY_BACKSPACE)
                            imeText = next
                        } else {
                            imeText = next
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(color = colors.textPrimary, fontSize = 12.5.sp),
                    cursorBrush = SolidColor(colors.primaryGlow),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            onTapKey(HidReportDescriptor.KEY_ENTER)
                            imeText = ""
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .testTag("pc_remote_ime_input")
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(7.dp))
                    .clickable {
                        runCatching {
                            focusRequester.requestFocus()
                            keyboardController?.show()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("pc_remote_ime_btn")
            ) {
                Text(
                    text = "IME",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        letterSpacing = 0.5.sp
                    ),
                    color = colors.primaryGlow
                )
            }
        }
        Spacer(Modifier.height(5.dp))

        Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                CompactKeyCap("Esc", HidReportDescriptor.KEY_ESCAPE, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1.05f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactKeyCap("Tab", HidReportDescriptor.KEY_TAB, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1.05f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactKeyCap("Home", HidReportDescriptor.KEY_HOME, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1.25f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactKeyCap("End", HidReportDescriptor.KEY_END, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1.05f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactKeyCap("Del", HidReportDescriptor.KEY_DELETE, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1.0f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactIconKeyCap(Icons.Rounded.KeyboardArrowUp, "Up arrow", HidReportDescriptor.KEY_UP, colors, keyHeight, vibrate, hapticIntensity, Modifier.weight(1.0f), onPressKey, onReleaseKey, onTapKey)
            }

            AnimatedVisibility(visible = settings.showFunctionRow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val fKeys = listOf(
                        "F1" to HidReportDescriptor.KEY_F1,
                        "F2" to HidReportDescriptor.KEY_F2,
                        "F3" to HidReportDescriptor.KEY_F3,
                        "F4" to HidReportDescriptor.KEY_F4,
                        "F5" to HidReportDescriptor.KEY_F5,
                        "F6" to HidReportDescriptor.KEY_F6,
                        "F7" to HidReportDescriptor.KEY_F7,
                        "F8" to HidReportDescriptor.KEY_F8,
                        "F9" to HidReportDescriptor.KEY_F9,
                        "F10" to HidReportDescriptor.KEY_F10,
                        "F11" to HidReportDescriptor.KEY_F11,
                        "F12" to HidReportDescriptor.KEY_F12
                    )
                    fKeys.forEach { (label, usage) ->
                        CompactKeyCap(
                            label = label,
                            usage = usage,
                            colors = colors,
                            height = fnKeyHeight,
                            fontScale = fontScale * 0.85f,
                            vibrate = vibrate,
                            hapticIntensity = hapticIntensity,
                            modifier = Modifier.weight(1f),
                            onPress = onPressKey,
                            onRelease = onReleaseKey,
                            onTap = onTapKey,
                            smallLabel = true
                        )
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                "1234567890".forEach { ch ->
                    CompactKeyCap(ch.toString(), HidReportDescriptor.usageForDigit(ch), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1f), onPressKey, onReleaseKey, onTapKey)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                "QWERTYUIOP".forEach { ch ->
                    CompactKeyCap(ch.toString(), HidReportDescriptor.usageForLetter(ch), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1f), onPressKey, onReleaseKey, onTapKey)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(keyGap)
            ) {
                "ASDFGHJKL".forEach { ch ->
                    CompactKeyCap(ch.toString(), HidReportDescriptor.usageForLetter(ch), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1f), onPressKey, onReleaseKey, onTapKey)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                val shiftActive = state.hasModifier(HidReportDescriptor.MOD_LEFT_SHIFT)
                RaisedKeyCap(
                    colors = colors,
                    selected = shiftActive,
                    cornerRadius = 8.dp,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    hapticIntensity = hapticIntensity,
                    horizontalPadding = 1.dp,
                    onTap = { onToggleModifier(HidReportDescriptor.MOD_LEFT_SHIFT) },
                    modifier = Modifier.weight(1.42f).testTag("kb_shift")
                ) { tint ->
                    Text("⇧", fontSize = (14f * fontScale).sp, fontWeight = FontWeight.Bold, color = tint)
                }
                "ZXCVBNM".forEach { ch ->
                    CompactKeyCap(ch.toString(), HidReportDescriptor.usageForLetter(ch), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(1f), onPressKey, onReleaseKey, onTapKey)
                }
                RaisedKeyCap(
                    colors = colors,
                    cornerRadius = 8.dp,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    hapticIntensity = hapticIntensity,
                    repeatable = true,
                    horizontalPadding = 1.dp,
                    onPress = { onPressKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_BACKSPACE) },
                    onRepeat = { onTapKey(HidReportDescriptor.KEY_BACKSPACE) },
                    modifier = Modifier.weight(1.42f).testTag("kb_backspace")
                ) { tint ->
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Backspace",
                        tint = tint,
                        modifier = Modifier.size((15f * fontScale).coerceIn(13f, 20f).dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(keyGap)) {
                ModifierToggleCap("Ctrl", HidReportDescriptor.MOD_LEFT_CTRL, state.hasModifier(HidReportDescriptor.MOD_LEFT_CTRL), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(0.95f), onToggleModifier)
                ModifierToggleCap("Win", HidReportDescriptor.MOD_LEFT_GUI, state.hasModifier(HidReportDescriptor.MOD_LEFT_GUI), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(0.92f), onToggleModifier)
                ModifierToggleCap("Alt", HidReportDescriptor.MOD_LEFT_ALT, state.hasModifier(HidReportDescriptor.MOD_LEFT_ALT), colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(0.86f), onToggleModifier)
                CompactKeyCap("Space", HidReportDescriptor.KEY_SPACE, colors, keyHeight, fontScale, vibrate, hapticIntensity, Modifier.weight(2.25f), onPressKey, onReleaseKey, onTapKey, smallLabel = true)
                CompactIconKeyCap(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Left arrow", HidReportDescriptor.KEY_LEFT, colors, keyHeight, vibrate, hapticIntensity, Modifier.weight(0.76f), onPressKey, onReleaseKey, onTapKey)
                CompactIconKeyCap(Icons.Rounded.KeyboardArrowDown, "Down arrow", HidReportDescriptor.KEY_DOWN, colors, keyHeight, vibrate, hapticIntensity, Modifier.weight(0.76f), onPressKey, onReleaseKey, onTapKey)
                CompactIconKeyCap(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Right arrow", HidReportDescriptor.KEY_RIGHT, colors, keyHeight, vibrate, hapticIntensity, Modifier.weight(0.76f), onPressKey, onReleaseKey, onTapKey)
                RaisedKeyCap(
                    colors = colors,
                    accentFill = true,
                    cornerRadius = 8.dp,
                    minHeight = keyHeight,
                    vibrateOnTap = vibrate,
                    hapticIntensity = hapticIntensity,
                    horizontalPadding = 2.dp,
                    onPress = { onPressKey(HidReportDescriptor.KEY_ENTER) },
                    onRelease = { onReleaseKey(HidReportDescriptor.KEY_ENTER) },
                    modifier = Modifier.weight(1.48f).testTag("kb_enter")
                ) { tint ->
                    Text(
                        text = "Enter ↵",
                        fontSize = (10.5f * fontScale).coerceIn(9f, 13f).sp,
                        fontWeight = FontWeight.Bold,
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactKeyCap(
    label: String,
    usage: Int,
    colors: PcHidVisualTokens,
    height: Dp,
    fontScale: Float,
    vibrate: Boolean,
    hapticIntensity: Float,
    modifier: Modifier,
    onPress: (Int) -> Unit,
    onRelease: (Int) -> Unit,
    onTap: (Int) -> Unit,
    smallLabel: Boolean = false
) {
    RaisedKeyCap(
        colors = colors,
        cornerRadius = 8.dp,
        minHeight = height,
        vibrateOnTap = vibrate,
        hapticIntensity = hapticIntensity,
        repeatable = true,
        horizontalPadding = 1.dp,
        onPress = { onPress(usage) },
        onRelease = { onRelease(usage) },
        onRepeat = { onTap(usage) },
        modifier = modifier.testTag("kb_${label.lowercase()}")
    ) { tint ->
        val baseSp = when {
            smallLabel && label.length >= 4 -> 9.2f
            smallLabel -> 9.8f
            else -> 12.2f
        }
        Text(
            text = label,
            fontSize = (baseSp * fontScale).coerceIn(8f, 16f).sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CompactIconKeyCap(
    icon: ImageVector,
    desc: String,
    usage: Int,
    colors: PcHidVisualTokens,
    height: Dp,
    vibrate: Boolean,
    hapticIntensity: Float,
    modifier: Modifier,
    onPress: (Int) -> Unit,
    onRelease: (Int) -> Unit,
    onTap: (Int) -> Unit
) {
    RaisedKeyCap(
        colors = colors,
        cornerRadius = 8.dp,
        minHeight = height,
        vibrateOnTap = vibrate,
        hapticIntensity = hapticIntensity,
        repeatable = true,
        horizontalPadding = 1.dp,
        onPress = { onPress(usage) },
        onRelease = { onRelease(usage) },
        onRepeat = { onTap(usage) },
        modifier = modifier
    ) { tint ->
        Icon(imageVector = icon, contentDescription = desc, tint = tint, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ModifierToggleCap(
    label: String,
    mask: Int,
    active: Boolean,
    colors: PcHidVisualTokens,
    height: Dp,
    fontScale: Float,
    vibrate: Boolean,
    hapticIntensity: Float,
    modifier: Modifier,
    onToggle: (Int) -> Unit
) {
    RaisedKeyCap(
        colors = colors,
        selected = active,
        cornerRadius = 8.dp,
        minHeight = height,
        vibrateOnTap = vibrate,
        hapticIntensity = hapticIntensity,
        horizontalPadding = 1.dp,
        onTap = { onToggle(mask) },
        modifier = modifier.testTag("kb_mod_${label.lowercase()}")
    ) { tint ->
        Text(
            text = label,
            fontSize = (9.8f * fontScale).coerceIn(8.5f, 13f).sp,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1
        )
    }
}

private data class RemoteActionItem(
    val icon: ImageVector,
    val label: String,
    val isAccent: Boolean = false,
    val onClick: () -> Unit
)

@Composable
private fun MediaAndShortcutsCard(
    colors: PcHidVisualTokens,
    compact: Boolean,
    vibrate: Boolean,
    hapticIntensity: Float,
    onTapMedia: (Int) -> Unit,
    onTapKey: (Int) -> Unit,
    onTapShortcut: (Int, Int) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var playingState by remember { mutableStateOf(false) }

    val primaryMediaRow = listOf(
        RemoteActionItem(Icons.AutoMirrored.Rounded.VolumeOff, "Mute") { onTapMedia(HidReportDescriptor.MEDIA_MUTE) },
        RemoteActionItem(Icons.AutoMirrored.Rounded.VolumeDown, "Vol-") { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_DOWN) },
        RemoteActionItem(Icons.Rounded.FastRewind, "Prev") { onTapMedia(HidReportDescriptor.MEDIA_PREV_TRACK) },
        RemoteActionItem(if (playingState) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playingState) "Pause" else "Play", isAccent = true) {
            playingState = !playingState
            onTapMedia(HidReportDescriptor.MEDIA_PLAY_PAUSE)
        },
        RemoteActionItem(Icons.Rounded.FastForward, "Next") { onTapMedia(HidReportDescriptor.MEDIA_NEXT_TRACK) },
        RemoteActionItem(Icons.AutoMirrored.Rounded.VolumeUp, "Vol+") { onTapMedia(HidReportDescriptor.MEDIA_VOLUME_UP) }
    )

    val secondaryRow = listOf(
        RemoteActionItem(Icons.Rounded.Fullscreen, "Full") { onTapKey(HidReportDescriptor.KEY_F11) },
        RemoteActionItem(Icons.Rounded.SkipPrevious, "Slide-") { onTapKey(HidReportDescriptor.KEY_LEFT) },
        RemoteActionItem(Icons.Rounded.SkipNext, "Slide+") { onTapKey(HidReportDescriptor.KEY_RIGHT) },
        RemoteActionItem(Icons.Rounded.ContentCopy, "Copy") { onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('C')) },
        RemoteActionItem(Icons.Rounded.ContentPaste, "Paste") { onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('V')) }
    )

    val shortcutRow = listOf(
        RemoteActionItem(Icons.AutoMirrored.Rounded.Undo, "Undo") { onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('Z')) },
        RemoteActionItem(Icons.Rounded.Save, "Save") { onTapShortcut(HidReportDescriptor.MOD_LEFT_CTRL, HidReportDescriptor.usageForLetter('S')) },
        RemoteActionItem(Icons.Rounded.SwapHoriz, "Switch") { onTapShortcut(HidReportDescriptor.MOD_LEFT_ALT, HidReportDescriptor.KEY_TAB) },
        RemoteActionItem(Icons.Rounded.Lock, "Lock") { onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('L')) },
        RemoteActionItem(Icons.Rounded.DesktopWindows, "Desk") { onTapShortcut(HidReportDescriptor.MOD_LEFT_GUI, HidReportDescriptor.usageForLetter('D')) }
    )

    RemoteGlassCard(colors = colors, contentPadding = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = Icons.Rounded.Videocam, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
            Text(
                text = "MEDIA & SHORTCUTS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp,
                    letterSpacing = 0.5.sp
                ),
                color = colors.textPrimary
            )
        }
        Spacer(Modifier.height(6.dp))

        val mediaTileHeight = if (compact) 42.dp else 48.dp
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                primaryMediaRow.forEach { item ->
                    CompactActionTile(item, colors, showLabel = true, tileHeight = mediaTileHeight, modifier = Modifier.weight(1f)) {
                        performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                        item.onClick()
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                secondaryRow.forEach { item ->
                    CompactActionTile(item, colors, showLabel = true, tileHeight = mediaTileHeight, modifier = Modifier.weight(1f)) {
                        performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                        item.onClick()
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                shortcutRow.forEach { item ->
                    CompactActionTile(item, colors, showLabel = true, tileHeight = mediaTileHeight, modifier = Modifier.weight(1f)) {
                        performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                        item.onClick()
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactActionTile(
    item: RemoteActionItem,
    colors: PcHidVisualTokens,
    showLabel: Boolean,
    modifier: Modifier = Modifier,
    tileHeight: Dp = 44.dp,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(if (showLabel) tileHeight else 36.dp)
            .clip(shape)
            .let { base -> if (item.isAccent) base.background(colors.accentBrush) else base.background(colors.keyBg) }
            .border(
                width = 1.dp,
                color = if (item.isAccent) colors.primaryGlow.copy(alpha = 0.85f) else colors.cardBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .testTag("media_${item.label.lowercase().replace(" ", "_")}")
    ) {
        if (showLabel) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (item.isAccent) colors.onPrimary else colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.height(1.dp))
                Text(
                    text = item.label,
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isAccent) colors.onPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Icon(item.icon, contentDescription = item.label, tint = if (item.isAccent) colors.onPrimary else colors.textPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun PrecisionTouchpadCard(
    settings: PcHidSettings,
    colors: PcHidVisualTokens,
    onMoveScaled: (Float, Float) -> Unit,
    onMotionEnd: () -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onScrollStep: (Int) -> Unit,
    onZoomWheel: (Int) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onMouseButtonDown: (Int) -> Unit,
    onMouseButtonUp: (Int) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val padHeight = (108f + (settings.touchpadScale.coerceIn(0.4f, 1.0f) - 0.4f) / 0.6f * 140f).dp
    var isDragHolding by remember { mutableStateOf(false) }
    var isFingerActive by remember { mutableStateOf(false) }
    var reticlePos by remember { mutableStateOf<Offset?>(null) }
    var lastTapUpMs by remember { mutableLongStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

    val currentMove by rememberUpdatedState(onMoveScaled)
    val currentMotionEnd by rememberUpdatedState(onMotionEnd)
    val currentScrollSmooth by rememberUpdatedState(onScrollSmooth)
    val currentZoomWheel by rememberUpdatedState(onZoomWheel)
    val currentLeftClick by rememberUpdatedState(onLeftClick)
    val currentRightClick by rememberUpdatedState(onRightClick)
    val currentBtnDown by rememberUpdatedState(onMouseButtonDown)
    val currentBtnUp by rememberUpdatedState(onMouseButtonUp)
    val currentVibrate by rememberUpdatedState(settings.vibrateOnTap)
    val currentIntensity by rememberUpdatedState(settings.hapticIntensity)
    val currentTwoFinger by rememberUpdatedState(settings.twoFingerScrollEnabled)
    val currentDragDelay by rememberUpdatedState(settings.dragLockDelayMs.toLong())

    DisposableEffect(Unit) {
        onDispose {
            if (isDragHolding) {
                currentBtnUp(HidReportDescriptor.MOUSE_LEFT)
                isDragHolding = false
            }
            currentMotionEnd()
        }
    }

    RemoteGlassCard(colors = colors, contentPadding = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = Icons.Rounded.Mouse, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PRECISION TOUCHPAD",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp,
                        letterSpacing = 0.5.sp
                    ),
                    color = colors.textPrimary
                )
                Text(
                    text = if (isDragHolding) "Drag lock active • release to drop"
                    else "Slide to move • Tap to click • Gestures",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isDragHolding) colors.primaryGlow else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(padHeight),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.recessedBg)
                    .border(1.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(14.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val nowMs = System.currentTimeMillis()
                            val startPos = firstDown.position
                            isFingerActive = true
                            reticlePos = startPos

                            val isDoubleTapHold = (nowMs - lastTapUpMs) <= 270L &&
                                hypot(startPos.x - lastTapPos.x, startPos.y - lastTapPos.y) <= 72f

                            var holdDragJob: Job? = null
                            var totalSingleMovePx = 0f
                            var twoFingerUsed = false

                            if (isDoubleTapHold) {
                                isDragHolding = true
                                currentBtnDown(HidReportDescriptor.MOUSE_LEFT)
                                performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
                            } else {
                                holdDragJob = scope.launch {
                                    delay(currentDragDelay)
                                    if (!twoFingerUsed && totalSingleMovePx < 16f && !isDragHolding) {
                                        isDragHolding = true
                                        currentBtnDown(HidReportDescriptor.MOUSE_LEFT)
                                        performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
                                    }
                                }
                            }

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
                                        holdDragJob?.cancel()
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
                                        reticlePos = centroid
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
                                            } else if (currentTwoFinger && abs(dy) > 0.6f) {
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
                                            if (totalSingleMovePx > 16f) holdDragJob?.cancel()
                                            reticlePos = ch.position
                                            if (dx != 0f || dy != 0f) currentMove(dx * 1.25f, dy * 1.25f)
                                        }
                                    }
                                    pressed.forEach { it.consume() }
                                }

                                val upMs = System.currentTimeMillis()
                                val duration = upMs - nowMs
                                if (isDragHolding) {
                                    lastTapUpMs = 0L
                                } else if (twoFingerUsed) {
                                    if (totalTwoFingerMovePx < 24f && duration < 280L) {
                                        performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
                                        currentRightClick()
                                    }
                                } else if (totalSingleMovePx < 18f && duration < currentDragDelay) {
                                    performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
                                    currentLeftClick()
                                    lastTapUpMs = upMs
                                    lastTapPos = startPos
                                }
                            } finally {
                                holdDragJob?.cancel()
                                if (isDragHolding) {
                                    currentBtnUp(HidReportDescriptor.MOUSE_LEFT)
                                    isDragHolding = false
                                }
                                isFingerActive = false
                                currentMotionEnd()
                            }
                        }
                    }
                    .testTag("pc_hid_trackpad")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent),
                            endY = 36.dp.toPx()
                        )
                    )
                    val step = 13.dp.toPx()
                    val dotColor = Color.White.copy(alpha = 0.08f)
                    var y = step
                    while (y < size.height - step * 0.5f) {
                        var x = step
                        while (x < size.width - step * 0.5f) {
                            drawCircle(dotColor, radius = 0.9.dp.toPx(), center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                    val crossColor = Color.White.copy(alpha = 0.28f)
                    val margin = 12.dp.toPx()
                    val arm = 4.5.dp.toPx()
                    val strokeW = 1.dp.toPx()
                    listOf(
                        Offset(margin, margin),
                        Offset(size.width - margin, margin),
                        Offset(margin, size.height - margin),
                        Offset(size.width - margin, size.height - margin)
                    ).forEach { pt ->
                        drawLine(crossColor, Offset(pt.x - arm, pt.y), Offset(pt.x + arm, pt.y), strokeWidth = strokeW, cap = StrokeCap.Round)
                        drawLine(crossColor, Offset(pt.x, pt.y - arm), Offset(pt.x, pt.y + arm), strokeWidth = strokeW, cap = StrokeCap.Round)
                    }
                    val center = reticlePos ?: Offset(size.width / 2f, size.height / 2f)
                    val glowAlpha = if (isFingerActive || isDragHolding) 0.42f else 0.18f
                    val outerRadius = if (isDragHolding) 30.dp.toPx() else 24.dp.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(colors.primaryGlow.copy(alpha = glowAlpha), Color.Transparent),
                            center = center,
                            radius = outerRadius * 1.45f
                        ),
                        radius = outerRadius * 1.45f,
                        center = center
                    )
                    drawCircle(
                        color = if (isFingerActive || isDragHolding) colors.primaryGlow.copy(alpha = 0.85f)
                        else Color.White.copy(alpha = 0.28f),
                        radius = if (isFingerActive) 18.dp.toPx() else 22.dp.toPx(),
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            MachinedScrollTrack(
                colors = colors,
                vibrate = settings.vibrateOnTap,
                hapticIntensity = settings.hapticIntensity,
                onScrollStep = onScrollStep,
                onScrollSmooth = onScrollSmooth,
                onScrollEnd = onMotionEnd
            )
        }

        Spacer(Modifier.height(7.dp))

        val primaryMask = if (settings.leftHandedMouse) HidReportDescriptor.MOUSE_RIGHT else HidReportDescriptor.MOUSE_LEFT
        val secondaryMask = if (settings.leftHandedMouse) HidReportDescriptor.MOUSE_LEFT else HidReportDescriptor.MOUSE_RIGHT
        val primaryLabel = if (settings.leftHandedMouse) "Right Click" else "Left Click"
        val secondaryLabel = if (settings.leftHandedMouse) "Left Click" else "Right Click"

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SculptedMouseButton(
                label = primaryLabel,
                buttonType = if (settings.leftHandedMouse) "right" else "left",
                colors = colors,
                vibrate = settings.vibrateOnTap,
                hapticIntensity = settings.hapticIntensity,
                modifier = Modifier.weight(1f).testTag("mouse_left_btn"),
                onDown = { onMouseButtonDown(primaryMask) },
                onUp = { onMouseButtonUp(primaryMask) }
            )
            if (settings.showMiddleMouseButton) {
                SculptedMouseButton(
                    label = "Middle",
                    buttonType = "middle",
                    colors = colors,
                    vibrate = settings.vibrateOnTap,
                    hapticIntensity = settings.hapticIntensity,
                    modifier = Modifier.weight(0.86f).testTag("mouse_middle_btn"),
                    onDown = { onMouseButtonDown(HidReportDescriptor.MOUSE_MIDDLE) },
                    onUp = { onMouseButtonUp(HidReportDescriptor.MOUSE_MIDDLE) }
                )
            }
            SculptedMouseButton(
                label = secondaryLabel,
                buttonType = if (settings.leftHandedMouse) "left" else "right",
                colors = colors,
                vibrate = settings.vibrateOnTap,
                hapticIntensity = settings.hapticIntensity,
                modifier = Modifier.weight(1f).testTag("mouse_right_btn"),
                onDown = { onMouseButtonDown(secondaryMask) },
                onUp = { onMouseButtonUp(secondaryMask) }
            )
        }
    }
}

@Composable
private fun MachinedScrollTrack(
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    hapticIntensity: Float,
    onScrollStep: (Int) -> Unit,
    onScrollSmooth: (Float) -> Unit,
    onScrollEnd: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var thumbOffsetPx by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    val currentSmooth by rememberUpdatedState(onScrollSmooth)
    val currentEnd by rememberUpdatedState(onScrollEnd)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .width(34.dp)
            .fillMaxHeight()
            .testTag("pc_remote_scroll_track")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.keyBg)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(8.dp))
                .clickable {
                    performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                    onScrollStep(2)
                }
                .testTag("scroll_up_btn")
        ) {
            Icon(Icons.Rounded.ArrowDropUp, contentDescription = "Scroll up", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            thumbOffsetPx = 0f
                            currentEnd()
                        },
                        onDragCancel = {
                            thumbOffsetPx = 0f
                            currentEnd()
                        }
                    ) { change, dragAmount ->
                        change.consume()
                        val maxRange = (trackHeightPx * 0.34f).coerceAtLeast(12f)
                        thumbOffsetPx = (thumbOffsetPx + dragAmount).coerceIn(-maxRange, maxRange)
                        currentSmooth(dragAmount * 1.35f)
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val tickColor = Color.White.copy(alpha = 0.22f)
                val count = 9
                val usable = size.height - 8.dp.toPx()
                for (i in 0..count) {
                    val y = 4.dp.toPx() + usable * (i.toFloat() / count)
                    val isCenter = i == count / 2 || i == count / 2 + 1
                    val halfW = if (isCenter) 6.5.dp.toPx() else 4.dp.toPx()
                    drawLine(tickColor, Offset(cx - halfW, y), Offset(cx + halfW, y), strokeWidth = 1.dp.toPx())
                }
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, thumbOffsetPx.roundToInt()) }
                    .width(5.dp)
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(colors.accentBrush)
            )
        }
        Text(
            text = "Scroll",
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textSecondary.copy(alpha = 0.85f),
            maxLines = 1,
            modifier = Modifier.padding(bottom = 2.dp)
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.keyBg)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(8.dp))
                .clickable {
                    performRemoteHaptic(context, haptic, vibrate, hapticIntensity)
                    onScrollStep(-2)
                }
                .testTag("scroll_down_btn")
        ) {
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Scroll down", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SculptedMouseButton(
    label: String,
    buttonType: String,
    colors: PcHidVisualTokens,
    vibrate: Boolean,
    hapticIntensity: Float,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val currentDown by rememberUpdatedState(onDown)
    val currentUp by rememberUpdatedState(onUp)
    val currentVibrate by rememberUpdatedState(vibrate)
    val currentIntensity by rememberUpdatedState(hapticIntensity)

    val shape = RoundedCornerShape(10.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(if (pressed) colors.primarySoftBg else colors.keyBg)
            .border(
                width = 1.dp,
                color = if (pressed) colors.primary else colors.cardBorder,
                shape = shape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    performRemoteHaptic(context, haptic, currentVibrate, currentIntensity)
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            MouseMiniGlyph(
                buttonType = buttonType,
                bodyTint = if (pressed) colors.primaryGlow else colors.textSecondary,
                activeTint = if (pressed) Color.White else colors.textPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp
                ),
                color = if (pressed) colors.textPrimary else colors.textPrimary.copy(alpha = 0.92f),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MouseMiniGlyph(
    buttonType: String,
    bodyTint: Color,
    activeTint: Color
) {
    Canvas(modifier = Modifier.size(width = 11.dp, height = 15.dp)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(w * 0.48f, w * 0.48f)
        drawRoundRect(
            color = bodyTint.copy(alpha = 0.45f),
            size = Size(w, h),
            cornerRadius = r,
            style = Stroke(width = 1.2.dp.toPx())
        )
        when (buttonType) {
            "left" -> drawArc(activeTint, 180f, 90f, true, Offset.Zero, Size(w, h * 0.72f))
            "right" -> drawArc(activeTint, 270f, 90f, true, Offset.Zero, Size(w, h * 0.72f))
            else -> drawRoundRect(activeTint, Offset(w * 0.36f, h * 0.16f), Size(w * 0.28f, h * 0.32f), CornerRadius(2.dp.toPx()))
        }
    }
}

@Composable
private fun RemoteGlassCard(
    colors: PcHidVisualTokens,
    contentPadding: Dp = 12.dp,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.cardBg,
        border = BorderStroke(1.dp, colors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(contentPadding)) {
            content()
        }
    }
}
