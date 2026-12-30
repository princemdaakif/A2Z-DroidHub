package com.example.feature.tools.pricetracker

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.core.network.InMemoryLruCache
import com.example.core.network.SourceCircuitBreaker
import com.example.data.local.PricePointEntity
import com.example.data.local.TrackedProductEntity
import kotlinx.coroutines.Dispatchers
import java.net.SocketTimeoutException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class ShoppingPlatform(val displayName: String, val hostHint: String) {
    AMAZON("Amazon", "amazon.in"),
    FLIPKART("Flipkart", "flipkart.com"),
    MYNTRA("Myntra", "myntra.com"),
    CROMA("Croma", "croma.com"),
    RELIANCE_DIGITAL("Reliance Digital", "reliancedigital.in"),
    TATA_CLIQ("Tata CLiQ", "tatacliq.com"),
    MEESHO("Meesho", "meesho.com"),
    AJIO("Ajio", "ajio.com"),
    JIOMART("JioMart", "jiomart.com"),
    OTHER("Store", "");

    companion object {
        fun fromStored(value: String): ShoppingPlatform =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: OTHER

        val primaryIndianStores: List<ShoppingPlatform> = listOf(
            AMAZON, FLIPKART, MYNTRA, CROMA, RELIANCE_DIGITAL, TATA_CLIQ, AJIO, MEESHO, JIOMART
        )

        val compareStores: List<ShoppingPlatform> = listOf(
            AMAZON, FLIPKART, CROMA, RELIANCE_DIGITAL, TATA_CLIQ, MYNTRA
        )
    }
}

enum class PriceAlertMode(val label: String, val subtitle: String) {
    ANY_DROP("Any price drop", "Notify whenever price decreases"),
    TARGET_ONLY("Target price", "Notify when price reaches target or lower"),
    SIGNIFICANT_CHANGE("Significant drop", "Notify when price drops by threshold %");

    companion object {
        fun fromStored(value: String): PriceAlertMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: ANY_DROP
    }
}

enum class PriceHistoryRange(val label: String) {
    DAILY("1D"),
    WEEKLY("7D"),
    MONTHLY("30D"),
    QUARTERLY("90D"),
    ALL_TIME("All");

    companion object {
        val chartRanges: List<PriceHistoryRange> = listOf(WEEKLY, MONTHLY, QUARTERLY, ALL_TIME)
    }
}

data class SharedPricePayload(
    val url: String,
    val rawText: String = url
)

/**
 * In-memory shared shopping link bus so sharing from Amazon, Flipkart, Myntra, etc.
 * auto-fills Price Tracker -> Add Product with BOTH the URL and the raw shared text
 * (instant title & ₹ price fill) on cold start and warm onNewIntent.
 */
object SharedPriceLinkBus {
    private val _pendingUrl = MutableStateFlow<String?>(null)
    val pendingUrl: StateFlow<String?> = _pendingUrl.asStateFlow()

    private val _pendingPayload = MutableStateFlow<SharedPricePayload?>(null)
    val pendingPayload: StateFlow<SharedPricePayload?> = _pendingPayload.asStateFlow()

    fun emit(url: String, rawText: String = url) {
        val cleaned = PriceParsingAndAlertRules.extractFirstUrl(url)
            ?: PriceParsingAndAlertRules.extractFirstUrl(rawText)
            ?: url.trim()
        if (cleaned.isNotBlank()) {
            _pendingUrl.value = cleaned
            _pendingPayload.value = SharedPricePayload(url = cleaned, rawText = rawText.ifBlank { cleaned })
        }
    }

    fun consume(): String? {
        val current = _pendingUrl.value
        _pendingUrl.value = null
        _pendingPayload.value = null
        return current
    }

    fun consumePayload(): SharedPricePayload? {
        val current = _pendingPayload.value
        _pendingPayload.value = null
        _pendingUrl.value = null
        return current
    }
}

data class PriceAlertEvaluation(
    val shouldNotify: Boolean,
    val reason: String,
    val isSignificantDrop: Boolean = false,
    val isTargetReached: Boolean = false,
    val isBackInStock: Boolean = false,
    val isPriceIncrease: Boolean = false
)

data class ExtractedProductMetadata(
    val resolvedUrl: String,
    val platform: ShoppingPlatform,
    val title: String,
    val imageUrl: String? = null,
    val price: Double? = null,
    val originalPrice: Double? = null,
    val currencySymbol: String = "₹",
    val inStock: Boolean = true,
    val source: String = "http",
    val statusMessage: String = "OK",
    val detailsText: String = "",
    val offers: List<ProductOffer> = emptyList(),
    val canonicalUrl: String = resolvedUrl,
    val canonicalKey: String = "",
    val confidenceLabel: String = "Verified", // "Verified" or "Estimated"
    val observedText: String = "",
    val fetchLogs: List<PriceFetchLogEntry> = emptyList(),
    val fetchFailed: Boolean = false
)

data class StoreDealResult(
    val id: String,
    val platform: ShoppingPlatform,
    val title: String,
    val url: String,
    val imageUrl: String? = null,
    val currentPrice: Double? = null,
    val originalPrice: Double? = null,
    val currencySymbol: String = "₹",
    val badge: String = "",
    val variantHints: List<String> = emptyList()
)

data class CrossStoreCompareItem(
    val platform: ShoppingPlatform,
    val title: String,
    val price: Double?,
    val originalPrice: Double?,
    val imageUrl: String?,
    val productUrl: String?,
    val searchUrl: String,
    val variantHints: List<String>,
    val statusText: String
)

/**
 * Per-product extended rules & extraction metadata stored safely in SharedPreferences
 * (zero Room migration risk, instant reactive updates across UI + WorkManager).
 */
data class ProductExtraConfig(
    val backInStockAlert: Boolean = true,
    val priceIncreaseAlert: Boolean = false,
    val confidenceLabel: String = "Verified",
    val canonicalKey: String = "",
    val customCssSelector: String = "",
    val watchTextEnabled: Boolean = false,
    val watchTextContains: String = "",
    val lastObservedText: String = "",
    val smartVerifyGuard: Boolean = true,
    val pendingVerifyPrice: Double? = null,
    val customCheckMinutes: Int = 0
)

object PriceProductExtrasStore {
    private const val PREF_NAME = "a2z_price_tracker_extras_v1"
    private val _configs = MutableStateFlow<Map<String, ProductExtraConfig>>(emptyMap())
    val configs: StateFlow<Map<String, ProductExtraConfig>> = _configs.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val map = LinkedHashMap<String, ProductExtraConfig>()
            prefs.all.forEach { (key, value) ->
                val raw = value as? String ?: return@forEach
                parseConfig(raw)?.let { map[key] = it }
            }
            _configs.value = map
            loaded = true
        }
    }

    fun get(context: Context, productId: String): ProductExtraConfig {
        ensureLoaded(context)
        return _configs.value[productId] ?: ProductExtraConfig()
    }

    fun update(context: Context, productId: String, transform: (ProductExtraConfig) -> ProductExtraConfig) {
        ensureLoaded(context)
        val current = _configs.value[productId] ?: ProductExtraConfig()
        val updated = transform(current)
        save(context, productId, updated)
    }

    fun save(context: Context, productId: String, config: ProductExtraConfig) {
        ensureLoaded(context)
        val json = JSONObject().apply {
            put("backInStockAlert", config.backInStockAlert)
            put("priceIncreaseAlert", config.priceIncreaseAlert)
            put("confidenceLabel", config.confidenceLabel)
            put("canonicalKey", config.canonicalKey)
            put("customCssSelector", config.customCssSelector)
            put("watchTextEnabled", config.watchTextEnabled)
            put("watchTextContains", config.watchTextContains)
            put("lastObservedText", config.lastObservedText)
            put("smartVerifyGuard", config.smartVerifyGuard)
            if (config.pendingVerifyPrice != null && config.pendingVerifyPrice.isFinite()) {
                put("pendingVerifyPrice", config.pendingVerifyPrice)
            }
            put("customCheckMinutes", config.customCheckMinutes)
        }.toString()
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(productId, json)
            .apply()
        val next = _configs.value.toMutableMap()
        next[productId] = config
        _configs.value = next
    }

    fun remove(context: Context, productId: String) {
        ensureLoaded(context)
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(productId)
            .apply()
        val next = _configs.value.toMutableMap()
        next.remove(productId)
        _configs.value = next
    }

    private fun parseConfig(raw: String): ProductExtraConfig? = runCatching {
        val obj = JSONObject(raw)
        val pending = if (obj.has("pendingVerifyPrice") && !obj.isNull("pendingVerifyPrice")) {
            obj.optDouble("pendingVerifyPrice", Double.NaN).takeIf { it.isFinite() && it > 0.0 }
        } else null
        ProductExtraConfig(
            backInStockAlert = obj.optBoolean("backInStockAlert", true),
            priceIncreaseAlert = obj.optBoolean("priceIncreaseAlert", false),
            confidenceLabel = obj.optString("confidenceLabel", "Verified").ifBlank { "Verified" },
            canonicalKey = obj.optString("canonicalKey", ""),
            customCssSelector = obj.optString("customCssSelector", ""),
            watchTextEnabled = obj.optBoolean("watchTextEnabled", false),
            watchTextContains = obj.optString("watchTextContains", ""),
            lastObservedText = obj.optString("lastObservedText", ""),
            smartVerifyGuard = obj.optBoolean("smartVerifyGuard", true),
            pendingVerifyPrice = pending,
            customCheckMinutes = obj.optInt("customCheckMinutes", 0)
        )
    }.getOrNull()
}

object PriceParsingAndAlertRules {
    private val urlRegex = Regex("""https?://[^\s"'<>\]\)]+""", RegexOption.IGNORE_CASE)
    private val amazonAsinRegex = Regex("""(?:/dp/|/gp/product/|/gp/aw/d/|/product/)([A-Z0-9]{10})(?:[/?#]|$)""", RegexOption.IGNORE_CASE)
    private val flipkartItmRegex = Regex("""(/p/itm[a-zA-Z0-9]+)""", RegexOption.IGNORE_CASE)

