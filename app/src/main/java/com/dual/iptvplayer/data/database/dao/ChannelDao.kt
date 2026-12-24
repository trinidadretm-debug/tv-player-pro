package com.dual.iptvplayer.data.database.dao

import androidx.room.*
import com.dual.iptvplayer.data.model.CategorySummary
import com.dual.iptvplayer.data.model.ChannelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {

    @Query("SELECT * FROM channels ORDER BY orderIndex ASC, id ASC")
    fun getAllChannelsFlow(): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId ORDER BY orderIndex ASC, id ASC")
    fun getChannelsByPlaylistFlow(playlistId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE groupTitle = :groupTitle ORDER BY orderIndex ASC, id ASC")
    fun getChannelsByCategoryFlow(groupTitle: String): Flow<List<ChannelEntity>>

    @Query("""
        SELECT groupTitle, COUNT(*) as channelCount 
        FROM channels 
        GROUP BY groupTitle 
        ORDER BY channelCount DESC, groupTitle ASC
    """)
    fun getCategoriesWithCountFlow(): Flow<List<CategorySummary>>

    @Query("SELECT * FROM channels WHERE id = :id LIMIT 1")
    suspend fun getChannelById(id: Long): ChannelEntity?

    @Query("SELECT * FROM channels WHERE playlistId = :playlistId ORDER BY orderIndex ASC, id ASC LIMIT 1")
    suspend fun getFirstChannelOfPlaylist(playlistId: Long): ChannelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylist(playlistId: Long)

    @Query("SELECT COUNT(*) FROM channels")
    suspend fun getTotalChannelCount(): Int

    @Query("""
        SELECT c.* FROM channels c
        INNER JOIN favorites f ON c.id = f.channelId
        ORDER BY c.orderIndex ASC, c.channelNumber ASC, c.id ASC
    """)
    fun getFavoriteChannelsFlow(): Flow<List<ChannelEntity>>

    @Query("""
        SELECT c.* FROM channels c
        INNER JOIN playback_history h ON c.id = h.channelId
        ORDER BY h.lastPlayedEpochMillis DESC
        LIMIT 50
    """)
    fun getHistoryChannelsFlow(): Flow<List<ChannelEntity>>

    // ── Playlist re-sync: favorites & history survive channel re-creation (see ChannelRelinker) ──

    @Query("""
        SELECT c.id, c.streamUrl, c.tvgId, c.name FROM channels c
        INNER JOIN favorites f ON c.id = f.channelId
        WHERE c.playlistId = :playlistId
    """)
    suspend fun getFavoriteChannelKeys(playlistId: Long): List<ChannelKey>

    @Query("""
        SELECT c.streamUrl AS streamUrl, c.tvgId AS tvgId, c.name AS name, h.lastPlayedEpochMillis AS lastPlayedEpochMillis
        FROM channels c
        INNER JOIN playback_history h ON c.id = h.channelId
        WHERE c.playlistId = :playlistId
        ORDER BY h.lastPlayedEpochMillis DESC
        LIMIT 200
    """)
    suspend fun getHistoryChannelKeys(playlistId: Long): List<HistoryChannelKey>

    @Query("SELECT id, streamUrl, tvgId, name FROM channels WHERE playlistId = :playlistId ORDER BY orderIndex ASC, id ASC")
    suspend fun getChannelKeys(playlistId: Long): List<ChannelKey>
}

data class ChannelKey(val id: Long, val streamUrl: String, val tvgId: String?, val name: String)

data class HistoryChannelKey(val streamUrl: String, val tvgId: String?, val name: String, val lastPlayedEpochMillis: Long)
