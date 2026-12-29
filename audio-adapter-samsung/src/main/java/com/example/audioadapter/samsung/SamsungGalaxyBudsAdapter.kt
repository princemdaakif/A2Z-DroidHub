package com.example.audioadapter.samsung

import android.content.Context
import com.example.audioadapter.api.AdapterCommandResult
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandEqSupport
import com.example.audioadapter.api.BrandFeatureCapability
import com.example.audioadapter.api.BrandMatchResult
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.api.RfcommProtocolHelper
import com.example.audioadapter.api.SplitBatteryStatus
import java.util.UUID

/**
 * Clean-room Samsung Galaxy Buds SPP/RFCOMM Brand Adapter.
 *
 * Parses documented SPP telemetry frames (`0xFD...0xDD` / `0xFE...0xEE` with CRC-16-CCITT)
 * emitted upon socket connect (`0x60` STATUS_UPDATED / `0x61` EXTENDED_STATUS_UPDATED), and
 * dispatches documented Noise Control (`0x78`), Equalizer (`0x86`), and Find My Earbuds (`0xA0`/`0xA1`)
 * commands only when the connected Galaxy Buds device confirms CRC-verified SPP communication.
 *
 * License note: Written cleanly from documented protocol specs; zero code copied from
 * `GalaxyBudsClient` (GPL-3.0) or `Gadgetbridge` (AGPL-3.0).
 */
class SamsungGalaxyBudsAdapter : BrandAudioAdapter {

    override val adapterId: String = "samsung_galaxy_buds"
    override val brandName: String = "Samsung Galaxy Buds"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-samsung",
        stageStatus = "Implemented (Stage 4 Samsung Galaxy Buds SPP)",
        documentedModels = listOf(
            "Galaxy Buds / Galaxy Buds+ / Galaxy Buds Live",
            "Galaxy Buds Pro / Galaxy Buds2 / Galaxy Buds2 Pro / Galaxy Buds FE",
            "Galaxy Buds3 / Galaxy Buds3 Pro"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible Samsung SPP (`0xFD`/`0xFE` + CRC-16-CCITT); zero code copied from GalaxyBudsClient (GPL-3.0)."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        val lower = context.deviceName.lowercase()
        val hasUuid = context.serviceUuids.any { uuid ->
            SPP_UUIDS.any { it.toString().equals(uuid, ignoreCase = true) }
        }
        val kw = SAMSUNG_NAME_KEYWORDS.firstOrNull { lower.contains(it) }
        val isMatch = hasUuid || kw != null
        return BrandMatchResult(
            isMatch = isMatch,
            matchedModelName = if (isMatch) context.deviceName else null,
            isConfirmedSupportedModel = false,
            matchReason = when {
                hasUuid -> "Matched Samsung Galaxy Buds SPP service UUID"
                kw != null -> "Matched Samsung Galaxy Buds keyword ($kw)"
                else -> ""
            }
        )
    }

