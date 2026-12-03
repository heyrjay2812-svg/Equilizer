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
import org.json.JSONArray
import org.json.JSONObject

private val Context.memcDataStore by preferencesDataStore(name = "motion_tv_120_prefs")

data class SavedStreamEntry(
    val url: String,
    val title: String,
    val isLocal: Boolean,
)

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
        val RESUME_MAP_JSON = stringPreferencesKey("nova_resume_positions_json")
        val SAVED_ITEMS_JSON = stringPreferencesKey("nova_saved_items_json")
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

    val resumePositionsFlow: Flow<Map<String, Long>> = context.memcDataStore.data.map { prefs ->
        val raw = prefs[Keys.RESUME_MAP_JSON].orEmpty()
        if (raw.isBlank()) return@map emptyMap()
        runCatching {
            val obj = JSONObject(raw)
            buildMap {
                obj.keys().forEach { k -> put(k, obj.optLong(k, 0L)) }
            }
        }.getOrDefault(emptyMap())
    }

    val savedItemsFlow: Flow<List<SavedStreamEntry>> = context.memcDataStore.data.map { prefs ->
        val raw = prefs[Keys.SAVED_ITEMS_JSON].orEmpty()
        if (raw.isBlank()) return@map emptyList()
        runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        SavedStreamEntry(
                            url = o.getString("url"),
                            title = o.getString("title"),
                            isLocal = o.optBoolean("isLocal", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun saveConfig(config: MemcConfig) {
        runCatching {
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
    }

    suspend fun saveCustomUrl(url: String) {
        runCatching {
            context.memcDataStore.edit { prefs ->
                prefs[Keys.LAST_CUSTOM_URL] = url
            }
        }
    }

    suspend fun saveResumePosition(videoUrl: String, positionMs: Long) {
        runCatching {
            context.memcDataStore.edit { prefs ->
                val currentRaw = prefs[Keys.RESUME_MAP_JSON].orEmpty()
                val obj = runCatching { JSONObject(currentRaw) }.getOrElse { JSONObject() }
                if (positionMs <= 2_000L) {
                    obj.remove(videoUrl)
                } else {
                    obj.put(videoUrl, positionMs)
                }
                prefs[Keys.RESUME_MAP_JSON] = obj.toString()
            }
        }
    }

    suspend fun addSavedItem(entry: SavedStreamEntry) {
        runCatching {
            context.memcDataStore.edit { prefs ->
                val currentRaw = prefs[Keys.SAVED_ITEMS_JSON].orEmpty()
                val arr = runCatching { JSONArray(currentRaw) }.getOrElse { JSONArray() }
                val filtered = mutableListOf<SavedStreamEntry>()
                filtered += entry
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val u = o.optString("url")
                    if (u.isNotBlank() && u != entry.url && filtered.size < 20) {
                        filtered += SavedStreamEntry(u, o.optString("title", u), o.optBoolean("isLocal", false))
                    }
                }
                val out = JSONArray()
                filtered.forEach { item ->
                    out.put(
                        JSONObject().apply {
                            put("url", item.url)
                            put("title", item.title)
                            put("isLocal", item.isLocal)
                        },
                    )
                }
                prefs[Keys.SAVED_ITEMS_JSON] = out.toString()
            }
        }
    }
}
