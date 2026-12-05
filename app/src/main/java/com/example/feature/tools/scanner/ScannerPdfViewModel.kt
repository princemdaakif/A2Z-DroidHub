package com.example.feature.tools.scanner

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PreferencesRepository
import com.example.data.local.ScanPdfHistoryDao
import com.example.data.local.ScanPdfHistoryEntity
import com.example.feature.home.widget.WidgetRefreshWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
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
import java.util.UUID
import javax.inject.Inject

@Immutable
data class ScannedPageItem(
    val id: String = UUID.randomUUID().toString(),
    val original: Bitmap,
    val filter: ScanFilter = ScanFilter.ENHANCED,
    val rotationDeg: Int = 0
) {
    fun renderProcessed(): Bitmap {
        val rot = OfflineScannerProcessor.rotateBitmap(original, rotationDeg.toFloat())
        return OfflineScannerProcessor.applyFilter(rot, filter)
    }
}

@Immutable
data class OrganizerPageTile(
    val originalIndex: Int,
    val thumbnail: Bitmap,
    val rotationDeg: Int = 0
)

@Immutable
data class ScannerPdfUiState(
    val playServicesAvailable: Boolean = true,
    val isBusy: Boolean = false,
    val progress: Float = 0f,
    val progressMessage: String = "",
    val scannedPages: List<ScannedPageItem> = emptyList(),
    val idCardFront: Bitmap? = null,
    val idCardBack: Bitmap? = null,
    val fallbackSourceBitmap: Bitmap? = null,
    val fallbackFilter: ScanFilter = ScanFilter.ENHANCED,
    val ocrExtractedText: String = "",
    val lastCompressionSummary: String? = null,
    val organizerSourceUri: Uri? = null,
    val organizerPages: List<OrganizerPageTile> = emptyList(),
    val historyQuery: String = "",
    val bannerMessage: String? = null
)

