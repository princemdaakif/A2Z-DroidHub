package com.example.audioadapter.api

import android.bluetooth.BluetoothDevice
import android.content.Context
import java.util.UUID

/**
 * Clean-room OPO BLE GATT protocol client (`0000079A-D102-11E1-9B23-00025B00A5A5`) shared by the
 * separate `:audio-adapter-oneplus`, `:audio-adapter-oppo`, and `:audio-adapter-realme` modules.
 *
 * License note: Written cleanly from documented `0000079a` / `0xAA` wire packet structure; zero code
 * copied from `QuickBuds` (GPL-3.0). Only reports confirmed GATT notification responses.
 */
object OpoGattProtocolHelper {

    val SERVICE_OPO_UUID: UUID = UUID.fromString("0000079A-D102-11E1-9B23-00025B00A5A5")
    val WRITE_OPO_UUID: UUID = UUID.fromString("0100079A-D102-11E1-9B23-00025B00A5A5")
    val NOTIFY_OPO_UUID: UUID = UUID.fromString("0200079A-D102-11E1-9B23-00025B00A5A5")

    // Documented OPO v1 AA-framed Hello + Battery (cat 0x06) + ANC (cat 0x04) query packets
    private val HELLO_PACKET = byteArrayOf(
        0xAA.toByte(), 0x07, 0x00, 0x00, 0x00, 0x01, 0x23, 0x00, 0x00, 0x12
    )
    private val QUERY_BATTERY_PACKET = byteArrayOf(
        0xAA.toByte(), 0x04, 0x00, 0x00, 0x06, 0x01, 0x01, 0x00
    )
    private val QUERY_ANC_PACKET = byteArrayOf(
        0xAA.toByte(), 0x04, 0x00, 0x00, 0x04, 0x01, 0x02, 0x00
    )

