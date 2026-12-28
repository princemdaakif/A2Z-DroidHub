package com.example.feature.tools.multiboot

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.CRC32

/**
 * Real MBR and GPT partition table builder and reader for Ventoy Multiboot USB drives.
 *
 * Layout:
 * - Gap: LBA 0..2047 (1 MiB) holds MBR/GPT + Ventoy `boot.img` and `core.img`
 * - Partition 1 (ISO data): starts at LBA 2048, exFAT (default) or FAT32
 * - Partition 2 (`VTOYEFI`): exactly 65,536 sectors (32 MiB) immediately after Partition 1
 * - Partition 3 (optional Split "My files"): immediately after Partition 2 to usable end
 */
object PartitionTableBuilder {
    const val SECTOR_SIZE = 512
    const val PART1_START_LBA = 2048L
    const val VENTOY_EFI_SECTORS = 65_536L // 32 MiB
    const val GPT_HEADER_LBA = 1L
    const val GPT_ARRAY_START_LBA = 2L
    const val GPT_ENTRY_COUNT = 128
    const val GPT_ENTRY_SIZE = 128
    const val GPT_ARRAY_SECTORS = (GPT_ENTRY_COUNT * GPT_ENTRY_SIZE) / SECTOR_SIZE // 32 sectors
    const val GPT_RESERVED_TAIL_SECTORS = GPT_ARRAY_SECTORS + 1L // 33 sectors
    const val GPT_CORE_IMG_START_LBA = 34L // first usable sector after primary GPT

    const val MBR_TYPE_NTFS_EXFAT: Byte = 0x07
    const val MBR_TYPE_FAT32_LBA: Byte = 0x0C
    const val MBR_TYPE_EFI_SYSTEM: Byte = 0xEF.toByte()
    const val MBR_TYPE_GPT_PROTECTIVE: Byte = 0xEE.toByte()

    val GPT_BASIC_DATA_TYPE_GUID: UUID = UUID.fromString("EBD0A0A2-B9E5-4433-87C0-68B6B72699C7")
    val GPT_EFI_SYSTEM_TYPE_GUID: UUID = UUID.fromString("C12A7328-F81F-11D2-BA4B-00A0C93EC93B")
    const val GPT_ATTR_HIDDEN_NO_AUTO_MOUNT: Long = (1L shl 63) or (1L shl 60)

    data class DiskLayout(
        val totalSectors: Long,
        val partitionStyle: PartitionStyle,
        val fileSystem: IsoFileSystem,
        val part1StartLba: Long,
        val part1SectorCount: Long,
        val part2StartLba: Long,
        val part2SectorCount: Long,
        val part3StartLba: Long,
        val part3SectorCount: Long
    ) {
        val part1EndLba: Long get() = part1StartLba + part1SectorCount - 1L
        val part2EndLba: Long get() = part2StartLba + part2SectorCount - 1L
        val part3EndLba: Long get() = if (part3SectorCount > 0L) part3StartLba + part3SectorCount - 1L else -1L
        val hasMyFilesPartition: Boolean get() = part3SectorCount > 0L
    }

    data class ParsedPartition(
        val index: Int,
        val startLba: Long,
        val sectorCount: Long,
        val typeCode: Byte = 0,
        val typeGuid: UUID? = null,
        val name: String = ""
    )

    data class DetectedLayout(
        val style: PartitionStyle,
        val partitions: List<ParsedPartition>
    )

