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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AudioHardwareReport
import com.example.model.ChannelConfigSettings
import com.example.model.VirtualChannelMode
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
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ChannelModesScreen(
    config: ChannelConfigSettings,
    hardwareReport: AudioHardwareReport,
    onSelectMode: (VirtualChannelMode) -> Unit,
    onUpdate: ((ChannelConfigSettings) -> ChannelConfigSettings) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Honest Hardware vs Virtual Upmix Transparency Banner
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(
                        1.dp,
                        if (hardwareReport.supportsPhysicalMultichannel) ActiveGreen.copy(alpha = 0.6f)
                        else WarningAmber.copy(alpha = 0.5f),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (hardwareReport.supportsPhysicalMultichannel) {
                            "HARDWARE MULTICHANNEL ROUTE DETECTED (${hardwareReport.hardwareMaxChannels} CH)"
                        } else {
                            "VIRTUAL UPMIX SIMULATION (HARDWARE OUTPUT: ${hardwareReport.hardwareMaxChannels} CH)"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (hardwareReport.supportsPhysicalMultichannel) ActiveGreen else WarningAmber,
                    )
                    TvActionButton(
                        label = "Reset",
                        icon = Icons.Default.RestartAlt,
                        onClick = onReset,
                        tag = "channel_reset",
                    )
                }
                Text(
                    text = if (hardwareReport.supportsPhysicalMultichannel) {
                        "Active route '${hardwareReport.activeOutputName}' reports discrete multichannel capability. Raissa Equalizer applies virtual spatial expansion over PCM channels."
                    } else {
                        "Current audio route '${hardwareReport.activeOutputName}' supports ${hardwareReport.hardwareMaxChannels}-channel physical output. Channel Modes (2.1–12.1) synthesize psychoacoustic virtual speaker angles and distance cues—not discrete physical speaker outputs."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        // Virtual Speaker Soundstage Diagram
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(18.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .height(150.dp)
                        .weight(1f),
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) * 0.4f

                    drawCircle(
                        color = SubtleBorder,
                        radius = radius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(
                        color = SubtleBorder.copy(alpha = 0.5f),
                        radius = radius * 0.62f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    // Listener point
                    drawCircle(color = ElectricBlue, radius = 6.dp.toPx(), center = center)

                    val anglesDeg = speakerAnglesFor(config.selectedMode)
                    anglesDeg.forEachIndexed { idx, deg ->
                        val rad = Math.toRadians(deg.toDouble() - 90.0)
                        val rScale = if (idx == anglesDeg.lastIndex) 0.78f else 1.0f
                        val x = center.x + (radius * rScale * cos(rad)).toFloat()
                        val y = center.y + (radius * rScale * sin(rad)).toFloat()
                        drawLine(
                            color = NeonViolet.copy(alpha = 0.35f),
                            start = center,
                            end = Offset(x, y),
                            strokeWidth = 1.5.dp.toPx(),
                        )
                        val nodeColor = if (idx == anglesDeg.lastIndex) DeepPurple else ElectricBlue
                        drawCircle(color = nodeColor, radius = 6.dp.toPx(), center = Offset(x, y))
                    }
                }
                Column(modifier = Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = config.selectedMode.label.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = ElectricBlue,
                    )
                    Text(
                        text = config.selectedMode.description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Virtual Nodes: ${config.selectedMode.virtualChannelCount} • Distance: ${"%.1f".format(config.speakerDistanceMeters)} m",
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonViolet,
                    )
                }
            }
        }

        // Virtual Speaker Simulation Switch
        item {
            TvSwitchRow(
                title = "Virtual Speaker Simulation",
                subtitle = "Enable directional azimuth, LFE focus & distance simulation",
                checked = config.virtualSpeakerSimulation,
                onCheckedChange = { sim -> onUpdate { it.copy(virtualSpeakerSimulation = sim) } },
                icon = Icons.Default.SpeakerGroup,
                tag = "channel_sim_switch",
            )
        }

        // Selectable Channel Mode Cards (2.1 through 12.1)
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = when {
                    maxWidth >= 850.dp -> 5
                    maxWidth >= 520.dp -> 2
                    else -> 2
                }
                val rows = VirtualChannelMode.entries.chunked(cols)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { mode ->
                                val selected = config.selectedMode == mode
                                TvFocusCard(
                                    onClick = { onSelectMode(mode) },
                                    selected = selected,
                                    modifier = Modifier.weight(1f),
                                    tag = "channel_mode_${mode.name}",
                                ) { isFocused ->
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected || isFocused) ElectricBlue else TextPrimary,
                                        )
                                        Text(
                                            text = "${mode.virtualChannelCount} Virtual Ch",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) NeonViolet else TextMuted,
                                        )
                                    }
                                }
                            }
                            repeat(cols - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Channel Sliders
        item {
            TvSlider(
                title = "Surround Intensity",
                value = config.surroundIntensity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 55f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(surroundIntensity = v) } },
                tag = "slider_ch_intensity",
            )
        }
        item {
            TvSlider(
                title = "Speaker Distance Simulation",
                value = config.speakerDistanceMeters,
                minValue = 0.5f, maxValue = 6.0f, step = 0.2f, defaultValue = 2.4f,
                valueFormatter = { "${"%.1f".format(it)} m" },
                minLabel = "0.5 m", maxLabel = "6.0 m",
                onValueChange = { v -> onUpdate { it.copy(speakerDistanceMeters = v) } },
                tag = "slider_ch_distance",
            )
        }
        item {
            TvSlider(
                title = "Front / Rear Balance",
                value = config.frontRearBalance,
                minValue = -100f, maxValue = 100f, step = 5f, defaultValue = 0f,
                valueFormatter = { "${if (it > 0) "+" else ""}${it.toInt()}%" },
                minLabel = "Rear (-100%)", maxLabel = "Front (+100%)",
                onValueChange = { v -> onUpdate { it.copy(frontRearBalance = v) } },
                tag = "slider_ch_balance",
            )
        }
        item {
            TvSlider(
                title = "Channel Upmixing",
                value = config.channelUpmixing,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 60f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(channelUpmixing = v) } },
                tag = "slider_ch_upmix",
            )
        }
        item {
            TvSlider(
                title = "Spatial Expansion",
                value = config.spatialExpansion,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 50f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(spatialExpansion = v) } },
                tag = "slider_ch_expansion",
            )
        }
    }
}

