package com.example.feature.tools.aiphotostudio

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun StudioLayersPanel(
    layers: List<StudioLayer>,
    activeLayerId: String?,
    onSelectLayer: (String) -> Unit,
    onAddTextLayer: (String, Int) -> Unit,
    onAddBackdropColor: (Int) -> Unit,
    onToggleVisibility: (String) -> Unit,
    onToggleLock: (String) -> Unit,
    onUpdateOpacity: (String, Float) -> Unit,
    onUpdateBlendMode: (String, LayerBlendMode) -> Unit,
    onMoveOrder: (String, Int) -> Unit,
    onDeleteLayer: (String) -> Unit
) {
    val colors = LocalAiStudioColors.current
    var showAddTextDialog by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }
    var selectedTextColor by remember { mutableStateOf(AndroidColor.WHITE) }

    val activeLayer = remember(layers, activeLayerId) {
        layers.firstOrNull { it.id == activeLayerId } ?: layers.lastOrNull()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { showAddTextDialog = true },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.accentPink),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("ai_studio_add_text_layer_btn")
            ) {
                Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Text Layer", maxLines = 1)
            }
            OutlinedButton(
                onClick = { onAddBackdropColor(AndroidColor.rgb(20, 24, 38)) },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.accentCyan),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("ai_studio_add_bg_layer_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Backdrop Layer", maxLines = 1)
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 155.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(layers.reversed(), key = { it.id }) { layer ->
                val isSelected = layer.id == activeLayer?.id
                Surface(
                    onClick = { onSelectLayer(layer.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) colors.accentPurple.copy(alpha = 0.18f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (isSelected) colors.accentPurple else colors.border)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onToggleVisibility(layer.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (layer.visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle layer visibility",
                                tint = if (layer.visible) colors.accentCyan else colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = layer.name,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${layer.type.name} • ${(layer.opacity * 100).roundToInt()}% • ${layer.blendMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        IconButton(
                            onClick = { onMoveOrder(layer.id, 1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move layer up", tint = colors.textSecondary, modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { onMoveOrder(layer.id, -1) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move layer down", tint = colors.textSecondary, modifier = Modifier.size(17.dp))
                        }
                        IconButton(
                            onClick = { onToggleLock(layer.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (layer.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = "Lock layer",
                                tint = if (layer.locked) colors.accentWarning else colors.textMuted,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        if (layers.size > 1) {
                            IconButton(
                                onClick = { onDeleteLayer(layer.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete layer", tint = colors.accentError, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
            }
        }

        if (activeLayer != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Opacity", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Slider(
                    value = activeLayer.opacity,
                    onValueChange = { onUpdateOpacity(activeLayer.id, it) },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = colors.accentPink, activeTrackColor = colors.accentPink)
                )
                Text("${(activeLayer.opacity * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(LayerBlendMode.entries) { mode ->
                    val selected = activeLayer.blendMode == mode
                    Surface(
                        onClick = { onUpdateBlendMode(activeLayer.id, mode) },
                        shape = CircleShape,
                        color = if (selected) colors.accentPurple.copy(alpha = 0.25f) else colors.surfaceElevated,
                        border = BorderStroke(1.dp, if (selected) colors.accentPurple else colors.border),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) colors.textPrimary else colors.textSecondary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }

    if (showAddTextDialog) {
        val swatches = listOf(AndroidColor.WHITE, AndroidColor.BLACK, 0xFFFF2E93.toInt(), 0xFF00E5FF.toInt(), 0xFFFFD600.toInt())
        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            containerColor = colors.surface,
            title = { Text("Add Text Layer", color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textDraft,
                        onValueChange = { textDraft = it },
                        label = { Text("Caption or Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        swatches.forEach { argb ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .clickable { selectedTextColor = argb }
                            ) {
                                if (selectedTextColor == argb) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected text color",
                                        tint = if (argb == AndroidColor.BLACK) Color.White else Color.Black,
                                        modifier = Modifier.align(Alignment.Center).size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddTextLayer(textDraft, selectedTextColor)
                        textDraft = ""
                        showAddTextDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accentPink)
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddTextDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun StudioCropRotatePanel(
    crop: CropTransformState,
    onSelectAspect: (AspectRatioPreset) -> Unit,
    onRotate90: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onStraightenChange: (Float) -> Unit,
    onCommitCrop: () -> Unit
) {
    val colors = LocalAiStudioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(AspectRatioPreset.entries) { preset ->
                val selected = crop.aspectPreset == preset
                Surface(
                    onClick = { onSelectAspect(preset) },
                    shape = CircleShape,
                    color = if (selected) colors.accentCyan.copy(alpha = 0.22f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) colors.accentCyan else colors.border),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (selected) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onRotate90,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_studio_rotate90_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("90°")
            }
            OutlinedButton(
                onClick = onFlipH,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_studio_fliph_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Flip H")
            }
            OutlinedButton(
                onClick = onFlipV,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_studio_flipv_btn"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Flip V")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tilt", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Slider(
                value = crop.straightenDegrees,
                onValueChange = onStraightenChange,
                valueRange = -45f..45f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = colors.accentCyan, activeTrackColor = colors.accentCyan)
            )
            Text("${crop.straightenDegrees.roundToInt()}°", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
        }

        Button(
            onClick = onCommitCrop,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("ai_studio_commit_crop_btn"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accentCyan, contentColor = Color.Black)
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Apply Crop & Transform", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun StudioComparePanel(
    compareEnabled: Boolean,
    splitFraction: Float,
    onToggleCompare: () -> Unit,
    onSetSplit: (Float) -> Unit,
    onResetOriginal: () -> Unit
) {
    val colors = LocalAiStudioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onToggleCompare,
                modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_studio_toggle_compare_btn"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (compareEnabled) colors.accentPink else colors.surfaceElevated,
                    contentColor = if (compareEnabled) Color.White else colors.textPrimary
                )
            ) {
                Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (compareEnabled) "Slider Active" else "Enable Before / After")
            }
            OutlinedButton(
                onClick = onResetOriginal,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("ai_studio_reset_original_btn"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, colors.accentWarning)
            ) {
                Icon(Icons.Rounded.Restore, contentDescription = null, tint = colors.accentWarning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset", color = colors.accentWarning)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Split", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Slider(
                value = splitFraction,
                onValueChange = onSetSplit,
                valueRange = 0.05f..0.95f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = colors.accentPink, activeTrackColor = colors.accentPink)
            )
            Text("${(splitFraction * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
        }
    }
}

@Composable
fun StudioExportPanel(
    format: ExportFormat,
    quality: Int,
    scale: Float,
    estimatedKb: Long?,
    onChangeConfig: (ExportFormat?, Int?, Float?) -> Unit,
    onExportToGallery: () -> Unit
) {
    val colors = LocalAiStudioColors.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExportFormat.entries.forEach { fmt ->
                val selected = fmt == format
                Surface(
                    onClick = { onChangeConfig(fmt, null, null) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) colors.accentSuccess.copy(alpha = 0.2f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (selected) colors.accentSuccess else colors.border),
                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize().testTag("ai_studio_fmt_${fmt.extension}")
                ) {
                    Text(
                        text = fmt.extension.uppercase(),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (selected) colors.accentSuccess else colors.textPrimary,
                        modifier = Modifier.padding(vertical = 10.dp).let { it },
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }

        if (format != ExportFormat.PNG) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Quality", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                Slider(
                    value = quality.toFloat(),
                    onValueChange = { onChangeConfig(null, it.roundToInt(), null) },
                    valueRange = 25f..100f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = colors.accentSuccess, activeTrackColor = colors.accentSuccess)
                )
                Text("$quality%", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Resolution", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            listOf(0.5f, 1f, 1.5f, 2f).forEach { mult ->
                val sel = kotlin.math.abs(scale - mult) < 0.05f
                Surface(
                    onClick = { onChangeConfig(null, null, mult) },
                    shape = CircleShape,
                    color = if (sel) colors.accentPurple.copy(alpha = 0.24f) else colors.surfaceElevated,
                    border = BorderStroke(1.dp, if (sel) colors.accentPurple else colors.border),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "${mult}x",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sel) colors.textPrimary else colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (estimatedKb != null) {
                Text(
                    text = "~$estimatedKb KB",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accentCyan
                )
            }
        }

        Button(
            onClick = onExportToGallery,
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("ai_studio_save_gallery_btn"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = colors.accentSuccess, contentColor = Color.White)
        ) {
            Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Save ${format.extension.uppercase()} to Gallery", fontWeight = FontWeight.Bold)
        }
    }
}
