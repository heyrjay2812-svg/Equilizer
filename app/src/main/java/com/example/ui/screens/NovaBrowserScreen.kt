package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.memc.MemcMath
import com.example.model.VideoCatalogItem
import com.example.model.VideoSourceType
import com.example.ui.components.TvActionButton
import com.example.ui.components.TvFocusCard
import com.example.ui.theme.ActiveGreen
import com.example.ui.theme.DeepPurple
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SubtleBorder
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.LibraryFilter
import com.example.viewmodel.MotionTvUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NovaBrowserScreen(
    state: MotionTvUiState,
    onSelectVideo: (VideoCatalogItem) -> Unit,
    onOpenLocalVideo: () -> Unit,
    onOpenStreamDialog: () -> Unit,
    onOpenMemcDialog: () -> Unit,
    onOpenAudioEqDialog: () -> Unit,
    onSelectFilter: (LibraryFilter) -> Unit,
    onSearchChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cfg = state.memcConfig
    val filteredVideos = state.catalog.filter { item ->
        val matchesTab = when (state.activeFilter) {
            LibraryFilter.ALL -> true
            LibraryFilter.MY_VIDEOS -> item.sourceType == VideoSourceType.LOCAL_FILE || item.sourceType == VideoSourceType.NETWORK_STREAM
            LibraryFilter.MOTION_LAB -> item.sourceType == VideoSourceType.CALIBRATION_24FPS || item.sourceType == VideoSourceType.CALIBRATION_30FPS
        }
        val matchesQuery = state.searchQuery.isBlank() ||
            item.title.contains(state.searchQuery, ignoreCase = true) ||
            item.subtitle.contains(state.searchQuery, ignoreCase = true)
        matchesTab && matchesQuery
    }

    val heroItem = state.activeVideo

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBlack),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Nova-style minimal Top Action Bar
        item {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding(),
            ) {
                val isWide = maxWidth >= 700.dp
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_raissa_logo_1796271717447),
                                contentDescription = "MotionTV 120 Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.5.dp, ElectricBlue.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                            )
                            Column {
                                Text(
                                    text = "MOTION TV 120",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "All Video & Audio Formats • MEMC up to 120 FPS",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                            }
                        }

                        if (isWide) {
                            BrowserActionButtons(
                                memcEnabled = cfg.enabled,
                                targetLabel = cfg.targetFps.label,
                                audioEqEnabled = state.audioConfig.enabled,
                                onOpenLocalVideo = onOpenLocalVideo,
                                onOpenStreamDialog = onOpenStreamDialog,
                                onOpenMemcDialog = onOpenMemcDialog,
                                onOpenAudioEqDialog = onOpenAudioEqDialog,
                            )
                        }
                    }

                    if (!isWide) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BrowserActionButtons(
                                memcEnabled = cfg.enabled,
                                targetLabel = cfg.targetFps.label,
                                audioEqEnabled = state.audioConfig.enabled,
                                onOpenLocalVideo = onOpenLocalVideo,
                                onOpenStreamDialog = onOpenStreamDialog,
                                onOpenMemcDialog = onOpenMemcDialog,
                                onOpenAudioEqDialog = onOpenAudioEqDialog,
                            )
                        }
                    }
                }
            }
        }

        // Featured / Continue Watching Hero Card
        item {
            TvFocusCard(
                onClick = { onSelectVideo(heroItem) },
                selected = false,
                tag = "nova_hero_card",
            ) { isFocused ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    ElectricBlue.copy(alpha = if (isFocused) 0.22f else 0.12f),
                                    NeonViolet.copy(alpha = 0.16f),
                                    ElevatedCard,
                                ),
                            ),
                        )
                        .padding(20.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TagBadge(
                                    text = if (heroItem.resumePositionMs > 2_000L) {
                                        "RESUME AT ${MemcMath.formatDurationMs(heroItem.resumePositionMs)}"
                                    } else {
                                        "FEATURED • ${heroItem.badge}"
                                    },
                                    color = ActiveGreen,
                                )
                                TagBadge(
                                    text = if (cfg.enabled) "MEMC ${cfg.targetFps.label}" else "MEMC OFF",
                                    color = ElectricBlue,
                                )
                            }
                            Text(
                                text = heroItem.title,
                                style = MaterialTheme.typography.headlineLarge,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = heroItem.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(16.dp))
                        TvActionButton(
                            label = if (heroItem.resumePositionMs > 2_000L) "Resume" else "Watch Now",
                            icon = Icons.Default.PlayArrow,
                            active = true,
                            onClick = { onSelectVideo(heroItem) },
                            tag = "hero_play_button",
                        )
                    }
                }
            }
        }

        // Category Filter Row + Search
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 720.dp
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LibraryFilter.entries.forEach { filter ->
                            TvActionButton(
                                label = filter.label,
                                active = state.activeFilter == filter,
                                onClick = { onSelectFilter(filter) },
                                tag = "filter_${filter.name}",
                            )
                        }
                        if (wide) {
                            Spacer(Modifier.weight(1f))
                            SearchBox(
                                query = state.searchQuery,
                                onQueryChange = onSearchChange,
                                modifier = Modifier.width(260.dp),
                            )
                        }
                    }
                    if (!wide) {
                        SearchBox(
                            query = state.searchQuery,
                            onQueryChange = onSearchChange,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // Nova Poster Grid
        item {
            if (filteredVideos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DeepSurface)
                        .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching videos. Open a local video or add a stream URL.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                    )
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val cols = when {
                        maxWidth >= 960.dp -> 3
                        maxWidth >= 560.dp -> 2
                        else -> 1
                    }
                    val rows = filteredVideos.chunked(cols)
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        rows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                rowItems.forEach { item ->
                                    NovaVideoPosterCard(
                                        item = item,
                                        memcLabel = if (cfg.enabled) cfg.targetFps.label else "Native",
                                        onClick = { onSelectVideo(item) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(cols - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserActionButtons(
    memcEnabled: Boolean,
    targetLabel: String,
    audioEqEnabled: Boolean,
    onOpenLocalVideo: () -> Unit,
    onOpenStreamDialog: () -> Unit,
    onOpenMemcDialog: () -> Unit,
    onOpenAudioEqDialog: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TvActionButton(
            label = "Open Media",
            icon = Icons.Default.FolderOpen,
            onClick = onOpenLocalVideo,
            tag = "browser_open_local",
        )
        TvActionButton(
            label = "Stream URL",
            icon = Icons.Default.Link,
            onClick = onOpenStreamDialog,
            tag = "browser_add_stream",
        )
        TvActionButton(
            label = if (memcEnabled) "MEMC: $targetLabel" else "MEMC: OFF",
            icon = Icons.Default.Tune,
            active = memcEnabled,
            onClick = onOpenMemcDialog,
            tag = "browser_memc_settings",
        )
        TvActionButton(
            label = "Audio EQ",
            icon = Icons.Default.Equalizer,
            active = audioEqEnabled,
            onClick = onOpenAudioEqDialog,
            tag = "browser_audio_eq",
        )
    }
}

@Composable
private fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        leadingIcon = {
            Icon(Icons.Default.Search, contentDescription = "Search videos", tint = TextMuted)
        },
        placeholder = { Text("Filter videos...", color = TextMuted) },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ElectricBlue,
            unfocusedBorderColor = SubtleBorder,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = ElectricBlue,
        ),
        modifier = modifier,
    )
}

@Composable
private fun NovaVideoPosterCard(
    item: VideoCatalogItem,
    memcLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TvFocusCard(
        onClick = onClick,
        selected = false,
        modifier = modifier,
        tag = "poster_card_${item.id}",
    ) { isFocused ->
        Column(modifier = Modifier.fillMaxWidth()) {
            // 16:9 Cinema Poster Thumbnail Area
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(DeepSurface),
            ) {
                val accentA = when (item.sourceType) {
                    VideoSourceType.LOCAL_FILE -> ActiveGreen
                    VideoSourceType.NETWORK_STREAM -> ElectricBlue
                    VideoSourceType.CALIBRATION_24FPS, VideoSourceType.CALIBRATION_30FPS -> NeonViolet
                }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                accentA.copy(alpha = 0.24f),
                                DeepPurple.copy(alpha = 0.14f),
                                ObsidianBlack,
                            ),
                        ),
                    )
                    drawCircle(
                        color = accentA.copy(alpha = if (isFocused) 0.28f else 0.16f),
                        radius = size.minDimension * 0.42f,
                        center = Offset(size.width * 0.78f, size.height * 0.35f),
                    )
                }

                Icon(
                    imageVector = when (item.sourceType) {
                        VideoSourceType.CALIBRATION_24FPS, VideoSourceType.CALIBRATION_30FPS -> Icons.Default.Speed
                        else -> Icons.Default.Movie
                    },
                    contentDescription = item.title,
                    tint = if (isFocused) ElectricBlue else TextSecondary.copy(alpha = 0.75f),
                    modifier = Modifier
                        .size(40.dp)
                        .align(Alignment.Center),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    TagBadge(text = item.badge, color = accentA)
                    TagBadge(text = memcLabel, color = ElectricBlue)
                }

                if (item.resumePositionMs > 2_000L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(ObsidianBlack.copy(alpha = 0.8f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Resume ${MemcMath.formatDurationMs(item.resumePositionMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = ActiveGreen,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TagBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(ObsidianBlack.copy(alpha = 0.78f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
        )
    }
}
