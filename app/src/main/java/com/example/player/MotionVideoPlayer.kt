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
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.example.memc.MemcGlRenderer
import com.example.model.BuiltInVideos
import com.example.model.MemcConfig
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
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
    private var calibrationPlaying = true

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

            override fun onTracksChanged(tracks: Tracks) {
                if (isCalibrationItem()) return
                var vCodec = "Hardware Video"
                var aCodec = "Stereo Audio"
                for (group in tracks.groups) {
                    if (!group.isSelected) continue
                    for (i in 0 until group.length) {
                        if (!group.isTrackSelected(i)) continue
                        val fmt = group.getTrackFormat(i)
                        val mime = fmt.sampleMimeType.orEmpty()
                        if (group.type == C.TRACK_TYPE_VIDEO) {
                            vCodec = "${mime.substringAfter('/').uppercase()} ${fmt.width}×${fmt.height}"
                        } else if (group.type == C.TRACK_TYPE_AUDIO) {
                            val ch = if (fmt.channelCount > 2) "${fmt.channelCount}.0 CH" else "2.0 Stereo"
                            aCodec = "${mime.substringAfter('/').uppercase()} $ch"
                        }
                    }
                }
                _playback.update { it.copy(videoCodec = vCodec, audioCodec = aCodec) }
            }

            override fun onPlayerError(error: PlaybackException) {
                _playback.update {
                    it.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = error.localizedMessage ?: "Unable to decode video stream",
                    )
                }
            }
        })
    }

    init {
        glRenderer.start()
        loadCatalogItem(BuiltInVideos.CALIBRATION_24)
        startPositionPolling()
    }

    private fun isCalibrationItem(): Boolean =
        activeItem.sourceType == VideoSourceType.CALIBRATION_24FPS ||
            activeItem.sourceType == VideoSourceType.CALIBRATION_30FPS

    fun updateMemcConfig(config: MemcConfig) {
        glRenderer.updateConfig(config)
    }

    fun loadCatalogItem(item: VideoCatalogItem) {
        activeItem = item
        if (isCalibrationItem()) {
            exoPlayer.pause()
            exoPlayer.clearMediaItems()
            calibrationPlaying = true
            glRenderer.setCalibrationMode(
                active = true,
                sourceFps = item.nominalFps,
                playing = true,
            )
            _playback.value = PlaybackSnapshot(
                isPlaying = true,
                isBuffering = false,
                positionMs = 0L,
                durationMs = 0L,
                videoCodec = "Procedural GLES3 ${item.nominalFps.toInt()} Hz",
                audioCodec = "Silent Calibration",
                playbackSpeed = 1.0f,
                errorMessage = null,
            )
        } else {
            glRenderer.setCalibrationMode(active = false, sourceFps = item.nominalFps, playing = false)
            decoderSurface?.let { exoPlayer.setVideoSurface(it) }
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(item.url)))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            _playback.update {
                it.copy(
                    isPlaying = true,
                    isBuffering = true,
                    errorMessage = null,
                    videoCodec = "Media3 Hardware Decoder",
                )
            }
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
