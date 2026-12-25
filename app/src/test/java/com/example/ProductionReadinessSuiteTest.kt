package com.example

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.core.crash.GlobalCrashHandler
import com.example.core.logging.LocalStructuredLogger
import com.example.core.logging.LogLevel
import com.example.core.network.ActionIdempotencyGuard
import com.example.core.network.InMemoryLruCache
import com.example.core.network.SourceCircuitBreaker
import com.example.core.perf.PerformanceMonitor
import com.example.core.perf.RouteFrameStats
import com.example.core.security.GzipResponseHelper
import com.example.core.security.SafePathResolver
import com.example.core.security.SecurityPinHasher
import com.example.core.security.TokenCipher
import com.example.core.security.WebAccessRole
import com.example.core.security.WebServerRateLimiter
import com.example.core.security.WebSessionManager
import com.example.core.ui.DsEmptyState
import com.example.core.ui.DsSkeletonList
import com.example.data.local.AppDatabase
import com.example.data.local.AppDatabaseMigrations
import com.example.data.local.DnsRuleEntity
import com.example.data.local.FDroidAppEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.PricePointEntity
import com.example.data.local.QuickNoteEntity
import com.example.data.local.TrackedProductEntity
import com.example.feature.downloader.DirectHtmlMediaExtractor
import com.example.feature.downloader.MediaPlatformDetector
import com.example.feature.selfupdate.MigrationBackupManager
import com.example.feature.selfupdate.SelfUpdatePreferences
import com.example.feature.settings.AppLogsScreen
import com.example.feature.settings.PerformanceMonitorScreen
import com.example.feature.tools.edgepanel.EdgePanelPreferences
import com.example.ui.theme.DroidHubTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProductionReadinessSuiteTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        LocalStructuredLogger.clear()
        PerformanceMonitor.clearMetrics()
        GlobalCrashHandler.clearSafeModeHistory(context)
    }

    @After
    fun tearDown() {
        LocalStructuredLogger.clear()
        PerformanceMonitor.clearMetrics()
    }

    @Test
    fun `room migration 18 to 19 to 20 preserves existing rows and creates v20 indexes`() {
        val dbFile = File(context.cacheDir, "migration_18_20_test.db")
        if (dbFile.exists()) dbFile.delete()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(18) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE `catalog_apps` (
                            `id` TEXT NOT NULL PRIMARY KEY,
                            `name` TEXT NOT NULL,
                            `group` TEXT NOT NULL,
                            `hiddenFromMainList` INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `fdroid_index_apps` (
                            `packageName` TEXT NOT NULL PRIMARY KEY,
                            `name` TEXT NOT NULL,
                            `summary` TEXT NOT NULL,
                            `versionName` TEXT NOT NULL,
                            `apkUrl` TEXT NOT NULL,
                            `apkFileName` TEXT NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `download_items` (
                            `id` TEXT NOT NULL PRIMARY KEY,
                            `status` TEXT NOT NULL,
                            `createdAtMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `tracked_products` (
                            `id` TEXT NOT NULL PRIMARY KEY,
                            `isPaused` INTEGER NOT NULL,
                            `createdAtMs` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE `wallpapers` (
                            `id` TEXT NOT NULL PRIMARY KEY,
                            `category` TEXT NOT NULL,
                            `isFavorite` INTEGER NOT NULL,
                            `popularityScore` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        db.execSQL(
            "INSERT INTO `fdroid_index_apps` (`packageName`, `name`, `summary`, `versionName`, `apkUrl`, `apkFileName`) " +
                "VALUES ('org.sample.app', 'Sample Foss', 'Test summary', '1.0.0', 'https://example.org/app.apk', 'app.apk')"
        )

        AppDatabaseMigrations.MIGRATION_18_19.migrate(db)
        AppDatabaseMigrations.MIGRATION_19_20.migrate(db)

        // Verify v18 row preserved with v19 default column added
        db.query("SELECT `packageName`, `sourceRepo` FROM `fdroid_index_apps` WHERE `packageName` = 'org.sample.app'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("org.sample.app", cursor.getString(0))
            assertEquals("FDROID", cursor.getString(1))
        }

        // Verify v19 table & all five v20 composite indexes exist
        val tables = mutableSetOf<String>()
        db.query("SELECT `name` FROM `sqlite_master` WHERE `type` = 'table'").use { cursor ->
            while (cursor.moveToNext()) tables.add(cursor.getString(0))
        }
        assertTrue(tables.contains("store_download_tasks"))

        val indexes = mutableSetOf<String>()
        db.query("SELECT `name` FROM `sqlite_master` WHERE `type` = 'index'").use { cursor ->
            while (cursor.moveToNext()) indexes.add(cursor.getString(0))
        }
        assertTrue(indexes.contains("index_catalog_apps_group_hiddenFromMainList"))
        assertTrue(indexes.contains("index_fdroid_index_apps_name_sourceRepo"))
        assertTrue(indexes.contains("index_download_items_status_createdAtMs"))
        assertTrue(indexes.contains("index_tracked_products_isPaused_createdAtMs"))
        assertTrue(indexes.contains("index_wallpapers_category_isFavorite_popularityScore"))

        helper.close()
        dbFile.delete()
    }

    @Test
    fun `room v20 in-memory db executes relation queries, pagination, and migration backup roundtrip`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            // Test @Relation join query (eliminates N+1)
            db.priceTrackerDao().upsertProduct(
                TrackedProductEntity(
                    id = "prod_1",
                    url = "https://example.com/item",
                    resolvedUrl = "https://example.com/item",
                    platform = "OTHER",
                    title = "Pixel Tablet"
                )
            )
            db.priceTrackerDao().insertPricePoint(
                PricePointEntity(productId = "prod_1", price = 399.0, timestampMs = 1000L, source = "TEST")
            )
            db.priceTrackerDao().insertPricePoint(
                PricePointEntity(productId = "prod_1", price = 349.0, timestampMs = 2000L, source = "TEST")
            )
            val withPoints = db.priceTrackerDao().observeProductsWithPricePoints().first()
            assertEquals(1, withPoints.size)
            assertEquals(2, withPoints.first().pricePoints.size)

            // Test FDroidAppDao pagination (#5)
            val fossSeed = (1..25).map { idx ->
                FDroidAppEntity(
                    packageName = "org.foss.app$idx",
                    name = "Foss Tool $idx",
                    summary = "Open source utility",
                    versionName = "1.$idx",
                    apkUrl = "https://f-droid.org/repo/app$idx.apk",
                    apkFileName = "app$idx.apk",
                    lastUpdatedMs = 1_000L + idx
                )
            }
            db.fdroidAppDao().upsertAll(fossSeed)
            val page1 = db.fdroidAppDao().getPaged(limit = 10, offset = 0)
            val page2 = db.fdroidAppDao().getPaged(limit = 10, offset = 10)
            assertEquals(10, page1.size)
            assertEquals(10, page2.size)
            assertTrue(page1.map { it.packageName }.intersect(page2.map { it.packageName }.toSet()).isEmpty())

            // Test MigrationBackupManager export -> wipe -> import roundtrip
            val prefs = PreferencesRepository(context, TokenCipher())
            val edgePrefs = EdgePanelPreferences(context)
            val updatePrefs = SelfUpdatePreferences(context)
            val backupManager = MigrationBackupManager(
                context = context,
                preferencesRepository = prefs,
                edgePanelPreferences = edgePrefs,
                selfUpdatePreferences = updatePrefs,
                quickNoteDao = db.quickNoteDao(),
                dnsRuleDao = db.dnsRuleDao(),
                clipboardDao = db.clipboardDao(),
                savedUserAppDao = db.savedUserAppDao(),
                automationDao = db.automationDao(),
                edgePanelDao = db.edgePanelDao(),
                catalogDao = db.catalogDao(),
                wallpaperDao = db.wallpaperDao(),
                downloadItemDao = db.downloadItemDao(),
                qrHistoryDao = db.qrHistoryDao(),
                scanPdfHistoryDao = db.scanPdfHistoryDao(),
                priceTrackerDao = db.priceTrackerDao()
            )

            db.quickNoteDao().upsert(QuickNoteEntity(title = "Backup Check", body = "Restore me", updatedAtMs = 5000L))
            db.dnsRuleDao().upsert(DnsRuleEntity(domain = "tracker.example.net", ruleType = "BLOCK"))

            val json = backupManager.buildBackupJsonSuspend()
            assertTrue(json.contains("A2Z_DROIDHUB_MIGRATION"))
            assertTrue(json.contains("Backup Check"))

            db.clearAllTables()
            assertTrue(db.quickNoteDao().observeAll().first().isEmpty())

            val summary = backupManager.importFromJsonString(json)
            assertTrue(summary.restoredSettings)
            assertEquals(1, summary.quickNotesCount)
            assertEquals(1, summary.dnsRulesCount)
            assertEquals("Backup Check", db.quickNoteDao().observeAll().first().first().title)
        } finally {
            db.close()
        }
    }

    @Test
    fun `security pin hasher uses salted pbkdf2 and constant time verification`() {
        val hash1 = SecurityPinHasher.hashPin("4829")
        val hash2 = SecurityPinHasher.hashPin("4829")

        assertTrue(SecurityPinHasher.isHashed(hash1))
        assertNotEquals("Salted hashes must differ per invocation", hash1, hash2)
        assertTrue(SecurityPinHasher.verifyPin("4829", hash1))
        assertTrue(SecurityPinHasher.verifyPin("4829", hash2))
        assertFalse(SecurityPinHasher.verifyPin("4820", hash1))
        assertFalse(SecurityPinHasher.verifyPin("", hash1))
        assertTrue(SecurityPinHasher.constantTimeStringEquals("abc123", "abc123"))
        assertFalse(SecurityPinHasher.constantTimeStringEquals("abc123", "abc124"))
    }

    @Test
    fun `web session manager persists sessions enforces expiry and revokes tokens`() {
        val nowMs = 1_000_000L
        WebSessionManager.init(context)
        WebSessionManager.revokeAll()

        val record = WebSessionManager.createSession(
            role = WebAccessRole.READ_WRITE,
            clientIp = "192.168.1.42",
            ttlMs = 30_000L,
            nowMs = nowMs
        )

        val valid = WebSessionManager.validate(record.token, nowMs + 10_000L)
        assertNotNull(valid)
        assertEquals(WebAccessRole.READ_WRITE, valid?.role)
        assertTrue(WebSessionManager.buildSessionCookieHeader("a2z_sid", record.token, maxAgeSeconds = 30).contains("HttpOnly"))
        assertTrue(WebSessionManager.buildClearCookieHeader("a2z_sid").contains("Max-Age=0"))

        // Expired token must be rejected
        assertNull(WebSessionManager.validate(record.token, nowMs + 31_000L))

        val second = WebSessionManager.createSession(role = WebAccessRole.READ_ONLY, clientIp = "192.168.1.99", ttlMs = 60_000L, nowMs = nowMs)
        WebSessionManager.revoke(second.token)
        assertNull(WebSessionManager.validate(second.token, nowMs + 1_000L))
    }

    @Test
    fun `rate limiter enforces request caps and auth brute-force lockouts`() {
        var nowMs = 10_000L
        val limiter = WebServerRateLimiter(
            maxRequestsPerMinute = 3,
            maxFailedAuthAttempts = 2,
            authLockoutMs = 5_000L,
            clockMs = { nowMs }
        )

        val ip = "192.168.1.25"
        assertTrue(limiter.checkRequestAllowed(ip).allowed)
        assertTrue(limiter.checkRequestAllowed(ip).allowed)
        assertTrue(limiter.checkRequestAllowed(ip).allowed)
        assertFalse(limiter.checkRequestAllowed(ip).allowed)

        assertTrue(limiter.checkAuthAllowed(ip).allowed)
        limiter.recordAuthResult(ip, success = false)
        assertTrue(limiter.checkAuthAllowed(ip).allowed)
        limiter.recordAuthResult(ip, success = false)
        assertFalse(limiter.checkAuthAllowed(ip).allowed)

        nowMs += 6_000L
        assertTrue(limiter.checkAuthAllowed(ip).allowed)
        nowMs += 65_000L
        assertTrue(limiter.checkRequestAllowed(ip).allowed)
    }

    @Test
    fun `safe path resolver blocks directory traversal and gzip helper compresses text payloads`() {
        val root = File(context.cacheDir, "safe_root_test").apply { mkdirs() }
        assertNull(SafePathResolver.resolveConfinedChildFile(root, "../../etc/passwd"))
        assertNull(SafePathResolver.resolveConfinedChildFile(root, "%2e%2e/%2e%2e/secret.txt"))
        assertNull(SafePathResolver.resolveConfinedChildFile(root, "bad\u0000name.txt"))

        val inside = SafePathResolver.resolveConfinedChildFile(root, "folder/note.txt")
        assertNotNull(inside)
        assertTrue(inside!!.canonicalPath.startsWith(root.canonicalPath))

        assertEquals("clean_name.mp4", SafePathResolver.sanitizeSingleFileName("../clean:name.mp4"))

        assertTrue(GzipResponseHelper.acceptsGzip("deflate, gzip, br"))
        assertTrue(GzipResponseHelper.shouldCompressMime("application/json; charset=utf-8", 1024))
        assertFalse(GzipResponseHelper.shouldCompressMime("video/mp4", 1024))
        val compressed = GzipResponseHelper.gzipBytes("hello ".repeat(64).toByteArray())
        assertTrue(compressed.size < 120)
        root.deleteRecursively()
    }

    @Test
    fun `lru cache ttl circuit breaker cooldown and idempotency guard work reliably`() {
        var nowMs = 5_000L
        val cache = InMemoryLruCache<String, String>(maxEntries = 10, defaultTtlMs = 1_000L, clockMs = { nowMs })
        cache.put("k1", "v1")
        assertEquals("v1", cache.get("k1"))
        nowMs += 2_000L
        assertNull(cache.get("k1"))

        val breaker = SourceCircuitBreaker(failureThreshold = 2, openCooldownMs = 10_000L, clockMs = { nowMs })
        assertTrue(breaker.allowRequest("github"))
        breaker.recordFailure("github", "503")
        assertTrue(breaker.allowRequest("github"))
        breaker.recordFailure("github", "503")
        assertFalse(breaker.allowRequest("github"))
        assertEquals(SourceCircuitBreaker.State.OPEN, breaker.getStatus("github").state)
        assertTrue(breaker.formatUnavailableMessage("GitHub", "github").contains("temporarily unavailable"))

        nowMs += 11_000L
        assertTrue(breaker.allowRequest("github"))
        breaker.recordSuccess("github")
        assertEquals(SourceCircuitBreaker.State.CLOSED, breaker.getStatus("github").state)

        assertTrue(ActionIdempotencyGuard.tryAcquire("dl:video1", minWindowMs = 2_000L, nowMs = nowMs))
        assertFalse(ActionIdempotencyGuard.tryAcquire("dl:video1", minWindowMs = 2_000L, nowMs = nowMs + 500L))
        assertTrue(ActionIdempotencyGuard.tryAcquire("dl:video1", minWindowMs = 2_000L, nowMs = nowMs + 2_500L))
        ActionIdempotencyGuard.release("dl:video1")
    }

    @Test
    fun `structured logger redacts secrets crash handler triggers safe mode and perf monitor calculates p95`() {
        val redacted = LocalStructuredLogger.redactSensitiveText(
            "Bearer secret_tok_999 token=abcd1234&pin=4321 email user@domain.org from 192.168.1.15"
        )
        assertFalse(redacted.contains("secret_tok_999"))
        assertFalse(redacted.contains("abcd1234"))
        assertFalse(redacted.contains("4321"))
        assertFalse(redacted.contains("user@domain.org"))
        assertFalse(redacted.contains("192.168.1.15"))

        LocalStructuredLogger.i(tag = "Network", message = "Fetched with token=secret123", requestId = "req-1")
        LocalStructuredLogger.e(tag = "Download", message = "Timeout error", requestId = "req-2")
        val logs = LocalStructuredLogger.snapshot()
        assertEquals(2, logs.size)
        assertFalse(logs.any { it.message.contains("secret123") })
        assertTrue(LocalStructuredLogger.exportFormattedText().contains("req-2"))

        // Safe Mode trigger after 3 rapid crashes
        val baseTime = 1_000_000L
        assertFalse(GlobalCrashHandler.recordCrashAndCheckSafeMode(context, nowMs = baseTime, versionCode = 20100000))
        assertFalse(GlobalCrashHandler.recordCrashAndCheckSafeMode(context, nowMs = baseTime + 5_000L, versionCode = 20100000))
        assertTrue(GlobalCrashHandler.recordCrashAndCheckSafeMode(context, nowMs = baseTime + 10_000L, versionCode = 20100000))

        // PerformanceMonitor median/p95 + slow screen warning
        PerformanceMonitor.markAppProcessStart(1_000L)
        PerformanceMonitor.markFirstFrameRendered(1_320L)
        (1..20).forEach { i -> PerformanceMonitor.recordHttpLatency(i * 100L) }
        PerformanceMonitor.updateRouteStats(
            listOf(RouteFrameStats(route = "store", totalFrames = 20, jankFrames = 5, maxFrameMs = 42L))
        )
        val snap = PerformanceMonitor.snapshot()
        assertTrue(snap.coldStartMs >= 1L)
        assertEquals(20, snap.totalNetworkRequests)
        assertEquals(1000L, snap.medianRequestLatencyMs)
        assertEquals(1900L, snap.p95RequestLatencyMs)
        assertTrue(snap.hasSlowScreenWarning)
    }

    @Test
    fun `media platform detector covers 29 platforms and direct html extractor parses streams`() {
        assertEquals(29, MediaPlatformDetector.popularPlatforms.size)
        assertEquals("YOUTUBE", MediaPlatformDetector.detectPlatform("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("INSTAGRAM", MediaPlatformDetector.detectPlatform("https://www.instagram.com/reel/abc123/"))
        assertEquals("TIKTOK", MediaPlatformDetector.detectPlatform("https://www.tiktok.com/@user/video/123"))
        assertEquals("DIRECT_VIDEO", MediaPlatformDetector.detectPlatform("https://cdn.example.com/clip.mp4?token=1"))
        assertEquals("DIRECT_AUDIO", MediaPlatformDetector.detectPlatform("https://cdn.example.com/track.mp3"))
        assertEquals("DIRECT_FILE", MediaPlatformDetector.detectPlatform("https://github.com/org/app/releases/download/v1/app.apk"))

        val html = """
            <html>
              <head>
                <title>Test Page</title>
                <meta property="og:title" content="Direct Stream Clip" />
                <meta property="og:video" content="/streams/video_hd.mp4" />
                <meta property="og:audio" content="https://cdn.example.org/audio/track.mp3" />
                <meta property="og:image" content="https://cdn.example.org/thumb.webp" />
              </head>
            </html>
        """.trimIndent()
        val parsed = DirectHtmlMediaExtractor.parseFromHtml("https://example.org/watch/12", html)
        assertNotNull(parsed)
        assertEquals("Direct Stream Clip", parsed!!.title)
        assertEquals("https://example.org/streams/video_hd.mp4", parsed.sourceUrl)
        assertEquals(1, parsed.videoOptions.size)
        assertEquals(1, parsed.audioOptions.size)
        assertEquals("mp4", parsed.videoOptions.first().extension)
        assertEquals("mp3", parsed.audioOptions.first().extension)
    }

    @Test
    fun `app logs screen filters entries with 400ms debounce without crash`() {
        LocalStructuredLogger.i(tag = "UI", message = "Diagnostic entry initialized", requestId = "ui-1")
        LocalStructuredLogger.w(tag = "Sync", message = "Rate limited retry scheduled", requestId = "ui-2")

        composeTestRule.setContent {
            DroidHubTheme {
                AppLogsScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("app_logs_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_logs_copy_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("app_logs_search_input").performTextInput("Diagnostic")
        composeTestRule.mainClock.advanceTimeBy(450L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Diagnostic entry initialized").assertIsDisplayed()
    }

    @Test
    fun `performance monitor screen renders metrics and action controls without crash`() {
        PerformanceMonitor.updateRouteStats(
            listOf(RouteFrameStats(route = "dashboard", totalFrames = 30, jankFrames = 1, maxFrameMs = 22L))
        )

        composeTestRule.setContent {
            DroidHubTheme {
                PerformanceMonitorScreen(onBack = {})
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("perf_copy_report_btn").assertIsDisplayed()
        composeTestRule.onNodeWithTag("perf_refresh_btn").assertIsDisplayed()
    }

    @Test
    fun `ds skeleton list and ds empty state render consistently`() {
        composeTestRule.setContent {
            DroidHubTheme {
                androidx.compose.foundation.layout.Column {
                    DsSkeletonList(count = 2)
                    DsEmptyState(
                        icon = Icons.Rounded.Inbox,
                        message = "Nothing queued yet.",
                        actionLabel = "Refresh",
                        onAction = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ds_skeleton_list").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ds_empty_state").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ds_empty_action_btn").assertIsDisplayed()
    }
}
