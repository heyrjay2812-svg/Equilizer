package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MemcPreferencesStore
import com.example.model.AudioEqualizerConfig
import com.example.model.AudioPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EqualizerUiState(
    val audioConfig: AudioEqualizerConfig = AudioEqualizerConfig(),
    val banner: String? = null,
)

class EqualizerViewModel(application: Application) : AndroidViewModel(application) {
    private val store = MemcPreferencesStore(application)

    private val _uiState = MutableStateFlow(EqualizerUiState())
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            store.audioConfigFlow.collect { ac ->
                _uiState.update { it.copy(audioConfig = ac) }
            }
        }
    }

    fun selectPreset(preset: AudioPreset) {
        val next = AudioEqualizerConfig(
            enabled = true,
            preset = preset,
            bandGains = preset.gains,
            bassBoostStrength = if (preset == AudioPreset.BASS_BOOSTER) 90 else 75,
            surroundStrength = if (preset == AudioPreset.CINEMA_SURROUND) 95 else 80,
            reverbPreset = if (preset == AudioPreset.CLASSICAL || preset == AudioPreset.CINEMA_SURROUND) 2 else 1,
        )
        applyAndSave(next)
        setBanner("Acoustic Preset: ${preset.label}")
    }

    fun updateConfig(transform: (AudioEqualizerConfig) -> AudioEqualizerConfig) {
        applyAndSave(transform(_uiState.value.audioConfig))
    }

    fun resetDefaults() {
        val def = AudioEqualizerConfig()
        applyAndSave(def)
        setBanner("Equalizer reset to Cinema Surround defaults")
    }

    private fun applyAndSave(config: AudioEqualizerConfig) {
        _uiState.update { it.copy(audioConfig = config) }
        viewModelScope.launch {
            store.saveAudioConfig(config)
        }
    }

    private fun setBanner(msg: String) {
        _uiState.update { it.copy(banner = msg) }
        viewModelScope.launch {
            kotlinx.coroutines.delay(2500L)
            _uiState.update { if (it.banner == msg) it.copy(banner = null) else it }
        }
    }
}
