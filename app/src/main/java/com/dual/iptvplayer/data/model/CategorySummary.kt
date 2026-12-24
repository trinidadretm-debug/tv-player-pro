package com.dual.iptvplayer.data.model

data class CategorySummary(
    val groupTitle: String,
    val channelCount: Int
)

data class ChannelWithEpg(
    val channel: ChannelEntity,
    val currentProgram: EpgProgramEntity? = null,
    val nextProgram: EpgProgramEntity? = null,
    val isFavorite: Boolean = false
)
