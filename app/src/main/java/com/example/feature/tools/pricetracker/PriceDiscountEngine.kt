package com.example.feature.tools.pricetracker

import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class OfferType(val label: String) {
    COUPON("Coupon"),
    BANK("Bank Offer"),
    CASHBACK("Cashback"),
    NO_COST_EMI("No-Cost EMI"),
    INSTANT_DISCOUNT("Instant Discount"),
    EXCHANGE("Exchange")
}

data class ProductOffer(
    val id: String,
    val type: OfferType,
    val title: String,
    val description: String,
    val couponCode: String? = null,
    val discountPercent: Double? = null,
    val flatDiscount: Double? = null,
    val minSpend: Double? = null,
    val maxDiscount: Double? = null,
    val source: String = "store_page",
    val verifiedOnPage: Boolean = true
)

data class EffectiveDiscountResult(
    val basePrice: Double,
    val appliedOffers: List<ProductOffer>,
    val totalSavings: Double,
    val effectivePrice: Double,
    val effectiveDiscountPct: Int
)

/**
 * Full Indian Effective Payable Price Calculator breakdown:
 * Original MRP -> Sale Price -> Coupon -> Bank Instant Discount (with max cap) ->
 * Exchange / No-Cost EMI -> Cashback -> Final Payable Price.
 */
data class EffectivePriceInput(
    val mrp: Double,
    val salePrice: Double,
    val couponValue: Double = 0.0,
    val couponIsPercent: Boolean = true,
    val bankDiscountPct: Double = 0.0,
    val bankMaxCap: Double = 0.0,
    val exchangeOrEmiDeduction: Double = 0.0,
    val cashbackAmount: Double = 0.0
)

data class EffectivePriceBreakdown(
    val mrp: Double,
    val salePrice: Double,
    val baseStoreSavings: Double,
    val couponSavings: Double,
    val bankSavings: Double,
    val exchangeOrEmiSavings: Double,
    val cashbackSavings: Double,
    val totalExtraSavings: Double,
    val totalCombinedSavings: Double,
    val finalPayablePrice: Double,
    val effectiveDiscountPct: Int
)

enum class BuyScoreRating(val badgeText: String) {
    GREAT_BUY("Great Price — Buy Now"),
    FAIR_PRICE("Fair Price"),
    OVERPRICED_WAIT("Overpriced — Wait")
}

data class BuyScoreAssessment(
    val rating: BuyScoreRating,
    val score: Int, // 0..100
    val reason: String
)

object PriceDiscountEngine {

    fun calculateEffectivePrice(input: EffectivePriceInput): EffectivePriceBreakdown {
        val sale = input.salePrice.coerceAtLeast(0.0)
        val mrp = max(input.mrp.coerceAtLeast(0.0), sale)
        val baseStoreSavings = (mrp - sale).coerceAtLeast(0.0)

        val couponSavings = when {
            sale <= 0.0 || input.couponValue <= 0.0 -> 0.0
            input.couponIsPercent -> (sale * (input.couponValue.coerceIn(0.0, 95.0) / 100.0))
            else -> input.couponValue.coerceAtMost(sale)
        }
        val afterCoupon = (sale - couponSavings).coerceAtLeast(0.0)

        val rawBank = if (input.bankDiscountPct > 0.0 && afterCoupon > 0.0) {
            afterCoupon * (input.bankDiscountPct.coerceIn(0.0, 95.0) / 100.0)
        } else 0.0
        val bankSavings = if (input.bankMaxCap > 0.0) min(rawBank, input.bankMaxCap) else rawBank
        val afterBank = (afterCoupon - bankSavings).coerceAtLeast(0.0)

        val exchangeSavings = input.exchangeOrEmiDeduction.coerceAtLeast(0.0).coerceAtMost(afterBank)
        val afterExchange = (afterBank - exchangeSavings).coerceAtLeast(0.0)

        val cashbackSavings = input.cashbackAmount.coerceAtLeast(0.0).coerceAtMost(afterExchange)
        val finalPayable = (afterExchange - cashbackSavings).coerceAtLeast(0.0)

        val totalExtra = couponSavings + bankSavings + exchangeSavings + cashbackSavings
        val totalCombined = baseStoreSavings + totalExtra
        val referenceBase = if (mrp > 0.0) mrp else sale
        val effectivePct = if (referenceBase > 0.0) {
            ((totalCombined / referenceBase) * 100.0).roundToInt().coerceIn(0, 99)
        } else 0

        return EffectivePriceBreakdown(
            mrp = mrp,
            salePrice = sale,
            baseStoreSavings = baseStoreSavings,
            couponSavings = couponSavings,
            bankSavings = bankSavings,
            exchangeOrEmiSavings = exchangeSavings,
            cashbackSavings = cashbackSavings,
            totalExtraSavings = totalExtra,
            totalCombinedSavings = totalCombined,
            finalPayablePrice = finalPayable,
            effectiveDiscountPct = effectivePct
        )
    }

