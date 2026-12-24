package com.dual.iptvplayer.data.database.dao

import androidx.room.*
import com.dual.iptvplayer.data.model.HistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Query("SELECT * FROM playback_history ORDER BY lastPlayedEpochMillis DESC")
    fun getAllHistoryFlow(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordHistory(history: HistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordHistories(histories: List<HistoryEntity>)

    @Query("DELETE FROM playback_history WHERE channelId = :channelId")
    suspend fun deleteHistoryForChannel(channelId: Long)

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()

    @Query("SELECT channelId FROM playback_history ORDER BY lastPlayedEpochMillis DESC LIMIT 1")
    suspend fun getLastPlayedChannelId(): Long?
}
