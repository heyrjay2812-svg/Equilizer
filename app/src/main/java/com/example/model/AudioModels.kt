package com.example.model

enum class NavDestination(
    val route: String,
    val title: String,
    val subtitle: String,
) {
    HOME("home", "Spatial Studio", "Live Spectrum & Spatial Modules"),
    STEREO_WIDENING("stereo_widening", "Stereo Widening", "Lite • Pro • Pro Max Width"),
    VIRTUALIZER("virtualizer", "Virtualizers", "3D HRTF & Virtual Speaker Stage"),
    SUPER_SURROUND_91("super_surround_91", "Super Surround 9.1", "DTX-Style 2.0 → 9.1 Channel Expansion"),
    SETTINGS("settings", "Settings", "Multi-App Engine, Output & About"),
}

enum class StereoWideningTier(val label: String, val tagline: String) {
    OFF("Off", "Bypassed native 2.0 stereo image"),
    LITE("Lite", "Natural subtle width with vocal phase safety"),
    PRO("Pro", "Expansive studio soundstage & side harmonic lift"),
    PRO_MAX("Pro Max", "Ultra-wide panoramic projection beyond speakers"),
    CUSTOM("Custom", "Manual stereo widening parameters"),
}

data class StereoWideningSettings(
    val enabled: Boolean = true,
    val tier: StereoWideningTier = StereoWideningTier.PRO,
    val stereoWidth: Float = 68f,         // 0..100%
    val sideChannelBoost: Float = 52f,    // 0..100%
    val spatialCrossfeed: Float = 38f,    // 0..100%
    val centerVocalLock: Float = 65f,     // 0..100%
) {
    companion object {
        fun forTier(tier: StereoWideningTier): StereoWideningSettings = when (tier) {
            StereoWideningTier.OFF -> StereoWideningSettings(
                enabled = false, tier = tier,
                stereoWidth = 0f, sideChannelBoost = 0f, spatialCrossfeed = 0f, centerVocalLock = 80f,
            )
            StereoWideningTier.LITE -> StereoWideningSettings(
                enabled = true, tier = tier,
                stereoWidth = 38f, sideChannelBoost = 28f, spatialCrossfeed = 20f, centerVocalLock = 80f,
            )
            StereoWideningTier.PRO -> StereoWideningSettings(
                enabled = true, tier = tier,
                stereoWidth = 68f, sideChannelBoost = 52f, spatialCrossfeed = 38f, centerVocalLock = 65f,
            )
            StereoWideningTier.PRO_MAX -> StereoWideningSettings(
                enabled = true, tier = tier,
                stereoWidth = 96f, sideChannelBoost = 84f, spatialCrossfeed = 68f, centerVocalLock = 50f,
            )
            StereoWideningTier.CUSTOM -> StereoWideningSettings(enabled = true, tier = tier)
        }
    }
}

enum class VirtualizerMode(val label: String) {
    TV_SPATIAL("TV Spatial"),
    HEADPHONE_3D("Headphone 3D"),
    CINEMA_STAGE("Cinema Stage"),
}

data class VirtualizerSettings(
    val enabled: Boolean = true,
    val mode: VirtualizerMode = VirtualizerMode.TV_SPATIAL,
    val virtualizerStrength: Float = 65f,   // 0..100%
    val soundstageDepth: Float = 55f,       // 0..100%
    val virtualSpeakerAngle: Float = 0f,    // -100..+100 deg
    val ambienceReflections: Float = 35f,   // 0..100%
)

enum class DtxSurroundPreset(val label: String, val subtitle: String) {
    DTX_CINEMA("DTX Cinema 9.1", "Full 2.0 → 9.1 theatrical dome, crisp center & deep LFE"),
    DTX_MUSIC("DTX Neural Music 9.1", "Balanced 360° musical surround with natural height air"),
    DTX_GAMING("DTX Precision 9.1", "Wide side & rear cues with elevated positional clarity"),
}

data class SuperSurround91Settings(
    val enabled: Boolean = true,
    val preset: DtxSurroundPreset = DtxSurroundPreset.DTX_CINEMA,
    val upmixExpansion: Float = 75f,       // 0..100% (2.0 -> 9.1 expansion)
    val surroundIntensity: Float = 68f,    // 0..100% (Side L/R + Rear L/R)
    val heightElevation: Float = 55f,      // 0..100% (Front Height L/R)
    val centerDialogueAnchor: Float = 50f, // 0..100% (Center C channel)
    val lfeSubWarmth: Float = 45f,         // 0..100% (.1 Sub-bass LFE)
    val virtualRoomDistance: Float = 2.6f, // 0.5..6.0 m
)

enum class OutputProfile(val label: String) {
    AUTO("Auto Detect"),
    TV("TV Mode"),
    HEADPHONE("Headphone Mode"),
    SPEAKER("Speaker Mode"),
}

data class AppSettings(
    val audioEngineEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val outputProfile: OutputProfile = OutputProfile.TV,
    val selectedOutputDeviceId: Int? = null,
    val masterSpatialIntensity: Float = 100f,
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
    val statusSummary: String = "Initializing multi-app spatial monitor...",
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
    val displayName: String = "Built-in Spatial Reference",
    val isBuiltInDemo: Boolean = true,
    val containerLabel: String = "Internal 32-bit Float PCM",
    val codecLabel: String = "2.0 Stereo PCM",
    val sampleRateHz: Int = 48000,
    val channelCount: Int = 2,
    val channelLayoutLabel: String = "2.0 Stereo Input → 9.1 Virtual Expansion",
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
    val statusNote: String = "Initializing spatial engine...",
)