private fun speakerAnglesFor(mode: VirtualChannelMode): List<Float> = when (mode) {
    VirtualChannelMode.CH_2_1 -> listOf(-30f, 30f, 180f)
    VirtualChannelMode.CH_3_1 -> listOf(-30f, 0f, 30f, 180f)
    VirtualChannelMode.CH_4_1 -> listOf(-35f, 35f, -125f, 125f, 180f)
    VirtualChannelMode.CH_5_1 -> listOf(-30f, 0f, 30f, -115f, 115f, 180f)
    VirtualChannelMode.CH_6_1 -> listOf(-30f, 0f, 30f, -110f, 110f, 180f, 165f)
    VirtualChannelMode.CH_7_1 -> listOf(-30f, 0f, 30f, -90f, 90f, -140f, 140f, 180f)
    VirtualChannelMode.CH_9_1 -> listOf(-30f, 0f, 30f, -55f, 55f, -90f, 90f, -140f, 140f, 180f)
    VirtualChannelMode.CH_10_1 -> listOf(-30f, 0f, 30f, -55f, 55f, -90f, 90f, -135f, 135f, 180f, 20f)
    VirtualChannelMode.CH_11_1 -> listOf(-30f, 0f, 30f, -55f, 55f, -90f, 90f, -120f, 120f, -155f, 155f, 180f)
    VirtualChannelMode.CH_12_1 -> listOf(-25f, 0f, 25f, -55f, 55f, -85f, 85f, -115f, 115f, -145f, 145f, 175f, 185f)
}
