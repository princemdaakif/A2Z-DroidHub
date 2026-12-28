package com.example.feature.tools.recovery

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.MultibootException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import com.example.feature.tools.partition.PartitionScheme
import com.example.feature.tools.partition.PartitionTableInspector
import com.example.feature.tools.partition.ReadOnlyBlockDevice
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

class SameDriveForbiddenException(
    message: String = "Blocked for data safety: recovered files must be saved to a different drive, never the source USB drive."
) : MultibootException(message)

data class RecoveryScanProgress(
    val scannedBytes: Long,
    val totalBytes: Long,
    val foundCount: Int
)

data class RecoverySaveProgress(
    val filesDone: Int,
    val totalFiles: Int,
    val bytesDone: Long,
    val totalBytes: Long,
    val currentFileName: String
)

object FileRecoveryEngine {

    private const val CHUNK_SECTORS = 512 // 256 KiB per read when sectorSize == 512
    private const val MAX_CARVE_SCAN_READ_BYTES = 16 * 1024 * 1024 // 16 MiB cap for trailer-based carving
    private const val MAX_MP4_CARVE_BYTES = 512L * 1024L * 1024L // 512 MiB sanity cap
    private const val MIN_PHOTO_BYTES = 1024L
    private const val MIN_DOC_BYTES = 128L

