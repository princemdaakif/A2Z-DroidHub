package com.example.feature.tools.usbcloner

import com.example.feature.tools.multiboot.BlockDevice
import com.example.feature.tools.multiboot.LowSpaceException
import com.example.feature.tools.multiboot.OperationCancelledException
import com.example.feature.tools.multiboot.PhoneStorageBlockedException
import com.example.feature.tools.multiboot.UsbMassStorageDetector
import com.example.feature.tools.multiboot.VerificationFailedException
import com.example.feature.tools.multiboot.formatBinarySize
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class CloneProgress(
    val phase: UsbClonerPhase,
    val bytesDone: Long,
    val totalBytes: Long,
    val speedMBps: Double,
    val etaSeconds: Long
)

/**
 * Pure raw sector <-> image engine tested on in-memory [BlockDevice]s in JVM unit tests
 * and wired to [com.example.feature.tools.multiboot.UsbBotBlockDevice] on real OTG hardware.
 */
object UsbClonerEngine {

    private const val CHUNK_BYTES = 64 * 1024 // 64 KiB matches UsbBotBlockDevice optimal bulk window

    fun backupDriveToImage(
        device: BlockDevice,
        output: OutputStream,
        availableDestBytes: Long?,
        verifyAfterBackup: Boolean,
        verifyInputOpener: (() -> InputStream)?,
        cancelFlag: AtomicBoolean,
        bypassDevicePathGuard: Boolean = false,
        onProgress: (CloneProgress) -> Unit
    ): UsbClonerResult {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(device.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val totalBytes = device.sectorCount * sectorSize
        if (totalBytes <= 0L) {
            throw IllegalStateException("USB drive reported 0 bytes.")
        }
        if (availableDestBytes != null && availableDestBytes < totalBytes) {
            throw LowSpaceException(
                requiredBytes = totalBytes,
                availableBytes = availableDestBytes,
                message = "Not enough space at destination. Need ${formatBinarySize(totalBytes)}, have ${formatBinarySize(availableDestBytes)}."
            )
        }

        val sectorsPerChunk = (CHUNK_BYTES / sectorSize).coerceAtLeast(1)
        val buffer = ByteArray(sectorsPerChunk * sectorSize)
        val digest = MessageDigest.getInstance("SHA-256")
        val startMs = System.currentTimeMillis()
        var lba = 0L
        var bytesDone = 0L

        while (lba < device.sectorCount) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val toRead = minOf(sectorsPerChunk.toLong(), device.sectorCount - lba).toInt()
            val byteLen = toRead * sectorSize
            device.readSectors(lba, toRead, buffer, 0)
            output.write(buffer, 0, byteLen)
            digest.update(buffer, 0, byteLen)
            lba += toRead
            bytesDone += byteLen

            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
            val speed = bytesDone / elapsedSec / 1_048_576.0
            val eta = if (speed > 0.01) ((totalBytes - bytesDone) / (speed * 1_048_576.0)).toLong() else 0L
            onProgress(CloneProgress(UsbClonerPhase.BACKING_UP, bytesDone, totalBytes, speed, eta))
        }
        output.flush()
        val driveHashHex = digest.digest().toHexString()

        var verified = false
        if (verifyAfterBackup && verifyInputOpener != null) {
            val verifyDigest = MessageDigest.getInstance("SHA-256")
            var verifiedBytes = 0L
            val vStartMs = System.currentTimeMillis()
            verifyInputOpener().use { verifyStream ->
                while (true) {
                    if (cancelFlag.get()) throw OperationCancelledException()
                    val read = verifyStream.read(buffer)
                    if (read <= 0) break
                    verifyDigest.update(buffer, 0, read)
                    verifiedBytes += read
                    val elapsedSec = ((System.currentTimeMillis() - vStartMs).coerceAtLeast(1L)) / 1000.0
                    val speed = verifiedBytes / elapsedSec / 1_048_576.0
                    val eta = if (speed > 0.01 && verifiedBytes < totalBytes) {
                        ((totalBytes - verifiedBytes) / (speed * 1_048_576.0)).toLong()
                    } else 0L
                    onProgress(CloneProgress(UsbClonerPhase.VERIFYING, verifiedBytes, totalBytes, speed, eta))
                }
            }
            val fileHashHex = verifyDigest.digest().toHexString()
            if (verifiedBytes != totalBytes || fileHashHex != driveHashHex) {
                throw VerificationFailedException(
                    "Backup verification failed: written image size/checksum did not match the USB drive."
                )
            }
            verified = true
        }

        val totalSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
        val avgSpeed = totalBytes / totalSec / 1_048_576.0
        onProgress(CloneProgress(UsbClonerPhase.DONE, totalBytes, totalBytes, avgSpeed, 0L))

        return UsbClonerResult(
            mode = UsbClonerMode.BACKUP,
            driveName = device.displayName,
            bytesProcessed = totalBytes,
            verified = verified,
            sha256Hex = driveHashHex,
            averageSpeedMBps = avgSpeed
        )
    }

