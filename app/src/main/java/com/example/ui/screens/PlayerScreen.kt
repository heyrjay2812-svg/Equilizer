package com.example.ui.screens

import android.app.Activity
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.memc.DisplayRefreshRateHelper
import com.example.memc.MemcMath
import com.example.model.MediaTrackOption
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.VideoAspectMode
import com.example.player.MotionVideoPlayer
import com.example.ui.components.MemcSettingsDialog
import com.example.ui.components.TracksAndPlaybackDialog
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PeakRed
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.MotionTvUiState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    state: MotionTvUiState,
    player: MotionVideoPlayer,
    onBackToBrowser: () -> Unit,
    onSelectTargetFps: (MemcTargetFps) -> Unit,
    onSelectPreset: (MemcPreset) -> Unit,
    onUpdateMemcConfig: ((MemcConfig) -> MemcConfig) -> Unit,
    onResetMemcDefaults: () -> Unit,
    onToggleSplitCompare: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onSetAspectMode: (VideoAspectMode) -> Unit,
    onSetPlaybackSpeed: (Float) -> Unit,
    onSelectPreferFfmpeg: (Boolean) -> Unit,
    onSelectAudioTrack: (MediaTrackOption) -> Unit,
    onSelectSubtitleTrack: (MediaTrackOption?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val cfg = state.memcConfig
    val tm = state.telemetry
    val pb = state.playback

    var showOsd by remember { mutableStateOf(true) }
    var osdInteractionTick by remember { mutableIntStateOf(0) }
    var showMemcDialog by remember { mutableStateOf(false) }
    var showTracksDialog by remember { mutableStateOf(false) }
    var outputSurfaceRef by remember { mutableStateOf<Surface?>(null) }
    val playPauseFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { playPauseFocus.requestFocus() }
    }

    // Nova-style auto-hiding OSD after 4 seconds of inactivity while playing
    LaunchedEffect(showOsd, osdInteractionTick, pb.isPlaying, showMemcDialog, showTracksDialog) {
        if (showOsd && pb.isPlaying && !showMemcDialog && !showTracksDialog) {
            delay(4_000L)
            showOsd = false
        }
    }

    LaunchedEffect(cfg.targetFps, cfg.autoSwitchRefreshRate, cfg.enabled, outputSurfaceRef) {
        val surf = outputSurfaceRef ?: return@LaunchedEffect
        val targetHz = if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) {
            cfg.targetFps.fps
        } else {
            tm.sourceFps.coerceIn(24f, 60f)
        }
        DisplayRefreshRateHelper.applyRefreshRatePreference(
            activity = activity,
            outputSurface = surf,
            targetFps = targetHz,
            autoSwitch = cfg.autoSwitchRefreshRate,
        )
    }

    DisposableEffect(player) {
        onDispose {
            player.glRenderer.detachOutputSurface()
            outputSurfaceRef?.release()
            outputSurfaceRef = null
        }
    }

    BackHandler(enabled = showOsd && pb.isPlaying && !showMemcDialog && !showTracksDialog) {
        showOsd = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                showOsd = !showOsd
                osdInteractionTick++
            }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                osdInteractionTick++
                when (ev.key) {
                    Key.MediaPlayPause -> {
                        onTogglePlayPause()
                        showOsd = true
                        true
                    }
                    Key.MediaFastForward -> {
                        onSeekBy(10_000L)
                        showOsd = true
                        true
                    }
                    Key.MediaRewind -> {
                        onSeekBy(-10_000L)
                        showOsd = true
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!showOsd) {
                            showOsd = true
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                        if (!showOsd) {
                            showOsd = true
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
    ) {
        // Real-time OpenGL ES 3.0 MEMC Viewport
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    keepScreenOn = true
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            val surf = Surface(surfaceTexture)
                            outputSurfaceRef?.release()
                            outputSurfaceRef = surf
                            player.glRenderer.attachOutputSurface(
                                surface = surf,
                                width = width.coerceAtLeast(1280),
                                height = height.coerceAtLeast(720),
                            )
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surfaceTexture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            player.glRenderer.updateOutputSize(width, height)
                        }

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            player.glRenderer.detachOutputSurface()
                            outputSurfaceRef?.release()
                            outputSurfaceRef = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("memc_video_surface"),
        )

        // Nova Audio-Only Now Playing Stage (for FLAC, MP3, AC3, DTS, Opus, OGG, WAV, M4A)
        if (pb.isAudioOnly) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(ObsidianBlack.copy(alpha = 0.88f))
                    .border(1.5.dp, ElectricBlue.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(ElectricBlue.copy(alpha = 0.16f))
                        .border(1.5.dp, ElectricBlue, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Default.Audiotrack,
                        contentDescription = "Audio Playback",
                        tint = ElectricBlue,
                        modifier = Modifier.size(38.dp),
                    )
                }
                Text(
                    text = state.activeVideo.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pb.audioCodec,
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlue,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (pb.ffmpegAvailable) "Media3 + FFmpeg Audio Pipeline" else "Media3 Audio Pipeline",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
        }

        // Live Subtitles Overlay (positioned cleanly above bottom OSD)
        if (pb.activeCues.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 24.dp,
                        end = 24.dp,
                        bottom = if (showOsd) 172.dp else 40.dp,
                    )
                    .widthIn(max = 820.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBlack.copy(alpha = 0.78f))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = pb.activeCues.joinToString("\n"),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("player_subtitle_overlay"),
                )
            }
        }

        // Unobtrusive Corner Telemetry Pill when OSD is hidden
        if (!showOsd && cfg.showTelemetryHud) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBlack.copy(alpha = 0.72f))
                    .border(1.dp, ElectricBlue.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (cfg.enabled) {
                        "${tm.sourceFps.roundToInt()} → ${tm.actualRenderFps.roundToInt()} FPS"
                    } else {
                        "MEMC OFF • ${tm.sourceFps.roundToInt()} FPS"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (cfg.enabled) ElectricBlue else TextSecondary,
                )
            }
        }

        // Split A/B Mode Indicator (visible even when OSD fades)
        if (cfg.splitComparison) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = if (showOsd) 76.dp else 16.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianBlack.copy(alpha = 0.8f))
                    .border(1.dp, NeonViolet, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "LEFT: RAW ${tm.sourceFps.roundToInt()} FPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = WarningAmber,
                )
                Text(
                    text = "|",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
                )
                Text(
                    text = "RIGHT: MEMC ${tm.targetOutputFps.roundToInt()} FPS",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlue,
                )
            }
        }

        // Buffering or Error States
        if (pb.isBuffering) {
            CircularProgressIndicator(
                color = ElectricBlue,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (pb.errorMessage != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianBlack.copy(alpha = 0.92f))
                    .border(1.5.dp, PeakRed, RoundedCornerShape(14.dp))
                    .padding(18.dp),
            ) {
                Text(
                    text = "Playback Error: ${pb.errorMessage}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PeakRed,
                )
            }
        }

        // Top Nova OSD Header (Back + Title + Clickable MEMC Pill)
        AnimatedVisibility(
            visible = showOsd,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianBlack.copy(alpha = 0.92f),
                                ObsidianBlack.copy(alpha = 0.65f),
                                Color.Transparent,
                            ),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvActionButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBackToBrowser,
                    tag = "player_back_button",
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.activeVideo.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pb.videoCodec} • ${tm.videoWidth}×${tm.videoHeight} • ${pb.audioCodec} • ${state.displayReport.currentRefreshHz.roundToInt()}Hz",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Clickable MEMC Status Pill -> opens MemcSettingsDialog
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBlack.copy(alpha = 0.8f))
                        .border(
                            1.5.dp,
                            if (cfg.enabled) ElectricBlue else SubtleBorder,
                            RoundedCornerShape(12.dp),
                        )
                        .focusable()
                        .clickable {
                            osdInteractionTick++
                            showMemcDialog = true
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("player_memc_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (cfg.enabled) {
                            "${tm.sourceFps.roundToInt()}→${tm.actualRenderFps.roundToInt()} FPS"
                        } else {
                            "MEMC OFF"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (cfg.enabled) ElectricBlue else TextSecondary,
                    )
                    Text(
                        text = "• ${String.format("%.1f", tm.gpuPassTimeMs)}ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (cfg.enabled) ActiveGreen else TextMuted,
                    )
                }
            }
        }

        // Bottom Nova OSD Transport & Controls Deck
        AnimatedVisibility(
            visible = showOsd,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                ObsidianBlack.copy(alpha = 0.86f),
                                ObsidianBlack.copy(alpha = 0.96f),
                            ),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (pb.durationMs > 0L) {
                    val secPos = (pb.positionMs / 1000f)
                    val secDur = (pb.durationMs / 1000f).coerceAtLeast(1f)
                    TvSlider(
                        title = "${MemcMath.formatDurationMs(pb.positionMs)} / ${MemcMath.formatDurationMs(pb.durationMs)}",
                        value = secPos.coerceIn(0f, secDur),
                        minValue = 0f,
                        maxValue = secDur,
                        step = 5f,
                        defaultValue = 0f,
                        valueFormatter = { s -> MemcMath.formatDurationMs((s * 1000L).toLong()) },
                        minLabel = "00:00",
                        maxLabel = MemcMath.formatDurationMs(pb.durationMs),
                        onValueChange = { s ->
                            osdInteractionTick++
                            onSeekTo((s * 1000L).toLong())
                        },
                        tag = "player_seek_slider",
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(CardHighlight.copy(alpha = 0.7f))
                            .border(1.dp, SubtleBorder, RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "LIVE MOTION SOURCE • ${pb.videoCodec}",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricBlue,
                        )
                        Text(
                            text = tm.activePipelineLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TvActionButton(
                        label = "-10s",
                        icon = Icons.Default.FastRewind,
                        onClick = {
                            osdInteractionTick++
                            onSeekBy(-10_000L)
                        },
                        tag = "osd_rewind",
                    )
                    TvActionButton(
                        label = if (pb.isPlaying) "Pause" else "Play",
                        icon = if (pb.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        active = pb.isPlaying,
                        onClick = {
                            osdInteractionTick++
                            onTogglePlayPause()
                        },
                        modifier = Modifier.focusRequester(playPauseFocus),
                        tag = "osd_play_pause",
                    )
                    TvActionButton(
                        label = "+10s",
                        icon = Icons.Default.FastForward,
                        onClick = {
                            osdInteractionTick++
                            onSeekBy(10_000L)
                        },
                        tag = "osd_forward",
                    )
                    TvActionButton(
                        label = if (cfg.enabled) "MEMC ${cfg.targetFps.label}" else "MEMC Off",
                        icon = Icons.Default.Tune,
                        active = cfg.enabled,
                        onClick = {
                            osdInteractionTick++
                            showMemcDialog = true
                        },
                        tag = "osd_memc_settings",
                    )
                    TvActionButton(
                        label = "Tracks",
                        icon = Icons.Default.Subtitles,
                        active = showTracksDialog,
                        onClick = {
                            osdInteractionTick++
                            showTracksDialog = true
                        },
                        tag = "osd_tracks_settings",
                    )
                    TvActionButton(
                        label = pb.aspectMode.label,
                        icon = Icons.Default.AspectRatio,
                        active = pb.aspectMode == VideoAspectMode.FILL,
                        onClick = {
                            osdInteractionTick++
                            val next = if (pb.aspectMode == VideoAspectMode.FIT) {
                                VideoAspectMode.FILL
                            } else {
                                VideoAspectMode.FIT
                            }
                            onSetAspectMode(next)
                        },
                        tag = "osd_aspect_toggle",
                    )
                    TvActionButton(
                        label = "Split A/B",
                        icon = Icons.Default.Compare,
                        active = cfg.splitComparison,
                        onClick = {
                            osdInteractionTick++
                            onToggleSplitCompare()
                        },
                        tag = "osd_split_compare",
                    )
                }
            }
        }

        if (showMemcDialog) {
            MemcSettingsDialog(
                config = cfg,
                telemetry = tm,
                displayReport = state.displayReport,
                onSelectPreset = onSelectPreset,
                onSelectTargetFps = onSelectTargetFps,
                onUpdateConfig = onUpdateMemcConfig,
                onResetDefaults = onResetMemcDefaults,
                onDismiss = {
                    showMemcDialog = false
                    osdInteractionTick++
                },
            )
        }

        if (showTracksDialog) {
            TracksAndPlaybackDialog(
                playback = pb,
                onSelectAspectMode = onSetAspectMode,
                onSelectSpeed = onSetPlaybackSpeed,
                onSelectPreferFfmpeg = onSelectPreferFfmpeg,
                onSelectAudioTrack = onSelectAudioTrack,
                onSelectSubtitleTrack = onSelectSubtitleTrack,
                onDismiss = {
                    showTracksDialog = false
                    osdInteractionTick++
                },
            )
        }
    }
}
