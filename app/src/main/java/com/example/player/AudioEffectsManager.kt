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

class AudioEffectsManager {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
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

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == attachedSessionId) return
        release()
        attachedSessionId = audioSessionId

        val current = _state.value
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            val range = eq.bandLevelRange
            val minMb = range[0].toInt()
            val maxMb = range[1].toInt()
            val bandCount = eq.numberOfBands.toInt()
            val bands = (0 until bandCount).map { i ->
                val targetLevel = current.bands.getOrNull(i)?.levelMb?.coerceIn(minMb, maxMb)
                    ?: eq.getBandLevel(i.toShort()).toInt()
                runCatching { eq.setBandLevel(i.toShort(), targetLevel.toShort()) }
                EqualizerBandUi(
                    index = i,
                    centerFreqHz = eq.getCenterFreq(i.toShort()) / 1000,
                    levelMb = targetLevel
                )
            }
            eq.enabled = current.enabled
            equalizer = eq

            val bass = runCatching {
                BassBoost(0, audioSessionId).apply {
                    enabled = current.enabled && current.bassBoostStrength > 0
                    if (strengthSupported) {
                        setStrength(current.bassBoostStrength.coerceIn(0, 1000).toShort())
                    }
                }
            }.getOrNull()
            bassBoost = bass

            val virt = runCatching {
                Virtualizer(0, audioSessionId).apply {
                    enabled = current.enabled && current.virtualizerStrength > 0
                    if (strengthSupported) {
                        setStrength(current.virtualizerStrength.coerceIn(0, 1000).toShort())
                    }
                }
            }.getOrNull()
            virtualizer = virt

            _state.update {
                it.copy(
                    supported = true,
                    minLevelMb = minMb,
                    maxLevelMb = maxMb,
                    bands = bands
                )
            }
        }.onFailure {
            _state.update { it.copy(supported = false) }
        }
    }

    fun setEnabled(enabled: Boolean) {
        _state.update { it.copy(enabled = enabled) }
        runCatching { equalizer?.enabled = enabled }
        runCatching { bassBoost?.enabled = enabled && _state.value.bassBoostStrength > 0 }
        runCatching { virtualizer?.enabled = enabled && _state.value.virtualizerStrength > 0 }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        val current = _state.value
        val clamped = levelMb.coerceIn(current.minLevelMb, current.maxLevelMb)
        runCatching {
            equalizer?.setBandLevel(bandIndex.toShort(), clamped.toShort())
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

    fun restoreSaved(enabled: Boolean, preset: String, bass: Int, virt: Int) {
        setEnabled(enabled)
        if (presets.containsKey(preset)) applyPreset(preset)
        setBassBoost(bass)
        setVirtualizer(virt)
    }

    fun release() {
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
