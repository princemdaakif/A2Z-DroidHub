package com.example.feature.tools.pricetracker

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SharedProductHint(
    val url: String,
    val title: String? = null,
    val price: Double? = null,
    val rawText: String = ""
)

data class PriceFetchLogEntry(
    val step: String,
    val host: String,
    val httpCode: Int? = null,
    val detail: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Pure-Kotlin helper for instant Amazon/Flipkart/Myntra shared-text parsing,
 * Indian currency parsing (e.g., ₹1,299.00, ₹1,29,999.00, Rs. 49,990),
 * and diagnostic fetch log formatting.
 */
object SharedProductTextParser {

    private val urlRegex = Regex("""https?://[^\s"'<>\]\)]+""", RegexOption.IGNORE_CASE)

    private val indianPriceWithCurrencyRegex = Regex(
        """(?:₹|rs\.?|inr)\s*([\d]{1,3}(?:,\d{2,3})*(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""",
        RegexOption.IGNORE_CASE
    )

    private val boilerplatePhrases = listOf(
        Regex("""(?i)\bcheck\s+this\s+deal\s+out\s+on\s+amazon(?:\.in)?\b"""),
        Regex("""(?i)\bcheck\s+this\s+out\s+on\s+amazon(?:\.in)?\b"""),
        Regex("""(?i)\bcheck\s+out\s+this\s+product\b"""),
        Regex("""(?i)\bcheck\s+this\s+out\b"""),
        Regex("""(?i)\btake\s+a\s+look\s+at\s+this\b"""),
        Regex("""(?i)\blimited[\s\-]+time\s+deal\b"""),
        Regex("""(?i)\bdeal\s+of\s+the\s+day\b"""),
        Regex("""(?i)\bbest\s+seller\b"""),
        Regex("""(?i)\bprice\s+drop\b"""),
        Regex("""(?i)\bdeal\s*:"""),
        Regex("""(?i)\bavailable\s+now\s+at\b"""),
        Regex("""(?i)\bbuy\s+now\b"""),
        Regex("""(?i)\bshop\s+now\b"""),
        Regex("""(?i)\bshared\s+via\b.*$"""),
        Regex("""(?i)\bon\s+(?:amazon(?:\.in)?|flipkart(?:\.com)?|myntra|meesho|ajio|croma|reliance\s+digital|tata\s+cliq|jiomart|nykaa|snapdeal)\b"""),
        Regex("""(?i)\b(?:amazon\.in|flipkart\.com|myntra\.com)\s*:?""")
    )

    private val emiContextRegex = Regex(
        """(?i)(?:\bemi\b|/\s*month|/\s*mo\b|per\s*month|no\s*cost\s*emi|exchange|cashback|instant\s*discount|save\s*extra|coupon)"""
    )

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = urlRegex.find(rawText)?.value ?: return null
        return match.trimEnd('.', ',', ';', '!', ')', ']', '"', '\'')
    }

    fun hostOf(url: String?): String {
        if (url.isNullOrBlank()) return "unknown"
        return runCatching { URI(url).host?.lowercase(Locale.US) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: url.substringAfter("://", url).substringBefore('/').substringBefore('?').lowercase(Locale.US)
                .ifBlank { "unknown" }
    }

    /**
     * Parses Indian prices accurately, including Indian comma grouping (₹1,29,999.00, ₹1,299.00, Rs. 499).
     */
    fun parseIndianPrice(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val normalized = raw
            .replace('\u00A0', ' ')
            .replace("₹", "")
            .replace(Regex("""(?i)\brs\.?\s*"""), "")
            .replace(Regex("""(?i)\binr\s*"""), "")
            .replace("$", "")
            .replace("€", "")
            .replace("£", "")
            .trim()
        val match = Regex("""(\d{1,3}(?:,\d{2,3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)""")
            .find(normalized)?.groupValues?.getOrNull(1)
            ?: return null
        val value = match.replace(",", "").toDoubleOrNull() ?: return null
        return if (value.isFinite() && value in 1.0..2_500_000.0) value else null
    }

    /**
     * Extracts URL, cleaned product title (from text before the link), and any ₹/Rs. price
     * from raw Amazon/Flipkart/store share text.
     */
    fun parseSharedText(rawText: String?): SharedProductHint? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.replace('\u00A0', ' ').trim()
        val urlMatch = urlRegex.find(trimmed) ?: return null
        val url = urlMatch.value.trimEnd('.', ',', ';', '!', ')', ']', '"', '\'')
        val beforeLink = trimmed.substring(0, urlMatch.range.first).trim()
        val afterLink = trimmed.substring(urlMatch.range.last + 1).trim()

        val extractedPrice = extractPriceFromText(beforeLink) ?: extractPriceFromText(trimmed)
        val cleanedTitle = cleanSharedTitle(beforeLink)
            .ifBlank { cleanSharedTitle(afterLink) }
            .takeIf { it.length >= 4 && !it.startsWith("http", ignoreCase = true) }

        return SharedProductHint(
            url = url,
            title = cleanedTitle,
            price = extractedPrice,
            rawText = trimmed
        )
    }

    private fun extractPriceFromText(text: String): Double? {
        if (text.isBlank()) return null
        val matches = indianPriceWithCurrencyRegex.findAll(text).toList()
        if (matches.isEmpty()) return null
        // Prefer prices NOT sitting inside EMI/exchange/cashback copy
        for (m in matches) {
            val start = (m.range.first - 24).coerceAtLeast(0)
            val end = (m.range.last + 24).coerceAtMost(text.length)
            val ctx = text.substring(start, end)
            if (!emiContextRegex.containsMatchIn(ctx)) {
                parseIndianPrice(m.groupValues[1])?.let { return it }
            }
        }
        return matches.firstNotNullOfOrNull { parseIndianPrice(it.groupValues[1]) }
    }

    internal fun cleanSharedTitle(segment: String): String {
        if (segment.isBlank()) return ""
        var out = segment
            .replace("\r", " ")
            .replace("\n", " ")
        // Remove explicit price fragments from the title text so title stays crisp
        out = indianPriceWithCurrencyRegex.replace(out, " ")
        for (pattern in boilerplatePhrases) {
            out = pattern.replace(out, " ")
        }
        out = out
            .replace(Regex("""\b(?:for|at|only|just|now)\s*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""^\s*(?:for|at|only|just|now)\s+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trimStart('-', '–', '—', ':', '|', '•', '"', '\'', '(', '[', '.', ',')
            .trimEnd('-', '–', '—', ':', '|', '•', '"', '\'', '.', ',')
            .trim()
        // Drop dangling "on" / "at" / "from" left after stripping store name
        out = out.replace(Regex("""\s+(?:on|at|from|in)\s*$""", RegexOption.IGNORE_CASE), "").trim()
        return out.take(160)
    }

    fun formatFetchLog(entries: List<PriceFetchLogEntry>): String {
        if (entries.isEmpty()) return "No fetch logs yet."
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        return entries.joinToString("\n") { e ->
            val time = fmt.format(Date(e.timestampMs))
            val code = e.httpCode?.let { "HTTP $it" } ?: "—"
            val detail = if (e.detail.isNotBlank()) " · ${e.detail}" else ""
            "[$time] ${e.step} · ${e.host} · $code$detail"
        }
    }
}
