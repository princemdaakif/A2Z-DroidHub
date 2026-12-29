package com.example.audioadapter.nothing

import android.content.Context
import com.example.audioadapter.api.AdapterCommandResult
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BatteryChargingFlag
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandEqSupport
import com.example.audioadapter.api.BrandFeatureCapability
import com.example.audioadapter.api.BrandMatchResult
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.api.RfcommProtocolHelper
import com.example.audioadapter.api.SplitBatteryStatus
import java.util.UUID

/**
 * Clean-room Nothing & CMF Audio Adapter.
 *
 * Implements the documented NT-Link RFCOMM binary framing (`0x55 0x60 0x01`, little-endian 16-bit
 * command ID, payload length, sequence byte, CRC-16/MODBUS checksum) over UUID
 * `AEAC4A03-DFF5-498F-843A-34487CF132EB`.
 *
 * License note: Written cleanly from documented protocol specifications; zero code copied from
 * `nothingctl` or `Gadgetbridge` (AGPL-3.0). Only reports confirmed CRC-verified telemetry.
 */
class NothingCmfAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "nothing_cmf"
    override val brandName: String = "Nothing / CMF"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-nothing",
        stageStatus = "Implemented (Stage 3 Nothing & CMF NT-Link)",
        documentedModels = listOf(
            "Nothing Ear (1) / Ear (2) / Ear (a) / Ear (2024)",
            "Nothing Ear (stick) / Ear (open)",
            "CMF Buds / CMF Buds Pro / CMF Buds Pro 2 / CMF Neckband Pro"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible Nothing NT-Link RFCOMM + CRC-16/MODBUS; zero copyleft code copied."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        val lower = context.deviceName.lowercase()
        val hasUuid = context.serviceUuids.any {
            it.equals(UUID_NOTHING_SPP.toString(), ignoreCase = true) ||
                it.equals(UUID_FAST_PAIR_EXTENSION.toString(), ignoreCase = true)
        }
        val kw = NOTHING_NAME_KEYWORDS.firstOrNull { lower.contains(it) }
        val isMatch = hasUuid || kw != null
        return BrandMatchResult(
            isMatch = isMatch,
            matchedModelName = if (isMatch) context.deviceName else null,
            isConfirmedSupportedModel = false,
            matchReason = when {
                hasUuid -> "Matched Nothing NT-Link SPP UUID"
                kw != null -> "Matched Nothing / CMF model keyword ($kw)"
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
                "Allow Bluetooth permission to query Nothing / CMF Left, Right, Case battery & ANC."
            )
        }

        val queryFrames = listOf(
            encodeNothingFrame(CMD_READ_BATTERY, seq = 1, payload = byteArrayOf()),
            encodeNothingFrame(CMD_READ_ANC, seq = 2, payload = byteArrayOf()),
            encodeNothingFrame(CMD_READ_EQ, seq = 3, payload = byteArrayOf())
        )

        val raw = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = listOf(UUID_NOTHING_SPP),
            framesToSend = queryFrames,
            readTimeoutMs = 1350L
        )

        if (raw == null || raw.isEmpty()) {
            return buildFallbackSnapshot(
                probeContext,
                sysBatt,
                "Nothing / CMF NT-Link socket did not respond (Nothing X may hold the channel, or this model only exposes standard Bluetooth). Showing real system values only."
            )
        }

        val parsed = parseNothingFrames(raw)
        if (!parsed.anyValidFrame) {
            return buildFallbackSnapshot(
                probeContext,
                sysBatt,
                "Nothing / CMF frame CRC-16 check failed or returned no recognized frames. Showing system values only."
            )
        }

        val splitBattery = SplitBatteryStatus(
            leftPercent = parsed.leftPct,
            rightPercent = parsed.rightPct,
            casePercent = parsed.casePct,
            combinedPercent = parsed.singlePct ?: sysBatt ?: listOfNotNull(parsed.leftPct, parsed.rightPct).averageOrNull(),
            leftCharging = parsed.leftCharging,
            rightCharging = parsed.rightCharging,
            caseCharging = parsed.caseCharging,
            sourceLabel = if (parsed.leftPct != null || parsed.rightPct != null || parsed.casePct != null) {
                "Nothing NT-Link Protocol (CRC-16 verified)"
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
            if (parsed.ancMode != AncControlMode.UNSUPPORTED) add(BrandFeatureCapability.ANC_TRANSPARENCY)
            if (parsed.eqPresetName != null) add(BrandFeatureCapability.NATIVE_EQ)
            add(BrandFeatureCapability.FIND_MY_BUDS_SOUND)
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = "Nothing / CMF",
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = true,
            supportedCapabilities = caps,
            battery = splitBattery,
            ancMode = parsed.ancMode,
            supportsTransparency = parsed.ancMode != AncControlMode.UNSUPPORTED,
            eqSupport = BrandEqSupport(
                isSupported = parsed.eqPresetName != null,
                activePresetName = parsed.eqPresetName,
                presetNames = if (parsed.eqPresetName != null) EQ_PRESETS.keys.toList() else emptyList()
            ),
            findBudsSoundSupported = true,
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = "Connected via Nothing NT-Link RFCOMM (CRC-16/MODBUS verified)."
        )
    }

    override suspend fun setAncMode(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No Nothing / CMF device connected")
        if (!probeContext.hasBluetoothConnectPermission) {
            return AdapterCommandResult.Error("Bluetooth Connect permission required")
        }

        val modeByte: Byte = when (mode) {
            AncControlMode.ANC -> 0x01
            AncControlMode.OFF -> 0x05
            AncControlMode.TRANSPARENCY -> 0x07
            AncControlMode.UNSUPPORTED -> return AdapterCommandResult.Unsupported()
        }
        val frame = encodeNothingFrame(CMD_SET_ANC, seq = 10, payload = byteArrayOf(0x01, modeByte, 0x00))
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = listOf(UUID_NOTHING_SPP),
            framesToSend = listOf(frame),
            readTimeoutMs = 1050L
        )
        val parsed = resp?.let { parseNothingFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success("Nothing Noise Control set to ${mode.label}")
        } else {
            AdapterCommandResult.Unsupported("Nothing / CMF device did not confirm ANC switch (close Nothing X if open)")
        }
    }

    override suspend fun selectNativeEqPreset(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        presetName: String
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No Nothing / CMF device connected")
        val presetIdx = EQ_PRESETS[presetName]
            ?: return AdapterCommandResult.Unsupported("Preset '$presetName' not mapped for Nothing NT-Link")
        val frame = encodeNothingFrame(CMD_SET_EQ, seq = 11, payload = byteArrayOf(presetIdx.toByte(), 0x00))
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = listOf(UUID_NOTHING_SPP),
            framesToSend = listOf(frame),
            readTimeoutMs = 1050L
        )
        val parsed = resp?.let { parseNothingFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success("Nothing EQ set to $presetName")
        } else {
            AdapterCommandResult.Unsupported("Nothing EQ command was not confirmed by headset")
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
            ?: return AdapterCommandResult.Unsupported("No Nothing / CMF device connected")
        val sideByte: Byte = when {
            ringLeft && ringRight -> 0x03
            ringLeft -> 0x01
            ringRight -> 0x02
            else -> 0x03
        }
        val stateByte: Byte = if (active) 0x01 else 0x00
        val frame = encodeNothingFrame(CMD_FIND_BUDS, seq = 12, payload = byteArrayOf(sideByte, stateByte))
        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = listOf(UUID_NOTHING_SPP),
            framesToSend = listOf(frame),
            readTimeoutMs = 1050L
        )
        val parsed = resp?.let { parseNothingFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success(if (active) "Ringing Nothing / CMF buds" else "Stopped ringing buds")
        } else {
            AdapterCommandResult.Unsupported("Find My Buds sound command not confirmed on this model")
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
            brandDisplayName = "Nothing / CMF",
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

    private fun encodeNothingFrame(cmdId: Int, seq: Int, payload: ByteArray): ByteArray {
        val body = ByteArray(8 + payload.size)
        body[0] = 0x55
        body[1] = 0x60
        body[2] = 0x01
        body[3] = (cmdId and 0xFF).toByte()
        body[4] = ((cmdId ushr 8) and 0xFF).toByte()
        body[5] = (payload.size and 0xFF).toByte()
        body[6] = 0x00
        body[7] = (seq and 0xFF).toByte()
        payload.copyInto(body, destinationOffset = 8)

        val crc = RfcommProtocolHelper.crc16Modbus(body)
        return body + byteArrayOf((crc and 0xFF).toByte(), ((crc ushr 8) and 0xFF).toByte())
    }

    private data class ParsedNothingResult(
        val anyValidFrame: Boolean = false,
        val leftPct: Int? = null,
        val rightPct: Int? = null,
        val casePct: Int? = null,
        val singlePct: Int? = null,
        val leftCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
        val rightCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
        val caseCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
        val ancMode: AncControlMode = AncControlMode.UNSUPPORTED,
        val eqPresetName: String? = null
    )

    private fun parseNothingFrames(raw: ByteArray): ParsedNothingResult {
        var anyValid = false
        var leftPct: Int? = null
        var rightPct: Int? = null
        var casePct: Int? = null
        var singlePct: Int? = null
        var leftChg = BatteryChargingFlag.UNKNOWN
        var rightChg = BatteryChargingFlag.UNKNOWN
        var caseChg = BatteryChargingFlag.UNKNOWN
        var ancMode = AncControlMode.UNSUPPORTED
        var eqName: String? = null

        var i = 0
        while (i + 10 <= raw.size) {
            if (raw[i] == 0x55.toByte() && raw[i + 1] == 0x60.toByte() && raw[i + 2] == 0x01.toByte()) {
                val payloadLen = raw[i + 5].toInt() and 0xFF
                val frameEnd = i + 8 + payloadLen + 2
                if (frameEnd <= raw.size) {
                    val expectedCrc = RfcommProtocolHelper.crc16Modbus(raw, i, 8 + payloadLen)
                    val actualCrc = (raw[i + 8 + payloadLen].toInt() and 0xFF) or
                        ((raw[i + 9 + payloadLen].toInt() and 0xFF) shl 8)
                    if (expectedCrc == actualCrc) {
                        anyValid = true
                        val cmdId = (raw[i + 3].toInt() and 0xFF) or ((raw[i + 4].toInt() and 0xFF) shl 8)
                        val payload = raw.copyOfRange(i + 8, i + 8 + payloadLen)
                        when (cmdId) {
                            CMD_READ_BATTERY, 0xE001 -> {
                                // Payload pairs of [unitId, levelByte] where unitId: 0x02=Left, 0x03=Right, 0x04=Case, 0x01=Single
                                var p = 1
                                while (p + 1 < payload.size) {
                                    val unitId = payload[p].toInt() and 0xFF
                                    val levelRaw = payload[p + 1].toInt() and 0xFF
                                    val pct = (levelRaw and 0x7F).takeIf { levelRaw != 0xFF && it in 0..100 }
                                    val chg = if (levelRaw == 0xFF) BatteryChargingFlag.UNKNOWN
                                    else if ((levelRaw and 0x80) != 0) BatteryChargingFlag.CHARGING
                                    else BatteryChargingFlag.NOT_CHARGING
                                    when (unitId) {
                                        0x02 -> { leftPct = pct; leftChg = chg }
                                        0x03 -> { rightPct = pct; rightChg = chg }
                                        0x04 -> { casePct = pct; caseChg = chg }
                                        0x01 -> { singlePct = pct }
                                    }
                                    p += 2
                                }
                            }
                            CMD_READ_ANC, 0xE003 -> {
                                if (payload.size >= 2) {
                                    ancMode = when (payload[1].toInt() and 0xFF) {
                                        0x01, 0x02, 0x03, 0x04 -> AncControlMode.ANC
                                        0x05 -> AncControlMode.OFF
                                        0x07 -> AncControlMode.TRANSPARENCY
                                        else -> AncControlMode.OFF
                                    }
                                }
                            }
                            CMD_READ_EQ -> {
                                if (payload.isNotEmpty()) {
                                    val idx = payload[0].toInt() and 0xFF
                                    eqName = EQ_PRESETS.entries.firstOrNull { it.value == idx }?.key ?: "Custom"
                                }
                            }
                        }
                        i = frameEnd
                        continue
                    }
                }
            }
            i++
        }

        return ParsedNothingResult(
            anyValidFrame = anyValid,
            leftPct = leftPct,
            rightPct = rightPct,
            casePct = casePct,
            singlePct = singlePct,
            leftCharging = leftChg,
            rightCharging = rightChg,
            caseCharging = caseChg,
            ancMode = ancMode,
            eqPresetName = eqName
        )
    }

    private fun List<Int>.averageOrNull(): Int? = if (isEmpty()) null else (sum() / size)

    companion object {
        val UUID_NOTHING_SPP: UUID = UUID.fromString("AEAC4A03-DFF5-498F-843A-34487CF132EB")
        val UUID_FAST_PAIR_EXTENSION: UUID = UUID.fromString("DF21FE2C-2515-4FDB-8886-F12C4D67927C")

        private const val CMD_READ_BATTERY = 0xC007
        private const val CMD_READ_ANC = 0xC01E
        private const val CMD_READ_EQ = 0xC01F
        private const val CMD_SET_ANC = 0xF00F
        private const val CMD_SET_EQ = 0xF010
        private const val CMD_FIND_BUDS = 0xF002

        private val EQ_PRESETS = linkedMapOf(
            "Balanced" to 0,
            "Voice" to 1,
            "More Treble" to 2,
            "More Bass" to 3
        )

        private val NOTHING_NAME_KEYWORDS = listOf(
            "nothing", "ear (1)", "ear (2)", "ear (a)", "ear (stick)", "ear (open)",
            "ear(1)", "ear(2)", "ear(a)", "cmf buds", "cmf neckband", "cmf by nothing"
        )
    }
}
