package com.example.feature.tools.pricetracker

import android.content.Context
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PriceTrackerShareAndFetchTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun htmlResponse(reqUrl: String, code: Int = 200, body: String = "", location: String? = null): Response {
        val builder = Response.Builder()
            .request(okhttp3.Request.Builder().url(reqUrl).build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "HTTP $code")
            .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
        if (!location.isNullOrBlank()) builder.header("Location", location)
        return builder.build()
    }

    @Test
    fun indianPriceParser_handlesStandardAndLakhFormatsFiveTimes() {
        repeat(5) {
            assertEquals(1299.0, SharedProductTextParser.parseIndianPrice("₹1,299.00")!!, 0.01)
            assertEquals(129999.0, SharedProductTextParser.parseIndianPrice("₹1,29,999.00")!!, 0.01)
            assertEquals(49990.0, SharedProductTextParser.parseIndianPrice("Rs. 49,990")!!, 0.01)
            assertEquals(749.5, SharedProductTextParser.parseIndianPrice("INR 749.50")!!, 0.01)
            assertEquals(1299.0, PriceParsingAndAlertRules.parsePriceText("₹1,299.00")!!, 0.01)
            assertNull(SharedProductTextParser.parseIndianPrice("No price here"))
        }
    }

    @Test
    fun sharedText_amazonAndFlipkart_extractsTitleAndPriceInstantlyFiveTimes() {
        repeat(5) { run ->
            val amazonRaw = "Limited time deal Check this deal out on Amazon.in: Sony WH-1000XM5 Headphones ₹29,990.00 https://amzn.in/d/test$run"
            val amazonHint = SharedProductTextParser.parseSharedText(amazonRaw)
            assertNotNull("Run $run Amazon hint missing", amazonHint)
            assertEquals("https://amzn.in/d/test$run", amazonHint!!.url)
            assertTrue("Run $run title still had boilerplate: ${amazonHint.title}",
                amazonHint.title?.contains("Check this deal", ignoreCase = true) == false &&
                    amazonHint.title.contains("Limited time deal", ignoreCase = true) == false &&
                    amazonHint.title.contains("Sony WH-1000XM5", ignoreCase = true)
            )
            assertEquals(29990.0, amazonHint.price!!, 0.01)

            val flipkartRaw = "Take a look at this Apple iPhone 15 (Black, 128 GB) on Flipkart Rs. 58,999 https://dl.flipkart.com/s/test$run"
            val fkHint = SharedProductTextParser.parseSharedText(flipkartRaw)
            assertNotNull("Run $run Flipkart hint missing", fkHint)
            assertEquals("https://dl.flipkart.com/s/test$run", fkHint!!.url)
            assertTrue("Run $run Flipkart title unexpected: ${fkHint.title}",
                fkHint.title?.contains("iPhone 15", ignoreCase = true) == true &&
                    fkHint.title.contains("Take a look", ignoreCase = true) == false
            )
            assertEquals(58999.0, fkHint.price!!, 0.01)
        }
    }

    @Test
    fun flipkartShortLink_resolvesRedirectsAndReadsJsonLdFiveTimes() = runBlocking {
        repeat(5) { run ->
            val hopsSeen = mutableListOf<String>()
            val client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val url = chain.request().url.toString()
                    hopsSeen += url
                    when {
                        url.startsWith("https://dl.flipkart.com/s/") ->
                            htmlResponse(url, 302, location = "https://fkrt.it/hop$run")
                        url.startsWith("https://fkrt.it/") ->
                            htmlResponse(url, 301, location = "https://www.flipkart.com/demo-phone/p/itm123456?pid=MOB$run")
                        else -> htmlResponse(
                            url,
                            200,
                            """
                            <html><head>
                              <title>Demo Phone 5G (128 GB) - Flipkart</title>
                              <meta property="og:title" content="Demo Phone 5G (128 GB)" />
                              <script type="application/ld+json">
                                {"@type":"Product","name":"Demo Phone 5G (128 GB)","offers":{"price":"14999.00","priceCurrency":"INR","availability":"https://schema.org/InStock"}}
                              </script>
                            </head><body>${"x".repeat(400)}</body></html>
                            """.trimIndent()
                        )
                    }
                })
                .build()

            val progress = mutableListOf<String>()
            val start = System.currentTimeMillis()
            val router = PriceProviderRouter(context, client)
            val meta = router.resolveAndFetch(
                rawInput = "Take a look at this Demo Phone 5G on Flipkart https://dl.flipkart.com/s/fk$run",
                allowWebViewFallback = false,
                forceRefresh = true,
                onProgress = { progress += it }
            )
            val elapsedMs = System.currentTimeMillis() - start

            assertNotNull("Run $run Flipkart meta null", meta)
            assertTrue("Run $run exceeded 12s: ${elapsedMs}ms", elapsedMs < 12_000L)
            assertEquals(ShoppingPlatform.FLIPKART, meta!!.platform)
            assertNotNull("Run $run Flipkart price null! source=${meta.source} msg=${meta.statusMessage} logs=${meta.fetchLogs}", meta.price)
            assertEquals(14999.0, meta.price!!, 0.01)
            assertEquals("json_ld", meta.source)
            assertFalse("Run $run should succeed", meta.fetchFailed)
            assertTrue("Run $run missing progress steps: $progress",
                progress.contains("Resolving link") &&
                    progress.contains("Reading page") &&
                    progress.contains("Found title and price")
            )
            assertTrue("Run $run should have resolved >= 2 hops", hopsSeen.size >= 3)
            assertTrue("Run $run logs should be populated", meta.fetchLogs.isNotEmpty())
        }
    }

    @Test
    fun amazonShortLink_readsMetaOrFallsBackWithin12sFiveTimes() = runBlocking {
        repeat(5) { run ->
            val shouldFail = run % 2 == 1
            val client = OkHttpClient.Builder()
                .addInterceptor(Interceptor { chain ->
                    val url = chain.request().url.toString()
                    when {
                        url.startsWith("https://amzn.in/") ->
                            htmlResponse(url, 302, location = "https://www.amazon.in/dp/B0TEST000$run")
                        shouldFail -> throw IOException("Simulated store block run $run")
                        else -> htmlResponse(
                            url,
                            200,
                            """
                            <html><head>
                              <meta property="og:title" content="Boat Airdopes 141 Earbuds" />
                              <meta property="product:price:amount" content="1,299.00" />
                            </head><body>${"a".repeat(400)}</body></html>
                            """.trimIndent()
                        )
                    }
                })
                .build()

            val progress = mutableListOf<String>()
            val start = System.currentTimeMillis()
            val router = PriceProviderRouter(context, client)
            val meta = router.resolveAndFetch(
                rawInput = "Limited time deal Check this deal out on Amazon: Boat Airdopes 141 https://amzn.in/d/az$run",
                allowWebViewFallback = false,
                forceRefresh = true,
                onProgress = { progress += it }
            )
            val elapsedMs = System.currentTimeMillis() - start

            assertNotNull("Run $run Amazon meta null", meta)
            assertTrue("Run $run exceeded 12s: ${elapsedMs}ms", elapsedMs < 12_000L)
            assertTrue("Run $run missing Resolving link", progress.contains("Resolving link"))
            assertTrue("Run $run missing Reading page", progress.contains("Reading page"))

            if (shouldFail) {
                assertTrue("Run $run should mark fetchFailed", meta!!.fetchFailed)
                assertEquals(
                    "Couldn't read the price automatically. Enter the current price or tap Open page",
                    meta.statusMessage
                )
                assertTrue(
                    "Run $run should preserve shared-text title: ${meta.title}",
                    meta.title.contains("Boat Airdopes 141", ignoreCase = true)
                )
                val formatted = SharedProductTextParser.formatFetchLog(meta.fetchLogs)
                assertTrue("Run $run log should include host: $formatted", formatted.contains("amazon.in"))
            } else {
                assertNotNull("Run $run Amazon price null! source=${meta!!.source} msg=${meta.statusMessage} logs=${meta.fetchLogs}", meta.price)
                assertEquals(1299.0, meta.price!!, 0.01)
                assertEquals("meta_og", meta.source)
                assertFalse(meta.fetchFailed)
                assertTrue(progress.contains("Found title and price"))
            }
        }
    }

    @Test
    fun shortLinkResolver_capsAtMax5Redirects() {
        var calls = 0
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                calls++
                val url = chain.request().url.toString()
                htmlResponse(url, 302, location = "https://fkrt.it/loop$calls")
            })
            .build()

        val logs = mutableListOf<PriceFetchLogEntry>()
        GenericHtmlPriceProvider.resolveShortLink(
            startUrl = "https://dl.flipkart.com/s/start",
            baseClient = client,
            maxRedirects = 5,
            onLog = { logs += it }
        )
        assertEquals(5, calls)
        assertEquals(5, logs.size)
    }

    @Test
    fun flipkartDlMirrorLink_rewritesDirectlyToWwwAndFetchesPriceWithoutHanging() = runBlocking {
        val dlUrl = "https://dl.flipkart.com/dl/nijamrut-analog-watch-men/p/itm998877?pid=WAT123456"
        val rewritten = GenericHtmlPriceProvider.rewriteFlipkartDeepLink(dlUrl)
        assertEquals(
            "https://www.flipkart.com/nijamrut-analog-watch-men/p/itm998877?pid=WAT123456",
            rewritten
        )

        val urlsRequested = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                urlsRequested += url
                htmlResponse(
                    url,
                    200,
                    """
                    <html><head>
                      <title>NIJAMRUT Analog Watch - Flipkart</title>
                      <meta property="og:title" content="NIJAMRUT Analog Watch for Men" />
                      <meta property="og:image" content="https://rukminim2.flixcart.com/image/watch.jpg" />
                    </head><body>
                      <div class="Nx9bqj CxhGGd">₹330</div>
                      <div class="yRaY8j A6+E6v">₹999</div>
                      ${"z".repeat(400)}
                    </body></html>
                    """.trimIndent()
                )
            })
            .build()

        val progress = mutableListOf<String>()
        val start = System.currentTimeMillis()
        val router = PriceProviderRouter(context, client)
        val meta = router.resolveAndFetch(
            rawInput = "Adjustable Free Size Lock Date Function Working Analog $dlUrl",
            allowWebViewFallback = false,
            forceRefresh = true,
            onProgress = { progress += it }
        )
        val elapsedMs = System.currentTimeMillis() - start

        assertNotNull(meta)
        assertTrue("Expected fast fetch < 8s, got ${elapsedMs}ms", elapsedMs < 8_000L)
        assertTrue("Should skip dl.flipkart.com host directly, got $urlsRequested",
            urlsRequested.isNotEmpty() && urlsRequested.all { it.startsWith("https://www.flipkart.com/") }
        )
        assertEquals(ShoppingPlatform.FLIPKART, meta!!.platform)
        assertEquals(330.0, meta.price!!, 0.01)
        assertEquals(999.0, meta.originalPrice!!, 0.01)
        assertFalse(meta.fetchFailed)
        assertTrue(progress.contains("Found title and price"))
    }

    @Test
    fun intentRedirect_extractsBrowserFallbackUrlSafely() {
        val intentLoc = "intent://www.flipkart.com/demo/p/itm1#Intent;scheme=https;package=com.flipkart.android;S.browser_fallback_url=https%3A%2F%2Fwww.flipkart.com%2Fdemo%2Fp%2Fitm1;end"
        assertEquals(
            "https://www.flipkart.com/demo/p/itm1",
            GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(intentLoc)
        )
        assertNull(GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl("flipkart://open/home"))
        assertNull(GenericHtmlPriceProvider.extractBrowserFallbackFromIntentUrl(null))
    }

    @Test
    fun pdfToolkitAlias_doesNotAcceptPlainTextSendShares() {
        val manifestFile = java.io.File("src/main/AndroidManifest.xml").let {
            if (it.exists()) it else java.io.File("app/src/main/AndroidManifest.xml")
        }
        assertTrue("AndroidManifest.xml must exist", manifestFile.exists())
        val xml = manifestFile.readText()
        val aliasBlock = xml.substringAfter("android:name=\".PdfToolkitShareAlias\"")
            .substringBefore("</activity-alias>")
        val sendFilter = aliasBlock.substringAfter("android.intent.action.SEND")
            .substringBefore("</intent-filter>")
        assertFalse(
            "PdfToolkitShareAlias SEND filter must NOT declare text/plain",
            sendFilter.contains("android:mimeType=\"text/plain\"")
        )
    }
}