    /**
     * Computes a Smart Buy Meter recommendation from tracked price history + MRP discount.
     */
    fun computeBuyScore(
        currentPrice: Double?,
        lowestPrice: Double?,
        averagePrice: Double?,
        highestPrice: Double?,
        originalPrice: Double?
    ): BuyScoreAssessment {
        if (currentPrice == null || currentPrice <= 0.0) {
            return BuyScoreAssessment(
                rating = BuyScoreRating.FAIR_PRICE,
                score = 50,
                reason = "Check live store price to calculate buy timing"
            )
        }
        val low = lowestPrice ?: currentPrice
        val high = highestPrice ?: currentPrice
        val avg = averagePrice ?: currentPrice
        val mrpDropPct = if (originalPrice != null && originalPrice > currentPrice) {
            (((originalPrice - currentPrice) / originalPrice) * 100.0).roundToInt()
        } else 0

        val rangeSpan = (high - low).coerceAtLeast(0.0)
        if (rangeSpan < 1.0) {
            return when {
                mrpDropPct >= 30 -> BuyScoreAssessment(
                    rating = BuyScoreRating.GREAT_BUY,
                    score = 84,
                    reason = "$mrpDropPct% below MRP — strong initial deal"
                )
                mrpDropPct >= 12 -> BuyScoreAssessment(
                    rating = BuyScoreRating.FAIR_PRICE,
                    score = 64,
                    reason = "$mrpDropPct% off MRP — track longer for trend history"
                )
                else -> BuyScoreAssessment(
                    rating = BuyScoreRating.FAIR_PRICE,
                    score = 55,
                    reason = "Price stable so far — keep tracking for drops"
                )
            }
        }

        // Position within [low..high]: 0.0 = at lowest, 1.0 = at highest
        val position = ((currentPrice - low) / rangeSpan).coerceIn(0.0, 1.0)
        val vsAvgPct = if (avg > 0.0) (((avg - currentPrice) / avg) * 100.0).roundToInt() else 0
        val score = ((1.0 - position) * 80.0 + min(20, mrpDropPct / 2)).roundToInt().coerceIn(5, 99)

        return when {
            position <= 0.22 || currentPrice <= low * 1.03 || vsAvgPct >= 8 -> {
                val msg = when {
                    currentPrice <= low * 1.01 -> "At tracked all-time low!"
                    vsAvgPct >= 5 -> "$vsAvgPct% below tracked average"
                    else -> "Near tracked lowest price"
                }
                BuyScoreAssessment(BuyScoreRating.GREAT_BUY, max(score, 78), msg)
            }
            position <= 0.65 -> {
                val msg = if (vsAvgPct >= 0) "Close to average tracked price" else "${-vsAvgPct}% above tracked average"
                BuyScoreAssessment(BuyScoreRating.FAIR_PRICE, score.coerceIn(45, 74), msg)
            }
            else -> {
                val aboveLowPct = if (low > 0.0) (((currentPrice - low) / low) * 100.0).roundToInt() else 0
                BuyScoreAssessment(
                    rating = BuyScoreRating.OVERPRICED_WAIT,
                    score = min(score, 40),
                    reason = "$aboveLowPct% above tracked lowest price — consider waiting"
                )
            }
        }
    }

    fun extractOffersFromHtml(
        html: String,
        platform: ShoppingPlatform,
        currentPrice: Double?,
        originalPrice: Double?
    ): List<ProductOffer> {
        val cleaned = html
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&nbsp;", " ")
            .replace("&#8377;", "₹")
            .replace(Regex("""\s+"""), " ")

        val found = LinkedHashMap<String, ProductOffer>()

        if (originalPrice != null && currentPrice != null && originalPrice > currentPrice + 1.0) {
            val pct = (((originalPrice - currentPrice) / originalPrice) * 100.0).roundToInt()
            if (pct in 1..95) {
                found["instant_mrp"] = ProductOffer(
                    id = "instant_mrp",
                    type = OfferType.INSTANT_DISCOUNT,
                    title = "$pct% off MRP on ${platform.displayName}",
                    description = "Save ₹${(originalPrice - currentPrice).roundToInt()} off original MRP ₹${originalPrice.roundToInt()}",
                    discountPercent = pct.toDouble(),
                    flatDiscount = originalPrice - currentPrice,
                    source = "store_mrp",
                    verifiedOnPage = true
                )
            }
        }

        val couponPctRegex = Regex("""Apply\s+(\d{1,2})%\s+coupon""", RegexOption.IGNORE_CASE)
        couponPctRegex.find(cleaned)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull()
            if (pct != null && pct in 1.0..80.0) {
                found["coupon_pct_${pct.toInt()}"] = ProductOffer(
                    id = "coupon_pct_${pct.toInt()}",
                    type = OfferType.COUPON,
                    title = "Apply ${pct.toInt()}% Coupon",
                    description = "Verified clippable coupon visible on the ${platform.displayName} product page.",
                    discountPercent = pct,
                    source = "store_page",
                    verifiedOnPage = true
                )
            }
        }

