package com.example.audio

import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.ChannelConfigSettings
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.SurroundMode
import com.example.model.SurroundSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time stereo PCM DSP processor implementing:
 * - 10/20/31-band biquad graphic equalizer (-12..+12 dB, 20Hz..20kHz)
 * - Deep Bass & Treble shelving + Dialogue/Vocal clarity filters
 * - Stereo Mid-Side (M/S) widening, Haas 3D surround crossfeed, Virtual 2.1..12.1 spatial matrix
 * - Super Echo circular stereo delay line + Schroeder-style reverb comb network
 * - Dynamic Range Control / Loudness / AGC / Night Mode compressor + soft-clipping limiter
 * - Real-time 24-band spectrum analyzer computed directly from processed audio
 */
class RaissaDspProcessor(
    private var sampleRate: Int = 48000,
) {
    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f
        var a1 = 0f; var a2 = 0f
        private var z1L = 0f; private var z2L = 0f
        private var z1R = 0f; private var z2R = 0f

        fun resetState() {
            z1L = 0f; z2L = 0f; z1R = 0f; z2R = 0f
        }

        fun setPeaking(sampleRate: Int, freqHz: Float, q: Float, gainDb: Float) {
            val clampedFreq = freqHz.coerceIn(15f, sampleRate * 0.45f)
            if (abs(gainDb) < 0.05f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val alpha = sin(w0) / (2.0 * q)
            val a0 = 1.0 + alpha / a
            b0 = ((1.0 + alpha * a) / a0).toFloat()
            b1 = ((-2.0 * cosW0) / a0).toFloat()
            b2 = ((1.0 - alpha * a) / a0).toFloat()
            a1 = ((-2.0 * cosW0) / a0).toFloat()
            a2 = ((1.0 - alpha / a) / a0).toFloat()
        }

        fun setLowShelf(sampleRate: Int, freqHz: Float, gainDb: Float) {
            val clampedFreq = freqHz.coerceIn(20f, sampleRate * 0.4f)
            if (abs(gainDb) < 0.05f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / 2.0 * sqrt(2.0)
            val sqrtA2Alpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) + (a - 1.0) * cosW0 + sqrtA2Alpha
            b0 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 + sqrtA2Alpha)) / a0).toFloat()
            b1 = ((2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)) / a0).toFloat()
            b2 = ((a * ((a + 1.0) - (a - 1.0) * cosW0 - sqrtA2Alpha)) / a0).toFloat()
            a1 = ((-2.0 * ((a - 1.0) + (a + 1.0) * cosW0)) / a0).toFloat()
            a2 = (((a + 1.0) + (a - 1.0) * cosW0 - sqrtA2Alpha) / a0).toFloat()
        }

        fun setHighShelf(sampleRate: Int, freqHz: Float, gainDb: Float) {
            val clampedFreq = freqHz.coerceIn(500f, sampleRate * 0.45f)
            if (abs(gainDb) < 0.05f) {
                b0 = 1f; b1 = 0f; b2 = 0f; a1 = 0f; a2 = 0f
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * clampedFreq / sampleRate
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / 2.0 * sqrt(2.0)
            val sqrtA2Alpha = 2.0 * sqrt(a) * alpha
            val a0 = (a + 1.0) - (a - 1.0) * cosW0 + sqrtA2Alpha
            b0 = ((a * ((a + 1.0) + (a - 1.0) * cosW0 + sqrtA2Alpha)) / a0).toFloat()
            b1 = ((-2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)) / a0).toFloat()
            b2 = ((a * ((a + 1.0) + (a - 1.0) * cosW0 - sqrtA2Alpha)) / a0).toFloat()
            a1 = ((2.0 * ((a - 1.0) - (a + 1.0) * cosW0)) / a0).toFloat()
            a2 = (((a + 1.0) - (a - 1.0) * cosW0 - sqrtA2Alpha) / a0).toFloat()
        }

        inline fun processLeft(x: Float): Float {
            val y = b0 * x + z1L
            z1L = b1 * x - a1 * y + z2L
            z2L = b2 * x - a2 * y
            return y
        }

        inline fun processRight(x: Float): Float {
            val y = b0 * x + z1R
            z1R = b1 * x - a1 * y + z2R
            z2R = b2 * x - a2 * y
            return y
        }
    }

    private val eqFilters = Array(31) { Biquad() }
    private val deepBassShelf = Biquad()
    private val bassBoostShelf = Biquad()
    private val trebleShelf = Biquad()
    private val dialoguePeak = Biquad()
    private val vocalPeak = Biquad()
    private val rearCrossLpf = Biquad()

    // Circular stereo delay buffers (up to 1.2s at 48kHz)
    private val maxDelaySamples = 65536
    private val echoBufL = FloatArray(maxDelaySamples)
    private val echoBufR = FloatArray(maxDelaySamples)
    private val haasBufL = FloatArray(4096)
    private val haasBufR = FloatArray(4096)
    private val reverbBuf1 = FloatArray(4096)
    private val reverbBuf2 = FloatArray(5500)
    private var writePos = 0
    private var haasPos = 0
    private var revPos1 = 0
    private var revPos2 = 0

    // Compressor / AGC envelope
    private var envelope = 0.05f

    // Parameters snapshot (updated atomically via synchronized config)
    @Volatile private var eqBandCount = 10
    @Volatile private var engineEnabled = true
    @Volatile private var masterIntensity = 1.0f
    @Volatile private var eqGainsDb = FloatArray(31)
    @Volatile private var surround = SurroundSettings()
    @Volatile private var echo = EchoReverbSettings()
    @Volatile private var channelConfig = ChannelConfigSettings()
    @Volatile private var enhancer = BassAndEnhancerSettings()

    // Spectrum analyzer bins (24 log-spaced bands from 30Hz to 18kHz)
    private val spectrumFreqs = FloatArray(24) { i ->
        (30.0 * (18000.0 / 30.0).pow(i / 23.0)).toFloat()
    }
    private val spectrumLevels = FloatArray(24)

    fun setSampleRate(newSampleRate: Int) {
        if (newSampleRate in 8000..192000 && newSampleRate != sampleRate) {
            sampleRate = newSampleRate
            recalculateFilters()
        }
    }

    @Synchronized
    fun updateConfig(
        appSettings: AppSettings,
        bandMode: EqBandMode,
        bandGainsDb: List<Float>,
        surroundSettings: SurroundSettings,
        echoSettings: EchoReverbSettings,
        channelSettings: ChannelConfigSettings,
        enhancerSettings: BassAndEnhancerSettings,
    ) {
        engineEnabled = appSettings.audioEngineEnabled
        masterIntensity = (appSettings.masterEffectIntensity / 100f).coerceIn(0f, 1.5f)
        eqBandCount = bandMode.bandCount
        val targetArr = FloatArray(31)
        for (i in 0 until min(bandGainsDb.size, 31)) {
            targetArr[i] = bandGainsDb[i].coerceIn(-12f, 12f)
        }
        eqGainsDb = targetArr
        surround = surroundSettings
        echo = echoSettings
        channelConfig = channelSettings
        enhancer = enhancerSettings
        recalculateFilters()
    }

    @Synchronized
    private fun recalculateFilters() {
        val mode = when (eqBandCount) {
            10 -> EqBandMode.BAND_10
            20 -> EqBandMode.BAND_20
            else -> EqBandMode.BAND_31
        }
        val freqs = EqFrequencies.frequenciesFor(mode)
        val q = when (mode) {
            EqBandMode.BAND_10 -> 1.4f
            EqBandMode.BAND_20 -> 2.8f
            EqBandMode.BAND_31 -> 4.3f
        }
        for (i in 0 until 31) {
            if (i < freqs.size) {
                eqFilters[i].setPeaking(
                    sampleRate = sampleRate,
                    freqHz = freqs[i].toFloat(),
                    q = q,
                    gainDb = eqGainsDb[i] * masterIntensity,
                )
            } else {
                eqFilters[i].setPeaking(sampleRate, 1000f, 1f, 0f)
            }
        }

        val bassScale = if (enhancer.bassBoostEnabled) masterIntensity else 0f
        deepBassShelf.setLowShelf(
            sampleRate = sampleRate,
            freqHz = 55f,
            gainDb = (enhancer.deepBassEnhancement / 100f) * 9.0f * bassScale,
        )
        bassBoostShelf.setLowShelf(
            sampleRate = sampleRate,
            freqHz = 115f,
            gainDb = (enhancer.bassBoost / 100f) * 7.5f * bassScale,
        )
        trebleShelf.setHighShelf(
            sampleRate = sampleRate,
            freqHz = 6500f,
            gainDb = (enhancer.trebleBoost / 100f) * 8.0f * masterIntensity,
        )
        dialoguePeak.setPeaking(
            sampleRate = sampleRate,
            freqHz = 2400f,
            q = 1.2f,
            gainDb = (enhancer.dialogueClarity / 100f) * 6.5f * masterIntensity,
        )
        vocalPeak.setPeaking(
            sampleRate = sampleRate,
            freqHz = 1200f,
            q = 1.1f,
            gainDb = (enhancer.vocalEnhancement / 100f) * 5.0f * masterIntensity,
        )
        rearCrossLpf.setHighShelf(sampleRate, 3200f, -4.5f)
    }

    /**
     * Processes interleaved stereo 16-bit PCM samples in place and updates spectrum levels.
     */
    fun processStereoPcm16(samples: ShortArray, sampleCount: Int) {
        if (sampleCount <= 1) return

        val active = engineEnabled
        val localEqCount = eqBandCount
        val localSurround = surround
        val localEcho = echo
        val localChan = channelConfig
        val localEnh = enhancer
        val intensity = masterIntensity

        val haasDelaySamples = if (localSurround.enabled) {
            val baseMs = when (localSurround.mode) {
                SurroundMode.HEADPHONE -> 0.55f + (localSurround.virtual3dSurround / 100f) * 0.9f
                SurroundMode.HOME_THEATRE -> 2.0f + (localSurround.surroundDepth / 100f) * 10.0f
                SurroundMode.BALANCED -> 1.2f + (localSurround.spatialIntensity / 100f) * 5.0f
            }
            ((baseMs / 1000f) * sampleRate).toInt().coerceIn(8, 2000)
        } else 8

        val echoDelaySamples = ((localEcho.delayMs / 1000f) * sampleRate).toInt()
            .coerceIn(64, maxDelaySamples - 16)
        val feedback = (localEcho.echoFeedback / 100f).coerceIn(0f, 0.85f)
        val echoMix = if (localEcho.enabled) {
            val presetBoost = (localEcho.superEcho * 0.45f +
                localEcho.deepEcho * 0.4f +
                localEcho.cinemaEcho * 0.35f +
                localEcho.echoIntensity * 0.6f) / 180f
            ((localEcho.wetDryMix / 100f) * (0.35f + presetBoost) * intensity).coerceIn(0f, 0.85f)
        } else 0f

        val reverbMix = if (localEcho.enabled) {
            val revAmt = (localEcho.hallReverb * 0.4f +
                localEcho.studioReverb * 0.3f +
                localEcho.roomReverb * 0.25f +
                localEcho.reverbDepth * 0.6f) / 155f
            ((localEcho.wetDryMix / 100f) * revAmt * intensity).coerceIn(0f, 0.7f)
        } else 0f

        val widthBoost = 1f + (
            (if (localSurround.enabled) (localSurround.wideStereo + localSurround.surroundWidth) / 200f else 0f) +
                (localEnh.stereoExpansion / 150f) +
                (if (localChan.virtualSpeakerSimulation) localChan.spatialExpansion / 220f else 0f)
            ) * intensity

        val panBias = if (localSurround.enabled) (localSurround.virtualSpeakerPosition / 100f) * 0.25f else 0f
        val channelDepthMix = if (localChan.virtualSpeakerSimulation) {
            val chFactor = (localChan.selectedMode.virtualChannelCount - 2).coerceAtLeast(1) / 11f
            (0.12f + chFactor * 0.30f) * (localChan.surroundIntensity / 100f) * (localChan.channelUpmixing / 100f) * intensity
        } else 0f
        val frontRearFactor = (localChan.frontRearBalance / 100f).coerceIn(-1f, 1f)
        val distanceGain = (1f - ((localChan.speakerDistanceMeters - 0.5f) / 18f)).coerceIn(0.65f, 1.0f)

        val drcAmount = ((localEnh.dynamicRangeControl + localEnh.loudnessEqualization +
            localEnh.automaticGainControl + localEnh.audioNormalization) / 400f +
            if (localEnh.nightListeningMode) (localEnh.nightModeStrength / 150f) else 0f).coerceIn(0f, 1f) * intensity
        val preampGain = 1f + (localEnh.volumeBooster / 100f) * 1.35f * intensity
        val noiseGateThreshold = (localEnh.noiseReduction / 100f) * 0.015f

        var i = 0
        while (i + 1 < sampleCount) {
            var l = samples[i] / 32768f
            var r = samples[i + 1] / 32768f

            if (active) {
                // 1. Graphic EQ bands (10, 20, or 31)
                for (b in 0 until localEqCount) {
                    l = eqFilters[b].processLeft(l)
                    r = eqFilters[b].processRight(r)
                }

                // 2. Deep Bass, Bass Boost, Treble, Dialogue & Vocal Clarity
                l = deepBassShelf.processLeft(l)
                r = deepBassShelf.processRight(r)
                l = bassBoostShelf.processLeft(l)
                r = bassBoostShelf.processRight(r)
                l = trebleShelf.processLeft(l)
                r = trebleShelf.processRight(r)
                l = dialoguePeak.processLeft(l)
                r = dialoguePeak.processRight(r)
                l = vocalPeak.processLeft(l)
                r = vocalPeak.processRight(r)

                // 3. Noise gate / subtle background noise reduction
                if (noiseGateThreshold > 0.0005f) {
                    val mag = max(abs(l), abs(r))
                    if (mag < noiseGateThreshold) {
                        val atten = (mag / noiseGateThreshold)
                        l *= atten
                        r *= atten
                    }
                }

                // 4. Mid/Side + 3D Surround + Virtual Channel Upmixing
                val mid = 0.5f * (l + r)
                val side = 0.5f * (l - r) * widthBoost
                var outL = mid * (1f - panBias) + side
                var outR = mid * (1f + panBias) - side

                haasBufL[haasPos] = outL
                haasBufR[haasPos] = outR
                val haasRead = (haasPos - haasDelaySamples + haasBufL.size) % haasBufL.size
                val delayedCrossL = haasBufR[haasRead]
                val delayedCrossR = haasBufL[haasRead]

                if (localSurround.enabled || localChan.virtualSpeakerSimulation) {
                    val spatialAmount = ((localSurround.virtual3dSurround + localSurround.spatialEnhancement +
                        localSurround.sideSurroundSimulation + localSurround.heightChannelSimulation) / 400f) *
                        (localSurround.spatialIntensity / 100f) * intensity
                    val totalSpatial = (spatialAmount * 0.4f + channelDepthMix).coerceIn(0f, 0.55f)
                    val rearBias = (1f - frontRearFactor * 0.45f).coerceIn(0.4f, 1.4f)
                    val filteredSideL = rearCrossLpf.processLeft(delayedCrossL - outL * 0.25f)
                    val filteredSideR = rearCrossLpf.processRight(delayedCrossR - outR * 0.25f)
                    outL = (outL * (1f - totalSpatial * 0.2f) + filteredSideL * totalSpatial * rearBias) * distanceGain
                    outR = (outR * (1f - totalSpatial * 0.2f) + filteredSideR * totalSpatial * rearBias) * distanceGain
                }
                haasPos = (haasPos + 1) % haasBufL.size

                // 5. Super Echo + Reverb network
                if (echoMix > 0.001f || reverbMix > 0.001f) {
                    val readEcho = (writePos - echoDelaySamples + maxDelaySamples) % maxDelaySamples
                    val tapL = echoBufL[readEcho]
                    val tapR = echoBufR[readEcho]

                    // Cross-feedback stereo ping-pong flavor for Deep/Super Echo
                    echoBufL[writePos] = (outL + tapR * feedback * 0.85f).coerceIn(-1.5f, 1.5f)
                    echoBufR[writePos] = (outR + tapL * feedback * 0.85f).coerceIn(-1.5f, 1.5f)

                    val rev1 = reverbBuf1[revPos1]
                    val rev2 = reverbBuf2[revPos2]
                    val monoIn = 0.5f * (outL + outR)
                    reverbBuf1[revPos1] = (monoIn + rev1 * 0.58f).coerceIn(-1.5f, 1.5f)
                    reverbBuf2[revPos2] = (monoIn + rev2 * 0.62f).coerceIn(-1.5f, 1.5f)
                    revPos1 = (revPos1 + 1) % reverbBuf1.size
                    revPos2 = (revPos2 + 1) % reverbBuf2.size

                    outL = outL * (1f - echoMix * 0.25f) + tapL * echoMix + rev1 * reverbMix * 0.5f
                    outR = outR * (1f - echoMix * 0.25f) + tapR * echoMix + rev2 * reverbMix * 0.5f
                } else {
                    echoBufL[writePos] = 0f
                    echoBufR[writePos] = 0f
                }
                writePos = (writePos + 1) % maxDelaySamples

                // 6. Dynamic Range Control / Loudness / Night Mode + Soft-Clipping Limiter
                val peak = max(abs(outL), abs(outR))
                envelope = if (peak > envelope) {
                    envelope * 0.92f + peak * 0.08f
                } else {
                    envelope * 0.9992f + peak * 0.0008f
                }
                if (drcAmount > 0.01f && envelope > 0.001f) {
                    val targetLevel = 0.35f
                    val desiredGain = (targetLevel / envelope).coerceIn(0.45f, 2.2f)
                    val compGain = 1f + (desiredGain - 1f) * drcAmount
                    outL *= compGain
                    outR *= compGain
                }

                // Volume booster + soft saturation clipping protection
                outL = tanh((outL * preampGain).toDouble()).toFloat()
                outR = tanh((outR * preampGain).toDouble()).toFloat()

                l = outL
                r = outR
            }

            samples[i] = (l.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            samples[i + 1] = (r.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            i += 2
        }

        updateSpectrum(samples, sampleCount)
    }

    private fun updateSpectrum(samples: ShortArray, sampleCount: Int) {
        val frames = min(sampleCount / 2, 256)
        if (frames < 32) return
        for (band in spectrumFreqs.indices) {
            val freq = spectrumFreqs[band]
            val k = (0.5f + (frames * freq) / sampleRate).toFloat()
            val omega = (2.0 * PI * k / frames).toFloat()
            val coeff = 2.0f * cos(omega)
            var q0 = 0f
            var q1 = 0f
            var q2 = 0f
            var idx = 0
            var f = 0
            while (f < frames && idx + 1 < sampleCount) {
                val mono = (samples[idx] + samples[idx + 1]) / 65536f
                q0 = coeff * q1 - q2 + mono
                q2 = q1
                q1 = q0
                idx += 2
                f++
            }
            val mag = sqrt(max(0f, q1 * q1 + q2 * q2 - q1 * q2 * coeff)) / frames
            val dbNorm = ((20f * ln(max(mag, 1e-5f)) / ln(10f) + 65f) / 65f).coerceIn(0f, 1f)
            spectrumLevels[band] = spectrumLevels[band] * 0.55f + dbNorm * 0.45f
        }
    }

    fun getSpectrumSnapshot(): FloatArray = spectrumLevels.copyOf()

    fun resetBuffers() {
        eqFilters.forEach { it.resetState() }
        deepBassShelf.resetState()
        bassBoostShelf.resetState()
        trebleShelf.resetState()
        dialoguePeak.resetState()
        vocalPeak.resetState()
        rearCrossLpf.resetState()
        echoBufL.fill(0f)
        echoBufR.fill(0f)
        haasBufL.fill(0f)
        haasBufR.fill(0f)
        reverbBuf1.fill(0f)
        reverbBuf2.fill(0f)
        spectrumLevels.fill(0f)
    }
}
