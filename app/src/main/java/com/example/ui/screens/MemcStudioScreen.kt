package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvFocusCard
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.MotionTvUiState
import kotlin.math.roundToInt

@Composable
fun MemcStudioScreen(
    state: MotionTvUiState,
    onSelectPreset: (MemcPreset) -> Unit,
    onSelectTargetFps: (MemcTargetFps) -> Unit,
    onUpdateConfig: ((MemcConfig) -> MemcConfig) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = state.memcConfig
    val tm = state.telemetry

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TvSwitchRow(
                title = "Real-Time GPU MEMC Engine",
                subtitle = "Optical-flow Motion Estimation + Bidirectional Frame Synthesis up to 120 FPS",
                checked = cfg.enabled,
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
                tag = "memc_master_switch",
            )
        }

        // Visual Cadence Cadence Timeline Card (e.g. 24fps -> 120fps)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "FRAME SYNTHESIS CADENCE (${tm.sourceFps.roundToInt()} FPS → ${tm.targetOutputFps.roundToInt()} FPS)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue,
                    )
                    Text(
                        text = "Live Render: ${tm.actualRenderFps.roundToInt()} FPS • GPU ${String.format("%.1f", tm.gpuPassTimeMs)} ms",
                        style = MaterialTheme.typography.labelMedium,
                        color = ActiveGreen,
                    )
                }

                val ratio = (tm.targetOutputFps / tm.sourceFps.coerceAtLeast(12f)).roundToInt().coerceIn(1, 5)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                ) {
                    val totalBars = (ratio * 3).coerceAtLeast(3)
                    val gap = 8.dp.toPx()
                    val barW = ((size.width - gap * (totalBars - 1)) / totalBars).coerceAtLeast(8f)
                    for (i in 0 until totalBars) {
                        val isOriginal = (i % ratio) == 0
                        val x = i * (barW + gap)
                        val barH = if (isOriginal) size.height * 0.92f else size.height * 0.62f * ((cfg.deJudder / 10f).coerceIn(0.25f, 1f))
                        val color = when {
                            !cfg.enabled && !isOriginal -> SubtleBorder.copy(alpha = 0.25f)
                            isOriginal -> ElectricBlue
                            else -> NeonViolet
                        }
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(x, size.height - barH),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                        )
                    }
                }

                Text(
                    text = "Cyan = Decoded Original Keyframes • Violet = Real-Time GPU Synthesized Motion Frames",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                )
            }
        }

        // Target Output FPS Selector
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "TARGET OUTPUT FRAME RATE",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MemcTargetFps.entries.forEach { target ->
                        TvActionButton(
                            label = target.label,
                            active = cfg.targetFps == target && (cfg.enabled || target == MemcTargetFps.SOURCE),
                            onClick = { onSelectTargetFps(target) },
                            modifier = Modifier.weight(1f),
                            tag = "studio_fps_${target.name}",
                        )
                    }
                }
            }
        }

        // MEMC Presets
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "MEMC MOTION PROFILES",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary,
                    )
                    TvActionButton(
                        label = "Reset Defaults",
                        icon = Icons.Default.RestartAlt,
                        onClick = onResetDefaults,
                        tag = "studio_reset_defaults",
                    )
                }

                val presets = listOf(
                    MemcPreset.OFF,
                    MemcPreset.CINEMA_24_TO_120,
                    MemcPreset.SMOOTH_60,
                    MemcPreset.SPORTS_120,
                )
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 680.dp) 4 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        presets.chunked(cols).forEach { rowPresets ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                rowPresets.forEach { preset ->
                                    val selected = cfg.preset == preset
                                    TvFocusCard(
                                        onClick = { onSelectPreset(preset) },
                                        selected = selected,
                                        modifier = Modifier.weight(1f),
                                        tag = "studio_preset_${preset.name}",
                                    ) { isFocused ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = preset.label,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (selected || isFocused) ElectricBlue else TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = preset.tagline,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                            )
                                        }
                                    }
                                }
                                if (rowPresets.size < cols) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Sliders ONLY for every adjustable MEMC parameter
        item {
            TvSlider(
                title = "De-Judder Authority (Film Pan Smoothing)",
                value = cfg.deJudder,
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
                tag = "studio_slider_dejudder",
            )
        }

        item {
            TvSlider(
                title = "De-Blur Crispness (Directional Edge Sharpening)",
                value = cfg.deBlur,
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
                tag = "studio_slider_deblur",
            )
        }

        item {
            TvSlider(
                title = "Optical Flow Search Radius",
                value = cfg.motionSearchRadius,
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
                tag = "studio_slider_search_radius",
            )
        }

        item {
            TvSlider(
                title = "Scene-Cut & Halo Guard Threshold",
                value = cfg.sceneCutThreshold,
                minValue = 0.05f,
                maxValue = 0.80f,
                step = 0.05f,
                defaultValue = 0.26f,
                valueFormatter = { v -> String.format("%.2f SAD", v) },
                minLabel = "0.05",
                maxLabel = "0.80",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(preset = MemcPreset.CUSTOM, sceneCutThreshold = v) }
                },
                tag = "studio_slider_scenecut",
            )
        }

        item {
            TvSlider(
                title = "Clear-Motion BFI Persistence Control",
                value = cfg.clearMotionBfi,
                minValue = 0f,
                maxValue = 35f,
                step = 5f,
                defaultValue = 0f,
                valueFormatter = { v -> "${v.roundToInt()}%" },
                minLabel = "0%",
                maxLabel = "35%",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(preset = MemcPreset.CUSTOM, clearMotionBfi = v) }
                },
                tag = "studio_slider_bfi",
            )
        }

        item {
            TvSwitchRow(
                title = "A/B Split-Screen Comparison",
                subtitle = "Left half displays raw un-interpolated source frames; right half displays live MEMC output",
                checked = cfg.splitComparison,
                onCheckedChange = { v -> onUpdateConfig { it.copy(splitComparison = v) } },
                icon = Icons.Default.Compare,
                tag = "studio_switch_split",
            )
        }

        item {
            TvSwitchRow(
                title = "Auto-Switch Display Refresh Rate (Up to 120 Hz)",
                subtitle = "Requests matching high-refresh Display.Mode via Surface.setFrameRate when panel supports 90/120 Hz",
                checked = cfg.autoSwitchRefreshRate,
                onCheckedChange = { v -> onUpdateConfig { it.copy(autoSwitchRefreshRate = v) } },
                icon = Icons.Default.DisplaySettings,
                tag = "studio_switch_refresh",
            )
        }

        item {
            TvSwitchRow(
                title = "Show Live FPS & GPU Telemetry HUD",
                subtitle = "Overlay source FPS, interpolated render FPS, and shader frame time inside the video player",
                checked = cfg.showTelemetryHud,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showTelemetryHud = v) } },
                icon = Icons.Default.Tune,
                tag = "studio_switch_hud",
            )
        }
    }
}
