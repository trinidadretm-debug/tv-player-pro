package com.dual.iptvplayer.utils

import com.dual.iptvplayer.data.model.ChannelEntity
import java.text.Normalizer

/**
 * Accent / case-insensitive channel search shared by every search box.
 *
 * SQLite LIKE only folds ASCII case and never accents ("accion" ≠ "Acción"), so matching
 * is done in memory over a normalized index that is built once per channel list.
 */
object ChannelSearch {

    private const val MAX_RESULTS = 300
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val SEPARATORS = Regex("[^a-z0-9]+")

    /** "Cine Acción HD" → "cine accion hd" */
    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return DIACRITICS.replace(decomposed, "")
            .lowercase()
            .replace(SEPARATORS, " ")
            .trim()
    }

    private class Index(val source: List<ChannelEntity>, val names: Array<String>, val groups: Array<String>)

    @Volatile
    private var cachedIndex: Index? = null

    private fun indexFor(channels: List<ChannelEntity>): Index {
        cachedIndex?.let { if (it.source === channels) return it }
        return Index(
            source = channels,
            names = Array(channels.size) { normalize(channels[it].name) },
            groups = Array(channels.size) { normalize(channels[it].groupTitle) }
        ).also { cachedIndex = it }
    }

    /** True when every word of [query] appears in the channel name or category */
    fun matches(channel: ChannelEntity, query: String): Boolean {
        val words = normalize(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        if (channel.channelNumber.toString() == query.trim()) return true
        val name = normalize(channel.name)
        val group = normalize(channel.groupTitle)
        return words.all { name.contains(it) || group.contains(it) }
    }

    /**
     * Ranked search: exact channel number → name starts with query → a name word starts with it
     * → name contains it → only the category matches. Ties keep the playlist order.
     */
    fun search(channels: List<ChannelEntity>, query: String, limit: Int = MAX_RESULTS): List<ChannelEntity> {
        val normalizedQuery = normalize(query)
        val words = normalizedQuery.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()

        val index = indexFor(channels)
        val numberQuery = query.trim().toIntOrNull()
        val scored = ArrayList<Pair<Int, Int>>() // (score, position)

        for (i in channels.indices) {
            val name = index.names[i]
            val group = index.groups[i]
            val score = when {
                numberQuery != null && channels[i].channelNumber == numberQuery -> 0
                !words.all { name.contains(it) || group.contains(it) } -> continue
                name.startsWith(normalizedQuery) -> 1
                (" $name").contains(" $normalizedQuery") -> 2
                name.contains(normalizedQuery) -> 3
                words.all { name.contains(it) } -> 4
                else -> 5 // matched (partly) through the category
            }
            scored.add(score to i)
        }

        return scored
            .sortedWith(compareBy({ it.first }, { it.second }))
            .take(limit)
            .map { channels[it.second] }
    }
}
