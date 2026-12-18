package com.example

import com.example.data.local.CatalogAppEntity
import com.example.feature.store.ApkDownloadInstallManager
import com.example.feature.store.DownloadPhase
import com.example.feature.store.DownloadTaskState
import com.example.feature.store.OnlineAppSearchRepository
import com.example.feature.store.formatPlayStoreDownloadSubtitle
import com.example.feature.transfer.HttpRequestContext
import com.example.feature.transfer.LocalHttpHandler
import com.example.feature.transfer.LocalHttpResponse
import com.example.feature.transfer.LocalShareHttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class UpgradeReliabilityAndStoreTest {

    @Test
    fun localShareHttpServer_answersHealthHtmlFaviconHeadOptionsAndRangeWithoutHanging() = runBlocking {
        val tempFile = File.createTempFile("a2z_http_test_", ".bin").apply {
            writeBytes("0123456789ABCDEF".toByteArray(Charsets.UTF_8))
        }
        val server = LocalShareHttpServer(
            context = null,
            serviceId = "unit_test_http",
            serviceLabel = "UnitTest",
            preferredPort = 8095,
            handler = object : LocalHttpHandler {
                override suspend fun handleGetOrHead(request: HttpRequestContext): LocalHttpResponse {
                    return when (request.path) {
                        "/download" -> LocalHttpResponse.FileStream(
                            file = tempFile,
                            downloadName = "sample.bin",
                            mimeType = "application/octet-stream"
                        )
                        else -> LocalHttpResponse.Text(body = "<h1>A2Z OK</h1>")
                    }
                }
            }
        )

        val port = server.start()
        try {
            assertTrue(port in 8080..8099)

            // 1. /health
            val healthConn = (URL("http://127.0.0.1:$port/health").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(200, healthConn.responseCode)
            val healthBody = healthConn.inputStream.bufferedReader().readText()
            assertTrue(healthBody.contains("\"ok\":true"))
            healthConn.disconnect()

            // 2. / (root HTML)
            val rootConn = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(200, rootConn.responseCode)
            assertTrue(rootConn.inputStream.bufferedReader().readText().contains("A2Z OK"))
            rootConn.disconnect()

            // 3. /favicon.ico -> 204
            val favConn = (URL("http://127.0.0.1:$port/favicon.ico").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(204, favConn.responseCode)
            favConn.disconnect()

            // 4. OPTIONS / -> 204
            val optConn = (URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection).apply {
                requestMethod = "OPTIONS"
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(204, optConn.responseCode)
            optConn.disconnect()

            // 5. HEAD /download -> 200 with Content-Length
            val headConn = (URL("http://127.0.0.1:$port/download").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(200, headConn.responseCode)
            assertEquals(16, headConn.contentLength)
            headConn.disconnect()

            // 6. GET /download full
            val getConn = (URL("http://127.0.0.1:$port/download").openConnection() as HttpURLConnection).apply {
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(200, getConn.responseCode)
            assertEquals("0123456789ABCDEF", getConn.inputStream.bufferedReader().readText())
            getConn.disconnect()

            // 7. GET /download with Range: bytes=2-5 -> 206 Partial Content
            val rangeConn = (URL("http://127.0.0.1:$port/download").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Range", "bytes=2-5")
                connectTimeout = 2000
                readTimeout = 2000
            }
            assertEquals(206, rangeConn.responseCode)
            assertEquals("2345", rangeConn.inputStream.bufferedReader().readText())
            rangeConn.disconnect()
        } finally {
            server.stop()
            tempFile.delete()
        }
    }

    @Test
    fun parseGitHubRepoSlug_handlesUrlsBranchesGitSuffixesAndInvalidInputs() {
        assertEquals("FossifyOrg" to "Gallery", OnlineAppSearchRepository.parseGitHubRepoSlug("FossifyOrg/Gallery"))
        assertEquals(
            "MorpheApp" to "morphe-patches",
            OnlineAppSearchRepository.parseGitHubRepoSlug("https://github.com/MorpheApp/morphe-patches")
        )
        assertEquals(
            "ReVanced" to "GmsCore",
            OnlineAppSearchRepository.parseGitHubRepoSlug("https://github.com/ReVanced/GmsCore/releases/latest")
        )
        assertEquals(
            "bitwarden" to "android",
            OnlineAppSearchRepository.parseGitHubRepoSlug("github.com/bitwarden/android.git")
        )
        assertNull(OnlineAppSearchRepository.parseGitHubRepoSlug("not a repo slug"))
        assertNull(OnlineAppSearchRepository.parseGitHubRepoSlug("apps/store"))
    }

    @Test
    fun trustedHosts_resumeMode_partFiles_andPausedSubtitleWorkReliably() {
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://f-droid.org/repo/app.apk"))
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://apt.izzysoft.de/fdroid/repo/app.apk"))
        assertTrue(ApkDownloadInstallManager.isTrustedDownloadHost("https://objects.githubusercontent.com/a/b.apk"))
        assertFalse(ApkDownloadInstallManager.isTrustedDownloadHost("https://evil.example.com/a.apk"))

        assertTrue(ApkDownloadInstallManager.computeResumeWriteMode(httpCode = 206, existingBytes = 1024L))
        assertFalse(ApkDownloadInstallManager.computeResumeWriteMode(httpCode = 200, existingBytes = 1024L))
        assertFalse(ApkDownloadInstallManager.computeResumeWriteMode(httpCode = 206, existingBytes = 0L))

        val dir = File("/tmp/a2z_store_dl")
        val app = CatalogAppEntity(
            id = "fd:org.example.app",
            name = "Example App",
            packageName = "org.example.app",
            githubRepo = "org.example.app",
            category = "Tools",
            group = "ONLINE",
            description = "Test",
            iconCode = "EX",
            remoteVersionCode = 42L,
            apkFileName = "example.apk"
        )
        val part = ApkDownloadInstallManager.buildPartFile(dir, app)
        val finalApk = ApkDownloadInstallManager.buildFinalApkFile(dir, app)
        assertTrue(part.name.endsWith(".part"))
        assertEquals("${finalApk.name}.part", part.name)

        val pausedSubtitle = formatPlayStoreDownloadSubtitle(
            DownloadTaskState(
                appId = app.id,
                appName = app.name,
                phase = DownloadPhase.PAUSED,
                progress = 0.5f,
                downloadedBytes = 512 * 1024L,
                totalBytes = 1024 * 1024L
            )
        )
        assertNotNull(pausedSubtitle)
        assertTrue(pausedSubtitle!!.contains("Paused"))
        assertTrue(pausedSubtitle.contains("50%"))
    }
}
