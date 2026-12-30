package com.example.core.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareContentRouterTest {

    @Test
    fun shoppingUrlsRouteToPriceTracker() {
        val cases = listOf(
            "Check this out on Amazon https://www.amazon.in/dp/B0CHX1W1XY?tag=test",
            "https://amzn.to/3AbCdEf",
            "https://amzn.in/d/01234567",
            "Take a look at this on Flipkart https://dl.flipkart.com/s/xyz123",
            "Adjustable Free Size Lock Date Function Working Analog https://dl.flipkart.com/dl/nijamrut-watch/p/itm123",
            "https://fktr.in/abc987",
            "https://www.myntra.com/shoes/nike/12345/buy",
            "Limited-time deal ₹999 https://coolshop.example.com/product/smart-watch"
        )

        for (raw in cases) {
            val result = ShareContentRouter.classifyRaw(
                mimeType = "text/plain",
                extraText = raw,
                extraSubject = null,
                dataString = null,
                streamUriStrings = emptyList(),
                strictVideoOnly = false
            )
            assertEquals("Expected PRICE_TRACKER for: $raw", ShareRouteTarget.PRICE_TRACKER, result.target)
        }
    }

    @Test
    fun shoppingUrlsNeverOpenQuickVideoDownloader() {
        val result = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "https://www.amazon.in/dp/B0CHX1W1XY",
            extraSubject = "Deal ₹1499",
            dataString = null,
            streamUriStrings = emptyList(),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.PRICE_TRACKER, result.target)
    }

    @Test
    fun pdfStreamTakesPriorityOverCaptionUrl() {
        val result = ShareContentRouter.classifyRaw(
            mimeType = "application/pdf",
            extraText = "Downloaded from https://youtu.be/dQw4w9WgXcQ",
            extraSubject = "Invoice.pdf",
            dataString = null,
            streamUriStrings = listOf("content://com.android.providers.downloads/document/42"),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.PDF_TOOLKIT, result.target)
        assertEquals("compress_pdf", result.suggestedPdfToolId)
    }

    @Test
    fun pdfAndOfficeUrlsRouteToPdfToolkit() {
        val urls = listOf(
            "https://example.com/files/report.pdf?download=1",
            "https://example.com/docs/slides.pptx",
            "https://example.com/docs/contract.docx",
            "https://example.com/data/budget.xlsx"
        )
        for (url in urls) {
            val result = ShareContentRouter.classifyRaw(
                mimeType = "text/plain",
                extraText = url,
                extraSubject = null,
                dataString = null,
                streamUriStrings = emptyList(),
                strictVideoOnly = true
            )
            assertEquals("Expected PDF_TOOLKIT for: $url", ShareRouteTarget.PDF_TOOLKIT, result.target)
        }
    }

    @Test
    fun knownMediaAndDirectVideoLinksRouteToVideoDownloader() {
        val urls = listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://www.instagram.com/reel/Cxyz123/",
            "https://cdn.example.com/clip.mp4?token=abc"
        )
        for (url in urls) {
            val result = ShareContentRouter.classifyRaw(
                mimeType = "text/plain",
                extraText = url,
                extraSubject = null,
                dataString = null,
                streamUriStrings = emptyList(),
                strictVideoOnly = true
            )
            assertEquals("Expected VIDEO_DOWNLOADER for: $url", ShareRouteTarget.VIDEO_DOWNLOADER, result.target)
        }
    }

    @Test
    fun plainTextAndNonMediaStreamsAreIgnoredInStrictVideoMode() {
        val plainText = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "Meeting notes from today's PDF review",
            extraSubject = null,
            dataString = null,
            streamUriStrings = emptyList(),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.IGNORE_NON_MEDIA, plainText.target)

        val imageStream = ShareContentRouter.classifyRaw(
            mimeType = "image/jpeg",
            extraText = null,
            extraSubject = null,
            dataString = null,
            streamUriStrings = listOf("content://media/external/images/media/10"),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.IGNORE_NON_MEDIA, imageStream.target)

        val unknownArticle = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "https://en.wikipedia.org/wiki/Android_(operating_system)",
            extraSubject = null,
            dataString = null,
            streamUriStrings = emptyList(),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.IGNORE_NON_MEDIA, unknownArticle.target)
    }

    @Test
    fun archiveUrlsAndExplicitAliasesBehaveProperly() {
        val apkUrl = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "https://example.com/app-release.apk",
            extraSubject = null,
            dataString = null,
            streamUriStrings = emptyList(),
            strictVideoOnly = true
        )
        assertEquals(ShareRouteTarget.IGNORE_NON_MEDIA, apkUrl.target)

        val priceAlias = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "https://unknown-store.in/item-123",
            extraSubject = null,
            dataString = null,
            streamUriStrings = emptyList(),
            explicitPriceAlias = true
        )
        assertEquals(ShareRouteTarget.PRICE_TRACKER, priceAlias.target)

        val pdfAlias = ShareContentRouter.classifyRaw(
            mimeType = "text/plain",
            extraText = "Convert this note to PDF",
            extraSubject = null,
            dataString = null,
            streamUriStrings = emptyList(),
            explicitPdfAlias = true
        )
        assertEquals(ShareRouteTarget.PDF_TOOLKIT, pdfAlias.target)
        assertEquals("text_to_pdf", pdfAlias.suggestedPdfToolId)
    }

    @Test
    fun helperPredicatesGuardAgainstCrossClassification() {
        assertTrue(ShareContentRouter.isDocumentUrl("https://cdn.example.com/manual.PDF?v=2"))
        assertFalse(ShareContentRouter.isLikelyMediaUrl("https://cdn.example.com/manual.pdf"))
        assertFalse(ShareContentRouter.isLikelyMediaUrl("https://www.amazon.in/dp/B0CHX1W1XY"))
        assertFalse(ShareContentRouter.isShoppingShare("https://www.youtube.com/watch?v=123", "deal ₹999"))
    }
}
