package com.example

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.multiboot.VerificationFailedException
import com.example.feature.tools.usbcloner.UsbClonerEngine
import com.example.feature.tools.usbcloner.UsbClonerMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class UsbClonerTest {

    private class MemoryBlockDevice(
        override val sectorCount: Long,
        override val sectorSize: Int = 512,
        override val devicePath: String = "/dev/bus/usb/001/002",
        override val displayName: String = "Test USB",
        var corruptReadOnVerify: Boolean = false
    ) : BlockDevice {
        val data = ByteArray((sectorCount * sectorSize).toInt())
        var flushed = false
        override val isConnected: Boolean = true

        override fun readSectors(lba: Long, count: Int, dest: ByteArray, destOffset: Int) {
            val byteStart = (lba * sectorSize).toInt()
            val len = count * sectorSize
            System.arraycopy(data, byteStart, dest, destOffset, len)
            if (corruptReadOnVerify && lba == 0L && len > 0) {
                dest[destOffset] = (dest[destOffset].toInt() xor 0xFF).toByte()
            }
        }

        override fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int) {
            val byteStart = (lba * sectorSize).toInt()
            val len = count * sectorSize
            System.arraycopy(src, srcOffset, data, byteStart, len)
        }

        override fun flush() {
            flushed = true
        }

        override fun eject() {}
        override fun close() {}
    }

    @Test
    fun backupAndRestore_roundTripsAndVerifiesSha256() {
        val sourceDrive = MemoryBlockDevice(sectorCount = 300) // 150 KiB
        Random(42).nextBytes(sourceDrive.data)

        val out = ByteArrayOutputStream()
        val cancel = AtomicBoolean(false)
        val backupRes = UsbClonerEngine.backupDriveToImage(
            device = sourceDrive,
            output = out,
            availableDestBytes = 1024L * 1024L,
            verifyAfterBackup = true,
            verifyInputOpener = { ByteArrayInputStream(out.toByteArray()) },
            cancelFlag = cancel
        ) {}
        assertEquals(UsbClonerMode.BACKUP, backupRes.mode)
        assertTrue(backupRes.verified)
        val imageBytes = out.toByteArray()
        assertArrayEquals(sourceDrive.data, imageBytes)

        // Restore onto clean target USB drive and verify readback
        val targetDrive = MemoryBlockDevice(sectorCount = 320, devicePath = "/dev/bus/usb/001/003")
        val restoreRes = UsbClonerEngine.restoreImageToDrive(
            device = targetDrive,
            imageInput = ByteArrayInputStream(imageBytes),
            imageSizeBytes = imageBytes.size.toLong(),
            verifyAfterRestore = true,
            cancelFlag = cancel
        ) {}
        assertEquals(UsbClonerMode.RESTORE, restoreRes.mode)
        assertTrue(restoreRes.verified)
        assertTrue(targetDrive.flushed)
        assertEquals(backupRes.sha256Hex, restoreRes.sha256Hex)
        assertArrayEquals(sourceDrive.data, targetDrive.data.copyOfRange(0, sourceDrive.data.size))
    }

    @Test
    fun backupAndRestore_enforceSpaceChecksPhoneGuardVerifyAndCancel() {
        val drive = MemoryBlockDevice(sectorCount = 200) // 100 KiB
        Random(99).nextBytes(drive.data)

        // Low space blocks backup before writing
        var lowBackupThrown = false
        try {
            UsbClonerEngine.backupDriveToImage(
                device = drive,
                output = ByteArrayOutputStream(),
                availableDestBytes = 50_000L,
                verifyAfterBackup = true,
                verifyInputOpener = null,
                cancelFlag = AtomicBoolean(false)
            ) {}
        } catch (_: LowSpaceException) {
            lowBackupThrown = true
        }
        assertTrue(lowBackupThrown)

        // Oversized image blocks restore before touching sectors
        val smallTarget = MemoryBlockDevice(sectorCount = 100)
        var lowRestoreThrown = false
        try {
            UsbClonerEngine.restoreImageToDrive(
                device = smallTarget,
                imageInput = ByteArrayInputStream(ByteArray(200 * 512)),
                imageSizeBytes = 200L * 512L,
                verifyAfterRestore = true,
                cancelFlag = AtomicBoolean(false)
            ) {}
        } catch (_: LowSpaceException) {
            lowRestoreThrown = true
        }
        assertTrue(lowRestoreThrown)

        // Non-USB block path blocked by safety guard
        val phoneBlock = MemoryBlockDevice(sectorCount = 64, devicePath = "/dev/block/mmcblk0")
        var phoneBlocked = false
        try {
            UsbClonerEngine.restoreImageToDrive(
                device = phoneBlock,
                imageInput = ByteArrayInputStream(ByteArray(64 * 512)),
                imageSizeBytes = 64L * 512L,
                verifyAfterRestore = false,
                cancelFlag = AtomicBoolean(false)
            ) {}
        } catch (_: PhoneStorageBlockedException) {
            phoneBlocked = true
        }
        assertTrue(phoneBlocked)

        // Corrupt readback triggers VerificationFailedException
        val faultyUsb = MemoryBlockDevice(sectorCount = 64, corruptReadOnVerify = true)
        var verifyFailed = false
        try {
            UsbClonerEngine.restoreImageToDrive(
                device = faultyUsb,
                imageInput = ByteArrayInputStream(ByteArray(64 * 512)),
                imageSizeBytes = 64L * 512L,
                verifyAfterRestore = true,
                cancelFlag = AtomicBoolean(false)
            ) {}
        } catch (_: VerificationFailedException) {
            verifyFailed = true
        }
        assertTrue(verifyFailed)

        // Cancelled task throws OperationCancelledException cleanly
        var cancelled = false
        try {
            UsbClonerEngine.backupDriveToImage(
                device = drive,
                output = ByteArrayOutputStream(),
                availableDestBytes = null,
                verifyAfterBackup = false,
                verifyInputOpener = null,
                cancelFlag = AtomicBoolean(true)
            ) {}
        } catch (_: OperationCancelledException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
