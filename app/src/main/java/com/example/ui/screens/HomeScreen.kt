package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.NavDestination
import com.example.model.StereoWideningTier
import com.example.ui.components.SpectrumVisualizerPanel
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvFocusCard
import com.example.ui.components.iconForDestination
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.RaissaUiState

@Composable
fun HomeScreen(
    state: RaissaUiState,
    hasRecordAudioPermission: Boolean,
    onNavigate: (NavDestination) -> Unit,
    onSelectWideningTier: (StereoWideningTier) -> Unit,
    onTogglePlayback: () -> Unit,
    onOpenLocalAudio: () -> Unit,
    onUseDemoAudio: () -> Unit,
    onRequestVisualizerPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Real-time Spectrum Visualizer
        item {
            SpectrumVisualizerPanel(
                bins = state.spectrumBins,
                statusLabel = state.visualizerLabel,
                engineEnabled = state.appSettings.audioEngineEnabled,
            )
        }

        // Quick Stereo Widening Mode Selector (Off / Lite / Pro / Pro Max)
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
                        text = "STEREO WIDENING TIER",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue,
                    )
                    Text(
                        text = state.widening.tier.tagline,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    listOf(
                        StereoWideningTier.OFF,
                        StereoWideningTier.LITE,
                        StereoWideningTier.PRO,
                        StereoWideningTier.PRO_MAX,
                    ).forEach { tier ->
                        TvActionButton(
                            label = tier.label,
                            onClick = { onSelectWideningTier(tier) },
                            active = state.widening.tier == tier,
                            modifier = Modifier.weight(1f),
                            tag = "home_tier_${tier.name}",
                        )
                    }
                }
            }
        }

        // Multi-App System Engine & Reference Test Player Strip
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF101528), Color(0xFF17122B)),
                        ),
                    )
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column {
                        Text(
                            text = "MULTI-APP SPATIAL ENGINE (YOUTUBE, VIDEO & STREAMING)",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricBlue,
                        )
                        Text(
                            text = state.multiAppStatus.statusSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.multiAppStatus.globalMixAttached || state.multiAppStatus.capturedSessions.isNotEmpty()) ActiveGreen else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${state.sourceMetadata.displayName}  •  ${state.sourceMetadata.sampleRateHz} Hz  •  ${state.hardwareReport.activeOutputName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvActionButton(
                            label = if (state.isPlaying) "Pause Audio" else "Play Test Track",
                            icon = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            onClick = onTogglePlayback,
                            active = state.isPlaying,
                            modifier = Modifier.weight(1f),
                            tag = "home_play_toggle",
                        )
                        TvActionButton(
                            label = "Open Audio File",
                            icon = Icons.Default.AudioFile,
                            onClick = onOpenLocalAudio,
                            modifier = Modifier.weight(1f),
                            tag = "home_open_audio",
                        )
                        if (!state.sourceMetadata.isBuiltInDemo) {
                            TvActionButton(
                                label = "Demo Track",
                                icon = Icons.Default.Refresh,
                                onClick = onUseDemoAudio,
                                tag = "home_demo_audio",
                            )
                        }
                        if (!hasRecordAudioPermission) {
                            TvActionButton(
                                label = "System Mix Vis",
                                icon = Icons.Default.GraphicEq,
                                onClick = onRequestVisualizerPermission,
                                tag = "home_system_vis",
                            )
                        }
                    }
                }
            }
        }

        // Focused 4 Spatial Module Cards
        item {
            val moduleCards = listOf(
                NavDestination.STEREO_WIDENING,
                NavDestination.VIRTUALIZER,
                NavDestination.SUPER_SURROUND_91,
                NavDestination.SETTINGS,
            )
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 600.dp) 2 else 1
                val rows = moduleCards.chunked(columns)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowItems.forEach { dest ->
                                val liveBadge = liveSummaryFor(dest, state)
                                TvFocusCard(
                                    onClick = { onNavigate(dest) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(126.dp),
                                    tag = "menu_card_${dest.route}",
                                ) { isFocused ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(18.dp),
                                        verticalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (isFocused) ElectricBlue.copy(alpha = 0.22f)
                                                        else DeepSurface,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = iconForDestination(dest),
                                                    contentDescription = dest.title,
                                                    tint = if (isFocused) ElectricBlue else NeonViolet,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = dest.title,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }

                                        Column {
                                            Text(
                                                text = dest.subtitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = liveBadge,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = if (isFocused) ElectricBlue else DeepPurple,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(columns - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun liveSummaryFor(dest: NavDestination, state: RaissaUiState): String = when (dest) {
    NavDestination.HOME -> state.activeProfileSummary
    NavDestination.STEREO_WIDENING -> if (state.widening.enabled) "${state.widening.tier.label} • Width ${state.widening.stereoWidth.toInt()}% • Side ${state.widening.sideChannelBoost.toInt()}%" else "Stereo Widening OFF"
    NavDestination.VIRTUALIZER -> if (state.virtualizer.enabled) "${state.virtualizer.mode.label} • Strength ${state.virtualizer.virtualizerStrength.toInt()}%" else "Virtualizer OFF"
    NavDestination.SUPER_SURROUND_91 -> if (state.surround91.enabled) "${state.surround91.preset.label} • 2.0 → 9.1 (${state.surround91.upmixExpansion.toInt()}%)" else "Super Surround 9.1 OFF"
    NavDestination.SETTINGS -> "Multi-App: ${if (state.appSettings.attachToSystemSession) "ON" else "OFF"} • ${state.appSettings.outputProfile.label}"
}
