package com.example.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.example.memc.MemcGlRenderer
import com.example.model.BuiltInVideos
import com.example.model.MediaTrackOption
import com.example.model.MemcConfig
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
import com.example.model.VideoAspectMode
import com.example.model.VideoCatalogItem
import com.example.model.VideoSourceType
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
private class SafeNextRenderersFactory(
    context: Context,
    private val ffmpegAvailable: Boolean,
) : DefaultRenderersFactory(context) {

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
        if (!ffmpegAvailable || extensionRendererMode == EXTENSION_RENDERER_MODE_OFF) return
        try {
            val renderer = FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
            val idx = if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) 0 else out.size
            out.add(idx.coerceIn(0, out.size), renderer)
        } catch (t: Throwable) {
            Log.w("SafeRenderers", "FFmpeg audio renderer skipped: ${t.message}")
        }
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
        if (!ffmpegAvailable || extensionRendererMode == EXTENSION_RENDERER_MODE_OFF) return
        try {
            val renderer = FfmpegVideoRenderer(allowedVideoJoiningTimeMs, eventHandler, eventListener, 50)
            val idx = if (extensionRendererMode == EXTENSION_RENDERER_MODE_PREFER) 0 else out.size
            out.add(idx.coerceIn(0, out.size), renderer)
        } catch (t: Throwable) {
            Log.w("SafeRenderers", "FFmpeg video renderer skipped: ${t.message}")
        }
    }
}

