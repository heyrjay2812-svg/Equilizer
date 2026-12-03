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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.RestartAlt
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.EqualizerPreset
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.RaissaUiState

@Composable
fun EqualizerScreen(
    state: RaissaUiState,
    onSelectBandMode: (EqBandMode) -> Unit,
    onBandGainChange: (Int, Float) -> Unit,
    onResetAllBands: () -> Unit,
    onApplyPreset: (EqualizerPreset) -> Unit,
    onSaveCustomPreset: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val freqs = state.activeBandFrequencies
    val gains = state.activeBandGainsDb
    var showSaveDialog by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("My TV Profile") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Band Mode & Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EqBandMode.entries.forEach { mode ->
                    TvActionButton(
                        label = mode.label,
                        onClick = { onSelectBandMode(mode) },
                        active = state.bandMode == mode,
                        tag = "eq_mode_${mode.bandCount}",
                    )
                }
                Spacer(Modifier.weight(1f))
                TvActionButton(
                    label = "Save Profile",
                    icon = Icons.Default.BookmarkAdd,
                    onClick = { showSaveDialog = true },
                    tag = "eq_save_profile",
                )
                TvActionButton(
                    label = "Reset All",
                    icon = Icons.Default.RestartAlt,
                    onClick = onResetAllBands,
                    tag = "eq_reset_all",
                )
            }
        }

        // Live EQ Curve Preview Canvas (20Hz - 20kHz, -12dB to +12dB)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DeepSurface)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(18.dp))
                    .padding(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${state.bandMode.label} GRAPHIC RESPONSE (20 Hz – 20 kHz)",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue,
                    )
                    Text(
                        text = "Active Profile: ${state.activePresetName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = NeonViolet,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                ) {
                    val midY = size.height / 2f
                    // Grid lines (+12, +6, 0, -6, -12)
                    listOf(0f, 0.25f, 0.5f, 0.75f, 1f).forEachIndexed { idx, frac ->
                        val y = frac * size.height
                        drawLine(
                            color = if (idx == 2) ElectricBlue.copy(alpha = 0.35f) else SubtleBorder.copy(alpha = 0.5f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = if (idx == 2) 1.5.dp.toPx() else 1.dp.toPx(),
                        )
                    }

                    if (gains.isNotEmpty()) {
                        val path = Path()
                        val pts = gains.mapIndexed { idx, db ->
                            val x = if (gains.size == 1) size.width / 2f else (idx.toFloat() / (gains.size - 1)) * size.width
                            val norm = (-db.coerceIn(-12f, 12f) / 12f) * (size.height * 0.46f)
                            Offset(x, midY + norm)
                        }
                        pts.forEachIndexed { i, p ->
                            if (i == 0) path.moveTo(p.x, p.y)
                            else {
                                val prev = pts[i - 1]
                                val cx = (prev.x + p.x) / 2f
                                path.cubicTo(cx, prev.y, cx, p.y, p.x, p.y)
                            }
                        }
                        drawPath(
                            path = path,
                            brush = Brush.horizontalGradient(listOf(ElectricBlue, NeonViolet, DeepPurple)),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                        )
                        pts.forEach { p ->
                            drawCircle(color = ElectricBlue, radius = 3.5.dp.toPx(), center = p)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("-12 dB to +12 dB", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text("Use ▲▼ to pick band • ◄► to adjust • OK to reset band to 0 dB", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }

        // Quick Presets Bar
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(state.allPresets, key = { it.id }) { preset ->
                    TvActionButton(
                        label = preset.name,
                        onClick = { onApplyPreset(preset) },
                        active = state.activePresetName.equals(preset.name, ignoreCase = true),
                        tag = "eq_quick_preset_${preset.id}",
                    )
                }
            }
        }

        // Individual Band Sliders (10, 20, or 31 bands)
        itemsIndexed(freqs) { index, hz ->
            val gain = gains.getOrElse(index) { 0f }
            TvSlider(
                title = "Band ${index + 1}  •  ${EqFrequencies.formatHz(hz)}",
                value = gain,
                minValue = -12f,
                maxValue = 12f,
                step = 0.5f,
                defaultValue = 0f,
                valueFormatter = { v -> "${if (v > 0f) "+" else ""}${"%.1f".format(v)} dB" },
                minLabel = "-12.0 dB",
                maxLabel = "+12.0 dB",
                onValueChange = { onBandGainChange(index, it) },
                tag = "eq_band_slider_$index",
            )
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            containerColor = DeepSurface,
            title = { Text("Save Custom Equalizer Preset", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter a profile name or pick a quick TV label below:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        singleLine = true,
                        label = { Text("Preset Name") },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Late Night", "Theatre X", "Bass Lab").forEach { quick ->
                            TvActionButton(
                                label = quick,
                                onClick = { customName = quick },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TvActionButton(
                    label = "Save",
                    active = true,
                    onClick = {
                        onSaveCustomPreset(customName)
                        showSaveDialog = false
                    },
                    tag = "dialog_save_preset_confirm",
                )
            },
            dismissButton = {
                TvActionButton(
                    label = "Cancel",
                    onClick = { showSaveDialog = false },
                    tag = "dialog_save_preset_cancel",
                )
            },
        )
    }
}