    fun calculateLayout(
        totalSectors: Long,
        options: MultibootOptions,
        sectorSize: Int = SECTOR_SIZE
    ): DiskLayout {
        require(sectorSize == SECTOR_SIZE) { "Only 512-byte sector layout is currently supported." }
        val minDriveSectors = PART1_START_LBA + 131_072L + VENTOY_EFI_SECTORS + 64L // ~97 MiB min
        require(totalSectors >= minDriveSectors) {
            "USB drive is too small (${formatStorageSize(totalSectors * sectorSize)}). Use at least a 256 MB drive."
        }
        if (options.partitionStyle == PartitionStyle.MBR && totalSectors > 0xFFFF_FFFFL) {
            throw IllegalArgumentException("Drives over 2 TB must use GPT instead of MBR.")
        }

        val usableEndLba = if (options.partitionStyle == PartitionStyle.GPT) {
            totalSectors - 1L - GPT_RESERVED_TAIL_SECTORS
        } else {
            totalSectors - 1L
        }
        // Align end to 2048-sector (1 MiB) boundary downward for clean flash alignment
        val alignedUsableEnd = ((usableEndLba + 1L) / 2048L) * 2048L - 1L
        val availableAfterGap = alignedUsableEnd - PART1_START_LBA + 1L

        val part1Sectors: Long
        val part2Start: Long
        val part3Start: Long
        val part3Sectors: Long

        if (options.layoutMode == StorageLayoutMode.SPLIT) {
            val totalGb = ((totalSectors * sectorSize) / 1_000_000_000L).toInt().coerceAtLeast(2)
            val clampedIsoGb = clampIsoSplitGb(options.isoPartitionGb, totalGb)
            val rawIsoSectors = (clampedIsoGb.toLong() * 1_000_000_000L) / sectorSize
            val alignedIsoSectors = (rawIsoSectors / 2048L) * 2048L
            val maxPart1 = availableAfterGap - VENTOY_EFI_SECTORS - 2048L
            if (maxPart1 < 65_536L) {
                // Drive is too small to split usefully; fall back safely to ISO-only
                part1Sectors = ((availableAfterGap - VENTOY_EFI_SECTORS) / 2048L) * 2048L
                part2Start = PART1_START_LBA + part1Sectors
                part3Start = 0L
                part3Sectors = 0L
            } else {
                part1Sectors = alignedIsoSectors.coerceIn(65_536L, maxPart1)
                part2Start = PART1_START_LBA + part1Sectors
                part3Start = part2Start + VENTOY_EFI_SECTORS
                part3Sectors = (alignedUsableEnd - part3Start + 1L).coerceAtLeast(0L)
            }
        } else {
            part1Sectors = ((availableAfterGap - VENTOY_EFI_SECTORS) / 2048L) * 2048L
            part2Start = PART1_START_LBA + part1Sectors
            part3Start = 0L
            part3Sectors = 0L
        }

        require(part1Sectors > 0L) { "Calculated ISO partition size is invalid." }
        require(part2Start + VENTOY_EFI_SECTORS - 1L <= usableEndLba) {
            "VTOYEFI partition exceeds usable disk capacity."
        }

        return DiskLayout(
            totalSectors = totalSectors,
            partitionStyle = options.partitionStyle,
            fileSystem = options.fileSystem,
            part1StartLba = PART1_START_LBA,
            part1SectorCount = part1Sectors,
            part2StartLba = part2Start,
            part2SectorCount = VENTOY_EFI_SECTORS,
            part3StartLba = part3Start,
            part3SectorCount = part3Sectors
        )
    }

    /**
     * Builds MBR sector 0 incorporating Ventoy's `boot.img` code (first 446 bytes),
     * 16-byte Ventoy `disk_uuid` at offset 384 (0x180), and 4-byte disk signature at 440 (0x1B8).
     */
    fun buildMbrSector(
        layout: DiskLayout,
        bootImg: ByteArray,
        diskUuid: ByteArray,
        diskSignature: Int
    ): ByteArray {
        val mbr = ByteArray(SECTOR_SIZE)
        val copyLen = minOf(bootImg.size, 446)
        System.arraycopy(bootImg, 0, mbr, 0, copyLen)
        // Stamp Ventoy disk UUID at 0x180 (384) and disk signature at 0x1B8 (440)
        if (diskUuid.size >= 16) {
            System.arraycopy(diskUuid, 0, mbr, 384, 16)
        }
        putLeInt(mbr, 440, diskSignature)
        mbr[444] = 0
        mbr[445] = 0

        if (layout.partitionStyle == PartitionStyle.MBR) {
            val part1Type = if (layout.fileSystem == IsoFileSystem.EXFAT) MBR_TYPE_NTFS_EXFAT else MBR_TYPE_FAT32_LBA
            writeMbrEntry(mbr, 0, bootable = true, type = part1Type, layout.part1StartLba, layout.part1SectorCount)
            writeMbrEntry(mbr, 1, bootable = false, type = MBR_TYPE_EFI_SYSTEM, layout.part2StartLba, layout.part2SectorCount)
            if (layout.hasMyFilesPartition) {
                writeMbrEntry(mbr, 2, bootable = false, type = part1Type, layout.part3StartLba, layout.part3SectorCount)
            }
        } else {
            // Patch GRUB2 boot.img blocklist pointer at offset 92 (0x5C) to GPT core.img start (LBA 34)
            putLeLong(mbr, 92, GPT_CORE_IMG_START_LBA)
            val protectiveCount = minOf(layout.totalSectors - 1L, 0xFFFF_FFFFL)
            writeMbrEntry(mbr, 0, bootable = false, type = MBR_TYPE_GPT_PROTECTIVE, startLba = 1L, sectorCount = protectiveCount)
        }

        mbr[510] = 0x55
        mbr[511] = 0xAA.toByte()
        return mbr
    }

