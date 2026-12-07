package com.example.player

import android.content.Context
import android.graphics.SurfaceTexture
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
import java.util.concurrent.atomic.AtomicBoolean

private object FfmpegBridge {
    private val attempted = AtomicBoolean(false)
    @Volatile
    private var available: Boolean = false

    fun ensureInitializedSync(): Boolean {
        if (attempted.compareAndSet(false, true)) {
            available = runCatching {
                FfmpegLibrary.setLibraries("avutil", "swresample", "swscale", "avcodec", "media3ext")
                FfmpegLibrary.isAvailable()
            }.getOrElse { err ->
                Log.w("FfmpegBridge", "FFmpeg native init skipped: ${err.message}")
                false
            }
        }
        return available
    }

    fun isReady(): Boolean = available
}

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

    private val _playback = MutableStateFlow(PlaybackSnapshot(ffmpegAvailable = FfmpegBridge.isReady()))
    val playback: StateFlow<PlaybackSnapshot> = _playback.asStateFlow()

    private var activeItem: VideoCatalogItem = BuiltInVideos.CALIBRATION_24
    private var decoderSurface: Surface? = null
    private var activeOutputSurfaceTexture: SurfaceTexture? = null
    private var fallbackDirectSurface: Surface? = null
    private var useDirectSurfaceFallback: Boolean = false
    private var positionPollJob: Job? = null
    private var calibrationPlaying = false
    private var currentTracksSnapshot: Tracks = Tracks.EMPTY
    private var pendingResumeMs: Long = 0L
    private var preferFfmpegDecoder: Boolean = false
    private var autoFallbackAttemptedForItem: Boolean = false

    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    val glRenderer = MemcGlRenderer(
        onDecoderSurfaceAvailable = { surface ->
            mainHandler.post {
                decoderSurface = surface
                if (!useDirectSurfaceFallback) {
                    runCatching { exoPlayer?.setVideoSurface(surface) }
                }
            }
        },
        onGlPipelineFailed = {
            mainHandler.post {
                if (!useDirectSurfaceFallback) {
                    useDirectSurfaceFallback = true
                    attachDirectFallbackSurfaceLocked()
                }
            }
        },
    )

    val audioEqEngine = AudioEqualizerEngine()
    private var lastAppliedAudioConfig = com.example.model.AudioEqualizerConfig()
    val telemetry: StateFlow<MemcTelemetry> = glRenderer.telemetry

    fun updateAudioConfig(config: com.example.model.AudioEqualizerConfig) {
        lastAppliedAudioConfig = config
        audioEqEngine.applyConfig(config)
    }

    private var exoPlayer: ExoPlayer? = null

    init {
        // Warm FFmpeg native libs asynchronously after first UI frames settle
        scope.launch(Dispatchers.IO) {
            delay(1_200L)
            val ready = FfmpegBridge.ensureInitializedSync()
            _playback.update { it.copy(ffmpegAvailable = ready) }
        }
        startPositionPolling()
    }

    fun attachOutputSurfaceTexture(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        activeOutputSurfaceTexture = surfaceTexture
        if (useDirectSurfaceFallback) {
            attachDirectFallbackSurfaceLocked()
            return
        }
        val glSurface = runCatching { Surface(surfaceTexture) }.getOrNull()
        if (glSurface == null) {
            useDirectSurfaceFallback = true
            attachDirectFallbackSurfaceLocked()
            return
        }
        glRenderer.attachOutputSurface(glSurface, width, height)
    }

    fun updateOutputSurfaceSize(width: Int, height: Int) {
        if (!useDirectSurfaceFallback) {
            glRenderer.updateOutputSize(width, height)
        }
    }

    fun detachOutputSurfaceTexture() {
        runCatching { exoPlayer?.clearVideoSurface() }
        glRenderer.detachOutputSurface()
        runCatching { fallbackDirectSurface?.release() }
        fallbackDirectSurface = null
        activeOutputSurfaceTexture = null
    }

    private fun attachDirectFallbackSurfaceLocked() {
        val st = activeOutputSurfaceTexture ?: return
        runCatching {
            fallbackDirectSurface?.release()
            val surf = Surface(st)
            fallbackDirectSurface = surf
            exoPlayer?.setVideoSurface(surf)
        }
    }

    private fun ensureExoPlayer(
        preferFfmpeg: Boolean = preferFfmpegDecoder,
        savedTrackParams: TrackSelectionParameters? = null,
        savedSpeed: Float = _playback.value.playbackSpeed,
    ): ExoPlayer {
        exoPlayer?.let { return it }
        val ffmpegReady = FfmpegBridge.ensureInitializedSync()
        _playback.update { it.copy(ffmpegAvailable = ffmpegReady) }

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
                val activeSurface = if (useDirectSurfaceFallback) fallbackDirectSurface else decoderSurface
                activeSurface?.let { setVideoSurface(it) }
                addListener(playerListener)
                audioEqEngine.attachSession(audioSessionId, lastAppliedAudioConfig)
                exoPlayer = this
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
            val p = exoPlayer ?: return
            if (playbackState == Player.STATE_READY && pendingResumeMs > 2_000L) {
                val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                if (dur > 0L && pendingResumeMs < dur - 5_000L) {
                    p.seekTo(pendingResumeMs)
                }
                pendingResumeMs = 0L
            }
            _playback.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = p.duration.takeIf { d -> d != C.TIME_UNSET } ?: 0L,
                    positionMs = p.currentPosition.coerceAtLeast(0L),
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
            val p = exoPlayer
            if (!isCalibrationItem() && !preferFfmpegDecoder && !autoFallbackAttemptedForItem && FfmpegBridge.isReady()) {
                autoFallbackAttemptedForItem = true
                val resumeAt = p?.currentPosition?.coerceAtLeast(pendingResumeMs) ?: pendingResumeMs
                // Defer release/rebuild outside the active ExoPlayer listener callback
                mainHandler.post {
                    rebuildPlayerAndPrepare(preferFfmpeg = true, startPosMs = resumeAt)
                }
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
        val p = exoPlayer
        if (!isCalibrationItem() && p != null && p.playbackState != Player.STATE_IDLE) {
            val pos = p.currentPosition.coerceAtLeast(0L)
            rebuildPlayerAndPrepare(preferFfmpeg = prefer, startPosMs = pos)
        }
    }

    private fun rebuildPlayerAndPrepare(preferFfmpeg: Boolean, startPosMs: Long) {
        val oldPlayer = exoPlayer
        val oldParams = oldPlayer?.trackSelectionParameters
        val oldSpeed = _playback.value.playbackSpeed
        val shouldPlay = oldPlayer?.playWhenReady ?: true
        oldPlayer?.apply {
            removeListener(playerListener)
            clearVideoSurface()
            release()
        }
        exoPlayer = null

        preferFfmpegDecoder = preferFfmpeg
        val nextPlayer = ensureExoPlayer(
            preferFfmpeg = preferFfmpeg,
            savedTrackParams = oldParams,
            savedSpeed = oldSpeed,
        )
        pendingResumeMs = startPosMs
        nextPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(activeItem.url)))
        nextPlayer.prepare()
        nextPlayer.playWhenReady = shouldPlay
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
            exoPlayer?.apply {
                pause()
                clearMediaItems()
            }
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
            val p = ensureExoPlayer(preferFfmpeg = preferFfmpegDecoder)
            val activeSurface = if (useDirectSurfaceFallback) fallbackDirectSurface else decoderSurface
            activeSurface?.let { p.setVideoSurface(it) }
            p.setMediaItem(MediaItem.fromUri(Uri.parse(item.url)))
            p.prepare()
            p.playWhenReady = true
            _playback.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    isAudioOnly = false,
                    activeCues = emptyList(),
                    errorMessage = null,
                    videoCodec = if (FfmpegBridge.isReady()) "Media3 + FFmpeg" else "Media3 Hardware",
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
            exoPlayer?.pause()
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
            val p = exoPlayer ?: return
            if (p.isPlaying) {
                p.pause()
            } else {
                p.play()
            }
        }
    }

    fun seekBy(deltaMs: Long) {
        if (isCalibrationItem()) return
        val p = exoPlayer ?: return
        val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        val next = (p.currentPosition + deltaMs).coerceIn(0L, dur)
        p.seekTo(next)
        _playback.update { it.copy(positionMs = next) }
    }

    fun seekTo(positionMs: Long) {
        if (isCalibrationItem()) return
        val p = exoPlayer ?: return
        val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        val next = positionMs.coerceIn(0L, dur)
        p.seekTo(next)
        _playback.update { it.copy(positionMs = next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 2.0f)
        if (!isCalibrationItem()) {
            exoPlayer?.playbackParameters = PlaybackParameters(clamped)
        }
        _playback.update { it.copy(playbackSpeed = clamped) }
    }

    fun selectAudioTrack(option: MediaTrackOption) {
        val p = exoPlayer ?: return
        val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
    }

    fun selectSubtitleTrack(option: MediaTrackOption?) {
        val p = exoPlayer ?: return
        val builder = p.trackSelectionParameters.buildUpon()
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _playback.update { it.copy(activeCues = emptyList()) }
        } else {
            val group = currentTracksSnapshot.groups.getOrNull(option.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
        }
        p.trackSelectionParameters = builder.build()
    }

    private fun startPositionPolling() {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            while (isActive) {
                val p = exoPlayer
                if (!isCalibrationItem() && p != null && p.playbackState != Player.STATE_IDLE) {
                    val dur = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    _playback.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = dur,
                            isPlaying = p.isPlaying,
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
        exoPlayer?.apply {
            removeListener(playerListener)
            clearVideoSurface()
            release()
        }
        exoPlayer = null
        glRenderer.release()
        runCatching { fallbackDirectSurface?.release() }
        fallbackDirectSurface = null
        activeOutputSurfaceTexture = null
    }
}
