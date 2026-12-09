package com.example.feature.tools.pricetracker

import com.squareup.moshi.Moshi
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

enum class OfferCategory(val displayName: String) {
    COUPON("Coupon"),
    PROMO_CODE("Promo Code"),
    BANK_OFFER("Bank Offer"),
    CASHBACK("Cashback"),
    ONLINE_DISCOUNT("Online Discount")
}

enum class OfferVerificationStatus(val label: String) {
    VERIFIED("Verified"),
    UNVERIFIED("Unverified"),
    EXPIRED("Expired")
}

data class ProductOffer(
    val id: String,
    val title: String,
    val category: OfferCategory,
    val code: String = "",
    val discountAmount: Double? = null,
    val discountPercent: Int? = null,
    val minOrderAmount: Double? = null,
    val maxDiscountAmount: Double? = null,
    val bankOrWallet: String = "",
    val verificationStatus: OfferVerificationStatus = OfferVerificationStatus.UNVERIFIED,
    val verificationReason: String = "",
    val howToApply: String = "",
    val sourceLabel: String = "",
    val expiresAtText: String = "",
    val rawSnippet: String = ""
) {
    fun computedSavingsOn(sellingPrice: Double?): Double {
        if (sellingPrice == null || sellingPrice <= 0.0) {
            return discountAmount?.coerceAtLeast(0.0) ?: 0.0
        }
        val minReq = minOrderAmount
        if (minReq != null && sellingPrice < minReq) return 0.0

        val flat = discountAmount ?: 0.0
        val pctBased = discountPercent?.takeIf { it in 1..95 }?.let { pct ->
            val rawPctSavings = sellingPrice * (pct / 100.0)
            val cap = maxDiscountAmount
            if (cap != null && cap > 0.0) min(rawPctSavings, cap) else rawPctSavings
        } ?: 0.0

        val chosen = when {
            flat > 0.0 && pctBased > 0.0 -> min(flat, pctBased)
            pctBased > 0.0 -> pctBased
            else -> flat
        }
        return chosen.coerceIn(0.0, sellingPrice * 0.85)
    }
}

data class DiscountEvaluationSummary(
    val originalPrice: Double?,
    val sellingPrice: Double?,
    val finalPayablePrice: Double?,
    val storeSavingsAmount: Double = 0.0,
    val storeDiscountPct: Int = 0,
    val extraOfferSavings: Double = 0.0,
    val totalEffectiveDiscountPct: Int = 0,
    val appliedOffers: List<ProductOffer> = emptyList(),
    val verifiedOffers: List<ProductOffer> = emptyList(),
    val unverifiedOffers: List<ProductOffer> = emptyList(),
    val expiredOffers: List<ProductOffer> = emptyList()
)

object PriceDiscountEngine {

    private val moshiAdapter = Moshi.Builder().build().adapter(List::class.java).lenient()

    private val EXPIRED_KEYWORDS = listOf(
        "expired", "offer ended", "deal ended", "campaign ended", "no longer valid",
        "no longer active", "currently unavailable", "out of stock", "offer closed"
    )

    private val BANK_NAMES = listOf(
        "HDFC", "ICICI", "SBI", "Axis", "Kotak", "HSBC", "OneCard", "Yes Bank",
        "Federal Bank", "IDFC", "RBL", "IndusInd", "Citibank", "Amex", "AU Bank",
        "RuPay", "UPI", "Amazon Pay", "Flipkart Axis"
    )

