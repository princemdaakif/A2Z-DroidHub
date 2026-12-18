package com.example.feature.tools.scanner

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoSizeSelectLarge
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ui.DsSectionHeader
import com.example.core.ui.DsSurfaceCard
import com.example.core.ui.DsType
import com.example.core.ui.SubtleStatusChip
import com.example.data.local.ScanPdfHistoryEntity
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerPdfScreen(
    initialTab: Int = 0,
    initialToolId: String? = null,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ScannerPdfViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.filteredHistory.collectAsStateWithLifecycle()
    var showCameraFallback by remember { mutableStateOf(false) }

    val gmsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanRes = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdf = scanRes?.pdf
            if (pdf != null) {
                viewModel.saveGmsScannedPdf(pdf.uri, pdf.pageCount)
            } else {
                val pageUris = scanRes?.pages?.map { it.imageUri }.orEmpty()
                if (pageUris.isNotEmpty()) {
                    viewModel.openToolWithInput(PdfToolId.JPG_TO_PDF, pageUris)
                }
            }
        }
    }

    LaunchedEffect(initialToolId, initialTab) {
        viewModel.consumeIncomingShareIfAny()
        val requested = PdfToolId.fromKey(initialToolId) ?: when (initialTab) {
            1 -> PdfToolId.JPG_TO_PDF
            2 -> PdfToolId.MERGE_PDF
            else -> null
        }
        if (requested != null && ui.activeTool == null) {
            viewModel.openTool(requested)
        }
    }

    LaunchedEffect(ui.bannerMessage) {
        val msg = ui.bannerMessage ?: return@LaunchedEffect
        onNotify(msg)
        viewModel.clearBanner()
    }

    fun launchDocumentScanner() {
        if (activity == null || !ui.playServicesAvailable) {
            showCameraFallback = true
            return
        }
        val opts = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(30)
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
                onNotify("Play Services scanner unavailable; using built-in offline camera scanner.")
            }
    }

    if (showCameraFallback) {
        BackHandler { showCameraFallback = false }
        OfflineCameraCaptureOverlay(
            onCaptured = { bmp ->
                viewModel.commitFallbackBitmap(bmp, ScanFilter.ENHANCED)
                showCameraFallback = false
                if (ui.activeTool == null) viewModel.openTool(PdfToolId.JPG_TO_PDF)
            },
            onClose = { showCameraFallback = false }
        )
        return
    }

    if (ui.showSelfTest) {
        BackHandler { viewModel.closeSelfTest() }
        PdfToolkitSelfTestView(
            ui = ui,
            onRunAll = viewModel::runSelfTestSuite,
            onCopyReport = viewModel::copySelfTestReport,
            onBack = viewModel::closeSelfTest,
            modifier = modifier
        )
        return
    }

    val activeTool = ui.activeTool
    if (activeTool != null) {
        BackHandler { viewModel.closeTool() }
        PdfToolWorkflowView(
            tool = activeTool,
            ui = ui,
            viewModel = viewModel,
            onLaunchScanner = ::launchDocumentScanner,
            onBack = viewModel::closeTool,
            modifier = modifier
        )
        return
    }

    // Main PDF Toolkit Hub (grouped boxes with Full/Basic badges)
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("tool_scanner_pdf"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "toolkit_hero") {
            DsSurfaceCard(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("PDF Toolkit", style = DsType.sectionTitle, fontWeight = FontWeight.SemiBold)
                            SubtleStatusChip("100% Offline")
                        }
                        Text(
                            "All 24 PDF, Office, Image, Scan & OCR tools run strictly on your device. Zero uploads, up to 100 MB streaming.",
                            style = DsType.bodySecondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = ::launchDocumentScanner,
                        modifier = Modifier.weight(1f).testTag("pdf_toolkit_scan_btn")
                    ) {
                        Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan")
                    }
                    FilledTonalButton(
                        onClick = viewModel::openSelfTest,
                        modifier = Modifier.weight(1f).testTag("pdf_toolkit_selftest_btn")
                    ) {
                        Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Self-test")
                    }
                }
            }
        }

        PdfToolGroup.entries.forEach { group ->
            val groupTools = PdfToolId.entries.filter { it.group == group }
            item(key = "group_${group.name}") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DsSectionHeader(group.title)
                    DsSurfaceCard {
                        Text(
                            group.subtitle,
                            style = DsType.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 2
                        ) {
                            groupTools.forEach { tool ->
                                PdfToolGridBox(
                                    tool = tool,
                                    onClick = {
                                        if (tool == PdfToolId.SCAN_DOCUMENT) launchDocumentScanner()
                                        else viewModel.openTool(tool)
                                    },
                                    modifier = Modifier.fillMaxWidth(0.48f)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (settings.saveRecentHistory && history.isNotEmpty()) {
            item(key = "recent_header") {
                DsSectionHeader("Recent PDF outputs")
            }
            items(history.take(8), key = { it.id }) { item ->
                RecentPdfHistoryCard(
                    item = item,
                    onOpen = { viewModel.openUri(Uri.parse(item.savedUri), item.mimeType) },
                    onDelete = { viewModel.deleteHistoryItem(item) }
                )
            }
        }
    }
}

@Composable
private fun PdfToolGridBox(
    tool: PdfToolId,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeBg = when (tool.quality) {
        ToolQualityBadge.FULL -> MaterialTheme.colorScheme.primaryContainer
        ToolQualityBadge.BASIC -> MaterialTheme.colorScheme.tertiaryContainer
        ToolQualityBadge.UNAVAILABLE -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeFg = when (tool.quality) {
        ToolQualityBadge.FULL -> MaterialTheme.colorScheme.onPrimaryContainer
        ToolQualityBadge.BASIC -> MaterialTheme.colorScheme.onTertiaryContainer
        ToolQualityBadge.UNAVAILABLE -> MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("pdf_tool_${tool.key}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = iconForPdfTool(tool),
                    contentDescription = tool.title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(badgeBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = tool.quality.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg
                    )
                }
            }
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RecentPdfHistoryCard(
    item: ScanPdfHistoryEntity,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    DsSurfaceCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(item.name, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${item.operationType} · ${item.pageCount}p · ${formatFileSizeBytes(item.sizeBytes)}",
                    style = DsType.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpen) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = "Open file")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove from recent")
            }
        }
    }
}

@Composable
private fun PdfToolkitSelfTestView(
    ui: PdfToolkitUiState,
    onRunAll: () -> Unit,
    onCopyReport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("pdf_toolkit_selftest_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DsSurfaceCard {
                Text("Offline PDF Toolkit Self-Test", style = DsType.sectionTitle, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Generates sample PDF, JPG, TXT, CSV, XLSX, XLS, DOCX, PPTX, encrypted, corrupted, and empty files locally and runs every tool offline.",
                    style = DsType.bodySecondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !ui.selfTestRunning,
                        onClick = onRunAll,
                        modifier = Modifier.weight(1f).testTag("selftest_run_btn")
                    ) {
                        if (ui.selfTestRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (ui.selfTestRunning) "Running…" else "Run all tests")
                    }
                    OutlinedButton(
                        enabled = ui.selfTestResults.isNotEmpty(),
                        onClick = onCopyReport,
                        modifier = Modifier.testTag("selftest_copy_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy")
                    }
                }
                if (ui.selfTestRunning) {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (ui.selfTestTotal > 0) (ui.selfTestCurrent.toFloat() / ui.selfTestTotal).coerceIn(0.05f, 1f)
                            else 0.1f
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${ui.selfTestCurrent}/${ui.selfTestTotal} · ${ui.selfTestProgressLabel}",
                        style = DsType.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        itemsIndexed(
            items = ui.selfTestResults,
            key = { idx, item -> "selftest_${idx}_${item.name}" }
        ) { _, item ->
            DsSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (item.status == SelfTestStatus.PASS) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = item.status.label,
                        tint = if (item.status == SelfTestStatus.PASS) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, style = DsType.titleSmall, fontWeight = FontWeight.SemiBold)
                            SubtleStatusChip(item.status.label)
                        }
                        Text(
                            "${item.detail} (${item.durationMs} ms)",
                            style = DsType.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Back to PDF Toolkit")
            }
        }
    }
}

