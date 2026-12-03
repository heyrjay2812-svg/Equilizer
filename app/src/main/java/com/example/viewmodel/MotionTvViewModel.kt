package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.MemcPreferencesStore
import com.example.memc.DisplayRefreshRateHelper
import com.example.model.BuiltInVideos
import com.example.model.DisplayRefreshReport
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
import com.example.model.VideoCatalogItem
import com.example.model.VideoSourceType
import com.example.player.MotionVideoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MotionTvUiState(
    val initialized: Boolean = false,
    val memcConfig: MemcConfig = MemcConfig(),
    val activeVideo: VideoCatalogItem = BuiltInVideos.CALIBRATION_24,
    val catalog: List<VideoCatalogItem> = BuiltInVideos.STREAMS,
    val customStreamUrlInput: String = "",
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val telemetry: MemcTelemetry = MemcTelemetry(),
    val displayReport: DisplayRefreshReport = DisplayRefreshReport(),
    val statusBanner: String? = null,
)

class MotionTvViewModel(application: Application) : AndroidViewModel(application) {

    private val store = MemcPreferencesStore(application)
    val player = MotionVideoPlayer(application)

    private val _uiState = MutableStateFlow(MotionTvUiState())
    val uiState: StateFlow<MotionTvUiState> = _uiState.asStateFlow()

    init {
        refreshDisplayReport()
        viewModelScope.launch {
            val savedConfig = store.configFlow.first()
            val savedUrl = store.lastCustomUrlFlow.first()
            _uiState.update {
                it.copy(
                    initialized = true,
                    memcConfig = savedConfig,
                    customStreamUrlInput = savedUrl,
                )
            }
            player.updateMemcConfig(savedConfig)
        }
        viewModelScope.launch {
            player.playback.collect { pb ->
                _uiState.update { it.copy(playback = pb) }
            }
        }
        viewModelScope.launch {
            player.telemetry.collect { tm ->
                _uiState.update { it.copy(telemetry = tm) }
            }
        }
    }

    fun refreshDisplayReport() {
        val report = DisplayRefreshRateHelper.inspectDisplay(getApplication())
        _uiState.update { it.copy(displayReport = report) }
    }

    fun selectPreset(preset: MemcPreset) {
        val prev = _uiState.value.memcConfig
        val next = MemcConfig.forPreset(preset).copy(
            splitComparison = prev.splitComparison,
            autoSwitchRefreshRate = prev.autoSwitchRefreshRate,
            showTelemetryHud = prev.showTelemetryHud,
        )
        applyAndSaveConfig(next)
        setBanner("MEMC Preset: ${preset.label}")
    }

    fun selectTargetFps(targetFps: MemcTargetFps) {
        updateMemcConfig { cfg ->
            cfg.copy(
                enabled = targetFps != MemcTargetFps.SOURCE,
                targetFps = targetFps,
                preset = if (targetFps == MemcTargetFps.SOURCE) MemcPreset.OFF else MemcPreset.CUSTOM,
                deJudder = if (targetFps != MemcTargetFps.SOURCE && cfg.deJudder < 1f) 8.0f else cfg.deJudder,
            )
        }
        setBanner("Target Output: ${targetFps.label}")
    }

    fun updateMemcConfig(transform: (MemcConfig) -> MemcConfig) {
        val next = transform(_uiState.value.memcConfig)
        applyAndSaveConfig(next)
    }

    fun toggleSplitComparison() {
        val nextVal = !_uiState.value.memcConfig.splitComparison
        updateMemcConfig { it.copy(splitComparison = nextVal) }
        setBanner(if (nextVal) "Split Comparison ON (Left: Raw | Right: MEMC)" else "Split Comparison OFF")
    }

    fun resetMemcDefaults() {
        val fresh = MemcConfig.forPreset(MemcPreset.CINEMA_24_TO_120)
        applyAndSaveConfig(fresh)
        setBanner("MEMC restored to Cinema 24→120 FPS defaults")
    }

    fun playCatalogItem(item: VideoCatalogItem) {
        _uiState.update { it.copy(activeVideo = item) }
        player.loadCatalogItem(item)
        setBanner("Playing: ${item.title}")
    }

    fun playLocalVideoUri(uri: Uri, displayName: String? = null) {
        val title = displayName ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Local Video File"
        val item = VideoCatalogItem(
            id = "local_${uri.hashCode()}",
            title = title,
            subtitle = "Local device video via Storage Access Framework",
            url = uri.toString(),
            sourceType = VideoSourceType.LOCAL_FILE,
            nominalFps = 24f,
            badge = "LOCAL VIDEO",
        )
        _uiState.update {
            it.copy(
                activeVideo = item,
                catalog = listOf(item) + it.catalog.filterNot { existing -> existing.id == item.id },
            )
        }
        player.loadCatalogItem(item)
        setBanner("Loaded local video: $title")
    }

    fun updateCustomUrlInput(value: String) {
        _uiState.update { it.copy(customStreamUrlInput = value) }
    }

    fun playCustomStreamUrl(rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isBlank()) {
            setBanner("Enter a valid MP4, MKV, HLS (.m3u8), or DASH (.mpd) URL")
            return
        }
        viewModelScope.launch { store.saveCustomUrl(url) }
        val item = VideoCatalogItem(
            id = "stream_${url.hashCode()}",
            title = url.substringAfterLast('/').substringBefore('?').ifBlank { "Network Video Stream" },
            subtitle = url,
            url = url,
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "STREAM",
        )
        _uiState.update {
            it.copy(
                activeVideo = item,
                customStreamUrlInput = url,
                catalog = listOf(item) + it.catalog.filterNot { existing -> existing.id == item.id },
            )
        }
        player.loadCatalogItem(item)
        setBanner("Streaming URL with GPU MEMC")
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun seekBy(deltaMs: Long) = player.seekBy(deltaMs)
    fun seekTo(posMs: Long) = player.seekTo(posMs)
    fun setPlaybackSpeed(speed: Float) = player.setPlaybackSpeed(speed)

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun setBanner(msg: String) {
        _uiState.update { it.copy(statusBanner = msg) }
    }

    private fun applyAndSaveConfig(config: MemcConfig) {
        _uiState.update { it.copy(memcConfig = config) }
        player.updateMemcConfig(config)
        viewModelScope.launch { store.saveConfig(config) }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
    }
}
