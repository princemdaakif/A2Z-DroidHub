package com.example.audioadapter.sony

import android.bluetooth.BluetoothDevice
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
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Clean-room Sony MDR (V1/V2) RFCOMM Brand Adapter.
 *
 * Uses documented Sony MDR framing (0x3E ... 0x3C with 0x3D byte-stuffing and 8-bit sum checksum)
 * over the public MDR SPP service UUIDs (956C7B26-... V2 / 96CC203E-... V1).
 *
 * License note: Written cleanly from documented protocol specifications; zero AGPL/GPL code reused.
 * Never fabricates split battery or ANC state if RFCOMM handshake does not verify a checksummed response.
 */
class SonyAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "sony_mdr"
    override val brandName: String = "Sony"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-sony",
        stageStatus = "Implemented (Stage 2 Sony MDR V1/V2)",
        documentedModels = listOf(
            "Sony WH-1000XM3 / WH-1000XM4 / WH-1000XM5 / WH-1000XM6",
            "Sony WF-1000XM3 / WF-1000XM4 / WF-1000XM5",
            "Sony LinkBuds / LinkBuds S / ULT WEAR / WH-CH720N / WH-XB910N"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible Sony MDR RFCOMM framing; zero code copied from Gadgetbridge (AGPL-3.0) or SonyHeadphonesClient (MIT/GPL)."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        val lowerName = context.deviceName.lowercase()
        val hasSonyUuid = context.serviceUuids.any {
            it.equals(UUID_SONY_MDR_V2.toString(), ignoreCase = true) ||
                it.equals(UUID_SONY_MDR_V1.toString(), ignoreCase = true)
        }
        val matchedKeyword = SONY_NAME_KEYWORDS.firstOrNull { lowerName.contains(it) }
        val isMatch = hasSonyUuid || matchedKeyword != null
        return BrandMatchResult(
            isMatch = isMatch,
            matchedModelName = if (isMatch) context.deviceName else null,
            isConfirmedSupportedModel = false,
            matchReason = when {
                hasSonyUuid -> "Matched Sony MDR RFCOMM service UUID"
                matchedKeyword != null -> "Matched Sony model keyword ($matchedKeyword)"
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
                probeContext = probeContext,
                combinedBattery = sysBatt,
                note = "Allow Bluetooth permission to probe Sony MDR V1/V2 RFCOMM telemetry."
            )
        }

        val uuidsToTry = orderedUuids(probeContext.serviceUuids)
        val queryFrames = listOf(
            // V2 Connect Protocol Info inquiry (DataType=0x0C COMMAND_MDR_V2, Seq=0)
            encodeMdrFrame(DATA_TYPE_MDR_V2, 0, byteArrayOf(0x00, 0x00)),
            // V1 Dual/Cradle & Single Battery Get (Command 0x10, InquiryType 0x02 / 0x01 / 0x00)
            encodeMdrFrame(DATA_TYPE_MDR_V1, 0, byteArrayOf(0x10, 0x02)),
            encodeMdrFrame(DATA_TYPE_MDR_V1, 1, byteArrayOf(0x10, 0x01)),
            // V2 Battery Level Get (Command 0x22, InquiryType 0x02 Dual/Case, 0x00 Single)
            encodeMdrFrame(DATA_TYPE_MDR_V2, 1, byteArrayOf(0x22, 0x02)),
            encodeMdrFrame(DATA_TYPE_MDR_V2, 2, byteArrayOf(0x22, 0x00)),
            // V1/V2 NCASM Get Param (0x66)
            encodeMdrFrame(DATA_TYPE_MDR_V1, 2, byteArrayOf(0x66, 0x02)),
            encodeMdrFrame(DATA_TYPE_MDR_V2, 3, byteArrayOf(0x66, 0x17))
        )

        val rawResponse = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = uuidsToTry,
            framesToSend = queryFrames,
            readTimeoutMs = 1350L
        )

        if (rawResponse == null || rawResponse.isEmpty()) {
            return buildFallbackSnapshot(
                probeContext = probeContext,
                combinedBattery = sysBatt,
                note = "Sony MDR RFCOMM did not reply (Sony Sound Connect may hold the channel, or this model uses classic Android profiles only). Showing real system values only."
            )
        }

        val parsed = parseMdrFrames(rawResponse)
        if (!parsed.anyValidFrame) {
            return buildFallbackSnapshot(
                probeContext = probeContext,
                combinedBattery = sysBatt,
                note = "Sony MDR response could not be checksum-verified. Showing system values only."
            )
        }

        val splitBattery = if (parsed.leftPercent != null || parsed.rightPercent != null || parsed.casePercent != null) {
            SplitBatteryStatus(
                leftPercent = parsed.leftPercent,
                rightPercent = parsed.rightPercent,
                casePercent = parsed.casePercent,
                combinedPercent = parsed.singlePercent ?: sysBatt ?: listOfNotNull(parsed.leftPercent, parsed.rightPercent).averageOrNull(),
                sourceLabel = "Sony MDR Protocol (RFCOMM verified)"
            )
        } else {
            val combined = parsed.singlePercent ?: sysBatt
            SplitBatteryStatus(
                combinedPercent = combined,
                sourceLabel = if (parsed.singlePercent != null) "Sony MDR Protocol (Single headset)" else if (sysBatt != null) "Reported by Android Bluetooth" else "Not supported on this device"
            )
        }

        val caps = buildSet {
            if (splitBattery.hasSplitValues) add(BrandFeatureCapability.LEFT_RIGHT_CASE_BATTERY)
            if (splitBattery.combinedPercent != null) add(BrandFeatureCapability.COMBINED_BATTERY)
            add(BrandFeatureCapability.CONNECT_POPUP)
            if (parsed.ancMode != AncControlMode.UNSUPPORTED) add(BrandFeatureCapability.ANC_TRANSPARENCY)
        }

        return BrandTelemetrySnapshot(
            adapterId = adapterId,
            brandDisplayName = "Sony MDR",
            matchedModelName = probeContext.deviceName,
            isConfirmedModel = true,
            supportedCapabilities = caps,
            battery = splitBattery,
            ancMode = parsed.ancMode,
            supportsTransparency = parsed.ancMode != AncControlMode.UNSUPPORTED,
            eqSupport = BrandEqSupport(isSupported = false),
            findBudsSoundSupported = false,
            touchControls = emptyList(),
            firmwareReadOnlyInfo = null,
            protocolLicenseNote = descriptor.licenseNote,
            statusNote = "Connected via clean-room Sony MDR RFCOMM (${if (parsed.ancMode != AncControlMode.UNSUPPORTED) "ANC synced" else "Telemetry verified"})."
        )
    }

    override suspend fun setAncMode(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult {
        val btDevice = probeContext.bluetoothDevice
            ?: return AdapterCommandResult.Unsupported("No connected Sony Bluetooth device")
        if (!probeContext.hasBluetoothConnectPermission) {
            return AdapterCommandResult.Error("Bluetooth Connect permission required")
        }

        // Sony MDR NCASM Set Param (0x68):
        // Subtype 0x02 (Dual/Single NC+ASM): effectOnOff(1=ON,0=OFF), ncAsmMode(0=NC, 1=ASM), ambientLevel
        val payloadV1 = when (mode) {
            AncControlMode.ANC -> byteArrayOf(0x68, 0x02, 0x11, 0x01, 0x00, 0x00)
            AncControlMode.TRANSPARENCY -> byteArrayOf(0x68, 0x02, 0x11, 0x01, 0x01, 0x14)
            AncControlMode.OFF -> byteArrayOf(0x68, 0x02, 0x10, 0x00, 0x00, 0x00)
            AncControlMode.UNSUPPORTED -> return AdapterCommandResult.Unsupported()
        }
        val payloadV2 = when (mode) {
            AncControlMode.ANC -> byteArrayOf(0x68, 0x17, 0x01, 0x01, 0x00, 0x00)
            AncControlMode.TRANSPARENCY -> byteArrayOf(0x68, 0x17, 0x01, 0x01, 0x01, 0x14)
            AncControlMode.OFF -> byteArrayOf(0x68, 0x17, 0x00, 0x00, 0x00, 0x00)
            AncControlMode.UNSUPPORTED -> return AdapterCommandResult.Unsupported()
        }

        val resp = RfcommProtocolHelper.exchangeBytes(
            device = btDevice,
            serviceUuids = orderedUuids(probeContext.serviceUuids),
            framesToSend = listOf(
                encodeMdrFrame(DATA_TYPE_MDR_V2, 0, payloadV2),
                encodeMdrFrame(DATA_TYPE_MDR_V1, 0, payloadV1)
            ),
            readTimeoutMs = 1100L
        )
        val parsed = resp?.let { parseMdrFrames(it) }
        return if (parsed?.anyValidFrame == true) {
            AdapterCommandResult.Success("Sony Noise Control set to ${mode.label}")
        } else {
            AdapterCommandResult.Unsupported("Sony model did not acknowledge MDR Noise Control command (close Sony Sound Connect or use companion app)")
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
            brandDisplayName = "Sony",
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

    private fun orderedUuids(serviceUuids: List<String>): List<UUID> {
        val hasV1 = serviceUuids.any { it.equals(UUID_SONY_MDR_V1.toString(), ignoreCase = true) }
        return if (hasV1) listOf(UUID_SONY_MDR_V1, UUID_SONY_MDR_V2) else listOf(UUID_SONY_MDR_V2, UUID_SONY_MDR_V1)
    }

    private fun encodeMdrFrame(dataType: Byte, seq: Int, payload: ByteArray): ByteArray {
        val unescaped = ByteArray(6 + payload.size)
        unescaped[0] = dataType
        unescaped[1] = (seq and 0xFF).toByte()
        val len = payload.size
        unescaped[2] = ((len ushr 24) and 0xFF).toByte()
        unescaped[3] = ((len ushr 16) and 0xFF).toByte()
        unescaped[4] = ((len ushr 8) and 0xFF).toByte()
        unescaped[5] = (len and 0xFF).toByte()
        payload.copyInto(unescaped, destinationOffset = 6)

        var sum = 0
        for (b in unescaped) sum += (b.toInt() and 0xFF)
        val checksum = (sum and 0xFF).toByte()

        val out = ByteArrayOutputStream(unescaped.size + 8)
        out.write(SOF.toInt())
        for (b in unescaped) writeEscaped(out, b)
        writeEscaped(out, checksum)
        out.write(EOF.toInt())
        return out.toByteArray()
    }

    private fun writeEscaped(out: ByteArrayOutputStream, b: Byte) {
        when (b) {
            SOF, EOF, ESC -> {
                out.write(ESC.toInt())
                out.write((b.toInt() and 0xFF) - 0x10)
            }
            else -> out.write(b.toInt() and 0xFF)
        }
    }

    private data class ParsedMdrResult(
        val anyValidFrame: Boolean = false,
        val leftPercent: Int? = null,
        val rightPercent: Int? = null,
        val casePercent: Int? = null,
        val singlePercent: Int? = null,
        val ancMode: AncControlMode = AncControlMode.UNSUPPORTED
    )

    private fun parseMdrFrames(raw: ByteArray): ParsedMdrResult {
        var anyValid = false
        var left: Int? = null
        var right: Int? = null
        var casePct: Int? = null
        var single: Int? = null
        var ancMode = AncControlMode.UNSUPPORTED

        var i = 0
        while (i < raw.size) {
            if (raw[i] != SOF) {
                i++
                continue
            }
            var j = i + 1
            val unescaped = ByteArrayOutputStream()
            var escaped = false
            var foundEnd = false
            while (j < raw.size) {
                val b = raw[j]
                if (b == EOF) {
                    foundEnd = true
                    break
                }
                if (escaped) {
                    unescaped.write((b.toInt() and 0xFF) + 0x10)
                    escaped = false
                } else if (b == ESC) {
                    escaped = true
                } else {
                    unescaped.write(b.toInt() and 0xFF)
                }
                j++
            }
            if (!foundEnd) break

            val frame = unescaped.toByteArray()
            if (frame.size >= 7) {
                val expectedSum = frame.last().toInt() and 0xFF
                var actualSum = 0
                for (k in 0 until frame.size - 1) actualSum += (frame[k].toInt() and 0xFF)
                if ((actualSum and 0xFF) == expectedSum) {
                    anyValid = true
                    val dataType = frame[0]
                    val payloadLen = ((frame[2].toInt() and 0xFF) shl 24) or
                        ((frame[3].toInt() and 0xFF) shl 16) or
                        ((frame[4].toInt() and 0xFF) shl 8) or
                        (frame[5].toInt() and 0xFF)
                    if (payloadLen in 2..(frame.size - 7) && (dataType == DATA_TYPE_MDR_V1 || dataType == DATA_TYPE_MDR_V2)) {
                        val payload = frame.copyOfRange(6, 6 + payloadLen)
                        val cmd = payload[0].toInt() and 0xFF
                        val sub = payload[1].toInt() and 0xFF
                        // Battery return/notify: V1 0x11 / V2 0x23
                        if ((cmd == 0x11 || cmd == 0x23)) {
                            when {
                                sub == 0x02 && payload.size >= 6 -> {
                                    // Dual battery + cradle/case format: [cmd, 0x02, leftLvl, leftChg, rightLvl, rightChg, ...]
                                    val l = (payload[2].toInt() and 0xFF)
                                    val r = (payload[4].toInt() and 0xFF)
                                    if (l in 0..100) left = l
                                    if (r in 0..100) right = r
                                    if (payload.size >= 8) {
                                        val c = payload[6].toInt() and 0xFF
                                        if (c in 0..100) casePct = c
                                    }
                                }
                                (sub == 0x01 || sub == 0x03) && payload.size >= 3 -> {
                                    val c = payload[2].toInt() and 0xFF
                                    if (c in 0..100) casePct = c
                                }
                                sub == 0x00 && payload.size >= 3 -> {
                                    val s = payload[2].toInt() and 0xFF
                                    if (s in 0..100) single = s
                                }
                            }
                        }
                        // NCASM return/notify: V1/V2 0x67 / 0x69
                        if ((cmd == 0x67 || cmd == 0x69) && payload.size >= 5) {
                            val effectByte = payload[2].toInt() and 0xFF
                            val modeByte = payload[4].toInt() and 0xFF
                            ancMode = when {
                                effectByte == 0x00 || effectByte == 0x10 -> AncControlMode.OFF
                                modeByte == 0x00 -> AncControlMode.ANC
                                modeByte == 0x01 -> AncControlMode.TRANSPARENCY
                                else -> AncControlMode.OFF
                            }
                        }
                    }
                }
            }
            i = j + 1
        }
        return ParsedMdrResult(anyValid, left, right, casePct, single, ancMode)
    }

    private fun List<Int>.averageOrNull(): Int? = if (isEmpty()) null else (sum() / size)

    companion object {
        private const val SOF: Byte = 0x3E
        private const val EOF: Byte = 0x3C
        private const val ESC: Byte = 0x3D
        private const val DATA_TYPE_MDR_V1: Byte = 0x0C
        private const val DATA_TYPE_MDR_V2: Byte = 0x0C

        val UUID_SONY_MDR_V2: UUID = UUID.fromString("956C7B26-D49A-4BA8-B03F-B17D393CB6E2")
        val UUID_SONY_MDR_V1: UUID = UUID.fromString("96CC203E-5068-46AD-B32D-E316F5E0A0D0")

        private val SONY_NAME_KEYWORDS = listOf(
            "sony", "wh-1000", "wf-1000", "wh-ch", "wh-xb", "wf-c", "linkbuds", "ult wear", "inzone"
        )
    }
}
