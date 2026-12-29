package com.example.audioadapter.api

import android.bluetooth.BluetoothDevice

enum class BrandFeatureCapability {
    LEFT_RIGHT_CASE_BATTERY,
    COMBINED_BATTERY,
    CONNECT_POPUP,
    ANC_TRANSPARENCY,
    NATIVE_EQ,
    FIND_MY_BUDS_SOUND,
    TOUCH_CONTROLS,
    IN_EAR_DETECTION
}

enum class AncControlMode(val label: String) {
    ANC("ANC"),
    OFF("Off"),
    TRANSPARENCY("Transparency"),
    UNSUPPORTED("Not supported on this device")
}

enum class BatteryChargingFlag {
    CHARGING,
    NOT_CHARGING,
    UNKNOWN
}

data class SplitBatteryStatus(
    val leftPercent: Int? = null,
    val rightPercent: Int? = null,
    val casePercent: Int? = null,
    val combinedPercent: Int? = null,
    val leftCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
    val rightCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
    val caseCharging: BatteryChargingFlag = BatteryChargingFlag.UNKNOWN,
    val sourceLabel: String = "Not reported"
) {
    val hasSplitValues: Boolean
        get() = leftPercent != null || rightPercent != null || casePercent != null

    val hasAnyValue: Boolean
        get() = hasSplitValues || combinedPercent != null
}

data class TouchControlSlot(
    val slotId: String,
    val gestureLabel: String,
    val currentAction: String,
    val availableActions: List<String> = emptyList(),
    val isEditable: Boolean = false
)

data class BrandEqSupport(
    val isSupported: Boolean = false,
    val activePresetName: String? = null,
    val presetNames: List<String> = emptyList()
)

data class AdapterProbeContext(
    val deviceName: String,
    val bluetoothDevice: BluetoothDevice?,
    val serviceUuids: List<String>,
    val vendorCompanyIds: List<Int>,
    val systemBatteryPercent: Int?,
    val codecSummary: String,
    val deviceKindLabel: String,
    val hasBluetoothConnectPermission: Boolean
)

data class BrandMatchResult(
    val isMatch: Boolean,
    val matchedModelName: String? = null,
    val isConfirmedSupportedModel: Boolean = false,
    val matchReason: String = ""
)

data class BrandTelemetrySnapshot(
    val adapterId: String,
    val brandDisplayName: String,
    val matchedModelName: String? = null,
    val isConfirmedModel: Boolean = false,
    val supportedCapabilities: Set<BrandFeatureCapability> = emptySet(),
    val battery: SplitBatteryStatus = SplitBatteryStatus(),
    val ancMode: AncControlMode = AncControlMode.UNSUPPORTED,
    val supportsTransparency: Boolean = false,
    val eqSupport: BrandEqSupport = BrandEqSupport(),
    val findBudsSoundSupported: Boolean = false,
    val touchControls: List<TouchControlSlot> = emptyList(),
    val firmwareReadOnlyInfo: String? = null,
    val protocolLicenseNote: String = "Standard Android Bluetooth APIs (Clean-room)",
    val statusNote: String = "Using standard Bluetooth info only"
)

sealed class AdapterCommandResult {
    data class Success(val message: String) : AdapterCommandResult()
    data class Unsupported(val reason: String = "Not supported on this device") : AdapterCommandResult()
    data class Error(val reason: String) : AdapterCommandResult()
}

data class AdapterRegistryDescriptor(
    val adapterId: String,
    val brandName: String,
    val moduleName: String,
    val stageStatus: String,
    val documentedModels: List<String>,
    val licenseNote: String
)
