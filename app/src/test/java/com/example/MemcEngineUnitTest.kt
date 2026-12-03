package com.example

import com.example.memc.MemcMath
import com.example.model.DisplayModeSummary
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import com.example.model.NavDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemcEngineUnitTest {

    @Test
    fun navigationAndPresets_areConfiguredFor120FpsMemc() {
        assertEquals(
            listOf(
                NavDestination.PLAYER,
                NavDestination.LIBRARY,
                NavDestination.MEMC_STUDIO,
                NavDestination.DISPLAY_INFO,
            ),
            NavDestination.entries,
        )

        val off = MemcConfig.forPreset(MemcPreset.OFF)
        val cinema120 = MemcConfig.forPreset(MemcPreset.CINEMA_24_TO_120)
        val sports120 = MemcConfig.forPreset(MemcPreset.SPORTS_120)

        assertFalse(off.enabled)
        assertEquals(MemcTargetFps.SOURCE, off.targetFps)

        assertTrue(cinema120.enabled)
        assertEquals(MemcTargetFps.FPS_120, cinema120.targetFps)
        assertTrue(sports120.motionSearchRadius > cinema120.motionSearchRadius)
    }

    @Test
    fun interpolationAlpha_interpolatesSmoothlyFrom24To120Fps() {
        val cfg = MemcConfig(
            enabled = true,
            preset = MemcPreset.CINEMA_24_TO_120,
            targetFps = MemcTargetFps.FPS_120,
            deJudder = 10f,
        )
        val interval24Ns = 41_666_667L // ~24 fps

        val alphaStart = MemcMath.computeInterpolationAlpha(0L, interval24Ns, cfg, 24f)
        val alphaMid = MemcMath.computeInterpolationAlpha(interval24Ns / 2L, interval24Ns, cfg, 24f)
        val alphaEnd = MemcMath.computeInterpolationAlpha(interval24Ns, interval24Ns, cfg, 24f)

        assertEquals(0f, alphaStart, 0.05f)
        assertTrue(alphaMid in 0.35f..0.65f)
        assertEquals(1f, alphaEnd, 0.05f)

        // When disabled, snaps directly to decoded frame (1.0f)
        val bypassed = MemcMath.computeInterpolationAlpha(
            elapsedSinceSourceNs = interval24Ns / 2L,
            sourceIntervalNs = interval24Ns,
            config = cfg.copy(enabled = false),
            measuredSourceFps = 24f,
        )
        assertEquals(1f, bypassed, 0.001f)
    }

    @Test
    fun selectPreferredDisplayMode_chooses120HzModeWhenAvailable() {
        val modes = listOf(
            DisplayModeSummary(modeId = 1, width = 1920, height = 1080, refreshRateHz = 60f, isActive = true),
            DisplayModeSummary(modeId = 2, width = 1920, height = 1080, refreshRateHz = 120f, isActive = false),
            DisplayModeSummary(modeId = 3, width = 3840, height = 2160, refreshRateHz = 60f, isActive = false),
        )
        val chosen = MemcMath.selectPreferredDisplayModeId(modes, 1920, 1080, 120f)
        assertEquals(2, chosen)
    }

    @Test
    fun aspectFitViewport_preservesVideoAspectInsideTvScreen() {
        // 16:9 video inside 4:3 screen -> letterboxed vertically
        val vp = MemcMath.computeAspectFitViewport(1920, 1080, 1600, 1200)
        assertEquals(0, vp[0])
        assertEquals(150, vp[1])
        assertEquals(1600, vp[2])
        assertEquals(900, vp[3])
    }
}
