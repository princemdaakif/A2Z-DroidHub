package com.example

import com.example.core.network.LanInterfaceType
import com.example.core.network.NetworkAddressResolver
import com.example.core.network.RawInterfaceIp
import com.example.core.network.SubnetCheckStatus
import com.example.feature.pclink.PcLinkClipboardItem
import com.example.feature.pclink.PcLinkHttpServer
import com.example.feature.pclink.PcLinkLogic
import fi.iki.elonen.NanoHTTPD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.util.zip.ZipInputStream

class PcLinkHubUpgradeTest {

    @Test
    fun sanitizeName_stripsPathTraversalAndIllegalChars() {
        assertEquals("secret.txt", PcLinkLogic.sanitizeName("../../etc/secret.txt"))
        assertEquals("my_file_1.png", PcLinkLogic.sanitizeName("my:file*1.png"))
        assertEquals("fallback", PcLinkLogic.sanitizeName("..", "fallback"))
        assertEquals("fallback", PcLinkLogic.sanitizeName("   ", "fallback"))
    }

    @Test
    fun previewKindAndMimeType_classifiesMediaTextAndPdf() {
        assertEquals("image", PcLinkLogic.previewKindOf("photo.JPG"))
        assertEquals("video", PcLinkLogic.previewKindOf("clip.mp4"))
        assertEquals("audio", PcLinkLogic.previewKindOf("song.flac"))
        assertEquals("text", PcLinkLogic.previewKindOf("notes.md"))
        assertEquals("pdf", PcLinkLogic.previewKindOf("invoice.pdf"))
        assertEquals("file", PcLinkLogic.previewKindOf("archive.bin"))
        assertEquals("video/mp4", PcLinkLogic.mimeTypeOf("clip.mp4"))
        assertEquals("application/pdf", PcLinkLogic.mimeTypeOf("invoice.pdf"))
    }

    @Test
    fun parseHttpRange_handlesOpenBoundedAndSuffixRanges() {
        assertEquals(0L..9L, PcLinkLogic.parseHttpRange("bytes=0-9", 100L))
        assertEquals(50L..99L, PcLinkLogic.parseHttpRange("bytes=50-", 100L))
        assertEquals(80L..99L, PcLinkLogic.parseHttpRange("bytes=-20", 100L))
        assertEquals(0L..99L, PcLinkLogic.parseHttpRange("bytes=0-999", 100L))
        assertNull(PcLinkLogic.parseHttpRange("bytes=150-200", 100L))
        assertNull(PcLinkLogic.parseHttpRange("invalid", 100L))
    }

    @Test
    fun idleTimer_computesRemainingSecondsAndExpiry() {
        val t0 = 1_000_000L
        assertEquals(900, PcLinkLogic.computeIdleRemainingSeconds(t0, t0, 15))
        assertEquals(300, PcLinkLogic.computeIdleRemainingSeconds(t0, t0 + 10 * 60_000L, 15))
        assertFalse(PcLinkLogic.isIdleExpired(t0, t0 + 14 * 60_000L, 15))
        assertTrue(PcLinkLogic.isIdleExpired(t0, t0 + 15 * 60_000L, 15))
        assertFalse(PcLinkLogic.isIdleExpired(t0, t0 + 999 * 60_000L, 0))
    }

