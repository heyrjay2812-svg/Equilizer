package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.model.AudioHardwareReport
import com.example.model.DtxSurroundPreset
import com.example.model.SuperSurround91Settings
import com.example.ui.components.TvActionButton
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
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SuperSurround91Screen(
    surround91: SuperSurround91Settings,
    hardwareReport: AudioHardwareReport,
    onSelectPreset: (DtxSurroundPreset) -> Unit,
    onUpdate: ((SuperSurround91Settings) -> SuperSurround91Settings) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TvSwitchRow(
                title = "Super Surround 9.1 (DTX-Style 2.0 → 9.1 Expansion)",
                subtitle = "Expands 2.0 stereo into 9.1 virtual surround (Front L/C/R, Side, Rear, Height & .1 LFE)",
                checked = surround91.enabled,
                onCheckedChange = { en -> onUpdate { it.copy(enabled = en) } },
                icon = Icons.Default.SurroundSound,
                tag = "surround91_switch",
            )
        }

        // Honest Virtual 2.0 -> 9.1 vs Hardware Banner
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
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (hardwareReport.supportsPhysicalMultichannel) {
                        "2.0 → 9.1 VIRTUAL EXPANSION • MULTICHANNEL ROUTE (${hardwareReport.hardwareMaxChannels} CH)"
                    } else {
                        "2.0 → 9.1 VIRTUAL EXPANSION (HARDWARE OUTPUT: ${hardwareReport.hardwareMaxChannels} CH)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (hardwareReport.supportsPhysicalMultichannel) ActiveGreen else WarningAmber,
                )
                Text(
                    text = "Psychoacoustic matrix expands 2.0 stereo into 9.1 virtual speaker positions over '${hardwareReport.activeOutputName}'. Does not decode proprietary DTS:X bitstreams.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        // 2.0 -> 9.1 Live Soundstage Diagram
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
                        .height(160.dp)
                        .weight(1f),
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val radius = minOf(size.width, size.height) * 0.42f

                    drawCircle(
                        color = SubtleBorder,
                        radius = radius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    drawCircle(
                        color = NeonViolet.copy(alpha = 0.35f),
                        radius = radius * 0.65f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                    drawCircle(color = ElectricBlue, radius = 6.dp.toPx(), center = center)

                    // 9.1 Virtual Nodes: FL, C, FR, Side L, Side R, Rear L, Rear R, Height L, Height R, Sub (.1)
                    val nodes = listOf(
                        Triple(-30f, 1.0f, ElectricBlue),   // FL
                        Triple(0f, 1.0f, ElectricBlue),     // C
                        Triple(30f, 1.0f, ElectricBlue),    // FR
                        Triple(-90f, 1.0f, NeonViolet),     // Side L
                        Triple(90f, 1.0f, NeonViolet),      // Side R
                        Triple(-140f, 1.0f, NeonViolet),    // Rear L
                        Triple(140f, 1.0f, NeonViolet),     // Rear R
                        Triple(-52f, 0.66f, DeepPurple),    // Height L
                        Triple(52f, 0.66f, DeepPurple),     // Height R
                        Triple(180f, 0.78f, ActiveGreen),   // .1 LFE Sub
                    )
                    nodes.forEach { (deg, rScale, col) ->
                        val rad = Math.toRadians(deg.toDouble() - 90.0)
                        val x = center.x + (radius * rScale * cos(rad)).toFloat()
                        val y = center.y + (radius * rScale * sin(rad)).toFloat()
                        if (surround91.enabled) {
                            drawLine(
                                color = col.copy(alpha = 0.4f),
                                start = center,
                                end = Offset(x, y),
                                strokeWidth = 1.6.dp.toPx(),
                            )
                        }
                        drawCircle(
                            color = if (surround91.enabled) col else SubtleBorder,
                            radius = 6.dp.toPx(),
                            center = Offset(x, y),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = surround91.preset.label.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = ElectricBlue,
                    )
                    Text(
                        text = surround91.preset.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Channels: 2.0 Input → 9.1 Virtual (FL/C/FR + SL/SR + RL/RR + HL/HR + .1 LFE)",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonViolet,
                    )
                }
            }
        }

        // DTX Presets + Reset
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DtxSurroundPreset.entries.forEach { preset ->
                    TvActionButton(
                        label = preset.label,
                        onClick = { onSelectPreset(preset) },
                        active = surround91.preset == preset && surround91.enabled,
                        modifier = Modifier.weight(1f),
                        tag = "dtx_preset_${preset.name}",
                    )
                }
                TvActionButton(
                    label = "Reset",
                    icon = Icons.Default.RestartAlt,
                    onClick = onReset,
                    tag = "dtx_reset",
                )
            }
        }

        item {
            TvSlider(
                title = "2.0 → 9.1 Upmix Expansion",
                subtitle = "Master expansion ratio from 2.0 stereo to 9.1 virtual surround",
                value = surround91.upmixExpansion,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 75f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Native 2.0", maxLabel = "100% Full 9.1",
                onValueChange = { v -> onUpdate { it.copy(upmixExpansion = v, enabled = true) } },
                tag = "slider_91_upmix",
            )
        }
        item {
            TvSlider(
                title = "Surround Intensity (Side & Rear Channels)",
                subtitle = "Controls SL/SR and RL/RR wrap-around immersion",
                value = surround91.surroundIntensity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 68f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(surroundIntensity = v, enabled = true) } },
                tag = "slider_91_surround",
            )
        }
        item {
            TvSlider(
                title = "Height Channel Elevation (9.1 Overhead)",
                subtitle = "Simulates Front Height L/R overhead spatial lift",
                value = surround91.heightElevation,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 55f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Flat", maxLabel = "100% Elevated",
                onValueChange = { v -> onUpdate { it.copy(heightElevation = v, enabled = true) } },
                tag = "slider_91_height",
            )
        }
        item {
            TvSlider(
                title = "Center Dialogue Anchor (C)",
                subtitle = "Locks clear dialogue and vocals to the center channel",
                value = surround91.centerDialogueAnchor,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 50f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(centerDialogueAnchor = v, enabled = true) } },
                tag = "slider_91_center",
            )
        }
        item {
            TvSlider(
                title = "LFE Sub-Bass (.1) Warmth",
                subtitle = "Dedicated .1 subwoofer low-frequency presence",
                value = surround91.lfeSubWarmth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 45f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(lfeSubWarmth = v, enabled = true) } },
                tag = "slider_91_lfe",
            )
        }
        item {
            TvSlider(
                title = "Virtual Room Distance",
                subtitle = "Adjusts simulated 9.1 speaker ring radius",
                value = surround91.virtualRoomDistance,
                minValue = 0.5f, maxValue = 6.0f, step = 0.2f, defaultValue = 2.6f,
                valueFormatter = { "${"%.1f".format(it)} m" },
                minLabel = "0.5 m Near", maxLabel = "6.0 m Theatre",
                onValueChange = { v -> onUpdate { it.copy(virtualRoomDistance = v, enabled = true) } },
                tag = "slider_91_distance",
            )
        }
    }
}
