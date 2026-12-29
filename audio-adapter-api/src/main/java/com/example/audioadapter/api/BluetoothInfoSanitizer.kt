package com.example.audioadapter.api

/**
 * Sanitizes Bluetooth hardware & protocol info before exporting/sharing so
 * personal hardware MAC / BD_ADDR values are always removed.
 */
object BluetoothInfoSanitizer {

    private val macRegex = Regex("([0-9A-Fa-f]{2}[:\\-]){5}[0-9A-Fa-f]{2}")

    fun scrubAddresses(raw: String): String {
        return raw.replace(macRegex, "[ADDRESS REMOVED]")
    }

    fun formatSanitizedReport(
        deviceName: String,
        deviceKind: String,
        connectionLabel: String,
        profiles: String,
        codecSummary: String,
        sampleRateLabel: String,
        bitDepthLabel: String,
        channelModeLabel: String,
        outputRatesLabel: String,
        batterySummary: String,
        splitBattery: SplitBatteryStatus,
        serviceUuids: List<String>,
        vendorCompanyIds: List<Int>,
        adapterDescriptor: AdapterRegistryDescriptor?,
        brandStatusNote: String,
        confirmedCapabilities: Set<BrandFeatureCapability>
    ): String {
        val cleanName = scrubAddresses(deviceName)
        val cleanUuids = if (serviceUuids.isEmpty()) {
            listOf("None reported by Android")
        } else {
            serviceUuids.map { scrubAddresses(it) }
        }
        val cleanVendorIds = if (vendorCompanyIds.isEmpty()) {
            "None reported"
        } else {
            vendorCompanyIds.joinToString(", ") { "0x${it.toString(16).uppercase().padStart(4, '0')}" }
        }

        return buildString {
            appendLine("=== A2Z DroidHub · Sanitized Bluetooth Audio Info ===")
            appendLine("Privacy: Bluetooth MAC addresses removed")
            appendLine()
            appendLine("Device Name: $cleanName")
            appendLine("Device Kind: $deviceKind")
            appendLine("Connection: $connectionLabel")
            appendLine("Profiles: ${scrubAddresses(profiles)}")
            appendLine()
            appendLine("--- Battery ---")
            appendLine("Combined Battery: $batterySummary")
            appendLine("Left Bud: ${splitBattery.leftPercent?.let { "$it%" } ?: "Not supported on this device"}")
            appendLine("Case: ${splitBattery.casePercent?.let { "$it%" } ?: "Not supported on this device"}")
            appendLine("Right Bud: ${splitBattery.rightPercent?.let { "$it%" } ?: "Not supported on this device"}")
            appendLine("Battery Source: ${splitBattery.sourceLabel}")
            appendLine()
            appendLine("--- Codec & Audio Output ---")
            appendLine("Codec Summary: ${scrubAddresses(codecSummary)}")
            appendLine("Sample Rate: $sampleRateLabel")
            appendLine("Bit Depth: $bitDepthLabel")
            appendLine("Channel Mode: $channelModeLabel")
            appendLine("Supported Output Rates: $outputRatesLabel")
            appendLine()
            appendLine("--- Protocol & Brand Adapter ---")
            appendLine("Active Adapter: ${adapterDescriptor?.brandName ?: "Standard Generic"} (${adapterDescriptor?.adapterId ?: "generic"})")
            appendLine("Confirmed Native Features: ${if (confirmedCapabilities.isEmpty()) "None (Standard features only)" else confirmedCapabilities.joinToString { it.name }}")
            appendLine("Status Note: ${scrubAddresses(brandStatusNote)}")
            appendLine("BLE Company IDs: $cleanVendorIds")
            appendLine("Advertised / SDP Service UUIDs:")
            cleanUuids.forEach { appendLine("  - $it") }
        }.let(::scrubAddresses)
    }
}