@HiltViewModel
class ScannerPdfViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val pdfEngine: PdfToolkitEngine,
    private val historyDao: ScanPdfHistoryDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    val settings = preferencesRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.example.data.local.UserSettings())

    private val _uiState = MutableStateFlow(
        ScannerPdfUiState(
            playServicesAvailable = OfflineScannerProcessor.isPlayServicesAvailable(context)
        )
    )
    val uiState: StateFlow<ScannerPdfUiState> = _uiState.asStateFlow()

    val filteredHistory: StateFlow<List<ScanPdfHistoryEntity>> = combine(
        historyDao.observeAll(),
        _uiState
    ) { all, ui ->
        val q = ui.historyQuery.trim()
        if (q.isEmpty()) all
        else all.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.operationType.contains(q, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun addScannedUris(uris: List<Uri>, filter: ScanFilter = ScanFilter.ENHANCED) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val loaded = uris.mapNotNull { OfflineScannerProcessor.loadScaledBitmap(context, it, 2000) }
                .map { ScannedPageItem(original = it, filter = filter) }
            if (loaded.isNotEmpty()) {
                _uiState.update { it.copy(scannedPages = it.scannedPages + loaded, bannerMessage = "Added ${loaded.size} page(s)") }
            }
        }
    }

    fun saveGmsScannerPdfToHistory(pdfUri: Uri, pageCount: Int, title: String) {
        viewModelScope.launch {
            runBusy("Saving scanned PDF…") {
                val snap = preferencesRepository.getSnapshot()
                pdfEngine.saveExistingPdfUriToHistory(pdfUri, pageCount, title, "SCAN", snap.pdfDefaultFolder)
                    .onSuccess {
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(bannerMessage = "Saved ${it.bannerMessage ?: ""}${title}") }
                    }
                    .onFailure { err -> postError(err) }
            }
        }
    }

    fun setFallbackCaptureBitmap(bmp: Bitmap) {
        _uiState.update { it.copy(fallbackSourceBitmap = bmp) }
    }

    fun clearFallbackBitmap() {
        _uiState.update { it.copy(fallbackSourceBitmap = null) }
    }

    fun commitFallbackBitmap(bmp: Bitmap, filter: ScanFilter) {
        _uiState.update {
            it.copy(
                fallbackSourceBitmap = null,
                scannedPages = it.scannedPages + ScannedPageItem(original = bmp, filter = filter),
                bannerMessage = "Added offline scan page"
            )
        }
    }

    fun rotateScannedPage(id: String) {
        _uiState.update { st ->
            st.copy(
                scannedPages = st.scannedPages.map { p ->
                    if (p.id == id) p.copy(rotationDeg = (p.rotationDeg + 90) % 360) else p
                }
            )
        }
    }

    fun setScannedPageFilter(id: String, filter: ScanFilter) {
        _uiState.update { st ->
            st.copy(
                scannedPages = st.scannedPages.map { p ->
                    if (p.id == id) p.copy(filter = filter) else p
                }
            )
        }
    }

    fun moveScannedPage(index: Int, delta: Int) {
        _uiState.update { st ->
            val list = st.scannedPages.toMutableList()
            val target = index + delta
            if (index in list.indices && target in list.indices) {
                val tmp = list[index]
                list[index] = list[target]
                list[target] = tmp
            }
            st.copy(scannedPages = list)
        }
    }

    fun removeScannedPage(id: String) {
        _uiState.update { st -> st.copy(scannedPages = st.scannedPages.filterNot { it.id == id }) }
    }

    fun clearScannedPages() {
        _uiState.update { it.copy(scannedPages = emptyList()) }
    }

    fun setIdCardSide(isFront: Boolean, uri: Uri) {
        viewModelScope.launch {
            val bmp = OfflineScannerProcessor.loadScaledBitmap(context, uri, 1600) ?: return@launch
            _uiState.update {
                if (isFront) it.copy(idCardFront = bmp) else it.copy(idCardBack = bmp)
            }
        }
    }

    fun saveIdCardPdf(outputName: String) {
        val front = _uiState.value.idCardFront ?: return
        val back = _uiState.value.idCardBack
        viewModelScope.launch {
            runBusy("Building A4 ID Card PDF…") {
                val a4Page = withContext(Dispatchers.Default) {
                    OfflineScannerProcessor.composeIdCardA4Page(front, back)
                }
                val s = preferencesRepository.getSnapshot()
                pdfEngine.imagesToPdf(
                    bitmaps = listOf(a4Page),
                    outputName = outputName.ifBlank { "ID_Card_${System.currentTimeMillis()}" },
                    pageSize = PdfPageSizeOption.A4,
                    margin = PdfMarginOption.NONE,
                    quality = PdfQualityLevel.fromStored(s.pdfDefaultQuality),
                    targetFolder = s.pdfDefaultFolder,
                    operationType = "ID_CARD"
                ).onSuccess {
                    WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update { it.copy(bannerMessage = "Saved ${it.bannerMessage ?: ""}${outputName.ifBlank { "ID Card PDF" }}") }
                }.onFailure { postError(it) }
            }
        }
    }

    fun buildPdfFromScannedPages(
        outputName: String,
        pageSize: PdfPageSizeOption,
        margin: PdfMarginOption,
        quality: PdfQualityLevel
    ) {
        val pages = _uiState.value.scannedPages
        if (pages.isEmpty()) return
        viewModelScope.launch {
            runBusy("Creating PDF…") {
                val processed = withContext(Dispatchers.Default) {
                    pages.map { it.renderProcessed() }
                }
                val s = preferencesRepository.getSnapshot()
                pdfEngine.imagesToPdf(
                    bitmaps = processed,
                    outputName = outputName,
                    pageSize = pageSize,
                    margin = margin,
                    quality = quality,
                    targetFolder = s.pdfDefaultFolder,
                    operationType = "IMAGES_TO_PDF",
                    onProgress = { pct, msg -> _uiState.update { it.copy(progress = pct, progressMessage = msg) } }
                ).onSuccess { res ->
                    WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update { it.copy(bannerMessage = "Saved ${res.historyEntity.name} (${res.historyEntity.pageCount} pages)") }
                }.onFailure { postError(it) }
            }
        }
    }

    fun mergePdfs(uris: List<Uri>, outputName: String) {
        viewModelScope.launch {
            runBusy("Merging PDFs…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.mergePdfs(uris, outputName, s.pdfDefaultFolder) { pct, msg ->
                    _uiState.update { it.copy(progress = pct, progressMessage = msg) }
                }.onSuccess { res ->
                    WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update { it.copy(bannerMessage = "Merged into ${res.historyEntity.name}") }
                }.onFailure { postError(it) }
            }
        }
    }

    fun splitPdf(uri: Uri, rangeSpec: String, outputName: String) {
        viewModelScope.launch {
            runBusy("Extracting pages…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.splitOrExtractPdf(uri, rangeSpec, outputName, s.pdfDefaultFolder) { pct, msg ->
                    _uiState.update { it.copy(progress = pct, progressMessage = msg) }
                }.onSuccess { res ->
                    WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update { it.copy(bannerMessage = "Extracted ${res.historyEntity.pageCount} page(s) to ${res.historyEntity.name}") }
                }.onFailure { postError(it) }
            }
        }
    }

    fun compressPdf(uri: Uri, quality: PdfQualityLevel, outputName: String) {
        viewModelScope.launch {
            runBusy("Compressing PDF…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.compressPdf(uri, quality, outputName, s.pdfDefaultFolder) { pct, msg ->
                    _uiState.update { it.copy(progress = pct, progressMessage = msg) }
                }.onSuccess { res ->
                    WidgetRefreshWorker.updateAllWidgets(context)
                    val summary = "Before: ${com.example.feature.home.formatBytes(res.beforeBytes)} → After: ${com.example.feature.home.formatBytes(res.afterBytes)}"
                    _uiState.update {
                        it.copy(
                            lastCompressionSummary = summary,
                            bannerMessage = "Compressed! $summary"
                        )
                    }
                }.onFailure { postError(it) }
            }
        }
    }

    fun lockPdf(uri: Uri, password: String, outputName: String) {
        viewModelScope.launch {
            runBusy("Encrypting PDF…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.lockPdf(uri, password, outputName, s.pdfDefaultFolder)
                    .onSuccess { res ->
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(bannerMessage = "Locked ${res.historyEntity.name}") }
                    }
                    .onFailure { postError(it) }
            }
        }
    }

    fun unlockPdf(uri: Uri, password: String, outputName: String) {
        viewModelScope.launch {
            runBusy("Unlocking PDF…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.unlockPdf(uri, password, outputName, s.pdfDefaultFolder)
                    .onSuccess { res ->
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(bannerMessage = "Unlocked ${res.historyEntity.name}") }
                    }
                    .onFailure { postError(it) }
            }
        }
    }

    fun signPdf(uri: Uri, signatureBitmap: Bitmap, pageOneBased: Int, placement: String, outputName: String) {
        viewModelScope.launch {
            runBusy("Stamping signature…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.stampSignatureOnPdf(uri, signatureBitmap, pageOneBased, placement, outputName, s.pdfDefaultFolder)
                    .onSuccess { res ->
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(bannerMessage = "Signed page $pageOneBased → ${res.historyEntity.name}") }
                    }
                    .onFailure { postError(it) }
            }
        }
    }

    fun watermarkPdf(uri: Uri, watermarkText: String, outputName: String) {
        viewModelScope.launch {
            runBusy("Applying watermark…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.addTextWatermark(uri, watermarkText, outputName, s.pdfDefaultFolder)
                    .onSuccess { res ->
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(bannerMessage = "Watermarked ${res.historyEntity.name}") }
                    }
                    .onFailure { postError(it) }
            }
        }
    }

    fun exportPdfToImages(uri: Uri, baseName: String) {
        viewModelScope.launch {
            runBusy("Exporting pages as JPEG…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.exportPdfToImages(uri, baseName, s.pdfDefaultFolder) { pct, msg ->
                    _uiState.update { it.copy(progress = pct, progressMessage = msg) }
                }.onSuccess { uris ->
                    WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update { it.copy(bannerMessage = "Exported ${uris.size} page image(s) to Pictures/DroidHub") }
                }.onFailure { postError(it) }
            }
        }
    }

    fun loadPdfForOrganizer(uri: Uri) {
        viewModelScope.launch {
            runBusy("Rendering page thumbnails…") {
                runCatching {
                    val thumbs = pdfEngine.loadPdfPageThumbnails(uri)
                    thumbs.mapIndexed { idx, bmp -> OrganizerPageTile(originalIndex = idx, thumbnail = bmp) }
                }.onSuccess { tiles ->
                    _uiState.update { it.copy(organizerSourceUri = uri, organizerPages = tiles) }
                }.onFailure { postError(it) }
            }
        }
    }

    fun rotateOrganizerPage(idx: Int) {
        _uiState.update { st ->
            val list = st.organizerPages.toMutableList()
            if (idx in list.indices) {
                val cur = list[idx]
                list[idx] = cur.copy(rotationDeg = (cur.rotationDeg + 90) % 360)
            }
            st.copy(organizerPages = list)
        }
    }

    fun moveOrganizerPage(idx: Int, delta: Int) {
        _uiState.update { st ->
            val list = st.organizerPages.toMutableList()
            val t = idx + delta
            if (idx in list.indices && t in list.indices) {
                val tmp = list[idx]; list[idx] = list[t]; list[t] = tmp
            }
            st.copy(organizerPages = list)
        }
    }

    fun deleteOrganizerPage(idx: Int) {
        _uiState.update { st ->
            val list = st.organizerPages.toMutableList()
            if (idx in list.indices && list.size > 1) list.removeAt(idx)
            st.copy(organizerPages = list)
        }
    }

    fun saveOrganizedPdf(outputName: String) {
        val uri = _uiState.value.organizerSourceUri ?: return
        val specs = _uiState.value.organizerPages.map { PdfToolkitEngine.PageTransformSpec(it.originalIndex, it.rotationDeg) }
        viewModelScope.launch {
            runBusy("Saving organized PDF…") {
                val s = preferencesRepository.getSnapshot()
                pdfEngine.organizePdfPages(uri, specs, outputName, s.pdfDefaultFolder)
                    .onSuccess { res ->
                        WidgetRefreshWorker.updateAllWidgets(context)
                        _uiState.update { it.copy(organizerSourceUri = null, organizerPages = emptyList(), bannerMessage = "Saved ${res.historyEntity.name}") }
                    }
                    .onFailure { postError(it) }
            }
        }
    }

    fun runOcr(pdfUri: Uri?, imageUris: List<Uri>, createSearchablePdf: Boolean, outputName: String) {
        viewModelScope.launch {
            runBusy("Running offline OCR…") {
                val bmps = if (pdfUri == null) {
                    imageUris.mapNotNull { OfflineScannerProcessor.loadScaledBitmap(context, it, 1800) }
                } else emptyList()
                val s = preferencesRepository.getSnapshot()
                pdfEngine.runOcrOnPdfOrImages(pdfUri, bmps, outputName, s.pdfDefaultFolder, createSearchablePdf) { pct, msg ->
                    _uiState.update { it.copy(progress = pct, progressMessage = msg) }
                }.onSuccess { (text, pdfRes) ->
                    if (pdfRes != null) WidgetRefreshWorker.updateAllWidgets(context)
                    _uiState.update {
                        it.copy(
                            ocrExtractedText = text.ifBlank { "(No text detected)" },
                            bannerMessage = if (pdfRes != null) "Created searchable PDF: ${pdfRes.historyEntity.name}" else "OCR extracted ${text.length} chars"
                        )
                    }
                }.onFailure { postError(it) }
            }
        }
    }

    fun shareExtractedTextAsTxt(baseName: String) {
        val txt = _uiState.value.ocrExtractedText
        if (txt.isBlank()) return
        viewModelScope.launch {
            val s = preferencesRepository.getSnapshot()
            pdfEngine.saveTextFileToDocuments(txt, baseName.ifBlank { "OCR_Text_${System.currentTimeMillis()}" }, s.pdfDefaultFolder)
                .onSuccess { uri ->
                    shareUri(uri, "text/plain")
                    _uiState.update { it.copy(bannerMessage = "Saved .txt to ${s.pdfDefaultFolder}") }
                }
                .onFailure { postError(it) }
        }
    }

    fun setHistoryQuery(q: String) {
        _uiState.update { it.copy(historyQuery = q) }
    }

    fun renameHistoryItem(id: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            historyDao.rename(id, newName.trim())
            WidgetRefreshWorker.updateAllWidgets(context)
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

    fun updatePdfPreferences(quality: String? = null, folder: String? = null) {
        viewModelScope.launch { preferencesRepository.setPdfSettings(quality, folder) }
    }

    fun openUri(uriString: String, mimeType: String) {
        runCatching {
            val uri = Uri.parse(uriString)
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

    fun shareUri(uri: Uri, mimeType: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private suspend fun runBusy(initialMsg: String, block: suspend () -> Unit) {
        _uiState.update { it.copy(isBusy = true, progress = 0.05f, progressMessage = initialMsg) }
        try {
            block()
        } finally {
            _uiState.update { it.copy(isBusy = false, progress = 0f, progressMessage = "") }
        }
    }

    private fun postError(err: Throwable) {
        _uiState.update { it.copy(bannerMessage = err.localizedMessage ?: "PDF operation failed") }
    }
}