    suspend fun probeOpoTelemetry(
        context: Context,
        brandDisplayName: String,
        adapterId: String,
        licenseNote: String,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot {
        val btDevice = probeContext.bluetoothDevice
        val sysBatt = probeContext.systemBatteryPercent

        if (!probeContext.hasBluetoothConnectPermission || btDevice == null ||
            btDevice.type == BluetoothDevice.DEVICE_TYPE_CLASSIC
        ) {
            return fallbackSnapshot(
                adapterId = adapterId,
                brandDisplayName = brandDisplayName,
                licenseNote = licenseNote,
                probeContext = probeContext,
                combinedBattery = sysBatt,
                note = "Using standard Android Bluetooth info (connect over BLE/LE or grant Bluetooth permission to check OPO GATT service 0x079A)."
            )
        }

        val response = BleBrandScanHelper.gattExchange(
            context = context,
            device = btDevice,
            serviceUuid = SERVICE_OPO_UUID,
            writeCharUuid = WRITE_OPO_UUID,
            notifyCharUuid = NOTIFY_OPO_UUID,
            packets = listOf(HELLO_PACKET, QUERY_BATTERY_PACKET, QUERY_ANC_PACKET),
            timeoutMs = 1750L
        ) { bytes ->
            bytes.size >= 8 && bytes[0] == 0xAA.toByte()
        }

        if (response == null) {
            return fallbackSnapshot(
                adapterId = adapterId,
                brandDisplayName = brandDisplayName,
                licenseNote = licenseNote,
                probeContext = probeContext,
                combinedBattery = sysBatt,
                note = "$brandDisplayName did not expose documented OPO BLE service 0x079A. Showing real system values only; use HeyMelody / realme Link for proprietary controls."
            )
        }

        var leftPct: Int? = null
        var rightPct: Int? = null
        var casePct: Int? = null
        var ancMode = AncControlMode.UNSUPPORTED

        val cat = response.getOrNull(4)?.toInt()?.and(0xFF)
        if (cat == 0x06 && response.size >= 11) {
            val l = response[8].toInt() and 0x7F
            val r = response[9].toInt() and 0x7F
            val c = response[10].toInt() and 0x7F
            if (l in 0..100 && response[8] != 0xFF.toByte()) leftPct = l
            if (r in 0..100 && response[9] != 0xFF.toByte()) rightPct = r
            if (c in 0..100 && response[10] != 0xFF.toByte()) casePct = c
        } else if (cat == 0x04 && response.size >= 9) {
            ancMode = when (response[8].toInt() and 0xFF) {
                0x01, 0x02, 0x03 -> AncControlMode.ANC
                0x04, 0x05 -> AncControlMode.TRANSPARENCY
                0x00 -> AncControlMode.OFF
                else -> AncControlMode.OFF
            }
        }

        val splitBattery = SplitBatteryStatus(
            leftPercent = leftPct,
            rightPercent = rightPct,
            casePercent = casePct,
            combinedPercent = sysBatt ?: listOfNotNull(leftPct, rightPct).takeIf { it.isNotEmpty() }?.let { it.sum() / it.size },
            sourceLabel = if (leftPct != null || rightPct != null || casePct != null) {
                "$brandDisplayName OPO BLE GATT (0x079A)"
            } else if (sysBatt != null) {
                "Reported by Android Bluetooth"
            } else {
                "Not supported on this device"
            }
        )

        val caps = buildSet {
            if (splitBattery.hasSplitValues) add(BrandFeatureCapability.LEFT_RIGHT_CASE_BATTERY)
            if (splitBattery.combinedPercent != null) add(BrandFeatureCapability.COMBINED_BATTERY)
            add(BrandFeatureCapability.CONNECT_POPUP)
            if (ancMode != AncControlMode.UNSUPPORTED) add(BrandFeatureCapability.ANC_TRANSPARENCY)
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = brandDisplayName,
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = true,
            supportedCapabilities = caps,
            battery = splitBattery,
            ancMode = ancMode,
            supportsTransparency = ancMode != AncControlMode.UNSUPPORTED,
            eqSupport = BrandEqSupport(isSupported = false),
            findBudsSoundSupported = false,
            protocolLicenseNote = licenseNote,
            statusNote = "Verified $brandDisplayName OPO BLE GATT service 0x079A."
        )
    }

    suspend fun setOpoAncMode(
        context: Context,
        brandDisplayName: String,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No $brandDisplayName device connected")
        if (!probeContext.hasBluetoothConnectPermission) {
            return AdapterCommandResult.Error("Bluetooth Connect permission required")
        }
        val modeByte: Byte = when (mode) {
            AncControlMode.OFF -> 0x00
            AncControlMode.ANC -> 0x01
            AncControlMode.TRANSPARENCY -> 0x04
            AncControlMode.UNSUPPORTED -> return AdapterCommandResult.Unsupported()
        }
        val setAncPacket = byteArrayOf(
            0xAA.toByte(), 0x05, 0x00, 0x00, 0x04, 0x02, 0x03, 0x00, modeByte
        )
        val resp = BleBrandScanHelper.gattExchange(
            context = context,
            device = btDevice,
            serviceUuid = SERVICE_OPO_UUID,
            writeCharUuid = WRITE_OPO_UUID,
            notifyCharUuid = NOTIFY_OPO_UUID,
            packets = listOf(HELLO_PACKET, setAncPacket),
            timeoutMs = 1500L
        ) { it.isNotEmpty() && it[0] == 0xAA.toByte() }

        return if (resp != null) {
            AdapterCommandResult.Success("$brandDisplayName Noise Control set to ${mode.label}")
        } else {
            AdapterCommandResult.Unsupported("$brandDisplayName did not expose writable OPO 0x079A ANC service (use HeyMelody / realme Link)")
        }
    }

    private fun fallbackSnapshot(
        adapterId: String,
        brandDisplayName: String,
        licenseNote: String,
        probeContext: AdapterProbeContext,
        combinedBattery: Int?,
        note: String
    ): BrandTelemetrySnapshot {
        val caps = buildSet {
            if (combinedBattery != null) add(BrandFeatureCapability.COMBINED_BATTERY)
            add(BrandFeatureCapability.CONNECT_POPUP)
        }
        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = brandDisplayName,
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = false,
            supportedCapabilities = caps,
            battery = SplitBatteryStatus(
                combinedPercent = combinedBattery,
                sourceLabel = if (combinedBattery != null) "Reported by Android Bluetooth" else "Not supported on this device"
            ),
            ancMode = AncControlMode.UNSUPPORTED,
            supportsTransparency = false,
            eqSupport = BrandEqSupport(isSupported = false),
            findBudsSoundSupported = false,
            protocolLicenseNote = licenseNote,
            statusNote = note
        )
    }
}
