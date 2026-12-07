package com.example.model

enum class ScreenMode {
    BROWSER,
    PLAYER,
}

enum class VideoAspectMode(val label: String) {
    FIT("Fit Screen"),
    FILL("Fill / Crop"),
}

enum class MemcTargetFps(val label: String, val fps: Float) {
    SOURCE("Source", 0f),
    FPS_48("48 FPS", 48f),
    FPS_60("60 FPS", 60f),
    FPS_90("90 FPS", 90f),
    FPS_120("120 FPS", 120f),
}

enum class MemcPreset(val label: String, val tagline: String) {
    OFF("Off", "Native source frames without interpolation"),
    SMOOTH_60("Smooth 60", "Balanced 60 FPS motion smoothing"),
    CINEMA_24_TO_120("Cinema 120", "Fluid 24→120 FPS with strict scene-cut lock"),
    SPORTS_120("Sports 120", "Fast-action search & 120 FPS de-blur"),
    CUSTOM("Custom", "Custom smoothness & clarity"),
}

data class MemcConfig(
    val enabled: Boolean = true,
    val preset: MemcPreset = MemcPreset.CINEMA_24_TO_120,
    val targetFps: MemcTargetFps = MemcTargetFps.FPS_120,
    val deJudder: Float = 8.5f,           // 0..10
    val deBlur: Float = 7.0f,             // 0..10
    val motionSearchRadius: Float = 14f,  // 4..24 px
    val sceneCutThreshold: Float = 0.26f, // 0.05..0.80
    val clearMotionBfi: Float = 0f,       // 0..35%
    val splitComparison: Boolean = false,
    val autoSwitchRefreshRate: Boolean = true,
    val showTelemetryHud: Boolean = true,
) {
    companion object {
        fun forPreset(preset: MemcPreset): MemcConfig = when (preset) {
            MemcPreset.OFF -> MemcConfig(
                enabled = false,
                preset = preset,
                targetFps = MemcTargetFps.SOURCE,
                deJudder = 0f,
                deBlur = 0f,
                motionSearchRadius = 8f,
                sceneCutThreshold = 0.28f,
                clearMotionBfi = 0f,
            )
            MemcPreset.SMOOTH_60 -> MemcConfig(
                enabled = true,
                preset = preset,
                targetFps = MemcTargetFps.FPS_60,
                deJudder = 6.5f,
                deBlur = 5.5f,
                motionSearchRadius = 12f,
                sceneCutThreshold = 0.28f,
                clearMotionBfi = 0f,
            )
            MemcPreset.CINEMA_24_TO_120 -> MemcConfig(
                enabled = true,
                preset = preset,
                targetFps = MemcTargetFps.FPS_120,
                deJudder = 8.5f,
                deBlur = 6.5f,
                motionSearchRadius = 14f,
                sceneCutThreshold = 0.25f,
                clearMotionBfi = 0f,
            )
            MemcPreset.SPORTS_120 -> MemcConfig(
                enabled = true,
                preset = preset,
                targetFps = MemcTargetFps.FPS_120,
                deJudder = 10.0f,
                deBlur = 9.0f,
                motionSearchRadius = 20f,
                sceneCutThreshold = 0.34f,
                clearMotionBfi = 10f,
            )
            MemcPreset.CUSTOM -> MemcConfig(
                enabled = true,
                preset = preset,
            )
        }
    }
}

enum class VideoSourceType(val categoryLabel: String) {
    LOCAL_FILE("My Videos"),
    NETWORK_STREAM("Streams"),
    CALIBRATION_24FPS("Motion Lab"),
    CALIBRATION_30FPS("Motion Lab"),
}

data class VideoCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val sourceType: VideoSourceType,
    val nominalFps: Float,
    val badge: String,
    val resumePositionMs: Long = 0L,
    val durationMs: Long = 0L,
)

object BuiltInVideos {
    val CALIBRATION_24 = VideoCatalogItem(
        id = "cal_24",
        title = "24 FPS Cinema Motion Lab",
        subtitle = "Built-in 24 Hz panning test scene for instant 24→120 FPS MEMC verification",
        url = "internal://calibration_24fps",
        sourceType = VideoSourceType.CALIBRATION_24FPS,
        nominalFps = 24f,
        badge = "24 FPS LAB",
    )

    val CALIBRATION_30 = VideoCatalogItem(
        id = "cal_30",
        title = "30 FPS Broadcast Pan Lab",
        subtitle = "Built-in 30 Hz high-contrast ticker & sweeping beams",
        url = "internal://calibration_30fps",
        sourceType = VideoSourceType.CALIBRATION_30FPS,
        nominalFps = 30f,
        badge = "30 FPS LAB",
    )

