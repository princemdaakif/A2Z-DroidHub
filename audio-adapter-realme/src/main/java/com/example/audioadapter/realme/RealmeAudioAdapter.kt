package com.example.audioadapter.realme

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
 * Clean-room realme Buds / TechLife Brand Adapter (`:audio-adapter-realme`).
 */
class RealmeAudioAdapter : BrandAudioAdapter {

    override val adapterId: String = "realme_opo"
    override val brandName: String = "realme"

    override val descriptor: AdapterRegistryDescriptor = AdapterRegistryDescriptor(
        adapterId = adapterId,
        brandName = brandName,
        moduleName = ":audio-adapter-realme",
        stageStatus = "Implemented (Stage 4 realme OPO 0x079A)",
        documentedModels = listOf(
            "realme Buds Air 5 / Air 5 Pro / Air 6 / Air 6 Pro",
            "realme Buds T100 / T110 / T300 / T310 / Buds Wireless 3"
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
            matchReason = kw?.let { "Matched realme keyword ($it)" }.orEmpty()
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
        private val KEYWORDS = listOf("realme", "buds air", "buds t", "buds q", "techlife buds")
    }
}
