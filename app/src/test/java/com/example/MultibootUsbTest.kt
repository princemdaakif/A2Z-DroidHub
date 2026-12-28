package com.example.feature.tools.multiboot

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.UUID

class MultibootUsbTest {

    /**
     * Sparse in-memory 512-byte sector BlockDevice for deterministic testing of raw USB writing,
     * MBR/GPT layouts, Ventoy installation, exFAT, and FAT32 without physical USB hardware.
     */
    private class SparseMemoryBlockDevice(
        override val sectorCount: Long,
        override val sectorSize: Int = 512,
        override val devicePath: String = "memory://usb-test",
        override val displayName: String = "Test USB"
    ) : BlockDevice {
        private val sectors = HashMap<Long, ByteArray>()
        override var isConnected: Boolean = true
        var flushCount = 0
        var ejected = false

        override fun readSectors(lba: Long, count: Int, dest: ByteArray, destOffset: Int) {
            if (!isConnected) throw UsbDisconnectedException()
            require(lba >= 0L && lba + count <= sectorCount) { "read out of bounds" }
            for (i in 0 until count) {
                val sec = sectors[lba + i]
                if (sec != null) {
                    System.arraycopy(sec, 0, dest, destOffset + i * sectorSize, sectorSize)
                } else {
                    java.util.Arrays.fill(dest, destOffset + i * sectorSize, destOffset + (i + 1) * sectorSize, 0.toByte())
                }
            }
        }

        override fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int) {
            if (!isConnected) throw UsbDisconnectedException()
            require(lba >= 0L && lba + count <= sectorCount) { "write out of bounds" }
            for (i in 0 until count) {
                val copy = src.copyOfRange(srcOffset + i * sectorSize, srcOffset + (i + 1) * sectorSize)
                if (copy.any { it != 0.toByte() }) {
                    sectors[lba + i] = copy
                } else {
                    sectors.remove(lba + i)
                }
            }
        }

        override fun flush() {
            flushCount++
        }

        override fun eject() {
            flush()
            ejected = true
            isConnected = false
        }

