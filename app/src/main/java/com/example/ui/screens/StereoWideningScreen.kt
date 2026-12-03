package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SpatialAudioOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.StereoWideningSettings
import com.example.model.StereoWideningTier
import com.example.ui.components.TvFocusCard
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun StereoWideningScreen(
    widening: StereoWideningSettings,
    onSelectTier: (StereoWideningTier) -> Unit,
    onUpdate: ((StereoWideningSettings) -> StereoWideningSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TvSwitchRow(
                title = "Stereo Widening Engine",
                subtitle = "Mid/Side stereo expansion with vocal center lock",
                checked = widening.enabled,
                onCheckedChange = { en ->
                    onUpdate {
                        it.copy(
                            enabled = en,
                            tier = if (!en) StereoWideningTier.OFF else if (it.tier == StereoWideningTier.OFF) StereoWideningTier.PRO else it.tier,
                        )
                    }
                },
                icon = Icons.Default.SpatialAudioOff,
                tag = "widening_switch",
            )
        }

        // Lite / Pro / Pro Max / Off Selector Cards
        item {
            val tiers = listOf(
                StereoWideningTier.OFF,
                StereoWideningTier.LITE,
                StereoWideningTier.PRO,
                StereoWideningTier.PRO_MAX,
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val cols = if (maxWidth >= 600.dp) 4 else 2
                val rows = tiers.chunked(cols)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            rowItems.forEach { tier ->
                                val selected = widening.tier == tier
                                TvFocusCard(
                                    onClick = { onSelectTier(tier) },
                                    selected = selected,
                                    modifier = Modifier.weight(1f),
                                    tag = "widening_tier_${tier.name}",
                                ) { isFocused ->
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = tier.label.uppercase(),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected || isFocused) ElectricBlue else TextPrimary,
                                        )
                                        Text(
                                            text = tier.tagline,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (selected) NeonViolet else TextSecondary,
                                        )
                                    }
                                }
                            }
                            repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        item {
            TvSlider(
                title = "Stereo Width",
                subtitle = "Expands left/right stereo panorama",
                value = widening.stereoWidth,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 68f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Mono/Dry", maxLabel = "100% Max Width",
                onValueChange = { v -> onUpdate { it.copy(stereoWidth = v, enabled = true, tier = StereoWideningTier.CUSTOM) } },
                tag = "slider_stereo_width",
            )
        }
        item {
            TvSlider(
                title = "Side Channel Boost",
                subtitle = "Enhances side ambience & spatial air",
                value = widening.sideChannelBoost,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 52f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(sideChannelBoost = v, enabled = true, tier = StereoWideningTier.CUSTOM) } },
                tag = "slider_side_boost",
            )
        }
        item {
            TvSlider(
                title = "Spatial Crossfeed",
                subtitle = "Phase-safe inter-channel reflection spread",
                value = widening.spatialCrossfeed,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 38f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100%",
                onValueChange = { v -> onUpdate { it.copy(spatialCrossfeed = v, enabled = true, tier = StereoWideningTier.CUSTOM) } },
                tag = "slider_spatial_crossfeed",
            )
        }
        item {
            TvSlider(
                title = "Center Vocal Lock",
                subtitle = "Preserves lead vocals and speech in center image",
                value = widening.centerVocalLock,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 65f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0%", maxLabel = "100% Locked",
                onValueChange = { v -> onUpdate { it.copy(centerVocalLock = v, enabled = true, tier = StereoWideningTier.CUSTOM) } },
                tag = "slider_center_vocal_lock",
            )
        }
    }
}
