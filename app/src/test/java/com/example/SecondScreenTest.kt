package com.example

import com.example.feature.tools.secondscreen.SecondScreenClient
import com.example.feature.tools.secondscreen.SecondScreenQuality
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondScreenTest {

    @Test
    fun discoveryReplyParsing_extractsHostPortAndDisplayCount() {
        val host = SecondScreenClient.parseDiscoveryReply(
            "A2Z_SCREEN_HERE|Studio PC|48730|2",
            "192.168.1.88",
            5000L
        )
        assertNotNull(host)
        assertEquals("Studio PC", host!!.name)
        assertEquals("192.168.1.88", host.host)
        assertEquals(48730, host.port)
        assertEquals(2, host.displayCount)

        assertNull(SecondScreenClient.parseDiscoveryReply("WRONG|PC|48730|1", "192.168.1.88"))
        assertNull(SecondScreenClient.parseDiscoveryReply("A2Z_SCREEN_HERE|PC|0|1", "192.168.1.88"))
    }

    @Test
    fun videoFramePayload_unpacksDimensionsExtendedFlagAndJpegBytes() {
        // width = 1920 (0x0780), height = 1080 (0x0438), isExtended = 1
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())
        val packet = byteArrayOf(
            0x01,
            0x07, 0x80.toByte(),
            0x04, 0x38,
            0x01
        ) + fakeJpeg

        val parsed = SecondScreenClient.parseVideoFramePayload(packet)
        assertNotNull(parsed)
        assertEquals(1920, parsed!!.width)
        assertEquals(1080, parsed.height)
        assertTrue(parsed.isExtended)
        assertArrayEquals(fakeJpeg, parsed.jpegBytes)

        // Mirror mode flag = 0
        val mirrorPacket = packet.clone().apply { this[5] = 0x00 }
        val mirrorParsed = SecondScreenClient.parseVideoFramePayload(mirrorPacket)
        assertFalse(mirrorParsed!!.isExtended)

        // Truncated or unknown frame type returns null safely
        assertNull(SecondScreenClient.parseVideoFramePayload(byteArrayOf(0x01, 0x00)))
        assertNull(SecondScreenClient.parseVideoFramePayload(byteArrayOf(0x09, 0, 10, 0, 10, 0, 1, 2)))
    }

    @Test
    fun touchCoordinateMapping_handlesLetterboxingAndClamping() {
        // Portrait phone box 1000x2000 displaying a 16:9 frame (1920x1080 -> drawn 1000 x 562.5 centered at Y=718.75..1281.25)
        val center = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
            pointerX = 500f,
            pointerY = 1000f,
            boxW = 1000f,
            boxH = 2000f,
            frameW = 1920,
            frameH = 1080
        )
        assertEquals(0.5f, center.nx, 0.01f)
        assertEquals(0.5f, center.ny, 0.01f)

        // Touch inside top letterbox area clamps cleanly to y=0
        val topBar = SecondScreenClient.mapTouchToNormalizedDisplayCoords(
            pointerX = 250f,
            pointerY = 100f,
            boxW = 1000f,
            boxH = 2000f,
            frameW = 1920,
            frameH = 1080
        )
        assertEquals(0.25f, topBar.nx, 0.01f)
        assertEquals(0f, topBar.ny, 0.001f)

        val touchJson = SecondScreenClient.buildTouchCommandJson("click", 0.42f, 0.75f)
        assertTrue(touchJson.contains("\"cmd\":\"touch\""))
        assertTrue(touchJson.contains("\"action\":\"click\""))

        val qJson = SecondScreenClient.buildQualityCommandJson(SecondScreenQuality.SMOOTH)
        assertTrue(qJson.contains("\"quality\":\"SMOOTH\""))
    }
}
