package com.example.audio

import android.content.Context
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.ChannelConfigSettings
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.ExternalAudioSessionInfo
import com.example.model.MultiAppAudioStatus
import com.example.model.NativeAudioEffectStatus
import com.example.model.SurroundSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates system-wide & multi-app audio enhancement across Android TV and mobile apps:
 * 1. Maintains Global Output Mix (Session 0) effects when enabled & permitted by device Audio HAL.
 * 2. Captures individual third-party app audio sessions via ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
 *    and ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL.
 * 3. Monitors active external media playback via AudioManager.AudioPlaybackCallback (API 26+) to
 *    re-bind and synchronize effects automatically when apps like YouTube or video players start.
 */
object SystemWideAudioSessionManager {

    private var globalController: AndroidAudioEffectController? = null
    private val externalControllers = ConcurrentHashMap<Int, Pair<ExternalAudioSessionInfo, AndroidAudioEffectController>>()

    private var latestAppSettings = AppSettings()
    private var latestBandMode = EqBandMode.BAND_10
    private var latestBandGains = List(10) { 0f }
    private var latestSurround = SurroundSettings()
    private var latestEcho = EchoReverbSettings()
    private var latestChannelConfig = ChannelConfigSettings()
    private var latestEnhancer = BassAndEnhancerSettings()

    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var activePlaybackCount: Int = 0

    private val _multiAppStatus = MutableStateFlow(MultiAppAudioStatus())
    val multiAppStatus: StateFlow<MultiAppAudioStatus> = _multiAppStatus.asStateFlow()

    private val _globalEffectStatus = MutableStateFlow(NativeAudioEffectStatus())
    val globalEffectStatus: StateFlow<NativeAudioEffectStatus> = _globalEffectStatus.asStateFlow()

    @Synchronized
    fun startMonitoring(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && playbackCallback == null) {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cb = object : AudioManager.AudioPlaybackCallback() {
                override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                    activePlaybackCount = configs?.size ?: 0
                    if (activePlaybackCount > 0 && latestAppSettings.audioEngineEnabled) {
                        ensureGlobalSessionAttached()
                        applyToAllSessions()
                    }
                    publishStatus()
                }
            }
            runCatching {
                am.registerAudioPlaybackCallback(cb, Handler(Looper.getMainLooper()))
                playbackCallback = cb
                activePlaybackCount = am.activePlaybackConfigurations.size
            }
        }
        ensureGlobalSessionAttached()
        applyToAllSessions()
        publishStatus()
    }

    @Synchronized
    fun stopMonitoring(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            playbackCallback?.let { cb ->
                val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                runCatching { am.unregisterAudioPlaybackCallback(cb) }
            }
            playbackCallback = null
        }
        releaseAll()
    }

    @Synchronized
    fun updateSettings(
        appSettings: AppSettings,
        bandMode: EqBandMode,
        bandGainsDb: List<Float>,
        surround: SurroundSettings,
        echo: EchoReverbSettings,
        channelConfig: ChannelConfigSettings,
        enhancer: BassAndEnhancerSettings,
    ) {
        latestAppSettings = appSettings
        latestBandMode = bandMode
        latestBandGains = bandGainsDb
        latestSurround = surround
        latestEcho = echo
        latestChannelConfig = channelConfig
        latestEnhancer = enhancer

        if (appSettings.attachToSystemSession && appSettings.audioEngineEnabled) {
            ensureGlobalSessionAttached()
        } else if (!appSettings.attachToSystemSession) {
            globalController?.release()
            globalController = null
            _globalEffectStatus.value = NativeAudioEffectStatus(
                audioSessionId = -1,
                statusNote = "Global Session 0 disabled in Settings",
            )
        }
        applyToAllSessions()
        publishStatus()
    }

    @Synchronized
    fun openExternalSession(sessionId: Int, packageName: String, contentType: Int = 0) {
        if (sessionId <= 0) return
        val existing = externalControllers[sessionId]
        val controller = existing?.second ?: AndroidAudioEffectController(applyFullNativeScale = true).also {
            it.attachToSession(sessionId)
        }
        val info = ExternalAudioSessionInfo(
            sessionId = sessionId,
            packageName = packageName.ifBlank { "External Audio App" },
            contentType = contentType,
        )
        externalControllers[sessionId] = info to controller
        applyControllerSettings(controller)
        publishStatus()
    }

    @Synchronized
    fun closeExternalSession(sessionId: Int) {
        externalControllers.remove(sessionId)?.second?.release()
        publishStatus()
    }

    @Synchronized
    private fun ensureGlobalSessionAttached() {
        if (!latestAppSettings.attachToSystemSession) return
        val ctrl = globalController ?: AndroidAudioEffectController(applyFullNativeScale = true).also {
            globalController = it
        }
        _globalEffectStatus.value = ctrl.attachToSession(0)
    }

    @Synchronized
    private fun applyToAllSessions() {
        globalController?.let { applyControllerSettings(it) }
        externalControllers.values.forEach { (_, ctrl) ->
            applyControllerSettings(ctrl)
        }
    }

    private fun applyControllerSettings(ctrl: AndroidAudioEffectController) {
        ctrl.applySettings(
            appSettings = latestAppSettings,
            bandMode = latestBandMode,
            bandGainsDb = latestBandGains,
            surround = latestSurround,
            echo = latestEcho,
            channelConfig = latestChannelConfig,
            enhancer = latestEnhancer,
        )
    }

    private fun publishStatus() {
        val globalAttached = globalController?.hasAnyEffectAttached() == true
        val sessions = externalControllers.values.map { it.first }
        val summary = when {
            !latestAppSettings.audioEngineEnabled -> "Engine Bypassed (OFF)"
            globalAttached && sessions.isNotEmpty() ->
                "Global Mix (Session 0) + ${sessions.size} app session(s) active"
            globalAttached && activePlaybackCount > 0 ->
                "Global Mix (Session 0) processing $activePlaybackCount active stream(s)"
            globalAttached ->
                "Global Mix (Session 0) Ready — monitoring YouTube, streaming & media apps"
            sessions.isNotEmpty() ->
                "Processing ${sessions.size} captured app session(s) (Session 0 restricted by device)"
            else ->
                "Session 0 restricted by device HAL — waiting for app audio sessions"
        }
        _multiAppStatus.value = MultiAppAudioStatus(
            globalMixAttached = globalAttached,
            globalMixSupported = globalAttached,
            activeExternalPlaybackCount = activePlaybackCount,
            capturedSessions = sessions,
            statusSummary = summary,
        )
    }

    @Synchronized
    fun releaseAll() {
        globalController?.release()
        globalController = null
        externalControllers.values.forEach { it.second.release() }
        externalControllers.clear()
        publishStatus()
    }
}
