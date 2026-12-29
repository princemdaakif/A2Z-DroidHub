package com.example.audioadapter.api

import android.content.Context

/**
 * Contract for per-brand Bluetooth audio adapters living in separate Gradle modules.
 *
 * Strict rule:
 * - Never report capabilities or battery values unless the connected model & hardware
 *   explicitly confirm support.
 * - Never send guessed proprietary opcodes or trigger firmware updates.
 */
interface BrandAudioAdapter {
    val adapterId: String
    val brandName: String
    val descriptor: AdapterRegistryDescriptor

    fun matchesDevice(context: AdapterProbeContext): BrandMatchResult

    suspend fun probeTelemetry(
        androidContext: Context,
        probeContext: AdapterProbeContext
    ): BrandTelemetrySnapshot

    suspend fun setAncMode(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        mode: AncControlMode
    ): AdapterCommandResult = AdapterCommandResult.Unsupported()

    suspend fun selectNativeEqPreset(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        presetName: String
    ): AdapterCommandResult = AdapterCommandResult.Unsupported()

    suspend fun triggerFindBudsRing(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        ringLeft: Boolean,
        ringRight: Boolean,
        active: Boolean
    ): AdapterCommandResult = AdapterCommandResult.Unsupported()

    suspend fun updateTouchControl(
        androidContext: Context,
        probeContext: AdapterProbeContext,
        slotId: String,
        actionLabel: String
    ): AdapterCommandResult = AdapterCommandResult.Unsupported()

    fun release() {}
}
