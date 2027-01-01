package com.example.feature.tools.game_controller_suite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive Controller Layout Editor (`Edit` / `Customize / Move Buttons`):
 * - Free smooth 1:1 drag & reposition on EVERY control (overlay intercepts touches cleanly)
 * - Snap-to-grid alignment guides
 * - Per-control Size (60%-150%), Fill/Opacity (20%-100%), and 1-tap Make Fill
 * - Screen-wide Make Fill + Slide-out tray (+ Extra Hub Tools / Macros) + explicit Update save
 */
@Composable
fun GameControllerLayoutEditorScreen(
    state: GameControllerUiState,
    onDone: () -> Unit,
    onCommitUpdate: () -> Unit,
    onSelectControl: (GameControlId?) -> Unit,
    onMoveControl: (GameControlId, Float, Float) -> Unit,
    onUpdateSelectedPlacement: ((ControlPlacement) -> ControlPlacement) -> Unit,
    onMakeFillControl: () -> Unit,
    onMakeFillScreen: () -> Unit,
    onToggleControlVisibility: (GameControlId) -> Unit,
    onToggleExtraHubTools: () -> Unit,
    onSwitchPreset: (String) -> Unit,
    onCreatePreset: (String) -> Unit,
    onRenamePreset: (String) -> Unit,
    onResetPresetLayout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var showControlsTray by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showMacroEditDialog by remember { mutableStateOf(false) }
    var snapGuideX by remember { mutableStateOf<Float?>(null) }
    var snapGuideY by remember { mutableStateOf<Float?>(null) }

    val activePreset = state.activePreset
    val placements = activePreset?.placements ?: GameControlId.entries.map { ControlPlacement(it) }
    val selectedPlacement = placements.firstOrNull { it.id == state.selectedEditorControlId && it.visible }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GameCtrlPalette.BgDeepNavy)
            .background(GameCtrlPalette.BackgroundMeshBrush)
            .testTag("game_ctrl_layout_editor_screen")
    ) {
        // Editor Top Bar with Presets, Controls Tray, Reset, Save & Done
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(GameCtrlPalette.CardSlateGlass.copy(alpha = 0.94f))
                .border(1.dp, GameCtrlPalette.CardHairlineBorder)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = onDone) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Exit Layout Editor",
                    tint = GameCtrlPalette.TextPrimary
                )
            }
            Text(
                text = "EDIT",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                ),
                color = GameCtrlPalette.TextPrimary
            )

            // Preset switcher strip
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.presets.forEach { preset ->
                    val active = preset.id == state.activePresetId
                    Surface(
                        onClick = { onSwitchPreset(preset.id) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
                        border = BorderStroke(
                            1.dp,
                            if (active) GameCtrlPalette.AccentGlow else GameCtrlPalette.ControlHairlineBorder
                        )
                    ) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp
                            ),
                            color = if (active) Color.White else GameCtrlPalette.TextSecondary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            EditorChipButton(
                icon = Icons.Rounded.OpenInFull,
                label = "Make Fill",
                onClick = onMakeFillScreen,
                tag = "editor_make_fill_btn"
            )
            EditorChipButton(
                icon = Icons.Rounded.Widgets,
                label = if (showControlsTray) "Hide Tray" else "+ Controls",
                highlighted = showControlsTray
            ) { showControlsTray = !showControlsTray }
            EditorChipButton(icon = Icons.Rounded.Save, label = "Save As") { showSaveAsDialog = true }
            EditorChipButton(icon = Icons.Rounded.Refresh, label = "Reset") { onResetPresetLayout() }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(9.dp))
                    .background(GameCtrlPalette.AccentHorizontalBrush)
                    .clickable(onClick = onCommitUpdate)
                    .padding(horizontal = 13.dp, vertical = 7.dp)
                    .testTag("editor_done_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Update Layout",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Update",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        // Main Interactive Canvas + Slide-Out Controls Tray
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }
                val edgePadPx = with(density) { 8.dp.toPx() }
                val autoFitFactor = if (state.settings.autoFitAllScreens) {
                    min(maxWidth.value / 800f, maxHeight.value / 380f).coerceIn(0.68f, 1.24f)
                } else 1.0f
                val ergonomicSpanPx = with(density) { 860.dp.toPx() }.coerceAtMost(widthPx)

                // Grid & Snap Alignment Guides Canvas
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    // Subtle reference grid
                    val gridCols = 8
                    val gridRows = 5
                    for (c in 1 until gridCols) {
                        val gx = size.width * (c / gridCols.toFloat())
                        drawLine(
                            color = Color.White.copy(alpha = if (c == gridCols / 2) 0.14f else 0.05f),
                            start = Offset(gx, 0f),
                            end = Offset(gx, size.height),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash
                        )
                    }
                    for (r in 1 until gridRows) {
                        val gy = size.height * (r / gridRows.toFloat())
                        drawLine(
                            color = Color.White.copy(alpha = if (r == gridRows / 2) 0.14f else 0.05f),
                            start = Offset(0f, gy),
                            end = Offset(size.width, gy),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash
                        )
                    }

                    // Active snap guide highlight lines during drag
                    snapGuideX?.let { sx ->
                        val xPx = sx * size.width
                        drawLine(
                            color = GameCtrlPalette.AccentCyan,
                            start = Offset(xPx, 0f),
                            end = Offset(xPx, size.height),
                            strokeWidth = 1.6.dp.toPx(),
                            pathEffect = dash
                        )
                    }
                    snapGuideY?.let { sy ->
                        val yPx = sy * size.height
                        drawLine(
                            color = GameCtrlPalette.AccentCyan,
                            start = Offset(0f, yPx),
                            end = Offset(size.width, yPx),
                            strokeWidth = 1.6.dp.toPx(),
                            pathEffect = dash
                        )
                    }
                }

                // Draggable Control Nodes (overlay Box sits ON TOP so inner pads never steal drags)
                val currentOnSelect by rememberUpdatedState(onSelectControl)
                val currentOnMove by rememberUpdatedState(onMoveControl)

                placements.filter { it.visible }.forEach { placement ->
                    var boxSize by remember(placement.id) { mutableStateOf(IntSize.Zero) }
                    val isSelected = placement.id == state.selectedEditorControlId
                    val effectiveScale = (placement.scale * autoFitFactor).coerceIn(0.55f, 1.55f)
                    var isDragging by remember(placement.id) { mutableStateOf(false) }
                    var dragX by remember(placement.id) { mutableFloatStateOf(placement.xFrac) }
                    var dragY by remember(placement.id) { mutableFloatStateOf(placement.yFrac) }

                    LaunchedEffect(placement.xFrac, placement.yFrac) {
                        if (!isDragging) {
                            dragX = placement.xFrac
                            dragY = placement.yFrac
                        }
                    }

                    val (centerX, centerY) = computeControlCenterOffset(
                        xFrac = dragX,
                        yFrac = dragY,
                        canvasWidthPx = widthPx,
                        canvasHeightPx = heightPx,
                        edgePadPx = edgePadPx,
                        ergonomicSpanPx = ergonomicSpanPx
                    )

                    Box(
                        modifier = Modifier
                            .offset {
                                val maxX = (widthPx - boxSize.width - edgePadPx).roundToInt()
                                    .coerceAtLeast(edgePadPx.roundToInt())
                                IntOffset(
                                    x = (centerX - boxSize.width / 2).coerceIn(edgePadPx.roundToInt().coerceAtMost(maxX), maxX),
                                    y = (centerY - boxSize.height / 2).coerceIn(0, (heightPx - boxSize.height).roundToInt().coerceAtLeast(0))
                                )
                            }
                            .onSizeChanged { boxSize = it }
                            .alpha(placement.opacity.coerceIn(0.20f, 1.0f))
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.8.dp, GameCtrlPalette.AccentCyan, RoundedCornerShape(14.dp))
                                } else {
                                    Modifier.border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                }
                            )
                            .padding(4.dp)
                    ) {
                        EditorControlPreviewNode(placement = placement, scale = effectiveScale, state = state)

                        // Full-bounds transparent overlay intercepts 100% of touches so EVERY button is freely moveable
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .testTag("editor_node_${placement.id.name}")
                                .pointerInput(placement.id, widthPx, heightPx, ergonomicSpanPx) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        down.consume()
                                        isDragging = true
                                        currentOnSelect(placement.id)
                                        var activeX = dragX
                                        var activeY = dragY
                                        val spanX = if (widthPx > ergonomicSpanPx &&
                                            (activeX < 0.36f || activeX > 0.64f)
                                        ) (ergonomicSpanPx - edgePadPx * 2f).coerceAtLeast(1f)
                                        else widthPx.coerceAtLeast(1f)

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                            if (change == null || !change.pressed) {
                                                change?.consume()
                                                break
                                            }
                                            val delta = change.positionChange()
                                            change.consume()
                                            if (delta != Offset.Zero) {
                                                val rawX = (activeX + delta.x / spanX).coerceIn(0.04f, 0.96f)
                                                val rawY = (activeY + delta.y / heightPx.coerceAtLeast(1f)).coerceIn(0.10f, 0.92f)
                                                val snapTargetsX = listOf(0.125f, 0.25f, 0.375f, 0.50f, 0.625f, 0.75f, 0.875f)
                                                val snapTargetsY = listOf(0.20f, 0.40f, 0.50f, 0.60f, 0.80f)
                                                val matchedX = snapTargetsX.firstOrNull { abs(it - rawX) < 0.012f }
                                                val matchedY = snapTargetsY.firstOrNull { abs(it - rawY) < 0.014f }
                                                snapGuideX = matchedX
                                                snapGuideY = matchedY
                                                activeX = matchedX ?: rawX
                                                activeY = matchedY ?: rawY
                                                dragX = activeX
                                                dragY = activeY
                                            }
                                        }
                                        isDragging = false
                                        snapGuideX = null
                                        snapGuideY = null
                                        currentOnMove(placement.id, activeX, activeY)
                                    }
                                }
                        )
                    }
                }
            }

            // Bottom Floating Inspector Bar for Selected Control (Size, Fill, Make Fill, Hide, Macro)
            androidx.compose.animation.AnimatedVisibility(
                visible = selectedPlacement != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp, start = 12.dp, end = 12.dp)
            ) {
                selectedPlacement?.let { sel ->
                    Row(
                        modifier = Modifier
                            .gameGlassCard(
                                cornerRadius = 14.dp,
                                borderColor = GameCtrlPalette.AccentCyan.copy(alpha = 0.45f),
                                backgroundColor = GameCtrlPalette.CardSlateGlass.copy(alpha = 0.96f)
                            )
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = sel.macroLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = GameCtrlPalette.AccentCyan
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.width(146.dp)
                        ) {
                            Text(
                                text = "Size ${(sel.scale * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = GameCtrlPalette.TextPrimary,
                                modifier = Modifier.width(62.dp)
                            )
                            Slider(
                                value = sel.scale,
                                onValueChange = { v ->
                                    onUpdateSelectedPlacement { it.copy(scale = v.coerceIn(0.60f, 1.50f)) }
                                },
                                valueRange = 0.60f..1.50f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = GameCtrlPalette.AccentIndigo
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.width(148.dp)
                        ) {
                            Text(
                                text = "Fill ${(sel.opacity * 100f).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = GameCtrlPalette.TextPrimary,
                                modifier = Modifier.width(60.dp)
                            )
                            Slider(
                                value = sel.opacity,
                                onValueChange = { v ->
                                    onUpdateSelectedPlacement { it.copy(opacity = v.coerceIn(0.20f, 1.0f)) }
                                },
                                valueRange = 0.20f..1.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = GameCtrlPalette.AccentCyan
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        val isFilled = sel.scale >= 1.30f && sel.opacity >= 0.98f
                        Surface(
                            onClick = onMakeFillControl,
                            shape = RoundedCornerShape(8.dp),
                            color = if (isFilled) GameCtrlPalette.AccentIndigo else GameCtrlPalette.ControlSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isFilled) GameCtrlPalette.AccentCyan else GameCtrlPalette.ControlHairlineBorder
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("editor_node_make_fill_btn")
                        ) {
                            Text(
                                text = if (isFilled) "Normal" else "Make Fill",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isFilled) Color.White else GameCtrlPalette.AccentCyan,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }

                        if (sel.id == GameControlId.MACRO_M1 || sel.id == GameControlId.MACRO_M2) {
                            Surface(
                                onClick = { showMacroEditDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                color = GameCtrlPalette.ControlSurface,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(
                                    text = "Edit Macro",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GameCtrlPalette.AccentGlow,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                                )
                            }
                        }

                        if (sel.id != GameControlId.CENTER_HUB) {
                            Surface(
                                onClick = {
                                    onToggleControlVisibility(sel.id)
                                    onSelectControl(null)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = GameCtrlPalette.DangerBg,
                                border = BorderStroke(1.dp, GameCtrlPalette.DangerBorder),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Hide Control",
                                        tint = GameCtrlPalette.DangerRed,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Hide",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = GameCtrlPalette.DangerRed
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Slide-Out Controls Tray (Restore Hidden Buttons & Add M1 / M2 Macros & Extra Triggers)
            androidx.compose.animation.AnimatedVisibility(
                visible = showControlsTray,
                enter = slideInHorizontally(initialOffsetX = { it }),
                exit = slideOutHorizontally(targetOffsetX = { it }),
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Column(
                    modifier = Modifier
                        .width(235.dp)
                        .fillMaxHeight()
                        .background(GameCtrlPalette.CardSlateGlass.copy(alpha = 0.97f))
                        .border(1.dp, GameCtrlPalette.CardHairlineBorder)
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CONTROLS & MACROS",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = GameCtrlPalette.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showControlsTray = false }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Tray",
                                tint = GameCtrlPalette.TextSecondary
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(GameCtrlPalette.ControlRecessed)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Extra Hub Tools",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = GameCtrlPalette.TextPrimary
                                )
                                Text(
                                    text = "Turbo, Gyro, Mouse, Media",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = GameCtrlPalette.AccentGlow
                                )
                            }
                            Switch(
                                checked = state.settings.showExtraHubTools,
                                onCheckedChange = { onToggleExtraHubTools() },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = GameCtrlPalette.AccentIndigo
                                )
                            )
                        }
                        placements.forEach { p ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(GameCtrlPalette.ControlRecessed)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = p.macroLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = GameCtrlPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (p.id.isOptionalExtra) {
                                        Text(
                                            text = if (p.macroCommand.isNotBlank()) "Macro: ${p.macroCommand}" else "Extra control",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = GameCtrlPalette.AccentGlow
                                        )
                                    }
                                }
                                Switch(
                                    checked = p.visible,
                                    onCheckedChange = { onToggleControlVisibility(p.id) },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = GameCtrlPalette.AccentIndigo
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveAsDialog) {
        var name by remember { mutableStateOf("Custom ${state.presets.size}") }
        AlertDialog(
            onDismissRequest = { showSaveAsDialog = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            title = { Text("Save Layout Preset As") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreatePreset(name)
                        showSaveAsDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveAsDialog = false }) { Text("Cancel", color = GameCtrlPalette.TextSecondary) }
            }
        )
    }

    if (showRenameDialog) {
        var name by remember { mutableStateOf(activePreset?.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            title = { Text("Rename Preset") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = GameCtrlPalette.TextPrimary,
                        unfocusedTextColor = GameCtrlPalette.TextPrimary,
                        focusedBorderColor = GameCtrlPalette.AccentIndigo
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenamePreset(name)
                        showRenameDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel", color = GameCtrlPalette.TextSecondary) }
            }
        )
    }

    if (showMacroEditDialog && selectedPlacement != null) {
        var lbl by remember { mutableStateOf(selectedPlacement.macroLabel) }
        var cmd by remember { mutableStateOf(selectedPlacement.macroCommand) }
        AlertDialog(
            onDismissRequest = { showMacroEditDialog = false },
            containerColor = GameCtrlPalette.CardSlateGlass,
            titleContentColor = GameCtrlPalette.TextPrimary,
            title = { Text("Configure Programmable Macro") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lbl,
                        onValueChange = { lbl = it },
                        label = { Text("Button Label") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = GameCtrlPalette.TextPrimary,
                            unfocusedTextColor = GameCtrlPalette.TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = cmd,
                        onValueChange = { cmd = it },
                        label = { Text("Key/Macro (e.g. Win+G, Alt+Tab, R)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = GameCtrlPalette.TextPrimary,
                            unfocusedTextColor = GameCtrlPalette.TextPrimary
                        )
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateSelectedPlacement {
                            it.copy(macroLabel = lbl.ifBlank { it.id.defaultLabel }, macroCommand = cmd)
                        }
                        showMacroEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = GameCtrlPalette.AccentIndigo)
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showMacroEditDialog = false }) { Text("Cancel", color = GameCtrlPalette.TextSecondary) }
            }
        )
    }
}

@Composable
private fun EditorChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    tag: String? = null,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) GameCtrlPalette.AccentIndigo.copy(alpha = 0.25f) else GameCtrlPalette.ControlSurface,
        border = BorderStroke(
            1.dp,
            if (highlighted) GameCtrlPalette.AccentGlow else GameCtrlPalette.ControlHairlineBorder
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = label, tint = GameCtrlPalette.TextPrimary, modifier = Modifier.size(14.dp))
            Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = GameCtrlPalette.TextPrimary)
        }
    }
}

