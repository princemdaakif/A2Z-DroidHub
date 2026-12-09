package com.example.feature.tools.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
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
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% Offline PDF Organize, Optimize, Secure, Watermark, Image Resize, Sign, ID Card & OCR Engine.
 * Streams up to 100 MB page-by-page using PDFBox temp-file backing, recycles bitmaps per page,
 * supports instant cancellation with temp-file cleanup, and never accesses the network.
 */
@Singleton
class PdfToolkitEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyDao: ScanPdfHistoryDao
) {
    @Volatile
    private var pdfBoxReady = false

    fun ensurePdfBoxInitialized() {
        if (!pdfBoxReady) {
            synchronized(this) {
                if (!pdfBoxReady) {
                    runCatching { PDFBoxResourceLoader.init(context.applicationContext) }
                    pdfBoxReady = true
                }
            }
        }
    }

    internal fun timestampSuffix(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    internal suspend fun recordHistoryIfAllowed(
        saveHistory: Boolean,
        result: PdfToolkitResult
    ) {
        if (!saveHistory) return
        runCatching {
            historyDao.insert(
                ScanPdfHistoryEntity(
                    name = result.displayName,
                    operationType = result.toolId.title,
                    mimeType = result.mimeType,
                    relativePath = "Documents/DroidHub",
                    savedUri = result.uri.toString(),
                    sizeBytes = result.afterBytes,
                    pageCount = result.pageCount
                )
            )
        }
    }

    fun parsePageRange(rangeSpec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = rangeSpec.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()
        val result = linkedSetOf<Int>()
        trimmed.split(",", ";").forEach { part ->
            val token = part.trim()
            if (token.isEmpty()) return@forEach
            if (token.contains("-")) {
                val bounds = token.split("-")
                val start = bounds.getOrNull(0)?.trim()?.toIntOrNull()
                val end = bounds.getOrNull(1)?.trim()?.toIntOrNull()
                if (start != null && end != null) {
                    val lo = minOf(start, end).coerceIn(1, totalPages)
                    val hi = maxOf(start, end).coerceIn(1, totalPages)
                    for (p in lo..hi) result += (p - 1)
                }
            } else {
                val single = token.toIntOrNull()
                if (single != null && single in 1..totalPages) result += (single - 1)
            }
        }
        return result.toList()
    }

    suspend fun getPdfPageCount(uri: Uri): Int = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val temp = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "cnt_", ".pdf")
        try {
            PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                doc.numberOfPages
            }
        } catch (e: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(e), e)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(temp)
        }
    }

    suspend fun loadPdfThumbnails(
        uri: Uri,
        maxPages: Int = 36,
        thumbWidthPx: Int = 220
    ): Pair<Int, List<PdfPagePreviewItem>> = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val temp = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "thumb_", ".pdf")
        try {
            val totalPages = PDDocument.load(temp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                doc.numberOfPages
            }
            val count = min(totalPages, maxPages)
            val items = mutableListOf<PdfPagePreviewItem>()
            for (idx in 0 until count) {
                currentCoroutineContext().ensureActive()
                val bmp = renderSinglePageBitmap(temp, idx, targetWidthPx = thumbWidthPx)
                items += PdfPagePreviewItem(pageIndex = idx, thumbnail = bmp)
            }
            totalPages to items
        } catch (e: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(e), e)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(temp)
        }
    }

    /**
     * Renders a single PDF page to a Bitmap using Android's native PdfRenderer when available,
     * with an automatic fallback to PDFBox's pure-Java PDFRenderer (also supports JVM/Robolectric).
     */
    internal fun renderSinglePageBitmap(
        pdfFile: File,
        pageIndexZeroBased: Int,
        dpi: Int? = null,
        targetWidthPx: Int? = null
    ): Bitmap {
        val nativeBmp = runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndexZeroBased !in 0 until renderer.pageCount) return@runCatching null
                    renderer.openPage(pageIndexZeroBased).use { page ->
                        val w: Int
                        val h: Int
                        if (targetWidthPx != null) {
                            w = targetWidthPx.coerceIn(64, 2400)
                            h = ((page.height.toFloat() / page.width.coerceAtLeast(1)) * w).roundToInt().coerceIn(64, 3200)
                        } else {
                            val scale = (dpi ?: 150) / 72f
                            w = (page.width * scale).roundToInt().coerceIn(120, 3200)
                            h = (page.height * scale).roundToInt().coerceIn(120, 4200)
                        }
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
        if (nativeBmp != null) return nativeBmp

        ensurePdfBoxInitialized()
        return PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val renderer = PDFRenderer(doc)
            val effectiveDpi = dpi ?: if (targetWidthPx != null) {
                val pagePt = doc.getPage(pageIndexZeroBased).mediaBox.width.coerceAtLeast(100f)
                ((targetWidthPx / pagePt) * 72f).coerceIn(36f, 150f)
            } else 120f
            renderer.renderImageWithDPI(pageIndexZeroBased, effectiveDpi.toFloat())
        }
    }

    internal fun decodeOrientedBitmap(
        file: File,
        maxDimensionPx: Int = 2200
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw PdfToolkitException(PdfToolkitError.CorruptedFile("Selected image could not be decoded."))
        }
        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxSide / (sample * 2) >= maxDimensionPx) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            ?: throw PdfToolkitException(PdfToolkitError.CorruptedFile("Could not decode image file."))
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return raw
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    // =========================================================================
    // 1. ORGANIZE TOOLS (Merge, Split, Rotate, Delete, Reorder, Insert Image)
    // =========================================================================

    suspend fun mergePdfs(
        uris: List<Uri>,
        outputName: String = "Merged_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        if (uris.size < 2) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Select at least 2 PDF files to merge."))
        }
        ensurePdfBoxInitialized()
        val tempInputs = mutableListOf<File>()
        val outFile = PdfToolkitStorage.createTempFile(context, "merged_", ".pdf")
        try {
            var beforeBytes = 0L
            var totalPages = 0
            uris.forEachIndexed { idx, uri ->
                currentCoroutineContext().ensureActive()
                onProgress(ProcessingProgress("Reading file ${idx + 1} of ${uris.size}", (idx.toFloat() / (uris.size * 2f)).coerceIn(0.05f, 0.45f)))
                val tmp = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "m_in_", ".pdf")
                tempInputs += tmp
                beforeBytes += tmp.length()
                PDDocument.load(tmp, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                    if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                    totalPages += doc.numberOfPages
                }
            }
            onProgress(ProcessingProgress("Writing merged PDF", 0.7f, "$totalPages pages"))
            val merger = PDFMergerUtility().apply {
                destinationFileName = outFile.absolutePath
                tempInputs.forEach { addSource(it) }
            }
            merger.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
            currentCoroutineContext().ensureActive()
            onProgress(ProcessingProgress("Saving", 0.92f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.MERGE_PDF,
                beforeBytes = beforeBytes,
                afterBytes = outFile.length(),
                pageCount = totalPages
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempList(tempInputs)
            PdfToolkitStorage.cleanupTempFiles(outFile)
        }
    }

    suspend fun splitPdf(
        uri: Uri,
        rangeSpec: String = "",
        selectedZeroBasedPages: Set<Int> = emptySet(),
        outputName: String = "Split_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "sp_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "sp_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                if (src.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (src.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                val indices = if (selectedZeroBasedPages.isNotEmpty()) {
                    selectedZeroBasedPages.filter { it in 0 until src.numberOfPages }.sorted()
                } else {
                    parsePageRange(rangeSpec, src.numberOfPages)
                }
                if (indices.isEmpty()) {
                    throw PdfToolkitException(PdfToolkitError.InvalidInput("Choose at least one valid page (1–${src.numberOfPages})."))
                }
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    indices.forEachIndexed { pos, pageIdx ->
                        currentCoroutineContext().ensureActive()
                        onProgress(ProcessingProgress("Processing page ${pos + 1} of ${indices.size}", 0.2f + 0.6f * (pos + 1f) / indices.size))
                        outDoc.importPage(src.getPage(pageIdx))
                    }
                    onProgress(ProcessingProgress("Writing", 0.86f))
                    outDoc.save(outFile)
                    pageCount = outDoc.numberOfPages
                }
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.SPLIT_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun rotatePdf(
        uri: Uri,
        angle: RotateAngle,
        selectedZeroBasedPages: Set<Int> = emptySet(), // empty = all pages
        outputName: String = "Rotated_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "rot_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "rot_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                val targetSet = if (selectedZeroBasedPages.isEmpty()) (0 until pageCount).toSet() else selectedZeroBasedPages
                for (i in 0 until pageCount) {
                    currentCoroutineContext().ensureActive()
                    onProgress(ProcessingProgress("Processing page ${i + 1} of $pageCount", 0.2f + 0.6f * (i + 1f) / pageCount))
                    if (i in targetSet) {
                        val page = doc.getPage(i)
                        page.rotation = (page.rotation + angle.degrees) % 360
                    }
                }
                onProgress(ProcessingProgress("Writing", 0.85f))
                doc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.ROTATE_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun deletePages(
        uri: Uri,
        pagesToDeleteZeroBased: Set<Int>,
        outputName: String = "Trimmed_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        if (pagesToDeleteZeroBased.isEmpty()) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Select at least one page to delete."))
        }
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "del_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "del_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val remainingCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                if (src.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                val keepIndices = (0 until src.numberOfPages).filter { it !in pagesToDeleteZeroBased }
                if (keepIndices.isEmpty()) {
                    throw PdfToolkitException(PdfToolkitError.InvalidInput("Cannot delete every page. Keep at least 1 page."))
                }
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    keepIndices.forEachIndexed { pos, idx ->
                        currentCoroutineContext().ensureActive()
                        onProgress(ProcessingProgress("Processing page ${pos + 1} of ${keepIndices.size}", 0.2f + 0.6f * (pos + 1f) / keepIndices.size))
                        outDoc.importPage(src.getPage(idx))
                    }
                    onProgress(ProcessingProgress("Writing", 0.85f))
                    outDoc.save(outFile)
                    remainingCount = outDoc.numberOfPages
                }
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.DELETE_PAGES,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = remainingCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun reorderPages(
        uri: Uri,
        orderedZeroBasedIndices: List<Int>,
        outputName: String = "Reordered_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        if (orderedZeroBasedIndices.isEmpty()) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Page order cannot be empty."))
        }
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "reo_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "reo_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                if (src.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                val valid = orderedZeroBasedIndices.filter { it in 0 until src.numberOfPages }
                if (valid.isEmpty()) throw PdfToolkitException(PdfToolkitError.InvalidInput("No valid pages in new order."))
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    valid.forEachIndexed { pos, idx ->
                        currentCoroutineContext().ensureActive()
                        onProgress(ProcessingProgress("Processing page ${pos + 1} of ${valid.size}", 0.2f + 0.6f * (pos + 1f) / valid.size))
                        outDoc.importPage(src.getPage(idx))
                    }
                    onProgress(ProcessingProgress("Writing", 0.85f))
                    outDoc.save(outFile)
                    pageCount = outDoc.numberOfPages
                }
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.REORDER_PAGES,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun insertImageInPdf(
        pdfUri: Uri,
        options: InsertImageOptions,
        outputName: String = "ImageInserted_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val imgUri = options.imageUri
            ?: throw PdfToolkitException(PdfToolkitError.InvalidInput("Choose an image to insert into the PDF."))
        val pdfFile = PdfToolkitStorage.copyUriToTempStreaming(context, pdfUri, "ins_pdf_", ".pdf")
        val imgFile = PdfToolkitStorage.copyUriToTempStreaming(context, imgUri, "ins_img_", ".img")
        val outFile = PdfToolkitStorage.createTempFile(context, "ins_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.2f))
            val bmp = decodeOrientedBitmap(imgFile, maxDimensionPx = 2000)
            val pageCount: Int
            try {
                PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                    if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                    pageCount = doc.numberOfPages
                    val idx = (options.targetPageOneBased - 1).coerceIn(0, pageCount - 1)
                    onProgress(ProcessingProgress("Processing page ${idx + 1} of $pageCount", 0.55f))
                    val page = doc.getPage(idx)
                    val box = page.mediaBox
                    val pdImage = LosslessFactory.createFromImage(doc, bmp)
                    val scaleFrac = (options.sizePercent.coerceIn(10, 95)) / 100f
                    val targetW = box.width * scaleFrac
                    val targetH = targetW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                    val finalH = min(targetH, box.height * 0.9f)
                    val finalW = finalH * (bmp.width.toFloat() / bmp.height.coerceAtLeast(1))
                    val margin = 24f
                    val (drawX, drawY) = when (options.position) {
                        OverlayPosition.TOP_LEFT -> margin to (box.height - finalH - margin)
                        OverlayPosition.TOP_RIGHT -> (box.width - finalW - margin) to (box.height - finalH - margin)
                        OverlayPosition.BOTTOM_LEFT -> margin to margin
                        OverlayPosition.BOTTOM_RIGHT -> (box.width - finalW - margin) to margin
                        OverlayPosition.CENTER, OverlayPosition.DIAGONAL ->
                            ((box.width - finalW) / 2f) to ((box.height - finalH) / 2f)
                    }
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.drawImage(pdImage, drawX, drawY, finalW, finalH)
                    }
                    onProgress(ProcessingProgress("Writing", 0.85f))
                    doc.save(outFile)
                }
            } finally {
                bmp.recycle()
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.INSERT_IMAGES,
                beforeBytes = pdfFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(pdfFile, imgFile, outFile)
        }
    }

    // =========================================================================
    // 2. OPTIMIZE & SECURE TOOLS (Compress, Protect, Unlock, Watermark)
    // =========================================================================

    suspend fun compressPdf(
        uri: Uri,
        preset: CompressPreset,
        outputName: String = "Compressed_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "cmp_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "cmp_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val totalPages: Int
            val pageBoxes = mutableListOf<PDRectangle>()
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { src ->
                if (src.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (src.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                totalPages = src.numberOfPages
                for (i in 0 until totalPages) {
                    val p = src.getPage(i)
                    val b = p.mediaBox
                    val rot = ((p.rotation % 360) + 360) % 360
                    pageBoxes += if (rot == 90 || rot == 270) PDRectangle(b.height, b.width) else PDRectangle(b.width, b.height)
                }
            }
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                for (i in 0 until totalPages) {
                    currentCoroutineContext().ensureActive()
                    onProgress(ProcessingProgress("Processing page ${i + 1} of $totalPages", 0.15f + 0.65f * (i + 1f) / totalPages))
                    val bmp = renderSinglePageBitmap(inFile, i, dpi = preset.dpi)
                    try {
                        val rect = pageBoxes[i]
                        val newPage = PDPage(rect)
                        outDoc.addPage(newPage)
                        val pdImage = JPEGFactory.createFromImage(outDoc, bmp, preset.jpegQuality / 100f)
                        PDPageContentStream(outDoc, newPage).use { cs ->
                            cs.drawImage(pdImage, 0f, 0f, rect.width, rect.height)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
                onProgress(ProcessingProgress("Writing", 0.86f))
                outDoc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val warnings = if (outFile.length() >= inFile.length()) {
                listOf("Original PDF was already tightly compressed; image re-encoding produced a similar or larger file.")
            } else emptyList()
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.COMPRESS_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = totalPages,
                warnings = warnings
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun protectPdf(
        uri: Uri,
        options: ProtectPdfOptions,
        outputName: String = "Protected_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        if (options.openPassword.isBlank() && options.ownerPassword.isBlank()) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Enter an open password or owner password."))
        }
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "prot_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "prot_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.2f))
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf("This PDF is already protected. Unlock it first."))
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                onProgress(ProcessingProgress("Applying encryption & permissions", 0.55f))
                val ap = AccessPermission().apply {
                    setCanPrint(options.allowPrinting)
                    setCanPrintDegraded(options.allowPrinting)
                    setCanModify(options.allowEditing)
                    setCanModifyAnnotations(options.allowEditing)
                    setCanAssembleDocument(options.allowEditing)
                    setCanFillInForm(options.allowEditing)
                    setCanExtractContent(options.allowCopying)
                    setCanExtractForAccessibility(true)
                }
                val ownerPwd = options.ownerPassword.ifBlank { options.openPassword }
                val policy = StandardProtectionPolicy(ownerPwd, options.openPassword, ap).apply {
                    encryptionKeyLength = 128
                    permissions = ap
                }
                doc.protect(policy)
                onProgress(ProcessingProgress("Writing", 0.84f))
                doc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.PROTECT_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun unlockPdf(
        uri: Uri,
        password: String,
        outputName: String = "Unlocked_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "unl_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "unl_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading & verifying password", 0.25f))
            val pageCount: Int
            PDDocument.load(inFile, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                onProgress(ProcessingProgress("Removing protection", 0.6f))
                doc.isAllSecurityToBeRemoved = true
                onProgress(ProcessingProgress("Writing", 0.85f))
                doc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.UNLOCK_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun watermarkPdf(
        uri: Uri,
        options: WatermarkOptions,
        outputName: String = "Watermarked_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        if (!options.isLogoMode && options.text.isBlank()) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Enter watermark text or switch to Logo watermark."))
        }
        if (options.isLogoMode && options.logoUri == null) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick a logo image to place as a watermark."))
        }
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "wm_in_", ".pdf")
        val logoFile = if (options.isLogoMode && options.logoUri != null) {
            PdfToolkitStorage.copyUriToTempStreaming(context, options.logoUri, "wm_logo_", ".img")
        } else null
        val outFile = PdfToolkitStorage.createTempFile(context, "wm_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val logoBmp = logoFile?.let { decodeOrientedBitmap(it, maxDimensionPx = 1200) }
            val pageCount: Int
            try {
                PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                    if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                    pageCount = doc.numberOfPages
                    val targetPages = parsePageRange(options.pageRange, pageCount).toSet()
                    val alpha = (options.opacityPercent.coerceIn(5, 100)) / 100f
                    val pdLogo = logoBmp?.let { LosslessFactory.createFromImage(doc, it) }
                    val safeText = options.text.replace(Regex("[^\\x20-\\x7E]"), " ").ifBlank { "WATERMARK" }

                    for (i in 0 until pageCount) {
                        currentCoroutineContext().ensureActive()
                        onProgress(ProcessingProgress("Processing page ${i + 1} of $pageCount", 0.2f + 0.6f * (i + 1f) / pageCount))
                        if (i !in targetPages) continue
                        val page = doc.getPage(i)
                        val box = page.mediaBox
                        val gs = PDExtendedGraphicsState().apply {
                            nonStrokingAlphaConstant = alpha
                            strokingAlphaConstant = alpha
                        }
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.setGraphicsStateParameters(gs)
                            if (options.isLogoMode && pdLogo != null && logoBmp != null) {
                                val targetW = box.width * (options.sizePercent.coerceIn(10, 85) / 100f)
                                val targetH = targetW * (logoBmp.height.toFloat() / logoBmp.width.coerceAtLeast(1))
                                val m = 28f
                                val (x, y) = when (options.position) {
                                    OverlayPosition.TOP_LEFT -> m to (box.height - targetH - m)
                                    OverlayPosition.TOP_RIGHT -> (box.width - targetW - m) to (box.height - targetH - m)
                                    OverlayPosition.BOTTOM_LEFT -> m to m
                                    OverlayPosition.BOTTOM_RIGHT -> (box.width - targetW - m) to m
                                    OverlayPosition.CENTER, OverlayPosition.DIAGONAL ->
                                        ((box.width - targetW) / 2f) to ((box.height - targetH) / 2f)
                                }
                                cs.drawImage(pdLogo, x, y, targetW, targetH)
                            } else {
                                val font = PDType1Font.HELVETICA_BOLD
                                val fontSize = (options.sizePercent.coerceIn(12, 96)).toFloat()
                                val textWidth = runCatching { font.getStringWidth(safeText) / 1000f * fontSize }.getOrDefault(safeText.length * fontSize * 0.5f)
                                cs.setNonStrokingColor(90, 96, 112)
                                cs.beginText()
                                cs.setFont(font, fontSize)
                                val m = 36f
                                when (options.position) {
                                    OverlayPosition.DIAGONAL -> {
                                        val cx = box.width / 2f - textWidth * 0.35f
                                        val cy = box.height / 2f - textWidth * 0.25f
                                        cs.setTextMatrix(PdfMatrix.getRotateInstance(Math.toRadians(40.0), cx.coerceAtLeast(m), cy.coerceAtLeast(m)))
                                    }
                                    OverlayPosition.CENTER -> {
                                        cs.newLineAtOffset(((box.width - textWidth) / 2f).coerceAtLeast(m), box.height / 2f)
                                    }
                                    OverlayPosition.TOP_LEFT -> cs.newLineAtOffset(m, box.height - fontSize - m)
                                    OverlayPosition.TOP_RIGHT -> cs.newLineAtOffset((box.width - textWidth - m).coerceAtLeast(m), box.height - fontSize - m)
                                    OverlayPosition.BOTTOM_LEFT -> cs.newLineAtOffset(m, m)
                                    OverlayPosition.BOTTOM_RIGHT -> cs.newLineAtOffset((box.width - textWidth - m).coerceAtLeast(m), m)
                                }
                                cs.showText(safeText)
                                cs.endText()
                            }
                        }
                    }
                    onProgress(ProcessingProgress("Writing", 0.85f))
                    doc.save(outFile)
                }
            } finally {
                logoBmp?.recycle()
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.WATERMARK_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, logoFile, outFile)
        }
    }

    // =========================================================================
    // 3. IMAGES TOOL: RESIZE JPG
    // =========================================================================

    suspend fun resizeJpgs(
        uris: List<Uri>,
        options: ResizeJpgOptions,
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) throw PdfToolkitException(PdfToolkitError.InvalidInput("Select at least one image to resize."))
        val savedUris = mutableListOf<Uri>()
        var beforeTotal = 0L
        var afterTotal = 0L
        var firstDisplayName = ""
        val stamp = timestampSuffix()

        uris.forEachIndexed { idx, uri ->
            currentCoroutineContext().ensureActive()
            onProgress(ProcessingProgress("Processing image ${idx + 1} of ${uris.size}", (idx.toFloat() / uris.size).coerceIn(0.05f, 0.9f)))
            val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "rsz_in_", ".img")
            val outFile = PdfToolkitStorage.createTempFile(context, "rsz_out_", ".jpg")
            try {
                beforeTotal += inFile.length()
                val srcBmp = decodeOrientedBitmap(inFile, maxDimensionPx = 4096)
                val scaled = try {
                    val (dstW, dstH) = when (options.mode) {
                        ResizeMode.PERCENTAGE -> {
                            val factor = options.scalePercent.coerceIn(5, 200) / 100f
                            (srcBmp.width * factor).roundToInt().coerceIn(16, 4096) to
                                (srcBmp.height * factor).roundToInt().coerceIn(16, 4096)
                        }
                        ResizeMode.EXACT -> {
                            val reqW = options.targetWidthPx.coerceIn(16, 4096)
                            val reqH = options.targetHeightPx.coerceIn(16, 4096)
                            if (options.keepAspectRatio) {
                                val ratio = min(reqW.toFloat() / srcBmp.width, reqH.toFloat() / srcBmp.height)
                                (srcBmp.width * ratio).roundToInt().coerceAtLeast(16) to
                                    (srcBmp.height * ratio).roundToInt().coerceAtLeast(16)
                            } else {
                                reqW to reqH
                            }
                        }
                    }
                    Bitmap.createScaledBitmap(srcBmp, dstW, dstH, true)
                } finally {
                    srcBmp.recycle()
                }
                try {
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, options.jpegQuality.coerceIn(30, 100), fos)
                    }
                } finally {
                    scaled.recycle()
                }
                afterTotal += outFile.length()
                val name = if (uris.size == 1) "Resized_$stamp.jpg" else "Resized_${stamp}_${idx + 1}.jpg"
                if (firstDisplayName.isEmpty()) firstDisplayName = name
                savedUris += PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, name, "image/jpeg")
            } catch (t: Throwable) {
                throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
            } finally {
                PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
            }
        }
        onProgress(ProcessingProgress("Saving", 0.96f))
        val result = PdfToolkitResult(
            uri = savedUris.first(),
            additionalUris = savedUris.drop(1),
            displayName = firstDisplayName,
            mimeType = "image/jpeg",
            toolId = PdfToolId.RESIZE_JPG,
            beforeBytes = beforeTotal,
            afterBytes = afterTotal,
            pageCount = savedUris.size
        )
        recordHistoryIfAllowed(saveHistory, result)
        result
    }

    // =========================================================================
    // 4. PRESERVED SCANNER / ID CARD / SIGNATURE / OCR TOOLS
    // =========================================================================

    suspend fun createIdCardA4Pdf(
        frontUri: Uri,
        backUri: Uri?,
        outputName: String = "IDCard_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val frontFile = PdfToolkitStorage.copyUriToTempStreaming(context, frontUri, "id_f_", ".img")
        val backFile = backUri?.let { PdfToolkitStorage.copyUriToTempStreaming(context, it, "id_b_", ".img") }
        val outFile = PdfToolkitStorage.createTempFile(context, "id_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Building A4 ID Card layout", 0.45f))
            val frontBmp = decodeOrientedBitmap(frontFile, maxDimensionPx = 1800)
            val backBmp = backFile?.let { decodeOrientedBitmap(it, maxDimensionPx = 1800) }
            try {
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    val box = page.mediaBox
                    val cardW = box.width * 0.68f
                    val cardH = cardW * 0.63f
                    val x = (box.width - cardW) / 2f
                    val frontImg = JPEGFactory.createFromImage(doc, frontBmp, 0.9f)
                    val backImg = backBmp?.let { JPEGFactory.createFromImage(doc, it, 0.9f) }
                    PDPageContentStream(doc, page).use { cs ->
                        cs.drawImage(frontImg, x, box.height - cardH - 80f, cardW, cardH)
                        if (backImg != null) {
                            cs.drawImage(backImg, x, box.height - cardH * 2f - 130f, cardW, cardH)
                        }
                    }
                    doc.save(outFile)
                }
            } finally {
                frontBmp.recycle()
                backBmp?.recycle()
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.ID_CARD_SCAN,
                beforeBytes = frontFile.length() + (backFile?.length() ?: 0L),
                afterBytes = outFile.length(),
                pageCount = 1
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(frontFile, backFile, outFile)
        }
    }

    suspend fun signPdf(
        pdfUri: Uri,
        signatureBitmap: Bitmap,
        targetPageOneBased: Int,
        xFraction: Float = 0.62f,
        yFractionFromBottom: Float = 0.12f,
        widthFraction: Float = 0.28f,
        outputName: String = "Signed_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, pdfUri, "sig_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "sig_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.2f))
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                val idx = (targetPageOneBased - 1).coerceIn(0, pageCount - 1)
                onProgress(ProcessingProgress("Placing signature on page ${idx + 1}", 0.55f))
                val page = doc.getPage(idx)
                val box = page.mediaBox
                val pdSig = LosslessFactory.createFromImage(doc, signatureBitmap)
                val sigW = box.width * widthFraction.coerceIn(0.1f, 0.7f)
                val sigH = sigW * (signatureBitmap.height.toFloat() / signatureBitmap.width.coerceAtLeast(1))
                val drawX = (box.width * xFraction).coerceIn(12f, (box.width - sigW - 12f).coerceAtLeast(12f))
                val drawY = (box.height * yFractionFromBottom).coerceIn(12f, (box.height - sigH - 12f).coerceAtLeast(12f))
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.drawImage(pdSig, drawX, drawY, sigW, sigH)
                }
                onProgress(ProcessingProgress("Writing", 0.85f))
                doc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.SIGN_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun createSearchableOcrPdf(
        sourceUri: Uri,
        isPdfInput: Boolean,
        outputName: String = "Searchable_OCR_${timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, sourceUri, "ocr_in_", if (isPdfInput) ".pdf" else ".img")
        val outFile = PdfToolkitStorage.createTempFile(context, "ocr_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val allText = StringBuilder()
            val pageCount: Int
            if (isPdfInput) {
                val total = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                    if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                    doc.numberOfPages
                }
                pageCount = total
                PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                    for (i in 0 until total) {
                        currentCoroutineContext().ensureActive()
                        onProgress(ProcessingProgress("Running OCR on page ${i + 1} of $total", 0.15f + 0.65f * (i + 1f) / total))
                        val bmp = renderSinglePageBitmap(inFile, i, dpi = 160)
                        try {
                            val ocr = runCatching { OfflineScannerProcessor.recognizeTextFromBitmap(bmp) }.getOrNull()
                            val text = ocr?.fullText.orEmpty()
                            if (text.isNotBlank()) {
                                if (allText.isNotEmpty()) allText.append("\n\n--- Page ${i + 1} ---\n")
                                allText.append(text)
                            }
                            addSearchableBitmapPage(outDoc, bmp, text)
                        } finally {
                            bmp.recycle()
                        }
                    }
                    onProgress(ProcessingProgress("Writing", 0.86f))
                    outDoc.save(outFile)
                }
            } else {
                pageCount = 1
                val bmp = decodeOrientedBitmap(inFile, maxDimensionPx = 2200)
                try {
                    onProgress(ProcessingProgress("Running offline OCR", 0.45f))
                    val ocr = runCatching { OfflineScannerProcessor.recognizeTextFromBitmap(bmp) }.getOrNull()
                    val text = ocr?.fullText.orEmpty()
                    allText.append(text)
                    PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
                        addSearchableBitmapPage(outDoc, bmp, text)
                        onProgress(ProcessingProgress("Writing", 0.85f))
                        outDoc.save(outFile)
                    }
                } finally {
                    bmp.recycle()
                }
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.OCR_SEARCHABLE_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                extractedText = allText.toString().ifBlank { "No text detected on these pages." }
            )
            recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    private fun addSearchableBitmapPage(doc: PDDocument, bmp: Bitmap, extractedText: String) {
        val page = PDPage(PDRectangle.A4)
        doc.addPage(page)
        val box = page.mediaBox
        val scale = min(box.width / bmp.width.coerceAtLeast(1), box.height / bmp.height.coerceAtLeast(1))
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val x = (box.width - drawW) / 2f
        val y = (box.height - drawH) / 2f
        val pdImg = JPEGFactory.createFromImage(doc, bmp, 0.84f)
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(pdImg, x, y, drawW, drawH)
            if (extractedText.isNotBlank()) {
                val safeLines = extractedText.lines()
                    .map { it.replace(Regex("[^\\x20-\\x7E]"), " ").trim() }
                    .filter { it.isNotEmpty() }
                    .take(80)
                if (safeLines.isNotEmpty()) {
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 8f)
                    cs.setRenderingMode(com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode.NEITHER)
                    cs.newLineAtOffset(18f, box.height - 24f)
                    safeLines.forEach { line ->
                        runCatching {
                            cs.showText(line.take(120))
                            cs.newLineAtOffset(0f, -10f)
                        }
                    }
                    cs.endText()
                }
            }
        }
    }
}
