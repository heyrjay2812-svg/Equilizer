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
import com.example.model.NativeAudioEffectStatus
import com.example.model.StereoWideningSettings
import com.example.model.SuperSurround91Settings
import com.example.model.VirtualizerSettings
import kotlin.math.roundToInt

/**
 * Manages native Android AudioEffect instances (Virtualizer, BassBoost, EnvironmentalReverb,
 * LoudnessEnhancer, Equalizer, and API 28+ DynamicsProcessing) driven by Stereo Widening,
 * Virtualizers, and Super Surround 9.1 (2.0 -> 9.1 expansion) parameters.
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
        virtualizer != null ||
            dynamicsProcessing != null ||
            bassBoost != null ||
            equalizer != null ||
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
                    true, 10, // spatial contour shaping (LFE .1, Center Anchor, Height Air)
                    true, 4,  // subtle 4-band spatial dynamics
                    false, 0,
                    true,     // safety clipping limiter
                ).build()
                dynamicsProcessing = DynamicsProcessing(0, audioSessionId, cfg)
            }.onFailure {
                Log.w("RaissaAudioFX", "DynamicsProcessing unavailable on session $audioSessionId: ${it.message}")
            }
        }

        runCatching {
            virtualizer = Virtualizer(0, audioSessionId)
        }.onFailure {
            notes += "Virtualizer unavailable"
        }

        runCatching {
            bassBoost = BassBoost(0, audioSessionId)
        }.onFailure {
            notes += "BassBoost unavailable"
        }

        runCatching {
            equalizer = Equalizer(0, audioSessionId)
        }.onFailure {
            notes += "EQ unavailable"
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
        widening: StereoWideningSettings,
        virtualizerSettings: VirtualizerSettings,
        surround91: SuperSurround91Settings,
    ) {
        val enabled = appSettings.audioEngineEnabled
        val intensity = (appSettings.masterSpatialIntensity / 100f).coerceIn(0f, 1.5f)
        val isExternalOrGlobal = applyFullNativeScale || currentSessionId == 0
        val nativeScale = if (isExternalOrGlobal) intensity else 0.25f * intensity

        // 1. Native Android Virtualizer (driven by Stereo Widening + Virtualizer + 9.1 Surround)
        virtualizer?.let { virt ->
            runCatching {
                val active = enabled && (widening.enabled || virtualizerSettings.enabled || surround91.enabled)
                virt.enabled = active
                if (virt.strengthSupported && active) {
                    val wFactor = if (widening.enabled) widening.stereoWidth else 0f
                    val vFactor = if (virtualizerSettings.enabled) virtualizerSettings.virtualizerStrength else 0f
                    val sFactor = if (surround91.enabled) (surround91.upmixExpansion * 0.6f + surround91.surroundIntensity * 0.4f) else 0f
                    val combined = maxOf(wFactor, vFactor, sFactor) * 0.65f + (wFactor + vFactor + sFactor) * 0.12f
                    val strength = ((combined / 100f) * 1000f * nativeScale).roundToInt().coerceIn(0, 1000)
                    virt.setStrength(strength.toShort())
                }
            }
        }

        // 2. Native BassBoost (driven by 9.1 LFE .1 sub-bass warmth)
        bassBoost?.let { bb ->
            runCatching {
                val active = enabled && surround91.enabled && surround91.lfeSubWarmth > 1f
                bb.enabled = active
                if (bb.strengthSupported && active) {
                    val strength = ((surround91.lfeSubWarmth / 100f) * 850f * nativeScale).roundToInt().coerceIn(0, 1000)
                    bb.setStrength(strength.toShort())
                }
            }
        }

        // 3. API 28+ DynamicsProcessing for 9.1 LFE, Center Dialogue Anchor, Height Air & Clipping Limiter
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            dynamicsProcessing?.let { dp ->
                runCatching {
                    dp.enabled = enabled
                    val preEq = dp.getPreEqByChannelIndex(0)
                    preEq.isEnabled = enabled
                    val freqs = floatArrayOf(35f, 68f, 125f, 250f, 500f, 1200f, 2400f, 5000f, 9500f, 16000f)
                    for (i in 0 until preEq.bandCount.coerceAtMost(freqs.size)) {
                        val hz = freqs[i]
                        val gain = spatialContourDb(hz, widening, surround91) * nativeScale
                        preEq.getBand(i).apply {
                            cutoffFrequency = hz
                            this.gain = gain.coerceIn(-12f, 12f)
                            isEnabled = true
                        }
                    }
                    dp.setPreEqAllChannelsTo(preEq)

                    val limiter = dp.getLimiterByChannelIndex(0)
                    limiter.isEnabled = enabled
                    limiter.threshold = -0.5f
                    limiter.ratio = 12f
                    dp.setLimiterAllChannelsTo(limiter)
                }
            }
        }

        // 4. Legacy Equalizer fallback if DynamicsProcessing unavailable
        equalizer?.let { eq ->
            runCatching {
                val useEq = enabled && dynamicsProcessing == null
                eq.enabled = useEq
                if (useEq) {
                    val numBands = eq.numberOfBands.toInt()
                    val minLevel = eq.bandLevelRange[0].toInt()
                    val maxLevel = eq.bandLevelRange[1].toInt()
                    for (b in 0 until numBands) {
                        val hz = (eq.getCenterFreq(b.toShort()) / 1000).toFloat().coerceAtLeast(20f)
                        val db = spatialContourDb(hz, widening, surround91) * nativeScale
                        eq.setBandLevel(b.toShort(), (db * 100f).roundToInt().coerceIn(minLevel, maxLevel).toShort())
                    }
                }
            }
        }

        // 5. Subtle Room Ambience for Virtualizer & 9.1 Soundstage
        val ambience = maxOf(
            if (virtualizerSettings.enabled) virtualizerSettings.ambienceReflections else 0f,
            if (surround91.enabled) surround91.upmixExpansion * 0.35f else 0f,
        )
        envReverb?.let { rev ->
            runCatching {
                val active = enabled && ambience > 5f
                rev.enabled = active
                if (active) {
                    val wet = (ambience / 100f) * nativeScale
                    rev.decayTime = (300 + surround91.virtualRoomDistance * 260f).roundToInt().coerceIn(100, 2200)
                    rev.reverbLevel = (-2800 + wet * 1600f).roundToInt().coerceIn(-9000, -400).toShort()
                    rev.roomLevel = (-2000 + wet * 1000f).roundToInt().coerceIn(-9000, -300).toShort()
                    rev.density = 750
                    rev.diffusion = 850
                }
            }
        }
        presetReverb?.let { prev ->
            runCatching {
                val active = enabled && ambience > 20f
                prev.enabled = active
                if (active) {
                    prev.preset = PresetReverb.PRESET_MEDIUMROOM
                }
            }
        }

        // 6. Loudness compensation for spatial expansion
        loudnessEnhancer?.let { le ->
            runCatching {
                val active = enabled && surround91.enabled && surround91.upmixExpansion > 15f
                le.enabled = active
                if (active) {
                    le.setTargetGain(((surround91.upmixExpansion / 100f) * 350f * nativeScale).roundToInt().coerceIn(0, 600))
                }
            }
        }
    }

    private fun spatialContourDb(
        hz: Float,
        widening: StereoWideningSettings,
        surround91: SuperSurround91Settings,
    ): Float {
        var db = 0f
        if (surround91.enabled) {
            if (hz <= 100f) db += (surround91.lfeSubWarmth / 100f) * 4.5f
            if (hz in 900f..3500f) db += (surround91.centerDialogueAnchor / 100f) * 3.2f
            if (hz >= 6000f) db += (surround91.heightElevation / 100f) * 4.0f
        }
        if (widening.enabled && hz >= 4000f) {
            db += (widening.sideChannelBoost / 100f) * 2.2f
        }
        return db
    }

    private fun buildStatus(sessionId: Int, failureNotes: List<String> = emptyList()): NativeAudioEffectStatus {
        val virtOk = runCatching { virtualizer?.strengthSupported == true }.getOrDefault(false)
        val dpOk = dynamicsProcessing != null
        val note = when {
            sessionId == 0 && (virtOk || dpOk) ->
                "Global System Mix (Session 0) Active — Spatializing installed apps"
            sessionId == 0 ->
                "Session 0 restricted by device Audio HAL — using captured app sessions"
            virtOk || dpOk ->
                "Active on Session #$sessionId (Virtualizer + Spatial DSP)"
            failureNotes.isNotEmpty() ->
                "Spatial DSP Active (${failureNotes.joinToString()})"
            else ->
                "Spatial Engine Active on Session #$sessionId"
        }
        return NativeAudioEffectStatus(
            audioSessionId = sessionId,
            equalizerSupported = equalizer != null,
            equalizerBands = runCatching { equalizer?.numberOfBands?.toInt() ?: 0 }.getOrDefault(0),
            bassBoostSupported = runCatching { bassBoost?.strengthSupported == true }.getOrDefault(false),
            virtualizerSupported = virtOk,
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
