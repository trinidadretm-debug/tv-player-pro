package com.dual.iptvplayer.data.repository

import com.dual.iptvplayer.data.database.dao.ChannelDao
import com.dual.iptvplayer.data.database.dao.PlaylistDao
import com.dual.iptvplayer.data.model.PlaylistEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class PlaylistRepository(
    private val playlistDao: PlaylistDao,
    private val channelDao: ChannelDao
) {
    fun getAllPlaylistsFlow(): Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylistsFlow()

    suspend fun getAllPlaylists(): List<PlaylistEntity> = withContext(Dispatchers.IO) {
        playlistDao.getAllPlaylists()
    }

    suspend fun getPlaylistById(id: Long): PlaylistEntity? = withContext(Dispatchers.IO) {
        playlistDao.getPlaylistById(id)
    }

    suspend fun insertPlaylist(playlist: PlaylistEntity): Long = withContext(Dispatchers.IO) {
        playlistDao.insertPlaylist(playlist)
    }

    suspend fun updatePlaylist(playlist: PlaylistEntity) = withContext(Dispatchers.IO) {
        playlistDao.updatePlaylist(playlist)
    }

    suspend fun deletePlaylist(id: Long) = withContext(Dispatchers.IO) {
        channelDao.deleteChannelsByPlaylist(id)
        playlistDao.deletePlaylistById(id)
    }

    suspend fun getPlaylistCount(): Int = withContext(Dispatchers.IO) {
        playlistDao.getPlaylistCount()
    }
}
