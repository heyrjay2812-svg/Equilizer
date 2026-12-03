package com.example.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import com.example.memc.MemcGlRenderer
import com.example.model.BuiltInVideos
import com.example.model.MediaTrackOption
import com.example.model.MemcConfig
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
import com.example.model.VideoAspectMode
import com.example.model.VideoCatalogItem
import com.example.model.VideoSourceType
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

class MotionVideoPlayer(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playback = MutableStateFlow(PlaybackSnapshot())
    val playback: StateFlow<PlaybackSnapshot> = _playback.asStateFlow()

    private var activeItem: VideoCatalogItem = BuiltInVideos.CALIBRATION_24
    private var decoderSurface: Surface? = null
    private var positionPollJob: Job? = null
    private var calibrationPlaying = false
    private var currentTracksSnapshot: Tracks = Tracks.EMPTY
    private var pendingResumeMs: Long = 0L

    val glRenderer = MemcGlRenderer(
        onDecoderSurfaceAvailable = { surface ->
            mainHandler.post {
                decoderSurface = surface
                exoPlayer.setVideoSurface(surface)
            }
        },
    )

    val telemetry: StateFlow<MemcTelemetry> = glRenderer.telemetry

    private val exoPlayer: ExoPlayer = ExoPlayer.Builder(appContext).build().apply {
        repeatMode = Player.REPEAT_MODE_ONE
        addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    glRenderer.setVideoDimensions(videoSize.width, videoSize.height)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isCalibrationItem()) return
                if (playbackState == Player.STATE_READY && pendingResumeMs > 2_000L) {
                    val dur = duration.takeIf { it != C.TIME_UNSET } ?: 0L
                    if (dur > 0L && pendingResumeMs < dur - 5_000L) {
                        seekTo(pendingResumeMs)
                    }
                    pendingResumeMs = 0L
                }
                _playback.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        durationMs = duration.takeIf { d -> d != C.TIME_UNSET } ?: 0L,
                        positionMs = currentPosition.coerceAtLeast(0L),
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

                tracks.groups.forEachIndexed { gIdx, group ->
                    when (group.type) {
                        C.TRACK_TYPE_VIDEO -> {
                            for (i in 0 until group.length) {
                                if (group.isTrackSelected(i)) {
                                    val fmt = group.getTrackFormat(i)
                                    val mime = fmt.sampleMimeType.orEmpty().substringAfter('/').uppercase()
                                    vCodec = "$mime ${fmt.width}×${fmt.height}"
                                }
                            }
                        }
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val lang = fmt.language?.uppercase() ?: "UND"
                                val ch = if (fmt.channelCount > 2) "${fmt.channelCount}.0 CH" else "2.0"
                                val title = fmt.label ?: "Audio ${audioOpts.size + 1} ($lang • $ch)"
                                val selected = group.isTrackSelected(i)
                                if (selected) {
                                    val mime = fmt.sampleMimeType.orEmpty().substringAfter('/').uppercase()
                                    aCodec = "$mime $ch"
                                }
                                audioOpts += MediaTrackOption(gIdx, i, title, fmt.language, selected)
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until group.length) {
                                val fmt = group.getTrackFormat(i)
                                val lang = fmt.language?.uppercase() ?: "CC"
                                val title = fmt.label ?: "Subtitles ${subOpts.size + 1} ($lang)"
                                subOpts += MediaTrackOption(gIdx, i, title, fmt.language, group.isTrackSelected(i))
                            }
                        }
                    }
                }
                _playback.update {
                    it.copy(
                        videoCodec = vCodec,
                        audioCodec = aCodec,
                        audioTracks = audioOpts,
                        subtitleTracks = subOpts,
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _playback.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = error.localizedMessage ?: "Unable to play video",
                    )
                }
            }
        })
    }

    init {
        glRenderer.start()
        startPositionPolling()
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

    fun loadCatalogItem(item: VideoCatalogItem, startPositionMs: Long = item.resumePositionMs) {
        activeItem = item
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
                    activeCues = emptyList(),
                    errorMessage = null,
                    videoCodec = "Media3 Hardware",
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

    fun release() {
        positionPollJob?.cancel()
        exoPlayer.clearVideoSurface()
        exoPlayer.release()
        glRenderer.release()
    }
}
