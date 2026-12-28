package com.example.feature.tools.espflash

import com.example.feature.tools.serial.SerialDeviceSummary
import com.example.feature.tools.serial.UsbSerialPortSession
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

/**
 * Unrooted Espressif ROM bootloader flasher running over [UsbSerialPortSession].
 * Never fabricates chip types, flash sizes, or verification results.
 */
object Esp32FlasherEngine {

    private const val ROM_BAUD_INITIAL = 115200
    private const val SPI_CMD_READ_ID = 0x10000000L // SPI_FLASH_RDID bit in SPI_CMD_REG (bit 28)

    data class FlashImagePayload(
        val fileName: String,
        val address: Long,
        val data: ByteArray,
        val md5Hex: String
    )

    data class FlashOutcome(
        val verifiedImages: Int,
        val romMd5Supported: Boolean,
        val summary: String
    )

    fun resetIntoBootloader(session: UsbSerialPortSession) {
        // Classic NodeMCU/Espressif DTR/RTS bootloader reset pulse
        session.setDtrRts(dtr = false, rts = true) // EN=0, IO0=1 (reset held)
        Thread.sleep(100)
        session.setDtrRts(dtr = true, rts = false) // EN=1, IO0=0 (sample IO0 low into ROM loader)
        Thread.sleep(60)
        session.setDtrRts(dtr = false, rts = false)
        Thread.sleep(50)
        session.drainInput()
    }

    fun hardResetBoard(session: UsbSerialPortSession) {
        session.setDtrRts(dtr = false, rts = true)
        Thread.sleep(80)
        session.setDtrRts(dtr = false, rts = false)
    }

    fun detectBoard(
        session: UsbSerialPortSession,
        usbSummary: SerialDeviceSummary,
        isCancelled: () -> Boolean
    ): DetectedEspBoard {
        session.configure(ROM_BAUD_INITIAL)
        syncWithBootloader(session, isCancelled)

        val chipMagic = readRegister(session, Esp32ProtocolCodec.CHIP_DETECT_MAGIC_REG_ADDR, isCancelled)
        val chip = Esp32ProtocolCodec.identifyChipFromMagic(chipMagic)
            ?: throw IOException(
                "Unrecognized chip magic 0x${chipMagic.toString(16)}. Confirm this is an ESP32/ESP8266 board."
            )

        // Attach SPI flash controller on ESP32 family before reading JEDEC ID
        if (chip != EspChipFamily.ESP8266) {
            runCommand(session, Esp32ProtocolCodec.CMD_SPI_ATTACH, ByteArray(8), timeoutMs = 1000, isCancelled = isCancelled)
        }

        val jedecWord = runCatching { readSpiJedecId(session, chip, isCancelled) }.getOrNull()
        val flashSizeBytes = jedecWord?.let { Esp32ProtocolCodec.decodeJedecFlashSizeBytes(it) }
        val jedecHex = jedecWord?.let { String.format(Locale.US, "0x%06X", it and 0xFFFFFFL) }

        return DetectedEspBoard(
            chip = chip,
            flashSizeBytes = flashSizeBytes,
            jedecIdHex = jedecHex,
            usbDevice = usbSummary
        )
    }

