package com.example.feature.tools.multiboot

import com.example.feature.tools.multiboot.PartitionTableBuilder.SECTOR_SIZE
import java.io.FileInputStream
import java.security.SecureRandom
import java.util.UUID

data class ExistingVentoyState(
    val partitionStyle: PartitionStyle,
    val isoFileSystem: IsoFileSystem,
    val isoPartStartLba: Long,
    val isoPartSectorCount: Long,
    val myFilesPartStartLba: Long,
    val myFilesPartSectorCount: Long
)

data class VentoyInstallResult(
    val layout: PartitionTableBuilder.DiskLayout,
    val verifiedOk: Boolean,
    val secureBootNote: String
)

/**
 * Installs official Ventoy boot structures onto a raw USB [BlockDevice] without root:
 * 1. Computes MBR or GPT layout (ISO-only or Split mode with optional My files partition)
 * 2. Writes Ventoy `core.img` into the 1 MiB boot gap (MBR LBA 1..2047 / GPT LBA 34..2047)
 * 3. Writes `boot.img` + `disk_uuid` (0x180) + `disk_signature` (0x1B8) + partition table
 * 4. Writes official 32 MiB `ventoy.disk.img` (`VTOYEFI`) to Partition 2
 * 5. Formats Partition 1 (`VENTOY`) and optional Partition 3 (`MYFILES`) as exFAT or FAT32
 * 6. Optionally reads back critical sectors to verify the write before flushing
 */
object VentoyInstaller {

    fun detectExistingVentoy(device: BlockDevice): ExistingVentoyState? {
        val detected = PartitionTableBuilder.parsePartitionTable(device) ?: return null
        if (detected.partitions.size < 2) return null
        val p1 = detected.partitions[0]
        val p2 = detected.partitions[1]
        val isPart2Efi = when (detected.style) {
            PartitionStyle.MBR -> p2.typeCode == PartitionTableBuilder.MBR_TYPE_EFI_SYSTEM
            PartitionStyle.GPT -> p2.typeGuid == PartitionTableBuilder.GPT_EFI_SYSTEM_TYPE_GUID ||
                p2.name.equals("VTOYEFI", ignoreCase = true)
        }
        val sizeLooksLikeVentoyEfi = p2.sectorCount == PartitionTableBuilder.VENTOY_EFI_SECTORS
        if (!isPart2Efi || !sizeLooksLikeVentoyEfi) return null

        val fs = when {
            ExFatVolume.isExFatPartition(device, p1.startLba) -> IsoFileSystem.EXFAT
            Fat32Volume.isFat32Partition(device, p1.startLba) -> IsoFileSystem.FAT32
            else -> return null
        }
        val p3 = detected.partitions.getOrNull(2)
        return ExistingVentoyState(
            partitionStyle = detected.style,
            isoFileSystem = fs,
            isoPartStartLba = p1.startLba,
            isoPartSectorCount = p1.sectorCount,
            myFilesPartStartLba = p3?.startLba ?: 0L,
            myFilesPartSectorCount = p3?.sectorCount ?: 0L
        )
    }

