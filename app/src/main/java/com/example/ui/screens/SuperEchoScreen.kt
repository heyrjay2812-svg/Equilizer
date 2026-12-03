package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.model.EchoPreset
import com.example.model.EchoReverbSettings
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow

@Composable
fun SuperEchoScreen(
    echo: EchoReverbSettings,
    onUpdate: ((EchoReverbSettings) -> EchoReverbSettings) -> Unit,
    onApplyPreset: (EchoPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TvSwitchRow(
                title = "Super Echo & Reverberation Engine",
                subtitle = "Stereo ping-pong echo delay network + acoustic room/hall reflections",
                checked = echo.enabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(enabled = enabled) } },
                icon = Icons.Default.GraphicEq,
                tag = "echo_switch",
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EchoPreset.entries.filter { it != EchoPreset.CUSTOM }) { preset ->
                    TvActionButton(
                        label = preset.label,
                        onClick = { onApplyPreset(preset) },
                        active = echo.preset == preset && (echo.enabled || preset == EchoPreset.OFF),
                        tag = "echo_preset_${preset.name}",
                    )
                }
            }
        }

        item {
            TvSlider(
                title = "Super Echo",
                value = echo.superEcho,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 0f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(superEcho = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_super_echo",
            )
        }
        item {
            TvSlider(
                title = "Deep Echo",
                value = echo.deepEcho,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 0f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(deepEcho = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_deep_echo",
            )
        }
        item {
            TvSlider(
                title = "Cinema Echo",
                value = echo.cinemaEcho,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 0f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(cinemaEcho = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_cinema_echo",
            )
        }
        item {
            TvSlider(
                title = "Hall Reverb",
                value = echo.hallReverb,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 20f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(hallReverb = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_hall_reverb",
            )
        }
        item {
            TvSlider(
                title = "Studio Reverb",
                value = echo.studioReverb,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 15f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(studioReverb = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_studio_reverb",
            )
        }
        item {
            TvSlider(
                title = "Room Reverb",
                value = echo.roomReverb,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 10f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(roomReverb = v, preset = EchoPreset.CUSTOM, enabled = true) } },
                tag = "slider_room_reverb",
            )
        }
        item {
            TvSlider(
                title = "Delay",
                value = echo.delayMs,
                minValue = 20f, maxValue = 600f, step = 10f, defaultValue = 180f,
                valueFormatter = { "${it.toInt()} ms" },
                minLabel = "20 ms", maxLabel = "600 ms",
                onValueChange = { v -> onUpdate { it.copy(delayMs = v, preset = EchoPreset.CUSTOM) } },
                tag = "slider_echo_delay",
            )
        }
        item {
            TvSlider(
                title = "Echo Feedback",
                value = echo.echoFeedback,
                minValue = 0f, maxValue = 85f, step = 2f, defaultValue = 32f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "85%",
                onValueChange = { v -> onUpdate { it.copy(echoFeedback = v, preset = EchoPreset.CUSTOM) } },
                tag = "slider_echo_feedback",
            )
        }
        item {
            TvSlider(
                title = "Echo Intensity",
                value = echo.echoIntensity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(echoIntensity = v, preset = EchoPreset.CUSTOM) } },
                tag = "slider_echo_intensity",
            )
        }
        item {
            TvSlider(
                title = "Reverb Depth",
                value = echo.reverbDepth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 30f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(reverbDepth = v, preset = EchoPreset.CUSTOM) } },
                tag = "slider_reverb_depth",
            )
        }
        item {
            TvSlider(
                title = "Wet / Dry Mix",
                value = echo.wetDryMix,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 25f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Dry", maxLabel = "100% Wet",
                onValueChange = { v -> onUpdate { it.copy(wetDryMix = v, preset = EchoPreset.CUSTOM) } },
                tag = "slider_wet_dry",
            )
        }
    }
}
