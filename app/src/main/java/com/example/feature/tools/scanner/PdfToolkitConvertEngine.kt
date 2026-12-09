package com.example.feature.tools.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.text.LineBreaker
import android.net.Uri
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min

/**
 * 100% Offline Convert-to-PDF and Convert-from-PDF Engine:
 * - To PDF: JPG to PDF, Text to PDF (10 fonts), CSV/Excel (.csv/.xlsx/.xls) to PDF, Word (.docx) to PDF, PPT (.pptx) to PDF
 * - From PDF: PDF to JPG (quality & DPI), PDF to Word (Editable + OCR fallback / Looks identical), PDF to PPT (Image / Text slides), PDF to Excel (.xlsx table extraction)
 */
@Singleton
class PdfToolkitConvertEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coreEngine: PdfToolkitEngine
) {
    // =========================================================================
    // 1. CONVERT TO PDF
    // =========================================================================

    suspend fun jpgToPdf(
        imageUris: List<Uri>,
        pageSize: PageSizePreset = PageSizePreset.A4,
        margin: PdfMarginPreset = PdfMarginPreset.SMALL,
        jpegQuality: Int = 85,
        outputName: String = "Images_${coreEngine.timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        if (imageUris.isEmpty()) {
            throw PdfToolkitException(PdfToolkitError.InvalidInput("Pick at least one image to convert to PDF."))
        }
        coreEngine.ensurePdfBoxInitialized()
        val outFile = PdfToolkitStorage.createTempFile(context, "jpg2pdf_", ".pdf")
        var beforeBytes = 0L
        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                imageUris.forEachIndexed { idx, uri ->
                    currentCoroutineContext().ensureActive()
                    onProgress(
                        ProcessingProgress(
                            "Processing page ${idx + 1} of ${imageUris.size}",
                            (idx.toFloat() / imageUris.size).coerceIn(0.05f, 0.85f)
                        )
                    )
                    val imgFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "img_", ".img")
                    try {
                        beforeBytes += imgFile.length()
                        val bmp = coreEngine.decodeOrientedBitmap(imgFile, maxDimensionPx = 2400)
                        try {
                            val rect = when (pageSize) {
                                PageSizePreset.A4 -> PDRectangle.A4
                                PageSizePreset.LETTER -> PDRectangle.LETTER
                                PageSizePreset.FIT_IMAGE -> PDRectangle(bmp.width.toFloat(), bmp.height.toFloat())
                            }
                            val page = PDPage(rect)
                            doc.addPage(page)
                            val m = if (pageSize == PageSizePreset.FIT_IMAGE) 0f else margin.marginPt
                            val availW = (rect.width - m * 2f).coerceAtLeast(32f)
                            val availH = (rect.height - m * 2f).coerceAtLeast(32f)
                            val scale = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                            val drawW = bmp.width * scale
                            val drawH = bmp.height * scale
                            val x = (rect.width - drawW) / 2f
                            val y = (rect.height - drawH) / 2f
                            val pdImage = JPEGFactory.createFromImage(doc, bmp, jpegQuality.coerceIn(40, 100) / 100f)
                            PDPageContentStream(doc, page).use { cs ->
                                cs.drawImage(pdImage, x, y, drawW, drawH)
                            }
                        } finally {
                            bmp.recycle()
                        }
                    } finally {
                        PdfToolkitStorage.cleanupTempFiles(imgFile)
                    }
                }
                onProgress(ProcessingProgress("Writing", 0.88f))
                doc.save(outFile)
            }
            onProgress(ProcessingProgress("Saving", 0.95f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.JPG_TO_PDF,
                beforeBytes = beforeBytes,
                afterBytes = outFile.length(),
                pageCount = imageUris.size
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(outFile)
        }
    }

    suspend fun textToPdf(
        options: TextToPdfOptions,
        sourceTxtUri: Uri? = null,
        outputName: String = "Text_${coreEngine.timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        val tempTxt = sourceTxtUri?.let {
            PdfToolkitStorage.copyUriToTempStreaming(context, it, "txt_in_", ".txt")
        }
        val outFile = PdfToolkitStorage.createTempFile(context, "txt2pdf_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading", 0.15f))
            val textBody = if (tempTxt != null) tempTxt.readText(Charsets.UTF_8) else options.text
            if (textBody.isBlank()) {
                throw PdfToolkitException(PdfToolkitError.EmptyFile("Enter text or choose a non-empty .txt file."))
            }
            val beforeBytes = tempTxt?.length() ?: textBody.toByteArray(Charsets.UTF_8).size.toLong()
            val pageW = if (options.pageSize == PageSizePreset.LETTER) 612 else 595
            val pageH = if (options.pageSize == PageSizePreset.LETTER) 792 else 842
            val margin = options.margin.marginPt.coerceAtLeast(18f)
            val usableW = (pageW - margin * 2f).toInt().coerceAtLeast(80)

            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 28, 36)
                textSize = options.fontSizeSp.coerceIn(8f, 32f)
                typeface = options.font.toTypeface()
            }
            val layoutAlign = when (options.alignment) {
                TextAlignment.LEFT, TextAlignment.JUSTIFY -> Layout.Alignment.ALIGN_NORMAL
                TextAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
                TextAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            }

            val pdf = PdfDocument()
            var pageNum = 0
            try {
                val paragraphs = textBody.replace("\r\n", "\n").split("\n")
                var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                var canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                var y = margin

                paragraphs.forEachIndexed { idx, para ->
                    currentCoroutineContext().ensureActive()
                    if (idx % 12 == 0) {
                        onProgress(ProcessingProgress("Laying out text", 0.2f + 0.6f * idx / paragraphs.size.coerceAtLeast(1)))
                    }
                    if (para.isEmpty()) {
                        y += paint.textSize * options.lineSpacingMultiplier * 0.7f
                        if (y > pageH - margin) {
                            pdf.finishPage(page)
                            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                            canvas = page.canvas
                            canvas.drawColor(Color.WHITE)
                            y = margin
                        }
                        return@forEachIndexed
                    }
                    val builder = StaticLayout.Builder.obtain(para, 0, para.length, paint, usableW)
                        .setAlignment(layoutAlign)
                        .setLineSpacing(0f, options.lineSpacingMultiplier.coerceIn(1.0f, 2.5f))
                    if (options.alignment == TextAlignment.JUSTIFY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        builder.setJustificationMode(LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                    }
                    val sl = builder.build()
                    for (lineIdx in 0 until sl.lineCount) {
                        val lineH = (sl.getLineBottom(lineIdx) - sl.getLineTop(lineIdx)).toFloat()
                        if (y + lineH > pageH - margin) {
                            pdf.finishPage(page)
                            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                            canvas = page.canvas
                            canvas.drawColor(Color.WHITE)
                            y = margin
                        }
                        val lineStart = sl.getLineStart(lineIdx)
                        val lineEnd = sl.getLineEnd(lineIdx)
                        val lineText = para.substring(lineStart, lineEnd)
                        val singleLineBuilder = StaticLayout.Builder.obtain(lineText, 0, lineText.length, paint, usableW)
                            .setAlignment(layoutAlign)
                            .setLineSpacing(0f, options.lineSpacingMultiplier.coerceIn(1.0f, 2.5f))
                        if (options.alignment == TextAlignment.JUSTIFY && lineIdx < sl.lineCount - 1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            singleLineBuilder.setJustificationMode(LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                        }
                        val singleSl = singleLineBuilder.build()
                        canvas.save()
                        canvas.translate(margin, y)
                        singleSl.draw(canvas)
                        canvas.restore()
                        y += singleSl.height.toFloat()
                    }
                    y += paint.textSize * 0.35f
                }
                pdf.finishPage(page)
                onProgress(ProcessingProgress("Writing", 0.86f))
                FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
            } finally {
                pdf.close()
            }
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.TEXT_TO_PDF,
                beforeBytes = beforeBytes,
                afterBytes = outFile.length(),
                pageCount = pageNum
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(tempTxt, outFile)
        }
    }

    suspend fun csvOrExcelToPdf(
        uri: Uri,
        outputName: String = "Table_${coreEngine.timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        val displayName = PdfToolkitStorage.queryDisplayName(context, uri, "sheet.csv").lowercase()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "tbl_in_", ".tmp")
        val outFile = PdfToolkitStorage.createTempFile(context, "tbl_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading spreadsheet", 0.18f))
            val headerBytes = ByteArray(8)
            inFile.inputStream().use { it.read(headerBytes) }
            val isZip = headerBytes[0] == 0x50.toByte() && headerBytes[1] == 0x4B.toByte()
            val isOle2 = headerBytes[0] == 0xD0.toByte() && headerBytes[1] == 0xCF.toByte()
            val (tables, warnings) = when {
                isZip || displayName.endsWith(".xlsx") -> PdfOfficeConverters.parseXlsx(inFile)
                isOle2 || displayName.endsWith(".xls") -> PdfOfficeConverters.parseXls(inFile)
                else -> PdfOfficeConverters.parseCsv(inFile)
            }
            val pageCount = PdfOfficeConverters.renderTablesToPdf(tables, outFile, onProgress)
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.CSV_EXCEL_TO_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                warnings = warnings
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun wordToPdf(
        uri: Uri,
        outputName: String = "Word_${coreEngine.timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "docx_in_", ".docx")
        val outFile = PdfToolkitStorage.createTempFile(context, "docx_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading .docx structure", 0.2f))
            val parsed = PdfOfficeConverters.parseDocx(inFile)
            val pageCount = PdfOfficeConverters.renderRichDocToPdf(parsed, outFile, landscape = false, onProgress = onProgress)
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.WORD_TO_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                warnings = parsed.warnings
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun pptToPdf(
        uri: Uri,
        outputName: String = "Slides_${coreEngine.timestampSuffix()}.pdf",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "pptx_in_", ".pptx")
        val outFile = PdfToolkitStorage.createTempFile(context, "pptx_out_", ".pdf")
        try {
            onProgress(ProcessingProgress("Reading .pptx slides", 0.2f))
            val parsed = PdfOfficeConverters.parsePptx(inFile)
            val pageCount = PdfOfficeConverters.renderRichDocToPdf(parsed, outFile, landscape = true, onProgress = onProgress)
            onProgress(ProcessingProgress("Saving", 0.94f))
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, "application/pdf")
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = "application/pdf",
                toolId = PdfToolId.PPT_TO_PDF,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                warnings = parsed.warnings
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    // =========================================================================
    // 2. CONVERT FROM PDF
    // =========================================================================

    suspend fun pdfToJpg(
        uri: Uri,
        dpi: Int = 150,
        jpegQuality: Int = 88,
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        coreEngine.ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "p2j_in_", ".pdf")
        val stamp = coreEngine.timestampSuffix()
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val totalPages = PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                doc.numberOfPages
            }
            val savedUris = mutableListOf<Uri>()
            var totalOutBytes = 0L
            var firstName = ""
            for (i in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                onProgress(ProcessingProgress("Processing page ${i + 1} of $totalPages", 0.15f + 0.78f * (i + 1f) / totalPages))
                val bmp = coreEngine.renderSinglePageBitmap(inFile, i, dpi = dpi.coerceIn(72, 300))
                val imgTemp = PdfToolkitStorage.createTempFile(context, "p2j_", ".jpg")
                try {
                    FileOutputStream(imgTemp).use { fos ->
                        bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 100), fos)
                    }
                    totalOutBytes += imgTemp.length()
                    val name = "PDF_Page_${stamp}_${i + 1}.jpg"
                    if (firstName.isEmpty()) firstName = name
                    savedUris += PdfToolkitStorage.saveFileToDroidHubDocuments(context, imgTemp, name, "image/jpeg")
                } finally {
                    bmp.recycle()
                    PdfToolkitStorage.cleanupTempFiles(imgTemp)
                }
            }
            onProgress(ProcessingProgress("Saving", 0.96f))
            val result = PdfToolkitResult(
                uri = savedUris.first(),
                additionalUris = savedUris.drop(1),
                displayName = if (savedUris.size == 1) firstName else "$firstName (+${savedUris.size - 1} more)",
                mimeType = "image/jpeg",
                toolId = PdfToolId.PDF_TO_JPG,
                beforeBytes = inFile.length(),
                afterBytes = totalOutBytes,
                pageCount = savedUris.size
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile)
        }
    }

    suspend fun pdfToWord(
        uri: Uri,
        mode: PdfToWordMode = PdfToWordMode.EDITABLE,
        outputName: String = "Converted_${coreEngine.timestampSuffix()}.docx",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        coreEngine.ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "p2w_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "p2w_out_", ".docx")
        val warnings = mutableListOf<String>()
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val pagesBlocks = mutableListOf<List<PdfOfficeConverters.RichBlock>>()
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                var ocrPagesUsed = 0
                for (i in 0 until pageCount) {
                    currentCoroutineContext().ensureActive()
                    onProgress(ProcessingProgress("Processing page ${i + 1} of $pageCount", 0.15f + 0.65f * (i + 1f) / pageCount))
                    if (mode == PdfToWordMode.LOOKS_IDENTICAL) {
                        val bmp = coreEngine.renderSinglePageBitmap(inFile, i, dpi = 150)
                        val bytes = try {
                            ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }.toByteArray()
                        } finally {
                            bmp.recycle()
                        }
                        pagesBlocks += listOf(PdfOfficeConverters.RichBlock.ImageBytes(bytes))
                    } else {
                        val extracted = PdfOfficeConverters.extractPageData(doc, i)
                        val blocks = mutableListOf<PdfOfficeConverters.RichBlock>()
                        if (extracted.paragraphs.isNotEmpty()) {
                            blocks += extracted.paragraphs
                        } else {
                            // Automatic offline ML Kit OCR fallback for scanned PDFs
                            val bmp = coreEngine.renderSinglePageBitmap(inFile, i, dpi = 160)
                            val ocrText = try {
                                runCatching { OfflineScannerProcessor.recognizeTextFromBitmap(bmp).fullText }.getOrDefault("")
                            } finally {
                                bmp.recycle()
                            }
                            if (ocrText.isNotBlank()) {
                                ocrPagesUsed++
                                ocrText.lines().filter { it.isNotBlank() }.forEach { line ->
                                    blocks += PdfOfficeConverters.RichBlock.Paragraph(line.trim())
                                }
                            } else {
                                blocks += PdfOfficeConverters.RichBlock.Paragraph("[Page ${i + 1}: no extractable text]")
                            }
                        }
                        extracted.images.forEach { img ->
                            blocks += PdfOfficeConverters.RichBlock.ImageBytes(img)
                        }
                        pagesBlocks += blocks
                    }
                }
                if (ocrPagesUsed > 0) {
                    warnings += "Used offline OCR on $ocrPagesUsed scanned page(s)."
                }
            }
            onProgress(ProcessingProgress("Writing .docx", 0.86f))
            PdfOfficeConverters.writeDocx(pagesBlocks, outFile)
            onProgress(ProcessingProgress("Saving", 0.95f))
            val mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, mime)
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = mime,
                toolId = PdfToolId.PDF_TO_WORD,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                warnings = warnings
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun pdfToPpt(
        uri: Uri,
        mode: PdfToPptMode = PdfToPptMode.IMAGE_SLIDES,
        outputName: String = "Slides_${coreEngine.timestampSuffix()}.pptx",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        coreEngine.ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "p2p_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "p2p_out_", ".pptx")
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val slides = mutableListOf<PdfOfficeConverters.PptSlideSpec>()
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                for (i in 0 until pageCount) {
                    currentCoroutineContext().ensureActive()
                    onProgress(ProcessingProgress("Processing page ${i + 1} of $pageCount", 0.15f + 0.65f * (i + 1f) / pageCount))
                    if (mode == PdfToPptMode.IMAGE_SLIDES) {
                        val bmp = coreEngine.renderSinglePageBitmap(inFile, i, dpi = 140)
                        val bytes = try {
                            ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
                        } finally {
                            bmp.recycle()
                        }
                        slides += PdfOfficeConverters.PptSlideSpec("Slide ${i + 1}", imageBytes = bytes)
                    } else {
                        val data = PdfOfficeConverters.extractPageData(doc, i)
                        val title = data.paragraphs.firstOrNull()?.text ?: "Slide ${i + 1}"
                        val bullets = data.paragraphs.drop(1).map { it.text }.ifEmpty {
                            listOf("No selectable text detected on page ${i + 1}.")
                        }
                        slides += PdfOfficeConverters.PptSlideSpec(title = title.take(120), bullets = bullets)
                    }
                }
            }
            onProgress(ProcessingProgress("Writing .pptx", 0.86f))
            PdfOfficeConverters.writePptx(slides, outFile)
            onProgress(ProcessingProgress("Saving", 0.95f))
            val mime = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, mime)
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = mime,
                toolId = PdfToolId.PDF_TO_PPT,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }

    suspend fun pdfToExcel(
        uri: Uri,
        outputName: String = "Tables_${coreEngine.timestampSuffix()}.xlsx",
        saveHistory: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): PdfToolkitResult = withContext(Dispatchers.IO) {
        coreEngine.ensurePdfBoxInitialized()
        val inFile = PdfToolkitStorage.copyUriToTempStreaming(context, uri, "p2x_in_", ".pdf")
        val outFile = PdfToolkitStorage.createTempFile(context, "p2x_out_", ".xlsx")
        val warnings = mutableListOf<String>()
        try {
            onProgress(ProcessingProgress("Reading", 0.1f))
            val sheets = mutableListOf<PdfOfficeConverters.SheetTable>()
            val pageCount: Int
            PDDocument.load(inFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) throw PdfToolkitException(PdfToolkitError.EncryptedPdf())
                if (doc.numberOfPages <= 0) throw PdfToolkitException(PdfToolkitError.EmptyFile())
                pageCount = doc.numberOfPages
                for (i in 0 until pageCount) {
                    currentCoroutineContext().ensureActive()
                    onProgress(ProcessingProgress("Extracting table page ${i + 1} of $pageCount", 0.15f + 0.65f * (i + 1f) / pageCount))
                    val data = PdfOfficeConverters.extractPageData(doc, i)
                    if (data.tableRows.isNotEmpty()) {
                        sheets += PdfOfficeConverters.SheetTable("Page ${i + 1}", data.tableRows)
                    }
                }
            }
            if (sheets.isEmpty()) {
                warnings += "No text-based tables were detected (scanned PDFs require OCR first). Created a summary sheet."
                sheets += PdfOfficeConverters.SheetTable("Summary", listOf(listOf("No text-based tables found in PDF.")))
            }
            onProgress(ProcessingProgress("Writing .xlsx", 0.86f))
            PdfOfficeConverters.writeXlsx(sheets, outFile)
            onProgress(ProcessingProgress("Saving", 0.95f))
            val mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            val savedUri = PdfToolkitStorage.saveFileToDroidHubDocuments(context, outFile, outputName, mime)
            val result = PdfToolkitResult(
                uri = savedUri,
                displayName = outputName,
                mimeType = mime,
                toolId = PdfToolId.PDF_TO_EXCEL,
                beforeBytes = inFile.length(),
                afterBytes = outFile.length(),
                pageCount = pageCount,
                warnings = warnings
            )
            coreEngine.recordHistoryIfAllowed(saveHistory, result)
            result
        } catch (t: Throwable) {
            throw PdfToolkitException(PdfToolkitStorage.classifyError(t), t)
        } finally {
            PdfToolkitStorage.cleanupTempFiles(inFile, outFile)
        }
    }
}