    fun flashImages(
        session: UsbSerialPortSession,
        board: DetectedEspBoard,
        images: List<FlashImagePayload>,
        targetBaudRate: Int,
        onProgress: (phase: FlashPhase, fraction: Float, heading: String, detail: String) -> Unit,
        isCancelled: () -> Boolean
    ): FlashOutcome {
        val chip = board.chip
        session.configure(ROM_BAUD_INITIAL)
        onProgress(FlashPhase.FLASHING, 0.02f, "Connecting to bootloader...", "Syncing with ${chip.displayName}")
        syncWithBootloader(session, isCancelled)

        if (chip != EspChipFamily.ESP8266) {
            runCommand(session, Esp32ProtocolCodec.CMD_SPI_ATTACH, ByteArray(8), timeoutMs = 1000, isCancelled = isCancelled)
        }

        // Switch UART baud rate if higher than 115200 and board supports ROM CHANGE_BAUDRATE
        var activeBaud = ROM_BAUD_INITIAL
        if (targetBaudRate > ROM_BAUD_INITIAL && chip != EspChipFamily.ESP8266) {
            val payload = java.nio.ByteBuffer.allocate(8)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .putInt(targetBaudRate)
                .putInt(0)
                .array()
            val baudResp = runCatching {
                runCommand(session, Esp32ProtocolCodec.CMD_CHANGE_BAUDRATE, payload, timeoutMs = 800, isCancelled = isCancelled)
            }.getOrNull()
            if (baudResp != null && baudResp.isOk) {
                session.configure(targetBaudRate)
                Thread.sleep(40)
                session.drainInput()
                activeBaud = targetBaudRate
            }
        }

        val totalBytes = images.sumOf { it.data.size.toLong() }.coerceAtLeast(1L)
        var writtenBytesGlobal = 0L

        for ((imgIdx, image) in images.withIndex()) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val blockSize = Esp32ProtocolCodec.FLASH_BLOCK_SIZE
            val numPackets = ((image.data.size + blockSize - 1) / blockSize).coerceAtLeast(1)

            onProgress(
                FlashPhase.FLASHING,
                (writtenBytesGlobal.toDouble() / totalBytes.toDouble() * 0.88).toFloat().coerceIn(0f, 0.88f),
                "Erasing flash (${imgIdx + 1}/${images.size})...",
                "Preparing ${image.fileName} at ${Esp32ProtocolCodec.formatHexAddress(image.address)}"
            )

            val beginPayload = Esp32ProtocolCodec.buildFlashBeginPayload(
                chip = chip,
                eraseSize = image.data.size.toLong(),
                numPackets = numPackets,
                packetSize = blockSize,
                offset = image.address
            )
            val beginResp = runCommand(
                session,
                Esp32ProtocolCodec.CMD_FLASH_BEGIN,
                beginPayload,
                timeoutMs = 15_000, // erasing multi-MB flash takes several seconds
                isCancelled = isCancelled
            )
            if (!beginResp.isOk) {
                throw IOException("Flash erase failed for ${image.fileName} (ROM status ${beginResp.statusCode}/${beginResp.errorCode}).")
            }

            for (seq in 0 until numPackets) {
                if (isCancelled()) throw InterruptedException("Cancelled")
                val start = seq * blockSize
                val end = (start + blockSize).coerceAtMost(image.data.size)
                val slice = image.data.copyOfRange(start, end)
                val packet = Esp32ProtocolCodec.buildFlashDataPacket(slice, seq)

                val ack = writeAndReadCommand(
                    session = session,
                    expectedCmd = Esp32ProtocolCodec.CMD_FLASH_DATA,
                    encodedPacket = packet,
                    timeoutMs = 3000,
                    isCancelled = isCancelled
                )
                if (!ack.isOk) {
                    throw IOException(
                        "Write block $seq failed for ${image.fileName} (status ${ack.statusCode}/${ack.errorCode}). Try 115200 baud."
                    )
                }

                writtenBytesGlobal += (end - start)
                val frac = (writtenBytesGlobal.toDouble() / totalBytes.toDouble() * 0.88).toFloat().coerceIn(0.02f, 0.88f)
                val pct = (frac * 100f).toInt()
                onProgress(
                    FlashPhase.FLASHING,
                    frac,
                    "Flashing $pct%",
                    "Writing ${image.fileName} at ${activeBaud} baud — keep cable connected"
                )
            }
        }

        // Verify written regions using ROM SPI_FLASH_MD5 where supported
        var md5Verified = false
        if (chip.supportsRomMd5) {
            onProgress(FlashPhase.VERIFYING, 0.90f, "Verifying...", "Checking flash MD5 checksum")
            for ((idx, image) in images.withIndex()) {
                if (isCancelled()) throw InterruptedException("Cancelled")
                val md5Payload = Esp32ProtocolCodec.buildFlashMd5Payload(image.address, image.data.size.toLong())
                val resp = runCommand(
                    session,
                    Esp32ProtocolCodec.CMD_SPI_FLASH_MD5,
                    md5Payload,
                    timeoutMs = 8000,
                    isCancelled = isCancelled
                )
                if (!resp.isOk) {
                    throw IOException("Verification command failed for ${image.fileName} (status ${resp.statusCode}).")
                }
                val deviceMd5 = Esp32ProtocolCodec.extractMd5HexFromResponse(resp.data)
                    ?: throw IOException("Board returned an unreadable verification digest for ${image.fileName}.")
                if (!deviceMd5.equals(image.md5Hex, ignoreCase = true)) {
                    throw IOException(
                        "Verification mismatch on ${image.fileName}: flash checksum did not match file. Lower Speed to 115200 and retry."
                    )
                }
                val verifyFrac = 0.90f + (0.08f * ((idx + 1).toFloat() / images.size.toFloat()))
                onProgress(
                    FlashPhase.VERIFYING,
                    verifyFrac,
                    "Verified ${idx + 1}/${images.size}",
                    "${image.fileName} MD5 matched"
                )
            }
            md5Verified = true
        }

        // Exit bootloader and reboot into the flashed firmware
        val endPayload = java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(0).array()
        runCatching {
            runCommand(session, Esp32ProtocolCodec.CMD_FLASH_END, endPayload, timeoutMs = 1500, isCancelled = isCancelled)
        }
        hardResetBoard(session)

