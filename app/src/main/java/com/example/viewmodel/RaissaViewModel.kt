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
import com.example.model.BassAndEnhancerSettings
import com.example.model.BuiltInPresets
import com.example.model.ChannelConfigSettings
import com.example.model.EchoPreset
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.EqualizerPreset
import com.example.model.MediaSourceMetadata
import com.example.model.MultiAppAudioStatus
import com.example.model.NativeAudioEffectStatus
import com.example.model.OutputProfile
import com.example.model.SurroundMode
import com.example.model.SurroundSettings
import com.example.model.VirtualChannelMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RaissaUiState(
    val initialized: Boolean = false,
    val appSettings: AppSettings = AppSettings(),
    val bandMode: EqBandMode = EqBandMode.BAND_10,
    val activePresetName: String = "Normal",
    val bands31Db: List<Float> = BuiltInPresets.ALL.first().bands31Db,
    val customPresets: List<EqualizerPreset> = emptyList(),
    val surround: SurroundSettings = SurroundSettings(),
    val echo: EchoReverbSettings = EchoReverbSettings(),
    val channelConfig: ChannelConfigSettings = ChannelConfigSettings(),
    val enhancer: BassAndEnhancerSettings = BassAndEnhancerSettings(),
    val isPlaying: Boolean = false,
    val spectrumBins: List<Float> = List(24) { 0.04f },
    val visualizerLabel: String = "Engine Ready",
    val hardwareReport: AudioHardwareReport = AudioHardwareReport(),
    val sourceMetadata: MediaSourceMetadata = MediaSourceMetadata(),
    val effectStatus: NativeAudioEffectStatus = NativeAudioEffectStatus(),
    val globalEffectStatus: NativeAudioEffectStatus = NativeAudioEffectStatus(),
    val multiAppStatus: MultiAppAudioStatus = MultiAppAudioStatus(),
    val statusBanner: String? = null,
) {
    val activeBandFrequencies: List<Int>
        get() = EqFrequencies.frequenciesFor(bandMode)

    val activeBandGainsDb: List<Float>
        get() = EqFrequencies.resampleFrom31(bands31Db, bandMode)

    val allPresets: List<EqualizerPreset>
        get() = BuiltInPresets.ALL + customPresets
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
                    bandMode = saved.bandMode,
                    activePresetName = saved.activePresetName,
                    bands31Db = saved.bands31Db,
                    customPresets = saved.customPresets,
                    surround = saved.surround,
                    echo = saved.echo,
                    channelConfig = saved.channelConfig,
                    enhancer = saved.enhancer,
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

    fun togglePlayback() {
        player.togglePlayback()
    }

    fun selectLocalMedia(uri: Uri) {
        player.selectLocalMedia(uri)
        if (!_uiState.value.isPlaying) {
            player.start()
        }
    }

    fun selectBuiltInDemo() {
        player.selectBuiltInDemo()
    }

    fun enableSystemVisualizer(hasPermission: Boolean) {
        player.enableSystemVisualizer(hasPermission)
        if (hasPermission) {
            setStatusBanner("System Audio Visualizer enabled")
        }
    }

    // --- Equalizer ---
    fun setBandMode(mode: EqBandMode) {
        updateAndPersist { it.copy(bandMode = mode) }
    }

    fun setEqBandGain(bandIndex: Int, gainDb: Float) {
        val state = _uiState.value
        val currentMode = state.bandMode
        val currentResampled = state.activeBandGainsDb.toMutableList()
        if (bandIndex !in currentResampled.indices) return
        currentResampled[bandIndex] = ((gainDb * 2f).toInt() / 2f).coerceIn(-12f, 12f)
        val expanded31 = EqFrequencies.expandTo31(currentResampled, currentMode)
        updateAndPersist {
            it.copy(
                bands31Db = expanded31,
                activePresetName = "Custom",
            )
        }
    }

    fun resetEqBand(bandIndex: Int) {
        setEqBandGain(bandIndex, 0f)
    }

    fun resetAllEqBands() {
        updateAndPersist {
            it.copy(
                bands31Db = List(31) { 0f },
                activePresetName = "Flat",
            )
        }
        setStatusBanner("All equalizer bands reset to 0.0 dB")
    }

    fun applyPreset(preset: EqualizerPreset) {
        val nextEnhancer = when (preset.id) {
            "bass_boost" -> _uiState.value.enhancer.copy(bassBoostEnabled = true, bassBoost = 65f, deepBassEnhancement = 55f)
            "night_mode" -> _uiState.value.enhancer.copy(nightListeningMode = true, dialogueClarity = 55f)
            else -> _uiState.value.enhancer
        }
        updateAndPersist {
            it.copy(
                bands31Db = preset.bands31Db,
                activePresetName = preset.name,
                enhancer = nextEnhancer,
            )
        }
        setStatusBanner("Preset applied: ${preset.name}")
    }

    fun saveCustomPreset(name: String) {
        val clean = name.trim().take(28)
        if (clean.isBlank()) return
        val newPreset = EqualizerPreset(
            id = "custom_${System.currentTimeMillis()}",
            name = clean,
            description = "Custom ${_uiState.value.bandMode.label} profile",
            bands31Db = _uiState.value.bands31Db,
            isCustom = true,
        )
        updateAndPersist {
            val filtered = it.customPresets.filterNot { p -> p.name.equals(clean, ignoreCase = true) }
            it.copy(
                customPresets = filtered + newPreset,
                activePresetName = clean,
            )
        }
        setStatusBanner("Saved custom preset: $clean")
    }

    fun deleteCustomPreset(presetId: String) {
        updateAndPersist {
            it.copy(customPresets = it.customPresets.filterNot { p -> p.id == presetId })
        }
    }

    // --- 3D Surround ---
    fun updateSurround(transform: (SurroundSettings) -> SurroundSettings) {
        updateAndPersist { it.copy(surround = transform(it.surround)) }
    }

    fun applySurroundMode(mode: SurroundMode) {
        updateSurround { current ->
            when (mode) {
                SurroundMode.HEADPHONE -> current.copy(
                    enabled = true,
                    mode = mode,
                    virtual3dSurround = 70f,
                    spatialEnhancement = 65f,
                    wideStereo = 60f,
                    heightChannelSimulation = 45f,
                    surroundDepth = 55f,
                    surroundWidth = 72f,
                    spatialIntensity = 65f,
                )
                SurroundMode.HOME_THEATRE -> current.copy(
                    enabled = true,
                    mode = mode,
                    virtual3dSurround = 55f,
                    spatialEnhancement = 50f,
                    wideStereo = 48f,
                    frontRearSimulation = 25f,
                    sideSurroundSimulation = 50f,
                    heightChannelSimulation = 40f,
                    surroundDepth = 60f,
                    surroundWidth = 62f,
                    spatialIntensity = 55f,
                )
                SurroundMode.BALANCED -> SurroundSettings(enabled = true, mode = mode)
            }
        }
    }

    fun resetSurround() {
        updateAndPersist { it.copy(surround = SurroundSettings()) }
    }

    // --- Super Echo & Reverb ---
    fun updateEcho(transform: (EchoReverbSettings) -> EchoReverbSettings) {
        updateAndPersist { it.copy(echo = transform(it.echo)) }
    }

    fun applyEchoPreset(preset: EchoPreset) {
        val next = when (preset) {
            EchoPreset.OFF -> EchoReverbSettings(enabled = false, preset = EchoPreset.OFF)
            EchoPreset.SUPER_ECHO -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 80f, deepEcho = 40f, cinemaEcho = 30f,
                hallReverb = 25f, studioReverb = 15f, roomReverb = 10f,
                delayMs = 240f, echoFeedback = 48f, echoIntensity = 72f, reverbDepth = 45f, wetDryMix = 42f,
            )
            EchoPreset.DEEP_ECHO -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 45f, deepEcho = 85f, cinemaEcho = 40f,
                hallReverb = 40f, studioReverb = 10f, roomReverb = 15f,
                delayMs = 360f, echoFeedback = 58f, echoIntensity = 75f, reverbDepth = 60f, wetDryMix = 45f,
            )
            EchoPreset.CINEMA_ECHO -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 30f, deepEcho = 45f, cinemaEcho = 85f,
                hallReverb = 60f, studioReverb = 20f, roomReverb = 20f,
                delayMs = 195f, echoFeedback = 38f, echoIntensity = 60f, reverbDepth = 70f, wetDryMix = 36f,
            )
            EchoPreset.HALL_REVERB -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 15f, deepEcho = 20f, cinemaEcho = 35f,
                hallReverb = 85f, studioReverb = 25f, roomReverb = 20f,
                delayMs = 140f, echoFeedback = 32f, echoIntensity = 40f, reverbDepth = 80f, wetDryMix = 38f,
            )
            EchoPreset.STUDIO_REVERB -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 10f, deepEcho = 10f, cinemaEcho = 15f,
                hallReverb = 25f, studioReverb = 78f, roomReverb = 35f,
                delayMs = 85f, echoFeedback = 22f, echoIntensity = 30f, reverbDepth = 45f, wetDryMix = 24f,
            )
            EchoPreset.ROOM_REVERB -> EchoReverbSettings(
                enabled = true, preset = preset,
                superEcho = 5f, deepEcho = 5f, cinemaEcho = 10f,
                hallReverb = 15f, studioReverb = 30f, roomReverb = 75f,
                delayMs = 55f, echoFeedback = 18f, echoIntensity = 25f, reverbDepth = 35f, wetDryMix = 22f,
            )
            EchoPreset.CUSTOM -> _uiState.value.echo.copy(enabled = true, preset = EchoPreset.CUSTOM)
        }
        updateAndPersist { it.copy(echo = next) }
    }

    // --- Channel Modes ---
    fun updateChannelConfig(transform: (ChannelConfigSettings) -> ChannelConfigSettings) {
        updateAndPersist { it.copy(channelConfig = transform(it.channelConfig)) }
    }

    fun selectChannelMode(mode: VirtualChannelMode) {
        updateChannelConfig { it.copy(selectedMode = mode, virtualSpeakerSimulation = true) }
    }

    fun resetChannelConfig() {
        updateAndPersist { it.copy(channelConfig = ChannelConfigSettings()) }
    }

    // --- Bass Booster & Audio Enhancer ---
    fun updateEnhancer(transform: (BassAndEnhancerSettings) -> BassAndEnhancerSettings) {
        updateAndPersist { it.copy(enhancer = transform(it.enhancer)) }
    }

    fun resetEnhancer() {
        updateAndPersist { it.copy(enhancer = BassAndEnhancerSettings()) }
    }

    // --- App Settings ---
    fun updateAppSettings(transform: (AppSettings) -> AppSettings) {
        val prevEngine = _uiState.value.appSettings.audioEngineEnabled
        val prevSessionMode = _uiState.value.appSettings.attachToSystemSession
        updateAndPersist { it.copy(appSettings = transform(it.appSettings)) }
        val next = _uiState.value.appSettings
        if (next.audioEngineEnabled != prevEngine) {
            syncForegroundService(next.audioEngineEnabled)
        }
        if (next.attachToSystemSession != prevSessionMode) {
            player.refreshSessionAttachment()
        }
        refreshHardwareInfo()
    }

    fun applyOutputProfile(profile: OutputProfile) {
        updateAppSettings { it.copy(outputProfile = profile) }
        when (profile) {
            OutputProfile.HEADPHONE -> applySurroundMode(SurroundMode.HEADPHONE)
            OutputProfile.TV -> applySurroundMode(SurroundMode.HOME_THEATRE)
            OutputProfile.SPEAKER -> applySurroundMode(SurroundMode.BALANCED)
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
                    bandMode = fresh.bandMode,
                    activePresetName = fresh.activePresetName,
                    bands31Db = fresh.bands31Db,
                    customPresets = emptyList(),
                    surround = fresh.surround,
                    echo = fresh.echo,
                    channelConfig = fresh.channelConfig,
                    enhancer = fresh.enhancer,
                )
            }
            pushDspToAudioEngine()
            setStatusBanner("All Raissa Equalizer settings restored to factory defaults")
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
                    bandMode = s.bandMode,
                    activePresetName = s.activePresetName,
                    bands31Db = s.bands31Db,
                    customPresets = s.customPresets,
                    surround = s.surround,
                    echo = s.echo,
                    channelConfig = s.channelConfig,
                    enhancer = s.enhancer,
                ),
            )
        }
    }

    private fun pushDspToAudioEngine() {
        val s = _uiState.value
        player.updateDspParameters(
            appSettings = s.appSettings,
            bandMode = s.bandMode,
            bandGainsDb = s.activeBandGainsDb,
            surround = s.surround,
            echo = s.echo,
            channelConfig = s.channelConfig,
            enhancer = s.enhancer,
        )
        SystemWideAudioSessionManager.updateSettings(
            appSettings = s.appSettings,
            bandMode = s.bandMode,
            bandGainsDb = s.activeBandGainsDb,
            surround = s.surround,
            echo = s.echo,
            channelConfig = s.channelConfig,
            enhancer = s.enhancer,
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
