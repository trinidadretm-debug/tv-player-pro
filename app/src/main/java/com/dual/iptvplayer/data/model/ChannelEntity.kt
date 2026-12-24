package com.dual.iptvplayer.data.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("playlistId"),
        Index("groupTitle"),
        Index("tvgId"),
        Index("name")
    ]
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val playlistId: Long,
    val streamUrl: String,
    val name: String,
    val logoUrl: String? = null,
    val groupTitle: String = "Otros",
    val tvgId: String? = null,
    val tvgName: String? = null,
    val channelNumber: Int = 0,
    val userAgent: String? = null,
    val httpReferrer: String? = null,
    val epgUrl: String? = null,
    val orderIndex: Int = 0
)