    private val trackingParams = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "ref", "ref_", "tag", "psc", "sr", "s", "dib", "dib_tag", "keywords",
        "sp_csd", "qid", "lid", "marketplace", "otracker", "otracker1", "fm",
        "iid", "ppt", "ppn", "ssid", "qh", "affid", "cmpid", "gclid", "fbclid",
        "th", "smid", "linkcode", "linkid", "ascsubtag", "creative", "creativeasin",
        "content-id", "crid", "sprefix", "cv_ct_cx", "sattr", "st", "q", "store"
    )

    private val shoppingHostTokens = listOf(
        "amazon.", "amzn.in", "amzn.to", "a.co",
        "flipkart.com", "dl.flipkart.com", "fkrt.it", "fkrt.co",
        "myntra.com", "myntr.it",
        "croma.com", "reliancedigital.in", "tatacliq.com",
        "meesho.com", "msho.in", "ajio.com", "jiomart.com",
        "nykaa.com", "snapdeal.com", "shopclues.com", "vijaysales.com"
    )

    private val emiExchangeNoiseRegex = Regex(
        """(?i)(?:\bemi\b|/\s*month|/\s*mo\b|per\s*month|no\s*cost\s*emi|exchange|up\s*to\s*₹?\s*[\d,]+\s*off|bank\s*offer|cashback|instant\s*discount|with\s*exchange|save\s*extra|coupon)"""
    )

    private val variantRegex = Regex(
        """\b(\d{1,2}\s*GB\s*RAM|\d{2,4}\s*GB|\d\s*TB|5G|4G|Wi-?Fi|OLED|AMOLED|Pro\s*Max|Ultra|Plus|Pro|Max|Mini|Lite|Black|White|Blue|Green|Silver|Gold|Titanium|Midnight|Starlight|Graphite|Purple|Pink|Red|Orange|Grey|Gray|Beige|Navy)\b""",
        RegexOption.IGNORE_CASE
    )

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = urlRegex.find(rawText)?.value ?: return null
        return match.trimEnd('.', ',', ';', '!', ')', ']', '"', '\'')
    }

    fun isShoppingUrl(rawText: String?): Boolean {
        val url = extractFirstUrl(rawText) ?: return false
        return com.example.core.share.ShareContentRouter.isShoppingShare(url, rawText)
    }

    fun detectPlatform(url: String): ShoppingPlatform {
        val lower = url.lowercase(Locale.US)
        return when {
            lower.contains("amazon.") || lower.contains("amzn.in") || lower.contains("amzn.to") || lower.contains("a.co/") -> ShoppingPlatform.AMAZON
            lower.contains("flipkart.com") || lower.contains("fkrt.it") || lower.contains("fkrt.co") -> ShoppingPlatform.FLIPKART
            lower.contains("myntra.com") || lower.contains("myntr.it") -> ShoppingPlatform.MYNTRA
            lower.contains("croma.com") -> ShoppingPlatform.CROMA
            lower.contains("reliancedigital.in") -> ShoppingPlatform.RELIANCE_DIGITAL
            lower.contains("tatacliq.com") -> ShoppingPlatform.TATA_CLIQ
            lower.contains("meesho.com") || lower.contains("msho.in") -> ShoppingPlatform.MEESHO
            lower.contains("ajio.com") -> ShoppingPlatform.AJIO
            lower.contains("jiomart.com") -> ShoppingPlatform.JIOMART
            else -> ShoppingPlatform.OTHER
        }
    }

    /**
     * Normalizes product URLs by extracting canonical product identifiers (Amazon ASIN,
     * Flipkart PID/ITM) and stripping tracking/affiliate parameters to prevent duplicates.
     */
    fun normalizeCanonicalUrl(rawUrl: String, platform: ShoppingPlatform = detectPlatform(rawUrl)): String {
        val cleaned = extractFirstUrl(rawUrl) ?: rawUrl.trim()
        if (cleaned.isBlank()) return cleaned
        return runCatching {
            val uri = Uri.parse(cleaned)
            val host = uri.host?.lowercase(Locale.US).orEmpty()
            val scheme = uri.scheme?.lowercase(Locale.US)?.ifBlank { "https" } ?: "https"
            when (platform) {
                ShoppingPlatform.AMAZON -> {
                    val asin = amazonAsinRegex.find(cleaned)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
                    if (!asin.isNullOrBlank()) {
                        val amazonHost = if (host.contains("amazon.")) host else "www.amazon.in"
                        return@runCatching "https://$amazonHost/dp/$asin"
                    }
                }
                ShoppingPlatform.FLIPKART -> {
                    val pid = uri.getQueryParameter("pid")?.trim()?.takeIf { it.isNotBlank() }
                    val path = uri.encodedPath.orEmpty()
                    val itmMatch = flipkartItmRegex.find(path)?.groupValues?.getOrNull(1)
                    if (!itmMatch.isNullOrBlank()) {
                        val slugPrefix = path.substringBefore("/p/itm").trimEnd('/')
                        val cleanPath = if (slugPrefix.isNotBlank()) "$slugPrefix$itmMatch" else itmMatch
                        return@runCatching if (pid != null) {
                            "https://www.flipkart.com$cleanPath?pid=$pid"
                        } else {
                            "https://www.flipkart.com$cleanPath"
                        }
                    }
                }
                else -> Unit
            }
            val keptParams = uri.queryParameterNames
                .filterNot { name ->
                    val lower = name.lowercase(Locale.US)
                    lower in trackingParams || lower.startsWith("utm_") || lower.startsWith("pf_rd") || lower.startsWith("pd_rd")
                }
                .sorted()
            val builder = Uri.Builder()
                .scheme(scheme)
                .encodedAuthority(uri.encodedAuthority ?: host)
                .encodedPath(uri.encodedPath.orEmpty())
            keptParams.forEach { param ->
                uri.getQueryParameter(param)?.let { value ->
                    builder.appendQueryParameter(param, value)
                }
            }
            builder.build().toString()
        }.getOrDefault(cleaned)
    }

    /**
     * Generates a stable deduplication key per product across affiliate/tracking link variants.
     */
    fun extractCanonicalProductKey(url: String, platform: ShoppingPlatform = detectPlatform(url)): String {
        val canonical = normalizeCanonicalUrl(url, platform)
        return when (platform) {
            ShoppingPlatform.AMAZON -> {
                val asin = amazonAsinRegex.find(canonical)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
                if (!asin.isNullOrBlank()) "AMAZON:$asin" else "AMAZON:${canonical.lowercase(Locale.US)}"
            }
            ShoppingPlatform.FLIPKART -> {
                val uri = runCatching { Uri.parse(canonical) }.getOrNull()
                val pid = uri?.getQueryParameter("pid")?.trim()?.uppercase(Locale.US)
                if (!pid.isNullOrBlank()) {
                    "FLIPKART:PID:$pid"
                } else {
                    val itm = flipkartItmRegex.find(canonical)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
                    if (!itm.isNullOrBlank()) "FLIPKART:$itm" else "FLIPKART:${canonical.lowercase(Locale.US)}"
                }
            }
            else -> {
                val stripped = canonical.substringAfter("://").substringBefore("#").lowercase(Locale.US).trimEnd('/')
                "${platform.name}:$stripped"
            }
        }
    }

    fun isEmiOrExchangeContext(text: String): Boolean = emiExchangeNoiseRegex.containsMatchIn(text)

    /**
     * Rejects corrupted zero/negative prices or sudden >90% glitch drops vs existing tracked price.
     */
    fun isPriceSanityOutlier(newPrice: Double?, previousPrice: Double?): Boolean {
        if (newPrice == null || !newPrice.isFinite() || newPrice <= 0.0 || newPrice > 2_500_000.0) return true
        if (previousPrice != null && previousPrice > 100.0 && newPrice < previousPrice * 0.10) {
            return true
        }
        return false
    }

    fun extractVariantHints(title: String): List<String> {
        if (title.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        variantRegex.findAll(title).forEach { m ->
            val token = m.value.trim().replace(Regex("\\s+"), " ")
            if (token.isNotBlank()) found += token
        }
        return found.take(4).toList()
    }

    fun parsePriceText(raw: String?): Double? = SharedProductTextParser.parseIndianPrice(raw)

    fun computeDropPercent(previousPrice: Double, currentPrice: Double): Int {
        if (previousPrice <= 0.0 || currentPrice >= previousPrice) return 0
        return (((previousPrice - currentPrice) / previousPrice) * 100.0).toInt().coerceIn(0, 99)
    }

    fun shouldNotifyDrop(
        product: TrackedProductEntity,
        newPrice: Double?,
        alertsEnabled: Boolean
    ): Boolean = evaluateAlert(
        product = product,
        newPrice = newPrice,
        alertsEnabled = alertsEnabled,
        notifyOnTarget = true,
        notifyOnSignificantDrop = true,
        globalSignificantDropPct = product.significantDropPct
    ).shouldNotify

    fun evaluateAlert(
        product: TrackedProductEntity,
        newPrice: Double?,
        alertsEnabled: Boolean,
        notifyOnTarget: Boolean = true,
        notifyOnSignificantDrop: Boolean = true,
        globalSignificantDropPct: Int = 10,
        newInStock: Boolean = product.inStock,
        backInStockAlertsEnabled: Boolean = true,
        productBackInStockEnabled: Boolean = true,
        productPriceIncreaseEnabled: Boolean = false
    ): PriceAlertEvaluation {
        if (!alertsEnabled || !product.alertEnabled || product.isPaused) {
            return PriceAlertEvaluation(false, "Alerts muted")
        }

        // Back-in-stock detection works even if price didn't drop
        if (!product.inStock && newInStock && backInStockAlertsEnabled && productBackInStockEnabled) {
            return PriceAlertEvaluation(
                shouldNotify = true,
                reason = "Back in stock!",
                isBackInStock = true
            )
        }

        if (newPrice == null || newPrice <= 0.0) {
            return PriceAlertEvaluation(false, "No price")
        }

        val lastNotified = product.lastNotifiedPrice
        if (lastNotified != null && abs(lastNotified - newPrice) < 0.5) {
            return PriceAlertEvaluation(false, "Already notified at this price")
        }

        val oldPrice = product.currentPrice
        val mode = PriceAlertMode.fromStored(product.alertMode)
        val dropPct = if (oldPrice != null && oldPrice > 0.0 && newPrice < oldPrice) {
            ((oldPrice - newPrice) / oldPrice) * 100.0
        } else 0.0
        val effectiveThreshold = max(1, min(90, if (product.significantDropPct > 0) product.significantDropPct else globalSignificantDropPct))
        val target = product.targetPrice
        val reachedTarget = target != null && newPrice <= target + 0.001

        if (reachedTarget && notifyOnTarget) {
            return PriceAlertEvaluation(
                shouldNotify = true,
                reason = "Target price reached (${product.currencySymbol}${target.toInt()})",
                isTargetReached = true,
                isSignificantDrop = dropPct >= effectiveThreshold
            )
        }

        if (notifyOnSignificantDrop && dropPct >= effectiveThreshold) {
            return PriceAlertEvaluation(
                shouldNotify = true,
                reason = "Significant drop (-${dropPct.toInt()}%)",
                isSignificantDrop = true
            )
        }

        if (productPriceIncreaseEnabled && oldPrice != null && newPrice > oldPrice + 1.0) {
            val incPct = ((newPrice - oldPrice) / oldPrice * 100.0).toInt()
            return PriceAlertEvaluation(
                shouldNotify = true,
                reason = "Price increased (+$incPct%)",
                isPriceIncrease = true
            )
        }

        return when (mode) {
            PriceAlertMode.TARGET_ONLY -> {
                if (reachedTarget) {
                    PriceAlertEvaluation(true, "Target price reached", isTargetReached = true)
                } else {
                    PriceAlertEvaluation(false, "Above target price")
                }
            }
            PriceAlertMode.SIGNIFICANT_CHANGE -> {
                if (dropPct >= effectiveThreshold) {
                    PriceAlertEvaluation(true, "Dropped ${dropPct.toInt()}%", isSignificantDrop = true)
                } else {
                    PriceAlertEvaluation(false, "Drop below $effectiveThreshold% threshold")
                }
            }
            PriceAlertMode.ANY_DROP -> {
                val refPrice = oldPrice ?: product.lowestPrice
                if (refPrice != null && newPrice < refPrice - 0.5) {
                    PriceAlertEvaluation(true, "Price dropped", isSignificantDrop = dropPct >= effectiveThreshold)
                } else {
                    PriceAlertEvaluation(false, "No drop")
                }
            }
        }
    }

    fun filterHistoryByRange(
        points: List<PricePointEntity>,
        range: PriceHistoryRange,
        nowMs: Long = System.currentTimeMillis()
    ): List<PricePointEntity> {
        if (points.isEmpty() || range == PriceHistoryRange.ALL_TIME) return points
        val cutoff = when (range) {
            PriceHistoryRange.DAILY -> nowMs - 24L * 60L * 60L * 1000L
            PriceHistoryRange.WEEKLY -> nowMs - 7L * 24L * 60L * 60L * 1000L
            PriceHistoryRange.MONTHLY -> nowMs - 30L * 24L * 60L * 60L * 1000L
            PriceHistoryRange.QUARTERLY -> nowMs - 90L * 24L * 60L * 60L * 1000L
            PriceHistoryRange.ALL_TIME -> 0L
        }
        val filtered = points.filter { it.timestampMs >= cutoff }
        return if (filtered.isEmpty() && points.isNotEmpty()) listOf(points.last()) else filtered
    }

    fun computeBackoffMs(consecutiveFailures: Int): Long {
        if (consecutiveFailures <= 0) return 0L
        val minutes = when (consecutiveFailures) {
            1 -> 5L
            2 -> 15L
            3 -> 45L
            else -> 120L
        }
        return minutes * 60_000L
    }
}

interface PriceProvider {
    val name: String
    fun supports(platform: ShoppingPlatform): Boolean
    suspend fun fetch(url: String, platform: ShoppingPlatform): ExtractedProductMetadata?
}

/**
 * Lightweight in-memory CookieJar so Amazon/Flipkart/Croma/Reliance redirects
 * retain session cookies cleanly during multi-hop resolution.
 */