        val couponFlatRegex = Regex("""(?:Apply|Save)\s+(?:₹|Rs\.?\s*)([\d,]{2,6})\s+coupon""", RegexOption.IGNORE_CASE)
        couponFlatRegex.find(cleaned)?.let { m ->
            val flat = m.groupValues[1].replace(",", "").toDoubleOrNull()
            if (flat != null && flat in 10.0..50_000.0) {
                found["coupon_flat_${flat.toInt()}"] = ProductOffer(
                    id = "coupon_flat_${flat.toInt()}",
                    type = OfferType.COUPON,
                    title = "Save ₹${flat.toInt()} Coupon",
                    description = "Verified flat coupon visible on the ${platform.displayName} product page.",
                    flatDiscount = flat,
                    source = "store_page",
                    verifiedOnPage = true
                )
            }
        }

        val codeRegex = Regex("""(?:Use\s+code|Coupon\s+code|Promo\s+code)\s*[:\-]?\s*([A-Z0-9]{4,16})""", RegexOption.IGNORE_CASE)
        codeRegex.findAll(cleaned).take(2).forEach { m ->
            val code = m.groupValues[1].uppercase(Locale.US)
            if (code !in setOf("CODE", "HERE", "OFFER", "APPLY", "PRICE")) {
                found["code_$code"] = ProductOffer(
                    id = "code_$code",
                    type = OfferType.COUPON,
                    title = "Promo Code: $code",
                    description = "Detected on ${platform.displayName} page. Verify eligibility at checkout.",
                    couponCode = code,
                    source = "store_page",
                    verifiedOnPage = true
                )
            }
        }

        val bankRegex = Regex(
            """((?:\d{1,2}%\s+(?:instant\s+)?discount|Flat\s+(?:₹|Rs\.?\s*)[\d,]+\s+(?:instant\s+)?(?:off|discount)|Upto\s+(?:₹|Rs\.?\s*)[\d,]+\s+off)[^.]{0,90}?(?:HDFC|ICICI|SBI|Axis|Kotak|Amex|Credit|Debit|UPI|Bank)[^.]{0,60})""",
            RegexOption.IGNORE_CASE
        )
        bankRegex.findAll(cleaned).take(3).forEachIndexed { idx, m ->
            val text = m.groupValues[1].trim().take(130)
            val pct = Regex("""(\d{1,2})%""").find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val flat = Regex("""(?:₹|Rs\.?\s*)([\d,]{2,6})""").find(text)?.groupValues?.getOrNull(1)
                ?.replace(",", "")?.toDoubleOrNull()
            val maxCap = Regex("""(?:up\s*to|upto|max)\s*(?:₹|Rs\.?\s*)([\d,]{2,6})""", RegexOption.IGNORE_CASE)
                .find(text)?.groupValues?.getOrNull(1)?.replace(",", "")?.toDoubleOrNull()
            val key = "bank_${idx}_${text.take(24).lowercase(Locale.US)}"
            found[key] = ProductOffer(
                id = key,
                type = OfferType.BANK,
                title = when {
                    pct != null && maxCap != null -> "${pct.toInt()}% Bank Discount (up to ₹${maxCap.toInt()})"
                    pct != null -> "${pct.toInt()}% Bank Card Discount"
                    flat != null -> "₹${flat.toInt()} Bank Offer"
                    else -> "Bank Card Offer"
                },
                description = text,
                discountPercent = pct,
                flatDiscount = if (pct == null) flat else null,
                maxDiscount = maxCap,
                source = "store_page",
                verifiedOnPage = true
            )
        }

        val cashbackRegex = Regex("""((?:Get\s+)?(?:\d{1,2}%|(?:₹|Rs\.?\s*)[\d,]+)\s+cashback[^.]{0,80})""", RegexOption.IGNORE_CASE)
        cashbackRegex.find(cleaned)?.let { m ->
            val text = m.groupValues[1].trim().take(120)
            val pct = Regex("""(\d{1,2})%""").find(text)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            val flat = Regex("""(?:₹|Rs\.?\s*)([\d,]{2,6})""").find(text)?.groupValues?.getOrNull(1)
                ?.replace(",", "")?.toDoubleOrNull()
            found["cashback"] = ProductOffer(
                id = "cashback",
                type = OfferType.CASHBACK,
                title = if (pct != null) "${pct.toInt()}% Cashback Offer" else "Cashback Offer",
                description = text,
                discountPercent = pct,
                flatDiscount = if (pct == null) flat else null,
                source = "store_page",
                verifiedOnPage = true
            )
        }