/**
 * Lightweight visual-only preview of each control inside the Layout Editor so dragging is completely smooth.
 */
@Composable
private fun EditorControlPreviewNode(
    placement: ControlPlacement,
    scale: Float,
    state: GameControllerUiState
) {
    val isRacing = state.activePresetId == "racing" || state.settings.gameInputProfile == GameInputProfile.BROWSER_RACING
    val isFighting = state.activePresetId == "fighting" || state.settings.gameInputProfile == GameInputProfile.BROWSER_FIGHTING
    when (placement.id) {
        GameControlId.LT -> if (isRacing) RacingPedalPad(false, 0.5f, scale, {}, {}) else AnalogTriggerPad("LT", "", 0.5f, scale, {}, {})
        GameControlId.LB -> BumperButtonPad("LB", "", scale, {}, {})
        GameControlId.LEFT_STICK -> AnalogThumbstickPad("LS / L3", scale, GameCtrlPalette.AccentIndigo, { _, _ -> }, {}, {})
        GameControlId.DPAD -> if (isRacing) SteeringPaddlePairPad(0, scale, {}, {}) else ChamferedDPadPad(0, scale, {}, {})
        GameControlId.CENTER_HUB -> CenterFrostedHubCluster(state, scale, { _, _, _ -> }, {}, {}, {}, { _, _ -> }, {})
        GameControlId.RB -> BumperButtonPad("RB", "", scale, {}, {})
        GameControlId.RT -> if (isRacing) RacingPedalPad(true, 0.5f, scale, {}, {}) else AnalogTriggerPad("RT", "", 0.5f, scale, {}, {})
        GameControlId.ABXY_CLUSTER -> when {
            isRacing -> RacingActionClusterPad(0, scale, { _, _, _ -> }, {})
            isFighting -> ArcadeFightClusterPad(0, scale, {}, {})
            else -> CrystalAbxyClusterPad(0, scale, {}, {})
        }
        GameControlId.RIGHT_STICK -> AnalogThumbstickPad("RS / R3", scale, GameCtrlPalette.AccentCyan, { _, _ -> }, {}, {})
        GameControlId.MACRO_M1,
        GameControlId.MACRO_M2,
        GameControlId.EXTRA_TRIGGER_L,
        GameControlId.EXTRA_TRIGGER_R -> ProgrammableMacroPad(placement, scale, {})
    }
}
