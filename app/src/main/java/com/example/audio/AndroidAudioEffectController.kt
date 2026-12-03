package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.ChannelConfigSettings
import com.example.model.EchoPreset
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.NativeAudioEffectStatus
import com.example.model.SurroundSettings
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Manages native Android AudioEffect instances (Equalizer, BassBoost, Virtualizer,
 * EnvironmentalReverb / PresetReverb, LoudnessEnhancer, and API 28+ DynamicsProcessing)
 * attached to either global session 0, an external app's audioSessionId, or the internal player.
 */
class AndroidAudioEffectController(
    private val applyFullNativeScale: Boolean = true,
) {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var envReverb: EnvironmentalReverb? = null
    private var presetReverb: PresetReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null

    private var currentSessionId: Int = -1

    @Synchronized
    fun hasAnyEffectAttached(): Boolean =
        dynamicsProcessing != null ||
            equalizer != null ||
            bassBoost != null ||
            virtualizer != null ||
            envReverb != null ||
            presetReverb != null ||
            loudnessEnhancer != null

    @Synchronized
    fun attachToSession(audioSessionId: Int): NativeAudioEffectStatus {
        if (audioSessionId == currentSessionId && hasAnyEffectAttached()) {
            return buildStatus(audioSessionId)
        }
        release()
        currentSessionId = audioSessionId

        if (audioSessionId < 0) {
            return NativeAudioEffectStatus(
                audioSessionId = audioSessionId,
                statusNote = "Waiting for active audio session",
            )
        }

        val notes = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true, 31, // preEq 31 bands (20Hz-20kHz)
                    true, 4,  // mbc 4 bands (DRC / Night Mode / Loudness)
                    false, 0,
                    true,     // limiter (clipping protection)
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, cfg)
            }.onFailure {
                Log.w("RaissaAudioFX", "DynamicsProcessing unavailable on session $audioSessionId: ${it.message}")
            }
        }

        runCatching {
            equalizer = Equalizer(0, audioSessionId)
        }.onFailure {
            notes += "EQ unavailable (${it.javaClass.simpleName})"
        }

        runCatching {
            bassBoost = BassBoost(0, audioSessionId)
        }.onFailure {
            notes += "BassBoost unavailable"
        }

        runCatching {
            virtualizer = Virtualizer(0, audioSessionId)
        }.onFailure {
            notes += "Virtualizer unavailable"
        }

        runCatching {
            envReverb = EnvironmentalReverb(0, audioSessionId)
        }.onFailure {
            runCatching {
                presetReverb = PresetReverb(0, audioSessionId)
            }.onFailure {
                notes += "Reverb unavailable"
            }
        }

        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId)
        }.onFailure {
            notes += "Loudness unavailable"
        }

        return buildStatus(audioSessionId, notes)
    }

    @Synchronized
    fun applySettings(
        appSettings: AppSettings,
        bandMode: EqBandMode,
        bandGainsDb: List<Float>,
        surround: SurroundSettings,
        echo: EchoReverbSettings,
        channelConfig: ChannelConfigSettings,
        enhancer: BassAndEnhancerSettings,
    ) {
        val enabled = appSettings.audioEngineEnabled
        val intensity = (appSettings.masterEffectIntensity / 100f).coerceIn(0f, 1.5f)
        val freqs = EqFrequencies.frequenciesFor(bandMode)

        // Full native scaling for external app sessions and global mix session 0;
        // reduced native scaling when internal RaissaDspProcessor already shapes PCM directly.
        val isExternalOrGlobal = applyFullNativeScale || currentSessionId == 0
        val nativeScale = if (isExternalOrGlobal) intensity else 0.2f * intensity

        // 1. API 28+ DynamicsProcessing (31-band Pre-EQ + 4-band MBC + InputGain + Limiter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.let { dp ->
                runCatching {
                    dp.enabled = enabled
                    val preEq = dp.getPreEqByChannelIndex(0)
                    preEq.isEnabled = enabled
                    val dpBands = preEq.bandCount
                    for (i in 0 until dpBands) {
                        val bandHz = EqFrequencies.BANDS_31.getOrElse(i) { 1000 }
                        val baseGain = interpolateGainAtHz(freqs, bandGainsDb, bandHz)
                        val shapingBoost = computeEnhancerContourDb(bandHz, enhancer)
                        val totalGain = ((baseGain + shapingBoost) * nativeScale).coerceIn(-12f, 12f)
                        preEq.getBand(i).apply {
                            cutoffFrequency = bandHz.toFloat()
                            gain = totalGain
                            isEnabled = true
                        }
                    }
                    dp.setPreEqAllChannelsTo(preEq)

                    // Configure 4-band Multi-Band Compressor for DRC / Loudness / Night Mode / AGC
                    val drcAmt = ((enhancer.dynamicRangeControl + enhancer.loudnessEqualization +
                        enhancer.automaticGainControl + enhancer.audioNormalization) / 400f +
                        if (enhancer.nightListeningMode) (enhancer.nightModeStrength / 140f) else 0f)
                        .coerceIn(0f, 1f) * nativeScale
                    val mbc = dp.getMbcByChannelIndex(0)
                    mbc.isEnabled = enabled && drcAmt > 0.02f
                    val cutoffs = floatArrayOf(180f, 1000f, 4500f, 20000f)
                    for (b in 0 until mbc.bandCount.coerceAtMost(4)) {
                        mbc.getBand(b).apply {
                            isEnabled = true
                            cutoffFrequency = cutoffs[b]
                            attackTime = 12f
                            releaseTime = 120f
                            ratio = 1f + drcAmt * 4.5f
                            threshold = -14f - drcAmt * 18f
                            kneeWidth = 6f
                            noiseGateThreshold = -70f + (enhancer.noiseReduction / 100f) * 24f
                            expanderRatio = 1f + (enhancer.noiseReduction / 100f) * 1.5f
                            preGain = drcAmt * 2.5f
                            postGain = drcAmt * 3.0f
                        }
                    }
                    dp.setMbcAllChannelsTo(mbc)

                    // Input Gain (Volume Booster) + Clipping Protection Limiter
                    val boostDb = (enhancer.volumeBooster / 100f) * 9.0f * nativeScale
                    dp.setInputGainAllChannelsTo(boostDb)

                    val limiter = dp.getLimiterByChannelIndex(0)
                    limiter.isEnabled = enabled
                    limiter.attackTime = 2f
                    limiter.releaseTime = 60f
                    limiter.threshold = -0.5f
                    limiter.ratio = 12f
                    limiter.postGain = 0f
                    dp.setLimiterAllChannelsTo(limiter)
                }
            }
        }

        // 2. Legacy/Companion Native Equalizer (if DynamicsProcessing unavailable or alongside)
        equalizer?.let { eq ->
            runCatching {
                // Avoid double-EQ if DynamicsProcessing is already active on the same session
                val useEq = enabled && dynamicsProcessing == null
                eq.enabled = useEq
                if (useEq) {
                    val numBands = eq.numberOfBands.toInt()
                    val minLevel = eq.bandLevelRange[0].toInt()
                    val maxLevel = eq.bandLevelRange[1].toInt()
                    for (b in 0 until numBands) {
                        val centerHz = (eq.getCenterFreq(b.toShort()) / 1000).coerceAtLeast(20)
                        val interpolatedDb = interpolateGainAtHz(freqs, bandGainsDb, centerHz) +
                            computeEnhancerContourDb(centerHz, enhancer)
                        val targetMb = (interpolatedDb * 100f * nativeScale).roundToInt()
                            .coerceIn(minLevel, maxLevel)
                        eq.setBandLevel(b.toShort(), targetMb.toShort())
                    }
                }
            }
        }

        // 3. Native BassBoost
        bassBoost?.let { bb ->
            runCatching {
                val active = enabled && enhancer.bassBoostEnabled
                bb.enabled = active
                if (bb.strengthSupported && active) {
                    val strength = (((enhancer.bassBoost * 0.6f + enhancer.deepBassEnhancement * 0.4f) / 100f) *
                        1000f * nativeScale).roundToInt().coerceIn(0, 1000)
                    bb.setStrength(strength.toShort())
                }
            }
        }

        // 4. Native Virtualizer (3D Surround + Channel Modes)
        virtualizer?.let { virt ->
            runCatching {
                val active = enabled && (surround.enabled || channelConfig.virtualSpeakerSimulation)
                virt.enabled = active
                if (virt.strengthSupported && active) {
                    val combined = (
                        surround.virtual3dSurround * 0.4f +
                            surround.wideStereo * 0.25f +
                            surround.spatialEnhancement * 0.15f +
                            channelConfig.surroundIntensity * 0.2f
                        ) / 100f
                    val strength = (combined * 1000f * nativeScale).roundToInt().coerceIn(0, 1000)
                    virt.setStrength(strength.toShort())
                }
            }
        }

        // 5. Native EnvironmentalReverb or PresetReverb fallback
        envReverb?.let { rev ->
            runCatching {
                val active = enabled && echo.enabled
                rev.enabled = active
                if (active) {
                    val wetFactor = (echo.wetDryMix / 100f) *
                        ((echo.reverbDepth + echo.echoIntensity) / 200f).coerceIn(0.15f, 1f) * nativeScale
                    rev.decayTime = (350 + echo.delayMs * 4.2f).roundToInt().coerceIn(100, 4500)
                    rev.reverbLevel = (-2200 + wetFactor * 2200f).roundToInt().coerceIn(-9000, 0).toShort()
                    rev.roomLevel = (-1600 + wetFactor * 1400f).roundToInt().coerceIn(-9000, 0).toShort()
                    rev.density = (echo.hallReverb * 10f).roundToInt().coerceIn(0, 1000).toShort()
                    rev.diffusion = (echo.studioReverb * 10f).roundToInt().coerceIn(0, 1000).toShort()
                }
            }
        }
        presetReverb?.let { prev ->
            runCatching {
                val active = enabled && echo.enabled
                prev.enabled = active
                if (active) {
                    prev.preset = when (echo.preset) {
                        EchoPreset.HALL_REVERB, EchoPreset.SUPER_ECHO, EchoPreset.DEEP_ECHO -> PresetReverb.PRESET_LARGEHALL
                        EchoPreset.CINEMA_ECHO -> PresetReverb.PRESET_LARGEROOM
                        EchoPreset.STUDIO_REVERB -> PresetReverb.PRESET_PLATE
                        EchoPreset.ROOM_REVERB -> PresetReverb.PRESET_MEDIUMROOM
                        EchoPreset.CUSTOM -> if (echo.hallReverb > 50f) PresetReverb.PRESET_LARGEHALL else PresetReverb.PRESET_MEDIUMHALL
                        EchoPreset.OFF -> PresetReverb.PRESET_NONE
                    }
                }
            }
        }

        // 6. Native LoudnessEnhancer
        loudnessEnhancer?.let { le ->
            runCatching {
                val active = enabled && (enhancer.volumeBooster > 1f || enhancer.loudnessEqualization > 1f)
                le.enabled = active
                if (active) {
                    val gainMb = ((enhancer.volumeBooster * 9f + enhancer.loudnessEqualization * 5f) *
                        nativeScale).roundToInt().coerceIn(0, 1500)
                    le.setTargetGain(gainMb)
                }
            }
        }
    }

    private fun computeEnhancerContourDb(freqHz: Int, enhancer: BassAndEnhancerSettings): Float {
        var boost = 0f
        if (enhancer.bassBoostEnabled && freqHz <= 125) {
            boost += (enhancer.deepBassEnhancement / 100f) * 3.5f * (1f - freqHz / 160f)
        }
        if (freqHz in 800..4000) {
            boost += (enhancer.dialogueClarity / 100f) * 3.0f + (enhancer.vocalEnhancement / 100f) * 2.0f
        }
        if (freqHz >= 5000) {
            boost += (enhancer.trebleBoost / 100f) * 4.0f
        }
        return boost
    }

    private fun interpolateGainAtHz(freqs: List<Int>, gains: List<Float>, targetHz: Int): Float {
        if (freqs.isEmpty() || gains.isEmpty()) return 0f
        val logTarget = ln(targetHz.coerceAtLeast(20).toFloat())
        val idx = freqs.indexOfFirst { it >= targetHz }
        return when {
            idx <= 0 -> gains.first()
            idx >= gains.size -> gains.last()
            freqs[idx] == targetHz -> gains[idx]
            else -> {
                val f0 = ln(freqs[idx - 1].toFloat())
                val f1 = ln(freqs[idx].toFloat())
                val t = ((logTarget - f0) / (f1 - f0)).coerceIn(0f, 1f)
                gains[idx - 1] * (1f - t) + gains[idx] * t
            }
        }
    }

    private fun buildStatus(sessionId: Int, failureNotes: List<String> = emptyList()): NativeAudioEffectStatus {
        val eqOk = equalizer != null
        val dpOk = dynamicsProcessing != null
        val note = when {
            sessionId == 0 && (eqOk || dpOk) ->
                "Global System Mix (Session 0) Active — Processing compatible apps"
            sessionId == 0 ->
                "Session 0 restricted by device Audio HAL — using captured app sessions"
            eqOk || dpOk ->
                "Active on Session #$sessionId (Native AudioEffect / DynamicsProcessing)"
            failureNotes.isNotEmpty() ->
                "Limited native effect support: ${failureNotes.joinToString()}"
            else ->
                "Active on Session #$sessionId"
        }
        return NativeAudioEffectStatus(
            audioSessionId = sessionId,
            equalizerSupported = eqOk,
            equalizerBands = runCatching { equalizer?.numberOfBands?.toInt() ?: 0 }.getOrDefault(0),
            bassBoostSupported = runCatching { bassBoost?.strengthSupported == true }.getOrDefault(false),
            virtualizerSupported = runCatching { virtualizer?.strengthSupported == true }.getOrDefault(false),
            reverbSupported = envReverb != null || presetReverb != null,
            loudnessSupported = loudnessEnhancer != null,
            dynamicsProcessingSupported = dpOk,
            statusNote = note,
        )
    }

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { envReverb?.release() }
        runCatching { presetReverb?.release() }
        runCatching { loudnessEnhancer?.release() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { dynamicsProcessing?.release() }
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        envReverb = null
        presetReverb = null
        loudnessEnhancer = null
        dynamicsProcessing = null
        currentSessionId = -1
    }
}
