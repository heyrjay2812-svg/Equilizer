package com.example.memc

import com.example.model.DisplayModeSummary
import com.example.model.MemcConfig
import com.example.model.MemcTargetFps
import com.example.model.VideoAspectMode
import kotlin.math.abs
import kotlin.math.roundToInt

object MemcMath {

    /**
     * Computes fractional interpolation alpha in [0f, 1f] between texPrev (0.0) and texCurr (1.0).
     * When MEMC is disabled or target FPS <= source FPS, snaps to nearest frame (1.0f) so zero
     * synthetic blending occurs.
     */
    fun computeInterpolationAlpha(
        elapsedSinceSourceNs: Long,
        sourceIntervalNs: Long,
        config: MemcConfig,
        measuredSourceFps: Float,
    ): Float {
        if (!config.enabled || config.targetFps == MemcTargetFps.SOURCE || config.deJudder <= 0.05f) {
            return 1.0f
        }
        val targetFps = config.targetFps.fps
        if (measuredSourceFps > 1f && targetFps <= measuredSourceFps + 1f) {
            return 1.0f
        }
        val safeInterval = sourceIntervalNs.coerceIn(4_000_000L, 120_000_000L)
        val rawPhase = (elapsedSinceSourceNs.toFloat() / safeInterval.toFloat()).coerceIn(0f, 1f)

        val stepCount = if (measuredSourceFps > 1f) {
            (targetFps / measuredSourceFps).coerceIn(1f, 8f)
        } else {
            5f
        }
        val quantized = if (stepCount > 1.1f) {
            (rawPhase * stepCount).roundToInt() / stepCount
        } else {
            rawPhase
        }.coerceIn(0f, 1f)

        val authority = (config.deJudder / 10f).coerceIn(0f, 1f)
        return (1f - authority) * 1.0f + authority * quantized
    }

    fun targetFrameIntervalNs(targetFps: MemcTargetFps): Long {
        val fps = if (targetFps == MemcTargetFps.SOURCE) 60f else targetFps.fps
        return (1_000_000_000.0 / fps.coerceIn(24f, 120f)).toLong()
    }

    fun selectPreferredDisplayModeId(
        modes: List<DisplayModeSummary>,
        currentWidth: Int,
        currentHeight: Int,
        targetFps: Float,
    ): Int? {
        if (modes.isEmpty()) return null
        val sameRes = modes.filter { it.width == currentWidth && it.height == currentHeight }
        val pool = sameRes.ifEmpty { modes }
        val desired = targetFps.coerceIn(48f, 120f)
        val meetingTarget = pool.filter { it.refreshRateHz >= desired - 1f }
        val chosen = if (meetingTarget.isNotEmpty()) {
            meetingTarget.minByOrNull { abs(it.refreshRateHz - desired) }
        } else {
            pool.maxByOrNull { it.refreshRateHz }
        }
        return chosen?.modeId
    }

    /**
     * Computes GL viewport rectangle (x, y, width, height) inside the view surface,
     * supporting both FIT (letterbox/pillarbox) and FILL (center-crop full TV screen).
     */
    fun computeAspectFitViewport(
        videoWidth: Int,
        videoHeight: Int,
        surfaceWidth: Int,
        surfaceHeight: Int,
        aspectMode: VideoAspectMode = VideoAspectMode.FIT,
    ): IntArray {
        if (videoWidth <= 0 || videoHeight <= 0 || surfaceWidth <= 0 || surfaceHeight <= 0) {
            return intArrayOf(0, 0, surfaceWidth.coerceAtLeast(1), surfaceHeight.coerceAtLeast(1))
        }
        val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
        val surfaceAspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
        return if (aspectMode == VideoAspectMode.FIT) {
            if (videoAspect > surfaceAspect) {
                val h = (surfaceWidth / videoAspect).roundToInt().coerceIn(1, surfaceHeight)
                val y = (surfaceHeight - h) / 2
                intArrayOf(0, y, surfaceWidth, h)
            } else {
                val w = (surfaceHeight * videoAspect).roundToInt().coerceIn(1, surfaceWidth)
                val x = (surfaceWidth - w) / 2
                intArrayOf(x, 0, w, surfaceHeight)
            }
        } else {
            // FILL / center-crop
            if (videoAspect > surfaceAspect) {
                val w = (surfaceHeight * videoAspect).roundToInt().coerceAtLeast(surfaceWidth)
                val x = (surfaceWidth - w) / 2
                intArrayOf(x, 0, w, surfaceHeight)
            } else {
                val h = (surfaceWidth / videoAspect).roundToInt().coerceAtLeast(surfaceHeight)
                val y = (surfaceHeight - h) / 2
                intArrayOf(0, y, surfaceWidth, h)
            }
        }
    }

    fun formatDurationMs(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
