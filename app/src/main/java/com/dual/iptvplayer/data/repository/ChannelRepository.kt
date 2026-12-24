package com.dual.iptvplayer.data.repository

import com.dual.iptvplayer.data.database.dao.ChannelDao
import com.dual.iptvplayer.data.database.dao.ChannelKey
import com.dual.iptvplayer.data.database.dao.FavoriteDao
import com.dual.iptvplayer.data.database.dao.HistoryDao
import com.dual.iptvplayer.data.model.CategorySummary
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.FavoriteEntity
import com.dual.iptvplayer.data.model.HistoryEntity
import com.dual.iptvplayer.data.preferences.ChannelFilter
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.player.ChannelSources
import com.dual.iptvplayer.playlist.ChannelRelinker
import kotlinx.coroutines.Dispatchers
import com.dual.iptvplayer.utils.ChannelOrder
import com.dual.iptvplayer.utils.ChannelSearch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class ChannelRepository(
    private val channelDao: ChannelDao,
    private val favoriteDao: FavoriteDao,
    private val historyDao: HistoryDao,
    /** Hidden channels, parental control and favorites order; null = no filtering (tests) */
    val library: LibraryStore? = null
) {
    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Stops the shared queries before closing the database. The app keeps it open all its life; tests do not */
    suspend fun close() {
        repositoryScope.coroutineContext.job.cancelAndJoin()
    }

    // One shared Room subscription for the full channel list (player, live screen, search):
    // the same list instance is reused, so the search index is only rebuilt when channels change.
    // Lists are put in display order (see [ChannelOrder]) before being shared.
    private val everyChannel: Flow<List<ChannelEntity>> = channelDao.getAllChannelsFlow()
        .map { ChannelOrder.sort(it) }
        .flowOn(Dispatchers.Default)
        .shareIn(repositoryScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val filter: Flow<ChannelFilter> = library?.filter ?: flowOf(ChannelFilter())

    /** Without the channels that are down nor the locked categories */
    private val allChannels: Flow<List<ChannelEntity>> =
        if (library == null) everyChannel
        else combine(everyChannel, filter) { channels, f -> if (f.isEmpty) channels else channels.filter(f::allows) }
            .distinctUntilChanged { old, new -> old === new }
            .flowOn(Dispatchers.Default)
            .shareIn(repositoryScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    fun getAllChannelsFlow(): Flow<List<ChannelEntity>> = allChannels

    /** Including the hidden ones: backups, alternative addresses and the channel check */
    suspend fun getEveryChannel(): List<ChannelEntity> = everyChannel.first()

    fun getChannelsByCategoryFlow(category: String): Flow<List<ChannelEntity>> =
        allChannels.map { list -> list.filter { it.groupTitle == category } }.flowOn(Dispatchers.Default)

    fun getCategoriesWithCountFlow(): Flow<List<CategorySummary>> =
        allChannels.map(::countCategories).flowOn(Dispatchers.Default)

    /** Every category, also the locked ones: only for the parental control settings */
    fun getEveryCategoryFlow(): Flow<List<CategorySummary>> =
        everyChannel.map(::countCategories).flowOn(Dispatchers.Default)

    private fun countCategories(channels: List<ChannelEntity>): List<CategorySummary> =
        channels.groupingBy { it.groupTitle }.eachCount()
            .map { CategorySummary(it.key, it.value) }
            .sortedWith(compareByDescending<CategorySummary> { it.channelCount }.thenBy { it.groupTitle })

    /** Accent-insensitive, relevance-ranked search (see [ChannelSearch]); empty query → no results */
    fun searchChannelsFlow(query: String): Flow<List<ChannelEntity>> =
        if (query.isBlank()) {
            flowOf(emptyList())
        } else {
            allChannels
                .map { channels -> ChannelSearch.search(channels, query) }
                .flowOn(Dispatchers.Default)
        }

    /** In the user's own order; the ones never moved go last, in display order. Favorites are never hidden for being down */
    fun getFavoritesFlow(): Flow<List<ChannelEntity>> = combine(
        channelDao.getFavoriteChannelsFlow(),
        filter,
        library?.favoriteOrder ?: flowOf(emptyList())
    ) { favorites, f, order ->
        val sorted = ChannelOrder.sort(favorites.filterNot(f::isLocked))
        if (order.isEmpty()) return@combine sorted
        val position = order.withIndex().associate { it.value to it.index }
        sorted.sortedBy { position[ChannelSources.keyOf(it)] ?: Int.MAX_VALUE }
    }.flowOn(Dispatchers.Default)

    fun saveFavoriteOrder(favorites: List<ChannelEntity>) {
        library?.setFavoriteOrder(favorites.map { ChannelSources.keyOf(it) })
    }

    /** Favorites as JSON, in order, to keep them in a file */
    suspend fun exportFavorites(): String {
        val list = JSONArray()
        getFavoritesFlow().first().forEach {
            list.put(JSONObject().put("name", it.name).put("url", it.streamUrl).put("tvgId", it.tvgId ?: "").put("group", it.groupTitle))
        }
        return JSONObject().put("app", BACKUP_APP).put("version", 1).put("favorites", list).toString(2)
    }

    /** Adds the favorites of a backup to the current ones. Returns (recovered, in the file) */
    suspend fun importFavorites(json: String): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val root = runCatching { JSONObject(json) }.getOrNull()
        val saved = root?.takeIf { it.optString("app") == BACKUP_APP }?.optJSONArray("favorites")
            ?: throw IllegalArgumentException("El archivo no es una copia de favoritos de TV Player Pro")
        val channels = everyChannel.first()
        val relinker = ChannelRelinker(channels.map { ChannelKey(it.id, it.streamUrl, it.tvgId, it.name) })
        val byId = channels.associateBy { it.id }
        val found = (0 until saved.length()).mapNotNull { i ->
            val item = saved.getJSONObject(i)
            relinker.findId(item.optString("url"), item.optString("tvgId"), item.optString("name"))?.let { byId[it] }
        }.distinctBy { it.id }
        val previous = channelDao.getFavoriteChannelsFlow().first()
        favoriteDao.addFavorites(found.filter { ch -> previous.none { it.id == ch.id } }.map { FavoriteEntity(channelId = it.id) })
        saveFavoriteOrder((found + ChannelOrder.sort(previous)).distinctBy { it.id })
        found.size to saved.length()
    }

    fun isFavoriteFlow(channelId: Long): Flow<Boolean> = favoriteDao.isFavoriteFlow(channelId)

    fun getHistoryFlow(): Flow<List<ChannelEntity>> =
        combine(channelDao.getHistoryChannelsFlow(), filter) { list, f -> list.filterNot(f::isLocked) }

    suspend fun getChannelById(id: Long): ChannelEntity? = withContext(Dispatchers.IO) {
        channelDao.getChannelById(id)?.takeUnless { filter.first().isLocked(it) }
    }

    /** First channel in display order (Dominican channel 1 when present) */
    suspend fun getFirstChannel(): ChannelEntity? = allChannels.first().firstOrNull()
        ?: readChannels().firstOrNull()

    /** Straight from the database: right after the first import the shared list may still be the empty one */
    private suspend fun readChannels(): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val f = filter.first()
        ChannelOrder.sort(channelDao.getAllChannelsFlow().first().filter(f::allows))
    }

    suspend fun getFirstChannelOfPlaylist(playlistId: Long): ChannelEntity? = withContext(Dispatchers.IO) {
        channelDao.getFirstChannelOfPlaylist(playlistId)?.takeIf { filter.first().allows(it) }
            ?: readChannels().firstOrNull { it.playlistId == playlistId }
    }

    /** Channel offered to resume: the last one watched, or the first of the list */
    suspend fun getLastOrFirstChannel(): ChannelEntity? =
        getLastPlayedChannelId()?.let { getChannelById(it) } ?: getFirstChannel()

    /** A channel id may be stale if a playlist re-sync just replaced it: then nothing is saved */
    suspend fun toggleFavorite(channelId: Long) = withContext(Dispatchers.IO) {
        if (favoriteDao.isFavorite(channelId)) {
            favoriteDao.removeFavorite(channelId)
        } else if (channelDao.getChannelById(channelId) != null) {
            favoriteDao.addFavorite(FavoriteEntity(channelId = channelId))
        }
    }

    /** The write may queue behind a guide sync: never make the UI wait, and survive the screen closing */
    fun toggleFavoriteInBackground(channelId: Long) {
        repositoryScope.launch { toggleFavorite(channelId) }
    }

    suspend fun isFavorite(channelId: Long): Boolean = withContext(Dispatchers.IO) {
        favoriteDao.isFavorite(channelId)
    }

    suspend fun recordHistory(channelId: Long) = withContext(Dispatchers.IO) {
        if (channelDao.getChannelById(channelId) == null) return@withContext
        historyDao.recordHistory(
            HistoryEntity(
                channelId = channelId,
                lastPlayedEpochMillis = System.currentTimeMillis()
            )
        )
    }

    suspend fun getLastPlayedChannelId(): Long? = withContext(Dispatchers.IO) {
        historyDao.getLastPlayedChannelId()
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        historyDao.clearHistory()
    }

    suspend fun getTotalChannelCount(): Int = withContext(Dispatchers.IO) {
        channelDao.getTotalChannelCount()
    }

    private companion object {
        const val BACKUP_APP = "TV Player Pro"
    }
}
