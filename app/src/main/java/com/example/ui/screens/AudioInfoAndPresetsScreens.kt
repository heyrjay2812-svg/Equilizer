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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.EqualizerPreset
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvFocusCard
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WarningAmber
import com.example.viewmodel.RaissaUiState

private val INSPECTED_FORMATS = listOf(
    "Dolby Digital",
    "Dolby Digital Plus",
    "Dolby Atmos",
    "DTS",
    "DTS-HD",
    "PCM",
    "Stereo",
    "5.1 CH",
    "7.1 CH",
    "AAC",
    "MP3",
    "FLAC",
    "MKV",
    "MP4",
)

@Composable
fun AudioInfoScreen(
    state: RaissaUiState,
    onRefreshHardware: () -> Unit,
    onOpenLocalAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val src = state.sourceMetadata
    val hw = state.hardwareReport
    val fx = state.effectStatus

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvActionButton(
                    label = "Inspect Local Audio / Video File",
                    icon = Icons.Default.AudioFile,
                    onClick = onOpenLocalAudio,
                    modifier = Modifier.weight(1f),
                    tag = "info_open_file",
                )
                TvActionButton(
                    label = "Refresh Hardware Routes",
                    icon = Icons.Default.Refresh,
                    onClick = onRefreshHardware,
                    tag = "info_refresh_hw",
                )
            }
        }

        // Source & OS Stream Metadata
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("DETECTED MEDIA SOURCE & STREAM PARAMETERS", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                InfoRow("Active Source", src.displayName)
                InfoRow("Container", src.containerLabel)
                InfoRow("Audio Codec", src.codecLabel)
                InfoRow("Channel Layout", src.channelLayoutLabel)
                InfoRow("Sample Rate", "${src.sampleRateHz} Hz (HW Output: ${hw.hardwareSampleRateHz} Hz)")
                InfoRow("Bit Depth / Format", src.bitDepthLabel)
                src.bitrateKbps?.let { InfoRow("Bitrate", "$it kbps") }
            }
        }

        // Format Capability Matrix (Truthful Source vs Hardware Support)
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
                Text("FORMAT & CODEC DETECTION MATRIX", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                Text(
                    text = "Raissa Equalizer processes PCM audio and Android AudioEffects. It does NOT decode proprietary Dolby Atmos, Dolby Digital, or DTS bitstreams—proprietary formats appear only when reported by the OS output route or loaded media container.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarningAmber,
                )

                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cols = if (maxWidth >= 680.dp) 3 else 2
                    val rows = INSPECTED_FORMATS.chunked(cols)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { label ->
                                    val inSource = src.detectedFormatBadges.any { it.equals(label, ignoreCase = true) }
                                    val inHardware = hw.supportedFormats.entries.any { (k, v) ->
                                        v && k.contains(label, ignoreCase = true)
                                    }
                                    val statusText = when {
                                        inSource -> "In Source"
                                        inHardware -> "HW Route"
                                        else -> "Not Detected"
                                    }
                                    val statusColor = when {
                                        inSource -> ElectricBlue
                                        inHardware -> ActiveGreen
                                        else -> TextMuted
                                    }
                                    TvFocusCard(
                                        onClick = {},
                                        selected = inSource || inHardware,
                                        modifier = Modifier.weight(1f),
                                        tag = "format_badge_${label.lowercase().replace(" ", "_")}",
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                            Text(statusText, style = MaterialTheme.typography.labelSmall, color = statusColor)
                                        }
                                    }
                                }
                                repeat(cols - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        // Android AudioEffect Hardware Status
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("ANDROID AUDIOEFFECT & MULTI-APP ENGINE", style = MaterialTheme.typography.labelLarge, color = NeonViolet)
                InfoRow("Multi-App Status", state.multiAppStatus.statusSummary)
                InfoRow("Global Mix (Session 0)", if (state.globalEffectStatus.dynamicsProcessingSupported || state.globalEffectStatus.equalizerSupported) "Attached (YouTube / Streaming Mix)" else "Restricted by device Audio HAL")
                InfoRow("Active External Streams", "${state.multiAppStatus.activeExternalPlaybackCount} stream(s) • ${state.multiAppStatus.capturedSessions.size} app session(s)")
                InfoRow("Internal Player Status", fx.statusNote)
                InfoRow("Native Equalizer", if (state.globalEffectStatus.equalizerSupported || fx.equalizerSupported) "Supported (${maxOf(state.globalEffectStatus.equalizerBands, fx.equalizerBands)} HW bands)" else "Fallback to Kotlin Biquad DSP")
                InfoRow("DynamicsProcessing (API 28+)", if (state.globalEffectStatus.dynamicsProcessingSupported || fx.dynamicsProcessingSupported) "Active (31-band + 4-band MBC + Limiter)" else "Not available on device")
                InfoRow("BassBoost / Virtualizer / Reverb", "${yn(state.globalEffectStatus.bassBoostSupported || fx.bassBoostSupported)} / ${yn(state.globalEffectStatus.virtualizerSupported || fx.virtualizerSupported)} / ${yn(state.globalEffectStatus.reverbSupported || fx.reverbSupported)}")
                InfoRow("LoudnessEnhancer", yn(state.globalEffectStatus.loudnessSupported || fx.loudnessSupported))
            }
        }

        // Connected Devices
        items(hw.connectedDevices) { dev ->
            TvFocusCard(onClick = {}, tag = "hw_device_${dev.id}") {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${dev.name} (${dev.typeLabel})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "Channels: ${dev.channelCounts.joinToString()} • Sample Rates: ${dev.sampleRates.take(4).joinToString { "${it}Hz" }}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                    )
                    if (dev.encodings.isNotEmpty()) {
                        Text(
                            text = "Reported Encodings: ${dev.encodings.joinToString()}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
    }
}

private fun yn(v: Boolean) = if (v) "Supported" else "Unavailable"

@Composable
fun PresetsScreen(
    state: RaissaUiState,
    onApplyPreset: (EqualizerPreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    onDeleteCustomPreset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSaveDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("Custom Studio") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("ACTIVE PROFILE: ${state.activePresetName.uppercase()}", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                    Text("Select a mastering curve or save your current EQ adjustments", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                TvActionButton(
                    label = "Save Current as Preset",
                    icon = Icons.Default.BookmarkAdd,
                    onClick = { showSaveDialog = true },
                    active = true,
                    tag = "presets_save_current",
                )
            }
        }

        items(state.allPresets, key = { it.id }) { preset ->
            val selected = state.activePresetName.equals(preset.name, ignoreCase = true)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvFocusCard(
                    onClick = { onApplyPreset(preset) },
                    selected = selected,
                    modifier = Modifier.weight(1f),
                    tag = "preset_card_${preset.id}",
                ) { isFocused ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected || isFocused) ElectricBlue else TextPrimary,
                                )
                                if (preset.isCustom) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(NeonViolet.copy(alpha = 0.25f))
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text("CUSTOM", style = MaterialTheme.typography.labelSmall, color = NeonViolet)
                                    }
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(preset.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        Text(
                            text = if (selected) "ACTIVE" else "LOAD",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) ActiveGreen else TextMuted,
                        )
                    }
                }
                if (preset.isCustom) {
                    TvActionButton(
                        label = "Delete",
                        icon = Icons.Default.Delete,
                        onClick = { onDeleteCustomPreset(preset.id) },
                        tag = "delete_preset_${preset.id}",
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = ElevatedCard,
            title = { Text("Save Custom Preset", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text("Profile Name") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TV Cinema", "Concert", "Deep Night").forEach { q ->
                            TvActionButton(label = q, onClick = { newName = q })
                        }
                    }
                }
            },
            confirmButton = {
                TvActionButton(
                    label = "Save",
                    active = true,
                    onClick = {
                        onSaveCustomPreset(newName)
                        showSaveDialog = false
                    },
                )
            },
            dismissButton = {
                TvActionButton(label = "Cancel", onClick = { showSaveDialog = false })
            },
        )
    }
}
