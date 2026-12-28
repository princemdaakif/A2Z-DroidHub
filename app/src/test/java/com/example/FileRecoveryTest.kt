package com.example

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.recovery.FileRecoveryEngine
import com.example.feature.tools.recovery.RecoveredFileType
import com.example.feature.tools.recovery.RecoveryCategory
import com.example.feature.tools.recovery.RecoverySourceMethod
import com.example.feature.tools.recovery.SameDriveForbiddenException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

class FileRecoveryTest {

    private class ReadCountingBlockDevice(
        override val sectorCount: Long,
        override val sectorSize: Int = 512,
        override val devicePath: String = "/dev/bus/usb/001/002",
        override val displayName: String = "USB Drive 8 GB"
    ) : BlockDevice {
        val data = ByteArray((sectorCount * sectorSize).toInt())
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

    private fun buildSyntheticJpegWithExifThumbnail(): ByteArray {
        val out = ByteArrayOutputStream()
        // SOI
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        // APP1 segment containing an embedded EXIF thumbnail (FF D8 ... FF D9) of total payload 24 bytes
        val app1Payload = ByteArray(22) { 0x11 }.apply {
            this[4] = 0xFF.toByte(); this[5] = 0xD8.toByte()
            this[10] = 0xFF.toByte(); this[11] = 0xD9.toByte()
        }
        val app1Len = app1Payload.size + 2
        out.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (app1Len ushr 8).toByte(), app1Len.toByte()))
        out.write(app1Payload)
        // SOF0 marker + small payload
        out.write(byteArrayOf(0xFF.toByte(), 0xC0.toByte(), 0x00, 0x08, 1, 2, 3, 4, 5, 6))
        // SOS marker + entropy stream (with FF 00 byte-stuffing) -> >= 1200 bytes total -> EOI FF D9
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x06, 1, 2, 3, 4))
        val scanData = ByteArray(1400) { idx -> if (idx % 97 == 0) 0x55 else 0x2A }
        scanData[100] = 0xFF.toByte()
        scanData[101] = 0x00 // byte-stuffed FF, NOT EOI!
        out.write(scanData)
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    private fun buildSyntheticPng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        // IHDR chunk (length 13)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(13).array())
        out.write("IHDR".toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(13) { 0x33 })
        out.write(ByteArray(4) { 0xAA.toByte() }) // CRC
        // IDAT chunk (length 1100)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(1100).array())
        out.write("IDAT".toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(1100) { 0x77 })
        out.write(ByteArray(4) { 0xBB.toByte() })
        // IEND chunk (length 0)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(0).array())
        out.write("IEND".toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(4) { 0xCC.toByte() })
        return out.toByteArray()
    }

    private fun buildSyntheticMp4(): ByteArray {
        val out = ByteArrayOutputStream()
        // ftyp box (24 bytes)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(24).array())
        out.write("ftyp".toByteArray(Charsets.US_ASCII))
        out.write("isom".toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(12) { 0x01 })
        // mdat box (4200 bytes)
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(4200).array())
        out.write("mdat".toByteArray(Charsets.US_ASCII))
        out.write(ByteArray(4192) { 0x42 })
        return out.toByteArray()
    }

    @Test
    fun carverAndDeletedFat32_recoverExactBytesStrictlyReadOnly() {
        val dev = ReadCountingBlockDevice(sectorCount = 400) // 200 KiB
        val d = dev.data

        // Create MBR with single FAT32 partition from LBA 10 to LBA 389 (380 sectors)
        d[510] = 0x55
        d[511] = 0xAA.toByte()
        d[446 + 4] = 0x0C
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(446 + 8, 10)
            putInt(446 + 12, 380)
        }

        // FAT32 Boot Sector at LBA 10
        val bs = 10 * 512
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(bs + 11, 512.toShort()) // bytesPerSector
            d[bs + 13] = 4.toByte()         // 4 sectors/cluster = 2 KiB cluster
            putShort(bs + 14, 4.toShort())   // reservedSectors = 4
            d[bs + 16] = 2.toByte()          // numFats = 2
            putInt(bs + 36, 4)               // fatSizeSectors = 4 each -> data starts at partLba 12
            putInt(bs + 44, 2)               // rootCluster = 2 (partLba 12, abs LBA 22)
            putInt(bs + 67, 0x1A2B3C4D)      // Volume Serial ID 1A2B-3C4D
        }
        "FAT32   ".toByteArray(Charsets.US_ASCII).copyInto(d, bs + 82)

        // Verify volume serial ID extraction works read-only
        val volIds = FileRecoveryEngine.extractVolumeSerialIds(dev)
        assertTrue("1A2B-3C4D" in volIds)

        // Put a deleted FAT32 entry at root directory (abs LBA 22) pointing to cluster 4 (abs LBA 30)
        val rootDirOff = 22 * 512
        val docBytes = "%PDF-1.7\nHello deleted PDF recovery\n%%EOF\n".toByteArray(Charsets.US_ASCII)
        // 0xE5 + "EPORT  " + "PDF"
        d[rootDirOff] = 0xE5.toByte()
        "EPORT  PDF".toByteArray(Charsets.US_ASCII).copyInto(d, rootDirOff + 1)
        d[rootDirOff + 11] = 0x20 // archive attr
        ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(rootDirOff + 26, 4.toShort()) // cluster 4 -> partSector 12 + (4-2)*4 = 20 -> abs LBA 30
            putInt(rootDirOff + 28, docBytes.size)
        }
        docBytes.copyInto(d, 30 * 512)

        // Put carved JPEG (with EXIF thumbnail!), PNG, and MP4 on later sectors
        val jpegBytes = buildSyntheticJpegWithExifThumbnail()
        val pngBytes = buildSyntheticPng()
        val mp4Bytes = buildSyntheticMp4()

        jpegBytes.copyInto(d, 60 * 512)
        pngBytes.copyInto(d, 90 * 512)
        mp4Bytes.copyInto(d, 120 * 512)

        val cancel = AtomicBoolean(false)
        val found = FileRecoveryEngine.scanDrive(
            rawDevice = dev,
            cancelFlag = cancel
        )

        assertEquals(0, dev.writeCalls)
        assertEquals(4, found.size)

        val pdfItem = found.first { it.fileType == RecoveredFileType.PDF }
        assertEquals(RecoverySourceMethod.DELETED_FAT_ENTRY, pdfItem.method)
        assertEquals(docBytes.size.toLong(), pdfItem.sizeBytes)

        val jpgItem = found.first { it.fileType == RecoveredFileType.JPEG }
        assertEquals(jpegBytes.size.toLong(), jpgItem.sizeBytes)

        val pngItem = found.first { it.fileType == RecoveredFileType.PNG }
        assertEquals(pngBytes.size.toLong(), pngItem.sizeBytes)

        val mp4Item = found.first { it.fileType == RecoveredFileType.MP4 }
        assertEquals(mp4Bytes.size.toLong(), mp4Item.sizeBytes)

        // Recover selected files to byte outputs and confirm byte-for-byte fidelity
        val outputs = mutableMapOf<String, ByteArrayOutputStream>()
        val summary = FileRecoveryEngine.recoverSelectedFiles(
            rawDevice = dev,
            items = listOf(pdfItem, jpgItem, pngItem, mp4Item),
            availableDestBytes = 10_000_000L,
            isDestinationSameAsSource = { false },
            cancelFlag = cancel,
            outputOpener = { item ->
                ByteArrayOutputStream().also { outputs[item.id] = it }
            }
        )
        assertEquals(4, summary.savedCount)
        assertEquals(0, dev.writeCalls)
        assertArrayEquals(docBytes, outputs[pdfItem.id]!!.toByteArray())
        assertArrayEquals(jpegBytes, outputs[jpgItem.id]!!.toByteArray())
        assertArrayEquals(pngBytes, outputs[pngItem.id]!!.toByteArray())
        assertArrayEquals(mp4Bytes, outputs[mp4Item.id]!!.toByteArray())
    }

    @Test
    fun enforcesSameDriveBlockLowSpacePhoneGuardAndCancel() {
        val dev = ReadCountingBlockDevice(sectorCount = 128)
        val jpg = buildSyntheticJpegWithExifThumbnail()
        jpg.copyInto(dev.data, 10 * 512)

        val items = FileRecoveryEngine.scanDrive(
            rawDevice = dev,
            categories = setOf(RecoveryCategory.PHOTOS),
            cancelFlag = AtomicBoolean(false)
        )
        assertEquals(1, items.size)

        // 1. Same drive destination MUST be blocked
        var sameDriveBlocked = false
        try {
            FileRecoveryEngine.recoverSelectedFiles(
                rawDevice = dev,
                items = items,
                availableDestBytes = 1_000_000L,
                isDestinationSameAsSource = { true },
                cancelFlag = AtomicBoolean(false),
                outputOpener = { ByteArrayOutputStream() }
            )
        } catch (_: SameDriveForbiddenException) {
            sameDriveBlocked = true
        }
        assertTrue(sameDriveBlocked)

        // 2. Insufficient free space MUST throw LowSpaceException before opening outputs
        var lowSpaceThrown = false
        try {
            FileRecoveryEngine.recoverSelectedFiles(
                rawDevice = dev,
                items = items,
                availableDestBytes = 100L,
                isDestinationSameAsSource = { false },
                cancelFlag = AtomicBoolean(false),
                outputOpener = { ByteArrayOutputStream() }
            )
        } catch (_: LowSpaceException) {
            lowSpaceThrown = true
        }
        assertTrue(lowSpaceThrown)

        // 3. Phone internal block device path blocked
        val phoneDev = ReadCountingBlockDevice(sectorCount = 64, devicePath = "/dev/block/mmcblk0")
        var phoneBlocked = false
        try {
            FileRecoveryEngine.scanDrive(phoneDev, cancelFlag = AtomicBoolean(false))
        } catch (_: PhoneStorageBlockedException) {
            phoneBlocked = true
        }
        assertTrue(phoneBlocked)

        // 4. Cancel stops cleanly
        var cancelled = false
        try {
            FileRecoveryEngine.scanDrive(dev, cancelFlag = AtomicBoolean(true))
        } catch (_: OperationCancelledException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(0, dev.writeCalls)
    }

    @Test
    fun emptyZeroedDrive_returnsNoFakeFiles() {
        val dev = ReadCountingBlockDevice(sectorCount = 128)
        val found = FileRecoveryEngine.scanDrive(dev, cancelFlag = AtomicBoolean(false))
        assertTrue(found.isEmpty())
        assertEquals(0, dev.writeCalls)
    }
}
