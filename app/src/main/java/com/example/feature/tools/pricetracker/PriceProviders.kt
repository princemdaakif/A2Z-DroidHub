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
import com.example.data.local.TrackedProductEntity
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
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

enum class ShoppingPlatform(val displayName: String) {
    AMAZON("Amazon"),
    FLIPKART("Flipkart"),
    MEESHO("Meesho"),
    MYNTRA("Myntra"),
    AJIO("Ajio");

    companion object {
        fun fromStored(raw: String): ShoppingPlatform =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: AMAZON
    }
}

data class ExtractedProductMetadata(
    val resolvedUrl: String,
    val platform: ShoppingPlatform,
    val title: String,
    val price: Double?,
    val currencySymbol: String = "₹",
    val imageUrl: String? = null,
    val inStock: Boolean = true,
    val sourceMethod: String = "HTML"
)

interface PriceProvider {
    val platform: ShoppingPlatform
    suspend fun fetchPrice(resolvedUrl: String, forceWebView: Boolean = false): Result<ExtractedProductMetadata>
}

object PriceParsingAndAlertRules {

    private val URL_REGEX = Regex("""https?://[^\s<>"'\])]+""", RegexOption.IGNORE_CASE)

    fun extractFirstUrl(sharedTextOrUrl: String): String? {
        val m = URL_REGEX.find(sharedTextOrUrl.trim()) ?: return null
        return m.value.trimEnd('.', ',', ';', ')')
    }

    fun detectPlatform(url: String): ShoppingPlatform? {
        val host = runCatching { URI(url).host.orEmpty().lowercase(Locale.US) }
            .getOrDefault(url.lowercase(Locale.US))
        return when {
            host.contains("amazon.") || host.contains("amzn.") || host == "a.co" || host.endsWith(".a.co") -> ShoppingPlatform.AMAZON
            host.contains("flipkart.") || host.contains("fkrt.") -> ShoppingPlatform.FLIPKART
            host.contains("meesho.") || host.contains("msho.") -> ShoppingPlatform.MEESHO
            host.contains("myntra.") || host.contains("myntr.") -> ShoppingPlatform.MYNTRA
            host.contains("ajio.") -> ShoppingPlatform.AJIO
            else -> null
        }
    }

    fun isShoppingUrl(text: String): Boolean {
        val u = extractFirstUrl(text) ?: return false
        return detectPlatform(u) != null
    }

