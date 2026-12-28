package com.example.feature.tools.serial

/**
 * Pure-Kotlin USB-to-Serial chip detection and protocol codecs for:
 * - CH340 / CH341
 * - CP210x (CP2102, CP2104, CP2105, CP2108)
 * - FTDI (FT232R, FT2232, FT4232, FT230X, FT232H)
 * - USB CDC ACM (ESP32-S2/S3/C3/C6 native USB, Arduino, STM32 VCP, RP2040, CH9102/CH343)
 */
enum class SerialChipFamily(val label: String) {
    CH340("CH340 / CH341"),
    CP210X("CP210x"),
    FTDI("FTDI"),
    CDC_ACM("USB CDC ACM")
}

object UsbSerialCodec {

    private val ch340Pids = setOf(0x7523, 0x7522, 0x5523, 0x752D)
    private val ch340CdcPids = setOf(0x55D4, 0x55D3, 0x55D5, 0x55D8) // CH9102, CH343, CH9101
    private val cp210xPids = setOf(0xEA60, 0xEA61, 0xEA63, 0xEA70, 0xEA71, 0xEA80)
    private val ftdiPids = setOf(0x6001, 0x6010, 0x6011, 0x6014, 0x6015)

    fun detectChipFamily(
        vendorId: Int,
        productId: Int,
        hasCdcCommInterface: Boolean
    ): SerialChipFamily? {
        return when (vendorId) {
            0x1A86 -> when (productId) {
                in ch340Pids -> SerialChipFamily.CH340
                in ch340CdcPids -> SerialChipFamily.CDC_ACM
                else -> if (hasCdcCommInterface) SerialChipFamily.CDC_ACM else SerialChipFamily.CH340
            }
            0x10C4 -> if (productId in cp210xPids || !hasCdcCommInterface) {
                SerialChipFamily.CP210X
            } else {
                SerialChipFamily.CDC_ACM
            }
            0x0403 -> if (productId in ftdiPids || !hasCdcCommInterface) {
                SerialChipFamily.FTDI
            } else {
                SerialChipFamily.CDC_ACM
            }
            // Common native USB CDC / JTAG-Serial boards (Espressif, Arduino, ST, Microchip, RP2040, Teensy)
            0x303A, 0x2341, 0x2A03, 0x0483, 0x2E8A, 0x16C0, 0x239A -> SerialChipFamily.CDC_ACM
            else -> if (hasCdcCommInterface) SerialChipFamily.CDC_ACM else null
        }
    }

    /** Builds standard 7-byte CDC ACM SET_LINE_CODING payload (8N1 little-endian). */
    fun buildCdcLineCoding(
        baudRate: Int,
        stopBitsCode: Int = 0, // 0=1 stop, 1=1.5, 2=2
        parityCode: Int = 0,   // 0=None, 1=Odd, 2=Even
        dataBits: Int = 8
    ): ByteArray {
        val safeBaud = baudRate.coerceIn(300, 3_000_000)
        return byteArrayOf(
            (safeBaud and 0xFF).toByte(),
            ((safeBaud ushr 8) and 0xFF).toByte(),
            ((safeBaud ushr 16) and 0xFF).toByte(),
            ((safeBaud ushr 24) and 0xFF).toByte(),
            (stopBitsCode and 0xFF).toByte(),
            (parityCode and 0xFF).toByte(),
            (dataBits and 0xFF).toByte()
        )
    }

    /** Builds 4-byte little-endian CP210x SET_BAUDRATE payload. */
    fun buildCp210xBaudPayload(baudRate: Int): ByteArray {
        val safeBaud = baudRate.coerceIn(300, 3_000_000)
        return byteArrayOf(
            (safeBaud and 0xFF).toByte(),
            ((safeBaud ushr 8) and 0xFF).toByte(),
            ((safeBaud ushr 16) and 0xFF).toByte(),
            ((safeBaud ushr 24) and 0xFF).toByte()
        )
    }

