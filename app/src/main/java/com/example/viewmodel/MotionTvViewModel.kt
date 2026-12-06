package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.CrashDiagnostics
import com.example.data.MemcPreferencesStore
import com.example.data.SavedStreamEntry
import com.example.memc.DisplayRefreshRateHelper
import com.example.model.AudioEqualizerConfig
import com.example.model.AudioPreset
import com.example.model.BuiltInVideos
import com.example.model.DisplayRefreshReport
import com.example.model.MediaTrackOption
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.MemcTelemetry
import com.example.model.PlaybackSnapshot
import com.example.model.ScreenMode
import com.example.model.VideoAspectMode
import com.example.model.VideoCatalogItem
import com.example.model.VideoSourceType
import com.example.player.MotionVideoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LibraryFilter(val label: String) {
    ALL("All Videos"),
    MY_VIDEOS("My Files & Streams"),
    MOTION_LAB("Motion Lab"),
}

data class MotionTvUiState(
    val initialized: Boolean = false,
    val screenMode: ScreenMode = ScreenMode.BROWSER,
    val activeFilter: LibraryFilter = LibraryFilter.ALL,
    val searchQuery: String = "",
    val memcConfig: MemcConfig = MemcConfig(),
    val activeVideo: VideoCatalogItem = BuiltInVideos.STREAMS.first(),
    val catalog: List<VideoCatalogItem> = BuiltInVideos.STREAMS,
    val customStreamUrlInput: String = "",
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val telemetry: MemcTelemetry = MemcTelemetry(),
    val displayReport: DisplayRefreshReport = DisplayRefreshReport(),
    val statusBanner: String? = null,
    val lastCrashLog: String? = null,
    val audioConfig: AudioEqualizerConfig = AudioEqualizerConfig(),
)

class MotionTvViewModel(application: Application) : AndroidViewModel(application) {

    private val store = MemcPreferencesStore(application)
    val player = MotionVideoPlayer(application)

    private val _uiState = MutableStateFlow(
        MotionTvUiState(lastCrashLog = CrashDiagnostics.getLastCrashLog(application)),
    )
    val uiState: StateFlow<MotionTvUiState> = _uiState.asStateFlow()

    private var lastSavedResumeMs = 0L

    init {
        refreshDisplayReport()
        viewModelScope.launch {
            runCatching {
                val savedConfig = store.configFlow.first()
                val savedUrl = store.lastCustomUrlFlow.first()
                val resumeMap = store.resumePositionsFlow.first()
                val savedEntries = store.savedItemsFlow.first()

                val customItems = savedEntries.map { e ->
                    VideoCatalogItem(
                        id = "saved_${e.url.hashCode()}",
                        title = e.title,
                        subtitle = if (e.isLocal) "Local device video" else e.url,
                        url = e.url,
                        sourceType = if (e.isLocal) VideoSourceType.LOCAL_FILE else VideoSourceType.NETWORK_STREAM,
                        nominalFps = 24f,
                        badge = if (e.isLocal) "LOCAL" else "STREAM",
                        resumePositionMs = resumeMap[e.url] ?: 0L,
                    )
                }

                val mergedCatalog = (customItems + BuiltInVideos.STREAMS)
                    .distinctBy { it.url }
                    .map { item -> item.copy(resumePositionMs = resumeMap[item.url] ?: 0L) }

                val continueItem = mergedCatalog.firstOrNull { it.resumePositionMs > 2_000L } ?: mergedCatalog.first()

                _uiState.update {
                    it.copy(
                        initialized = true,
                        memcConfig = savedConfig,
                        customStreamUrlInput = savedUrl,
                        catalog = mergedCatalog,
                        activeVideo = continueItem,
                    )
                }
                player.updateMemcConfig(savedConfig)
            }.onFailure {
                _uiState.update { st -> st.copy(initialized = true) }
            }
        }
        viewModelScope.launch {
            store.audioConfigFlow.collect { ac ->
                _uiState.update { it.copy(audioConfig = ac) }
                player.updateAudioConfig(ac)
            }
        }
        viewModelScope.launch {
            player.playback.collect { pb ->
                _uiState.update { it.copy(playback = pb) }
                val active = _uiState.value.activeVideo
                if (pb.durationMs > 5_000L && kotlin.math.abs(pb.positionMs - lastSavedResumeMs) >= 5_000L) {
                    lastSavedResumeMs = pb.positionMs
                    persistResume(active.url, pb.positionMs)
                }
            }
        }
        viewModelScope.launch {
            player.telemetry.collect { tm ->
                _uiState.update { it.copy(telemetry = tm) }
            }
        }
    }

