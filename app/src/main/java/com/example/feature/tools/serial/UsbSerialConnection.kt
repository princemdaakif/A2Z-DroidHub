package com.example.feature.tools.serial

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import java.io.IOException

/**
 * Unrooted USB OTG Serial port session over Android's [UsbManager] and [UsbDeviceConnection].
 * Supports CH340/CH341, CP210x, FTDI, and USB CDC ACM interfaces.
 */
class UsbSerialPortSession private constructor(
    private val device: UsbDevice,
    private val chip: SerialChipFamily,
    private val connection: UsbDeviceConnection,
    private val claimedInterfaces: List<UsbInterface>,
    private val controlInterfaceIndex: Int,
    private val bulkIn: UsbEndpoint,
    private val bulkOut: UsbEndpoint
) {
    @Volatile
    private var closed = false
    private val writeLock = Any()

    val maxReadPacketSize: Int
        get() = bulkIn.maxPacketSize.coerceAtLeast(64)

    val chipFamily: SerialChipFamily
        get() = chip

    fun configure(baudRate: Int) {
        if (closed) throw IOException("USB serial port is closed")
        when (chip) {
            SerialChipFamily.CDC_ACM -> configureCdcAcm(baudRate)
            SerialChipFamily.CP210X -> configureCp210x(baudRate)
            SerialChipFamily.FTDI -> configureFtdi(baudRate)
            SerialChipFamily.CH340 -> configureCh340(baudRate)
        }
    }

    fun setDtrRts(dtr: Boolean, rts: Boolean) {
        if (closed) return
        when (chip) {
            SerialChipFamily.CDC_ACM -> {
                val bits = (if (dtr) 0x01 else 0x00) or (if (rts) 0x02 else 0x00)
                connection.controlTransfer(0x21, 0x22, bits, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
            }
            SerialChipFamily.CP210X -> {
                val mask = 0x0300 or (if (dtr) 0x0001 else 0x0000) or (if (rts) 0x0002 else 0x0000)
                connection.controlTransfer(0x41, 0x07, mask, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
            }
            SerialChipFamily.FTDI -> {
                val portIndex = controlInterfaceIndex + 1
                // Bits 0/1 = DTR/RTS level, bits 8/9 = DTR/RTS write enable
                val value = 0x0300 or (if (dtr) 0x0001 else 0x0000) or (if (rts) 0x0002 else 0x0000)
                connection.controlTransfer(0x40, 0x01, value, portIndex, null, 0, CONTROL_TIMEOUT_MS)
            }
            SerialChipFamily.CH340 -> {
                // CH340 DTR (bit 5) and RTS (bit 6) are active-low in register 0xA4
                val activeBits = (if (dtr) 0x20 else 0x00) or (if (rts) 0x40 else 0x00)
                val value = activeBits.inv() and 0xFF
                connection.controlTransfer(0x40, 0xA4, value, 0, null, 0, CONTROL_TIMEOUT_MS)
            }
        }
    }

    fun drainInput(maxRounds: Int = 8) {
        val scratch = ByteArray(1024)
        for (i in 0 until maxRounds) {
            val n = read(scratch, timeoutMs = 15)
            if (n <= 0) break
        }
    }

    fun write(data: ByteArray, timeoutMs: Int = 1000): Int {
        if (closed) throw IOException("USB device disconnected")
        if (data.isEmpty()) return 0
        synchronized(writeLock) {
            var offset = 0
            val chunkMax = bulkOut.maxPacketSize.coerceIn(32, 4096)
            while (offset < data.size) {
                val len = (data.size - offset).coerceAtMost(chunkMax)
                val slice = if (offset == 0 && len == data.size) data else data.copyOfRange(offset, offset + len)
                val transferred = connection.bulkTransfer(bulkOut, slice, len, timeoutMs)
                if (transferred < 0) {
                    throw IOException("USB write failed ($transferred)")
                }
                offset += transferred
            }
            return offset
        }
    }

    /**
     * Reads available bytes from bulk IN endpoint. Strips FTDI's 2-byte status header automatically.
     * Returns number of UART payload bytes placed into [outBuffer], `0` on timeout, or `-1` on fatal error.
     */
    fun read(outBuffer: ByteArray, timeoutMs: Int = 150): Int {
        if (closed) return -1
        val readBuf = if (chip == SerialChipFamily.FTDI) ByteArray(outBuffer.size) else outBuffer
        val count = connection.bulkTransfer(bulkIn, readBuf, readBuf.size, timeoutMs)
        if (count < 0) {
            return if (closed) -1 else 0
        }
        if (count == 0) return 0
        if (chip == SerialChipFamily.FTDI) {
            val payload = UsbSerialCodec.stripFtdiModemStatus(readBuf, count, maxReadPacketSize)
            if (payload.isEmpty()) return 0
            val copyLen = payload.size.coerceAtMost(outBuffer.size)
            System.arraycopy(payload, 0, outBuffer, 0, copyLen)
            return copyLen
        }
        return count
    }

    fun close() {
        if (closed) return
        closed = true
        for (iface in claimedInterfaces) {
            runCatching { connection.releaseInterface(iface) }
        }
        runCatching { connection.close() }
    }

    private fun configureCdcAcm(baudRate: Int) {
        val coding = UsbSerialCodec.buildCdcLineCoding(baudRate)
        val res = connection.controlTransfer(
            0x21,
            0x20,
            0,
            controlInterfaceIndex,
            coding,
            coding.size,
            CONTROL_TIMEOUT_MS
        )
        if (res < 0) throw IOException("Failed to set baud rate on CDC device")
        // Enable DTR + RTS (bit 0 = DTR, bit 1 = RTS)
        connection.controlTransfer(0x21, 0x22, 0x03, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
    }

    private fun configureCp210x(baudRate: Int) {
        val enable = connection.controlTransfer(0x41, 0x00, 0x0001, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
        if (enable < 0) throw IOException("Failed to enable CP210x UART")
        val baudPayload = UsbSerialCodec.buildCp210xBaudPayload(baudRate)
        val setBaud = connection.controlTransfer(
            0x41,
            0x1E,
            0,
            controlInterfaceIndex,
            baudPayload,
            baudPayload.size,
            CONTROL_TIMEOUT_MS
        )
        if (setBaud < 0) throw IOException("Failed to set baud rate on CP210x")
        // 8 data bits, 1 stop bit, no parity
        connection.controlTransfer(0x41, 0x03, 0x0800, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
        // Assert DTR + RTS
        connection.controlTransfer(0x41, 0x07, 0x0303, controlInterfaceIndex, null, 0, CONTROL_TIMEOUT_MS)
    }

    private fun configureFtdi(baudRate: Int) {
        val portIndex = controlInterfaceIndex + 1
        // Reset UART
        val reset = connection.controlTransfer(0x40, 0x00, 0x0000, portIndex, null, 0, CONTROL_TIMEOUT_MS)
        if (reset < 0) throw IOException("Failed to reset FTDI adapter")
        // 8N1
        connection.controlTransfer(0x40, 0x04, 0x0008, portIndex, null, 0, CONTROL_TIMEOUT_MS)
        // Baud rate
        val (value, highIdx) = UsbSerialCodec.computeFtdiBaudDivisor(baudRate, portIndex)
        val setBaud = connection.controlTransfer(0x40, 0x03, value, highIdx, null, 0, CONTROL_TIMEOUT_MS)
        if (setBaud < 0) throw IOException("Failed to set baud rate on FTDI")
        // DTR + RTS on
        connection.controlTransfer(0x40, 0x01, 0x0303, portIndex, null, 0, CONTROL_TIMEOUT_MS)
    }

    private fun configureCh340(baudRate: Int) {
        val init = connection.controlTransfer(0x40, 0xA1, 0, 0, null, 0, CONTROL_TIMEOUT_MS)
        if (init < 0) throw IOException("Failed to initialize CH340 adapter")
        connection.controlTransfer(0x40, 0x9A, 0x2518, 0x00C3, null, 0, CONTROL_TIMEOUT_MS)
        val (val1312, val0f2c) = UsbSerialCodec.computeCh340BaudRegisters(baudRate)
        val r1 = connection.controlTransfer(0x40, 0x9A, 0x1312, val1312, null, 0, CONTROL_TIMEOUT_MS)
        val r2 = connection.controlTransfer(0x40, 0x9A, 0x0F2C, val0f2c, null, 0, CONTROL_TIMEOUT_MS)
        if (r1 < 0 || r2 < 0) throw IOException("Failed to set baud rate on CH340")
        // Set DTR + RTS active low (mask = ~(0x20 | 0x40))
        val handshake = ((0x20 or 0x40).inv()) and 0xFF
        connection.controlTransfer(0x40, 0xA4, handshake, 0, null, 0, CONTROL_TIMEOUT_MS)
    }

    companion object {
        private const val CONTROL_TIMEOUT_MS = 1000

        fun supportsUsbHost(context: Context): Boolean {
            return context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        }

        fun discoverSerialDevices(usbManager: UsbManager): List<SerialDeviceSummary> {
            return usbManager.deviceList.values
                .mapNotNull { dev ->
                    val hasCdc = hasCdcInterface(dev)
                    val detected = UsbSerialCodec.detectChipFamily(dev.vendorId, dev.productId, hasCdc)
                    val hasBulk = findBulkDataEndpoints(dev) != null
                    if (detected == null && !hasBulk) return@mapNotNull null
                    val chip = detected ?: SerialChipFamily.CDC_ACM
                    SerialDeviceSummary(
                        deviceId = dev.deviceId,
                        deviceName = dev.deviceName,
                        productTitle = buildFriendlyTitle(dev, chip),
                        vendorId = dev.vendorId,
                        productId = dev.productId,
                        detectedChip = chip,
                        hasPermission = usbManager.hasPermission(dev)
                    )
                }
                .sortedBy { it.deviceName }
        }

        fun open(
            usbManager: UsbManager,
            device: UsbDevice,
            chip: SerialChipFamily,
            baudRate: Int
        ): UsbSerialPortSession {
            if (!usbManager.hasPermission(device)) {
                throw SecurityException("USB permission not granted")
            }
            val endpoints = findBulkDataEndpoints(device)
                ?: throw IOException("No serial bulk data endpoints found on ${device.productName ?: "USB device"}")

            val conn = usbManager.openDevice(device)
                ?: throw IOException("Could not open USB connection. Replug the OTG cable.")

            val claimed = mutableListOf<UsbInterface>()
            var ctrlIndex = endpoints.dataInterface.id

            // Claim CDC control interface too when present
            if (chip == SerialChipFamily.CDC_ACM) {
                for (i in 0 until device.interfaceCount) {
                    val iface = device.getInterface(i)
                    if (iface.interfaceClass == UsbConstants.USB_CLASS_COMM) {
                        if (conn.claimInterface(iface, true)) {
                            claimed.add(iface)
                            ctrlIndex = iface.id
                        }
                        break
                    }
                }
            }

            if (!conn.claimInterface(endpoints.dataInterface, true)) {
                claimed.forEach { runCatching { conn.releaseInterface(it) } }
                runCatching { conn.close() }
                throw IOException("Could not claim USB serial interface (busy or in use).")
            }
            claimed.add(endpoints.dataInterface)

            val session = UsbSerialPortSession(
                device = device,
                chip = chip,
                connection = conn,
                claimedInterfaces = claimed,
                controlInterfaceIndex = ctrlIndex,
                bulkIn = endpoints.inEndpoint,
                bulkOut = endpoints.outEndpoint
            )
            try {
                session.configure(baudRate)
                return session
            } catch (t: Throwable) {
                session.close()
                throw t
            }
        }

        private data class BulkEndpoints(
            val dataInterface: UsbInterface,
            val inEndpoint: UsbEndpoint,
            val outEndpoint: UsbEndpoint
        )

        private fun hasCdcInterface(device: UsbDevice): Boolean {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                    iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA
                ) {
                    return true
                }
            }
            return false
        }

        private fun findBulkDataEndpoints(device: UsbDevice): BulkEndpoints? {
            // Prefer explicit CDC Data interface or vendor-specific interface with Bulk IN + Bulk OUT
            var fallback: BulkEndpoints? = null
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE ||
                    iface.interfaceClass == UsbConstants.USB_CLASS_HID
                ) {
                    continue
                }
                var epIn: UsbEndpoint? = null
                var epOut: UsbEndpoint? = null
                for (j in 0 until iface.endpointCount) {
                    val ep = iface.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                        if (ep.direction == UsbConstants.USB_DIR_IN && epIn == null) epIn = ep
                        if (ep.direction == UsbConstants.USB_DIR_OUT && epOut == null) epOut = ep
                    }
                }
                if (epIn != null && epOut != null) {
                    val candidate = BulkEndpoints(iface, epIn, epOut)
                    if (iface.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA ||
                        iface.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC
                    ) {
                        return candidate
                    }
                    if (fallback == null) fallback = candidate
                }
            }
            return fallback
        }

        private fun buildFriendlyTitle(device: UsbDevice, chip: SerialChipFamily): String {
            val prod = device.productName?.trim().orEmpty()
            val mfg = device.manufacturerName?.trim().orEmpty()
            val raw = when {
                prod.isNotBlank() -> prod
                mfg.isNotBlank() -> "$mfg ${chip.label}"
                else -> chip.label
            }
            return raw.replace(Regex("\\s+"), " ").take(40)
        }

        fun resolveUsbDevice(usbManager: UsbManager, summary: SerialDeviceSummary): UsbDevice? {
            return usbManager.deviceList.values.firstOrNull {
                it.deviceId == summary.deviceId || it.deviceName == summary.deviceName
            }
        }

        fun extractPermissionGranted(intent: android.content.Intent): Boolean {
            return intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
        }

        @Suppress("DEPRECATION")
        fun extractUsbDevice(intent: android.content.Intent): UsbDevice? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
        }
    }
}
