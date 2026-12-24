package com.dual.iptvplayer.data.repository

import com.dual.iptvplayer.data.preferences.AppSettings
import com.dual.iptvplayer.data.preferences.UserPreferencesDataStore
import kotlinx.coroutines.flow.Flow

class SettingsRepository(
    private val preferencesDataStore: UserPreferencesDataStore
) {
    val settingsFlow: Flow<AppSettings> = preferencesDataStore.settingsFlow

    suspend fun setAutoPlayOnBoot(enabled: Boolean) = preferencesDataStore.setAutoPlayOnBoot(enabled)
    suspend fun setResumeLastChannel(enabled: Boolean) = preferencesDataStore.setResumeLastChannel(enabled)
    suspend fun setBufferProfile(profile: String) = preferencesDataStore.setBufferProfile(profile)
    suspend fun setDecoderMode(mode: String) = preferencesDataStore.setDecoderMode(mode)
    suspend fun setLastChannelId(id: Long) = preferencesDataStore.setLastChannelId(id)
    suspend fun setOsdTimeoutSeconds(seconds: Int) = preferencesDataStore.setOsdTimeoutSeconds(seconds)
    suspend fun setEpgAutoRefreshHours(hours: Int) = preferencesDataStore.setEpgAutoRefreshHours(hours)
    suspend fun setDpadChannelSwitch(enabled: Boolean) = preferencesDataStore.setDpadChannelSwitch(enabled)
    suspend fun setAspectRatio(ratio: String) = preferencesDataStore.setAspectRatio(ratio)
    suspend fun clearSettings() = preferencesDataStore.clearSettings()
}
