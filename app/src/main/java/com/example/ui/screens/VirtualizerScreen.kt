package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.VirtualizerMode
import com.example.model.VirtualizerSettings
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow

@Composable
fun VirtualizerScreen(
    virtualizer: VirtualizerSettings,
    onSelectMode: (VirtualizerMode) -> Unit,
    onUpdate: ((VirtualizerSettings) -> VirtualizerSettings) -> Unit,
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
                title = "3D Audio Virtualizer Engine",
                subtitle = "Native Android Virtualizer + psychoacoustic Haas/HRTF soundstage",
                checked = virtualizer.enabled,
                onCheckedChange = { en -> onUpdate { it.copy(enabled = en) } },
                icon = Icons.Default.Headphones,
                tag = "virtualizer_switch",
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VirtualizerMode.entries.forEach { mode ->
                    TvActionButton(
                        label = mode.label,
                        onClick = { onSelectMode(mode) },
                        active = virtualizer.mode == mode,
                        modifier = Modifier.weight(1f),
                        tag = "virt_mode_${mode.name}",
                    )
                }
                TvActionButton(
                    label = "Reset",
                    icon = Icons.Default.RestartAlt,
                    onClick = onReset,
                    tag = "virt_reset",
                )
            }
        }

        item {
            TvSlider(
                title = "Virtualizer Strength",
                subtitle = "Controls native Android Virtualizer & 3D cross-ear depth",
                value = virtualizer.virtualizerStrength,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 65f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(virtualizerStrength = v, enabled = true) } },
                tag = "slider_virt_strength",
            )
        }
        item {
            TvSlider(
                title = "3D Soundstage Depth",
                subtitle = "Adjusts front-to-back holographic acoustic projection",
                value = virtualizer.soundstageDepth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 55f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Flat", maxLabel = "100% Deep",
                onValueChange = { v -> onUpdate { it.copy(soundstageDepth = v, enabled = true) } },
                tag = "slider_virt_depth",
            )
        }
        item {
            TvSlider(
                title = "Virtual Speaker Angle",
                subtitle = "Shifts virtual acoustic sweet spot left or right",
                value = virtualizer.virtualSpeakerAngle,
                minValue = -100f, maxValue = 100f, step = 5f, defaultValue = 0f,
                valueFormatter = { "${if (it > 0) "+" else ""}${it.toInt()}°" },
                minLabel = "-100° Left", maxLabel = "+100° Right",
                onValueChange = { v -> onUpdate { it.copy(virtualSpeakerAngle = v, enabled = true) } },
                tag = "slider_virt_angle",
            )
        }
        item {
            TvSlider(
                title = "Ambience & Air Reflections",
                subtitle = "Subtle room air reflections for natural out-of-head realism",
                value = virtualizer.ambienceReflections,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Dry", maxLabel = "100% Spatial",
                onValueChange = { v -> onUpdate { it.copy(ambienceReflections = v, enabled = true) } },
                tag = "slider_virt_ambience",
            )
        }
    }
}
