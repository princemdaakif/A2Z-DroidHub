package com.example.feature.audiotoolbox

import android.content.Context
import android.content.Intent
import com.example.audioadapter.api.AdapterCommandResult
import com.example.audioadapter.api.AdapterProbeContext
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.audioadapter.api.BluetoothInfoSanitizer
import com.example.audioadapter.api.BrandAudioAdapter
import com.example.audioadapter.api.BrandTelemetrySnapshot
import com.example.audioadapter.generic.StandardGenericAudioAdapter
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates per-brand Gradle adapter modules.
 *
 * Stage 1 registers [StandardGenericAudioAdapter] (`:audio-adapter-generic`).
 * Subsequent stages add `:audio-adapter-sony`, `:audio-adapter-nothing`, etc.
 */
@Singleton
class BrandAdapterManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val genericAdapter = StandardGenericAudioAdapter()

    // Ordered from most-specific brand adapters (added in later stages) to standard fallback.
    private val adapters: List<BrandAudioAdapter> = listOf(
        genericAdapter
    )

    fun listRegisteredDescriptors(): List<AdapterRegistryDescriptor> =
        adapters.map { it.descriptor }

    fun resolveAdapter(probeContext: AdapterProbeContext): BrandAudioAdapter {
        return adapters.firstOrNull {
            it.adapterId != genericAdapter.adapterId && it.matchesDevice(probeContext).isMatch
        } ?: genericAdapter
    }

    suspend fun probeDevice(probeContext: AdapterProbeContext): BrandTelemetrySnapshot {
        val adapter = resolveAdapter(probeContext)
        return runCatching {
            adapter.probeTelemetry(context, probeContext)
        }.getOrElse {
            genericAdapter.probeTelemetry(context, probeContext)
        }
    }

    suspend fun setAncMode(
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult {
        val adapter = resolveAdapter(probeContext)
        return adapter.setAncMode(context, probeContext, mode)
    }

    suspend fun selectNativeEqPreset(
        probeContext: AdapterProbeContext,
        presetName: String
    ): AdapterCommandResult {
        val adapter = resolveAdapter(probeContext)
        return adapter.selectNativeEqPreset(context, probeContext, presetName)
    }

    suspend fun triggerFindBudsRing(
        probeContext: AdapterProbeContext,
        ringLeft: Boolean,
        ringRight: Boolean,
        active: Boolean
    ): AdapterCommandResult {
        val adapter = resolveAdapter(probeContext)
        return adapter.triggerFindBudsRing(context, probeContext, ringLeft, ringRight, active)
    }

    suspend fun updateTouchControl(
        probeContext: AdapterProbeContext,
        slotId: String,
        actionLabel: String
    ): AdapterCommandResult {
        val adapter = resolveAdapter(probeContext)
        return adapter.updateTouchControl(context, probeContext, slotId, actionLabel)
    }

    fun buildSanitizedExportText(deviceInfo: ConnectedAudioDeviceInfo): String {
        val telemetry = deviceInfo.brandTelemetry
        val descriptor = adapters.firstOrNull { it.adapterId == telemetry?.adapterId }?.descriptor
            ?: genericAdapter.descriptor
        return BluetoothInfoSanitizer.formatSanitizedReport(
            deviceName = deviceInfo.deviceName,
            deviceKind = deviceInfo.deviceKind.label,
            connectionLabel = deviceInfo.connectionTypeLabel,
            profiles = deviceInfo.profileSummary,
            codecSummary = deviceInfo.codec.summaryLabel,
            sampleRateLabel = deviceInfo.codec.sampleRateLabel,
            bitDepthLabel = deviceInfo.codec.bitDepthLabel,
            channelModeLabel = deviceInfo.codec.channelModeLabel,
            outputRatesLabel = deviceInfo.outputSampleRatesLabel,
            batterySummary = deviceInfo.batteryDisplay,
            splitBattery = telemetry?.battery ?: com.example.audioadapter.api.SplitBatteryStatus(
                combinedPercent = deviceInfo.batteryPercent,
                sourceLabel = deviceInfo.batteryDisplay
            ),
            serviceUuids = deviceInfo.serviceUuids,
            vendorCompanyIds = emptyList(),
            adapterDescriptor = descriptor,
            brandStatusNote = telemetry?.statusNote ?: "Standard Bluetooth info",
            confirmedCapabilities = telemetry?.supportedCapabilities ?: emptySet()
        )
    }

    fun shareSanitizedBluetoothInfo(sanitizedText: String): Boolean {
        return runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "A2Z DroidHub Bluetooth Audio Info (Addresses Removed)")
                putExtra(Intent.EXTRA_TEXT, sanitizedText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(sendIntent, "Export Bluetooth Info").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