@OptIn(UnstableApi::class)
class MotionVideoPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val ffmpegReady: Boolean = runCatching {
        // Explicit topological order prevents dlopen failures on Android 7/8 TV boxes (e.g. Mi Box)
        FfmpegLibrary.setLibraries("avutil", "swresample", "swscale", "avcodec", "media3ext")
        FfmpegLibrary.isAvailable()
    }.getOrDefault(false)

    private val _playback = MutableStateFlow(PlaybackSnapshot(ffmpegAvailable = ffmpegReady))
    val playback: StateFlow<PlaybackSnapshot> = _playback.asStateFlow()

    private var activeItem: VideoCatalogItem = BuiltInVideos.CALIBRATION_24
    private var decoderSurface: Surface? = null
    private var positionPollJob: Job? = null
    private var calibrationPlaying = false
    private var currentTracksSnapshot: Tracks = Tracks.EMPTY
    private var pendingResumeMs: Long = 0L
    private var preferFfmpegDecoder: Boolean = false
    private var autoFallbackAttemptedForItem: Boolean = false

    private val okHttpClient = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val glRenderer = MemcGlRenderer(
        onDecoderSurfaceAvailable = { surface ->
            mainHandler.post {
                decoderSurface = surface
                runCatching { exoPlayer.setVideoSurface(surface) }
            }
        },
    )

    val telemetry: StateFlow<MemcTelemetry> = glRenderer.telemetry

    private var exoPlayer: ExoPlayer = createExoPlayer(preferFfmpeg = false)

    init {
        glRenderer.start()
        startPositionPolling()
    }

    private fun createExoPlayer(
        preferFfmpeg: Boolean,
        savedTrackParams: TrackSelectionParameters? = null,
        savedSpeed: Float = 1.0f,
    ): ExoPlayer {
        val renderersFactory = SafeNextRenderersFactory(appContext, ffmpegReady)
            .setExtensionRendererMode(
                when {
                    !ffmpegReady -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
                    preferFfmpeg -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                    else -> DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                },
            )
            .setEnableDecoderFallback(true)

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
            )

        val okHttpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("MotionTV120/2.2 (AndroidTV; ExoPlayer/Media3)")
        val dataSourceFactory = DefaultDataSource.Factory(appContext, okHttpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        // Balanced buffer limits for 1.5GB-2GB RAM Android TV boxes (Mi Box) + phones
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(10_000, 30_000, 1_500, 3_000)
            .build()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                setAudioAttributes(audioAttrs, true)
                setHandleAudioBecomingNoisy(true)
                if (savedTrackParams != null) {
                    trackSelectionParameters = savedTrackParams
                }
                if (savedSpeed != 1.0f) {
                    playbackParameters = PlaybackParameters(savedSpeed)
                }
                decoderSurface?.let { setVideoSurface(it) }
                addListener(playerListener)
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                glRenderer.setVideoDimensions(videoSize.width, videoSize.height)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (isCalibrationItem()) return
            if (playbackState == Player.STATE_READY && pendingResumeMs > 2_000L) {
                val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                if (dur > 0L && pendingResumeMs < dur - 5_000L) {
                    exoPlayer.seekTo(pendingResumeMs)
                }
                pendingResumeMs = 0L
            }
            _playback.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = exoPlayer.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0L,
                    positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                )
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isCalibrationItem()) return
            _playback.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onCues(cueGroup: CueGroup) {
            if (isCalibrationItem()) return
            val texts = cueGroup.cues.mapNotNull { cue ->
                cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }
            _playback.update { it.copy(activeCues = texts) }
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (isCalibrationItem()) return
            currentTracksSnapshot = tracks
            var vCodec = "Hardware Video"
            var aCodec = "Stereo Audio"
            val audioOpts = mutableListOf<MediaTrackOption>()
            val subOpts = mutableListOf<MediaTrackOption>()
            var hasVideoTrack = false
            var hasAudioTrack = false

            tracks.groups.forEachIndexed { gIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        if (group.length > 0) hasVideoTrack = true
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                val fmt = group.getTrackFormat(i)
                                val mime = formatCodecName(fmt.sampleMimeType)
                                val fpsNote = if (fmt.frameRate > 1f) " • ${fmt.frameRate.toInt()}fps" else ""
                                vCodec = "$mime ${fmt.width}×${fmt.height}$fpsNote"
                            }
                        }
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        if (group.length > 0) hasAudioTrack = true
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val lang = fmt.language?.uppercase() ?: "UND"
                            val ch = formatChannels(fmt.channelCount)
                            val mime = formatCodecName(fmt.sampleMimeType)
                            val sr = if (fmt.sampleRate > 0) " • ${fmt.sampleRate / 1000}kHz" else ""
                            val title = fmt.label?.takeIf { it.isNotBlank() }?.let { "$it ($mime $ch)" }
                                ?: "Audio ${audioOpts.size + 1} ($lang • $mime $ch)"
                            val selected = group.isTrackSelected(i)
                            if (selected) {
                                aCodec = "$mime $ch$sr"
                            }
                            audioOpts += MediaTrackOption(gIdx, i, title, fmt.language, selected)
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val lang = fmt.language?.uppercase() ?: "CC"
                            val mime = formatCodecName(fmt.sampleMimeType)
                            val title = fmt.label ?: "Subtitles ${subOpts.size + 1} ($lang • $mime)"
                            subOpts += MediaTrackOption(gIdx, i, title, fmt.language, group.isTrackSelected(i))
                        }
                    }
                }
            }
            val audioOnly = !hasVideoTrack && hasAudioTrack
            if (audioOnly) {
                vCodec = "Audio Only"
            }
            _playback.update {
                it.copy(
                    videoCodec = vCodec,
                    audioCodec = aCodec,
                    isAudioOnly = audioOnly,
                    audioTracks = audioOpts,
                    subtitleTracks = subOpts,
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (!isCalibrationItem() && !preferFfmpegDecoder && !autoFallbackAttemptedForItem && ffmpegReady) {
                autoFallbackAttemptedForItem = true
                val resumeAt = exoPlayer.currentPosition.coerceAtLeast(pendingResumeMs)
                rebuildPlayerAndPrepare(preferFfmpeg = true, startPosMs = resumeAt)
                return
            }
            _playback.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "Unable to decode media stream",
                )
            }
        }
    }

    private fun isCalibrationItem(): Boolean =
        activeItem.sourceType == VideoSourceType.CALIBRATION_24FPS ||
            activeItem.sourceType == VideoSourceType.CALIBRATION_30FPS

    fun updateMemcConfig(config: MemcConfig) {
        glRenderer.updateConfig(config)
    }

    fun setAspectMode(mode: VideoAspectMode) {
        glRenderer.setAspectMode(mode)
        _playback.update { it.copy(aspectMode = mode) }
    }

    fun setPreferFfmpegDecoder(prefer: Boolean) {
        if (preferFfmpegDecoder == prefer) return
        preferFfmpegDecoder = prefer
        _playback.update { it.copy(preferFfmpegDecoder = prefer) }
        if (!isCalibrationItem() && exoPlayer.playbackState != Player.STATE_IDLE) {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            rebuildPlayerAndPrepare(preferFfmpeg = prefer, startPosMs = pos)
        }
    }

    private fun rebuildPlayerAndPrepare(preferFfmpeg: Boolean, startPosMs: Long) {
        val oldPlayer = exoPlayer
        val oldParams = oldPlayer.trackSelectionParameters
        val oldSpeed = _playback.value.playbackSpeed
        val shouldPlay = oldPlayer.playWhenReady
        oldPlayer.removeListener(playerListener)
        oldPlayer.clearVideoSurface()
        oldPlayer.release()

        preferFfmpegDecoder = preferFfmpeg
        exoPlayer = createExoPlayer(
            preferFfmpeg = preferFfmpeg,
            savedTrackParams = oldParams,
            savedSpeed = oldSpeed,
        )
        pendingResumeMs = startPosMs
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeItem.url)))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = shouldPlay
        _playback.update {
            it.copy(
                preferFfmpegDecoder = preferFfmpeg,
                isBuffering = true,
                errorMessage = null,
            )
        }
    }

    fun loadCatalogItem(item: VideoCatalogItem, startPositionMs: Long = item.resumePositionMs) {
        activeItem = item
        autoFallbackAttemptedForItem = false
        if (isCalibrationItem()) {
            pendingResumeMs = 0L
            exoPlayer.pause()
            exoPlayer.clearMediaItems()
            calibrationPlaying = true
            glRenderer.setCalibrationMode(
                active = true,
                sourceFps = item.nominalFps,
                playing = true,
            )
            _playback.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = false,
                    isAudioOnly = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    videoCodec = "Motion Lab ${item.nominalFps.toInt()} Hz",
                    audioCodec = "Silent Calibration",
                    audioTracks = emptyList(),
                    subtitleTracks = emptyList(),
                    activeCues = emptyList(),
                    errorMessage = null,
                )
            }
        } else {
            pendingResumeMs = startPositionMs
            glRenderer.setCalibrationMode(active = false, sourceFps = item.nominalFps, playing = false)
            decoderSurface?.let { exoPlayer.setVideoSurface(it) }
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(item.url)))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            _playback.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    isAudioOnly = false,
                    activeCues = emptyList(),
                    errorMessage = null,
                    videoCodec = if (ffmpegReady) "Media3 + FFmpeg" else "Media3 Hardware",
                )
            }
        }
    }

    fun pausePlayback() {
        if (isCalibrationItem()) {
            calibrationPlaying = false
            glRenderer.setCalibrationMode(active = true, sourceFps = activeItem.nominalFps, playing = false)
            _playback.update { it.copy(isPlaying = false) }
        } else {
            exoPlayer.pause()
        }
    }

    fun togglePlayPause() {
        if (isCalibrationItem()) {
            calibrationPlaying = !calibrationPlaying
            glRenderer.setCalibrationMode(
                active = true,
                sourceFps = activeItem.nominalFps,
                playing = calibrationPlaying,
            )
            _playback.update { it.copy(isPlaying = calibrationPlaying) }
        } else {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            } else {
                exoPlayer.play()
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        if (isCalibrationItem()) return
        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        val next = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, dur)
        exoPlayer.seekTo(next)
        _playback.update { it.copy(positionMs = next) }
    }

    fun seekTo(positionMs: Long) {
        if (isCalibrationItem()) return
        val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        val next = positionMs.coerceIn(0L, dur)
        exoPlayer.seekTo(next)
        _playback.update { it.copy(positionMs = next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        if (!isCalibrationItem()) {
            exoPlayer.playbackParameters = PlaybackParameters(clamped)
        }
        _playback.update { it.copy(playbackSpeed = clamped) }
    }

    fun selectAudioTrack(option: MediaTrackOption) {
        val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun selectSubtitleTrack(option: MediaTrackOption?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _playback.update { it.copy(activeCues = emptyList()) }
        } else {
            val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    private fun startPositionPolling() {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            while (isActive) {
                if (!isCalibrationItem() && exoPlayer.playbackState != Player.STATE_IDLE) {
                    val dur = exoPlayer.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                    val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                    _playback.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = exoPlayer.isPlaying,
                        )
                    }
                }
                delay(250)
            }
        }
    }

    private fun formatChannels(count: Int): String = when {
        count <= 0 -> "Stereo"
        count == 1 -> "1.0"
        count == 2 -> "2.0"
        count == 6 -> "5.1"
        count == 8 -> "7.1"
        else -> "$count.0"
    }

    private fun formatCodecName(mime: String?): String {
        val raw = mime.orEmpty().lowercase()
        return when {
            raw.contains("hevc") || raw.contains("h265") -> "HEVC"
            raw.contains("avc") || raw.contains("h264") -> "H.264"
            raw.contains("av01") -> "AV1"
            raw.contains("vp9") -> "VP9"
            raw.contains("vp8") -> "VP8"
            raw.contains("mpeg2") -> "MPEG-2"
            raw.contains("mp4v") -> "MPEG-4"
            raw.contains("eac3") -> "E-AC3"
            raw.contains("ac3") -> "AC3"
            raw.contains("dts") -> "DTS"
            raw.contains("truehd") -> "TrueHD"
            raw.contains("mlp") -> "MLP"
            raw.contains("flac") -> "FLAC"
            raw.contains("alac") -> "ALAC"
            raw.contains("opus") -> "Opus"
            raw.contains("vorbis") -> "Vorbis"
            raw.contains("mp4a") -> "AAC"
            raw.contains("mpeg") -> "MP3"
            raw.contains("raw") -> "PCM"
            raw.contains("ssa") || raw.contains("ass") -> "ASS"
            raw.contains("subrip") -> "SRT"
            raw.contains("vtt") -> "VTT"
            raw.contains("pgs") -> "PGS"
            raw.contains("vobsub") -> "VobSub"
            else -> raw.substringAfter('/').uppercase().ifBlank { "MEDIA" }
        }
    }

    fun release() {
        positionPollJob?.cancel()
        exoPlayer.removeListener(playerListener)
        exoPlayer.clearVideoSurface()
        exoPlayer.release()
        glRenderer.release()
    }
}