    fun install(
        device: BlockDevice,
        bundle: VentoyBootBundle,
        options: MultibootOptions,
        onProgress: (stage: String, fraction: Float) -> Unit = { _, _ -> },
        onLog: (String) -> Unit = {},
        isCancelled: () -> Boolean = { false }
    ): VentoyInstallResult {
        if (!UsbMassStorageDetector.isExternalUsbPath(device.devicePath) &&
            !device.devicePath.startsWith("memory://")
        ) {
            throw PhoneStorageBlockedException()
        }
        if (!device.isConnected) throw UsbDisconnectedException()

        val layout = PartitionTableBuilder.calculateLayout(device.sectorCount, options, device.sectorSize)
        onLog("Layout: ${layout.partitionStyle.shortLabel}, ISO=${layout.fileSystem.label}, P1=${layout.part1StartLba}+${layout.part1SectorCount}, VTOYEFI=${layout.part2StartLba}+${layout.part2SectorCount}, P3=${layout.part3SectorCount}")

        val rng = SecureRandom()
        val diskUuid = ByteArray(16).also { rng.nextBytes(it) }
        val diskSignature = rng.nextInt()

        // Step 1: Clear first 1 MiB gap & end GPT area cleanly
        onProgress("Preparing USB drive…", 0.05f)
        if (isCancelled()) throw OperationCancelledException()
        device.zeroSectors(0L, 2048L)

        // Step 2: Write Ventoy core.img into gap
        onProgress("Writing Ventoy boot core…", 0.15f)
        val patchedCore = PartitionTableBuilder.patchCoreImgForStyle(bundle.coreImg, layout.partitionStyle)
        val coreStartLba = if (layout.partitionStyle == PartitionStyle.GPT) {
            PartitionTableBuilder.GPT_CORE_IMG_START_LBA
        } else {
            1L
        }
        val maxCoreBytes = ((PartitionTableBuilder.PART1_START_LBA - coreStartLba) * SECTOR_SIZE).toInt()
        require(patchedCore.size <= maxCoreBytes) { "Ventoy core.img exceeds boot gap capacity." }
        val paddedCoreSectors = (patchedCore.size + SECTOR_SIZE - 1) / SECTOR_SIZE
        val coreAligned = ByteArray(paddedCoreSectors * SECTOR_SIZE)
        System.arraycopy(patchedCore, 0, coreAligned, 0, patchedCore.size)
        device.writeSectors(coreStartLba, paddedCoreSectors, coreAligned, 0)
        onLog("Wrote core.img (${patchedCore.size} bytes) at LBA $coreStartLba.")

        // Step 3: Write official VTOYEFI 32 MiB partition image
        onProgress("Writing Ventoy EFI partition…", 0.25f)
        val expectedEfiBytes = PartitionTableBuilder.VENTOY_EFI_SECTORS * SECTOR_SIZE
        var efiBytesWritten = 0L
        val efiVerifyHead = ByteArray(SECTOR_SIZE)
        FileInputStream(bundle.ventoyDiskImgFile).use { fis ->
            val buf = ByteArray(64 * 1024)
            var currentLba = layout.part2StartLba
            while (true) {
                if (isCancelled()) throw OperationCancelledException()
                if (!device.isConnected) throw UsbDisconnectedException()
                var filled = 0
                while (filled < buf.size) {
                    val r = fis.read(buf, filled, buf.size - filled)
                    if (r <= 0) break
                    filled += r
                }
                if (filled <= 0) break
                val sectorsToWrite = (filled + SECTOR_SIZE - 1) / SECTOR_SIZE
                if (efiBytesWritten == 0L) {
                    System.arraycopy(buf, 0, efiVerifyHead, 0, SECTOR_SIZE)
                }
                device.writeSectors(currentLba, sectorsToWrite, buf, 0)
                currentLba += sectorsToWrite
                efiBytesWritten += filled
                val frac = 0.25f + (efiBytesWritten.toFloat() / expectedEfiBytes.toFloat()) * 0.40f
                onProgress("Writing Ventoy EFI partition…", frac.coerceIn(0.25f, 0.65f))
            }
        }
        onLog("Wrote VTOYEFI ($efiBytesWritten bytes) at LBA ${layout.part2StartLba}.")

        // Step 4: Format Partition 1 (VENTOY ISO storage)
        onProgress("Formatting ISO partition (${options.fileSystem.label})…", 0.70f)
        if (isCancelled()) throw OperationCancelledException()
        when (options.fileSystem) {
            IsoFileSystem.EXFAT -> ExFatVolume.format(device, layout.part1StartLba, layout.part1SectorCount, "VENTOY")
            IsoFileSystem.FAT32 -> Fat32Volume.format(device, layout.part1StartLba, layout.part1SectorCount, "VENTOY")
        }
        onLog("Formatted Partition 1 as ${options.fileSystem.label} (label VENTOY).")

        // Step 5: Format optional Split Partition 3 ("My files")
        if (layout.hasMyFilesPartition) {
            onProgress("Formatting My files partition…", 0.80f)
            if (isCancelled()) throw OperationCancelledException()
            val p3Fs = if (layout.part3SectorCount >= 131_072L) options.fileSystem else IsoFileSystem.EXFAT
            when (p3Fs) {
                IsoFileSystem.EXFAT -> ExFatVolume.format(device, layout.part3StartLba, layout.part3SectorCount, "MYFILES")
                IsoFileSystem.FAT32 -> Fat32Volume.format(device, layout.part3StartLba, layout.part3SectorCount, "MYFILES")
            }
            onLog("Formatted Partition 3 as ${p3Fs.label} (label MYFILES).")
        }

        // Step 6: Write MBR / GPT headers last so partial failures never advertise a half-built layout
        onProgress("Writing partition table…", 0.88f)
        val mbrSector = PartitionTableBuilder.buildMbrSector(layout, bundle.bootImg, diskUuid, diskSignature)
        device.writeSectors(0L, 1, mbrSector, 0)
        var gptTables: PartitionTableBuilder.GptTables? = null
        if (layout.partitionStyle == PartitionStyle.GPT) {
            val gpt = PartitionTableBuilder.buildGptTables(layout, UUID.randomUUID())
            gptTables = gpt
            device.writeSectors(PartitionTableBuilder.GPT_HEADER_LBA, 1, gpt.primaryHeader, 0)
            device.writeSectors(PartitionTableBuilder.GPT_ARRAY_START_LBA, PartitionTableBuilder.GPT_ARRAY_SECTORS, gpt.primaryArray, 0)
            val backupArrayLba = layout.totalSectors - 1L - PartitionTableBuilder.GPT_ARRAY_SECTORS
            device.writeSectors(backupArrayLba, PartitionTableBuilder.GPT_ARRAY_SECTORS, gpt.backupArray, 0)
            device.writeSectors(layout.totalSectors - 1L, 1, gpt.backupHeader, 0)
            onLog("Wrote primary and backup GPT tables with CRC32.")
        }
        device.flush()

        // Step 7: Optional read-back verification
        var verifiedOk = true
        if (options.verifyAfterWrite) {
            onProgress("Verifying boot sectors…", 0.94f)
            val readMbr = ByteArray(SECTOR_SIZE)
            device.readSectors(0L, 1, readMbr, 0)
            if (!readMbr.contentEquals(mbrSector)) {
                throw VerificationFailedException("MBR read-back mismatch after write. Try another USB cable or drive.")
            }
            val readCoreHead = ByteArray(SECTOR_SIZE)
            device.readSectors(coreStartLba, 1, readCoreHead, 0)
            if (!readCoreHead.contentEquals(coreAligned.copyOfRange(0, SECTOR_SIZE))) {
                throw VerificationFailedException("Ventoy core.img read-back mismatch.")
            }
            val readEfiHead = ByteArray(SECTOR_SIZE)
            device.readSectors(layout.part2StartLba, 1, readEfiHead, 0)
            if (!readEfiHead.contentEquals(efiVerifyHead)) {
                throw VerificationFailedException("VTOYEFI boot sector read-back mismatch.")
            }
            if (gptTables != null) {
                val readGpt = ByteArray(SECTOR_SIZE)
                device.readSectors(PartitionTableBuilder.GPT_HEADER_LBA, 1, readGpt, 0)
                if (!readGpt.contentEquals(gptTables.primaryHeader)) {
                    throw VerificationFailedException("GPT header read-back mismatch.")
                }
            }
            val p1Ok = when (options.fileSystem) {
                IsoFileSystem.EXFAT -> ExFatVolume.isExFatPartition(device, layout.part1StartLba)
                IsoFileSystem.FAT32 -> Fat32Volume.isFat32Partition(device, layout.part1StartLba)
            }
            if (!p1Ok) {
                throw VerificationFailedException("Partition 1 filesystem signature check failed.")
            }
            onLog("Read-back verification passed for MBR/GPT, core.img, VTOYEFI, and Partition 1.")
        } else {
            verifiedOk = false
            onLog("Read-back verification skipped by user.")
        }

        val secureBootNote = if (options.secureBootEnabled) {
            "Ventoy official Secure Boot shim is installed. On a PC with Secure Boot on, enroll ENROLL_THIS_KEY_IN_MOKMANAGER.cer once from the VTOYEFI partition."
        } else {
            "Ventoy official boot image was written as shipped (Secure Boot shim intact). Turn off Secure Boot in your PC BIOS/UEFI if your motherboard blocks unsigned loaders."
        }
        onLog(secureBootNote)
        onProgress("Done!", 1.0f)
        return VentoyInstallResult(layout = layout, verifiedOk = verifiedOk, secureBootNote = secureBootNote)
    }
}
