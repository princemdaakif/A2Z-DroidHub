package com.example

import com.example.feature.tools.espflash.Esp32ProtocolCodec
import com.example.feature.tools.espflash.EspChipFamily
import com.example.feature.tools.espflash.FirmwareImageEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Esp32FlasherTest {

    @Test
    fun slipEncodeDecode_roundTripsSpecialControlBytes() {
        val raw = byteArrayOf(
            0x01,
            Esp32ProtocolCodec.SLIP_END,
            0x55,
            Esp32ProtocolCodec.SLIP_ESC,
            0x7F
        )
        val encoded = Esp32ProtocolCodec.slipEncode(raw)
        assertEquals(Esp32ProtocolCodec.SLIP_END, encoded.first())
        assertEquals(Esp32ProtocolCodec.SLIP_END, encoded.last())

        val reader = Esp32ProtocolCodec.SlipFrameReader()
        // Feed in split chunks to test streaming framing
        val part1 = reader.feed(encoded.copyOfRange(0, 4))
        assertTrue(part1.isEmpty())
        val part2 = reader.feed(encoded.copyOfRange(4, encoded.size))
        assertEquals(1, part2.size)
        assertArrayEquals(raw, part2[0])
    }

    @Test
    fun chipMagicAndJedecFlashSize_decodeAccurately() {
        assertEquals(EspChipFamily.ESP32, Esp32ProtocolCodec.identifyChipFromMagic(0x00F01D83L))
        assertEquals(EspChipFamily.ESP32_S3, Esp32ProtocolCodec.identifyChipFromMagic(0x00000009L))
        assertEquals(EspChipFamily.ESP32_C3, Esp32ProtocolCodec.identifyChipFromMagic(0x6921506FL))
        assertEquals(EspChipFamily.ESP8266, Esp32ProtocolCodec.identifyChipFromMagic(0xFFF0C101L))
        assertNull(Esp32ProtocolCodec.identifyChipFromMagic(0xDEADBEEFL))

        // JEDEC capacity code 0x16 (byte 2) = 4 MB, 0x18 = 16 MB
        assertEquals(4L * 1024L * 1024L, Esp32ProtocolCodec.decodeJedecFlashSizeBytes(0x1640C8L))
        assertEquals(16L * 1024L * 1024L, Esp32ProtocolCodec.decodeJedecFlashSizeBytes(0x1840EFL))
        assertNull(Esp32ProtocolCodec.decodeJedecFlashSizeBytes(0xFFFFFFL))
    }

    @Test
    fun checksumAndResponseParsing_matchRomProtocol() {
        val data = byteArrayOf(0x11, 0x22, 0x33)
        val expectedXor = Esp32ProtocolCodec.CHECKSUM_SEED xor 0x11 xor 0x22 xor 0x33
        assertEquals(expectedXor, Esp32ProtocolCodec.computeXorChecksum(data))

        // Build synthetic ROM READ_REG response with 2-byte [0x00, 0x00] status
        val fakeResp = byteArrayOf(
            0x01, 0x0A, 0x02, 0x00, // dir=1, cmd=READ_REG, size=2
            0x83.toByte(), 0x1D, 0xF0.toByte(), 0x00, // value=0x00F01D83 LE
            0x00, 0x00 // status ok
        )
        val parsed = Esp32ProtocolCodec.parseResponsePacket(fakeResp)!!
        assertTrue(parsed.isOk)
        assertEquals(0x00F01D83L, parsed.value)

        val asciiMd5 = "d41d8cd98f00b204e9800998ecf8427e".toByteArray(Charsets.US_ASCII)
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Esp32ProtocolCodec.extractMd5HexFromResponse(asciiMd5))
    }

    @Test
    fun validateFirmwareImages_checksFitAndOverlap() {
        val flash4Mb = 4L * 1024L * 1024L
        val valid = listOf(
            FirmwareImageEntry("1", "u1", "bootloader.bin", 28 * 1024L, 0x1000L),
            FirmwareImageEntry("2", "u2", "partitions.bin", 3072L, 0x8000L),
            FirmwareImageEntry("3", "u3", "firmware.bin", 1200 * 1024L, 0x10000L)
        )
        val ok = Esp32ProtocolCodec.validateFirmwareImages(valid, flash4Mb)
        assertTrue(ok.isValid)
        assertTrue(ok.fitsInFlash)

        val tooBig = listOf(
            FirmwareImageEntry("3", "u3", "huge.bin", 4L * 1024L * 1024L, 0x10000L)
        )
        val failFit = Esp32ProtocolCodec.validateFirmwareImages(tooBig, flash4Mb)
        assertFalse(failFit.isValid)
        assertFalse(failFit.fitsInFlash)
        assertTrue(failFit.errorMessage!!.contains("does not fit"))

        val overlap = listOf(
            FirmwareImageEntry("1", "u1", "bootloader.bin", 64 * 1024L, 0x1000L),
            FirmwareImageEntry("2", "u2", "partitions.bin", 4 * 1024L, 0x8000L)
        )
        val failOverlap = Esp32ProtocolCodec.validateFirmwareImages(overlap, flash4Mb)
        assertFalse(failOverlap.isValid)
        assertTrue(failOverlap.errorMessage!!.contains("overlaps"))
    }
}
