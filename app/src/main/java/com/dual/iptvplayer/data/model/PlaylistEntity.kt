package com.dual.iptvplayer.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val url: String,
    val epgUrl: String? = null,
    val autoUpdateHours: Int = 24, // 0 = Manual, 6, 12, 24, 72, 168
    val lastUpdated: Long = 0,
    val isActive: Boolean = true,
    val channelCount: Int = 0
)
