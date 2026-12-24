package com.dual.iptvplayer.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "epg_programs",
    indices = [
        Index(value = ["channelTvgId", "startEpochMillis", "endEpochMillis"]),
        Index(value = ["channelTvgId", "endEpochMillis"]),
        Index(value = ["startEpochMillis"])
    ]
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE)
    val channelTvgId: String,
    val title: String,
    val description: String? = null,
    val startEpochMillis: Long,
    val endEpochMillis: Long,
    val category: String? = null
)
