package com.example.feature.tools.aiphotostudio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun AiPhotoStudioWorkspaceScreen(
    state: WorkspaceUiState,
    themeMode: AiStudioThemeMode,
    onBackToHub: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenModelManager: () -> Unit,
    onPickPhoto: () -> Unit,
    onBrowseFiles: () -> Unit,
    onLoadSample: () -> Unit,
    onPickCollage: () -> Unit,
    onPickCustomBackground: () -> Unit,
    onSelectSection: (AiStudioSection) -> Unit,
    onSelectTool: (AiToolId) -> Unit,
    onSelectBottomTab: (WorkspaceBottomTab) -> Unit,
    onIntensityChange: (Float) -> Unit,
    onSecondaryParamChange: (Float) -> Unit,
    onPromptChange: (String) -> Unit,
    onEraserModeChange: (Boolean) -> Unit,
    onAddStroke: (BrushStroke) -> Unit,
    onClearStrokes: () -> Unit,
    onApplyTool: () -> Unit,
    onCancelProcessing: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleCompare: () -> Unit,
    onCompareSplitChange: (Float) -> Unit,
    onResetOriginal: () -> Unit,
    onSelectLayer: (String) -> Unit,
    onAddTextLayer: (String, Int) -> Unit,
    onAddBackdropColor: (Int) -> Unit,
    onToggleLayerVisibility: (String) -> Unit,
    onToggleLayerLock: (String) -> Unit,
    onUpdateLayerOpacity: (String, Float) -> Unit,
    onUpdateLayerBlendMode: (String, LayerBlendMode) -> Unit,
    onMoveLayerOrder: (String, Int) -> Unit,
    onDeleteLayer: (String) -> Unit,
    onCropAspect: (AspectRatioPreset) -> Unit,
    onRotate90: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onStraightenChange: (Float) -> Unit,
    onCommitCrop: () -> Unit,
    onExportConfigChange: (ExportFormat?, Int?, Float?) -> Unit,
    onExportToGallery: () -> Unit,
    onClearMessages: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiStudioColors.current
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var brushPaintActive by remember(state.activeTool) {
        mutableStateOf(state.activeTool.requiresMaskBrush)
    }

    val toolSections = remember {
        AiStudioSection.entries.filter { it != AiStudioSection.AI_MODEL_MANAGER }
    }
    val currentSectionTools = remember(state.selectedSection) {
        AiToolId.forSection(state.selectedSection)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxSize()
            ) {
                // Top Workspace Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBackToHub,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_back_btn")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to Studio Hub", tint = colors.textPrimary)
                        }
                        IconButton(
                            onClick = onUndo,
                            enabled = state.canUndo && !state.isProcessing,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_undo_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                tint = if (state.canUndo) colors.textPrimary else colors.textMuted
                            )
                        }
                        IconButton(
                            onClick = onRedo,
                            enabled = state.canRedo && !state.isProcessing,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_redo_btn")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                                tint = if (state.canRedo) colors.textPrimary else colors.textMuted
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = onToggleCompare,
                            enabled = state.originalBitmap != null,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_compare_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Compare,
                                contentDescription = "Toggle Before and After comparison",
                                tint = when {
                                    state.originalBitmap == null -> colors.textMuted
                                    state.compareEnabled -> colors.accentPink
                                    else -> colors.textPrimary
                                }
                            )
                        }
                        IconButton(
                            onClick = onPickPhoto,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_open_photo_btn")
                        ) {
                            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Open Photo", tint = colors.textPrimary)
                        }
                        IconButton(
                            onClick = onToggleTheme,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_theme_btn")
                        ) {
                            Icon(
                                imageVector = if (themeMode == AiStudioThemeMode.DARK) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Switch Theme",
                                tint = colors.textPrimary
                            )
                        }
                        IconButton(
                            onClick = onOpenModelManager,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_models_btn")
                        ) {
                            Icon(Icons.Rounded.Downloading, contentDescription = "AI Models", tint = colors.accentCyan)
                        }
                        Surface(
                            onClick = { onSelectBottomTab(WorkspaceBottomTab.EXPORT) },
                            shape = CircleShape,
                            color = colors.accentPink,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(end = 6.dp)
                                .testTag("ai_workspace_export_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Text("Save", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                            }
                        }
                    }
                }

                // Engine Telemetry & Toast Banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.activeEngineLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.accentCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (zoomScale > 1.02f) {
                        Text(
                            text = "${(zoomScale * 100).roundToInt()}% • Reset",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = colors.accentPink,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    } else if (!state.lastResultNote.isNullOrBlank()) {
                        Text(
                            text = state.lastResultNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }

                // Interactive Full-Screen Preview Canvas
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(colors.canvasBackground)
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    val previewBmp = state.previewBitmap?.takeUnless { it.isRecycled }
                    val originalBmp = state.originalBitmap?.takeUnless { it.isRecycled }

                    if (previewBmp == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            StudioGradientIconBadge(
                                icon = state.activeTool.icon,
                                startColor = state.activeTool.accentStart,
                                endColor = state.activeTool.accentEnd,
                                size = 64.dp,
                                iconSize = 32.dp,
                                cornerRadius = 20.dp
                            )
                            Text(
                                text = if (state.activeTool == AiToolId.AI_TEXT_TO_IMAGE) {
                                    "Enter a prompt below and tap Apply to generate"
                                } else {
                                    "Pick a photo to launch ${state.activeTool.displayName}"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary
                            )
                            if (state.activeTool != AiToolId.AI_TEXT_TO_IMAGE) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onPickPhoto,
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.accentPink),
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_empty_pick_btn")
                                    ) {
                                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text("Gallery")
                                    }
                                    OutlinedButton(
                                        onClick = onBrowseFiles,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, colors.border),
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_empty_files_btn")
                                    ) {
                                        Text("Files", color = colors.textPrimary)
                                    }
                                    OutlinedButton(
                                        onClick = onLoadSample,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, colors.accentCyan),
                                        modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_workspace_empty_sample_btn")
                                    ) {
                                        Text("Sample", color = colors.accentCyan)
                                    }
                                }
                            }
                        }
                    } else {
                        val activeStrokePoints = remember { mutableStateListOf<BrushPoint>() }

                        // Cached checkerboard background so progress ticks never redraw hundreds of rects on recomposition
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithCache {
                                    val cell = 24.dp.toPx()
                                    val cols = (size.width / cell).toInt() + 1
                                    val rows = (size.height / cell).toInt() + 1
                                    val colA = colors.checkerboardA
                                    val colB = colors.checkerboardB
                                    onDrawBehind {
                                        drawRect(color = colA)
                                        for (r in 0..rows) {
                                            val startCol = if (r % 2 == 0) 1 else 0
                                            for (c in startCol..cols step 2) {
                                                drawRect(
                                                    color = colB,
                                                    topLeft = Offset(c * cell, r * cell),
                                                    size = Size(cell, cell)
                                                )
                                            }
                                        }
                                    }
                                }
                        )

                        val gestureModifier = when {
                            state.compareEnabled && originalBmp != null -> Modifier
                            brushPaintActive && state.bottomTab == WorkspaceBottomTab.TOOLS -> {
                                Modifier.pointerInput(state.brushRadiusNorm, state.isEraserMode) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            activeStrokePoints.clear()
                                            activeStrokePoints.add(
                                                BrushPoint(
                                                    (start.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                    (start.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            activeStrokePoints.add(
                                                BrushPoint(
                                                    (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                                                    (change.position.y / size.height.toFloat()).coerceIn(0f, 1f)
                                                )
                                            )
                                        },
                                        onDragEnd = {
                                            if (activeStrokePoints.isNotEmpty()) {
                                                onAddStroke(
                                                    BrushStroke(
                                                        points = activeStrokePoints.toList(),
                                                        radiusNorm = state.brushRadiusNorm,
                                                        isEraser = state.isEraserMode
                                                    )
                                                )
                                            }
                                            activeStrokePoints.clear()
                                        }
                                    )
                                }
                            }
                            else -> {
                                Modifier.pointerInput(Unit) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        val nextZoom = (zoomScale * zoom).coerceIn(1f, 5f)
                                        zoomScale = nextZoom
                                        panOffset = if (nextZoom <= 1.01f) Offset.Zero else panOffset + pan
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                                .then(gestureModifier),
                            contentAlignment = Alignment.Center
                        ) {
                            BeforeAfterComparisonSlider(
                                originalBitmap = originalBmp,
                                editedBitmap = previewBmp,
                                compareEnabled = state.compareEnabled,
                                splitFraction = state.compareSplitFraction,
                                onSplitChange = onCompareSplitChange,
                                imageModifier = Modifier.graphicsLayer {
                                    if (state.bottomTab == WorkspaceBottomTab.CROP) {
                                        rotationZ = (state.cropState.rotationQuarterTurns * 90f) + state.cropState.straightenDegrees
                                        scaleX = if (state.cropState.flipHorizontal) -1f else 1f
                                        scaleY = if (state.cropState.flipVertical) -1f else 1f
                                    }
                                }
                            )

                            // Brush mask strokes overlay
                            if (state.maskStrokes.isNotEmpty() || activeStrokePoints.isNotEmpty()) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val minDim = min(size.width, size.height)
                                    fun drawStroke(points: List<BrushPoint>, radiusNorm: Float, eraser: Boolean) {
                                        if (points.isEmpty()) return
                                        val strokePx = (radiusNorm * minDim * 2f).coerceAtLeast(8f)
                                        val color = if (eraser) Color(0x8822D3EE) else Color(0x99FF2E93)
                                        if (points.size == 1) {
                                            drawCircle(color, strokePx * 0.5f, Offset(points[0].x * size.width, points[0].y * size.height))
                                        } else {
                                            val path = Path().apply {
                                                moveTo(points[0].x * size.width, points[0].y * size.height)
                                                for (i in 1 until points.size) {
                                                    lineTo(points[i].x * size.width, points[i].y * size.height)
                                                }
                                            }
                                            drawPath(
                                                path = path,
                                                color = color,
                                                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                            )
                                        }
                                    }
                                    state.maskStrokes.forEach { drawStroke(it.points, it.radiusNorm, it.isEraser) }
                                    drawStroke(activeStrokePoints, state.brushRadiusNorm, state.isEraserMode)
                                }
                            }

                            // Crop Frame Grid Overlay
                            if (state.bottomTab == WorkspaceBottomTab.CROP) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val l = state.cropState.leftNorm * size.width
                                    val t = state.cropState.topNorm * size.height
                                    val r = state.cropState.rightNorm * size.width
                                    val b = state.cropState.bottomNorm * size.height
                                    drawRect(
                                        color = colors.accentCyan,
                                        topLeft = Offset(l, t),
                                        size = Size(r - l, b - t),
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                }
                            }
                        }

                        // Subtle floating Before/After pill when edits exist
                        if (originalBmp != null && state.canUndo) {
                            Surface(
                                onClick = onToggleCompare,
                                shape = CircleShape,
                                color = colors.surface.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, if (state.compareEnabled) colors.accentPink else colors.border),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_workspace_floating_compare_chip")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Compare,
                                        contentDescription = null,
                                        tint = if (state.compareEnabled) colors.accentPink else colors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (state.compareEnabled) "Before / After On" else "Compare",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }

                        // Paint vs Pan toggle pill for mask tools
                        if (state.activeTool.requiresMaskBrush && state.bottomTab == WorkspaceBottomTab.TOOLS) {
                            Surface(
                                onClick = { brushPaintActive = !brushPaintActive },
                                shape = CircleShape,
                                color = colors.surface.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, if (brushPaintActive) colors.accentPink else colors.accentCyan),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .minimumInteractiveComponentSize()
                                    .testTag("ai_workspace_paint_pan_toggle")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (brushPaintActive) Icons.Rounded.Brush else Icons.Rounded.PanTool,
                                        contentDescription = null,
                                        tint = if (brushPaintActive) colors.accentPink else colors.accentCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (brushPaintActive) "Brush Mode" else "Pan/Zoom",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                    }

                    // Error or Saved Banner Overlay
                    val bannerText = state.errorMessage ?: state.savedGalleryMessage
                    val isErr = state.errorMessage != null
                    androidx.compose.animation.AnimatedVisibility(
                        visible = bannerText != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(10.dp)
                    ) {
                        if (bannerText != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isErr) colors.accentError else colors.accentSuccess,
                                shadowElevation = 4.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = bannerText,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    IconButton(
                                        onClick = onClearMessages,
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Async Progress Overlay with Live % Readout & Cancel
                    val animatedProgress by animateFloatAsState(
                        targetValue = state.processingProgress.coerceIn(0.01f, 1f),
                        animationSpec = tween(durationMillis = 80),
                        label = "ai_tool_progress"
                    )
                    val progressPercent = (animatedProgress * 100f).roundToInt().coerceIn(0, 100)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = state.isProcessing,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = colors.surface.copy(alpha = 0.96f),
                            border = BorderStroke(1.2.dp, colors.accentPink.copy(alpha = 0.85f)),
                            shadowElevation = 10.dp,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .padding(horizontal = 22.dp, vertical = 18.dp)
                                    .widthIn(min = 220.dp, max = 290.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.size(62.dp)
                                ) {
                                    CircularProgressIndicator(
                                        progress = { animatedProgress },
                                        color = colors.accentPink,
                                        trackColor = colors.surfaceElevated,
                                        strokeWidth = 5.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Text(
                                        text = "$progressPercent%",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 15.sp
                                        ),
                                        color = colors.textPrimary,
                                        modifier = Modifier.testTag("ai_workspace_progress_pct")
                                    )
                                }
                                Text(
                                    text = state.processingStatus.ifBlank { "Processing..." },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = colors.accentPink,
                                    trackColor = colors.surfaceElevated
                                )
                                TextButton(
                                    onClick = onCancelProcessing,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_workspace_cancel_job_btn")
                                ) {
                                    Text("Cancel", color = colors.accentError, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Bottom Editing Drawer & Workspace Navigation
                Surface(
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (state.bottomTab) {
                            WorkspaceBottomTab.TOOLS -> {
                                // Horizontal Tool Categories
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.testTag("ai_workspace_categories_row")
                                ) {
                                    items(toolSections, key = { it.id }) { sec ->
                                        val selected = sec == state.selectedSection
                                        Surface(
                                            onClick = { onSelectSection(sec) },
                                            shape = CircleShape,
                                            color = if (selected) sec.accentStart.copy(alpha = 0.22f) else colors.surfaceElevated,
                                            border = BorderStroke(1.dp, if (selected) sec.accentStart else colors.border),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Text(
                                                text = sec.title,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) colors.textPrimary else colors.textSecondary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }

                                // Horizontal Colorful Tool Strip within active category
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.testTag("ai_workspace_tools_row")
                                ) {
                                    items(currentSectionTools, key = { it.name }) { tool ->
                                        val selected = tool == state.activeTool
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(if (selected) tool.accentStart.copy(alpha = 0.14f) else Color.Transparent)
                                                .clickable { onSelectTool(tool) }
                                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                                .testTag("ai_workspace_tool_${tool.name.lowercase()}")
                                        ) {
                                            StudioGradientIconBadge(
                                                icon = tool.icon,
                                                startColor = tool.accentStart,
                                                endColor = tool.accentEnd,
                                                size = 40.dp,
                                                iconSize = 20.dp,
                                                cornerRadius = 13.dp
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = tool.shortLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontSize = 11.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                                ),
                                                color = if (selected) colors.textPrimary else colors.textSecondary,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                // Contextual Controls for active tool
                                if (state.activeTool.requiresPrompt) {
                                    OutlinedTextField(
                                        value = state.promptText,
                                        onValueChange = onPromptChange,
                                        label = {
                                            Text(
                                                if (state.activeTool == AiToolId.AI_TEXT_TO_IMAGE) {
                                                    "Backdrop prompt (e.g. Neon mountains sunset)"
                                                } else {
                                                    "Style prompt (cyberpunk, sketch, anime, noir, warm)"
                                                }
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("ai_workspace_prompt_input")
                                    )
                                }

                                if (state.activeTool.requiresMaskBrush) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { onEraserModeChange(false) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, if (!state.isEraserMode) colors.accentPink else colors.border),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Brush")
                                        }
                                        OutlinedButton(
                                            onClick = { onEraserModeChange(true) },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, if (state.isEraserMode) colors.accentCyan else colors.border),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Erase Mask")
                                        }
                                        TextButton(
                                            onClick = onClearStrokes,
                                            enabled = state.maskStrokes.isNotEmpty(),
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) { Text("Clear (${state.maskStrokes.size})") }
                                    }
                                }

                                if (state.activeTool == AiToolId.AI_BACKGROUND_CHANGER || state.activeTool == AiToolId.AI_PHOTO_COLLAGE) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (state.activeTool == AiToolId.AI_BACKGROUND_CHANGER) {
                                            OutlinedButton(
                                                onClick = onPickCustomBackground,
                                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_workspace_pick_bg_btn"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Custom BG Photo")
                                            }
                                        }
                                        if (state.activeTool == AiToolId.AI_PHOTO_COLLAGE) {
                                            OutlinedButton(
                                                onClick = onPickCollage,
                                                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_workspace_pick_collage_btn"),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Rounded.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Pick Photos (2-4)")
                                            }
                                        }
                                    }
                                }

                                if (state.activeTool.hasIntensitySlider) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Intensity",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.textSecondary,
                                            modifier = Modifier.width(64.dp)
                                        )
                                        Slider(
                                            value = state.intensity,
                                            onValueChange = onIntensityChange,
                                            modifier = Modifier.weight(1f),
                                            colors = SliderDefaults.colors(
                                                thumbColor = state.activeTool.accentStart,
                                                activeTrackColor = state.activeTool.accentStart
                                            )
                                        )
                                        Text(
                                            text = "${(state.intensity * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }
                                }

                                state.activeTool.secondaryParamLabel?.let { secLabel ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = secLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colors.textSecondary,
                                            modifier = Modifier.width(78.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Slider(
                                            value = state.secondaryParam,
                                            onValueChange = onSecondaryParamChange,
                                            modifier = Modifier.weight(1f),
                                            colors = SliderDefaults.colors(
                                                thumbColor = state.activeTool.accentEnd,
                                                activeTrackColor = state.activeTool.accentEnd
                                            )
                                        )
                                        Text(
                                            text = "${(state.secondaryParam * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.textPrimary,
                                            modifier = Modifier.width(38.dp)
                                        )
                                    }
                                }

                                if (state.activeTool != AiToolId.AI_PHOTO_SHOP) {
                                    Button(
                                        onClick = onApplyTool,
                                        enabled = !state.isProcessing,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("ai_workspace_apply_btn"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = state.activeTool.accentStart,
                                            contentColor = Color.White
                                        )
                                    ) {
                                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Apply ${state.activeTool.displayName}", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            WorkspaceBottomTab.LAYERS -> StudioLayersPanel(
                                layers = state.layers,
                                activeLayerId = state.activeLayerId,
                                onSelectLayer = onSelectLayer,
                                onAddTextLayer = onAddTextLayer,
                                onAddBackdropColor = onAddBackdropColor,
                                onToggleVisibility = onToggleLayerVisibility,
                                onToggleLock = onToggleLayerLock,
                                onUpdateOpacity = onUpdateLayerOpacity,
                                onUpdateBlendMode = onUpdateLayerBlendMode,
                                onMoveOrder = onMoveLayerOrder,
                                onDeleteLayer = onDeleteLayer
                            )

                            WorkspaceBottomTab.CROP -> StudioCropRotatePanel(
                                crop = state.cropState,
                                onSelectAspect = onCropAspect,
                                onRotate90 = onRotate90,
                                onFlipH = onFlipH,
                                onFlipV = onFlipV,
                                onStraightenChange = onStraightenChange,
                                onCommitCrop = onCommitCrop
                            )

                            WorkspaceBottomTab.COMPARE -> StudioComparePanel(
                                compareEnabled = state.compareEnabled,
                                splitFraction = state.compareSplitFraction,
                                onToggleCompare = onToggleCompare,
                                onSetSplit = onCompareSplitChange,
                                onResetOriginal = onResetOriginal
                            )

                            WorkspaceBottomTab.EXPORT -> StudioExportPanel(
                                format = state.exportFormat,
                                quality = state.exportQuality,
                                scale = state.exportScale,
                                estimatedKb = state.estimatedExportKb,
                                onChangeConfig = onExportConfigChange,
                                onExportToGallery = onExportToGallery
                            )
                        }

                        // Workspace Bottom Mode Switcher (Tools, Layers, Crop, Compare, Export)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceElevated)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            val tabs = listOf(
                                WorkspaceBottomTab.TOOLS to Icons.Rounded.Tune,
                                WorkspaceBottomTab.LAYERS to Icons.Rounded.Layers,
                                WorkspaceBottomTab.CROP to Icons.Rounded.Crop,
                                WorkspaceBottomTab.COMPARE to Icons.Rounded.Compare,
                                WorkspaceBottomTab.EXPORT to Icons.Rounded.SaveAlt
                            )
                            tabs.forEach { (tab, icon) ->
                                val selected = tab == state.bottomTab
                                Surface(
                                    onClick = { onSelectBottomTab(tab) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) colors.accentPink.copy(alpha = 0.2f) else Color.Transparent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("ai_workspace_tab_${tab.name.lowercase()}")
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier.padding(vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = tab.label,
                                            tint = if (selected) colors.accentPink else colors.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) colors.accentPink else colors.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
