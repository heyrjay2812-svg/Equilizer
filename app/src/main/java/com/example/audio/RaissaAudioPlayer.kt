package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Build
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.ChannelConfigSettings
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.MediaSourceMetadata
import com.example.model.NativeAudioEffectStatus
import com.example.model.SurroundSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Low-latency AudioTrack playback engine that streams either:
 * 1. A rich built-in multi-harmonic stereo reference audio generator (sub-bass + chord pad + spatial melody)
 * 2. Any user-selected local audio/video file decoded via MediaExtractor + MediaCodec
 *
 * Every PCM frame passes through RaissaDspProcessor before AudioTrack output, and
 * AndroidAudioEffectController attaches native hardware effects to the active session.
 */
class RaissaAudioPlayer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val dsp = RaissaDspProcessor(48000)
    private val effectController = AndroidAudioEffectController()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _spectrumBins = MutableStateFlow(List(24) { 0.04f })
    val spectrumBins: StateFlow<List<Float>> = _spectrumBins.asStateFlow()

    private val _effectStatus = MutableStateFlow(NativeAudioEffectStatus())
    val effectStatus: StateFlow<NativeAudioEffectStatus> = _effectStatus.asStateFlow()

    private val _sourceMetadata = MutableStateFlow(MediaSourceMetadata())
    val sourceMetadata: StateFlow<MediaSourceMetadata> = _sourceMetadata.asStateFlow()

    private val _visualizerModeLabel = MutableStateFlow("Engine Ready — Press Play Test Track")
    val visualizerModeLabel: StateFlow<String> = _visualizerModeLabel.asStateFlow()

    private var playJob: Job? = null
    private var visualizer: Visualizer? = null
    private var selectedFileUri: Uri? = null
    private var currentTrackSessionId: Int = 0
    private var attachSystemSession: Boolean = false
    private var preferredDeviceId: Int? = null

    fun updateDspParameters(
        appSettings: AppSettings,
        bandMode: EqBandMode,
        bandGainsDb: List<Float>,
        surround: SurroundSettings,
        echo: EchoReverbSettings,
        channelConfig: ChannelConfigSettings,
        enhancer: BassAndEnhancerSettings,
    ) {
        attachSystemSession = appSettings.attachToSystemSession
        preferredDeviceId = appSettings.selectedOutputDeviceId
        dsp.updateConfig(
            appSettings = appSettings,
            bandMode = bandMode,
            bandGainsDb = bandGainsDb,
            surroundSettings = surround,
            echoSettings = echo,
            channelSettings = channelConfig,
            enhancerSettings = enhancer,
        )
        effectController.applySettings(
            appSettings = appSettings,
            bandMode = bandMode,
            bandGainsDb = bandGainsDb,
            surround = surround,
            echo = echo,
            channelConfig = channelConfig,
            enhancer = enhancer,
        )
    }

    fun selectLocalMedia(uri: Uri) {
        selectedFileUri = uri
        _sourceMetadata.value = AudioDeviceInspector.inspectMediaUri(context, uri)
        if (_isPlaying.value) {
            stop()
            start()
        }
    }

    fun selectBuiltInDemo() {
        selectedFileUri = null
        _sourceMetadata.value = MediaSourceMetadata()
        if (_isPlaying.value) {
            stop()
            start()
        }
    }

    fun togglePlayback() {
        if (_isPlaying.value) stop() else start()
    }

    fun start() {
        if (_isPlaying.value) return
        _isPlaying.value = true
        dsp.resetBuffers()

        val uri = selectedFileUri
        playJob = scope.launch {
            if (uri != null) {
                _visualizerModeLabel.value = "Live PCM Spectrum • ${_sourceMetadata.value.displayName}"
                playDecodedMediaLoop(uri)
            } else {
                _visualizerModeLabel.value = "Live PCM Spectrum • Built-in Spatial Reference"
                playSynthesizedReferenceLoop()
            }
        }
    }

    fun stop() {
        _isPlaying.value = false
        playJob?.cancel()
        playJob = null
        if (visualizer == null) {
            _spectrumBins.value = List(24) { 0.04f }
            _visualizerModeLabel.value = "Standby — Press Play Test Track or Open Audio"
        }
    }

    fun enableSystemVisualizer(hasRecordAudioPermission: Boolean) {
        if (!hasRecordAudioPermission) return
        runCatching {
            visualizer?.release()
            val v = Visualizer(0)
            v.captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            v.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        vis: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int,
                    ) = Unit

                    override fun onFftDataCapture(
                        vis: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int,
                    ) {
                        if (fft == null || fft.size < 4 || _isPlaying.value) return
                        val bins = MutableList(24) { 0.04f }
                        val maxIdx = (fft.size / 2) - 1
                        for (b in 0 until 24) {
                            val fftIdx = ((b + 1) * maxIdx / 26).coerceIn(1, maxIdx)
                            val re = fft[2 * fftIdx].toFloat()
                            val im = fft[2 * fftIdx + 1].toFloat()
                            val mag = sqrt(re * re + im * im)
                            val norm = ((20f * ln(max(mag, 0.5f)) / ln(10f)) / 42f).coerceIn(0.04f, 1f)
                            bins[b] = norm
                        }
                        _spectrumBins.value = bins
                    }
                },
                Visualizer.getMaxCaptureRate() / 2,
                false,
                true,
            )
            v.enabled = true
            visualizer = v
            if (!_isPlaying.value) {
                _visualizerModeLabel.value = "Live System Mix Visualizer (Session 0)"
            }
        }
    }

    private fun createAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
            }
            .build()

        preferredDeviceId?.let { devId ->
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val target = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == devId }
            if (target != null) {
                track.preferredDevice = target
            }
        }

        currentTrackSessionId = track.audioSessionId
        val targetSession = if (attachSystemSession) 0 else currentTrackSessionId
        _effectStatus.value = effectController.attachToSession(targetSession)
        return track
    }

    private suspend fun kotlinx.coroutines.CoroutineScope.playSynthesizedReferenceLoop() {
        val sampleRate = 48000
        dsp.setSampleRate(sampleRate)
        val track = createAudioTrack(sampleRate)
        val framesPerChunk = 1024
        val pcm = ShortArray(framesPerChunk * 2)
        var phaseSub = 0.0
        var phasePad1 = 0.0
        var phasePad2 = 0.0
        var phasePad3 = 0.0
        var phaseLead = 0.0
        var totalSamples = 0L

        try {
            track.play()
            val chordRoots = doubleArrayOf(55.0, 65.41, 73.42, 61.74) // A1, C2, D2, B1
            while (isActive && _isPlaying.value) {
                val beatIndex = ((totalSamples / (sampleRate / 2)) % 16).toInt()
                val chordIdx = (beatIndex / 4) % chordRoots.size
                val rootFreq = chordRoots[chordIdx]
                val leadFreq = rootFreq * when (beatIndex % 4) {
                    0 -> 8.0
                    1 -> 10.0
                    2 -> 12.0
                    else -> 15.0
                }

                for (f in 0 until framesPerChunk) {
                    val tInBeat = (totalSamples % (sampleRate / 2)).toDouble() / (sampleRate / 2)
                    val kickEnv = kotlin.math.exp(-tInBeat * 14.0)
                    val pluckEnv = kotlin.math.exp(-tInBeat * 6.5)

                    val sub = sin(phaseSub) * (0.28 + 0.25 * kickEnv)
                    val padL = (sin(phasePad1) * 0.14 + sin(phasePad2) * 0.11 + sin(phasePad3) * 0.09)
                    val padR = (sin(phasePad1 + 0.35) * 0.14 + sin(phasePad2 - 0.25) * 0.11 + sin(phasePad3 + 0.5) * 0.09)
                    val lead = (sin(phaseLead) + 0.35 * sin(phaseLead * 2.0)) * 0.14 * pluckEnv

                    val pan = sin(totalSamples / (sampleRate * 1.8)) * 0.4
                    val l = (sub + padL + lead * (0.65 - pan * 0.35)).coerceIn(-0.95, 0.95)
                    val r = (sub + padR + lead * (0.65 + pan * 0.35)).coerceIn(-0.95, 0.95)

                    pcm[f * 2] = (l * 32767.0).toInt().toShort()
                    pcm[f * 2 + 1] = (r * 32767.0).toInt().toShort()

                    phaseSub += 2.0 * PI * (rootFreq * (1.0 + 0.6 * kickEnv)) / sampleRate
                    phasePad1 += 2.0 * PI * (rootFreq * 2.0) / sampleRate
                    phasePad2 += 2.0 * PI * (rootFreq * 3.0) / sampleRate
                    phasePad3 += 2.0 * PI * (rootFreq * 4.5) / sampleRate
                    phaseLead += 2.0 * PI * leadFreq / sampleRate
                    totalSamples++
                }

                dsp.processStereoPcm16(pcm, pcm.size)
                _spectrumBins.value = dsp.getSpectrumSnapshot().toList()
                track.write(pcm, 0, pcm.size)
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private suspend fun kotlinx.coroutines.CoroutineScope.playDecodedMediaLoop(uri: Uri) {
        while (isActive && _isPlaying.value) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            var track: AudioTrack? = null
            try {
                extractor.setDataSource(context, uri, null)
                var audioTrackIndex = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        format = fmt
                        break
                    }
                }
                if (audioTrackIndex < 0 || format == null) {
                    _visualizerModeLabel.value = "Unsupported audio track — falling back to reference"
                    playSynthesizedReferenceLoop()
                    return
                }
                extractor.selectTrack(audioTrackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

                dsp.setSampleRate(sampleRate)
                track = createAudioTrack(sampleRate)
                track.play()

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false

                while (isActive && _isPlaying.value && !sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(5000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5000)
                    when {
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                val byteArr = ByteArray(bufferInfo.size)
                                outBuf.position(bufferInfo.offset)
                                outBuf.get(byteArr)
                                val stereoPcm = toStereoPcm16(byteArr, channels)
                                dsp.processStereoPcm16(stereoPcm, stereoPcm.size)
                                _spectrumBins.value = dsp.getSpectrumSnapshot().toList()
                                track?.write(stereoPcm, 0, stereoPcm.size)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            val newRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            val newCh = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            if (newRate != sampleRate) {
                                sampleRate = newRate
                                dsp.setSampleRate(sampleRate)
                                runCatching { track?.stop(); track?.release() }
                                track = createAudioTrack(sampleRate).apply { play() }
                            }
                            channels = newCh
                        }
                    }
                }
            } catch (_: Throwable) {
                _visualizerModeLabel.value = "Codec decode unavailable for file — using reference audio"
                playSynthesizedReferenceLoop()
                return
            } finally {
                runCatching { codec?.stop(); codec?.release() }
                runCatching { extractor.release() }
                runCatching { track?.stop(); track?.release() }
            }
        }
    }

    private fun toStereoPcm16(bytes: ByteArray, channels: Int): ShortArray {
        val totalShorts = bytes.size / 2
        if (channels == 2) {
            val out = ShortArray(totalShorts)
            for (i in out.indices) {
                val lo = bytes[i * 2].toInt() and 0xFF
                val hi = bytes[i * 2 + 1].toInt() shl 8
                out[i] = (hi or lo).toShort()
            }
            return out
        }
        val frames = totalShorts / channels.coerceAtLeast(1)
        val out = ShortArray(frames * 2)
        for (f in 0 until frames) {
            val base = f * channels * 2
            val loL = bytes[base].toInt() and 0xFF
            val hiL = bytes[base + 1].toInt() shl 8
            val sampleL = (hiL or loL).toShort()
            val sampleR = if (channels >= 2) {
                val loR = bytes[base + 2].toInt() and 0xFF
                val hiR = bytes[base + 3].toInt() shl 8
                (hiR or loR).toShort()
            } else sampleL
            out[f * 2] = sampleL
            out[f * 2 + 1] = sampleR
        }
        return out
    }

    fun refreshSessionAttachment() {
        val target = if (attachSystemSession) 0 else currentTrackSessionId
        if (target >= 0) {
            _effectStatus.value = effectController.attachToSession(target)
        }
    }

    fun release() {
        stop()
        runCatching { visualizer?.release() }
        visualizer = null
        effectController.release()
    }
}