    val STREAMS: List<VideoCatalogItem> = listOf(
        VideoCatalogItem(
            id = "bbb_mp4",
            title = "Big Buck Bunny",
            subtitle = "1080p Blender Open Film • Smooth forest camera pans",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "1080p MP4",
        ),
        VideoCatalogItem(
            id = "tos_mp4",
            title = "Tears of Steel",
            subtitle = "Live-action Sci-Fi • 24 FPS scene-cut & halo stress test",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "24 FPS FILM",
        ),
        VideoCatalogItem(
            id = "sintel_mp4",
            title = "Sintel",
            subtitle = "Animated Fantasy Short • Sweeping aerial & combat motion",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "FILM MP4",
        ),
        VideoCatalogItem(
            id = "for_bigger_blazes",
            title = "For Bigger Blazes",
            subtitle = "Fast-paced 720p action clip",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 30f,
            badge = "720p MP4",
        ),
        CALIBRATION_24,
        CALIBRATION_30,
    )
}

data class MediaTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val isSelected: Boolean,
)

data class DisplayModeSummary(
    val modeId: Int,
    val width: Int,
    val height: Int,
    val refreshRateHz: Float,
    val isActive: Boolean,
)

data class DisplayRefreshReport(
    val displayName: String = "Primary Display",
    val currentRefreshHz: Float = 60f,
    val maxSupportedHz: Float = 60f,
    val supports120Hz: Boolean = false,
    val supports90Hz: Boolean = false,
    val activeModeId: Int = 0,
    val activeResolution: String = "1920 × 1080",
    val supportedModes: List<DisplayModeSummary> = emptyList(),
    val statusNote: String = "Inspecting display refresh modes...",
)

data class MemcTelemetry(
    val sourceFps: Float = 24f,
    val targetOutputFps: Float = 120f,
    val actualRenderFps: Float = 60f,
    val synthesizedFramesPerSec: Float = 0f,
    val gpuPassTimeMs: Float = 0f,
    val interpolationRatio: String = "5.0×",
    val activePipelineLabel: String = "GPU MEMC Ready",
    val videoWidth: Int = 1920,
    val videoHeight: Int = 1080,
)

data class PlaybackSnapshot(
    val isPlaying: Boolean = true,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val videoCodec: String = "H.264",
    val audioCodec: String = "Stereo AAC",
    val isAudioOnly: Boolean = false,
    val preferFfmpegDecoder: Boolean = false,
    val ffmpegAvailable: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val aspectMode: VideoAspectMode = VideoAspectMode.FIT,
    val audioTracks: List<MediaTrackOption> = emptyList(),
    val subtitleTracks: List<MediaTrackOption> = emptyList(),
    val activeCues: List<String> = emptyList(),
    val errorMessage: String? = null,
)

enum class AudioPreset(val label: String, val gains: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    CINEMA_SURROUND("Cinema Surround", listOf(4.5f, 3.5f, 1.5f, 0f, -1.0f, 1.5f, 3.0f, 4.5f, 5.0f, 4.5f)),
    BASS_BOOSTER("Bass Booster", listOf(7.5f, 6.5f, 4.5f, 2.0f, 0f, -1.0f, -1.5f, 0f, 0f, 0f)),
    VOCAL_BOOST("Vocal Boost", listOf(-2.0f, -1.0f, 0f, 2.5f, 5.5f, 6.5f, 4.5f, 2.0f, 0f, -1.0f)),
    ROCK("Rock", listOf(5.0f, 4.0f, 2.5f, 1.0f, -1.0f, 0f, 2.5f, 4.0f, 5.0f, 5.5f)),
    POP("Pop", listOf(-1.0f, 1.0f, 3.5f, 4.5f, 3.0f, 0f, -1.0f, -1.5f, -1.0f, -1.0f)),
    JAZZ("Jazz", listOf(3.0f, 2.0f, 1.0f, 2.5f, -1.5f, -1.5f, 0f, 2.0f, 3.5f, 4.0f)),
    CLASSICAL("Classical", listOf(4.5f, 3.5f, 2.5f, 3.0f, -1.0f, -1.0f, 0f, 2.5f, 3.5f, 4.0f)),
    ELECTRONIC("Electronic", listOf(5.5f, 4.5f, 0f, -2.5f, -1.0f, 1.5f, 3.5f, 4.5f, 5.0f, 5.5f)),
}

enum class SurroundMode(val label: String) {
    STANDARD("Standard 3D"),
    SURROUND_PLUS("Surround Plus"),
    SURROUND_ULTRA_PRO("Surround Ultra Pro"),
    DTS_SURROUND("DTS Surround"),
    DTX_SURROUND("DTX / DTS:X"),
}

data class AudioEqualizerConfig(
    val enabled: Boolean = true,
    val preset: AudioPreset = AudioPreset.CINEMA_SURROUND,
    val bandGains: List<Float> = AudioPreset.CINEMA_SURROUND.gains, // 10 bands: 32Hz to 16kHz (-15dB to +15dB)
    val bassBoostStrength: Int = 75, // 0..100%
    val surroundStrength: Int = 85, // 0..100% (3D Spatializer)
    val surroundMode: SurroundMode = SurroundMode.SURROUND_PLUS,
    val reverbPreset: Int = 1, // 0=None, 1=SmallRoom, 2=MediumHall, 3=LargeHall, 4=Plate
    val echoEnabled: Boolean = false,
    val echoStrength: Int = 50, // 0..100%
)

