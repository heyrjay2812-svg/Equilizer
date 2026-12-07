package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.DisplayRefreshReport
import com.example.model.MediaTrackOption
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
import com.example.model.VideoAspectMode
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemcSettingsDialog(
    config: MemcConfig,
    telemetry: MemcTelemetry,
    displayReport: DisplayRefreshReport,
    onSelectPreset: (MemcPreset) -> Unit,
    onSelectTargetFps: (MemcTargetFps) -> Unit,
    onUpdateConfig: ((MemcConfig) -> MemcConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 640.dp)
                .heightIn(max = 620.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DeepSurface)
                .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "MEMC MOTION SETTINGS",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Live: ${telemetry.sourceFps.roundToInt()} → ${telemetry.actualRenderFps.roundToInt()} FPS • GPU ${String.format("%.1f", telemetry.gpuPassTimeMs)} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvActionButton(
                        label = "Reset",
                        icon = Icons.Default.RestartAlt,
                        onClick = onResetDefaults,
                        tag = "memc_dialog_reset",
                    )
                    TvActionButton(
                        label = "Done",
                        icon = Icons.Default.Close,
                        active = true,
                        onClick = onDismiss,
                        tag = "memc_dialog_close",
                    )
                }
            }

            TvSwitchRow(
                title = "Real-Time MEMC Interpolation",
                subtitle = "GPU optical-flow frame synthesis up to 120 FPS",
                checked = config.enabled,
                onCheckedChange = { en ->
                    onUpdateConfig {
                        it.copy(
                            enabled = en,
                            preset = if (!en) MemcPreset.OFF else if (it.preset == MemcPreset.OFF) MemcPreset.CINEMA_24_TO_120 else it.preset,
                            targetFps = if (en && it.targetFps == MemcTargetFps.SOURCE) MemcTargetFps.FPS_120 else it.targetFps,
                        )
                    }
                },
                icon = Icons.Default.Speed,
                tag = "memc_dialog_switch",
            )

            Text(
                text = "TARGET FRAME RATE",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MemcTargetFps.entries.forEach { target ->
                    TvActionButton(
                        label = target.label,
                        active = config.targetFps == target && (config.enabled || target == MemcTargetFps.SOURCE),
                        onClick = { onSelectTargetFps(target) },
                        tag = "memc_dialog_fps_${target.name}",
                    )
                }
            }

            Text(
                text = "MOTION PROFILE",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    MemcPreset.OFF,
                    MemcPreset.SMOOTH_60,
                    MemcPreset.CINEMA_24_TO_120,
                    MemcPreset.SPORTS_120,
                ).forEach { preset ->
                    TvActionButton(
                        label = preset.label,
                        active = config.preset == preset,
                        onClick = { onSelectPreset(preset) },
                        tag = "memc_dialog_preset_${preset.name}",
                    )
                }
            }

            TvSlider(
                title = "Smoothness (De-Judder)",
                value = config.deJudder,
                minValue = 0f,
                maxValue = 10f,
                step = 0.5f,
                defaultValue = 8.5f,
                valueFormatter = { v -> String.format("%.1f / 10", v) },
                minLabel = "0.0",
                maxLabel = "10.0",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(enabled = true, preset = MemcPreset.CUSTOM, deJudder = v) }
                },
                tag = "memc_dialog_dejudder",
            )

            TvSlider(
                title = "Motion Clarity (De-Blur)",
                value = config.deBlur,
                minValue = 0f,
                maxValue = 10f,
                step = 0.5f,
                defaultValue = 7.0f,
                valueFormatter = { v -> String.format("%.1f / 10", v) },
                minLabel = "0.0",
                maxLabel = "10.0",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(enabled = true, preset = MemcPreset.CUSTOM, deBlur = v) }
                },
                tag = "memc_dialog_deblur",
            )

            TvSlider(
                title = "Motion Search Range",
                value = config.motionSearchRadius,
                minValue = 4f,
                maxValue = 24f,
                step = 2f,
                defaultValue = 14f,
                valueFormatter = { v -> "${v.roundToInt()} px" },
                minLabel = "4 px",
                maxLabel = "24 px",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(preset = MemcPreset.CUSTOM, motionSearchRadius = v) }
                },
                tag = "memc_dialog_search",
            )

            TvSwitchRow(
                title = "A/B Split-Screen Comparison",
                subtitle = "Left: raw source cadence • Right: real-time MEMC",
                checked = config.splitComparison,
                onCheckedChange = { v -> onUpdateConfig { it.copy(splitComparison = v) } },
                icon = Icons.Default.Compare,
                tag = "memc_dialog_split",
            )

            TvSwitchRow(
                title = "Auto-Switch 120 Hz Panel Mode",
                subtitle = "${displayReport.activeResolution} @ ${displayReport.currentRefreshHz.roundToInt()} Hz active (Max ${displayReport.maxSupportedHz.roundToInt()} Hz)",
                checked = config.autoSwitchRefreshRate,
                onCheckedChange = { v -> onUpdateConfig { it.copy(autoSwitchRefreshRate = v) } },
                icon = Icons.Default.DisplaySettings,
                tag = "memc_dialog_refresh",
            )

            Text(
                text = displayReport.statusNote,
                style = MaterialTheme.typography.labelSmall,
                color = if (displayReport.supports120Hz) ActiveGreen else WarningAmber,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TracksAndPlaybackDialog(
    playback: PlaybackSnapshot,
    onSelectAspectMode: (VideoAspectMode) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectPreferFfmpeg: (Boolean) -> Unit,
    onSelectAudioTrack: (MediaTrackOption) -> Unit,
    onSelectSubtitleTrack: (MediaTrackOption?) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 580.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DeepSurface)
                .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PLAYBACK, AUDIO & SUBTITLES",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                )
                TvActionButton(
                    label = "Done",
                    icon = Icons.Default.Close,
                    active = true,
                    onClick = onDismiss,
                    tag = "tracks_dialog_close",
                )
            }

            Text(
                text = "SCREEN ASPECT",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VideoAspectMode.entries.forEach { mode ->
                    TvActionButton(
                        label = mode.label,
                        active = playback.aspectMode == mode,
                        onClick = { onSelectAspectMode(mode) },
                        modifier = Modifier.weight(1f),
                        tag = "aspect_${mode.name}",
                    )
                }
            }

            Text(
                text = "PLAYBACK SPEED",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                    TvActionButton(
                        label = "${spd}×",
                        active = kotlin.math.abs(playback.playbackSpeed - spd) < 0.05f,
                        onClick = { onSelectSpeed(spd) },
                        tag = "speed_${spd}",
                    )
                }
            }

            Text(
                text = if (playback.ffmpegAvailable) {
                    "DECODER ENGINE (FFMPEG READY)"
                } else {
                    "DECODER ENGINE"
                },
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TvActionButton(
                    label = "Auto (HW + FFmpeg)",
                    active = !playback.preferFfmpegDecoder,
                    onClick = { onSelectPreferFfmpeg(false) },
                    modifier = Modifier.weight(1f),
                    tag = "decoder_auto",
                )
                TvActionButton(
                    label = "Prefer FFmpeg SW",
                    active = playback.preferFfmpegDecoder,
                    onClick = { onSelectPreferFfmpeg(true) },
                    modifier = Modifier.weight(1f),
                    tag = "decoder_ffmpeg",
                )
            }

            Text(
                text = "AUDIO TRACKS",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            if (playback.audioTracks.isEmpty()) {
                Text(
                    text = playback.audioCodec,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            } else {
                playback.audioTracks.forEach { track ->
                    TvActionButton(
                        label = track.label,
                        icon = Icons.Default.Audiotrack,
                        active = track.isSelected,
                        onClick = { onSelectAudioTrack(track) },
                        modifier = Modifier.fillMaxWidth(),
                        tag = "audio_track_${track.groupIndex}_${track.trackIndex}",
                    )
                }
            }

            Text(
                text = "SUBTITLES",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            val noneSelected = playback.subtitleTracks.none { it.isSelected }
            TvActionButton(
                label = "Subtitles Off",
                icon = Icons.Default.Subtitles,
                active = noneSelected,
                onClick = { onSelectSubtitleTrack(null) },
                modifier = Modifier.fillMaxWidth(),
                tag = "subtitle_off",
            )
            playback.subtitleTracks.forEach { sub ->
                TvActionButton(
                    label = sub.label,
                    icon = Icons.Default.Subtitles,
                    active = sub.isSelected,
                    onClick = { onSelectSubtitleTrack(sub) },
                    modifier = Modifier.fillMaxWidth(),
                    tag = "subtitle_${sub.groupIndex}_${sub.trackIndex}",
                )
            }
        }
    }
}

@Composable
fun AddStreamUrlDialog(
    urlInput: String,
    onUrlChange: (String) -> Unit,
    onPlayUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 540.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DeepSurface)
                .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "PLAY NETWORK STREAM",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )
            Text(
                text = "Paste any video or audio URL: MP4, MKV, AVI, TS, WebM, FLV, HLS (.m3u8), DASH (.mpd), SmoothStreaming (.ism), RTSP (rtsp://), FLAC, AC3, DTS, Opus, or MP3.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = onUrlChange,
                singleLine = true,
                placeholder = {
                    Text("https://example.com/movie.mp4", color = TextMuted)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = SubtleBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = ElectricBlue,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvActionButton(
                    label = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    tag = "stream_dialog_cancel",
                )
                TvActionButton(
                    label = "Play with MEMC",
                    icon = Icons.Default.Link,
                    active = true,
                    onClick = { onPlayUrl(urlInput) },
                    modifier = Modifier.weight(1f),
                    tag = "stream_dialog_play",
                )
            }
        }
    }
}
