package com.example.core.share

import android.net.Uri
import java.util.Locale

/**
 * Unified, pure-Kotlin share target classifier used by BOTH MainActivity and QuickDownloadActivity.
 * Prevents:
 * - Shopping/product links being misrouted to Video Downloader
 * - PDFs, Office files, or document URLs opening the Floating Video Downloader
 * - Streams (EXTRA_STREAM) being ignored when EXTRA_TEXT also carries a caption or link
 * - Plain non-URL text triggering Quick Download
 */
enum class ShareRouteTarget {
    PRICE_TRACKER,
    VIDEO_DOWNLOADER,
    PDF_TOOLKIT,
    TRANSFER,
    IGNORE_NON_MEDIA
}

data class ShareClassification(
    val target: ShareRouteTarget,
    val extractedUrl: String? = null,
    val suggestedPdfToolId: String? = null,
    val rawText: String? = null
)

object ShareContentRouter {

    private val urlRegex = Regex("""https?://[^\s"'<>\]\)]+""", RegexOption.IGNORE_CASE)

    private val shoppingHostTokens = listOf(
        "amazon.", "amzn.in", "amzn.to", "amzn.eu", "amzn.asia", "amz.run", "a.co/",
        "flipkart.com", "dl.flipkart.com", "fkrt.it", "fkrt.co", "fkrt.to", "fktr.in", "flip.kt",
        "myntra.com", "myntr.it", "myntra.onelink.me",
        "croma.com", "reliancedigital.in", "tatacliq.com", "tatacliq.onelink.me",
        "meesho.com", "msho.in", "meesho.onelink.me",
        "ajio.com", "ajio.onelink.me",
        "jiomart.com", "jiomart.onelink.me",
        "nykaa.com", "nykaa.onelink.me", "nykaaman.com", "nykaafashion.com",
        "snapdeal.com", "shopclues.com", "vijaysales.com",
        "bigbasket.com", "blinkit.com", "zepto.com", "zeptonow.com",
        "1mg.com", "pharmeasy.in", "netmeds.com",
        "purplle.com", "firstcry.com", "lenskart.com", "pepperfry.com",
        "urbanladder.com", "decathlon.in", "boat-lifestyle.com",
        "ebay.", "walmart.com", "bestbuy.com", "target.com", "aliexpress.com", "etsy.com"
    )

    private val shoppingPathMarkers = listOf(
        "/dp/", "/gp/product/", "/gp/aw/d/", "/p/itm", "/product/", "/products/", "/buy/", "/item/"
    )

    private val shoppingTextHints = listOf(
        "deal:", "check out this product", "on amazon", "on flipkart", "on myntra",
        "on meesho", "on ajio", "on nykaa", "limited-time deal", "price drop",
        "mrp", "₹", "rs.", "inr "
    )

    private val documentExtensions = listOf(
        ".pdf", ".doc", ".docx", ".xls", ".xlsx", ".ppt", ".pptx",
        ".csv", ".txt", ".rtf", ".odt", ".ods", ".odp", ".epub"
    )

    private val nonMediaArchiveExtensions = listOf(
        ".zip", ".rar", ".7z", ".tar", ".gz", ".apk", ".apks", ".xapk", ".iso", ".exe", ".msi", ".dmg"
    )

    private val knownMediaHostTokens = listOf(
        "youtube.com", "youtu.be", "music.youtube.com",
        "instagram.com", "instagr.am",
        "facebook.com", "fb.watch", "fb.com",
        "tiktok.com", "vm.tiktok.com", "vt.tiktok.com",
        "x.com", "twitter.com", "t.co/",
        "reddit.com", "redd.it", "v.redd.it",
        "vimeo.com", "dailymotion.com", "dai.ly/",
        "twitch.tv", "kick.com", "rumble.com",
        "bilibili.com", "b23.tv/", "vk.com", "ok.ru",
        "streamable.com", "threads.net", "threads.com",
        "snapchat.com", "pinterest.com", "pin.it/",
        "linkedin.com", "lnkd.in/",
        "soundcloud.com", "bandcamp.com", "mixcloud.com",
        "ted.com", "bsky.app", "tumblr.com",
        "imgur.com", "giphy.com", "loom.com",
        "drive.google.com/file", "terabox", "sharechat.com", "mojapp.in", "josh.app",
        "vimeo.com", "rutube.ru", "peertube", "odysee.com", "bitchute.com"
    )

