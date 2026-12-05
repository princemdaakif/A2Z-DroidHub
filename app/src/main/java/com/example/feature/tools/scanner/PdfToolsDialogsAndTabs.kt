package com.example.feature.tools.scanner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import kotlinx.coroutines.launch

private enum class ActivePdfToolAction {
    NONE, SPLIT, COMPRESS, LOCK, UNLOCK, SIGN, WATERMARK
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfToolsAndOcrSection(
    ui: ScannerPdfUiState,
    defaultFolder: String,
    defaultQuality: String,
    viewModel: ScannerPdfViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingAction by remember { mutableStateOf(ActivePdfToolAction.NONE) }
    var splitRangeSpec by remember { mutableStateOf("1-2") }
    var passwordInput by remember { mutableStateOf("") }
    var compressQuality by remember(defaultQuality) { mutableStateOf(PdfQualityLevel.fromStored(defaultQuality)) }
    var watermarkInput by remember { mutableStateOf("CONFIDENTIAL") }
    var signPageNumber by remember { mutableIntStateOf(1) }
    var signPlacement by remember { mutableStateOf("BOTTOM_RIGHT") }
    var signatureBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showSignatureDrawDialog by remember { mutableStateOf(false) }
    var ocrSearchablePdf by remember { mutableStateOf(true) }
    var ocrOutputName by remember { mutableStateOf("Searchable_${System.currentTimeMillis() / 1000}") }

    val mergePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.mergePdfs(uris, "Merged_${System.currentTimeMillis() / 1000}")
        }
    }

    var singlePdfTarget by remember { mutableStateOf("") }
    val singlePdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        when (singlePdfTarget) {
            "SPLIT" -> viewModel.splitPdf(uri, splitRangeSpec, "Extract_${System.currentTimeMillis() / 1000}")
            "COMPRESS" -> viewModel.compressPdf(uri, compressQuality, "Compressed_${System.currentTimeMillis() / 1000}")
            "LOCK" -> viewModel.lockPdf(uri, passwordInput, "Locked_${System.currentTimeMillis() / 1000}")
            "UNLOCK" -> viewModel.unlockPdf(uri, passwordInput, "Unlocked_${System.currentTimeMillis() / 1000}")
            "SIGN" -> signatureBitmap?.let {
                viewModel.signPdf(uri, it, signPageNumber, signPlacement, "Signed_${System.currentTimeMillis() / 1000}")
            }
            "WATERMARK" -> viewModel.watermarkPdf(uri, watermarkInput, "Watermarked_${System.currentTimeMillis() / 1000}")
            "ORGANIZE" -> viewModel.loadPdfForOrganizer(uri)
            "PDF_TO_IMAGES" -> viewModel.exportPdfToImages(uri, "PDF_${System.currentTimeMillis() / 1000}")
            "OCR_PDF" -> viewModel.runOcr(uri, emptyList(), ocrSearchablePdf, ocrOutputName)
        }
    }

    val signatureImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                signatureBitmap = OfflineScannerProcessor.loadScaledBitmap(context, uri, 800)
            }
        }
    }

    val ocrImagesPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.runOcr(null, uris, ocrSearchablePdf, ocrOutputName)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. All 9 PdfBox-Android tools
        DsSurfaceCard {
            Text("PDF Toolkit (All Offline · Saves to $defaultFolder)", style = DsType.sectionTitle)
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { mergePicker.launch(arrayOf("application/pdf")) }) {
                    Icon(Icons.Rounded.CallMerge, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Merge PDFs")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.SPLIT }) {
                    Icon(Icons.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Split / Extract")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.COMPRESS }) {
                    Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Compress PDF")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.LOCK }) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lock PDF")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.UNLOCK }) {
                    Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Unlock PDF")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.SIGN }) {
                    Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Signature")
                }
                OutlinedButton(onClick = {
                    singlePdfTarget = "ORGANIZE"
                    singlePdfPicker.launch(arrayOf("application/pdf"))
                }) {
                    Icon(Icons.Rounded.ViewModule, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Organize Pages")
                }
                OutlinedButton(onClick = {
                    singlePdfTarget = "PDF_TO_IMAGES"
                    singlePdfPicker.launch(arrayOf("application/pdf"))
                }) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PDF to Images")
                }
                OutlinedButton(onClick = { pendingAction = ActivePdfToolAction.WATERMARK }) {
                    Icon(Icons.Rounded.WaterDrop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Watermark")
                }
            }

            if (ui.lastCompressionSummary != null) {
                Spacer(Modifier.height(8.dp))
                SubtleStatusChip(ui.lastCompressionSummary)
            }
        }

        // Inline action config panel
        when (pendingAction) {
            ActivePdfToolAction.SPLIT -> DsSurfaceCard {
                Text("Split / Extract Pages", style = DsType.sectionTitle)
                OutlinedTextField(
                    value = splitRangeSpec,
                    onValueChange = { splitRangeSpec = it },
                    label = { Text("Pages (e.g. 1-3, 5, 7-9)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    singlePdfTarget = "SPLIT"
                    singlePdfPicker.launch(arrayOf("application/pdf"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Pick PDF & Extract") }
            }

            ActivePdfToolAction.COMPRESS -> DsSurfaceCard {
                Text("Compress PDF Quality", style = DsType.sectionTitle)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfQualityLevel.entries.forEach { q ->
                        FilterChip(selected = compressQuality == q, onClick = { compressQuality = q }, label = { Text(q.label) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    singlePdfTarget = "COMPRESS"
                    singlePdfPicker.launch(arrayOf("application/pdf"))
                }, modifier = Modifier.fillMaxWidth()) { Text("Pick PDF & Compress") }
            }

            ActivePdfToolAction.LOCK, ActivePdfToolAction.UNLOCK -> DsSurfaceCard {
                val isLock = pendingAction == ActivePdfToolAction.LOCK
                Text(if (isLock) "Password-Protect PDF" else "Unlock PDF with Password", style = DsType.sectionTitle)
                OutlinedTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it },
                    label = { Text("Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        singlePdfTarget = if (isLock) "LOCK" else "UNLOCK"
                        singlePdfPicker.launch(arrayOf("application/pdf"))
                    },
                    enabled = passwordInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (isLock) "Pick PDF & Lock" else "Pick PDF & Unlock") }
            }

            ActivePdfToolAction.SIGN -> DsSurfaceCard {
                Text("Sign PDF", style = DsType.sectionTitle)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showSignatureDrawDialog = true }, modifier = Modifier.weight(1f)) {
                        Text("Draw Signature")
                    }
                    OutlinedButton(onClick = {
                        signatureImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.weight(1f)) {
                        Text("Import Image")
                    }
                }
                signatureBitmap?.let { sig ->
                    Spacer(Modifier.height(8.dp))
                    Image(
                        bitmap = sig.asImageBitmap(),
                        contentDescription = "Signature preview",
                        modifier = Modifier.fillMaxWidth().height(72.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(8.dp))
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = signPageNumber.toString(),
                    onValueChange = { s -> signPageNumber = s.toIntOrNull()?.coerceAtLeast(1) ?: 1 },
                    label = { Text("Target page number (1-based)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("BOTTOM_RIGHT" to "Bottom Right", "BOTTOM_CENTER" to "Bottom Center", "CENTER" to "Center").forEach { (k, lbl) ->
                        FilterChip(selected = signPlacement == k, onClick = { signPlacement = k }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        singlePdfTarget = "SIGN"
                        singlePdfPicker.launch(arrayOf("application/pdf"))
                    },
                    enabled = signatureBitmap != null,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pick PDF & Stamp Signature") }
            }

            ActivePdfToolAction.WATERMARK -> DsSurfaceCard {
                Text("Add Text Watermark", style = DsType.sectionTitle)
                OutlinedTextField(
                    value = watermarkInput,
                    onValueChange = { watermarkInput = it },
                    label = { Text("Watermark text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        singlePdfTarget = "WATERMARK"
                        singlePdfPicker.launch(arrayOf("application/pdf"))
                    },
                    enabled = watermarkInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Pick PDF & Apply Watermark") }
            }

            ActivePdfToolAction.NONE -> Unit
        }

        // Page Organizer Thumbnail Grid (when PDF loaded)
        if (ui.organizerPages.isNotEmpty()) {
            DsSurfaceCard {
                Text("Page Organizer (${ui.organizerPages.size} pages)", style = DsType.sectionTitle)
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ui.organizerPages.forEachIndexed { idx, tile ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.width(120.dp)
                        ) {
                            Image(
                                bitmap = tile.thumbnail.asImageBitmap(),
                                contentDescription = "Page ${idx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(width = 110.dp, height = 140.dp)
                                    .rotate(tile.rotationDeg.toFloat())
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Text("P.${tile.originalIndex + 1} (${tile.rotationDeg}°)", style = DsType.labelSmall)
                            Row {
                                IconButton(onClick = { viewModel.moveOrganizerPage(idx, -1) }, enabled = idx > 0) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Move left", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.rotateOrganizerPage(idx) }) {
                                    Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.moveOrganizerPage(idx, 1) }, enabled = idx < ui.organizerPages.lastIndex) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Move right", modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { viewModel.deleteOrganizerPage(idx) }, enabled = ui.organizerPages.size > 1) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete page", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { viewModel.saveOrganizedPdf("Organized_${System.currentTimeMillis() / 1000}") },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Reordered PDF") }
            }
        }

        // Bundled Offline OCR Section
        DsSurfaceCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TextFields, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Offline OCR & Searchable PDF (ML Kit)", style = DsType.sectionTitle)
                    Text("Extract copyable/.txt text or create a PDF with selectable text layer.", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = ocrSearchablePdf, onCheckedChange = { ocrSearchablePdf = it })
                Text("Also save searchable PDF copy", style = DsType.body)
            }
            if (ocrSearchablePdf) {
                OutlinedTextField(
                    value = ocrOutputName,
                    onValueChange = { ocrOutputName = it },
                    label = { Text("Searchable PDF name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { ocrImagesPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).testTag("ocr_pick_images_btn")
                ) { Text("OCR Images") }
                OutlinedButton(
                    onClick = {
                        singlePdfTarget = "OCR_PDF"
                        singlePdfPicker.launch(arrayOf("application/pdf"))
                    },
                    modifier = Modifier.weight(1f).testTag("ocr_pick_pdf_btn")
                ) { Text("OCR PDF") }
            }

            if (ui.ocrExtractedText.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = ui.ocrExtractedText,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Recognized Text") },
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("OCR Text", ui.ocrExtractedText))
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Text")
                    }
                    Button(
                        onClick = { viewModel.shareExtractedTextAsTxt(ocrOutputName) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Share as .txt") }
                }
            }
        }
    }

    if (showSignatureDrawDialog) {
        SignaturePadDialog(
            onDismiss = { showSignatureDrawDialog = false },
            onSave = { bmp ->
                signatureBitmap = bmp
                showSignatureDrawDialog = false
            }
        )
    }
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onSave: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<List<Pair<Float, Float>>>() }
    val currentStroke = remember { mutableStateListOf<Pair<Float, Float>>() }
    var canvasW by remember { mutableFloatStateOf(1f) }
    var canvasH by remember { mutableFloatStateOf(1f) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sign inside the box below.", style = DsType.labelSmall)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Color.White)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { off ->
                                    canvasW = size.width.toFloat().coerceAtLeast(1f)
                                    canvasH = size.height.toFloat().coerceAtLeast(1f)
                                    currentStroke.clear()
                                    currentStroke.add(off.x to off.y)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke.add(change.position.x to change.position.y)
                                },
                                onDragEnd = {
                                    if (currentStroke.isNotEmpty()) {
                                        strokes.add(currentStroke.toList())
                                        currentStroke.clear()
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
                        canvasW = size.width.coerceAtLeast(1f)
                        canvasH = size.height.coerceAtLeast(1f)
                        (strokes + listOf(currentStroke.toList())).forEach { pts ->
                            if (pts.size > 1) {
                                val path = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(pts.first().first, pts.first().second)
                                    pts.drop(1).forEach { lineTo(it.first, it.second) }
                                }
                                drawPath(path, androidx.compose.ui.graphics.Color.Black, style = Stroke(width = 6f))
                            }
                        }
                    }
                }
                TextButton(onClick = { strokes.clear(); currentStroke.clear() }) { Text("Clear pad") }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val outW = 600
                    val outH = 240
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    c.drawColor(Color.TRANSPARENT)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.BLACK
                        style = Paint.Style.STROKE
                        strokeWidth = 6f
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    val sx = outW / canvasW
                    val sy = outH / canvasH
                    strokes.forEach { pts ->
                        if (pts.size > 1) {
                            val path = Path().apply {
                                moveTo(pts.first().first * sx, pts.first().second * sy)
                                pts.drop(1).forEach { lineTo(it.first * sx, it.second * sy) }
                            }
                            c.drawPath(path, p)
                        }
                    }
                    onSave(bmp)
                },
                enabled = strokes.isNotEmpty()
            ) { Text("Use Signature") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
