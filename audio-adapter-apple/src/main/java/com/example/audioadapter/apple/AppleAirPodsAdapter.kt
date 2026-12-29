package com.example.audioadapter.apple

import android.content.Context
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BatteryChargingFlag
import com.example.audioadapter.api.BleBrandScanHelper
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandEqSupport
import com.example.audioadapter.api.BrandFeatureCapability
import com.example.audioadapter.api.BrandMatchResult
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.api.SplitBatteryStatus

/**
 * Clean-room Apple AirPods & Beats BLE Proximity Pairing Adapter.
 *
 * Parses the documented Apple Manufacturer Specific Data payload (`0x004C`, type `0x07` Proximity
 * Pairing) to decode Left, Right, and Charging Case 4-bit battery nibbles (`0..10` -> `0..100%`,
 * `0xF` -> unreported), charging bits, flip bit (`0x20`), and 16-bit Model ID.
 *
 * License note: Written cleanly from documented Apple Continuity `0x004C` BLE format;
 * zero code copied from `OpenPods` or `LibrePods` (GPL-3.0). Never fakes unsupported L2CAP ANC writes.
 */
class AppleAirPodsAdapter : BrandAudioAdapter {

    override val adapterId: String = "apple_airpods_ble"
    override val brandName: String = "Apple AirPods / Beats"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-apple",
        stageStatus = "Implemented (Stage 4 Apple BLE 0x004C)",
        documentedModels = listOf(
            "AirPods (1st / 2nd / 3rd / 4th Gen & AirPods 4 ANC)",
            "AirPods Pro (1st / 2nd Lightning & USB-C / 3rd Gen)",
            "AirPods Max (Lightning / USB-C) & Beats Studio Buds / Fit Pro"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible Apple BLE 0x004C parser; zero code copied from OpenPods or LibrePods (GPL-3.0)."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        val lower = context.deviceName.lowercase()
        val hasAppleCid = APPLE_COMPANY_ID in context.vendorCompanyIds
        val kw = APPLE_NAME_KEYWORDS.firstOrNull { lower.contains(it) }
        val isMatch = hasAppleCid || kw != null
        return BrandMatchResult(
            isMatch = isMatch,
            matchedModelName = if (isMatch) context.deviceName else null,
            isConfirmedSupportedModel = false,
            matchReason = when {
                hasAppleCid -> "Matched Apple BLE Company ID 0x004C"
                kw != null -> "Matched AirPods / Beats keyword ($kw)"
                else -> ""
            }
        )
    }

