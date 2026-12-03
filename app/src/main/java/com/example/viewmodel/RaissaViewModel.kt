package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioDeviceInspector
import com.example.audio.AudioEngineService
import com.example.audio.RaissaAudioPlayer
import com.example.audio.SystemWideAudioSessionManager
import com.example.data.PersistedAudioState
import com.example.data.RaissaPreferencesStore
import com.example.model.AppSettings
import com.example.model.AudioHardwareReport
import com.example.model.DtxSurroundPreset
import com.example.model.MediaSourceMetadata
import com.example.model.MultiAppAudioStatus
import com.example.model.NativeAudioEffectStatus
import com.example.model.OutputProfile
import com.example.model.StereoWideningSettings
import com.example.model.StereoWideningTier
import com.example.model.SuperSurround91Settings
import com.example.model.VirtualizerMode
import com.example.model.VirtualizerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RaissaUiState(
    val initialized: Boolean = false,
    val appSettings: AppSettings = AppSettings(),
    val widening: StereoWideningSettings = StereoWideningSettings(),
    val virtualizer: VirtualizerSettings = VirtualizerSettings(),
    val surround91: SuperSurround91Settings = SuperSurround91Settings(),
    val isPlaying: Boolean = false,
    val spectrumBins: List<Float> = List(24) { 0.04f },
    val visualizerLabel: String = "Spatial Engine Ready",
    val hardwareReport: AudioHardwareReport = AudioHardwareReport(),
    val sourceMetadata: MediaSourceMetadata = MediaSourceMetadata(),
    val effectStatus: NativeAudioEffectStatus = NativeAudioEffectStatus(),
    val globalEffectStatus: NativeAudioEffectStatus = NativeAudioEffectStatus(),
    val multiAppStatus: MultiAppAudioStatus = MultiAppAudioStatus(),
    val statusBanner: String? = null,
) {
    val activeProfileSummary: String
        get() = buildString {
            append(if (widening.enabled) "Width: ${widening.tier.label}" else "Width: Off")
            append(" • ")
            append(if (surround91.enabled) "9.1 DTX" else "2.0")
        }
}

class RaissaViewModel(application: Application) : AndroidViewModel(application) {

    private val store = RaissaPreferencesStore(application)
    private val player = RaissaAudioPlayer(application)

    private val _uiState = MutableStateFlow(RaissaUiState())
    val uiState: StateFlow<RaissaUiState> = _uiState.asStateFlow()

    init {
        refreshHardwareInfo()
        viewModelScope.launch {
            val saved = store.fullStateFlow.first()
            _uiState.update {
                it.copy(
                    initialized = true,
                    appSettings = saved.appSettings,
                    widening = saved.widening,
                    virtualizer = saved.virtualizer,
                    surround91 = saved.surround91,
                )
            }
            pushDspToAudioEngine()
            if (saved.appSettings.audioEngineEnabled) {
                syncForegroundService(true)
            }
        }

        viewModelScope.launch {
            player.isPlaying.collect { playing ->
                _uiState.update { it.copy(isPlaying = playing) }
            }
        }
        viewModelScope.launch {
            player.spectrumBins.collect { bins ->
                _uiState.update { it.copy(spectrumBins = bins) }
            }
        }
        viewModelScope.launch {
            player.visualizerModeLabel.collect { lbl ->
                _uiState.update { it.copy(visualizerLabel = lbl) }
            }
        }
        viewModelScope.launch {
            player.sourceMetadata.collect { meta ->
                _uiState.update { it.copy(sourceMetadata = meta) }
            }
        }

        SystemWideAudioSessionManager.startMonitoring(application)

        viewModelScope.launch {
            player.effectStatus.collect { fx ->
                _uiState.update { it.copy(effectStatus = fx) }
            }
        }
        viewModelScope.launch {
            SystemWideAudioSessionManager.globalEffectStatus.collect { gfx ->
                _uiState.update { it.copy(globalEffectStatus = gfx) }
            }
        }
        viewModelScope.launch {
            SystemWideAudioSessionManager.multiAppStatus.collect { mas ->
                _uiState.update { it.copy(multiAppStatus = mas) }
            }
        }
    }

    fun refreshHardwareInfo() {
        val devId = _uiState.value.appSettings.selectedOutputDeviceId
        val report = AudioDeviceInspector.inspectHardware(getApplication(), devId)
        _uiState.update { it.copy(hardwareReport = report) }
    }

    fun togglePlayback() = player.togglePlayback()

    fun selectLocalMedia(uri: Uri) {
        player.selectLocalMedia(uri)
        if (!_uiState.value.isPlaying) player.start()
    }

    fun selectBuiltInDemo() = player.selectBuiltInDemo()

    fun enableSystemVisualizer(hasPermission: Boolean) {
        player.enableSystemVisualizer(hasPermission)
        if (hasPermission) setStatusBanner("System Audio Visualizer enabled")
    }

    // --- Stereo Widening (Lite / Pro / Pro Max) ---
    fun selectWideningTier(tier: StereoWideningTier) {
        val next = StereoWideningSettings.forTier(tier)
        updateAndPersist { it.copy(widening = next) }
        setStatusBanner("Stereo Widening: ${tier.label}")
    }

    fun updateWidening(transform: (StereoWideningSettings) -> StereoWideningSettings) {
        updateAndPersist { it.copy(widening = transform(it.widening)) }
    }

