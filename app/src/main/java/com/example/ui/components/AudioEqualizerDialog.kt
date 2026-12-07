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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AudioEqualizerConfig
import com.example.model.AudioPreset
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioEqualizerDialog(
    config: AudioEqualizerConfig,
    onSelectPreset: (AudioPreset) -> Unit,
    onUpdateConfig: ((AudioEqualizerConfig) -> AudioEqualizerConfig) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bandLabels = listOf("32Hz", "64Hz", "125Hz", "250Hz", "500Hz", "1kHz", "2kHz", "4kHz", "8kHz", "16kHz")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(20.dp)
                .widthIn(max = 680.dp)
                .heightIn(max = 660.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(DeepSurface)
                .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "SYSTEM AUDIO EQUALIZER & SURROUND",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "10-Band EQ • 3D Spatializer • Bass Boost • System-Wide Audio",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvActionButton(
                        label = "Reset",
                        icon = Icons.Default.RestartAlt,
                        onClick = onResetDefaults,
                        tag = "eq_dialog_reset",
                    )
                    TvActionButton(
                        label = "Done",
                        icon = Icons.Default.Close,
                        active = true,
                        onClick = onDismiss,
                        tag = "eq_dialog_close",
                    )
                }
            }

            TvSwitchRow(
                title = "Master Audio Equalizer & Surround",
                subtitle = "Active surround sound 3D spatializer & frequency tuning",
                checked = config.enabled,
                onCheckedChange = { en ->
                    onUpdateConfig { it.copy(enabled = en) }
                },
                icon = Icons.Default.Equalizer,
                tag = "eq_dialog_switch",
            )

            Text(
                text = "ACOUSTIC PRESETS",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AudioPreset.entries.forEach { preset ->
                    TvActionButton(
                        label = preset.label,
                        active = config.preset == preset,
                        onClick = { onSelectPreset(preset) },
                        tag = "eq_preset_${preset.name}",
                    )
                }
            }

            Text(
                text = "SURROUND SOUND & BASS ENHANCEMENT",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            TvSlider(
                title = "3D Surround Spatializer",
                value = config.surroundStrength.toFloat(),
                minValue = 0f,
                maxValue = 100f,
                step = 5f,
                defaultValue = 85f,
                valueFormatter = { v -> "${v.roundToInt()}%" },
                minLabel = "0%",
                maxLabel = "100%",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(surroundStrength = v.roundToInt()) }
                },
                tag = "eq_slider_surround",
            )

            TvSlider(
                title = "Mega Bass Boost",
                value = config.bassBoostStrength.toFloat(),
                minValue = 0f,
                maxValue = 100f,
                step = 5f,
                defaultValue = 75f,
                valueFormatter = { v -> "${v.roundToInt()}%" },
                minLabel = "0%",
                maxLabel = "100%",
                onValueChange = { v ->
                    onUpdateConfig { it.copy(bassBoostStrength = v.roundToInt()) }
                },
                tag = "eq_slider_bass",
            )

            Text(
                text = "10-BAND GRAPHIC EQUALIZER (-15dB to +15dB)",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
            config.bandGains.forEachIndexed { index, gain ->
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
                        onUpdateConfig { st ->
                            val updated = st.bandGains.toMutableList()
                            if (index in updated.indices) {
                                updated[index] = newGain
                            }
                            st.copy(bandGains = updated, preset = AudioPreset.FLAT)
                        }
                    },
                    tag = "eq_band_$index",
                )
            }
        }
    }
}
