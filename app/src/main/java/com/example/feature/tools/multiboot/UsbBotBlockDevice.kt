package com.example.feature.tools.multiboot

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Unrooted USB Mass Storage Bulk-Only Transport (BBB, class 0x08 / subclass 0x06 / protocol 0x50)
 * + SCSI Transparent Command Set driver over Android's [UsbManager] / [UsbDeviceConnection].
 *
 * Uses [UsbDeviceConnection.claimInterface] with `force = true` so Linux `usbdevfs` detaches
 * the kernel `usb-storage` driver without requiring root privileges.
 */
object UsbMassStorageDetector {
    const val USB_CLASS_MASS_STORAGE = 0x08
    const val USB_SUBCLASS_SCSI_TRANSPARENT = 0x06
    const val USB_PROTOCOL_BULK_ONLY = 0x50

    data class MassStorageEndpoints(
        val usbInterface: UsbInterface,
        val endpointIn: UsbEndpoint,
        val endpointOut: UsbEndpoint
    )

    fun findBotEndpoints(device: UsbDevice): MassStorageEndpoints? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == USB_CLASS_MASS_STORAGE &&
                iface.interfaceSubclass == USB_SUBCLASS_SCSI_TRANSPARENT &&
                iface.interfaceProtocol == USB_PROTOCOL_BULK_ONLY
            ) {
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                for (j in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                        if (ep.direction == UsbConstants.USB_DIR_OUT) epOut = ep
                    }
                }
                if (epIn != null && epOut != null) {
                    return MassStorageEndpoints(iface, epIn, epOut)
                }
            }
        }
        return null
    }

    fun findConnectedMassStorageDevices(usbManager: UsbManager): List<UsbDevice> {
        return usbManager.deviceList.values
            .filter { isExternalUsbPath(it.deviceName) && findBotEndpoints(it) != null }
            .sortedBy { it.deviceName }
    }

    /**
     * Hard safety check ensuring we only ever touch USB Host nodes under `/dev/bus/usb/`,
     * never internal eMMC / UFS / userdata / sdcard paths.
     */
    fun isExternalUsbPath(devicePath: String): Boolean {
        return devicePath.startsWith("/dev/bus/usb/") &&
            !devicePath.contains("..") &&
            !devicePath.contains("mmcblk") &&
            !devicePath.contains("emulated") &&
            !devicePath.contains("/dev/block/")
    }

    fun friendlyDeviceName(device: UsbDevice): String {
        val mfg = device.manufacturerName?.trim().orEmpty()
        val prod = device.productName?.trim().orEmpty()
        val combined = when {
            mfg.isNotEmpty() && prod.isNotEmpty() && !prod.startsWith(mfg, ignoreCase = true) -> "$mfg $prod"
            prod.isNotEmpty() -> prod
            mfg.isNotEmpty() -> mfg
            else -> "USB Drive"
        }
        return combined.replace(Regex("\\s+"), " ").trim().take(48)
    }
}

/**
 * Pure-Kotlin BOT CBW/CSW + SCSI CDB encoder/decoder (unit-testable without Android USB hardware).
 */
internal object ScsiBotCodec {
    const val CBW_SIZE = 31
    const val CSW_SIZE = 13
    const val CBW_SIGNATURE = 0x43425355 // "USBC" little-endian
    const val CSW_SIGNATURE = 0x53425355 // "USBS" little-endian

    const val DIR_OUT: Byte = 0x00
    const val DIR_IN: Byte = 0x80.toByte()

    const val CSW_STATUS_PASSED: Int = 0x00
    const val CSW_STATUS_FAILED: Int = 0x01
    const val CSW_STATUS_PHASE_ERROR: Int = 0x02

