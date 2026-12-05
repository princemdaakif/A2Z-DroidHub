package com.example.feature.tools.scanner

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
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
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.CleanEmptyState
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.ScanPdfHistoryEntity
import com.example.feature.home.formatBytes
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

import androidx.compose.material3.ExperimentalMaterial3Api

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ScannerPdfScreen(
    initialTab: Int = 0,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ScannerPdfViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.filteredHistory.collectAsStateWithLifecycle()

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var renameTarget by remember { mutableStateOf<ScanPdfHistoryEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var outputPdfName by remember { mutableStateOf("Scan_${System.currentTimeMillis() / 1000}") }
    var idCardName by remember { mutableStateOf("ID_Card_${System.currentTimeMillis() / 1000}") }
    var pageSize by remember { mutableStateOf(PdfPageSizeOption.A4) }
    var margin by remember { mutableStateOf(PdfMarginOption.NORMAL) }
    var quality by remember(settings.pdfDefaultQuality) { mutableStateOf(PdfQualityLevel.fromStored(settings.pdfDefaultQuality)) }
    var showCameraFallback by remember { mutableStateOf(false) }

    val gmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanRes = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pageUris = scanRes?.pages?.map { it.imageUri }.orEmpty()
            if (pageUris.isNotEmpty()) viewModel.addScannedUris(pageUris, ScanFilter.ORIGINAL)
            val pdf = scanRes?.pdf
            if (pdf != null) {
                viewModel.saveGmsScannerPdfToHistory(pdf.uri, pdf.pageCount, outputPdfName)
            }
        }
    }

    val multiImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30)
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.addScannedUris(uris, ScanFilter.ENHANCED)
    }

    var idSideTargetIsFront by remember { mutableStateOf(true) }
    val idImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.setIdCardSide(idSideTargetIsFront, uri)
    }

    LaunchedEffect(ui.bannerMessage) {
        val msg = ui.bannerMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.clearBanner()
    }

    fun launchGmsScanner(pageLimit: Int = 30) {
        if (activity == null || !ui.playServicesAvailable) {
            showCameraFallback = true
            return
        }
        val opts = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(pageLimit)
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        GmsDocumentScanning.getClient(opts)
            .getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                gmsLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
            }
            .addOnFailureListener {
                showCameraFallback = true
                onNotify("Play Services scanner unavailable; opened built-in offline camera scanner.")
            }
    }

    if (showCameraFallback) {
        OfflineCameraFallbackView(
            fallbackBitmap = ui.fallbackSourceBitmap,
            onCaptured = viewModel::setFallbackCaptureBitmap,
            onCommit = { bmp, filter ->
                viewModel.commitFallbackBitmap(bmp, filter)
                showCameraFallback = false
            },
            onClose = {
                viewModel.clearFallbackBitmap()
                showCameraFallback = false
            }
        )
        return
    }

    Column(modifier = modifier.fillMaxSize().testTag("tool_scanner_pdf")) {
        if (ui.isBusy) {
            LinearProgressIndicator(progress = { ui.progress.coerceIn(0.05f, 1f) }, modifier = Modifier.fillMaxWidth())
            Text(
                ui.progressMessage.ifBlank { "Working offline…" },
                style = DsType.labelSmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        val tabs = listOf("Scan & Create", "ID Card (A4)", "PDF Tools & OCR", "History")
        PrimaryScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            tabs.forEachIndexed { idx, title ->
                Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(title) })
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (selectedTab) {
                0 -> {
                    item(key = "scan_hero") {
                        DsSurfaceCard {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("100% Offline Document Scanner", style = DsType.sectionTitle)
                                    Text(
                                        if (ui.playServicesAvailable) "ML Kit Document Scanner ready + built-in offline CameraX edge warp."
                                        else "Using built-in offline CameraX + perspective edge warp (no Play Services needed).",
                                        style = DsType.bodySecondary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { launchGmsScanner(30) },
                                    modifier = Modifier.weight(1f).testTag("scanner_launch_btn")
                                ) {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Scan Pages")
                                }
                                OutlinedButton(
                                    onClick = { showCameraFallback = true },
                                    modifier = Modifier.weight(1f).testTag("scanner_fallback_btn")
                                ) {
                                    Text("Offline Cam")
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    multiImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.fillMaxWidth().testTag("scanner_pick_images_btn")
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Import Images from Gallery (Images to PDF)")
                            }
                        }
                    }

                    if (ui.scannedPages.isNotEmpty()) {
                        item(key = "pages_cfg") {
                            DsSurfaceCard {
                                Text("PDF Output Options (${ui.scannedPages.size} page(s))", style = DsType.sectionTitle)
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = outputPdfName,
                                    onValueChange = { outputPdfName = it },
                                    label = { Text("Output file name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Text("Page size", style = DsType.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfPageSizeOption.entries.forEach { opt ->
                                        FilterChip(selected = pageSize == opt, onClick = { pageSize = opt }, label = { Text(opt.label) })
                                    }
                                }
                                Text("Margins", style = DsType.labelSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfMarginOption.entries.forEach { opt ->
                                        FilterChip(selected = margin == opt, onClick = { margin = opt }, label = { Text(opt.label) })
                                    }
                                }
                                Text("Compression quality", style = DsType.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PdfQualityLevel.entries.forEach { q ->
                                        FilterChip(selected = quality == q, onClick = { quality = q }, label = { Text(q.label) })
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { viewModel.buildPdfFromScannedPages(outputPdfName, pageSize, margin, quality) },
                                        enabled = !ui.isBusy,
                                        modifier = Modifier.weight(1f).testTag("scanner_build_pdf_btn")
                                    ) {
                                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Save as PDF")
                                    }
                                    TextButton(onClick = viewModel::clearScannedPages) { Text("Clear") }
                                }
                            }
                        }

                        itemsIndexed(ui.scannedPages, key = { _, p -> p.id }) { idx, page ->
                            val previewBmp = remember(page.id, page.filter, page.rotationDeg) {
                                page.renderProcessed()
                            }
                            DsSurfaceCard {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        bitmap = previewBmp.asImageBitmap(),
                                        contentDescription = "Page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(68.dp).clip(RoundedCornerShape(10.dp))
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Page ${idx + 1}", style = DsType.body.copy(fontWeight = FontWeight.SemiBold))
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            ScanFilter.entries.forEach { f ->
                                                FilterChip(
                                                    selected = page.filter == f,
                                                    onClick = { viewModel.setScannedPageFilter(page.id, f) },
                                                    label = { Text(f.label) }
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { viewModel.moveScannedPage(idx, -1) }, enabled = idx > 0) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                    }
                                    IconButton(onClick = { viewModel.moveScannedPage(idx, 1) }, enabled = idx < ui.scannedPages.lastIndex) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                    }
                                    IconButton(onClick = { viewModel.rotateScannedPage(page.id) }) {
                                        Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90 degrees")
                                    }
                                    IconButton(onClick = { viewModel.removeScannedPage(page.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove page")
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "id_card_mode") {
                        DsSurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("ID Card A4 Layout", style = DsType.sectionTitle)
                                    Text("Places Front & Back onto a single A4 PDF page in ${settings.pdfDefaultFolder}.", style = DsType.bodySecondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        idSideTargetIsFront = true
                                        idImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (ui.idCardFront == null) "Pick Front" else "Front Ready") }
                                OutlinedButton(
                                    onClick = {
                                        idSideTargetIsFront = false
                                        idImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (ui.idCardBack == null) "Pick Back" else "Back Ready") }
                            }
                            val front = ui.idCardFront
                            if (front != null) {
                                Spacer(Modifier.height(10.dp))
                                val a4Preview = remember(front, ui.idCardBack) {
                                    OfflineScannerProcessor.composeIdCardA4Page(front, ui.idCardBack)
                                }
                                Image(
                                    bitmap = a4Preview.asImageBitmap(),
                                    contentDescription = "ID card A4 preview",
                                    modifier = Modifier.fillMaxWidth().aspectRatio(1240f / 1754f).clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = idCardName,
                                    onValueChange = { idCardName = it },
                                    label = { Text("PDF file name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Button(
                                    onClick = { viewModel.saveIdCardPdf(idCardName) },
                                    enabled = !ui.isBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Save ID Card PDF to A4")
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item(key = "pdf_tools_tab") {
                        PdfToolsAndOcrSection(
                            ui = ui,
                            defaultFolder = settings.pdfDefaultFolder,
                            defaultQuality = settings.pdfDefaultQuality,
                            viewModel = viewModel
                        )
                    }
                }

                3 -> {
                    item(key = "pdf_settings_card") {
                        DsSurfaceCard {
                            Text("Save & Quality Defaults", style = DsType.sectionTitle)
                            Spacer(Modifier.height(6.dp))
                            Text("Default save location: ${settings.pdfDefaultFolder}", style = DsType.bodySecondary)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Documents/DroidHub", "Download/DroidHub").forEach { folder ->
                                    FilterChip(
                                        selected = settings.pdfDefaultFolder == folder,
                                        onClick = { viewModel.updatePdfPreferences(folder = folder) },
                                        label = { Text(folder) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("Default quality", style = DsType.bodySecondary)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfQualityLevel.entries.forEach { q ->
                                    FilterChip(
                                        selected = settings.pdfDefaultQuality == q.name,
                                        onClick = { viewModel.updatePdfPreferences(quality = q.name) },
                                        label = { Text(q.name) }
                                    )
                                }
                            }
                        }
                    }

                    item(key = "history_search") {
                        OutlinedTextField(
                            value = ui.historyQuery,
                            onValueChange = viewModel::setHistoryQuery,
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = { Text("Search scanned & PDF files") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (history.isEmpty()) {
                        item(key = "hist_empty") {
                            CleanEmptyState(Icons.Rounded.FolderOpen, "No PDFs saved yet", "Scanned documents and edited PDFs saved to ${settings.pdfDefaultFolder} appear here.")
                        }
                    } else {
                        items(history, key = { it.id }) { entry ->
                            val thumb = remember(entry.thumbnailPath) {
                                if (entry.thumbnailPath.isNotBlank() && File(entry.thumbnailPath).exists()) {
                                    BitmapFactory.decodeFile(entry.thumbnailPath)
                                } else null
                            }
                            DsSurfaceCard {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = entry.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(Modifier.width(12.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.name, style = DsType.body.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${entry.pageCount} page(s) · ${formatBytes(entry.sizeBytes)} · ${DateFormat.getDateInstance(DateFormat.SHORT).format(Date(entry.createdAtMs))}",
                                            style = DsType.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        SubtleStatusChip(entry.operationType)
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { viewModel.openUri(entry.savedUri, entry.mimeType) }) {
                                        Icon(Icons.Rounded.OpenInNew, contentDescription = "Open PDF")
                                    }
                                    IconButton(onClick = { viewModel.shareUri(Uri.parse(entry.savedUri), entry.mimeType) }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
                                    }
                                    IconButton(onClick = {
                                        renameTarget = entry
                                        renameInput = entry.name
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Rename")
                                    }
                                    IconButton(onClick = { viewModel.deleteHistoryItem(entry) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove from history")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val target = renameTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename History Entry") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.renameHistoryItem(target.id, renameInput)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OfflineCameraFallbackView(
    fallbackBitmap: android.graphics.Bitmap?,
    onCaptured: (android.graphics.Bitmap) -> Unit,
    onCommit: (android.graphics.Bitmap, ScanFilter) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var showCamRationale by remember { mutableStateOf(!hasCameraPerm) }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var selectedFilter by remember { mutableStateOf(ScanFilter.ENHANCED) }
    val corners = remember {
        mutableStateListOf(
            PointF(0.08f, 0.08f),
            PointF(0.92f, 0.08f),
            PointF(0.92f, 0.92f),
            PointF(0.08f, 0.92f)
        )
    }

    LaunchedEffect(fallbackBitmap) {
        if (fallbackBitmap != null) {
            val detected = withContext(Dispatchers.Default) {
                OfflineScannerProcessor.detectDocumentCorners(fallbackBitmap)
            }
            if (detected.size == 4) {
                for (i in 0..3) corners[i] = detected[i]
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DsSurfaceCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Offline CameraX Edge Scanner", style = DsType.sectionTitle)
                TextButton(onClick = onClose) { Text("Close") }
            }
        }

        if (fallbackBitmap == null) {
            if (hasCameraPerm) {
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
                    AndroidView(
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        update = { previewView ->
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                            cameraProviderFuture.addListener({
                                val provider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val cap = ImageCapture.Builder().build()
                                imageCapture = cap
                                runCatching {
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, cap)
                                }
                            }, ContextCompat.getMainExecutor(context))
                        }
                    )
                }
                Button(
                    onClick = {
                        val cap = imageCapture ?: return@Button
                        val file = File.createTempFile("cam_scan_", ".jpg", context.cacheDir)
                        val outOpts = ImageCapture.OutputFileOptions.Builder(file).build()
                        cap.takePicture(
                            outOpts,
                            ContextCompat.getMainExecutor(context),
                            object : ImageCapture.OnImageSavedCallback {
                                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                    val bmp = BitmapFactory.decodeFile(file.absolutePath)
                                    file.delete()
                                    if (bmp != null) onCaptured(bmp)
                                }

                                override fun onError(exception: ImageCaptureException) {
                                    file.delete()
                                }
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Capture Document Page")
                }
            } else {
                CleanEmptyState(
                    Icons.Rounded.CameraAlt,
                    "Camera permission required",
                    "Grant camera access to scan documents offline with automatic corner detection."
                )
                Button(onClick = { camPermLauncher.launch(Manifest.permission.CAMERA) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Grant Camera Permission")
                }
            }
        } else {
            val lineColor = MaterialTheme.colorScheme.primary
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .pointerInput(fallbackBitmap) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            val h = size.height.toFloat().coerceAtLeast(1f)
                            val px = change.position.x / w
                            val py = change.position.y / h
                            val closestIdx = corners.indices.minByOrNull { idx ->
                                val dx = corners[idx].x - px
                                val dy = corners[idx].y - py
                                dx * dx + dy * dy
                            } ?: 0
                            val cur = corners[closestIdx]
                            corners[closestIdx] = PointF(
                                (cur.x + drag.x / w).coerceIn(0.01f, 0.99f),
                                (cur.y + drag.y / h).coerceIn(0.01f, 0.99f)
                            )
                        }
                    }
            ) {
                Image(
                    bitmap = fallbackBitmap.asImageBitmap(),
                    contentDescription = "Captured document corner editor",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
                Canvas(Modifier.fillMaxSize()) {
                    val pts = corners.map { Offset(it.x * size.width, it.y * size.height) }
                    val path = Path().apply {
                        moveTo(pts[0].x, pts[0].y)
                        lineTo(pts[1].x, pts[1].y)
                        lineTo(pts[2].x, pts[2].y)
                        lineTo(pts[3].x, pts[3].y)
                        close()
                    }
                    drawPath(path, color = lineColor, style = Stroke(width = 4.dp.toPx()))
                    pts.forEach { p -> drawCircle(color = lineColor, radius = 10.dp.toPx(), center = p) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScanFilter.entries.forEach { f ->
                    FilterChip(selected = selectedFilter == f, onClick = { selectedFilter = f }, label = { Text(f.label) })
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Retake / Cancel") }
                Button(
                    onClick = {
                        scope.launch {
                            val warped = withContext(Dispatchers.Default) {
                                OfflineScannerProcessor.perspectiveWarp(fallbackBitmap, corners.toList())
                            }
                            onCommit(warped, selectedFilter)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Crop & Add Page") }
            }
        }
    }

    if (showCamRationale && !hasCameraPerm) {
        AlertDialog(
            onDismissRequest = { showCamRationale = false },
            title = { Text("Camera Permission") },
            text = { Text("A2Z DroidHub uses your camera purely offline on your device to capture document pages and ID cards.") },
            confirmButton = {
                Button(onClick = {
                    showCamRationale = false
                    camPermLauncher.launch(Manifest.permission.CAMERA)
                }) { Text("Allow") }
            },
            dismissButton = {
                TextButton(onClick = { showCamRationale = false }) { Text("Cancel") }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose { }
    }
}
