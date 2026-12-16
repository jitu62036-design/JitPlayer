package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import com.example.data.model.EqualizerBandUi
import com.example.data.model.EqualizerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Manages Android native AudioEffects lazily so native Equalizer/BassBoost/Virtualizer handles
 * are ONLY allocated when audio effects are actually enabled. This prevents AudioFlinger/HAL
 * instability and unnecessary DSP CPU overhead during normal playback.
 */
class AudioEffectsManager {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var currentSessionId: Int = 0
    private var attachedSessionId: Int = 0

    private val _state = MutableStateFlow(
        EqualizerState(
            enabled = false,
            supported = true,
            minLevelMb = -1500,
            maxLevelMb = 1500,
            bands = defaultBands(),
            presetName = "Flat",
            bassBoostStrength = 0,
            virtualizerStrength = 0
        )
    )
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    val presets: Map<String, List<Int>> = mapOf(
        "Flat" to listOf(0, 0, 0, 0, 0),
        "Cinema" to listOf(450, 200, -100, 300, 450),
        "Bass Boost" to listOf(800, 500, 100, 0, 100),
        "Vocal" to listOf(-200, 100, 550, 450, 150),
        "Rock" to listOf(500, 250, -150, 300, 550),
        "Electronic" to listOf(650, 350, 0, 250, 600),
        "Classical" to listOf(200, 100, 0, 250, 400)
    )

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        currentSessionId = audioSessionId
        if (!_state.value.enabled) {
            // Defer native audiofx allocation until the user actually enables EQ/FX
            if (attachedSessionId != 0 && attachedSessionId != audioSessionId) {
                releaseNativeHandles()
            }
            return
        }
        if (audioSessionId == attachedSessionId && equalizer != null) return
        attachNativeHandles(audioSessionId)
    }

    @Synchronized
    private fun attachNativeHandles(audioSessionId: Int) {
        releaseNativeHandles()
        if (audioSessionId <= 0) return

        val current = _state.value
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            val range = eq.bandLevelRange
            val rawMin = range.getOrNull(0)?.toInt() ?: -1500
            val rawMax = range.getOrNull(1)?.toInt() ?: 1500
            val minMb = minOf(rawMin, rawMax - 100)
            val maxMb = maxOf(rawMax, minMb + 100)
            val bandCount = eq.numberOfBands.toInt().coerceIn(0, 16)
            val bands = if (bandCount > 0) {
                (0 until bandCount).map { i ->
                    val targetLevel = current.bands.getOrNull(i)?.levelMb?.coerceIn(minMb, maxMb)
                        ?: runCatching { eq.getBandLevel(i.toShort()).toInt() }.getOrDefault(0).coerceIn(minMb, maxMb)
                    runCatching { eq.setBandLevel(i.toShort(), targetLevel.toShort()) }
                    EqualizerBandUi(
                        index = i,
                        centerFreqHz = runCatching { eq.getCenterFreq(i.toShort()) / 1000 }.getOrDefault(1000),
                        levelMb = targetLevel
                    )
                }
            } else {
                defaultBands()
            }
            eq.enabled = current.enabled
            equalizer = eq

            bassBoost = runCatching {
                BassBoost(0, audioSessionId).apply {
                    val active = current.enabled && current.bassBoostStrength > 0
                    enabled = active
                    if (strengthSupported) {
                        setStrength(current.bassBoostStrength.coerceIn(0, 1000).toShort())
                    }
                }
            }.getOrNull()

            virtualizer = runCatching {
                Virtualizer(0, audioSessionId).apply {
                    val active = current.enabled && current.virtualizerStrength > 0
                    enabled = active
                    if (strengthSupported) {
                        setStrength(current.virtualizerStrength.coerceIn(0, 1000).toShort())
                    }
                }
            }.getOrNull()

            attachedSessionId = audioSessionId
            _state.update {
                it.copy(
                    supported = true,
                    minLevelMb = minMb,
                    maxLevelMb = maxMb,
                    bands = bands
                )
            }
        }.onFailure {
            releaseNativeHandles()
            _state.update { it.copy(supported = false) }
        }
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        if (enabled) {
            if (currentSessionId > 0 && (equalizer == null || attachedSessionId != currentSessionId)) {
                attachNativeHandles(currentSessionId)
            } else {
                runCatching { equalizer?.enabled = true }
                runCatching { bassBoost?.enabled = _state.value.bassBoostStrength > 0 }
                runCatching { virtualizer?.enabled = _state.value.virtualizerStrength > 0 }
            }
        } else {
            // Release native handles when disabled to free DSP resources & avoid HAL issues
            releaseNativeHandles()
        }
    }

    @Synchronized
    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minLevelMb, current.maxLevelMb)
        if (bandIndex >= 0 && bandIndex < current.bands.size) {
            runCatching {
                equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort())
            }
        }
        _state.update { state ->
            state.copy(
                presetName = "Custom",
                bands = state.bands.map { band ->
                    if (band.index == bandIndex) band.copy(levelMb = clamped) else band
                }
            )
        }
    }

    @Synchronized
    fun applyPreset(name: String) {
        val values = presets[name] ?: return
        val current = _state.value
        val updatedBands = current.bands.mapIndexed { idx, band ->
            val target = values.getOrElse(idx) { values.last() }
                .coerceIn(current.minLevelMb, current.maxLevelMb)
            runCatching { equalizer?.setBandLevel(band.index.toShort(), target.toShort()) }
            band.copy(levelMb = target)
        }
        _state.update {
            it.copy(
                presetName = name,
                bands = updatedBands
            )
        }
    }

    @Synchronized
    fun setBassBoost(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.update { it.copy(bassBoostStrength = clamped) }
        runCatching {
            bassBoost?.let { bb ->
                bb.enabled = _state.value.enabled && clamped > 0
                if (bb.strengthSupported) bb.setStrength(clamped.toShort())
            }
        }
    }

    @Synchronized
    fun setVirtualizer(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        _state.update { it.copy(virtualizerStrength = clamped) }
        runCatching {
            virtualizer?.let { virt ->
                virt.enabled = _state.value.enabled && clamped > 0
                if (virt.strengthSupported) virt.setStrength(clamped.toShort())
            }
        }
    }

    @Synchronized
    fun restoreSaved(enabled: Boolean, preset: String, bass: Int, virt: Int) {
        _state.update {
            it.copy(
                enabled = enabled,
                bassBoostStrength = bass.coerceIn(0, 1000),
                virtualizerStrength = virt.coerceIn(0, 1000)
            )
        }
        if (presets.containsKey(preset)) {
            applyPreset(preset)
        }
        if (enabled && currentSessionId > 0) {
            attachNativeHandles(currentSessionId)
        }
    }

    @Synchronized
    fun detachActiveEffects() {
        releaseNativeHandles()
    }

    @Synchronized
    fun release() {
        releaseNativeHandles()
        currentSessionId = 0
    }

    private fun releaseNativeHandles() {
        runCatching { equalizer?.enabled = false }
        runCatching { bassBoost?.enabled = false }
        runCatching { virtualizer?.enabled = false }
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        attachedSessionId = 0
    }

    private fun defaultBands(): List<EqualizerBandUi> = listOf(
        EqualizerBandUi(0, 60, 0),
        EqualizerBandUi(1, 230, 0),
        EqualizerBandUi(2, 910, 0),
        EqualizerBandUi(3, 3600, 0),
        EqualizerBandUi(4, 14000, 0)
    )
}
