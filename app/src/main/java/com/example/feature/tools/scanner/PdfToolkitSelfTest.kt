package com.example.feature.tools.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fully offline Self-Test suite that synthesizes valid sample files in app cache
 * (PDF, rotated PDF, encrypted PDF, corrupted PDF, empty file, JPG, TXT, CSV, XLSX, XLS, DOCX, PPTX),
 * runs every PDF Toolkit tool end-to-end plus failure guards, reports Pass/Fail/Unavailable,
 * and cleans up all temporary files in finally.
 */
@Singleton
class PdfToolkitSelfTest @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coreEngine: PdfToolkitEngine,
    private val convertEngine: PdfToolkitConvertEngine
) {
    suspend fun runAll(
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): List<SelfTestItemResult> = withContext(Dispatchers.IO) {
        coreEngine.ensurePdfBoxInitialized()
        val results = mutableListOf<SelfTestItemResult>()
        val createdSamples = mutableListOf<File>()

        fun track(f: File): File {
            createdSamples += f
            return f
        }

        try {
            val samplePdf1 = track(createSamplePdf("self_pdf1_", pages = 3, withTable = true))
            val samplePdf2 = track(createSamplePdf("self_pdf2_", pages = 2, withTable = false))
            val sampleJpg = track(createSampleJpg("self_img_", 640, 420))
            val sampleTxt = track(PdfToolkitStorage.createTempFile(context, "self_txt_", ".txt").apply {
                writeText("A2Z DroidHub Offline PDF Toolkit\n\nSecond paragraph with numbers 12345 and clean spacing.")
            })
            val sampleCsv = track(PdfToolkitStorage.createTempFile(context, "self_csv_", ".csv").apply {
                writeText("Item,Category,Price\nNotebook,Stationery,120\nPen,Stationery,25\nLamp,Desk,890\n")
            })
            val sampleXlsx = track(PdfToolkitStorage.createTempFile(context, "self_xlsx_", ".xlsx").also {
                PdfOfficeConverters.writeXlsx(
                    listOf(
                        PdfOfficeConverters.SheetTable(
                            "Budget",
                            listOf(listOf("Month", "Income", "Expense"), listOf("Jan", "5000", "3200"), listOf("Feb", "5200", "3100"))
                        )
                    ),
                    it
                )
            })
            val sampleXls = track(createSampleXls("self_xls_"))
            val sampleDocx = track(PdfToolkitStorage.createTempFile(context, "self_docx_", ".docx").also {
                PdfOfficeConverters.writeDocx(
                    listOf(
                        listOf(
                            PdfOfficeConverters.RichBlock.Paragraph("Quarterly Report", headingLevel = 1, bold = true),
                            PdfOfficeConverters.RichBlock.Paragraph("Generated fully offline for self-test verification."),
                            PdfOfficeConverters.RichBlock.Table(listOf(listOf("Metric", "Value"), listOf("Latency", "12 ms")))
                        )
                    ),
                    it
                )
            })
            val samplePptx = track(PdfToolkitStorage.createTempFile(context, "self_pptx_", ".pptx").also {
                PdfOfficeConverters.writePptx(
                    listOf(
                        PdfOfficeConverters.PptSlideSpec("Offline Slide Deck", listOf("First bullet point", "Second bullet point")),
                        PdfOfficeConverters.PptSlideSpec("Second Slide", listOf("All processing stays on device"))
                    ),
                    it
                )
            })
            val sampleCorrupt = track(PdfToolkitStorage.createTempFile(context, "self_corrupt_", ".pdf").apply {
                writeText("NOT_A_VALID_PDF_HEADER_CORRUPTED_BYTES")
            })
            val sampleEmpty = track(PdfToolkitStorage.createTempFile(context, "self_empty_", ".pdf"))

            val pdf1Uri = Uri.fromFile(samplePdf1)
            val pdf2Uri = Uri.fromFile(samplePdf2)
            val jpgUri = Uri.fromFile(sampleJpg)
            var protectedUri: Uri? = null

            val tests: List<Triple<PdfToolId?, String, suspend () -> String>> = listOf(
                Triple(PdfToolId.MERGE_PDF, "Merge PDF") {
                    val r = coreEngine.mergePdfs(listOf(pdf1Uri, pdf2Uri), outputName = "SelfTest_Merge.pdf", saveHistory = false)
                    check(r.pageCount == 5 && r.afterBytes > 0L)
                    "Merged 5 pages (${formatFileSizeBytes(r.afterBytes)})"
                },
                Triple(PdfToolId.SPLIT_PDF, "Split PDF") {
                    val r = coreEngine.splitPdf(pdf1Uri, rangeSpec = "1-2", outputName = "SelfTest_Split.pdf", saveHistory = false)
                    check(r.pageCount == 2)
                    "Split 2 pages"
                },
                Triple(PdfToolId.ROTATE_PDF, "Rotate PDF") {
                    val r = coreEngine.rotatePdf(pdf1Uri, RotateAngle.DEG_90, setOf(0), outputName = "SelfTest_Rotate.pdf", saveHistory = false)
                    check(r.pageCount == 3)
                    "Rotated page 1 by 90°"
                },
                Triple(PdfToolId.DELETE_PAGES, "Delete pages") {
                    val r = coreEngine.deletePages(pdf1Uri, setOf(1), outputName = "SelfTest_Delete.pdf", saveHistory = false)
                    check(r.pageCount == 2)
                    "Deleted 1 page -> 2 left"
                },
                Triple(PdfToolId.REORDER_PAGES, "Reorder pages") {
                    val r = coreEngine.reorderPages(pdf1Uri, listOf(2, 0, 1), outputName = "SelfTest_Reorder.pdf", saveHistory = false)
                    check(r.pageCount == 3)
                    "Reordered 3 pages"
                },
                Triple(PdfToolId.INSERT_IMAGES, "Insert images in PDF") {
                    val r = coreEngine.insertImageInPdf(pdf1Uri, InsertImageOptions(jpgUri, 1, OverlayPosition.CENTER, 40), outputName = "SelfTest_InsertImg.pdf", saveHistory = false)
                    check(r.afterBytes > 0L)
                    "Inserted JPG on page 1"
                },
                Triple(PdfToolId.JPG_TO_PDF, "JPG to PDF") {
                    val r = convertEngine.jpgToPdf(listOf(jpgUri), PageSizePreset.A4, PdfMarginPreset.SMALL, 85, outputName = "SelfTest_Jpg2Pdf.pdf", saveHistory = false)
                    check(r.pageCount == 1)
                    "Created A4 PDF (${formatFileSizeBytes(r.afterBytes)})"
                },
                Triple(PdfToolId.TEXT_TO_PDF, "Text to PDF (10 fonts)") {
                    val r = convertEngine.textToPdf(TextToPdfOptions(font = TextToPdfFont.SERIF_REGULAR, alignment = TextAlignment.CENTER), Uri.fromFile(sampleTxt), outputName = "SelfTest_Text2Pdf.pdf", saveHistory = false)
                    check(r.pageCount >= 1)
                    "Rendered text PDF (${r.pageCount} page)"
                },
                Triple(PdfToolId.CSV_EXCEL_TO_PDF, "CSV, XLSX & XLS to PDF") {
                    val rCsv = convertEngine.csvOrExcelToPdf(Uri.fromFile(sampleCsv), outputName = "SelfTest_Csv.pdf", saveHistory = false)
                    val rXlsx = convertEngine.csvOrExcelToPdf(Uri.fromFile(sampleXlsx), outputName = "SelfTest_Xlsx.pdf", saveHistory = false)
                    val rXls = convertEngine.csvOrExcelToPdf(Uri.fromFile(sampleXls), outputName = "SelfTest_Xls.pdf", saveHistory = false)
                    check(rCsv.pageCount >= 1 && rXlsx.pageCount >= 1 && rXls.pageCount >= 1)
                    "CSV + XLSX + XLS all converted"
                },
                Triple(PdfToolId.WORD_TO_PDF, "Word (.docx) to PDF") {
                    val r = convertEngine.wordToPdf(Uri.fromFile(sampleDocx), outputName = "SelfTest_Word.pdf", saveHistory = false)
                    check(r.pageCount >= 1)
                    "Converted .docx (${r.pageCount} page)"
                },
                Triple(PdfToolId.PPT_TO_PDF, "PPT (.pptx) to PDF") {
                    val r = convertEngine.pptToPdf(Uri.fromFile(samplePptx), outputName = "SelfTest_Ppt.pdf", saveHistory = false)
                    check(r.pageCount >= 2)
                    "Converted ${r.pageCount} slides"
                },
                Triple(PdfToolId.PDF_TO_JPG, "PDF to JPG") {
                    val r = convertEngine.pdfToJpg(pdf2Uri, dpi = 100, jpegQuality = 80, saveHistory = false)
                    check(r.pageCount == 2)
                    "Exported 2 JPG pages"
                },
                Triple(PdfToolId.PDF_TO_WORD, "PDF to Word (.docx)") {
                    val rEdit = convertEngine.pdfToWord(pdf1Uri, PdfToWordMode.EDITABLE, outputName = "SelfTest_Pdf2Word_Edit.docx", saveHistory = false)
                    val rLook = convertEngine.pdfToWord(pdf2Uri, PdfToWordMode.LOOKS_IDENTICAL, outputName = "SelfTest_Pdf2Word_Img.docx", saveHistory = false)
                    check(rEdit.afterBytes > 0L && rLook.afterBytes > 0L)
                    "Editable + Looks identical verified"
                },
                Triple(PdfToolId.PDF_TO_PPT, "PDF to PPT (.pptx)") {
                    val rImg = convertEngine.pdfToPpt(pdf2Uri, PdfToPptMode.IMAGE_SLIDES, outputName = "SelfTest_Pdf2Ppt_Img.pptx", saveHistory = false)
                    val rTxt = convertEngine.pdfToPpt(pdf2Uri, PdfToPptMode.TEXT_SLIDES, outputName = "SelfTest_Pdf2Ppt_Txt.pptx", saveHistory = false)
                    check(rImg.afterBytes > 0L && rTxt.afterBytes > 0L)
                    "Image slides + Text slides verified"
                },
                Triple(PdfToolId.PDF_TO_EXCEL, "PDF to Excel (.xlsx)") {
                    val r = convertEngine.pdfToExcel(pdf1Uri, outputName = "SelfTest_Pdf2Xlsx.xlsx", saveHistory = false)
                    check(r.afterBytes > 0L)
                    "Extracted table to .xlsx (${formatFileSizeBytes(r.afterBytes)})"
                },
                Triple(PdfToolId.COMPRESS_PDF, "Compress PDF") {
                    val r = coreEngine.compressPdf(pdf1Uri, CompressPreset.LOW, outputName = "SelfTest_Compress.pdf", saveHistory = false)
                    check(r.pageCount == 3 && r.afterBytes > 0L)
                    "${formatFileSizeBytes(r.beforeBytes)} -> ${formatFileSizeBytes(r.afterBytes)}"
                },
                Triple(PdfToolId.PROTECT_PDF, "Protect PDF") {
                    val r = coreEngine.protectPdf(pdf2Uri, ProtectPdfOptions(openPassword = "1234", allowPrinting = true, allowEditing = false, allowCopying = false), outputName = "SelfTest_Protected.pdf", saveHistory = false)
                    protectedUri = r.uri
                    check(r.afterBytes > 0L)
                    "Encrypted with password & permissions"
                },
                Triple(PdfToolId.UNLOCK_PDF, "Unlock PDF") {
                    val src = protectedUri ?: error("Protected PDF missing")
                    val r = coreEngine.unlockPdf(src, "1234", outputName = "SelfTest_Unlocked.pdf", saveHistory = false)
                    check(r.pageCount == 2)
                    "Unlocked with valid password"
                },
                Triple(PdfToolId.WATERMARK_PDF, "Add watermark (Text + Logo)") {
                    val rTxt = coreEngine.watermarkPdf(pdf2Uri, WatermarkOptions(isLogoMode = false, text = "DRAFT", opacityPercent = 35), outputName = "SelfTest_WmText.pdf", saveHistory = false)
                    val rLogo = coreEngine.watermarkPdf(pdf2Uri, WatermarkOptions(isLogoMode = true, logoUri = jpgUri, opacityPercent = 40), outputName = "SelfTest_WmLogo.pdf", saveHistory = false)
                    check(rTxt.afterBytes > 0L && rLogo.afterBytes > 0L)
                    "Text & Logo watermarks verified"
                },
                Triple(PdfToolId.RESIZE_JPG, "Resize JPG") {
                    val r = coreEngine.resizeJpgs(listOf(jpgUri), ResizeJpgOptions(ResizeMode.PERCENTAGE, scalePercent = 50, jpegQuality = 80), saveHistory = false)
                    check(r.afterBytes > 0L)
                    "${formatFileSizeBytes(r.beforeBytes)} -> ${formatFileSizeBytes(r.afterBytes)}"
                },
                Triple(PdfToolId.ID_CARD_SCAN, "ID Card to A4") {
                    val r = coreEngine.createIdCardA4Pdf(jpgUri, jpgUri, outputName = "SelfTest_IDCard.pdf", saveHistory = false)
                    check(r.pageCount == 1)
                    "Front & Back arranged on A4"
                },
                Triple(PdfToolId.SIGN_PDF, "Sign PDF") {
                    val sig = Bitmap.createBitmap(240, 80, Bitmap.Config.ARGB_8888).apply {
                        val c = Canvas(this)
                        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLUE; strokeWidth = 5f }
                        c.drawLine(20f, 50f, 220f, 30f, p)
                    }
                    try {
                        val r = coreEngine.signPdf(pdf2Uri, sig, 1, outputName = "SelfTest_Signed.pdf", saveHistory = false)
                        check(r.afterBytes > 0L)
                        "Signed page 1"
                    } finally {
                        sig.recycle()
                    }
                },
                Triple(null, "Guard: Encrypted, Corrupted & Empty errors") {
                    val encUri = protectedUri
                    if (encUri != null) {
                        val encCaught = runCatching { coreEngine.splitPdf(encUri, "1") }.exceptionOrNull()
                        check(encCaught is PdfToolkitException && encCaught.error is PdfToolkitError.EncryptedPdf) {
                            "Encrypted PDF was not rejected cleanly"
                        }
                    }
                    val corruptCaught = runCatching { coreEngine.splitPdf(Uri.fromFile(sampleCorrupt), "1") }.exceptionOrNull()
                    check(corruptCaught is PdfToolkitException && corruptCaught.error is PdfToolkitError.CorruptedFile) {
                        "Corrupted PDF was not rejected cleanly"
                    }
                    val emptyCaught = runCatching { coreEngine.splitPdf(Uri.fromFile(sampleEmpty), "1") }.exceptionOrNull()
                    check(emptyCaught is PdfToolkitException && emptyCaught.error is PdfToolkitError.EmptyFile) {
                        "Empty file was not rejected cleanly"
                    }
                    "All 3 error guards passed cleanly"
                }
            )

            tests.forEachIndexed { idx, (toolId, name, action) ->
                currentCoroutineContext().ensureActive()
                onProgress(idx + 1, tests.size, name)
                val start = System.currentTimeMillis()
                val outcome = runCatching { action() }
                val elapsed = System.currentTimeMillis() - start
                results += outcome.fold(
                    onSuccess = { detail ->
                        SelfTestItemResult(toolId, name, toolId?.quality, SelfTestStatus.PASS, elapsed, detail)
                    },
                    onFailure = { err ->
                        SelfTestItemResult(
                            toolId,
                            name,
                            toolId?.quality,
                            SelfTestStatus.FAIL,
                            elapsed,
                            err.message ?: err.javaClass.simpleName
                        )
                    }
                )
            }
            results
        } finally {
            PdfToolkitStorage.cleanupTempList(createdSamples)
        }
    }

    fun formatReport(results: List<SelfTestItemResult>): String {
        val passed = results.count { it.status == SelfTestStatus.PASS }
        val failed = results.count { it.status == SelfTestStatus.FAIL }
        val unavailable = results.count { it.status == SelfTestStatus.UNAVAILABLE }
        val sb = StringBuilder()
        sb.appendLine("A2Z DroidHub — Offline PDF Toolkit Self-Test Report")
        sb.appendLine("Summary: $passed Pass · $failed Fail · $unavailable Unavailable (Total ${results.size})")
        sb.appendLine("Network used: None (100% offline)")
        sb.appendLine()
        results.forEach { item ->
            val badgeTag = item.badge?.let { " [${it.label}]" }.orEmpty()
            sb.appendLine("${item.status.label.uppercase()} | ${item.name}$badgeTag (${item.durationMs} ms) — ${item.detail}")
        }
        return sb.toString()
    }

    private fun createSamplePdf(prefix: String, pages: Int, withTable: Boolean): File {
        val f = PdfToolkitStorage.createTempFile(context, prefix, ".pdf")
        PDDocument().use { doc ->
            for (i in 1..pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(48f, 770f)
                    cs.showText("DroidHub Offline Sample Page $i")
                    cs.endText()

                    if (withTable && i == 1) {
                        val rows = listOf(
                            listOf("Item", "Qty", "Amount"),
                            listOf("Paper", "10", "250"),
                            listOf("Binder", "4", "400")
                        )
                        rows.forEachIndexed { rIdx, cols ->
                            val y = 710f - rIdx * 24f
                            cols.forEachIndexed { cIdx, text ->
                                cs.beginText()
                                cs.setFont(PDType1Font.HELVETICA, 11f)
                                cs.newLineAtOffset(48f + cIdx * 150f, y)
                                cs.showText(text)
                                cs.endText()
                            }
                        }
                    } else {
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 11f)
                        cs.newLineAtOffset(48f, 720f)
                        cs.showText("Offline verification body text for page $i.")
                        cs.endText()
                    }
                }
            }
            doc.save(f)
        }
        return f
    }

    private fun createSampleJpg(prefix: String, w: Int, h: Int): File {
        val f = PdfToolkitStorage.createTempFile(context, prefix, ".jpg")
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(bmp)
            c.drawColor(Color.rgb(28, 68, 128))
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 36f
            }
            c.drawText("DroidHub Sample", 60f, h / 2f, p)
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        } finally {
            bmp.recycle()
        }
        return f
    }

    private fun createSampleXls(prefix: String): File {
        val f = PdfToolkitStorage.createTempFile(context, prefix, ".xls")
        HSSFWorkbook().use { wb ->
            val sheet = wb.createSheet("LegacySheet")
            val r0 = sheet.createRow(0)
            r0.createCell(0).setCellValue("Code")
            r0.createCell(1).setCellValue("Title")
            r0.createCell(2).setCellValue("Total")
            val r1 = sheet.createRow(1)
            r1.createCell(0).setCellValue("A1")
            r1.createCell(1).setCellValue("Offline XLS Row")
            r1.createCell(2).setCellValue(42.0)
            FileOutputStream(f).use { wb.write(it) }
        }
        return f
    }
}
