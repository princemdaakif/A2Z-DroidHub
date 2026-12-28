package com.example

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.partition.PartitionScheme
import com.example.feature.tools.partition.PartitionTableInspector
import com.example.feature.tools.partition.ReadOnlyBlockDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class PartitionViewerTest {

    private class ReadCountingBlockDevice(
        sectorCount: Long,
        override val sectorSize: Int = 512,
        override val devicePath: String = "/dev/bus/usb/001/002",
        override val displayName: String = "USB drive 32 GB"
    ) : BlockDevice {
        val data = ByteArray((sectorCount * sectorSize).toInt())
        override val sectorCount: Long = sectorCount
        override val isConnected: Boolean = true
        var writeCalls = 0
            private set

        override fun readSectors(lba: Long, count: Int, dest: ByteArray, destOffset: Int) {
            val byteStart = (lba * sectorSize).toInt()
            val len = count * sectorSize
            System.arraycopy(data, byteStart, dest, destOffset, len)
        }

        override fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int) {
            writeCalls++
            val byteStart = (lba * sectorSize).toInt()
            val len = count * sectorSize
            System.arraycopy(src, srcOffset, data, byteStart, len)
        }

        override fun flush() {}
        override fun eject() {}
        override fun close() {}
    }

    private fun writeUtf16Le(dest: ByteArray, offset: Int, text: String) {
        text.forEachIndexed { idx, ch ->
            val pos = offset + idx * 2
            dest[pos] = (ch.code and 0xFF).toByte()
            dest[pos + 1] = ((ch.code ushr 8) and 0xFF).toByte()
        }
    }

    private fun writeMixedEndianGuid(dest: ByteArray, offset: Int, guidStr: String) {
        val uuid = UUID.fromString(guidStr)
        val msb = uuid.mostSignificantBits
        val lsb = uuid.leastSignificantBits
        val bb = ByteBuffer.wrap(dest, offset, 16).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt((msb ushr 32).toInt())
        bb.putShort(((msb ushr 16) and 0xFFFF).toShort())
        bb.putShort((msb and 0xFFFF).toShort())
        // Last 8 bytes big-endian
        for (i in 0 until 8) {
            dest[offset + 8 + i] = ((lsb ushr (56 - i * 8)) and 0xFF).toByte()
        }
    }

    private fun writeMbrEntry(
        sector: ByteArray,
        slotIndex: Int,
        type: Int,
        startLba: Long,
        sectorCount: Long,
        baseOffset: Int = 0
    ) {
        val off = baseOffset + 446 + slotIndex * 16
        sector[off + 4] = type.toByte()
        val bb = ByteBuffer.wrap(sector, off + 8, 8).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(startLba.toInt())
        bb.putInt(sectorCount.toInt())
    }

    @Test
    fun readOnlyWrapper_blocksWritesAndPhoneStorageGuardEnforced() {
        val raw = ReadCountingBlockDevice(sectorCount = 64)
        val readOnly = ReadOnlyBlockDevice(raw)

        var writeBlocked = false
        try {
            readOnly.writeSectors(0L, 1, ByteArray(512), 0)
        } catch (_: IllegalStateException) {
            writeBlocked = true
        }
        assertTrue(writeBlocked)
        assertEquals(0, raw.writeCalls)

        val phoneStorage = ReadCountingBlockDevice(
            sectorCount = 64,
            devicePath = "/dev/block/mmcblk0"
        )
        var phoneBlocked = false
        try {
            PartitionTableInspector.inspect(phoneStorage)
        } catch (_: PhoneStorageBlockedException) {
            phoneBlocked = true
        }
        assertTrue(phoneBlocked)
    }

    @Test
    fun gptDrive_parsesExfatFat32AndEfiStrictlyReadOnly() {
        val dev = ReadCountingBlockDevice(sectorCount = 512)
        val d = dev.data

        // LBA 1: GPT header ("EFI PART" LE, entryStartLba = 2, numEntries = 4, entrySize = 128)
        val hdr = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        hdr.putLong(512 + 0, 0x5452415020494645L)
        hdr.putLong(512 + 72, 2L)
        hdr.putInt(512 + 80, 4)
        hdr.putInt(512 + 84, 128)

        // Entry 0 (LBA 2, offset 1024): Basic Data (exFAT, LBA 40..199 = 160 sectors)
        val e0 = 1024
        writeMixedEndianGuid(d, e0, "ebd0a0a2-b9e5-4433-87c0-68b6b72699c7")
        ByteBuffer.wrap(d, e0 + 32, 16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putLong(40L)
            putLong(199L)
        }
        writeUtf16Le(d, e0 + 56, "Data")

        // Boot sector for exFAT at LBA 40
        val exfatOff = 40 * 512
        "EXFAT   ".toByteArray(Charsets.US_ASCII).copyInto(d, exfatOff + 3)
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(exfatOff + 88, 16) // clusterHeapOffset
            putInt(exfatOff + 96, 2)  // rootCluster
        }
        d[exfatOff + 108] = 9 // 512 B/sector
        d[exfatOff + 109] = 0 // 1 sector/cluster
        // Root dir at sector (40 + 16) = 56, entry type 0x83 volume label "Data"
        val rootOff = 56 * 512
        d[rootOff] = 0x83.toByte()
        d[rootOff + 1] = 4.toByte()
        writeUtf16Le(d, rootOff + 2, "Data")

        // Entry 1: Basic Data (FAT32, LBA 200..399 = 200 sectors)
        val e1 = 1024 + 128
        writeMixedEndianGuid(d, e1, "ebd0a0a2-b9e5-4433-87c0-68b6b72699c7")
        ByteBuffer.wrap(d, e1 + 32, 16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putLong(200L)
            putLong(399L)
        }
        val fat32Off = 200 * 512
        "Files      ".toByteArray(Charsets.US_ASCII).copyInto(d, fat32Off + 71)
        "FAT32   ".toByteArray(Charsets.US_ASCII).copyInto(d, fat32Off + 82)

        // Entry 2: EFI System (FAT, LBA 400..431 = 32 sectors)
        val e2 = 1024 + 256
        writeMixedEndianGuid(d, e2, "c12a7328-f81f-11d2-ba4b-00a0c93ec93b")
        ByteBuffer.wrap(d, e2 + 32, 16).order(ByteOrder.LITTLE_ENDIAN).apply {
            putLong(400L)
            putLong(431L)
        }
        writeUtf16Le(d, e2 + 56, "EFI")
        val efiOff = 400 * 512
        "FAT16   ".toByteArray(Charsets.US_ASCII).copyInto(d, efiOff + 54)

        val result = PartitionTableInspector.inspect(dev)

        assertEquals(PartitionScheme.GPT, result.scheme)
        assertEquals(3, result.partitions.size)
        assertEquals("Data", result.partitions[0].label)
        assertEquals("exFAT", result.partitions[0].fileSystem)
        assertEquals(160L, result.partitions[0].sectorCount)

        assertEquals("Files", result.partitions[1].label)
        assertEquals("FAT32", result.partitions[1].fileSystem)

        assertEquals("EFI", result.partitions[2].label)
        assertTrue(result.partitions[2].fileSystem.startsWith("FAT"))
        assertTrue(result.partitions[2].isBootOrEfi)
        assertEquals(0, dev.writeCalls)

        val report = result.toShareReport()
        assertTrue(report.contains("Scheme: GPT"))
        assertTrue(report.contains("Access: Read-only"))
        assertTrue(report.contains("Data, exFAT"))
    }

    @Test
    fun mbrWithEbrAndExt4_parsesLogicalPartitionAndFilesystem() {
        val dev = ReadCountingBlockDevice(sectorCount = 400)
        val d = dev.data

        // LBA 0: MBR signature + Slot 0 NTFS primary + Slot 1 Extended (0x05 at LBA 100)
        d[510] = 0x55
        d[511] = 0xAA.toByte()
        writeMbrEntry(d, 0, type = 0x07, startLba = 10L, sectorCount = 80L)
        writeMbrEntry(d, 1, type = 0x05, startLba = 100L, sectorCount = 200L)

        // Primary partition boot sector -> NTFS
        "NTFS    ".toByteArray(Charsets.US_ASCII).copyInto(d, 10 * 512 + 3)

        // EBR at LBA 100: logical partition starts at relative LBA 4 -> absolute LBA 104
        val ebrOff = 100 * 512
        d[ebrOff + 510] = 0x55
        d[ebrOff + 511] = 0xAA.toByte()
        writeMbrEntry(d, 0, type = 0x83, startLba = 4L, sectorCount = 150L, baseOffset = ebrOff)

        // ext4 superblock at partition byte offset 1024 (LBA 104 + 2 sectors = LBA 106)
        val sbOff = 104 * 512 + 1024
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(sbOff + 0x38, 0xEF53.toShort())
            putInt(sbOff + 0x60, 0x0040) // EXTENTS -> ext4
        }
        "LinuxRoot\u0000".toByteArray(Charsets.UTF_8).copyInto(d, sbOff + 0x78)

        val result = PartitionTableInspector.inspect(dev)

        assertEquals(PartitionScheme.MBR, result.scheme)
        assertEquals(2, result.partitions.size)
        assertEquals("NTFS", result.partitions[0].fileSystem)
        assertEquals("LinuxRoot", result.partitions[1].label)
        assertEquals("ext4", result.partitions[1].fileSystem)
        assertEquals(104L, result.partitions[1].startLba)
        assertEquals(0, dev.writeCalls)
    }

    @Test
    fun unpartitionedEmptyDrive_reportsNoneAndNeverFakesPartitions() {
        val dev = ReadCountingBlockDevice(sectorCount = 128)
        val result = PartitionTableInspector.inspect(dev)
        assertEquals(PartitionScheme.NONE, result.scheme)
        assertTrue(result.partitions.isEmpty())
        assertEquals(0, dev.writeCalls)
    }
}
