package com.example.feature.tools.pricetracker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 29, 33, 35, 36])
class PriceTrackerSmartFeaturesTest {

    @Test
    fun smartPriceVerifier_confirmsNormalDropAndHoldsExtremeDropUntilConfirmed() {
        // Normal 15% drop -> confirmed immediately
        val normal = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 1000.0,
            candidatePrice = 850.0,
            pendingVerifyPrice = null,
            smartGuardEnabled = true
        )
        assertEquals(PriceVerificationDecision.CONFIRMED, normal.decision)
        assertNull(normal.nextPendingPrice)

        // Sudden 75% drop -> held for re-verification
        val extreme = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 10000.0,
            candidatePrice = 2500.0,
            pendingVerifyPrice = null,
            smartGuardEnabled = true
        )
        assertEquals(PriceVerificationDecision.NEEDS_REVERIFY, extreme.decision)
        assertEquals(2500.0, extreme.nextPendingPrice ?: 0.0, 0.01)

        // Second agreeing check (within 5%) -> confirmed!
        val confirmedRetry = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 10000.0,
            candidatePrice = 2550.0,
            pendingVerifyPrice = extreme.nextPendingPrice,
            smartGuardEnabled = true
        )
        assertEquals(PriceVerificationDecision.CONFIRMED, confirmedRetry.decision)
        assertNull(confirmedRetry.nextPendingPrice)

        // >200% spike -> held
        val spike = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 1000.0,
            candidatePrice = 4500.0,
            pendingVerifyPrice = null,
            smartGuardEnabled = true
        )
        assertEquals(PriceVerificationDecision.NEEDS_REVERIFY, spike.decision)

        // Invalid reading -> rejected
        val invalid = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 1000.0,
            candidatePrice = 0.0,
            pendingVerifyPrice = null,
            smartGuardEnabled = true
        )
        assertEquals(PriceVerificationDecision.REJECTED, invalid.decision)

        // Guard disabled -> confirmed immediately
        val bypass = SmartPriceVerifier.evaluatePriceReading(
            previousPrice = 10000.0,
            candidatePrice = 2000.0,
            pendingVerifyPrice = null,
            smartGuardEnabled = false
        )
        assertEquals(PriceVerificationDecision.CONFIRMED, bypass.decision)
    }

    @Test
    fun customTextWatch_detectsKeywordTransitionAndAnyChange() {
        // Keyword newly appears -> triggers
        val appeared = SmartPriceVerifier.evaluateCustomTextChange(
            previousText = "Currently unavailable",
            currentText = "In Stock — Ships today",
            watchEnabled = true,
            keyword = "in stock"
        )
        assertTrue(appeared.triggered)
        assertEquals("in stock", appeared.matchedKeyword)

        // Keyword already present -> no duplicate spam
        val repeated = SmartPriceVerifier.evaluateCustomTextChange(
            previousText = "In stock now",
            currentText = "In Stock — Ships tomorrow",
            watchEnabled = true,
            keyword = "in stock"
        )
        assertFalse(repeated.triggered)

        // Blank keyword detects any meaningful change
        val changed = SmartPriceVerifier.evaluateCustomTextChange(
            previousText = "Only 5 left",
            currentText = "Only 2 left",
            watchEnabled = true,
            keyword = ""
        )
        assertTrue(changed.triggered)

        // Disabled -> never triggers
        val disabled = SmartPriceVerifier.evaluateCustomTextChange(
            previousText = "Out of stock",
            currentText = "In stock",
            watchEnabled = false,
            keyword = "in stock"
        )
        assertFalse(disabled.triggered)
    }

    @Test
    fun selectorExtractionJs_escapesQuotesSafely() {
        val js = SmartPriceVerifier.buildSelectorExtractionJs("""span[data-testid="price"]""")
        assertTrue(js.contains("document.querySelector"))
        assertTrue(js.contains("data-testid"))
    }

    @Test
    fun productExtrasStore_roundTripsAllNewFields() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val id = "test-smart-product-${android.os.Build.VERSION.SDK_INT}"
        val expected = ProductExtraConfig(
            backInStockAlert = true,
            priceIncreaseAlert = true,
            confidenceLabel = "Awaiting Check",
            canonicalKey = "amazon:B0TEST1234",
            customCssSelector = "#priceblock_ourprice",
            watchTextEnabled = true,
            watchTextContains = "Only 2 left",
            lastObservedText = "Only 5 left",
            smartVerifyGuard = true,
            pendingVerifyPrice = 1499.0,
            customCheckMinutes = 15
        )
        PriceProductExtrasStore.save(ctx, id, expected)
        val actual = PriceProductExtrasStore.get(ctx, id)
        assertEquals(expected, actual)
        PriceProductExtrasStore.remove(ctx, id)
    }
}
