package com.example.model

enum class NavDestination(
    val route: String,
    val title: String,
    val subtitle: String,
) {
    HOME("home", "Home", "Dashboard & Live Spectrum"),
    EQUALIZER("equalizer", "Equalizer", "10 / 20 / 31-Band Graphic EQ"),
    SURROUND_3D("surround_3d", "3D Surround Sound", "Spatial & Virtual Speaker Engine"),
    SUPER_ECHO("super_echo", "Super Echo", "Echo, Delay & Reverb Studio"),
    CHANNEL_MODES("channel_modes", "Channel Modes", "Virtual 2.1 to 12.1 Upmixing"),
    BASS_BOOSTER("bass_booster", "Bass Booster", "Sub-Bass & Low-End Punch"),
    AUDIO_ENHANCER("audio_enhancer", "Audio Enhancer", "Clarity, DRC, AGC & Limiter"),
    AUDIO_INFO("audio_info", "Audio Information", "Format, Codec & Output Route"),
    PRESETS("presets", "Presets", "Built-in & Custom Sound Profiles"),
    SETTINGS("settings", "Settings", "Engine, Output & About"),
}

enum class EqBandMode(val bandCount: Int, val label: String) {
    BAND_10(10, "10-Band"),
    BAND_20(20, "20-Band"),
    BAND_31(31, "31-Band"),
}

object EqFrequencies {
    val BANDS_31: List<Int> = listOf(
        20, 25, 31, 40, 50, 63, 80, 100, 125, 160,
        200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600,
        2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 20000
    )

    val BANDS_20: List<Int> = listOf(
        20, 31, 50, 63, 100, 125, 200, 250, 400, 500,
        800, 1000, 1600, 2000, 3150, 4000, 6300, 8000, 12500, 20000
    )

    val BANDS_10: List<Int> = listOf(
        20, 45, 95, 200, 420, 900, 1900, 4000, 8500, 20000
    )

    fun frequenciesFor(mode: EqBandMode): List<Int> = when (mode) {
        EqBandMode.BAND_10 -> BANDS_10
        EqBandMode.BAND_20 -> BANDS_20
        EqBandMode.BAND_31 -> BANDS_31
    }

    fun formatHz(hz: Int): String = if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz % 1f == 0f) "${khz.toInt()} kHz" else "${"%.1f".format(khz)} kHz"
    } else {
        "$hz Hz"
    }

    /**
     * Resamples a 31-band curve (-12..+12 dB) cleanly to 10, 20, or 31 bands by log-frequency interpolation.
     */
    fun resampleFrom31(curve31: List<Float>, targetMode: EqBandMode): List<Float> {
        if (curve31.size != 31) return List(targetMode.bandCount) { 0f }
        if (targetMode == EqBandMode.BAND_31) return curve31
        val targetFreqs = frequenciesFor(targetMode)
        return targetFreqs.map { targetHz ->
            val logTarget = kotlin.math.ln(targetHz.toFloat())
            val exactIndex = BANDS_31.indexOfFirst { it >= targetHz }
            when {
                exactIndex <= 0 -> curve31.first()
                BANDS_31[exactIndex] == targetHz -> curve31[exactIndex]
                else -> {
                    val f0 = kotlin.math.ln(BANDS_31[exactIndex - 1].toFloat())
                    val f1 = kotlin.math.ln(BANDS_31[exactIndex].toFloat())
                    val t = ((logTarget - f0) / (f1 - f0)).coerceIn(0f, 1f)
                    curve31[exactIndex - 1] * (1f - t) + curve31[exactIndex] * t
                }
            }
        }
    }

    /**
     * Expands a 10 or 20 band curve back into a smooth 31-band master representation.
     */
    fun expandTo31(gains: List<Float>, sourceMode: EqBandMode): List<Float> {
        if (sourceMode == EqBandMode.BAND_31 && gains.size == 31) return gains
        val sourceFreqs = frequenciesFor(sourceMode)
        if (gains.size != sourceFreqs.size) return List(31) { 0f }
        return BANDS_31.map { targetHz ->
            val logTarget = kotlin.math.ln(targetHz.toFloat())
            val idx = sourceFreqs.indexOfFirst { it >= targetHz }
            when {
                idx <= 0 -> gains.first()
                sourceFreqs[idx] == targetHz -> gains[idx]
                else -> {
                    val f0 = kotlin.math.ln(sourceFreqs[idx - 1].toFloat())
                    val f1 = kotlin.math.ln(sourceFreqs[idx].toFloat())
                    val t = ((logTarget - f0) / (f1 - f0)).coerceIn(0f, 1f)
                    gains[idx - 1] * (1f - t) + gains[idx] * t
                }
            }
        }
    }
}