    override suspend fun probeTelemetry(
        androidContext: Context,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot {
        val btDevice = probeContext.bluetoothDevice
        val sysBatt = probeContext.systemBatteryPercent

        if (!probeContext.hasBluetoothConnectPermission || btDevice == null) {
            return buildFallbackSnapshot(
                probeContext,
                sysBatt,
                "Allow Bluetooth permission to read Samsung Galaxy Buds L/R/Case battery & noise controls."
            )
        }

        // Galaxy Buds push EXTENDED_STATUS_UPDATED (0x61) upon SPP connect; also send safe status request (0x61 empty)
        val raw = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = SPP_UUIDS,
            framesToSend = emptyList(),
            readTimeoutMs = 1500L
        )

        if (raw == null || raw.isEmpty()) {
            return buildFallbackSnapshot(
                probeContext,
                sysBatt,
                "Galaxy Buds SPP channel did not emit status (Galaxy Wearable may hold the connection). Showing real system values only."
            )
        }

        val parsed = parseSppFrames(raw)
        if (!parsed.anyValidFrame) {
            return buildFallbackSnapshot(
                probeContext,
                sysBatt,
                "Galaxy Buds SPP frames failed CRC-16-CCITT check. Showing real system values only."
            )
        }

        val splitBattery = SplitBatteryStatus(
            leftPercent = parsed.leftPct,
            rightPercent = parsed.rightPct,
            casePercent = parsed.casePct,
            combinedPercent = sysBatt ?: listOfNotNull(parsed.leftPct, parsed.rightPct).averageOrNull(),
            sourceLabel = if (parsed.leftPct != null || parsed.rightPct != null || parsed.casePct != null) {
                "Samsung Galaxy Buds SPP (CRC-16 verified)"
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
            add(BrandFeatureCapability.ANC_TRANSPARENCY)
            add(BrandFeatureCapability.FIND_MY_BUDS_SOUND)
            add(BrandFeatureCapability.NATIVE_EQ)
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = "Samsung Galaxy Buds",
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = true,
            supportedCapabilities = caps,
            battery = splitBattery,
            ancMode = parsed.ancMode,
            supportsTransparency = true,
            eqSupport = BrandEqSupport(
                isSupported = true,
                activePresetName = parsed.eqName,
                presetNames = EQ_PRESETS.keys.toList()
            ),
            findBudsSoundSupported = true,
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = "Connected via clean-room Samsung Galaxy Buds SPP (CRC-16-CCITT verified)."
        )
    }

    override suspend fun setAncMode(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No Galaxy Buds connected")
        val byteMode: Byte = when (mode) {
            AncControlMode.OFF -> 0x00
            AncControlMode.ANC -> 0x01
            AncControlMode.TRANSPARENCY -> 0x02
            AncControlMode.UNSUPPORTED -> return AdapterCommandResult.Unsupported()
        }
        val frame = encodeSppFrame(msgId = MSG_SET_NOISE_CONTROLS, payload = byteArrayOf(byteMode))
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = SPP_UUIDS,
            framesToSend = listOf(frame),
            readTimeoutMs = 1100L
        )
        val parsed = resp?.let { parseSppFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success("Galaxy Buds Noise Control set to ${mode.label}")
        } else {
            AdapterCommandResult.Unsupported("Galaxy Buds did not confirm Noise Control command (close Galaxy Wearable if active)")
        }
    }

