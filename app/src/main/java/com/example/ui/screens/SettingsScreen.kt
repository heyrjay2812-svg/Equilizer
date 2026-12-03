package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppSettings
import com.example.model.OutputProfile
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvSlider
import com.example.ui.components.TvSwitchRow
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.RaissaUiState

@Composable
fun SettingsScreen(
    state: RaissaUiState,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onApplyOutputProfile: (OutputProfile) -> Unit,
    onResetAllSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = state.appSettings
    var showResetConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TvSwitchRow(
                title = "Spatial Audio Engine ON / OFF",
                subtitle = "Master switch for Stereo Widening, Virtualizer & 9.1 Super Surround",
                checked = settings.audioEngineEnabled,
                onCheckedChange = { en -> onUpdateSettings { it.copy(audioEngineEnabled = en) } },
                icon = Icons.Default.PowerSettingsNew,
                tag = "settings_engine_switch",
            )
        }

        item {
            TvSwitchRow(
                title = "System-Wide Multi-App Mode (YouTube, Streaming & Players)",
                subtitle = "Applies spatial effects to Global Mix (Session 0) + captured app sessions where device Audio HAL allows",
                checked = settings.attachToSystemSession,
                onCheckedChange = { sys -> onUpdateSettings { it.copy(attachToSystemSession = sys) } },
                icon = Icons.Default.Speaker,
                tag = "settings_session0_switch",
            )
        }

        item {
            TvSwitchRow(
                title = "Auto Start on Boot",
                subtitle = "Launch background spatial engine automatically when Android TV/phone boots",
                checked = settings.autoStartOnBoot,
                onCheckedChange = { auto -> onUpdateSettings { it.copy(autoStartOnBoot = auto) } },
                icon = Icons.Default.RocketLaunch,
                tag = "settings_autostart_switch",
            )
        }

        item {
            TvSlider(
                title = "Master Spatial Intensity",
                subtitle = "Scales Stereo Widening, Virtualizer, and 9.1 DTX expansion globally",
                value = settings.masterSpatialIntensity,
                minValue = 0f, maxValue = 100f, step = 2f, defaultValue = 100f,
                valueFormatter = { "${it.toInt()}%" },
                minLabel = "0% Bypass", maxLabel = "100% Full",
                onValueChange = { v -> onUpdateSettings { it.copy(masterSpatialIntensity = v) } },
                tag = "slider_master_intensity",
            )
        }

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
                Text("OUTPUT MODE (TV / HEADPHONE / SPEAKER)", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutputProfile.entries.forEach { profile ->
                        TvActionButton(
                            label = profile.label,
                            onClick = { onApplyOutputProfile(profile) },
                            active = settings.outputProfile == profile,
                            modifier = Modifier.weight(1f),
                            tag = "settings_output_${profile.name}",
                        )
                    }
                }
            }
        }

        if (state.hardwareReport.connectedDevices.isNotEmpty()) {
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
                    Text("AUDIO OUTPUT DEVICE ROUTE", style = MaterialTheme.typography.labelLarge, color = ElectricBlue)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            TvActionButton(
                                label = "System Default",
                                onClick = { onUpdateSettings { it.copy(selectedOutputDeviceId = null) } },
                                active = settings.selectedOutputDeviceId == null,
                                tag = "settings_device_default",
                            )
                        }
                        items(state.hardwareReport.connectedDevices, key = { it.id }) { dev ->
                            TvActionButton(
                                label = "${dev.name} (${dev.typeLabel})",
                                onClick = { onUpdateSettings { it.copy(selectedOutputDeviceId = dev.id) } },
                                active = settings.selectedOutputDeviceId == dev.id,
                                tag = "settings_device_${dev.id}",
                            )
                        }
                    }
                }
            }
        }

        item {
            TvActionButton(
                label = "Reset All Spatial Settings",
                icon = Icons.Default.RestartAlt,
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                tag = "settings_reset_all",
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(ElevatedCard)
                    .border(1.5.dp, ElectricBlue.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_raissa_logo_1796271717447),
                    contentDescription = "Raissa Equalizer Application Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .border(1.5.dp, NeonViolet, RoundedCornerShape(18.dp)),
                )
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "ABOUT APPLICATION",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricBlue,
                    )
                    Text(
                        text = "RAISSA EQUALIZER",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary,
                    )
                    Text(
                        text = "Developer: RAISSA RAJ PARWAR",
                        style = MaterialTheme.typography.titleMedium,
                        color = NeonViolet,
                    )
                    Text(
                        text = "Version: 1.0  •  Android TV, Google TV & Mobile",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Text(
                        text = "Stereo Widening (Lite / Pro / Pro Max) • Virtualizers • 2.0 → 9.1 Super Surround",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = ElevatedCard,
            title = { Text("Reset All Spatial Settings?", color = TextPrimary) },
            text = {
                Text(
                    text = "This restores Stereo Widening, Virtualizer, Super Surround 9.1, and app settings to defaults.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                TvActionButton(
                    label = "Confirm Reset",
                    active = true,
                    onClick = {
                        onResetAllSettings()
                        showResetConfirm = false
                    },
                    tag = "dialog_confirm_reset",
                )
            },
            dismissButton = {
                TvActionButton(
                    label = "Cancel",
                    onClick = { showResetConfirm = false },
                    tag = "dialog_cancel_reset",
                )
            },
        )
    }
}
