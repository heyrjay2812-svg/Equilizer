package com.example.ui.screens

import android.app.Activity
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.memc.DisplayRefreshRateHelper
import com.example.memc.MemcMath
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.player.MotionVideoPlayer
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.DeepSurface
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
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(
    state: MotionTvUiState,
    player: MotionVideoPlayer,
    immersiveMode: Boolean,
    onToggleImmersive: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenMemcStudio: () -> Unit,
    onSelectTargetFps: (MemcTargetFps) -> Unit,
    onSelectPreset: (MemcPreset) -> Unit,
    onUpdateMemcConfig: ((MemcConfig) -> MemcConfig) -> Unit,
    onToggleSplitCompare: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val cfg = state.memcConfig
    val tm = state.telemetry
    val pb = state.playback

    var showOsd by remember { mutableStateOf(true) }
    var showQuickMemcDrawer by remember { mutableStateOf(false) }
    var outputSurfaceRef by remember { mutableStateOf<Surface?>(null) }
    val playPauseFocus = remember { FocusRequester() }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                showOsd = !showOsd
            }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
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
                    Key.Back -> {
                        when {
                            showQuickMemcDrawer -> {
                                showQuickMemcDrawer = false
                                true
                            }
                            immersiveMode -> {
                                onToggleImmersive()
                                true
                            }
                            else -> false
                        }
                    }
                    else -> false
                }
            },
    ) {
        // Real-time OpenGL ES 3.0 MEMC Viewport (TextureView prevents SurfaceSyncGroup stalls in Compose)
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

        // Top Live Telemetry HUD (Src FPS -> MEMC Output FPS & GPU Timing)
        if (cfg.showTelemetryHud) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianBlack.copy(alpha = 0.78f))
                        .border(1.dp, ElectricBlue.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "${tm.sourceFps.roundToInt()} FPS → ${tm.actualRenderFps.roundToInt()} FPS",
                            style = MaterialTheme.typography.titleMedium,
                            color = ElectricBlue,
                        )
                        Text(
                            text = "(Target ${tm.targetOutputFps.roundToInt()} • ${tm.interpolationRatio})",
                            style = MaterialTheme.typography.labelMedium,
                            color = ActiveGreen,
                        )
                    }
                    Text(
                        text = "${state.activeVideo.title}  •  GPU ${String.format("%.1f", tm.gpuPassTimeMs)}ms  •  Panel ${state.displayReport.currentRefreshHz.roundToInt()}Hz",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                    )
                }

                if (cfg.splitComparison) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(ObsidianBlack.copy(alpha = 0.82f))
                            .border(1.dp, NeonViolet, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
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
            }
        }

        // Buffering or Playback Error Indicator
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
                    .clip(RoundedCornerShape(14.dp))
                    .background(ObsidianBlack.copy(alpha = 0.9f))
                    .border(1.5.dp, PeakRed, RoundedCornerShape(14.dp))
                    .padding(18.dp),
            ) {
                Text(
                    text = "Stream Error: ${pb.errorMessage}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = PeakRed,
                )
            }
        }

        // Quick MEMC Sliders Drawer Overlay (Tune up to 120 FPS live over video!)
        AnimatedVisibility(
            visible = showQuickMemcDrawer,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(16.dp),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(DeepSurface.copy(alpha = 0.94f))
                    .border(1.5.dp, ElectricBlue.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "LIVE MEMC 120 TUNING",
                        style = MaterialTheme.typography.titleMedium,
                        color = ElectricBlue,
                    )
                    TvActionButton(
                        label = "Close",
                        onClick = { showQuickMemcDrawer = false },
                        tag = "close_quick_memc",
                    )
                }

                // Target Output FPS quick chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        MemcTargetFps.SOURCE,
                        MemcTargetFps.FPS_60,
                        MemcTargetFps.FPS_90,
                        MemcTargetFps.FPS_120,
                    ).forEach { fpsOpt ->
                        TvActionButton(
                            label = fpsOpt.label.replace(" FPS", ""),
                            active = cfg.targetFps == fpsOpt,
                            onClick = { onSelectTargetFps(fpsOpt) },
                            modifier = Modifier.weight(1f),
                            tag = "quick_fps_${fpsOpt.name}",
                        )
                    }
                }

                TvSlider(
                    title = "De-Judder (Smoothness)",
                    value = cfg.deJudder,
                    minValue = 0f,
                    maxValue = 10f,
                    step = 0.5f,
                    defaultValue = 8.5f,
                    valueFormatter = { v -> String.format("%.1f / 10", v) },
                    minLabel = "0.0",
                    maxLabel = "10.0",
                    onValueChange = { v ->
                        onUpdateMemcConfig { it.copy(enabled = true, preset = MemcPreset.CUSTOM, deJudder = v) }
                    },
                    tag = "quick_dejudder_slider",
                )

                TvSlider(
                    title = "De-Blur (Motion Clarity)",
                    value = cfg.deBlur,
                    minValue = 0f,
                    maxValue = 10f,
                    step = 0.5f,
                    defaultValue = 7.0f,
                    valueFormatter = { v -> String.format("%.1f / 10", v) },
                    minLabel = "0.0",
                    maxLabel = "10.0",
                    onValueChange = { v ->
                        onUpdateMemcConfig { it.copy(enabled = true, preset = MemcPreset.CUSTOM, deBlur = v) }
                    },
                    tag = "quick_deblur_slider",
                )

                TvSlider(
                    title = "Optical Flow Search Range",
                    value = cfg.motionSearchRadius,
                    minValue = 4f,
                    maxValue = 24f,
                    step = 2f,
                    defaultValue = 14f,
                    valueFormatter = { v -> "${v.roundToInt()} px" },
                    minLabel = "4 px",
                    maxLabel = "24 px",
                    onValueChange = { v ->
                        onUpdateMemcConfig { it.copy(preset = MemcPreset.CUSTOM, motionSearchRadius = v) }
                    },
                    tag = "quick_search_slider",
                )

                TvActionButton(
                    label = "Full MEMC Studio",
                    icon = Icons.Default.Tune,
                    onClick = onOpenMemcStudio,
                    modifier = Modifier.fillMaxWidth(),
                    tag = "open_full_memc_studio",
                )
            }
        }

        // Bottom TV Remote OSD Control Deck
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
                                ObsidianBlack.copy(alpha = 0.88f),
                                ObsidianBlack.copy(alpha = 0.96f),
                            ),
                        ),
                    )
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (pb.durationMs > 0L) {
                    val secPos = (pb.positionMs / 1000f)
                    val secDur = (pb.durationMs / 1000f).coerceAtLeast(1f)
                    TvSlider(
                        title = "Timeline • ${pb.videoCodec}",
                        value = secPos.coerceIn(0f, secDur),
                        minValue = 0f,
                        maxValue = secDur,
                        step = 5f,
                        defaultValue = 0f,
                        valueFormatter = { s -> "${MemcMath.formatDurationMs((s * 1000L).toLong())} / ${MemcMath.formatDurationMs(pb.durationMs)}" },
                        minLabel = "00:00",
                        maxLabel = MemcMath.formatDurationMs(pb.durationMs),
                        onValueChange = { s -> onSeekTo((s * 1000L).toLong()) },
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

                // Transport + MEMC Quick Controls (wraps gracefully on narrow screens, single row on Android TV)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TvActionButton(
                        label = "-10s",
                        icon = Icons.Default.FastRewind,
                        onClick = { onSeekBy(-10_000L) },
                        tag = "osd_rewind",
                    )
                    TvActionButton(
                        label = if (pb.isPlaying) "Pause" else "Play",
                        icon = if (pb.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        active = pb.isPlaying,
                        onClick = onTogglePlayPause,
                        modifier = Modifier.focusRequester(playPauseFocus),
                        tag = "osd_play_pause",
                    )
                    TvActionButton(
                        label = "+10s",
                        icon = Icons.Default.FastForward,
                        onClick = { onSeekBy(10_000L) },
                        tag = "osd_forward",
                    )
                    TvActionButton(
                        label = if (cfg.targetFps == MemcTargetFps.FPS_120 && cfg.enabled) "120 FPS" else cfg.targetFps.label,
                        active = cfg.enabled && cfg.targetFps == MemcTargetFps.FPS_120,
                        onClick = {
                            val next = when (cfg.targetFps) {
                                MemcTargetFps.SOURCE -> MemcTargetFps.FPS_60
                                MemcTargetFps.FPS_48 -> MemcTargetFps.FPS_60
                                MemcTargetFps.FPS_60 -> MemcTargetFps.FPS_90
                                MemcTargetFps.FPS_90 -> MemcTargetFps.FPS_120
                                MemcTargetFps.FPS_120 -> MemcTargetFps.SOURCE
                            }
                            onSelectTargetFps(next)
                        },
                        tag = "osd_cycle_fps",
                    )
                    TvActionButton(
                        label = "Split A/B",
                        icon = Icons.Default.Compare,
                        active = cfg.splitComparison,
                        onClick = onToggleSplitCompare,
                        tag = "osd_split_compare",
                    )
                    TvActionButton(
                        label = "MEMC",
                        icon = Icons.Default.Tune,
                        active = showQuickMemcDrawer,
                        onClick = { showQuickMemcDrawer = !showQuickMemcDrawer },
                        tag = "osd_memc_drawer",
                    )
                    TvActionButton(
                        label = "Videos",
                        icon = Icons.Default.Movie,
                        onClick = onOpenLibrary,
                        tag = "osd_open_library",
                    )
                    TvActionButton(
                        label = if (immersiveMode) "Exit Full" else "Full TV",
                        icon = if (immersiveMode) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        active = immersiveMode,
                        onClick = onToggleImmersive,
                        tag = "osd_immersive",
                    )
                }
            }
        }
    }
}