        val summary = if (md5Verified) {
            "Flashed ${images.size} file(s) and verified on-chip MD5 checksum."
        } else {
            "Flashed ${images.size} file(s) with block ACK checks (this ROM does not support MD5 readback)."
        }
        return FlashOutcome(verifiedImages = images.size, romMd5Supported = md5Verified, summary = summary)
    }

    fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xFF) }
    }

    private fun syncWithBootloader(session: UsbSerialPortSession, isCancelled: () -> Boolean) {
        val syncPacket = Esp32ProtocolCodec.buildCommandPacket(
            Esp32ProtocolCodec.CMD_SYNC,
            Esp32ProtocolCodec.buildSyncPayload()
        )
        for (attempt in 1..6) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (attempt == 1 || attempt == 4) {
                resetIntoBootloader(session)
            }
            val resp = runCatching {
                writeAndReadCommand(session, Esp32ProtocolCodec.CMD_SYNC, syncPacket, timeoutMs = 350, isCancelled = isCancelled)
            }.getOrNull()
            if (resp != null && resp.direction == 0x01 && resp.command == Esp32ProtocolCodec.CMD_SYNC) {
                // Drain extra queued sync responses that ROM bootloader emits
                Thread.sleep(25)
                session.drainInput(maxRounds = 6)
                return
            }
        }
        throw IOException(
            "Board did not respond. Hold the BOOT (IO0) button, tap Reset/EN, then tap Detect board."
        )
    }

    private fun readRegister(
        session: UsbSerialPortSession,
        address: Long,
        isCancelled: () -> Boolean
    ): Long {
        val resp = runCommand(
            session,
            Esp32ProtocolCodec.CMD_READ_REG,
            Esp32ProtocolCodec.buildReadRegPayload(address),
            timeoutMs = 800,
            isCancelled = isCancelled
        )
        if (!resp.isOk) {
            throw IOException("Failed to read chip register at 0x${address.toString(16)}")
        }
        return resp.value
    }

    private fun writeRegister(
        session: UsbSerialPortSession,
        address: Long,
        value: Long,
        isCancelled: () -> Boolean
    ) {
        val resp = runCommand(
            session,
            Esp32ProtocolCodec.CMD_WRITE_REG,
            Esp32ProtocolCodec.buildWriteRegPayload(address, value),
            timeoutMs = 800,
            isCancelled = isCancelled
        )
        if (!resp.isOk) {
            throw IOException("Failed to write SPI register at 0x${address.toString(16)}")
        }
    }

    /**
     * Triggers JEDEC 0x9F (RDID) command via ESP SPI0/SPI1 registers to read the real flash capacity.
     */
    private fun readSpiJedecId(
        session: UsbSerialPortSession,
        chip: EspChipFamily,
        isCancelled: () -> Boolean
    ): Long {
        val base = chip.spiBaseAddress
        val w0Reg = when (chip) {
            EspChipFamily.ESP32 -> base + 0x80L
            EspChipFamily.ESP8266 -> base + 0x40L
            else -> base + 0x58L
        }
        val oldW0 = readRegister(session, w0Reg, isCancelled)
        writeRegister(session, w0Reg, 0L, isCancelled)
        writeRegister(session, base, SPI_CMD_READ_ID, isCancelled)
        val deadline = System.currentTimeMillis() + 500L
        while (System.currentTimeMillis() < deadline) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val cmdVal = readRegister(session, base, isCancelled)
            if ((cmdVal and SPI_CMD_READ_ID) == 0L) break
            Thread.sleep(5)
        }
        val rdid = readRegister(session, w0Reg, isCancelled)
        runCatching { writeRegister(session, w0Reg, oldW0, isCancelled) }
        return rdid
    }

    private fun runCommand(
        session: UsbSerialPortSession,
        command: Int,
        payload: ByteArray,
        timeoutMs: Int,
        isCancelled: () -> Boolean
    ): Esp32ProtocolCodec.RomResponse {
        val packet = Esp32ProtocolCodec.buildCommandPacket(command, payload)
        return writeAndReadCommand(session, command, packet, timeoutMs, isCancelled)
    }

    private fun writeAndReadCommand(
        session: UsbSerialPortSession,
        expectedCmd: Int,
        encodedPacket: ByteArray,
        timeoutMs: Int,
        isCancelled: () -> Boolean
    ): Esp32ProtocolCodec.RomResponse {
        session.write(encodedPacket, timeoutMs = 1500)
        val reader = Esp32ProtocolCodec.SlipFrameReader()
        val buf = ByteArray(1024)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val remaining = (deadline - System.currentTimeMillis()).toInt().coerceIn(20, 200)
            val n = session.read(buf, timeoutMs = remaining)
            if (n < 0) throw IOException("USB cable disconnected")
            if (n > 0) {
                for (frame in reader.feed(buf, n)) {
                    val parsed = Esp32ProtocolCodec.parseResponsePacket(frame)
                    if (parsed != null && parsed.direction == 0x01 && parsed.command == expectedCmd) {
                        return parsed
                    }
                }
            }
        }
        throw IOException("Timed out waiting for board reply to command 0x${expectedCmd.toString(16)}.")
    }
}
