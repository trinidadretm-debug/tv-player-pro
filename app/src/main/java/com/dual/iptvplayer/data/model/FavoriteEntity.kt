package com.dual.iptvplayer.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "favorites",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["id"],
            childColumns = ["channelId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("channelId", unique = true)]
)
data class FavoriteEntity(
    @PrimaryKey
    val channelId: Long,
    val addedEpochMillis: Long = System.currentTimeMillis()
)
