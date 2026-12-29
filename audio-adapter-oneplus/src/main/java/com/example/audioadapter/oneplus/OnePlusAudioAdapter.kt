package com.example.audioadapter.oneplus

import android.content.Context
import com.example.audioadapter.api.AdapterCommandResult
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandMatchResult
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.api.OpoGattProtocolHelper

/**
 * Clean-room OnePlus Buds / Nord Buds / Bullets Brand Adapter (`:audio-adapter-oneplus`).
 */
class OnePlusAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "oneplus_opo"
    override val brandName: String = "OnePlus"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-oneplus",
        stageStatus = "Implemented (Stage 4 OnePlus OPO 0x079A)",
        documentedModels = listOf(
            "OnePlus Buds Pro / Buds Pro 2 / Buds Pro 3",
            "OnePlus Buds 3 / Nord Buds 2 / Nord Buds 3 / Nord Buds 3 Pro",
            "OnePlus Bullets Wireless Z2 (standard system battery/EQ)"
        ),
        licenseNote = "Clean-room Apache-2.0 compatible OPO BLE 0x079A implementation; zero code copied from QuickBuds (GPL-3.0)."
    )

    override fun matchesDevice(context: AdapterProbeContext): BrandMatchResult {
        val lower = context.deviceName.lowercase()
        val kw = KEYWORDS.firstOrNull { lower.contains(it) }
        return BrandMatchResult(
            isMatch = kw != null,
            matchedModelName = if (kw != null) context.deviceName else null,
            isConfirmedSupportedModel = false,
            matchReason = kw?.let { "Matched OnePlus keyword ($it)" }.orEmpty()
        )
    }

    override suspend fun probeTelemetry(
        androidContext: Context,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot = OpoGattProtocolHelper.probeOpoTelemetry(
        context = androidContext,
        brandDisplayName = brandName,
        adapterId = adapterId,
        licenseNote = descriptor.licenseNote,
        probeContext = probeContext
    )

    override suspend fun setAncMode(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult = OpoGattProtocolHelper.setOpoAncMode(
        context = androidContext,
        brandDisplayName = brandName,
        probeContext = probeContext,
        mode = mode
    )

    companion object {
        private val KEYWORDS = listOf("oneplus", "nord buds", "bullets wireless")
    }
}