    @Test
    fun httpServer_healthPinListClipboardRangeZipAndReadOnlyEnforced() {
        val rootDir = Files.createTempDirectory("pclink_srv_test").toFile()
        val docsDir = File(rootDir, "docs").apply { mkdirs() }
        File(rootDir, "sample.txt").writeText("HelloDroidHub")
        File(docsDir, "readme.md").writeText("# Docs inside zip")

        var clipCurrent = "PhoneClip"
        val clipHistory = mutableListOf(
            PcLinkClipboardItem(id = 1L, timestampMs = 1000L, source = "Phone", text = "PhoneClip")
        )

        val server = PcLinkHttpServer(
            context = null,
            port = 0,
            rootDir = rootDir,
            rootLabel = "Test Root",
            pin4 = "1234",
            requirePin = true,
            readOnly = false,
            onGetClipboard = { clipCurrent to clipHistory.toList() },
            onSetClipboardFromPc = { txt ->
                clipCurrent = txt
                clipHistory.add(0, PcLinkClipboardItem(id = 2L, timestampMs = 2000L, source = "PC", text = txt))
            }
        )

        try {
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            val base = "http://127.0.0.1:${server.listeningPort}"

            // 1. /health responds 200 without PIN
            val healthConn = open("$base/health")
            assertEquals(200, healthConn.responseCode)
            assertTrue(readBody(healthConn).contains("PC Link"))

            // 2. /api/list blocks unauthenticated requests
            val unauthConn = open("$base/api/list")
            assertEquals(401, unauthConn.responseCode)

            // 3. /api/list with valid PIN returns files
            val listConn = open("$base/api/list?pin=1234")
            assertEquals(200, listConn.responseCode)
            val listJson = readBody(listConn)
            assertTrue(listJson.contains("\"sample.txt\""))
            assertTrue(listJson.contains("\"docs\""))

            // 4. /stream honors HTTP Range 206 Partial Content
            val rangeConn = open("$base/stream?path=sample.txt&pin=1234").apply {
                setRequestProperty("Range", "bytes=0-4")
            }
            assertEquals(206, rangeConn.responseCode)
            assertEquals("bytes 0-4/13", rangeConn.getHeaderField("Content-Range"))
            assertEquals("Hello", readBody(rangeConn))

            // 5. /zip streams a valid ZIP archive
            val zipConn = open("$base/zip?path=docs&pin=1234")
            assertEquals(200, zipConn.responseCode)
            val zipBytes = zipConn.inputStream.readBytes()
            val entries = mutableListOf<String>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var e = zis.nextEntry
                while (e != null) {
                    entries += e.name
                    e = zis.nextEntry
                }
            }
            assertTrue("Expected readme.md inside zip, got $entries", entries.contains("readme.md"))

            // 6. /api/clipboard POST -> GET round trip
            val clipPost = open("$base/api/clipboard?pin=1234", method = "POST", formBody = "text=HelloFromPC")
            assertEquals(200, clipPost.responseCode)
            val clipGet = open("$base/api/clipboard?pin=1234")
            assertEquals(200, clipGet.responseCode)
            val clipJson = readBody(clipGet)
            assertTrue(clipJson.contains("HelloFromPC"))

            // 7. Read-Only mode strictly blocks /mkdir and /delete
            server.readOnly = true
            val roMkdir = open("$base/mkdir?pin=1234", method = "POST", formBody = "parent=&name=blocked")
            assertEquals(403, roMkdir.responseCode)
            val roDelete = open("$base/delete?pin=1234", method = "POST", formBody = "path=sample.txt")
            assertEquals(403, roDelete.responseCode)
            assertTrue("sample.txt must still exist in read-only mode", File(rootDir, "sample.txt").exists())
        } finally {
            runCatching { server.stop() }
            rootDir.deleteRecursively()
        }
    }

    private fun open(url: String, method: String = "GET", formBody: String? = null): HttpURLConnection {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 5000
            instanceFollowRedirects = false
            if (formBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                outputStream.use { it.write(formBody.toByteArray(Charsets.UTF_8)) }
            }
        }
        return conn
    }

    private fun readBody(conn: HttpURLConnection): String {
        val stream = if (conn.responseCode in 200..399) conn.inputStream else conn.errorStream
        return stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
    }

    @Test
    fun subnetCheck_detectsEthernetCrossSubnetMismatchAndSameSubnet() {
        val mismatch = NetworkAddressResolver.analyzeSubnetCompatibility("192.168.1.65", "172.21.12.65:8080")
        assertEquals(SubnetCheckStatus.SUBNET_MISMATCH, mismatch.status)
        assertEquals("192.168.1", mismatch.phonePrefix)
        assertEquals("172.21.12", mismatch.pcPrefix)
        assertTrue(mismatch.advice.contains("Ethernet"))

        val same = NetworkAddressResolver.analyzeSubnetCompatibility("192.168.1.65", "http://192.168.1.42:8080")
        assertEquals(SubnetCheckStatus.SAME_SUBNET, same.status)

        val selfIp = NetworkAddressResolver.analyzeSubnetCompatibility("192.168.1.65", "192.168.1.65")
        assertEquals(SubnetCheckStatus.EXACT_SAME_IP, selfIp.status)

        val invalid = NetworkAddressResolver.analyzeSubnetCompatibility("192.168.1.65", "999.1.2.3")
        assertEquals(SubnetCheckStatus.INVALID, invalid.status)
    }

    @Test
    fun interfaceClassification_recognizesNcmUsbTetheringAndExcludesCellular() {
        val raw = listOf(
            RawInterfaceIp(interfaceName = "rmnet_data0", ipAddress = "10.220.4.5"),
            RawInterfaceIp(interfaceName = "tun0", ipAddress = "10.0.0.2"),
            RawInterfaceIp(interfaceName = "ncm0", ipAddress = "192.168.42.129"),
            RawInterfaceIp(interfaceName = "ap0", ipAddress = "192.168.43.1"),
            RawInterfaceIp(interfaceName = "wlan0", ipAddress = "192.168.1.65")
        )
        val ranked = NetworkAddressResolver.buildEntriesFromRaw(raw)
        assertEquals(3, ranked.size)
        assertEquals(LanInterfaceType.WIFI, ranked[0].type)
        assertEquals("192.168.1.65", ranked[0].ipAddress)
        assertEquals(LanInterfaceType.HOTSPOT, ranked[1].type)
        assertEquals(LanInterfaceType.USB_TETHER, ranked[2].type)
        assertEquals("ncm0", ranked[2].interfaceName)
    }

    @Test
    fun usbReverseHelpers_buildExactCommandAndLocalhostUrl() {
        assertEquals("adb reverse tcp:8080 tcp:8080", PcLinkLogic.buildUsbReverseCommand(8080))
        assertEquals("http://localhost:8080/?pin=6652", PcLinkLogic.buildUsbLocalhostUrl(8080, "6652", requirePin = true))
        assertEquals("http://localhost:8080", PcLinkLogic.buildUsbLocalhostUrl(8080, "6652", requirePin = false))
    }

    @Test
    fun httpServer_pingAndHeaderPinAuthWorkOverWildcardAndLoopback() {
        val rootDir = Files.createTempDirectory("pclink_ping_test").toFile()
        File(rootDir, "check.txt").writeText("ok")
        val server = PcLinkHttpServer(
            context = null,
            port = 0,
            rootDir = rootDir,
            rootLabel = "Ping Root",
            pin4 = "6652",
            requirePin = true
        )
        try {
            server.start(NanoHTTPD.SOCKET_READ_TIMEOUT, false)
            val base = "http://127.0.0.1:${server.listeningPort}"

            val pingConn = open("$base/api/ping")
            assertEquals(200, pingConn.responseCode)
            assertTrue(readBody(pingConn).contains("PC Link"))

            val headerAuthConn = open("$base/api/list").apply {
                setRequestProperty("X-DroidHub-Pin", "6652")
            }
            assertEquals(200, headerAuthConn.responseCode)
            assertTrue(readBody(headerAuthConn).contains("check.txt"))
        } finally {
            runCatching { server.stop() }
            rootDir.deleteRecursively()
        }
    }
}