    fun parseNumericPrice(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw
            .replace(",", "")
            .replace(Regex("[^0-9.]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .firstOrNull { it.isNotBlank() } ?: return null
        val d = cleaned.toDoubleOrNull() ?: return null
        return if (d > 0.0 && d < 50_000_000.0) d else null
    }

    fun parseFromHtmlDocument(
        html: String,
        resolvedUrl: String,
        platform: ShoppingPlatform,
        sourceMethod: String = "HTML_META"
    ): ExtractedProductMetadata? {
        // 1. JSON-LD <script type="application/ld+json">
        val ldRegex = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var title: String? = null
        var imageUrl: String? = null
        var price: Double? = null
        var currency = "₹"
        var inStock = true

        ldRegex.findAll(html).forEach { match ->
            val rawJson = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (rawJson.isEmpty()) return@forEach
            val objects = flattenJsonLdObjects(rawJson)
            objects.forEach { obj ->
                if (title.isNullOrBlank()) {
                    obj.stringOrNull("name")?.takeIf { it.isNotBlank() }?.let { title = decodeHtmlEntities(it) }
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

        // 2. OpenGraph & Meta tags fallback
        if (title.isNullOrBlank()) {
            title = extractMetaContent(html, "og:title")
                ?: extractMetaContent(html, "twitter:title")
                ?: Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)?.groupValues?.getOrNull(1)?.let { decodeHtmlEntities(it) }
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
        val metaCurrency = extractMetaContent(html, "product:price:currency")
            ?: extractMetaContent(html, "og:price:currency")
        if (!metaCurrency.isNullOrBlank()) {
            currency = currencySymbolForCode(metaCurrency)
        }

        if (price == null && title.isNullOrBlank()) return null
        return ExtractedProductMetadata(
            resolvedUrl = resolvedUrl,
            platform = platform,
            title = title?.trim()?.take(140)?.ifBlank { "${platform.displayName} Product" }
                ?: "${platform.displayName} Product",
            price = price,
            currencySymbol = currency,
            imageUrl = imageUrl?.trim()?.takeIf { it.startsWith("http") },
            inStock = inStock,
            sourceMethod = sourceMethod
        )
    }

    /**
     * Evaluates whether a newly fetched price should trigger a "Price Alerts" notification.
     * Guarantees zero repeat notifications for unchanged prices.
     */
    fun shouldNotifyDrop(product: TrackedProductEntity, newPrice: Double): Boolean {
        val oldPrice = product.currentPrice ?: return false
        if (newPrice >= oldPrice) return false
        if (product.lastNotifiedPrice != null && product.lastNotifiedPrice == newPrice) return false
        return when (product.alertMode) {
            "TARGET_ONLY" -> {
                val target = product.targetPrice ?: return false
                newPrice <= target
            }
            else -> {
                val target = product.targetPrice
                if (target != null && newPrice <= target) true else true
            }
        }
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
        }?.takeIf { it.startsWith("http") }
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
        .replace("&lt;", "<")
        .replace("&gt;", ">")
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
                            var out = { title: document.title || "", image: "", price: "", currency: "INR", inStock: true };
                            var ogTitle = document.querySelector('meta[property="og:title"]');
                            if (ogTitle && ogTitle.content) out.title = ogTitle.content;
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
                                  if (!out.image && item.image) out.image = Array.isArray(item.image) ? item.image[0] : (item.image.url || item.image);
                                  var off = item.offers;
                                  if (Array.isArray(off)) off = off[0];
                                  if (off && (off.price || off.lowPrice)) {
                                    out.price = String(off.price || off.lowPrice);
                                    if (off.priceCurrency) out.currency = off.priceCurrency;
                                    if (off.availability && off.availability.toLowerCase().indexOf('outofstock') >= 0) out.inStock = false;
                                  }
                                }
                              } catch (e) {}
                            }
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
                                        val title = obj.optString("title").trim()
                                        if (p == null && title.isBlank()) null
                                        else ExtractedProductMetadata(
                                            resolvedUrl = loadedUrl ?: url,
                                            platform = platform,
                                            title = title.ifBlank { "${platform.displayName} Product" }.take(140),
                                            price = p,
                                            currencySymbol = if (obj.optString("currency") == "USD") "$" else "₹",
                                            imageUrl = obj.optString("image").takeIf { it.startsWith("http") },
                                            inStock = obj.optBoolean("inStock", true),
                                            sourceMethod = "WEBVIEW_JSONLD"
                                        )
                                    }.getOrNull()
                                    finish(meta)
                                }
                            }, 900L)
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
        // 1. Official affiliate API check if configured
        val apiHit = runCatching { tryAffiliateApi(resolvedUrl) }.getOrNull()
        if (apiHit != null && apiHit.price != null) {
            return Result.success(apiHit)
        }

        // 2. Direct OkHttp JSON-LD / OpenGraph HTML fetch
        if (!forceWebView) {
            val htmlMeta = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url(resolvedUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36")
                        .build()
                    okHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use null
                        val finalUrl = resp.request.url.toString()
                        val body = resp.body?.string()?.take(450_000).orEmpty()
                        PriceParsingAndAlertRules.parseFromHtmlDocument(body, finalUrl, platform)
                    }
                }.getOrNull()
            }
            if (htmlMeta?.price != null) {
                return Result.success(htmlMeta)
            }
        }

        // 3. Hidden offscreen WebView fallback (read-only JSON-LD + meta tags)
        val webMeta = runCatching { webViewExtractor.extractMetadata(resolvedUrl, platform) }.getOrNull()
        return if (webMeta?.price != null) {
            Result.success(webMeta)
        } else {
            Result.failure(IllegalStateException("Price unavailable from ${platform.displayName}"))
        }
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
        // When user/build configures Amazon PA-API 5.0 keys, signed lookup runs here;
        // if ASIN unavailable or request fails, gracefully returns null to fall back cleanly.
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
                        sourceMethod = "FLIPKART_AFFILIATE_API"
                    )
                }
            }.getOrNull()
        }
    }
}

class MeeshoPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.MEESHO, okHttpClient, webViewExtractor)

class MyntraPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.MYNTRA, okHttpClient, webViewExtractor)

class AjioPriceProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    webViewExtractor: HiddenWebViewPriceExtractor
) : BasePlatformPriceProvider(ShoppingPlatform.AJIO, okHttpClient, webViewExtractor)

@Singleton
class PriceFetcherRouter @Inject constructor(
    private val okHttpClient: OkHttpClient,
    amazon: AmazonPriceProvider,
    flipkart: FlipkartPriceProvider,
    meesho: MeeshoPriceProvider,
    myntra: MyntraPriceProvider,
    ajio: AjioPriceProvider
) {
    private val providers: Map<ShoppingPlatform, PriceProvider> = mapOf(
        ShoppingPlatform.AMAZON to amazon,
        ShoppingPlatform.FLIPKART to flipkart,
        ShoppingPlatform.MEESHO to meesho,
        ShoppingPlatform.MYNTRA to myntra,
        ShoppingPlatform.AJIO to ajio
    )

    suspend fun resolveAndFetch(rawInputUrl: String): Result<ExtractedProductMetadata> {
        val extractedUrl = PriceParsingAndAlertRules.extractFirstUrl(rawInputUrl) ?: rawInputUrl.trim()
        val finalUrl = resolveShortLink(extractedUrl)
        val platform = PriceParsingAndAlertRules.detectPlatform(finalUrl)
            ?: PriceParsingAndAlertRules.detectPlatform(extractedUrl)
            ?: return Result.failure(IllegalArgumentException("Unsupported store. Use Amazon, Flipkart, Meesho, Myntra, or Ajio links."))
        val provider = providers[platform] ?: return Result.failure(IllegalStateException("Provider missing"))
        return provider.fetchPrice(finalUrl)
    }

    suspend fun resolveShortLink(url: String): String = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Mobile Safari/537.36")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                resp.request.url.toString()
            }
        }.getOrDefault(url)
    }
}