    /**
     * Reads volume serial numbers (formatted like `1A2B-3C4D`) from FAT32/FAT16/exFAT/NTFS partitions
     * on [rawDevice] strictly read-only so SAF document tree IDs can be checked against the source drive.
     */
    fun extractVolumeSerialIds(
        rawDevice: BlockDevice,
        bypassDevicePathGuard: Boolean = false
    ): Set<String> {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(rawDevice.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        val device = ReadOnlyBlockDevice(rawDevice)
        val inspection = PartitionTableInspector.inspect(device, bypassDevicePathGuard = true)
        val startLbas = if (inspection.partitions.isEmpty()) {
            listOf(0L)
        } else {
            inspection.partitions.map { it.startLba }
        }
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val buf = ByteArray(sectorSize)
        val ids = linkedSetOf<String>()
        for (lba in startLbas) {
            if (lba < 0L || lba >= device.sectorCount) continue
            val ok = runCatching { device.readSectors(lba, 1, buf, 0) }.isSuccess
            if (!ok || buf.size < 512) continue
            val oem = String(buf, 3, 8, Charsets.US_ASCII)
            when {
                oem == "EXFAT   " -> {
                    val v = ByteBuffer.wrap(buf, 100, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (v != 0) ids += formatDosVolumeId(v)
                }
                String(buf, 82, 8, Charsets.US_ASCII) == "FAT32   " -> {
                    val v = ByteBuffer.wrap(buf, 67, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (v != 0) ids += formatDosVolumeId(v)
                }
                String(buf, 54, 5, Charsets.US_ASCII).startsWith("FAT") -> {
                    val v = ByteBuffer.wrap(buf, 39, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (v != 0) ids += formatDosVolumeId(v)
                }
                oem == "NTFS    " -> {
                    val lo = ByteBuffer.wrap(buf, 72, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (lo != 0) ids += formatDosVolumeId(lo)
                }
            }
        }
        return ids
    }

    private fun formatDosVolumeId(rawInt: Int): String {
        val hi = (rawInt ushr 16) and 0xFFFF
        val lo = rawInt and 0xFFFF
        return String.format("%04X-%04X", hi, lo)
    }

    /**
     * Scans [rawDevice] strictly read-only for recoverable photos, videos, and documents
     * via deleted FAT32 directory entries plus sector-aligned file signature carving.
     */
    fun scanDrive(
        rawDevice: BlockDevice,
        categories: Set<RecoveryCategory> = setOf(
            RecoveryCategory.PHOTOS,
            RecoveryCategory.VIDEOS,
            RecoveryCategory.DOCUMENTS
        ),
        cancelFlag: AtomicBoolean,
        bypassDevicePathGuard: Boolean = false,
        onFileFound: (RecoverableFileItem) -> Unit = {},
        onProgress: (RecoveryScanProgress) -> Unit = {}
    ): List<RecoverableFileItem> {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(rawDevice.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        if (cancelFlag.get()) throw OperationCancelledException()

        val device = ReadOnlyBlockDevice(rawDevice)
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val totalSectors = device.sectorCount
        val totalBytes = totalSectors * sectorSize.toLong()
        if (totalSectors <= 0L) return emptyList()

        val found = mutableListOf<RecoverableFileItem>()
        val seenOffsets = hashSetOf<Long>()
        var itemCounter = 0

        fun addIfWanted(item: RecoverableFileItem) {
            if (item.category !in categories) return
            if (item.sizeBytes <= 0L || item.startByteOffset < 0L) return
            if (item.startByteOffset + item.sizeBytes > totalBytes) return
            if (!seenOffsets.add(item.startByteOffset)) return
            found += item
            onFileFound(item)
        }

        // Phase 1: Inspect partitions read-only and check deleted FAT32 root directory entries
        val inspection = PartitionTableInspector.inspect(device, bypassDevicePathGuard = true)
        val rangesToScan: List<Pair<Long, Long>> = if (inspection.scheme != PartitionScheme.NONE && inspection.partitions.isNotEmpty()) {
            inspection.partitions.map { it.startLba to it.sectorCount }
        } else {
            listOf(0L to totalSectors)
        }

        for ((partStartLba, partSectors) in rangesToScan) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val deletedFatItems = scanDeletedFat32RootEntries(
                device = device,
                partStartLba = partStartLba,
                partSectors = partSectors,
                sectorSize = sectorSize,
                startIndex = itemCounter,
                cancelFlag = cancelFlag
            )
            for (item in deletedFatItems) {
                itemCounter++
                addIfWanted(item)
            }
        }

        // Phase 2: Streaming sector-aligned signature scan across partitions/drive
        val sectorsToScanTotal = rangesToScan.sumOf { it.second }.coerceAtLeast(1L)
        val bytesToScanTotal = sectorsToScanTotal * sectorSize.toLong()
        var scannedBytes = 0L
        var lastProgressEmitBytes = -1L

        val chunkBuf = ByteArray(CHUNK_SECTORS * sectorSize)
        val tmpSector = ByteArray(sectorSize)

        for ((partStartLba, partSectors) in rangesToScan) {
            val partEndLba = minOf(totalSectors, partStartLba + partSectors)
            var lba = partStartLba
            while (lba < partEndLba) {
                if (cancelFlag.get()) throw OperationCancelledException()
                val batch = minOf(CHUNK_SECTORS.toLong(), partEndLba - lba).toInt()
                device.readSectors(lba, batch, chunkBuf, 0)

                var s = 0
                while (s < batch) {
                    if (cancelFlag.get()) throw OperationCancelledException()
                    val secOff = s * sectorSize
                    val absLba = lba + s
                    val absByteOffset = absLba * sectorSize.toLong()

                    if (absByteOffset !in seenOffsets) {
                        val detected = detectHeaderType(chunkBuf, secOff, sectorSize)
                        if (detected != null && detected.category in categories) {
                            val size = estimateCarvedSize(
                                device = device,
                                type = detected,
                                startLba = absLba,
                                maxEndLba = partEndLba,
                                sectorSize = sectorSize,
                                firstSector = chunkBuf.copyOfRange(secOff, secOff + sectorSize),
                                scratchSector = tmpSector,
                                cancelFlag = cancelFlag
                            )
                            val minSize = when (detected.category) {
                                RecoveryCategory.PHOTOS -> MIN_PHOTO_BYTES
                                RecoveryCategory.VIDEOS -> 4096L
                                else -> MIN_DOC_BYTES
                            }
                            if (size >= minSize && absByteOffset + size <= totalBytes) {
                                itemCounter++
                                val resolvedType = refineZipDocumentType(device, absByteOffset, detected)
                                val name = "Recovered_${itemCounter.toString().padStart(3, '0')}.${resolvedType.extension}"
                                addIfWanted(
                                    RecoverableFileItem(
                                        id = "rec_${absByteOffset}_${resolvedType.extension}",
                                        name = name,
                                        fileType = resolvedType,
                                        method = RecoverySourceMethod.RAW_CARVE,
                                        startByteOffset = absByteOffset,
                                        sizeBytes = size,
                                        selected = true
                                    )
                                )
                                // Advance past carved file sectors so embedded thumbnails aren't double-counted
                                val advanceSectors = ((size + sectorSize - 1L) / sectorSize).toInt().coerceAtLeast(1)
                                if (s + advanceSectors < batch) {
                                    s += advanceSectors
                                    continue
                                } else {
                                    val remainingAfterBatch = (s + advanceSectors) - batch
                                    scannedBytes += batch.toLong() * sectorSize.toLong()
                                    val skipTo = minOf(partEndLba, lba + batch + remainingAfterBatch)
                                    scannedBytes += (skipTo - (lba + batch)) * sectorSize.toLong()
                                    lba = skipTo
                                    break
                                }
                            }
                        }
                    }
                    s++
                }

                if (s >= batch) {
                    lba += batch
                    scannedBytes += batch.toLong() * sectorSize.toLong()
                }

                if (scannedBytes - lastProgressEmitBytes >= 512L * 1024L || lba >= partEndLba) {
                    lastProgressEmitBytes = scannedBytes
                    onProgress(
                        RecoveryScanProgress(
                            scannedBytes = minOf(scannedBytes, bytesToScanTotal),
                            totalBytes = bytesToScanTotal,
                            foundCount = found.size
                        )
                    )
                }
            }
        }

        return found
    }

    /**
     * Copies selected recovered items strictly from [ReadOnlyBlockDevice] to [outputOpener].
     * Always verifies destination != source drive and checks available destination bytes first.
     */
    fun recoverSelectedFiles(
        rawDevice: BlockDevice,
        items: List<RecoverableFileItem>,
        availableDestBytes: Long?,
        isDestinationSameAsSource: () -> Boolean,
        cancelFlag: AtomicBoolean,
        bypassDevicePathGuard: Boolean = false,
        outputOpener: (RecoverableFileItem) -> OutputStream,
        onProgress: (RecoverySaveProgress) -> Unit = {}
    ): RecoverySaveSummary {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(rawDevice.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        if (isDestinationSameAsSource()) {
            throw SameDriveForbiddenException()
        }
        if (items.isEmpty()) {
            return RecoverySaveSummary(0, 0, 0L, "")
        }

        val totalNeededBytes = items.sumOf { it.sizeBytes }
        if (availableDestBytes != null && totalNeededBytes > availableDestBytes) {
            throw LowSpaceException(requiredBytes = totalNeededBytes, availableBytes = availableDestBytes)
        }

        val device = ReadOnlyBlockDevice(rawDevice)
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val totalDeviceBytes = device.sectorCount * sectorSize.toLong()
        val copyChunkBytes = 128 * 1024 // 128 KiB
        val copyChunkSectors = (copyChunkBytes / sectorSize).coerceAtLeast(1)
        val buf = ByteArray(copyChunkSectors * sectorSize)

        var filesDone = 0
        var savedCount = 0
        var skippedCount = 0
        var bytesDone = 0L

        for (item in items) {
            if (cancelFlag.get()) throw OperationCancelledException()
            if (item.startByteOffset < 0L || item.startByteOffset + item.sizeBytes > totalDeviceBytes) {
                skippedCount++
                filesDone++
                continue
            }

            onProgress(
                RecoverySaveProgress(
                    filesDone = filesDone,
                    totalFiles = items.size,
                    bytesDone = bytesDone,
                    totalBytes = totalNeededBytes,
                    currentFileName = item.name
                )
            )

            outputOpener(item).use { out ->
                var remaining = item.sizeBytes
                var cursorByte = item.startByteOffset
                while (remaining > 0L) {
                    if (cancelFlag.get()) throw OperationCancelledException()
                    val startLba = cursorByte / sectorSize
                    val offsetInSector = (cursorByte % sectorSize).toInt()
                    val toReadBytes = minOf(remaining, (copyChunkSectors * sectorSize - offsetInSector).toLong()).toInt()
                    val sectorsNeeded = ((offsetInSector + toReadBytes + sectorSize - 1) / sectorSize)
                        .coerceAtMost(copyChunkSectors)

                    device.readSectors(startLba, sectorsNeeded, buf, 0)
                    out.write(buf, offsetInSector, toReadBytes)

                    cursorByte += toReadBytes
                    remaining -= toReadBytes
                    bytesDone += toReadBytes
                    onProgress(
                        RecoverySaveProgress(
                            filesDone = filesDone,
                            totalFiles = items.size,
                            bytesDone = bytesDone,
                            totalBytes = totalNeededBytes,
                            currentFileName = item.name
                        )
                    )
                }
                out.flush()
            }
            savedCount++
            filesDone++
        }

        return RecoverySaveSummary(
            savedCount = savedCount,
            skippedCount = skippedCount,
            bytesWritten = bytesDone,
            destinationName = ""
        )
    }

    private fun scanDeletedFat32RootEntries(
        device: BlockDevice,
        partStartLba: Long,
        partSectors: Long,
        sectorSize: Int,
        startIndex: Int,
        cancelFlag: AtomicBoolean
    ): List<RecoverableFileItem> {
        if (partSectors < 16L) return emptyList()
        val boot = ByteArray(sectorSize)
        val readOk = runCatching { device.readSectors(partStartLba, 1, boot, 0) }.isSuccess
        if (!readOk || boot.size < 90) return emptyList()
        if (String(boot, 82, 8, Charsets.US_ASCII) != "FAT32   ") return emptyList()

        val bb = ByteBuffer.wrap(boot).order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSector = bb.getShort(11).toInt() and 0xFFFF
        val sectorsPerCluster = boot[13].toInt() and 0xFF
        val reservedSectors = bb.getShort(14).toInt() and 0xFFFF
        val numFats = boot[16].toInt() and 0xFF
        val fatSizeSectors = bb.getInt(36).toLong() and 0xFFFF_FFFFL
        val rootCluster = bb.getInt(44).toLong() and 0xFFFF_FFFFL

        if (bytesPerSector != sectorSize || sectorsPerCluster !in 1..128 || numFats !in 1..4 || rootCluster < 2L) {
            return emptyList()
        }

        val dataStartSectorInPart = reservedSectors.toLong() + numFats.toLong() * fatSizeSectors
        val rootSectorInPart = dataStartSectorInPart + (rootCluster - 2L) * sectorsPerCluster.toLong()
        if (rootSectorInPart <= 0L || rootSectorInPart >= partSectors) return emptyList()

        val clusterBytes = sectorsPerCluster * sectorSize
        val sectorsToInspect = minOf(sectorsPerCluster.toLong(), partSectors - rootSectorInPart).toInt()
        val rootBuf = ByteArray(sectorsToInspect * sectorSize)
        val rootOk = runCatching {
            device.readSectors(partStartLba + rootSectorInPart, sectorsToInspect, rootBuf, 0)
        }.isSuccess
        if (!rootOk) return emptyList()

        val out = mutableListOf<RecoverableFileItem>()
        var idx = startIndex
        var off = 0
        while (off + 32 <= rootBuf.size) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val firstByte = rootBuf[off].toInt() and 0xFF
            if (firstByte == 0x00) break
            val attr = rootBuf[off + 11].toInt() and 0xFF
            if (firstByte == 0xE5 && attr != 0x0F && (attr and 0x18) == 0) {
                val extRaw = String(rootBuf, off + 8, 3, Charsets.US_ASCII).trim().uppercase()
                val fileType = typeFromExtension(extRaw)
                if (fileType != null) {
                    val entryBb = ByteBuffer.wrap(rootBuf, off, 32).order(ByteOrder.LITTLE_ENDIAN)
                    val hiClus = (rootBuf[off + 20].toInt() and 0xFF) or ((rootBuf[off + 21].toInt() and 0xFF) shl 8)
                    val loClus = (rootBuf[off + 26].toInt() and 0xFF) or ((rootBuf[off + 27].toInt() and 0xFF) shl 8)
                    val cluster = ((hiClus.toLong() shl 16) or loClus.toLong()) and 0x0FFF_FFFFL
                    val size = ByteBuffer.wrap(rootBuf).order(ByteOrder.LITTLE_ENDIAN).getInt(off + 28).toLong() and 0xFFFF_FFFFL

                    if (cluster >= 2L && size > 0L) {
                        val fileSectorInPart = dataStartSectorInPart + (cluster - 2L) * sectorsPerCluster.toLong()
                        val sectorsNeeded = (size + sectorSize - 1L) / sectorSize
                        if (fileSectorInPart >= dataStartSectorInPart && fileSectorInPart + sectorsNeeded <= partSectors) {
                            val absByteOffset = (partStartLba + fileSectorInPart) * sectorSize.toLong()
                            val baseChars = buildString {
                                for (k in 1 until 8) {
                                    val c = rootBuf[off + k].toInt() and 0xFF
                                    if (c in 0x21..0x7E) append(c.toChar())
                                }
                            }.trim()
                            idx++
                            val name = if (baseChars.isNotEmpty()) {
                                "${baseChars}_${idx}.${fileType.extension}"
                            } else {
                                "Deleted_${idx}.${fileType.extension}"
                            }
                            // Only accept if destination cluster isn't completely zeroed
                            val probe = runCatching { device.readBytesAt(absByteOffset, minOf(16, clusterBytes)) }.getOrNull()
                            if (probe != null && probe.any { it != 0.toByte() }) {
                                out += RecoverableFileItem(
                                    id = "fat_${absByteOffset}_${fileType.extension}",
                                    name = name,
                                    fileType = fileType,
                                    method = RecoverySourceMethod.DELETED_FAT_ENTRY,
                                    startByteOffset = absByteOffset,
                                    sizeBytes = size,
                                    selected = true
                                )
                            }
                        }
                    }
                }
            }
            off += 32
        }
        return out
    }

    private fun typeFromExtension(ext: String): RecoveredFileType? = when (ext.uppercase()) {
        "JPG", "JPEG" -> RecoveredFileType.JPEG
        "PNG" -> RecoveredFileType.PNG
        "GIF" -> RecoveredFileType.GIF
        "WEBP" -> RecoveredFileType.WEBP
        "MP4", "MOV", "M4V", "3GP" -> RecoveredFileType.MP4
        "AVI" -> RecoveredFileType.AVI
        "MKV" -> RecoveredFileType.MKV
        "PDF" -> RecoveredFileType.PDF
        "DOCX" -> RecoveredFileType.DOCX
        "XLSX" -> RecoveredFileType.XLSX
        "PPTX" -> RecoveredFileType.PPTX
        "ZIP" -> RecoveredFileType.ZIP
        "RTF" -> RecoveredFileType.RTF
        "TXT" -> RecoveredFileType.TXT
        else -> null
    }

    private fun detectHeaderType(buf: ByteArray, offset: Int, len: Int): RecoveredFileType? {
        if (offset + 16 > buf.size || len < 16) return null
        fun b(i: Int) = buf[offset + i].toInt() and 0xFF

        // JPEG: FF D8 FF (E0/E1/E2/DB/ED/FE)
        if (b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF &&
            (b(3) == 0xE0 || b(3) == 0xE1 || b(3) == 0xE2 || b(3) == 0xDB || b(3) == 0xED || b(3) == 0xEE || b(3) == 0xFE)
        ) {
            return RecoveredFileType.JPEG
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (b(0) == 0x89 && b(1) == 0x50 && b(2) == 0x4E && b(3) == 0x47 &&
            b(4) == 0x0D && b(5) == 0x0A && b(6) == 0x1A && b(7) == 0x0A
        ) {
            return RecoveredFileType.PNG
        }
        // GIF87a / GIF89a
        if (b(0) == 'G'.code && b(1) == 'I'.code && b(2) == 'F'.code && b(3) == '8'.code &&
            (b(4) == '7'.code || b(4) == '9'.code) && b(5) == 'a'.code
        ) {
            return RecoveredFileType.GIF
        }
        // RIFF WEBP / AVI
        if (b(0) == 'R'.code && b(1) == 'I'.code && b(2) == 'F'.code && b(3) == 'F'.code) {
            val form = String(buf, offset + 8, 4, Charsets.US_ASCII)
            if (form == "WEBP") return RecoveredFileType.WEBP
            if (form == "AVI ") return RecoveredFileType.AVI
        }
        // MP4 / MOV ISO BMFF: [4-byte size]['f','t','y','p']
        if (b(4) == 'f'.code && b(5) == 't'.code && b(6) == 'y'.code && b(7) == 'p'.code) {
            val boxSize = ByteBuffer.wrap(buf, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            if (boxSize in 16L..128L) {
                return RecoveredFileType.MP4
            }
        }
        // MKV / WebM EBML header: 1A 45 DF A3
        if (b(0) == 0x1A && b(1) == 0x45 && b(2) == 0xDF && b(3) == 0xA3) {
            return RecoveredFileType.MKV
        }
        // PDF: %PDF-1.
        if (b(0) == '%'.code && b(1) == 'P'.code && b(2) == 'D'.code && b(3) == 'F'.code && b(4) == '-'.code) {
            return RecoveredFileType.PDF
        }
        // ZIP / DOCX / XLSX / PPTX: PK 03 04
        if (b(0) == 0x50 && b(1) == 0x4B && b(2) == 0x03 && b(3) == 0x04) {
            return RecoveredFileType.ZIP
        }
        // RTF: {\rtf1
        if (b(0) == '{'.code && b(1) == '\\'.code && b(2) == 'r'.code && b(3) == 't'.code && b(4) == 'f'.code) {
            return RecoveredFileType.RTF
        }
        return null
    }

    private fun estimateCarvedSize(
        device: BlockDevice,
        type: RecoveredFileType,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        firstSector: ByteArray,
        scratchSector: ByteArray,
        cancelFlag: AtomicBoolean
    ): Long {
        val maxAvailableBytes = (maxEndLba - startLba) * sectorSize.toLong()
        return when (type) {
            RecoveredFileType.WEBP, RecoveredFileType.AVI -> {
                val riffPayload = ByteBuffer.wrap(firstSector).order(ByteOrder.LITTLE_ENDIAN).getInt(4).toLong() and 0xFFFF_FFFFL
                val total = riffPayload + 8L
                if (total in 32L..minOf(maxAvailableBytes, 256L * 1024L * 1024L)) total else 0L
            }
            RecoveredFileType.PNG -> parsePngExactSize(device, startLba, maxEndLba, sectorSize, cancelFlag)
            RecoveredFileType.MP4 -> parseMp4BoxChainSize(device, startLba, maxEndLba, sectorSize, cancelFlag)
            RecoveredFileType.JPEG -> parseJpegExactSize(device, startLba, maxEndLba, sectorSize, cancelFlag)
            RecoveredFileType.GIF -> scanTrailerSize(
                device = device,
                startLba = startLba,
                maxEndLba = maxEndLba,
                sectorSize = sectorSize,
                trailer = byteArrayOf(0x00, 0x3B),
                takeLastMatch = false,
                scratch = scratchSector,
                cancelFlag = cancelFlag
            )
            RecoveredFileType.PDF -> scanTrailerSize(
                device = device,
                startLba = startLba,
                maxEndLba = maxEndLba,
                sectorSize = sectorSize,
                trailer = "%%EOF".toByteArray(Charsets.US_ASCII),
                takeLastMatch = true,
                scratch = scratchSector,
                cancelFlag = cancelFlag
            )
            RecoveredFileType.ZIP, RecoveredFileType.DOCX, RecoveredFileType.XLSX, RecoveredFileType.PPTX ->
                parseZipEocdSize(device, startLba, maxEndLba, sectorSize, cancelFlag)
            RecoveredFileType.RTF -> parseRtfSize(device, startLba, maxEndLba, sectorSize, scratchSector, cancelFlag)
            RecoveredFileType.MKV, RecoveredFileType.TXT ->
                minOf(maxAvailableBytes, 1024L * 1024L)
        }
    }

    private fun parseJpegExactSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        cancelFlag: AtomicBoolean
    ): Long {
        val startByte = startLba * sectorSize.toLong()
        val maxBytes = minOf((maxEndLba - startLba) * sectorSize.toLong(), MAX_CARVE_SCAN_READ_BYTES.toLong())
        var offset = 2L // after FF D8
        var reachedSos = false
        while (offset + 2L <= maxBytes) {
            if (cancelFlag.get()) throw OperationCancelledException()
            if (!reachedSos) {
                val hdr = runCatching { device.readBytesAt(startByte + offset, 4) }.getOrNull() ?: return 0L
                val ff = hdr[0].toInt() and 0xFF
                if (ff != 0xFF) return 0L
                val marker = hdr[1].toInt() and 0xFF
                when {
                    marker == 0xFF -> { offset += 1L }
                    marker == 0x00 -> { offset += 2L }
                    marker == 0xD9 -> return offset + 2L
                    marker == 0xDA -> {
                        val segLen = ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
                        if (segLen < 2) return 0L
                        offset += 2L + segLen
                        reachedSos = true
                    }
                    marker in 0xD0..0xD8 || marker == 0x01 -> { offset += 2L }
                    else -> {
                        val segLen = ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
                        if (segLen < 2) return 0L
                        offset += 2L + segLen
                    }
                }
            } else {
                // In entropy-coded SOS scan data: FF 00 is byte-stuffing, FF D0..D7 are restarts, FF D9 is EOI
                val chunkLen = minOf(sectorSize.toLong(), maxBytes - offset).toInt()
                val buf = runCatching { device.readBytesAt(startByte + offset, chunkLen) }.getOrNull() ?: return 0L
                var i = 0
                while (i < buf.size - 1) {
                    if ((buf[i].toInt() and 0xFF) == 0xFF) {
                        val next = buf[i + 1].toInt() and 0xFF
                        if (next == 0xD9) {
                            return offset + i + 2L
                        } else if (next == 0x00 || next in 0xD0..0xD7) {
                            i += 2
                            continue
                        } else if (next == 0xFF) {
                            i++
                            continue
                        }
                    }
                    i++
                }
                offset += maxOf(1, chunkLen - 1).toLong()
            }
        }
        return 0L
    }

    private fun parsePngExactSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        cancelFlag: AtomicBoolean
    ): Long {
        val startByte = startLba * sectorSize.toLong()
        val maxBytes = minOf((maxEndLba - startLba) * sectorSize.toLong(), MAX_CARVE_SCAN_READ_BYTES.toLong())
        var offset = 8L // after PNG signature
        while (offset + 12L <= maxBytes) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val hdr = runCatching { device.readBytesAt(startByte + offset, 8) }.getOrNull() ?: return 0L
            val chunkLen = ByteBuffer.wrap(hdr, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            val chunkType = String(hdr, 4, 4, Charsets.US_ASCII)
            if (chunkLen > MAX_CARVE_SCAN_READ_BYTES) return 0L
            offset += 12L + chunkLen
            if (chunkType == "IEND") {
                return if (offset <= maxBytes) offset else 0L
            }
        }
        return 0L
    }

    private fun parseMp4BoxChainSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        cancelFlag: AtomicBoolean
    ): Long {
        val startByte = startLba * sectorSize.toLong()
        val maxBytes = minOf((maxEndLba - startLba) * sectorSize.toLong(), MAX_MP4_CARVE_BYTES)
        var offset = 0L
        var sawMoovOrMdat = false
        val validBoxes = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "uuid", "meta", "pdin", "sidx", "moof")
        while (offset + 8L <= maxBytes) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val hdr = runCatching { device.readBytesAt(startByte + offset, 8) }.getOrNull() ?: break
            var boxSize = ByteBuffer.wrap(hdr, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            val boxType = String(hdr, 4, 4, Charsets.US_ASCII)
            if (boxType !in validBoxes) break
            if (boxSize == 1L && offset + 16L <= maxBytes) {
                val ext = runCatching { device.readBytesAt(startByte + offset + 8L, 8) }.getOrNull() ?: break
                boxSize = ByteBuffer.wrap(ext, 0, 8).order(ByteOrder.BIG_ENDIAN).long
            }
            if (boxSize < 8L || offset + boxSize > maxBytes) break
            if (boxType == "moov" || boxType == "mdat") sawMoovOrMdat = true
            offset += boxSize
        }
        return if (sawMoovOrMdat && offset >= 64L) offset else 0L
    }

    private fun parseZipEocdSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        cancelFlag: AtomicBoolean
    ): Long {
        val startByte = startLba * sectorSize.toLong()
        val maxBytes = minOf((maxEndLba - startLba) * sectorSize.toLong(), MAX_CARVE_SCAN_READ_BYTES.toLong())
        val window = ByteArray(sectorSize + 64)
        var offset = 0L
        var lastEnd = 0L
        while (offset < maxBytes) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val toRead = minOf(sectorSize.toLong(), maxBytes - offset).toInt()
            val bytes = runCatching { device.readBytesAt(startByte + offset, toRead) }.getOrNull() ?: break
            for (i in 0..bytes.size - 22) {
                if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                    bytes[i + 2] == 0x05.toByte() && bytes[i + 3] == 0x06.toByte()
                ) {
                    val commentLen = ByteBuffer.wrap(bytes, i + 20, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                    lastEnd = offset + i + 22L + commentLen
                }
            }
            if (lastEnd > 0L && offset - lastEnd > 65_536L) break
            offset += toRead
        }
        // Fallback check spanning boundary via window if file is small
        if (lastEnd <= 0L && maxBytes <= 512_000L && window.isNotEmpty()) {
            val all = runCatching { device.readBytesAt(startByte, maxBytes.toInt()) }.getOrNull()
            if (all != null) {
                for (i in 0..all.size - 22) {
                    if (all[i] == 0x50.toByte() && all[i + 1] == 0x4B.toByte() &&
                        all[i + 2] == 0x05.toByte() && all[i + 3] == 0x06.toByte()
                    ) {
                        val commentLen = ByteBuffer.wrap(all, i + 20, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                        lastEnd = i + 22L + commentLen
                    }
                }
            }
        }
        return if (lastEnd in 30L..maxBytes) lastEnd else 0L
    }

    private fun refineZipDocumentType(
        device: BlockDevice,
        startByte: Long,
        detected: RecoveredFileType
    ): RecoveredFileType {
        if (detected != RecoveredFileType.ZIP) return detected
        val probe = runCatching { device.readBytesAt(startByte, 512) }.getOrNull() ?: return detected
        val text = String(probe, Charsets.ISO_8859_1)
        return when {
            text.contains("word/") -> RecoveredFileType.DOCX
            text.contains("xl/") -> RecoveredFileType.XLSX
            text.contains("ppt/") -> RecoveredFileType.PPTX
            else -> RecoveredFileType.ZIP
        }
    }

    private fun parseRtfSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        scratch: ByteArray,
        cancelFlag: AtomicBoolean
    ): Long {
        val maxSectors = minOf(maxEndLba - startLba, (MAX_CARVE_SCAN_READ_BYTES / sectorSize).toLong())
        var depth = 0
        var started = false
        var pos = 0L
        var s = 0L
        while (s < maxSectors) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val ok = runCatching { device.readSectors(startLba + s, 1, scratch, 0) }.isSuccess
            if (!ok) break
            for (i in 0 until sectorSize) {
                val c = scratch[i].toInt() and 0xFF
                pos++
                if (c == '{'.code) {
                    started = true
                    depth++
                } else if (c == '}'.code && started) {
                    depth--
                    if (depth == 0) return pos
                } else if (c == 0 && started) {
                    return 0L
                }
            }
            s++
        }
        return 0L
    }

