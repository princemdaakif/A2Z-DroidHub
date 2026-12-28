package com.example.feature.tools.partition

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Wraps any [BlockDevice] in a strict read-only guard so write operations are impossible.
 */
class ReadOnlyBlockDevice(private val delegate: BlockDevice) : BlockDevice by delegate {
    override fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int) {
        throw IllegalStateException("Partition Viewer is strictly read-only.")
    }

    override fun flush() {
        // No-op in strictly read-only mode
    }
}

object PartitionTableInspector {

    private const val GPT_SIGNATURE = 0x5452415020494645L // "EFI PART" LE
    private const val GUID_EFI_SYSTEM = "c12a7328-f81f-11d2-ba4b-00a0c93ec93b"
    private const val GUID_MS_BASIC_DATA = "ebd0a0a2-b9e5-4433-87c0-68b6b72699c7"
    private const val GUID_LINUX_FS = "0fc63daf-8483-4772-8e79-3d69d8477de4"
    private const val GUID_LINUX_SWAP = "0657fd6d-a4ab-43c4-84e5-0933c84b4f4f"

    fun inspect(
        rawDevice: BlockDevice,
        bypassDevicePathGuard: Boolean = false
    ): PartitionInspectionResult {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(rawDevice.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        val device = ReadOnlyBlockDevice(rawDevice)
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val totalSectors = device.sectorCount
        val totalBytes = totalSectors * sectorSize.toLong()

        val lba0 = ByteArray(sectorSize)
        device.readSectors(0L, 1, lba0, 0)

        // Check GPT header at LBA 1
        if (totalSectors >= 4L) {
            val lba1 = ByteArray(sectorSize)
            device.readSectors(1L, 1, lba1, 0)
            val sig = ByteBuffer.wrap(lba1, 0, 8).order(ByteOrder.LITTLE_ENDIAN).long
            if (sig == GPT_SIGNATURE) {
                return parseGpt(device, lba1, sectorSize, totalSectors, totalBytes)
            }
        }

        // Check MBR at LBA 0
        val hasMbrSig = (lba0[510].toInt() and 0xFF) == 0x55 && (lba0[511].toInt() and 0xFF) == 0xAA
        if (hasMbrSig) {
            val mbrEntries = parseMbrEntries(lba0)
            if (mbrEntries.isNotEmpty()) {
                return buildMbrResult(device, lba0, mbrEntries, sectorSize, totalSectors, totalBytes)
            }
        }

        // Check partitionless superfloppy filesystem at LBA 0
        val superFs = detectFileSystemAndLabel(device, 0L, totalSectors, sectorSize, mbrType = 0)
        return if (superFs.first != "Unformatted" && superFs.first != "Unknown") {
            PartitionInspectionResult(
                driveName = device.displayName,
                devicePath = device.devicePath,
                sectorSize = sectorSize,
                totalSectors = totalSectors,
                totalBytes = totalBytes,
                scheme = PartitionScheme.SUPERFLOPPY,
                partitions = listOf(
                    PartitionEntryInfo(
                        index = 1,
                        label = superFs.second.ifBlank { "Data" },
                        fileSystem = superFs.first,
                        startLba = 0L,
                        sectorCount = totalSectors,
                        sizeBytes = totalBytes,
                        typeSummary = "Superfloppy"
                    )
                ),
                unallocatedBytes = 0L
            )
        } else {
            PartitionInspectionResult(
                driveName = device.displayName,
                devicePath = device.devicePath,
                sectorSize = sectorSize,
                totalSectors = totalSectors,
                totalBytes = totalBytes,
                scheme = PartitionScheme.NONE,
                partitions = emptyList(),
                unallocatedBytes = totalBytes
            )
        }
    }

    private fun parseGpt(
        device: BlockDevice,
        lba1: ByteArray,
        sectorSize: Int,
        totalSectors: Long,
        totalBytes: Long
    ): PartitionInspectionResult {
        val hdr = ByteBuffer.wrap(lba1).order(ByteOrder.LITTLE_ENDIAN)
        val entryStartLba = hdr.getLong(72).coerceAtLeast(2L)
        val numEntries = hdr.getInt(80).coerceIn(0, 512)
        val entrySize = hdr.getInt(84).coerceIn(128, 512)

        val rawBytesNeeded = numEntries * entrySize
        val sectorsToRead = ((rawBytesNeeded + sectorSize - 1) / sectorSize)
            .coerceAtMost((totalSectors - entryStartLba).coerceAtLeast(0L).toInt())
        val tableBuf = ByteArray(sectorsToRead * sectorSize)
        if (sectorsToRead > 0) {
            device.readSectors(entryStartLba, sectorsToRead, tableBuf, 0)
        }

        val partitions = mutableListOf<PartitionEntryInfo>()
        var allocatedSectors = 0L
        var displayIndex = 1

        for (i in 0 until numEntries) {
            val off = i * entrySize
            if (off + 128 > tableBuf.size) break
            val typeGuid = readMixedEndianGuid(tableBuf, off)
            if (typeGuid == "00000000-0000-0000-0000-000000000000") continue

            val entryBuf = ByteBuffer.wrap(tableBuf).order(ByteOrder.LITTLE_ENDIAN)
            val firstLba = entryBuf.getLong(off + 32)
            val lastLba = entryBuf.getLong(off + 40)
            if (firstLba <= 0L || lastLba < firstLba || lastLba >= totalSectors) continue

            val partSectors = lastLba - firstLba + 1L
            val partBytes = partSectors * sectorSize.toLong()
            allocatedSectors += partSectors

            val gptName = readUtf16LeString(tableBuf, off + 56, 72)
            val (fs, fsVolLabel) = detectFileSystemAndLabel(device, firstLba, partSectors, sectorSize, mbrType = 0)
            val isEfi = typeGuid.equals(GUID_EFI_SYSTEM, ignoreCase = true)

            val label = when {
                isEfi -> gptName.ifBlank { "EFI" }
                fsVolLabel.isNotBlank() -> fsVolLabel
                gptName.isNotBlank() -> gptName
                else -> "Partition $displayIndex"
            }

            val typeSummary = when {
                typeGuid.equals(GUID_EFI_SYSTEM, true) -> "EFI System"
                typeGuid.equals(GUID_MS_BASIC_DATA, true) -> "Basic Data"
                typeGuid.equals(GUID_LINUX_FS, true) -> "Linux Data"
                typeGuid.equals(GUID_LINUX_SWAP, true) -> "Linux Swap"
                else -> "GPT"
            }

            partitions += PartitionEntryInfo(
                index = displayIndex++,
                label = label,
                fileSystem = fs,
                startLba = firstLba,
                sectorCount = partSectors,
                sizeBytes = partBytes,
                typeSummary = typeSummary,
                isBootOrEfi = isEfi
            )
        }

        val unallocated = ((totalSectors - allocatedSectors).coerceAtLeast(0L)) * sectorSize.toLong()
        return PartitionInspectionResult(
            driveName = device.displayName,
            devicePath = device.devicePath,
            sectorSize = sectorSize,
            totalSectors = totalSectors,
            totalBytes = totalBytes,
            scheme = PartitionScheme.GPT,
            partitions = partitions,
            unallocatedBytes = unallocated
        )
    }

    private data class RawMbrSlot(
        val type: Int,
        val startLba: Long,
        val sectorCount: Long
    )

    private fun parseMbrEntries(sector: ByteArray): List<RawMbrSlot> {
        val list = mutableListOf<RawMbrSlot>()
        for (i in 0 until 4) {
            val off = 446 + i * 16
            val type = sector[off + 4].toInt() and 0xFF
            val start = ByteBuffer.wrap(sector, off + 8, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            val count = ByteBuffer.wrap(sector, off + 12, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFF_FFFFL
            if (type != 0 && count > 0L) {
                list += RawMbrSlot(type, start, count)
            }
        }
        return list
    }

    private fun buildMbrResult(
        device: BlockDevice,
        lba0: ByteArray,
        topSlots: List<RawMbrSlot>,
        sectorSize: Int,
        totalSectors: Long,
        totalBytes: Long
    ): PartitionInspectionResult {
        val resolvedSlots = mutableListOf<RawMbrSlot>()
        for (slot in topSlots) {
            if (slot.type == 0x05 || slot.type == 0x0F || slot.type == 0x85) {
                // Walk EBR chain for logical partitions inside extended container
                val extBase = slot.startLba
                var curEbr = extBase
                var guard = 0
                val ebrBuf = ByteArray(sectorSize)
                while (curEbr > 0L && curEbr < totalSectors && guard < 32) {
                    guard++
                    device.readSectors(curEbr, 1, ebrBuf, 0)
                    if ((ebrBuf[510].toInt() and 0xFF) != 0x55 || (ebrBuf[511].toInt() and 0xFF) != 0xAA) break
                    val ebrEntries = parseMbrEntries(ebrBuf)
                    val dataEntry = ebrEntries.firstOrNull { it.type != 0x05 && it.type != 0x0F && it.type != 0x85 }
                    if (dataEntry != null) {
                        resolvedSlots += RawMbrSlot(
                            type = dataEntry.type,
                            startLba = curEbr + dataEntry.startLba,
                            sectorCount = dataEntry.sectorCount
                        )
                    }
                    val nextLink = ebrEntries.firstOrNull { it.type == 0x05 || it.type == 0x0F || it.type == 0x85 }
                    curEbr = if (nextLink != null) extBase + nextLink.startLba else 0L
                }
            } else {
                resolvedSlots += slot
            }
        }

        val partitions = mutableListOf<PartitionEntryInfo>()
        var allocatedSectors = 0L
        var idx = 1
        for (slot in resolvedSlots) {
            if (slot.startLba < 0L || slot.startLba >= totalSectors) continue
            val clampedCount = minOf(slot.sectorCount, totalSectors - slot.startLba)
            allocatedSectors += clampedCount
            val (fs, volLabel) = detectFileSystemAndLabel(device, slot.startLba, clampedCount, sectorSize, slot.type)
            val isEfi = slot.type == 0xEF
            val label = when {
                isEfi -> "EFI"
                volLabel.isNotBlank() -> volLabel
                else -> defaultLabelForMbrType(slot.type, idx)
            }
            partitions += PartitionEntryInfo(
                index = idx++,
                label = label,
                fileSystem = fs,
                startLba = slot.startLba,
                sectorCount = clampedCount,
                sizeBytes = clampedCount * sectorSize.toLong(),
                typeSummary = "MBR 0x${slot.type.toString(16).uppercase().padStart(2, '0')}",
                isBootOrEfi = isEfi
            )
        }

        val unallocated = ((totalSectors - allocatedSectors).coerceAtLeast(0L)) * sectorSize.toLong()
        return PartitionInspectionResult(
            driveName = device.displayName,
            devicePath = device.devicePath,
            sectorSize = sectorSize,
            totalSectors = totalSectors,
            totalBytes = totalBytes,
            scheme = PartitionScheme.MBR,
            partitions = partitions,
            unallocatedBytes = unallocated
        )
    }

    /**
     * Inspects partition boot sector / superblock strictly read-only to determine actual filesystem & label.
     * Returns `(fileSystemName, volumeLabel)`.
     */
    private fun detectFileSystemAndLabel(
        device: BlockDevice,
        startLba: Long,
        partSectors: Long,
        sectorSize: Int,
        mbrType: Int
    ): Pair<String, String> {
        if (partSectors <= 0L) return "Unknown" to ""
        val headBytes = minOf(partSectors * sectorSize, 4096L).toInt()
        val headSectors = (headBytes + sectorSize - 1) / sectorSize
        val head = ByteArray(headSectors * sectorSize)
        runCatching { device.readSectors(startLba, headSectors, head, 0) }.getOrElse { return "Unknown" to "" }

        if (head.size >= 512) {
            val oem = String(head, 3, 8, Charsets.US_ASCII)
            if (oem == "EXFAT   ") {
                return "exFAT" to readExfatVolumeLabel(device, head, startLba, partSectors, sectorSize)
            }
            if (oem == "NTFS    ") {
                return "NTFS" to ""
            }
            val fat32Tag = String(head, 82, 8, Charsets.US_ASCII)
            if (fat32Tag == "FAT32   ") {
                val lbl = cleanFatLabel(String(head, 71, 11, Charsets.US_ASCII))
                return "FAT32" to lbl
            }
            val fat16Tag = String(head, 54, 8, Charsets.US_ASCII)
            if (fat16Tag.startsWith("FAT16") || fat16Tag.startsWith("FAT12") || fat16Tag.startsWith("FAT ")) {
                val fsName = when {
                    mbrType == 0xEF -> "FAT"
                    fat16Tag.startsWith("FAT16") -> "FAT16"
                    fat16Tag.startsWith("FAT12") -> "FAT12"
                    else -> "FAT"
                }
                val lbl = cleanFatLabel(String(head, 43, 11, Charsets.US_ASCII))
                return fsName to lbl
            }
        }

        // Check ext2 / ext3 / ext4 superblock at byte offset 1024 (magic 0xEF53 at +0x38 = 1080)
        if (head.size >= 1200) {
            val magic = ByteBuffer.wrap(head, 1080, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
            if (magic == 0xEF53) {
                val compat = ByteBuffer.wrap(head, 1024 + 0x5C, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val incompat = ByteBuffer.wrap(head, 1024 + 0x60, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val hasJournal = (compat and 0x0004) != 0
                val hasExtents = (incompat and 0x0040) != 0
                val has64Bit = (incompat and 0x0080) != 0
                val extName = when {
                    hasExtents || has64Bit -> "ext4"
                    hasJournal -> "ext3"
                    else -> "ext2"
                }
                val rawLbl = head.copyOfRange(1024 + 0x78, 1024 + 0x88)
                val zeroIdx = rawLbl.indexOf(0.toByte()).let { if (it < 0) rawLbl.size else it }
                val volLabel = String(rawLbl, 0, zeroIdx, Charsets.UTF_8).trim()
                return extName to volLabel
            }
        }

        // Check ISO 9660 primary volume descriptor ("CD001" at byte 32769)
        if (partSectors * sectorSize >= 32776L) {
            val isoLbaOffset = 32768L / sectorSize
            val isoSec = ByteArray(sectorSize)
            runCatching {
                device.readSectors(startLba + isoLbaOffset, 1, isoSec, 0)
                val inSecOff = (32768L % sectorSize).toInt()
                if (inSecOff + 6 <= isoSec.size && String(isoSec, inSecOff + 1, 5, Charsets.US_ASCII) == "CD001") {
                    val vol = String(isoSec, inSecOff + 40, minOf(32, isoSec.size - (inSecOff + 40)), Charsets.US_ASCII).trim()
                    return "ISO 9660" to vol
                }
            }
        }

        return when (mbrType) {
            0x82 -> "Linux swap" to "Swap"
            0xEF -> "FAT" to "EFI"
            0x07 -> "NTFS / exFAT" to ""
            0x0B, 0x0C -> "FAT32" to ""
            else -> "Unformatted" to ""
        }
    }

    private fun readExfatVolumeLabel(
        device: BlockDevice,
        bootSector: ByteArray,
        partStartLba: Long,
        partSectors: Long,
        sectorSize: Int
    ): String {
        return runCatching {
            val b = ByteBuffer.wrap(bootSector).order(ByteOrder.LITTLE_ENDIAN)
            val clusterHeapOffset = b.getInt(88).toLong() and 0xFFFF_FFFFL
            val rootCluster = b.getInt(96).toLong() and 0xFFFF_FFFFL
            val bytesPerSectorShift = bootSector[108].toInt() and 0xFF
            val sectorsPerClusterShift = bootSector[109].toInt() and 0xFF
            if (rootCluster < 2L || bytesPerSectorShift !in 9..12 || sectorsPerClusterShift > 16) return ""
            val bytesPerSector = 1 shl bytesPerSectorShift
            val sectorsPerCluster = 1 shl sectorsPerClusterShift
            val rootSectorInPart = (clusterHeapOffset + (rootCluster - 2L) * sectorsPerCluster) * (bytesPerSector / sectorSize)
            if (rootSectorInPart <= 0L || rootSectorInPart >= partSectors) return ""

            val rootBuf = ByteArray(sectorSize)
            device.readSectors(partStartLba + rootSectorInPart, 1, rootBuf, 0)
            var off = 0
            while (off + 32 <= rootBuf.size) {
                val entryType = rootBuf[off].toInt() and 0xFF
                if (entryType == 0x00) break
                if (entryType == 0x83) {
                    val charCount = (rootBuf[off + 1].toInt() and 0xFF).coerceIn(0, 11)
                    if (charCount > 0) {
                        return readUtf16LeString(rootBuf, off + 2, charCount * 2)
                    }
                }
                off += 32
            }
            ""
        }.getOrDefault("")
    }

    private fun cleanFatLabel(raw: String): String {
        val cleaned = raw.trim().trimEnd('\u0000')
        return if (cleaned.equals("NO NAME", ignoreCase = true)) "" else cleaned
    }

    private fun defaultLabelForMbrType(type: Int, idx: Int): String = when (type) {
        0xEF -> "EFI"
        0x82 -> "Swap"
        else -> "Partition $idx"
    }

    private fun readMixedEndianGuid(buf: ByteArray, offset: Int): String {
        val bb = ByteBuffer.wrap(buf, offset, 16).order(ByteOrder.LITTLE_ENDIAN)
        val p1 = bb.int.toLong() and 0xFFFF_FFFFL
        val p2 = bb.short.toInt() and 0xFFFF
        val p3 = bb.short.toInt() and 0xFFFF
        val b8 = buf[offset + 8].toInt() and 0xFF
        val b9 = buf[offset + 9].toInt() and 0xFF
        val tail = (10 until 16).joinToString("") { "%02x".format(buf[offset + it].toInt() and 0xFF) }
        return String.format("%08x-%04x-%04x-%02x%02x-%s", p1, p2, p3, b8, b9, tail)
    }

    private fun readUtf16LeString(buf: ByteArray, offset: Int, maxBytes: Int): String {
        val end = minOf(buf.size, offset + maxBytes)
        val sb = StringBuilder()
        var i = offset
        while (i + 1 < end) {
            val ch = ((buf[i + 1].toInt() and 0xFF) shl 8) or (buf[i].toInt() and 0xFF)
            if (ch == 0) break
            sb.append(ch.toChar())
            i += 2
        }
        return sb.toString().trim()
    }
}
