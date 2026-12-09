package com.example.feature.tools.pricetracker

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.BuildConfig
import com.example.data.local.PricePointEntity
import com.example.data.local.TrackedProductEntity
import com.example.data.local.UserSettings
import com.squareup.moshi.Moshi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

enum class ShoppingPlatform(val displayName: String, val searchDomainHint: String) {
    AMAZON("Amazon India", "amazon.in"),
    FLIPKART("Flipkart", "flipkart.com"),
    MYNTRA("Myntra", "myntra.com"),
    CROMA("Croma", "croma.com"),
    RELIANCE_DIGITAL("Reliance Digital", "reliancedigital.in"),
    TATA_CLIQ("Tata CLiQ", "tatacliq.com"),
    MEESHO("Meesho", "meesho.com"),
    AJIO("Ajio", "ajio.com"),
    OTHER("Web Store", "");

    companion object {
        fun fromStored(raw: String): ShoppingPlatform =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER
    }
}

enum class PriceHistoryRange(val label: String, val durationMs: Long?) {
    DAILY("1D", 24L * 60L * 60L * 1000L),
    WEEKLY("7D", 7L * 24L * 60L * 60L * 1000L),
    MONTHLY("30D", 30L * 24L * 60L * 60L * 1000L),
    ALL_TIME("All", null)
}

data class ExtractedProductMetadata(
    val resolvedUrl: String,
    val platform: ShoppingPlatform,
    val title: String,
    val price: Double?,
    val currencySymbol: String = "₹",
    val imageUrl: String? = null,
    val inStock: Boolean = true,
    val sourceMethod: String = "HTML",
    val detailsText: String = "",
    val originalPrice: Double? = null,
    val offers: List<ProductOffer> = emptyList()
)

data class ProductSearchResult(
    val title: String,
    val url: String,
    val platform: ShoppingPlatform,
    val price: Double? = null,
    val currencySymbol: String = "₹",
    val imageUrl: String? = null,
    val subtitle: String = ""
)

data class PriceAlertDecision(
    val shouldNotify: Boolean,
    val reason: String,
    val dropPct: Int,
    val reachedTarget: Boolean
)

interface PriceProvider {
    val platform: ShoppingPlatform
    suspend fun fetchPrice(resolvedUrl: String, forceWebView: Boolean = false): Result<ExtractedProductMetadata>
}

object PriceParsingAndAlertRules {

    private val URL_REGEX = Regex("""https?://[^\s<>"'\])]+""", RegexOption.IGNORE_CASE)

    private val KNOWN_EXTRA_COMMERCE_HOSTS = listOf(
        "nykaa.", "snapdeal.", "vijaysales.", "boat-lifestyle.", "firstcry.",
        "jiomart.", "bigbasket.", "purplle.", "lenskart.", "zeptonow.",
        "blinkit.", "swiggy.", "pepperfry.", "fabindia.", "urbanladder.",
        "apple.com", "samsung.com", "oneplus.", "mi.com", "realme.com"
    )

    fun extractFirstUrl(sharedTextOrUrl: String): String? {
        val m = URL_REGEX.find(sharedTextOrUrl.trim()) ?: return null
        return m.value.trimEnd('.', ',', ';', ')')
    }

    fun detectPlatform(url: String, allowGenericHttp: Boolean = false): ShoppingPlatform? {
        val trimmed = url.trim()
        val parsedUri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase(Locale.US).orEmpty()
        val host = parsedUri?.host.orEmpty().lowercase(Locale.US)
        if (host.isBlank()) return null
        return when {
            host.contains("amazon.") || host.contains("amzn.") || host == "a.co" || host.endsWith(".a.co") -> ShoppingPlatform.AMAZON
            host.contains("flipkart.") || host.contains("fkrt.") -> ShoppingPlatform.FLIPKART
            host.contains("myntra.") || host.contains("myntr.") -> ShoppingPlatform.MYNTRA
            host.contains("croma.") -> ShoppingPlatform.CROMA
            host.contains("reliancedigital.") -> ShoppingPlatform.RELIANCE_DIGITAL
            host.contains("tatacliq.") -> ShoppingPlatform.TATA_CLIQ
            host.contains("meesho.") || host.contains("msho.") -> ShoppingPlatform.MEESHO
            host.contains("ajio.") -> ShoppingPlatform.AJIO
            KNOWN_EXTRA_COMMERCE_HOSTS.any { host.contains(it) } -> ShoppingPlatform.OTHER
            allowGenericHttp && (scheme == "http" || scheme == "https") -> ShoppingPlatform.OTHER
            else -> null
        }
    }