    private val directMediaExtensions = listOf(
        ".mp4", ".mkv", ".webm", ".mov", ".m4v", ".avi", ".flv", ".3gp",
        ".m3u8", ".mpd", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac", ".gif", ".gifv"
    )

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = urlRegex.find(rawText)?.value ?: return null
        return match.trimEnd('.', ',', ';', '!', ')', ']', '"', '\'')
    }

    fun isDocumentMime(mimeType: String?): Boolean {
        val m = mimeType?.lowercase(Locale.US)?.trim().orEmpty()
        if (m.isEmpty()) return false
        return m == "application/pdf" ||
            m.contains("wordprocessingml") ||
            m.contains("presentationml") ||
            m.contains("spreadsheetml") ||
            m.contains("ms-excel") ||
            m.contains("msword") ||
            m.contains("ms-powerpoint") ||
            m == "text/csv" ||
            m == "text/comma-separated-values" ||
            m == "application/epub+zip" ||
            m == "application/rtf"
    }

    fun isDocumentUrl(url: String?): Boolean {
        val clean = url?.lowercase(Locale.US)?.substringBefore('?')?.substringBefore('#')?.trim() ?: return false
        return documentExtensions.any { clean.endsWith(it) } ||
            clean.contains(".pdf/") ||
            (clean.contains("download") && clean.contains("pdf"))
    }

    fun isArchiveOrPackageUrl(url: String?): Boolean {
        val clean = url?.lowercase(Locale.US)?.substringBefore('?')?.substringBefore('#')?.trim() ?: return false
        return nonMediaArchiveExtensions.any { clean.endsWith(it) }
    }

    fun isShoppingShare(url: String?, surroundingText: String? = null): Boolean {
        val lowerUrl = url?.lowercase(Locale.US).orEmpty()
        if (lowerUrl.isBlank()) return false
        if (isDocumentUrl(lowerUrl)) return false
        if (shoppingHostTokens.any { lowerUrl.contains(it) }) return true
        // Explicit product paths combined with shopping copy (never hijack YouTube/Reddit/etc.)
        val isKnownMedia = knownMediaHostTokens.any { lowerUrl.contains(it) }
        if (!isKnownMedia) {
            val pathPart = lowerUrl.substringAfter("://", "").substringAfter("/", "")
            val hasProductPath = shoppingPathMarkers.any { "/$pathPart".contains(it) }
            val lowerText = surroundingText?.lowercase(Locale.US).orEmpty()
            val hasShopHint = shoppingTextHints.any { lowerText.contains(it) }
            if (hasProductPath && (hasShopHint || lowerUrl.contains("shop") || lowerUrl.contains("store"))) {
                return true
            }
            if (hasProductPath && lowerUrl.contains("/dp/")) {
                return true
            }
        }
        return false
    }

    fun isLikelyMediaUrl(url: String?): Boolean {
        val lower = url?.lowercase(Locale.US)?.trim() ?: return false
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (isDocumentUrl(lower) || isArchiveOrPackageUrl(lower) || isShoppingShare(lower)) return false
        if (knownMediaHostTokens.any { lower.contains(it) }) return true
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (directMediaExtensions.any { pathOnly.endsWith(it) }) return true
        return false
    }

    /**
     * Pure-Kotlin classification for Android Share / Quick Download intents.
     * Note: accepts streamUris/streamPathHints as strings to keep unit tests pure JVM.
     */
    fun classifyRaw(
        mimeType: String?,
        extraText: String?,
        extraSubject: String?,
        dataString: String?,
        streamUriStrings: List<String>,
        explicitPdfAlias: Boolean = false,
        explicitPriceAlias: Boolean = false,
        strictVideoOnly: Boolean = false
    ): ShareClassification {
        val text = extraText.orEmpty().trim()
        val subject = extraSubject.orEmpty().trim()
        val combinedText = listOf(text, subject).filter { it.isNotBlank() }.joinToString(" ")
        val lowerMime = mimeType?.lowercase(Locale.US)?.trim().orEmpty()
        val extractedUrl = extractFirstUrl(text)
            ?: extractFirstUrl(subject)
            ?: extractFirstUrl(dataString)

        // 1. Explicit alias targets always win
        if (explicitPriceAlias) {
            return if (!extractedUrl.isNullOrBlank()) {
                ShareClassification(ShareRouteTarget.PRICE_TRACKER, extractedUrl = extractedUrl, rawText = combinedText)
            } else {
                ShareClassification(ShareRouteTarget.IGNORE_NON_MEDIA, rawText = combinedText)
            }
        }

        if (explicitPdfAlias) {
            val suggested = suggestPdfToolFromStrings(streamUriStrings, lowerMime)
                ?: if (streamUriStrings.isEmpty() && combinedText.isNotBlank()) "text_to_pdf" else null
            return ShareClassification(
                target = ShareRouteTarget.PDF_TOOLKIT,
                extractedUrl = extractedUrl,
                suggestedPdfToolId = suggested,
                rawText = combinedText
            )
        }

        // 2. Streams (PDF, Office docs, images, APKs, videos) ALWAYS take priority over caption links!
        if (streamUriStrings.isNotEmpty() || (lowerMime.isNotEmpty() && !lowerMime.startsWith("text/"))) {
            val docStream = isDocumentMime(lowerMime) ||
                streamUriStrings.any { uri -> isDocumentUrl(uri) }
            if (docStream) {
                return ShareClassification(
                    target = ShareRouteTarget.PDF_TOOLKIT,
                    suggestedPdfToolId = suggestPdfToolFromStrings(streamUriStrings, lowerMime) ?: "compress_pdf"
                )
            }
            if (strictVideoOnly) {
                return ShareClassification(ShareRouteTarget.IGNORE_NON_MEDIA)
            }
            return ShareClassification(ShareRouteTarget.TRANSFER)
        }

        // 3. URL checks (order matters: Document -> Shopping -> Media -> Fallback)
        if (!extractedUrl.isNullOrBlank()) {
            if (isDocumentUrl(extractedUrl)) {
                return ShareClassification(
                    target = ShareRouteTarget.PDF_TOOLKIT,
                    extractedUrl = extractedUrl,
                    suggestedPdfToolId = "compress_pdf",
                    rawText = combinedText
                )
            }
            if (isArchiveOrPackageUrl(extractedUrl)) {
                return ShareClassification(ShareRouteTarget.IGNORE_NON_MEDIA, extractedUrl = extractedUrl, rawText = combinedText)
            }
            if (isShoppingShare(extractedUrl, combinedText)) {
                return ShareClassification(
                    target = ShareRouteTarget.PRICE_TRACKER,
                    extractedUrl = extractedUrl,
                    rawText = combinedText
                )
            }
            if (isLikelyMediaUrl(extractedUrl)) {
                return ShareClassification(
                    target = ShareRouteTarget.VIDEO_DOWNLOADER,
                    extractedUrl = extractedUrl,
                    rawText = combinedText
                )
            }
            // Unknown HTTP link (could be a random article, login link, or unsupported webpage)
            return if (strictVideoOnly) {
                // Only reject obviously non-media plain links when invoked from share sheet if they are shopping/doc
                // Wait: user wants Quick Download to NOT hijack non-video links like PDFs/articles/notes.
                ShareClassification(ShareRouteTarget.IGNORE_NON_MEDIA, extractedUrl = extractedUrl, rawText = combinedText)
            } else {
                ShareClassification(ShareRouteTarget.VIDEO_DOWNLOADER, extractedUrl = extractedUrl, rawText = combinedText)
            }
        }

        // 4. Pure text without any URL (notes, PDF text snippets, messages)
        return ShareClassification(ShareRouteTarget.IGNORE_NON_MEDIA, rawText = combinedText)
    }

    fun classifyUris(
        mimeType: String?,
        extraText: String?,
        extraSubject: String?,
        dataUri: Uri?,
        streamUris: List<Uri>,
        explicitPdfAlias: Boolean = false,
        explicitPriceAlias: Boolean = false,
        strictVideoOnly: Boolean = false
    ): ShareClassification = classifyRaw(
        mimeType = mimeType,
        extraText = extraText,
        extraSubject = extraSubject,
        dataString = dataUri?.toString(),
        streamUriStrings = streamUris.map { it.toString() },
        explicitPdfAlias = explicitPdfAlias,
        explicitPriceAlias = explicitPriceAlias,
        strictVideoOnly = strictVideoOnly
    )

    private fun suggestPdfToolFromStrings(uris: List<String>, lowerMime: String): String? {
        val first = uris.firstOrNull()?.lowercase(Locale.US).orEmpty()
        return when {
            lowerMime == "application/pdf" || first.endsWith(".pdf") ->
                if (uris.size > 1) "merge_pdf" else "compress_pdf"
            lowerMime.startsWith("image/") ||
                first.endsWith(".jpg") || first.endsWith(".jpeg") ||
                first.endsWith(".png") || first.endsWith(".webp") -> "jpg_to_pdf"
            lowerMime.contains("wordprocessingml") || first.endsWith(".docx") -> "word_to_pdf"
            lowerMime.contains("presentationml") || first.endsWith(".pptx") -> "ppt_to_pdf"
            lowerMime.contains("spreadsheetml") || lowerMime.contains("ms-excel") ||
                lowerMime.contains("csv") || first.endsWith(".xlsx") ||
                first.endsWith(".xls") || first.endsWith(".csv") -> "csv_excel_to_pdf"
            lowerMime == "text/plain" || first.endsWith(".txt") -> "text_to_pdf"
            else -> null
        }
    }
}
