package com.example.model

object BuiltInPresets {

    private fun curve(vararg anchors: Pair<Int, Float>): List<Float> {
        val sorted = anchors.sortedBy { it.first }
        return EqFrequencies.BANDS_31.map { hz ->
            val logHz = kotlin.math.ln(hz.toFloat())
            val rightIdx = sorted.indexOfFirst { it.first >= hz }
            when {
                rightIdx <= 0 -> sorted.first().second
                sorted[rightIdx].first == hz -> sorted[rightIdx].second
                else -> {
                    val (f0, g0) = sorted[rightIdx - 1]
                    val (f1, g1) = sorted[rightIdx]
                    val t = ((logHz - kotlin.math.ln(f0.toFloat())) /
                        (kotlin.math.ln(f1.toFloat()) - kotlin.math.ln(f0.toFloat()))).coerceIn(0f, 1f)
                    g0 * (1f - t) + g1 * t
                }
            }
        }
    }

    val ALL: List<EqualizerPreset> = listOf(
        EqualizerPreset(
            id = "normal",
            name = "Normal",
            description = "Balanced studio warmth with gentle low & air lift",
            bands31Db = curve(20 to 1.0f, 63 to 1.5f, 250 to 0.5f, 1000 to 0f, 4000 to 1.0f, 12500 to 1.5f, 20000 to 1.0f),
        ),
        EqualizerPreset(
            id = "flat",
            name = "Flat",
            description = "Transparent 0.0 dB reference response across 20Hz–20kHz",
            bands31Db = List(31) { 0f },
        ),
        EqualizerPreset(
            id = "rock",
            name = "Rock",
            description = "Punchy kick drums, crisp electric guitars & bright cymbals",
            bands31Db = curve(20 to 4.5f, 63 to 5.0f, 160 to 2.5f, 500 to -1.5f, 1000 to 0.5f, 3150 to 4.0f, 8000 to 5.5f, 16000 to 4.5f),
        ),
        EqualizerPreset(
            id = "pop",
            name = "Pop",
            description = "Forward vocals with clean sub-bass and shimmering highs",
            bands31Db = curve(20 to 2.0f, 63 to 3.5f, 250 to 1.0f, 1000 to 2.5f, 3150 to 4.0f, 8000 to 3.5f, 16000 to 2.5f),
        ),
        EqualizerPreset(
            id = "jazz",
            name = "Jazz",
            description = "Rich upright bass, warm brass mids & airy ride detail",
            bands31Db = curve(20 to 2.5f, 80 to 3.5f, 315 to 2.0f, 1000 to 1.5f, 3150 to 2.5f, 8000 to 3.5f, 16000 to 3.0f),
        ),
        EqualizerPreset(
            id = "classical",
            name = "Classical",
            description = "Natural concert-hall string presence & deep orchestral lows",
            bands31Db = curve(20 to 3.0f, 63 to 2.5f, 250 to 0f, 1000 to 0.5f, 3150 to 2.0f, 8000 to 4.0f, 16000 to 4.5f),
        ),
        EqualizerPreset(
            id = "dance",
            name = "Dance",
            description = "Deep club sub-bass energy & crisp electronic hi-hats",
            bands31Db = curve(20 to 7.0f, 50 to 8.0f, 125 to 5.0f, 500 to -1.0f, 1600 to 2.0f, 6300 to 5.5f, 16000 to 6.0f),
        ),
        EqualizerPreset(
            id = "movie",
            name = "Movie",
            description = "Clear TV dialogue mixed with dramatic LFE rumble",
            bands31Db = curve(20 to 5.5f, 63 to 5.0f, 250 to 0.5f, 1250 to 3.0f, 3150 to 4.5f, 8000 to 3.0f, 16000 to 2.0f),
        ),
        EqualizerPreset(
            id = "cinema",
            name = "Cinema",
            description = "Wide theatrical impact with sub-harmonic depth & sparkle",
            bands31Db = curve(20 to 7.5f, 50 to 6.5f, 160 to 2.0f, 1000 to 2.5f, 3150 to 5.0f, 10000 to 4.5f, 20000 to 3.5f),
        ),
        EqualizerPreset(
            id = "gaming",
            name = "Gaming",
            description = "Heightened footsteps, directional cues & explosive bass",
            bands31Db = curve(20 to 4.5f, 63 to 5.5f, 315 to -1.5f, 1600 to 3.5f, 4000 to 6.0f, 10000 to 5.0f, 16000 to 3.5f),
        ),
        EqualizerPreset(
            id = "vocal",
            name = "Vocal",
            description = "Focused 1kHz–5kHz speech & vocal intelligibility",
            bands31Db = curve(20 to -3.0f, 80 to -2.0f, 250 to 1.0f, 1000 to 4.5f, 2500 to 6.0f, 5000 to 4.5f, 12500 to 2.0f),
        ),
        EqualizerPreset(
            id = "bass_boost",
            name = "Bass Boost",
            description = "Heavy sub-20Hz–160Hz low-end power with clean mids",
            bands31Db = curve(20 to 9.5f, 40 to 10.0f, 80 to 8.5f, 160 to 5.0f, 400 to 0.5f, 1000 to 0f, 8000 to 1.5f),
        ),
        EqualizerPreset(
            id = "night_mode",
            name = "Night Mode",
            description = "Tamed deep rumble with boosted whisper-level dialogue clarity",
            bands31Db = curve(20 to -6.0f, 63 to -4.5f, 200 to -1.0f, 1250 to 3.5f, 3150 to 4.5f, 8000 to 1.5f, 16000 to -1.0f),
        ),
    )
}
