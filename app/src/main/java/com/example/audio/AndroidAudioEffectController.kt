package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.ChannelConfigSettings
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.NativeAudioEffectStatus
import com.example.model.SurroundSettings
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Manages native Android AudioEffect instances (Equalizer, BassBoost, Virtualizer,
 * EnvironmentalReverb, LoudnessEnhancer, and API 28+ DynamicsProcessing) attached
 * to the active audioSessionId, reporting true hardware/OS effect capabilities.
 */
class AndroidAudioEffectController {

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var envReverb: EnvironmentalReverb? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var dynamicsProcessing: DynamicsProcessing? = null

    private var currentSessionId: Int = -1

    @Synchronized
    fun attachToSession(audioSessionId: Int): NativeAudioEffectStatus {
        if (audioSessionId == currentSessionId && (equalizer != null || dynamicsProcessing != null)) {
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
            notes += "EnvReverb unavailable"
        }

        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId)
        }.onFailure {
            notes += "Loudness unavailable"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                val cfg = DynamicsProcessing.Config.Builder(
                    DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                    2,
                    true, 31, // preEq 31 bands
                    true, 4,  // mbc 4 bands
                    false, 0,
                    true,     // limiter
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, cfg)
            }.onFailure {
                Log.w("RaissaAudioFX", "DynamicsProcessing unavailable on session $audioSessionId: ${it.message}")
            }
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

        // When our internal RaissaDspProcessor is already processing PCM directly on our player's
        // session, keep native Android AudioEffect bands subtle or synced without double-clipping;
        // when attached to external session 0, apply full native hardware AudioEffect parameters!
        val isExternalSystemSession = currentSessionId == 0
        val nativeScale = if (isExternalSystemSession) intensity else 0.25f * intensity

        // 1. Native Equalizer
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = enabled
                val numBands = eq.numberOfBands.toInt()
                val minLevel = eq.bandLevelRange[0].toInt()
                val maxLevel = eq.bandLevelRange[1].toInt()
                for (b in 0 until numBands) {
                    val centerHz = (eq.getCenterFreq(b.toShort()) / 1000).coerceAtLeast(20)
                    val interpolatedDb = interpolateGainAtHz(freqs, bandGainsDb, centerHz)
                    val targetMb = (interpolatedDb * 100f * nativeScale).roundToInt()
                        .coerceIn(minLevel, maxLevel)
                    eq.setBandLevel(b.toShort(), targetMb.toShort())
                }
            }
        }

        // 2. API 28+ DynamicsProcessing (31-band Pre-EQ + MBC + Limiter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.let { dp ->
                runCatching {
                    dp.enabled = enabled
                    val preEq = dp.getPreEqByChannelIndex(0)
                    val preEqR = dp.getPreEqByChannelIndex(1)
                    preEq.isEnabled = enabled
                    preEqR.isEnabled = enabled
                    val dpBands = preEq.bandCount
                    for (i in 0 until dpBands) {
                        val bandHz = EqFrequencies.BANDS_31.getOrElse(i) { 1000 }
                        val gain = interpolateGainAtHz(freqs, bandGainsDb, bandHz) * nativeScale
                        preEq.getBand(i).apply {
                            cutoffFrequency = bandHz.toFloat()
                            this.gain = gain.coerceIn(-12f, 12f)
                            isEnabled = true
                        }
                        preEqR.getBand(i).apply {
                            cutoffFrequency = bandHz.toFloat()
                            this.gain = gain.coerceIn(-12f, 12f)
                            isEnabled = true
                        }
                    }
                    dp.setPreEqAllChannelsTo(preEq)

                    val limiter = dp.getLimiterByChannelIndex(0)
                    limiter.isEnabled = enabled
                    limiter.threshold = -0.5f
                    limiter.ratio = 10f
                    dp.setLimiterAllChannelsTo(limiter)
                }
            }
        }

        // 3. Native BassBoost
        bassBoost?.let { bb ->
            runCatching {
                val active = enabled && enhancer.bassBoostEnabled
                bb.enabled = active
                if (bb.strengthSupported && active) {
                    val strength = (((enhancer.bassBoost * 0.65f + enhancer.deepBassEnhancement * 0.35f) / 100f) *
                        1000f * nativeScale).roundToInt().coerceIn(0, 1000)
                    bb.setStrength(strength.toShort())
                }
            }
        }

        // 4. Native Virtualizer
        virtualizer?.let { virt ->
            runCatching {
                val active = enabled && (surround.enabled || channelConfig.virtualSpeakerSimulation)
                virt.enabled = active
                if (virt.strengthSupported && active) {
                    val combined = (surround.virtual3dSurround * 0.6f + channelConfig.surroundIntensity * 0.4f) / 100f
                    val strength = (combined * 1000f * nativeScale).roundToInt().coerceIn(0, 1000)
                    virt.setStrength(strength.toShort())
                }
            }
        }

        // 5. Native EnvironmentalReverb
        envReverb?.let { rev ->
            runCatching {
                val active = enabled && echo.enabled
                rev.enabled = active
                if (active) {
                    val wetFactor = (echo.wetDryMix / 100f) * (echo.reverbDepth / 100f) * nativeScale
                    rev.decayTime = (400 + (echo.delayMs * 3.5f)).roundToInt().coerceIn(100, 3500)
                    rev.reverbLevel = (-2000 + (wetFactor * 2000f)).roundToInt().coerceIn(-9000, 0).toShort()
                    rev.roomLevel = (-1500 + (wetFactor * 1200f)).roundToInt().coerceIn(-9000, 0).toShort()
                    rev.density = (echo.hallReverb * 10f).roundToInt().coerceIn(0, 1000).toShort()
                    rev.diffusion = (echo.studioReverb * 10f).roundToInt().coerceIn(0, 1000).toShort()
                }
            }
        }

        // 6. Native LoudnessEnhancer
        loudnessEnhancer?.let { le ->
            runCatching {
                val active = enabled && (enhancer.volumeBooster > 1f || enhancer.loudnessEqualization > 1f)
                le.enabled = active
                if (active) {
                    val gainMb = ((enhancer.volumeBooster * 8f + enhancer.loudnessEqualization * 4f) *
                        nativeScale).roundToInt().coerceIn(0, 1200)
                    le.setTargetGain(gainMb)
                }
            }
        }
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
                "Attached to Global System Session 0 (device-dependent)"
            eqOk || dpOk ->
                "Active on Audio Session #$sessionId (PCM DSP + Native AudioEffect)"
            failureNotes.isNotEmpty() ->
                "PCM DSP Active; Native effects limited: ${failureNotes.joinToString()}"
            else ->
                "PCM DSP Active on Session #$sessionId"
        }
        return NativeAudioEffectStatus(
            audioSessionId = sessionId,
            equalizerSupported = eqOk,
            equalizerBands = runCatching { equalizer?.numberOfBands?.toInt() ?: 0 }.getOrDefault(0),
            bassBoostSupported = runCatching { bassBoost?.strengthSupported == true }.getOrDefault(false),
            virtualizerSupported = runCatching { virtualizer?.strengthSupported == true }.getOrDefault(false),
            reverbSupported = envReverb != null,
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
        runCatching { loudnessEnhancer?.release() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { dynamicsProcessing?.release() }
        }
        equalizer = null
        bassBoost = null
        virtualizer = null
        envReverb = null
        loudnessEnhancer = null
        dynamicsProcessing = null
        currentSessionId = -1
    }
}
