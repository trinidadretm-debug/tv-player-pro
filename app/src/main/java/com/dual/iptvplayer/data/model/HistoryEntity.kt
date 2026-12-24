package com.dual.iptvplayer.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "playback_history",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["id"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("channelId", unique = true),
        Index("lastPlayedEpochMillis")
    ]
)
data class HistoryEntity(
    @PrimaryKey
    val channelId: Long,
    val lastPlayedEpochMillis: Long = System.currentTimeMillis(),
    val playbackDurationMillis: Long = 0
)