    const val OP_TEST_UNIT_READY: Byte = 0x00
    const val OP_REQUEST_SENSE: Byte = 0x03
    const val OP_INQUIRY: Byte = 0x12
    const val OP_START_STOP_UNIT: Byte = 0x1B
    const val OP_PREVENT_ALLOW_REMOVAL: Byte = 0x1E
    const val OP_READ_CAPACITY_10: Byte = 0x25
    const val OP_READ_10: Byte = 0x28
    const val OP_WRITE_10: Byte = 0x2A
    const val OP_SYNC_CACHE_10: Byte = 0x35
    const val OP_READ_16: Byte = 0x88.toByte()
    const val OP_WRITE_16: Byte = 0x8A.toByte()
    const val OP_SERVICE_ACTION_IN_16: Byte = 0x9E.toByte()
    const val SAI_READ_CAPACITY_16: Byte = 0x10

    data class Csw(
        val signature: Int,
        val tag: Int,
        val dataResidue: Long,
        val status: Int
    )

    data class SenseData(
        val responseCode: Int,
        val senseKey: Int,
        val asc: Int,
        val ascq: Int
    ) {
        val isWriteProtected: Boolean get() = senseKey == 0x07
        val isNoMedium: Boolean get() = senseKey == 0x02 && asc == 0x3A
        val isUnitAttention: Boolean get() = senseKey == 0x06
        val isBecomingReady: Boolean get() = senseKey == 0x02 && asc == 0x04
    }

