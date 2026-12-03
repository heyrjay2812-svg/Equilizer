package com.example.model

enum class NavDestination(
    val route: String,
    val title: String,
    val subtitle: String,
) {
    PLAYER("player", "Player", "Live 120 FPS MEMC Cinema Viewport"),
    LIBRARY("library", "Library & Streams", "Local Videos, Streams & 24fps Motion Lab"),
    MEMC_STUDIO("memc_studio", "MEMC Studio", "Real-Time Optical Flow & 120 FPS Tuning"),
    DISPLAY_INFO("display_info", "Display & Engine", "120Hz Panel Modes, Decoder & GPU Telemetry"),
}

enum class MemcTargetFps(val label: String, val fps: Float) {
    SOURCE("Source", 0f),
    FPS_48("48 FPS", 48f),
    FPS_60("60 FPS", 60f),
    FPS_90("90 FPS", 90f),
    FPS_120("120 FPS", 120f),
}

enum class MemcPreset(val label: String, val tagline: String) {
    OFF("Off (Native)", "Bypass GPU MEMC — display exact decoded frames"),
    CINEMA_24_TO_120("Cinema 24→120", "Smooth 24fps film judder up to 120 FPS with strict scene-cut lock"),
    SMOOTH_60("Smooth 60", "Balanced 60 FPS optical-flow interpolation for drama & TV"),
    SPORTS_120("Sports 120 Max", "Wide motion search & crisp 120 FPS de-blur for fast pans"),
    CUSTOM("Custom", "Manual MEMC optical-flow parameters"),
}

data class MemcConfig(
    val enabled: Boolean = true,
    val preset: MemcPreset = MemcPreset.CINEMA_24_TO_120,
    val targetFps: MemcTargetFps = MemcTargetFps.FPS_120,
    val deJudder: Float = 8.5f,           // 0..10 (interpolation authority)
    val deBlur: Float = 7.0f,             // 0..10 (motion edge clarity)
    val motionSearchRadius: Float = 14f,  // 4..24 grid px
    val sceneCutThreshold: Float = 0.26f, // 0.05..0.80 SAD cut protection
    val clearMotionBfi: Float = 0f,       // 0..35% persistence reduction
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
            MemcPreset.SPORTS_120 -> MemcConfig(
                enabled = true,
                preset = preset,
                targetFps = MemcTargetFps.FPS_120,
                deJudder = 10.0f,
                deBlur = 9.0f,
                motionSearchRadius = 20f,
                sceneCutThreshold = 0.34f,
                clearMotionBfi = 12f,
            )
            MemcPreset.CUSTOM -> MemcConfig(
                enabled = true,
                preset = preset,
            )
        }
    }
}

enum class VideoSourceType {
    CALIBRATION_24FPS,
    CALIBRATION_30FPS,
    NETWORK_STREAM,
    LOCAL_FILE,
}

data class VideoCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val url: String,
    val sourceType: VideoSourceType,
    val nominalFps: Float,
    val badge: String,
)

object BuiltInVideos {
    val CALIBRATION_24 = VideoCatalogItem(
        id = "cal_24",
        title = "24 FPS Cinema Motion Lab",
        subtitle = "Real-time GPU 24 Hz panning bars & targets — test 24→120 FPS split-screen",
        url = "internal://calibration_24fps",
        sourceType = VideoSourceType.CALIBRATION_24FPS,
        nominalFps = 24f,
        badge = "24 FPS → 120 FPS",
    )

    val CALIBRATION_30 = VideoCatalogItem(
        id = "cal_30",
        title = "30 FPS Broadcast Pan Lab",
        subtitle = "Real-time 30 Hz high-contrast ticker & sweeping beams for MEMC tuning",
        url = "internal://calibration_30fps",
        sourceType = VideoSourceType.CALIBRATION_30FPS,
        nominalFps = 30f,
        badge = "30 FPS → 120 FPS",
    )

    val STREAMS: List<VideoCatalogItem> = listOf(
        CALIBRATION_24,
        CALIBRATION_30,
        VideoCatalogItem(
            id = "bbb_mp4",
            title = "Big Buck Bunny (1080p MP4)",
            subtitle = "Blender Foundation open cinema test stream • smooth panning & foliage",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "MP4 • HTTPS",
        ),
        VideoCatalogItem(
            id = "tos_mp4",
            title = "Tears of Steel (Sci-Fi 24fps)",
            subtitle = "Live-action & VFX action pans • ideal for scene-cut & halo stress tests",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "24 FPS • HTTPS",
        ),
        VideoCatalogItem(
            id = "sintel_mp4",
            title = "Sintel (Open Film)",
            subtitle = "Wide sweeping camera pans & fast combat motion",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "FILM • HTTPS",
        ),
        VideoCatalogItem(
            id = "for_bigger_blazes",
            title = "For Bigger Blazes (Fast Action)",
            subtitle = "Quick 720p stream for rapid MEMC motion-search testing",
            url = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 30f,
            badge = "FAST • HTTPS",
        ),
    )
}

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
    val avgMotionMagnitude: Float = 0f,
    val sceneCutDetected: Boolean = false,
    val interpolationRatio: String = "5.0×",
    val activePipelineLabel: String = "GPU Optical Flow MEMC Ready",
    val videoWidth: Int = 1920,
    val videoHeight: Int = 1080,
)

data class PlaybackSnapshot(
    val isPlaying: Boolean = true,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val videoCodec: String = "H.264 / GPU Surface",
    val audioCodec: String = "Stereo AAC",
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null,
)