    private fun scanTrailerSize(
        device: BlockDevice,
        startLba: Long,
        maxEndLba: Long,
        sectorSize: Int,
        trailer: ByteArray,
        takeLastMatch: Boolean,
        scratch: ByteArray,
        cancelFlag: AtomicBoolean
    ): Long {
        val maxSectors = minOf(maxEndLba - startLba, (MAX_CARVE_SCAN_READ_BYTES / sectorSize).toLong())
        val prevTail = ByteArray(trailer.size)
        var hasPrev = false
        var lastFoundEnd = 0L
        var s = 0L

        while (s < maxSectors) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val ok = runCatching { device.readSectors(startLba + s, 1, scratch, 0) }.isSuccess
            if (!ok) break

            val combined = if (hasPrev) prevTail + scratch else scratch
            val baseOffset = s * sectorSize.toLong() - (if (hasPrev) trailer.size.toLong() else 0L)
            for (i in 0..combined.size - trailer.size) {
                var matched = true
                for (j in trailer.indices) {
                    if (combined[i + j] != trailer[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) {
                    val endPos = baseOffset + i + trailer.size
                    if (!takeLastMatch) return endPos
                    lastFoundEnd = endPos
                }
            }
            if (sectorSize >= trailer.size) {
                System.arraycopy(scratch, sectorSize - trailer.size, prevTail, 0, trailer.size)
                hasPrev = true
            }
            s++
        }
        return lastFoundEnd
    }
}