    /**
     * Patches GRUB2 `core.img` first sector (`diskboot.img`) offset 500 (0x1F4) for GPT placement
     * at LBA 34 so it loads the second sector from LBA 35 (matches VentoyWorker.sh `seek=17908`).
     */
    fun patchCoreImgForStyle(coreImg: ByteArray, style: PartitionStyle): ByteArray {
        val patched = coreImg.copyOf()
        if (style == PartitionStyle.GPT && patched.size >= 508) {
            putLeLong(patched, 500, GPT_CORE_IMG_START_LBA + 1L) // 35
        }
        return patched
    }

    data class GptTables(
        val primaryHeader: ByteArray,
        val primaryArray: ByteArray,
        val backupArray: ByteArray,
        val backupHeader: ByteArray
    )

    fun buildGptTables(
        layout: DiskLayout,
        diskGuid: UUID = UUID.randomUUID()
    ): GptTables {
        val arrayBytes = ByteArray(GPT_ENTRY_COUNT * GPT_ENTRY_SIZE)
        writeGptEntry(
            array = arrayBytes,
            index = 0,
            typeGuid = GPT_BASIC_DATA_TYPE_GUID,
            uniqueGuid = UUID.randomUUID(),
            firstLba = layout.part1StartLba,
            lastLba = layout.part1EndLba,
            attributes = 0L,
            name = "Ventoy"
        )
        writeGptEntry(
            array = arrayBytes,
            index = 1,
            typeGuid = GPT_EFI_SYSTEM_TYPE_GUID,
            uniqueGuid = UUID.randomUUID(),
            firstLba = layout.part2StartLba,
            lastLba = layout.part2EndLba,
            attributes = GPT_ATTR_HIDDEN_NO_AUTO_MOUNT,
            name = "VTOYEFI"
        )
        if (layout.hasMyFilesPartition) {
            writeGptEntry(
                array = arrayBytes,
                index = 2,
                typeGuid = GPT_BASIC_DATA_TYPE_GUID,
                uniqueGuid = UUID.randomUUID(),
                firstLba = layout.part3StartLba,
                lastLba = layout.part3EndLba,
                attributes = 0L,
                name = "MyFiles"
            )
        }

        val entriesCrc = crc32(arrayBytes)
        val firstUsable = GPT_CORE_IMG_START_LBA
        val lastUsable = layout.totalSectors - 1L - GPT_RESERVED_TAIL_SECTORS
        val backupHeaderLba = layout.totalSectors - 1L
        val backupArrayLba = backupHeaderLba - GPT_ARRAY_SECTORS

        val primaryHeader = buildGptHeader(
            currentLba = GPT_HEADER_LBA,
            backupLba = backupHeaderLba,
            firstUsableLba = firstUsable,
            lastUsableLba = lastUsable,
            diskGuid = diskGuid,
            partitionEntryLba = GPT_ARRAY_START_LBA,
            entriesCrc32 = entriesCrc
        )
        val backupHeader = buildGptHeader(
            currentLba = backupHeaderLba,
            backupLba = GPT_HEADER_LBA,
            firstUsableLba = firstUsable,
            lastUsableLba = lastUsable,
            diskGuid = diskGuid,
            partitionEntryLba = backupArrayLba,
            entriesCrc32 = entriesCrc
        )
        return GptTables(
            primaryHeader = primaryHeader,
            primaryArray = arrayBytes,
            backupArray = arrayBytes.copyOf(),
            backupHeader = backupHeader
        )
    }

