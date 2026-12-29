package com.example.feature.audiotoolbox

import androidx.compose.runtime.Immutable
import com.example.audioadapter.api.BrandTelemetrySnapshot

enum class AudioDeviceKind(val label: String) {
    EARBUDS_HEADSET("Earbuds / Headset"),
    NECKBAND_HEADPHONES("Headphones / Neckband"),
    BLUETOOTH_SPEAKER("Bluetooth Speaker"),
    WIRED_OR_USB("Wired / USB Audio"),
    PHONE_SPEAKER("Phone Speaker"),
    NONE("No Bluetooth audio device")
}

@Immutable
data class BrandCompanionApp(
    val brandName: String,
    val appName: String,
    val packageName: String,
    val isInstalled: Boolean
)

@Immutable
data class AudioCodecDetails(
    val isReported: Boolean,
    val codecName: String,
    val sampleRateLabel: String,
    val bitDepthLabel: String,
    val channelModeLabel: String,
    val bitrateOrQualityLabel: String,
    val summaryLabel: String
) {
    companion object {
        val UNSUPPORTED = AudioCodecDetails(
            isReported = false,
            codecName = "Not supported on this device",
            sampleRateLabel = "Not supported on this device",
            bitDepthLabel = "Not supported on this device",
            channelModeLabel = "Not supported on this device",
            bitrateOrQualityLabel = "Not supported on this device",
            summaryLabel = "Not supported on this device"
        )
    }
}

@Immutable
data class ConnectedAudioDeviceInfo(
    val hasBluetoothConnectPermission: Boolean = false,
    val isBluetoothEnabled: Boolean = false,
    val isBluetoothConnected: Boolean = false,
    val deviceName: String = "No Bluetooth audio connected",
    val deviceAddress: String = "",
    val deviceKind: AudioDeviceKind = AudioDeviceKind.NONE,
    val connectionTypeLabel: String = "Bluetooth disconnected",
    val profileSummary: String = "A2DP / Hands-Free",
    val batteryPercent: Int? = null,
    val batteryDisplay: String = "Not supported on this device",
    val batteryIsReported: Boolean = false,
    val codec: AudioCodecDetails = AudioCodecDetails.UNSUPPORTED,
    val outputSampleRatesLabel: String = "Not supported on this device",
    val supportsVolumeControl: Boolean = true,
    val currentMediaVolumePct: Int = 0,
    val matchedBrandApp: BrandCompanionApp? = null,
    val installedBrandApps: List<BrandCompanionApp> = emptyList(),
    val serviceUuids: List<String> = emptyList(),
    val brandTelemetry: BrandTelemetrySnapshot? = null,
    val lastRefreshedAtMs: Long = 0L
)

enum class AudioTestStatus(val label: String) {
    NOT_RUN("Not tested"),
    PASS("Passed"),
    ISSUE("Issue found"),
    PARTIAL("Checked")
}

@Immutable
data class MicRecordingItem(
    val id: String,
    val filePath: String,
    val fileName: String,
    val micSourceLabel: String,
    val isBluetoothMic: Boolean,
    val durationMs: Long,
    val sampleRateHz: Int,
    val sizeBytes: Long,
    val createdAtMs: Long
)

@Immutable
data class MediaButtonEventLog(
    val id: Long,
    val keyCode: Int,
    val keyLabel: String,
    val actionLabel: String,
    val timestampMs: Long
)

@Immutable
data class BleSignalDevice(
    val address: String,
    val name: String,
    val rssiDbm: Int,
    val smoothedRssiDbm: Float,
    val proximityLabel: String,
    val strengthFraction: Float,
    val isLikelyConnectedDevice: Boolean,
    val rssiHistory: List<Int>,
    val lastSeenMs: Long
)

enum class EqualizerPreset(val label: String) {
    NORMAL("Normal"),
    BASS("Bass"),
    VOICE("Voice"),
    MOVIE("Movie"),
    CUSTOM("Custom")
}

@Immutable
data class EqualizerUiState(
    val isEqualizerSupported: Boolean = false,
    val supportMessage: String = "Checking audio effects...",
    val usingPreviewSession: Boolean = false,
    val activePreset: EqualizerPreset = EqualizerPreset.NORMAL,
    val isEnabled: Boolean = true,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bandCenterFreqHz: List<Int> = listOf(60, 230, 910, 3600, 14000),
    val bandLevelsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val isBassSupported: Boolean = false,
    val bassStrength: Int = 0, // 0..1000
    val isSurroundSupported: Boolean = false,
    val surroundStrength: Int = 0, // 0..1000
    val isVolumeBoostSupported: Boolean = false,
    val volumeBoostDb: Float = 0f, // capped safely at MAX_SAFE_BOOST_DB (8.0f)
    val hasSavedCustomPreset: Boolean = false,
    val lastSavedMessage: String? = null
) {
    companion object {
        const val MAX_SAFE_BOOST_DB = 8.0f
    }
}

@Immutable
data class AudioAutomationConfig(
    val autoVolumeEnabled: Boolean = false,
    val autoVolumePercent: Int = 60,
    val autoOpenAppEnabled: Boolean = false,
    val autoOpenPackageName: String = "",
    val autoOpenAppLabel: String = "",
    val sleepTimerMinutes: Int = 30,
    val lowBatteryAlertEnabled: Boolean = false,
    val lowBatteryThresholdPct: Int = 20,
    val disconnectAlertEnabled: Boolean = false,
    val listeningReminderEnabled: Boolean = false,
    val listeningReminderMinutes: Int = 60
)

@Immutable
data class LaunchableAudioApp(
    val packageName: String,
    val label: String
)

@Immutable
data class AudioTestSessionResults(
    val leftChannelStatus: AudioTestStatus = AudioTestStatus.NOT_RUN,
    val rightChannelStatus: AudioTestStatus = AudioTestStatus.NOT_RUN,
    val micStatus: AudioTestStatus = AudioTestStatus.NOT_RUN,
    val micSourceUsed: String = "Not tested yet",
    val delayApproxMs: Int? = null,
    val delayMethodNote: String = "Not tested yet",
    val dustTonePlayed: Boolean = false,
    val sweepStatus: AudioTestStatus = AudioTestStatus.NOT_RUN,
    val sweepNotes: String = "Not tested yet",
    val mediaButtonStatus: AudioTestStatus = AudioTestStatus.NOT_RUN,
    val mediaButtonLastKey: String = "None recorded"
)

@Immutable
data class SavedReportItem(
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val createdAtMs: Long
)

enum class AudioToolboxDestination(val title: String) {
    HOME("Audio toolbox"),
    DEVICE_INFO("My Earbuds"),
    EQUALIZER("Equalizer"),
    SOUND_TEST("Sound & sweep test"),
    MIC_TEST("Mic test"),
    DELAY_TEST("Delay test"),
    FIND_DEVICE("Find device"),
    CLEAN_SPEAKER("Clean speaker"),
    BUTTON_TEST("Button test"),
    AUTO_ACTIONS("Auto actions"),
    TEST_REPORT("Test report")
}