        if (cleaned.contains("No Cost EMI", ignoreCase = true) || cleaned.contains("No-Cost EMI", ignoreCase = true)) {
            found["no_cost_emi"] = ProductOffer(
                id = "no_cost_emi",
                type = OfferType.NO_COST_EMI,
                title = "No-Cost EMI Available",
                description = "Zero-interest monthly installments detected on ${platform.displayName}.",
                source = "store_page",
                verifiedOnPage = true
            )
        }

        return found.values.take(8).toList()
    }

    fun calculateEffectiveDiscount(
        basePrice: Double,
        selectedOffers: List<ProductOffer>,
        customPercent: Double = 0.0,
        customFlat: Double = 0.0
    ): EffectiveDiscountResult {
        if (basePrice <= 0.0) {
            return EffectiveDiscountResult(basePrice, emptyList(), 0.0, 0.0, 0)
        }
        var running = basePrice
        val applied = mutableListOf<ProductOffer>()

        selectedOffers.filter { it.type != OfferType.INSTANT_DISCOUNT }.forEach { offer ->
            val minSpend = offer.minSpend
            if (minSpend != null && basePrice < minSpend) return@forEach
            val rawSave = when {
                offer.flatDiscount != null && offer.flatDiscount > 0.0 -> offer.flatDiscount
                offer.discountPercent != null && offer.discountPercent > 0.0 -> running * (offer.discountPercent / 100.0)
                else -> 0.0
            }
            val capped = offer.maxDiscount?.let { min(rawSave, it) } ?: rawSave
            if (capped > 0.0) {
                running = max(0.0, running - capped)
                applied += offer
            }
        }

        if (customPercent > 0.0) {
            val save = running * (min(customPercent, 90.0) / 100.0)
            running = max(0.0, running - save)
        }
        if (customFlat > 0.0) {
            running = max(0.0, running - customFlat)
        }

        val totalSavings = max(0.0, basePrice - running)
        val pct = ((totalSavings / basePrice) * 100.0).roundToInt().coerceIn(0, 99)
        return EffectiveDiscountResult(
            basePrice = basePrice,
            appliedOffers = applied,
            totalSavings = totalSavings,
            effectivePrice = running,
            effectiveDiscountPct = pct
        )
    }

    private val offerListAdapter: JsonAdapter<List<Map<String, Any?>>> by lazy {
        val moshi = Moshi.Builder().build()
        val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
        val listType = Types.newParameterizedType(List::class.java, mapType)
        moshi.adapter(listType)
    }

    fun toJson(offers: List<ProductOffer>): String {
        val maps = offers.map { o ->
            buildMap<String, Any?> {
                put("id", o.id)
                put("type", o.type.name)
                put("title", o.title)
                put("description", o.description)
                o.couponCode?.let { put("couponCode", it) }
                o.discountPercent?.let { put("discountPercent", it) }
                o.flatDiscount?.let { put("flatDiscount", it) }
                o.minSpend?.let { put("minSpend", it) }
                o.maxDiscount?.let { put("maxDiscount", it) }
                put("source", o.source)
                put("verifiedOnPage", o.verifiedOnPage)
            }
        }
        return offerListAdapter.toJson(maps)
    }

    fun fromJson(raw: String?): List<ProductOffer> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val list = offerListAdapter.fromJson(raw).orEmpty()
            list.mapIndexed { i, obj ->
                val typeName = obj["type"]?.toString().orEmpty()
                val type = OfferType.entries.firstOrNull { it.name == typeName } ?: OfferType.COUPON
                ProductOffer(
                    id = obj["id"]?.toString()?.ifBlank { null } ?: "offer_$i",
                    type = type,
                    title = obj["title"]?.toString()?.ifBlank { null } ?: "Offer",
                    description = obj["description"]?.toString().orEmpty(),
                    couponCode = obj["couponCode"]?.toString()?.takeIf { it.isNotBlank() },
                    discountPercent = (obj["discountPercent"] as? Number)?.toDouble(),
                    flatDiscount = (obj["flatDiscount"] as? Number)?.toDouble(),
                    minSpend = (obj["minSpend"] as? Number)?.toDouble(),
                    maxDiscount = (obj["maxDiscount"] as? Number)?.toDouble(),
                    source = obj["source"]?.toString()?.ifBlank { null } ?: "store_page",
                    verifiedOnPage = (obj["verifiedOnPage"] as? Boolean) ?: true
                )
            }
        }.getOrDefault(emptyList())
    }
}