    // --- Virtualizers ---
    fun selectVirtualizerMode(mode: VirtualizerMode) {
        val next = when (mode) {
            VirtualizerMode.TV_SPATIAL -> VirtualizerSettings(
                enabled = true, mode = mode,
                virtualizerStrength = 65f, soundstageDepth = 55f, virtualSpeakerAngle = 0f, ambienceReflections = 35f,
            )
            VirtualizerMode.HEADPHONE_3D -> VirtualizerSettings(
                enabled = true, mode = mode,
                virtualizerStrength = 82f, soundstageDepth = 72f, virtualSpeakerAngle = 0f, ambienceReflections = 45f,
            )
            VirtualizerMode.CINEMA_STAGE -> VirtualizerSettings(
                enabled = true, mode = mode,
                virtualizerStrength = 75f, soundstageDepth = 85f, virtualSpeakerAngle = 0f, ambienceReflections = 58f,
            )
        }
        updateAndPersist { it.copy(virtualizer = next) }
        setStatusBanner("Virtualizer Mode: ${mode.label}")
    }

    fun updateVirtualizer(transform: (VirtualizerSettings) -> VirtualizerSettings) {
        updateAndPersist { it.copy(virtualizer = transform(it.virtualizer)) }
    }

    fun resetVirtualizer() {
        updateAndPersist { it.copy(virtualizer = VirtualizerSettings()) }
    }

    // --- Super Surround 9.1 (DTX 2.0 -> 9.1 Expansion) ---
    fun applyDtx91Preset(preset: DtxSurroundPreset) {
        val next = when (preset) {
            DtxSurroundPreset.DTX_CINEMA -> SuperSurround91Settings(
                enabled = true, preset = preset,
                upmixExpansion = 80f, surroundIntensity = 74f, heightElevation = 62f,
                centerDialogueAnchor = 58f, lfeSubWarmth = 52f, virtualRoomDistance = 3.0f,
            )
            DtxSurroundPreset.DTX_MUSIC -> SuperSurround91Settings(
                enabled = true, preset = preset,
                upmixExpansion = 68f, surroundIntensity = 60f, heightElevation = 50f,
                centerDialogueAnchor = 40f, lfeSubWarmth = 38f, virtualRoomDistance = 2.2f,
            )
            DtxSurroundPreset.DTX_GAMING -> SuperSurround91Settings(
                enabled = true, preset = preset,
                upmixExpansion = 88f, surroundIntensity = 85f, heightElevation = 76f,
                centerDialogueAnchor = 52f, lfeSubWarmth = 42f, virtualRoomDistance = 2.8f,
            )
        }
        updateAndPersist { it.copy(surround91 = next) }
        setStatusBanner("${preset.label} Activated (2.0 → 9.1)")
    }

    fun updateSurround91(transform: (SuperSurround91Settings) -> SuperSurround91Settings) {
        updateAndPersist { it.copy(surround91 = transform(it.surround91)) }
    }

    fun resetSurround91() {
        updateAndPersist { it.copy(surround91 = SuperSurround91Settings()) }
    }

    // --- App Settings ---
    fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        val prevEngine = _uiState.value.appSettings.audioEngineEnabled
        updateAndPersist { it.copy(appSettings = transform(it.appSettings)) }
        val next = _uiState.value.appSettings
        if (next.audioEngineEnabled != prevEngine) {
            syncForegroundService(next.audioEngineEnabled)
        }
        refreshHardwareInfo()
    }

    fun applyOutputProfile(profile: OutputProfile) {
        updateAppSettings { it.copy(outputProfile = profile) }
        when (profile) {
            OutputProfile.HEADPHONE -> selectVirtualizerMode(VirtualizerMode.HEADPHONE_3D)
            OutputProfile.TV -> selectVirtualizerMode(VirtualizerMode.TV_SPATIAL)
            OutputProfile.SPEAKER -> selectVirtualizerMode(VirtualizerMode.CINEMA_STAGE)
            OutputProfile.AUTO -> Unit
        }
        setStatusBanner("Output profile: ${profile.label}")
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            store.resetAll()
            val fresh = PersistedAudioState()
            _uiState.update {
                it.copy(
                    appSettings = fresh.appSettings,
                    widening = fresh.widening,
                    virtualizer = fresh.virtualizer,
                    surround91 = fresh.surround91,
                )
            }
            pushDspToAudioEngine()
            setStatusBanner("All spatial settings restored to defaults")
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun setStatusBanner(msg: String) {
        _uiState.update { it.copy(statusBanner = msg) }
    }

    private fun updateAndPersist(transform: (RaissaUiState) -> RaissaUiState) {
        _uiState.update(transform)
        pushDspToAudioEngine()
        val s = _uiState.value
        viewModelScope.launch {
            store.saveFullState(
                PersistedAudioState(
                    appSettings = s.appSettings,
                    widening = s.widening,
                    virtualizer = s.virtualizer,
                    surround91 = s.surround91,
                ),
            )
        }
    }

    private fun pushDspToAudioEngine() {
        val s = _uiState.value
        player.updateDspParameters(
            appSettings = s.appSettings,
            widening = s.widening,
            virtualizer = s.virtualizer,
            surround91 = s.surround91,
        )
        SystemWideAudioSessionManager.updateSettings(
            appSettings = s.appSettings,
            widening = s.widening,
            virtualizer = s.virtualizer,
            surround91 = s.surround91,
        )
    }

    private fun syncForegroundService(active: Boolean) {
        val app = getApplication<Application>()
        val intent = Intent(app, AudioEngineService::class.java).apply {
            action = if (active) AudioEngineService.ACTION_START else AudioEngineService.ACTION_STOP
        }
        runCatching {
            if (active && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.startForegroundService(intent)
            } else {
                app.startService(intent)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
    }
}
