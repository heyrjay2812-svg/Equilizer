package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SpatialAudioOff
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.NavDestination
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
import kotlin.math.max

fun iconForDestination(dest: NavDestination): ImageVector = when (dest) {
    NavDestination.HOME -> Icons.Default.Home
    NavDestination.STEREO_WIDENING -> Icons.Default.SpatialAudioOff
    NavDestination.VIRTUALIZER -> Icons.Default.Headphones
    NavDestination.SUPER_SURROUND_91 -> Icons.Default.SurroundSound
    NavDestination.SETTINGS -> Icons.Default.Settings
}

@Composable
fun SpectrumVisualizerPanel(
    bins: List<Float>,
    statusLabel: String,
    engineEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val peakCaps = remember { mutableStateListOf<Float>().apply { repeat(24) { add(0.05f) } } }

    LaunchedEffect(bins) {
        for (i in 0 until minOf(bins.size, peakCaps.size)) {
            val v = bins[i]
            if (v >= peakCaps[i]) {
                peakCaps[i] = v
            } else {
                peakCaps[i] = max(v, peakCaps[i] - 0.025f)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E1324), ObsidianBlack),
                ),
            )
            .border(1.dp, SubtleBorder, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (engineEnabled) ElectricBlue else TextMuted),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "LIVE SPATIAL SPECTRUM",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue,
                )
            }
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(12.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp),
        ) {
            val count = bins.size.coerceAtLeast(1)
            val gap = 6.dp.toPx()
            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4f)
            val gradient = Brush.verticalGradient(
                colors = listOf(ElectricBlue, NeonViolet, DeepPurple.copy(alpha = 0.7f)),
            )

            for (g in 1..3) {
                val gy = size.height * (g / 4f)
                drawLine(
                    color = SubtleBorder.copy(alpha = 0.45f),
                    start = Offset(0f, gy),
                    end = Offset(size.width, gy),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            for (i in 0 until count) {
                val x = i * (barW + gap)
                val level = if (engineEnabled) bins[i].coerceIn(0.03f, 1f) else 0.04f
                val barH = size.height * level
                drawRoundRect(
                    brush = gradient,
                    topLeft = Offset(x, size.height - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                )

                val capLevel = if (engineEnabled) peakCaps.getOrElse(i) { level }.coerceIn(0.04f, 1f) else 0.04f
                val capY = (size.height - size.height * capLevel - 3.dp.toPx()).coerceAtLeast(0f)
                drawRoundRect(
                    color = ElectricBlue,
                    topLeft = Offset(x, capY),
                    size = Size(barW, 2.5.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
            }
        }
    }
}

@Composable
fun RaissaTopBar(
    currentDestination: NavDestination,
    engineEnabled: Boolean,
    activeProfileSummary: String,
    onBackClick: (() -> Unit)?,
    onToggleEngine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            if (onBackClick != null) {
                TvActionButton(
                    label = "Back",
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    onClick = onBackClick,
                    tag = "top_back_button",
                )
                Spacer(Modifier.width(14.dp))
            } else {
                Image(
                    painter = painterResource(id = R.drawable.img_raissa_logo_1796271717447),
                    contentDescription = "Raissa Equalizer Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column {
                Text(
                    text = if (currentDestination == NavDestination.HOME) "RAISSA EQUALIZER" else currentDestination.title.uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (currentDestination == NavDestination.HOME) {
                        "Stereo Widening • Virtualizer • 2.0 → 9.1 DTX Spatializer"
                    } else {
                        currentDestination.subtitle
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElevatedCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, SubtleBorder),
            ) {
                Text(
                    text = activeProfileSummary,
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonViolet,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
            TvActionButton(
                label = if (engineEnabled) "DSP ON" else "DSP OFF",
                onClick = onToggleEngine,
                active = engineEnabled,
                tag = "top_engine_toggle",
            )
        }
    }
}

@Composable
fun SideNavigationRail(
    currentDestination: NavDestination,
    onSelectDestination: (NavDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier
            .width(240.dp)
            .fillMaxHeight()
            .background(DeepSurface)
            .border(1.dp, SubtleBorder)
            .padding(vertical = 12.dp, horizontal = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(NavDestination.entries) { dest ->
            val selected = dest == currentDestination
            TvFocusCard(
                onClick = { onSelectDestination(dest) },
                selected = selected,
                tag = "rail_${dest.route}",
            ) { isFocused ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = iconForDestination(dest),
                        contentDescription = dest.title,
                        tint = when {
                            isFocused -> ElectricBlue
                            selected -> NeonViolet
                            else -> TextSecondary
                        },
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = dest.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected || isFocused) TextPrimary else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun RemoteHintFooter(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(DeepSurface.copy(alpha = 0.95f))
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "REMOTE:  ▲▼ Move   ◄► Adjust Slider (Hold = Fast)   OK Select / Reset   BACK Return",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "RAISSA EQUALIZER • 9.1 DTX",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricBlue.copy(alpha = 0.7f),
        )
    }
}

@Composable
fun SplashScreenOverlay(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBlack)
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp) {
                        onDismiss()
                        true
                    } else false
                }
                .clickable { onDismiss() }
                .testTag("splash_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(id = R.drawable.img_raissa_logo_1796271717447),
                    contentDescription = "Raissa Equalizer Emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(164.dp)
                        .clip(RoundedCornerShape(32.dp))
                        .border(2.dp, ElectricBlue.copy(alpha = 0.75f), RoundedCornerShape(32.dp)),
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "RAISSA EQUALIZER",
                    style = MaterialTheme.typography.displayMedium,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Developed by RAISSA RAJ PARWAR",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlue,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Stereo Widening Lite / Pro / Pro Max • Virtualizer • 2.0 → 9.1 Super Surround",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}