    override suspend fun probeTelemetry(
        androidContext: Context,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot {
        val sysBatt = probeContext.systemBatteryPercent
        val hasScanPerm = BleBrandScanHelper.hasScanPermission(androidContext)

        val packetMatch = if (hasScanPerm) {
            BleBrandScanHelper.scanManufacturerPacket(
                context = androidContext,
                companyId = APPLE_COMPANY_ID,
                timeoutMs = 1400L
            ) { data, _ ->
                data.size >= 15 && (data[0].toInt() and 0xFF) == 0x07 && (data[1].toInt() and 0xFF) >= 0x13
            }
        } else {
            null
        }

        val decoded = packetMatch?.first?.let { decodeProximityPairing(it) }
        if (decoded == null) {
            val caps = buildSet {
                if (sysBatt != null) add(BrandFeatureCapability.COMBINED_BATTERY)
                add(BrandFeatureCapability.CONNECT_POPUP)
            }
            val reason = if (!hasScanPerm) {
                "Open Find device / grant Nearby Devices (BLE Scan) permission to read AirPods Left, Right & Case BLE broadcasts."
            } else {
                "No AirPods 0x004C BLE battery beacon detected right now (open the charging case briefly to broadcast L/R/Case levels)."
            }
            return BrandTelemetrySnapshot(
                adapterId = adapterId,
                brandDisplayName = "Apple AirPods",
                matchedModelName = probeContext.deviceName,
                isConfirmedModel = false,
                supportedCapabilities = caps,
                battery = SplitBatteryStatus(
                    combinedPercent = sysBatt,
                    sourceLabel = if (sysBatt != null) "Reported by Android Bluetooth" else "Not supported on this device"
                ),
                ancMode = AncControlMode.UNSUPPORTED,
                supportsTransparency = false,
                eqSupport = BrandEqSupport(isSupported = false),
                findBudsSoundSupported = false,
                protocolLicenseNote = descriptor.licenseNote,
                statusNote = reason
            )
        }

        val splitBattery = SplitBatteryStatus(
            leftPercent = decoded.leftPercent,
            rightPercent = decoded.rightPercent,
            casePercent = decoded.casePercent,
            combinedPercent = sysBatt ?: listOfNotNull(decoded.leftPercent, decoded.rightPercent).averageOrNull(),
            leftCharging = decoded.leftCharging,
            rightCharging = decoded.rightCharging,
            caseCharging = decoded.caseCharging,
            sourceLabel = "Apple BLE Proximity Pairing (0x004C · 10% steps)"
        )

        val caps = buildSet {
            if (splitBattery.hasSplitValues) add(BrandFeatureCapability.LEFT_RIGHT_CASE_BATTERY)
            if (splitBattery.combinedPercent != null) add(BrandFeatureCapability.COMBINED_BATTERY)
            add(BrandFeatureCapability.CONNECT_POPUP)
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = decoded.modelName,
            matchedModelName = decoded.modelName,
            isConfirmedModel = true,
            supportedCapabilities = caps,
            battery = splitBattery,
            ancMode = AncControlMode.UNSUPPORTED,
            supportsTransparency = false,
            eqSupport = BrandEqSupport(isSupported = false),
            findBudsSoundSupported = false,
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = "Verified Apple BLE 0x004C battery telemetry (${decoded.modelName}). Proprietary AAP ANC/Touch commands are omitted without rooted/verified L2CAP channel."
        )
    }

    private data class DecodedAirPodsPacket(
        val modelName: String,
        val leftPercent: Int?,
        val rightPercent: Int?,
        val casePercent: Int?,
        val leftCharging: BatteryChargingFlag,
        val rightCharging: BatteryChargingFlag,
        val caseCharging: BatteryChargingFlag
    )

    private fun decodeProximityPairing(data: ByteArray): DecodedAirPodsPacket? {
        if (data.size < 8) return null
        val modelWord = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
        val modelName = MODEL_NAMES[modelWord] ?: "Apple AirPods / Beats (0x${modelWord.toString(16).uppercase()})"

        val statusFlags = data[5].toInt() and 0xFF
        val flipped = (statusFlags and 0x20) != 0

        val lrByte = data[6].toInt() and 0xFF
        val highNibble = (lrByte ushr 4) and 0x0F
        val lowNibble = lrByte and 0x0F

        val leftRaw = if (flipped) lowNibble else highNibble
        val rightRaw = if (flipped) highNibble else lowNibble

        val caseByte = data[7].toInt() and 0xFF
        val chargeFlags = (caseByte ushr 4) and 0x0F
        val caseRaw = caseByte and 0x0F

        val leftChargingBit = if (flipped) 0x02 else 0x01
        val rightChargingBit = if (flipped) 0x01 else 0x02

        return DecodedAirPodsPacket(
            modelName = modelName,
            leftPercent = nibbleToPercent(leftRaw),
            rightPercent = nibbleToPercent(rightRaw),
            casePercent = nibbleToPercent(caseRaw),
            leftCharging = if (leftRaw == 0x0F) BatteryChargingFlag.UNKNOWN
            else if ((chargeFlags and leftChargingBit) != 0) BatteryChargingFlag.CHARGING
            else BatteryChargingFlag.NOT_CHARGING,
            rightCharging = if (rightRaw == 0x0F) BatteryChargingFlag.UNKNOWN
            else if ((chargeFlags and rightChargingBit) != 0) BatteryChargingFlag.CHARGING
            else BatteryChargingFlag.NOT_CHARGING,
            caseCharging = if (caseRaw == 0x0F) BatteryChargingFlag.UNKNOWN
            else if ((chargeFlags and 0x04) != 0) BatteryChargingFlag.CHARGING
            else BatteryChargingFlag.NOT_CHARGING
        )
    }

    private fun nibbleToPercent(nibble: Int): Int? {
        return when (nibble) {
            in 0..10 -> (nibble * 10).coerceIn(0, 100)
            else -> null
        }
    }

    private fun List<Int>.averageOrNull(): Int? = if (isEmpty()) null else (sum() / size)

    companion object {
        const val APPLE_COMPANY_ID = 0x004C
        const val APPLE_AAP_SDP_UUID = "74EC2172-0BAD-4D01-8F77-997B2BE0722A"

        private val MODEL_NAMES = mapOf(
            0x0220 to "AirPods (1st Gen)",
            0x0F20 to "AirPods (2nd Gen)",
            0x1320 to "AirPods (3rd Gen)",
            0x1920 to "AirPods (4th Gen)",
            0x1B20 to "AirPods 4 (ANC)",
            0x0E20 to "AirPods Pro (1st Gen)",
            0x1420 to "AirPods Pro (2nd Gen)",
            0x2420 to "AirPods Pro 2 (USB-C)",
            0x2720 to "AirPods Pro (3rd Gen)",
            0x0A20 to "AirPods Max",
            0x1F20 to "AirPods Max (USB-C)",
            0x0320 to "Powerbeats 3",
            0x0B20 to "Powerbeats Pro",
            0x1120 to "Beats Studio Buds",
            0x1220 to "Beats Fit Pro",
            0x1620 to "Beats Studio Buds+"
        )

        private val APPLE_NAME_KEYWORDS = listOf(
            "airpods", "powerbeats", "beats fit pro", "beats studio buds"
        )
    }
}
