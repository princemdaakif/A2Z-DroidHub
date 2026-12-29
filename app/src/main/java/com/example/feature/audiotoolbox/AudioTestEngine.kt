package com.example.feature.audiotoolbox

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

@Singleton
class AudioTestEngine @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val recordingsDir = File(context.filesDir, "audio_toolbox_recordings").apply { mkdirs() }

    private var toneJob: Job? = null
    private var activeTrack: AudioTrack? = null
    private var micJob: Job? = null
    private var activeRecord: AudioRecord? = null
    private var playbackPlayer: MediaPlayer? = null
    private var delayLoopJob: Job? = null

    private val _isPlayingTone = MutableStateFlow(false)
    val isPlayingTone: StateFlow<Boolean> = _isPlayingTone.asStateFlow()

    private val _activeChannelLabel = MutableStateFlow("")
    val activeChannelLabel: StateFlow<String> = _activeChannelLabel.asStateFlow()

    private val _sweepFrequencyHz = MutableStateFlow(440)
    val sweepFrequencyHz: StateFlow<Int> = _sweepFrequencyHz.asStateFlow()

    private val _sweepProgress = MutableStateFlow(0f)
    val sweepProgress: StateFlow<Float> = _sweepProgress.asStateFlow()

    private val _dustProgress = MutableStateFlow(0f)
    val dustProgress: StateFlow<Float> = _dustProgress.asStateFlow()

    private val _isRecordingMic = MutableStateFlow(false)
    val isRecordingMic: StateFlow<Boolean> = _isRecordingMic.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _micRecordDurationMs = MutableStateFlow(0L)
    val micRecordDurationMs: StateFlow<Long> = _micRecordDurationMs.asStateFlow()

    private val _activeMicSourceLabel = MutableStateFlow("Checking input...")
    val activeMicSourceLabel: StateFlow<String> = _activeMicSourceLabel.asStateFlow()

    private val _isUsingBluetoothMic = MutableStateFlow(false)
    val isUsingBluetoothMic: StateFlow<Boolean> = _isUsingBluetoothMic.asStateFlow()

    private val _playingRecordingId = MutableStateFlow<String?>(null)
    val playingRecordingId: StateFlow<String?> = _playingRecordingId.asStateFlow()

    private val _recordings = MutableStateFlow<List<MicRecordingItem>>(emptyList())
    val recordings: StateFlow<List<MicRecordingItem>> = _recordings.asStateFlow()

    private val _delayFlashPulse = MutableStateFlow(false)
    val delayFlashPulse: StateFlow<Boolean> = _delayFlashPulse.asStateFlow()

    private val _delayBeepTimestampNs = MutableStateFlow(0L)
    val delayBeepTimestampNs: StateFlow<Long> = _delayBeepTimestampNs.asStateFlow()

    private val _hardwareLatencyEstimateMs = MutableStateFlow<Int?>(null)
    val hardwareLatencyEstimateMs: StateFlow<Int?> = _hardwareLatencyEstimateMs.asStateFlow()

    init {
        refreshSavedRecordings()
    }

    fun playStereoChannelTest(
        left: Boolean,
        right: Boolean,
        amplitude: Float = 0.22f,
        durationMs: Long = 1200L,
        frequencyHz: Double = 440.0,
        label: String
    ) {
        stopTonePlayback()
        val safeAmp = amplitude.coerceIn(0.06f, 0.80f).toDouble()
        _isPlayingTone.value = true
        _activeChannelLabel.value = label

        toneJob = engineScope.launch {
            val sr = 44100
            val totalFrames = ((sr * durationMs) / 1000L).toInt().coerceAtLeast(1024)
            val pcm = ShortArray(totalFrames * 2)
            val fadeFrames = (sr * 0.025).toInt().coerceAtLeast(1)
            for (i in 0 until totalFrames) {
                val env = when {
                    i < fadeFrames -> i.toDouble() / fadeFrames
                    i > totalFrames - fadeFrames -> (totalFrames - i).toDouble() / fadeFrames
                    else -> 1.0
                }
                val s = (sin(2.0 * PI * frequencyHz * i / sr) * safeAmp * env * Short.MAX_VALUE)
                    .toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
                pcm[i * 2] = if (left) s else 0
                pcm[i * 2 + 1] = if (right) s else 0
            }
            streamStereoPcmBlocking(sr, pcm)
            _isPlayingTone.value = false
            _activeChannelLabel.value = ""
        }
    }

    fun playAlternatingLeftRight(amplitude: Float = 0.22f) {
        stopTonePlayback()
        val safeAmp = amplitude.coerceIn(0.06f, 0.80f).toDouble()
        _isPlayingTone.value = true
        _activeChannelLabel.value = "Alternating Left -> Right"

        toneJob = engineScope.launch {
            val sr = 44100
            val halfFrames = (sr * 0.85).toInt()
            val gapFrames = (sr * 0.15).toInt()
            val totalFrames = halfFrames * 2 + gapFrames
            val pcm = ShortArray(totalFrames * 2)
            val fadeFrames = (sr * 0.02).toInt().coerceAtLeast(1)

            for (i in 0 until halfFrames) {
                val env = when {
                    i < fadeFrames -> i.toDouble() / fadeFrames
                    i > halfFrames - fadeFrames -> (halfFrames - i).toDouble() / fadeFrames
                    else -> 1.0
                }
                val s = (sin(2.0 * PI * 440.0 * i / sr) * safeAmp * env * Short.MAX_VALUE).toInt().toShort()
                pcm[i * 2] = s
                pcm[i * 2 + 1] = 0
            }
            val rightStart = halfFrames + gapFrames
            for (i in 0 until halfFrames) {
                val env = when {
                    i < fadeFrames -> i.toDouble() / fadeFrames
                    i > halfFrames - fadeFrames -> (halfFrames - i).toDouble() / fadeFrames
                    else -> 1.0
                }
                val s = (sin(2.0 * PI * 523.25 * i / sr) * safeAmp * env * Short.MAX_VALUE).toInt().toShort()
                pcm[(rightStart + i) * 2] = 0
                pcm[(rightStart + i) * 2 + 1] = s
            }
            streamStereoPcmBlocking(sr, pcm)
            _isPlayingTone.value = false
            _activeChannelLabel.value = ""
        }
    }

    fun startFrequencySweep(
        amplitude: Float = 0.22f,
        minHz: Double = 20.0,
        maxHz: Double = 18000.0,
        durationSeconds: Double = 12.0
    ) {
        stopTonePlayback()
        val safeAmp = amplitude.coerceIn(0.06f, 0.75f).toDouble()
        _isPlayingTone.value = true
        _activeChannelLabel.value = "Frequency Sweep"
        _sweepProgress.value = 0f

        toneJob = engineScope.launch {
            val sr = 44100
            val chunkFrames = 2048
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(chunkFrames * 4)

            val track = createMusicTrack(sr, minBuf) ?: run {
                _isPlayingTone.value = false
                return@launch
            }
            activeTrack = track

            val totalFrames = (sr * durationSeconds).toInt().coerceAtLeast(sr)
            val pcm = ShortArray(chunkFrames * 2)
            var frame = 0
            var phase = 0.0
            val k = ln(maxHz / minHz)

            try {
                track.play()
                while (isActive && frame < totalFrames) {
                    val count = minOf(chunkFrames, totalFrames - frame)
                    for (i in 0 until count) {
                        val t = (frame + i).toDouble() / totalFrames.toDouble()
                        val freq = minHz * exp(k * t)
                        phase += 2.0 * PI * freq / sr
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                        val fade = when {
                            frame + i < 1000 -> (frame + i) / 1000.0
                            totalFrames - (frame + i) < 1000 -> (totalFrames - (frame + i)) / 1000.0
                            else -> 1.0
                        }
                        val sample = (sin(phase) * safeAmp * fade * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        pcm[i * 2] = sample
                        pcm[i * 2 + 1] = sample
                    }
                    val tMid = (frame + count / 2).toDouble() / totalFrames.toDouble()
                    _sweepFrequencyHz.value = (minHz * exp(k * tMid)).roundToInt()
                    _sweepProgress.value = tMid.toFloat().coerceIn(0f, 1f)
                    track.write(pcm, 0, count * 2)
                    frame += count
                }
            } catch (_: CancellationException) {
            } finally {
                releaseTrack(track)
                _isPlayingTone.value = false
                _activeChannelLabel.value = ""
                _sweepProgress.value = 0f
            }
        }
    }

    fun playSingleFrequency(hz: Int, amplitude: Float = 0.22f, durationMs: Long = 1000L) {
        _sweepFrequencyHz.value = hz.coerceIn(20, 18000)
        playStereoChannelTest(
            left = true,
            right = true,
            amplitude = amplitude,
            durationMs = durationMs,
            frequencyHz = hz.toDouble(),
            label = "$hz Hz tone"
        )
    }

    fun startDustAndWaterTone(amplitude: Float = 0.28f, durationSeconds: Int = 8) {
        stopTonePlayback()
        val safeAmp = amplitude.coerceIn(0.10f, 0.85f).toDouble()
        _isPlayingTone.value = true
        _activeChannelLabel.value = "Speaker Dust & Water Eject"
        _dustProgress.value = 0f

        toneJob = engineScope.launch {
            val sr = 44100
            val chunkFrames = 2048
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(chunkFrames * 4)

            val track = createMusicTrack(sr, minBuf) ?: run {
                _isPlayingTone.value = false
                return@launch
            }
            activeTrack = track

            val totalFrames = sr * durationSeconds.coerceIn(4, 20)
            val pcm = ShortArray(chunkFrames * 2)
            var frame = 0
            var phase = 0.0

            try {
                track.play()
                while (isActive && frame < totalFrames) {
                    val count = minOf(chunkFrames, totalFrames - frame)
                    for (i in 0 until count) {
                        val globalFrame = frame + i
                        val sec = globalFrame.toDouble() / sr
                        // Pulsed 165 Hz core + slight 145..215 Hz sweep pulse to shake speaker mesh safely
                        val pulseWindow = (0.65 + 0.35 * sin(2.0 * PI * 2.2 * sec))
                        val freq = 165.0 + 25.0 * sin(2.0 * PI * 0.6 * sec)
                        phase += 2.0 * PI * freq / sr
                        if (phase > 2.0 * PI) phase -= 2.0 * PI
                        val fade = when {
                            globalFrame < 1200 -> globalFrame / 1200.0
                            totalFrames - globalFrame < 1200 -> (totalFrames - globalFrame) / 1200.0
                            else -> 1.0
                        }
                        val sample = (sin(phase) * safeAmp * pulseWindow * fade * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                        pcm[i * 2] = sample
                        pcm[i * 2 + 1] = sample
                    }
                    _dustProgress.value = (frame.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f)
                    track.write(pcm, 0, count * 2)
                    frame += count
                }
            } catch (_: CancellationException) {
            } finally {
                releaseTrack(track)
                _isPlayingTone.value = false
                _activeChannelLabel.value = ""
                _dustProgress.value = 0f
            }
        }
    }

    fun startDelaySyncLoop(amplitude: Float = 0.24f, visualDelayMs: Int = 0) {
        stopDelaySyncLoop()
        val safeAmp = amplitude.coerceIn(0.08f, 0.75f).toDouble()
        delayLoopJob = engineScope.launch {
            val sr = 44100
            val beepFrames = (sr * 0.09).toInt()
            val beepPcm = ShortArray(beepFrames * 2)
            for (i in 0 until beepFrames) {
                val env = (1.0 - (i.toDouble() / beepFrames))
                val s = (sin(2.0 * PI * 1000.0 * i / sr) * safeAmp * env * Short.MAX_VALUE).toInt().toShort()
                beepPcm[i * 2] = s
                beepPcm[i * 2 + 1] = s
            }
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(beepFrames * 4)

            while (isActive) {
                val track = createMusicTrack(sr, minBuf)
                if (track != null) {
                    activeTrack = track
                    val hwLatency = readAudioTrackLatencyMs(track, sr, minBuf)
                    _hardwareLatencyEstimateMs.value = hwLatency

                    val flashDelay = visualDelayMs.coerceIn(0, 500).toLong()
                    launch {
                        if (flashDelay > 0L) delay(flashDelay)
                        _delayFlashPulse.value = true
                        delay(130L)
                        _delayFlashPulse.value = false
                    }

                    _delayBeepTimestampNs.value = System.nanoTime()
                    runCatching {
                        track.play()
                        track.write(beepPcm, 0, beepPcm.size)
                        delay(110L)
                    }
                    releaseTrack(track)
                }
                delay(920L)
            }
        }
    }

    fun stopDelaySyncLoop() {
        delayLoopJob?.cancel()
        delayLoopJob = null
        _delayFlashPulse.value = false
        releaseTrack(activeTrack)
        activeTrack = null
    }

    @Suppress("DEPRECATION")
    private fun readAudioTrackLatencyMs(track: AudioTrack, sampleRate: Int, bufBytes: Int): Int? {
        val reflective = runCatching {
            val m = track.javaClass.getMethod("getLatency")
            (m.invoke(track) as? Int)?.takeIf { it in 5..1500 }
        }.getOrNull()
        if (reflective != null) return reflective

        val audioTimestamp = AudioTimestamp()
        if (track.getTimestamp(audioTimestamp)) {
            val bufFrames = bufBytes / 4
            return ((bufFrames.toFloat() / sampleRate.toFloat()) * 1000f).roundToInt().coerceIn(10, 400)
        }
        return null
    }

    @SuppressLint("MissingPermission")
    fun detectCurrentInputSourceLabel(preferBluetoothMic: Boolean): Pair<String, Boolean> {
        val am = audioManager ?: return "Phone Built-in Mic" to false
        val inputs = runCatching {
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).toList()
        }.getOrDefault(emptyList())

        val btInput = inputs.firstOrNull { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        if (preferBluetoothMic && btInput != null) {
            val name = btInput.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Bluetooth"
            val tag = if (btInput.type == AudioDeviceInfo.TYPE_BLE_HEADSET) "LE Audio Mic" else "Bluetooth Mic"
            return "$tag ($name)" to true
        }
        val wiredInput = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        if (wiredInput != null) {
            val name = wiredInput.productName?.toString()?.takeIf { it.isNotBlank() } ?: "Wired Headset"
            return "Wired / USB Mic ($name)" to false
        }
        return "Phone Built-in Mic" to false
    }

    @SuppressLint("MissingPermission")
    fun startMicRecord(preferBluetoothMic: Boolean, onFinished: (MicRecordingItem?) -> Unit = {}) {
        stopMicRecord()
        stopRecordingPlayback()
        _isRecordingMic.value = true
        _micRecordDurationMs.value = 0L

        micJob = engineScope.launch {
            val am = audioManager
            var scoActivated = false
            var selectedBleOrScoInput: AudioDeviceInfo? = null

            if (am != null && preferBluetoothMic) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val commDevices = runCatching { am.availableCommunicationDevices }.getOrDefault(emptyList())
                    val btComm = commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                    if (btComm != null) {
                        runCatching {
                            am.mode = AudioManager.MODE_IN_COMMUNICATION
                            scoActivated = am.setCommunicationDevice(btComm)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    if (am.isBluetoothScoAvailableOffCall) {
                        runCatching {
                            am.mode = AudioManager.MODE_IN_COMMUNICATION
                            am.startBluetoothSco()
                            am.isBluetoothScoOn = true
                            scoActivated = true
                        }
                    }
                }
                if (scoActivated) delay(450L)
            }

            if (am != null && preferBluetoothMic) {
                selectedBleOrScoInput = runCatching {
                    am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    }
                }.getOrNull()
            }

            val sr = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val sourceType = if (preferBluetoothMic && (scoActivated || selectedBleOrScoInput != null)) {
                MediaRecorder.AudioSource.VOICE_COMMUNICATION
            } else {
                MediaRecorder.AudioSource.MIC
            }

            val recorder = runCatching {
                AudioRecord(
                    sourceType,
                    sr,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
            }.getOrNull()

            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                cleanupScoRouting(am)
                _isRecordingMic.value = false
                onFinished(null)
                return@launch
            }

            if (selectedBleOrScoInput != null) {
                runCatching { recorder.preferredDevice = selectedBleOrScoInput }
            }

            activeRecord = recorder
            val rawOut = ByteArrayOutputStream()
            val buf = ShortArray(minBuf / 2)
            val maxDurationMs = 15_000L
            val startMs = System.currentTimeMillis()
            var detectedLabel = detectCurrentInputSourceLabel(preferBluetoothMic)
            _activeMicSourceLabel.value = detectedLabel.first
            _isUsingBluetoothMic.value = detectedLabel.second

            try {
                recorder.startRecording()
                var checkedRouted = false
                while (isActive && _isRecordingMic.value) {
                    val elapsed = System.currentTimeMillis() - startMs
                    _micRecordDurationMs.value = elapsed
                    if (elapsed >= maxDurationMs) break

                    val read = recorder.read(buf, 0, buf.size)
                    if (read > 0) {
                        if (!checkedRouted) {
                            checkedRouted = true
                            val routed = runCatching { recorder.routedDevice }.getOrNull()
                            if (routed != null) {
                                detectedLabel = describeInputDevice(routed)
                                _activeMicSourceLabel.value = detectedLabel.first
                                _isUsingBluetoothMic.value = detectedLabel.second
                            }
                        }
                        var peak = 0
                        for (i in 0 until read) {
                            val s = buf[i].toInt()
                            peak = maxOf(peak, abs(s))
                            rawOut.write(s and 0xFF)
                            rawOut.write((s shr 8) and 0xFF)
                        }
                        _micLevel.value = (peak / 18000f).coerceIn(0f, 1f)
                    }
                }
            } catch (_: CancellationException) {
            } finally {
                runCatching { recorder.stop() }
                runCatching { recorder.release() }
                activeRecord = null
                cleanupScoRouting(am)
                _isRecordingMic.value = false
                _micLevel.value = 0f
            }

            val pcmBytes = rawOut.toByteArray()
            val item = if (pcmBytes.size > 1600) {
                saveWavRecording(
                    pcmBytes = pcmBytes,
                    sampleRate = sr,
                    micSourceLabel = detectedLabel.first,
                    isBluetoothMic = detectedLabel.second
                )
            } else null

            refreshSavedRecordings()
            onFinished(item)
        }
    }

    fun stopMicRecord() {
        _isRecordingMic.value = false
        micJob?.cancel()
        micJob = null
        runCatching { activeRecord?.stop() }
        runCatching { activeRecord?.release() }
        activeRecord = null
        _micLevel.value = 0f
        cleanupScoRouting(audioManager)
    }

    private fun cleanupScoRouting(am: AudioManager?) {
        if (am == null) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                am.isBluetoothScoOn = false
                @Suppress("DEPRECATION")
                am.stopBluetoothSco()
            }
            am.mode = AudioManager.MODE_NORMAL
        }
    }

    private fun describeInputDevice(dev: AudioDeviceInfo): Pair<String, Boolean> {
        val product = dev.productName?.toString()?.takeIf { it.isNotBlank() }
        return when (dev.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
                ("Bluetooth Mic${if (product != null) " ($product)" else ""}") to true
            AudioDeviceInfo.TYPE_BLE_HEADSET ->
                ("LE Audio Mic${if (product != null) " ($product)" else ""}") to true
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET ->
                ("Wired / USB Mic${if (product != null) " ($product)" else ""}") to false
            else -> "Phone Built-in Mic" to false
        }
    }

    private fun saveWavRecording(
        pcmBytes: ByteArray,
        sampleRate: Int,
        micSourceLabel: String,
        isBluetoothMic: Boolean
    ): MicRecordingItem? {
        return runCatching {
            val stamp = System.currentTimeMillis()
            val file = File(recordingsDir, "mic_test_$stamp.wav")
            FileOutputStream(file).use { out ->
                writeWavHeader(out, pcmBytes.size.toLong(), sampleRate, 1, 16)
                out.write(pcmBytes)
            }
            val metaFile = File(recordingsDir, "mic_test_$stamp.json")
            val durationMs = ((pcmBytes.size / 2L) * 1000L / sampleRate).coerceAtLeast(100L)
            val obj = JSONObject().apply {
                put("source", micSourceLabel)
                put("btMic", isBluetoothMic)
                put("durationMs", durationMs)
                put("sampleRate", sampleRate)
            }
            metaFile.writeText(obj.toString())

            MicRecordingItem(
                id = file.nameWithoutExtension,
                filePath = file.absolutePath,
                fileName = file.name,
                micSourceLabel = micSourceLabel,
                isBluetoothMic = isBluetoothMic,
                durationMs = durationMs,
                sampleRateHz = sampleRate,
                sizeBytes = file.length(),
                createdAtMs = stamp
            )
        }.getOrNull()
    }

    fun refreshSavedRecordings() {
        val items = recordingsDir.listFiles()
            ?.filter { it.isFile && it.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val metaFile = File(recordingsDir, "${file.nameWithoutExtension}.json")
                val meta = if (metaFile.exists()) runCatching { JSONObject(metaFile.readText()) }.getOrNull() else null
                val dur = meta?.optLong("durationMs", 0L)?.takeIf { it > 0L }
                    ?: (((file.length() - 44L).coerceAtLeast(0L) / 32L))
                MicRecordingItem(
                    id = file.nameWithoutExtension,
                    filePath = file.absolutePath,
                    fileName = file.name,
                    micSourceLabel = meta?.optString("source", "Recorded on phone") ?: "Recorded on phone",
                    isBluetoothMic = meta?.optBoolean("btMic", false) ?: false,
                    durationMs = dur,
                    sampleRateHz = meta?.optInt("sampleRate", 16000) ?: 16000,
                    sizeBytes = file.length(),
                    createdAtMs = file.lastModified()
                )
            } ?: emptyList()
        _recordings.value = items
    }

    fun playRecording(item: MicRecordingItem) {
        if (_playingRecordingId.value == item.id) {
            stopRecordingPlayback()
            return
        }
        stopRecordingPlayback()
        val file = File(item.filePath)
        if (!file.exists()) {
            refreshSavedRecordings()
            return
        }
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    stopRecordingPlayback()
                }
                start()
            }
            playbackPlayer = mp
            _playingRecordingId.value = item.id
        }.onFailure {
            stopRecordingPlayback()
        }
    }

    fun stopRecordingPlayback() {
        runCatching { playbackPlayer?.stop() }
        runCatching { playbackPlayer?.release() }
        playbackPlayer = null
        _playingRecordingId.value = null
    }

    fun deleteRecording(item: MicRecordingItem) {
        if (_playingRecordingId.value == item.id) {
            stopRecordingPlayback()
        }
        runCatching { File(item.filePath).delete() }
        runCatching { File(recordingsDir, "${item.id}.json").delete() }
        refreshSavedRecordings()
    }

    fun deleteAllRecordings() {
        stopRecordingPlayback()
        recordingsDir.listFiles()?.forEach { runCatching { it.delete() } }
        refreshSavedRecordings()
    }

    fun stopTonePlayback() {
        toneJob?.cancel()
        toneJob = null
        releaseTrack(activeTrack)
        activeTrack = null
        _isPlayingTone.value = false
        _activeChannelLabel.value = ""
        _sweepProgress.value = 0f
        _dustProgress.value = 0f
    }

    fun stopAllAudio() {
        stopTonePlayback()
        stopDelaySyncLoop()
        stopMicRecord()
        stopRecordingPlayback()
    }

    private fun createMusicTrack(sampleRate: Int, bufferSizeBytes: Int): AudioTrack? {
        return runCatching {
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
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(bufferSizeBytes)
                .build()
        }.getOrNull()
    }

    private suspend fun streamStereoPcmBlocking(sampleRate: Int, pcm: ShortArray) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val track = createMusicTrack(sampleRate, minBuf) ?: return
        activeTrack = track
        try {
            track.play()
            var offset = 0
            while (offset < pcm.size && toneJob?.isActive == true) {
                val n = minOf(2048, pcm.size - offset)
                val written = track.write(pcm, offset, n)
                if (written <= 0) break
                offset += written
            }
            delay(180L)
        } catch (_: CancellationException) {
        } finally {
            releaseTrack(track)
        }
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        runCatching { track.pause() }
        runCatching { track.flush() }
        runCatching { track.stop() }
        runCatching { track.release() }
    }

    private fun writeWavHeader(
        out: FileOutputStream,
        pcmLength: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val totalDataLen = pcmLength + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        header[4] = (totalDataLen and 0xff).toByte()
        header[5] = ((totalDataLen shr 8) and 0xff).toByte()
        header[6] = ((totalDataLen shr 16) and 0xff).toByte()
        header[7] = ((totalDataLen shr 24) and 0xff).toByte()
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        header[16] = 16; header[17] = 0; header[18] = 0; header[19] = 0
        header[20] = 1; header[21] = 0
        header[22] = channels.toByte(); header[23] = 0
        header[24] = (sampleRate and 0xff).toByte()
        header[25] = ((sampleRate shr 8) and 0xff).toByte()
        header[26] = ((sampleRate shr 16) and 0xff).toByte()
        header[27] = ((sampleRate shr 24) and 0xff).toByte()
        header[28] = (byteRate and 0xff).toByte()
        header[29] = ((byteRate shr 8) and 0xff).toByte()
        header[30] = ((byteRate shr 16) and 0xff).toByte()
        header[31] = ((byteRate shr 24) and 0xff).toByte()
        header[32] = (channels * bitsPerSample / 8).toByte(); header[33] = 0
        header[34] = bitsPerSample.toByte(); header[35] = 0
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        header[40] = (pcmLength and 0xff).toByte()
        header[41] = ((pcmLength shr 8) and 0xff).toByte()
        header[42] = ((pcmLength shr 16) and 0xff).toByte()
        header[43] = ((pcmLength shr 24) and 0xff).toByte()
        out.write(header, 0, 44)
    }

    @SuppressLint("MissingPermission")
    fun readConnectedDeviceBluetoothMicAvailability(): Boolean {
        val btMgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btMgr?.adapter ?: return false
        if (!adapter.isEnabled) return false
        val am = audioManager ?: return false
        return runCatching {
            am.getDevices(AudioManager.GET_DEVICES_INPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        }.getOrDefault(false)
    }
}
