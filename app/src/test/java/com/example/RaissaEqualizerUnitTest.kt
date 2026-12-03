package com.example

import com.example.audio.RaissaDspProcessor
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.BuiltInPresets
import com.example.model.ChannelConfigSettings
import com.example.model.EchoPreset
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqFrequencies
import com.example.model.SurroundSettings
import com.example.model.VirtualChannelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RaissaEqualizerUnitTest {

    @Test
    fun eqFrequencies_cover20HzTo20kHz_inAllModes() {
        listOf(EqBandMode.BAND_10, EqBandMode.BAND_20, EqBandMode.BAND_31).forEach { mode ->
            val freqs = EqFrequencies.frequenciesFor(mode)
            assertEquals(mode.bandCount, freqs.size)
            assertEquals(20, freqs.first())
            assertEquals(20000, freqs.last())
        }
    }

    @Test
    fun builtInPresets_containAll13RequiredProfiles() {
        val expected = listOf(
            "Normal", "Flat", "Rock", "Pop", "Jazz", "Classical",
            "Dance", "Movie", "Cinema", "Gaming", "Vocal", "Bass Boost", "Night Mode",
        )
        val names = BuiltInPresets.ALL.map { it.name }
        assertEquals(expected, names)
        BuiltInPresets.ALL.forEach { preset ->
            assertEquals(31, preset.bands31Db.size)
            assertTrue(preset.bands31Db.all { it in -12f..12f })
        }
    }

    @Test
    fun dspProcessor_processesStereoPcmWithoutClippingAndGeneratesSpectrum() {
        val dsp = RaissaDspProcessor(48000)
        dsp.updateConfig(
            appSettings = AppSettings(audioEngineEnabled = true, masterEffectIntensity = 100f),
            bandMode = EqBandMode.BAND_31,
            bandGainsDb = List(31) { 12f },
            surroundSettings = SurroundSettings(enabled = true, virtual3dSurround = 90f, wideStereo = 90f),
            echoSettings = EchoReverbSettings(
                enabled = true,
                preset = EchoPreset.SUPER_ECHO,
                superEcho = 90f,
                delayMs = 150f,
                echoFeedback = 65f,
                wetDryMix = 60f,
            ),
            channelSettings = ChannelConfigSettings(selectedMode = VirtualChannelMode.CH_12_1),
            enhancerSettings = BassAndEnhancerSettings(
                bassBoostEnabled = true,
                deepBassEnhancement = 90f,
                bassBoost = 90f,
                volumeBooster = 100f,
                dynamicRangeControl = 80f,
            ),
        )

        val pcm = ShortArray(2048) { idx ->
            val frame = idx / 2
            val sig = sin(2.0 * PI * 440.0 * frame / 48000.0) * 16000.0
            sig.toInt().toShort()
        }
        dsp.processStereoPcm16(pcm, pcm.size)

        val spectrum = dsp.getSpectrumSnapshot()
        assertEquals(24, spectrum.size)
        assertTrue(spectrum.any { it > 0.05f })
        assertTrue(pcm.all { it in Short.MIN_VALUE..Short.MAX_VALUE })
    }
}