        override fun close() {}
    }

    private fun createMockVentoyBundle(): VentoyBootBundle {
        val bootImg = ByteArray(512) { idx -> (idx and 0xFF).toByte() }
        val coreImg = ByteArray(32 * 512) { idx -> ((idx * 7) and 0xFF).toByte() }
        val tmpDisk = File.createTempFile("vtoyefi_test", ".img")
        tmpDisk.deleteOnExit()
        val efiSize = (PartitionTableBuilder.VENTOY_EFI_SECTORS * 512L).toInt()
        val efiBytes = ByteArray(efiSize)
        "FAT16   ".toByteArray(Charsets.US_ASCII).copyInto(efiBytes, 54)
        efiBytes[510] = 0x55
        efiBytes[511] = 0xAA.toByte()
        tmpDisk.writeBytes(efiBytes)
        return VentoyBootBundle("1.0.99", bootImg, coreImg, tmpDisk)
    }

    @Test
    fun externalUsbSafetyGuardBlocksPhoneStorage() {
        assertTrue(UsbMassStorageDetector.isExternalUsbPath("/dev/bus/usb/001/002"))
        assertFalse(UsbMassStorageDetector.isExternalUsbPath("/dev/block/mmcblk0"))
        assertFalse(UsbMassStorageDetector.isExternalUsbPath("/storage/emulated/0"))
        assertFalse(UsbMassStorageDetector.isExternalUsbPath("/dev/bus/usb/../../block/sda"))
        assertFalse(UsbMassStorageDetector.isExternalUsbPath("/data/user/0/com.deviceinfo.yfrxwb"))
    }

    @Test
    fun scsiBotCodecRoundTrip() {
        val cbw = ScsiBotCodec.buildCbw(
            tag = 42,
            dataTransferLength = 4096,
            direction = ScsiBotCodec.DIR_IN,
            lun = 0,
            cdb = ScsiBotCodec.cdbRead10(lba = 2048L, blocks = 8)
        )
        assertEquals(31, cbw.size)
        val bb = ByteBuffer.wrap(cbw).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(ScsiBotCodec.CBW_SIGNATURE, bb.int)
        assertEquals(42, bb.int)
        assertEquals(4096, bb.int)
        assertEquals(0x80.toByte(), bb.get())
        assertEquals(0.toByte(), bb.get())
        assertEquals(10.toByte(), bb.get())

        val cswRaw = ByteBuffer.allocate(13).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(ScsiBotCodec.CSW_SIGNATURE)
            .putInt(42)
            .putInt(0)
            .put(0)
            .array()
        val csw = ScsiBotCodec.parseCsw(cswRaw)
        assertEquals(ScsiBotCodec.CSW_SIGNATURE, csw.signature)
        assertEquals(42, csw.tag)
        assertEquals(0L, csw.dataResidue)
        assertEquals(ScsiBotCodec.CSW_STATUS_PASSED, csw.status)

        val cap10 = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(62_499_999).putInt(512).array()
        assertEquals(Pair(62_500_000L, 512), ScsiBotCodec.parseCapacity10(cap10))

        val cap10Large = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putInt(-1).putInt(512).array()
        assertEquals(Pair(-1L, 512), ScsiBotCodec.parseCapacity10(cap10Large))

        val cap16 = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN).putLong(5_000_000_000L).putInt(512).array()
        assertEquals(Pair(5_000_000_001L, 512), ScsiBotCodec.parseCapacity16(cap16))
    }

    @Test
    fun ventoyInstallMbrAndSplitModeVerifyAndDetect() {
        // 32 GB virtual drive (62,500,000 sectors)
        val dev = SparseMemoryBlockDevice(sectorCount = 62_500_000L)
        val bundle = createMockVentoyBundle()
        try {
            val options = MultibootOptions(
                partitionStyle = PartitionStyle.MBR,
                fileSystem = IsoFileSystem.EXFAT,
                layoutMode = StorageLayoutMode.SPLIT,
                isoPartitionGb = 20,
                verifyAfterWrite = true
            )
            val result = VentoyInstaller.install(dev, bundle, options)
            assertTrue(result.verifiedOk)
            assertTrue(result.layout.hasMyFilesPartition)
            assertEquals(PartitionTableBuilder.PART1_START_LBA, result.layout.part1StartLba)
            assertEquals(PartitionTableBuilder.VENTOY_EFI_SECTORS, result.layout.part2SectorCount)
            assertEquals(result.layout.part1EndLba + 1L, result.layout.part2StartLba)
            assertEquals(result.layout.part2EndLba + 1L, result.layout.part3StartLba)

            // Verify MBR offsets: disk_signature(440), boot signature(510..511)
            val mbr = dev.readBytesAt(0L, 512)
            assertEquals(0x55.toByte(), mbr[510])
            assertEquals(0xAA.toByte(), mbr[511])
            assertEquals(0x07.toByte(), mbr[446 + 4]) // Part 1 exFAT
            assertEquals(0xEF.toByte(), mbr[446 + 16 + 4]) // Part 2 VTOYEFI
            assertEquals(0x07.toByte(), mbr[446 + 32 + 4]) // Part 3 MyFiles

            // Round-trip detect existing Ventoy installation
            val detected = VentoyInstaller.detectExistingVentoy(dev)
            assertNotNull(detected)
            assertEquals(PartitionStyle.MBR, detected!!.partitionStyle)
            assertEquals(IsoFileSystem.EXFAT, detected.isoFileSystem)
            assertEquals(result.layout.part1StartLba, detected.isoPartStartLba)
            assertTrue(detected.myFilesPartSectorCount > 0L)
        } finally {
            bundle.cleanupTempFiles()
        }
    }

    @Test
    fun ventoyInstallGptPatchesOffsetsAndWritesValidCrc32() {
        val dev = SparseMemoryBlockDevice(sectorCount = 62_500_000L)
        val bundle = createMockVentoyBundle()
        try {
            val options = MultibootOptions(
                partitionStyle = PartitionStyle.GPT,
                fileSystem = IsoFileSystem.EXFAT,
                layoutMode = StorageLayoutMode.ISO_ONLY,
                verifyAfterWrite = true
            )
            val result = VentoyInstaller.install(dev, bundle, options)
            assertTrue(result.verifiedOk)
            assertFalse(result.layout.hasMyFilesPartition)

            // Protective MBR byte 92 must point to LBA 34 (GPT core.img start)
            val mbr = dev.readBytesAt(0L, 512)
            assertEquals(34L, PartitionTableBuilder.getLeLong(mbr, 92))
            assertEquals(PartitionTableBuilder.MBR_TYPE_GPT_PROTECTIVE, mbr[446 + 4])

            // core.img sector 34 byte 500 must point to LBA 35
            val coreHead = dev.readBytesAt(34L * 512L, 512)
            assertEquals(35L, PartitionTableBuilder.getLeLong(coreHead, 500))

            // Primary GPT Header CRC32 verification
            val gptHeader = dev.readBytesAt(512L, 512)
            assertEquals("EFI PART", String(gptHeader, 0, 8, Charsets.US_ASCII))
            val storedCrc = PartitionTableBuilder.getLeInt(gptHeader, 16)
            val zeroed = gptHeader.copyOf()
            PartitionTableBuilder.putLeInt(zeroed, 16, 0)
            assertEquals(storedCrc, PartitionTableBuilder.crc32(zeroed, 0, 92))

            // Detect GPT Ventoy round-trip
            val detected = VentoyInstaller.detectExistingVentoy(dev)
            assertNotNull(detected)
            assertEquals(PartitionStyle.GPT, detected!!.partitionStyle)
            assertEquals(IsoFileSystem.EXFAT, detected.isoFileSystem)
        } finally {
            bundle.cleanupTempFiles()
        }
    }

    @Test
    fun exFatFormatWriteListDeleteAndLowSpaceGuard() {
        // 512 MB virtual volume
        val dev = SparseMemoryBlockDevice(sectorCount = 1_048_576L)
        val formatted = ExFatVolume.format(dev, startLba = 2048L, sectorCount = 1_000_000L, volumeLabel = "VENTOY")
        val initialFree = formatted.freeBytes()
        assertTrue(initialFree > 490_000_000L)

        // Verify exFAT boot checksum matches backup boot region
        val main11 = dev.readBytesAt(2048L * 512L, 11 * 512)
        val mainChecksumSector = dev.readBytesAt((2048L + 11L) * 512L, 512)
        val expectedChecksum = ExFatVolume.computeBootChecksum(main11)
        assertEquals(expectedChecksum, PartitionTableBuilder.getLeInt(mainChecksumSector, 0))
        val backup11 = dev.readBytesAt((2048L + 12L) * 512L, 11 * 512)
        assertArrayEquals(main11, backup11)

        // Write a test ISO file, list it, verify free space drops, then delete and verify space reclaimed
        val payload = ByteArray(100_000) { (it % 251).toByte() }
        val mounted = ExFatVolume.mount(dev, startLba = 2048L, fallbackSectorCount = 1_000_000L)!!
        val entry = mounted.writeFile("ubuntu-24.04-desktop-amd64.iso", payload.size.toLong(), ByteArrayInputStream(payload))
        assertEquals("ubuntu-24.04-desktop-amd64.iso", entry.fileName)
        assertTrue(entry.isContiguous)

        val list = mounted.listIsoFiles()
        assertEquals(1, list.size)
        assertEquals(payload.size.toLong(), list[0].sizeBytes)
        assertTrue(mounted.freeBytes() < initialFree)

        // Low space guard must reject files larger than free space
        var caughtLowSpace = false
        try {
            mounted.writeFile("too-big.iso", 6L * 1024 * 1024 * 1024L, ByteArrayInputStream(ByteArray(1)))
        } catch (_: LowSpaceException) {
            caughtLowSpace = true
        }
        assertTrue(caughtLowSpace)

        assertTrue(mounted.deleteFile("ubuntu-24.04-desktop-amd64.iso"))
        assertTrue(mounted.listIsoFiles().isEmpty())
        assertEquals(initialFree, mounted.freeBytes())
    }

    @Test
    fun fat32EnforcesFourGigabyteLimit() {
        val dev = SparseMemoryBlockDevice(sectorCount = 600_000L)
        val fat = Fat32Volume.format(dev, startLba = 2048L, sectorCount = 560_000L, volumeLabel = "VENTOY")
        val small = ByteArray(4096) { 0x5A }
        val added = fat.writeFile("rescue-tools.iso", small.size.toLong(), ByteArrayInputStream(small))
        assertEquals("rescue-tools.iso", added.fileName)
        assertEquals(1, fat.listIsoFiles().size)

        var rejectedOver4Gb = false
        try {
            fat.writeFile("win11.iso", FAT32_MAX_FILE_BYTES + 1L, ByteArrayInputStream(ByteArray(1)))
        } catch (_: FileTooLargeForFileSystemException) {
            rejectedOver4Gb = true
        }
        assertTrue(rejectedOver4Gb)
        assertTrue(fat.deleteFile("rescue-tools.iso"))
        assertTrue(fat.listIsoFiles().isEmpty())
    }

    @Test
    fun ventoyReleaseParsingAndTarGzXzExtraction() {
        val json = """
            {
              "tag_name": "v1.1.05",
              "assets": [
                {"name": "ventoy-1.1.05-linux.tar.gz", "browser_download_url": "https://github.com/ventoy/Ventoy/releases/download/v1.1.05/ventoy-1.1.05-linux.tar.gz"},
                {"name": "sha256.txt", "browser_download_url": "https://github.com/ventoy/Ventoy/releases/download/v1.1.05/sha256.txt"}
              ]
            }
        """.trimIndent()
        val info = VentoyReleaseClient.parseGitHubReleaseJson(json)
        assertNotNull(info)
        assertEquals("1.1.05", info!!.version)
        assertEquals("ventoy-1.1.05-linux.tar.gz", info.archiveFileName)

        val shaText = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa  ventoy-1.1.05-windows.zip\n" +
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb *ventoy-1.1.05-linux.tar.gz\n"
        assertEquals(
            "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
            VentoyReleaseClient.parseSha256ForAsset(shaText, "ventoy-1.1.05-linux.tar.gz")
        )

        // Build minimal real tar.gz containing boot.img, core.img.xz, and ventoy.disk.img.xz
        val tarGzBytes = ByteArrayOutputStream().also { baos ->
            GzipCompressorOutputStream(baos).use { gz ->
                TarArchiveOutputStream(gz).use { tar ->
                    fun addBytes(name: String, data: ByteArray) {
                        val e = TarArchiveEntry(name)
                        e.size = data.size.toLong()
                        tar.putArchiveEntry(e)
                        tar.write(data)
                        tar.closeArchiveEntry()
                    }
                    fun xzCompress(raw: ByteArray): ByteArray {
                        val out = ByteArrayOutputStream()
                        XZOutputStream(out, LZMA2Options(1)).use { it.write(raw) }
                        return out.toByteArray()
                    }
                    addBytes("ventoy-1.1.05/boot/boot.img", ByteArray(512) { 1 })
                    addBytes("ventoy-1.1.05/boot/core.img.xz", xzCompress(ByteArray(1024) { 2 }))
                    val diskSize = (PartitionTableBuilder.VENTOY_EFI_SECTORS * 512L).toInt()
                    addBytes("ventoy-1.1.05/ventoy/ventoy.disk.img.xz", xzCompress(ByteArray(diskSize)))
                }
            }
        }.toByteArray()

        val outImg = File.createTempFile("extracted_vtoy", ".img")
        outImg.deleteOnExit()
        try {
            val extracted = VentoyReleaseClient.extractVentoyTarGz(ByteArrayInputStream(tarGzBytes), outImg)
            assertEquals(512, extracted.bootImg.size)
            assertEquals(1024, extracted.coreImg.size)
            assertEquals(PartitionTableBuilder.VENTOY_EFI_SECTORS * 512L, extracted.diskImgSize)
        } finally {
            outImg.delete()
        }
    }

    @Test
    fun officialIsoParsersHandleLiveFormats() {
        val html = """
            <a href="22.04.5/">22.04.5/</a>
            <a href="24.04.2/">24.04.2/</a>
            <a href="24.10/">24.10/</a>
        """.trimIndent()
        val sorted = OfficialIsoCatalog.parseVersionDirs(html).sortedWith(OfficialIsoCatalog::compareVersionsDesc)
        assertEquals(listOf("24.10", "24.04.2", "22.04.5"), sorted)

        val ubuntuSums = """
            0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef *ubuntu-24.04.2-desktop-amd64.iso
            fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210 *ubuntu-24.04.2-live-server-amd64.iso
        """.trimIndent()
        val ubuntu = OfficialIsoCatalog.parseSha256File(ubuntuSums) { it.endsWith("-desktop-amd64.iso") }
        assertNotNull(ubuntu)
        assertEquals("ubuntu-24.04.2-desktop-amd64.iso", ubuntu!!.fileName)

        val fedoraChecksum = """
            SHA256 (Fedora-Workstation-Live-42-1.1.x86_64.iso) = 1111111111111111111111111111111111111111111111111111111111111111
        """.trimIndent()
        val fedora = OfficialIsoCatalog.parseFedoraChecksum(fedoraChecksum)
        assertNotNull(fedora)
        assertEquals("Fedora-Workstation-Live-42-1.1.x86_64.iso", fedora!!.fileName)

        val fedoraHtml = """<a href="Fedora-Workstation-42-1.1-x86_64-CHECKSUM">CHECKSUM</a>"""
        assertEquals("Fedora-Workstation-42-1.1-x86_64-CHECKSUM", OfficialIsoCatalog.parseFedoraChecksumFileName(fedoraHtml))

        assertEquals(4200000000L, IsoDownloadManager.parseTotalFromContentRange("bytes 100-999/4200000000"))
        assertNull(IsoDownloadManager.parseTotalFromContentRange("bytes 0-10/*"))
        assertEquals(20, clampIsoSplitGb(20, 32))
        assertEquals(4, clampIsoSplitGb(1, 32))
        assertEquals(31, clampIsoSplitGb(40, 32))
    }

    @Test
    fun guidMixedEndianRoundTrip() {
        val sample = UUID.fromString("EBD0A0A2-B9E5-4433-87C0-68B6B72699C7")
        val buf = ByteArray(16)
        PartitionTableBuilder.writeMixedEndianGuid(buf, 0, sample)
        assertEquals(sample, PartitionTableBuilder.readMixedEndianGuid(buf, 0))
        // Ensure first 4 bytes are little-endian A2 A0 D0 EB
        assertEquals(0xA2.toByte(), buf[0])
        assertEquals(0xA0.toByte(), buf[1])
        assertEquals(0xD0.toByte(), buf[2])
        assertEquals(0xEB.toByte(), buf[3])
    }
}