    fun extractOriginalPriceFromHtml(html: String, currentPrice: Double?): Double? {
        val candidates = mutableListOf<Double>()
        val mrpPatterns = listOf(
            Regex("""M\.?\s*R\.?\s*P\.?\s*[:\-]?\s*(?:₹|Rs\.?|INR)?\s*([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""basisPrice["']?\s*:\s*["']?(?:₹|Rs\.?|INR)?\s*([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""["']mrp["']\s*:\s*["']?([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""["']maximumRetailPrice["']\s*:\s*["']?([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""["']regularPrice["']\s*:\s*["']?([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""["']highPrice["']\s*:\s*["']?([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE),
            Regex("""class=["'][^"']*(?:a-text-price|yRaY8j|pdp-mrp|old-price|strike-price)[^"']*["'][^>]*>(?:<[^>]+>)*\s*(?:₹|Rs\.?)?\s*([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        )
        mrpPatterns.forEach { rx ->
            rx.findAll(html).take(6).forEach { m ->
                PriceParsingAndAlertRules.parseNumericPrice(m.groupValues.getOrNull(1))?.let { p ->
                    candidates += p
                }
            }
        }
        return if (currentPrice != null && currentPrice > 0.0) {
            candidates.filter { it > currentPrice * 1.005 && it <= currentPrice * 20.0 }.maxOrNull()
        } else {
            candidates.maxOrNull()
        }
    }

    fun extractOffersFromHtml(
        html: String,
        platform: ShoppingPlatform,
        sellingPrice: Double?,
        nowEpochMs: Long = System.currentTimeMillis()
    ): List<ProductOffer> {
        val cleanedText = html
            .replace(Regex("""<script[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<style[^>]*>.*?</style>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
            .replace(Regex("""<[^>]+>"""), "\n")
            .replace("&amp;", "&")
            .replace("&#8377;", "₹")
            .replace("&nbsp;", " ")
            .replace(Regex("""[ \t]+"""), " ")

        val candidates = linkedMapOf<String, ProductOffer>()

        fun addOffer(offer: ProductOffer) {
            val normKey = "${offer.category.name}:${offer.code.uppercase(Locale.US)}:${offer.title.lowercase(Locale.US).take(48)}"
            if (!candidates.containsKey(normKey)) {
                candidates[normKey] = offer
            }
        }

        // 1. Live coupon / voucher blocks ("Apply 10% coupon", "Save ₹500 with coupon", "Use code: SAVE200")
        val couponPatterns = listOf(
            Regex("""(?:Apply|Save|Extra)\s+(?:₹|Rs\.?)?\s*([0-9,]+%?)\s+(?:coupon|off with coupon|voucher)[^\n.]{0,90}""", RegexOption.IGNORE_CASE),
            Regex("""(?:Coupon|Promo\s*Code|Use\s*Code)\s*[:\-]?\s*([A-Z0-9]{4,18})[^\n.]{0,120}""", RegexOption.IGNORE_CASE),
            Regex("""(?:Get\s+extra|Save)\s+(?:₹|Rs\.?)\s*([0-9,]+)\s+off\s*\([^)]*coupon[^)]*\)""", RegexOption.IGNORE_CASE)
        )
        couponPatterns.forEach { rx ->
            rx.findAll(cleanedText).take(8).forEachIndexed { idx, m ->
                val snippet = m.value.trim().take(160)
                val codeMatch = Regex("""(?:code|coupon)\s*[:\-]?\s*([A-Z0-9]{4,18})""", RegexOption.IGNORE_CASE)
                    .find(snippet)?.groupValues?.getOrNull(1)?.uppercase(Locale.US)
                    ?.takeUnless { it in setOf("COUPON", "APPLY", "SAVINGS", "OFFER", "DISCOUNT") }
                    .orEmpty()
                val parsed = parseDiscountNumbers(snippet)
                if (parsed.flatAmount != null || parsed.percent != null || codeMatch.isNotBlank()) {
                    val (status, reason) = classifyOfferStatus(snippet, hasLiveDomContext = true, nowEpochMs = nowEpochMs)
                    val category = if (codeMatch.isNotBlank()) OfferCategory.PROMO_CODE else OfferCategory.COUPON
                    val title = buildString {
                        if (codeMatch.isNotBlank()) append("Code $codeMatch · ")
                        append(snippet.take(78))
                    }
                    addOffer(
                        ProductOffer(
                            id = "html_cpn_${idx}_${snippet.hashCode()}",
                            title = title,
                            category = category,
                            code = codeMatch,
                            discountAmount = parsed.flatAmount,
                            discountPercent = parsed.percent,
                            minOrderAmount = parsed.minOrder,
                            maxDiscountAmount = parsed.maxCap,
                            verificationStatus = status,
                            verificationReason = reason,
                            howToApply = buildHowToApplyGuide(category, codeMatch, "", platform),
                            sourceLabel = "${platform.displayName} live listing",
                            expiresAtText = parsed.expiryText,
                            rawSnippet = snippet
                        )
                    )
                }
            }
        }

        // 2. Bank & card instant discounts (HDFC, ICICI, SBI, Axis, Kotak, UPI, etc.)
        val lineSplit = cleanedText.split(Regex("""[\n•|]+"""))
        lineSplit.forEachIndexed { idx, rawLine ->
            val line = rawLine.trim()
            if (line.length !in 18..210) return@forEachIndexed
            val lower = line.lowercase(Locale.US)
            val matchedBank = BANK_NAMES.firstOrNull { lower.contains(it.lowercase(Locale.US)) }
            val looksBankOffer = matchedBank != null &&
                (lower.contains("off") || lower.contains("discount") || lower.contains("cashback") || lower.contains("emi"))
            val looksCashback = !looksBankOffer &&
                (lower.contains("cashback") || lower.contains("pay balance") || lower.contains("supercoins")) &&
                (lower.contains("₹") || lower.contains("%") || lower.contains("rs"))

            if (looksBankOffer || looksCashback) {
                val parsed = parseDiscountNumbers(line)
                if (parsed.flatAmount != null || parsed.percent != null) {
                    val cat = if (lower.contains("cashback") && matchedBank == null) OfferCategory.CASHBACK else OfferCategory.BANK_OFFER
                    val (status, reason) = classifyOfferStatus(line, hasLiveDomContext = true, nowEpochMs = nowEpochMs)
                    val titlePrefix = when {
                        matchedBank != null && parsed.percent != null -> "$matchedBank ${parsed.percent}% Instant Discount"
                        matchedBank != null && parsed.flatAmount != null -> "$matchedBank ₹${parsed.flatAmount.toInt()} Off"
                        cat == OfferCategory.CASHBACK -> "Cashback Offer"
                        else -> "Bank Offer"
                    }
                    addOffer(
                        ProductOffer(
                            id = "html_bank_${idx}_${line.hashCode()}",
                            title = "$titlePrefix — ${line.take(72)}",
                            category = cat,
                            discountAmount = parsed.flatAmount,
                            discountPercent = parsed.percent,
                            minOrderAmount = parsed.minOrder,
                            maxDiscountAmount = parsed.maxCap,
                            bankOrWallet = matchedBank.orEmpty(),
                            verificationStatus = status,
                            verificationReason = reason,
                            howToApply = buildHowToApplyGuide(cat, "", matchedBank.orEmpty(), platform),
                            sourceLabel = "${platform.displayName} offer strip",
                            expiresAtText = parsed.expiryText,
                            rawSnippet = line
                        )
                    )
                }
            }
        }

        // 3. Online Store Discount (MRP -> Current Selling Price)
        val mrp = extractOriginalPriceFromHtml(html, sellingPrice)
        if (mrp != null && sellingPrice != null && mrp > sellingPrice) {
            val saved = mrp - sellingPrice
            val pct = PriceParsingAndAlertRules.computeDropPercent(mrp, sellingPrice)
            if (pct > 0) {
                addOffer(
                    ProductOffer(
                        id = "store_mrp_discount",
                        title = "${platform.displayName} Online Discount (-$pct% off MRP)",
                        category = OfferCategory.ONLINE_DISCOUNT,
                        discountAmount = saved,
                        discountPercent = pct,
                        verificationStatus = OfferVerificationStatus.VERIFIED,
                        verificationReason = "Confirmed directly against listed M.R.P. ₹${mrp.toInt()} on ${platform.displayName}.",
                        howToApply = "Already applied automatically in the store's selling price — no promo code needed at checkout.",
                        sourceLabel = "Store MRP comparison"
                    )
                )
            }
        }

        return candidates.values.take(12)
    }

    fun parseCustomOfferOrCode(
        rawInput: String,
        platform: ShoppingPlatform,
        sellingPrice: Double?
    ): ProductOffer? {
        val text = rawInput.trim()
        if (text.isBlank()) return null

        val parsed = parseDiscountNumbers(text)
        val upperToken = text.split(Regex("""\s+""")).firstOrNull()?.uppercase(Locale.US).orEmpty()
        val inferredCode = when {
            Regex("""^[A-Z0-9_-]{3,20}$""").matches(upperToken) &&
                upperToken.any(Char::isLetter) -> upperToken
            else -> Regex("""(?:code|promo)\s*[:\-]?\s*([A-Z0-9_-]{3,20})""", RegexOption.IGNORE_CASE)
                .find(text)?.groupValues?.getOrNull(1)?.uppercase(Locale.US).orEmpty()
        }

        // Handle common code patterns like SAVE10, FLAT500, NEW200 if explicit amount wasn't typed
        val codePercent = if (parsed.percent == null && inferredCode.isNotBlank()) {
            Regex("""(?:SAVE|OFF|EXTRA|GET|DISC)(\d{1,2})$""").find(inferredCode)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?.takeIf { it in 1..60 }
        } else parsed.percent
        val codeFlat = if (parsed.flatAmount == null && codePercent == null && inferredCode.isNotBlank()) {
            Regex("""(?:FLAT|RS|INR|CASH)(\d{2,5})$""").find(inferredCode)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                ?.takeIf { it in 10.0..50_000.0 }
        } else parsed.flatAmount

        val matchedBank = BANK_NAMES.firstOrNull { text.contains(it, ignoreCase = true) }.orEmpty()
        val category = when {
            matchedBank.isNotBlank() -> OfferCategory.BANK_OFFER
            text.contains("cashback", ignoreCase = true) -> OfferCategory.CASHBACK
            inferredCode.isNotBlank() -> OfferCategory.PROMO_CODE
            else -> OfferCategory.COUPON
        }
        val (status, reason) = classifyOfferStatus(
            rawText = text,
            hasLiveDomContext = false,
            nowEpochMs = System.currentTimeMillis()
        )
        val title = when {
            inferredCode.isNotBlank() && codePercent != null -> "Promo $inferredCode ($codePercent% off)"
            inferredCode.isNotBlank() && codeFlat != null -> "Promo $inferredCode (₹${codeFlat.toInt()} off)"
            inferredCode.isNotBlank() -> "Custom Promo: $inferredCode"
            matchedBank.isNotBlank() -> "$matchedBank Offer Check"
            else -> text.take(64)
        }
        val estimated = ProductOffer(
            id = "custom_${text.hashCode()}",
            title = title,
            category = category,
            code = inferredCode,
            discountAmount = codeFlat,
            discountPercent = codePercent,
            minOrderAmount = parsed.minOrder,
            maxDiscountAmount = parsed.maxCap,
            bankOrWallet = matchedBank,
            verificationStatus = status,
            verificationReason = reason,
            howToApply = buildHowToApplyGuide(category, inferredCode, matchedBank, platform),
            sourceLabel = "Manual offer check",
            expiresAtText = parsed.expiryText,
            rawSnippet = text
        )
        // Even if amount couldn't be inferred, keep it clearly flagged Unverified so the user knows!
        if (sellingPrice != null && estimated.computedSavingsOn(sellingPrice) == 0.0 && codeFlat == null && codePercent == null) {
            return estimated.copy(
                verificationStatus = OfferVerificationStatus.UNVERIFIED,
                verificationReason = "Code format detected, but discount amount was not specified (try e.g. 'FLAT500' or 'HDFC 10% up to 1500')."
            )
        }
        return estimated
    }

    fun classifyOfferStatus(
        rawText: String,
        hasLiveDomContext: Boolean,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Pair<OfferVerificationStatus, String> {
        val lower = rawText.lowercase(Locale.US)
        val expiredHit = EXPIRED_KEYWORDS.firstOrNull { lower.contains(it) }
        if (expiredHit != null) {
            return OfferVerificationStatus.EXPIRED to "Marked \"$expiredHit\" in offer text."
        }
        val expiryParsed = parseExpiryDateEpoch(rawText)
        if (expiryParsed != null) {
            if (expiryParsed < nowEpochMs) {
                return OfferVerificationStatus.EXPIRED to "Offer validity ended on ${formatShortDate(expiryParsed)}."
            }
            return if (hasLiveDomContext) {
                OfferVerificationStatus.VERIFIED to "Active on live store page through ${formatShortDate(expiryParsed)}."
            } else {
                OfferVerificationStatus.UNVERIFIED to "Valid through ${formatShortDate(expiryParsed)}, verify eligibility at checkout."
            }
        }
        return if (hasLiveDomContext) {
            OfferVerificationStatus.VERIFIED to "Extracted from live product offer section."
        } else {
            OfferVerificationStatus.UNVERIFIED to "Custom/manual entry — verify eligibility in store cart before paying."
        }
    }

    fun evaluateDiscounts(
        originalPrice: Double?,
        sellingPrice: Double?,
        offers: List<ProductOffer>,
        includeUnverified: Boolean = false
    ): DiscountEvaluationSummary {
        val verified = offers.filter { it.verificationStatus == OfferVerificationStatus.VERIFIED }
        val unverified = offers.filter { it.verificationStatus == OfferVerificationStatus.UNVERIFIED }
        val expired = offers.filter { it.verificationStatus == OfferVerificationStatus.EXPIRED }

        val effectiveOriginal = when {
            originalPrice != null && sellingPrice != null && originalPrice > sellingPrice -> originalPrice
            originalPrice != null && sellingPrice == null -> originalPrice
            else -> null
        }
        val storeSavings = if (effectiveOriginal != null && sellingPrice != null && effectiveOriginal > sellingPrice) {
            effectiveOriginal - sellingPrice
        } else 0.0
        val storeDiscountPct = if (effectiveOriginal != null && sellingPrice != null) {
            PriceParsingAndAlertRules.computeDropPercent(effectiveOriginal, sellingPrice)
        } else 0

        // Extra stackable offers on top of selling price (excluding ONLINE_DISCOUNT which is already reflected in sellingPrice)
        val extraPool = (if (includeUnverified) verified + unverified else verified)
            .filter { it.category != OfferCategory.ONLINE_DISCOUNT && it.computedSavingsOn(sellingPrice) > 0.0 }

        // Pick best one from coupon/promo + best one from bank/cashback so offers don't unrealistically double-stack
        val bestCoupon = extraPool
            .filter { it.category == OfferCategory.COUPON || it.category == OfferCategory.PROMO_CODE }
            .maxByOrNull { it.computedSavingsOn(sellingPrice) }
        val bestBankOrCashback = extraPool
            .filter { it.category == OfferCategory.BANK_OFFER || it.category == OfferCategory.CASHBACK }
            .maxByOrNull { it.computedSavingsOn(sellingPrice) }

        val applied = listOfNotNull(bestCoupon, bestBankOrCashback)
        var remaining = sellingPrice ?: 0.0
        var extraSavings = 0.0
        if (sellingPrice != null && sellingPrice > 0.0) {
            applied.forEach { offer ->
                val saving = offer.computedSavingsOn(remaining).coerceAtMost(remaining * 0.6)
                extraSavings += saving
                remaining = (remaining - saving).coerceAtLeast(1.0)
            }
        }
        val finalPayable = sellingPrice?.let { (it - extraSavings).coerceAtLeast(1.0) }
        val baseline = effectiveOriginal ?: sellingPrice
        val totalPct = if (baseline != null && finalPayable != null && baseline > finalPayable) {
            PriceParsingAndAlertRules.computeDropPercent(baseline, finalPayable)
        } else {
            storeDiscountPct
        }

        return DiscountEvaluationSummary(
            originalPrice = effectiveOriginal,
            sellingPrice = sellingPrice,
            finalPayablePrice = finalPayable,
            storeSavingsAmount = storeSavings,
            storeDiscountPct = storeDiscountPct,
            extraOfferSavings = extraSavings,
            totalEffectiveDiscountPct = totalPct,
            appliedOffers = applied,
            verifiedOffers = verified,
            unverifiedOffers = unverified,
            expiredOffers = expired
        )
    }

    fun buildHowToApplyGuide(
        category: OfferCategory,
        code: String,
        bankOrWallet: String,
        platform: ShoppingPlatform
    ): String = when (category) {
        OfferCategory.COUPON ->
            "1. Open the product on ${platform.displayName}.\n2. Tick the 'Apply Coupon' checkbox right below the price before tapping Add to Cart.\n3. Verify the coupon line discount in your cart summary."
        OfferCategory.PROMO_CODE -> {
            val c = code.ifBlank { "the promo code" }
            "1. Add the product to your ${platform.displayName} cart/bag.\n2. Open 'Apply Coupon / Promo Code' on the cart screen.\n3. Enter $c and tap Apply before proceeding to payment."
        }
        OfferCategory.BANK_OFFER -> {
            val bank = bankOrWallet.ifBlank { "an eligible bank" }
            "1. Proceed to the Payment screen on ${platform.displayName}.\n2. Choose Credit/Debit Card or EMI issued by $bank.\n3. Confirm the instant discount appears in the payable total before tapping Pay."
        }
        OfferCategory.CASHBACK ->
            "1. Select the eligible wallet/UPI/card at ${platform.displayName} checkout.\n2. Complete full payment without splitting via Gift Card.\n3. Cashback credits to your account after the return period ends."
        OfferCategory.ONLINE_DISCOUNT ->
            "Automatically included in the current online selling price on ${platform.displayName} — no extra code required."
    }

    fun serializeOffers(offers: List<ProductOffer>): String {
        if (offers.isEmpty()) return ""
        val mapped = offers.map { o ->
            mapOf(
                "id" to o.id,
                "title" to o.title,
                "category" to o.category.name,
                "code" to o.code,
                "discountAmount" to o.discountAmount,
                "discountPercent" to o.discountPercent,
                "minOrderAmount" to o.minOrderAmount,
                "maxDiscountAmount" to o.maxDiscountAmount,
                "bankOrWallet" to o.bankOrWallet,
                "verificationStatus" to o.verificationStatus.name,
                "verificationReason" to o.verificationReason,
                "howToApply" to o.howToApply,
                "sourceLabel" to o.sourceLabel,
                "expiresAtText" to o.expiresAtText,
                "rawSnippet" to o.rawSnippet
            )
        }
        return runCatching { moshiAdapter.toJson(mapped) }.getOrDefault("")
    }

    fun deserializeOffers(rawJson: String): List<ProductOffer> {
        if (rawJson.isBlank()) return emptyList()
        return runCatching {
            val list = moshiAdapter.fromJson(rawJson) ?: return emptyList()
            list.mapNotNull { item ->
                val m = item as? Map<*, *> ?: return@mapNotNull null
                val title = m["title"]?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val catName = m["category"]?.toString().orEmpty()
                val statusName = m["verificationStatus"]?.toString().orEmpty()
                ProductOffer(
                    id = m["id"]?.toString().orEmpty().ifBlank { title.hashCode().toString() },
                    title = title,
                    category = OfferCategory.entries.firstOrNull { it.name == catName } ?: OfferCategory.COUPON,
                    code = m["code"]?.toString().orEmpty(),
                    discountAmount = (m["discountAmount"] as? Number)?.toDouble(),
                    discountPercent = (m["discountPercent"] as? Number)?.toInt(),
                    minOrderAmount = (m["minOrderAmount"] as? Number)?.toDouble(),
                    maxDiscountAmount = (m["maxDiscountAmount"] as? Number)?.toDouble(),
                    bankOrWallet = m["bankOrWallet"]?.toString().orEmpty(),
                    verificationStatus = OfferVerificationStatus.entries.firstOrNull { it.name == statusName }
                        ?: OfferVerificationStatus.UNVERIFIED,
                    verificationReason = m["verificationReason"]?.toString().orEmpty(),
                    howToApply = m["howToApply"]?.toString().orEmpty(),
                    sourceLabel = m["sourceLabel"]?.toString().orEmpty(),
                    expiresAtText = m["expiresAtText"]?.toString().orEmpty(),
                    rawSnippet = m["rawSnippet"]?.toString().orEmpty()
                )
            }
        }.getOrDefault(emptyList())
    }

    private data class ParsedOfferNums(
        val flatAmount: Double? = null,
        val percent: Int? = null,
        val minOrder: Double? = null,
        val maxCap: Double? = null,
        val expiryText: String = ""
    )

    private fun parseDiscountNumbers(text: String): ParsedOfferNums {
        val pct = Regex("""(\d{1,2})\s*%""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it in 1..85 }
        val flat = Regex("""(?:flat|save|extra|get|off\s+of)?\s*(?:₹|Rs\.?|INR)\s*([0-9,]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parseNumericPrice(it) }
            ?: Regex("""([0-9,]+)\s*(?:off|cashback|instant\s*discount)""", RegexOption.IGNORE_CASE)
                .find(text)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parseNumericPrice(it) }

        val minOrder = Regex("""(?:min(?:imum)?\s*(?:order|purchase|spend|cart)?\s*(?:of|value)?|above)\s*(?:₹|Rs\.?|INR)?\s*([0-9,]+)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parseNumericPrice(it) }

        val maxCap = Regex("""(?:up\s*to|max(?:imum)?(?:\s*discount)?)\s*(?:₹|Rs\.?|INR)?\s*([0-9,]+)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.let { PriceParsingAndAlertRules.parseNumericPrice(it) }

        val exp = Regex("""(?:valid\s*(?:till|until)|expires?\s*(?:on)?)\s*[:\-]?\s*([0-9]{1,2}\s+[A-Za-z]{3,9}(?:\s+[0-9]{2,4})?|[0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{1,2}/[0-9]{1,2}/[0-9]{2,4})""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        return ParsedOfferNums(
            flatAmount = if (pct != null && maxCap != null && flat == maxCap) null else flat,
            percent = pct,
            minOrder = minOrder,
            maxCap = maxCap,
            expiryText = exp
        )
    }

    private fun parseExpiryDateEpoch(rawText: String): Long? {
        val dateMatch = Regex(
            """(?:valid\s*(?:till|until)|expires?\s*(?:on)?)\s*[:\-]?\s*([0-9]{4}-[0-9]{2}-[0-9]{2}|[0-9]{1,2}/[0-9]{1,2}/[0-9]{2,4}|[0-9]{1,2}\s+[A-Za-z]{3,9}\s+[0-9]{4})""",
            RegexOption.IGNORE_CASE
        ).find(rawText)?.groupValues?.getOrNull(1)?.trim() ?: return null

        val patterns = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd/MM/yy", "d MMM yyyy", "d MMMM yyyy")
        for (pat in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pat, Locale.US).apply { isLenient = false }.parse(dateMatch)?.time
            }.getOrNull()
            if (parsed != null) return parsed + (23L * 60L * 60L * 1000L)
        }
        return null
    }

    private fun formatShortDate(epochMs: Long): String =
        SimpleDateFormat("d MMM yyyy", Locale.US).format(java.util.Date(epochMs))
}
