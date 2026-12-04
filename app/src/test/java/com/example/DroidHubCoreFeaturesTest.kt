package com.example

import com.example.feature.downloader.MediaPlatformDetector
import com.example.feature.downloader.PendingDownloadUrlHolder
import com.example.feature.transfer.TransferCrypto
import com.example.feature.transfer.TransferNetworkUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DroidHubCoreFeaturesTest {

    @Test
    fun transferCrypto_fourDigitPairingAndAesRoundTrip() {
        val code = TransferCrypto.generateFourDigitCode()
        assertEquals(4, code.length)
        assertTrue(code.all { it.isDigit() })

        val key = TransferCrypto.deriveKeyFromPairingCode(code)
        val payload = "A2Z DroidHub Encrypted Transfer Payload".toByteArray(Charsets.UTF_8)
        val (iv, encrypted) = TransferCrypto.encryptChunk(payload, payload.size, key)
        val decrypted = TransferCrypto.decryptChunk(iv, encrypted, key)
        assertArrayEquals(payload, decrypted)

        val crc1 = TransferCrypto.crc32(payload)
        val crc2 = TransferCrypto.crc32(payload)
        assertEquals(crc1, crc2)
    }

    @Test
    fun transferNetworkUtils_pathTraversalBlocked() {
        val root = File(System.getProperty("java.io.tmpdir"), "droidhub_confinement_test").apply { mkdirs() }
        try {
            val safe = TransferNetworkUtils.resolveConfinedChildFile(root, "photos/img_01.jpg")
            assertTrue(safe.canonicalPath.startsWith(root.canonicalPath))

            val escaped = TransferNetworkUtils.resolveConfinedChildFile(root, "../../etc/passwd")
            assertTrue(escaped.canonicalPath.startsWith(root.canonicalPath))
            assertFalse(escaped.canonicalPath.contains(".."))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun downloader_platformDetectionAndUrlExtraction() {
        val raw = "Check out this clip https://youtu.be/dQw4w9WgXcQ?si=test right now"
        val extracted = MediaPlatformDetector.extractFirstUrl(raw)
        assertEquals("https://youtu.be/dQw4w9WgXcQ?si=test", extracted)

        val platform = MediaPlatformDetector.detectPlatform(extracted!!)
        assertEquals("YOUTUBE", platform)

        PendingDownloadUrlHolder.offer(extracted)
        assertEquals(extracted, PendingDownloadUrlHolder.consume())
        assertNull(PendingDownloadUrlHolder.consume())
    }

    @Test
    fun downloader_nonUrlReturnsNull() {
        val extracted = MediaPlatformDetector.extractFirstUrl("Just some plain text without links")
        assertNull(extracted)
        assertFalse("".isNotBlank())
    }
}
