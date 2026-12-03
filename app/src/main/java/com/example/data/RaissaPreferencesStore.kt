package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AppSettings
import com.example.model.BassAndEnhancerSettings
import com.example.model.BuiltInPresets
import com.example.model.ChannelConfigSettings
import com.example.model.EchoPreset
import com.example.model.EchoReverbSettings
import com.example.model.EqBandMode
import com.example.model.EqualizerPreset
import com.example.model.OutputProfile
import com.example.model.SurroundMode
import com.example.model.SurroundSettings
import com.example.model.VirtualChannelMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.raissaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "raissa_equalizer_prefs",
)

data class PersistedAudioState(
    val appSettings: AppSettings = AppSettings(),
    val bandMode: EqBandMode = EqBandMode.BAND_10,
    val activePresetName: String = "Normal",
    val bands31Db: List<Float> = BuiltInPresets.ALL.first().bands31Db,
    val customPresets: List<EqualizerPreset> = emptyList(),
    val surround: SurroundSettings = SurroundSettings(),
    val echo: EchoReverbSettings = EchoReverbSettings(),
    val channelConfig: ChannelConfigSettings = ChannelConfigSettings(),
    val enhancer: BassAndEnhancerSettings = BassAndEnhancerSettings(),
)

class RaissaPreferencesStore(private val context: Context) {

    private object Keys {
        val ENGINE_ENABLED = booleanPreferencesKey("engine_enabled")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val DEFAULT_PRESET = stringPreferencesKey("default_preset")
        val OUTPUT_PROFILE = stringPreferencesKey("output_profile")
        val OUTPUT_DEVICE_ID = intPreferencesKey("output_device_id")
        val MASTER_INTENSITY = floatPreferencesKey("master_intensity")
        val ATTACH_SYSTEM = booleanPreferencesKey("attach_system")

        val BAND_MODE = stringPreferencesKey("band_mode")
        val ACTIVE_PRESET = stringPreferencesKey("active_preset")
        val BANDS_31_JSON = stringPreferencesKey("bands_31_json")
        val CUSTOM_PRESETS_JSON = stringPreferencesKey("custom_presets_json")

        val SURROUND_JSON = stringPreferencesKey("surround_json")
        val ECHO_JSON = stringPreferencesKey("echo_json")
        val CHANNEL_JSON = stringPreferencesKey("channel_json")
        val ENHANCER_JSON = stringPreferencesKey("enhancer_json")
    }

    val appSettingsFlow: Flow<AppSettings> = context.raissaDataStore.data.map { prefs ->
        parseAppSettings(prefs)
    }

    val fullStateFlow: Flow<PersistedAudioState> = context.raissaDataStore.data.map { prefs ->
        val app = parseAppSettings(prefs)
        val bandMode = runCatching {
            EqBandMode.valueOf(prefs[Keys.BAND_MODE] ?: EqBandMode.BAND_10.name)
        }.getOrDefault(EqBandMode.BAND_10)

        val defaultCurve = BuiltInPresets.ALL.firstOrNull { it.name == app.defaultPresetName }?.bands31Db
            ?: BuiltInPresets.ALL.first().bands31Db

        val bands31 = prefs[Keys.BANDS_31_JSON]?.let { parseFloatList(it) }
            ?.takeIf { it.size == 31 } ?: defaultCurve

        PersistedAudioState(
            appSettings = app,
            bandMode = bandMode,
            activePresetName = prefs[Keys.ACTIVE_PRESET] ?: app.defaultPresetName,
            bands31Db = bands31,
            customPresets = parseCustomPresets(prefs[Keys.CUSTOM_PRESETS_JSON]),
            surround = parseSurround(prefs[Keys.SURROUND_JSON]),
            echo = parseEcho(prefs[Keys.ECHO_JSON]),
            channelConfig = parseChannel(prefs[Keys.CHANNEL_JSON]),
            enhancer = parseEnhancer(prefs[Keys.ENHANCER_JSON]),
        )
    }

    suspend fun saveFullState(state: PersistedAudioState) {
        context.raissaDataStore.edit { prefs ->
            prefs[Keys.ENGINE_ENABLED] = state.appSettings.audioEngineEnabled
            prefs[Keys.AUTO_START] = state.appSettings.autoStartOnBoot
            prefs[Keys.DEFAULT_PRESET] = state.appSettings.defaultPresetName
            prefs[Keys.OUTPUT_PROFILE] = state.appSettings.outputProfile.name
            if (state.appSettings.selectedOutputDeviceId != null) {
                prefs[Keys.OUTPUT_DEVICE_ID] = state.appSettings.selectedOutputDeviceId
            } else {
                prefs.remove(Keys.OUTPUT_DEVICE_ID)
            }
            prefs[Keys.MASTER_INTENSITY] = state.appSettings.masterEffectIntensity
            prefs[Keys.ATTACH_SYSTEM] = state.appSettings.attachToSystemSession

            prefs[Keys.BAND_MODE] = state.bandMode.name
            prefs[Keys.ACTIVE_PRESET] = state.activePresetName
            prefs[Keys.BANDS_31_JSON] = encodeFloatList(state.bands31Db)
            prefs[Keys.CUSTOM_PRESETS_JSON] = encodeCustomPresets(state.customPresets)
            prefs[Keys.SURROUND_JSON] = encodeSurround(state.surround)
            prefs[Keys.ECHO_JSON] = encodeEcho(state.echo)
            prefs[Keys.CHANNEL_JSON] = encodeChannel(state.channelConfig)
            prefs[Keys.ENHANCER_JSON] = encodeEnhancer(state.enhancer)
        }
    }

