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

        val sessionId = if (audioSessionId > 0) audioSessionId else 3

        runCatching {
            equalizer = Equalizer(0, sessionId).apply { enabled = config.enabled }
        }.onFailure {
            runCatching {
                equalizer = Equalizer(0, 0).apply { enabled = config.enabled }
            }.onFailure {
                equalizer = null
            }
        }

        runCatching {
            bassBoost = BassBoost(0, sessionId).apply {
                enabled = config.enabled && config.bassBoostStrength > 0
                if (enabled) {
                    val boost = if (config.surroundMode == SurroundMode.DTS_SURROUND || config.surroundMode == SurroundMode.DTX_SURROUND) {
                        (config.bassBoostStrength * 12).toShort().coerceIn(0, 1000)
                    } else {
                        (config.bassBoostStrength * 10).toShort().coerceIn(0, 1000)
                    }
                    setStrength(boost)
                }
            }
        }.onFailure {
            bassBoost = null
        }

        runCatching {
            virtualizer = Virtualizer(0, sessionId).apply {
                enabled = config.enabled && config.surroundStrength > 0
                if (enabled) {
                    val baseStr = config.surroundStrength
                    val multiplier = when (config.surroundMode) {
                        SurroundMode.STANDARD -> 10
                        SurroundMode.SURROUND_PLUS -> 12
                        SurroundMode.SURROUND_ULTRA_PRO -> 15
                        SurroundMode.DTS_SURROUND -> 18
                        SurroundMode.DTX_SURROUND -> 20
                    }
                    val finalStr = (baseStr * multiplier / 10).toShort().coerceIn(0, 1000)
                    setStrength(finalStr)
                }
            }
        }.onFailure {
            virtualizer = null
        }

        runCatching {
            presetReverb = PresetReverb(0, sessionId).apply {
                enabled = config.enabled && config.reverbPreset != 0 && !config.echoEnabled
                if (enabled) {
                    preset = config.reverbPreset.toShort()
                }
            }
        }.onFailure {
            presetReverb = null
        }

        runCatching {
            environmentalReverb = EnvironmentalReverb(0, sessionId).apply {
                enabled = config.enabled && config.echoEnabled
                if (enabled) {
                    val echoLevel = (config.echoStrength * 30 - 3000).toShort().coerceIn(-4000, 1000)
                    roomLevel = echoLevel
                    decayTime = (300 + config.echoStrength * 15).toInt()
                }
            }
        }.onFailure {
            environmentalReverb = null
        }

        applyConfig(config)
        Log.i(TAG, "AudioEqualizerEngine configured for session $sessionId")
    }

    fun applyConfig(config: AudioEqualizerConfig) {
        runCatching {
            equalizer?.apply {
                enabled = config.enabled
                if (config.enabled) {
                    val numBands = numberOfBands.toInt()
                    val bandGains = config.bandGains.toMutableList()

                    // If DTS or DTX Surround is active, enhance surround/rear channels and lower center speaker frequency (1kHz-2kHz)
                    if (config.surroundMode == SurroundMode.DTS_SURROUND || config.surroundMode == SurroundMode.DTX_SURROUND) {
                        if (bandGains.size >= 10) {
                            // Lower center speaker / vocal region (500Hz to 2kHz -> indices 4, 5, 6)
                            bandGains[4] = bandGains[4] - 1.0f
                            bandGains[5] = bandGains[5] - 1.8f
                            bandGains[6] = bandGains[6] - 1.5f
                            // Boost outer surround/high and low frequencies for cinematic spread
                            bandGains[0] = bandGains[0] + 1.5f
                            bandGains[1] = bandGains[1] + 1.0f
                            bandGains[8] = bandGains[8] + 1.5f
                            bandGains[9] = bandGains[9] + 2.0f
                        }
                    }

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
                    val boost = if (config.surroundMode == SurroundMode.DTS_SURROUND || config.surroundMode == SurroundMode.DTX_SURROUND) {
                        (config.bassBoostStrength * 12).toShort().coerceIn(0, 1000)
                    } else {
                        (config.bassBoostStrength * 10).toShort().coerceIn(0, 1000)
                    }
                    setStrength(boost)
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
                        SurroundMode.DTS_SURROUND -> 18
                        SurroundMode.DTX_SURROUND -> 20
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
