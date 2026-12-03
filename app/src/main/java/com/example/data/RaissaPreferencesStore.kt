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
import com.example.model.DtxSurroundPreset
import com.example.model.OutputProfile
import com.example.model.StereoWideningSettings
import com.example.model.StereoWideningTier
import com.example.model.SuperSurround91Settings
import com.example.model.VirtualizerMode
import com.example.model.VirtualizerSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.raissaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "raissa_spatial_prefs",
)

data class PersistedAudioState(
    val appSettings: AppSettings = AppSettings(),
    val widening: StereoWideningSettings = StereoWideningSettings(),
    val virtualizer: VirtualizerSettings = VirtualizerSettings(),
    val surround91: SuperSurround91Settings = SuperSurround91Settings(),
)

class RaissaPreferencesStore(private val context: Context) {

    private object Keys {
        val ENGINE_ENABLED = booleanPreferencesKey("engine_enabled")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val OUTPUT_PROFILE = stringPreferencesKey("output_profile")
        val OUTPUT_DEVICE_ID = intPreferencesKey("output_device_id")
        val MASTER_INTENSITY = floatPreferencesKey("master_intensity")
        val ATTACH_SYSTEM = booleanPreferencesKey("attach_system")

        val WIDENING_JSON = stringPreferencesKey("widening_json")
        val VIRTUALIZER_JSON = stringPreferencesKey("virtualizer_json")
        val SURROUND91_JSON = stringPreferencesKey("surround91_json")
    }

    val appSettingsFlow: Flow<AppSettings> = context.raissaDataStore.data.map { prefs ->
        parseAppSettings(prefs)
    }

    val fullStateFlow: Flow<PersistedAudioState> = context.raissaDataStore.data.map { prefs ->
        PersistedAudioState(
            appSettings = parseAppSettings(prefs),
            widening = parseWidening(prefs[Keys.WIDENING_JSON]),
            virtualizer = parseVirtualizer(prefs[Keys.VIRTUALIZER_JSON]),
            surround91 = parseSurround91(prefs[Keys.SURROUND91_JSON]),
        )
    }

    suspend fun saveFullState(state: PersistedAudioState) {
        context.raissaDataStore.edit { prefs ->
            prefs[Keys.ENGINE_ENABLED] = state.appSettings.audioEngineEnabled
            prefs[Keys.AUTO_START] = state.appSettings.autoStartOnBoot
            prefs[Keys.OUTPUT_PROFILE] = state.appSettings.outputProfile.name
            if (state.appSettings.selectedOutputDeviceId != null) {
                prefs[Keys.OUTPUT_DEVICE_ID] = state.appSettings.selectedOutputDeviceId
            } else {
                prefs.remove(Keys.OUTPUT_DEVICE_ID)
            }
            prefs[Keys.MASTER_INTENSITY] = state.appSettings.masterSpatialIntensity
            prefs[Keys.ATTACH_SYSTEM] = state.appSettings.attachToSystemSession

            prefs[Keys.WIDENING_JSON] = encodeWidening(state.widening)
            prefs[Keys.VIRTUALIZER_JSON] = encodeVirtualizer(state.virtualizer)
            prefs[Keys.SURROUND91_JSON] = encodeSurround91(state.surround91)
        }
    }

    suspend fun resetAll() {
        context.raissaDataStore.edit { it.clear() }
    }

    private fun parseAppSettings(prefs: Preferences): AppSettings = AppSettings(
        audioEngineEnabled = prefs[Keys.ENGINE_ENABLED] ?: true,
        autoStartOnBoot = prefs[Keys.AUTO_START] ?: false,
        outputProfile = runCatching {
            OutputProfile.valueOf(prefs[Keys.OUTPUT_PROFILE] ?: OutputProfile.TV.name)
        }.getOrDefault(OutputProfile.TV),
        selectedOutputDeviceId = prefs[Keys.OUTPUT_DEVICE_ID],
        masterSpatialIntensity = prefs[Keys.MASTER_INTENSITY] ?: 100f,
        attachToSystemSession = prefs[Keys.ATTACH_SYSTEM] ?: true,
    )

