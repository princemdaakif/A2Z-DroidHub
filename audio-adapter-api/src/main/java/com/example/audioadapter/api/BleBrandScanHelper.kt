package com.example.audioadapter.api

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Clean-room short-burst BLE advertisement & GATT helper for brand adapters.
 * Only scans when required permissions are already granted and stops immediately on match or timeout.
 */
object BleBrandScanHelper {

    fun hasScanPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun scanManufacturerPacket(
        context: Context,
        companyId: Int,
        timeoutMs: Long = 1350L,
        predicate: (ByteArray, ScanResult) -> Boolean
    ): Pair<ByteArray, ScanResult>? {
        if (!hasScanPermission(context)) return null
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return null
        val adapter = btManager.adapter ?: return null
        if (!adapter.isEnabled) return null
        val scanner = runCatching { adapter.bluetoothLeScanner }.getOrNull() ?: return null

        return withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                var callback: ScanCallback? = null
                fun finish(result: Pair<ByteArray, ScanResult>?) {
                    callback?.let { runCatching { scanner.stopScan(it) } }
                    callback = null
                    if (cont.isActive) cont.resume(result)
                }

                callback = object : ScanCallback() {
                    override fun onScanResult(callbackType: Int, result: ScanResult) {
                        val data = result.scanRecord?.getManufacturerSpecificData(companyId) ?: return
                        if (predicate(data, result)) {
                            finish(data to result)
                        }
                    }

                    override fun onBatchScanResults(results: MutableList<ScanResult>) {
                        for (res in results) {
                            val data = res.scanRecord?.getManufacturerSpecificData(companyId) ?: continue
                            if (predicate(data, res)) {
                                finish(data to res)
                                return
                            }
                        }
                    }

                    override fun onScanFailed(errorCode: Int) {
                        finish(null)
                    }
                }

                cont.invokeOnCancellation {
                    callback?.let { runCatching { scanner.stopScan(it) } }
                    callback = null
                }

                val filter = ScanFilter.Builder()
                    .setManufacturerData(companyId, byteArrayOf())
                    .build()
                val settings = ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build()
                val started = runCatching {
                    scanner.startScan(listOf(filter), settings, callback)
                    true
                }.getOrDefault(false)
                if (!started) finish(null)
            }
        }
    }

    /**
     * Connects over BLE GATT, enables notifications on [notifyCharUuid], writes [packets] sequentially
     * to [writeCharUuid], and returns the first matching notification payload within [timeoutMs].
     */
    @SuppressLint("MissingPermission")
    suspend fun gattExchange(
        context: Context,
        device: BluetoothDevice,
        serviceUuid: UUID,
        writeCharUuid: UUID,
        notifyCharUuid: UUID,
        packets: List<ByteArray>,
        timeoutMs: Long = 1800L,
        responseAccept: (ByteArray) -> Boolean = { it.isNotEmpty() }
    ): ByteArray? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            var activeGatt: BluetoothGatt? = null
            val responses = mutableListOf<ByteArray>()

            fun finish(payload: ByteArray?) {
                runCatching { activeGatt?.disconnect() }
                runCatching { activeGatt?.close() }
                activeGatt = null
                if (cont.isActive) cont.resume(payload)
            }

            val cb = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                        finish(responses.lastOrNull())
                        return
                    }
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        if (!runCatching { gatt.discoverServices() }.getOrDefault(false)) {
                            finish(null)
                        }
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        finish(null)
                        return
                    }
                    val svc = gatt.getService(serviceUuid)
                    val writeChar = svc?.getCharacteristic(writeCharUuid)
                    val notifyChar = svc?.getCharacteristic(notifyCharUuid)
                    if (writeChar == null || notifyChar == null) {
                        finish(null)
                        return
                    }

                    gatt.setCharacteristicNotification(notifyChar, true)
                    val cccd = notifyChar.getDescriptor(CLIENT_CHAR_CONFIG_UUID)
                    if (cccd != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            gatt.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                        } else {
                            @Suppress("DEPRECATION")
                            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            @Suppress("DEPRECATION")
                            gatt.writeDescriptor(cccd)
                        }
                    } else {
                        sendPackets(gatt, writeChar, packets)
                    }
                }

                override fun onDescriptorWrite(
                    gatt: BluetoothGatt,
                    descriptor: BluetoothGattDescriptor,
                    status: Int
                ) {
                    val svc = gatt.getService(serviceUuid)
                    val writeChar = svc?.getCharacteristic(writeCharUuid)
                    if (writeChar == null) {
                        finish(null)
                        return
                    }
                    sendPackets(gatt, writeChar, packets)
                }

                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    value: ByteArray
                ) {
                    if (characteristic.uuid == notifyCharUuid && responseAccept(value)) {
                        responses += value.copyOf()
                        finish(value.copyOf())
                    }
                }

                @Deprecated("Deprecated in API 33")
                override fun onCharacteristicChanged(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic
                ) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU && characteristic.uuid == notifyCharUuid) {
                        @Suppress("DEPRECATION")
                        val bytes = characteristic.value ?: return
                        if (responseAccept(bytes)) {
                            responses += bytes.copyOf()
                            finish(bytes.copyOf())
                        }
                    }
                }
            }

            cont.invokeOnCancellation {
                runCatching { activeGatt?.disconnect() }
                runCatching { activeGatt?.close() }
                activeGatt = null
            }

            activeGatt = runCatching {
                device.connectGatt(context, false, cb, BluetoothDevice.TRANSPORT_LE)
            }.getOrNull()
            if (activeGatt == null) finish(null)
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendPackets(
        gatt: BluetoothGatt,
        writeChar: BluetoothGattCharacteristic,
        packets: List<ByteArray>
    ) {
        val writeType = if ((writeChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        } else {
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        }
        for (pkt in packets) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                gatt.writeCharacteristic(writeChar, pkt, writeType)
            } else {
                @Suppress("DEPRECATION")
                writeChar.writeType = writeType
                @Suppress("DEPRECATION")
                writeChar.value = pkt
                @Suppress("DEPRECATION")
                gatt.writeCharacteristic(writeChar)
            }
            Thread.sleep(50L)
        }
    }

    private val CLIENT_CHAR_CONFIG_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}
