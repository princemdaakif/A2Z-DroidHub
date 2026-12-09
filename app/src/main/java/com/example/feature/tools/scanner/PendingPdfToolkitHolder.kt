package com.example.feature.tools.scanner

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class IncomingPdfToolkitPayload(
    val uris: List<Uri> = emptyList(),
    val mimeType: String? = null,
    val suggestedToolId: String? = null,
    val rawText: String? = null
)

/**
 * In-memory handoff for Android Share (ACTION_SEND / ACTION_SEND_MULTIPLE) and Open-With (ACTION_VIEW)
 * intents targeting the offline PDF Toolkit.
 */
object PendingPdfToolkitHolder {
    private val _pending = MutableStateFlow<IncomingPdfToolkitPayload?>(null)
    val pending: StateFlow<IncomingPdfToolkitPayload?> = _pending.asStateFlow()

    fun offer(
        uris: List<Uri>,
        mimeType: String? = null,
        suggestedToolId: String? = null,
        rawText: String? = null
    ) {
        if (uris.isEmpty() && rawText.isNullOrBlank()) return
        _pending.value = IncomingPdfToolkitPayload(
            uris = uris,
            mimeType = mimeType,
            suggestedToolId = suggestedToolId,
            rawText = rawText
        )
    }

    fun consume(): IncomingPdfToolkitPayload? {
        val current = _pending.value
        _pending.value = null
        return current
    }

    fun suggestToolIdFor(uris: List<Uri>, mimeType: String?): String? {
        val lowerMime = mimeType?.lowercase().orEmpty()
        val firstPath = uris.firstOrNull()?.toString()?.lowercase().orEmpty()
        return when {
            lowerMime == "application/pdf" || firstPath.endsWith(".pdf") ->
                if (uris.size > 1) "merge_pdf" else "compress_pdf"
            lowerMime.startsWith("image/") ||
                firstPath.endsWith(".jpg") || firstPath.endsWith(".jpeg") ||
                firstPath.endsWith(".png") || firstPath.endsWith(".webp") -> "jpg_to_pdf"
            lowerMime.contains("wordprocessingml") || firstPath.endsWith(".docx") -> "word_to_pdf"
            lowerMime.contains("presentationml") || firstPath.endsWith(".pptx") -> "ppt_to_pdf"
            lowerMime.contains("spreadsheetml") || lowerMime.contains("ms-excel") ||
                lowerMime.contains("csv") || firstPath.endsWith(".xlsx") ||
                firstPath.endsWith(".xls") || firstPath.endsWith(".csv") -> "csv_excel_to_pdf"
            lowerMime == "text/plain" || firstPath.endsWith(".txt") -> "text_to_pdf"
            else -> null
        }
    }

    fun isDocumentIntent(uris: List<Uri>, mimeType: String?): Boolean {
        val lowerMime = mimeType?.lowercase().orEmpty()
        if (lowerMime == "application/pdf" ||
            lowerMime.contains("wordprocessingml") ||
            lowerMime.contains("presentationml") ||
            lowerMime.contains("spreadsheetml") ||
            lowerMime.contains("ms-excel") ||
            lowerMime == "text/csv" ||
            lowerMime == "text/comma-separated-values" ||
            lowerMime == "text/plain"
        ) {
            return true
        }
        return uris.any { uri ->
            val s = uri.toString().lowercase()
            s.endsWith(".pdf") || s.endsWith(".docx") || s.endsWith(".pptx") ||
                s.endsWith(".xlsx") || s.endsWith(".xls") || s.endsWith(".csv") || s.endsWith(".txt")
        }
    }
}
