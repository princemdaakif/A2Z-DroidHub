package com.example.feature.tools.espflash

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

enum class EspChipFamily(
    val displayName: String,
    val spiBaseAddress: Long,
    val usesExtendedFlashBegin: Boolean,
    val supportsRomMd5: Boolean
) {
    ESP32(
        displayName = "ESP32",
        spiBaseAddress = 0x3FF42000L,
        usesExtendedFlashBegin = false,
        supportsRomMd5 = true
    ),
    ESP32_S2(
        displayName = "ESP32-S2",
        spiBaseAddress = 0x3F402000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP32_S3(
        displayName = "ESP32-S3",
        spiBaseAddress = 0x60002000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP32_C3(
        displayName = "ESP32-C3",
        spiBaseAddress = 0x60002000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP32_C6(
        displayName = "ESP32-C6",
        spiBaseAddress = 0x60002000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP32_C2(
        displayName = "ESP32-C2",
        spiBaseAddress = 0x60002000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP32_H2(
        displayName = "ESP32-H2",
        spiBaseAddress = 0x60002000L,
        usesExtendedFlashBegin = true,
        supportsRomMd5 = true
    ),
    ESP8266(
        displayName = "ESP8266",
        spiBaseAddress = 0x60000200L,
        usesExtendedFlashBegin = false,
        supportsRomMd5 = false
    )
}

/**
 * Pure-Kotlin Espressif ROM bootloader SLIP framing, packet builder/parser,
 * chip magic & JEDEC flash size decoders, and binary segment fit validation.
 */
object Esp32ProtocolCodec {

    const val SLIP_END: Byte = 0xC0.toByte()
    const val SLIP_ESC: Byte = 0xDB.toByte()
    const val SLIP_ESC_END: Byte = 0xDC.toByte()
    const val SLIP_ESC_ESC: Byte = 0xDD.toByte()

    // ROM commands
    const val CMD_FLASH_BEGIN: Int = 0x02
    const val CMD_FLASH_DATA: Int = 0x03
    const val CMD_FLASH_END: Int = 0x04
    const val CMD_SYNC: Int = 0x08
    const val CMD_WRITE_REG: Int = 0x09
    const val CMD_READ_REG: Int = 0x0A
    const val CMD_SPI_SET_PARAMS: Int = 0x0B
    const val CMD_SPI_ATTACH: Int = 0x0D
    const val CMD_CHANGE_BAUDRATE: Int = 0x0F
    const val CMD_SPI_FLASH_MD5: Int = 0x13

    const val CHIP_DETECT_MAGIC_REG_ADDR: Long = 0x40001000L
    const val FLASH_SECTOR_SIZE: Long = 0x1000L
    const val FLASH_BLOCK_SIZE: Int = 0x400 // 1024 bytes per ROM FLASH_DATA packet
    const val CHECKSUM_SEED: Int = 0xEF

    data class RomResponse(
        val direction: Int,
        val command: Int,
        val value: Long,
        val data: ByteArray,
        val statusCode: Int,
        val errorCode: Int
    ) {
        val isOk: Boolean get() = direction == 0x01 && statusCode == 0
    }

    data class SegmentValidationResult(
        val isValid: Boolean,
        val fitsInFlash: Boolean,
        val errorMessage: String? = null,
        val warnings: List<String> = emptyList()
    )

    fun slipEncode(payload: ByteArray): ByteArray {
        val out = ArrayList<Byte>(payload.size + 16)
        out.add(SLIP_END)
        for (b in payload) {
            when (b) {
                SLIP_END -> {
                    out.add(SLIP_ESC)
                    out.add(SLIP_ESC_END)
                }
                SLIP_ESC -> {
                    out.add(SLIP_ESC)
                    out.add(SLIP_ESC_ESC)
                }
                else -> out.add(b)
            }
        }
        out.add(SLIP_END)
        return out.toByteArray()
    }

    fun slipDecodeFrame(escapedBody: ByteArray): ByteArray {
        val out = ArrayList<Byte>(escapedBody.size)
        var i = 0
        while (i < escapedBody.size) {
            val b = escapedBody[i]
            if (b == SLIP_ESC && i + 1 < escapedBody.size) {
                when (escapedBody[i + 1]) {
                    SLIP_ESC_END -> {
                        out.add(SLIP_END)
                        i += 2
                        continue
                    }
                    SLIP_ESC_ESC -> {
                        out.add(SLIP_ESC)
                        i += 2
                        continue
                    }
                }
            }
            out.add(b)
            i++
        }
        return out.toByteArray()
    }

    /**
     * Stateful SLIP frame extractor for streaming serial reads.
     */
    class SlipFrameReader {
        private var inFrame = false
        private val current = ArrayList<Byte>(256)

        fun feed(bytes: ByteArray, length: Int = bytes.size): List<ByteArray> {
            val frames = ArrayList<ByteArray>()
            for (i in 0 until length) {
                val b = bytes[i]
                if (b == SLIP_END) {
                    if (inFrame && current.isNotEmpty()) {
                        frames.add(slipDecodeFrame(current.toByteArray()))
                        current.clear()
                    }
                    inFrame = true
                } else if (inFrame) {
                    current.add(b)
                }
            }
            return frames
        }

        fun reset() {
            inFrame = false
            current.clear()
        }
    }

    fun computeXorChecksum(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
        var acc = CHECKSUM_SEED
        val end = (offset + length).coerceAtMost(data.size)
        for (i in offset until end) {
            acc = acc xor (data[i].toInt() and 0xFF)
        }
        return acc and 0xFF
    }

    fun buildCommandPacket(
        command: Int,
        payload: ByteArray,
        checksum: Int = 0
    ): ByteArray {
        val buf = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.LITTLE_ENDIAN)
        buf.put(0x00.toByte()) // request direction
        buf.put((command and 0xFF).toByte())
        buf.putShort((payload.size and 0xFFFF).toShort())
        buf.putInt(checksum)
        buf.put(payload)
        return slipEncode(buf.array())
    }

    fun parseResponsePacket(frame: ByteArray): RomResponse? {
        if (frame.size < 10) return null
        val buf = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN)
        val direction = buf.get().toInt() and 0xFF
        val cmd = buf.get().toInt() and 0xFF
        val size = buf.short.toInt() and 0xFFFF
        val value = buf.int.toLong() and 0xFFFFFFFFL
        if (frame.size < 8 + size || size < 2) return null

        val statusOffset = 8 + size - 2
        val dataPayload = if (size > 2) frame.copyOfRange(8, statusOffset) else ByteArray(0)
        val statusCode = frame[statusOffset].toInt() and 0xFF
        val errorCode = frame[statusOffset + 1].toInt() and 0xFF
        return RomResponse(
            direction = direction,
            command = cmd,
            value = value,
            data = dataPayload,
            statusCode = statusCode,
            errorCode = errorCode
        )
    }

    fun buildSyncPayload(): ByteArray {
        val out = ByteArray(36)
        out[0] = 0x07
        out[1] = 0x07
        out[2] = 0x12
        out[3] = 0x20
        for (i in 4 until 36) out[i] = 0x55
        return out
    }

    fun buildReadRegPayload(address: Long): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(address.toInt()).array()

    fun buildWriteRegPayload(address: Long, value: Long, mask: Long = 0xFFFFFFFFL, delayUs: Long = 0L): ByteArray {
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(address.toInt())
            .putInt(value.toInt())
            .putInt(mask.toInt())
            .putInt(delayUs.toInt())
            .array()
    }

    fun buildFlashBeginPayload(
        chip: EspChipFamily,
        eraseSize: Long,
        numPackets: Int,
        packetSize: Int,
        offset: Long
    ): ByteArray {
        val cap = if (chip.usesExtendedFlashBegin) 20 else 16
        val buf = ByteBuffer.allocate(cap).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(eraseSize.toInt())
            .putInt(numPackets)
            .putInt(packetSize)
            .putInt(offset.toInt())
        if (chip.usesExtendedFlashBegin) {
            buf.putInt(0) // non-encrypted ROM flag
        }
        return buf.array()
    }

    fun buildFlashDataPacket(
        blockData: ByteArray,
        sequenceIndex: Int
    ): ByteArray {
        val padded = ByteArray(FLASH_BLOCK_SIZE) { 0xFF.toByte() }
        val copyLen = blockData.size.coerceAtMost(FLASH_BLOCK_SIZE)
        System.arraycopy(blockData, 0, padded, 0, copyLen)

        val payload = ByteBuffer.allocate(16 + FLASH_BLOCK_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(FLASH_BLOCK_SIZE)
            .putInt(sequenceIndex)
            .putInt(0)
            .putInt(0)
            .put(padded)
            .array()
        val checksum = computeXorChecksum(padded)
        return buildCommandPacket(CMD_FLASH_DATA, payload, checksum = checksum)
    }

    fun buildFlashMd5Payload(address: Long, size: Long): ByteArray {
        return ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(address.toInt())
            .putInt(size.toInt())
            .putInt(0)
            .putInt(0)
            .array()
    }

    /**
     * Parses ROM `SPI_FLASH_MD5` response payload: either 16 raw digest bytes or 32 ASCII hex bytes.
     */
    fun extractMd5HexFromResponse(data: ByteArray): String? {
        return when (data.size) {
            16 -> data.joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xFF) }
            32 -> String(data, Charsets.US_ASCII).lowercase(Locale.US)
                .takeIf { it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
            else -> if (data.size >= 16) {
                data.copyOf(16).joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xFF) }
            } else {
                null
            }
        }
    }

    fun identifyChipFromMagic(magicValue: Long): EspChipFamily? {
        return when (magicValue and 0xFFFFFFFFL) {
            0x00F01D83L -> EspChipFamily.ESP32
            0x000007C6L -> EspChipFamily.ESP32_S2
            0x00000009L, 0x00000004L -> EspChipFamily.ESP32_S3
            0x6921506FL, 0x1B31506FL, 0xD8E0806FL -> EspChipFamily.ESP32_C3
            0x2CE0806FL -> EspChipFamily.ESP32_C6
            0x6F51306FL, 0x7C41A06FL -> EspChipFamily.ESP32_C2
            0xD7B73E80L, 0xCA26CC22L -> EspChipFamily.ESP32_H2
            0xFFF0C101L -> EspChipFamily.ESP8266
            else -> null
        }
    }

    /**
     * Decodes flash size in bytes from the SPI JEDEC RDID 24-bit integer:
     * byte 0 = Manufacturer ID, byte 1 = Memory Type, byte 2 = Capacity code (0x12..0x1A).
     */
    fun decodeJedecFlashSizeBytes(jedecIdWord: Long): Long? {
        val mfg = (jedecIdWord and 0xFFL).toInt()
        val capCode = ((jedecIdWord ushr 16) and 0xFFL).toInt()
        if (mfg == 0x00 || mfg == 0xFF || capCode == 0x00 || capCode == 0xFF) return null
        if (capCode !in 0x12..0x1A) return null
        return 1L shl capCode
    }

    fun formatFlashSize(bytes: Long?): String {
        if (bytes == null || bytes <= 0L) return "Unknown flash size"
        val mb = bytes / (1024L * 1024L)
        return if (mb >= 1L) "$mb MB flash" else "${bytes / 1024L} KB flash"
    }

    fun parseHexAddress(input: String): Long? {
        val cleaned = input.trim().lowercase(Locale.US).removePrefix("0x")
        if (cleaned.isEmpty()) return null
        val value = cleaned.toLongOrNull(16) ?: return null
        return if (value < 0L || value > 0x0400_0000L) null else value
    }

    fun formatHexAddress(address: Long): String =
        "0x" + address.toString(16).lowercase(Locale.US)

    /**
     * Suggests common Espressif flash offsets by filename when a user picks a `.bin` file.
     */
    fun suggestDefaultAddressForFile(fileName: String, chip: EspChipFamily?): Long {
        val lower = fileName.lowercase(Locale.US)
        return when {
            "bootloader" in lower -> when (chip) {
                EspChipFamily.ESP32_S3, EspChipFamily.ESP32_C3, EspChipFamily.ESP32_C6, EspChipFamily.ESP32_C2, EspChipFamily.ESP32_H2 -> 0x0L
                else -> 0x1000L
            }
            "partition" in lower -> 0x8000L
            "boot_app0" in lower || "ota" in lower -> 0xE000L
            else -> 0x10000L
        }
    }

    fun validateFirmwareImages(
        images: List<FirmwareImageEntry>,
        detectedFlashBytes: Long?
    ): SegmentValidationResult {
        if (images.isEmpty()) {
            return SegmentValidationResult(isValid = false, fitsInFlash = true, errorMessage = "Choose at least one .bin file.")
        }
        val warnings = mutableListOf<String>()
        val sorted = images.sortedBy { it.addressLong }

        for (i in sorted.indices) {
            val item = sorted[i]
            if (item.sizeBytes <= 0L) {
                return SegmentValidationResult(
                    isValid = false,
                    fitsInFlash = true,
                    errorMessage = "${item.fileName} is empty (0 bytes)."
                )
            }
            if (item.addressLong % FLASH_SECTOR_SIZE != 0L) {
                warnings.add("${item.fileName} address ${item.addressHex} is not aligned to 4 KB (0x1000).")
            }
            if (detectedFlashBytes != null && detectedFlashBytes > 0L) {
                val endOffset = item.addressLong + item.sizeBytes
                if (endOffset > detectedFlashBytes) {
                    val needed = formatByteCount(endOffset)
                    val avail = formatByteCount(detectedFlashBytes)
                    return SegmentValidationResult(
                        isValid = false,
                        fitsInFlash = false,
                        errorMessage = "${item.fileName} reaches $needed (at ${item.addressHex}), which does not fit in $avail flash."
                    )
                }
            }
            if (i + 1 < sorted.size) {
                val next = sorted[i + 1]
                val thisEnd = item.addressLong + item.sizeBytes
                if (thisEnd > next.addressLong) {
                    return SegmentValidationResult(
                        isValid = false,
                        fitsInFlash = true,
                        errorMessage = "${item.fileName} (${item.addressHex}) overlaps ${next.fileName} (${next.addressHex})."
                    )
                }
            }
        }
        return SegmentValidationResult(isValid = true, fitsInFlash = true, warnings = warnings)
    }

    private fun formatByteCount(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.2f MB", mb)
        else String.format(Locale.US, "%.0f KB", (bytes / 1024.0).coerceAtLeast(1.0))
    }
}
