package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.os.Bundle
import androidx.activity.ComponentActivity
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.model.NavDestination
import com.example.ui.components.RaissaTopBar
import com.example.ui.components.RemoteHintFooter
import com.example.ui.components.SideNavigationRail
import com.example.ui.components.SplashScreenOverlay
import com.example.ui.screens.AudioEnhancerScreen
import com.example.ui.screens.AudioInfoScreen
import com.example.ui.screens.BassBoosterScreen
import com.example.ui.screens.ChannelModesScreen
import com.example.ui.screens.EqualizerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PresetsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SuperEchoScreen
import com.example.ui.screens.Surround3DScreen
import com.example.ui.theme.CardHighlight
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RaissaEqualizerTheme
import com.example.ui.theme.TextPrimary
import com.example.viewmodel.RaissaViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        captureExternalSessionFromIntent(intent)
        setContent {
            RaissaEqualizerTheme {
                RaissaEqualizerApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureExternalSessionFromIntent(intent)
    }

    private fun captureExternalSessionFromIntent(intent: Intent?) {
        if (intent == null) return
        val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR)
        val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: callingPackage ?: "External App"
        val contentType = intent.getIntExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        if (sessionId > 0) {
            com.example.audio.SystemWideAudioSessionManager.openExternalSession(
                sessionId = sessionId,
                packageName = pkg,
                contentType = contentType,
            )
        }
    }
}

@Composable
fun RaissaEqualizerApp(
    viewModel: RaissaViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(NavDestination.HOME) }
    var showSplash by remember { mutableStateOf(true) }
    var hasRecordPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    LaunchedEffect(Unit) {
        delay(1300)
        showSplash = false
    }

    LaunchedEffect(hasRecordPermission) {
        if (hasRecordPermission) {
            viewModel.enableSystemVisualizer(true)
        }
    }

    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(2600)
            viewModel.clearStatusBanner()
        }
    }

    val openAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let { viewModel.selectLocalMedia(it) }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasRecordPermission = granted
        if (granted) {
            viewModel.enableSystemVisualizer(true)
        }
    }

    // Standard Android TV BACK button returns to Home from any secondary screen
    BackHandler(enabled = currentDestination != NavDestination.HOME && !showSplash) {
        currentDestination = NavDestination.HOME
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack),
    ) {
        Scaffold(
            containerColor = ObsidianBlack,
            topBar = {
                RaissaTopBar(
                    currentDestination = currentDestination,
                    engineEnabled = state.appSettings.audioEngineEnabled,
                    activePresetName = state.activePresetName,
                    onBackClick = if (currentDestination != NavDestination.HOME) {
                        { currentDestination = NavDestination.HOME }
                    } else null,
                    onToggleEngine = {
                        viewModel.updateAppSettings {
                            it.copy(audioEngineEnabled = !it.audioEngineEnabled)
                        }
                    },
                )
            },
            bottomBar = {
                RemoteHintFooter()
            },
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                val showSideRail = maxWidth >= 780.dp

                Row(modifier = Modifier.fillMaxSize()) {
                    if (showSideRail) {
                        SideNavigationRail(
                            currentDestination = currentDestination,
                            onSelectDestination = { currentDestination = it },
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        AnimatedContent(
                            targetState = currentDestination,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            },
                            label = "screen_transition",
                        ) { dest ->
                            when (dest) {
                                NavDestination.HOME -> HomeScreen(
                                    state = state,
                                    hasRecordAudioPermission = hasRecordPermission,
                                    onNavigate = { currentDestination = it },
                                    onTogglePlayback = { viewModel.togglePlayback() },
                                    onOpenLocalAudio = {
                                        openAudioLauncher.launch(arrayOf("audio/*", "video/*"))
                                    },
                                    onUseDemoAudio = { viewModel.selectBuiltInDemo() },
                                    onRequestVisualizerPermission = {
                                        recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    },
                                )
                                NavDestination.EQUALIZER -> EqualizerScreen(
                                    state = state,
                                    onSelectBandMode = viewModel::setBandMode,
                                    onBandGainChange = viewModel::setEqBandGain,
                                    onResetAllBands = viewModel::resetAllEqBands,
                                    onApplyPreset = viewModel::applyPreset,
                                    onSaveCustomPreset = viewModel::saveCustomPreset,
                                )
                                NavDestination.SURROUND_3D -> Surround3DScreen(
                                    surround = state.surround,
                                    onUpdate = viewModel::updateSurround,
                                    onSelectMode = viewModel::applySurroundMode,
                                    onReset = viewModel::resetSurround,
                                )
                                NavDestination.SUPER_ECHO -> SuperEchoScreen(
                                    echo = state.echo,
                                    onUpdate = viewModel::updateEcho,
                                    onApplyPreset = viewModel::applyEchoPreset,
                                )
                                NavDestination.CHANNEL_MODES -> ChannelModesScreen(
                                    config = state.channelConfig,
                                    hardwareReport = state.hardwareReport,
                                    onSelectMode = viewModel::selectChannelMode,
                                    onUpdate = viewModel::updateChannelConfig,
                                    onReset = viewModel::resetChannelConfig,
                                )
                                NavDestination.BASS_BOOSTER -> BassBoosterScreen(
                                    enhancer = state.enhancer,
                                    onUpdate = viewModel::updateEnhancer,
                                    onReset = viewModel::resetEnhancer,
                                )
                                NavDestination.AUDIO_ENHANCER -> AudioEnhancerScreen(
                                    enhancer = state.enhancer,
                                    onUpdate = viewModel::updateEnhancer,
                                    onReset = viewModel::resetEnhancer,
                                )
                                NavDestination.AUDIO_INFO -> AudioInfoScreen(
                                    state = state,
                                    onRefreshHardware = viewModel::refreshHardwareInfo,
                                    onOpenLocalAudio = {
                                        openAudioLauncher.launch(arrayOf("audio/*", "video/*"))
                                    },
                                )
                                NavDestination.PRESETS -> PresetsScreen(
                                    state = state,
                                    onApplyPreset = viewModel::applyPreset,
                                    onSaveCustomPreset = viewModel::saveCustomPreset,
                                    onDeleteCustomPreset = viewModel::deleteCustomPreset,
                                )
                                NavDestination.SETTINGS -> SettingsScreen(
                                    state = state,
                                    onUpdateSettings = viewModel::updateAppSettings,
                                    onApplyOutputProfile = viewModel::applyOutputProfile,
                                    onResetAllSettings = viewModel::resetAllSettings,
                                )
                            }
                        }

                        // Lightweight Toast / Status Banner
                        androidx.compose.animation.AnimatedVisibility(
                            visible = state.statusBanner != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp, start = 24.dp, end = 24.dp),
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

        SplashScreenOverlay(
            visible = showSplash,
            onDismiss = { showSplash = false },
        )
    }
}
