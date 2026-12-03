package com.example.memc

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.example.model.MemcConfig
import com.example.model.MemcTargetFps
import com.example.model.MemcTelemetry
import com.example.model.VideoAspectMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Dedicated OpenGL ES 3.0 / 2.0 real-time MEMC video compositor & motion-interpolation engine.
 * Automatically uses OpenGL ES 3.0 on modern devices and falls back seamlessly to OpenGL ES 2.0
 * on Mali-450 / Mi Box / legacy Android TV boxes and budget phones.
 */
class MemcGlRenderer(
    private val onDecoderSurfaceAvailable: (Surface) -> Unit,
) {
    private val _telemetry = MutableStateFlow(MemcTelemetry())
    val telemetry: StateFlow<MemcTelemetry> = _telemetry.asStateFlow()

    @Volatile private var config = MemcConfig()
    @Volatile private var calibrationModeActive = true
    @Volatile private var calibrationSourceFps = 24f
    @Volatile private var calibrationPlaying = true
    @Volatile private var videoWidth = 1920
    @Volatile private var videoHeight = 1080
    @Volatile private var aspectMode = VideoAspectMode.FIT

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var choreographer: Choreographer? = null
    private var running = false

    // EGL
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var isEs3Context = false
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var windowSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var outputSurface: Surface? = null
    private var outputWidth = 1280
    private var outputHeight = 720

    // Decoder input
    private var oesTexId = 0
    private var decoderSurfaceTexture: SurfaceTexture? = null
    private var decoderSurface: Surface? = null
    @Volatile private var newVideoFramePending = false
    private val oesTexMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    // Offscreen FBOs (ping-pong prev/curr + motion grid)
    private var fboW = 960
    private var fboH = 540
    private var motionW = 240
    private var motionH = 135
    private val frameFbos = IntArray(2)
    private val frameTexs = IntArray(2)
    private var currIdx = 0
    private var motionFbo = 0
    private var motionTex = 0
    private var fbosReady = false
    private var hasValidPair = false

    // Programs
    private var progOesCopy = 0
    private var progCalibration = 0
    private var progMotionEst = 0
    private var progMotionComp = 0
    private var quadVbo = 0

    // Timing & telemetry
    private var lastSourceFrameNs = 0L
    private var smoothedSourceIntervalNs = 41_666_667L // default 24fps
    private var lastPatternStepNs = 0L
    private var patternTimeSec = 0f
    private var lastRenderSwapNs = 0L
    private var telemetryEmitNs = 0L
    private var renderFrameCount = 0
    private var sourceFrameCount = 0
    private var telemetryWindowStartNs = 0L
    private var gpuTimeAccumMs = 0f
    private var gpuTimeSamples = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            runCatching { renderTick(frameTimeNanos) }
                .onFailure { Log.w(TAG, "renderTick recovered: ${it.message}") }
            if (running) {
                choreographer?.postFrameCallback(this)
            }
        }
    }

    fun start() {
        if (thread != null) return
        val ht = HandlerThread("MemcGlThread", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        thread = ht
        val h = Handler(ht.looper)
        handler = h
        running = true
        h.post {
            runCatching {
                initEglAndGl()
                choreographer = Choreographer.getInstance()
                choreographer?.postFrameCallback(frameCallback)
            }.onFailure { err ->
                Log.e(TAG, "EGL/GL init failed safely: ${err.message}", err)
            }
        }
    }

    fun updateConfig(next: MemcConfig) {
        config = next
    }

    fun setCalibrationMode(active: Boolean, sourceFps: Float, playing: Boolean) {
        val changed = calibrationModeActive != active || calibrationSourceFps != sourceFps
        calibrationModeActive = active
        calibrationSourceFps = sourceFps.coerceIn(12f, 60f)
        calibrationPlaying = playing
        if (changed) {
            handler?.post {
                hasValidPair = false
                lastPatternStepNs = 0L
                smoothedSourceIntervalNs = (1_000_000_000.0 / calibrationSourceFps).toLong()
            }
        }
    }

    fun setVideoDimensions(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            videoWidth = width
            videoHeight = height
        }
    }

    fun setAspectMode(mode: VideoAspectMode) {
        aspectMode = mode
    }

    fun attachOutputSurface(surface: Surface, width: Int, height: Int) {
        handler?.post {
            runCatching {
                destroyWindowSurface()
                outputSurface = surface
                outputWidth = width.coerceAtLeast(1)
                outputHeight = height.coerceAtLeast(1)
                createWindowSurface()
            }.onFailure { Log.w(TAG, "attachOutputSurface error: ${it.message}") }
        }
    }

    fun updateOutputSize(width: Int, height: Int) {
        handler?.post {
            outputWidth = width.coerceAtLeast(1)
            outputHeight = height.coerceAtLeast(1)
        }
    }

    fun detachOutputSurface() {
        val h = handler ?: return
        val latch = CountDownLatch(1)
        val posted = h.post {
            runCatching {
                destroyWindowSurface()
                outputSurface = null
            }
            latch.countDown()
        }
        if (posted) {
            runCatching { latch.await(150, TimeUnit.MILLISECONDS) }
        }
    }

    fun release() {
        running = false
        val h = handler ?: return
        h.post {
            runCatching {
                choreographer?.removeFrameCallback(frameCallback)
                releaseGlAndEgl()
                thread?.quitSafely()
            }
        }
        thread = null
        handler = null
    }

    private fun initEglAndGl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return

        eglConfig = chooseBestEglConfig() ?: return

        // Try ES 3.0 first, then fall back cleanly to ES 2.0 (Mi Box Mali-450 / legacy TV boxes)
        val ctx3 = EGL14.eglCreateContext(
            eglDisplay,
            eglConfig,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
            0,
        )
        if (ctx3 != EGL14.EGL_NO_CONTEXT) {
            eglContext = ctx3
            isEs3Context = true
        } else {
            EGL14.eglGetError() // clear error
            val ctx2 = EGL14.eglCreateContext(
                eglDisplay,
                eglConfig,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
                0,
            )
            if (ctx2 == EGL14.EGL_NO_CONTEXT) return
            eglContext = ctx2
            isEs3Context = false
        }

        val pbAttribs = intArrayOf(
            EGL14.EGL_WIDTH, 16,
            EGL14.EGL_HEIGHT, 16,
            EGL14.EGL_NONE,
        )
        pbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbAttribs, 0)
        if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
        } else {
            // Some embedded drivers forbid pbuffer; defer makeCurrent until windowSurface attaches
            EGL14.eglGetError()
        }

        // Only finish GL object creation once a context is current
        if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
            initGlObjects()
        }

        if (outputSurface != null && outputSurface!!.isValid) {
            createWindowSurface()
        }
    }

    private fun chooseBestEglConfig(): EGLConfig? {
        val candidates = listOf(
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            ),
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            ),
            intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 5,
                EGL14.EGL_GREEN_SIZE, 6,
                EGL14.EGL_BLUE_SIZE, 5,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            ),
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        for (attribs in candidates) {
            if (EGL14.eglChooseConfig(eglDisplay, attribs, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null
            ) {
                return configs[0]
            }
        }
        return null
    }

    private fun initGlObjects() {
        if (quadVbo != 0) return
        setupQuadAndShaders()
        setupFbos()
        setupDecoderSurfaceTexture()
    }

    private fun createWindowSurface() {
        val surf = outputSurface ?: return
        val cfg = eglConfig ?: return
        if (!surf.isValid || eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT) return
        val attribs = intArrayOf(EGL14.EGL_NONE)
        windowSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surf, attribs, 0)
        if (windowSurface != EGL14.EGL_NO_SURFACE) {
            if (EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)) {
                EGL14.eglSwapInterval(eglDisplay, 1)
                initGlObjects()
            }
        }
    }

    private fun destroyWindowSurface() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && eglContext != EGL14.EGL_NO_CONTEXT) {
            if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            } else {
                EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
        }
        if (windowSurface != EGL14.EGL_NO_SURFACE && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglDestroySurface(eglDisplay, windowSurface)
            windowSurface = EGL14.EGL_NO_SURFACE
        }
    }

    private fun setupQuadAndShaders() {
        val quadData = floatArrayOf(
            // x, y, u, v
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        val bb = ByteBuffer.allocateDirect(quadData.size * 4).order(ByteOrder.nativeOrder())
        val fb: FloatBuffer = bb.asFloatBuffer().apply { put(quadData); position(0) }

        val vbos = IntArray(1)
        GLES20.glGenBuffers(1, vbos, 0)
        quadVbo = vbos[0]
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, quadData.size * 4, fb, GLES20.GL_STATIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        progOesCopy = buildCompatibleProgram(
            es3Vert = MemcShaders.FULLSCREEN_VERTEX,
            es3Frag = MemcShaders.OES_TO_RGBA_FRAGMENT,
            es1Vert = MemcShaders.FULLSCREEN_VERTEX_100,
            es1Frag = MemcShaders.OES_TO_RGBA_FRAGMENT_100,
        )
        progCalibration = buildCompatibleProgram(
            es3Vert = MemcShaders.FULLSCREEN_VERTEX,
            es3Frag = MemcShaders.CALIBRATION_SOURCE_FRAGMENT,
            es1Vert = MemcShaders.FULLSCREEN_VERTEX_100,
            es1Frag = MemcShaders.CALIBRATION_SOURCE_FRAGMENT_100,
        )
        progMotionEst = buildCompatibleProgram(
            es3Vert = MemcShaders.FULLSCREEN_VERTEX,
            es3Frag = MemcShaders.MOTION_ESTIMATION_FRAGMENT,
            es1Vert = MemcShaders.FULLSCREEN_VERTEX_100,
            es1Frag = MemcShaders.MOTION_ESTIMATION_FRAGMENT_100,
        )
        progMotionComp = buildCompatibleProgram(
            es3Vert = MemcShaders.FULLSCREEN_VERTEX,
            es3Frag = MemcShaders.MOTION_COMPENSATION_FRAGMENT,
            es1Vert = MemcShaders.FULLSCREEN_VERTEX_100,
            es1Frag = MemcShaders.MOTION_COMPENSATION_FRAGMENT_100,
        )
    }

    private fun buildCompatibleProgram(
        es3Vert: String,
        es3Frag: String,
        es1Vert: String,
        es1Frag: String,
    ): Int {
        if (isEs3Context) {
            val es3Prog = buildProgram(es3Vert, es3Frag, bindQuadAttribs = true)
            if (es3Prog != 0) return es3Prog
        }
        return buildProgram(es1Vert, es1Frag, bindQuadAttribs = true)
    }

    private fun setupFbos() {
        val maxTexArr = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, maxTexArr, 0)
        val maxTex = maxTexArr[0].takeIf { it >= 256 } ?: 2048

        // Use lightweight 720p FBO on ES 2.0 / Mali-450 devices for high frame rates
        val targetW = if (isEs3Context) 960 else 640
        val targetH = if (isEs3Context) 540 else 360
        fboW = targetW.coerceAtMost(maxTex)
        fboH = targetH.coerceAtMost(maxTex)
        motionW = (fboW / 4).coerceAtLeast(64)
        motionH = (fboH / 4).coerceAtLeast(36)

        GLES20.glGenFramebuffers(2, frameFbos, 0)
        GLES20.glGenTextures(2, frameTexs, 0)
        var allComplete = true
        for (i in 0..1) {
            configureRgbaTex(frameTexs[i], fboW, fboH)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frameFbos[i])
            GLES20.glFramebufferTexture2D(
                GLES20.GL_FRAMEBUFFER,
                GLES20.GL_COLOR_ATTACHMENT0,
                GLES20.GL_TEXTURE_2D,
                frameTexs[i],
                0,
            )
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                allComplete = false
            }
        }

        val mFbo = IntArray(1)
        val mTex = IntArray(1)
        GLES20.glGenFramebuffers(1, mFbo, 0)
        GLES20.glGenTextures(1, mTex, 0)
        motionFbo = mFbo[0]
        motionTex = mTex[0]
        configureRgbaTex(motionTex, motionW, motionH)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, motionFbo)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            motionTex,
            0,
        )
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) {
            allComplete = false
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        fbosReady = allComplete
    }

    private fun configureRgbaTex(texId: Int, w: Int, h: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
        // Use GL_RGBA as both internalformat and format for universal ES 2.0 + ES 3.0 compatibility
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            w,
            h,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            null,
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
    }

    private fun setupDecoderSurfaceTexture() {
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        oesTexId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val st = SurfaceTexture(oesTexId)
        st.setOnFrameAvailableListener({
            newVideoFramePending = true
        }, handler)
        decoderSurfaceTexture = st
        val surf = Surface(st)
        decoderSurface = surf
        onDecoderSurfaceAvailable(surf)
    }

    private fun renderTick(nowNs: Long) {
        if (windowSurface == EGL14.EGL_NO_SURFACE || eglDisplay == EGL14.EGL_NO_DISPLAY || eglContext == EGL14.EGL_NO_CONTEXT) {
            return
        }
        if (!EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)) {
            return
        }

        val passStartNs = System.nanoTime()
        val cfg = config

        // Direct fallback if FBOs were unsupported on exotic GPU
        if (!fbosReady) {
            if (!calibrationModeActive && newVideoFramePending) {
                newVideoFramePending = false
                drawOesDirectToScreen()
                EGL14.eglSwapBuffers(eglDisplay, windowSurface)
            }
            return
        }

        // 1. Source frame capture
        var capturedNewSource = false
        if (calibrationModeActive) {
            val stepNs = (1_000_000_000.0 / calibrationSourceFps).toLong()
            if (lastPatternStepNs == 0L || (calibrationPlaying && nowNs - lastPatternStepNs >= stepNs)) {
                if (lastPatternStepNs == 0L) {
                    lastPatternStepNs = nowNs
                } else {
                    val deltaSec = (nowNs - lastPatternStepNs).coerceAtMost(120_000_000L) / 1_000_000_000f
                    if (calibrationPlaying) patternTimeSec += deltaSec
                    lastPatternStepNs = nowNs
                }
                captureCalibrationFrame(nowNs)
                capturedNewSource = true
            }
        } else if (newVideoFramePending) {
            newVideoFramePending = false
            captureExoPlayerOesFrame(nowNs)
            capturedNewSource = true
        }

        // 2. Run GPU Optical Flow Motion Estimation whenever a new source frame pair arrives
        if (capturedNewSource && hasValidPair && cfg.enabled) {
            runMotionEstimationPass(cfg)
        }

        // 3. Target FPS output pacing check
        val minRenderStepNs = if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) {
            (MemcMath.targetFrameIntervalNs(cfg.targetFps) - 1_200_000L).coerceAtLeast(2_000_000L)
        } else {
            0L
        }

        val shouldSwap = if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) {
            lastRenderSwapNs == 0L || (nowNs - lastRenderSwapNs) >= minRenderStepNs
        } else {
            capturedNewSource || lastRenderSwapNs == 0L || (nowNs - lastRenderSwapNs) >= 33_000_000L
        }

        if (shouldSwap) {
            val elapsedSinceSrc = (nowNs - lastSourceFrameNs).coerceAtLeast(0L)
            val measuredSrcFps = (1_000_000_000.0 / smoothedSourceIntervalNs.coerceAtLeast(8_000_000L)).toFloat()
            val alpha = if (hasValidPair) {
                MemcMath.computeInterpolationAlpha(
                    elapsedSinceSourceNs = elapsedSinceSrc,
                    sourceIntervalNs = smoothedSourceIntervalNs,
                    config = cfg,
                    measuredSourceFps = measuredSrcFps,
                )
            } else {
                1.0f
            }

            runMotionCompensationToScreen(cfg, alpha)
            EGL14.eglSwapBuffers(eglDisplay, windowSurface)
            lastRenderSwapNs = nowNs
            renderFrameCount++
        }

        val gpuMs = (System.nanoTime() - passStartNs) / 1_000_000f
        gpuTimeAccumMs += gpuMs
        gpuTimeSamples++

        if (telemetryWindowStartNs == 0L) telemetryWindowStartNs = nowNs
        if (nowNs - telemetryEmitNs >= 250_000_000L && nowNs - telemetryWindowStartNs >= 250_000_000L) {
            val windowSec = (nowNs - telemetryWindowStartNs) / 1_000_000_000f
            val measuredRenderFps = (renderFrameCount / windowSec).coerceIn(0f, 144f)
            val measuredSrcFps = if (calibrationModeActive) {
                if (calibrationPlaying) calibrationSourceFps else 0f
            } else {
                (1_000_000_000.0 / smoothedSourceIntervalNs.coerceAtLeast(8_000_000L)).toFloat()
                    .coerceIn(12f, 120f)
            }
            val avgGpuMs = if (gpuTimeSamples > 0) gpuTimeAccumMs / gpuTimeSamples else 0f
            val targetOut = if (!cfg.enabled || cfg.targetFps == MemcTargetFps.SOURCE) {
                measuredSrcFps
            } else {
                cfg.targetFps.fps
            }
            val synthFps = max(0f, measuredRenderFps - measuredSrcFps)
            val ratio = if (measuredSrcFps > 1f) {
                String.format("%.1f×", (targetOut / measuredSrcFps).coerceAtLeast(1f))
            } else {
                "1.0×"
            }

            val glMode = if (isEs3Context) "ES 3.0" else "ES 2.0"
            _telemetry.value = MemcTelemetry(
                sourceFps = measuredSrcFps,
                targetOutputFps = targetOut,
                actualRenderFps = measuredRenderFps,
                synthesizedFramesPerSec = synthFps,
                gpuPassTimeMs = avgGpuMs,
                interpolationRatio = ratio,
                activePipelineLabel = when {
                    !cfg.enabled -> "Bypassed (Native Source)"
                    cfg.splitComparison -> "A/B Split ($glMode): Raw ${measuredSrcFps.roundToInt()}fps | MEMC ${targetOut.roundToInt()}fps"
                    else -> "GPU Optical Flow $glMode (${cfg.preset.label})"
                },
                videoWidth = if (calibrationModeActive) 1920 else videoWidth,
                videoHeight = if (calibrationModeActive) 1080 else videoHeight,
            )

            telemetryEmitNs = nowNs
            if (windowSec >= 0.9f) {
                telemetryWindowStartNs = nowNs
                renderFrameCount = 0
                sourceFrameCount = 0
                gpuTimeAccumMs = 0f
                gpuTimeSamples = 0
            }
        }
    }

    private fun drawOesDirectToScreen() {
        if (progOesCopy == 0) return
        val st = decoderSurfaceTexture ?: return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(oesTexMatrix)
        }.onFailure { return }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0.02f, 0.02f, 0.04f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val vp = MemcMath.computeAspectFitViewport(videoWidth, videoHeight, outputWidth, outputHeight, aspectMode)
        GLES20.glViewport(vp[0], vp[1], vp[2], vp[3])
        GLES20.glUseProgram(progOesCopy)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progOesCopy, "uTexMatrix"), 1, false, oesTexMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progOesCopy, "uOesTex"), 0)
        drawQuad()
    }

    private fun advanceSourceRing(nowNs: Long) {
        if (lastSourceFrameNs != 0L) {
            val delta = nowNs - lastSourceFrameNs
            if (delta in 6_000_000L..120_000_000L) {
                smoothedSourceIntervalNs = ((smoothedSourceIntervalNs * 0.78) + (delta * 0.22)).toLong()
            }
            hasValidPair = true
        }
        lastSourceFrameNs = nowNs
        sourceFrameCount++
        currIdx = 1 - currIdx
    }

    private fun captureCalibrationFrame(nowNs: Long) {
        if (progCalibration == 0) return
        advanceSourceRing(nowNs)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frameFbos[currIdx])
        GLES20.glViewport(0, 0, fboW, fboH)
        GLES20.glUseProgram(progCalibration)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progCalibration, "uTexMatrix"), 1, false, identityMatrix, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCalibration, "uTimeSec"), patternTimeSec)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progCalibration, "uAspect"), fboW.toFloat() / fboH.toFloat())
        drawQuad()
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun captureExoPlayerOesFrame(nowNs: Long) {
        if (progOesCopy == 0) return
        val st = decoderSurfaceTexture ?: return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(oesTexMatrix)
        }.onFailure { return }

        advanceSourceRing(nowNs)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, frameFbos[currIdx])
        GLES20.glViewport(0, 0, fboW, fboH)
        GLES20.glUseProgram(progOesCopy)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progOesCopy, "uTexMatrix"), 1, false, oesTexMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progOesCopy, "uOesTex"), 0)
        drawQuad()
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun runMotionEstimationPass(cfg: MemcConfig) {
        if (progMotionEst == 0) return
        val prevIdx = 1 - currIdx
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, motionFbo)
        GLES20.glViewport(0, 0, motionW, motionH)
        GLES20.glUseProgram(progMotionEst)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progMotionEst, "uTexMatrix"), 1, false, identityMatrix, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frameTexs[prevIdx])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progMotionEst, "uPrevTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frameTexs[currIdx])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progMotionEst, "uCurrTex"), 1)

        GLES20.glUniform2f(GLES20.glGetUniformLocation(progMotionEst, "uTexelSize"), 1f / fboW, 1f / fboH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionEst, "uSearchRadius"), cfg.motionSearchRadius)
        drawQuad()
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
    }

    private fun runMotionCompensationToScreen(cfg: MemcConfig, alpha: Float) {
        if (progMotionComp == 0) return
        val prevIdx = 1 - currIdx
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outputWidth, outputHeight)
        GLES20.glClearColor(0.02f, 0.02f, 0.04f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val vp = MemcMath.computeAspectFitViewport(
            videoWidth = if (calibrationModeActive) 1920 else videoWidth,
            videoHeight = if (calibrationModeActive) 1080 else videoHeight,
            surfaceWidth = outputWidth,
            surfaceHeight = outputHeight,
            aspectMode = aspectMode,
        )
        GLES20.glViewport(vp[0], vp[1], vp[2], vp[3])

        GLES20.glUseProgram(progMotionComp)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(progMotionComp, "uTexMatrix"), 1, false, identityMatrix, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frameTexs[prevIdx])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progMotionComp, "uPrevTex"), 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, frameTexs[currIdx])
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progMotionComp, "uCurrTex"), 1)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, motionTex)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(progMotionComp, "uMotionTex"), 2)

        GLES20.glUniform2f(GLES20.glGetUniformLocation(progMotionComp, "uTexelSize"), 1f / fboW, 1f / fboH)
        GLES20.glUniform2f(GLES20.glGetUniformLocation(progMotionComp, "uMotionTexelSize"), 1f / motionW, 1f / motionH)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uSearchRadius"), cfg.motionSearchRadius)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uAlpha"), alpha)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uDeBlur"), (cfg.deBlur / 10f).coerceIn(0f, 1f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uSceneCutThreshold"), cfg.sceneCutThreshold)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uClearMotionBfi"), (cfg.clearMotionBfi / 100f).coerceIn(0f, 0.35f))
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uMemcEnabled"), if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uSplitCompare"), if (cfg.splitComparison) 1f else 0f)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(progMotionComp, "uSplitPos"), 0.5f)
        drawQuad()
    }

    private fun drawQuad() {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, quadVbo)
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 16, 0)
        GLES20.glEnableVertexAttribArray(1)
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, 16, 8)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(0)
        GLES20.glDisableVertexAttribArray(1)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
    }

    private fun buildProgram(
        vertSrc: String,
        fragSrc: String,
        bindQuadAttribs: Boolean = true,
    ): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES20.glDeleteShader(vs)
            if (fs != 0) GLES20.glDeleteShader(fs)
            return 0
        }
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        if (bindQuadAttribs) {
            GLES20.glBindAttribLocation(prog, 0, "aPos")
            GLES20.glBindAttribLocation(prog, 1, "aTexCoord")
        }
        GLES20.glLinkProgram(prog)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, linked, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        if (linked[0] == 0) {
            Log.w(TAG, "Program link error: " + GLES20.glGetProgramInfoLog(prog))
            GLES20.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.w(TAG, "Shader compile error: " + GLES20.glGetShaderInfoLog(shader))
            GLES20.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun releaseGlAndEgl() {
        decoderSurface?.release()
        decoderSurfaceTexture?.release()
        destroyWindowSurface()
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (pbufferSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, pbufferSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglContext = EGL14.EGL_NO_CONTEXT
        pbufferSurface = EGL14.EGL_NO_SURFACE
    }

    companion object {
        private const val TAG = "MemcGlRenderer"
    }
}
