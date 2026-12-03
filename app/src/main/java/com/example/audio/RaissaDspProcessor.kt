package com.example.audio

import com.example.model.AppSettings
import com.example.model.StereoWideningSettings
import com.example.model.SuperSurround91Settings
import com.example.model.VirtualizerMode
import com.example.model.VirtualizerSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Real-time spatial stereo PCM DSP engine strictly dedicated to:
 * 1. Stereo Widening (Lite / Pro / Pro Max / Custom Mid-Side & Vocal-Locked widening)
 * 2. Virtualizers (Haas psychoacoustic delay, HRTF shadow filtering, virtual speaker angle & reflections)
 * 3. Super Surround 9.1 (DTX-style 2.0 Stereo -> 9.1 virtual channel expansion:
 *    Front L/C/R, Side L/R, Rear L/R, Height L/R, and .1 Sub LFE) with soft-clipping limiter.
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
            val clampedFreq = freqHz.coerceIn(20f, sampleRate * 0.45f)
            if (kotlin.math.abs(gainDb) < 0.05f) {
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
            if (kotlin.math.abs(gainDb) < 0.05f) {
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
            if (kotlin.math.abs(gainDb) < 0.05f) {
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

    private val lfeSubShelf = Biquad()
    private val centerDialoguePeak = Biquad()
    private val heightAirShelf = Biquad()
    private val rearShadowLpf = Biquad()

    // Spatial Haas & 9.1 Ambience buffers
    private val haasBufL = FloatArray(4096)
    private val haasBufR = FloatArray(4096)
    private val surroundBufL = FloatArray(8192)
    private val surroundBufR = FloatArray(8192)
    private val heightBufL = FloatArray(2048)
    private val heightBufR = FloatArray(2048)

    private var haasPos = 0
    private var surroundPos = 0
    private var heightPos = 0

    @Volatile private var engineEnabled = true
    @Volatile private var masterIntensity = 1.0f
    @Volatile private var widening = StereoWideningSettings()
    @Volatile private var virtualizer = VirtualizerSettings()
    @Volatile private var surround91 = SuperSurround91Settings()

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
        wideningSettings: StereoWideningSettings,
        virtualizerSettings: VirtualizerSettings,
        surround91Settings: SuperSurround91Settings,
    ) {
        engineEnabled = appSettings.audioEngineEnabled
        masterIntensity = (appSettings.masterSpatialIntensity / 100f).coerceIn(0f, 1.5f)
        widening = wideningSettings
        virtualizer = virtualizerSettings
        surround91 = surround91Settings
        recalculateFilters()
    }

    @Synchronized
    private fun recalculateFilters() {
        val active91 = if (surround91.enabled) masterIntensity else 0f
        lfeSubShelf.setLowShelf(
            sampleRate = sampleRate,
            freqHz = 68f,
            gainDb = (surround91.lfeSubWarmth / 100f) * 6.5f * active91,
        )
        centerDialoguePeak.setPeaking(
            sampleRate = sampleRate,
            freqHz = 2100f,
            q = 1.1f,
            gainDb = (surround91.centerDialogueAnchor / 100f) * 4.5f * active91,
        )
        heightAirShelf.setHighShelf(
            sampleRate = sampleRate,
            freqHz = 7200f,
            gainDb = (surround91.heightElevation / 100f) * 5.0f * active91,
        )
        rearShadowLpf.setHighShelf(
            sampleRate = sampleRate,
            freqHz = 3400f,
            gainDb = -5.5f,
        )
    }

    fun processStereoPcm16(samples: ShortArray, sampleCount: Int) {
        if (sampleCount <= 1) return

        val active = engineEnabled
        val intensity = masterIntensity
        val wSet = widening
        val vSet = virtualizer
        val s91 = surround91

        // 1. Stereo Widening parameters (Lite / Pro / Pro Max / Custom)
        val widthGain = if (wSet.enabled) {
            1f + ((wSet.stereoWidth / 100f) * 1.15f + (wSet.sideChannelBoost / 100f) * 0.55f) * intensity
        } else 1f
        val vocalLock = if (wSet.enabled) (wSet.centerVocalLock / 100f) * 0.25f * intensity else 0f
        val crossfeedAmt = if (wSet.enabled) (wSet.spatialCrossfeed / 100f) * 0.24f * intensity else 0f

        // 2. Virtualizer parameters
        val virtActive = vSet.enabled
        val virtMix = if (virtActive) (vSet.virtualizerStrength / 100f) * 0.42f * intensity else 0f
        val virtDelayMs = when (vSet.mode) {
            VirtualizerMode.HEADPHONE_3D -> 0.55f + (vSet.soundstageDepth / 100f) * 1.2f
            VirtualizerMode.TV_SPATIAL -> 3.0f + (vSet.soundstageDepth / 100f) * 12.0f
            VirtualizerMode.CINEMA_STAGE -> 5.5f + (vSet.soundstageDepth / 100f) * 16.0f
        }
        val virtDelaySamples = ((virtDelayMs / 1000f) * sampleRate).toInt().coerceIn(8, haasBufL.size - 8)
        val anglePan = if (virtActive) (vSet.virtualSpeakerAngle / 100f) * 0.28f else 0f
        val ambienceMix = if (virtActive) (vSet.ambienceReflections / 100f) * 0.28f * intensity else 0f

        // 3. Super Surround 9.1 (DTX-like 2.0 -> 9.1 Expansion) parameters
        val s91Active = s91.enabled
        val upmixFactor = if (s91Active) (s91.upmixExpansion / 100f) * intensity else 0f
        val sideRearMix = if (s91Active) (s91.surroundIntensity / 100f) * 0.48f * upmixFactor else 0f
        val heightMix = if (s91Active) (s91.heightElevation / 100f) * 0.30f * upmixFactor else 0f
        val sideDelaySamples = (((8f + s91.virtualRoomDistance * 3.5f) / 1000f) * sampleRate).toInt()
            .coerceIn(64, surroundBufL.size - 16)
        val rearDelaySamples = (((16f + s91.virtualRoomDistance * 5.2f) / 1000f) * sampleRate).toInt()
            .coerceIn(128, surroundBufL.size - 16)
        val heightDelaySamples = (((5.5f + s91.virtualRoomDistance * 1.8f) / 1000f) * sampleRate).toInt()
            .coerceIn(32, heightBufL.size - 8)

        var i = 0
        while (i + 1 < sampleCount) {
            var l = samples[i] / 32768f
            var r = samples[i + 1] / 32768f

            if (active) {
                // Stage A: 9.1 .1 LFE + Center Anchor + Height Air EQ contours
                if (s91Active) {
                    l = lfeSubShelf.processLeft(l)
                    r = lfeSubShelf.processRight(r)
                    l = centerDialoguePeak.processLeft(l)
                    r = centerDialoguePeak.processRight(r)
                    l = heightAirShelf.processLeft(l)
                    r = heightAirShelf.processRight(r)
                }

                // Stage B: Mid/Side Stereo Widening (Lite / Pro / Pro Max) with Center Vocal Lock
                val mid = 0.5f * (l + r)
                val side = 0.5f * (l - r)
                val widenedSide = side * widthGain
                val anchoredMid = mid * (1f + vocalLock)
                var outL = anchoredMid * (1f - anglePan) + widenedSide
                var outR = anchoredMid * (1f + anglePan) - widenedSide

                // Phase-safe widening crossfeed tap
                haasBufL[haasPos] = outL
                haasBufR[haasPos] = outR
                val haasRead = (haasPos - virtDelaySamples + haasBufL.size) % haasBufL.size
                val crossL = haasBufR[haasRead]
                val crossR = haasBufL[haasRead]

                if (crossfeedAmt > 0.001f) {
                    outL += (outR - crossL) * crossfeedAmt * 0.5f
                    outR += (outL - crossR) * crossfeedAmt * 0.5f
                }

                // Stage C: Virtualizer HRTF / Haas Depth & Reflections
                if (virtActive && (virtMix > 0.001f || ambienceMix > 0.001f)) {
                    val reflIdx = (haasPos - (virtDelaySamples * 2).coerceAtMost(haasBufL.size - 4) + haasBufL.size) % haasBufL.size
                    val reflL = haasBufL[reflIdx]
                    val reflR = haasBufR[reflIdx]
                    val hrtfSideL = rearShadowLpf.processLeft(crossL - outL * 0.25f)
                    val hrtfSideR = rearShadowLpf.processRight(crossR - outR * 0.25f)
                    outL = outL * (1f - virtMix * 0.15f) + hrtfSideL * virtMix + reflR * ambienceMix * 0.45f
                    outR = outR * (1f - virtMix * 0.15f) + hrtfSideR * virtMix + reflL * ambienceMix * 0.45f
                }
                haasPos = (haasPos + 1) % haasBufL.size

                // Stage D: Super Surround 9.1 (DTX-like 2.0 -> 9.1 Channel Expansion)
                // Extracts ambient side/rear surround energy (L - R) + height decorrelated taps
                if (s91Active && (sideRearMix > 0.001f || heightMix > 0.001f)) {
                    val ambientL = (l - r * 0.72f)
                    val ambientR = (r - l * 0.72f)
                    surroundBufL[surroundPos] = ambientL
                    surroundBufR[surroundPos] = ambientR

                    val sideIdx = (surroundPos - sideDelaySamples + surroundBufL.size) % surroundBufL.size
                    val rearIdx = (surroundPos - rearDelaySamples + surroundBufL.size) % surroundBufL.size
                    val sideL = surroundBufL[sideIdx]
                    val sideR = surroundBufR[sideIdx]
                    val rearL = rearShadowLpf.processLeft(surroundBufR[rearIdx])
                    val rearR = rearShadowLpf.processRight(surroundBufL[rearIdx])

                    heightBufL[heightPos] = side * 0.85f
                    heightBufR[heightPos] = -side * 0.85f
                    val hIdx = (heightPos - heightDelaySamples + heightBufL.size) % heightBufL.size
                    val hL = heightBufL[hIdx]
                    val hR = heightBufR[hIdx]

                    outL += (sideL * 0.55f + rearL * 0.45f) * sideRearMix + hL * heightMix
                    outR += (sideR * 0.55f + rearR * 0.45f) * sideRearMix + hR * heightMix

                    surroundPos = (surroundPos + 1) % surroundBufL.size
                    heightPos = (heightPos + 1) % heightBufL.size
                }

                // Soft-saturation anti-clipping limiter
                l = tanh(outL.toDouble()).toFloat()
                r = tanh(outR.toDouble()).toFloat()
            }

            samples[i] = (l.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            samples[i + 1] = (r.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            i += 2
        }

        updateSpectrum(samples, sampleCount)
    }

    private fun updateSpectrum(samples: ShortArray, sampleCount: Int) {
        val frames = minOf(sampleCount / 2, 256)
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
        lfeSubShelf.resetState()
        centerDialoguePeak.resetState()
        heightAirShelf.resetState()
        rearShadowLpf.resetState()
        haasBufL.fill(0f)
        haasBufR.fill(0f)
        surroundBufL.fill(0f)
        surroundBufR.fill(0f)
        heightBufL.fill(0f)
        heightBufR.fill(0f)
        spectrumLevels.fill(0f)
    }
}
