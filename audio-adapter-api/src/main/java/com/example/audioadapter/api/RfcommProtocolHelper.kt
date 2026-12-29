package com.example.audioadapter.api

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.util.UUID

/**
 * Clean-room Bluetooth Classic RFCOMM / SPP transport & CRC helpers shared across brand modules.
 * Every socket exchange uses strict timeouts and always closes the socket afterwards so battery is
 * preserved and official brand apps are never blocked.
 */
object RfcommProtocolHelper {

    @SuppressLint("MissingPermission")
    suspend fun exchangeBytes(
        device: BluetoothDevice,
        serviceUuids: List<UUID>,
        framesToSend: List<ByteArray>,
        readTimeoutMs: Long = 1300L,
        maxReadBytes: Int = 2048
    ): ByteArray? = withContext(Dispatchers.IO) {
        withTimeoutOrNull(readTimeoutMs + 1500L) {
            var socket: BluetoothSocket? = null
            try {
                runCatching { BluetoothAdapter.getDefaultAdapter()?.cancelDiscovery() }
                for (uuid in serviceUuids) {
                    val candidate = runCatching {
                        device.createRfcommSocketToServiceRecord(uuid)
                    }.getOrNull() ?: continue
                    val connected = runCatching {
                        candidate.connect()
                        true
                    }.getOrDefault(false)
                    if (connected) {
                        socket = candidate
                        break
                    } else {
                        runCatching { candidate.close() }
                    }
                }
                val activeSocket = socket ?: return@withTimeoutOrNull null
                val out = activeSocket.outputStream
                val input = activeSocket.inputStream

                for (frame in framesToSend) {
                    out.write(frame)
                    out.flush()
                    Thread.sleep(60L)
                }

                readAvailableWithin(input, readTimeoutMs, maxReadBytes)
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun readAvailableWithin(
        input: InputStream,
        timeoutMs: Long,
        maxBytes: Int
    ): ByteArray? {
        val buffer = ByteArray(maxBytes)
        var total = 0
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline && total < maxBytes) {
            val avail = runCatching { input.available() }.getOrDefault(0)
            if (avail > 0) {
                val read = runCatching {
                    input.read(buffer, total, minOf(avail, maxBytes - total))
                }.getOrDefault(-1)
                if (read <= 0) break
                total += read
                // Allow brief burst completion then return
                Thread.sleep(45L)
                if (runCatching { input.available() }.getOrDefault(0) == 0 && total >= 6) {
                    break
                }
            } else {
                Thread.sleep(35L)
            }
        }
        return if (total > 0) buffer.copyOf(total) else null
    }

    /** Standard CRC-16/MODBUS (poly 0xA001, init 0xFFFF). */
    fun crc16Modbus(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = (offset + length).coerceAtMost(data.size)
        for (i in offset until end) {
            crc = crc xor (data[i].toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x0001) != 0) {
                    (crc ushr 1) xor 0xA001
                } else {
                    crc ushr 1
                }
            }
        }
        return crc and 0xFFFF
    }

    /** Standard CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF). */
    fun crc16Ccitt(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        val end = (offset + length).coerceAtMost(data.size)
        for (i in offset until end) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }
}
