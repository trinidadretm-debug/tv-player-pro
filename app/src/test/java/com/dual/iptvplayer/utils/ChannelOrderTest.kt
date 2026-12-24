package com.dual.iptvplayer.utils

import com.dual.iptvplayer.data.model.ChannelEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelOrderTest {

    private fun channel(
        id: Long,
        playlistId: Long,
        group: String,
        number: Int,
        order: Int
    ) = ChannelEntity(
        id = id,
        playlistId = playlistId,
        streamUrl = "http://example.com/$id",
        name = "Canal $id",
        groupTitle = group,
        channelNumber = number,
        orderIndex = order
    )

    @Test
    fun dominicanChannelsComeFirstByChannelNumber() {
        val channels = listOf(
            channel(1, playlistId = 1, group = "Argentina", number = 1018, order = 0),
            channel(2, playlistId = 1, group = "República Dominicana", number = 11, order = 1),
            channel(3, playlistId = 1, group = "República Dominicana", number = 4, order = 2),
            channel(4, playlistId = 1, group = "Republica Dominicana", number = 1, order = 3)
        )

        assertEquals(listOf(4L, 3L, 2L, 1L), ChannelOrder.sort(channels).map { it.id })
    }

    @Test
    fun otherChannelsKeepEachPlaylistTogetherInFileOrder() {
        // orderIndex restarts in every playlist: must not interleave A0, B0, A1, B1
        val channels = listOf(
            channel(10, playlistId = 1, group = "Chile", number = 1, order = 0),
            channel(20, playlistId = 2, group = "México", number = 1, order = 0),
            channel(11, playlistId = 1, group = "Chile", number = 2, order = 1),
            channel(21, playlistId = 2, group = "México", number = 2, order = 1)
        )

        assertEquals(listOf(10L, 11L, 20L, 21L), ChannelOrder.sort(channels).map { it.id })
    }
}