    suspend fun resetAll() {
        context.raissaDataStore.edit { it.clear() }
    }

    private fun parseAppSettings(prefs: Preferences): AppSettings = AppSettings(
        audioEngineEnabled = prefs[Keys.ENGINE_ENABLED] ?: true,
        autoStartOnBoot = prefs[Keys.AUTO_START] ?: false,
        defaultPresetName = prefs[Keys.DEFAULT_PRESET] ?: "Normal",
        outputProfile = runCatching {
            OutputProfile.valueOf(prefs[Keys.OUTPUT_PROFILE] ?: OutputProfile.TV.name)
        }.getOrDefault(OutputProfile.TV),
        selectedOutputDeviceId = prefs[Keys.OUTPUT_DEVICE_ID],
        masterEffectIntensity = prefs[Keys.MASTER_INTENSITY] ?: 100f,
        attachToSystemSession = prefs[Keys.ATTACH_SYSTEM] ?: false,
    )

    private fun encodeFloatList(list: List<Float>): String =
        JSONArray().apply { list.forEach { put(it.toDouble()) } }.toString()

    private fun parseFloatList(raw: String): List<Float> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { i -> arr.getDouble(i).toFloat() }
    }.getOrDefault(emptyList())

    private fun encodeCustomPresets(list: List<EqualizerPreset>): String =
        JSONArray().apply {
            list.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("desc", p.description)
                    put("bands", JSONArray().apply { p.bands31Db.forEach { put(it.toDouble()) } })
                })
            }
        }.toString()

    private fun parseCustomPresets(raw: String?): List<EqualizerPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val bArr = o.getJSONArray("bands")
                val bands = List(bArr.length()) { j -> bArr.getDouble(j).toFloat() }
                EqualizerPreset(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    description = o.optString("desc", "Custom equalizer curve"),
                    bands31Db = if (bands.size == 31) bands else List(31) { 0f },
                    isCustom = true,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeSurround(s: SurroundSettings): String = JSONObject().apply {
        put("en", s.enabled)
        put("v3d", s.virtual3dSurround.toDouble())
        put("sp", s.spatialEnhancement.toDouble())
        put("ws", s.wideStereo.toDouble())
        put("pos", s.virtualSpeakerPosition.toDouble())
        put("fr", s.frontRearSimulation.toDouble())
        put("side", s.sideSurroundSimulation.toDouble())
        put("ht", s.heightChannelSimulation.toDouble())
        put("dep", s.surroundDepth.toDouble())
        put("wid", s.surroundWidth.toDouble())
        put("int", s.spatialIntensity.toDouble())
        put("mode", s.mode.name)
    }.toString()

    private fun parseSurround(raw: String?): SurroundSettings {
        if (raw.isNullOrBlank()) return SurroundSettings()
        return runCatching {
            val o = JSONObject(raw)
            SurroundSettings(
                enabled = o.optBoolean("en", true),
                virtual3dSurround = o.optDouble("v3d", 45.0).toFloat(),
                spatialEnhancement = o.optDouble("sp", 40.0).toFloat(),
                wideStereo = o.optDouble("ws", 35.0).toFloat(),
                virtualSpeakerPosition = o.optDouble("pos", 0.0).toFloat(),
                frontRearSimulation = o.optDouble("fr", 15.0).toFloat(),
                sideSurroundSimulation = o.optDouble("side", 35.0).toFloat(),
                heightChannelSimulation = o.optDouble("ht", 25.0).toFloat(),
                surroundDepth = o.optDouble("dep", 40.0).toFloat(),
                surroundWidth = o.optDouble("wid", 50.0).toFloat(),
                spatialIntensity = o.optDouble("int", 45.0).toFloat(),
                mode = runCatching { SurroundMode.valueOf(o.optString("mode")) }
                    .getOrDefault(SurroundMode.HOME_THEATRE),
            )
        }.getOrDefault(SurroundSettings())
    }

    private fun encodeEcho(e: EchoReverbSettings): String = JSONObject().apply {
        put("en", e.enabled)
        put("pre", e.preset.name)
        put("se", e.superEcho.toDouble())
        put("de", e.deepEcho.toDouble())
        put("ce", e.cinemaEcho.toDouble())
        put("hr", e.hallReverb.toDouble())
        put("sr", e.studioReverb.toDouble())
        put("rr", e.roomReverb.toDouble())
        put("del", e.delayMs.toDouble())
        put("fb", e.echoFeedback.toDouble())
        put("ei", e.echoIntensity.toDouble())
        put("rd", e.reverbDepth.toDouble())
        put("wd", e.wetDryMix.toDouble())
    }.toString()

    private fun parseEcho(raw: String?): EchoReverbSettings {
        if (raw.isNullOrBlank()) return EchoReverbSettings()
        return runCatching {
            val o = JSONObject(raw)
            EchoReverbSettings(
                enabled = o.optBoolean("en", false),
                preset = runCatching { EchoPreset.valueOf(o.optString("pre")) }
                    .getOrDefault(EchoPreset.OFF),
                superEcho = o.optDouble("se", 0.0).toFloat(),
                deepEcho = o.optDouble("de", 0.0).toFloat(),
                cinemaEcho = o.optDouble("ce", 0.0).toFloat(),
                hallReverb = o.optDouble("hr", 20.0).toFloat(),
                studioReverb = o.optDouble("sr", 15.0).toFloat(),
                roomReverb = o.optDouble("rr", 10.0).toFloat(),
                delayMs = o.optDouble("del", 180.0).toFloat(),
                echoFeedback = o.optDouble("fb", 32.0).toFloat(),
                echoIntensity = o.optDouble("ei", 35.0).toFloat(),
                reverbDepth = o.optDouble("rd", 30.0).toFloat(),
                wetDryMix = o.optDouble("wd", 25.0).toFloat(),
            )
        }.getOrDefault(EchoReverbSettings())
    }

    private fun encodeChannel(c: ChannelConfigSettings): String = JSONObject().apply {
        put("mode", c.selectedMode.name)
        put("sim", c.virtualSpeakerSimulation)
        put("int", c.surroundIntensity.toDouble())
        put("dist", c.speakerDistanceMeters.toDouble())
        put("bal", c.frontRearBalance.toDouble())
        put("up", c.channelUpmixing.toDouble())
        put("exp", c.spatialExpansion.toDouble())
    }.toString()

    private fun parseChannel(raw: String?): ChannelConfigSettings {
        if (raw.isNullOrBlank()) return ChannelConfigSettings()
        return runCatching {
            val o = JSONObject(raw)
            ChannelConfigSettings(
                selectedMode = runCatching { VirtualChannelMode.valueOf(o.optString("mode")) }
                    .getOrDefault(VirtualChannelMode.CH_5_1),
                virtualSpeakerSimulation = o.optBoolean("sim", true),
                surroundIntensity = o.optDouble("int", 55.0).toFloat(),
                speakerDistanceMeters = o.optDouble("dist", 2.4).toFloat(),
                frontRearBalance = o.optDouble("bal", 0.0).toFloat(),
                channelUpmixing = o.optDouble("up", 60.0).toFloat(),
                spatialExpansion = o.optDouble("exp", 50.0).toFloat(),
            )
        }.getOrDefault(ChannelConfigSettings())
    }

    private fun encodeEnhancer(b: BassAndEnhancerSettings): String = JSONObject().apply {
        put("bbEn", b.bassBoostEnabled)
        put("deep", b.deepBassEnhancement.toDouble())
        put("bb", b.bassBoost.toDouble())
        put("trb", b.trebleBoost.toDouble())
        put("drc", b.dynamicRangeControl.toDouble())
        put("loud", b.loudnessEqualization.toDouble())
        put("dlg", b.dialogueClarity.toDouble())
        put("voc", b.vocalEnhancement.toDouble())
        put("vol", b.volumeBooster.toDouble())
        put("agc", b.automaticGainControl.toDouble())
        put("ste", b.stereoExpansion.toDouble())
        put("norm", b.audioNormalization.toDouble())
        put("nr", b.noiseReduction.toDouble())
        put("night", b.nightListeningMode)
        put("nightS", b.nightModeStrength.toDouble())
    }.toString()

    private fun parseEnhancer(raw: String?): BassAndEnhancerSettings {
        if (raw.isNullOrBlank()) return BassAndEnhancerSettings()
        return runCatching {
            val o = JSONObject(raw)
            BassAndEnhancerSettings(
                bassBoostEnabled = o.optBoolean("bbEn", true),
                deepBassEnhancement = o.optDouble("deep", 35.0).toFloat(),
                bassBoost = o.optDouble("bb", 30.0).toFloat(),
                trebleBoost = o.optDouble("trb", 20.0).toFloat(),
                dynamicRangeControl = o.optDouble("drc", 25.0).toFloat(),
                loudnessEqualization = o.optDouble("loud", 20.0).toFloat(),
                dialogueClarity = o.optDouble("dlg", 30.0).toFloat(),
                vocalEnhancement = o.optDouble("voc", 25.0).toFloat(),
                volumeBooster = o.optDouble("vol", 0.0).toFloat(),
                automaticGainControl = o.optDouble("agc", 20.0).toFloat(),
                stereoExpansion = o.optDouble("ste", 35.0).toFloat(),
                audioNormalization = o.optDouble("norm", 25.0).toFloat(),
                noiseReduction = o.optDouble("nr", 15.0).toFloat(),
                nightListeningMode = o.optBoolean("night", false),
                nightModeStrength = o.optDouble("nightS", 50.0).toFloat(),
            )
        }.getOrDefault(BassAndEnhancerSettings())
    }
}
