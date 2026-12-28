package com.example

import com.example.feature.tools.serial.SerialChipFamily
import com.example.feature.tools.serial.SerialTerminalUiState
import com.example.feature.tools.serial.TerminalLine
import com.example.feature.tools.serial.UsbSerialCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SerialTerminalTest {

    @Test
    fun detectChipFamily_identifiesAllSupportedAdapters() {
        assertEquals(
            SerialChipFamily.CH340,
            UsbSerialCodec.detectChipFamily(0x1A86, 0x7523, hasCdcCommInterface = false)
        )
        assertEquals(
            SerialChipFamily.CDC_ACM,
            UsbSerialCodec.detectChipFamily(0x1A86, 0x55D4, hasCdcCommInterface = true)
        )
        assertEquals(
            SerialChipFamily.CP210X,
            UsbSerialCodec.detectChipFamily(0x10C4, 0xEA60, hasCdcCommInterface = false)
        )
        assertEquals(
            SerialChipFamily.FTDI,
            UsbSerialCodec.detectChipFamily(0x0403, 0x6001, hasCdcCommInterface = false)
        )
        assertEquals(
            SerialChipFamily.CDC_ACM,
            UsbSerialCodec.detectChipFamily(0x303A, 0x1001, hasCdcCommInterface = true)
        )
        assertNull(
            UsbSerialCodec.detectChipFamily(0x9999, 0x1111, hasCdcCommInterface = false)
        )
    }

    @Test
    fun cdcAndCp210xPayloads_encodeLittleEndianBaudRate() {
        val cdc = UsbSerialCodec.buildCdcLineCoding(115200)
        // 115200 = 0x0001C200 -> LE: 0x00, 0xC2, 0x01, 0x00, stop=0, parity=0, data=8
        assertArrayEquals(
            byteArrayOf(0x00, 0xC2.toByte(), 0x01, 0x00, 0x00, 0x00, 0x08),
            cdc
        )

        val cp = UsbSerialCodec.buildCp210xBaudPayload(9600)
        // 9600 = 0x00002580 -> LE: 0x80, 0x25, 0x00, 0x00
        assertArrayEquals(
            byteArrayOf(0x80.toByte(), 0x25, 0x00, 0x00),
            cp
        )
    }

    @Test
    fun ftdiAndCh340BaudDivisors_produceValidRegisters() {
        val (ftdi115200Val, _) = UsbSerialCodec.computeFtdiBaudDivisor(115200)
        // 3,000,000 / 115200 = 26.04 -> intDivisor 26 (0x001A)
        assertEquals(26, ftdi115200Val and 0x3FFF)

        val (ch115200Val, ch0f2c) = UsbSerialCodec.computeCh340BaudRegisters(115200)
        // 12,000,000 / 115200 = 104 -> 256 - 104 = 152 (0x98), factor=3 + 0x80 -> 0x9883
        assertEquals(0x9883, ch115200Val)
        assertEquals(0x0008, ch0f2c)
    }

    @Test
    fun stripFtdiModemStatus_removesTwoByteHeaderPerPacket() {
        val raw = ByteArray(68)
        raw[0] = 0x01
        raw[1] = 0x60 // modem header pkt 1
        raw[2] = 'O'.code.toByte()
        raw[3] = 'K'.code.toByte()
        raw[64] = 0x01
        raw[65] = 0x60 // modem header pkt 2
        raw[66] = '!'.code.toByte()
        raw[67] = '\n'.code.toByte()

        val cleaned = UsbSerialCodec.stripFtdiModemStatus(raw, raw.size, maxPacketSize = 64)
        assertEquals(64, cleaned.size)
        assertEquals('O'.code.toByte(), cleaned[0])
        assertEquals('K'.code.toByte(), cleaned[1])
        assertEquals('!'.code.toByte(), cleaned[62])
        assertEquals('\n'.code.toByte(), cleaned[63])
    }

    @Test
    fun splitIncomingText_handlesPartialCrLfChunksAndExportLog() {
        val remainder = StringBuilder()
        val p1 = UsbSerialCodec.splitIncomingText("boot ", remainder)
        assertTrue(p1.isEmpty())
        val p2 = UsbSerialCodec.splitIncomingText("ok\r\nwifi connected\rtemp 29.4\npart", remainder)
        assertEquals(listOf("boot ok", "wifi connected", "temp 29.4"), p2)
        assertEquals("part", remainder.toString())

        val state = SerialTerminalUiState(
            baudRate = 115200,
            lines = listOf(
                TerminalLine(1L, 1_700_000_000_000L, "boot ok"),
                TerminalLine(2L, 1_700_000_000_100L, "status", isOutgoing = true)
            )
        )
        val exported = state.buildExportLogText()
        assertTrue(exported.contains("[RX]  boot ok"))
        assertTrue(exported.contains("[TX]  status"))
        assertTrue(exported.contains("Baud: 115200"))
    }
}