private fun iconForPdfTool(tool: PdfToolId): ImageVector = when (tool) {
    PdfToolId.MERGE_PDF -> Icons.Rounded.CallMerge
    PdfToolId.SPLIT_PDF -> Icons.Rounded.CallSplit
    PdfToolId.ROTATE_PDF -> Icons.Rounded.RotateRight
    PdfToolId.DELETE_PAGES -> Icons.Rounded.Delete
    PdfToolId.REORDER_PAGES -> Icons.Rounded.SwapVert
    PdfToolId.INSERT_IMAGES -> Icons.Rounded.Image
    PdfToolId.JPG_TO_PDF -> Icons.Rounded.Image
    PdfToolId.TEXT_TO_PDF -> Icons.Rounded.TextFields
    PdfToolId.CSV_EXCEL_TO_PDF -> Icons.Rounded.GridOn
    PdfToolId.WORD_TO_PDF -> Icons.Rounded.Description
    PdfToolId.PPT_TO_PDF -> Icons.Rounded.Slideshow
    PdfToolId.PDF_TO_JPG -> Icons.Rounded.Image
    PdfToolId.PDF_TO_WORD -> Icons.Rounded.Description
    PdfToolId.PDF_TO_PPT -> Icons.Rounded.Slideshow
    PdfToolId.PDF_TO_EXCEL -> Icons.Rounded.GridOn
    PdfToolId.COMPRESS_PDF -> Icons.Rounded.Compress
    PdfToolId.PROTECT_PDF -> Icons.Rounded.Lock
    PdfToolId.UNLOCK_PDF -> Icons.Rounded.LockOpen
    PdfToolId.WATERMARK_PDF -> Icons.Rounded.WaterDrop
    PdfToolId.RESIZE_JPG -> Icons.Rounded.PhotoSizeSelectLarge
    PdfToolId.SCAN_DOCUMENT -> Icons.Rounded.DocumentScanner
    PdfToolId.ID_CARD_SCAN -> Icons.Rounded.Badge
    PdfToolId.SIGN_PDF -> Icons.Rounded.Draw
    PdfToolId.OCR_SEARCHABLE_PDF -> Icons.Rounded.AutoAwesome
}