    fun restoreImageToDrive(
        device: BlockDevice,
        imageInput: InputStream,
        imageSizeBytes: Long,
        verifyAfterRestore: Boolean,
        cancelFlag: AtomicBoolean,
        bypassDevicePathGuard: Boolean = false,
        onProgress: (CloneProgress) -> Unit
    ): UsbClonerResult {
        if (!bypassDevicePathGuard && !UsbMassStorageDetector.isExternalUsbPath(device.devicePath)) {
            throw PhoneStorageBlockedException()
        }
        val sectorSize = device.sectorSize.coerceAtLeast(512)
        val driveTotalBytes = device.sectorCount * sectorSize
        if (imageSizeBytes <= 0L) {
            throw IllegalArgumentException("Selected image file is empty.")
        }
        if (imageSizeBytes > driveTotalBytes) {
            throw LowSpaceException(
                requiredBytes = imageSizeBytes,
                availableBytes = driveTotalBytes,
                message = "Image (${formatBinarySize(imageSizeBytes)}) is larger than target USB drive (${formatBinarySize(driveTotalBytes)})."
            )
        }

        val sectorsPerChunk = (CHUNK_BYTES / sectorSize).coerceAtLeast(1)
        val buffer = ByteArray(sectorsPerChunk * sectorSize)
        val writeDigest = MessageDigest.getInstance("SHA-256")
        val startMs = System.currentTimeMillis()
        var lba = 0L
        var bytesWritten = 0L

        while (bytesWritten < imageSizeBytes) {
            if (cancelFlag.get()) throw OperationCancelledException()
            val maxToRead = minOf(buffer.size.toLong(), imageSizeBytes - bytesWritten).toInt()
            val read = readFullyOrEof(imageInput, buffer, maxToRead)
            if (read <= 0) break

            writeDigest.update(buffer, 0, read)
            val rem = read % sectorSize
            val paddedLen = if (rem == 0) read else read + (sectorSize - rem)
            if (paddedLen > read) {
                buffer.fill(0, read, paddedLen)
            }
            val sectorCountChunk = paddedLen / sectorSize
            if (lba + sectorCountChunk > device.sectorCount) {
                throw LowSpaceException(imageSizeBytes, driveTotalBytes)
            }
            device.writeSectors(lba, sectorCountChunk, buffer, 0)
            lba += sectorCountChunk
            bytesWritten += read

            val elapsedSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
            val speed = bytesWritten / elapsedSec / 1_048_576.0
            val eta = if (speed > 0.01) ((imageSizeBytes - bytesWritten) / (speed * 1_048_576.0)).toLong() else 0L
            onProgress(CloneProgress(UsbClonerPhase.RESTORING, bytesWritten, imageSizeBytes, speed, eta))
        }

        if (bytesWritten != imageSizeBytes) {
            throw VerificationFailedException("Image ended early (read $bytesWritten of $imageSizeBytes bytes).")
        }

        onProgress(CloneProgress(UsbClonerPhase.FLUSHING, imageSizeBytes, imageSizeBytes, 0.0, 0L))
        device.flush()
        val expectedHashHex = writeDigest.digest().toHexString()

        var verified = false
        if (verifyAfterRestore) {
            val readDigest = MessageDigest.getInstance("SHA-256")
            var verifyLba = 0L
            var verifyDone = 0L
            val vStartMs = System.currentTimeMillis()

            while (verifyDone < imageSizeBytes) {
                if (cancelFlag.get()) throw OperationCancelledException()
                val remaining = imageSizeBytes - verifyDone
                val sectorsNeeded = minOf(
                    sectorsPerChunk.toLong(),
                    (remaining + sectorSize - 1L) / sectorSize
                ).toInt()
                device.readSectors(verifyLba, sectorsNeeded, buffer, 0)
                val validInChunk = minOf((sectorsNeeded * sectorSize).toLong(), remaining).toInt()
                readDigest.update(buffer, 0, validInChunk)
                verifyLba += sectorsNeeded
                verifyDone += validInChunk

                val elapsedSec = ((System.currentTimeMillis() - vStartMs).coerceAtLeast(1L)) / 1000.0
                val speed = verifyDone / elapsedSec / 1_048_576.0
                val eta = if (speed > 0.01) ((imageSizeBytes - verifyDone) / (speed * 1_048_576.0)).toLong() else 0L
                onProgress(CloneProgress(UsbClonerPhase.VERIFYING, verifyDone, imageSizeBytes, speed, eta))
            }

            val actualHashHex = readDigest.digest().toHexString()
            if (actualHashHex != expectedHashHex) {
                throw VerificationFailedException(
                    "Restore verification failed: data read back from USB did not match the image."
                )
            }
            verified = true
        }

        val totalSec = ((System.currentTimeMillis() - startMs).coerceAtLeast(1L)) / 1000.0
        val avgSpeed = imageSizeBytes / totalSec / 1_048_576.0
        onProgress(CloneProgress(UsbClonerPhase.DONE, imageSizeBytes, imageSizeBytes, avgSpeed, 0L))

        return UsbClonerResult(
            mode = UsbClonerMode.RESTORE,
            driveName = device.displayName,
            bytesProcessed = imageSizeBytes,
            verified = verified,
            sha256Hex = expectedHashHex,
            averageSpeedMBps = avgSpeed
        )
    }

    private fun readFullyOrEof(stream: InputStream, dest: ByteArray, maxLen: Int): Int {
        var total = 0
        while (total < maxLen) {
            val n = stream.read(dest, total, maxLen - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
