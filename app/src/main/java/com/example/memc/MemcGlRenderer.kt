package com.example.memc

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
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
 * Dedicated OpenGL ES 3.0 real-time MEMC video compositor & motion-interpolation engine.
 *
 * Pipeline:
 * 1. Captures hardware-decoded frames from ExoPlayer's SurfaceTexture (or built-in 24/30fps calibration shader)
 *    into ping-pong RGBA FBOs (prevTex, currTex).
 * 2. Executes GPU coarse-to-fine block-matching Motion Estimation (ME) into a quarter-res motion vector FBO.
 * 3. Runs at Choreographer VSync (up to 120 FPS) executing bidirectional Motion Compensation (MC) with
 *    halo guard, scene-cut lock, directional de-blur, clear-motion BFI, and A/B split-screen comparison.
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
    private var hasValidPair = false

    // Programs
    private var progOesCopy = 0
    private var progCalibration = 0
    private var progMotionEst = 0
    private var progMotionComp = 0
    private var quadVbo = 0
    private var quadVao = 0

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
            renderTick(frameTimeNanos)
            choreographer?.postFrameCallback(this)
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
            initEglAndGl()
            choreographer = Choreographer.getInstance()
            choreographer?.postFrameCallback(frameCallback)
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
            destroyWindowSurface()
            outputSurface = surface
            outputWidth = width.coerceAtLeast(1)
            outputHeight = height.coerceAtLeast(1)
            createWindowSurface()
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
            destroyWindowSurface()
            outputSurface = null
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
            choreographer?.removeFrameCallback(frameCallback)
            releaseGlAndEgl()
            thread?.quitSafely()
        }
        thread = null
        handler = null
    }

    private fun initEglAndGl() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) return
        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
        if (numConfigs[0] <= 0) return
        eglConfig = configs[0] ?: return

        val ctxAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE,
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) return

        val pbAttribs = intArrayOf(
            EGL14.EGL_WIDTH, 16,
            EGL14.EGL_HEIGHT, 16,
            EGL14.EGL_NONE,
        )
        pbufferSurface = EGL14.eglCreatePbufferSurface(eglDisplay, eglConfig, pbAttribs, 0)
        if (pbufferSurface == EGL14.EGL_NO_SURFACE) return
        EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)

        setupQuadAndShaders()
        setupFbos()
        setupDecoderSurfaceTexture()

        if (outputSurface != null && outputSurface!!.isValid) {
            createWindowSurface()
        }
    }

    private fun createWindowSurface() {
        val surf = outputSurface ?: return
        val cfg = eglConfig ?: return
        if (!surf.isValid || eglDisplay == EGL14.EGL_NO_DISPLAY) return
        val attribs = intArrayOf(EGL14.EGL_NONE)
        windowSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surf, attribs, 0)
        if (windowSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)
            EGL14.eglSwapInterval(eglDisplay, 1)
        }
    }

    private fun destroyWindowSurface() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && pbufferSurface != EGL14.EGL_NO_SURFACE) {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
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

        val vaos = IntArray(1)
        val vbos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        GLES30.glGenBuffers(1, vbos, 0)
        quadVao = vaos[0]
        quadVbo = vbos[0]

        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadData.size * 4, fb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)

        progOesCopy = buildProgram(MemcShaders.FULLSCREEN_VERTEX, MemcShaders.OES_TO_RGBA_FRAGMENT)
        if (progOesCopy == 0) {
            progOesCopy = buildProgram(
                vertSrc = MemcShaders.OES_TO_RGBA_VERTEX_100,
                fragSrc = MemcShaders.OES_TO_RGBA_FRAGMENT_100,
                bindQuadAttribs = true,
            )
        }
        progCalibration = buildProgram(MemcShaders.FULLSCREEN_VERTEX, MemcShaders.CALIBRATION_SOURCE_FRAGMENT)
        progMotionEst = buildProgram(MemcShaders.FULLSCREEN_VERTEX, MemcShaders.MOTION_ESTIMATION_FRAGMENT)
        progMotionComp = buildProgram(MemcShaders.FULLSCREEN_VERTEX, MemcShaders.MOTION_COMPENSATION_FRAGMENT)
    }

    private fun setupFbos() {
        GLES30.glGenFramebuffers(2, frameFbos, 0)
        GLES30.glGenTextures(2, frameTexs, 0)
        for (i in 0..1) {
            configureRgbaTex(frameTexs[i], fboW, fboH)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frameFbos[i])
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER,
                GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D,
                frameTexs[i],
                0,
            )
        }

        val mFbo = IntArray(1)
        val mTex = IntArray(1)
        GLES30.glGenFramebuffers(1, mFbo, 0)
        GLES30.glGenTextures(1, mTex, 0)
        motionFbo = mFbo[0]
        motionTex = mTex[0]
        configureRgbaTex(motionTex, motionW, motionH)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, motionFbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            motionTex,
            0,
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun configureRgbaTex(texId: Int, w: Int, h: Int) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA8,
            w,
            h,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            null,
        )
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
    }

    private fun setupDecoderSurfaceTexture() {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        oesTexId = tex[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)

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
        if (windowSurface == EGL14.EGL_NO_SURFACE || eglDisplay == EGL14.EGL_NO_DISPLAY) return
        EGL14.eglMakeCurrent(eglDisplay, windowSurface, windowSurface, eglContext)

        val passStartNs = System.nanoTime()
        val cfg = config

        // 1. Source frame capture (either built-in 24/30fps calibration shader or ExoPlayer OES SurfaceTexture)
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

        // 3. Target FPS output pacing check (e.g. 48/60/90/120 FPS)
        val minRenderStepNs = if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) {
            // Subtract tiny 1.2ms tolerance so 120Hz VSync (~8.33ms) never misses a swap due to jitter
            (MemcMath.targetFrameIntervalNs(cfg.targetFps) - 1_200_000L).coerceAtLeast(2_000_000L)
        } else {
            0L
        }

        val shouldSwap = if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) {
            lastRenderSwapNs == 0L || (nowNs - lastRenderSwapNs) >= minRenderStepNs
        } else {
            // Source mode: still refresh on new source frames or periodic UI keep-alive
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

            _telemetry.value = MemcTelemetry(
                sourceFps = measuredSrcFps,
                targetOutputFps = targetOut,
                actualRenderFps = measuredRenderFps,
                synthesizedFramesPerSec = synthFps,
                gpuPassTimeMs = avgGpuMs,
                interpolationRatio = ratio,
                activePipelineLabel = when {
                    !cfg.enabled -> "Bypassed (Native Source)"
                    cfg.splitComparison -> "A/B Split: Raw ${measuredSrcFps.roundToInt()}fps | MEMC ${targetOut.roundToInt()}fps"
                    else -> "GPU Optical Flow ME+MC (${cfg.preset.label})"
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
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frameFbos[currIdx])
        GLES30.glViewport(0, 0, fboW, fboH)
        GLES30.glUseProgram(progCalibration)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progCalibration, "uTexMatrix"), 1, false, identityMatrix, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progCalibration, "uTimeSec"), patternTimeSec)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progCalibration, "uAspect"), fboW.toFloat() / fboH.toFloat())
        drawQuad()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun captureExoPlayerOesFrame(nowNs: Long) {
        if (progOesCopy == 0) return
        val st = decoderSurfaceTexture ?: return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(oesTexMatrix)
        }.onFailure { return }

        advanceSourceRing(nowNs)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, frameFbos[currIdx])
        GLES30.glViewport(0, 0, fboW, fboH)
        GLES30.glUseProgram(progOesCopy)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progOesCopy, "uTexMatrix"), 1, false, oesTexMatrix, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTexId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progOesCopy, "uOesTex"), 0)
        drawQuad()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun runMotionEstimationPass(cfg: MemcConfig) {
        if (progMotionEst == 0) return
        val prevIdx = 1 - currIdx
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, motionFbo)
        GLES30.glViewport(0, 0, motionW, motionH)
        GLES30.glUseProgram(progMotionEst)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progMotionEst, "uTexMatrix"), 1, false, identityMatrix, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexs[prevIdx])
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progMotionEst, "uPrevTex"), 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexs[currIdx])
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progMotionEst, "uCurrTex"), 1)

        GLES30.glUniform2f(GLES30.glGetUniformLocation(progMotionEst, "uTexelSize"), 1f / fboW, 1f / fboH)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionEst, "uSearchRadius"), cfg.motionSearchRadius)
        drawQuad()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
    }

    private fun runMotionCompensationToScreen(cfg: MemcConfig, alpha: Float) {
        if (progMotionComp == 0) return
        val prevIdx = 1 - currIdx
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, outputWidth, outputHeight)
        GLES30.glClearColor(0.02f, 0.02f, 0.04f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val vp = MemcMath.computeAspectFitViewport(
            videoWidth = if (calibrationModeActive) 1920 else videoWidth,
            videoHeight = if (calibrationModeActive) 1080 else videoHeight,
            surfaceWidth = outputWidth,
            surfaceHeight = outputHeight,
            aspectMode = aspectMode,
        )
        GLES30.glViewport(vp[0], vp[1], vp[2], vp[3])

        GLES30.glUseProgram(progMotionComp)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(progMotionComp, "uTexMatrix"), 1, false, identityMatrix, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexs[prevIdx])
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progMotionComp, "uPrevTex"), 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frameTexs[currIdx])
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progMotionComp, "uCurrTex"), 1)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, motionTex)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(progMotionComp, "uMotionTex"), 2)

        GLES30.glUniform2f(GLES30.glGetUniformLocation(progMotionComp, "uTexelSize"), 1f / fboW, 1f / fboH)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(progMotionComp, "uMotionTexelSize"), 1f / motionW, 1f / motionH)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uSearchRadius"), cfg.motionSearchRadius)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uAlpha"), alpha)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uDeBlur"), (cfg.deBlur / 10f).coerceIn(0f, 1f))
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uSceneCutThreshold"), cfg.sceneCutThreshold)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uClearMotionBfi"), (cfg.clearMotionBfi / 100f).coerceIn(0f, 0.35f))
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uMemcEnabled"), if (cfg.enabled && cfg.targetFps != MemcTargetFps.SOURCE) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uSplitCompare"), if (cfg.splitComparison) 1f else 0f)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(progMotionComp, "uSplitPos"), 0.5f)
        drawQuad()
    }

    private fun drawQuad() {
        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindVertexArray(0)
    }

    private fun buildProgram(
        vertSrc: String,
        fragSrc: String,
        bindQuadAttribs: Boolean = false,
    ): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        if (bindQuadAttribs) {
            GLES30.glBindAttribLocation(prog, 0, "aPos")
            GLES30.glBindAttribLocation(prog, 1, "aTexCoord")
        }
        GLES30.glLinkProgram(prog)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linked, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (linked[0] == 0) {
            android.util.Log.e("MemcGlRenderer", "Program link error: " + GLES30.glGetProgramInfoLog(prog))
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            android.util.Log.e("MemcGlRenderer", "Shader compile error: " + GLES30.glGetShaderInfoLog(shader))
            GLES30.glDeleteShader(shader)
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
}
