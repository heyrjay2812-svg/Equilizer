package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.SurroundMode
import com.example.model.SurroundSettings
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow

@Composable
fun Surround3DScreen(
    surround: SurroundSettings,
    onUpdate: ((SurroundSettings) -> SurroundSettings) -> Unit,
    onSelectMode: (SurroundMode) -> Unit,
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
                title = "3D Surround Sound Engine",
                subtitle = "Virtualizes spatial stage, HRTF cues, side & height reflections",
                checked = surround.enabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(enabled = enabled) } },
                icon = Icons.Default.SurroundSound,
                tag = "surround_switch",
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SurroundMode.entries.forEach { mode ->
                    TvActionButton(
                        label = mode.label,
                        onClick = { onSelectMode(mode) },
                        active = surround.mode == mode,
                        modifier = Modifier.weight(1f),
                        tag = "surround_mode_${mode.name}",
                    )
                }
                TvActionButton(
                    label = "Reset",
                    icon = Icons.Default.RestartAlt,
                    onClick = onReset,
                    tag = "surround_reset",
                )
            }
        }

        item {
            TvSlider(
                title = "Virtual 3D Surround",
                value = surround.virtual3dSurround,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 45f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(virtual3dSurround = v) } },
                tag = "slider_virtual_3d",
            )
        }
        item {
            TvSlider(
                title = "Spatial Audio Enhancement",
                value = surround.spatialEnhancement,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 40f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(spatialEnhancement = v) } },
                tag = "slider_spatial_enh",
            )
        }
        item {
            TvSlider(
                title = "Wide Stereo",
                value = surround.wideStereo,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(wideStereo = v) } },
                tag = "slider_wide_stereo",
            )
        }
        item {
            TvSlider(
                title = "Virtual Speaker Positioning",
                value = surround.virtualSpeakerPosition,
                minValue = -100f, maxValue = 100f, step = 5f, defaultValue = 0f,
                valueFormatter = { "${if (it > 0) "+" else ""}${it.toInt()}°" },
                minLabel = "-100° Left", maxLabel = "+100° Right",
                onValueChange = { v -> onUpdate { it.copy(virtualSpeakerPosition = v) } },
                tag = "slider_speaker_pos",
            )
        }
        item {
            TvSlider(
                title = "Front & Rear Sound Simulation",
                value = surround.frontRearSimulation,
                minValue = -100f, maxValue = 100f, step = 5f, defaultValue = 15f,
                valueFormatter = { "${if (it > 0) "+" else ""}${it.toInt()}%" },
                minLabel = "Rear Focus", maxLabel = "Front Focus",
                onValueChange = { v -> onUpdate { it.copy(frontRearSimulation = v) } },
                tag = "slider_front_rear",
            )
        }
        item {
            TvSlider(
                title = "Side Surround Simulation",
                value = surround.sideSurroundSimulation,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(sideSurroundSimulation = v) } },
                tag = "slider_side_surround",
            )
        }
        item {
            TvSlider(
                title = "Height Channel Simulation",
                value = surround.heightChannelSimulation,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 25f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(heightChannelSimulation = v) } },
                tag = "slider_height_channel",
            )
        }
        item {
            TvSlider(
                title = "Surround Depth",
                value = surround.surroundDepth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 40f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(surroundDepth = v) } },
                tag = "slider_surround_depth",
            )
        }
        item {
            TvSlider(
                title = "Surround Width",
                value = surround.surroundWidth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 50f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(surroundWidth = v) } },
                tag = "slider_surround_width",
            )
        }
        item {
            TvSlider(
                title = "Spatial Intensity",
                value = surround.spatialIntensity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 45f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(spatialIntensity = v) } },
                tag = "slider_spatial_intensity",
            )
        }
    }
}
