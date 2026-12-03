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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.BuiltInVideos
import com.example.model.VideoCatalogItem
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvFocusCard
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.MotionTvUiState

@Composable
fun LibraryScreen(
    state: MotionTvUiState,
    customUrlInput: String,
    onCustomUrlChange: (String) -> Unit,
    onPlayCustomUrl: (String) -> Unit,
    onOpenLocalVideo: () -> Unit,
    onSelectVideo: (VideoCatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Quick Launch Row: Local Video File + Motion Labs
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TvActionButton(
                    label = "Open Local Video",
                    icon = Icons.Default.FolderOpen,
                    active = false,
                    onClick = onOpenLocalVideo,
                    modifier = Modifier.weight(1f),
                    tag = "library_open_local",
                )
                TvActionButton(
                    label = "24fps Motion Lab",
                    icon = Icons.Default.Speed,
                    active = state.activeVideo.id == BuiltInVideos.CALIBRATION_24.id,
                    onClick = { onSelectVideo(BuiltInVideos.CALIBRATION_24) },
                    modifier = Modifier.weight(1f),
                    tag = "library_lab_24",
                )
                TvActionButton(
                    label = "30fps Motion Lab",
                    icon = Icons.Default.Speed,
                    active = state.activeVideo.id == BuiltInVideos.CALIBRATION_30.id,
                    onClick = { onSelectVideo(BuiltInVideos.CALIBRATION_30) },
                    modifier = Modifier.weight(1f),
                    tag = "library_lab_30",
                )
            }
        }

        // Network Stream URL Input (MP4 / MKV / HLS / DASH)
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
                Text(
                    text = "PLAY NETWORK VIDEO STREAM (MP4 / MKV / HLS .M3U8 / DASH .MPD)",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customUrlInput,
                        onValueChange = onCustomUrlChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = "https://example.com/movie.mp4 or .m3u8",
                                color = TextMuted,
                            )
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricBlue,
                            unfocusedBorderColor = SubtleBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = ElectricBlue,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    TvActionButton(
                        label = "Play URL",
                        icon = Icons.Default.Link,
                        active = true,
                        onClick = { onPlayCustomUrl(customUrlInput) },
                        tag = "library_play_url",
                    )
                }
            }
        }

        item {
            Text(
                text = "CURATED STREAMS & CALIBRATION SOURCES",
                style = MaterialTheme.typography.labelLarge,
                color = TextSecondary,
            )
        }

        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val columns = if (maxWidth >= 700.dp) 2 else 1
                val items = state.catalog
                val rows = items.chunked(columns)
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowItems.forEach { item ->
                                val isActive = item.id == state.activeVideo.id
                                TvFocusCard(
                                    onClick = { onSelectVideo(item) },
                                    selected = isActive,
                                    modifier = Modifier.weight(1f),
                                    tag = "video_card_${item.id}",
                                ) { isFocused ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = if (isActive) Icons.Default.PlayArrow else Icons.Default.Movie,
                                                    contentDescription = item.title,
                                                    tint = if (isFocused || isActive) ElectricBlue else NeonViolet,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(ElectricBlue.copy(alpha = 0.14f))
                                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                                ) {
                                                    Text(
                                                        text = item.badge,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isActive) ActiveGreen else ElectricBlue,
                                                    )
                                                }
                                            }
                                            if (isActive) {
                                                Text(
                                                    text = "PLAYING",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ActiveGreen,
                                                )
                                            }
                                        }
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = item.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextSecondary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            if (rowItems.size < columns) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