    fun setFilter(filter: LibraryFilter) {
        _uiState.update { it.copy(activeFilter = filter) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun openPlayerForVideo(item: VideoCatalogItem) {
        lastSavedResumeMs = item.resumePositionMs
        _uiState.update {
            it.copy(
                activeVideo = item,
                screenMode = ScreenMode.PLAYER,
            )
        }
        player.loadCatalogItem(item, item.resumePositionMs)
    }

    fun returnToBrowser() {
        val pb = _uiState.value.playback
        val active = _uiState.value.activeVideo
        if (pb.durationMs > 5_000L) {
            persistResume(active.url, pb.positionMs)
        }
        player.pausePlayback()
        _uiState.update { it.copy(screenMode = ScreenMode.BROWSER) }
    }

    fun playLocalVideoUri(uri: Uri) {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val title = resolveDisplayName(uri) ?: "Local Media"
        val url = uri.toString()
        val isAudio = isLikelyAudioFile(title, url)
        val item = VideoCatalogItem(
            id = "saved_${url.hashCode()}",
            title = title,
            subtitle = if (isAudio) "Local audio file" else "Local device video",
            url = url,
            sourceType = VideoSourceType.LOCAL_FILE,
            nominalFps = 24f,
            badge = if (isAudio) "AUDIO" else "LOCAL",
        )
        viewModelScope.launch {
            store.addSavedItem(SavedStreamEntry(url = url, title = title, isLocal = true))
        }
        _uiState.update {
            it.copy(catalog = listOf(item) + it.catalog.filterNot { x -> x.url == url })
        }
        openPlayerForVideo(item)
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
        val title = url.substringAfterLast('/').substringBefore('?').ifBlank { "Network Stream" }
        val item = VideoCatalogItem(
            id = "saved_${url.hashCode()}",
            title = title,
            subtitle = url,
            url = url,
            sourceType = VideoSourceType.NETWORK_STREAM,
            nominalFps = 24f,
            badge = "STREAM",
        )
        viewModelScope.launch {
            store.saveCustomUrl(url)
            store.addSavedItem(SavedStreamEntry(url = url, title = title, isLocal = false))
        }
        _uiState.update {
            it.copy(
                customStreamUrlInput = url,
                catalog = listOf(item) + it.catalog.filterNot { x -> x.url == url },
            )
        }
        openPlayerForVideo(item)
    }

    fun selectPreset(preset: MemcPreset) {
        val prev = _uiState.value.memcConfig
        val next = MemcConfig.forPreset(preset).copy(
            splitComparison = prev.splitComparison,
            autoSwitchRefreshRate = prev.autoSwitchRefreshRate,
            showTelemetryHud = prev.showTelemetryHud,
        )
        applyAndSaveConfig(next)
        setBanner("MEMC: ${preset.label}")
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
        setBanner("MEMC Target: ${targetFps.label}")
    }

    fun updateMemcConfig(transform: (MemcConfig) -> MemcConfig) {
        applyAndSaveConfig(transform(_uiState.value.memcConfig))
    }

    fun toggleSplitComparison() {
        val nextVal = !_uiState.value.memcConfig.splitComparison
        updateMemcConfig { it.copy(splitComparison = nextVal) }
        setBanner(if (nextVal) "Split A/B ON (Left: Raw | Right: MEMC)" else "Split A/B OFF")
    }

    fun resetMemcDefaults() {
        applyAndSaveConfig(MemcConfig.forPreset(MemcPreset.CINEMA_24_TO_120))
        setBanner("MEMC reset to Cinema 120 defaults")
    }

    fun selectAudioPreset(preset: AudioPreset) {
        val next = AudioEqualizerConfig(
            enabled = true,
            preset = preset,
            bandGains = preset.gains,
            bassBoostStrength = if (preset == AudioPreset.BASS_BOOSTER) 90 else 75,
            surroundStrength = if (preset == AudioPreset.CINEMA_SURROUND) 95 else 80,
            reverbPreset = if (preset == AudioPreset.CLASSICAL || preset == AudioPreset.CINEMA_SURROUND) 2 else 1,
        )
        applyAndSaveAudioConfig(next)
        setBanner("Audio EQ: ${preset.label}")
    }

    fun updateAudioConfig(transform: (AudioEqualizerConfig) -> AudioEqualizerConfig) {
        applyAndSaveAudioConfig(transform(_uiState.value.audioConfig))
    }

    fun resetAudioDefaults() {
        val def = AudioEqualizerConfig()
        applyAndSaveAudioConfig(def)
        setBanner("Audio EQ reset to Cinema Surround defaults")
    }

    fun resetAudioConfig() = resetAudioDefaults()

    private fun applyAndSaveAudioConfig(config: AudioEqualizerConfig) {
        _uiState.update { it.copy(audioConfig = config) }
        player.updateAudioConfig(config)
        viewModelScope.launch { store.saveAudioConfig(config) }
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun seekBy(deltaMs: Long) = player.seekBy(deltaMs)
    fun seekTo(posMs: Long) = player.seekTo(posMs)
    fun setPlaybackSpeed(speed: Float) = player.setPlaybackSpeed(speed)
    fun setAspectMode(mode: VideoAspectMode) = player.setAspectMode(mode)
    fun setPreferFfmpegDecoder(prefer: Boolean) {
        player.setPreferFfmpegDecoder(prefer)
        setBanner(if (prefer) "Decoder: Prefer FFmpeg Software" else "Decoder: Auto (HW + FFmpeg)")
    }
    fun selectAudioTrack(option: MediaTrackOption) = player.selectAudioTrack(option)
    fun selectSubtitleTrack(option: MediaTrackOption?) = player.selectSubtitleTrack(option)

    fun refreshDisplayReport() {
        val report = DisplayRefreshRateHelper.inspectDisplay(getApplication())
        _uiState.update { it.copy(displayReport = report) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    fun showInfoBanner(msg: String) {
        setBanner(msg)
    }

    fun dismissCrashLog() {
        CrashDiagnostics.clearLastCrashLog(getApplication())
        _uiState.update { it.copy(lastCrashLog = null) }
    }

    private fun setBanner(msg: String) {
        _uiState.update { it.copy(statusBanner = msg) }
    }

    private fun persistResume(url: String, posMs: Long) {
        _uiState.update { st ->
            st.copy(
                catalog = st.catalog.map { c ->
                    if (c.url == url) c.copy(resumePositionMs = posMs) else c
                },
                activeVideo = if (st.activeVideo.url == url) st.activeVideo.copy(resumePositionMs = posMs) else st.activeVideo,
            )
        }
        viewModelScope.launch { store.saveResumePosition(url, posMs) }
    }

    private fun applyAndSaveConfig(config: MemcConfig) {
        _uiState.update { it.copy(memcConfig = config) }
        player.updateMemcConfig(config)
        viewModelScope.launch { store.saveConfig(config) }
    }

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun isLikelyAudioFile(title: String, url: String): Boolean {
        val ext = (title.substringAfterLast('.', "") + " " + url.substringAfterLast('.', ""))
            .lowercase()
        val audioExts = listOf("mp3", "flac", "wav", "ogg", "opus", "aac", "ac3", "eac3", "dts", "m4a", "wma", "alac", "amr")
        return audioExts.any { e -> ext.contains(e) }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
    }
}
