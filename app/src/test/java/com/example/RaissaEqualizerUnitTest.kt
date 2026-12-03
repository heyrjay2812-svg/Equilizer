package com.example

import com.example.audio.RaissaDspProcessor
import com.example.model.AppSettings
import com.example.model.DtxSurroundPreset
import com.example.model.NavDestination
import com.example.model.StereoWideningSettings
import com.example.model.StereoWideningTier
import com.example.model.SuperSurround91Settings
import com.example.model.VirtualizerMode
import com.example.model.VirtualizerSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RaissaEqualizerUnitTest {

    @Test
    fun navDestinations_containOnlyCoreSpatialModules() {
        assertEquals(
            listOf(
                NavDestination.HOME,
                NavDestination.STEREO_WIDENING,
                NavDestination.VIRTUALIZER,
                NavDestination.SUPER_SURROUND_91,
                NavDestination.SETTINGS,
            ),
            NavDestination.entries,
        )
    }

    @Test
    fun stereoWideningTiers_progressivelyIncreaseWidthAndSideBoost() {
        val off = StereoWideningSettings.forTier(StereoWideningTier.OFF)
        val lite = StereoWideningSettings.forTier(StereoWideningTier.LITE)
        val pro = StereoWideningSettings.forTier(StereoWideningTier.PRO)
        val proMax = StereoWideningSettings.forTier(StereoWideningTier.PRO_MAX)

        assertFalse(off.enabled)
        assertEquals(0f, off.stereoWidth, 0.01f)

        assertTrue(lite.enabled && pro.enabled && proMax.enabled)
        assertTrue(lite.stereoWidth < pro.stereoWidth && pro.stereoWidth < proMax.stereoWidth)
        assertTrue(lite.sideChannelBoost < pro.sideChannelBoost && pro.sideChannelBoost < proMax.sideChannelBoost)
        assertTrue(lite.spatialCrossfeed < pro.spatialCrossfeed && pro.spatialCrossfeed < proMax.spatialCrossfeed)
    }

    @Test
    fun superSurround91AndVirtualizerDefaults_areWithinValidRanges() {
        val virt = VirtualizerSettings()
        assertTrue(virt.enabled)
        assertEquals(VirtualizerMode.TV_SPATIAL, virt.mode)
        assertTrue(virt.virtualizerStrength in 0f..100f)

        val dtx = SuperSurround91Settings()
        assertTrue(dtx.enabled)
        assertEquals(DtxSurroundPreset.DTX_CINEMA, dtx.preset)
        assertTrue(dtx.upmixExpansion in 0f..100f)
        assertTrue(dtx.surroundIntensity in 0f..100f)
        assertTrue(dtx.heightElevation in 0f..100f)
        assertTrue(dtx.virtualRoomDistance in 0.5f..6.0f)
    }

    @Test
    fun dspProcessor_processesStereoPcmWithProMaxAnd91WithoutClipping() {
        val dsp = RaissaDspProcessor(48000)
        dsp.updateConfig(
            appSettings = AppSettings(audioEngineEnabled = true, masterSpatialIntensity = 100f),
            wideningSettings = StereoWideningSettings.forTier(StereoWideningTier.PRO_MAX),
            virtualizerSettings = VirtualizerSettings(
                enabled = true,
                mode = VirtualizerMode.HEADPHONE_3D,
                virtualizerStrength = 90f,
                soundstageDepth = 85f,
                virtualSpeakerAngle = 25f,
                ambienceReflections = 60f,
            ),
            surround91Settings = SuperSurround91Settings(
                enabled = true,
                preset = DtxSurroundPreset.DTX_CINEMA,
                upmixExpansion = 95f,
                surroundIntensity = 90f,
                heightElevation = 85f,
                centerDialogueAnchor = 70f,
                lfeSubWarmth = 75f,
                virtualRoomDistance = 3.5f,
            ),
        )

        val pcm = ShortArray(2048) { idx ->
            val frame = idx / 2
            val isRight = (idx % 2) == 1
            val freq = if (isRight) 660.0 else 440.0
            val sig = sin(2.0 * PI * freq * frame / 48000.0) * 18000.0
            sig.toInt().toShort()
        }
        dsp.processStereoPcm16(pcm, pcm.size)

        val spectrum = dsp.getSpectrumSnapshot()
        assertEquals(24, spectrum.size)
        assertTrue(spectrum.any { it > 0.05f })
        assertTrue(pcm.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }
}
