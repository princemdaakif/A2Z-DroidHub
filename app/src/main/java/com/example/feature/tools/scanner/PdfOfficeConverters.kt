package com.example.feature.tools.scanner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Xml
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apache.poi.hssf.usermodel.HSSFWorkbook
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DateUtil
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 100% Offline Office (.docx, .pptx, .xlsx, .xls, .csv) <-> PDF converters and coordinate-based
 * PDF text/table extractors. Built solely with Android SDK, Apache POI HSSF (Apache 2.0),
 * PDFBox-Android (Apache 2.0), and standard java.util.zip + XmlPullParser. Zero network access.
 */
object PdfOfficeConverters {

    data class SheetTable(val name: String, val rows: List<List<String>>)

    sealed class RichBlock {
        data class Paragraph(
            val text: String,
            val headingLevel: Int = 0, // 0 = normal, 1..6 = heading
            val bold: Boolean = false,
            val italic: Boolean = false,
            val bullet: Boolean = false
        ) : RichBlock()

        data class Table(val rows: List<List<String>>) : RichBlock()
        data class ImageBytes(val bytes: ByteArray, val caption: String? = null) : RichBlock()
        data object PageBreak : RichBlock()
    }

    data class ParsedRichDoc(
        val blocks: List<RichBlock>,
        val warnings: List<String>
    )

    data class ExtractedPageData(
        val pageIndex: Int,
        val paragraphs: List<RichBlock.Paragraph>,
        val tableRows: List<List<String>>,
        val images: List<ByteArray>
    )

    // =========================================================================
    // 1. CSV / XLSX / XLS READERS + PAGINATED TABLE PDF RENDERER
    // =========================================================================

