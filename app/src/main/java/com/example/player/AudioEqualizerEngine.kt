package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.util.Log
import com.example.model.AudioEqualizerConfig
import com.example.model.AudioPreset
import kotlin.math.roundToInt

class AudioEqualizerEngine {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var presetReverb: PresetReverb? = null
    private var currentSessionId: Int = 0

    fun attachSession(audioSessionId: Int, config: AudioEqualizerConfig) {
        if (audioSessionId <= 0 && currentSessionId == audioSessionId && equalizer != null) return
        release()
        currentSessionId = audioSessionId
        runCatching {
            // Attach to specific audio session, with fallback to global session 0 if allowed
            val sessionId = if (audioSessionId > 0) audioSessionId else 0
            equalizer = Equalizer(0, sessionId).apply { enabled = config.enabled }
            bassBoost = BassBoost(0, sessionId).apply {
                enabled = config.enabled && config.bassBoostStrength > 0
                if (enabled) {
                    setStrength((config.bassBoostStrength * 10).toShort().coerceIn(0, 1000))
                }
            }
            virtualizer = Virtualizer(0, sessionId).apply {
                enabled = config.enabled && config.surroundStrength > 0
                if (enabled) {
                    setStrength((config.surroundStrength * 10).toShort().coerceIn(0, 1000))
                }
            }
            presetReverb = PresetReverb(0, sessionId).apply {
                enabled = config.enabled && config.reverbPreset != 0
                if (enabled) {
                    preset = config.reverbPreset.toShort()
                }
            }
            applyConfig(config)
            Log.i(TAG, "AudioEqualizer attached successfully to session $sessionId")
        }.onFailure { err ->
            Log.w(TAG, "AudioEqualizer attach failed safely: ${err.message}")
        }
    }

    fun applyConfig(config: AudioEqualizerConfig) {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = config.enabled
            if (!config.enabled) return@runCatching

            val numBands = eq.numberOfBands.toInt()
            val bandGains = config.bandGains
            for (i in 0 until numBands) {
                if (i < bandGains.size) {
                    // map -15f..+15f dB to millibels (-1500 to 1500)
                    val dB = bandGains[i].coerceIn(-15f, 15f)
                    val mb = (dB * 100f).roundToInt().toShort()
                    val range = eq.bandLevelRange
                    val clamped = mb.coerceIn(range[0], range[1])
                    eq.setBandLevel(i.toShort(), clamped)
                }
            }

            bassBoost?.apply {
                enabled = config.enabled && config.bassBoostStrength > 0
                if (enabled) {
                    setStrength((config.bassBoostStrength * 10).toShort().coerceIn(0, 1000))
                }
            }

            virtualizer?.apply {
                enabled = config.enabled && config.surroundStrength > 0
                if (enabled) {
                    setStrength((config.surroundStrength * 10).toShort().coerceIn(0, 1000))
                }
            }

            presetReverb?.apply {
                enabled = config.enabled && config.reverbPreset != 0
                if (enabled) {
                    preset = config.reverbPreset.toShort()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "AudioEqualizer applyConfig error: ${err.message}")
        }
    }

    fun release() {
        runCatching {
            equalizer?.release()
            bassBoost?.release()
            virtualizer?.release()
            presetReverb?.release()
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        presetReverb = null
        currentSessionId = 0
    }

    companion object {
        private const val TAG = "AudioEqualizerEngine"
    }
}
