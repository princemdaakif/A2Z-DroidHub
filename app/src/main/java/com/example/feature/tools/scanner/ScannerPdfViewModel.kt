package com.example.feature.tools.scanner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.ScanPdfHistoryDao
import com.example.data.local.ScanPdfHistoryEntity
import com.example.data.local.UserSettings
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class PdfToolkitUiState(
    val activeTool: PdfToolId? = null,
    val showSelfTest: Boolean = false,
    val playServicesAvailable: Boolean = true,
    val pickedUris: List<Uri> = emptyList(),
    val pickedNames: List<String> = emptyList(),
    val previewPages: List<PdfPagePreviewItem> = emptyList(),
    val totalPageCount: Int = 0,
    val selectedPageIndices: Set<Int> = emptySet(),
    val orderedPageIndices: List<Int> = emptyList(),
    val isLoadingPreview: Boolean = false,
    val isProcessing: Boolean = false,
    val progress: ProcessingProgress = ProcessingProgress(""),
    val lastResult: PdfToolkitResult? = null,
    val lastError: PdfToolkitError? = null,
    val bannerMessage: String? = null,
    val historyQuery: String = "",
    // Tool options
    val splitRangeText: String = "1-2",
    val rotateAngle: RotateAngle = RotateAngle.DEG_90,
    val insertImageOptions: InsertImageOptions = InsertImageOptions(),
    val pageSizePreset: PageSizePreset = PageSizePreset.A4,
    val marginPreset: PdfMarginPreset = PdfMarginPreset.SMALL,
    val jpegQuality: Int = 85,
    val pdfToJpgDpi: Int = 150,
    val textOptions: TextToPdfOptions = TextToPdfOptions(),
    val pdfToWordMode: PdfToWordMode = PdfToWordMode.EDITABLE,
    val pdfToPptMode: PdfToPptMode = PdfToPptMode.IMAGE_SLIDES,
    val compressPreset: CompressPreset = CompressPreset.MEDIUM,
    val protectOptions: ProtectPdfOptions = ProtectPdfOptions(),
    val unlockPassword: String = "",
    val watermarkOptions: WatermarkOptions = WatermarkOptions(),
    val resizeOptions: ResizeJpgOptions = ResizeJpgOptions(),
    val idBackUri: Uri? = null,
    val signatureBitmap: Bitmap? = null,
    val signPageOneBased: Int = 1,
    val fallbackSourceBitmap: Bitmap? = null,
    // Self-test state
    val selfTestRunning: Boolean = false,
    val selfTestProgressLabel: String = "",
    val selfTestCurrent: Int = 0,
    val selfTestTotal: Int = 0,
    val selfTestResults: List<SelfTestItemResult> = emptyList()
)

