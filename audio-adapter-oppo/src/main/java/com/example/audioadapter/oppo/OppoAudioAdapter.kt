package com.example.audioadapter.oppo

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
 * Clean-room OPPO Enco Brand Adapter (`:audio-adapter-oppo`).
 */
class OppoAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "oppo_enco_opo"
    override val brandName: String = "OPPO Enco"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-oppo",
        stageStatus = "Implemented (Stage 4 OPPO OPO 0x079A)",
        documentedModels = listOf(
            "OPPO Enco Air2 / Air3 / Air3 Pro / Air4 Pro",
            "OPPO Enco Free2 / Free3 / X2 / X3 / Buds2"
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
            matchReason = kw?.let { "Matched OPPO keyword ($it)" }.orEmpty()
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
        private val KEYWORDS = listOf("oppo", "enco")
    }
}
