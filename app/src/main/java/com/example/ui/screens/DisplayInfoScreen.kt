package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.ui.components.TvActionButton
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.MotionTvUiState
import kotlin.math.roundToInt

@Composable
fun DisplayInfoScreen(
    state: MotionTvUiState,
    onRefreshDisplayModes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val report = state.displayReport
    val tm = state.telemetry
    val pb = state.playback

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(
                        1.dp,
                        if (report.supports120Hz) ActiveGreen.copy(alpha = 0.6f) else ElectricBlue.copy(alpha = 0.5f),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "TV PANEL & REFRESH RATE CAPABILITIES",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue,
                    )
                    TvActionButton(
                        label = "Refresh",
                        icon = Icons.Default.Refresh,
                        onClick = onRefreshDisplayModes,
                        tag = "refresh_display_modes",
                    )
                }

                Text(
                    text = "${report.displayName} • Active: ${report.activeResolution} @ ${report.currentRefreshHz.roundToInt()} Hz (Max ${report.maxSupportedHz.roundToInt()} Hz)",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = report.statusNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (report.supports120Hz) ActiveGreen else WarningAmber,
                )
            }
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "REAL-TIME GPU MEMC TELEMETRY",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue,
                )
                InfoRow("Active Media", state.activeVideo.title)
                InfoRow("Video Stream", pb.videoCodec)
                InfoRow("Audio Track", pb.audioCodec)
                InfoRow("Measured Source Rate", "${String.format("%.2f", tm.sourceFps)} FPS")
                InfoRow("Target MEMC Output", "${tm.targetOutputFps.roundToInt()} FPS (${tm.interpolationRatio})")
                InfoRow("Actual Render VSync Rate", "${String.format("%.1f", tm.actualRenderFps)} FPS")
                InfoRow("Synthesized Frames", "+${String.format("%.1f", tm.synthesizedFramesPerSec)} FPS")
                InfoRow("GPU ME+MC Pass Time", "${String.format("%.2f", tm.gpuPassTimeMs)} ms / frame")
                InfoRow("Resolution", "${tm.videoWidth} × ${tm.videoHeight}")
            }
        }

        item {
            Text(
                text = "HARDWARE DISPLAY MODES (${report.supportedModes.size})",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
        }

        items(report.supportedModes) { mode ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (mode.isActive) ElevatedCard else DeepSurface)
                    .border(
                        1.dp,
                        if (mode.isActive) ElectricBlue else SubtleBorder,
                        RoundedCornerShape(12.dp),
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mode #${mode.modeId}  •  ${mode.width} × ${mode.height}",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (mode.refreshRateHz >= 118f) ActiveGreen.copy(alpha = 0.2f)
                            else ElectricBlue.copy(alpha = 0.14f),
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${String.format("%.2f", mode.refreshRateHz)} Hz" + if (mode.isActive) " (ACTIVE)" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (mode.refreshRateHz >= 118f) ActiveGreen else ElectricBlue,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
        )
    }
}