private class InMemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host
        val list = store.getOrPut(host) { mutableListOf() }
        synchronized(list) {
            val now = System.currentTimeMillis()
            list.removeAll { it.expiresAt < now || cookies.any { c -> c.name == it.name && c.path == it.path } }
            list.addAll(cookies)
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<Cookie>()
        store.forEach { (host, list) ->
            if (url.host == host || url.host.endsWith(".$host")) {
                synchronized(list) {
                    list.removeAll { it.expiresAt < now }
                    result.addAll(list.filter { it.matches(url) })
                }
            }
        }
        return result
    }
}

/**
 * Stage 1 & Stage 2 HTTP extractor with CookieJar, realistic mobile browser headers,
 * JSON-LD + embedded JSON state (Flipkart __INITIAL_STATE__, Myntra pdpData, Next.js __NEXT_DATA__),
 * and EMI/Exchange-filtered store-specific primary buy-box selectors.
 */
class GenericHtmlPriceProvider(
    private val httpClient: OkHttpClient = defaultHttpClient()
) : PriceProvider {
    override val name: String = "http_structured"

    override fun supports(platform: ShoppingPlatform): Boolean = true

    override suspend fun fetch(url: String, platform: ShoppingPlatform): ExtractedProductMetadata? =
        fetchWithLog(url, platform, onLog = null)

    suspend fun fetchWithLog(
        url: String,
        platform: ShoppingPlatform,
        onLog: ((PriceFetchLogEntry) -> Unit)? = null
    ): ExtractedProductMetadata? =
        withContext(Dispatchers.IO) {
            val host = SharedProductTextParser.hostOf(url)
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", MOBILE_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", ACCEPT_LANGUAGE_IN)
                .header("Cache-Control", "no-cache")
                .header("Sec-CH-UA-Mobile", "?1")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Upgrade-Insecure-Requests", "1")
                .build()

            val callResult = runCatching { httpClient.newCall(req).execute() }
            val response = callResult.getOrNull()
            if (response == null) {
                val errMsg = callResult.exceptionOrNull()?.let { it.javaClass.simpleName + ": " + (it.message ?: "") }.orEmpty().take(80)
                onLog?.invoke(PriceFetchLogEntry(step = "Reading page", host = host, httpCode = null, detail = errMsg.ifBlank { "Network error" }))
                return@withContext null
            }
            response.use { resp ->
                val finalUrl = resp.request.url.toString()
                val finalHost = SharedProductTextParser.hostOf(finalUrl)
                val detected = PriceParsingAndAlertRules.detectPlatform(finalUrl).let {
                    if (it == ShoppingPlatform.OTHER) platform else it
                }
                val canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(finalUrl, detected)
                val canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(canonicalUrl, detected)

                if (!resp.isSuccessful) {
                    onLog?.invoke(PriceFetchLogEntry(step = "Reading page", host = finalHost, httpCode = resp.code, detail = "HTTP ${resp.code}"))
                    return@withContext ExtractedProductMetadata(
                        resolvedUrl = finalUrl,
                        canonicalUrl = canonicalUrl,
                        canonicalKey = canonicalKey,
                        platform = detected,
                        title = fallbackTitleFromUrl(canonicalUrl, detected),
                        price = null,
                        source = "http_${resp.code}",
                        statusMessage = "Store blocked direct fetch (HTTP ${resp.code})",
                        confidenceLabel = "Estimated",
                        fetchFailed = true
                    )
                }

                val html = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                if (html.length < 300) {
                    onLog?.invoke(PriceFetchLogEntry(step = "Reading page", host = finalHost, httpCode = resp.code, detail = "Empty body (${html.length}B)"))
                    return@withContext null
                }

                val parsed = parseHtmlDocument(
                    html = html,
                    finalUrl = finalUrl,
                    canonicalUrl = canonicalUrl,
                    canonicalKey = canonicalKey,
                    detected = detected
                )
                onLog?.invoke(
                    PriceFetchLogEntry(
                        step = "Reading page",
                        host = finalHost,
                        httpCode = resp.code,
                        detail = if (parsed.price != null) "Price ${parsed.price} (${parsed.source})" else "No price in HTML"
                    )
                )
                parsed
            }
        }

    private fun parseHtmlDocument(
        html: String,
        finalUrl: String,
        canonicalUrl: String,
        canonicalKey: String,
        detected: ShoppingPlatform
    ): ExtractedProductMetadata {
        val jsonLd = extractFromJsonLd(html)
        val embeddedState = extractFromEmbeddedJsonState(html, detected)

        val ogTitle = extractMeta(html, "og:title") ?: extractMeta(html, "twitter:title")
        val htmlTitle = Regex("""<title[^>]*>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.getOrNull(1)?.let { cleanHtmlText(it) }
        val ogImage = extractMeta(html, "og:image") ?: extractMeta(html, "twitter:image")
        val ogDesc = extractMeta(html, "og:description") ?: extractMeta(html, "description")

        val metaPrice = listOf(
            extractMeta(html, "product:price:amount"),
            extractMeta(html, "og:price:amount"),
            extractMeta(html, "twitter:data1"),
            extractItempropPrice(html)
        ).firstNotNullOfOrNull { PriceParsingAndAlertRules.parsePriceText(it) }

        val buyBoxPrice = extractBuyBoxPrice(html, detected)
        val buyBoxMrp = extractBuyBoxMrp(html, detected)

        val chosenPrice: Double?
        val confidence: String
        val sourceTag: String

        when {
            jsonLd.price != null -> {
                chosenPrice = jsonLd.price
                confidence = "Verified"
                sourceTag = "json_ld"
            }
            embeddedState.price != null -> {
                chosenPrice = embeddedState.price
                confidence = "Verified"
                sourceTag = "embedded_state"
            }
            buyBoxPrice != null -> {
                chosenPrice = buyBoxPrice
                confidence = "Verified"
                sourceTag = "buy_box"
            }
            metaPrice != null -> {
                chosenPrice = metaPrice
                confidence = "Verified"
                sourceTag = "meta_og"
            }
            else -> {
                val loose = extractLooseFilteredInrPrice(html)
                chosenPrice = loose
                confidence = "Estimated"
                sourceTag = if (loose != null) "html_fallback" else "http_no_price"
            }
        }

        val mrp = listOfNotNull(
            jsonLd.originalPrice,
            embeddedState.originalPrice,
            buyBoxMrp
        ).firstOrNull { chosenPrice == null || it > chosenPrice }

        val title = listOfNotNull(
            jsonLd.title,
            embeddedState.title,
            ogTitle,
            htmlTitle
        ).map { cleanStoreTitle(it) }
            .firstOrNull { it.length >= 4 && !looksLikeBotWallTitle(it) }
            ?: fallbackTitleFromUrl(canonicalUrl, detected)

        val image = listOfNotNull(jsonLd.image, embeddedState.image, ogImage)
            .firstOrNull { it.startsWith("http") }

        val lowerHtml = html.lowercase(Locale.US)
        val outOfStock = jsonLd.inStock == false ||
            embeddedState.inStock == false ||
            lowerHtml.contains("currently unavailable") ||
            lowerHtml.contains("\"availability\":\"outofstock\"") ||
            lowerHtml.contains("http://schema.org/outofstock") ||
            lowerHtml.contains("https://schema.org/outofstock") ||
            lowerHtml.contains("this item is currently out of stock") ||
            lowerHtml.contains("sold out")

        val details = listOfNotNull(jsonLd.description, ogDesc)
            .map { cleanHtmlText(it) }
            .firstOrNull { it.length >= 16 }
            .orEmpty()
            .take(360)

        val offers = PriceDiscountEngine.extractOffersFromHtml(html, detected, chosenPrice, mrp)

        return ExtractedProductMetadata(
            resolvedUrl = finalUrl,
            canonicalUrl = canonicalUrl,
            canonicalKey = canonicalKey,
            platform = detected,
            title = title,
            imageUrl = image,
            price = chosenPrice,
            originalPrice = mrp,
            currencySymbol = "₹",
            inStock = !outOfStock,
            source = sourceTag,
            statusMessage = when {
                chosenPrice != null && confidence == "Verified" -> "Verified from ${detected.displayName}"
                chosenPrice != null -> "Estimated price (check on store)"
                else -> "Price hidden behind JS"
            },
            detailsText = details,
            offers = offers,
            confidenceLabel = confidence
        )
    }

    private data class StructuredPartial(
        val title: String? = null,
        val image: String? = null,
        val price: Double? = null,
        val originalPrice: Double? = null,
        val inStock: Boolean? = null,
        val description: String? = null
    )

    private fun extractFromJsonLd(html: String): StructuredPartial {
        val scriptRegex = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        var best = StructuredPartial()
        for (match in scriptRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (raw.isBlank()) continue
            val candidates = mutableListOf<JSONObject>()
            runCatching {
                if (raw.startsWith("[")) {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { candidates += it }
                } else {
                    val obj = JSONObject(raw)
                    candidates += obj
                    obj.optJSONArray("@graph")?.let { graph ->
                        for (i in 0 until graph.length()) graph.optJSONObject(i)?.let { candidates += it }
                    }
                }
            }
            for (obj in candidates) {
                val type = obj.optString("@type").lowercase(Locale.US)
                if (!type.contains("product")) continue
                val title = obj.optString("name").takeIf { it.isNotBlank() }
                val desc = obj.optString("description").takeIf { it.isNotBlank() }
                val rawImg = obj.opt("image")
                val img = when (rawImg) {
                    is String -> rawImg
                    is JSONArray -> rawImg.optString(0)
                    is JSONObject -> rawImg.optString("url")
                    else -> null
                }?.takeIf { it.startsWith("http") }

                var price: Double? = null
                var highPrice: Double? = null
                var inStock: Boolean? = null
                val offersObj = obj.opt("offers")
                val offerList = when (offersObj) {
                    is JSONObject -> listOf(offersObj)
                    is JSONArray -> (0 until offersObj.length()).mapNotNull { offersObj.optJSONObject(it) }
                    else -> emptyList()
                }
                for (offer in offerList) {
                    val currency = offer.optString("priceCurrency", "INR").uppercase(Locale.US)
                    if (currency.isNotBlank() && currency != "INR" && currency != "₹") continue
                    val p = PriceParsingAndAlertRules.parsePriceText(
                        offer.optString("price").ifBlank { offer.optString("lowPrice") }
                    )
                    if (p != null) {
                        price = p
                        val hp = PriceParsingAndAlertRules.parsePriceText(offer.optString("highPrice"))
                        if (hp != null && hp > p) highPrice = hp
                        val avail = offer.optString("availability").lowercase(Locale.US)
                        if (avail.isNotBlank()) {
                            inStock = !avail.contains("outofstock") && !avail.contains("soldout")
                        }
                        break
                    }
                }
                best = StructuredPartial(
                    title = best.title ?: title,
                    image = best.image ?: img,
                    price = best.price ?: price,
                    originalPrice = best.originalPrice ?: highPrice,
                    inStock = best.inStock ?: inStock,
                    description = best.description ?: desc
                )
                if (best.price != null && best.title != null) return best
            }
        }
        return best
    }

    /**
     * Stage 1B: Extracts product pricing from store-specific embedded JSON blobs
     * (Flipkart __INITIAL_STATE__, Myntra pdpData, Next.js __NEXT_DATA__).
     */
    private fun extractFromEmbeddedJsonState(html: String, platform: ShoppingPlatform): StructuredPartial {
        return when (platform) {
            ShoppingPlatform.FLIPKART -> {
                val price = listOf(
                    Regex(""""finalPrice"\s*:\s*\{[^}]{0,120}"value"\s*:\s*(\d+(?:\.\d{1,2})?)"""),
                    Regex(""""sellingPrice"\s*:\s*\{[^}]{0,80}"value"\s*:\s*(\d+(?:\.\d{1,2})?)"""),
                    Regex(""""fsp"\s*:\s*(\d+(?:\.\d{1,2})?)"""),
                    Regex(""""sellingPrice"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                ).firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
                    ?.takeIf { it in 1.0..2_500_000.0 }

                val mrp = listOf(
                    Regex(""""mrp"\s*:\s*\{[^}]{0,80}"value"\s*:\s*(\d+(?:\.\d{1,2})?)"""),
                    Regex(""""mrp"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                ).firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
                    ?.takeIf { price == null || it > price }

                val title = Regex(""""newTitle"\s*:\s*"([^"]{6,180})"""").find(html)?.groupValues?.getOrNull(1)
                    ?: Regex(""""title"\s*:\s*"([^"]{8,180})"""").find(html)?.groupValues?.getOrNull(1)
                val outOfStock = Regex(""""availabilityStatus"\s*:\s*"(OUT_OF_STOCK|COMING_SOON|SOLD_OUT)"""").containsMatchIn(html)
                StructuredPartial(
                    title = title?.let { cleanHtmlText(it) },
                    price = price,
                    originalPrice = mrp,
                    inStock = if (outOfStock) false else null
                )
            }

            ShoppingPlatform.MYNTRA -> {
                val price = listOf(
                    Regex(""""price"\s*:\s*\{[^}]{0,140}"discounted"\s*:\s*(\d+(?:\.\d{1,2})?)"""),
                    Regex(""""discountedPrice"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                ).firstNotNullOfOrNull { it.find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
                    ?.takeIf { it in 1.0..2_500_000.0 }
                val mrp = Regex(""""price"\s*:\s*\{[^}]{0,140}"mrp"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                    .find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?.takeIf { price == null || it > price }
                val title = Regex(""""pdpData"\s*:\s*\{[^}]{0,300}"name"\s*:\s*"([^"]{5,160})"""").find(html)?.groupValues?.getOrNull(1)
                val outOfStock = Regex(""""outOfStock"\s*:\s*true""").containsMatchIn(html)
                StructuredPartial(
                    title = title?.let { cleanHtmlText(it) },
                    price = price,
                    originalPrice = mrp,
                    inStock = if (outOfStock) false else null
                )
            }

            ShoppingPlatform.CROMA, ShoppingPlatform.RELIANCE_DIGITAL, ShoppingPlatform.TATA_CLIQ,
            ShoppingPlatform.JIOMART, ShoppingPlatform.AJIO, ShoppingPlatform.MEESHO -> {
                val nextBlock = Regex("""<script[^>]*id=["']__NEXT_DATA__["'][^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                    .find(html)?.groupValues?.getOrNull(1) ?: html
                val price = listOf(
                    Regex(""""(?:sellingPrice|offerPrice|discountedPrice|sp|salePrice|priceValue)"\s*:\s*"?(\d+(?:\.\d{1,2})?)"?"""),
                    Regex(""""price"\s*:\s*\{[^}]{0,120}"value"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                ).firstNotNullOfOrNull { it.find(nextBlock)?.groupValues?.getOrNull(1)?.toDoubleOrNull() }
                    ?.takeIf { it in 1.0..2_500_000.0 }
                val mrp = Regex(""""(?:mrp|maxRetailPrice|listPrice|wasPrice)"\s*:\s*"?(\d+(?:\.\d{1,2})?)"?""")
                    .find(nextBlock)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                    ?.takeIf { price == null || it > price }
                StructuredPartial(price = price, originalPrice = mrp)
            }

            else -> StructuredPartial()
        }
    }

    /**
     * Stage 2: Store-specific primary buy-box selectors, strictly scoped away from
     * EMI ("/month"), exchange ("Up to ₹... off"), and related product carousels.
     */
    private fun extractBuyBoxPrice(html: String, platform: ShoppingPlatform): Double? {
        return when (platform) {
            ShoppingPlatform.AMAZON -> {
                // Scope strictly to primary buy-box containers first
                val buyBoxChunk = listOf(
                    "corePriceDisplay_desktop_feature_div",
                    "corePrice_feature_div",
                    "apex_desktop",
                    "apexPriceToPay"
                ).firstNotNullOfOrNull { marker ->
                    val idx = html.indexOf(marker)
                    if (idx >= 0) html.substring(idx, min(html.length, idx + 4500)) else null
                } ?: html

                val patterns = listOf(
                    Regex("""class=["'][^"']*(?:priceToPay|apexPriceToPay)[^"']*["'][\s\S]{0,400}?class=["']a-price-whole["'][^>]*>([\d,]+)"""),
                    Regex("""id=["']priceblock_(?:ourprice|dealprice|saleprice)["'][^>]*>\s*₹?\s*([\d,]+(?:\.\d{1,2})?)"""),
                    Regex("""class=["']a-price-whole["'][^>]*>([\d,]+)</span>"""),
                    Regex(""""priceAmount"\s*:\s*(\d+(?:\.\d{1,2})?)""")
                )
                patterns.firstNotNullOfOrNull { regex ->
                    regex.find(buyBoxChunk)?.let { match ->
                        val ctxStart = max(0, match.range.first - 90)
                        val ctxEnd = min(buyBoxChunk.length, match.range.last + 90)
                        val snippet = buyBoxChunk.substring(ctxStart, ctxEnd)
                        if (PriceParsingAndAlertRules.isEmiOrExchangeContext(snippet)) null
                        else PriceParsingAndAlertRules.parsePriceText(match.groupValues.getOrNull(1))
                    }
                }
            }

            ShoppingPlatform.FLIPKART -> {
                val patterns = listOf(
                    Regex("""class=["'][^"']*(?:Nx9bqj|CxhGGd|hZ3P6w|_30jeq3)[^"']*["'][^>]*>\s*₹\s*([\d,]+)"""),
                    Regex("""<div[^>]*class=["'][^"']*_16Jk6d[^"']*["'][^>]*>\s*₹\s*([\d,]+)"""),
                    Regex("""class=["'][^"']*(?:Nx9bqj|CxhGGd|hZ3P6w|css-146c3p1)[^"']*["'][^>]*>[^₹<]{0,12}₹\s*([\d,]+)""")
                )
                patterns.firstNotNullOfOrNull { regex ->
                    regex.find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
                }
            }

            ShoppingPlatform.MYNTRA -> {
                Regex("""class=["'][^"']*pdp-price[^"']*["'][^>]*>[\s\S]{0,80}?₹\s*([\d,]+)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            ShoppingPlatform.CROMA -> {
                Regex("""(?:id=["']pdp-product-price["']|class=["'][^"']*(?:pdpPrice|amount)[^"']*["'])[^>]*>[\s\S]{0,80}?₹\s*([\d,]+)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            ShoppingPlatform.RELIANCE_DIGITAL -> {
                Regex("""class=["'][^"']*(?:pdp__offerPrice|TextWeb__Text)[^"']*["'][^>]*>\s*₹\s*([\d,]+(?:\.\d{1,2})?)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            ShoppingPlatform.TATA_CLIQ -> {
                Regex("""class=["'][^"']*ProductDetailsMainCard__price[^"']*["'][^>]*>[\s\S]{0,80}?₹\s*([\d,]+)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            ShoppingPlatform.AJIO -> {
                Regex("""class=["'][^"']*prod-sp[^"']*["'][^>]*>\s*₹\s*([\d,]+)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            ShoppingPlatform.JIOMART -> {
                Regex("""id=["']final_price["'][^>]*>\s*₹\s*([\d,]+(?:\.\d{1,2})?)""")
                    .find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            }

            else -> null
        }
    }

    private fun extractBuyBoxMrp(html: String, platform: ShoppingPlatform): Double? {
        val patterns = when (platform) {
            ShoppingPlatform.AMAZON -> listOf(
                Regex("""class=["'][^"']*basisPrice[^"']*["'][\s\S]{0,250}?₹\s*([\d,]+)"""),
                Regex("""M\.R\.P\.:\s*</span>[\s\S]{0,160}?₹\s*([\d,]+)""", RegexOption.IGNORE_CASE)
            )
            ShoppingPlatform.FLIPKART -> listOf(
                Regex("""class=["'][^"']*(?:yRaY8j|_3I9_wc)[^"']*["'][^>]*>\s*₹\s*([\d,]+)""")
            )
            else -> listOf(
                Regex("""(?:M\.?R\.?P\.?|Original Price)[^₹\d]{0,30}₹\s*([\d,]+)""", RegexOption.IGNORE_CASE)
            )
        }
        return patterns.firstNotNullOfOrNull { regex ->
            regex.find(html)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
        }
    }

    /**
     * Last-resort HTML price scan that strictly skips EMI, exchange, cashback, and bank-offer text.
     */
    private fun extractLooseFilteredInrPrice(html: String): Double? {
        val visibleOnly = html
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace(Regex("""\s+"""), " ")

        val regex = Regex("""₹\s*([\d,]{2,9}(?:\.\d{1,2})?)""")
        for (match in regex.findAll(visibleOnly)) {
            val start = max(0, match.range.first - 60)
            val end = min(visibleOnly.length, match.range.last + 60)
            val context = visibleOnly.substring(start, end)
            if (PriceParsingAndAlertRules.isEmiOrExchangeContext(context)) continue
            val value = PriceParsingAndAlertRules.parsePriceText(match.groupValues.getOrNull(1))
            if (value != null && value >= 49.0) return value
        }
        return null
    }

    private fun extractMeta(html: String, propertyName: String): String? {
        val escaped = Regex.escape(propertyName)
        val p1 = Regex("""<meta[^>]+(?:property|name)=["']$escaped["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val p2 = Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$escaped["']""", RegexOption.IGNORE_CASE)
        val raw = p1.find(html)?.groupValues?.getOrNull(1) ?: p2.find(html)?.groupValues?.getOrNull(1)
        return raw?.let { cleanHtmlText(it) }?.takeIf { it.isNotBlank() }
    }

    private fun extractItempropPrice(html: String): String? {
        val r = Regex("""itemprop=["']price["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        return r.find(html)?.groupValues?.getOrNull(1)
    }

    private fun looksLikeBotWallTitle(title: String): Boolean {
        val lower = title.lowercase(Locale.US)
        return lower.contains("access denied") ||
            lower.contains("robot check") ||
            lower.contains("captcha") ||
            lower.contains("just a moment") ||
            lower.contains("403 forbidden") ||
            lower == "amazon.in" ||
            lower == "flipkart.com"
    }

    private fun cleanStoreTitle(raw: String): String = cleanHtmlText(raw)
        .replace(Regex("""\s*[:|\-]\s*(Amazon\.in|Flipkart\.com|Myntra|Croma|Reliance Digital|Tata CLiQ|AJIO|Meesho|JioMart).*$""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""^Buy\s+""", RegexOption.IGNORE_CASE), "")
        .trim()
        .take(160)

    private fun cleanHtmlText(raw: String): String = raw
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#x27;", "'")
        .replace("&#8377;", "₹")
        .replace("&nbsp;", " ")
        .replace(Regex("""\\u0026"""), "&")
        .replace(Regex("""\s+"""), " ")
        .trim()

    companion object {
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 15; Pixel 9 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"
        const val ACCEPT_LANGUAGE_IN = "en-IN,en-GB;q=0.9,en-US;q=0.8,en;q=0.7"
        const val STEP_TIMEOUT_MS = 12_000L
        const val RESOLVE_HOP_TIMEOUT_SECONDS = 5L
        const val RESOLVE_TOTAL_TIMEOUT_MS = 8_000L
        const val HTTP_STEP_TIMEOUT_MS = 8_000L
        const val WEBVIEW_TIMEOUT_MS = 7_000L
        const val MAX_REDIRECT_HOPS = 5

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .cookieJar(InMemoryCookieJar())
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        /**
         * Rewrites Flipkart deep-link mirrors (`https://dl.flipkart.com/dl/...`) directly to
         * canonical web URLs (`https://www.flipkart.com/...`) so fetches do not stall on
         * app-link / `intent://` redirects.
         */
        fun rewriteFlipkartDeepLink(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            return runCatching {
                val uri = java.net.URI(trimmed)
                val host = uri.host?.lowercase(Locale.US).orEmpty()
                if (host == "dl.flipkart.com") {
                    val path = uri.rawPath.orEmpty()
                    if (path.startsWith("/dl/", ignoreCase = true) && path.length > 4) {
                        val webPath = path.substring(3) // keeps leading '/'
                        val query = uri.rawQuery?.takeIf { it.isNotBlank() }?.let { "?$it" }.orEmpty()
                        return@runCatching "https://www.flipkart.com$webPath$query"
                    }
                }
                trimmed
            }.getOrDefault(trimmed)
        }

        /**
         * Extracts an HTTP/HTTPS fallback URL from an Android `intent://` redirect string, if present.
         */
        fun extractBrowserFallbackFromIntentUrl(rawLocation: String?): String? {
            if (rawLocation.isNullOrBlank()) return null
            if (!rawLocation.startsWith("intent://", ignoreCase = true)) return null
            val match = Regex("""S\.browser_fallback_url=([^;]+)""", RegexOption.IGNORE_CASE)
                .find(rawLocation)?.groupValues?.getOrNull(1) ?: return null
            val decoded = runCatching { java.net.URLDecoder.decode(match, "UTF-8") }.getOrNull() ?: return null
            return decoded.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
        }

        /**
         * Resolves short links (dl.flipkart.com, amzn.in, fkrt.it, etc.) by following up to [maxRedirects]
         * HTTP redirects with OkHttp while logging every hop (host, HTTP code, step).
         */
        fun resolveShortLink(
            startUrl: String,
            baseClient: OkHttpClient = defaultHttpClient(),
            maxRedirects: Int = MAX_REDIRECT_HOPS,
            onLog: ((PriceFetchLogEntry) -> Unit)? = null
        ): Pair<String, Int?> {
            val normalizedStart = rewriteFlipkartDeepLink(startUrl)
            if (normalizedStart != startUrl) {
                onLog?.invoke(
                    PriceFetchLogEntry(
                        step = "Resolving link",
                        host = SharedProductTextParser.hostOf(startUrl),
                        httpCode = null,
                        detail = "Direct web link -> ${SharedProductTextParser.hostOf(normalizedStart)}"
                    )
                )
            }
            val noRedirectClient = baseClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(RESOLVE_HOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .readTimeout(RESOLVE_HOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .callTimeout(RESOLVE_HOP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .build()

            var currentUrl = normalizedStart
            var lastCode: Int? = null
            var hops = 0

            while (hops < maxRedirects) {
                val host = SharedProductTextParser.hostOf(currentUrl)
                val req = runCatching {
                    Request.Builder()
                        .url(currentUrl)
                        .header("User-Agent", MOBILE_UA)
                        .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                        .header("Accept-Language", ACCEPT_LANGUAGE_IN)
                        .build()
                }.getOrNull() ?: break

                val resp = runCatching { noRedirectClient.newCall(req).execute() }
                    .onFailure { err ->
                        onLog?.invoke(
                            PriceFetchLogEntry(
                                step = "Resolving link",
                                host = host,
                                httpCode = null,
                                detail = err.javaClass.simpleName
                            )
                        )
                    }.getOrNull() ?: break

                val code: Int
                val location: String?
                resp.use { r ->
                    code = r.code
                    lastCode = code
                    location = r.header("Location")
                }

                val isRedirect = code in setOf(301, 302, 303, 307, 308)
                if (!isRedirect || location.isNullOrBlank()) {
                    onLog?.invoke(
                        PriceFetchLogEntry(
                            step = "Resolving link",
                            host = host,
                            httpCode = code,
                            detail = if (hops == 0) "Direct URL" else "Final URL after $hops hop(s)"
                        )
                    )
                    break
                }

                val intentFallback = extractBrowserFallbackFromIntentUrl(location)
                val resolvedCandidate = intentFallback ?: runCatching {
                    resp.request.url.resolve(location)?.toString()
                }.getOrNull()
                val nextUrl = resolvedCandidate?.let { rewriteFlipkartDeepLink(it) }
                if (nextUrl.isNullOrBlank() || (!nextUrl.startsWith("http://") && !nextUrl.startsWith("https://"))) {
                    onLog?.invoke(
                        PriceFetchLogEntry(
                            step = "Resolving link",
                            host = host,
                            httpCode = code,
                            detail = "Stopped at non-HTTP redirect"
                        )
                    )
                    break
                }

                hops++
                onLog?.invoke(
                    PriceFetchLogEntry(
                        step = "Resolving link",
                        host = host,
                        httpCode = code,
                        detail = "Hop $hops -> ${SharedProductTextParser.hostOf(nextUrl)}"
                    )
                )
                currentUrl = nextUrl
            }
            return currentUrl to lastCode
        }

        fun fallbackTitleFromUrl(url: String, platform: ShoppingPlatform): String {
            val seg = runCatching { Uri.parse(url).pathSegments.orEmpty() }.getOrDefault(emptyList())
                .firstOrNull { it.length > 5 && !it.equals("dp", true) && !it.equals("p", true) && !it.startsWith("itm", true) }
                ?.replace('-', ' ')
                ?.replace('_', ' ')
                ?.trim()
            return if (!seg.isNullOrBlank()) {
                seg.replaceFirstChar { it.uppercase() }.take(120)
            } else {
                "${platform.displayName} Product"
            }
        }
    }
}

/**
 * Stage 3: Automatic Offscreen WebView JS Fallback with 12-second timeout.
 * Renders JS-heavy Indian storefronts (Flipkart, Myntra, Croma, Reliance Digital, JioMart, Tata CLiQ),
 * targets primary buy-box DOM nodes while strictly filtering out EMI/exchange nodes,
 * and always cleans up and destroys the WebView after extraction.
 */
class HiddenWebViewPriceExtractor(private val appContext: Context) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun extract(
        url: String,
        platform: ShoppingPlatform,
        timeoutMs: Long = GenericHtmlPriceProvider.WEBVIEW_TIMEOUT_MS,
        customCssSelector: String = "",
        onLog: ((PriceFetchLogEntry) -> Unit)? = null
    ): ExtractedProductMetadata? {
        val safeUrl = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(url)
        val host = SharedProductTextParser.hostOf(safeUrl)
        if (!safeUrl.startsWith("https://", true) && !safeUrl.startsWith("http://", true)) {
            onLog?.invoke(PriceFetchLogEntry(step = "Reading page (WebView)", host = host, detail = "Non-HTTP URL skipped"))
            return null
        }
        val result = withTimeoutOrNull(timeoutMs) {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    val mainHandler = Handler(Looper.getMainLooper())
                    var finished = false
                    var pollCount = 0
                    val webView = runCatching { WebView(appContext) }.getOrNull()
                    if (webView == null) {
                        onLog?.invoke(PriceFetchLogEntry(step = "Reading page (WebView)", host = host, detail = "WebView unavailable"))
                        if (cont.isActive) cont.resume(null)
                        return@suspendCancellableCoroutine
                    }

                    fun cleanupAndResume(meta: ExtractedProductMetadata?) {
                        if (finished) return
                        finished = true
                        mainHandler.removeCallbacksAndMessages(null)
                        // Defer native destroy() to avoid Chromium SIGSEGV inside JS/client callbacks
                        runCatching {
                            webView.stopLoading()
                            webView.webViewClient = WebViewClient()
                            webView.loadUrl("about:blank")
                            webView.clearHistory()
                        }
                        mainHandler.postDelayed({
                            runCatching { webView.destroy() }
                        }, 180L)
                        if (cont.isActive) cont.resume(meta)
                    }

                    cont.invokeOnCancellation {
                        mainHandler.post { cleanupAndResume(null) }
                    }

                    val settingsOk = runCatching {
                        webView.settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            loadsImagesAutomatically = false
                            blockNetworkImage = true
                            cacheMode = WebSettings.LOAD_DEFAULT
                            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            userAgentString = GenericHtmlPriceProvider.MOBILE_UA
                        }
                        true
                    }.getOrDefault(false)
                    if (!settingsOk) {
                        onLog?.invoke(PriceFetchLogEntry(step = "Reading page (WebView)", host = host, detail = "WebView init failed"))
                        cleanupAndResume(null)
                        return@suspendCancellableCoroutine
                    }
                    runCatching {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
                    }

                    var evaluateAttempt: (() -> Unit)? = null
                    val scrapeRunnable = Runnable { evaluateAttempt?.invoke() }

                    evaluateAttempt = {
                        if (!finished) {
                            pollCount++
                            val isFinalAttempt = pollCount >= 3
                            val evalStarted = runCatching {
                                webView.evaluateJavascript(EXTRACTION_JS) { rawJson ->
                                    if (finished) return@evaluateJavascript
                                    val currentWebUrl = runCatching { webView.url }.getOrNull() ?: safeUrl
                                    val base = parseJsResult(rawJson, currentWebUrl, platform)
                                    if (base?.price == null && !isFinalAttempt && customCssSelector.isBlank()) {
                                        mainHandler.postDelayed(scrapeRunnable, 1_300L)
                                        return@evaluateJavascript
                                    }
                                    if (customCssSelector.isBlank()) {
                                        cleanupAndResume(base)
                                    } else {
                                        val selStarted = runCatching {
                                            webView.evaluateJavascript(
                                                SmartPriceVerifier.buildSelectorExtractionJs(customCssSelector)
                                            ) { rawSel ->
                                                if (finished) return@evaluateJavascript
                                                val selUnquoted = runCatching { JSONObject("{\"v\":$rawSel}").optString("v") }.getOrDefault(rawSel.orEmpty())
                                                val selObj = runCatching { JSONObject(selUnquoted) }.getOrNull()
                                                val found = selObj?.optBoolean("found", false) == true
                                                val obsText = selObj?.optString("text", "").orEmpty()
                                                val selPrice = PriceParsingAndAlertRules.parsePriceText(selObj?.optString("price").orEmpty())
                                                val merged = when {
                                                    base != null && found -> base.copy(
                                                        price = selPrice ?: base.price,
                                                        observedText = obsText,
                                                        confidenceLabel = if (selPrice != null) "Verified" else base.confidenceLabel,
                                                        statusMessage = if (selPrice != null) "Captured from picked element" else base.statusMessage
                                                    )
                                                    found -> ExtractedProductMetadata(
                                                        resolvedUrl = currentWebUrl,
                                                        canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(currentWebUrl, platform),
                                                        canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(currentWebUrl, platform),
                                                        platform = platform,
                                                        title = GenericHtmlPriceProvider.fallbackTitleFromUrl(safeUrl, platform),
                                                        price = selPrice,
                                                        source = "css_selector",
                                                        statusMessage = if (selPrice != null) "Captured from picked element" else "Watched text updated",
                                                        confidenceLabel = if (selPrice != null) "Verified" else "Estimated",
                                                        observedText = obsText
                                                    )
                                                    else -> base
                                                }
                                                cleanupAndResume(merged)
                                            }
                                            true
                                        }.getOrDefault(false)
                                        if (!selStarted) cleanupAndResume(base)
                                    }
                                }
                                true
                            }.getOrDefault(false)
                            if (!evalStarted) {
                                onLog?.invoke(PriceFetchLogEntry(step = "Reading page (WebView)", host = host, detail = "JS eval skipped"))
                                cleanupAndResume(null)
                            }
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val reqUrl = request?.url?.toString().orEmpty()
                            if (reqUrl.startsWith("https://", true) || reqUrl.startsWith("http://", true)) {
                                val rewritten = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(reqUrl)
                                if (rewritten != reqUrl) {
                                    runCatching { view?.loadUrl(rewritten) }
                                    return true
                                }
                                return false
                            }
                            val fallback = GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(reqUrl)
                            if (!fallback.isNullOrBlank()) {
                                runCatching { view?.loadUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(fallback)) }
                            }
                            return true
                        }

                        @Suppress("DEPRECATION")
                        override fun shouldOverrideUrlLoading(view: WebView?, targetUrl: String?): Boolean {
                            val reqUrl = targetUrl.orEmpty()
                            if (reqUrl.startsWith("https://", true) || reqUrl.startsWith("http://", true)) {
                                val rewritten = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(reqUrl)
                                if (rewritten != reqUrl) {
                                    runCatching { view?.loadUrl(rewritten) }
                                    return true
                                }
                                return false
                            }
                            val fallback = GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(reqUrl)
                            if (!fallback.isNullOrBlank()) {
                                runCatching { view?.loadUrl(GenericHtmlPriceProvider.rewriteFlipkartDeepLink(fallback)) }
                            }
                            return true
                        }

                        override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                            if (finished) return
                            mainHandler.removeCallbacks(scrapeRunnable)
                            mainHandler.postDelayed(scrapeRunnable, 750L)
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            if (finished) return
                            if (request?.isForMainFrame == true) {
                                onLog?.invoke(PriceFetchLogEntry(step = "Reading page (WebView)", host = host, detail = "Load error ${error?.errorCode ?: ""}"))
                                cleanupAndResume(null)
                            }
                        }

                        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                val crashed = runCatching { detail?.didCrash() == true }.getOrDefault(true)
                                onLog?.invoke(
                                    PriceFetchLogEntry(
                                        step = "Reading page (WebView)",
                                        host = host,
                                        detail = if (crashed) "Renderer crashed safely" else "Renderer killed by OS"
                                    )
                                )
                            }
                            cleanupAndResume(null)
                            return true
                        }
                    }

                    mainHandler.postDelayed(scrapeRunnable, (timeoutMs - 600L).coerceAtLeast(2_200L))
                    runCatching { webView.loadUrl(safeUrl) }.onFailure { cleanupAndResume(null) }
                }
            }
        }
        onLog?.invoke(
            PriceFetchLogEntry(
                step = "Reading page (WebView)",
                host = host,
                detail = when {
                    result?.price != null -> "Price ${result.price} (${result.confidenceLabel})"
                    result != null -> "Loaded, no price visible"
                    else -> "Timed out after ${timeoutMs / 1000}s"
                }
            )
        )
        return result
    }

    private fun parseJsResult(rawJson: String?, fallbackUrl: String, fallbackPlatform: ShoppingPlatform): ExtractedProductMetadata? {
        if (rawJson.isNullOrBlank() || rawJson == "null") return null
        val unquoted = runCatching { JSONObject("{\"v\":$rawJson}").optString("v") }.getOrDefault(rawJson)
        val obj = runCatching { JSONObject(unquoted) }.getOrNull() ?: return null
        val finalUrl = obj.optString("url").ifBlank { fallbackUrl }
        val platform = PriceParsingAndAlertRules.detectPlatform(finalUrl).let {
            if (it == ShoppingPlatform.OTHER) fallbackPlatform else it
        }
        val canonicalUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(finalUrl, platform)
        val canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(canonicalUrl, platform)
        val price = PriceParsingAndAlertRules.parsePriceText(obj.optString("price"))
        val mrp = PriceParsingAndAlertRules.parsePriceText(obj.optString("mrp"))
            ?.takeIf { price == null || it > price }
        val title = obj.optString("title").trim()
            .replace(Regex("""\s*[:|\-]\s*(Amazon\.in|Flipkart\.com|Myntra|Croma|Reliance Digital|Tata CLiQ|AJIO|Meesho|JioMart).*$""", RegexOption.IGNORE_CASE), "")
            .ifBlank { GenericHtmlPriceProvider.fallbackTitleFromUrl(canonicalUrl, platform) }
            .take(160)
        val image = obj.optString("image").trim().takeIf { it.startsWith("http") }
        val inStock = obj.optBoolean("inStock", true)
        val confidence = obj.optString("confidence", if (price != null) "Verified" else "Estimated")
        val offerSnippet = obj.optString("offerText", "").trim()
        val offers = if (offerSnippet.isNotBlank()) {
            PriceDiscountEngine.extractOffersFromHtml(offerSnippet, platform, price, mrp)
        } else {
            emptyList()
        }
        return ExtractedProductMetadata(
            resolvedUrl = finalUrl,
            canonicalUrl = canonicalUrl,
            canonicalKey = canonicalKey,
            platform = platform,
            title = title,
            imageUrl = image,
            price = price,
            originalPrice = mrp,
            currencySymbol = "₹",
            inStock = inStock,
            source = "webview_js",
            statusMessage = if (price != null) "Verified via live page render" else "Page loaded, price unavailable",
            offers = offers,
            confidenceLabel = if (price != null) confidence else "Estimated"
        )
    }

    companion object {
        /**
         * Shared JS DOM extractor used both by HiddenWebViewPriceExtractor AND
         * the interactive "Verify in In-App Browser" sheet.
         * Targets store-specific buy-box selectors first and strictly skips EMI/exchange text.
         */
        val EXTRACTION_JS = """
            (function() {
              try {
                var emiRe = /(emi|\/\s*month|\/\s*mo\b|per\s*month|exchange|up\s*to\s*₹?\s*[\d,]+\s*off|bank\s*offer|cashback|instant\s*discount|save\s*extra)/i;
                function isNoise(el, txt) {
                  if (!txt) return true;
                  if (emiRe.test(txt)) return true;
                  var p = el ? el.parentElement : null;
                  if (p && p.innerText && p.innerText.length < 180 && emiRe.test(p.innerText)) return true;
                  return false;
                }
                function parseInr(str) {
                  if (!str) return '';
                  var m = str.replace(/,/g, '').match(/(\d+(?:\.\d{1,2})?)/);
                  if (!m) return '';
                  var n = parseFloat(m[1]);
                  return (n >= 10 && n <= 2500000) ? String(n) : '';
                }
                var price = '';
                var mrp = '';
                var confidence = 'Verified';

                // 1. JSON-LD check
                var scripts = document.querySelectorAll('script[type="application/ld+json"]');
                for (var i = 0; i < scripts.length; i++) {
                  try {
                    var j = JSON.parse(scripts[i].textContent || '{}');
                    var arr = Array.isArray(j) ? j : (j['@graph'] || [j]);
                    for (var k = 0; k < arr.length; k++) {
                      var item = arr[k];
                      if (item && String(item['@type'] || '').toLowerCase().indexOf('product') >= 0) {
                        var off = Array.isArray(item.offers) ? item.offers[0] : item.offers;
                        if (off && (off.price || off.lowPrice)) {
                          price = parseInr(String(off.price || off.lowPrice));
                          if (off.highPrice) mrp = parseInr(String(off.highPrice));
                          if (price) break;
                        }
                      }
                    }
                  } catch(e) {}
                  if (price) break;
                }

                // 1B. Meta tag prices (Open Graph & schema)
                if (!price) {
                  var metaSelectors = [
                    'meta[property="product:price:amount"]',
                    'meta[property="og:price:amount"]',
                    'meta[name="twitter:data1"]',
                    'meta[itemprop="price"]'
                  ];
                  for (var ms = 0; ms < metaSelectors.length; ms++) {
                    var mel = document.querySelector(metaSelectors[ms]);
                    if (mel) {
                      var mp = parseInr(mel.getAttribute('content') || '');
                      if (mp) { price = mp; break; }
                    }
                  }
                }

                // 2. Primary Buy-Box selectors across Indian stores
                if (!price) {
                  var priceSelectors = [
                    '#corePriceDisplay_desktop_feature_div .priceToPay .a-price-whole',
                    '#corePrice_feature_div .priceToPay .a-price-whole',
                    '.apexPriceToPay .a-offscreen',
                    '.priceToPay .a-offscreen',
                    '#priceblock_ourprice', '#priceblock_dealprice',
                    '.Nx9bqj.CxhGGd', '.Nx9bqj', '._30jeq3._16Jk6d', '._30jeq3',
                    '.pdp-price strong', '.pdp-price',
                    '#pdp-product-price', '.pdpPrice .amount', '.new-price .amount',
                    '.pdp__offerPrice', '[data-testid="offer-price"]',
                    '.ProductDetailsMainCard__price h3', '.prod-sp', '#final_price',
                    '[itemprop="price"]'
                  ];
                  for (var s = 0; s < priceSelectors.length; s++) {
                    var el = document.querySelector(priceSelectors[s]);
                    if (el) {
                      var raw = el.getAttribute('content') || el.innerText || el.textContent || '';
                      if (!isNoise(el, raw)) {
                        var parsed = parseInr(raw);
                        if (parsed) { price = parsed; break; }
                      }
                    }
                  }
                }

                // 3. MRP selectors
                if (!mrp) {
                  var mrpSelectors = [
                    '#corePriceDisplay_desktop_feature_div .basisPrice .a-offscreen',
                    '.basisPrice .a-offscreen',
                    '.yRaY8j.A6+E6v', '.yRaY8j', '._3I9_wc._2p6lqe', '._3I9_wc',
                    '.pdp-mrp s', '.pdp-mrp', '.old-price', '.pdp__mrpPrice', '.prod-cp'
                  ];
                  for (var m = 0; m < mrpSelectors.length; m++) {
                    var mel = document.querySelector(mrpSelectors[m]);
                    if (mel) {
                      var mp = parseInr(mel.innerText || mel.textContent || '');
                      if (mp && (!price || parseFloat(mp) > parseFloat(price))) { mrp = mp; break; }
                    }
                  }
                }

                // 4. Filtered fallback scan
                if (!price) {
                  confidence = 'Estimated';
                  var bodyTxt = (document.body && document.body.innerText) ? document.body.innerText : '';
                  var lines = bodyTxt.split(/\n+/);
                  for (var l = 0; l < lines.length; l++) {
                    var line = lines[l].trim();
                    if (line.indexOf('₹') >= 0 && line.length < 90 && !emiRe.test(line)) {
                      var lp = parseInr(line.substring(line.indexOf('₹')));
                      if (lp && parseFloat(lp) >= 49) { price = lp; break; }
                    }
                  }
                }

                var ogTitle = document.querySelector('meta[property="og:title"]');
                var h1 = document.querySelector('h1');
                var title = (document.querySelector('#productTitle') && document.querySelector('#productTitle').innerText)
                  || (h1 && h1.innerText && h1.innerText.trim().length > 6 ? h1.innerText.trim() : '')
                  || (ogTitle ? ogTitle.getAttribute('content') : '')
                  || document.title || '';

                var ogImg = document.querySelector('meta[property="og:image"]');
                var heroImg = document.querySelector('#landingImage, img._396cs4, img.DByuf4, img.image-grid-image, .pdp-image img');
                var image = (ogImg ? ogImg.getAttribute('content') : '') || (heroImg ? (heroImg.src || '') : '');

                var allTxt = ((document.body && document.body.innerText) ? document.body.innerText : '').toLowerCase();
                var inStock = !(
                  allTxt.indexOf('currently unavailable') >= 0 ||
                  allTxt.indexOf('out of stock') >= 0 ||
                  allTxt.indexOf('sold out') >= 0 ||
                  allTxt.indexOf('notify me when available') >= 0
                );

                // Collect brief visible bank/coupon offer snippet
                var offerLines = [];
                var bodyLines = ((document.body && document.body.innerText) ? document.body.innerText : '').split(/\n+/);
                for (var o = 0; o < bodyLines.length && offerLines.length < 6; o++) {
                  var ol = bodyLines[o].trim();
                  if (ol.length >= 12 && ol.length <= 140 && /(bank offer|instant discount|coupon|cashback|no cost emi|hdfc|icici|sbi|axis)/i.test(ol)) {
                    offerLines.push(ol);
                  }
                }

                return JSON.stringify({
                  url: location.href,
                  title: title.trim(),
                  image: image,
                  price: price,
                  mrp: mrp,
                  inStock: inStock,
                  confidence: confidence,
                  offerText: offerLines.join(' | ')
                });
              } catch (e) {
                return JSON.stringify({ url: location.href, title: document.title || '', price: '', inStock: true, confidence: 'Estimated' });
              }
            })();
        """.trimIndent()
    }
}

class PriceProviderRouter(
    private val appContext: Context,
    private val httpClient: OkHttpClient = GenericHtmlPriceProvider.defaultHttpClient()
) {
    private val httpProvider = GenericHtmlPriceProvider(httpClient)
    private val webViewExtractor = HiddenWebViewPriceExtractor(appContext)
    private val metadataCache = InMemoryLruCache<String, ExtractedProductMetadata>(
        maxEntries = 96,
        defaultTtlMs = 5 * 60_000L
    )
    private val storeCircuitBreaker = SourceCircuitBreaker(
        failureThreshold = 3,
        baseCooldownMs = 25_000L,
        maxCooldownMs = 5 * 60_000L
    )

    /**
     * Deterministic, timeout-bounded fetch pipeline (12s max per step):
     * 0) Instant title/price extraction from shared text (Amazon/Flipkart)
     * 1) Resolve short links (up to 5 redirects via OkHttp)
     * 2a) OkHttp mobile-browser GET (Accept-Language: en-IN) -> JSON-LD, OG, meta tags, buy-box
     * 2b) Hidden WebView JS fallback (up to 8s) -> JSON-LD, meta tags, visible ₹ price
     * 2c) On failure, preserve shared-text title/price and return detailed log + editable fallback message.
     */
    suspend fun resolveAndFetch(
        rawInput: String,
        previousKnownPrice: Double? = null,
        allowWebViewFallback: Boolean = true,
        forceRefresh: Boolean = false,
        customCssSelector: String = "",
        watchTextEnabled: Boolean = false,
        onProgress: ((String) -> Unit)? = null
    ): ExtractedProductMetadata? {
        val logs = mutableListOf<PriceFetchLogEntry>()
        val sharedHint = SharedProductTextParser.parseSharedText(rawInput)
        val extractedUrl = sharedHint?.url ?: PriceParsingAndAlertRules.extractFirstUrl(rawInput) ?: return null
        val initialPlatform = PriceParsingAndAlertRules.detectPlatform(extractedUrl)
        val initialCanonical = PriceParsingAndAlertRules.normalizeCanonicalUrl(extractedUrl, initialPlatform)

        if (!forceRefresh && customCssSelector.isBlank() && !watchTextEnabled) {
            metadataCache.get(initialCanonical)?.let { cached ->
                if (!PriceParsingAndAlertRules.isPriceSanityOutlier(cached.price, previousKnownPrice)) {
                    onProgress?.invoke("Found title and price")
                    return cached.copy(
                        statusMessage = "${cached.statusMessage} (cached)",
                        fetchLogs = cached.fetchLogs + PriceFetchLogEntry("Cache", SharedProductTextParser.hostOf(initialCanonical), 200, "Hit")
                    )
                }
            }
        }

        // Step 1: Rewrite Flipkart /dl/ mirror links & resolve short links (amzn.in, fkrt.it, etc.) up to 5 redirects
        onProgress?.invoke("Resolving link")
        val rewrittenUrl = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(extractedUrl)
        val needsResolve = rewrittenUrl.contains("dl.flipkart.com", true) ||
            rewrittenUrl.contains("amzn.in", true) ||
            rewrittenUrl.contains("amzn.to", true) ||
            rewrittenUrl.contains("fkrt.", true) ||
            rewrittenUrl.contains("fktr.", true) ||
            rewrittenUrl.contains("a.co/", true) ||
            rewrittenUrl.contains("myntr.it", true) ||
            rewrittenUrl.contains("msho.in", true) ||
            rewrittenUrl.contains("bit.ly", true) ||
            rewrittenUrl.contains("tinyurl", true)

        if (rewrittenUrl != extractedUrl) {
            logs += PriceFetchLogEntry(
                step = "Resolving link",
                host = SharedProductTextParser.hostOf(extractedUrl),
                httpCode = null,
                detail = "Direct web link -> ${SharedProductTextParser.hostOf(rewrittenUrl)}"
            )
        }

        val resolvedUrl = if (needsResolve) {
            val furthestUrl = java.util.concurrent.atomic.AtomicReference(rewrittenUrl)
            withTimeoutOrNull(GenericHtmlPriceProvider.RESOLVE_TOTAL_TIMEOUT_MS) {
                withContext(Dispatchers.IO) {
                    val result = GenericHtmlPriceProvider.resolveShortLink(
                        startUrl = rewrittenUrl,
                        baseClient = httpClient,
                        maxRedirects = GenericHtmlPriceProvider.MAX_REDIRECT_HOPS,
                        onLog = { entry -> logs += entry }
                    ).first
                    furthestUrl.set(result)
                    result
                }
            } ?: run {
                logs += PriceFetchLogEntry("Resolving link", SharedProductTextParser.hostOf(rewrittenUrl), null, "Timed out (8s)")
                furthestUrl.get()
            }
        } else {
            if (rewrittenUrl == extractedUrl) {
                logs += PriceFetchLogEntry("Resolving link", SharedProductTextParser.hostOf(extractedUrl), null, "Direct link")
            }
            rewrittenUrl
        }

        val resolvedInitialPlatform = PriceParsingAndAlertRules.detectPlatform(resolvedUrl).let {
            if (it == ShoppingPlatform.OTHER) initialPlatform else it
        }
        val resolvedCanonical = PriceParsingAndAlertRules.normalizeCanonicalUrl(resolvedUrl, resolvedInitialPlatform)

        if (storeCircuitBreaker.isOpen(resolvedInitialPlatform.name) && !forceRefresh) {
            val rem = storeCircuitBreaker.remainingCooldownSec(resolvedInitialPlatform.name)
            logs += PriceFetchLogEntry("Reading page", SharedProductTextParser.hostOf(resolvedCanonical), null, "Cooldown ${rem}s")
            return ExtractedProductMetadata(
                resolvedUrl = resolvedUrl,
                canonicalUrl = resolvedCanonical,
                canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(resolvedCanonical, resolvedInitialPlatform),
                platform = resolvedInitialPlatform,
                title = sharedHint?.title ?: GenericHtmlPriceProvider.fallbackTitleFromUrl(resolvedCanonical, resolvedInitialPlatform),
                price = sharedHint?.price,
                source = "circuit_open",
                statusMessage = FAILURE_USER_MESSAGE,
                confidenceLabel = "Estimated",
                fetchLogs = logs.toList(),
                fetchFailed = sharedHint?.price == null
            )
        }

        // If user pinned a custom CSS selector or text watch, prefer WebView selector extraction first
        if (allowWebViewFallback && (customCssSelector.isNotBlank() || watchTextEnabled)) {
            onProgress?.invoke("Checking live view")
            val selMeta = withTimeoutOrNull(GenericHtmlPriceProvider.WEBVIEW_TIMEOUT_MS + 1_500L) {
                runCatching {
                    webViewExtractor.extract(
                        url = resolvedUrl,
                        platform = resolvedInitialPlatform,
                        timeoutMs = GenericHtmlPriceProvider.WEBVIEW_TIMEOUT_MS,
                        customCssSelector = customCssSelector,
                        onLog = { logs += it }
                    )
                }.getOrNull()
            }
            if (selMeta != null && (selMeta.price != null || selMeta.observedText.isNotBlank())) {
                storeCircuitBreaker.recordSuccess(selMeta.platform.name)
                if (selMeta.price != null) onProgress?.invoke("Found title and price")
                return selMeta.copy(fetchLogs = logs.toList(), fetchFailed = selMeta.price == null)
            }
        }

        // Step 2a: OkHttp mobile-browser GET (8s cap)
        onProgress?.invoke("Reading page")
        val httpMeta = withTimeoutOrNull(GenericHtmlPriceProvider.HTTP_STEP_TIMEOUT_MS) {
            runCatching {
                httpProvider.fetchWithLog(resolvedUrl, resolvedInitialPlatform) { logs += it }
            }.getOrNull()
        } ?: run {
            if (logs.none { it.step == "Reading page" }) {
                logs += PriceFetchLogEntry("Reading page", SharedProductTextParser.hostOf(resolvedUrl), null, "Timed out (8s)")
            }
            null
        }
        val resolvedTarget = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(
            httpMeta?.canonicalUrl ?: httpMeta?.resolvedUrl ?: resolvedCanonical
        )
        val resolvedPlatform = httpMeta?.platform ?: resolvedInitialPlatform

        if (httpMeta != null &&
            httpMeta.price != null &&
            !PriceParsingAndAlertRules.isPriceSanityOutlier(httpMeta.price, previousKnownPrice) &&
            httpMeta.confidenceLabel == "Verified"
        ) {
            storeCircuitBreaker.recordSuccess(resolvedPlatform.name)
            val enriched = applySharedTitleFallback(httpMeta, sharedHint).copy(
                fetchLogs = logs.toList(),
                fetchFailed = false
            )
            metadataCache.put(initialCanonical, enriched)
            metadataCache.put(resolvedCanonical, enriched)
            onProgress?.invoke("Found title and price")
            return enriched
        }

        // Step 2b: Hidden WebView JS fallback (up to 7s, hard capped at 8.5s)
        val webMeta = if (allowWebViewFallback) {
            onProgress?.invoke("Checking live view")
            withTimeoutOrNull(GenericHtmlPriceProvider.WEBVIEW_TIMEOUT_MS + 1_500L) {
                runCatching {
                    webViewExtractor.extract(
                        url = resolvedTarget,
                        platform = resolvedPlatform,
                        timeoutMs = GenericHtmlPriceProvider.WEBVIEW_TIMEOUT_MS,
                        customCssSelector = customCssSelector,
                        onLog = { logs += it }
                    )
                }.getOrNull()
            }
        } else {
            null
        }

        val candidate = chooseBestCandidate(httpMeta, webMeta, previousKnownPrice)
        if (candidate?.price != null && PriceParsingAndAlertRules.isPriceSanityOutlier(candidate.price, previousKnownPrice)) {
            return applySharedTitleFallback(candidate, sharedHint).copy(
                price = sharedHint?.price,
                confidenceLabel = "Estimated",
                statusMessage = FAILURE_USER_MESSAGE,
                fetchLogs = logs.toList(),
                fetchFailed = sharedHint?.price == null
            )
        }

        if (candidate != null) {
            val merged = applySharedTitleFallback(candidate, sharedHint)
            val finalPrice = merged.price ?: sharedHint?.price
            val failed = finalPrice == null
            val result = merged.copy(
                price = finalPrice,
                confidenceLabel = if (merged.price != null) merged.confidenceLabel else "Estimated",
                statusMessage = if (failed) FAILURE_USER_MESSAGE else merged.statusMessage,
                fetchLogs = logs.toList(),
                fetchFailed = failed
            )
            if (!failed) {
                storeCircuitBreaker.recordSuccess(resolvedPlatform.name)
                metadataCache.put(initialCanonical, result)
                metadataCache.put(resolvedCanonical, result)
                onProgress?.invoke("Found title and price")
            }
            return result
        }

        // Step 2c: Both failed — preserve shared-text title and price if available
        storeCircuitBreaker.recordFailure(resolvedInitialPlatform.name, "Both HTTP and WebView failed")
        return ExtractedProductMetadata(
            resolvedUrl = resolvedUrl,
            canonicalUrl = resolvedCanonical,
            canonicalKey = PriceParsingAndAlertRules.extractCanonicalProductKey(resolvedCanonical, resolvedInitialPlatform),
            platform = resolvedInitialPlatform,
            title = sharedHint?.title ?: GenericHtmlPriceProvider.fallbackTitleFromUrl(resolvedCanonical, resolvedInitialPlatform),
            price = sharedHint?.price,
            source = if (sharedHint?.title != null) "shared_text_fallback" else "unresolved",
            statusMessage = FAILURE_USER_MESSAGE,
            confidenceLabel = "Estimated",
            fetchLogs = logs.toList(),
            fetchFailed = sharedHint?.price == null
        )
    }

    private fun applySharedTitleFallback(
        meta: ExtractedProductMetadata,
        hint: SharedProductHint?
    ): ExtractedProductMetadata {
        if (hint == null) return meta
        val looksGeneric = meta.title.isBlank() ||
            meta.title.endsWith(" Product") ||
            meta.title.equals("Amazon.in", ignoreCase = true) ||
            meta.title.equals("Flipkart.com", ignoreCase = true) ||
            meta.title.length < 6
        return if (looksGeneric && !hint.title.isNullOrBlank()) {
            meta.copy(title = hint.title)
        } else {
            meta
        }
    }

    companion object {
        const val FAILURE_USER_MESSAGE = "Couldn't read the price automatically. Enter the current price or tap Open page"
    }

    private fun chooseBestCandidate(
        httpMeta: ExtractedProductMetadata?,
        webMeta: ExtractedProductMetadata?,
        previousKnownPrice: Double?
    ): ExtractedProductMetadata? {
        if (httpMeta == null) return webMeta
        if (webMeta == null) return httpMeta

        val httpOk = httpMeta.price != null && !PriceParsingAndAlertRules.isPriceSanityOutlier(httpMeta.price, previousKnownPrice)
        val webOk = webMeta.price != null && !PriceParsingAndAlertRules.isPriceSanityOutlier(webMeta.price, previousKnownPrice)

        val bestPrice = when {
            webOk && (webMeta.confidenceLabel == "Verified" || !httpOk || httpMeta.confidenceLabel != "Verified") -> webMeta.price
            httpOk -> httpMeta.price
            else -> webMeta.price ?: httpMeta.price
        }
        val bestConfidence = when {
            webOk && webMeta.confidenceLabel == "Verified" -> "Verified"
            httpOk && httpMeta.confidenceLabel == "Verified" -> "Verified"
            else -> "Estimated"
        }
        val bestTitle = listOf(webMeta.title, httpMeta.title)
            .firstOrNull { it.length >= 6 && !it.endsWith("Product") }
            ?: httpMeta.title

        return httpMeta.copy(
            resolvedUrl = webMeta.resolvedUrl.ifBlank { httpMeta.resolvedUrl },
            canonicalUrl = webMeta.canonicalUrl.ifBlank { httpMeta.canonicalUrl },
            canonicalKey = webMeta.canonicalKey.ifBlank { httpMeta.canonicalKey },
            platform = if (webMeta.platform != ShoppingPlatform.OTHER) webMeta.platform else httpMeta.platform,
            title = bestTitle,
            imageUrl = webMeta.imageUrl ?: httpMeta.imageUrl,
            price = bestPrice,
            originalPrice = webMeta.originalPrice ?: httpMeta.originalPrice,
            inStock = webMeta.inStock && httpMeta.inStock,
            source = if (webOk) webMeta.source else httpMeta.source,
            statusMessage = if (bestPrice != null) {
                if (bestConfidence == "Verified") "Verified price" else "Estimated — verify on store"
            } else {
                webMeta.statusMessage.ifBlank { httpMeta.statusMessage }
            },
            offers = (httpMeta.offers + webMeta.offers).distinctBy { it.title.lowercase(Locale.US) }.take(8),
            confidenceLabel = bestConfidence
        )
    }

    fun buildStoreSearchUrl(query: String, platform: ShoppingPlatform): String {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return when (platform) {
            ShoppingPlatform.AMAZON -> "https://www.amazon.in/s?k=$q"
            ShoppingPlatform.FLIPKART -> "https://www.flipkart.com/search?q=$q"
            ShoppingPlatform.MYNTRA -> "https://www.myntra.com/${q.replace("+", "-")}"
            ShoppingPlatform.CROMA -> "https://www.croma.com/searchB?q=$q%3Arelevance"
            ShoppingPlatform.RELIANCE_DIGITAL -> "https://www.reliancedigital.in/search?q=$q:relevance"
            ShoppingPlatform.TATA_CLIQ -> "https://www.tatacliq.com/search/?searchCategory=all&text=$q"
            ShoppingPlatform.MEESHO -> "https://www.meesho.com/search?q=$q"
            ShoppingPlatform.AJIO -> "https://www.ajio.com/search/?text=$q"
            ShoppingPlatform.JIOMART -> "https://www.jiomart.com/search/$q"
            ShoppingPlatform.OTHER -> "https://www.google.com/search?q=$q+india+price"
        }
    }

    /**
     * Real multi-store search across Indian stores with variant hint extraction.
     */
    suspend fun searchLiveDeals(
        query: String,
        platforms: List<ShoppingPlatform> = listOf(ShoppingPlatform.AMAZON, ShoppingPlatform.FLIPKART)
    ): List<StoreDealResult> = coroutineScope {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@coroutineScope emptyList()
        platforms.distinct().map { platform ->
            async(Dispatchers.IO) {
                runCatching { searchSingleStore(cleanQuery, platform) }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    /**
     * Real Cross-Store Compare across Amazon, Flipkart, Croma, Reliance Digital, Tata CLiQ, and Myntra.
     * Returns one side-by-side comparison row per store (with live parsed price if available + 1-tap open/track).
     */
    suspend fun compareAcrossStores(
        query: String,
        stores: List<ShoppingPlatform> = ShoppingPlatform.compareStores
    ): List<CrossStoreCompareItem> = coroutineScope {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@coroutineScope emptyList()
        stores.distinct().map { store ->
            async(Dispatchers.IO) {
                val searchUrl = buildStoreSearchUrl(cleanQuery, store)
                val hits = runCatching { searchSingleStore(cleanQuery, store) }.getOrDefault(emptyList())
                val best = hits.firstOrNull { it.currentPrice != null } ?: hits.firstOrNull()
                if (best != null) {
                    CrossStoreCompareItem(
                        platform = store,
                        title = best.title,
                        price = best.currentPrice,
                        originalPrice = best.originalPrice,
                        imageUrl = best.imageUrl,
                        productUrl = best.url,
                        searchUrl = searchUrl,
                        variantHints = best.variantHints.ifEmpty { PriceParsingAndAlertRules.extractVariantHints(best.title) },
                        statusText = if (best.currentPrice != null) "Live listing found" else "Listing found — open to check price"
                    )
                } else {
                    CrossStoreCompareItem(
                        platform = store,
                        title = cleanQuery,
                        price = null,
                        originalPrice = null,
                        imageUrl = null,
                        productUrl = null,
                        searchUrl = searchUrl,
                        variantHints = PriceParsingAndAlertRules.extractVariantHints(cleanQuery),
                        statusText = "Open ${store.displayName} search to compare"
                    )
                }
            }
        }.awaitAll().sortedWith(compareBy<CrossStoreCompareItem> { it.price == null }.thenBy { it.price ?: Double.MAX_VALUE })
    }

    private fun searchSingleStore(query: String, platform: ShoppingPlatform): List<StoreDealResult> {
        val url = buildStoreSearchUrl(query, platform)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", GenericHtmlPriceProvider.MOBILE_UA)
            .header("Accept-Language", "en-IN,en;q=0.9")
            .build()
        val resp = runCatching { httpClient.newCall(req).execute() }.getOrNull() ?: return emptyList()
        val html = resp.use { if (it.isSuccessful) it.body?.string().orEmpty() else "" }
        if (html.length < 400) return emptyList()

        return when (platform) {
            ShoppingPlatform.AMAZON -> parseAmazonSearchHtml(html)
            ShoppingPlatform.FLIPKART -> parseFlipkartSearchHtml(html)
            else -> parseGenericStoreSearchHtml(html, platform, url)
        }
    }

    private fun parseAmazonSearchHtml(html: String): List<StoreDealResult> {
        val results = mutableListOf<StoreDealResult>()
        val asinRegex = Regex("""data-asin=["']([A-Z0-9]{10})["']""")
        val seen = HashSet<String>()
        for (match in asinRegex.findAll(html)) {
            val asin = match.groupValues.getOrNull(1).orEmpty()
            if (asin.isBlank() || !seen.add(asin)) continue
            val chunk = html.substring(match.range.first, min(html.length, match.range.first + 5500))
            val title = Regex("""<span class=["']a-size-(?:base-plus|medium|base)[^"']*["'][^>]*>([^<]{8,180})</span>""")
                .find(chunk)?.groupValues?.getOrNull(1)?.trim()
                ?: Regex("""<h2[^>]*>[\s\S]{0,200}?<span[^>]*>([^<]{8,180})</span>""")
                    .find(chunk)?.groupValues?.getOrNull(1)?.trim()
                ?: continue
            val price = Regex("""class=["']a-price-whole["'][^>]*>([\d,]+)</span>""")
                .find(chunk)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            val mrp = Regex("""class=["']a-price a-text-price["'][\s\S]{0,160}?₹([\d,]+)""")
                .find(chunk)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            val img = Regex("""src=["'](https://m\.media-amazon\.com/images/I/[^"']+)["']""")
                .find(chunk)?.groupValues?.getOrNull(1)
            val discountPct = if (price != null && mrp != null && mrp > price) {
                (((mrp - price) / mrp) * 100.0).toInt()
            } else 0
            results += StoreDealResult(
                id = "amz_$asin",
                platform = ShoppingPlatform.AMAZON,
                title = title.replace("&amp;", "&").replace("&#39;", "'"),
                url = "https://www.amazon.in/dp/$asin",
                imageUrl = img,
                currentPrice = price,
                originalPrice = mrp,
                badge = if (discountPct >= 10) "$discountPct% OFF" else "Amazon.in",
                variantHints = PriceParsingAndAlertRules.extractVariantHints(title)
            )
            if (results.size >= 8) break
        }
        return results
    }

    private fun parseFlipkartSearchHtml(html: String): List<StoreDealResult> {
        val results = mutableListOf<StoreDealResult>()
        val linkRegex = Regex("""href=["'](/[^"']+/p/itm[^"']+)["']""")
        val seen = HashSet<String>()
        for (match in linkRegex.findAll(html)) {
            val rel = match.groupValues.getOrNull(1).orEmpty()
            val fullUrl = PriceParsingAndAlertRules.normalizeCanonicalUrl(
                "https://www.flipkart.com$rel",
                ShoppingPlatform.FLIPKART
            )
            val key = PriceParsingAndAlertRules.extractCanonicalProductKey(fullUrl, ShoppingPlatform.FLIPKART)
            if (!seen.add(key)) continue
            val start = max(0, match.range.first - 200)
            val end = min(html.length, match.range.last + 2600)
            val chunk = html.substring(start, end)
            val title = Regex("""title=["']([^"']{8,160})["']""").find(chunk)?.groupValues?.getOrNull(1)
                ?: Regex("""class=["'][^"']*(?:KzDlHZ|wjcEIp|_4rR01T)[^"']*["'][^>]*>([^<]{8,160})<""")
                    .find(chunk)?.groupValues?.getOrNull(1)
                ?: continue
            val price = Regex("""₹\s*([\d,]{2,9})""").find(chunk)?.groupValues?.getOrNull(1)
                ?.let { PriceParsingAndAlertRules.parsePriceText(it) }
            val img = Regex("""src=["'](https://rukminim[^"']+)["']""").find(chunk)?.groupValues?.getOrNull(1)
            results += StoreDealResult(
                id = "fk_${key.hashCode()}",
                platform = ShoppingPlatform.FLIPKART,
                title = title.replace("&amp;", "&"),
                url = fullUrl,
                imageUrl = img,
                currentPrice = price,
                badge = "Flipkart",
                variantHints = PriceParsingAndAlertRules.extractVariantHints(title)
            )
            if (results.size >= 8) break
        }
        return results
    }

    private fun parseGenericStoreSearchHtml(
        html: String,
        platform: ShoppingPlatform,
        fallbackSearchUrl: String
    ): List<StoreDealResult> {
        val results = mutableListOf<StoreDealResult>()
        val scriptRegex = Regex(
            """<script[^>]*type=["']application/ld\+json["'][^>]*>(.*?)</script>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        for (match in scriptRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1)?.trim().orEmpty()
            runCatching {
                val obj = JSONObject(raw)
                val items = obj.optJSONArray("itemListElement") ?: return@runCatching
                for (i in 0 until min(items.length(), 6)) {
                    val item = items.optJSONObject(i)?.optJSONObject("item") ?: items.optJSONObject(i) ?: continue
                    val title = item.optString("name").takeIf { it.length >= 6 } ?: continue
                    val link = item.optString("url").takeIf { it.startsWith("http") } ?: fallbackSearchUrl
                    val offer = item.optJSONObject("offers")
                    val price = PriceParsingAndAlertRules.parsePriceText(offer?.optString("price"))
                    val img = item.optString("image").takeIf { it.startsWith("http") }
                    results += StoreDealResult(
                        id = "${platform.name.lowercase(Locale.US)}_$i",
                        platform = platform,
                        title = title,
                        url = PriceParsingAndAlertRules.normalizeCanonicalUrl(link, platform),
                        imageUrl = img,
                        currentPrice = price,
                        badge = platform.displayName,
                        variantHints = PriceParsingAndAlertRules.extractVariantHints(title)
                    )
                }
            }
            if (results.isNotEmpty()) break
        }
        return results
    }
}