    fun parsePartitionTable(device: BlockDevice): DetectedLayout? {
        if (device.sectorCount < GPT_ARRAY_SECTORS + 4L) return null
        val mbr = ByteArray(SECTOR_SIZE)
        device.readSectors(0L, 1, mbr, 0)
        if (mbr[510] != 0x55.toByte() || mbr[511] != 0xAA.toByte()) return null

        val mbrParts = mutableListOf<ParsedPartition>()
        var hasProtective = false
        for (i in 0 until 4) {
            val off = 446 + i * 16
            val type = mbr[off + 4]
            val start = getLeUInt(mbr, off + 8)
            val count = getLeUInt(mbr, off + 12)
            if (type == 0.toByte() || count == 0L) continue
            if (type == MBR_TYPE_GPT_PROTECTIVE) hasProtective = true
            mbrParts += ParsedPartition(i, start, count, typeCode = type)
        }

        if (hasProtective) {
            val gptHeader = ByteArray(SECTOR_SIZE)
            device.readSectors(GPT_HEADER_LBA, 1, gptHeader, 0)
            val sig = String(gptHeader, 0, 8, Charsets.US_ASCII)
            if (sig == "EFI PART") {
                val entryLba = getLeLong(gptHeader, 72)
                val numEntries = getLeInt(gptHeader, 80).coerceIn(1, 256)
                val entrySize = getLeInt(gptHeader, 84).coerceIn(128, 512)
                val arraySectors = ((numEntries * entrySize) + SECTOR_SIZE - 1) / SECTOR_SIZE
                val raw = ByteArray(arraySectors * SECTOR_SIZE)
                device.readSectors(entryLba, arraySectors, raw, 0)
                val gptParts = mutableListOf<ParsedPartition>()
                for (i in 0 until numEntries) {
                    val off = i * entrySize
                    val typeGuid = readMixedEndianGuid(raw, off)
                    if (typeGuid.mostSignificantBits == 0L && typeGuid.leastSignificantBits == 0L) continue
                    val firstLba = getLeLong(raw, off + 32)
                    val lastLba = getLeLong(raw, off + 40)
                    if (lastLba < firstLba) continue
                    val nameBytes = raw.copyOfRange(off + 56, off + 128)
                    val name = String(nameBytes, Charsets.UTF_16LE).trimEnd('\u0000')
                    gptParts += ParsedPartition(
                        index = i,
                        startLba = firstLba,
                        sectorCount = lastLba - firstLba + 1L,
                        typeGuid = typeGuid,
                        name = name
                    )
                }
                return DetectedLayout(PartitionStyle.GPT, gptParts)
            }
        }
        return DetectedLayout(PartitionStyle.MBR, mbrParts)
    }

    private fun buildGptHeader(
        currentLba: Long,
        backupLba: Long,
        firstUsableLba: Long,
        lastUsableLba: Long,
        diskGuid: UUID,
        partitionEntryLba: Long,
        entriesCrc32: Int
    ): ByteArray {
        val header = ByteArray(SECTOR_SIZE)
        "EFI PART".toByteArray(Charsets.US_ASCII).copyInto(header, 0)
        putLeInt(header, 8, 0x00010000) // Revision 1.0
        putLeInt(header, 12, 92) // HeaderSize
        putLeInt(header, 16, 0) // HeaderCRC32 placeholder
        putLeInt(header, 20, 0) // Reserved
        putLeLong(header, 24, currentLba)
        putLeLong(header, 32, backupLba)
        putLeLong(header, 40, firstUsableLba)
        putLeLong(header, 48, lastUsableLba)
        writeMixedEndianGuid(header, 56, diskGuid)
        putLeLong(header, 72, partitionEntryLba)
        putLeInt(header, 80, GPT_ENTRY_COUNT)
        putLeInt(header, 84, GPT_ENTRY_SIZE)
        putLeInt(header, 88, entriesCrc32)
        val headerCrc = crc32(header, 0, 92)
        putLeInt(header, 16, headerCrc)
        return header
    }

