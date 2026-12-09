package com.example.feature.tools.scanner

import android.graphics.Bitmap
import android.net.Uri

enum class ToolQualityBadge(val label: String, val explanation: String) {
    FULL("Full", "Complete offline support with full fidelity."),
    BASIC("Basic", "Offline conversion for text, headings, lists, tables, and images. Complex layouts, charts, or animations may be simplified."),
    UNAVAILABLE("Unavailable", "Not available on this device.")
}

enum class PdfToolGroup(val title: String, val subtitle: String) {
    ORGANIZE("Organize", "Merge, split, rotate, delete, reorder & insert images"),
    CONVERT_TO_PDF("Convert to PDF", "JPG, Text, CSV/Excel, Word & PowerPoint to PDF"),
    CONVERT_FROM_PDF("Convert from PDF", "PDF to JPG, Word, PowerPoint & Excel"),
    OPTIMIZE_SECURE("Optimize & Secure", "Compress, password protect, unlock & watermark"),
    IMAGES("Images", "Offline JPEG resize, scale & quality control"),
    SCAN_SIGN_OCR("Scan, Sign & OCR", "Camera scanner, ID card layout, signature & OCR")
}

enum class PdfToolId(
    val key: String,
    val title: String,
    val shortTitle: String,
    val subtitle: String,
    val group: PdfToolGroup,
    val quality: ToolQualityBadge,
    val acceptedMimeTypes: List<String>,
    val allowMultipleFiles: Boolean = false,
    val supportsPdfInput: Boolean = false
) {
    // 1. Organize
    MERGE_PDF(
        key = "merge_pdf",
        title = "Merge PDF",
        shortTitle = "Merge",
        subtitle = "Combine multiple PDFs in any order",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        allowMultipleFiles = true,
        supportsPdfInput = true
    ),
    SPLIT_PDF(
        key = "split_pdf",
        title = "Split PDF",
        shortTitle = "Split",
        subtitle = "Extract by page range or selected pages",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    ROTATE_PDF(
        key = "rotate_pdf",
        title = "Rotate PDF",
        shortTitle = "Rotate",
        subtitle = "Rotate selected pages or all by 90°, 180°, or 270°",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    DELETE_PAGES(
        key = "delete_pages",
        title = "Delete pages",
        shortTitle = "Delete",
        subtitle = "Thumbnail preview with multi-select removal",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    REORDER_PAGES(
        key = "reorder_pages",
        title = "Reorder pages",
        shortTitle = "Reorder",
        subtitle = "Rearrange PDF pages with thumbnail previews",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    INSERT_IMAGES(
        key = "insert_images",
        title = "Insert images in PDF",
        shortTitle = "Insert image",
        subtitle = "Place an image on any page with custom position & size",
        group = PdfToolGroup.ORGANIZE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),

    // 2. Convert to PDF
    JPG_TO_PDF(
        key = "jpg_to_pdf",
        title = "JPG to PDF",
        shortTitle = "JPG to PDF",
        subtitle = "Reorder photos, page size, margins & quality",
        group = PdfToolGroup.CONVERT_TO_PDF,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("image/*"),
        allowMultipleFiles = true
    ),
    TEXT_TO_PDF(
        key = "text_to_pdf",
        title = "Text to PDF",
        shortTitle = "Text to PDF",
        subtitle = "10 fonts, alignment, line spacing & font size",
        group = PdfToolGroup.CONVERT_TO_PDF,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("text/plain")
    ),
    CSV_EXCEL_TO_PDF(
        key = "csv_excel_to_pdf",
        title = "CSV & Excel to PDF",
        shortTitle = "Sheet to PDF",
        subtitle = "Convert .csv, .xlsx & .xls as clean fitted tables",
        group = PdfToolGroup.CONVERT_TO_PDF,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf(
            "text/csv",
            "text/comma-separated-values",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel",
            "*/*"
        )
    ),
    WORD_TO_PDF(
        key = "word_to_pdf",
        title = "Word to PDF",
        shortTitle = "Word to PDF",
        subtitle = "Convert .docx text, headings, lists, tables & images",
        group = PdfToolGroup.CONVERT_TO_PDF,
        quality = ToolQualityBadge.BASIC,
        acceptedMimeTypes = listOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "*/*"
        )
    ),
    PPT_TO_PDF(
        key = "ppt_to_pdf",
        title = "PPT to PDF",
        shortTitle = "PPT to PDF",
        subtitle = "Convert .pptx slides, lists, tables & images",
        group = PdfToolGroup.CONVERT_TO_PDF,
        quality = ToolQualityBadge.BASIC,
        acceptedMimeTypes = listOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "*/*"
        )
    ),

    // 3. Convert from PDF
    PDF_TO_JPG(
        key = "pdf_to_jpg",
        title = "PDF to JPG",
        shortTitle = "PDF to JPG",
        subtitle = "Export every page with custom quality & DPI",
        group = PdfToolGroup.CONVERT_FROM_PDF,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    PDF_TO_WORD(
        key = "pdf_to_word",
        title = "PDF to Word",
        shortTitle = "PDF to Word",
        subtitle = "Editable (.docx + OCR fallback) or Looks identical",
        group = PdfToolGroup.CONVERT_FROM_PDF,
        quality = ToolQualityBadge.BASIC,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    PDF_TO_PPT(
        key = "pdf_to_ppt",
        title = "PDF to PPT",
        shortTitle = "PDF to PPT",
        subtitle = "Export to .pptx as Image slides or Text slides",
        group = PdfToolGroup.CONVERT_FROM_PDF,
        quality = ToolQualityBadge.BASIC,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    PDF_TO_EXCEL(
        key = "pdf_to_excel",
        title = "PDF to Excel",
        shortTitle = "PDF to Excel",
        subtitle = "Extract text-based PDF tables into .xlsx sheets",
        group = PdfToolGroup.CONVERT_FROM_PDF,
        quality = ToolQualityBadge.BASIC,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),

    // 4. Optimize and secure
    COMPRESS_PDF(
        key = "compress_pdf",
        title = "Compress PDF",
        shortTitle = "Compress",
        subtitle = "Low, Medium & High levels with before/after size",
        group = PdfToolGroup.OPTIMIZE_SECURE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    PROTECT_PDF(
        key = "protect_pdf",
        title = "Protect PDF",
        shortTitle = "Protect",
        subtitle = "Open password & print/edit/copy restrictions",
        group = PdfToolGroup.OPTIMIZE_SECURE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    UNLOCK_PDF(
        key = "unlock_pdf",
        title = "Unlock PDF",
        shortTitle = "Unlock",
        subtitle = "Remove password from a PDF you own",
        group = PdfToolGroup.OPTIMIZE_SECURE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    WATERMARK_PDF(
        key = "watermark_pdf",
        title = "Add watermark",
        shortTitle = "Watermark",
        subtitle = "Text or logo watermark with position, size & opacity",
        group = PdfToolGroup.OPTIMIZE_SECURE,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),

    // 5. Images
    RESIZE_JPG(
        key = "resize_jpg",
        title = "Resize JPG",
        shortTitle = "Resize JPG",
        subtitle = "Exact W×H dimensions, percentage scale & quality",
        group = PdfToolGroup.IMAGES,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("image/*"),
        allowMultipleFiles = true
    ),

    // 6. Preserved Scanner, Sign & OCR tools (merged, no duplicates)
    SCAN_DOCUMENT(
        key = "scan_document",
        title = "Document Scanner",
        shortTitle = "Scan",
        subtitle = "ML Kit scanner with CameraX offline crop fallback",
        group = PdfToolGroup.SCAN_SIGN_OCR,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("image/*")
    ),
    ID_CARD_SCAN(
        key = "id_card_scan",
        title = "ID Card to A4",
        shortTitle = "ID Card",
        subtitle = "Place Front & Back ID scans neatly onto one A4 PDF",
        group = PdfToolGroup.SCAN_SIGN_OCR,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("image/*")
    ),
    SIGN_PDF(
        key = "sign_pdf",
        title = "Sign PDF",
        shortTitle = "Sign PDF",
        subtitle = "Draw or import a transparent signature onto any page",
        group = PdfToolGroup.SCAN_SIGN_OCR,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf"),
        supportsPdfInput = true
    ),
    OCR_SEARCHABLE_PDF(
        key = "ocr_searchable_pdf",
        title = "Offline OCR & Searchable PDF",
        shortTitle = "OCR",
        subtitle = "Extract text & embed invisible searchable text layer",
        group = PdfToolGroup.SCAN_SIGN_OCR,
        quality = ToolQualityBadge.FULL,
        acceptedMimeTypes = listOf("application/pdf", "image/*"),
        supportsPdfInput = true
    );

    companion object {
        fun fromKey(key: String?): PdfToolId? {
            if (key.isNullOrBlank()) return null
            return entries.firstOrNull { it.key.equals(key, ignoreCase = true) || it.name.equals(key, ignoreCase = true) }
        }

        val coreToolkitTools: List<PdfToolId>
            get() = entries.filter { it.group != PdfToolGroup.SCAN_SIGN_OCR }
    }
}

enum class PageSizePreset(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4", 595f, 842f),
    LETTER("Letter", 612f, 792f),
    FIT_IMAGE("Fit image", 0f, 0f)
}

enum class PdfMarginPreset(val label: String, val marginPt: Float) {
    NONE("None", 0f),
    SMALL("Small", 18f),
    MEDIUM("Medium", 36f),
    LARGE("Large", 54f)
}

enum class CompressPreset(val label: String, val detail: String, val dpi: Int, val jpegQuality: Int) {
    LOW("Low", "Smallest size · 96 DPI", 96, 50),
    MEDIUM("Medium", "Balanced · 130 DPI", 130, 68),
    HIGH("High", "High clarity · 175 DPI", 175, 82)
}

enum class RotateAngle(val degrees: Int, val label: String) {
    DEG_90(90, "90°"),
    DEG_180(180, "180°"),
    DEG_270(270, "270°")
}

enum class TextToPdfFont(
    val label: String,
    val familyName: String,
    val styleFlag: Int
) {
    SANS_REGULAR("Sans Serif", "sans-serif", android.graphics.Typeface.NORMAL),
    SANS_MEDIUM("Sans Medium", "sans-serif-medium", android.graphics.Typeface.NORMAL),
    SANS_LIGHT("Sans Light", "sans-serif-light", android.graphics.Typeface.NORMAL),
    SANS_CONDENSED("Condensed", "sans-serif-condensed", android.graphics.Typeface.NORMAL),
    SANS_BOLD("Sans Bold", "sans-serif", android.graphics.Typeface.BOLD),
    SERIF_REGULAR("Serif", "serif", android.graphics.Typeface.NORMAL),
    SERIF_BOLD("Serif Bold", "serif", android.graphics.Typeface.BOLD),
    MONO_REGULAR("Monospace", "monospace", android.graphics.Typeface.NORMAL),
    CASUAL("Casual", "casual", android.graphics.Typeface.NORMAL),
    CURSIVE("Cursive", "cursive", android.graphics.Typeface.NORMAL);

    fun toTypeface(): android.graphics.Typeface =
        android.graphics.Typeface.create(familyName, styleFlag)
}

enum class TextAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right"),
    JUSTIFY("Justify")
}

enum class OverlayPosition(val label: String) {
    CENTER("Center"),
    DIAGONAL("Diagonal"),
    TOP_LEFT("Top left"),
    TOP_RIGHT("Top right"),
    BOTTOM_LEFT("Bottom left"),
    BOTTOM_RIGHT("Bottom right")
}

enum class PdfToWordMode(val label: String, val description: String) {
    EDITABLE("Editable", "Extracts text paragraphs, headings & images (auto offline OCR for scanned PDFs)."),
    LOOKS_IDENTICAL("Looks identical", "Renders each page as a crisp image inside .docx so layout matches 1:1.")
}

enum class PdfToPptMode(val label: String, val description: String) {
    IMAGE_SLIDES("Image slides", "Places every PDF page as a full-bleed slide image."),
    TEXT_SLIDES("Text slides", "Extracts slide titles and bullet paragraphs into editable text boxes.")
}

enum class ResizeMode(val label: String) {
    PERCENTAGE("Percentage"),
    EXACT("Exact W × H")
}

data class TextToPdfOptions(
    val text: String = "",
    val font: TextToPdfFont = TextToPdfFont.SANS_REGULAR,
    val fontSizeSp: Float = 12f,
    val lineSpacingMultiplier: Float = 1.35f,
    val alignment: TextAlignment = TextAlignment.LEFT,
    val pageSize: PageSizePreset = PageSizePreset.A4,
    val margin: PdfMarginPreset = PdfMarginPreset.MEDIUM
)

data class ProtectPdfOptions(
    val openPassword: String = "",
    val ownerPassword: String = "",
    val allowPrinting: Boolean = true,
    val allowEditing: Boolean = false,
    val allowCopying: Boolean = false
)

data class WatermarkOptions(
    val isLogoMode: Boolean = false,
    val text: String = "CONFIDENTIAL",
    val logoUri: Uri? = null,
    val position: OverlayPosition = OverlayPosition.DIAGONAL,
    val sizePercent: Int = 38,
    val opacityPercent: Int = 30,
    val pageRange: String = "" // blank = all pages
)

data class InsertImageOptions(
    val imageUri: Uri? = null,
    val targetPageOneBased: Int = 1,
    val position: OverlayPosition = OverlayPosition.CENTER,
    val sizePercent: Int = 45
)

data class ResizeJpgOptions(
    val mode: ResizeMode = ResizeMode.PERCENTAGE,
    val scalePercent: Int = 50,
    val targetWidthPx: Int = 1280,
    val targetHeightPx: Int = 720,
    val keepAspectRatio: Boolean = true,
    val jpegQuality: Int = 85
)

data class ProcessingProgress(
    val stepLabel: String,
    val progressFraction: Float? = null,
    val detail: String = ""
)

data class PdfToolkitResult(
    val uri: Uri,
    val additionalUris: List<Uri> = emptyList(),
    val displayName: String,
    val mimeType: String,
    val toolId: PdfToolId,
    val beforeBytes: Long,
    val afterBytes: Long,
    val pageCount: Int,
    val warnings: List<String> = emptyList(),
    val extractedText: String? = null
) {
    val isPdfOutput: Boolean get() = mimeType == "application/pdf" || displayName.endsWith(".pdf", ignoreCase = true)
    val isImageOutput: Boolean get() = mimeType.startsWith("image/")
    val allOutputUris: List<Uri> get() = listOf(uri) + additionalUris
}

sealed class PdfToolkitError(
    val title: String,
    val message: String,
    val recoverable: Boolean = true
) {
    class EncryptedPdf(detail: String = "This PDF is password-protected. Unlock it first with the Unlock PDF tool.") :
        PdfToolkitError("Password-protected PDF", detail)

    class CorruptedFile(detail: String = "This file appears damaged or unreadable. Try re-exporting or picking another file.") :
        PdfToolkitError("File cannot be read", detail)

    class EmptyFile(detail: String = "This file is empty (0 bytes or 0 pages). Pick a file that contains content.") :
        PdfToolkitError("Empty file", detail)

    class FileTooLarge(sizeBytes: Long, maxBytes: Long) :
        PdfToolkitError(
            "File exceeds 100 MB limit",
            "Selected file is ${formatFileSizeBytes(sizeBytes)}, which is above the offline streaming limit (${formatFileSizeBytes(maxBytes)})."
        )

    class InvalidInput(detail: String) :
        PdfToolkitError("Check your options", detail)

    class Cancelled :
        PdfToolkitError("Cancelled", "Operation was cancelled and temporary files were cleaned up.", recoverable = true)

    class Unknown(detail: String) :
        PdfToolkitError("Could not finish", detail)
}

class PdfToolkitException(val error: PdfToolkitError, cause: Throwable? = null) :
    Exception(error.message, cause)

data class PdfPagePreviewItem(
    val pageIndex: Int,
    val thumbnail: Bitmap?,
    val rotationDegrees: Int = 0
)

enum class SelfTestStatus(val label: String) {
    PASS("Pass"),
    FAIL("Fail"),
    UNAVAILABLE("Unavailable")
}

data class SelfTestItemResult(
    val toolId: PdfToolId?,
    val name: String,
    val badge: ToolQualityBadge?,
    val status: SelfTestStatus,
    val durationMs: Long,
    val detail: String
)

fun formatFileSizeBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.2f MB".format(bytes / (1024.0 * 1024.0))
    }
}

object PdfRangeParser {
    fun parsePageRanges(spec: String, totalPages: Int): Result<List<Int>> {
        if (totalPages <= 0) return Result.failure(IllegalArgumentException("PDF has no pages"))
        val trimmed = spec.trim()
        if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Page range is empty"))
        val result = linkedSetOf<Int>()
        for (rawPart in trimmed.split(",", ";")) {
            val token = rawPart.trim()
            if (token.isEmpty()) continue
            if (token.contains("-")) {
                val bounds = token.split("-")
                if (bounds.size != 2) return Result.failure(IllegalArgumentException("Invalid range: $token"))
                val start = bounds[0].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in $token"))
                val end = bounds[1].trim().toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page number in $token"))
                if (start < 1 || end > totalPages || start > end) {
                    return Result.failure(IllegalArgumentException("Range $token out of bounds 1..$totalPages"))
                }
                for (p in start..end) result += (p - 1)
            } else {
                val single = token.toIntOrNull()
                    ?: return Result.failure(IllegalArgumentException("Invalid page: $token"))
                if (single < 1 || single > totalPages) {
                    return Result.failure(IllegalArgumentException("Page $single out of bounds 1..$totalPages"))
                }
                result += (single - 1)
            }
        }
        return if (result.isEmpty()) {
            Result.failure(IllegalArgumentException("No pages selected"))
        } else {
            Result.success(result.toList())
        }
    }
}
