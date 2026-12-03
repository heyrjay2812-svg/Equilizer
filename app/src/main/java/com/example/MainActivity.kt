package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.NavDestination
import com.example.ui.components.CompactBottomNavBar
import com.example.ui.components.MotionSplashOverlay
import com.example.ui.components.MotionTopBar
import com.example.ui.components.RemoteHintFooter
import com.example.ui.components.SideNavigationRail
import com.example.ui.screens.DisplayInfoScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MemcStudioScreen
import com.example.ui.screens.PlayerScreen
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RaissaEqualizerTheme
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.MotionTvViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var incomingVideoUri by mutableStateOf<android.net.Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.action == Intent.ACTION_VIEW) {
            incomingVideoUri = intent.data
        }
        setContent {
            RaissaEqualizerTheme {
                MotionTvApp(incomingVideoUri = incomingVideoUri)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            incomingVideoUri = intent.data
        }
    }
}

@Composable
fun MotionTvApp(
    incomingVideoUri: android.net.Uri? = null,
    viewModel: MotionTvViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(NavDestination.PLAYER) }
    var immersiveMode by remember { mutableStateOf(false) }
    var showSplash by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        delay(1200)
        showSplash = false
    }

    LaunchedEffect(incomingVideoUri) {
        incomingVideoUri?.let { uri ->
            viewModel.playLocalVideoUri(uri)
            currentDestination = NavDestination.PLAYER
        }
    }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2500)
            viewModel.clearBanner()
        }
    }

    val openVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.playLocalVideoUri(uri)
            currentDestination = NavDestination.PLAYER
        }
    }

    BackHandler(enabled = (currentDestination != NavDestination.PLAYER || immersiveMode) && !showSplash) {
        if (immersiveMode) {
            immersiveMode = false
        } else {
            currentDestination = NavDestination.PLAYER
        }
    }

    val showChrome = !(immersiveMode && currentDestination == NavDestination.PLAYER)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideTvLayout = maxWidth >= 780.dp

            Scaffold(
                containerColor = ObsidianBlack,
                topBar = {
                    if (showChrome) {
                        MotionTopBar(
                            currentDestination = currentDestination,
                            memcEnabled = state.memcConfig.enabled,
                            targetFpsLabel = state.memcConfig.targetFps.label,
                            onBackClick = if (currentDestination != NavDestination.PLAYER) {
                                { currentDestination = NavDestination.PLAYER }
                            } else null,
                            onToggleMemc = {
                                val next = !state.memcConfig.enabled
                                viewModel.updateMemcConfig { cfg ->
                                    cfg.copy(
                                        enabled = next,
                                        preset = if (!next) MemcPreset.OFF else if (cfg.preset == MemcPreset.OFF) MemcPreset.CINEMA_24_TO_120 else cfg.preset,
                                        targetFps = if (next && cfg.targetFps == MemcTargetFps.SOURCE) MemcTargetFps.FPS_120 else cfg.targetFps,
                                    )
                                }
                            },
                        )
                    }
                },
                bottomBar = {
                    if (showChrome) {
                        if (isWideTvLayout) {
                            RemoteHintFooter()
                        } else {
                            CompactBottomNavBar(
                                currentDestination = currentDestination,
                                onSelectDestination = {
                                    immersiveMode = false
                                    currentDestination = it
                                },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (showChrome && isWideTvLayout) {
                        SideNavigationRail(
                            currentDestination = currentDestination,
                            onSelectDestination = {
                                immersiveMode = false
                                currentDestination = it
                            },
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        AnimatedContent(
                            targetState = currentDestination,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            },
                            label = "motion_tv_nav",
                        ) { dest ->
                            when (dest) {
                                NavDestination.PLAYER -> PlayerScreen(
                                    state = state,
                                    player = viewModel.player,
                                    immersiveMode = immersiveMode,
                                    onToggleImmersive = { immersiveMode = !immersiveMode },
                                    onOpenLibrary = {
                                        immersiveMode = false
                                        currentDestination = NavDestination.LIBRARY
                                    },
                                    onOpenMemcStudio = {
                                        immersiveMode = false
                                        currentDestination = NavDestination.MEMC_STUDIO
                                    },
                                    onSelectTargetFps = viewModel::selectTargetFps,
                                    onSelectPreset = viewModel::selectPreset,
                                    onUpdateMemcConfig = viewModel::updateMemcConfig,
                                    onToggleSplitCompare = viewModel::toggleSplitComparison,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSeekBy = viewModel::seekBy,
                                    onSeekTo = viewModel::seekTo,
                                )

                                NavDestination.LIBRARY -> LibraryScreen(
                                    state = state,
                                    customUrlInput = state.customStreamUrlInput,
                                    onCustomUrlChange = viewModel::updateCustomUrlInput,
                                    onPlayCustomUrl = { url ->
                                        viewModel.playCustomStreamUrl(url)
                                        currentDestination = NavDestination.PLAYER
                                    },
                                    onOpenLocalVideo = {
                                        openVideoLauncher.launch(arrayOf("video/*"))
                                    },
                                    onSelectVideo = { item ->
                                        viewModel.playCatalogItem(item)
                                        currentDestination = NavDestination.PLAYER
                                    },
                                )

                                NavDestination.MEMC_STUDIO -> MemcStudioScreen(
                                    state = state,
                                    onSelectPreset = viewModel::selectPreset,
                                    onSelectTargetFps = viewModel::selectTargetFps,
                                    onUpdateConfig = viewModel::updateMemcConfig,
                                    onResetDefaults = viewModel::resetMemcDefaults,
                                )

                                NavDestination.DISPLAY_INFO -> DisplayInfoScreen(
                                    state = state,
                                    onRefreshDisplayModes = viewModel::refreshDisplayReport,
                                )
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.statusBanner != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp, start = 24.dp, end = 24.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CardHighlight)
                                    .border(1.5.dp, ElectricBlue, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 18.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = state.statusBanner ?: "",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }

        MotionSplashOverlay(
            visible = showSplash,
            onDismiss = { showSplash = false },
        )
    }
}
