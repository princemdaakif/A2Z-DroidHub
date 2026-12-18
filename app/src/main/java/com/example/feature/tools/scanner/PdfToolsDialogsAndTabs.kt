package com.example.feature.tools.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAs
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfToolWorkflowView(
    tool: PdfToolId,
    ui: PdfToolkitUiState,
    viewModel: ScannerPdfViewModel,
    onLaunchScanner: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showSignaturePad by remember { mutableStateOf(false) }

    val singleDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.setPickedUris(listOf(uri))
    }
    val multiDocPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addPickedUris(uris)
    }
    val multiImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        if (uris.isNotEmpty()) viewModel.addPickedUris(uris)
    }
    val auxImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            when (tool) {
                PdfToolId.INSERT_IMAGES -> viewModel.updateInsertImageOptions { it.copy(imageUri = uri) }
                PdfToolId.WATERMARK_PDF -> viewModel.updateWatermarkOptions { it.copy(logoUri = uri) }
                PdfToolId.ID_CARD_SCAN -> viewModel.setIdBackUri(uri)
                else -> Unit
            }
        }
    }
    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ui.lastResult?.mimeType ?: "application/pdf")
    ) { targetUri ->
        if (targetUri != null) viewModel.saveResultAs(targetUri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("pdf_tool_workflow_${tool.key}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header card with Back + Quality Badge
        item(key = "wf_header") {
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("pdf_workflow_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to toolkit")
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(tool.title, style = DsType.sectionTitle, fontWeight = FontWeight.SemiBold)
                            SubtleStatusChip(tool.quality.label)
                        }
                        Text(tool.subtitle, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (tool.quality == ToolQualityBadge.BASIC) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tool.quality.explanation,
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        // Step 1: Pick files
        item(key = "wf_pick") {
            DsSurfaceCard {
                Text("1. Select file(s)", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            if (tool == PdfToolId.JPG_TO_PDF || tool == PdfToolId.RESIZE_JPG || tool == PdfToolId.ID_CARD_SCAN) {
                                multiImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            } else if (tool.allowMultipleFiles) {
                                multiDocPicker.launch(tool.acceptedMimeTypes.toTypedArray())
                            } else {
                                singleDocPicker.launch(tool.acceptedMimeTypes.toTypedArray())
                            }
                        },
                        modifier = Modifier.weight(1f).testTag("pdf_workflow_pick_btn")
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (ui.pickedUris.isEmpty()) "Pick file" else "Change / Add (${ui.pickedUris.size})")
                    }
                    if (tool == PdfToolId.JPG_TO_PDF || tool == PdfToolId.SCAN_DOCUMENT) {
                        OutlinedButton(onClick = onLaunchScanner) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (ui.pickedNames.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    ui.pickedNames.forEachIndexed { idx, name ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${idx + 1}. $name",
                                style = DsType.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (tool.allowMultipleFiles && ui.pickedNames.size > 1) {
                                IconButton(onClick = { viewModel.movePickedFile(idx, -1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.movePickedFile(idx, 1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(16.dp))
                                }
                            }
                            IconButton(onClick = { viewModel.removePickedFile(idx) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Step 2: Live preview thumbnails (for PDF page tools)
        if (ui.isLoadingPreview || ui.previewPages.isNotEmpty()) {
            item(key = "wf_preview") {
                DsSurfaceCard {
                    Text(
                        if (ui.totalPageCount > 0) "Preview (${ui.totalPageCount} pages)" else "Loading preview…",
                        style = DsType.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    if (ui.isLoadingPreview) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Rendering thumbnails offline…", style = DsType.bodySmall)
                        }
                    } else {
                        val selectable = tool == PdfToolId.DELETE_PAGES || tool == PdfToolId.SPLIT_PDF || tool == PdfToolId.ROTATE_PDF
                        val reorderable = tool == PdfToolId.REORDER_PAGES
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(
                                items = ui.previewPages,
                                key = { pos, page -> "pdf_prev_${pos}_${page.pageIndex}" }
                            ) { pos, page ->
                                val selected = page.pageIndex in ui.selectedPageIndices
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(96.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable(enabled = selectable) { viewModel.toggleSelectedPage(page.pageIndex) }
                                        .padding(6.dp)
                                ) {
                                    page.thumbnail?.let { bmp ->
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${page.pageIndex + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.height(100.dp).fillMaxWidth()
                                        )
                                    }
                                    Text(
                                        "P.${page.pageIndex + 1}" + if (selected) " ✓" else "",
                                        style = DsType.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (reorderable) {
                                        Row {
                                            IconButton(onClick = { viewModel.movePreviewPage(pos, -1) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move left", modifier = Modifier.size(14.dp))
                                            }
                                            IconButton(onClick = { viewModel.movePreviewPage(pos, 1) }, modifier = Modifier.size(28.dp)) {
                                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move right", modifier = Modifier.size(14.dp))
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

        // Step 3: Tool-specific Options
        item(key = "wf_options") {
            ToolOptionsCard(
                tool = tool,
                ui = ui,
                viewModel = viewModel,
                onPickAuxImage = {
                    auxImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onOpenSignaturePad = { showSignaturePad = true }
            )
        }

        // Step 4: Run / Processing Ring with Named Steps + Cancel
        item(key = "wf_action") {
            if (ui.isProcessing) {
                DsSurfaceCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val frac = ui.progress.progressFraction
                        if (frac != null) {
                            CircularProgressIndicator(progress = { frac.coerceIn(0.05f, 1f) }, modifier = Modifier.size(44.dp))
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(44.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(ui.progress.stepLabel.ifBlank { "Working offline…" }, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            if (ui.progress.detail.isNotBlank()) {
                                Text(ui.progress.detail, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        OutlinedButton(onClick = viewModel::cancelActiveJob, modifier = Modifier.testTag("pdf_workflow_cancel_btn")) {
                            Text("Cancel")
                        }
                    }
                }
            } else {
                Button(
                    onClick = viewModel::runActiveTool,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("pdf_workflow_run_btn")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Run ${tool.shortTitle}")
                }
            }
        }

        // Plain-language Error Card + Retry
        ui.lastError?.let { err ->
            item(key = "wf_error") {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Text(err.title, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(err.message, style = DsType.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    if (err.recoverable) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = viewModel::runActiveTool) { Text("Retry") }
                    }
                }
            }
        }

        // Step 5: Result Card (Before/After size, Warnings, Open / Share / Save As / Use in another tool)
        ui.lastResult?.let { result ->
            item(key = "wf_result") {
                DsSurfaceCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(result.displayName, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Before: ${formatFileSizeBytes(result.beforeBytes)}  →  After: ${formatFileSizeBytes(result.afterBytes)} · ${result.pageCount} page(s)",
                                style = DsType.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (result.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        result.warnings.forEach { w ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                                Text(w, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (!result.extractedText.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                result.extractedText.take(600),
                                style = DsType.bodySmall,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.openUri(result.uri, result.mimeType) }, modifier = Modifier.testTag("pdf_result_open_btn")) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                        FilledTonalButton(onClick = { viewModel.shareResult(result) }, modifier = Modifier.testTag("pdf_result_share_btn")) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share")
                        }
                        OutlinedButton(onClick = { saveAsLauncher.launch(result.displayName) }, modifier = Modifier.testTag("pdf_result_save_as_btn")) {
                            Icon(Icons.Rounded.SaveAs, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save as")
                        }
                    }
                    if (result.isPdfOutput) {
                        Spacer(Modifier.height(8.dp))
                        Text("Use in another tool", style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(
                                PdfToolId.COMPRESS_PDF,
                                PdfToolId.PROTECT_PDF,
                                PdfToolId.WATERMARK_PDF,
                                PdfToolId.SIGN_PDF,
                                PdfToolId.SPLIT_PDF
                            ).filter { it != tool }.forEach { nextTool ->
                                FilterChip(
                                    selected = false,
                                    onClick = { viewModel.openToolWithInput(nextTool, listOf(result.uri)) },
                                    label = { Text(nextTool.shortTitle) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSignaturePad) {
        SignatureDrawDialog(
            onSave = { bmp ->
                viewModel.setSignatureBitmap(bmp)
                showSignaturePad = false
            },
            onDismiss = { showSignaturePad = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ToolOptionsCard(
    tool: PdfToolId,
    ui: PdfToolkitUiState,
    viewModel: ScannerPdfViewModel,
    onPickAuxImage: () -> Unit,
    onOpenSignaturePad: () -> Unit
) {
    DsSurfaceCard {
        Text("2. Options", style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        when (tool) {
            PdfToolId.SPLIT_PDF -> {
                OutlinedTextField(
                    value = ui.splitRangeText,
                    onValueChange = viewModel::setSplitRangeText,
                    label = { Text("Page range (e.g. 1-3, 5) or tap pages above") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            PdfToolId.ROTATE_PDF -> {
                Text("Angle (tap thumbnails above to limit pages, or leave blank for all):", style = DsType.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RotateAngle.entries.forEach { a ->
                        FilterChip(selected = ui.rotateAngle == a, onClick = { viewModel.setRotateAngle(a) }, label = { Text(a.label) })
                    }
                }
            }
            PdfToolId.DELETE_PAGES -> {
                Text("Selected to delete: ${ui.selectedPageIndices.size} page(s). Tap thumbnails above.", style = DsType.bodySmall)
            }
            PdfToolId.REORDER_PAGES -> {
                Text("Use the arrows under each thumbnail above to rearrange page order.", style = DsType.bodySmall)
            }
            PdfToolId.INSERT_IMAGES -> {
                Button(onClick = onPickAuxImage) {
                    Text(if (ui.insertImageOptions.imageUri == null) "Pick image to insert" else "Image selected (Change)")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = ui.insertImageOptions.targetPageOneBased.toString(),
                    onValueChange = { v -> viewModel.updateInsertImageOptions { it.copy(targetPageOneBased = v.toIntOrNull()?.coerceAtLeast(1) ?: 1) } },
                    label = { Text("Target page number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(OverlayPosition.CENTER, OverlayPosition.TOP_LEFT, OverlayPosition.TOP_RIGHT, OverlayPosition.BOTTOM_LEFT, OverlayPosition.BOTTOM_RIGHT).forEach { pos ->
                        FilterChip(
                            selected = ui.insertImageOptions.position == pos,
                            onClick = { viewModel.updateInsertImageOptions { it.copy(position = pos) } },
                            label = { Text(pos.label) }
                        )
                    }
                }
                Text("Width: ${ui.insertImageOptions.sizePercent}%", style = DsType.labelSmall)
                Slider(
                    value = ui.insertImageOptions.sizePercent.toFloat(),
                    onValueChange = { v -> viewModel.updateInsertImageOptions { it.copy(sizePercent = v.toInt()) } },
                    valueRange = 15f..90f
                )
            }
            PdfToolId.JPG_TO_PDF -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PageSizePreset.entries.forEach { p ->
                        FilterChip(selected = ui.pageSizePreset == p, onClick = { viewModel.setPageSizePreset(p) }, label = { Text(p.label) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfMarginPreset.entries.forEach { m ->
                        FilterChip(selected = ui.marginPreset == m, onClick = { viewModel.setMarginPreset(m) }, label = { Text(m.label) })
                    }
                }
                Text("JPEG quality: ${ui.jpegQuality}%", style = DsType.labelSmall)
                Slider(value = ui.jpegQuality.toFloat(), onValueChange = { viewModel.setJpegQuality(it.toInt()) }, valueRange = 50f..100f)
            }
            PdfToolId.TEXT_TO_PDF -> {
                OutlinedTextField(
                    value = ui.textOptions.text,
                    onValueChange = { v -> viewModel.updateTextOptions { it.copy(text = v) } },
                    label = { Text("Text content (or pick .txt above)") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("Font (10 offline fonts):", style = DsType.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextToPdfFont.entries.forEach { f ->
                        FilterChip(
                            selected = ui.textOptions.font == f,
                            onClick = { viewModel.updateTextOptions { it.copy(font = f) } },
                            label = { Text(f.label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextAlignment.entries.forEach { al ->
                        FilterChip(
                            selected = ui.textOptions.alignment == al,
                            onClick = { viewModel.updateTextOptions { it.copy(alignment = al) } },
                            label = { Text(al.label) }
                        )
                    }
                }
                Text("Font size: ${ui.textOptions.fontSizeSp.toInt()} pt · Spacing: ${"%.2f".format(ui.textOptions.lineSpacingMultiplier)}x", style = DsType.labelSmall)
                Slider(value = ui.textOptions.fontSizeSp, onValueChange = { v -> viewModel.updateTextOptions { it.copy(fontSizeSp = v) } }, valueRange = 9f..24f)
                Slider(value = ui.textOptions.lineSpacingMultiplier, onValueChange = { v -> viewModel.updateTextOptions { it.copy(lineSpacingMultiplier = v) } }, valueRange = 1.0f..2.2f)
            }
            PdfToolId.PDF_TO_JPG -> {
                Text("Resolution (DPI):", style = DsType.labelSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(72, 150, 200, 300).forEach { dpi ->
                        FilterChip(selected = ui.pdfToJpgDpi == dpi, onClick = { viewModel.setPdfToJpgDpi(dpi) }, label = { Text("$dpi DPI") })
                    }
                }
                Text("JPEG quality: ${ui.jpegQuality}%", style = DsType.labelSmall)
                Slider(value = ui.jpegQuality.toFloat(), onValueChange = { viewModel.setJpegQuality(it.toInt()) }, valueRange = 50f..100f)
            }
            PdfToolId.PDF_TO_WORD -> {
                PdfToWordMode.entries.forEach { m ->
                    FilterChip(selected = ui.pdfToWordMode == m, onClick = { viewModel.setPdfToWordMode(m) }, label = { Text(m.label) })
                    Text(m.description, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                }
            }
            PdfToolId.PDF_TO_PPT -> {
                PdfToPptMode.entries.forEach { m ->
                    FilterChip(selected = ui.pdfToPptMode == m, onClick = { viewModel.setPdfToPptMode(m) }, label = { Text(m.label) })
                    Text(m.description, style = DsType.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                }
            }
            PdfToolId.COMPRESS_PDF -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompressPreset.entries.forEach { p ->
                        FilterChip(selected = ui.compressPreset == p, onClick = { viewModel.setCompressPreset(p) }, label = { Text("${p.label} · ${p.dpi} DPI") })
                    }
                }
            }
            PdfToolId.PROTECT_PDF -> {
                OutlinedTextField(
                    value = ui.protectOptions.openPassword,
                    onValueChange = { v -> viewModel.updateProtectOptions { it.copy(openPassword = v) } },
                    label = { Text("Open password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = ui.protectOptions.allowPrinting, onCheckedChange = { v -> viewModel.updateProtectOptions { it.copy(allowPrinting = v) } })
                    Text("Allow printing", style = DsType.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = ui.protectOptions.allowEditing, onCheckedChange = { v -> viewModel.updateProtectOptions { it.copy(allowEditing = v) } })
                    Text("Allow editing", style = DsType.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = ui.protectOptions.allowCopying, onCheckedChange = { v -> viewModel.updateProtectOptions { it.copy(allowCopying = v) } })
                    Text("Allow copying text", style = DsType.bodySmall)
                }
            }
            PdfToolId.UNLOCK_PDF -> {
                OutlinedTextField(
                    value = ui.unlockPassword,
                    onValueChange = viewModel::setUnlockPassword,
                    label = { Text("Current PDF password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            PdfToolId.WATERMARK_PDF -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !ui.watermarkOptions.isLogoMode, onClick = { viewModel.updateWatermarkOptions { it.copy(isLogoMode = false) } }, label = { Text("Text") })
                    FilterChip(selected = ui.watermarkOptions.isLogoMode, onClick = { viewModel.updateWatermarkOptions { it.copy(isLogoMode = true) } }, label = { Text("Logo image") })
                }
                Spacer(Modifier.height(6.dp))
                if (ui.watermarkOptions.isLogoMode) {
                    Button(onClick = onPickAuxImage) {
                        Text(if (ui.watermarkOptions.logoUri == null) "Pick logo image" else "Logo picked (Change)")
                    }
                } else {
                    OutlinedTextField(
                        value = ui.watermarkOptions.text,
                        onValueChange = { v -> viewModel.updateWatermarkOptions { it.copy(text = v) } },
                        label = { Text("Watermark text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OverlayPosition.entries.forEach { p ->
                        FilterChip(selected = ui.watermarkOptions.position == p, onClick = { viewModel.updateWatermarkOptions { it.copy(position = p) } }, label = { Text(p.label) })
                    }
                }
                Text("Size: ${ui.watermarkOptions.sizePercent} · Opacity: ${ui.watermarkOptions.opacityPercent}%", style = DsType.labelSmall)
                Slider(value = ui.watermarkOptions.sizePercent.toFloat(), onValueChange = { v -> viewModel.updateWatermarkOptions { it.copy(sizePercent = v.toInt()) } }, valueRange = 14f..80f)
                Slider(value = ui.watermarkOptions.opacityPercent.toFloat(), onValueChange = { v -> viewModel.updateWatermarkOptions { it.copy(opacityPercent = v.toInt()) } }, valueRange = 10f..95f)
                OutlinedTextField(
                    value = ui.watermarkOptions.pageRange,
                    onValueChange = { v -> viewModel.updateWatermarkOptions { it.copy(pageRange = v) } },
                    label = { Text("Pages (blank = all, e.g. 1-3, 5)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            PdfToolId.RESIZE_JPG -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResizeMode.entries.forEach { m ->
                        FilterChip(selected = ui.resizeOptions.mode == m, onClick = { viewModel.updateResizeOptions { it.copy(mode = m) } }, label = { Text(m.label) })
                    }
                }
                if (ui.resizeOptions.mode == ResizeMode.PERCENTAGE) {
                    Text("Scale: ${ui.resizeOptions.scalePercent}%", style = DsType.labelSmall)
                    Slider(value = ui.resizeOptions.scalePercent.toFloat(), onValueChange = { v -> viewModel.updateResizeOptions { it.copy(scalePercent = v.toInt()) } }, valueRange = 10f..150f)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ui.resizeOptions.targetWidthPx.toString(),
                            onValueChange = { v -> viewModel.updateResizeOptions { it.copy(targetWidthPx = v.toIntOrNull() ?: 1280) } },
                            label = { Text("Width px") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = ui.resizeOptions.targetHeightPx.toString(),
                            onValueChange = { v -> viewModel.updateResizeOptions { it.copy(targetHeightPx = v.toIntOrNull() ?: 720) } },
                            label = { Text("Height px") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = ui.resizeOptions.keepAspectRatio, onCheckedChange = { v -> viewModel.updateResizeOptions { it.copy(keepAspectRatio = v) } })
                        Spacer(Modifier.width(8.dp))
                        Text("Keep aspect ratio", style = DsType.bodySmall)
                    }
                }
                Text("JPEG quality: ${ui.resizeOptions.jpegQuality}%", style = DsType.labelSmall)
                Slider(value = ui.resizeOptions.jpegQuality.toFloat(), onValueChange = { v -> viewModel.updateResizeOptions { it.copy(jpegQuality = v.toInt()) } }, valueRange = 40f..100f)
            }
            PdfToolId.ID_CARD_SCAN -> {
                Button(onClick = onPickAuxImage) {
                    Text(if (ui.idBackUri == null) "Optional: Pick Back ID photo" else "Back photo picked (Change)")
                }
            }
            PdfToolId.SIGN_PDF -> {
                Button(onClick = onOpenSignaturePad) {
                    Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (ui.signatureBitmap == null) "Draw signature" else "Redraw signature")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = ui.signPageOneBased.toString(),
                    onValueChange = { v -> viewModel.setSignPageOneBased(v.toIntOrNull() ?: 1) },
                    label = { Text("Page number to sign") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            else -> {
                Text("Ready to process offline into Documents/DroidHub.", style = DsType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun SignatureDrawDialog(
    onSave: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw signature") },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset -> currentStroke = listOf(offset) },
                            onDrag = { change, _ ->
                                change.consume()
                                currentStroke = currentStroke + change.position
                            },
                            onDragEnd = {
                                if (currentStroke.size > 1) strokes += currentStroke
                                currentStroke = emptyList()
                            }
                        )
                    }
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeColor = androidx.compose.ui.graphics.Color(0xFF0E2A5C)
                    (strokes + listOf(currentStroke)).forEach { pts ->
                        if (pts.size > 1) {
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            drawPath(path, color = strokeColor, style = Stroke(width = 6f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = strokes.isNotEmpty(),
                onClick = {
                    val bmp = Bitmap.createBitmap(600, 240, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(14, 42, 92)
                        style = Paint.Style.STROKE
                        strokeWidth = 7f
                        strokeCap = Paint.Cap.ROUND
                    }
                    strokes.forEach { pts ->
                        if (pts.size > 1) {
                            val path = Path().apply {
                                moveTo(pts.first().x, pts.first().y)
                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                            }
                            c.drawPath(path, p)
                        }
                    }
                    onSave(bmp)
                }
            ) { Text("Use signature") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
fun OfflineCameraCaptureOverlay(
    onCaptured: (Bitmap) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCamera = it
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Offline Camera Scanner", style = DsType.sectionTitle, fontWeight = FontWeight.SemiBold)
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
        }
        if (!hasCamera) {
            DsSurfaceCard {
                Text("Camera permission is needed to capture pages offline.", style = DsType.bodySmall)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        } else {
            AndroidView(
                factory = { ctx ->
                    val pv = PreviewView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                    val future = ProcessCameraProvider.getInstance(ctx)
                    future.addListener({
                        val provider = future.get()
                        val preview = Preview.Builder().build().also { it.surfaceProvider = pv.surfaceProvider }
                        val capture = ImageCapture.Builder().build()
                        imageCapture = capture
                        runCatching {
                            provider.unbindAll()
                            provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                        }
                    }, ContextCompat.getMainExecutor(ctx))
                    pv
                },
                modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(20.dp))
            )
            Button(
                onClick = {
                    val cap = imageCapture ?: return@Button
                    val tmp = File(context.cacheDir, "cam_${System.currentTimeMillis()}.jpg")
                    cap.takePicture(
                        ImageCapture.OutputFileOptions.Builder(tmp).build(),
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                BitmapFactory.decodeFile(tmp.absolutePath)?.let(onCaptured)
                                tmp.delete()
                            }
                            override fun onError(exception: ImageCaptureException) {
                                tmp.delete()
                            }
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Capture page")
            }
        }
    }
}
