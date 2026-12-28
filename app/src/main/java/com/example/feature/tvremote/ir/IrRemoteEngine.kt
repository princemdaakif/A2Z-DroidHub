package com.example.feature.tvremote.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import com.example.feature.tvremote.IrHardwareStatus
import com.example.feature.tvremote.TvBrand
import com.example.feature.tvremote.TvCommand
import com.example.feature.tvremote.TvCommandResult
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Priority 1 IR Engine:
 * - Detects built-in ConsumerIrManager emitter and supported carrier frequency ranges.
 * - Detects plugged-in USB-C IR transmitter accessories honestly (reports when vendor driver is needed).
 * - Never fakes transmission success when no emitter exists or transmit() throws.
 */
@Singleton
class IrRemoteEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val irManager: ConsumerIrManager? by lazy {
        context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager
    }

    private val usbManager: UsbManager? by lazy {
        context.getSystemService(Context.USB_SERVICE) as? UsbManager
    }

    fun inspectHardware(): IrHardwareStatus {
        val hasBuiltIn = runCatching { irManager?.hasIrEmitter() == true }.getOrDefault(false)
        val rangesLabel = if (hasBuiltIn) {
            runCatching {
                irManager?.carrierFrequencies
                    ?.joinToString(", ") { "${it.minFrequency / 1000}-${it.maxFrequency / 1000} kHz" }
                    .orEmpty()
            }.getOrDefault("")
        } else {
            ""
        }

        val usbCandidates = runCatching {
            usbManager?.deviceList?.values.orEmpty().mapNotNull { dev ->
                val prod = dev.productName.orEmpty()
                val mfg = dev.manufacturerName.orEmpty()
                val combined = "$mfg $prod".lowercase()
                val looksLikeIr = combined.contains("ir") ||
                    combined.contains("remote") ||
                    combined.contains("blaster") ||
                    combined.contains("lirc") ||
                    combined.contains("zaza") ||
                    combined.contains("tiqiaa") ||
                    (dev.vendorId == 0x10C4 && dev.productId == 0x8468) ||
                    (dev.vendorId == 0x045E && dev.deviceClass == UsbConstants.USB_CLASS_VENDOR_SPEC)
                if (looksLikeIr) {
                    listOf(mfg, prod).filter { it.isNotBlank() }.joinToString(" ").ifBlank {
                        "USB-C IR (${dev.vendorId.toString(16)}:${dev.productId.toString(16)})"
                    }
                } else {
                    null
                }
            }
        }.getOrDefault(emptyList())

        return IrHardwareStatus(
            hasBuiltInIr = hasBuiltIn,
            carrierRangesLabel = rangesLabel,
            externalUsbIrDevices = usbCandidates
        )
    }

    suspend fun transmit(
        brand: TvBrand,
        command: TvCommand,
        codeSetIndex: Int = 0
    ): TvCommandResult = withContext(Dispatchers.Default) {
        val hw = inspectHardware()
        if (!hw.hasBuiltInIr) {
            return@withContext if (hw.externalUsbIrDevices.isNotEmpty()) {
                TvCommandResult(
                    success = false,
                    message = "USB-C IR dongle detected (${hw.externalUsbIrDevices.first()}), but it needs its vendor driver. Use Wi-Fi or Bluetooth remote instead.",
                    isUnsupported = true
                )
            } else {
                TvCommandResult(
                    success = false,
                    message = "This phone has no built-in IR blaster. Use Wi-Fi or Bluetooth remote for Smart TVs.",
                    isUnsupported = true
                )
            }
        }

        val packet = IrCodeLibrary.encode(brand, command, codeSetIndex)
            ?: return@withContext TvCommandResult(
                success = false,
                message = "${command.label} is not available in ${brand.displayName}'s verified IR code set.",
                isUnsupported = true
            )

        val mgr = irManager ?: return@withContext TvCommandResult(
            success = false,
            message = "Android IR service unavailable.",
            isUnsupported = true
        )

        val start = System.currentTimeMillis()
        runCatching {
            mgr.transmit(packet.frequencyHz, packet.patternUs)
        }.fold(
            onSuccess = {
                val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                TvCommandResult(
                    success = true,
                    message = "Sent ${command.label} via ${packet.protocolLabel}",
                    latencyMs = elapsed
                )
            },
            onFailure = { err ->
                TvCommandResult(
                    success = false,
                    message = "IR send failed: ${err.message ?: "hardware error"}"
                )
            }
        )
    }
}
