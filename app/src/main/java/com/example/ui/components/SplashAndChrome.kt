package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.filled.DisplaySettings
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.ui.theme.WarningAmber

fun iconForDestination(dest: NavDestination): ImageVector = when (dest) {
    NavDestination.PLAYER -> Icons.Default.PlayCircle
    NavDestination.LIBRARY -> Icons.Default.Movie
    NavDestination.MEMC_STUDIO -> Icons.Default.Tune
    NavDestination.DISPLAY_INFO -> Icons.Default.DisplaySettings
}

@Composable
fun MotionTopBar(
    currentDestination: NavDestination,
    memcEnabled: Boolean,
    targetFpsLabel: String,
    onBackClick: (() -> Unit)?,
    onToggleMemc: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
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
                    contentDescription = "MotionTV 120 Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.5.dp, ElectricBlue.copy(alpha = 0.65f), RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column {
                Text(
                    text = if (currentDestination == NavDestination.PLAYER) "MOTION TV 120" else currentDestination.title.uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = currentDestination.subtitle,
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
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(ElevatedCard)
                    .border(
                        1.dp,
                        if (memcEnabled) ElectricBlue.copy(alpha = 0.55f) else SubtleBorder,
                        RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (memcEnabled) ActiveGreen else WarningAmber),
                    )
                    Text(
                        text = if (memcEnabled) "MEMC: $targetFpsLabel" else "MEMC: OFF",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (memcEnabled) ElectricBlue else TextMuted,
                        maxLines = 1,
                    )
                }
            }

            TvActionButton(
                label = if (memcEnabled) "MEMC ON" else "MEMC OFF",
                active = memcEnabled,
                onClick = onToggleMemc,
                tag = "master_memc_toggle",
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
    Surface(
        color = DeepSurface,
        modifier = modifier
            .width(232.dp)
            .fillMaxHeight()
            .border(1.dp, SubtleBorder),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    text = "ANDROID TV PLAYER",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            items(NavDestination.entries) { dest ->
                val selected = dest == currentDestination
                TvFocusCard(
                    onClick = { onSelectDestination(dest) },
                    selected = selected,
                    tag = "nav_${dest.route}",
                ) { isFocused ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                        Text(
                            text = dest.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected || isFocused) TextPrimary else TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompactBottomNavBar(
    currentDestination: NavDestination,
    onSelectDestination: (NavDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(DeepSurface)
            .border(1.dp, SubtleBorder)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavDestination.entries.forEach { dest ->
            val selected = dest == currentDestination
            TvActionButton(
                label = dest.title.substringBefore(' '),
                icon = iconForDestination(dest),
                active = selected,
                onClick = { onSelectDestination(dest) },
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                tag = "bottom_nav_${dest.route}",
            )
        }
    }
}

@Composable
fun RemoteHintFooter(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(DeepSurface)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "REMOTE: ▲▼ FOCUS  •  ◀▶ SEEK / ADJUST  •  OK SELECT  •  BACK MENU",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "MOTION TV 120  •  GPU MEMC",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricBlue.copy(alpha = 0.85f),
            maxLines = 1,
        )
    }
}

@Composable
fun MotionSplashOverlay(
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
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            NeonViolet.copy(alpha = 0.25f),
                            ObsidianBlack,
                        ),
                    ),
                )
                .focusable()
                .clickable(onClick = onDismiss)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        onDismiss()
                        true
                    } else false
                }
                .testTag("splash_overlay"),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(32.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_raissa_logo_1796271717447),
                    contentDescription = "MotionTV 120 Emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(116.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .border(2.dp, ElectricBlue, RoundedCornerShape(24.dp)),
                )
                Text(
                    text = "MOTION TV 120",
                    style = MaterialTheme.typography.displayLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "REAL-TIME GPU MEMC VIDEO PLAYER UP TO 120 FPS",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricBlue,
                )
                Text(
                    text = "Optical-Flow Motion Estimation & Bidirectional Frame Synthesis",
                    style = MaterialTheme.typography.labelLarge,
                    color = DeepPurple,
                )
            }
        }
    }
}
