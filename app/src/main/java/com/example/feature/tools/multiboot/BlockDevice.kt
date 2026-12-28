package com.example.feature.tools.multiboot

import java.io.Closeable
import java.io.IOException

/**
 * Typed exceptions so the UI can show clear, honest, plain-language error messages
 * for USB removal, insufficient space, read-only drives, and verification failures.
 */
open class MultibootException(message: String, cause: Throwable? = null) : IOException(message, cause)

class UsbDisconnectedException(
    message: String = "USB drive was removed. Plug it back in and try again.",
    cause: Throwable? = null
) : MultibootException(message, cause)

class UsbPermissionDeniedException(
    message: String = "USB permission was denied. Tap Set up USB and allow access."
) : MultibootException(message)

class UsbProtocolException(
    message: String,
    cause: Throwable? = null
) : MultibootException(message, cause)

class ReadOnlyDriveException(
    message: String = "This USB drive is write-protected (read-only)."
) : MultibootException(message)

class LowSpaceException(
    val requiredBytes: Long,
    val availableBytes: Long,
    message: String = "Not enough free space. Need ${formatBinarySize(requiredBytes)}, have ${formatBinarySize(availableBytes)}."
) : MultibootException(message)

class FileTooLargeForFileSystemException(
    val fileSizeBytes: Long,
    val fileSystem: IsoFileSystem
) : MultibootException(
    "${formatBinarySize(fileSizeBytes)} is too large for ${fileSystem.label}. Choose exFAT to store files over 4 GB."
)

class VerificationFailedException(
    message: String
) : MultibootException(message)

class OperationCancelledException(
    message: String = "Cancelled."
) : MultibootException(message)

class PhoneStorageBlockedException(
    message: String = "Blocked for safety: phone storage cannot be formatted or written as a USB drive."
) : MultibootException(message)

/**
 * Raw sector-addressable block device abstraction.
 *
 * Production uses [UsbBotBlockDevice] over Android's unrooted UsbManager API (BOT/SCSI).
 * Unit tests supply an in-memory block device so MBR/GPT, Ventoy layout, exFAT >4 GB,
 * and FAT32 logic can be genuinely verified without physical USB hardware.
 */
interface BlockDevice : Closeable {
    val sectorSize: Int
    val sectorCount: Long
    val displayName: String
    val devicePath: String
    val isConnected: Boolean

    @Throws(IOException::class)
    fun readSectors(lba: Long, count: Int, dest: ByteArray, destOffset: Int = 0)

    @Throws(IOException::class)
    fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int = 0)

    @Throws(IOException::class)
    fun flush()

    @Throws(IOException::class)
    fun eject()

    fun readBytesAt(byteOffset: Long, length: Int): ByteArray {
        require(length >= 0) { "length must be >= 0" }
        if (length == 0) return ByteArray(0)
        val startLba = byteOffset / sectorSize
        val offsetInSector = (byteOffset % sectorSize).toInt()
        val totalBytes = offsetInSector + length
        val sectors = (totalBytes + sectorSize - 1) / sectorSize
        val temp = ByteArray(sectors * sectorSize)
        readSectors(startLba, sectors, temp, 0)
        return temp.copyOfRange(offsetInSector, offsetInSector + length)
    }

    fun zeroSectors(startLba: Long, totalSectors: Long, onProgress: ((Long, Long) -> Unit)? = null) {
        val chunkSectors = 128
        val zeros = ByteArray(chunkSectors * sectorSize)
        var written = 0L
        while (written < totalSectors) {
            val toWrite = minOf(chunkSectors.toLong(), totalSectors - written).toInt()
            writeSectors(startLba + written, toWrite, zeros, 0)
            written += toWrite
            onProgress?.invoke(written, totalSectors)
        }
    }
}