    /**
     * Computes FTDI `wValue` and `wIndex` for SET_BAUD_RATE (`request = 0x03`).
     * Supports classic 3 MHz base clock FTDI chips (FT232R, FT2232C/D, FT230X).
     */
    fun computeFtdiBaudDivisor(baudRate: Int, portIndex: Int = 0): Pair<Int, Int> {
        val safeBaud = baudRate.coerceIn(300, 3_000_000)
        val fracCodes = intArrayOf(0, 3, 2, 4, 1, 5, 6, 7)
        val baseClock = 48_000_000L / 2L // 24 MHz -> sub-integer 1/8 steps of 3 MHz
        val divisor8 = ((baseClock + (safeBaud / 2L)) / safeBaud).coerceAtLeast(8L)
        val intDivisor = (divisor8 / 8L).toInt()
        val frac = (divisor8 % 8L).toInt()

        val encodedDivisor: Int = if (intDivisor == 1 && frac == 0) {
            0 // 3,000,000 baud
        } else {
            val subCode = fracCodes[frac and 0x07]
            (intDivisor and 0x3FFF) or (subCode shl 14)
        }
        val value = encodedDivisor and 0xFFFF
        val index = ((encodedDivisor ushr 16) and 0xFF) or (portIndex shl 8)
        return value to index
    }

    /**
     * Computes CH340/CH341 prescaler (`factorIndex`) and divisor (`offsetValue`) for
     * register pair `0x1312` (`factor` + `offset`).
     */
    fun computeCh340BaudRegisters(baudRate: Int): Pair<Int, Int> {
        val safeBaud = baudRate.coerceIn(300, 2_000_000)
        val baseClocks = longArrayOf(
            12_000_000L, // index 3 (fastest)
            1_500_000L,  // index 2
            187_500L,    // index 1
            23_437L      // index 0
        )
        val factorIndices = intArrayOf(3, 2, 1, 0)

        var chosenFactor = 3
        var chosenDivisor = 256
        for (i in baseClocks.indices) {
            val div = (baseClocks[i] + safeBaud / 2L) / safeBaud
            if (div in 2..256) {
                chosenFactor = factorIndices[i]
                chosenDivisor = (256L - div).toInt().coerceIn(0, 255)
                break
            }
        }
        // Lower 3 bits encode prescaler factor, bit 7 enables high speed, upper byte holds 256 - divisor
        val value1312 = (chosenDivisor shl 8) or 0x80 or chosenFactor
        val value0f2c = 0x0008 // default LCR2 timing offset
        return value1312 to value0f2c
    }

    /**
     * Every FTDI bulk-IN USB packet starts with a 2-byte modem/line status header.
     * Strips those 2 bytes per [maxPacketSize] USB chunk and returns only the UART payload bytes.
     */
    fun stripFtdiModemStatus(raw: ByteArray, length: Int, maxPacketSize: Int = 64): ByteArray {
        if (length <= 2) return ByteArray(0)
        val pktSize = maxPacketSize.coerceAtLeast(3)
        val out = ByteArray(length)
        var outPos = 0
        var offset = 0
        while (offset < length) {
            val pktEnd = (offset + pktSize).coerceAtMost(length)
            val dataStart = offset + 2
            if (dataStart < pktEnd) {
                val copyLen = pktEnd - dataStart
                System.arraycopy(raw, dataStart, out, outPos, copyLen)
                outPos += copyLen
            }
            offset = pktEnd
        }
        return out.copyOf(outPos)
    }

    /**
     * Splits incoming UTF-8/ASCII chunks into display lines while keeping trailing partial lines
     * in [pendingRemainder] until a newline arrives (or flushing long partial chunks).
     */
    fun splitIncomingText(
        chunkText: String,
        pendingRemainder: StringBuilder,
        maxPartialLineChars: Int = 256
    ): List<String> {
        if (chunkText.isEmpty()) return emptyList()
        val completed = ArrayList<String>()
        var i = 0
        while (i < chunkText.length) {
            val ch = chunkText[i]
            when (ch) {
                '\r' -> {
                    // Handle \r\n or standalone \r as line break
                    if (i + 1 < chunkText.length && chunkText[i + 1] == '\n') {
                        i++
                    }
                    completed.add(pendingRemainder.toString())
                    pendingRemainder.setLength(0)
                }
                '\n' -> {
                    completed.add(pendingRemainder.toString())
                    pendingRemainder.setLength(0)
                }
                else -> {
                    if (ch >= ' ' || ch == '\t') {
                        pendingRemainder.append(ch)
                        if (pendingRemainder.length >= maxPartialLineChars) {
                            completed.add(pendingRemainder.toString())
                            pendingRemainder.setLength(0)
                        }
                    }
                }
            }
            i++
        }
        return completed
    }
}
