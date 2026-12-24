package com.dual.iptvplayer.playlist

import com.dual.iptvplayer.data.database.dao.ChannelKey
import com.dual.iptvplayer.utils.ChannelSearch

/**
 * Finds a channel again after a playlist re-sync (ids change, and stream URLs may change too).
 * Tries the most exact identity first: URL + name, URL, tvg-id + name, name, tvg-id.
 */
class ChannelRelinker(channels: List<ChannelKey>) {
    private val byUrlAndName = HashMap<String, Long>()
    private val byUrl = HashMap<String, Long>()
    private val byTvgIdAndName = HashMap<String, Long>()
    private val byName = HashMap<String, Long>()
    private val byTvgId = HashMap<String, Long>()

    init {
        channels.forEach { ch ->
            val name = ChannelSearch.normalize(ch.name)
            byUrlAndName.putIfAbsent("${ch.streamUrl}|$name", ch.id)
            byUrl.putIfAbsent(ch.streamUrl, ch.id)
            if (name.isNotEmpty()) byName.putIfAbsent(name, ch.id)
            ch.tvgId?.takeIf { it.isNotBlank() }?.let { tvgId ->
                byTvgIdAndName.putIfAbsent("$tvgId|$name", ch.id)
                byTvgId.putIfAbsent(tvgId, ch.id)
            }
        }
    }

    fun findId(streamUrl: String, tvgId: String?, name: String): Long? {
        val normalizedName = ChannelSearch.normalize(name)
        val validTvgId = tvgId?.takeIf { it.isNotBlank() }
        return byUrlAndName["$streamUrl|$normalizedName"]
            ?: byUrl[streamUrl]
            ?: validTvgId?.let { byTvgIdAndName["$it|$normalizedName"] }
            ?: byName[normalizedName]
            ?: validTvgId?.let { byTvgId[it] }
    }
}