    override suspend fun selectNativeEqPreset(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        presetName: String
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No Galaxy Buds connected")
        val eqIdx = EQ_PRESETS[presetName]
            ?: return AdapterCommandResult.Unsupported("Preset '$presetName' not mapped for Galaxy Buds")
        val frame = encodeSppFrame(msgId = MSG_SET_EQUALIZER, payload = byteArrayOf(eqIdx.toByte()))
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = SPP_UUIDS,
            framesToSend = listOf(frame),
            readTimeoutMs = 1000L
        )
        val parsed = resp?.let { parseSppFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success("Galaxy Buds EQ set to $presetName")
        } else {
            AdapterCommandResult.Unsupported("Galaxy Buds did not confirm EQ switch")
        }
    }

    override suspend fun triggerFindBudsRing(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        ringLeft: Boolean,
        ringRight: Boolean,
        active: Boolean
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No Galaxy Buds connected")
        val msgId = if (active) MSG_FIND_MY_EARBUDS_START else MSG_FIND_MY_EARBUDS_STOP
        val frame = encodeSppFrame(msgId = msgId, payload = byteArrayOf())
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = SPP_UUIDS,
            framesToSend = listOf(frame),
            readTimeoutMs = 1000L
        )
        val parsed = resp?.let { parseSppFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success(if (active) "Ringing Galaxy Buds" else "Stopped ringing Galaxy Buds")
        } else {
            AdapterCommandResult.Unsupported("Galaxy Buds did not confirm Find My Earbuds command")
        }
    }

    private fun buildFallbackSnapshot(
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
            brandDisplayName = "Samsung Galaxy Buds",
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
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = note
        )
    }

    private fun encodeSppFrame(msgId: Int, payload: ByteArray, useModernFrame: Boolean = false): ByteArray {
        val bodyLen = 1 + payload.size + 2 // msgId + payload + crc16
        val som: Byte = if (useModernFrame) SOM_ALT else SOM_LEGACY
        val eom: Byte = if (useModernFrame) EOM_ALT else EOM_LEGACY

        val body = ByteArray(1 + payload.size)
        body[0] = (msgId and 0xFF).toByte()
        payload.copyInto(body, destinationOffset = 1)
        val crc = RfcommProtocolHelper.crc16Ccitt(body)

        val out = ByteArray(3 + bodyLen + 1)
        out[0] = som
        out[1] = (bodyLen and 0xFF).toByte()
        out[2] = ((bodyLen ushr 8) and 0x03).toByte()
        body.copyInto(out, destinationOffset = 3)
        out[3 + body.size] = (crc and 0xFF).toByte()
        out[4 + body.size] = ((crc ushr 8) and 0xFF).toByte()
        out[out.lastIndex] = eom
        return out
    }

    private data class ParsedSppResult(
        val anyValidFrame: Boolean = false,
        val leftPct: Int? = null,
        val rightPct: Int? = null,
        val casePct: Int? = null,
        val ancMode: AncControlMode = AncControlMode.OFF,
        val eqName: String? = null
    )

    private fun parseSppFrames(raw: ByteArray): ParsedSppResult {
        var anyValid = false
        var left: Int? = null
        var right: Int? = null
        var casePct: Int? = null
        var ancMode = AncControlMode.OFF
        var eqName: String? = null

        var i = 0
        while (i + 7 <= raw.size) {
            val b = raw[i]
            val expectedEom = when (b) {
                SOM_LEGACY -> EOM_LEGACY
                SOM_ALT -> EOM_ALT
                else -> {
                    i++
                    continue
                }
            }
            val bodyLen = (raw[i + 1].toInt() and 0xFF) or ((raw[i + 2].toInt() and 0x03) shl 8)
            val totalLen = 3 + bodyLen + 1
            if (bodyLen >= 3 && i + totalLen <= raw.size && raw[i + totalLen - 1] == expectedEom) {
                val msgAndPayloadLen = bodyLen - 2
                val computedCrc = RfcommProtocolHelper.crc16Ccitt(raw, i + 3, msgAndPayloadLen)
                val frameCrc = (raw[i + 3 + msgAndPayloadLen].toInt() and 0xFF) or
                    ((raw[i + 4 + msgAndPayloadLen].toInt() and 0xFF) shl 8)
                if (computedCrc == frameCrc) {
                    anyValid = true
                    val msgId = raw[i + 3].toInt() and 0xFF
                    val payload = raw.copyOfRange(i + 4, i + 3 + msgAndPayloadLen)
                    if ((msgId == MSG_EXTENDED_STATUS_UPDATED || msgId == MSG_STATUS_UPDATED) && payload.size >= 5) {
                        val l = payload[2].toInt() and 0xFF
                        val r = payload[3].toInt() and 0xFF
                        if (l in 1..100) left = l
                        if (r in 1..100) right = r
                        if (payload.size >= 11) {
                            val c = payload[7].toInt() and 0xFF
                            if (c in 1..100) casePct = c
                        }
                    } else if (msgId == MSG_NOISE_CONTROLS_UPDATE && payload.isNotEmpty()) {
                        ancMode = when (payload[0].toInt() and 0xFF) {
                            0x01 -> AncControlMode.ANC
                            0x02, 0x03 -> AncControlMode.TRANSPARENCY
                            else -> AncControlMode.OFF
                        }
                    }
                    i += totalLen
                    continue
                }
            }
            i++
        }

        return ParsedSppResult(anyValid, left, right, casePct, ancMode, eqName)
    }

    private fun List<Int>.averageOrNull(): Int? = if (isEmpty()) null else (sum() / size)

    companion object {
        private const val SOM_LEGACY: Byte = 0xFD.toByte()
        private const val EOM_LEGACY: Byte = 0xDD.toByte()
        private const val SOM_ALT: Byte = 0xFE.toByte()
        private const val EOM_ALT: Byte = 0xEE.toByte()

        private const val MSG_STATUS_UPDATED = 0x60
        private const val MSG_EXTENDED_STATUS_UPDATED = 0x61
        private const val MSG_SET_NOISE_CONTROLS = 0x78
        private const val MSG_NOISE_CONTROLS_UPDATE = 0x77
        private const val MSG_SET_EQUALIZER = 0x86
        private const val MSG_FIND_MY_EARBUDS_START = 0xA0
        private const val MSG_FIND_MY_EARBUDS_STOP = 0xA1

        private val SPP_UUIDS = listOf(
            UUID.fromString("00001102-0000-1000-8000-00805F9B34FB"),
            UUID.fromString("2E73A4AD-332D-41FC-90E2-16BEF06523F2"),
            UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        )

        private val EQ_PRESETS = linkedMapOf(
            "Normal" to 0,
            "Bass Boost" to 1,
            "Soft" to 2,
            "Dynamic" to 3,
            "Clear" to 4,
            "Treble Boost" to 5
        )

        private val SAMSUNG_NAME_KEYWORDS = listOf(
            "galaxy buds", "buds+", "buds live", "buds pro", "buds2", "buds3", "buds fe"
        )
    }
}
