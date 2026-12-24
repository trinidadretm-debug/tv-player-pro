package com.dual.iptvplayer.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dual_iptv_preferences")

data class AppSettings(
    val autoPlayOnBoot: Boolean = true,
    val resumeLastChannel: Boolean = true,
    val bufferProfile: String = "Estándar (15s - 50s)",
    val decoderMode: String = "Hardware (Recomendado)",
    val lastChannelId: Long = -1L,
    val osdTimeoutSeconds: Int = 5,
    val epgAutoRefreshHours: Int = 6, // the Dominican feed only publishes one day at a time
    val dpadChannelSwitch: Boolean = true,
    val aspectRatio: String = "FIT"
)

class UserPreferencesDataStore(private val context: Context) {

    private val dataStore = context.dataStore

    companion object {
        val KEY_AUTO_PLAY = booleanPreferencesKey("auto_play_on_boot")
        val KEY_RESUME_LAST = booleanPreferencesKey("resume_last_channel")
        val KEY_BUFFER_PROFILE = stringPreferencesKey("buffer_profile")
        val KEY_DECODER_MODE = stringPreferencesKey("decoder_mode")
        val KEY_LAST_CHANNEL_ID = longPreferencesKey("last_channel_id")
        val KEY_OSD_TIMEOUT = intPreferencesKey("osd_timeout_seconds")
        val KEY_EPG_REFRESH_HOURS = intPreferencesKey("epg_refresh_hours")
        val KEY_DPAD_SWITCH = booleanPreferencesKey("dpad_channel_switch")
        val KEY_ASPECT_RATIO = stringPreferencesKey("aspect_ratio")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            AppSettings(
                autoPlayOnBoot = preferences[KEY_AUTO_PLAY] ?: true,
                resumeLastChannel = preferences[KEY_RESUME_LAST] ?: true,
                bufferProfile = preferences[KEY_BUFFER_PROFILE] ?: "Estándar (15s - 50s)",
                decoderMode = preferences[KEY_DECODER_MODE] ?: "Hardware (Recomendado)",
                lastChannelId = preferences[KEY_LAST_CHANNEL_ID] ?: -1L,
                osdTimeoutSeconds = preferences[KEY_OSD_TIMEOUT] ?: 5,
                epgAutoRefreshHours = preferences[KEY_EPG_REFRESH_HOURS] ?: 6,
                dpadChannelSwitch = preferences[KEY_DPAD_SWITCH] ?: true,
                aspectRatio = preferences[KEY_ASPECT_RATIO] ?: "FIT"
            )
        }

    suspend fun setAutoPlayOnBoot(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_PLAY] = enabled }
    }

    suspend fun setResumeLastChannel(enabled: Boolean) {
        dataStore.edit { it[KEY_RESUME_LAST] = enabled }
    }

    suspend fun setBufferProfile(profile: String) {
        dataStore.edit { it[KEY_BUFFER_PROFILE] = profile }
    }

    suspend fun setDecoderMode(mode: String) {
        dataStore.edit { it[KEY_DECODER_MODE] = mode }
    }

    suspend fun setLastChannelId(id: Long) {
        dataStore.edit { it[KEY_LAST_CHANNEL_ID] = id }
    }

    suspend fun setOsdTimeoutSeconds(seconds: Int) {
        dataStore.edit { it[KEY_OSD_TIMEOUT] = seconds }
    }

    suspend fun setEpgAutoRefreshHours(hours: Int) {
        dataStore.edit { it[KEY_EPG_REFRESH_HOURS] = hours }
    }

    suspend fun setDpadChannelSwitch(enabled: Boolean) {
        dataStore.edit { it[KEY_DPAD_SWITCH] = enabled }
    }

    suspend fun setAspectRatio(ratio: String) {
        dataStore.edit { it[KEY_ASPECT_RATIO] = ratio }
    }

    suspend fun clearSettings() {
        dataStore.edit { it.clear() }
    }
}