data class EqualizerPreset(
    val id: String,
    val name: String,
    val description: String,
    val bands31Db: List<Float>,
    val isCustom: Boolean = false,
)

enum class SurroundMode(val label: String) {
    HEADPHONE("Headphone Surround"),
    HOME_THEATRE("Home Theatre Mode"),
    BALANCED("Balanced Spatial"),
}

data class SurroundSettings(
    val enabled: Boolean = true,
    val virtual3dSurround: Float = 45f,
    val spatialEnhancement: Float = 40f,
    val wideStereo: Float = 35f,
    val virtualSpeakerPosition: Float = 0f, // -100..+100 deg
    val frontRearSimulation: Float = 15f,   // -100..+100
    val sideSurroundSimulation: Float = 35f,
    val heightChannelSimulation: Float = 25f,
    val surroundDepth: Float = 40f,
    val surroundWidth: Float = 50f,
    val spatialIntensity: Float = 45f,
    val mode: SurroundMode = SurroundMode.HOME_THEATRE,
)

enum class EchoPreset(val label: String) {
    OFF("Bypassed"),
    SUPER_ECHO("Super Echo"),
    DEEP_ECHO("Deep Echo"),
    CINEMA_ECHO("Cinema Echo"),
    HALL_REVERB("Hall Reverb"),
    STUDIO_REVERB("Studio Reverb"),
    ROOM_REVERB("Room Reverb"),
    CUSTOM("Custom Effect"),
}

data class EchoReverbSettings(
    val enabled: Boolean = false,
    val preset: EchoPreset = EchoPreset.OFF,
    val superEcho: Float = 0f,
    val deepEcho: Float = 0f,
    val cinemaEcho: Float = 0f,
    val hallReverb: Float = 20f,
    val studioReverb: Float = 15f,
    val roomReverb: Float = 10f,
    val delayMs: Float = 180f,       // 20..600 ms
    val echoFeedback: Float = 32f,   // 0..85 %
    val echoIntensity: Float = 35f,  // 0..100 %
    val reverbDepth: Float = 30f,    // 0..100 %
    val wetDryMix: Float = 25f,      // 0..100 %
)

enum class VirtualChannelMode(
    val label: String,
    val virtualChannelCount: Int,
    val description: String,
) {
    CH_2_1("2.1 Channel", 3, "Stereo L/R + Dedicated Sub-Bass LFE"),
    CH_3_1("3.1 Channel", 4, "L/R + Center Dialogue Focus + LFE"),
    CH_4_1("4.1 Channel", 5, "Quad Front/Rear Surround + LFE"),
    CH_5_1("5.1 Channel", 6, "Front L/C/R + Rear Surrounds + LFE"),
    CH_6_1("6.1 Channel", 7, "5.1 + Rear Center Virtual Matrix"),
    CH_7_1("7.1 Channel", 8, "Front + Side + Rear Virtual Stage + LFE"),
    CH_9_1("9.1 Channel", 10, "7.1 + Front Height Virtual Elevation"),
    CH_10_1("10.1 Channel", 11, "9.1 + Overhead Ambient Dispersion"),
    CH_11_1("11.1 Channel", 12, "7.1 + 4 Virtual Height & Width Arrays"),
    CH_12_1("12.1 Channel", 13, "Full 360° Virtual Dome + Dual Sub Focus"),
}