    fun isShoppingUrl(text: String): Boolean {
        val u = extractFirstUrl(text) ?: return false
        if (detectPlatform(u, allowGenericHttp = false) != null) return true
        val lower = u.lowercase(Locale.US)
        val isVideoSite = lower.contains("youtube.com") || lower.contains("youtu.be") ||
            lower.contains("instagram.com") || lower.contains("facebook.com") ||
            lower.contains("x.com") || lower.contains("twitter.com") || lower.contains("reddit.com")
        if (isVideoSite) return false
        return lower.contains("/dp/") || lower.contains("/gp/product/") ||
            lower.contains("/product/") || lower.contains("/p/") ||
            lower.contains("pid=")
    }

    fun parseNumericPrice(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(",", "")
            .replace(Regex("[^0-9.]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .firstOrNull { it.isNotBlank() && it.any(Char::isDigit) } ?: return null
        val d = cleaned.toDoubleOrNull() ?: return null
        return if (d > 0.0 && d < 50_000_000.0) d else null
    }

    fun parseFromHtmlDocument(
        html: String,
        resolvedUrl: String,
        platform: ShoppingPlatform,
        sourceMethod: String = "HTML_META"
    ): ExtractedProductMetadata? {
        val ldRegex = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var title: String? = null
        var imageUrl: String? = null
        var price: Double? = null
        var currency = "₹"
        var inStock = true
        var brand: String? = null
        var description: String? = null

        ldRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawJson.isEmpty()) return@forEach
            val objects = flattenJsonLdObjects(rawJson)
            objects.forEach { obj ->
                if (title.isNullOrBlank()) {
                    obj.stringOrNull("name")?.takeIf { it.isNotBlank() }?.let { title = decodeHtmlEntities(it) }
                }
                if (description.isNullOrBlank()) {
                    obj.stringOrNull("description")?.takeIf { it.isNotBlank() }?.let {
                        description = decodeHtmlEntities(it).replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                    }
                }
                if (brand.isNullOrBlank()) {
                    brand = when (val b = obj["brand"]) {
                        is String -> b
                        is Map<*, *> -> b.stringOrNull("name")
                        else -> null
                    }?.let { decodeHtmlEntities(it) }
                }
                if (imageUrl.isNullOrBlank()) {
                    imageUrl = extractImageFromJsonLd(obj)
                }
                val offersRaw = obj["offers"]
                val offersList: List<Map<*, *>> = when (offersRaw) {
                    is Map<*, *> -> listOf(offersRaw)
                    is List<*> -> offersRaw.mapNotNull { it as? Map<*, *> }
                    else -> emptyList()
                }
                offersList.forEach { offer ->
                    val p = parseNumericPrice(offer.stringOrNull("price"))
                        ?: parseNumericPrice(offer.stringOrNull("lowPrice"))
                    if (price == null && p != null) {
                        price = p
                        val curr = offer.stringOrNull("priceCurrency").orEmpty()
                        currency = currencySymbolForCode(curr)
                        val avail = offer.stringOrNull("availability").orEmpty().lowercase(Locale.US)
                        if (avail.contains("outofstock") || avail.contains("soldout")) inStock = false
                    }
                }
            }
        }

        // OpenGraph & Meta tags fallback
        if (title.isNullOrBlank()) {
            title = extractMetaContent(html, "og:title")
                ?: extractMetaContent(html, "twitter:title")
                ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it) }
        }
        if (description.isNullOrBlank()) {
            description = extractMetaContent(html, "og:description")
                ?: extractMetaContent(html, "description")
        }
        if (imageUrl.isNullOrBlank()) {
            imageUrl = extractMetaContent(html, "og:image") ?: extractMetaContent(html, "twitter:image")
        }
        if (price == null) {
            val metaPrice = extractMetaContent(html, "product:price:amount")
                ?: extractMetaContent(html, "og:price:amount")
                ?: extractMetaItemprop(html, "price")
            price = parseNumericPrice(metaPrice)
        }
        if (price == null) {
            // Store-specific JSON / embedded HTML price patterns
            val storeRegexes = listOf(
                Regex(""""priceAmount"\s*:\s*([0-9]+(?:\.[0-9]+)?)"""),
                Regex(""""sellingPrice"\s*:\s*\{\s*"[^"]*"\s*:\s*"?([0-9,]+(?:\.[0-9]+)?)"?"""),
                Regex(""""sellingPrice"\s*:\s*([0-9,]+(?:\.[0-9]+)?)"""),
                Regex(""""finalPrice"\s*:\s*\{\s*"value"\s*:\s*([0-9,]+(?:\.[0-9]+)?)"""),
                Regex(""""discounted"\s*:\s*([0-9]+(?:\.[0-9]+)?)"""),
                Regex(""""offerPrice"\s*:\s*"?([0-9,]+(?:\.[0-9]+)?)"?"""),
                Regex(""""priceValue"\s*:\s*"?([0-9,]+(?:\.[0-9]+)?)"?"""),
                Regex("""class=["'][^"']*a-price-whole[^"']*["'][^>]*>([0-9,]+)""")
            )
            for (rx in storeRegexes) {
                val cand = parseNumericPrice(rx.find(html)?.groupValues?.getOrNull(1))
                if (cand != null) {
                    price = cand
                    break
                }
            }
        }
        val metaCurrency = extractMetaContent(html, "product:price:currency")
            ?: extractMetaContent(html, "og:price:currency")
        if (!metaCurrency.isNullOrBlank()) {
            currency = currencySymbolForCode(metaCurrency)
        }

        if (price == null && title.isNullOrBlank()) return null

        val cleanedTitle = cleanStoreTitleSuffix(title?.trim().orEmpty())
            .take(150)
            .ifBlank { "${platform.displayName} Product" }

        val detailsParts = buildList {
            if (!brand.isNullOrBlank()) add("Brand: $brand")
            add(if (inStock) "In stock" else "Currently out of stock")
            if (!description.isNullOrBlank() && !description.equals(cleanedTitle, ignoreCase = true)) {
                add(description.take(200))
            }
        }
        val originalPrice = PriceDiscountEngine.extractOriginalPriceFromHtml(html, price)
        val offers = PriceDiscountEngine.extractOffersFromHtml(html, platform, price)

        return ExtractedProductMetadata(
            resolvedUrl = resolvedUrl,
            platform = platform,
            title = cleanedTitle,
            price = price,
            currencySymbol = currency,
            imageUrl = normalizeUrl(imageUrl, resolvedUrl),
            inStock = inStock,
            sourceMethod = sourceMethod,
            detailsText = detailsParts.joinToString(" · "),
            originalPrice = originalPrice,
            offers = offers
        )
    }

    fun parseSearchResultsFromHtml(
        html: String,
        platform: ShoppingPlatform,
        baseUrl: String
    ): List<ProductSearchResult> {
        val results = mutableListOf<ProductSearchResult>()
        val seenUrls = mutableSetOf<String>()

        when (platform) {
            ShoppingPlatform.AMAZON -> {
                val asinRegex = Regex("""data-asin=["']([A-Z0-9]{10})["']""", RegexOption.IGNORE_CASE)
                val blocks = html.split("data-component-type=\"s-search-result\"").drop(1)
                blocks.take(10).forEach { block ->
                    val asin = asinRegex.find(block)?.groupValues?.getOrNull(1)
                    val title = Regex("""<h2[^>]*>.*?<span[^>]*>([^<]{4,160})</span>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(block)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it) }
                    val priceStr = Regex("""class=["'][^"']*a-price-whole[^"']*["'][^>]*>([0-9,]+)""")
                        .find(block)?.groupValues?.getOrNull(1)
                    val img = Regex("""<img[^>]*class=["'][^"']*s-image[^"']*["'][^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(block)?.groupValues?.getOrNull(1)
                    val href = Regex("""href=["']([^"']*/dp/[A-Z0-9]{10}[^"']*)["']""", RegexOption.IGNORE_CASE)
                        .find(block)?.groupValues?.getOrNull(1)
                    val url = when {
                        !asin.isNullOrBlank() -> "https://www.amazon.in/dp/$asin"
                        !href.isNullOrBlank() -> normalizeUrl(href, baseUrl)
                        else -> null
                    }
                    if (!title.isNullOrBlank() && !url.isNullOrBlank() && seenUrls.add(url)) {
                        results += ProductSearchResult(
                            title = title,
                            url = url,
                            platform = ShoppingPlatform.AMAZON,
                            price = parseNumericPrice(priceStr),
                            currencySymbol = "₹",
                            imageUrl = normalizeUrl(img, baseUrl),
                            subtitle = "Amazon India"
                        )
                    }
                }
            }
            ShoppingPlatform.FLIPKART -> {
                val anchorRegex = Regex(
                    """href=["'](/[^"']+/p/itm[^"']*)["'][^>]*>(.*?)</a>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                )
                anchorRegex.findAll(html).take(20).forEach { m ->
                    val href = m.groupValues[1]
                    val inner = m.groupValues[2]
                    val fullUrl = "https://www.flipkart.com$href"
                    val titleAttr = Regex("""title=["']([^"']{4,160})["']""", RegexOption.IGNORE_CASE)
                        .find(m.value)?.groupValues?.getOrNull(1)
                        ?: Regex(""">([^<]{8,140})<""").find(inner)?.groupValues?.getOrNull(1)
                    val priceMatch = Regex("""₹\s*([0-9,]+)""").find(inner)?.groupValues?.getOrNull(1)
                    val img = Regex("""src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
                        .find(inner)?.groupValues?.getOrNull(1)
                    val cleanTitle = titleAttr?.let { decodeHtmlEntities(it).trim() }.orEmpty()
                    if (cleanTitle.length >= 6 && seenUrls.add(fullUrl)) {
                        results += ProductSearchResult(
                            title = cleanTitle,
                            url = fullUrl,
                            platform = ShoppingPlatform.FLIPKART,
                            price = parseNumericPrice(priceMatch),
                            currencySymbol = "₹",
                            imageUrl = img,
                            subtitle = "Flipkart"
                        )
                    }
                }
            }
            else -> {
                // Generic JSON-LD ItemList or anchor/product parser (works on Croma, Reliance Digital, Tata CLiQ, Myntra, etc.)
                val ldRegex = Regex(
                    """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
                    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                )
                ldRegex.findAll(html).forEach { match ->
                    val objs = flattenJsonLdObjects(match.groupValues.getOrNull(1).orEmpty())
                    objs.forEach { obj ->
                        val items = obj["itemListElement"] as? List<*> ?: return@forEach
                        items.forEach { raw ->
                            val map = raw as? Map<*, *> ?: return@forEach
                            val itemObj = (map["item"] as? Map<*, *>) ?: map
                            val name = itemObj.stringOrNull("name")?.let { decodeHtmlEntities(it) } ?: return@forEach
                            val itemUrl = normalizeUrl(itemObj.stringOrNull("url") ?: map.stringOrNull("url"), baseUrl)
                                ?: return@forEach
                            val offers = itemObj["offers"] as? Map<*, *>
                            val price = parseNumericPrice(offers?.stringOrNull("price") ?: itemObj.stringOrNull("price"))
                            val img = extractImageFromJsonLd(itemObj)
                            if (seenUrls.add(itemUrl)) {
                                results += ProductSearchResult(
                                    title = name,
                                    url = itemUrl,
                                    platform = detectPlatform(itemUrl, allowGenericHttp = true) ?: platform,
                                    price = price,
                                    currencySymbol = "₹",
                                    imageUrl = normalizeUrl(img, baseUrl),
                                    subtitle = platform.displayName
                                )
                            }
                        }
                    }
                }
            }
        }
        return results.take(12)
    }

    fun evaluateAlert(
        product: TrackedProductEntity,
        newPrice: Double,
        alertsEnabled: Boolean = true,
        notifyOnTargetReached: Boolean = true,
        notifyOnSignificantDrop: Boolean = true,
        globalSignificantPct: Int = 10
    ): PriceAlertDecision {
        val oldPrice = product.currentPrice ?: return PriceAlertDecision(false, "", 0, false)
        if (!alertsEnabled || !product.alertEnabled || product.isPaused) {
            return PriceAlertDecision(false, "", 0, false)
        }
        if (newPrice >= oldPrice) {
            return PriceAlertDecision(false, "", 0, false)
        }
        if (product.lastNotifiedPrice != null && product.lastNotifiedPrice == newPrice) {
            return PriceAlertDecision(false, "", 0, false)
        }
        val dropPct = computeDropPercent(oldPrice, newPrice)
        val target = product.targetPrice
        val reachedTarget = target != null && newPrice <= target
        val sigThreshold = product.significantDropPct.coerceIn(3, 50).takeIf { it > 0 } ?: globalSignificantPct.coerceIn(3, 50)
        val isSignificantDrop = dropPct >= sigThreshold

        return when {
            reachedTarget && notifyOnTargetReached -> {
                PriceAlertDecision(
                    shouldNotify = true,
                    reason = "Target price reached",
                    dropPct = dropPct,
                    reachedTarget = true
                )
            }
            product.alertMode == "TARGET_ONLY" -> {
                if (reachedTarget) {
                    PriceAlertDecision(true, "Target price reached", dropPct, true)
                } else {
                    PriceAlertDecision(false, "", dropPct, false)
                }
            }
            product.alertMode == "SIGNIFICANT_CHANGE" -> {
                if (isSignificantDrop) {
                    PriceAlertDecision(true, "Significant drop (-$dropPct%)", dropPct, reachedTarget)
                } else {
                    PriceAlertDecision(false, "", dropPct, reachedTarget)
                }
            }
            isSignificantDrop && notifyOnSignificantDrop -> {
                PriceAlertDecision(true, "Significant drop (-$dropPct%)", dropPct, reachedTarget)
            }
            else -> {
                PriceAlertDecision(true, "Price dropped (-$dropPct%)", dropPct, reachedTarget)
            }
        }
    }

    /**
     * Legacy compatibility helper preserving existing unit tests & callers.
     */
    fun shouldNotifyDrop(product: TrackedProductEntity, newPrice: Double): Boolean =
        evaluateAlert(product, newPrice).shouldNotify

    fun filterHistoryByRange(
        points: List<PricePointEntity>,
        range: PriceHistoryRange,
        nowMs: Long = System.currentTimeMillis()
    ): List<PricePointEntity> {
        val window = range.durationMs ?: return points
        val cutoff = nowMs - window
        val filtered = points.filter { it.timestampMs >= cutoff }
        return if (filtered.isNotEmpty()) filtered else points.takeLast(1)
    }

    fun computeDropPercent(oldPrice: Double, newPrice: Double): Int {
        if (oldPrice <= 0.0 || newPrice >= oldPrice) return 0
        return (((oldPrice - newPrice) / oldPrice) * 100.0).roundToInt().coerceIn(1, 99)
    }

    fun computeBackoffDelayMs(consecutiveFailures: Int): Long {
        val exp = 1L shl consecutiveFailures.coerceIn(0, 5)
        return min(6L * 60L * 60L * 1000L, 15L * 60L * 1000L * exp)
    }

    private val moshiAnyAdapter = Moshi.Builder().build().adapter(Any::class.java).lenient()

    private fun Map<*, *>.stringOrNull(key: String): String? {
        val v = this[key] ?: return null
        return v.toString().takeUnless { it == "null" || it.isBlank() }
    }

    private fun flattenJsonLdObjects(rawJson: String): List<Map<*, *>> {
        val out = mutableListOf<Map<*, *>>()
        fun addObj(obj: Map<*, *>) {
            out += obj
            val graph = obj["@graph"] as? List<*> ?: return
            graph.forEach { el -> (el as? Map<*, *>)?.let { out += it } }
        }
        runCatching {
            val parsed = moshiAnyAdapter.fromJson(rawJson.trim())
            when (parsed) {
                is List<*> -> parsed.forEach { el -> (el as? Map<*, *>)?.let { addObj(it) } }
                is Map<*, *> -> addObj(parsed)
                else -> Unit
            }
        }
        return out
    }

    private fun extractImageFromJsonLd(obj: Map<*, *>): String? {
        return when (val img = obj["image"]) {
            is String -> img
            is List<*> -> img.firstNotNullOfOrNull { el ->
                when (el) {
                    is String -> el
                    is Map<*, *> -> el.stringOrNull("url")
                    else -> null
                }
            }
            is Map<*, *> -> img.stringOrNull("url")
            else -> null
        }
    }

    private fun normalizeUrl(raw: String?, baseUrl: String): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank()) return null
        return when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> runCatching {
                val u = URI(baseUrl)
                "${u.scheme}://${u.host}$trimmed"
            }.getOrNull()
            else -> null
        }
    }

    private fun cleanStoreTitleSuffix(title: String): String {
        return title
            .replace(Regex("""\s*[:|-]\s*Amazon\.in.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[:|-]\s*Flipkart\.com.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[:|-]\s*Buy\s+Online\s+at\s+Best\s+Price.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[:|-]\s*Croma.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[:|-]\s*Reliance Digital.*$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s*[:|-]\s*Tata CLiQ.*$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun extractMetaContent(html: String, propOrName: String): String? {
        val r1 = Regex(
            """<meta[^>]+(?:property|name)=["']$propOrName["'][^>]*content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        )
        val r2 = Regex(
            """<meta[^>]+content=["']([^"']+)["'][^>]*(?:property|name)=["']$propOrName["']""",
            RegexOption.IGNORE_CASE
        )
        return (r1.find(html) ?: r2.find(html))?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it) }
    }

    private fun extractMetaItemprop(html: String, prop: String): String? {
        val r = Regex("""itemprop=["']$prop["'][^>]*content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return r.find(html)?.groupValues?.getOrNull(1)
    }

    private fun decodeHtmlEntities(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#8377;", "₹")
        .trim()

    private fun currencySymbolForCode(code: String): String = when (code.uppercase(Locale.US)) {
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> "₹"
    }
}

@Singleton
class HiddenWebViewPriceExtractor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /**
     * Offscreen read-only WebView extractor reading standard JSON-LD `offers` and OpenGraph/product meta tags.
     */
    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extractMetadata(url: String, platform: ShoppingPlatform): ExtractedProductMetadata? {
        return withTimeoutOrNull(14_000L) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val webView = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = false
                        settings.blockNetworkImage = true
                    }
                    var completed = false
                    fun finish(meta: ExtractedProductMetadata?) {
                        if (completed) return
                        completed = true
                        runCatching {
                            webView.stopLoading()
                            webView.destroy()
                        }
                        if (cont.isActive) cont.resume(meta)
                    }

                    val handler = Handler(Looper.getMainLooper())
                    val jsScript = """
                        (function() {
                          try {
                            var out = { title: document.title || "", image: "", price: "", mrp: "", currency: "INR", inStock: true, details: "", offerHtml: "" };
                            var ogTitle = document.querySelector('meta[property="og:title"]');
                            if (ogTitle && ogTitle.content) out.title = ogTitle.content;
                            var ogDesc = document.querySelector('meta[property="og:description"], meta[name="description"]');
                            if (ogDesc && ogDesc.content) out.details = ogDesc.content.slice(0, 180);
                            var ogImg = document.querySelector('meta[property="og:image"]');
                            if (ogImg && ogImg.content) out.image = ogImg.content;
                            var mPrice = document.querySelector('meta[property="product:price:amount"], meta[property="og:price:amount"], meta[itemprop="price"]');
                            if (mPrice && mPrice.content) out.price = mPrice.content;
                            var lds = document.querySelectorAll('script[type="application/ld+json"]');
                            for (var i = 0; i < lds.length; i++) {
                              try {
                                var parsed = JSON.parse(lds[i].textContent || "{}");
                                var arr = Array.isArray(parsed) ? parsed : (parsed["@graph"] || [parsed]);
                                for (var j = 0; j < arr.length; j++) {
                                  var item = arr[j];
                                  if (!out.title && item.name) out.title = item.name;
                                  if (!out.details && item.description) out.details = String(item.description).slice(0, 180);
                                  if (!out.image && item.image) out.image = Array.isArray(item.image) ? item.image[0] : (item.image.url || item.image);
                                  var off = item.offers;
                                  if (Array.isArray(off)) off = off[0];
                                  if (off && (off.price || off.lowPrice)) {
                                    out.price = String(off.price || off.lowPrice);
                                    if (off.highPrice) out.mrp = String(off.highPrice);
                                    if (off.priceCurrency) out.currency = off.priceCurrency;
                                    if (off.availability && off.availability.toLowerCase().indexOf('outofstock') >= 0) out.inStock = false;
                                  }
                                }
                              } catch (e) {}
                            }
                            if (!out.price) {
                              var apw = document.querySelector('.a-price-whole');
                              if (apw && apw.textContent) out.price = apw.textContent;
                            }
                            if (!out.mrp) {
                              var mrpEl = document.querySelector('.a-text-price .a-offscreen, .basisPrice .a-offscreen, .yRaY8j, .pdp-mrp, .old-price');
                              if (mrpEl && mrpEl.textContent) out.mrp = mrpEl.textContent;
                            }
                            var offerNodes = document.querySelectorAll('#promoPriceBlockMessage_feature_div, #itembox-InstantBankDiscount, .couponLabelText, [class*="offer"], [class*="Offer"], [class*="coupon"], [class*="Coupon"]');
                            var snippets = [];
                            for (var k = 0; k < Math.min(offerNodes.length, 10); k++) {
                              var txt = (offerNodes[k].innerText || "").trim();
                              if (txt && txt.length >= 12 && txt.length <= 240) snippets.push(txt);
                            }
                            out.offerHtml = snippets.join("\n");
                            return JSON.stringify(out);
                          } catch (e) { return "{}"; }
                        })();
                    """.trimIndent()

                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                            handler.postDelayed({
                                if (completed) return@postDelayed
                                webView.evaluateJavascript(jsScript) { jsonStr ->
                                    val meta = runCatching {
                                        val unquoted = JSONObject("{\"v\":$jsonStr}").optString("v", "{}")
                                        val obj = JSONObject(unquoted)
                                        val p = PriceParsingAndAlertRules.parseNumericPrice(obj.optString("price"))
                                        val mrpRaw = PriceParsingAndAlertRules.parseNumericPrice(obj.optString("mrp"))
                                        val mrp = if (mrpRaw != null && (p == null || mrpRaw > p * 1.005)) mrpRaw else null
                                        val title = obj.optString("title").trim()
                                        val offerSnippet = obj.optString("offerHtml")
                                        val combinedOffers = if (offerSnippet.isNotBlank() || mrp != null) {
                                            val syntheticHtml = buildString {
                                                if (mrp != null) append("M.R.P. ₹${mrp.toInt()}\n")
                                                append(offerSnippet)
                                            }
                                            PriceDiscountEngine.extractOffersFromHtml(syntheticHtml, platform, p)
                                        } else emptyList()
                                        if (p == null && title.isBlank()) null
                                        else ExtractedProductMetadata(
                                            resolvedUrl = loadedUrl ?: url,
                                            platform = platform,
                                            title = title.ifBlank { "${platform.displayName} Product" }.take(150),
                                            price = p,
                                            currencySymbol = if (obj.optString("currency") == "USD") "$" else "₹",
                                            imageUrl = obj.optString("image").takeIf { it.startsWith("http") },
                                            inStock = obj.optBoolean("inStock", true),
                                            sourceMethod = "WEBVIEW_JSONLD",
                                            detailsText = obj.optString("details").trim(),
                                            originalPrice = mrp,
                                            offers = combinedOffers
                                        )
                                    }.getOrNull()
                                    finish(meta)
                                }
                            }, 1_000L)
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) finish(null)
                        }
                    }

                    cont.invokeOnCancellation {
                        handler.post {
                            runCatching {
                                webView.stopLoading()
                                webView.destroy()
                            }
                        }
                    }
                    webView.loadUrl(url)
                }
            }
        }
    }
}

open class BasePlatformPriceProvider(
    override val platform: ShoppingPlatform,
    private val okHttpClient: OkHttpClient,
    private val webViewExtractor: HiddenWebViewPriceExtractor
) : PriceProvider {

    protected open suspend fun tryAffiliateApi(resolvedUrl: String): ExtractedProductMetadata? = null

    override suspend fun fetchPrice(resolvedUrl: String, forceWebView: Boolean): Result<ExtractedProductMetadata> {
        val apiHit = runCatching { tryAffiliateApi(resolvedUrl) }.getOrNull()
        if (apiHit != null && apiHit.price != null) {
            return Result.success(apiHit)
        }

        if (!forceWebView) {
            val htmlMeta = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(resolvedUrl)
                        .header("User-Agent", MOBILE_BROWSER_UA)
                        .header("Accept-Language", "en-IN,en;q=0.9")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val finalUrl = resp.request.url.toString()
                        val body = resp.body?.string()?.take(500_000).orEmpty()
                        PriceParsingAndAlertRules.parseFromHtmlDocument(body, finalUrl, platform)
                    }
                }.getOrNull()
            }
            if (htmlMeta?.price != null) {
                return Result.success(htmlMeta)
            }
        }

        val webMeta = runCatching { webViewExtractor.extractMetadata(resolvedUrl, platform) }.getOrNull()
        return if (webMeta?.price != null) {
            Result.success(webMeta)
        } else if (webMeta != null && !webMeta.title.isBlank()) {
            Result.success(webMeta)
        } else {
            Result.failure(IllegalStateException("Price unavailable from ${platform.displayName}"))
        }
    }

    companion object {
        const val MOBILE_BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    }
}

class AmazonPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.AMAZON, okHttpClient, webViewExtractor) {
    override suspend fun tryAffiliateApi(resolvedUrl: String): ExtractedProductMetadata? {
        if (BuildConfig.AMAZON_PAAPI_ACCESS_KEY.isBlank() ||
            BuildConfig.AMAZON_PAAPI_SECRET_KEY.isBlank() ||
            BuildConfig.AMAZON_PARTNER_TAG.isBlank()
        ) return null
        return null
    }
}

class FlipkartPriceProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.FLIPKART, okHttpClient, webViewExtractor) {
    override suspend fun tryAffiliateApi(resolvedUrl: String): ExtractedProductMetadata? {
        val affId = BuildConfig.FLIPKART_AFFILIATE_ID
        val affToken = BuildConfig.FLIPKART_AFFILIATE_TOKEN
        if (affId.isBlank() || affToken.isBlank()) return null
        val pid = Regex("""[?&]pid=([A-Z0-9]+)""", RegexOption.IGNORE_CASE).find(resolvedUrl)?.groupValues?.getOrNull(1)
            ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://affiliate-api.flipkart.net/affiliate/1.0/product.json?id=$pid")
                    .header("Fk-Affiliate-Id", affId)
                    .header("Fk-Affiliate-Token", affToken)
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val info = json.optJSONObject("productBaseInfoV1") ?: return@use null
                    val title = info.optString("title")
                    val desc = info.optString("productDescription")
                    val priceObj = info.optJSONObject("flipkartSpecialPrice") ?: info.optJSONObject("flipkartSellingPrice")
                    val amount = priceObj?.optDouble("amount")?.takeIf { it > 0 }
                    val image = info.optJSONObject("imageUrls")?.optString("400x400")
                    ExtractedProductMetadata(
                        resolvedUrl = resolvedUrl,
                        platform = ShoppingPlatform.FLIPKART,
                        title = title.ifBlank { "Flipkart Product" },
                        price = amount,
                        currencySymbol = "₹",
                        imageUrl = image,
                        inStock = info.optBoolean("inStock", true),
                        sourceMethod = "FLIPKART_AFFILIATE_API",
                        detailsText = desc.take(180)
                    )
                }
            }.getOrNull()
        }
    }
}

class MyntraPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.MYNTRA, okHttpClient, webViewExtractor)

class CromaPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.CROMA, okHttpClient, webViewExtractor)

class RelianceDigitalPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.RELIANCE_DIGITAL, okHttpClient, webViewExtractor)

class TataCliqPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.TATA_CLIQ, okHttpClient, webViewExtractor)

class MeeshoPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.MEESHO, okHttpClient, webViewExtractor)

class AjioPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.AJIO, okHttpClient, webViewExtractor)

class GenericWebPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.OTHER, okHttpClient, webViewExtractor)

@Singleton
class PriceFetcherRouter @Inject constructor(
    private val okHttpClient: OkHttpClient,
    amazon: AmazonPriceProvider,
    flipkart: FlipkartPriceProvider,
    myntra: MyntraPriceProvider,
    croma: CromaPriceProvider,
    relianceDigital: RelianceDigitalPriceProvider,
    tataCliq: TataCliqPriceProvider,
    meesho: MeeshoPriceProvider,
    ajio: AjioPriceProvider,
    genericWeb: GenericWebPriceProvider
) {
    private val providers: Map<ShoppingPlatform, PriceProvider> = mapOf(
        ShoppingPlatform.AMAZON to amazon,
        ShoppingPlatform.FLIPKART to flipkart,
        ShoppingPlatform.MYNTRA to myntra,
        ShoppingPlatform.CROMA to croma,
        ShoppingPlatform.RELIANCE_DIGITAL to relianceDigital,
        ShoppingPlatform.TATA_CLIQ to tataCliq,
        ShoppingPlatform.MEESHO to meesho,
        ShoppingPlatform.AJIO to ajio,
        ShoppingPlatform.OTHER to genericWeb
    )

    suspend fun resolveAndFetch(rawInputUrl: String): Result<ExtractedProductMetadata> {
        val extractedUrl = PriceParsingAndAlertRules.extractFirstUrl(rawInputUrl) ?: rawInputUrl.trim()
        val finalUrl = resolveShortLink(extractedUrl)
        val platform = PriceParsingAndAlertRules.detectPlatform(finalUrl, allowGenericHttp = true)
            ?: PriceParsingAndAlertRules.detectPlatform(extractedUrl, allowGenericHttp = true)
            ?: return Result.failure(IllegalArgumentException("Enter a valid http/https product URL from Amazon, Flipkart, Myntra, Croma, Reliance Digital, Tata CLiQ, or any compatible store."))
        val provider = providers[platform] ?: return Result.failure(IllegalStateException("Provider missing"))
        return provider.fetchPrice(finalUrl)
    }

    suspend fun resolveShortLink(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BasePlatformPriceProvider.MOBILE_BROWSER_UA)
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(url)
    }

    /**
     * Real live product search across selected Indian e-commerce store search pages.
     * Never returns fake/placeholder entries; returns failure if network/search endpoints reject requests.
     */
    suspend fun searchProducts(query: String, platform: ShoppingPlatform): Result<List<ProductSearchResult>> =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (q.length < 2) {
                return@withContext Result.failure(IllegalArgumentException("Enter at least 2 characters to search."))
            }
            val encoded = URLEncoder.encode(q, "UTF-8")
            val searchUrl = when (platform) {
                ShoppingPlatform.AMAZON -> "https://www.amazon.in/s?k=$encoded"
                ShoppingPlatform.FLIPKART -> "https://www.flipkart.com/search?q=$encoded"
                ShoppingPlatform.MYNTRA -> "https://www.myntra.com/${q.lowercase(Locale.US).replace(Regex("\\s+"), "-")}"
                ShoppingPlatform.CROMA -> "https://www.croma.com/searchB?q=$encoded%3Arelevance"
                ShoppingPlatform.RELIANCE_DIGITAL -> "https://www.reliancedigital.in/search?q=$encoded:relevance"
                ShoppingPlatform.TATA_CLIQ -> "https://www.tatacliq.com/search/?searchCategory=all&text=$encoded"
                ShoppingPlatform.MEESHO -> "https://www.meesho.com/search?q=$encoded"
                ShoppingPlatform.AJIO -> "https://www.ajio.com/search/?text=$encoded"
                ShoppingPlatform.OTHER -> "https://www.amazon.in/s?k=$encoded"
            }

            runCatching {
                val req = Request.Builder()
                    .url(searchUrl)
                    .header("User-Agent", BasePlatformPriceProvider.MOBILE_BROWSER_UA)
                    .header("Accept-Language", "en-IN,en;q=0.9")
                    .build()
                okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("${platform.displayName} search returned HTTP ${resp.code}. Use Search in Browser or paste product link directly.")
                    }
                    val html = resp.body?.string()?.take(500_000).orEmpty()
                    val parsed = PriceParsingAndAlertRules.parseSearchResultsFromHtml(html, platform, searchUrl)
                    if (parsed.isEmpty()) {
                        error("No parseable search cards returned by ${platform.displayName} (store may require interactive JS/browser). Tap Open Store Search below to copy/share the link.")
                    }
                    parsed
                }
            }
        }

    fun buildBrowserSearchUrl(query: String, platform: ShoppingPlatform): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return when (platform) {
            ShoppingPlatform.AMAZON -> "https://www.amazon.in/s?k=$q"
            ShoppingPlatform.FLIPKART -> "https://www.flipkart.com/search?q=$q"
            ShoppingPlatform.MYNTRA -> "https://www.myntra.com/${query.trim().lowercase(Locale.US).replace(Regex("\\s+"), "-")}"
            ShoppingPlatform.CROMA -> "https://www.croma.com/searchB?q=$q"
            ShoppingPlatform.RELIANCE_DIGITAL -> "https://www.reliancedigital.in/search?q=$q"
            ShoppingPlatform.TATA_CLIQ -> "https://www.tatacliq.com/search/?text=$q"
            ShoppingPlatform.MEESHO -> "https://www.meesho.com/search?q=$q"
            ShoppingPlatform.AJIO -> "https://www.ajio.com/search/?text=$q"
            ShoppingPlatform.OTHER -> "https://duckduckgo.com/?q=$q+price+india"
        }
    }
}