    fun parseCsv(file: File): Pair<List<SheetTable>, List<String>> {
        val content = file.readText(Charsets.UTF_8)
        if (content.isBlank()) throw PdfToolkitException(PdfToolkitError.EmptyFile("CSV file has no content."))
        val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val delimiter = when {
            firstLine.count { it == '\t' } > firstLine.count { it == ',' } -> '\t'
            firstLine.count { it == ';' } > firstLine.count { it == ',' } -> ';'
            else -> ','
        }
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < content.length && content[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == delimiter -> {
                    currentRow += cell.toString().trim()
                    cell.setLength(0)
                }
                ch == '\r' -> Unit
                ch == '\n' -> {
                    currentRow += cell.toString().trim()
                    cell.setLength(0)
                    if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
                    currentRow.clear()
                }
                else -> cell.append(ch)
            }
            i++
        }
        currentRow += cell.toString().trim()
        if (currentRow.any { it.isNotEmpty() }) rows += currentRow.toList()
        if (rows.isEmpty()) throw PdfToolkitException(PdfToolkitError.EmptyFile("CSV file has no rows."))
        return listOf(SheetTable("CSV Table", rows)) to emptyList()
    }

    fun parseXlsx(file: File): Pair<List<SheetTable>, List<String>> {
        val warnings = mutableSetOf<String>()
        val sheets = mutableListOf<SheetTable>()
        ZipFile(file).use { zip ->
            if (zip.getEntry("xl/workbook.xml") == null) {
                throw PdfToolkitException(PdfToolkitError.CorruptedFile("File is not a valid .xlsx workbook."))
            }
            val sharedStrings = readSharedStrings(zip)
            val rels = readRelationships(zip, "xl/_rels/workbook.xml.rels")
            val sheetDefs = readWorkbookSheetDefs(zip)
            if (zip.entries().asSequence().any { it.name.startsWith("xl/charts/") }) {
                warnings += "Charts were skipped during offline conversion."
            }
            if (zip.entries().asSequence().any { it.name.startsWith("xl/drawings/") }) {
                warnings += "Floating shapes or images in sheets were skipped."
            }
            sheetDefs.forEachIndexed { idx, (name, rId) ->
                val rawTarget = rels[rId] ?: "worksheets/sheet${idx + 1}.xml"
                val entryPath = normalizeZipPath("xl/", rawTarget)
                val entry = zip.getEntry(entryPath) ?: return@forEachIndexed
                val rows = zip.getInputStream(entry).use { parseXlsxSheetRows(it, sharedStrings) }
                if (rows.isNotEmpty()) {
                    sheets += SheetTable(name.ifBlank { "Sheet ${idx + 1}" }, rows)
                }
            }
        }
        if (sheets.isEmpty()) throw PdfToolkitException(PdfToolkitError.EmptyFile("Workbook contains no data cells."))
        return sheets to warnings.toList()
    }

    fun parseXls(file: File): Pair<List<SheetTable>, List<String>> {
        val warnings = mutableSetOf<String>()
        val sheets = mutableListOf<SheetTable>()
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        FileInputStream(file).use { fis ->
            HSSFWorkbook(fis).use { wb ->
                for (s in 0 until wb.numberOfSheets) {
                    val sheet = wb.getSheetAt(s) ?: continue
                    val rows = mutableListOf<List<String>>()
                    for (r in sheet.firstRowNum..sheet.lastRowNum) {
                        val row = sheet.getRow(r) ?: continue
                        val lastCol = row.lastCellNum.toInt().coerceAtLeast(0).coerceAtMost(40)
                        if (lastCol <= 0) continue
                        val cells = (0 until lastCol).map { c -> formatHssfCell(row.getCell(c), dateFmt) }
                        if (cells.any { it.isNotBlank() }) rows += cells
                    }
                    if (rows.isNotEmpty()) {
                        sheets += SheetTable(sheet.sheetName.ifBlank { "Sheet ${s + 1}" }, rows)
                    }
                }
            }
        }
        if (sheets.isEmpty()) throw PdfToolkitException(PdfToolkitError.EmptyFile("Legacy .xls file contains no readable cells."))
        return sheets to warnings.toList()
    }

    @Suppress("DEPRECATION")
    private fun formatHssfCell(cell: Cell?, dateFmt: SimpleDateFormat): String {
        if (cell == null) return ""
        return when (cell.cellTypeEnum) {
            CellType.STRING -> cell.stringCellValue.orEmpty().trim()
            CellType.NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    runCatching { dateFmt.format(cell.dateCellValue) }.getOrDefault(cell.numericCellValue.toString())
                } else {
                    val v = cell.numericCellValue
                    if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(Locale.US, v)
                }
            }
            CellType.BOOLEAN -> cell.booleanCellValue.toString()
            CellType.FORMULA -> runCatching {
                when (cell.cachedFormulaResultTypeEnum) {
                    CellType.STRING -> cell.stringCellValue.orEmpty().trim()
                    CellType.NUMERIC -> {
                        val v = cell.numericCellValue
                        if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(Locale.US, v)
                    }
                    CellType.BOOLEAN -> cell.booleanCellValue.toString()
                    else -> cell.cellFormula.orEmpty()
                }
            }.getOrDefault("")
            else -> ""
        }
    }

    suspend fun renderTablesToPdf(
        tables: List<SheetTable>,
        outFile: File,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): Int {
        val doc = PdfDocument()
        var pageNum = 0
        try {
            val margin = 28f
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 30, 44)
                textSize = 13f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(30, 34, 42)
                textSize = 9f
                typeface = Typeface.SANS_SERIF
            }
            val headerBg = Paint().apply { color = Color.rgb(41, 78, 138) }
            val zebraBg = Paint().apply { color = Color.rgb(244, 247, 252) }
            val borderPaint = Paint().apply {
                color = Color.rgb(206, 214, 226)
                style = Paint.Style.STROKE
                strokeWidth = 0.7f
            }

            tables.forEachIndexed { tableIdx, table ->
                currentCoroutineContext().ensureActive()
                onProgress(
                    ProcessingProgress(
                        "Rendering sheet ${tableIdx + 1} of ${tables.size}",
                        (tableIdx.toFloat() / tables.size.coerceAtLeast(1)).coerceIn(0.05f, 0.9f),
                        table.name
                    )
                )
                val maxCols = table.rows.maxOfOrNull { it.size }?.coerceIn(1, 20) ?: 1
                val landscape = maxCols > 5
                val pageW = if (landscape) 842 else 595
                val pageH = if (landscape) 595 else 842
                val usableW = pageW - margin * 2f

                // Compute proportional column widths from sample rows
                val colWeights = FloatArray(maxCols) { 1f }
                table.rows.take(40).forEach { row ->
                    for (c in 0 until min(maxCols, row.size)) {
                        val len = row[c].length.coerceIn(3, 36).toFloat()
                        colWeights[c] = max(colWeights[c], len)
                    }
                }
                val weightSum = colWeights.sum().coerceAtLeast(1f)
                val colWidths = FloatArray(maxCols) { idx ->
                    (colWeights[idx] / weightSum) * usableW
                }

                val headerRow = table.rows.firstOrNull().orEmpty()
                var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                var canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                var y = margin + 14f
                canvas.drawText(table.name, margin, y, titlePaint)
                y += 12f

                fun drawTableRow(row: List<String>, isHeader: Boolean, rowIndex: Int): Float {
                    val paint = if (isHeader) headerPaint else cellPaint
                    val layouts = (0 until maxCols).map { c ->
                        val txt = row.getOrNull(c).orEmpty()
                        val w = (colWidths[c] - 8f).toInt().coerceAtLeast(16)
                        StaticLayout.Builder.obtain(txt, 0, txt.length, paint, w)
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(0f, 1.12f)
                            .build()
                    }
                    val rowH = (layouts.maxOfOrNull { it.height } ?: 12) + 10f
                    if (y + rowH > pageH - margin) {
                        doc.finishPage(page)
                        page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                        canvas = page.canvas
                        canvas.drawColor(Color.WHITE)
                        y = margin
                        if (!isHeader && headerRow.isNotEmpty()) {
                            drawTableRow(headerRow, isHeader = true, rowIndex = 0)
                        }
                    }
                    var x = margin
                    val rect = RectF(margin, y, margin + usableW, y + rowH)
                    if (isHeader) {
                        canvas.drawRect(rect, headerBg)
                    } else if (rowIndex % 2 == 1) {
                        canvas.drawRect(rect, zebraBg)
                    }
                    for (c in 0 until maxCols) {
                        val cw = colWidths[c]
                        val cellRect = RectF(x, y, x + cw, y + rowH)
                        canvas.drawRect(cellRect, borderPaint)
                        canvas.save()
                        canvas.translate(x + 4f, y + 5f)
                        layouts[c].draw(canvas)
                        canvas.restore()
                        x += cw
                    }
                    y += rowH
                    return rowH
                }

                table.rows.forEachIndexed { rIdx, row ->
                    currentCoroutineContext().ensureActive()
                    drawTableRow(row, isHeader = rIdx == 0, rowIndex = rIdx)
                }
                doc.finishPage(page)
            }

            FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
            return pageNum
        } finally {
            doc.close()
        }
    }

    // =========================================================================
    // 2. DOCX READER & PPTX READER + RICH DOCUMENT PDF RENDERER
    // =========================================================================

    fun parseDocx(file: File): ParsedRichDoc {
        val blocks = mutableListOf<RichBlock>()
        val warnings = mutableSetOf<String>()
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: throw PdfToolkitException(PdfToolkitError.CorruptedFile("File is not a valid .docx document."))
            val rels = readRelationships(zip, "word/_rels/document.xml.rels")
            if (zip.getEntry("word/comments.xml") != null) warnings += "Comments were omitted."
            if (zip.getEntry("word/footnotes.xml") != null) warnings += "Footnotes were omitted."
            if (zip.entries().asSequence().any { it.name.startsWith("word/charts/") }) warnings += "Embedded charts were skipped."
            if (zip.entries().asSequence().any { it.name.startsWith("word/diagrams/") }) warnings += "SmartArt diagrams were skipped."

            val parser = Xml.newPullParser()
            zip.getInputStream(docEntry).use { ins ->
                parser.setInput(ins, "UTF-8")
                var inParagraph = false
                var inTable = false
                var inRow = false
                var inCell = false
                var pText = StringBuilder()
                var headingLevel = 0
                var bold = false
                var italic = false
                var bullet = false
                var currentTable = mutableListOf<List<String>>()
                var currentRow = mutableListOf<String>()
                var cellText = StringBuilder()
                val paragraphImages = mutableListOf<String>()

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name.orEmpty().substringAfter(':')
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "tbl" -> {
                                inTable = true
                                currentTable = mutableListOf()
                            }
                            "tr" -> if (inTable) {
                                inRow = true
                                currentRow = mutableListOf()
                            }
                            "tc" -> if (inRow) {
                                inCell = true
                                cellText = StringBuilder()
                            }
                            "p" -> if (!inCell) {
                                inParagraph = true
                                pText = StringBuilder()
                                headingLevel = 0
                                bold = false
                                italic = false
                                bullet = false
                                paragraphImages.clear()
                            }
                            "pStyle" -> {
                                val style = attrValue(parser, "val").orEmpty()
                                val match = Regex("Heading(\\d)", RegexOption.IGNORE_CASE).find(style)
                                if (match != null) headingLevel = match.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 1
                                else if (style.equals("Title", ignoreCase = true)) headingLevel = 1
                                else if (style.equals("Subtitle", ignoreCase = true)) headingLevel = 2
                            }
                            "numPr" -> if (inParagraph) bullet = true
                            "b" -> if (inParagraph && attrValue(parser, "val") != "0" && attrValue(parser, "val") != "false") bold = true
                            "i" -> if (inParagraph && attrValue(parser, "val") != "0" && attrValue(parser, "val") != "false") italic = true
                            "t" -> {
                                val text = parser.nextText()
                                if (inCell) cellText.append(text)
                                else if (inParagraph) pText.append(text)
                            }
                            "tab" -> if (inCell) cellText.append("  ") else if (inParagraph) pText.append("    ")
                            "br" -> {
                                val brType = attrValue(parser, "type")
                                if (brType == "page" && !inTable) {
                                    blocks += RichBlock.PageBreak
                                } else if (inCell) cellText.append("\n")
                                else if (inParagraph) pText.append("\n")
                            }
                            "blip" -> {
                                val rId = attrValue(parser, "embed")
                                if (!rId.isNullOrBlank()) paragraphImages += rId
                            }
                            "oMath", "oMathPara" -> warnings += "Math equations were simplified or skipped."
                            "txbxContent" -> warnings += "Floating text boxes were flattened into normal flow."
                        }
                        XmlPullParser.END_TAG -> when (tag) {
                            "p" -> if (inParagraph && !inCell) {
                                val txt = pText.toString().trim()
                                if (txt.isNotEmpty()) {
                                    blocks += RichBlock.Paragraph(
                                        text = txt,
                                        headingLevel = headingLevel,
                                        bold = bold,
                                        italic = italic,
                                        bullet = bullet
                                    )
                                }
                                paragraphImages.forEach { rId ->
                                    val target = rels[rId] ?: return@forEach
                                    val imgEntry = zip.getEntry(normalizeZipPath("word/", target)) ?: return@forEach
                                    val bytes = zip.getInputStream(imgEntry).use { it.readBytes() }
                                    if (bytes.isNotEmpty()) blocks += RichBlock.ImageBytes(bytes)
                                }
                                inParagraph = false
                            } else if (inCell && cellText.isNotEmpty() && !cellText.endsWith("\n")) {
                                cellText.append(" ")
                            }
                            "tc" -> if (inCell) {
                                currentRow += cellText.toString().trim()
                                inCell = false
                            }
                            "tr" -> if (inRow) {
                                if (currentRow.any { it.isNotEmpty() }) currentTable += currentRow.toList()
                                inRow = false
                            }
                            "tbl" -> if (inTable) {
                                if (currentTable.isNotEmpty()) blocks += RichBlock.Table(currentTable.toList())
                                inTable = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        if (blocks.isEmpty()) {
            throw PdfToolkitException(PdfToolkitError.EmptyFile("Word document has no readable text, tables, or images."))
        }
        return ParsedRichDoc(blocks, warnings.toList())
    }

    fun parsePptx(file: File): ParsedRichDoc {
        val blocks = mutableListOf<RichBlock>()
        val warnings = mutableSetOf<String>()
        ZipFile(file).use { zip ->
            if (zip.getEntry("ppt/presentation.xml") == null) {
                throw PdfToolkitException(PdfToolkitError.CorruptedFile("File is not a valid .pptx presentation."))
            }
            if (zip.entries().asSequence().any { it.name.startsWith("ppt/charts/") }) warnings += "Slide charts were skipped."
            if (zip.entries().asSequence().any { it.name.startsWith("ppt/diagrams/") }) warnings += "SmartArt diagrams were skipped."
            if (zip.entries().asSequence().any { it.name.startsWith("ppt/media/") && (it.name.endsWith(".mp4") || it.name.endsWith(".mp3") || it.name.endsWith(".wav")) }) {
                warnings += "Embedded audio/video clips were skipped."
            }
            val presRels = readRelationships(zip, "ppt/_rels/presentation.xml.rels")
            val slideOrder = readPresentationSlideRIds(zip).mapNotNull { rId ->
                presRels[rId]?.let { normalizeZipPath("ppt/", it) }
            }.ifEmpty {
                zip.entries().asSequence()
                    .map { it.name }
                    .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
                    .sortedBy { Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0 }
                    .toList()
            }
            if (slideOrder.isEmpty()) {
                throw PdfToolkitException(PdfToolkitError.EmptyFile("Presentation contains no slides."))
            }
            slideOrder.forEachIndexed { slideIdx, slidePath ->
                if (slideIdx > 0) blocks += RichBlock.PageBreak
                val slideEntry = zip.getEntry(slidePath) ?: return@forEachIndexed
                val slideFileName = slidePath.substringAfterLast('/')
                val slideRels = readRelationships(zip, "ppt/slides/_rels/$slideFileName.rels")
                val slideBlocks = parsePptxSingleSlide(zip, slideEntry, slideRels, slideIdx + 1, warnings)
                blocks += slideBlocks
            }
        }
        if (blocks.none { it !is RichBlock.PageBreak }) {
            throw PdfToolkitException(PdfToolkitError.EmptyFile("Presentation slides contain no readable text or images."))
        }
        return ParsedRichDoc(blocks, warnings.toList())
    }

    private fun parsePptxSingleSlide(
        zip: ZipFile,
        slideEntry: ZipEntry,
        slideRels: Map<String, String>,
        slideNumber: Int,
        warnings: MutableSet<String>
    ): List<RichBlock> {
        val out = mutableListOf<RichBlock>()
        val parser = Xml.newPullParser()
        zip.getInputStream(slideEntry).use { ins ->
            parser.setInput(ins, "UTF-8")
            var inTable = false
            var inRow = false
            var inCell = false
            var inParagraph = false
            var isFirstPara = true
            var pText = StringBuilder()
            var bold = false
            var italic = false
            var currentTable = mutableListOf<List<String>>()
            var currentRow = mutableListOf<String>()
            var cellText = StringBuilder()
            val imageRIds = mutableListOf<String>()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name.orEmpty().substringAfter(':')
                when (event) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "timing" -> warnings += "Slide animations and transitions were skipped."
                        "tbl" -> {
                            inTable = true
                            currentTable = mutableListOf()
                        }
                        "tr" -> if (inTable) {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "tc" -> if (inRow) {
                            inCell = true
                            cellText = StringBuilder()
                        }
                        "p" -> if (!inCell) {
                            inParagraph = true
                            pText = StringBuilder()
                            bold = false
                            italic = false
                        }
                        "rPr" -> if (inParagraph) {
                            if (attrValue(parser, "b") == "1") bold = true
                            if (attrValue(parser, "i") == "1") italic = true
                        }
                        "t" -> {
                            val txt = parser.nextText()
                            if (inCell) cellText.append(txt)
                            else if (inParagraph) pText.append(txt)
                        }
                        "blip" -> {
                            val rId = attrValue(parser, "embed")
                            if (!rId.isNullOrBlank()) imageRIds += rId
                        }
                    }
                    XmlPullParser.END_TAG -> when (tag) {
                        "p" -> if (inParagraph && !inCell) {
                            val txt = pText.toString().trim()
                            if (txt.isNotEmpty()) {
                                out += RichBlock.Paragraph(
                                    text = txt,
                                    headingLevel = if (isFirstPara) 1 else 0,
                                    bold = bold || isFirstPara,
                                    italic = italic,
                                    bullet = !isFirstPara
                                )
                                isFirstPara = false
                            }
                            inParagraph = false
                        }
                        "tc" -> if (inCell) {
                            currentRow += cellText.toString().trim()
                            inCell = false
                        }
                        "tr" -> if (inRow) {
                            if (currentRow.any { it.isNotEmpty() }) currentTable += currentRow.toList()
                            inRow = false
                        }
                        "tbl" -> if (inTable) {
                            if (currentTable.isNotEmpty()) out += RichBlock.Table(currentTable.toList())
                            inTable = false
                        }
                    }
                }
                event = parser.next()
            }
            imageRIds.distinct().forEach { rId ->
                val target = slideRels[rId] ?: return@forEach
                val resolved = normalizeZipPath("ppt/slides/", target)
                val entry = zip.getEntry(resolved) ?: return@forEach
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                if (bytes.isNotEmpty()) out += RichBlock.ImageBytes(bytes)
            }
        }
        if (out.isEmpty()) {
            out += RichBlock.Paragraph("Slide $slideNumber", headingLevel = 2, bold = true)
        }
        return out
    }

    suspend fun renderRichDocToPdf(
        docData: ParsedRichDoc,
        outFile: File,
        landscape: Boolean = false,
        onProgress: (ProcessingProgress) -> Unit = {}
    ): Int {
        val pdf = PdfDocument()
        val pageW = if (landscape) 842 else 595
        val pageH = if (landscape) 595 else 842
        val margin = 42f
        val usableW = (pageW - margin * 2f).toInt()
        var pageNum = 0
        try {
            var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
            var canvas = page.canvas
            canvas.drawColor(Color.WHITE)
            var y = margin

            fun newPage() {
                pdf.finishPage(page)
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                y = margin
            }

            val total = docData.blocks.size.coerceAtLeast(1)
            docData.blocks.forEachIndexed { idx, block ->
                currentCoroutineContext().ensureActive()
                if (idx % 5 == 0) {
                    onProgress(
                        ProcessingProgress(
                            "Rendering block ${idx + 1} of $total",
                            (idx.toFloat() / total).coerceIn(0.05f, 0.92f)
                        )
                    )
                }
                when (block) {
                    is RichBlock.PageBreak -> {
                        if (y > margin + 4f) newPage()
                    }
                    is RichBlock.Paragraph -> {
                        val sizePt = when (block.headingLevel) {
                            1 -> 20f
                            2 -> 16f
                            3 -> 13.5f
                            in 4..6 -> 12f
                            else -> 11f
                        }
                        val style = when {
                            (block.bold || block.headingLevel > 0) && block.italic -> Typeface.BOLD_ITALIC
                            block.bold || block.headingLevel > 0 -> Typeface.BOLD
                            block.italic -> Typeface.ITALIC
                            else -> Typeface.NORMAL
                        }
                        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (block.headingLevel > 0) Color.rgb(20, 32, 58) else Color.rgb(32, 36, 44)
                            textSize = sizePt
                            typeface = Typeface.create(Typeface.SANS_SERIF, style)
                        }
                        val prefix = if (block.bullet) "•  " else ""
                        val content = prefix + block.text
                        val indent = if (block.bullet) 14 else 0
                        val layout = StaticLayout.Builder.obtain(content, 0, content.length, paint, (usableW - indent).coerceAtLeast(40))
                            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                            .setLineSpacing(0f, 1.3f)
                            .build()
                        val h = layout.height.toFloat()
                        if (y + h > pageH - margin && y > margin + 4f) newPage()
                        canvas.save()
                        canvas.translate(margin + indent, y)
                        layout.draw(canvas)
                        canvas.restore()
                        y += h + if (block.headingLevel > 0) 10f else 6f
                    }
                    is RichBlock.Table -> {
                        val cols = block.rows.maxOfOrNull { it.size }?.coerceIn(1, 12) ?: 1
                        val colW = usableW.toFloat() / cols
                        val cellPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.rgb(30, 34, 42)
                            textSize = 9.5f
                        }
                        val border = Paint().apply {
                            color = Color.rgb(195, 204, 218)
                            style = Paint.Style.STROKE
                            strokeWidth = 0.8f
                        }
                        val headerFill = Paint().apply { color = Color.rgb(235, 241, 250) }
                        block.rows.forEachIndexed { rIdx, row ->
                            val layouts = (0 until cols).map { c ->
                                val txt = row.getOrNull(c).orEmpty()
                                StaticLayout.Builder.obtain(txt, 0, txt.length, cellPaint, (colW - 8f).toInt().coerceAtLeast(16))
                                    .setLineSpacing(0f, 1.15f)
                                    .build()
                            }
                            val rowH = (layouts.maxOfOrNull { it.height } ?: 12) + 10f
                            if (y + rowH > pageH - margin) newPage()
                            if (rIdx == 0) canvas.drawRect(margin, y, margin + usableW, y + rowH, headerFill)
                            for (c in 0 until cols) {
                                val x = margin + c * colW
                                canvas.drawRect(x, y, x + colW, y + rowH, border)
                                canvas.save()
                                canvas.translate(x + 4f, y + 5f)
                                layouts[c].draw(canvas)
                                canvas.restore()
                            }
                            y += rowH
                        }
                        y += 10f
                    }
                    is RichBlock.ImageBytes -> {
                        val bmp = BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size)
                        if (bmp != null) {
                            try {
                                val maxImgW = usableW.toFloat()
                                val maxImgH = (pageH - margin * 2f) * 0.55f
                                val scale = min(maxImgW / bmp.width.coerceAtLeast(1), maxImgH / bmp.height.coerceAtLeast(1)).coerceAtMost(1f)
                                val drawW = bmp.width * scale
                                val drawH = bmp.height * scale
                                if (y + drawH > pageH - margin && y > margin + 4f) newPage()
                                val left = margin + (usableW - drawW) / 2f
                                canvas.drawBitmap(bmp, null, RectF(left, y, left + drawW, y + drawH), null)
                                y += drawH + 10f
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
            pdf.finishPage(page)
            FileOutputStream(outFile).use { fos -> pdf.writeTo(fos) }
            return pageNum
        } finally {
            pdf.close()
        }
    }

    // =========================================================================
    // 3. PDF COORDINATE TEXT & TABLE EXTRACTOR (PDFBox-Android)
    // =========================================================================

    private data class PositionedWord(
        val x: Float,
        val y: Float,
        val width: Float,
        val fontSize: Float,
        val text: String
    )

    private class CoordinateLineStripper : PDFTextStripper() {
        val runs = mutableListOf<PositionedWord>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
            val cleaned = text?.trim().orEmpty()
            if (cleaned.isEmpty() || textPositions.isNullOrEmpty()) return
            val first = textPositions.first()
            val last = textPositions.last()
            val width = (last.xDirAdj + last.widthDirAdj - first.xDirAdj).coerceAtLeast(1f)
            runs += PositionedWord(
                x = first.xDirAdj,
                y = first.yDirAdj,
                width = width,
                fontSize = first.fontSizeInPt.coerceAtLeast(8f),
                text = cleaned
            )
        }
    }

    fun extractPageData(doc: PDDocument, pageIndexZeroBased: Int): ExtractedPageData {
        val stripper = CoordinateLineStripper().apply {
            startPage = pageIndexZeroBased + 1
            endPage = pageIndexZeroBased + 1
        }
        runCatching { stripper.getText(doc) }
        val runs = stripper.runs.sortedWith(compareBy<PositionedWord>({ it.y }, { it.x }))

        // Group runs into horizontal lines using Y tolerance
        val lines = mutableListOf<MutableList<PositionedWord>>()
        for (run in runs) {
            val match = lines.lastOrNull { line -> abs(line.first().y - run.y) <= max(4f, run.fontSize * 0.45f) }
            if (match != null) match += run else lines += mutableListOf(run)
        }
        lines.forEach { it.sortBy { w -> w.x } }

        // Build paragraphs with basic heading detection based on font size
        val medianSize = runs.map { it.fontSize }.sorted().let { list ->
            if (list.isEmpty()) 11f else list[list.size / 2]
        }
        val paragraphs = lines.map { line ->
            val lineText = line.joinToString(" ") { it.text }.trim()
            val avgFont = line.map { it.fontSize }.average().toFloat()
            val heading = when {
                avgFont >= medianSize * 1.45f -> 1
                avgFont >= medianSize * 1.2f -> 2
                else -> 0
            }
            RichBlock.Paragraph(text = lineText, headingLevel = heading, bold = heading > 0)
        }.filter { it.text.isNotBlank() }

        // Detect table columns using X-position clustering
        val tableRows = buildTableRowsFromLines(lines)

        // Extract embedded images from page resources
        val images = extractEmbeddedImages(doc.getPage(pageIndexZeroBased))
        return ExtractedPageData(pageIndexZeroBased, paragraphs, tableRows, images)
    }

    private fun buildTableRowsFromLines(lines: List<List<PositionedWord>>): List<List<String>> {
        if (lines.isEmpty()) return emptyList()
        // Split each line into cell spans where horizontal gap > 14pt (or tab-like spacing)
        val rawCellsByLine = lines.map { line ->
            val spans = mutableListOf<Pair<Float, StringBuilder>>()
            var prevEnd = Float.NEGATIVE_INFINITY
            for (word in line) {
                val gap = word.x - prevEnd
                if (spans.isEmpty() || gap > max(14f, word.fontSize * 1.25f)) {
                    spans += word.x to StringBuilder(word.text)
                } else {
                    spans.last().second.append(' ').append(word.text)
                }
                prevEnd = word.x + word.width
            }
            spans.map { it.first to it.second.toString().trim() }
        }
        // Cluster X anchors within 24pt to align columns cleanly
        val anchors = mutableListOf<Float>()
        rawCellsByLine.flatten().map { it.first }.sorted().forEach { x ->
            val existing = anchors.indexOfFirst { abs(it - x) <= 24f }
            if (existing < 0) anchors += x
        }
        if (anchors.isEmpty()) return emptyList()
        val colCount = anchors.size.coerceAtMost(24)
        return rawCellsByLine.map { spans ->
            val row = MutableList(colCount) { "" }
            spans.forEach { (x, txt) ->
                val colIdx = anchors.indices.minByOrNull { abs(anchors[it] - x) } ?: 0
                if (colIdx < colCount) {
                    row[colIdx] = if (row[colIdx].isEmpty()) txt else "${row[colIdx]} $txt"
                }
            }
            row
        }.filter { r -> r.any { it.isNotBlank() } }
    }

    private fun extractEmbeddedImages(page: PDPage): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        val resources = page.resources ?: return result
        runCatching {
            for (name: COSName in resources.xObjectNames) {
                val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                if (xObj is PDImageXObject) {
                    val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                    try {
                        val baos = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                        result += baos.toByteArray()
                    } finally {
                        bmp.recycle()
                    }
                    if (result.size >= 8) break
                }
            }
        }
        return result
    }

    // =========================================================================
    // 4. OOXML WRITERS (.docx, .pptx, .xlsx)
    // =========================================================================

    fun writeDocx(
        pages: List<List<RichBlock>>,
        outFile: File
    ) {
        val mediaFiles = mutableListOf<Pair<String, ByteArray>>()
        val relEntries = StringBuilder()
        val bodyXml = StringBuilder()
        var nextRelId = 1
        var nextDocPrId = 1

        pages.forEachIndexed { pageIdx, blocks ->
            if (pageIdx > 0) {
                bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
            blocks.forEach { block ->
                when (block) {
                    is RichBlock.Paragraph -> {
                        bodyXml.append("<w:p>")
                        if (block.headingLevel in 1..3) {
                            bodyXml.append("<w:pPr><w:pStyle w:val=\"Heading${block.headingLevel}\"/></w:pPr>")
                        }
                        bodyXml.append("<w:r><w:rPr>")
                        if (block.bold || block.headingLevel > 0) bodyXml.append("<w:b/>")
                        if (block.italic) bodyXml.append("<w:i/>")
                        val halfPts = when (block.headingLevel) {
                            1 -> 36
                            2 -> 28
                            3 -> 24
                            else -> 22
                        }
                        bodyXml.append("<w:sz w:val=\"$halfPts\"/>")
                        bodyXml.append("</w:rPr><w:t xml:space=\"preserve\">${xmlEscape(block.text)}</w:t></w:r></w:p>")
                    }
                    is RichBlock.ImageBytes -> {
                        val imgIdx = mediaFiles.size + 1
                        val fileName = "image$imgIdx.jpg"
                        val rId = "rId${nextRelId++}"
                        mediaFiles += fileName to block.bytes
                        relEntries.append(
                            "<Relationship Id=\"$rId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/$fileName\"/>"
                        )
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(block.bytes, 0, block.bytes.size, opts)
                        val wPx = opts.outWidth.coerceAtLeast(100)
                        val hPx = opts.outHeight.coerceAtLeast(100)
                        val maxWidthEmu = 5760000L // ~6.3 inches
                        val cx = maxWidthEmu
                        val cy = ((hPx.toDouble() / wPx.toDouble()) * cx).toLong().coerceIn(914400L, 8400000L)
                        val docPrId = nextDocPrId++
                        bodyXml.append(
                            """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"><wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$docPrId" name="Image $docPrId"/><a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:nvPicPr><pic:cNvPr id="$docPrId" name="$fileName"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed="$rId" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""
                        )
                    }
                    is RichBlock.Table -> {
                        bodyXml.append("<w:tbl>")
                        block.rows.forEach { row ->
                            bodyXml.append("<w:tr>")
                            row.forEach { cell ->
                                bodyXml.append("<w:tc><w:p><w:r><w:t xml:space=\"preserve\">${xmlEscape(cell)}</w:t></w:r></w:p></w:tc>")
                            }
                            bodyXml.append("</w:tr>")
                        }
                        bodyXml.append("</w:tbl>")
                    }
                    is RichBlock.PageBreak -> bodyXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                }
            }
        }

        val stylesRelId = "rId${nextRelId++}"
        relEntries.append(
            "<Relationship Id=\"$stylesRelId\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
        )

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            putZipText(
                zos, "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""
            )
            putZipText(
                zos, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )
            putZipText(
                zos, "word/_rels/document.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$relEntries</Relationships>"""
            )
            putZipText(
                zos, "word/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="36"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="24"/></w:rPr></w:style>
</w:styles>"""
            )
            putZipText(
                zos, "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <w:body>$bodyXml<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/></w:sectPr></w:body>
</w:document>"""
            )
            mediaFiles.forEach { (name, bytes) -> putZipBytes(zos, "word/media/$name", bytes) }
        }
    }

    data class PptSlideSpec(
        val title: String,
        val bullets: List<String> = emptyList(),
        val imageBytes: ByteArray? = null
    )

    fun writePptx(slides: List<PptSlideSpec>, outFile: File) {
        val safeSlides = slides.ifEmpty { listOf(PptSlideSpec("Slide 1", listOf("No content"))) }
        val slideW = 12192000L // 16:9 widescreen (13.333 in)
        val slideH = 6858000L  // 7.5 in
        val contentOverrides = StringBuilder()
        val presRels = StringBuilder()
        val sldIdLst = StringBuilder()

        safeSlides.forEachIndexed { idx, _ ->
            val n = idx + 1
            val rId = "rId${n + 1}"
            contentOverrides.append(
                """<Override PartName="/ppt/slides/slide$n.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
            )
            presRels.append(
                """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$n.xml"/>"""
            )
            sldIdLst.append("""<p:sldId id="${256 + idx}" r:id="$rId"/>""")
        }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            putZipText(
                zos, "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
  $contentOverrides
</Types>"""
            )
            putZipText(
                zos, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""
            )
            putZipText(
                zos, "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>
  <p:sldIdLst>$sldIdLst</p:sldIdLst>
  <p:sldSz cx="$slideW" cy="$slideH"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""
            )
            putZipText(
                zos, "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
  $presRels
</Relationships>"""
            )
            putZipText(
                zos, "ppt/slideMasters/slideMaster1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>"""
            )
            putZipText(
                zos, "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""
            )
            putZipText(
                zos, "ppt/slideLayouts/slideLayout1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank">
  <p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>
</p:sldLayout>"""
            )
            putZipText(
                zos, "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""
            )

            safeSlides.forEachIndexed { idx, spec ->
                val n = idx + 1
                val imgBytes = spec.imageBytes
                if (imgBytes != null) {
                    val imgName = "slide_img_$n.jpg"
                    putZipBytes(zos, "ppt/media/$imgName", imgBytes)
                    putZipText(
                        zos, "ppt/slides/_rels/slide$n.xml.rels",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/$imgName"/>
</Relationships>"""
                    )
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, opts)
                    val iw = opts.outWidth.coerceAtLeast(1).toDouble()
                    val ih = opts.outHeight.coerceAtLeast(1).toDouble()
                    val scale = min(slideW.toDouble() / iw, slideH.toDouble() / ih)
                    val cx = (iw * scale).toLong()
                    val cy = (ih * scale).toLong()
                    val ox = (slideW - cx) / 2L
                    val oy = (slideH - cy) / 2L
                    putZipText(
                        zos, "ppt/slides/slide$n.xml",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>
    <p:pic>
      <p:nvPicPr><p:cNvPr id="2" name="Page $n"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>
      <p:blipFill><a:blip r:embed="rId2"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>
      <p:spPr><a:xfrm><a:off x="$ox" y="$oy"/><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
    </p:pic>
  </p:spTree></p:cSld>
</p:sld>"""
                    )
                } else {
                    putZipText(
                        zos, "ppt/slides/_rels/slide$n.xml.rels",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""
                    )
                    val bulletsXml = spec.bullets.take(24).joinToString("") { line ->
                        """<a:p><a:r><a:rPr lang="en-US" sz="1800"/><a:t>${xmlEscape(line)}</a:t></a:r></a:p>"""
                    }
                    putZipText(
                        zos, "ppt/slides/slide$n.xml",
                        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld><p:spTree>
    <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="600000" y="360000"/><a:ext cx="10992000" cy="800000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
      <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/><a:p><a:r><a:rPr lang="en-US" sz="2800" b="1"/><a:t>${xmlEscape(spec.title)}</a:t></a:r></a:p></p:txBody>
    </p:sp>
    <p:sp>
      <p:nvSpPr><p:cNvPr id="3" name="Body"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
      <p:spPr><a:xfrm><a:off x="600000" y="1300000"/><a:ext cx="10992000" cy="5100000"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
      <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>$bulletsXml</p:txBody>
    </p:sp>
  </p:spTree></p:cSld>
</p:sld>"""
                    )
                }
            }
        }
    }

    fun writeXlsx(sheets: List<SheetTable>, outFile: File) {
        val safeSheets = sheets.ifEmpty { listOf(SheetTable("Sheet 1", listOf(listOf("No table data found")))) }
        val overrides = StringBuilder()
        val wbSheets = StringBuilder()
        val wbRels = StringBuilder()

        safeSheets.forEachIndexed { idx, sheet ->
            val n = idx + 1
            val cleanName = sheet.name.replace(Regex("[\\\\/?*\\[\\]:]"), "_").take(31).ifBlank { "Sheet$n" }
            overrides.append(
                """<Override PartName="/xl/worksheets/sheet$n.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
            )
            wbSheets.append("""<sheet name="${xmlEscape(cleanName)}" sheetId="$n" r:id="rId$n"/>""")
            wbRels.append(
                """<Relationship Id="rId$n" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$n.xml"/>"""
            )
        }

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outFile))).use { zos ->
            putZipText(
                zos, "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  $overrides
</Types>"""
            )
            putZipText(
                zos, "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            putZipText(
                zos, "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$wbSheets</sheets>
</workbook>"""
            )
            putZipText(
                zos, "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$wbRels</Relationships>"""
            )
            safeSheets.forEachIndexed { idx, sheet ->
                val n = idx + 1
                val rowsXml = StringBuilder()
                sheet.rows.forEachIndexed { rIdx, row ->
                    val rNum = rIdx + 1
                    rowsXml.append("<row r=\"$rNum\">")
                    row.forEachIndexed { cIdx, value ->
                        val ref = "${columnLetter(cIdx)}$rNum"
                        val trimmed = value.trim()
                        val asNum = trimmed.toDoubleOrNull()
                        if (asNum != null && trimmed.isNotEmpty() && !trimmed.startsWith("0") || trimmed == "0") {
                            rowsXml.append("<c r=\"$ref\"><v>$trimmed</v></c>")
                        } else {
                            rowsXml.append("<c r=\"$ref\" t=\"inlineStr\"><is><t>${xmlEscape(trimmed)}</t></is></c>")
                        }
                    }
                    rowsXml.append("</row>")
                }
                putZipText(
                    zos, "xl/worksheets/sheet$n.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>$rowsXml</sheetData>
</worksheet>"""
                )
            }
        }
    }

    // =========================================================================
    // 5. XML / ZIP HELPERS
    // =========================================================================

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val out = mutableListOf<String>()
        val parser = Xml.newPullParser()
        zip.getInputStream(entry).use { ins ->
            parser.setInput(ins, "UTF-8")
            var inSi = false
            val buf = StringBuilder()
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name.orEmpty().substringAfter(':')
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (tag == "si") {
                            inSi = true
                            buf.setLength(0)
                        } else if (tag == "t" && inSi) {
                            buf.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (tag == "si") {
                            out += buf.toString()
                            inSi = false
                        }
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun readRelationships(zip: ZipFile, relPath: String): Map<String, String> {
        val entry = zip.getEntry(relPath) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        val parser = Xml.newPullParser()
        zip.getInputStream(entry).use { ins ->
            parser.setInput(ins, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "Relationship") {
                    val id = attrValue(parser, "Id")
                    val target = attrValue(parser, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) map[id] = target
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun readWorkbookSheetDefs(zip: ZipFile): List<Pair<String, String>> {
        val entry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val out = mutableListOf<Pair<String, String>>()
        val parser = Xml.newPullParser()
        zip.getInputStream(entry).use { ins ->
            parser.setInput(ins, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "sheet") {
                    val name = attrValue(parser, "name").orEmpty()
                    val rId = attrValue(parser, "id").orEmpty()
                    out += name to rId
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun readPresentationSlideRIds(zip: ZipFile): List<String> {
        val entry = zip.getEntry("ppt/presentation.xml") ?: return emptyList()
        val out = mutableListOf<String>()
        val parser = Xml.newPullParser()
        zip.getInputStream(entry).use { ins ->
            parser.setInput(ins, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "sldId") {
                    attrValue(parser, "id")?.takeIf { it.startsWith("rId") }?.let { out += it }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun parseXlsxSheetRows(ins: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ins, "UTF-8")
        var currentRow = mutableMapOf<Int, String>()
        var inRow = false
        var cellCol = 0
        var cellType = ""
        var cellValue = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name.orEmpty().substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        inRow = true
                        currentRow = mutableMapOf()
                        cellCol = 0
                    }
                    "c" -> if (inRow) {
                        val ref = attrValue(parser, "r").orEmpty()
                        cellCol = parseColumnIndex(ref, cellCol)
                        cellType = attrValue(parser, "t").orEmpty()
                        cellValue = StringBuilder()
                    }
                    "v", "t" -> if (inRow) {
                        cellValue.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "c" -> if (inRow) {
                        val raw = cellValue.toString().trim()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) }.orEmpty()
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        if (resolved.isNotEmpty()) currentRow[cellCol] = resolved
                        cellCol++
                    }
                    "row" -> if (inRow) {
                        if (currentRow.isNotEmpty()) {
                            val maxCol = (currentRow.keys.maxOrNull() ?: 0).coerceAtMost(35)
                            rows += (0..maxCol).map { c -> currentRow[c].orEmpty() }
                        }
                        inRow = false
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun parseColumnIndex(cellRef: String, fallback: Int): Int {
        val letters = cellRef.takeWhile { it.isLetter() }.uppercase(Locale.US)
        if (letters.isEmpty()) return fallback
        var col = 0
        for (ch in letters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun columnLetter(indexZeroBased: Int): String {
        var n = indexZeroBased + 1
        val sb = StringBuilder()
        while (n > 0) {
            val rem = (n - 1) % 26
            sb.insert(0, ('A'.code + rem).toChar())
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private fun attrValue(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val name = parser.getAttributeName(i).substringAfter(':')
            if (name == localName) return parser.getAttributeValue(i)
        }
        return null
    }

    private fun normalizeZipPath(baseDir: String, target: String): String {
        if (target.startsWith("/")) return target.removePrefix("/")
        val parts = (baseDir + target).split('/').filter { it.isNotEmpty() && it != "." }
        val stack = ArrayDeque<String>()
        for (part in parts) {
            if (part == "..") {
                if (stack.isNotEmpty()) stack.removeLast()
            } else {
                stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun putZipText(zos: ZipOutputStream, entryName: String, content: String) {
        putZipBytes(zos, entryName, content.toByteArray(Charsets.UTF_8))
    }

    private fun putZipBytes(zos: ZipOutputStream, entryName: String, bytes: ByteArray) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun xmlEscape(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
        .replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), "")
}