    private fun encodeWidening(w: StereoWideningSettings): String = JSONObject().apply {
        put("en", w.enabled)
        put("tier", w.tier.name)
        put("w", w.stereoWidth.toDouble())
        put("sb", w.sideChannelBoost.toDouble())
        put("cf", w.spatialCrossfeed.toDouble())
        put("vl", w.centerVocalLock.toDouble())
    }.toString()

    private fun parseWidening(raw: String?): StereoWideningSettings {
        if (raw.isNullOrBlank()) return StereoWideningSettings()
        return runCatching {
            val o = JSONObject(raw)
            StereoWideningSettings(
                enabled = o.optBoolean("en", true),
                tier = runCatching { StereoWideningTier.valueOf(o.optString("tier")) }
                    .getOrDefault(StereoWideningTier.PRO),
                stereoWidth = o.optDouble("w", 68.0).toFloat(),
                sideChannelBoost = o.optDouble("sb", 52.0).toFloat(),
                spatialCrossfeed = o.optDouble("cf", 38.0).toFloat(),
                centerVocalLock = o.optDouble("vl", 65.0).toFloat(),
            )
        }.getOrDefault(StereoWideningSettings())
    }

    private fun encodeVirtualizer(v: VirtualizerSettings): String = JSONObject().apply {
        put("en", v.enabled)
        put("mode", v.mode.name)
        put("str", v.virtualizerStrength.toDouble())
        put("dep", v.soundstageDepth.toDouble())
        put("ang", v.virtualSpeakerAngle.toDouble())
        put("amb", v.ambienceReflections.toDouble())
    }.toString()

    private fun parseVirtualizer(raw: String?): VirtualizerSettings {
        if (raw.isNullOrBlank()) return VirtualizerSettings()
        return runCatching {
            val o = JSONObject(raw)
            VirtualizerSettings(
                enabled = o.optBoolean("en", true),
                mode = runCatching { VirtualizerMode.valueOf(o.optString("mode")) }
                    .getOrDefault(VirtualizerMode.TV_SPATIAL),
                virtualizerStrength = o.optDouble("str", 65.0).toFloat(),
                soundstageDepth = o.optDouble("dep", 55.0).toFloat(),
                virtualSpeakerAngle = o.optDouble("ang", 0.0).toFloat(),
                ambienceReflections = o.optDouble("amb", 35.0).toFloat(),
            )
        }.getOrDefault(VirtualizerSettings())
    }

    private fun encodeSurround91(s: SuperSurround91Settings): String = JSONObject().apply {
        put("en", s.enabled)
        put("pre", s.preset.name)
        put("up", s.upmixExpansion.toDouble())
        put("sur", s.surroundIntensity.toDouble())
        put("ht", s.heightElevation.toDouble())
        put("ctr", s.centerDialogueAnchor.toDouble())
        put("lfe", s.lfeSubWarmth.toDouble())
        put("dist", s.virtualRoomDistance.toDouble())
    }.toString()

    private fun parseSurround91(raw: String?): SuperSurround91Settings {
        if (raw.isNullOrBlank()) return SuperSurround91Settings()
        return runCatching {
            val o = JSONObject(raw)
            SuperSurround91Settings(
                enabled = o.optBoolean("en", true),
                preset = runCatching { DtxSurroundPreset.valueOf(o.optString("pre")) }
                    .getOrDefault(DtxSurroundPreset.DTX_CINEMA),
                upmixExpansion = o.optDouble("up", 75.0).toFloat(),
                surroundIntensity = o.optDouble("sur", 68.0).toFloat(),
                heightElevation = o.optDouble("ht", 55.0).toFloat(),
                centerDialogueAnchor = o.optDouble("ctr", 50.0).toFloat(),
                lfeSubWarmth = o.optDouble("lfe", 45.0).toFloat(),
                virtualRoomDistance = o.optDouble("dist", 2.6).toFloat(),
            )
        }.getOrDefault(SuperSurround91Settings())
    }
}