@HiltViewModel
class ScannerPdfViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val savedStateHandle: SavedStateHandle,
    private val coreEngine: PdfToolkitEngine,
    private val convertEngine: PdfToolkitConvertEngine,
    private val selfTest: PdfToolkitSelfTest,
    private val historyDao: ScanPdfHistoryDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val settings: StateFlow<UserSettings> = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    private val _uiState = MutableStateFlow(
        PdfToolkitUiState(
            activeTool = PdfToolId.fromKey(savedStateHandle.get<String>(KEY_ACTIVE_TOOL)),
            playServicesAvailable = OfflineScannerProcessor.isPlayServicesAvailable(context)
        )
    )
    val uiState: StateFlow<PdfToolkitUiState> = _uiState.asStateFlow()

    val filteredHistory: StateFlow<List<ScanPdfHistoryEntity>> = combine(
        historyDao.observeAll(),
        preferencesRepository.settingsFlow,
        _uiState
    ) { all, prefs, ui ->
        if (!prefs.saveRecentHistory) {
            emptyList()
        } else {
            val q = ui.historyQuery.trim()
            if (q.isEmpty()) all
            else all.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.operationType.contains(q, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var activeJob: Job? = null
    private var previewJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            PdfToolkitStorage.sweepOldTempFiles(context)
        }
        consumeIncomingShareIfAny()
    }

    fun consumeIncomingShareIfAny() {
        val payload = PendingPdfToolkitHolder.consume() ?: return
        val targetTool = PdfToolId.fromKey(payload.suggestedToolId) ?: PdfToolId.MERGE_PDF
        openTool(targetTool)
        if (!payload.rawText.isNullOrBlank()) {
            _uiState.update { it.copy(textOptions = it.textOptions.copy(text = payload.rawText)) }
        }
        if (payload.uris.isNotEmpty()) {
            setPickedUris(payload.uris)
        }
    }

    fun openTool(tool: PdfToolId) {
        cancelActiveJob()
        savedStateHandle[KEY_ACTIVE_TOOL] = tool.key
        clearPreviewBitmaps()
        _uiState.update {
            it.copy(
                activeTool = tool,
                showSelfTest = false,
                pickedUris = emptyList(),
                pickedNames = emptyList(),
                previewPages = emptyList(),
                totalPageCount = 0,
                selectedPageIndices = emptySet(),
                orderedPageIndices = emptyList(),
                lastResult = null,
                lastError = null
            )
        }
    }

    fun openToolWithInput(tool: PdfToolId, uris: List<Uri>) {
        openTool(tool)
        if (uris.isNotEmpty()) setPickedUris(uris)
    }

    fun closeTool() {
        cancelActiveJob()
        savedStateHandle.remove<String>(KEY_ACTIVE_TOOL)
        clearPreviewBitmaps()
        _uiState.update {
            it.copy(
                activeTool = null,
                showSelfTest = false,
                pickedUris = emptyList(),
                pickedNames = emptyList(),
                previewPages = emptyList(),
                lastResult = null,
                lastError = null
            )
        }
    }

    fun openSelfTest() {
        cancelActiveJob()
        _uiState.update { it.copy(showSelfTest = true, activeTool = null) }
    }

    fun closeSelfTest() {
        _uiState.update { it.copy(showSelfTest = false) }
    }

    fun setPickedUris(uris: List<Uri>) {
        val clean = uris.distinct()
        val names = clean.map { PdfToolkitStorage.queryDisplayName(context, it) }
        clearPreviewBitmaps()
        _uiState.update {
            it.copy(
                pickedUris = clean,
                pickedNames = names,
                previewPages = emptyList(),
                totalPageCount = 0,
                selectedPageIndices = emptySet(),
                orderedPageIndices = emptyList(),
                lastError = null,
                lastResult = null
            )
        }
        val tool = _uiState.value.activeTool
        if (clean.isNotEmpty() && tool != null && tool.supportsPdfInput && tool != PdfToolId.UNLOCK_PDF) {
            loadPreviewForPdf(clean.first())
        }
        if (clean.isNotEmpty() && tool == PdfToolId.TEXT_TO_PDF) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    val f = PdfToolkitStorage.copyUriToTempStreaming(context, clean.first(), "txt_prev_", ".txt")
                    try {
                        val preview = f.readText(Charsets.UTF_8).take(16_000)
                        _uiState.update { it.copy(textOptions = it.textOptions.copy(text = preview)) }
                    } finally {
                        PdfToolkitStorage.cleanupTempFiles(f)
                    }
                }
            }
        }
    }

    fun addPickedUris(uris: List<Uri>) {
        val merged = (_uiState.value.pickedUris + uris).distinct()
        setPickedUris(merged)
    }

    fun movePickedFile(index: Int, delta: Int) {
        _uiState.update { st ->
            val u = st.pickedUris.toMutableList()
            val n = st.pickedNames.toMutableList()
            val t = index + delta
            if (index in u.indices && t in u.indices) {
                val tu = u[index]; u[index] = u[t]; u[t] = tu
                val tn = n[index]; n[index] = n[t]; n[t] = tn
            }
            st.copy(pickedUris = u, pickedNames = n)
        }
    }

    fun removePickedFile(index: Int) {
        val list = _uiState.value.pickedUris.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            setPickedUris(list)
        }
    }

    private fun loadPreviewForPdf(uri: Uri) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPreview = true, lastError = null) }
            runCatching {
                coreEngine.loadPdfThumbnails(uri, maxPages = 30, thumbWidthPx = 200)
            }.onSuccess { (total, thumbs) ->
                _uiState.update {
                    it.copy(
                        isLoadingPreview = false,
                        totalPageCount = total,
                        previewPages = thumbs,
                        orderedPageIndices = (0 until total).toList(),
                        splitRangeText = if (total >= 2) "1-${minOf(2, total)}" else "1"
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) return@onFailure
                _uiState.update {
                    it.copy(
                        isLoadingPreview = false,
                        lastError = PdfToolkitStorage.classifyError(err)
                    )
                }
            }
        }
    }

    fun toggleSelectedPage(pageIndex: Int) {
        _uiState.update { st ->
            val set = st.selectedPageIndices.toMutableSet()
            if (!set.add(pageIndex)) set.remove(pageIndex)
            st.copy(selectedPageIndices = set)
        }
    }

    fun movePreviewPage(pos: Int, delta: Int) {
        _uiState.update { st ->
            val order = st.orderedPageIndices.toMutableList()
            val pages = st.previewPages.toMutableList()
            val target = pos + delta
            if (pos in order.indices && target in order.indices) {
                val to = order[pos]; order[pos] = order[target]; order[target] = to
                if (pos in pages.indices && target in pages.indices) {
                    val tp = pages[pos]; pages[pos] = pages[target]; pages[target] = tp
                }
            }
            st.copy(orderedPageIndices = order, previewPages = pages)
        }
    }

    // Option mutators
    fun setSplitRangeText(v: String) = _uiState.update { it.copy(splitRangeText = v) }
    fun setRotateAngle(v: RotateAngle) = _uiState.update { it.copy(rotateAngle = v) }
    fun updateInsertImageOptions(block: (InsertImageOptions) -> InsertImageOptions) =
        _uiState.update { it.copy(insertImageOptions = block(it.insertImageOptions)) }
    fun setPageSizePreset(v: PageSizePreset) = _uiState.update { it.copy(pageSizePreset = v) }
    fun setMarginPreset(v: PdfMarginPreset) = _uiState.update { it.copy(marginPreset = v) }
    fun setJpegQuality(v: Int) = _uiState.update { it.copy(jpegQuality = v.coerceIn(40, 100)) }
    fun setPdfToJpgDpi(v: Int) = _uiState.update { it.copy(pdfToJpgDpi = v.coerceIn(72, 300)) }
    fun updateTextOptions(block: (TextToPdfOptions) -> TextToPdfOptions) =
        _uiState.update { it.copy(textOptions = block(it.textOptions)) }
    fun setPdfToWordMode(v: PdfToWordMode) = _uiState.update { it.copy(pdfToWordMode = v) }
    fun setPdfToPptMode(v: PdfToPptMode) = _uiState.update { it.copy(pdfToPptMode = v) }
    fun setCompressPreset(v: CompressPreset) = _uiState.update { it.copy(compressPreset = v) }
    fun updateProtectOptions(block: (ProtectPdfOptions) -> ProtectPdfOptions) =
        _uiState.update { it.copy(protectOptions = block(it.protectOptions)) }
    fun setUnlockPassword(v: String) = _uiState.update { it.copy(unlockPassword = v) }
    fun updateWatermarkOptions(block: (WatermarkOptions) -> WatermarkOptions) =
        _uiState.update { it.copy(watermarkOptions = block(it.watermarkOptions)) }
    fun updateResizeOptions(block: (ResizeJpgOptions) -> ResizeJpgOptions) =
        _uiState.update { it.copy(resizeOptions = block(it.resizeOptions)) }
    fun setIdBackUri(uri: Uri?) = _uiState.update { it.copy(idBackUri = uri) }
    fun setSignatureBitmap(bmp: Bitmap?) = _uiState.update { it.copy(signatureBitmap = bmp) }
    fun setSignPageOneBased(p: Int) = _uiState.update { it.copy(signPageOneBased = p.coerceAtLeast(1)) }
    fun setFallbackCaptureBitmap(bmp: Bitmap?) = _uiState.update { it.copy(fallbackSourceBitmap = bmp) }
    fun setHistoryQuery(q: String) = _uiState.update { it.copy(historyQuery = q) }
    fun clearBanner() = _uiState.update { it.copy(bannerMessage = null) }
    fun clearError() = _uiState.update { it.copy(lastError = null) }

    fun runActiveTool() {
        val st = _uiState.value
        val tool = st.activeTool ?: return
        cancelActiveJob()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    progress = ProcessingProgress("Reading", 0.05f),
                    lastError = null,
                    lastResult = null
                )
            }
            val saveHistory = runCatching { preferencesRepository.getSnapshot().saveRecentHistory }.getOrDefault(false)
            val onProg: (ProcessingProgress) -> Unit = { p ->
                _uiState.update { it.copy(progress = p) }
            }
            try {
                val res: PdfToolkitResult = when (tool) {
                    PdfToolId.MERGE_PDF -> coreEngine.mergePdfs(st.pickedUris, saveHistory = saveHistory, onProgress = onProg)
                    PdfToolId.SPLIT_PDF -> coreEngine.splitPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        rangeSpec = st.splitRangeText,
                        selectedZeroBasedPages = st.selectedPageIndices,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.ROTATE_PDF -> coreEngine.rotatePdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        angle = st.rotateAngle,
                        selectedZeroBasedPages = st.selectedPageIndices,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.DELETE_PAGES -> coreEngine.deletePages(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        pagesToDeleteZeroBased = st.selectedPageIndices,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.REORDER_PAGES -> coreEngine.reorderPages(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        orderedZeroBasedIndices = st.orderedPageIndices,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.INSERT_IMAGES -> coreEngine.insertImageInPdf(
                        pdfUri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        options = st.insertImageOptions,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.JPG_TO_PDF -> convertEngine.jpgToPdf(
                        imageUris = st.pickedUris,
                        pageSize = st.pageSizePreset,
                        margin = st.marginPreset,
                        jpegQuality = st.jpegQuality,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.TEXT_TO_PDF -> convertEngine.textToPdf(
                        options = st.textOptions,
                        sourceTxtUri = st.pickedUris.firstOrNull(),
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.CSV_EXCEL_TO_PDF -> convertEngine.csvOrExcelToPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a .csv, .xlsx or .xls file.")),
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.WORD_TO_PDF -> convertEngine.wordToPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a .docx file.")),
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PPT_TO_PDF -> convertEngine.pptToPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a .pptx file.")),
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PDF_TO_JPG -> convertEngine.pdfToJpg(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        dpi = st.pdfToJpgDpi,
                        jpegQuality = st.jpegQuality,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PDF_TO_WORD -> convertEngine.pdfToWord(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        mode = st.pdfToWordMode,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PDF_TO_PPT -> convertEngine.pdfToPpt(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        mode = st.pdfToPptMode,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PDF_TO_EXCEL -> convertEngine.pdfToExcel(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.COMPRESS_PDF -> coreEngine.compressPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        preset = st.compressPreset,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.PROTECT_PDF -> coreEngine.protectPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        options = st.protectOptions,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.UNLOCK_PDF -> coreEngine.unlockPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a protected PDF file first.")),
                        password = st.unlockPassword,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.WATERMARK_PDF -> coreEngine.watermarkPdf(
                        uri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        options = st.watermarkOptions,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.RESIZE_JPG -> coreEngine.resizeJpgs(
                        uris = st.pickedUris,
                        options = st.resizeOptions,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.ID_CARD_SCAN -> coreEngine.createIdCardA4Pdf(
                        frontUri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick Front ID photo first.")),
                        backUri = st.idBackUri,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.SIGN_PDF -> coreEngine.signPdf(
                        pdfUri = st.pickedUris.firstOrNull() ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF file first.")),
                        signatureBitmap = st.signatureBitmap ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Draw a signature first.")),
                        targetPageOneBased = st.signPageOneBased,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                    PdfToolId.OCR_SEARCHABLE_PDF -> {
                        val first = st.pickedUris.firstOrNull()
                            ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a PDF or image for OCR."))
                        val mime = context.contentResolver.getType(first).orEmpty()
                        val isPdf = mime == "application/pdf" || first.toString().lowercase().endsWith(".pdf")
                        coreEngine.createSearchableOcrPdf(first, isPdf, saveHistory = saveHistory, onProgress = onProg)
                    }
                    PdfToolId.SCAN_DOCUMENT -> convertEngine.jpgToPdf(
                        imageUris = st.pickedUris,
                        pageSize = PageSizePreset.A4,
                        margin = PdfMarginPreset.NONE,
                        jpegQuality = 88,
                        saveHistory = saveHistory,
                        onProgress = onProg
                    )
                }
                WidgetRefreshWorker.updateAllWidgets(context)
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        lastResult = res,
                        lastError = null,
                        bannerMessage = "Saved ${res.displayName} to Documents/DroidHub"
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        lastError = PdfToolkitError.Cancelled()
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        lastError = PdfToolkitStorage.classifyError(t)
                    )
                }
            }
        }
    }

    fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
        previewJob?.cancel()
        previewJob = null
        _uiState.update { it.copy(isProcessing = false, isLoadingPreview = false) }
    }

    fun saveResultAs(targetUri: Uri) {
        val result = _uiState.value.lastResult ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                PdfToolkitStorage.copyUriToDestinationUri(context, result.uri, targetUri)
            }.onSuccess { bytes ->
                _uiState.update { it.copy(bannerMessage = "Saved copy (${formatFileSizeBytes(bytes)})") }
            }.onFailure { err ->
                _uiState.update { it.copy(bannerMessage = err.message ?: "Save failed") }
            }
        }
    }

    fun saveGmsScannedPdf(pdfUri: Uri, pageCount: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val tmp = runCatching { PdfToolkitStorage.copyUriToTempStreaming(context, pdfUri, "gms_", ".pdf") }.getOrNull() ?: return@launch
            try {
                val name = "Scan_${coreEngine.timestampSuffix()}.pdf"
                val saved = PdfToolkitStorage.saveFileToDroidHubDocuments(context, tmp, name, "application/pdf")
                val saveHistory = runCatching { preferencesRepository.getSnapshot().saveRecentHistory }.getOrDefault(false)
                val res = PdfToolkitResult(
                    uri = saved,
                    displayName = name,
                    mimeType = "application/pdf",
                    toolId = PdfToolId.SCAN_DOCUMENT,
                    beforeBytes = tmp.length(),
                    afterBytes = tmp.length(),
                    pageCount = pageCount.coerceAtLeast(1)
                )
                coreEngine.recordHistoryIfAllowed(saveHistory, res)
                WidgetRefreshWorker.updateAllWidgets(context)
                _uiState.update { it.copy(lastResult = res, bannerMessage = "Saved $name to Documents/DroidHub") }
            } finally {
                PdfToolkitStorage.cleanupTempFiles(tmp)
            }
        }
    }

    fun commitFallbackBitmap(bmp: Bitmap, filter: ScanFilter) {
        viewModelScope.launch(Dispatchers.IO) {
            val filtered = OfflineScannerProcessor.applyFilter(bmp, filter)
            val f = PdfToolkitStorage.createTempFile(context, "scan_cap_", ".jpg")
            try {
                f.outputStream().use { filtered.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            } finally {
                if (filtered !== bmp) filtered.recycle()
            }
            val uri = Uri.fromFile(f)
            _uiState.update { it.copy(fallbackSourceBitmap = null) }
            addPickedUris(listOf(uri))
        }
    }

    fun runSelfTestSuite() {
        if (_uiState.value.selfTestRunning) return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selfTestRunning = true,
                    selfTestResults = emptyList(),
                    selfTestCurrent = 0,
                    selfTestTotal = 23,
                    selfTestProgressLabel = "Preparing offline test files…"
                )
            }
            val res = runCatching {
                selfTest.runAll { cur, total, label ->
                    _uiState.update {
                        it.copy(selfTestCurrent = cur, selfTestTotal = total, selfTestProgressLabel = label)
                    }
                }
            }.getOrDefault(emptyList())
            _uiState.update { it.copy(selfTestRunning = false, selfTestResults = res) }
        }
    }

    fun copySelfTestReport() {
        val text = selfTest.formatReport(_uiState.value.selfTestResults)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("PDF Toolkit Self-Test", text))
        _uiState.update { it.copy(bannerMessage = "Self-test report copied to clipboard") }
    }

    fun openUri(uri: Uri, mimeType: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            _uiState.update { it.copy(bannerMessage = "No viewer app found for $mimeType") }
        }
    }

    fun shareResult(result: PdfToolkitResult) {
        runCatching {
            val intent = if (result.allOutputUris.size > 1) {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = result.mimeType
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(result.allOutputUris))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = result.mimeType
                    putExtra(Intent.EXTRA_STREAM, result.uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            context.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun deleteHistoryItem(entry: ScanPdfHistoryEntity) {
        viewModelScope.launch {
            historyDao.deleteById(entry.id)
            withContext(Dispatchers.IO) {
                if (entry.thumbnailPath.isNotBlank()) runCatching { File(entry.thumbnailPath).delete() }
            }
            WidgetRefreshWorker.updateAllWidgets(context)
        }
    }

    private fun clearPreviewBitmaps() {
        _uiState.value.previewPages.forEach { it.thumbnail?.recycle() }
    }

    override fun onCleared() {
        cancelActiveJob()
        clearPreviewBitmaps()
        super.onCleared()
    }

    companion object {
        private const val KEY_ACTIVE_TOOL = "pdf_toolkit_active_tool"
    }
}
