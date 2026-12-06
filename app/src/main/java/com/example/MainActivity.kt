package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import com.example.model.ScreenMode
import com.example.ui.components.AddStreamUrlDialog
import com.example.ui.components.MemcSettingsDialog
import com.example.ui.components.MotionSplashOverlay
import com.example.ui.components.RemoteHintFooter
import com.example.ui.screens.NovaBrowserScreen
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
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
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

    var showSplash by remember { mutableStateOf(true) }
    var showBrowserMemcDialog by remember { mutableStateOf(false) }
    var showAddStreamDialog by remember { mutableStateOf(false) }
    var showAudioEqDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(1100)
        showSplash = false
    }

    LaunchedEffect(incomingVideoUri) {
        incomingVideoUri?.let { uri ->
            viewModel.playLocalVideoUri(uri)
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
        }
    }

    val fallbackGetContentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            viewModel.playLocalVideoUri(uri)
        }
    }

    BackHandler(enabled = state.screenMode == ScreenMode.PLAYER && !showSplash) {
        viewModel.returnToBrowser()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack),
    ) {
        AnimatedContent(
            targetState = state.screenMode,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "nova_screen_mode",
        ) { mode ->
            when (mode) {
                ScreenMode.BROWSER -> Column(modifier = Modifier.fillMaxSize()) {
                    NovaBrowserScreen(
                        state = state,
                        onSelectVideo = viewModel::openPlayerForVideo,
                        onOpenLocalVideo = {
                            runCatching {
                                openVideoLauncher.launch(arrayOf("*/*"))
                            }.onFailure {
                                runCatching {
                                    fallbackGetContentLauncher.launch("video/*")
                                }.onFailure {
                                    viewModel.showInfoBanner("No system file picker on this TV. Use Stream URL or open media from a File Manager app.")
                                }
                            }
                        },
                        onOpenStreamDialog = { showAddStreamDialog = true },
                        onOpenMemcDialog = { showBrowserMemcDialog = true },
                        onOpenAudioEqDialog = { showAudioEqDialog = true },
                        onSelectFilter = viewModel::setFilter,
                        onSearchChange = viewModel::setSearchQuery,
                        modifier = Modifier.weight(1f),
                    )
                    RemoteHintFooter()
                }

                ScreenMode.PLAYER -> PlayerScreen(
                    state = state,
                    player = viewModel.player,
                    onBackToBrowser = viewModel::returnToBrowser,
                    onSelectTargetFps = viewModel::selectTargetFps,
                    onSelectPreset = viewModel::selectPreset,
                    onUpdateMemcConfig = viewModel::updateMemcConfig,
                    onResetMemcDefaults = viewModel::resetMemcDefaults,
                    onToggleSplitCompare = viewModel::toggleSplitComparison,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onSeekBy = viewModel::seekBy,
                    onSeekTo = viewModel::seekTo,
                    onSetAspectMode = viewModel::setAspectMode,
                    onSetPlaybackSpeed = viewModel::setPlaybackSpeed,
                    onSelectPreferFfmpeg = viewModel::setPreferFfmpegDecoder,
                    onSelectAudioTrack = viewModel::selectAudioTrack,
                    onSelectSubtitleTrack = viewModel::selectSubtitleTrack,
                    onOpenAudioEqDialog = { showAudioEqDialog = true },
                )
            }
        }

        if (showBrowserMemcDialog && state.screenMode == ScreenMode.BROWSER) {
            MemcSettingsDialog(
                config = state.memcConfig,
                telemetry = state.telemetry,
                displayReport = state.displayReport,
                onSelectPreset = viewModel::selectPreset,
                onSelectTargetFps = viewModel::selectTargetFps,
                onUpdateConfig = viewModel::updateMemcConfig,
                onResetDefaults = viewModel::resetMemcDefaults,
                onDismiss = { showBrowserMemcDialog = false },
            )
        }

        if (showAddStreamDialog && state.screenMode == ScreenMode.BROWSER) {
            AddStreamUrlDialog(
                urlInput = state.customStreamUrlInput,
                onUrlChange = viewModel::updateCustomUrlInput,
                onPlayUrl = { url ->
                    showAddStreamDialog = false
                    viewModel.playCustomStreamUrl(url)
                },
                onDismiss = { showAddStreamDialog = false },
            )
        }

        if (showAudioEqDialog) {
            com.example.ui.components.AudioEqualizerDialog(
                config = state.audioConfig,
                onSelectPreset = viewModel::selectAudioPreset,
                onUpdateConfig = viewModel::updateAudioConfig,
                onResetDefaults = viewModel::resetAudioConfig,
                onDismiss = { showAudioEqDialog = false },
            )
        }

        AnimatedVisibility(
            visible = state.statusBanner != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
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

        val crashLog = state.lastCrashLog
        if (crashLog != null && !showSplash && state.screenMode == ScreenMode.BROWSER) {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            androidx.compose.ui.window.Dialog(onDismissRequest = viewModel::dismissCrashLog) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(com.example.ui.theme.DeepSurface)
                        .border(1.5.dp, com.example.ui.theme.PeakRed, RoundedCornerShape(16.dp))
                        .padding(18.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "PREVIOUS SESSION DIAGNOSTIC",
                        style = MaterialTheme.typography.titleLarge,
                        color = com.example.ui.theme.PeakRed,
                    )
                    Text(
                        text = crashLog.take(700),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                    )
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        com.example.ui.components.TvActionButton(
                            label = "Copy",
                            onClick = {
                                clipboard.setText(androidx.compose.ui.text.AnnotatedString(crashLog))
                                viewModel.showInfoBanner("Diagnostic trace copied")
                            },
                            modifier = Modifier.weight(1f),
                            tag = "crash_diag_copy",
                        )
                        com.example.ui.components.TvActionButton(
                            label = "Dismiss",
                            active = true,
                            onClick = viewModel::dismissCrashLog,
                            modifier = Modifier.weight(1f),
                            tag = "crash_diag_dismiss",
                        )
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
