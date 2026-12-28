package com.example.feature.tools.multiboot

import com.example.feature.tools.multiboot.PartitionTableBuilder.SECTOR_SIZE
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeUInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeUShort
import com.example.feature.tools.multiboot.PartitionTableBuilder.putLeInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.putLeShort
import java.io.InputStream
import java.security.SecureRandom
import java.util.Locale

/**
 * Pure-Kotlin FAT32 formatter and read/write ISO manager for users who explicitly pick FAT32
 * in Advanced Options. Enforces the hard FAT32 limit of 4 GiB - 1 byte per file.
 */
class Fat32Volume private constructor(
    private val device: BlockDevice,
    val startLba: Long,
    val totalSectors: Long,
    val reservedSectors: Int,
    val fatCount: Int,
    val sectorsPerFat: Long,
    val sectorsPerCluster: Int,
    val rootCluster: Long,
    val totalDataClusters: Long
) {
    val clusterSizeBytes: Int get() = sectorsPerCluster * SECTOR_SIZE
    val firstDataSector: Long get() = reservedSectors.toLong() + fatCount * sectorsPerFat
    val totalBytes: Long get() = totalDataClusters * clusterSizeBytes

    private fun clusterToLba(cluster: Long): Long =
        startLba + firstDataSector + (cluster - 2L) * sectorsPerCluster

    private fun readCluster(cluster: Long): ByteArray {
        val buf = ByteArray(clusterSizeBytes)
        device.readSectors(clusterToLba(cluster), sectorsPerCluster, buf, 0)
        return buf
    }

    private fun writeCluster(cluster: Long, data: ByteArray) {
        device.writeSectors(clusterToLba(cluster), sectorsPerCluster, data, 0)
    }

    private fun readFatEntry(cluster: Long): Long {
        val byteOff = cluster * 4L
        val secOff = byteOff / SECTOR_SIZE
        val inSec = (byteOff % SECTOR_SIZE).toInt()
        val sec = ByteArray(SECTOR_SIZE)
        device.readSectors(startLba + reservedSectors + secOff, 1, sec, 0)
        return getLeUInt(sec, inSec) and 0x0FFF_FFFFL
    }

    private fun writeFatEntry(cluster: Long, value: Long) {
        val byteOff = cluster * 4L
        val secOff = byteOff / SECTOR_SIZE
        val inSec = (byteOff % SECTOR_SIZE).toInt()
        val sec = ByteArray(SECTOR_SIZE)
        device.readSectors(startLba + reservedSectors + secOff, 1, sec, 0)
        val preserved = getLeInt(sec, inSec) and 0xF000_0000.toInt()
        putLeInt(sec, inSec, preserved or (value.toInt() and 0x0FFF_FFFF))
        for (f in 0 until fatCount) {
            device.writeSectors(startLba + reservedSectors + f * sectorsPerFat + secOff, 1, sec, 0)
        }
    }

    fun freeBytes(): Long {
        var freeClusters = 0L
        val sec = ByteArray(SECTOR_SIZE)
        val entriesPerSec = SECTOR_SIZE / 4
        var cluster = 2L
        val maxCluster = totalDataClusters + 2L
        var secIdx = 0L
        while (cluster < maxCluster && secIdx < sectorsPerFat) {
            device.readSectors(startLba + reservedSectors + secIdx, 1, sec, 0)
            val startIdx = if (secIdx == 0L) 2 else 0
            for (i in startIdx until entriesPerSec) {
                if (cluster >= maxCluster) break
                val v = getLeUInt(sec, i * 4) and 0x0FFF_FFFFL
                if (v == 0L) freeClusters++
                cluster++
            }
            secIdx++
        }
        return freeClusters * clusterSizeBytes
    }

    private fun rootClusters(): List<Long> {
        val list = mutableListOf<Long>()
        var c = rootCluster
        val guard = mutableSetOf<Long>()
        while (c in 2L until (totalDataClusters + 2L) && guard.add(c)) {
            list += c
            val next = readFatEntry(c)
            if (next >= 0x0FFF_FFF8L || next < 2L) break
            c = next
        }
        return list
    }

    private data class FatEntryRef(
        val fileName: String,
        val sizeBytes: Long,
        val firstCluster: Long,
        val slots: List<Pair<Long, Int>>
    )

    private fun scanRootEntries(includeNonIso: Boolean = false): List<FatEntryRef> {
        val clusters = rootClusters()
        val entriesPerCluster = clusterSizeBytes / 32
        val result = mutableListOf<FatEntryRef>()
        val lfnParts = mutableListOf<Triple<Long, Int, String>>()
        val lfnSlots = mutableListOf<Pair<Long, Int>>()

        for (c in clusters) {
            val data = readCluster(c)
            for (idx in 0 until entriesPerCluster) {
                val off = idx * 32
                val first = data[off].toInt() and 0xFF
                if (first == 0x00) return result
                if (first == 0xE5) {
                    lfnParts.clear()
                    lfnSlots.clear()
                    continue
                }
                val attr = data[off + 11].toInt() and 0xFF
                if (attr == 0x0F) {
                    lfnParts += Triple(c, idx, decodeLfnChunk(data, off))
                    lfnSlots += c to idx
                } else {
                    if ((attr and 0x08) == 0 && (attr and 0x10) == 0) {
                        val name = if (lfnParts.isNotEmpty()) {
                            lfnParts.asReversed().joinToString("") { it.third }.trimEnd('\u0000', '\uFFFF')
                        } else {
                            decodeSfn(data, off)
                        }
                        val hi = getLeUShort(data, off + 20).toLong()
                        val lo = getLeUShort(data, off + 26).toLong()
                        val firstCluster = (hi shl 16) or lo
                        val size = getLeUInt(data, off + 28)
                        if (includeNonIso || ExFatVolume.isSupportedBootExtension(name)) {
                            val allSlots = lfnSlots.toMutableList().apply { add(c to idx) }
                            result += FatEntryRef(name, size, firstCluster, allSlots)
                        }
                    }
                    lfnParts.clear()
                    lfnSlots.clear()
                }
            }
        }
        return result
    }

    fun listIsoFiles(): List<IsoEntry> = scanRootEntries(false).map {
        IsoEntry(
            fileName = it.fileName,
            displayTitle = friendlyIsoTitle(it.fileName),
            sizeBytes = it.sizeBytes,
            firstCluster = it.firstCluster,
            isContiguous = false
        )
    }.sortedBy { it.fileName.lowercase(Locale.US) }

    fun writeFile(
        fileName: String,
        expectedSize: Long,
        inputStream: InputStream,
        onProgress: (written: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): IsoEntry {
        val cleanName = ExFatVolume.sanitizeFileName(fileName)
        require(cleanName.isNotEmpty()) { "Invalid file name." }
        if (expectedSize > FAT32_MAX_FILE_BYTES) {
            throw FileTooLargeForFileSystemException(expectedSize, IsoFileSystem.FAT32)
        }
        if (expectedSize <= 0L) throw MultibootException("File is empty or size could not be determined.")

        val existing = scanRootEntries(true).firstOrNull { it.fileName.equals(cleanName, ignoreCase = true) }
        val avail = freeBytes() + (existing?.sizeBytes ?: 0L)
        if (expectedSize > avail) throw LowSpaceException(expectedSize, avail)
        if (existing != null) deleteFile(existing.fileName)

        val needed = ((expectedSize + clusterSizeBytes - 1L) / clusterSizeBytes).toInt()
        val allocated = allocateFreeClusters(needed) ?: throw LowSpaceException(expectedSize, freeBytes())
        val clusterBuf = ByteArray(clusterSizeBytes)
        var writtenTotal = 0L
        try {
            for (i in allocated.indices) {
                if (isCancelled()) throw OperationCancelledException()
                if (!device.isConnected) throw UsbDisconnectedException()
                var filled = 0
                while (filled < clusterSizeBytes) {
                    val r = inputStream.read(clusterBuf, filled, clusterSizeBytes - filled)
                    if (r <= 0) break
                    filled += r
                }
                if (filled == 0) break
                if (filled < clusterSizeBytes) {
                    java.util.Arrays.fill(clusterBuf, filled, clusterSizeBytes, 0.toByte())
                }
                writeCluster(allocated[i], clusterBuf)
                writtenTotal += filled
                onProgress(writtenTotal, expectedSize)
            }
            if (writtenTotal > FAT32_MAX_FILE_BYTES) {
                throw FileTooLargeForFileSystemException(writtenTotal, IsoFileSystem.FAT32)
            }
            val usedCount = ((writtenTotal + clusterSizeBytes - 1L) / clusterSizeBytes).toInt().coerceAtLeast(1)
            val used = allocated.subList(0, usedCount)
            for (i in used.indices) {
                val next = if (i + 1 < used.size) used[i + 1] else 0x0FFF_FFFFL
                writeFatEntry(used[i], next)
            }
            insertDirectoryEntries(cleanName, used.first(), writtenTotal)
            device.flush()
            return IsoEntry(cleanName, friendlyIsoTitle(cleanName), writtenTotal, used.first(), isContiguous = false)
        } catch (t: Throwable) {
            runCatching {
                for (c in allocated) writeFatEntry(c, 0L)
                device.flush()
            }
            throw t
        }
    }

    fun deleteFile(fileName: String): Boolean {
        val target = scanRootEntries(true).firstOrNull { it.fileName.equals(fileName, ignoreCase = true) }
            ?: return false
        val cache = mutableMapOf<Long, ByteArray>()
        for ((c, idx) in target.slots) {
            val data = cache.getOrPut(c) { readCluster(c) }
            data[idx * 32] = 0xE5.toByte()
        }
        cache.forEach { (c, data) -> writeCluster(c, data) }

        var c = target.firstCluster
        val guard = mutableSetOf<Long>()
        while (c in 2L until (totalDataClusters + 2L) && guard.add(c)) {
            val next = readFatEntry(c)
            writeFatEntry(c, 0L)
            if (next >= 0x0FFF_FFF8L || next < 2L) break
            c = next
        }
        device.flush()
        return true
    }

    private fun allocateFreeClusters(needed: Int): List<Long>? {
        val out = ArrayList<Long>(needed)
        val sec = ByteArray(SECTOR_SIZE)
        val maxCluster = totalDataClusters + 2L
        var cluster = 2L
        var secIdx = 0L
        while (cluster < maxCluster && secIdx < sectorsPerFat && out.size < needed) {
            device.readSectors(startLba + reservedSectors + secIdx, 1, sec, 0)
            val startIdx = if (secIdx == 0L) 2 else 0
            for (i in startIdx until (SECTOR_SIZE / 4)) {
                if (cluster >= maxCluster || out.size >= needed) break
                val v = getLeUInt(sec, i * 4) and 0x0FFF_FFFFL
                if (v == 0L) out += cluster
                cluster++
            }
            secIdx++
        }
        return if (out.size == needed) out else null
    }

    private fun insertDirectoryEntries(fileName: String, firstCluster: Long, fileSize: Long) {
        val sfn = buildShortName(fileName)
        val checksum = lfnChecksum(sfn)
        val lfnCount = (fileName.length + 12) / 13
        val entries = mutableListOf<ByteArray>()
        for (seq in lfnCount downTo 1) {
            val e = ByteArray(32)
            e[0] = (seq or if (seq == lfnCount) 0x40 else 0x00).toByte()
            e[11] = 0x0F
            e[13] = checksum.toByte()
            val start = (seq - 1) * 13
            val positions = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)
            for (k in positions.indices) {
                val idx = start + k
                val code = when {
                    idx < fileName.length -> fileName[idx].code
                    idx == fileName.length -> 0x0000
                    else -> 0xFFFF
                }
                putLeShort(e, positions[k], code)
            }
            entries += e
        }
        val sfnEntry = ByteArray(32)
        System.arraycopy(sfn, 0, sfnEntry, 0, 11)
        sfnEntry[11] = 0x20
        putLeShort(sfnEntry, 20, ((firstCluster ushr 16) and 0xFFFFL).toInt())
        putLeShort(sfnEntry, 26, (firstCluster and 0xFFFFL).toInt())
        putLeInt(sfnEntry, 28, fileSize.toInt())
        entries += sfnEntry

        val clusters = rootClusters().toMutableList()
        val entriesPerCluster = clusterSizeBytes / 32
        val cache = clusters.associateWith { readCluster(it) }.toMutableMap()
        val totalSlots = clusters.size * entriesPerCluster
        var startSlot = -1
        var run = 0
        for (g in 0 until totalSlots) {
            val c = clusters[g / entriesPerCluster]
            val firstByte = cache.getValue(c)[(g % entriesPerCluster) * 32].toInt() and 0xFF
            if (firstByte == 0x00 || firstByte == 0xE5) {
                if (startSlot < 0) startSlot = g
                run++
                if (run == entries.size) break
            } else {
                startSlot = -1
                run = 0
            }
        }
        if (run < entries.size) {
            val extra = allocateFreeClusters(1)?.first() ?: throw LowSpaceException(clusterSizeBytes.toLong(), 0L)
            writeFatEntry(clusters.last(), extra)
            writeFatEntry(extra, 0x0FFF_FFFFL)
            cache[extra] = ByteArray(clusterSizeBytes)
            clusters += extra
            startSlot = (clusters.size - 1) * entriesPerCluster
        }
        val touched = mutableSetOf<Long>()
        for (i in entries.indices) {
            val g = startSlot + i
            val c = clusters[g / entriesPerCluster]
            val off = (g % entriesPerCluster) * 32
            System.arraycopy(entries[i], 0, cache.getValue(c), off, 32)
            touched += c
        }
        touched.forEach { writeCluster(it, cache.getValue(it)) }
    }

    private fun decodeLfnChunk(data: ByteArray, off: Int): String {
        val positions = intArrayOf(1, 3, 5, 7, 9, 14, 16, 18, 20, 22, 24, 28, 30)
        val sb = StringBuilder(13)
        for (p in positions) {
            val v = getLeUShort(data, off + p)
            if (v == 0x0000 || v == 0xFFFF) break
            sb.append(v.toChar())
        }
        return sb.toString()
    }

    private fun decodeSfn(data: ByteArray, off: Int): String {
        val name = String(data, off, 8, Charsets.US_ASCII).trimEnd(' ')
        val ext = String(data, off + 8, 3, Charsets.US_ASCII).trimEnd(' ')
        return if (ext.isEmpty()) name else "$name.$ext"
    }

    private fun buildShortName(name: String): ByteArray {
        val out = ByteArray(11) { ' '.code.toByte() }
        val base = name.substringBeforeLast('.').uppercase(Locale.US).replace(Regex("[^A-Z0-9_]"), "")
        val ext = name.substringAfterLast('.', "").uppercase(Locale.US).replace(Regex("[^A-Z0-9]"), "")
        val shortBase = if (base.length > 6) base.take(6) + "~1" else base.ifEmpty { "FILE" }
        shortBase.take(8).toByteArray(Charsets.US_ASCII).copyInto(out, 0)
        ext.take(3).toByteArray(Charsets.US_ASCII).copyInto(out, 8)
        return out
    }

    private fun lfnChecksum(sfn: ByteArray): Int {
        var sum = 0
        for (b in sfn) {
            sum = ((sum and 1) shl 7) + (sum ushr 1) + (b.toInt() and 0xFF)
            sum = sum and 0xFF
        }
        return sum
    }

    companion object {
        fun isFat32Partition(device: BlockDevice, startLba: Long): Boolean {
            if (startLba < 0L || startLba >= device.sectorCount) return false
            val sec = ByteArray(SECTOR_SIZE)
            device.readSectors(startLba, 1, sec, 0)
            return String(sec, 82, 8, Charsets.US_ASCII) == "FAT32   " &&
                sec[510] == 0x55.toByte() && sec[511] == 0xAA.toByte()
        }

        fun mount(device: BlockDevice, startLba: Long): Fat32Volume? {
            if (!isFat32Partition(device, startLba)) return null
            val bpb = ByteArray(SECTOR_SIZE)
            device.readSectors(startLba, 1, bpb, 0)
            val spc = bpb[13].toInt() and 0xFF
            val reserved = getLeUShort(bpb, 14)
            val fatCount = bpb[16].toInt() and 0xFF
            val totalSectors = getLeUInt(bpb, 32)
            val sectorsPerFat = getLeUInt(bpb, 36)
            val rootCluster = getLeUInt(bpb, 44)
            val dataSectors = totalSectors - reserved - fatCount * sectorsPerFat
            val dataClusters = dataSectors / spc
            if (spc <= 0 || dataClusters < 65_525L) return null
            return Fat32Volume(device, startLba, totalSectors, reserved, fatCount, sectorsPerFat, spc, rootCluster, dataClusters)
        }

        fun format(
            device: BlockDevice,
            startLba: Long,
            sectorCount: Long,
            volumeLabel: String = "VENTOY",
            volumeSerial: Int = SecureRandom().nextInt()
        ): Fat32Volume {
            require(sectorCount >= 131_072L) { "FAT32 partition must be at least 64 MB." }
            val reserved = 32
            val fatCount = 2
            val spc = when {
                sectorCount >= 67_108_864L -> 64 // 32 KiB
                sectorCount >= 16_777_216L -> 16 // 8 KiB
                else -> 8                         // 4 KiB
            }
            val tmp = sectorCount - reserved
            val fatSize = ((tmp / ((256 * spc + fatCount) / 2)) + 1L).coerceAtLeast(16L)
            val dataSectors = sectorCount - reserved - fatCount * fatSize
            val dataClusters = dataSectors / spc
            require(dataClusters >= 65_525L) { "Partition too small for FAT32; use exFAT." }

            val bpb = ByteArray(SECTOR_SIZE)
            bpb[0] = 0xEB.toByte()
            bpb[1] = 0x58
            bpb[2] = 0x90.toByte()
            "MSDOS5.0".toByteArray(Charsets.US_ASCII).copyInto(bpb, 3)
            putLeShort(bpb, 11, SECTOR_SIZE)
            bpb[13] = spc.toByte()
            putLeShort(bpb, 14, reserved)
            bpb[16] = fatCount.toByte()
            bpb[21] = 0xF8.toByte()
            putLeShort(bpb, 24, 63)
            putLeShort(bpb, 26, 255)
            putLeInt(bpb, 28, startLba.toInt())
            putLeInt(bpb, 32, sectorCount.toInt())
            putLeInt(bpb, 36, fatSize.toInt())
            putLeInt(bpb, 44, 2) // root cluster
            putLeShort(bpb, 48, 1) // FSInfo sector
            putLeShort(bpb, 50, 6) // Backup boot sector
            bpb[64] = 0x80.toByte()
            bpb[66] = 0x29
            putLeInt(bpb, 67, volumeSerial)
            val paddedLabel = volumeLabel.uppercase(Locale.US).padEnd(11, ' ').take(11)
            paddedLabel.toByteArray(Charsets.US_ASCII).copyInto(bpb, 71)
            "FAT32   ".toByteArray(Charsets.US_ASCII).copyInto(bpb, 82)
            bpb[510] = 0x55
            bpb[511] = 0xAA.toByte()

            val fsInfo = ByteArray(SECTOR_SIZE)
            putLeInt(fsInfo, 0, 0x41615252)
            putLeInt(fsInfo, 484, 0x61417272)
            putLeInt(fsInfo, 488, (dataClusters - 1L).toInt())
            putLeInt(fsInfo, 492, 3)
            fsInfo[510] = 0x55
            fsInfo[511] = 0xAA.toByte()

            device.writeSectors(startLba, 1, bpb, 0)
            device.writeSectors(startLba + 1, 1, fsInfo, 0)
            device.writeSectors(startLba + 6, 1, bpb, 0)
            device.writeSectors(startLba + 7, 1, fsInfo, 0)

            device.zeroSectors(startLba + reserved, fatCount * fatSize)
            val fatHead = ByteArray(SECTOR_SIZE)
            putLeInt(fatHead, 0, 0x0FFF_FFF8)
            putLeInt(fatHead, 4, 0x0FFF_FFFF)
            putLeInt(fatHead, 8, 0x0FFF_FFFF) // root dir cluster 2
            device.writeSectors(startLba + reserved, 1, fatHead, 0)
            device.writeSectors(startLba + reserved + fatSize, 1, fatHead, 0)

            val volume = Fat32Volume(device, startLba, sectorCount, reserved, fatCount, fatSize, spc, 2L, dataClusters)
            val rootData = ByteArray(spc * SECTOR_SIZE)
            paddedLabel.toByteArray(Charsets.US_ASCII).copyInto(rootData, 0)
            rootData[11] = 0x08 // Volume Label attribute
            volume.writeCluster(2L, rootData)
            device.flush()
            return volume
        }
    }
}
