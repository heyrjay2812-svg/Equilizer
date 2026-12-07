package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.AudioEqualizerConfig
import com.example.model.AudioPreset
import com.example.model.SurroundMode
import com.example.player.AudioEqualizerEngine
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RaissaEqualizerTheme
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.EqualizerViewModel
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val audioEngine = AudioEqualizerEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Attach system-wide session 0 for full system audio control on Android TV & phone
        audioEngine.attachSession(0, AudioEqualizerConfig())

        setContent {
            RaissaEqualizerTheme {
                EqualizerMainScreen(
                    onConfigChanged = { config ->
                        audioEngine.applyConfig(config)
                    }
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        audioEngine.release()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerMainScreen(
    onConfigChanged: (AudioEqualizerConfig) -> Unit,
    viewModel: EqualizerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.audioConfig) {
        onConfigChanged(state.audioConfig)
    }

    val bandLabels = listOf("32Hz", "64Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .padding(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "RAISSA EQUALIZER PRO",
                        style = MaterialTheme.typography.headlineLarge,
                        color = TextPrimary,
                    )
                    Text(
                        text = "System-Wide Audio Engine • Influences All Video & Audio on Android TV & Mobile",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvActionButton(
                        label = "Reset Defaults",
                        icon = Icons.Default.RestartAlt,
                        onClick = viewModel::resetDefaults,
                        tag = "eq_main_reset",
                    )
                }
            }

            // Master Switch Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.5.dp, ElectricBlue.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                TvSwitchRow(
                    title = "Master Equalizer & Surround Sound",
                    subtitle = "Applies 10-band EQ, Surround Plus/Ultra Pro & Bass Boost system-wide",
                    checked = state.audioConfig.enabled,
                    onCheckedChange = { en ->
                        viewModel.updateConfig { it.copy(enabled = en) }
                    },
                    icon = Icons.Default.Equalizer,
                    tag = "eq_main_master_switch",
                )
            }

            // Acoustic Presets
            Text(
                text = "ACOUSTIC PRESETS",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AudioPreset.entries.forEach { preset ->
                    TvActionButton(
                        label = preset.label,
                        active = state.audioConfig.preset == preset,
                        onClick = { viewModel.selectPreset(preset) },
                        tag = "eq_main_preset_${preset.name}",
                    )
                }
            }

            // Surround Mode (Standard, Surround Plus, Surround Ultra Pro)
            Text(
                text = "SURROUND STEREOPHONIC WIDENING MODE",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SurroundMode.entries.forEach { mode ->
                    TvActionButton(
                        label = mode.label,
                        active = state.audioConfig.surroundMode == mode,
                        onClick = { viewModel.updateConfig { it.copy(surroundMode = mode) } },
                        tag = "eq_main_surround_mode_${mode.name}",
                    )
                }
            }

            // 3D Surround & Bass Enhancement
            Text(
                text = "SURROUND STRENGTH & BASS ENHANCEMENT",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.5.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSlider(
                        title = "3D Surround Spatializer",
                        value = state.audioConfig.surroundStrength.toFloat(),
                        minValue = 0f,
                        maxValue = 100f,
                        step = 5f,
                        defaultValue = 85f,
                        valueFormatter = { v -> "${v.roundToInt()}%" },
                        minLabel = "0%",
                        maxLabel = "100%",
                        onValueChange = { v ->
                            viewModel.updateConfig { it.copy(surroundStrength = v.roundToInt()) }
                        },
                        tag = "eq_main_slider_surround",
                    )
                    TvSlider(
                        title = "Mega Bass Boost",
                        value = state.audioConfig.bassBoostStrength.toFloat(),
                        minValue = 0f,
                        maxValue = 100f,
                        step = 5f,
                        defaultValue = 75f,
                        valueFormatter = { v -> "${v.roundToInt()}%" },
                        minLabel = "0%",
                        maxLabel = "100%",
                        onValueChange = { v ->
                            viewModel.updateConfig { it.copy(bassBoostStrength = v.roundToInt()) }
                        },
                        tag = "eq_main_slider_bass",
                    )
                }
            }

            // Echo Effect Section
            Text(
                text = "ECHO & REVERB DELAY EFFECT",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.5.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvSwitchRow(
                        title = "Audio Echo Effect",
                        subtitle = "Adds spatial echo reflections to all system video & audio",
                        checked = state.audioConfig.echoEnabled,
                        onCheckedChange = { en ->
                            viewModel.updateConfig { it.copy(echoEnabled = en) }
                        },
                        icon = Icons.Default.Equalizer,
                        tag = "eq_main_echo_switch",
                    )
                    if (state.audioConfig.echoEnabled) {
                        TvSlider(
                            title = "Echo Intensity / Delay",
                            value = state.audioConfig.echoStrength.toFloat(),
                            minValue = 0f,
                            maxValue = 100f,
                            step = 5f,
                            defaultValue = 50f,
                            valueFormatter = { v -> "${v.roundToInt()}%" },
                            minLabel = "Subtle",
                            maxLabel = "Deep Echo",
                            onValueChange = { v ->
                                viewModel.updateConfig { it.copy(echoStrength = v.roundToInt()) }
                            },
                            tag = "eq_main_slider_echo",
                        )
                    }
                }
            }

            // 10-Band Graphic Equalizer
            Text(
                text = "10-BAND GRAPHIC EQUALIZER (-15dB to +15dB)",
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.5.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.audioConfig.bandGains.forEachIndexed { index, gain ->
                        val label = bandLabels.getOrNull(index) ?: "Band ${index + 1}"
                        TvSlider(
                            title = label,
                            value = gain,
                            minValue = -15f,
                            maxValue = 15f,
                            step = 0.5f,
                            defaultValue = 0f,
                            valueFormatter = { v -> String.format("%+.1f dB", v) },
                            minLabel = "-15 dB",
                            maxLabel = "+15 dB",
                            onValueChange = { newGain ->
                                viewModel.updateConfig { st ->
                                    val updated = st.bandGains.toMutableList()
                                    if (index in updated.indices) {
                                        updated[index] = newGain
                                    }
                                    st.copy(bandGains = updated, preset = AudioPreset.FLAT)
                                }
                            },
                            tag = "eq_main_band_$index",
                        )
                    }
                }
            }

            // Status Banner if any
            state.banner?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CardHighlight)
                        .border(1.5.dp, ElectricBlue, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                ) {
                    Text(text = msg, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
            }
        }
    }
}
