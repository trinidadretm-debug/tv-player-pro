package com.dual.iptvplayer.player

import android.content.Context
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.playlist.M3UParser
import com.dual.iptvplayer.utils.ChannelSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Other addresses of the same channel: the ones repeated across the user's playlists plus a bundled list
 * of checked backups. Used when the address being played goes down.
 */
class ChannelSources(private val context: Context) {

    private class Index(val channels: List<ChannelEntity>, val byKey: Map<String, List<ChannelEntity>>)

    private val mutex = Mutex()
    private var index: Index? = null
    private var backups: Map<String, List<ChannelEntity>>? = null

    /** [channel] first, then its alternatives in the order they should be tried */
    suspend fun sourcesFor(channel: ChannelEntity, allChannels: List<ChannelEntity>): List<ChannelEntity> =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val current = index?.takeIf { it.channels === allChannels }
                    ?: Index(allChannels, allChannels.groupBy { keyOf(it) }).also { index = it }
                val bundled = backups ?: loadBackups().also { backups = it }
                val key = keyOf(channel)
                merge(channel, current.byKey[key].orEmpty(), bundled[key].orEmpty())
            }
        }

    private suspend fun loadBackups(): Map<String, List<ChannelEntity>> {
        val channels = ArrayList<ChannelEntity>()
        try {
            withContext(Dispatchers.IO) {
                context.assets.open(BACKUP_ASSET).bufferedReader().use { reader ->
                    M3UParser().parseStreaming(reader, playlistId = 0, onBatchParsed = { channels.addAll(it) })
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace() // no backups: the playlists' own addresses still work
        }
        return channels.groupBy { keyOf(it) }
    }

    companion object {
        private const val BACKUP_ASSET = "iptv_Respaldo.m3u"
        private const val MAX_SOURCES = 6
        private val QUALITY = Regex("\\b(fhd|uhd|hd|sd|4k|1080p|1080i|720p|576p|480p|360p)\\b")
        private val SPACES = Regex(" +")

        /**
         * Same guide id AND same name (ignoring quality). Neither is enough alone: "RNN" and "RNN Dos" share
         * an id, and "Telemax" exists in both the Dominican Republic and Argentina.
         */
        fun keyOf(channel: ChannelEntity): String {
            val name = ChannelSearch.normalize(channel.name).replace(QUALITY, " ").replace(SPACES, " ").trim()
            val id = channel.tvgId?.substringBefore('@')?.trim()?.lowercase().orEmpty()
            // Lists without guide ids: only trust the name inside the same category
            return if (id.isNotEmpty()) "$id|$name" else "${ChannelSearch.normalize(channel.groupTitle)}||$name"
        }

        fun merge(
            channel: ChannelEntity,
            fromPlaylists: List<ChannelEntity>,
            fromBackups: List<ChannelEntity>
        ): List<ChannelEntity> =
            (listOf(channel) + fromPlaylists.sortedBy { it.groupTitle != channel.groupTitle } + fromBackups)
                .distinctBy { it.streamUrl }
                .take(MAX_SOURCES)
    }
}