data class ChannelConfigSettings(
    val selectedMode: VirtualChannelMode = VirtualChannelMode.CH_5_1,
    val virtualSpeakerSimulation: Boolean = true,
    val surroundIntensity: Float = 55f,
    val speakerDistanceMeters: Float = 2.4f,
    val frontRearBalance: Float = 0f, // -100 (Rear) to +100 (Front)
    val channelUpmixing: Float = 60f,
    val spatialExpansion: Float = 50f,
)

data class BassAndEnhancerSettings(
    val bassBoostEnabled: Boolean = true,
    val deepBassEnhancement: Float = 35f,
    val bassBoost: Float = 30f,
    val trebleBoost: Float = 20f,
    val dynamicRangeControl: Float = 25f,
    val loudnessEqualization: Float = 20f,
    val dialogueClarity: Float = 30f,
    val vocalEnhancement: Float = 25f,
    val volumeBooster: Float = 0f,        // 0..100% with soft-clipping protection
    val automaticGainControl: Float = 20f,
    val stereoExpansion: Float = 35f,
    val audioNormalization: Float = 25f,
    val noiseReduction: Float = 15f,
    val nightListeningMode: Boolean = false,
    val nightModeStrength: Float = 50f,
)

enum class OutputProfile(val label: String) {
    AUTO("Auto Detect"),
    HEADPHONE("Headphone Mode"),
    SPEAKER("Speaker Mode"),
    TV("TV Mode"),
}

data class AppSettings(
    val audioEngineEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val defaultPresetName: String = "Normal",
    val outputProfile: OutputProfile = OutputProfile.TV,
    val selectedOutputDeviceId: Int? = null,
    val masterEffectIntensity: Float = 100f,
    val attachToSystemSession: Boolean = true,
)

data class ExternalAudioSessionInfo(
    val sessionId: Int,
    val packageName: String,
    val contentType: Int,
)

data class MultiAppAudioStatus(
    val globalMixAttached: Boolean = false,
    val globalMixSupported: Boolean = false,
    val activeExternalPlaybackCount: Int = 0,
    val capturedSessions: List<ExternalAudioSessionInfo> = emptyList(),
    val statusSummary: String = "Initializing multi-app audio monitor...",
)

data class OutputDeviceSummary(
    val id: Int,
    val name: String,
    val typeLabel: String,
    val channelCounts: List<Int>,
    val sampleRates: List<Int>,
    val encodings: List<String>,
)

data class AudioHardwareReport(
    val activeOutputName: String = "System Output",
    val activeOutputType: String = "Speaker / TV",
    val hardwareMaxChannels: Int = 2,
    val hardwareSampleRateHz: Int = 48000,
    val supportsPhysicalMultichannel: Boolean = false,
    val supportedFormats: Map<String, Boolean> = emptyMap(),
    val connectedDevices: List<OutputDeviceSummary> = emptyList(),
)

data class MediaSourceMetadata(
    val displayName: String = "Built-in Reference Synth",
    val isBuiltInDemo: Boolean = true,
    val containerLabel: String = "Internal 32-bit Float PCM",
    val codecLabel: String = "PCM Stereo",
    val sampleRateHz: Int = 48000,
    val channelCount: Int = 2,
    val channelLayoutLabel: String = "Stereo (2.0 CH)",
    val bitDepthLabel: String = "16-bit / 32-bit DSP",
    val bitrateKbps: Int? = null,
    val detectedFormatBadges: Set<String> = setOf("PCM", "Stereo"),
)

data class NativeAudioEffectStatus(
    val audioSessionId: Int = 0,
    val equalizerSupported: Boolean = false,
    val equalizerBands: Int = 0,
    val bassBoostSupported: Boolean = false,
    val virtualizerSupported: Boolean = false,
    val reverbSupported: Boolean = false,
    val loudnessSupported: Boolean = false,
    val dynamicsProcessingSupported: Boolean = false,
    val statusNote: String = "Initializing audio engine...",
)