    fun buildCbw(
        tag: Int,
        dataTransferLength: Int,
        direction: Byte,
        lun: Byte,
        cdb: ByteArray
    ): ByteArray {
        require(cdb.size in 1..16) { "CDB size must be 1..16" }
        val buf = ByteBuffer.allocate(CBW_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(CBW_SIGNATURE)
        buf.putInt(tag)
        buf.putInt(dataTransferLength)
        buf.put(direction)
        buf.put((lun.toInt() and 0x0F).toByte())
        buf.put(cdb.size.toByte())
        buf.put(cdb)
        return buf.array()
    }

    fun parseCsw(bytes: ByteArray): Csw {
        require(bytes.size >= CSW_SIZE) { "CSW truncated: ${bytes.size} bytes" }
        val buf = ByteBuffer.wrap(bytes, 0, CSW_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        return Csw(
            signature = buf.int,
            tag = buf.int,
            dataResidue = buf.int.toLong() and 0xFFFF_FFFFL,
            status = buf.get().toInt() and 0xFF
        )
    }

    fun cdbTestUnitReady(): ByteArray = ByteArray(6).apply { this[0] = OP_TEST_UNIT_READY }

    fun cdbRequestSense(allocLen: Int = 18): ByteArray = ByteArray(6).apply {
        this[0] = OP_REQUEST_SENSE
        this[4] = allocLen.toByte()
    }

    fun cdbInquiry(allocLen: Int = 36): ByteArray = ByteArray(6).apply {
        this[0] = OP_INQUIRY
        this[4] = allocLen.toByte()
    }

    fun cdbReadCapacity10(): ByteArray = ByteArray(10).apply { this[0] = OP_READ_CAPACITY_10 }

    fun cdbReadCapacity16(allocLen: Int = 32): ByteArray = ByteBuffer.allocate(16)
        .order(ByteOrder.BIG_ENDIAN)
        .apply {
            put(OP_SERVICE_ACTION_IN_16)
            put(SAI_READ_CAPACITY_16)
            putLong(0L)
            putInt(allocLen)
        }.array()

    fun cdbRead10(lba: Long, blocks: Int): ByteArray = ByteBuffer.allocate(10)
        .order(ByteOrder.BIG_ENDIAN)
        .apply {
            put(OP_READ_10)
            put(0)
            putInt((lba and 0xFFFF_FFFFL).toInt())
            put(0)
            putShort(blocks.toShort())
            put(0)
        }.array()

    fun cdbWrite10(lba: Long, blocks: Int): ByteArray = ByteBuffer.allocate(10)
        .order(ByteOrder.BIG_ENDIAN)
        .apply {
            put(OP_WRITE_10)
            put(0)
            putInt((lba and 0xFFFF_FFFFL).toInt())
            put(0)
            putShort(blocks.toShort())
            put(0)
        }.array()

    fun cdbRead16(lba: Long, blocks: Int): ByteArray = ByteBuffer.allocate(16)
        .order(ByteOrder.BIG_ENDIAN)
        .apply {
            put(OP_READ_16)
            put(0)
            putLong(lba)
            putInt(blocks)
            putShort(0)
        }.array()

    fun cdbWrite16(lba: Long, blocks: Int): ByteArray = ByteBuffer.allocate(16)
        .order(ByteOrder.BIG_ENDIAN)
        .apply {
            put(OP_WRITE_16)
            put(0)
            putLong(lba)
            putInt(blocks)
            putShort(0)
        }.array()

    fun cdbSyncCache10(): ByteArray = ByteArray(10).apply { this[0] = OP_SYNC_CACHE_10 }

    fun cdbPreventAllowRemoval(prevent: Boolean): ByteArray = ByteArray(6).apply {
        this[0] = OP_PREVENT_ALLOW_REMOVAL
        this[4] = if (prevent) 1 else 0
    }

    fun cdbStartStopUnit(eject: Boolean, start: Boolean): ByteArray = ByteArray(6).apply {
        this[0] = OP_START_STOP_UNIT
        val loEj = if (eject) 0x02 else 0x00
        val st = if (start) 0x01 else 0x00
        this[4] = (loEj or st).toByte()
    }

    fun parseCapacity10(data: ByteArray): Pair<Long, Int> {
        val buf = ByteBuffer.wrap(data, 0, 8).order(ByteOrder.BIG_ENDIAN)
        val lastLba = buf.int.toLong() and 0xFFFF_FFFFL
        val blockSize = buf.int
        return if (lastLba == 0xFFFF_FFFFL) Pair(-1L, blockSize) else Pair(lastLba + 1L, blockSize)
    }

    fun parseCapacity16(data: ByteArray): Pair<Long, Int> {
        val buf = ByteBuffer.wrap(data, 0, 12).order(ByteOrder.BIG_ENDIAN)
        val lastLba = buf.long
        val blockSize = buf.int
        return Pair(lastLba + 1L, blockSize)
    }

    fun parseSense(data: ByteArray): SenseData {
        if (data.size < 14) return SenseData(0, 0, 0, 0)
        val code = data[0].toInt() and 0x7F
        return if (code == 0x70 || code == 0x71) {
            SenseData(
                responseCode = code,
                senseKey = data[2].toInt() and 0x0F,
                asc = data[12].toInt() and 0xFF,
                ascq = data[13].toInt() and 0xFF
            )
        } else {
            SenseData(
                responseCode = code,
                senseKey = data[1].toInt() and 0x0F,
                asc = data[2].toInt() and 0xFF,
                ascq = data[3].toInt() and 0xFF
            )
        }
    }
}

/**
 * Concrete Android USB Mass Storage block device using `UsbDeviceConnection.bulkTransfer`.
 */
class UsbBotBlockDevice(
    private val usbManager: UsbManager,
    val usbDevice: UsbDevice,
    private val endpoints: UsbMassStorageDetector.MassStorageEndpoints,
    private val lun: Byte = 0
) : BlockDevice {

    private var connection: UsbDeviceConnection? = null
    private val tagCounter = AtomicInteger(1)
    private val closed = AtomicBoolean(false)
    private val lock = Any()

    override var sectorSize: Int = 512
        private set
    override var sectorCount: Long = 0L
        private set
    override var displayName: String = UsbMassStorageDetector.friendlyDeviceName(usbDevice)
        private set
    override val devicePath: String = usbDevice.deviceName

    override val isConnected: Boolean
        get() = !closed.get() && connection != null &&
            usbManager.deviceList.containsKey(usbDevice.deviceName)

    fun open() {
        if (!UsbMassStorageDetector.isExternalUsbPath(usbDevice.deviceName)) {
            throw PhoneStorageBlockedException()
        }
        if (!usbManager.hasPermission(usbDevice)) {
            throw UsbPermissionDeniedException()
        }
        val conn = usbManager.openDevice(usbDevice)
            ?: throw UsbDisconnectedException("Could not open USB drive. Reconnect it and allow permission.")
        if (!conn.claimInterface(endpoints.usbInterface, true)) {
            conn.close()
            throw UsbProtocolException("Android refused exclusive USB access to this drive.")
        }
        connection = conn
        try {
            waitUntilReady()
            queryInquiryName()
            queryCapacity()
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    private fun waitUntilReady() {
        val startMs = System.currentTimeMillis()
        var lastError: Throwable? = null
        while (System.currentTimeMillis() - startMs < 10_000L) {
            try {
                executeScsi(ScsiBotCodec.cdbTestUnitReady(), null, 0, 0, ScsiBotCodec.DIR_OUT, timeoutMs = 4_000)
                return
            } catch (e: UsbDisconnectedException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                Thread.sleep(250L)
            }
        }
        if (lastError != null) throw UsbProtocolException("USB drive did not become ready.", lastError)
    }

    private fun queryInquiryName() {
        runCatching {
            val buf = ByteArray(36)
            executeScsi(ScsiBotCodec.cdbInquiry(36), buf, 0, 36, ScsiBotCodec.DIR_IN, timeoutMs = 4_000)
            val vendor = String(buf, 8, 8, Charsets.US_ASCII).trim()
            val product = String(buf, 16, 16, Charsets.US_ASCII).trim()
            val combined = "$vendor $product".replace(Regex("\\s+"), " ").trim()
            if (combined.isNotEmpty() && displayName == "USB Drive") {
                displayName = combined
            }
        }
    }

    private fun queryCapacity() {
        val cap10 = ByteArray(8)
        executeScsi(ScsiBotCodec.cdbReadCapacity10(), cap10, 0, 8, ScsiBotCodec.DIR_IN, timeoutMs = 5_000)
        val (count10, block10) = ScsiBotCodec.parseCapacity10(cap10)
        if (count10 > 0L) {
            sectorCount = count10
            sectorSize = block10.takeIf { it == 512 || it == 4096 } ?: 512
        } else {
            val cap16 = ByteArray(32)
            executeScsi(ScsiBotCodec.cdbReadCapacity16(32), cap16, 0, 32, ScsiBotCodec.DIR_IN, timeoutMs = 5_000)
            val (count16, block16) = ScsiBotCodec.parseCapacity16(cap16)
            sectorCount = count16
            sectorSize = block16.takeIf { it == 512 || it == 4096 } ?: 512
        }
        if (sectorCount <= 0L) {
            throw UsbProtocolException("USB drive reported 0 bytes capacity.")
        }
    }

    override fun readSectors(lba: Long, count: Int, dest: ByteArray, destOffset: Int) {
        if (count <= 0) return
        require(lba >= 0L && lba + count <= sectorCount) {
            "Read out of bounds: lba=$lba count=$count sectorCount=$sectorCount"
        }
        val maxBlocksPerTransfer = (MAX_BULK_BYTES / sectorSize).coerceAtLeast(1)
        var done = 0
        while (done < count) {
            val chunk = minOf(maxBlocksPerTransfer, count - done)
            val curLba = lba + done
            val cdb = if (curLba + chunk > 0xFFFF_FFFFL || chunk > 0xFFFF) {
                ScsiBotCodec.cdbRead16(curLba, chunk)
            } else {
                ScsiBotCodec.cdbRead10(curLba, chunk)
            }
            executeScsi(
                cdb = cdb,
                buffer = dest,
                bufferOffset = destOffset + done * sectorSize,
                transferLen = chunk * sectorSize,
                direction = ScsiBotCodec.DIR_IN,
                timeoutMs = 15_000
            )
            done += chunk
        }
    }

    override fun writeSectors(lba: Long, count: Int, src: ByteArray, srcOffset: Int) {
        if (count <= 0) return
        if (!UsbMassStorageDetector.isExternalUsbPath(devicePath)) {
            throw PhoneStorageBlockedException()
        }
        require(lba >= 0L && lba + count <= sectorCount) {
            "Write out of bounds: lba=$lba count=$count sectorCount=$sectorCount"
        }
        val maxBlocksPerTransfer = (MAX_BULK_BYTES / sectorSize).coerceAtLeast(1)
        var done = 0
        while (done < count) {
            val chunk = minOf(maxBlocksPerTransfer, count - done)
            val curLba = lba + done
            val cdb = if (curLba + chunk > 0xFFFF_FFFFL || chunk > 0xFFFF) {
                ScsiBotCodec.cdbWrite16(curLba, chunk)
            } else {
                ScsiBotCodec.cdbWrite10(curLba, chunk)
            }
            executeScsi(
                cdb = cdb,
                buffer = src,
                bufferOffset = srcOffset + done * sectorSize,
                transferLen = chunk * sectorSize,
                direction = ScsiBotCodec.DIR_OUT,
                timeoutMs = 30_000
            )
            done += chunk
        }
    }

    override fun flush() {
        if (!isConnected) return
        runCatching {
            executeScsi(ScsiBotCodec.cdbSyncCache10(), null, 0, 0, ScsiBotCodec.DIR_OUT, timeoutMs = 15_000)
        }
    }

    override fun eject() {
        if (!isConnected) return
        runCatching { flush() }
        runCatching {
            executeScsi(ScsiBotCodec.cdbPreventAllowRemoval(false), null, 0, 0, ScsiBotCodec.DIR_OUT, timeoutMs = 4_000)
        }
        runCatching {
            executeScsi(ScsiBotCodec.cdbStartStopUnit(eject = true, start = false), null, 0, 0, ScsiBotCodec.DIR_OUT, timeoutMs = 4_000)
        }
        close()
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            synchronized(lock) {
                val conn = connection
                connection = null
                if (conn != null) {
                    runCatching { conn.releaseInterface(endpoints.usbInterface) }
                    runCatching { conn.close() }
                }
            }
        }
    }

    private fun executeScsi(
        cdb: ByteArray,
        buffer: ByteArray?,
        bufferOffset: Int,
        transferLen: Int,
        direction: Byte,
        timeoutMs: Int,
        attempt: Int = 0
    ) {
        synchronized(lock) {
            val conn = connection ?: throw UsbDisconnectedException()
            val tag = tagCounter.getAndIncrement()
            val cbw = ScsiBotCodec.buildCbw(tag, transferLen, direction, lun, cdb)
            val sent = conn.bulkTransfer(endpoints.endpointOut, cbw, cbw.size, timeoutMs)
            if (sent != cbw.size) {
                if (!usbManager.deviceList.containsKey(usbDevice.deviceName)) {
                    throw UsbDisconnectedException()
                }
                if (attempt < 2) {
                    resetBot(conn)
                    return executeScsi(cdb, buffer, bufferOffset, transferLen, direction, timeoutMs, attempt + 1)
                }
                throw UsbProtocolException("USB command send failed (sent=$sent).")
            }

            if (transferLen > 0 && buffer != null) {
                val ep = if (direction == ScsiBotCodec.DIR_IN) endpoints.endpointIn else endpoints.endpointOut
                var moved = 0
                while (moved < transferLen) {
                    val remaining = transferLen - moved
                    val step = minOf(remaining, MAX_ANDROID_BULK_PACKET)
                    val transferred = conn.bulkTransfer(ep, buffer, bufferOffset + moved, step, timeoutMs)
                    if (transferred < 0) {
                        if (!usbManager.deviceList.containsKey(usbDevice.deviceName)) {
                            throw UsbDisconnectedException()
                        }
                        clearEndpointHalt(conn, ep)
                        break
                    }
                    if (transferred == 0) break
                    moved += transferred
                }
            }

            val cswBytes = ByteArray(ScsiBotCodec.CSW_SIZE)
            var cswRead = conn.bulkTransfer(endpoints.endpointIn, cswBytes, cswBytes.size, timeoutMs)
            if (cswRead < ScsiBotCodec.CSW_SIZE) {
                clearEndpointHalt(conn, endpoints.endpointIn)
                cswRead = conn.bulkTransfer(endpoints.endpointIn, cswBytes, cswBytes.size, timeoutMs)
            }
            if (cswRead < ScsiBotCodec.CSW_SIZE) {
                if (!usbManager.deviceList.containsKey(usbDevice.deviceName)) {
                    throw UsbDisconnectedException()
                }
                if (attempt < 2) {
                    resetBot(conn)
                    return executeScsi(cdb, buffer, bufferOffset, transferLen, direction, timeoutMs, attempt + 1)
                }
                throw UsbProtocolException("USB status read failed (read=$cswRead).")
            }

            val csw = ScsiBotCodec.parseCsw(cswBytes)
            if (csw.signature != ScsiBotCodec.CSW_SIGNATURE || csw.tag != tag || csw.status == ScsiBotCodec.CSW_STATUS_PHASE_ERROR) {
                if (attempt < 2) {
                    resetBot(conn)
                    return executeScsi(cdb, buffer, bufferOffset, transferLen, direction, timeoutMs, attempt + 1)
                }
                throw UsbProtocolException("USB protocol sync error (status=${csw.status}).")
            }

            if (csw.status == ScsiBotCodec.CSW_STATUS_FAILED && cdb[0] != ScsiBotCodec.OP_REQUEST_SENSE) {
                val sense = requestSenseInternal(conn)
                if (sense.isWriteProtected) throw ReadOnlyDriveException()
                if (sense.isNoMedium) throw UsbDisconnectedException("No media found in USB reader.")
                if ((sense.isUnitAttention || sense.isBecomingReady) && attempt < 4) {
                    Thread.sleep(200L)
                    return executeScsi(cdb, buffer, bufferOffset, transferLen, direction, timeoutMs, attempt + 1)
                }
                throw UsbProtocolException(
                    "USB drive error (key=0x${sense.senseKey.toString(16)}, asc=0x${sense.asc.toString(16)})."
                )
            }
        }
    }

    private fun requestSenseInternal(conn: UsbDeviceConnection): ScsiBotCodec.SenseData {
        val senseBuf = ByteArray(18)
        val tag = tagCounter.getAndIncrement()
        val cbw = ScsiBotCodec.buildCbw(tag, 18, ScsiBotCodec.DIR_IN, lun, ScsiBotCodec.cdbRequestSense(18))
        conn.bulkTransfer(endpoints.endpointOut, cbw, cbw.size, 4_000)
        val read = conn.bulkTransfer(endpoints.endpointIn, senseBuf, 18, 4_000)
        val csw = ByteArray(ScsiBotCodec.CSW_SIZE)
        conn.bulkTransfer(endpoints.endpointIn, csw, csw.size, 4_000)
        return if (read >= 14) ScsiBotCodec.parseSense(senseBuf) else ScsiBotCodec.SenseData(0, 0, 0, 0)
    }

    private fun clearEndpointHalt(conn: UsbDeviceConnection, endpoint: UsbEndpoint) {
        conn.controlTransfer(
            0x02, // Host-to-device | Standard | Endpoint
            0x01, // CLEAR_FEATURE
            0x00, // ENDPOINT_HALT
            endpoint.address,
            null,
            0,
            3_000
        )
    }

    private fun resetBot(conn: UsbDeviceConnection) {
        conn.controlTransfer(
            0x21, // Host-to-device | Class | Interface
            0xFF, // Bulk-Only Mass Storage Reset
            0,
            endpoints.usbInterface.id,
            null,
            0,
            4_000
        )
        clearEndpointHalt(conn, endpoints.endpointIn)
        clearEndpointHalt(conn, endpoints.endpointOut)
    }

    companion object {
        private const val MAX_BULK_BYTES = 64 * 1024 // 64 KiB per SCSI command for wide OTG compatibility
        private const val MAX_ANDROID_BULK_PACKET = 16 * 1024 // Android API bulkTransfer buffer-size sweet spot
    }
}
