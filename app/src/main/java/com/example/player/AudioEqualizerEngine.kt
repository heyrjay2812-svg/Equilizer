package com.example.player

import android.media.audiofx.BassBoost
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.util.Log
import com.example.model.AudioEqualizerConfig
import com.example.model.SurroundMode
import kotlin.math.roundToInt

class AudioEqualizerEngine {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var presetReverb: PresetReverb? = null
    private var environmentalReverb: EnvironmentalReverb? = null
    private var currentSessionId: Int = 0

    fun attachSession(audioSessionId: Int, config: AudioEqualizerConfig) {
        if (audioSessionId <= 0 && currentSessionId == audioSessionId && equalizer != null) return
        release()
        currentSessionId = audioSessionId

        val sessionId = if (audioSessionId > 0) audioSessionId else 0

        // Safely initialize Equalizer
        runCatching {
            equalizer = Equalizer(0, sessionId).apply { enabled = config.enabled }
        }.onFailure { err ->
            Log.w(TAG, "Equalizer init skipped/unsupported safely: ${err.message}")
        }

        // Safely initialize BassBoost
        runCatching {
            bassBoost = BassBoost(0, sessionId).apply {
                enabled = config.enabled && config.bassBoostStrength > 0
                if (enabled) {
                    setStrength((config.bassBoostStrength * 10).toShort().coerceIn(0, 1000))
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "BassBoost init skipped/unsupported safely: ${err.message}")
        }

        // Safely initialize Virtualizer (Standard, Surround Plus, Surround Ultra Pro)
        runCatching {
            virtualizer = Virtualizer(0, sessionId).apply {
                enabled = config.enabled && config.surroundStrength > 0
                if (enabled) {
                    val baseStr = config.surroundStrength
                    val multiplier = when (config.surroundMode) {
                        SurroundMode.STANDARD -> 10
                        SurroundMode.SURROUND_PLUS -> 12
                        SurroundMode.SURROUND_ULTRA_PRO -> 15
                    }
                    val finalStr = (baseStr * multiplier / 10).toShort().coerceIn(0, 1000)
                    setStrength(finalStr)
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Virtualizer init skipped/unsupported safely: ${err.message}")
        }

        // Safely initialize PresetReverb
        runCatching {
            presetReverb = PresetReverb(0, sessionId).apply {
                enabled = config.enabled && config.reverbPreset != 0 && !config.echoEnabled
                if (enabled) {
                    preset = config.reverbPreset.toShort()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "PresetReverb init skipped/unsupported safely: ${err.message}")
        }

        // Safely initialize EnvironmentalReverb for Echo effect
        runCatching {
            environmentalReverb = EnvironmentalReverb(0, sessionId).apply {
                enabled = config.enabled && config.echoEnabled
                if (enabled) {
                    val echoLevel = (config.echoStrength * 30 - 3000).toShort().coerceIn(-4000, 1000)
                    roomLevel = echoLevel
                    decayTime = (300 + config.echoStrength * 15).toInt()
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "EnvironmentalReverb (Echo) init skipped/unsupported safely: ${err.message}")
        }

        applyConfig(config)
        Log.i(TAG, "AudioEqualizerEngine attached to session $sessionId successfully")
    }

    fun applyConfig(config: AudioEqualizerConfig) {
        runCatching {
            equalizer?.apply {
                enabled = config.enabled
                if (config.enabled) {
                    val numBands = numberOfBands.toInt()
                    val bandGains = config.bandGains
                    for (i in 0 until numBands) {
                        if (i < bandGains.size) {
                            val dB = bandGains[i].coerceIn(-15f, 15f)
                            val mb = (dB * 100f).roundToInt().toShort()
                            val range = bandLevelRange
                            val clamped = mb.coerceIn(range[0], range[1])
                            setBandLevel(i.toShort(), clamped)
                        }
                    }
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
                    val baseStr = config.surroundStrength
                    val multiplier = when (config.surroundMode) {
                        SurroundMode.STANDARD -> 10
                        SurroundMode.SURROUND_PLUS -> 12
                        SurroundMode.SURROUND_ULTRA_PRO -> 15
                    }
                    val finalStr = (baseStr * multiplier / 10).toShort().coerceIn(0, 1000)
                    setStrength(finalStr)
                }
            }

            presetReverb?.apply {
                enabled = config.enabled && config.reverbPreset != 0 && !config.echoEnabled
                if (enabled) {
                    preset = config.reverbPreset.toShort()
                }
            }

            environmentalReverb?.apply {
                enabled = config.enabled && config.echoEnabled
                if (enabled) {
                    val echoLevel = (config.echoStrength * 30 - 3000).toShort().coerceIn(-4000, 1000)
                    roomLevel = echoLevel
                    decayTime = (300 + config.echoStrength * 15).toInt()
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
            environmentalReverb?.release()
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        presetReverb = null
        environmentalReverb = null
        currentSessionId = 0
    }

    companion object {
        private const val TAG = "AudioEqualizerEngine"
    }
}
