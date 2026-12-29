package com.example.feature.audiotoolbox

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class AudioEqualizerEngine @Inject constructor(
    private val prefs: AudioToolboxPrefs
) {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = 0
    private var attached = false

    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    fun ensureAttached(sessionId: Int = 0) {
        if (attached && currentSessionId == sessionId) return
        releaseEffects()
        currentSessionId = sessionId

        val eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        val bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        @Suppress("DEPRECATION")
        val virt = runCatching { Virtualizer(0, sessionId) }.getOrNull()
        val loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()

        equalizer = eq
        bassBoost = bass
        virtualizer = virt
        loudnessEnhancer = loud
        attached = true

        val saved = prefs.loadCustomEqPreset()
        val eqSupported = eq != null && runCatching { eq.numberOfBands > 0 }.getOrDefault(false)
        val bassSupported = bass != null && runCatching { bass.strengthSupported }.getOrDefault(false)
        val virtSupported = virt != null && runCatching { virt.strengthSupported }.getOrDefault(false)
        val loudSupported = loud != null

        val minMb: Int
        val maxMb: Int
        val freqs: List<Int>
        val initialLevels: List<Int>

        if (eq != null && eqSupported) {
            val range = runCatching { eq.bandLevelRange }.getOrNull()
            minMb = range?.getOrNull(0)?.toInt() ?: -1500
            maxMb = range?.getOrNull(1)?.toInt() ?: 1500
            val count = eq.numberOfBands.toInt().coerceIn(3, 10)
            freqs = List(count) { band ->
                runCatching { (eq.getCenterFreq(band.toShort()) / 1000).coerceAtLeast(20) }.getOrDefault(1000)
            }
            initialLevels = if (saved != null && saved.bandsMb.size == count) {
                saved.bandsMb.map { it.coerceIn(minMb, maxMb) }
            } else {
                List(count) { band ->
                    runCatching { eq.getBandLevel(band.toShort()).toInt() }.getOrDefault(0)
                }
            }
        } else {
            minMb = -1500
            maxMb = 1500
            freqs = listOf(60, 230, 910, 3600, 14000)
            initialLevels = saved?.bandsMb?.takeIf { it.size == 5 } ?: listOf(0, 0, 0, 0, 0)
        }

        val initialPreset = if (saved != null) EqualizerPreset.CUSTOM else EqualizerPreset.NORMAL
        val initialBass = saved?.bassStrength ?: 0
        val initialSurround = saved?.surroundStrength ?: 0
        val initialBoostDb = saved?.volumeBoostDb ?: 0f
        val initialEnabled = saved?.enabled ?: true

        val msg = when {
            eqSupported && sessionId == 0 ->
                "Global audio equalizer active (session 0)"
            eqSupported ->
                "Equalizer attached to in-app preview audio"
            else ->
                "Not supported on this device (system blocked audio effect control)"
        }

        _state.value = EqualizerUiState(
            isEqualizerSupported = eqSupported,
            supportMessage = msg,
            usingPreviewSession = sessionId != 0,
            activePreset = initialPreset,
            isEnabled = initialEnabled,
            minLevelMb = minMb,
            maxLevelMb = maxMb,
            bandCenterFreqHz = freqs,
            bandLevelsMb = initialLevels,
            isBassSupported = bassSupported,
            bassStrength = initialBass,
            isSurroundSupported = virtSupported,
            surroundStrength = initialSurround,
            isVolumeBoostSupported = loudSupported,
            volumeBoostDb = initialBoostDb,
            hasSavedCustomPreset = saved != null,
            lastSavedMessage = null
        )

        if (eqSupported) {
            applyAllToHardware()
        }
    }

    fun selectPreset(preset: EqualizerPreset) {
        val cur = _state.value
        if (preset == EqualizerPreset.CUSTOM) {
            val saved = prefs.loadCustomEqPreset()
            if (saved != null) {
                val matchedBands = if (saved.bandsMb.size == cur.bandCenterFreqHz.size) {
                    saved.bandsMb
                } else cur.bandLevelsMb
                _state.value = cur.copy(
                    activePreset = EqualizerPreset.CUSTOM,
                    bandLevelsMb = matchedBands.map { it.coerceIn(cur.minLevelMb, cur.maxLevelMb) },
                    bassStrength = saved.bassStrength,
                    surroundStrength = saved.surroundStrength,
                    volumeBoostDb = saved.volumeBoostDb,
                    isEnabled = true,
                    lastSavedMessage = null
                )
                applyAllToHardware()
            }
            return
        }

        val count = cur.bandCenterFreqHz.size.coerceAtLeast(1)
        val span = ((cur.maxLevelMb - cur.minLevelMb) / 2).coerceAtLeast(600)
        val curve = presetCurveFractions(preset, count)
        val newBands = curve.map { frac ->
            (frac * span).roundToInt().coerceIn(cur.minLevelMb, cur.maxLevelMb)
        }
        val (bass, surround) = when (preset) {
            EqualizerPreset.NORMAL -> 0 to 0
            EqualizerPreset.BASS -> 550 to 150
            EqualizerPreset.VOICE -> 120 to 180
            EqualizerPreset.MOVIE -> 420 to 620
            EqualizerPreset.CUSTOM -> cur.bassStrength to cur.surroundStrength
        }

        _state.value = cur.copy(
            activePreset = preset,
            isEnabled = true,
            bandLevelsMb = newBands,
            bassStrength = if (cur.isBassSupported) bass else 0,
            surroundStrength = if (cur.isSurroundSupported) surround else 0,
            lastSavedMessage = null
        )
        applyAllToHardware()
    }

    fun updateBandLevel(bandIndex: Int, levelMb: Int) {
        val cur = _state.value
        if (!cur.isEqualizerSupported) return
        if (bandIndex !in cur.bandLevelsMb.indices) return
        val clamped = levelMb.coerceIn(cur.minLevelMb, cur.maxLevelMb)
        val updated = cur.bandLevelsMb.toMutableList().apply { set(bandIndex, clamped) }
        _state.value = cur.copy(
            activePreset = EqualizerPreset.CUSTOM,
            isEnabled = true,
            bandLevelsMb = updated,
            lastSavedMessage = null
        )
        runCatching {
            equalizer?.enabled = true
            equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort())
        }
    }

    fun updateBassStrength(strength: Int) {
        val cur = _state.value
        if (!cur.isBassSupported) return
        val clamped = strength.coerceIn(0, 1000)
        _state.value = cur.copy(
            bassStrength = clamped,
            activePreset = EqualizerPreset.CUSTOM,
            lastSavedMessage = null
        )
        runCatching {
            bassBoost?.enabled = cur.isEnabled && clamped > 0
            bassBoost?.setStrength(clamped.toShort())
        }
    }

    fun updateSurroundStrength(strength: Int) {
        val cur = _state.value
        if (!cur.isSurroundSupported) return
        val clamped = strength.coerceIn(0, 1000)
        _state.value = cur.copy(
            surroundStrength = clamped,
            activePreset = EqualizerPreset.CUSTOM,
            lastSavedMessage = null
        )
        @Suppress("DEPRECATION")
        runCatching {
            virtualizer?.enabled = cur.isEnabled && clamped > 0
            virtualizer?.setStrength(clamped.toShort())
        }
    }

    fun updateVolumeBoostDb(db: Float) {
        val cur = _state.value
        if (!cur.isVolumeBoostSupported) return
        val clamped = db.coerceIn(0f, EqualizerUiState.MAX_SAFE_BOOST_DB)
        _state.value = cur.copy(
            volumeBoostDb = clamped,
            lastSavedMessage = null
        )
        runCatching {
            val gainMb = (clamped * 100f).roundToInt().coerceIn(0, 800)
            loudnessEnhancer?.enabled = cur.isEnabled && gainMb > 0
            loudnessEnhancer?.setTargetGain(gainMb)
        }
    }

    fun setEffectsEnabled(enabled: Boolean) {
        _state.value = _state.value.copy(isEnabled = enabled, lastSavedMessage = null)
        applyAllToHardware()
    }

    fun saveMyPreset() {
        val cur = _state.value
        if (!cur.isEqualizerSupported && !cur.isBassSupported && !cur.isSurroundSupported && !cur.isVolumeBoostSupported) {
            _state.value = cur.copy(lastSavedMessage = "Not supported on this device")
            return
        }
        prefs.saveCustomEqPreset(
            bandsMb = cur.bandLevelsMb,
            bassStrength = cur.bassStrength,
            surroundStrength = cur.surroundStrength,
            volumeBoostDb = cur.volumeBoostDb,
            enabled = cur.isEnabled
        )
        _state.value = cur.copy(
            activePreset = EqualizerPreset.CUSTOM,
            hasSavedCustomPreset = true,
            lastSavedMessage = "Saved your preset locally"
        )
    }

    fun resetToNormal() {
        selectPreset(EqualizerPreset.NORMAL)
        updateVolumeBoostDb(0f)
    }

    private fun applyAllToHardware() {
        val cur = _state.value
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = cur.isEnabled
                cur.bandLevelsMb.forEachIndexed { idx, level ->
                    if (idx < eq.numberOfBands) {
                        eq.setBandLevel(idx.toShort(), level.toShort())
                    }
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = cur.isEnabled && cur.bassStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(cur.bassStrength.coerceIn(0, 1000).toShort())
                }
            }
        }
        @Suppress("DEPRECATION")
        runCatching {
            virtualizer?.let { vz ->
                vz.enabled = cur.isEnabled && cur.surroundStrength > 0
                if (vz.strengthSupported) {
                    vz.setStrength(cur.surroundStrength.coerceIn(0, 1000).toShort())
                }
            }
        }
        runCatching {
            loudnessEnhancer?.let { le ->
                val gainMb = (cur.volumeBoostDb * 100f).roundToInt().coerceIn(0, 800)
                le.enabled = cur.isEnabled && gainMb > 0
                le.setTargetGain(gainMb)
            }
        }
    }

    private fun presetCurveFractions(preset: EqualizerPreset, count: Int): List<Float> {
        val base5 = when (preset) {
            EqualizerPreset.NORMAL -> listOf(0f, 0f, 0f, 0f, 0f)
            EqualizerPreset.BASS -> listOf(0.55f, 0.35f, -0.05f, 0.10f, 0.20f)
            EqualizerPreset.VOICE -> listOf(-0.25f, 0.05f, 0.45f, 0.50f, 0.15f)
            EqualizerPreset.MOVIE -> listOf(0.45f, 0.20f, -0.10f, 0.30f, 0.45f)
            EqualizerPreset.CUSTOM -> listOf(0f, 0f, 0f, 0f, 0f)
        }
        if (count == 5) return base5
        return List(count) { i ->
            val pos = if (count <= 1) 0f else (i.toFloat() / (count - 1)) * 4f
            val lo = pos.toInt().coerceIn(0, 4)
            val hi = (lo + 1).coerceIn(0, 4)
            val frac = pos - lo
            base5[lo] * (1f - frac) + base5[hi] * frac
        }
    }

    fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        @Suppress("DEPRECATION")
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
        attached = false
    }
}
