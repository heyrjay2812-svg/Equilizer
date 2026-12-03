package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.MemcConfig
import com.example.model.MemcPreset
import com.example.model.MemcTargetFps
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.memcDataStore by preferencesDataStore(name = "motion_tv_120_prefs")

class MemcPreferencesStore(private val context: Context) {

    private object Keys {
        val ENABLED = booleanPreferencesKey("memc_enabled")
        val PRESET = stringPreferencesKey("memc_preset")
        val TARGET_FPS = stringPreferencesKey("memc_target_fps")
        val DE_JUDDER = floatPreferencesKey("memc_dejudder")
        val DE_BLUR = floatPreferencesKey("memc_deblur")
        val SEARCH_RADIUS = floatPreferencesKey("memc_search_radius")
        val SCENE_CUT = floatPreferencesKey("memc_scene_cut")
        val CLEAR_MOTION_BFI = floatPreferencesKey("memc_bfi")
        val SPLIT_COMPARE = booleanPreferencesKey("memc_split_compare")
        val AUTO_REFRESH = booleanPreferencesKey("memc_auto_refresh")
        val SHOW_HUD = booleanPreferencesKey("memc_show_hud")
        val LAST_CUSTOM_URL = stringPreferencesKey("memc_last_custom_url")
    }

    val configFlow: Flow<MemcConfig> = context.memcDataStore.data.map { prefs ->
        val preset = prefs[Keys.PRESET]?.let { name ->
            MemcPreset.entries.firstOrNull { it.name == name }
        } ?: MemcPreset.CINEMA_24_TO_120

        val targetFps = prefs[Keys.TARGET_FPS]?.let { name ->
            MemcTargetFps.entries.firstOrNull { it.name == name }
        } ?: MemcTargetFps.FPS_120

        MemcConfig(
            enabled = prefs[Keys.ENABLED] ?: true,
            preset = preset,
            targetFps = targetFps,
            deJudder = prefs[Keys.DE_JUDDER] ?: 8.5f,
            deBlur = prefs[Keys.DE_BLUR] ?: 7.0f,
            motionSearchRadius = prefs[Keys.SEARCH_RADIUS] ?: 14f,
            sceneCutThreshold = prefs[Keys.SCENE_CUT] ?: 0.26f,
            clearMotionBfi = prefs[Keys.CLEAR_MOTION_BFI] ?: 0f,
            splitComparison = prefs[Keys.SPLIT_COMPARE] ?: false,
            autoSwitchRefreshRate = prefs[Keys.AUTO_REFRESH] ?: true,
            showTelemetryHud = prefs[Keys.SHOW_HUD] ?: true,
        )
    }

    val lastCustomUrlFlow: Flow<String> = context.memcDataStore.data.map { prefs ->
        prefs[Keys.LAST_CUSTOM_URL].orEmpty()
    }

    suspend fun saveConfig(config: MemcConfig) {
        context.memcDataStore.edit { prefs ->
            prefs[Keys.ENABLED] = config.enabled
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.TARGET_FPS] = config.targetFps.name
            prefs[Keys.DE_JUDDER] = config.deJudder
            prefs[Keys.DE_BLUR] = config.deBlur
            prefs[Keys.SEARCH_RADIUS] = config.motionSearchRadius
            prefs[Keys.SCENE_CUT] = config.sceneCutThreshold
            prefs[Keys.CLEAR_MOTION_BFI] = config.clearMotionBfi
            prefs[Keys.SPLIT_COMPARE] = config.splitComparison
            prefs[Keys.AUTO_REFRESH] = config.autoSwitchRefreshRate
            prefs[Keys.SHOW_HUD] = config.showTelemetryHud
        }
    }

    suspend fun saveCustomUrl(url: String) {
        context.memcDataStore.edit { prefs ->
            prefs[Keys.LAST_CUSTOM_URL] = url
        }
    }
}
