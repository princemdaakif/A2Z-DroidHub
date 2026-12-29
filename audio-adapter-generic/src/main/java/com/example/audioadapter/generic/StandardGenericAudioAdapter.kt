package com.example.audioadapter.generic

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandEqSupport
import com.example.audioadapter.api.BrandFeatureCapability
import com.example.audioadapter.api.BrandMatchResult
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.api.SplitBatteryStatus
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Stage 1 Standard / Unknown Brand Adapter (including ERD, generic TWS, neckbands, headphones, speakers).
 *
 * Clean-room implementation using strictly standard Android Bluetooth & SIG GATT Battery Service (0x180F)
 * specifications. Never guesses proprietary commands or reports fake values.
 */
class StandardGenericAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "standard_generic"
    override val brandName: String = "Standard Bluetooth (All / Unknown Brands)"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-generic",
        stageStatus = "Implemented (Stage 1 Common)",
        documentedModels = listOf(
            "Standard A2DP / HFP / BLE Audio headsets & speakers",
            "Unknown / local brands (including ERD) via standard Android & SIG 0x180F"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible using public Android & Bluetooth SIG specs (0x180F). No copyleft/GPL code reused."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        return BrandMatchResult(
            isMatch = true,
            matchedModelName = context.deviceName.takeIf { it.isNotBlank() },
            isConfirmedSupportedModel = false,
            matchReason = "Standard Bluetooth fallback for all & unknown brands"
        )
    }

    @SuppressLint("MissingPermission")
    override suspend fun probeTelemetry(
        androidContext: Context,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot {
        val sysBatt = probeContext.systemBatteryPercent
        val btDevice = probeContext.bluetoothDevice
        val gattBattery: Int? = if (
            sysBatt == null &&
            probeContext.hasBluetoothConnectPermission &&
            btDevice != null &&
            btDevice.type != BluetoothDevice.DEVICE_TYPE_CLASSIC
        ) {
            readStandardSigBatteryGatt(androidContext, btDevice)
        } else {
            null
        }

        val finalCombined = sysBatt ?: gattBattery
        val sourceLabel = when {
            sysBatt != null -> "Reported by Android Bluetooth"
            gattBattery != null -> "Standard BLE Battery Service (0x180F)"
            else -> "Not supported on this device"
        }

        val caps = buildSet {
            if (finalCombined != null) {
                add(BrandFeatureCapability.COMBINED_BATTERY)
            }
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = "Standard Bluetooth",
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = false,
            supportedCapabilities = caps,
            battery = SplitBatteryStatus(
                leftPercent = null,
                rightPercent = null,
                casePercent = null,
                combinedPercent = finalCombined,
                sourceLabel = sourceLabel
            ),
            ancMode = AncControlMode.UNSUPPORTED,
            supportsTransparency = false,
            eqSupport = BrandEqSupport(isSupported = false),
            findBudsSoundSupported = false,
            touchControls = emptyList(),
            firmwareReadOnlyInfo = null,
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = "Standard Bluetooth features active. Native L/R/Case battery, ANC, and touch controls require a confirmed brand adapter or companion brand app."
        )
    }

    @SuppressLint("MissingPermission")
    private suspend fun readStandardSigBatteryGatt(
        context: Context,
        device: BluetoothDevice
    ): Int? = withTimeoutOrNull(1400L) {
        suspendCancellableCoroutine { cont ->
            var activeGatt: BluetoothGatt? = null
            fun finish(value: Int?) {
                runCatching { activeGatt?.disconnect() }
                runCatching { activeGatt?.close() }
                activeGatt = null
                if (cont.isActive) cont.resume(value)
            }

            val callback = object : BluetoothGattCallback() {
                override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) {
                        finish(null)
                        return
                    }
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        val started = runCatching { gatt.discoverServices() }.getOrDefault(false)
                        if (!started) finish(null)
                    }
                }

                override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                    if (status != BluetoothGatt.GATT_SUCCESS) {
                        finish(null)
                        return
                    }
                    val batteryChar = gatt.getService(SIG_BATTERY_SERVICE_UUID)
                        ?.getCharacteristic(SIG_BATTERY_LEVEL_CHAR_UUID)
                    if (batteryChar == null) {
                        finish(null)
                        return
                    }
                    val readOk = runCatching { gatt.readCharacteristic(batteryChar) }.getOrDefault(false)
                    if (!readOk) finish(null)
                }

                override fun onCharacteristicRead(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    value: ByteArray,
                    status: Int
                ) {
                    val pct = if (status == BluetoothGatt.GATT_SUCCESS && value.isNotEmpty()) {
                        (value[0].toInt() and 0xFF).takeIf { it in 0..100 }
                    } else null
                    finish(pct)
                }

                @Deprecated("Deprecated in API 33")
                override fun onCharacteristicRead(
                    gatt: BluetoothGatt,
                    characteristic: BluetoothGattCharacteristic,
                    status: Int
                ) {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        @Suppress("DEPRECATION")
                        val bytes = characteristic.value
                        val pct = if (status == BluetoothGatt.GATT_SUCCESS && bytes != null && bytes.isNotEmpty()) {
                            (bytes[0].toInt() and 0xFF).takeIf { it in 0..100 }
                        } else null
                        finish(pct)
                    }
                }
            }

            cont.invokeOnCancellation {
                runCatching { activeGatt?.disconnect() }
                runCatching { activeGatt?.close() }
                activeGatt = null
            }

            activeGatt = runCatching {
                device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
            }.getOrNull()
            if (activeGatt == null) finish(null)
        }
    }

    companion object {
        private val SIG_BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180F-0000-1000-8000-00805F9B34FB")
        private val SIG_BATTERY_LEVEL_CHAR_UUID: UUID = UUID.fromString("00002A19-0000-1000-8000-00805F9B34FB")
    }
}
