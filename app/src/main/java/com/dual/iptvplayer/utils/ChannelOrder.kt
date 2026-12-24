package com.dual.iptvplayer.utils

import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.epg.EpgChannelMapper

/**
 * Display / zapping order shared by every channel list:
 * 1. Dominican Republic channels, by their channel number (tvg-chno, the national dial: 1, 2, 3...)
 * 2. Everything else playlist by playlist (oldest first), in each playlist's own file order.
 *
 * Done in memory because orderIndex restarts at 0 in every playlist, so sorting by it in SQL
 * interleaves channels of different playlists.
 */
object ChannelOrder {

    fun sort(channels: List<ChannelEntity>): List<ChannelEntity> {
        // Few distinct groups: resolve each group once instead of on every comparison
        val dominicanGroups = HashMap<String, Boolean>()
        fun isDominican(channel: ChannelEntity) = dominicanGroups.getOrPut(channel.groupTitle) {
            EpgChannelMapper.getCountryCodeForCategory(channel.groupTitle) == "do"
        }

        return channels.sortedWith(
            compareBy<ChannelEntity>(
                { if (isDominican(it)) 0 else 1 },
                { if (isDominican(it)) it.channelNumber else 0 },
                { it.playlistId },
                { it.orderIndex },
                { it.id }
            )
        )
    }
}
