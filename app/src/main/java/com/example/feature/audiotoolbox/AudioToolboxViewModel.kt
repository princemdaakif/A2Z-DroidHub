package com.example.feature.audiotoolbox

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.view.KeyEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audioadapter.api.AdapterCommandResult
import com.example.audioadapter.api.AdapterRegistryDescriptor
import com.example.audioadapter.api.AncControlMode
import com.example.feature.home.widget.WidgetPinOutcome
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@HiltViewModel
class AudioToolboxViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val deviceRepo: AudioDeviceInfoRepository,
    private val brandAdapterManager: BrandAdapterManager,
    private val testEngine: AudioTestEngine,
    private val eqEngine: AudioEqualizerEngine,
    private val bleFinder: BleSignalFinderEngine,
    private val pdfGenerator: AudioTestReportPdfGenerator,
    private val prefs: AudioToolboxPrefs
) : ViewModel() {

    private val _deviceInfo = MutableStateFlow(ConnectedAudioDeviceInfo())
    val deviceInfo: StateFlow<ConnectedAudioDeviceInfo> = _deviceInfo.asStateFlow()

    val equalizerState: StateFlow<EqualizerUiState> = eqEngine.state

    val isPlayingTone: StateFlow<Boolean> = testEngine.isPlayingTone
    val activeChannelLabel: StateFlow<String> = testEngine.activeChannelLabel
    val sweepFrequencyHz: StateFlow<Int> = testEngine.sweepFrequencyHz
    val sweepProgress: StateFlow<Float> = testEngine.sweepProgress
    val dustProgress: StateFlow<Float> = testEngine.dustProgress
    val isRecordingMic: StateFlow<Boolean> = testEngine.isRecordingMic
    val micLevel: StateFlow<Float> = testEngine.micLevel
    val micRecordDurationMs: StateFlow<Long> = testEngine.micRecordDurationMs
    val activeMicSourceLabel: StateFlow<String> = testEngine.activeMicSourceLabel
    val isUsingBluetoothMic: StateFlow<Boolean> = testEngine.isUsingBluetoothMic
    val playingRecordingId: StateFlow<String?> = testEngine.playingRecordingId
    val recordings: StateFlow<List<MicRecordingItem>> = testEngine.recordings
    val delayFlashPulse: StateFlow<Boolean> = testEngine.delayFlashPulse
    val delayBeepTimestampNs: StateFlow<Long> = testEngine.delayBeepTimestampNs
    val hardwareLatencyEstimateMs: StateFlow<Int?> = testEngine.hardwareLatencyEstimateMs

    val isBleScanning: StateFlow<Boolean> = bleFinder.isScanning
    val bleStatusMessage: StateFlow<String> = bleFinder.statusMessage
    val bleDevices: StateFlow<List<BleSignalDevice>> = bleFinder.devices

    val sleepTimerRemainingMs: StateFlow<Long> = AudioToolboxMonitorService.sleepTimerRemainingMs
    val listeningSessionSeconds: StateFlow<Long> = AudioToolboxMonitorService.listeningSessionSeconds
    val monitorServiceRunning: StateFlow<Boolean> = AudioToolboxMonitorService.isRunning

    private val _automationConfig = MutableStateFlow(prefs.loadAutomationConfig())
    val automationConfig: StateFlow<AudioAutomationConfig> = _automationConfig.asStateFlow()

    private val _launchableApps = MutableStateFlow<List<LaunchableAudioApp>>(emptyList())
    val launchableApps: StateFlow<List<LaunchableAudioApp>> = _launchableApps.asStateFlow()

    private val _testResults = MutableStateFlow(AudioTestSessionResults())
    val testResults: StateFlow<AudioTestSessionResults> = _testResults.asStateFlow()

    private val _savedReports = MutableStateFlow<List<SavedReportItem>>(emptyList())
    val savedReports: StateFlow<List<SavedReportItem>> = _savedReports.asStateFlow()

    private val _buttonEvents = MutableStateFlow<List<MediaButtonEventLog>>(emptyList())
    val buttonEvents: StateFlow<List<MediaButtonEventLog>> = _buttonEvents.asStateFlow()

    private val _toneVolume = MutableStateFlow(0.22f) // Low volume by default for ear safety
    val toneVolume: StateFlow<Float> = _toneVolume.asStateFlow()

    private val _preferBluetoothMic = MutableStateFlow(true)
    val preferBluetoothMic: StateFlow<Boolean> = _preferBluetoothMic.asStateFlow()

    private val _previewAudioPlaying = MutableStateFlow(false)
    val previewAudioPlaying: StateFlow<Boolean> = _previewAudioPlaying.asStateFlow()

    private val _shopName = MutableStateFlow(prefs.loadShopName())
    val shopName: StateFlow<String> = _shopName.asStateFlow()

    private val _technicianName = MutableStateFlow(prefs.loadTechnicianName())
    val technicianName: StateFlow<String> = _technicianName.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _sanitizedExportText = MutableStateFlow<String?>(null)
    val sanitizedExportText: StateFlow<String?> = _sanitizedExportText.asStateFlow()

    private val _connectPopupDevice = MutableStateFlow<ConnectedAudioDeviceInfo?>(null)
    val connectPopupDevice: StateFlow<ConnectedAudioDeviceInfo?> = _connectPopupDevice.asStateFlow()

    val registeredAdapters: List<AdapterRegistryDescriptor>
        get() = brandAdapterManager.listRegisteredDescriptors()

    private var lastObservedConnectedKey: String? = null
    private var hasCompletedInitialInspect = false

    private var previewJob: Job? = null
    private var previewTrack: AudioTrack? = null

    init {
        refreshDeviceInfo()
        eqEngine.ensureAttached(0)
        refreshSavedReports()
        refreshMicSourcePreview()
    }

    fun refreshDeviceInfo() {
        viewModelScope.launch {
            val info = deviceRepo.inspectConnectedDevice()
            _deviceInfo.value = info
            val currentKey = if (info.isBluetoothConnected) "${info.deviceName}|${info.deviceKind.name}" else null
            if (hasCompletedInitialInspect && currentKey != null && currentKey != lastObservedConnectedKey) {
                _connectPopupDevice.value = info
            }
            lastObservedConnectedKey = currentKey
            hasCompletedInitialInspect = true
            refreshMicSourcePreview()
            AudioToolboxWidgetUpdater.triggerImmediate(context)
        }
    }

    fun dismissConnectPopup() {
        _connectPopupDevice.value = null
    }

    fun setToneVolume(vol: Float) {
        _toneVolume.value = vol.coerceIn(0.06f, 0.85f)
    }

    fun playLeftTest() {
        testEngine.playStereoChannelTest(
            left = true,
            right = false,
            amplitude = _toneVolume.value,
            durationMs = 1300L,
            frequencyHz = 440.0,
            label = "Left Channel (440 Hz)"
        )
    }

    fun playRightTest() {
        testEngine.playStereoChannelTest(
            left = false,
            right = true,
            amplitude = _toneVolume.value,
            durationMs = 1300L,
            frequencyHz = 523.25,
            label = "Right Channel (523 Hz)"
        )
    }

    fun playBothTest() {
        testEngine.playStereoChannelTest(
            left = true,
            right = true,
            amplitude = _toneVolume.value,
            durationMs = 1300L,
            frequencyHz = 440.0,
            label = "Both Channels Stereo"
        )
    }

    fun playAlternatingTest() {
        testEngine.playAlternatingLeftRight(amplitude = _toneVolume.value)
    }

    fun startFrequencySweep() {
        testEngine.startFrequencySweep(amplitude = _toneVolume.value)
    }

    fun playSingleFrequency(hz: Int) {
        testEngine.playSingleFrequency(hz = hz, amplitude = _toneVolume.value)
    }

    fun startDustTone(amplitude: Float = _toneVolume.value) {
        _testResults.value = _testResults.value.copy(dustTonePlayed = true)
        testEngine.startDustAndWaterTone(amplitude = amplitude)
    }

    fun stopTonePlayback() {
        testEngine.stopTonePlayback()
    }

    fun setPreferBluetoothMic(prefer: Boolean) {
        _preferBluetoothMic.value = prefer
        refreshMicSourcePreview()
    }

    fun refreshMicSourcePreview() {
        val (label, isBt) = testEngine.detectCurrentInputSourceLabel(_preferBluetoothMic.value)
        // Only overwrite idle source label when not actively recording
        if (!testEngine.isRecordingMic.value) {
            // Keep testResults updated on recordings; engine exposes live active source
        }
        viewModelScope.launch {
            // Force refresh mic availability if needed
            val btMicAvailable = withContext(Dispatchers.IO) {
                testEngine.readConnectedDeviceBluetoothMicAvailability()
            }
            if (!btMicAvailable && _preferBluetoothMic.value && label.startsWith("Phone")) {
                // Keep honest label
            }
            Unit
        }
    }

    fun getPredictedMicLabel(): Pair<String, Boolean> =
        testEngine.detectCurrentInputSourceLabel(_preferBluetoothMic.value)

    fun toggleMicRecording() {
        if (testEngine.isRecordingMic.value) {
            testEngine.stopMicRecord()
        } else {
            testEngine.startMicRecord(preferBluetoothMic = _preferBluetoothMic.value) { saved ->
                if (saved != null) {
                    _testResults.value = _testResults.value.copy(
                        micStatus = AudioTestStatus.PASS,
                        micSourceUsed = saved.micSourceLabel
                    )
                    _statusBanner.value = "Saved recording (${saved.micSourceLabel})"
                }
            }
        }
    }

    fun playRecording(item: MicRecordingItem) {
        testEngine.playRecording(item)
    }

    fun deleteRecording(item: MicRecordingItem) {
        testEngine.deleteRecording(item)
        _statusBanner.value = "Recording deleted"
    }

    fun deleteAllRecordings() {
        testEngine.deleteAllRecordings()
        _statusBanner.value = "All recordings deleted"
    }

    fun startDelaySyncLoop(visualOffsetMs: Int) {
        testEngine.startDelaySyncLoop(amplitude = _toneVolume.value, visualDelayMs = visualOffsetMs)
    }

    fun stopDelaySyncLoop() {
        testEngine.stopDelaySyncLoop()
    }

    fun recordApproxDelay(approxMs: Int, methodNote: String) {
        _testResults.value = _testResults.value.copy(
            delayApproxMs = approxMs.coerceIn(0, 2000),
            delayMethodNote = methodNote
        )
    }

    fun markLeftStatus(status: AudioTestStatus) {
        _testResults.value = _testResults.value.copy(leftChannelStatus = status)
    }

    fun markRightStatus(status: AudioTestStatus) {
        _testResults.value = _testResults.value.copy(rightChannelStatus = status)
    }

    fun markMicStatus(status: AudioTestStatus) {
        val src = _testResults.value.micSourceUsed.takeIf { it != "Not tested yet" }
            ?: getPredictedMicLabel().first
        _testResults.value = _testResults.value.copy(micStatus = status, micSourceUsed = src)
    }

    fun markSweepStatus(status: AudioTestStatus, notes: String) {
        _testResults.value = _testResults.value.copy(sweepStatus = status, sweepNotes = notes)
    }

    fun markMediaButtonStatus(status: AudioTestStatus) {
        val last = _buttonEvents.value.firstOrNull()?.keyLabel ?: _testResults.value.mediaButtonLastKey
        _testResults.value = _testResults.value.copy(
            mediaButtonStatus = status,
            mediaButtonLastKey = last
        )
    }

    fun recordMediaKeyEvent(keyCode: Int, action: Int) {
        val keyLabel = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "Play / Pause"
            KeyEvent.KEYCODE_MEDIA_PLAY -> "Play"
            KeyEvent.KEYCODE_MEDIA_PAUSE -> "Pause"
            KeyEvent.KEYCODE_MEDIA_NEXT -> "Next Track"
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "Previous Track"
            KeyEvent.KEYCODE_HEADSETHOOK -> "Headset Button"
            KeyEvent.KEYCODE_VOLUME_UP -> "Volume Up"
            KeyEvent.KEYCODE_VOLUME_DOWN -> "Volume Down"
            KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST -> "Voice Assistant"
            else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
        }
        val actionLabel = if (action == KeyEvent.ACTION_DOWN) "Pressed" else "Released"
        val entry = MediaButtonEventLog(
            id = System.nanoTime(),
            keyCode = keyCode,
            keyLabel = keyLabel,
            actionLabel = actionLabel,
            timestampMs = System.currentTimeMillis()
        )
        _buttonEvents.value = (listOf(entry) + _buttonEvents.value).take(20)
        _testResults.value = _testResults.value.copy(
            mediaButtonStatus = AudioTestStatus.PASS,
            mediaButtonLastKey = keyLabel
        )
    }

    // Equalizer actions
    fun ensureEqualizerAttachedGlobal() {
        stopInAppEqPreview()
        eqEngine.ensureAttached(0)
    }

    fun toggleInAppEqPreview() {
        if (_previewAudioPlaying.value) {
            stopInAppEqPreview()
            eqEngine.ensureAttached(0)
            return
        }
        _previewAudioPlaying.value = true
        previewJob = viewModelScope.launch(Dispatchers.IO) {
            val sr = 44100
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf)
                    .build()
            }.getOrNull()

            if (track == null) {
                _previewAudioPlaying.value = false
                return@launch
            }
            previewTrack = track
            eqEngine.ensureAttached(track.audioSessionId)

            val chunkFrames = 2048
            val buf = ShortArray(chunkFrames * 2)
            var frame = 0
            try {
                track.play()
                while (isActive && _previewAudioPlaying.value) {
                    for (i in 0 until chunkFrames) {
                        val t = (frame + i).toDouble() / sr
                        // Rich multi-harmonic warm chord so Bass / EQ / Surround differences are audible
                        val bass = sin(2.0 * PI * 75.0 * t) * 0.35
                        val root = sin(2.0 * PI * 220.0 * t) * 0.25
                        val fifth = sin(2.0 * PI * 329.63 * t) * 0.18
                        val hi = sin(2.0 * PI * 2640.0 * t) * 0.09
                        val lSample = ((bass + root + fifth * 0.9 + hi) * 0.32 * Short.MAX_VALUE).toInt().toShort()
                        val rSample = ((bass + root * 0.95 + fifth + hi * 0.85) * 0.32 * Short.MAX_VALUE).toInt().toShort()
                        buf[i * 2] = lSample
                        buf[i * 2 + 1] = rSample
                    }
                    track.write(buf, 0, buf.size)
                    frame += chunkFrames
                }
            } finally {
                runCatching { track.pause(); track.flush(); track.stop(); track.release() }
                previewTrack = null
                _previewAudioPlaying.value = false
            }
        }
    }

    fun stopInAppEqPreview() {
        _previewAudioPlaying.value = false
        previewJob?.cancel()
        previewJob = null
        runCatching { previewTrack?.pause(); previewTrack?.flush(); previewTrack?.stop(); previewTrack?.release() }
        previewTrack = null
    }

    fun selectPreset(preset: EqualizerPreset) = eqEngine.selectPreset(preset)
    fun updateBandLevel(index: Int, levelMb: Int) = eqEngine.updateBandLevel(index, levelMb)
    fun updateBassStrength(strength: Int) = eqEngine.updateBassStrength(strength)
    fun updateSurroundStrength(strength: Int) = eqEngine.updateSurroundStrength(strength)
    fun updateVolumeBoostDb(db: Float) = eqEngine.updateVolumeBoostDb(db)
    fun setEqEnabled(enabled: Boolean) = eqEngine.setEffectsEnabled(enabled)
    fun saveEqPreset() = eqEngine.saveMyPreset()
    fun resetEq() = eqEngine.resetToNormal()

    // BLE Find Device
    fun startBleSignalScan() {
        val info = _deviceInfo.value
        bleFinder.startScan(info.deviceAddress, info.deviceName)
    }

    fun stopBleSignalScan() {
        bleFinder.stopScan()
    }

    // Brand app launch & modular brand adapter commands
    fun openBrandApp(app: BrandCompanionApp) {
        if (!deviceRepo.launchPackage(app.packageName)) {
            _statusBanner.value = "Could not open ${app.appName}"
        }
    }

    fun setNativeAncMode(mode: AncControlMode) {
        val probe = deviceRepo.lastProbeContext ?: return
        viewModelScope.launch {
            when (val res = brandAdapterManager.setAncMode(probe, mode)) {
                is AdapterCommandResult.Success -> {
                    _statusBanner.value = res.message
                    refreshDeviceInfo()
                }
                is AdapterCommandResult.Unsupported -> _statusBanner.value = res.reason
                is AdapterCommandResult.Error -> _statusBanner.value = res.reason
            }
        }
    }

    fun triggerNativeFindBuds(ringLeft: Boolean, ringRight: Boolean, active: Boolean) {
        val probe = deviceRepo.lastProbeContext ?: return
        viewModelScope.launch {
            when (val res = brandAdapterManager.triggerFindBudsRing(probe, ringLeft, ringRight, active)) {
                is AdapterCommandResult.Success -> _statusBanner.value = res.message
                is AdapterCommandResult.Unsupported -> _statusBanner.value = res.reason
                is AdapterCommandResult.Error -> _statusBanner.value = res.reason
            }
        }
    }

    fun updateNativeTouchControl(slotId: String, actionLabel: String) {
        val probe = deviceRepo.lastProbeContext ?: return
        viewModelScope.launch {
            when (val res = brandAdapterManager.updateTouchControl(probe, slotId, actionLabel)) {
                is AdapterCommandResult.Success -> {
                    _statusBanner.value = res.message
                    refreshDeviceInfo()
                }
                is AdapterCommandResult.Unsupported -> _statusBanner.value = res.reason
                is AdapterCommandResult.Error -> _statusBanner.value = res.reason
            }
        }
    }

    fun selectNativeBrandEqPreset(presetName: String) {
        val probe = deviceRepo.lastProbeContext ?: return
        viewModelScope.launch {
            when (val res = brandAdapterManager.selectNativeEqPreset(probe, presetName)) {
                is AdapterCommandResult.Success -> {
                    _statusBanner.value = res.message
                    refreshDeviceInfo()
                }
                is AdapterCommandResult.Unsupported -> _statusBanner.value = res.reason
                is AdapterCommandResult.Error -> _statusBanner.value = res.reason
            }
        }
    }

    fun openSanitizedBluetoothExport() {
        _sanitizedExportText.value = brandAdapterManager.buildSanitizedExportText(_deviceInfo.value)
    }

    fun dismissSanitizedBluetoothExport() {
        _sanitizedExportText.value = null
    }

    fun copySanitizedBluetoothExport() {
        val text = _sanitizedExportText.value ?: brandAdapterManager.buildSanitizedExportText(_deviceInfo.value)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Bluetooth Info (Addresses Removed)", text))
        _statusBanner.value = "Copied Bluetooth info (addresses removed)"
    }

    fun shareSanitizedBluetoothExport() {
        val text = _sanitizedExportText.value ?: brandAdapterManager.buildSanitizedExportText(_deviceInfo.value)
        if (!brandAdapterManager.shareSanitizedBluetoothInfo(text)) {
            _statusBanner.value = "No app available to share text"
        }
    }

    // Automation
    fun loadMusicAppsIfNeeded() {
        if (_launchableApps.value.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _launchableApps.value = deviceRepo.loadLaunchableMusicAndAudioApps()
        }
    }

    fun updateAutomationConfig(transform: (AudioAutomationConfig) -> AudioAutomationConfig) {
        val updated = transform(_automationConfig.value)
        _automationConfig.value = updated
        prefs.saveAutomationConfig(updated)
        AudioToolboxMonitorService.syncAutomationService(context, prefs)
    }

    fun startSleepTimer(minutes: Int) {
        updateAutomationConfig { it.copy(sleepTimerMinutes = minutes.coerceIn(5, 240)) }
        AudioToolboxMonitorService.startSleepTimer(context, minutes)
        _statusBanner.value = "Sleep timer set for $minutes min"
    }

    fun cancelSleepTimer() {
        AudioToolboxMonitorService.cancelSleepTimer(context)
        _statusBanner.value = "Sleep timer cancelled"
    }

    // Shop Report PDF & Widget
    fun updateShopInfo(shop: String, technician: String) {
        _shopName.value = shop
        _technicianName.value = technician
        prefs.saveShopDefaults(shop, technician)
    }

    fun generateShopReportPdf(customerLabel: String, notes: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = pdfGenerator.generateReportPdf(
                deviceInfo = _deviceInfo.value,
                results = _testResults.value,
                shopName = _shopName.value,
                technicianName = _technicianName.value,
                customerLabel = customerLabel,
                notes = notes
            )
            withContext(Dispatchers.Main) {
                res.onSuccess { item ->
                    refreshSavedReports()
                    _statusBanner.value = "PDF created: ${item.fileName}"
                    pdfGenerator.shareReportPdf(item)
                }.onFailure { err ->
                    _statusBanner.value = err.message ?: "Failed to create PDF report"
                }
            }
        }
    }

    fun refreshSavedReports() {
        _savedReports.value = pdfGenerator.listSavedReports()
    }

    fun shareReport(item: SavedReportItem) {
        if (!pdfGenerator.shareReportPdf(item)) {
            _statusBanner.value = "Unable to share report"
        }
    }

    fun openReport(item: SavedReportItem) {
        if (!pdfGenerator.openReportPdf(item)) {
            _statusBanner.value = "No PDF viewer app found — try Share instead"
        }
    }

    fun deleteReport(item: SavedReportItem) {
        pdfGenerator.deleteReport(item)
        refreshSavedReports()
        _statusBanner.value = "Report deleted"
    }

    fun requestPinHomeWidget(): WidgetPinOutcome {
        return AudioToolboxWidgetUpdater.requestPinWidget(context)
    }

    fun setTestMediaVolumePercent(pct: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        if (am.isVolumeFixed) return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = ((pct.coerceIn(0, 100) / 100f) * max).roundToInt().coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        refreshDeviceInfo()
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun stopAllActiveAudioAndScans() {
        testEngine.stopAllAudio()
        bleFinder.stopScan()
        stopInAppEqPreview()
    }

    override fun onCleared() {
        stopAllActiveAudioAndScans()
        super.onCleared()
    }
}
