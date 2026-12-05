package com.example.feature.tools.scanner

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.ScanPdfHistoryDao
import com.example.data.local.ScanPdfHistoryEntity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt

enum class PdfPageSizeOption(val label: String) {
    A4("A4"),
    LETTER("Letter"),
    FIT("Fit image")
}

enum class PdfMarginOption(val label: String, val points: Float) {
    NONE("No margin", 0f),
    NORMAL("Normal", 28f),
    WIDE("Wide", 54f)
}

enum class PdfQualityLevel(val label: String, val jpegQuality: Int, val renderDpiScale: Float) {
    LOW("Low (Compact)", 55, 1.0f),
    MEDIUM("Medium (Balanced)", 78, 1.5f),
    HIGH("High (Sharp)", 92, 2.0f);

    companion object {
        fun fromStored(raw: String): PdfQualityLevel =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MEDIUM
    }
}

data class PdfToolResult(
    val historyEntity: ScanPdfHistoryEntity,
    val outputUri: Uri,
    val beforeBytes: Long = 0L,
    val afterBytes: Long = historyEntity.sizeBytes
)

object PdfRangeParser {
    /**
     * Parses expressions like "1-3, 5, 7-9" into 0-based page indices validated against [totalPages].
     */
    fun parsePageRanges(spec: String, totalPages: Int): Result<List<Int>> {
        if (totalPages <= 0) return Result.failure(IllegalArgumentException("PDF has 0 pages"))
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Enter page numbers, e.g. 1-3, 5"))

        val selected = LinkedHashSet<Int>()
        val tokens = trimmed.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        for (tok in tokens) {
            if ('-' in tok) {
                val parts = tok.split('-').map { it.trim() }
                if (parts.size != 2) return Result.failure(IllegalArgumentException("Invalid range '$tok'"))
                val start = parts[0].toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page '${parts[0]}'"))
                val end = parts[1].toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page '${parts[1]}'"))
                if (start < 1 || end > totalPages || start > end) {
                    return Result.failure(IllegalArgumentException("Range $start-$end out of bounds (1-$totalPages)"))
                }
                for (p in start..end) selected.add(p - 1)
            } else {
                val page = tok.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page '$tok'"))
                if (page < 1 || page > totalPages) {
                    return Result.failure(IllegalArgumentException("Page $page out of bounds (1-$totalPages)"))
                }
                selected.add(page - 1)
            }
        }
        return if (selected.isEmpty()) {
            Result.failure(IllegalArgumentException("No valid pages selected"))
        } else {
            Result.success(selected.toList())
        }
    }

    fun sanitizePdfText(raw: String): String =
        raw.replace(Regex("[^\\x20-\\x7E]"), " ").replace(Regex("\\s+"), " ").trim()
}