    private fun writeMbrEntry(
        mbr: ByteArray,
        slot: Int,
        bootable: Boolean,
        type: Byte,
        startLba: Long,
        sectorCount: Long
    ) {
        val off = 446 + slot * 16
        mbr[off] = if (bootable) 0x80.toByte() else 0x00
        // Legacy CHS tuple (standard LBA-saturated 0xFE, 0xFF, 0xFF)
        mbr[off + 1] = 0xFE.toByte()
        mbr[off + 2] = 0xFF.toByte()
        mbr[off + 3] = 0xFF.toByte()
        mbr[off + 4] = type
        mbr[off + 5] = 0xFE.toByte()
        mbr[off + 6] = 0xFF.toByte()
        mbr[off + 7] = 0xFF.toByte()
        putLeInt(mbr, off + 8, (startLba and 0xFFFF_FFFFL).toInt())
        putLeInt(mbr, off + 12, (sectorCount and 0xFFFF_FFFFL).toInt())
    }

    private fun writeGptEntry(
        array: ByteArray,
        index: Int,
        typeGuid: UUID,
        uniqueGuid: UUID,
        firstLba: Long,
        lastLba: Long,
        attributes: Long,
        name: String
    ) {
        val off = index * GPT_ENTRY_SIZE
        writeMixedEndianGuid(array, off, typeGuid)
        writeMixedEndianGuid(array, off + 16, uniqueGuid)
        putLeLong(array, off + 32, firstLba)
        putLeLong(array, off + 40, lastLba)
        putLeLong(array, off + 48, attributes)
        val nameBytes = name.take(36).toByteArray(Charsets.UTF_16LE)
        System.arraycopy(nameBytes, 0, array, off + 56, minOf(nameBytes.size, 72))
    }

    internal fun writeMixedEndianGuid(dest: ByteArray, offset: Int, guid: UUID) {
        val msb = guid.mostSignificantBits
        val lsb = guid.leastSignificantBits
        val data1 = (msb ushr 32).toInt()
        val data2 = ((msb ushr 16) and 0xFFFFL).toShort()
        val data3 = (msb and 0xFFFFL).toShort()
        val buf = ByteBuffer.wrap(dest, offset, 16)
        buf.order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(data1)
        buf.putShort(data2)
        buf.putShort(data3)
        buf.order(ByteOrder.BIG_ENDIAN)
        buf.putLong(lsb)
    }

    internal fun readMixedEndianGuid(src: ByteArray, offset: Int): UUID {
        val buf = ByteBuffer.wrap(src, offset, 16)
        buf.order(ByteOrder.LITTLE_ENDIAN)
        val data1 = buf.int.toLong() and 0xFFFF_FFFFL
        val data2 = buf.short.toLong() and 0xFFFFL
        val data3 = buf.short.toLong() and 0xFFFFL
        buf.order(ByteOrder.BIG_ENDIAN)
        val lsb = buf.long
        val msb = (data1 shl 32) or (data2 shl 16) or data3
        return UUID(msb, lsb)
    }

    internal fun crc32(data: ByteArray, offset: Int = 0, len: Int = data.size): Int {
        val crc = CRC32()
        crc.update(data, offset, len)
        return crc.value.toInt()
    }

    internal fun putLeShort(dest: ByteArray, offset: Int, value: Int) {
        dest[offset] = (value and 0xFF).toByte()
        dest[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    internal fun putLeInt(dest: ByteArray, offset: Int, value: Int) {
        dest[offset] = (value and 0xFF).toByte()
        dest[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        dest[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        dest[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    internal fun putLeLong(dest: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            dest[offset + i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
    }

    internal fun getLeUShort(src: ByteArray, offset: Int): Int =
        (src[offset].toInt() and 0xFF) or ((src[offset + 1].toInt() and 0xFF) shl 8)

    internal fun getLeInt(src: ByteArray, offset: Int): Int =
        (src[offset].toInt() and 0xFF) or
            ((src[offset + 1].toInt() and 0xFF) shl 8) or
            ((src[offset + 2].toInt() and 0xFF) shl 16) or
            ((src[offset + 3].toInt() and 0xFF) shl 24)

    internal fun getLeUInt(src: ByteArray, offset: Int): Long =
        getLeInt(src, offset).toLong() and 0xFFFF_FFFFL

    internal fun getLeLong(src: ByteArray, offset: Int): Long {
        var r = 0L
        for (i in 0 until 8) {
            r = r or ((src[offset + i].toLong() and 0xFFL) shl (i * 8))
        }
        return r
    }
}
