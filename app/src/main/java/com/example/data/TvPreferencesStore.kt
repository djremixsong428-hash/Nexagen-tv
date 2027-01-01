package com.example.data

import android.app.ActivityManager
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nextGenPrefs by preferencesDataStore(name = "nextgen_tv_prefs")

data class TvUserPreferences(
    val selectedRegion: String = "INDIA TV",
    val streamQuality: StreamQuality = StreamQuality.AUTO,
    val lowRamRgb565: Boolean = false,
    val m3uPlaylistUrl: String = "",
    val epgXmlUrl: String = "",
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val preferTsLiveStream: Boolean = false,
    val contentVersionHash: String = "",
    val lastContentSyncMs: Long = 0L,
    val lastContentUpdatedBadgeMs: Long = 0L,
    val updateManifestUrl: String = "",
    val lastUpdateCheckMs: Long = 0L,
    val availableUpdateJson: String = "",
    val skippedUpdateVersion: Int = 0
)

class TvPreferencesStore(private val context: Context) {

    private val defaultLowRam: Boolean = runCatching {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice ?: false
    }.getOrDefault(false)

    val preferences: Flow<TvUserPreferences> = context.nextGenPrefs.data.map { prefs ->
        val qualityName = prefs[KEY_QUALITY] ?: StreamQuality.AUTO.name
        val quality = StreamQuality.entries.firstOrNull { it.name == qualityName }
            ?: StreamQuality.AUTO
        val aspectName = prefs[KEY_ASPECT] ?: AspectRatioMode.FIT.name
        val aspect = AspectRatioMode.entries.firstOrNull { it.name == aspectName }
            ?: AspectRatioMode.FIT
        TvUserPreferences(
            selectedRegion = prefs[KEY_REGION] ?: "INDIA TV",
            streamQuality = quality,
            lowRamRgb565 = prefs[KEY_LOW_RAM] ?: defaultLowRam,
            m3uPlaylistUrl = prefs[KEY_M3U_URL].orEmpty(),
            epgXmlUrl = prefs[KEY_EPG_URL].orEmpty(),
            aspectRatioMode = aspect,
            preferTsLiveStream = prefs[KEY_PREFER_TS] ?: false,
            contentVersionHash = prefs[KEY_CONTENT_HASH].orEmpty(),
            lastContentSyncMs = prefs[KEY_LAST_CONTENT_SYNC_MS] ?: 0L,
            lastContentUpdatedBadgeMs = prefs[KEY_LAST_UPDATED_BADGE_MS] ?: 0L,
            updateManifestUrl = prefs[KEY_UPDATE_MANIFEST_URL].orEmpty(),
            lastUpdateCheckMs = prefs[KEY_LAST_UPDATE_CHECK_MS] ?: 0L,
            availableUpdateJson = prefs[KEY_AVAILABLE_UPDATE_JSON].orEmpty(),
            skippedUpdateVersion = prefs[KEY_SKIPPED_UPDATE_VERSION] ?: 0
        )
    }

    suspend fun setRegion(region: String) {
        context.nextGenPrefs.edit { it[KEY_REGION] = region }
    }

    suspend fun setStreamQuality(quality: StreamQuality) {
        context.nextGenPrefs.edit { it[KEY_QUALITY] = quality.name }
    }

    suspend fun setLowRamRgb565(enabled: Boolean) {
        context.nextGenPrefs.edit { it[KEY_LOW_RAM] = enabled }
    }

    suspend fun setPlaylistUrls(m3uUrl: String, epgUrl: String) {
        context.nextGenPrefs.edit {
            it[KEY_M3U_URL] = m3uUrl.trim()
            it[KEY_EPG_URL] = epgUrl.trim()
        }
    }

    suspend fun setAspectRatioMode(mode: AspectRatioMode) {
        context.nextGenPrefs.edit { it[KEY_ASPECT] = mode.name }
    }

    suspend fun setPreferTsLiveStream(enabled: Boolean) {
        context.nextGenPrefs.edit { it[KEY_PREFER_TS] = enabled }
    }

    suspend fun recordContentSync(hash: String, syncedAtMs: Long, markBadgeUpdated: Boolean) {
        context.nextGenPrefs.edit {
            it[KEY_CONTENT_HASH] = hash
            it[KEY_LAST_CONTENT_SYNC_MS] = syncedAtMs
            if (markBadgeUpdated) {
                it[KEY_LAST_UPDATED_BADGE_MS] = syncedAtMs
            }
        }
    }

    suspend fun clearContentHash() {
        context.nextGenPrefs.edit {
            it[KEY_CONTENT_HASH] = ""
        }
    }

    suspend fun setUpdateManifestUrl(url: String) {
        context.nextGenPrefs.edit { it[KEY_UPDATE_MANIFEST_URL] = url.trim() }
    }

    suspend fun recordUpdateCheck(checkedAtMs: Long, availableUpdateJson: String) {
        context.nextGenPrefs.edit {
            it[KEY_LAST_UPDATE_CHECK_MS] = checkedAtMs
            it[KEY_AVAILABLE_UPDATE_JSON] = availableUpdateJson
        }
    }

    suspend fun setSkippedUpdateVersion(versionCode: Int) {
        context.nextGenPrefs.edit { it[KEY_SKIPPED_UPDATE_VERSION] = versionCode }
    }

    private companion object {
        val KEY_REGION = stringPreferencesKey("selected_region")
        val KEY_QUALITY = stringPreferencesKey("stream_quality")
        val KEY_LOW_RAM = booleanPreferencesKey("low_ram_rgb565")
        val KEY_M3U_URL = stringPreferencesKey("m3u_playlist_url")
        val KEY_EPG_URL = stringPreferencesKey("epg_xml_url")
        val KEY_ASPECT = stringPreferencesKey("aspect_ratio_mode")
        val KEY_PREFER_TS = booleanPreferencesKey("prefer_ts_live_stream")
        val KEY_CONTENT_HASH = stringPreferencesKey("content_version_hash")
        val KEY_LAST_CONTENT_SYNC_MS = longPreferencesKey("last_content_sync_ms")
        val KEY_LAST_UPDATED_BADGE_MS = longPreferencesKey("last_content_updated_badge_ms")
        val KEY_UPDATE_MANIFEST_URL = stringPreferencesKey("update_manifest_url")
        val KEY_LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val KEY_AVAILABLE_UPDATE_JSON = stringPreferencesKey("available_update_json")
        val KEY_SKIPPED_UPDATE_VERSION = intPreferencesKey("skipped_update_version")
    }
}
