package com.example.feature.tools.multiboot

import com.example.feature.tools.multiboot.PartitionTableBuilder.SECTOR_SIZE
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeLong
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeUInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.getLeUShort
import com.example.feature.tools.multiboot.PartitionTableBuilder.putLeInt
import com.example.feature.tools.multiboot.PartitionTableBuilder.putLeLong
import com.example.feature.tools.multiboot.PartitionTableBuilder.putLeShort
import java.io.InputStream
import java.security.SecureRandom
import java.util.Calendar
import java.util.Locale

/**
 * Pure-Kotlin exFAT volume formatter and file manager implementing the Microsoft exFAT
 * specification (Rev 1.00) with full 64-bit file sizes (> 4 GB ISOs supported natively).
 *
 * Uses contiguous allocation with the `NoFatChain` flag when possible (ideal for Ventoy
 * boot speed and large Windows/Linux ISOs) and automatically falls back to FAT chaining
 * when free space is fragmented.
 */
class ExFatVolume private constructor(
    private val device: BlockDevice,
    val startLba: Long,
    val totalSectors: Long,
    val fatOffsetSectors: Long,
    val fatLengthSectors: Long,
    val clusterHeapOffsetSectors: Long,
    val clusterCount: Long,
    val rootDirCluster: Long,
    val sectorsPerCluster: Int,
    val bitmapStartCluster: Long,
    val bitmapDataLength: Long
) {
    val clusterSizeBytes: Int get() = sectorsPerCluster * SECTOR_SIZE
    val totalBytes: Long get() = clusterCount * clusterSizeBytes

    private fun clusterToLba(cluster: Long): Long {
        require(cluster >= 2L && cluster < clusterCount + 2L) {
            "Invalid exFAT cluster: $cluster (max=${clusterCount + 1L})"
        }
        return startLba + clusterHeapOffsetSectors + (cluster - 2L) * sectorsPerCluster
    }

    private fun readCluster(cluster: Long): ByteArray {
        val buf = ByteArray(clusterSizeBytes)
        device.readSectors(clusterToLba(cluster), sectorsPerCluster, buf, 0)
        return buf
    }

    private fun writeCluster(cluster: Long, data: ByteArray) {
        require(data.size == clusterSizeBytes)
        device.writeSectors(clusterToLba(cluster), sectorsPerCluster, data, 0)
    }

    private fun readFatEntry(cluster: Long): Long {
        val byteOff = cluster * 4L
        val sectorOff = byteOff / SECTOR_SIZE
        val inSector = (byteOff % SECTOR_SIZE).toInt()
        val sec = ByteArray(SECTOR_SIZE)
        device.readSectors(startLba + fatOffsetSectors + sectorOff, 1, sec, 0)
        return getLeUInt(sec, inSector)
    }

    private fun writeFatEntry(cluster: Long, value: Long) {
        val byteOff = cluster * 4L
        val sectorOff = byteOff / SECTOR_SIZE
        val inSector = (byteOff % SECTOR_SIZE).toInt()
        val sec = ByteArray(SECTOR_SIZE)
        device.readSectors(startLba + fatOffsetSectors + sectorOff, 1, sec, 0)
        putLeInt(sec, inSector, (value and 0xFFFF_FFFFL).toInt())
        device.writeSectors(startLba + fatOffsetSectors + sectorOff, 1, sec, 0)
    }

    private fun readBitmap(): ByteArray {
        val needed = ((clusterCount + 7L) / 8L).toInt()
        val out = ByteArray(needed)
        var remaining = needed
        var outPos = 0
        var cluster = bitmapStartCluster
        while (remaining > 0 && cluster >= 2L && cluster < clusterCount + 2L) {
            val cData = readCluster(cluster)
            val copy = minOf(remaining, cData.size)
            System.arraycopy(cData, 0, out, outPos, copy)
            outPos += copy
            remaining -= copy
            cluster += 1L // allocation bitmap is contiguous from cluster 2 when formatted by us/OS
        }
        return out
    }

    private fun writeBitmap(bitmap: ByteArray) {
        var remaining = bitmap.size
        var srcPos = 0
        var cluster = bitmapStartCluster
        while (remaining > 0 && cluster >= 2L && cluster < clusterCount + 2L) {
            val cData = ByteArray(clusterSizeBytes)
            val copy = minOf(remaining, cData.size)
            System.arraycopy(bitmap, srcPos, cData, 0, copy)
            writeCluster(cluster, cData)
            srcPos += copy
            remaining -= copy
            cluster += 1L
        }
    }

    private fun isClusterAllocated(bitmap: ByteArray, cluster: Long): Boolean {
        val idx = (cluster - 2L).toInt()
        val byteIdx = idx ushr 3
        val bitIdx = idx and 7
        if (byteIdx !in bitmap.indices) return true
        return (bitmap[byteIdx].toInt() and (1 shl bitIdx)) != 0
    }

    private fun setClusterAllocated(bitmap: ByteArray, cluster: Long, allocated: Boolean) {
        val idx = (cluster - 2L).toInt()
        val byteIdx = idx ushr 3
        val bitIdx = idx and 7
        if (byteIdx !in bitmap.indices) return
        bitmap[byteIdx] = if (allocated) {
            (bitmap[byteIdx].toInt() or (1 shl bitIdx)).toByte()
        } else {
            (bitmap[byteIdx].toInt() and (1 shl bitIdx).inv()).toByte()
        }
    }

    private fun rootDirectoryClusters(): List<Long> {
        val result = mutableListOf<Long>()
        var current = rootDirCluster
        val guard = mutableSetOf<Long>()
        while (current in 2L until (clusterCount + 2L) && guard.add(current)) {
            result += current
            val next = readFatEntry(current)
            if (next >= FAT_EOF_MIN || next < 2L) break
            current = next
        }
        return result
    }

    fun freeBytes(): Long {
        val bitmap = readBitmap()
        var freeClusters = 0L
        for (i in 0L until clusterCount) {
            val byteIdx = (i ushr 3).toInt()
            val bitIdx = (i and 7L).toInt()
            if (byteIdx < bitmap.size && (bitmap[byteIdx].toInt() and (1 shl bitIdx)) == 0) {
                freeClusters++
            }
        }
        return freeClusters * clusterSizeBytes
    }

    private data class DirEntryRef(
        val fileName: String,
        val sizeBytes: Long,
        val firstCluster: Long,
        val noFatChain: Boolean,
        val startCluster: Long,
        val startEntryIndex: Int,
        val totalEntries: Int
    )

    private fun scanRootEntries(includeNonIso: Boolean = false): List<DirEntryRef> {
        val clusters = rootDirectoryClusters()
        val entriesPerCluster = clusterSizeBytes / 32
        val rawSlots = mutableListOf<Pair<Long, ByteArray>>()
        for (c in clusters) {
            rawSlots += c to readCluster(c)
        }
        val flat = ArrayList<Triple<Long, Int, ByteArray>>(rawSlots.size * entriesPerCluster)
        for ((c, data) in rawSlots) {
            for (i in 0 until entriesPerCluster) {
                flat += Triple(c, i, data.copyOfRange(i * 32, i * 32 + 32))
            }
        }

        val found = mutableListOf<DirEntryRef>()
        var idx = 0
        while (idx < flat.size) {
            val (slotCluster, slotIndex, entry) = flat[idx]
            val type = entry[0].toInt() and 0xFF
            if (type == 0x00) break
            if (type == 0x85 && idx + 1 < flat.size) {
                val secCount = entry[1].toInt() and 0xFF
                val fileAttrs = getLeUShort(entry, 4)
                val isDir = (fileAttrs and 0x10) != 0
                if (idx + secCount < flat.size) {
                    val stream = flat[idx + 1].third
                    val streamType = stream[0].toInt() and 0xFF
                    if (streamType == 0xC0 && !isDir) {
                        val secFlags = stream[1].toInt() and 0xFF
                        val noFatChain = (secFlags and 0x02) != 0
                        val nameLen = stream[3].toInt() and 0xFF
                        val firstCluster = getLeUInt(stream, 20)
                        val dataLen = getLeLong(stream, 24)
                        val sb = StringBuilder(nameLen)
                        var n = 2
                        while (n <= secCount && sb.length < nameLen) {
                            val nameEntry = flat[idx + n].third
                            if ((nameEntry[0].toInt() and 0xFF) == 0xC1) {
                                for (k in 0 until 15) {
                                    if (sb.length >= nameLen) break
                                    val ch = getLeUShort(nameEntry, 2 + k * 2).toChar()
                                    sb.append(ch)
                                }
                            }
                            n++
                        }
                        val name = sb.toString()
                        val extOk = includeNonIso || isSupportedBootExtension(name)
                        if (extOk && name.isNotEmpty()) {
                            found += DirEntryRef(
                                fileName = name,
                                sizeBytes = dataLen,
                                firstCluster = firstCluster,
                                noFatChain = noFatChain,
                                startCluster = slotCluster,
                                startEntryIndex = slotIndex,
                                totalEntries = 1 + secCount
                            )
                        }
                    }
                    idx += 1 + secCount
                    continue
                }
            }
            idx++
        }
        return found
    }

    fun listIsoFiles(): List<IsoEntry> = scanRootEntries(includeNonIso = false).map {
        IsoEntry(
            fileName = it.fileName,
            displayTitle = friendlyIsoTitle(it.fileName),
            sizeBytes = it.sizeBytes,
            firstCluster = it.firstCluster,
            isContiguous = it.noFatChain
        )
    }.sortedBy { it.fileName.lowercase(Locale.US) }

    fun writeFile(
        fileName: String,
        expectedSize: Long,
        inputStream: InputStream,
        onProgress: (written: Long, total: Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false }
    ): IsoEntry {
        val cleanName = sanitizeFileName(fileName)
        require(cleanName.isNotEmpty()) { "Invalid file name." }
        if (expectedSize <= 0L) throw MultibootException("File is empty or size could not be determined.")

        // Remove existing file with the same name first? No — check space with delta safely.
        val existing = scanRootEntries(includeNonIso = true)
            .firstOrNull { it.fileName.equals(cleanName, ignoreCase = true) }
        val avail = freeBytes() + (existing?.sizeBytes ?: 0L)
        if (expectedSize > avail) {
            throw LowSpaceException(expectedSize, avail)
        }
        if (existing != null) {
            deleteFile(existing.fileName)
        }

        val bitmap = readBitmap()
        val clustersNeeded = ((expectedSize + clusterSizeBytes - 1L) / clusterSizeBytes).toInt()
        val (allocated, isContiguous) = allocateClusters(bitmap, clustersNeeded)
            ?: throw LowSpaceException(expectedSize, freeBytes())

        // Mark bitmap immediately in memory so rollback is simple if cancelled
        for (c in allocated) setClusterAllocated(bitmap, c, true)

        val clusterBuf = ByteArray(clusterSizeBytes)
        var writtenTotal = 0L
        var clusterIdx = 0
        try {
            while (clusterIdx < allocated.size) {
                if (isCancelled()) throw OperationCancelledException()
                if (!device.isConnected) throw UsbDisconnectedException()

                var filled = 0
                while (filled < clusterSizeBytes) {
                    val read = inputStream.read(clusterBuf, filled, clusterSizeBytes - filled)
                    if (read <= 0) break
                    filled += read
                }
                if (filled == 0) break
                if (filled < clusterSizeBytes) {
                    java.util.Arrays.fill(clusterBuf, filled, clusterSizeBytes, 0.toByte())
                }
                writeCluster(allocated[clusterIdx], clusterBuf)
                writtenTotal += filled
                clusterIdx++
                onProgress(writtenTotal, expectedSize)
            }

            if (writtenTotal <= 0L) {
                throw MultibootException("No bytes were read from the selected file.")
            }

            val usedCount = ((writtenTotal + clusterSizeBytes - 1L) / clusterSizeBytes).toInt().coerceAtMost(allocated.size)
            // Release any unused tail clusters if actual bytes < expectedSize
            for (k in usedCount until allocated.size) {
                setClusterAllocated(bitmap, allocated[k], false)
            }
            val usedClusters = allocated.subList(0, usedCount)
            if (!isContiguous) {
                for (i in 0 until usedClusters.size) {
                    val next = if (i + 1 < usedClusters.size) usedClusters[i + 1] else FAT_EOF
                    writeFatEntry(usedClusters[i], next)
                }
            }
            writeBitmap(bitmap)

            val entrySet = buildFileEntrySet(
                fileName = cleanName,
                fileSize = writtenTotal,
                firstCluster = usedClusters.first(),
                noFatChain = isContiguous
            )
            insertRootEntrySet(entrySet, bitmap)
            device.flush()
            return IsoEntry(
                fileName = cleanName,
                displayTitle = friendlyIsoTitle(cleanName),
                sizeBytes = writtenTotal,
                firstCluster = usedClusters.first(),
                isContiguous = isContiguous
            )
        } catch (t: Throwable) {
            // Do not leave dirty directory entry pointing to partial data
            runCatching {
                for (c in allocated) setClusterAllocated(bitmap, c, false)
                writeBitmap(bitmap)
                device.flush()
            }
            throw t
        }
    }

    fun deleteFile(fileName: String): Boolean {
        val target = scanRootEntries(includeNonIso = true)
            .firstOrNull { it.fileName.equals(fileName, ignoreCase = true) }
            ?: return false

        // 1. Collect clusters before clearing entry
        val clustersToFree = mutableListOf<Long>()
        val count = ((target.sizeBytes + clusterSizeBytes - 1L) / clusterSizeBytes).toInt()
        if (target.firstCluster >= 2L && count > 0) {
            if (target.noFatChain) {
                for (i in 0 until count) {
                    clustersToFree += target.firstCluster + i
                }
            } else {
                var c = target.firstCluster
                val guard = mutableSetOf<Long>()
                while (c in 2L until (clusterCount + 2L) && guard.add(c)) {
                    clustersToFree += c
                    val next = readFatEntry(c)
                    writeFatEntry(c, 0L)
                    if (next >= FAT_EOF_MIN || next < 2L) break
                    c = next
                }
            }
        }

        // 2. Mark directory entries deleted (clear bit 7: in-use flag)
        val rootClusters = rootDirectoryClusters()
        val entriesPerCluster = clusterSizeBytes / 32
        var curClusterPos = rootClusters.indexOf(target.startCluster)
        var curEntryIdx = target.startEntryIndex
        var remaining = target.totalEntries
        while (remaining > 0 && curClusterPos in rootClusters.indices) {
            val c = rootClusters[curClusterPos]
            val cData = readCluster(c)
            while (remaining > 0 && curEntryIdx < entriesPerCluster) {
                val off = curEntryIdx * 32
                cData[off] = (cData[off].toInt() and 0x7F).toByte()
                curEntryIdx++
                remaining--
            }
            writeCluster(c, cData)
            curClusterPos++
            curEntryIdx = 0
        }

        // 3. Free clusters in allocation bitmap
        val bitmap = readBitmap()
        for (c in clustersToFree) setClusterAllocated(bitmap, c, false)
        writeBitmap(bitmap)
        device.flush()
        return true
    }

    private fun allocateClusters(bitmap: ByteArray, needed: Int): Pair<List<Long>, Boolean>? {
        if (needed <= 0) return emptyList<Long>() to true
        // First pass: contiguous run (for NoFatChain, ideal for Ventoy & >4 GB ISOs)
        var runStart = -1L
        var runLen = 0
        for (c in 2L until (clusterCount + 2L)) {
            if (!isClusterAllocated(bitmap, c)) {
                if (runStart < 0L) runStart = c
                runLen++
                if (runLen == needed) {
                    val run = LongArray(needed) { (runStart + it) }.toList()
                    return run to true
                }
            } else {
                runStart = -1L
                runLen = 0
            }
        }
        // Fallback: fragmented FAT chain
        val list = ArrayList<Long>(needed)
        for (c in 2L until (clusterCount + 2L)) {
            if (!isClusterAllocated(bitmap, c)) {
                list += c
                if (list.size == needed) return list to false
            }
        }
        return null
    }

    private fun insertRootEntrySet(entrySet: ByteArray, bitmap: ByteArray) {
        val neededSlots = entrySet.size / 32
        val entriesPerCluster = clusterSizeBytes / 32
        val rootClusters = rootDirectoryClusters().toMutableList()

        // Find contiguous unused slots across root directory clusters
        var runStartPos = -1
        var runCount = 0
        val totalSlots = rootClusters.size * entriesPerCluster
        val clusterCache = rootClusters.associateWith { readCluster(it) }.toMutableMap()

        for (globalIdx in 0 until totalSlots) {
            val c = rootClusters[globalIdx / entriesPerCluster]
            val localIdx = globalIdx % entriesPerCluster
            val type = clusterCache.getValue(c)[localIdx * 32].toInt() and 0xFF
            val isFree = type == 0x00 || (type and 0x80) == 0
            if (isFree) {
                if (runStartPos < 0) runStartPos = globalIdx
                runCount++
                if (runCount == neededSlots) break
            } else {
                runStartPos = -1
                runCount = 0
            }
        }

        if (runCount < neededSlots) {
            // Extend root directory by one cluster
            val alloc = allocateClusters(bitmap, 1) ?: throw LowSpaceException(clusterSizeBytes.toLong(), 0L)
            val newCluster = alloc.first.first()
            setClusterAllocated(bitmap, newCluster, true)
            writeBitmap(bitmap)
            writeFatEntry(rootClusters.last(), newCluster)
            writeFatEntry(newCluster, FAT_EOF)
            val emptyCluster = ByteArray(clusterSizeBytes)
            clusterCache[newCluster] = emptyCluster
            rootClusters += newCluster
            runStartPos = (rootClusters.size - 1) * entriesPerCluster
        }

        val modified = mutableSetOf<Long>()
        for (i in 0 until neededSlots) {
            val gIdx = runStartPos + i
            val c = rootClusters[gIdx / entriesPerCluster]
            val localIdx = gIdx % entriesPerCluster
            val cData = clusterCache.getValue(c)
            System.arraycopy(entrySet, i * 32, cData, localIdx * 32, 32)
            modified += c
        }
        for (c in modified) {
            writeCluster(c, clusterCache.getValue(c))
        }
    }

    private fun buildFileEntrySet(
        fileName: String,
        fileSize: Long,
        firstCluster: Long,
        noFatChain: Boolean
    ): ByteArray {
        val nameChunks = (fileName.length + 14) / 15
        val secondaryCount = 1 + nameChunks
        val totalEntries = 1 + secondaryCount
        val bytes = ByteArray(totalEntries * 32)

        val nowDos = currentDosTimestamp()
        // Entry 0: File Directory Entry (0x85)
        bytes[0] = 0x85.toByte()
        bytes[1] = secondaryCount.toByte()
        // bytes[2..3] = SetChecksum (filled after)
        putLeShort(bytes, 4, 0x0020) // Archive attribute
        putLeInt(bytes, 8, nowDos)   // Create timestamp
        putLeInt(bytes, 12, nowDos)  // Last modified timestamp
        putLeInt(bytes, 16, nowDos)  // Last accessed timestamp

        // Entry 1: Stream Extension (0xC0)
        val sOff = 32
        bytes[sOff] = 0xC0.toByte()
        bytes[sOff + 1] = if (noFatChain) 0x03 else 0x01 // AllocationPossible | NoFatChain
        bytes[sOff + 3] = fileName.length.toByte()
        putLeShort(bytes, sOff + 4, nameHash(fileName))
        putLeLong(bytes, sOff + 8, fileSize)  // ValidDataLength (64-bit!)
        putLeInt(bytes, sOff + 20, firstCluster.toInt())
        putLeLong(bytes, sOff + 24, fileSize) // DataLength (64-bit!)

        // Entries 2..N: File Name (0xC1)
        for (chunk in 0 until nameChunks) {
            val nOff = (2 + chunk) * 32
            bytes[nOff] = 0xC1.toByte()
            bytes[nOff + 1] = 0x00
            for (k in 0 until 15) {
                val charIdx = chunk * 15 + k
                if (charIdx < fileName.length) {
                    putLeShort(bytes, nOff + 2 + k * 2, fileName[charIdx].code)
                }
            }
        }

        val checksum = entrySetChecksum(bytes)
        putLeShort(bytes, 2, checksum)
        return bytes
    }

    companion object {
        private const val FAT_EOF: Long = 0xFFFF_FFFFL
        private const val FAT_EOF_MIN: Long = 0xFFFF_FFF8L
        private const val BOOT_REGION_SECTORS = 12

        fun isSupportedBootExtension(name: String): Boolean {
            val lower = name.lowercase(Locale.US)
            return lower.endsWith(".iso") ||
                lower.endsWith(".img") ||
                lower.endsWith(".wim") ||
                lower.endsWith(".efi") ||
                lower.endsWith(".vhd") ||
                lower.endsWith(".vhdx")
        }

        fun sanitizeFileName(raw: String): String {
            val stripped = raw.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1F]"), "_")
                .trim()
                .trimEnd('.', ' ')
            return stripped.take(200)
        }

        /**
         * Microsoft exFAT Specification §3.1.24 boot region 32-bit rotating checksum.
         * Skips bytes 106, 107 (VolumeFlags) and 112 (PercentInUse).
         */
        internal fun computeBootChecksum(bootRegion11Sectors: ByteArray): Int {
            var sum = 0
            for (i in 0 until (11 * SECTOR_SIZE)) {
                if (i == 106 || i == 107 || i == 112) continue
                sum = ((sum and 1) shl 31) or (sum ushr 1)
                sum += bootRegion11Sectors[i].toInt() and 0xFF
            }
            return sum
        }

        /**
         * Microsoft exFAT Specification §6.3.3 File Directory Entry Set 16-bit checksum.
         */
        internal fun entrySetChecksum(entries: ByteArray): Int {
            var sum = 0
            for (i in entries.indices) {
                if (i == 2 || i == 3) continue
                sum = ((sum and 1) shl 15) or (sum ushr 1)
                sum = (sum + (entries[i].toInt() and 0xFF)) and 0xFFFF
            }
            return sum
        }

        /**
         * Microsoft exFAT Specification §7.6.3 NameHash calculation over UTF-16LE up-cased characters.
         */
        internal fun nameHash(name: String): Int {
            var hash = 0
            for (ch in name.uppercase(Locale.US)) {
                val lo = ch.code and 0xFF
                val hi = (ch.code ushr 8) and 0xFF
                hash = ((hash and 1) shl 15) or (hash ushr 1)
                hash = (hash + lo) and 0xFFFF
                hash = ((hash and 1) shl 15) or (hash ushr 1)
                hash = (hash + hi) and 0xFFFF
            }
            return hash
        }

        /**
         * Standard exFAT compressed Up-Case Table for ASCII + Latin-1 range with checksum.
         * Covers full ASCII lowercase->uppercase mapping (`a-z` -> `A-Z`) and spec compression markers.
         */
        internal fun buildUpCaseTable(): Pair<ByteArray, Int> {
            val out = java.io.ByteArrayOutputStream()
            fun putU16(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
            }
            // 0x0000..0x0060 unchanged
            for (c in 0x0000..0x0060) putU16(c)
            // 0x0061..0x007A ('a'..'z') -> 'A'..'Z'
            for (c in 0x0061..0x007A) putU16(c - 0x20)
            // 0x007B..0x00DF unchanged
            for (c in 0x007B..0x00DF) putU16(c)
            // 0x00E0..0x00F6 -> uppercase
            for (c in 0x00E0..0x00F6) putU16(c - 0x20)
            putU16(0x00F7)
            // 0x00F8..0x00FE -> uppercase
            for (c in 0x00F8..0x00FE) putU16(c - 0x20)
            putU16(0x00FF)
            // Compress remaining BMP range using exFAT 0xFFFF run marker (identity mapping)
            putU16(0xFFFF)
            putU16(0xFF00)
            val bytes = out.toByteArray()
            var checksum = 0
            for (b in bytes) {
                checksum = ((checksum and 1) shl 31) or (checksum ushr 1)
                checksum += b.toInt() and 0xFF
            }
            return bytes to checksum
        }

        private fun chooseSectorsPerClusterShift(totalBytes: Long): Int = when {
            totalBytes >= 32L * 1024 * 1024 * 1024 -> 8  // 128 KiB clusters (256 sectors)
            totalBytes >= 256L * 1024 * 1024 -> 6        // 32 KiB clusters (64 sectors)
            else -> 3                                    // 4 KiB clusters (8 sectors)
        }

        fun isExFatPartition(device: BlockDevice, startLba: Long): Boolean {
            if (startLba < 0L || startLba >= device.sectorCount) return false
            val sec = ByteArray(SECTOR_SIZE)
            device.readSectors(startLba, 1, sec, 0)
            return String(sec, 3, 8, Charsets.US_ASCII) == "EXFAT   " &&
                sec[510] == 0x55.toByte() && sec[511] == 0xAA.toByte()
        }

        fun mount(device: BlockDevice, startLba: Long, fallbackSectorCount: Long = 0L): ExFatVolume? {
            if (startLba < 0L || startLba >= device.sectorCount) return null
            val boot = ByteArray(SECTOR_SIZE)
            device.readSectors(startLba, 1, boot, 0)
            if (String(boot, 3, 8, Charsets.US_ASCII) != "EXFAT   ") return null
            if (boot[510] != 0x55.toByte() || boot[511] != 0xAA.toByte()) return null

            val volLen = getLeLong(boot, 72).takeIf { it > 0L } ?: fallbackSectorCount
            val fatOffset = getLeUInt(boot, 80)
            val fatLen = getLeUInt(boot, 84)
            val heapOffset = getLeUInt(boot, 88)
            val clusterCount = getLeUInt(boot, 92)
            val rootCluster = getLeUInt(boot, 96)
            val spcShift = boot[109].toInt() and 0xFF
            val spc = 1 shl spcShift
            if (clusterCount <= 0L || spc <= 0 || rootCluster < 2L) return null

            val bitmapLen = (clusterCount + 7L) / 8L
            return ExFatVolume(
                device = device,
                startLba = startLba,
                totalSectors = volLen,
                fatOffsetSectors = fatOffset,
                fatLengthSectors = fatLen,
                clusterHeapOffsetSectors = heapOffset,
                clusterCount = clusterCount,
                rootDirCluster = rootCluster,
                sectorsPerCluster = spc,
                bitmapStartCluster = 2L,
                bitmapDataLength = bitmapLen
            )
        }

        fun format(
            device: BlockDevice,
            startLba: Long,
            sectorCount: Long,
            volumeLabel: String = "VENTOY",
            volumeSerial: Int = SecureRandom().nextInt()
        ): ExFatVolume {
            require(sectorCount >= 4096L) { "Partition too small for exFAT." }
            val totalBytes = sectorCount * SECTOR_SIZE
            val spcShift = chooseSectorsPerClusterShift(totalBytes)
            val spc = 1 shl spcShift
            val clusterBytes = spc * SECTOR_SIZE

            val fatOffset = 24L
            val approxClusters = (sectorCount - 24L) / spc
            val fatLength = (((approxClusters + 2L) * 4L + SECTOR_SIZE - 1L) / SECTOR_SIZE).coerceAtLeast(8L)
            // Align cluster heap to 2048 sectors (1 MiB) when large enough, otherwise FAT end
            val rawHeapOffset = fatOffset + fatLength
            val heapOffset = if (sectorCount > 65_536L) {
                ((rawHeapOffset + 2047L) / 2048L) * 2048L
            } else {
                rawHeapOffset
            }
            val clusterCount = (sectorCount - heapOffset) / spc
            require(clusterCount >= 16L) { "Not enough space for exFAT cluster heap." }

            val bitmapBytes = ((clusterCount + 7L) / 8L).toInt()
            val bitmapClusters = ((bitmapBytes + clusterBytes - 1) / clusterBytes).coerceAtLeast(1)
            val upCasePair = buildUpCaseTable()
            val upCaseBytes = upCasePair.first
            val upCaseChecksum = upCasePair.second
            val upCaseStartCluster = 2L + bitmapClusters
            val upCaseClusters = ((upCaseBytes.size + clusterBytes - 1) / clusterBytes).coerceAtLeast(1)
            val rootCluster = upCaseStartCluster + upCaseClusters

            // 1. Build 11-sector boot region + sector 12 checksum
            val region = ByteArray(11 * SECTOR_SIZE)
            region[0] = 0xEB.toByte()
            region[1] = 0x76
            region[2] = 0x90.toByte()
            "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(region, 3)
            putLeLong(region, 64, startLba)
            putLeLong(region, 72, sectorCount)
            putLeInt(region, 80, fatOffset.toInt())
            putLeInt(region, 84, fatLength.toInt())
            putLeInt(region, 88, heapOffset.toInt())
            putLeInt(region, 92, clusterCount.toInt())
            putLeInt(region, 96, rootCluster.toInt())
            putLeInt(region, 100, volumeSerial)
            putLeShort(region, 104, 0x0100) // FS revision 1.00
            putLeShort(region, 106, 0x0000) // VolumeFlags
            region[108] = 9                 // BytesPerSectorShift = 512
            region[109] = spcShift.toByte() // SectorsPerClusterShift
            region[110] = 1                 // NumberOfFats = 1
            region[111] = 0x80.toByte()     // DriveSelect
            region[112] = 0                 // PercentInUse
            region[510] = 0x55
            region[511] = 0xAA.toByte()

            // Extended boot sectors 1..8 end with 0x000055AA
            for (s in 1..8) {
                val base = s * SECTOR_SIZE
                region[base + 510] = 0x55
                region[base + 511] = 0xAA.toByte()
            }
            val checksum = computeBootChecksum(region)
            val checksumSector = ByteArray(SECTOR_SIZE)
            for (off in 0 until SECTOR_SIZE step 4) {
                putLeInt(checksumSector, off, checksum)
            }

            // Write Main Boot Region (0..11) and Backup Boot Region (12..23)
            device.writeSectors(startLba, 11, region, 0)
            device.writeSectors(startLba + 11, 1, checksumSector, 0)
            device.writeSectors(startLba + BOOT_REGION_SECTORS, 11, region, 0)
            device.writeSectors(startLba + BOOT_REGION_SECTORS + 11, 1, checksumSector, 0)

            // 2. Zero FAT table & seed initial entries
            device.zeroSectors(startLba + fatOffset, fatLength)
            val fatHead = ByteArray(SECTOR_SIZE)
            putLeInt(fatHead, 0, 0xFFFF_FFF8.toInt())
            putLeInt(fatHead, 4, 0xFFFF_FFFF.toInt())
            for (i in 0 until bitmapClusters) {
                val c = 2L + i
                val next = if (i + 1 < bitmapClusters) c + 1L else FAT_EOF
                if (c * 4 + 3 < SECTOR_SIZE) putLeInt(fatHead, (c * 4).toInt(), next.toInt())
            }
            for (i in 0 until upCaseClusters) {
                val c = upCaseStartCluster + i
                val next = if (i + 1 < upCaseClusters) c + 1L else FAT_EOF
                if (c * 4 + 3 < SECTOR_SIZE) putLeInt(fatHead, (c * 4).toInt(), next.toInt())
            }
            if (rootCluster * 4 + 3 < SECTOR_SIZE) putLeInt(fatHead, (rootCluster * 4).toInt(), FAT_EOF.toInt())
            device.writeSectors(startLba + fatOffset, 1, fatHead, 0)

            // 3. Write Allocation Bitmap (cluster 2..)
            val bitmap = ByteArray(bitmapBytes)
            val reservedClusters = bitmapClusters + upCaseClusters + 1
            for (i in 0 until reservedClusters) {
                bitmap[i ushr 3] = (bitmap[i ushr 3].toInt() or (1 shl (i and 7))).toByte()
            }
            val volume = ExFatVolume(
                device = device,
                startLba = startLba,
                totalSectors = sectorCount,
                fatOffsetSectors = fatOffset,
                fatLengthSectors = fatLength,
                clusterHeapOffsetSectors = heapOffset,
                clusterCount = clusterCount,
                rootDirCluster = rootCluster,
                sectorsPerCluster = spc,
                bitmapStartCluster = 2L,
                bitmapDataLength = bitmapBytes.toLong()
            )
            volume.writeBitmap(bitmap)

            // 4. Write Up-Case Table
            var ucOffset = 0
            for (i in 0 until upCaseClusters) {
                val cData = ByteArray(clusterBytes)
                val copy = minOf(upCaseBytes.size - ucOffset, clusterBytes)
                if (copy > 0) System.arraycopy(upCaseBytes, ucOffset, cData, 0, copy)
                ucOffset += copy
                volume.writeCluster(upCaseStartCluster + i, cData)
            }

            // 5. Write Root Directory (Volume Label 0x83, Bitmap 0x81, Up-Case 0x82)
            val rootData = ByteArray(clusterBytes)
            val label = volumeLabel.take(11)
            rootData[0] = 0x83.toByte()
            rootData[1] = label.length.toByte()
            for (i in label.indices) {
                putLeShort(rootData, 2 + i * 2, label[i].code)
            }
            // Allocation Bitmap entry (0x81)
            rootData[32] = 0x81.toByte()
            rootData[33] = 0x00 // bitmap 1
            putLeInt(rootData, 32 + 20, 2)
            putLeLong(rootData, 32 + 24, bitmapBytes.toLong())
            // Up-Case Table entry (0x82)
            rootData[64] = 0x82.toByte()
            putLeInt(rootData, 64 + 4, upCaseChecksum)
            putLeInt(rootData, 64 + 20, upCaseStartCluster.toInt())
            putLeLong(rootData, 64 + 24, upCaseBytes.size.toLong())

            volume.writeCluster(rootCluster, rootData)
            device.flush()
            return volume
        }

        private fun currentDosTimestamp(): Int {
            val cal = Calendar.getInstance()
            val year = (cal.get(Calendar.YEAR) - 1980).coerceIn(0, 127)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DAY_OF_MONTH)
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val minute = cal.get(Calendar.MINUTE)
            val second = cal.get(Calendar.SECOND) / 2
            return (year shl 25) or (month shl 21) or (day shl 16) or (hour shl 11) or (minute shl 5) or second
        }
    }
}