@Singleton
class PdfToolkitEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyDao: ScanPdfHistoryDao
) {
    @Volatile
    private var pdfBoxInitialized = false

    private fun ensurePdfBox() {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context)
            pdfBoxInitialized = true
        }
    }

    suspend fun imagesToPdf(
        bitmaps: List<Bitmap>,
        outputName: String,
        pageSize: PdfPageSizeOption,
        margin: PdfMarginOption,
        quality: PdfQualityLevel,
        targetFolder: String,
        operationType: String = "IMAGES_TO_PDF",
        ocrResults: List<OcrPageResult>? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(bitmaps.isNotEmpty()) { "Select at least one image" }
            ensurePdfBox()
            val tempOut = File.createTempFile("droidhub_pdf_", ".pdf", context.cacheDir)
            try {
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    bitmaps.forEachIndexed { idx, bmp ->
                        onProgress((idx + 0.5f) / bitmaps.size, "Adding page ${idx + 1} of ${bitmaps.size}…")
                        val rect = when (pageSize) {
                            PdfPageSizeOption.A4 -> PDRectangle.A4
                            PdfPageSizeOption.LETTER -> PDRectangle.LETTER
                            PdfPageSizeOption.FIT -> PDRectangle(bmp.width.toFloat(), bmp.height.toFloat())
                        }
                        val page = PDPage(rect)
                        doc.addPage(page)
                        val pdImage = JPEGFactory.createFromImage(doc, bmp, quality.jpegQuality / 100f)
                        val m = margin.points
                        val availW = (rect.width - 2f * m).coerceAtLeast(10f)
                        val availH = (rect.height - 2f * m).coerceAtLeast(10f)
                        val scale = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        val drawX = (rect.width - drawW) / 2f
                        val drawY = (rect.height - drawH) / 2f

                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                            val pageOcr = ocrResults?.getOrNull(idx)
                            if (pageOcr != null && pageOcr.blocks.isNotEmpty()) {
                                drawInvisibleOcrLayer(cs, pageOcr, drawX, drawY, drawW, drawH)
                            }
                        }
                    }
                    doc.save(tempOut)
                }
                onProgress(1f, "Saving to $targetFolder…")
                persistPdfResult(
                    sourceFile = tempOut,
                    displayName = ensurePdfExtension(outputName),
                    operationType = operationType,
                    targetFolder = targetFolder,
                    pageCount = bitmaps.size,
                    firstThumb = bitmaps.firstOrNull()
                )
            } finally {
                tempOut.delete()
            }
        }
    }

    suspend fun mergePdfs(
        uris: List<Uri>,
        outputName: String,
        targetFolder: String,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(uris.size >= 2) { "Pick at least 2 PDF files to merge" }
            ensurePdfBox()
            val tempInputs = mutableListOf<File>()
            val tempOut = File.createTempFile("droidhub_merged_", ".pdf", context.cacheDir)
            try {
                val merger = PDFMergerUtility()
                merger.destinationFileName = tempOut.absolutePath
                uris.forEachIndexed { idx, uri ->
                    onProgress((idx + 0.5f) / uris.size, "Reading PDF ${idx + 1} of ${uris.size}…")
                    val f = copyUriToTempFile(uri, "merge_in_$idx")
                    tempInputs += f
                    merger.addSource(f)
                }
                onProgress(0.85f, "Merging PDFs…")
                merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
                val pages = countPdfPages(tempOut)
                val thumb = renderPageThumbnail(tempOut, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "MERGE", targetFolder, pages, thumb)
            } finally {
                tempInputs.forEach { it.delete() }
                tempOut.delete()
            }
        }
    }

    suspend fun splitOrExtractPdf(
        sourceUri: Uri,
        pageSpec: String,
        outputName: String,
        targetFolder: String,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "split_in")
            val tempOut = File.createTempFile("droidhub_split_", ".pdf", context.cacheDir)
            try {
                val outPageCount = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                    val indices = PdfRangeParser.parsePageRanges(pageSpec, src.numberOfPages).getOrThrow()
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                        indices.forEachIndexed { i, pIdx ->
                            onProgress((i + 1f) / indices.size, "Extracting page ${pIdx + 1}…")
                            outDoc.addPage(src.getPage(pIdx))
                        }
                        outDoc.save(tempOut)
                    }
                    indices.size
                }
                val thumb = renderPageThumbnail(tempOut, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "SPLIT", targetFolder, outPageCount, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun compressPdf(
        sourceUri: Uri,
        quality: PdfQualityLevel,
        outputName: String,
        targetFolder: String,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "comp_in")
            val beforeBytes = inFile.length()
            val tempOut = File.createTempFile("droidhub_comp_", ".pdf", context.cacheDir)
            try {
                var pages = 0
                var firstThumb: Bitmap? = null
                ParcelFileDescriptor.open(inFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pages = renderer.pageCount
                        require(pages > 0) { "Empty PDF" }
                        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                            for (i in 0 until pages) {
                                onProgress((i + 0.5f) / pages, "Compressing page ${i + 1}/$pages…")
                                renderer.openPage(i).use { p ->
                                    val w = (p.width * quality.renderDpiScale).roundToInt().coerceIn(400, 2200)
                                    val h = (p.height * quality.renderDpiScale).roundToInt().coerceIn(400, 3000)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    if (i == 0) {
                                        firstThumb = Bitmap.createScaledBitmap(bmp, 220, (220f * h / w).roundToInt().coerceAtLeast(100), true)
                                    }
                                    val rect = PDRectangle(p.width.toFloat(), p.height.toFloat())
                                    val pdPage = PDPage(rect)
                                    outDoc.addPage(pdPage)
                                    val pdImg = JPEGFactory.createFromImage(outDoc, bmp, quality.jpegQuality / 100f)
                                    PDPageContentStream(outDoc, pdPage).use { cs ->
                                        cs.drawImage(pdImg, 0f, 0f, rect.width, rect.height)
                                    }
                                    bmp.recycle()
                                }
                            }
                            outDoc.save(tempOut)
                        }
                    }
                }
                val res = persistPdfResult(tempOut, ensurePdfExtension(outputName), "COMPRESS", targetFolder, pages, firstThumb)
                res.copy(beforeBytes = beforeBytes, afterBytes = res.historyEntity.sizeBytes)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun lockPdf(
        sourceUri: Uri,
        password: String,
        outputName: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(password.isNotBlank()) { "Enter a password to lock this PDF" }
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "lock_in")
            val tempOut = File.createTempFile("droidhub_locked_", ".pdf", context.cacheDir)
            try {
                val pages = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val ap = AccessPermission()
                    val policy = StandardProtectionPolicy(password, password, ap).apply {
                        encryptionKeyLength = 128
                        permissions = ap
                    }
                    doc.protect(policy)
                    doc.save(tempOut)
                    doc.numberOfPages
                }
                val thumb = renderPageThumbnail(inFile, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "LOCK", targetFolder, pages, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun unlockPdf(
        sourceUri: Uri,
        password: String,
        outputName: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "unlock_in")
            val tempOut = File.createTempFile("droidhub_unlocked_", ".pdf", context.cacheDir)
            try {
                val pages = PDDocument.load(inFile, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    doc.isAllSecurityToBeRemoved = true
                    doc.save(tempOut)
                    doc.numberOfPages
                }
                val thumb = renderPageThumbnail(tempOut, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "UNLOCK", targetFolder, pages, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun stampSignatureOnPdf(
        sourceUri: Uri,
        signatureBitmap: Bitmap,
        targetPageOneBased: Int,
        placement: String, // BOTTOM_RIGHT, BOTTOM_CENTER, CENTER
        outputName: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "sign_in")
            val tempOut = File.createTempFile("droidhub_signed_", ".pdf", context.cacheDir)
            try {
                val pages = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val pIdx = (targetPageOneBased - 1).coerceIn(0, (doc.numberOfPages - 1).coerceAtLeast(0))
                    val page = doc.getPage(pIdx)
                    val box = page.mediaBox
                    val sigW = (box.width * 0.28f).coerceAtLeast(80f)
                    val sigH = sigW * (signatureBitmap.height.toFloat() / signatureBitmap.width.coerceAtLeast(1))
                    val (x, y) = when (placement) {
                        "BOTTOM_CENTER" -> ((box.width - sigW) / 2f) to 42f
                        "CENTER" -> ((box.width - sigW) / 2f) to ((box.height - sigH) / 2f)
                        else -> (box.width - sigW - 36f) to 42f
                    }
                    val pdSig = LosslessFactory.createFromImage(doc, signatureBitmap)
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.drawImage(pdSig, x, y, sigW, sigH)
                    }
                    doc.save(tempOut)
                    doc.numberOfPages
                }
                val thumb = renderPageThumbnail(tempOut, (targetPageOneBased - 1).coerceAtLeast(0))
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "SIGN", targetFolder, pages, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun addTextWatermark(
        sourceUri: Uri,
        watermarkText: String,
        outputName: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            val safeText = PdfRangeParser.sanitizePdfText(watermarkText)
            require(safeText.isNotEmpty()) { "Enter watermark text (letters/numbers)" }
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "wm_in")
            val tempOut = File.createTempFile("droidhub_wm_", ".pdf", context.cacheDir)
            try {
                val pages = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val gState = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.25f }
                    for (i in 0 until doc.numberOfPages) {
                        val page = doc.getPage(i)
                        val box = page.mediaBox
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.setGraphicsStateParameters(gState)
                            cs.setNonStrokingColor(120, 120, 120)
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA_BOLD, 42f)
                            val matrix = com.tom_roush.pdfbox.util.Matrix.getRotateInstance(
                                Math.toRadians(35.0),
                                box.width * 0.22f,
                                box.height * 0.35f
                            )
                            cs.setTextMatrix(matrix)
                            cs.showText(safeText)
                            cs.endText()
                        }
                    }
                    doc.save(tempOut)
                    doc.numberOfPages
                }
                val thumb = renderPageThumbnail(tempOut, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "WATERMARK", targetFolder, pages, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    data class PageTransformSpec(val originalIndex: Int, val extraRotationDeg: Int)

    suspend fun organizePdfPages(
        sourceUri: Uri,
        specs: List<PageTransformSpec>,
        outputName: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(specs.isNotEmpty()) { "Keep at least 1 page" }
            ensurePdfBox()
            val inFile = copyUriToTempFile(sourceUri, "org_in")
            val tempOut = File.createTempFile("droidhub_org_", ".pdf", context.cacheDir)
            try {
                PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { out ->
                        specs.forEach { spec ->
                            val page = src.getPage(spec.originalIndex)
                            page.rotation = (page.rotation + spec.extraRotationDeg) % 360
                            out.addPage(page)
                        }
                        out.save(tempOut)
                    }
                }
                val thumb = renderPageThumbnail(tempOut, 0)
                persistPdfResult(tempOut, ensurePdfExtension(outputName), "ORGANIZE", targetFolder, specs.size, thumb)
            } finally {
                inFile.delete()
                tempOut.delete()
            }
        }
    }

    suspend fun exportPdfToImages(
        sourceUri: Uri,
        baseName: String,
        targetFolder: String,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<List<Uri>> = withContext(Dispatchers.IO) {
        runCatching {
            val inFile = copyUriToTempFile(sourceUri, "p2i_in")
            val savedUris = mutableListOf<Uri>()
            var firstThumb: Bitmap? = null
            var totalBytes = 0L
            try {
                ParcelFileDescriptor.open(inFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            onProgress((i + 0.5f) / renderer.pageCount, "Exporting page ${i + 1}/${renderer.pageCount}…")
                            renderer.openPage(i).use { p ->
                                val w = (p.width * 2).coerceIn(600, 2200)
                                val h = (p.height * 2).coerceIn(600, 3000)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                if (i == 0) firstThumb = Bitmap.createScaledBitmap(bmp, 220, (220f * h / w).roundToInt().coerceAtLeast(100), true)
                                val fileName = "${baseName}_page_${i + 1}.jpg"
                                val (uri, len) = saveImageToPictures(bmp, fileName, "Pictures/DroidHub")
                                savedUris += uri
                                totalBytes += len
                                bmp.recycle()
                            }
                        }
                    }
                }
                if (savedUris.isNotEmpty()) {
                    val thumbPath = saveThumbnailFile(firstThumb)
                    historyDao.insert(
                        ScanPdfHistoryEntity(
                            name = "$baseName (${savedUris.size} images)",
                            operationType = "PDF_TO_IMAGES",
                            mimeType = "image/jpeg",
                            relativePath = "Pictures/DroidHub",
                            savedUri = savedUris.first().toString(),
                            thumbnailPath = thumbPath,
                            sizeBytes = totalBytes,
                            pageCount = savedUris.size
                        )
                    )
                }
                savedUris
            } finally {
                inFile.delete()
            }
        }
    }

    suspend fun loadPdfPageThumbnails(sourceUri: Uri, maxPages: Int = 40): List<Bitmap> =
        withContext(Dispatchers.IO) {
            val f = copyUriToTempFile(sourceUri, "thumbs_in")
            try {
                ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount.coerceAtMost(maxPages)
                        (0 until count).map { idx ->
                            renderer.openPage(idx).use { p ->
                                val w = 220
                                val h = (220f * p.height / p.width.coerceAtLeast(1)).roundToInt().coerceIn(120, 360)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }
                    }
                }
            } finally {
                f.delete()
            }
        }

    suspend fun runOcrOnPdfOrImages(
        pdfUri: Uri?,
        bitmaps: List<Bitmap>,
        outputName: String,
        targetFolder: String,
        buildSearchablePdf: Boolean,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<Pair<String, PdfToolResult?>> = withContext(Dispatchers.IO) {
        runCatching {
            val pagesBitmaps = if (pdfUri != null) {
                val f = copyUriToTempFile(pdfUri, "ocr_pdf")
                try {
                    ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { r ->
                            (0 until r.pageCount.coerceAtMost(20)).map { idx ->
                                onProgress((idx + 0.3f) / r.pageCount, "Rendering page ${idx + 1} for OCR…")
                                r.openPage(idx).use { p ->
                                    val w = (p.width * 1.8f).roundToInt().coerceIn(700, 2000)
                                    val h = (p.height * 1.8f).roundToInt().coerceIn(700, 2800)
                                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                                        Canvas(bmp).drawColor(Color.WHITE)
                                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    f.delete()
                }
            } else bitmaps

            require(pagesBitmaps.isNotEmpty()) { "Pick an image or PDF first" }
            val ocrResults = pagesBitmaps.mapIndexed { idx, bmp ->
                onProgress((idx + 0.6f) / pagesBitmaps.size, "Recognizing text on page ${idx + 1}…")
                OfflineScannerProcessor.recognizeTextFromBitmap(bmp, idx)
            }
            val combinedText = ocrResults.joinToString("\n\n--- Page Break ---\n\n") { it.fullText }.trim()
            val pdfRes = if (buildSearchablePdf) {
                imagesToPdf(
                    bitmaps = pagesBitmaps,
                    outputName = outputName,
                    pageSize = PdfPageSizeOption.A4,
                    margin = PdfMarginOption.NONE,
                    quality = PdfQualityLevel.MEDIUM,
                    targetFolder = targetFolder,
                    operationType = "OCR_PDF",
                    ocrResults = ocrResults,
                    onProgress = onProgress
                ).getOrThrow()
            } else null
            combinedText to pdfRes
        }
    }

    suspend fun saveExistingPdfUriToHistory(
        pdfUri: Uri,
        pageCount: Int,
        displayName: String,
        operationType: String,
        targetFolder: String
    ): Result<PdfToolResult> = withContext(Dispatchers.IO) {
        runCatching {
            val f = copyUriToTempFile(pdfUri, "gms_scan")
            try {
                val thumb = renderPageThumbnail(f, 0)
                persistPdfResult(f, ensurePdfExtension(displayName), operationType, targetFolder, pageCount, thumb)
            } finally {
                f.delete()
            }
        }
    }

    suspend fun saveTextFileToDocuments(text: String, baseName: String, targetFolder: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val fileName = "${baseName.removeSuffix(".txt")}.txt"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, targetFolder.trimEnd('/'))
                    }
                    val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                        ?: error("Could not create text file in $targetFolder")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                    uri
                } else {
                    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "DroidHub").apply { mkdirs() }
                    val file = File(dir, fileName)
                    file.writeText(text)
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
            }
        }

    private fun drawInvisibleOcrLayer(
        cs: PDPageContentStream,
        ocr: OcrPageResult,
        drawX: Float,
        drawY: Float,
        drawW: Float,
        drawH: Float
    ) {
        cs.saveGraphicsState()
        cs.setRenderingMode(RenderingMode.NEITHER)
        ocr.blocks.forEach { block ->
            val safe = PdfRangeParser.sanitizePdfText(block.text)
            if (safe.isBlank()) return@forEach
            val bx = drawX + block.leftNorm * drawW
            val by = drawY + (1f - block.bottomNorm) * drawH
            val fontH = ((block.bottomNorm - block.topNorm) * drawH * 0.45f).coerceIn(6f, 22f)
            runCatching {
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, fontH)
                cs.newLineAtOffset(bx, by)
                cs.showText(safe.take(240))
                cs.endText()
            }
        }
        cs.restoreGraphicsState()
    }

    private suspend fun persistPdfResult(
        sourceFile: File,
        displayName: String,
        operationType: String,
        targetFolder: String,
        pageCount: Int,
        firstThumb: Bitmap?
    ): PdfToolResult {
        val folder = targetFolder.ifBlank { "Documents/DroidHub" }.trimStart('/').trimEnd('/')
        val sizeBytes = sourceFile.length()
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Files.getContentUri("external")
            val inserted = context.contentResolver.insert(collection, values)
                ?: error("Could not save PDF into $folder")
            context.contentResolver.openOutputStream(inserted)?.use { out ->
                sourceFile.inputStream().use { inp -> inp.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(inserted, values, null, null)
            inserted
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "DroidHub").apply { mkdirs() }
            val dest = File(dir, displayName)
            sourceFile.copyTo(dest, overwrite = true)
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", dest)
        }

        val thumbPath = saveThumbnailFile(firstThumb)
        val entity = ScanPdfHistoryEntity(
            name = displayName,
            operationType = operationType,
            mimeType = "application/pdf",
            relativePath = folder,
            savedUri = uri.toString(),
            thumbnailPath = thumbPath,
            sizeBytes = sizeBytes,
            pageCount = pageCount
        )
        val rowId = historyDao.insert(entity)
        return PdfToolResult(historyEntity = entity.copy(id = rowId), outputUri = uri)
    }

    private fun saveImageToPictures(bmp: Bitmap, fileName: String, folder: String): Pair<Uri, Long> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, folder)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
                ?: error("Failed to insert image into $folder")
            context.contentResolver.openOutputStream(uri)?.use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            val sz = queryUriSize(uri)
            uri to sz
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "DroidHub").apply { mkdirs() }
            val f = File(dir, fileName)
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f) to f.length()
        }
    }

    private fun saveThumbnailFile(bmp: Bitmap?): String {
        if (bmp == null) return ""
        return runCatching {
            val dir = File(context.filesDir, "scan_thumbs").apply { mkdirs() }
            val file = File(dir, "th_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            file.absolutePath
        }.getOrDefault("")
    }

    private fun renderPageThumbnail(pdfFile: File, pageIndex: Int): Bitmap? = runCatching {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { r ->
                if (pageIndex !in 0 until r.pageCount) return@runCatching null
                r.openPage(pageIndex).use { p ->
                    val w = 220
                    val h = (220f * p.height / p.width.coerceAtLeast(1)).roundToInt().coerceIn(100, 340)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                        Canvas(bmp).drawColor(Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
    }.getOrNull()

    private fun countPdfPages(pdfFile: File): Int = runCatching {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { it.pageCount }
        }
    }.getOrDefault(1)

    private fun copyUriToTempFile(uri: Uri, prefix: String): File {
        val temp = File.createTempFile("${prefix}_", ".pdf", context.cacheDir)
        context.contentResolver.openInputStream(uri)?.use { inp ->
            FileOutputStream(temp).use { out -> inp.copyTo(out) }
        } ?: error("Unable to open PDF URI")
        return temp
    }

    private fun queryUriSize(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    private fun ensurePdfExtension(name: String): String {
        val clean = name.trim().ifBlank { "DroidHub_Scan_${System.currentTimeMillis()}" }
        return if (clean.endsWith(".pdf", ignoreCase = true)) clean else "$clean.pdf"
    }
}
