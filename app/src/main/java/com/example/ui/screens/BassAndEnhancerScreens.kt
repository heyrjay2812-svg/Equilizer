package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NightlightRound
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.example.model.BassAndEnhancerSettings
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextSecondary

@Composable
fun BassBoosterScreen(
    enhancer: BassAndEnhancerSettings,
    onUpdate: ((BassAndEnhancerSettings) -> BassAndEnhancerSettings) -> Unit,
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
                title = "Bass Booster Engine",
                subtitle = "Sub-harmonic 55 Hz shelf + 115 Hz low-end punch with soft limiter",
                checked = enhancer.bassBoostEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(bassBoostEnabled = enabled) } },
                icon = Icons.Default.Headphones,
                tag = "bass_boost_switch",
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvActionButton(
                    label = "Subtle Warmth",
                    onClick = { onUpdate { it.copy(bassBoostEnabled = true, deepBassEnhancement = 25f, bassBoost = 25f) } },
                    modifier = Modifier.weight(1f),
                    tag = "bass_preset_subtle",
                )
                TvActionButton(
                    label = "Cinema Rumble",
                    onClick = { onUpdate { it.copy(bassBoostEnabled = true, deepBassEnhancement = 70f, bassBoost = 55f) } },
                    modifier = Modifier.weight(1f),
                    tag = "bass_preset_cinema",
                )
                TvActionButton(
                    label = "Extreme Club",
                    onClick = { onUpdate { it.copy(bassBoostEnabled = true, deepBassEnhancement = 90f, bassBoost = 85f) } },
                    modifier = Modifier.weight(1f),
                    tag = "bass_preset_club",
                )
                TvActionButton(
                    label = "Reset",
                    icon = Icons.Default.RestartAlt,
                    onClick = onReset,
                    tag = "bass_reset",
                )
            }
        }

        item {
            TvSlider(
                title = "Deep Bass Enhancement (Sub-55 Hz)",
                subtitle = "Adds cinematic LFE weight and sub-bass extension",
                value = enhancer.deepBassEnhancement,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(deepBassEnhancement = v, bassBoostEnabled = true) } },
                tag = "slider_bass_deep",
            )
        }
        item {
            TvSlider(
                title = "Bass Boost (Punch 60–140 Hz)",
                subtitle = "Increases kick-drum and bassline impact",
                value = enhancer.bassBoost,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 30f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(bassBoost = v, bassBoostEnabled = true) } },
                tag = "slider_bass_boost",
            )
        }
        item {
            TvSlider(
                title = "Volume Booster (With Clipping Limiter)",
                subtitle = "Compensates headroom while protecting TV speakers from distortion",
                value = enhancer.volumeBooster,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 0f,
                valueFormatter = { "+${(it * 0.12f).toInt()} dB (${it.toInt()}%)" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(volumeBooster = v) } },
                tag = "slider_bass_volume",
            )
        }
    }
}

@Composable
fun AudioEnhancerScreen(
    enhancer: BassAndEnhancerSettings,
    onUpdate: ((BassAndEnhancerSettings) -> BassAndEnhancerSettings) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CLIPPING PROTECTION & SOFT LIMITER ACTIVE",
                        style = MaterialTheme.typography.labelLarge,
                        color = ActiveGreen,
                    )
                    Text(
                        text = "Real-time tanh soft saturation prevents digital clipping when boosting gain, bass, or dialogue.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
                TvActionButton(
                    label = "Reset All",
                    icon = Icons.Default.RestartAlt,
                    onClick = onReset,
                    tag = "enhancer_reset",
                )
            }
        }

        item {
            TvSwitchRow(
                title = "Night Listening Mode",
                subtitle = "Compresses loud explosions and lifts quiet TV speech",
                checked = enhancer.nightListeningMode,
                onCheckedChange = { night -> onUpdate { it.copy(nightListeningMode = night) } },
                icon = Icons.Default.NightlightRound,
                tag = "enhancer_night_switch",
            )
        }

        item {
            TvSlider(
                title = "Night Mode Compression Strength",
                value = enhancer.nightModeStrength,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 50f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(nightModeStrength = v, nightListeningMode = true) } },
                tag = "slider_enh_night_strength",
            )
        }
        item {
            TvSlider(
                title = "Deep Bass Enhancement",
                value = enhancer.deepBassEnhancement,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(deepBassEnhancement = v) } },
                tag = "slider_enh_deep_bass",
            )
        }
        item {
            TvSlider(
                title = "Bass Boost",
                value = enhancer.bassBoost,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 30f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(bassBoost = v) } },
                tag = "slider_enh_bass",
            )
        }
        item {
            TvSlider(
                title = "Treble Boost",
                value = enhancer.trebleBoost,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 20f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(trebleBoost = v) } },
                tag = "slider_enh_treble",
            )
        }
        item {
            TvSlider(
                title = "Dynamic Range Control (DRC)",
                value = enhancer.dynamicRangeControl,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 25f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(dynamicRangeControl = v) } },
                tag = "slider_enh_drc",
            )
        }
        item {
            TvSlider(
                title = "Loudness Equalization",
                value = enhancer.loudnessEqualization,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 20f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(loudnessEqualization = v) } },
                tag = "slider_enh_loudness",
            )
        }
        item {
            TvSlider(
                title = "Dialogue Clarity",
                value = enhancer.dialogueClarity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 30f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(dialogueClarity = v) } },
                tag = "slider_enh_dialogue",
            )
        }
        item {
            TvSlider(
                title = "Vocal Enhancement",
                value = enhancer.vocalEnhancement,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 25f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(vocalEnhancement = v) } },
                tag = "slider_enh_vocal",
            )
        }
        item {
            TvSlider(
                title = "Volume Booster (Clipping Protected)",
                value = enhancer.volumeBooster,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 0f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(volumeBooster = v) } },
                tag = "slider_enh_volume",
            )
        }
        item {
            TvSlider(
                title = "Automatic Gain Control (AGC)",
                value = enhancer.automaticGainControl,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 20f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(automaticGainControl = v) } },
                tag = "slider_enh_agc",
            )
        }
        item {
            TvSlider(
                title = "Stereo Expansion",
                value = enhancer.stereoExpansion,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 35f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(stereoExpansion = v) } },
                tag = "slider_enh_stereo",
            )
        }
        item {
            TvSlider(
                title = "Audio Normalization",
                value = enhancer.audioNormalization,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 25f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(audioNormalization = v) } },
                tag = "slider_enh_norm",
            )
        }
        item {
            TvSlider(
                title = "Noise Reduction (Gate)",
                value = enhancer.noiseReduction,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 15f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(noiseReduction = v) } },
                tag = "slider_enh_noise",
            )
        }
    }
}
