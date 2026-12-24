package com.dual.iptvplayer.data.repository

import com.dual.iptvplayer.data.database.dao.EpgDao
import com.dual.iptvplayer.data.model.EpgProgramEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.dual.iptvplayer.epg.EpgChannelMapper
import java.util.Locale

class EpgRepository(
    private val epgDao: EpgDao
) {
    // High-speed in-memory LRU cache for current & next program lookups
    private val programCache = object : androidx.collection.LruCache<String, Pair<Long, Pair<EpgProgramEntity?, EpgProgramEntity?>>>(300) {}

    private val _guideVersion = MutableStateFlow(0)
    /** Bumped whenever the guide data changes, so screens already open reload their programs */
    val guideVersion: StateFlow<Int> = _guideVersion.asStateFlow()

    // Guide channel chosen for each playlist channel: (resolvedAt, XMLTV channel id or null)
    private val guideChannelCache = object : androidx.collection.LruCache<String, Pair<Long, String?>>(1000) {}

    /**
     * The candidate keys of a channel often hit the same channel in several country feeds
     * (DisneyChannel.mx / .us / .es...). Querying them all at once mixed schedules, so exactly one
     * guide channel is picked: one airing something now first, then the mapper's key priority
     * (own id → RD → Latin America → US → Spain).
     */
    private suspend fun resolveGuideKeys(
        channelTvgId: String?,
        channelName: String?,
        category: String?
    ): List<String> {
        val now = System.currentTimeMillis()
        val cacheKey = "${channelTvgId.orEmpty()}|${channelName.orEmpty()}|${category.orEmpty()}"
        synchronized(guideChannelCache) { guideChannelCache.get(cacheKey) }?.let { (resolvedAt, id) ->
            if (now - resolvedAt < GUIDE_CHANNEL_TTL_MS) return listOfNotNull(id)
        }

        val keys = EpgChannelMapper.getCandidateKeysForChannel(channelTvgId, channelName, category)
        val chosen = if (keys.isEmpty()) {
            null
        } else {
            val priority = keys.withIndex().associate { (i, key) -> key.lowercase(Locale.ROOT) to i }
            epgDao.getGuideChannelCandidates(keys, now)
                .minWithOrNull(
                    compareBy(
                        { if (it.airingNow) 0 else 1 },
                        { priority[it.channelTvgId.lowercase(Locale.ROOT)] ?: Int.MAX_VALUE }
                    )
                )
                ?.channelTvgId
        }
        synchronized(guideChannelCache) { guideChannelCache.put(cacheKey, Pair(now, chosen)) }
        return listOfNotNull(chosen)
    }

    suspend fun getCurrentAndNextProgram(
        channelTvgId: String?,
        channelName: String?,
        category: String? = null
    ): Pair<EpgProgramEntity?, EpgProgramEntity?> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val cacheKey = "${channelTvgId.orEmpty()}_${channelName.orEmpty()}_${category.orEmpty()}"

        // If cached within the last 60 seconds and still valid for the current program duration
        val cached = synchronized(programCache) { programCache.get(cacheKey) }
        if (cached != null) {
            val (cachedAt, pair) = cached
            val currentProg = pair.first
            if ((now - cachedAt) < 60_000L && (currentProg == null || (now >= currentProg.startEpochMillis && now < currentProg.endEpochMillis))) {
                return@withContext pair
            }
        }

        val keys = resolveGuideKeys(channelTvgId, channelName, category)

        if (keys.isEmpty()) {
            return@withContext Pair(null, null)
        }

        val current = epgDao.getCurrentProgram(keys, now)
        val next = epgDao.getNextProgram(keys, now)
        val result = Pair(current, next)
        synchronized(programCache) {
            programCache.put(cacheKey, Pair(now, result))
        }
        result
    }

    suspend fun getUpcomingProgramsList(
        channelTvgId: String?,
        channelName: String? = null,
        category: String? = null,
        currentTime: Long = System.currentTimeMillis(),
        limit: Int = 4
    ): List<EpgProgramEntity> = withContext(Dispatchers.IO) {
        val keys = resolveGuideKeys(channelTvgId, channelName, category)
        if (keys.isEmpty()) {
            return@withContext emptyList()
        }
        epgDao.getUpcomingProgramsList(keys, currentTime, limit).distinctBy { it.startEpochMillis }
    }

    suspend fun getProgramsForChannelList(
        channelTvgId: String?,
        channelName: String? = null,
        category: String? = null,
        startTime: Long,
        endTime: Long
    ): List<EpgProgramEntity> = withContext(Dispatchers.IO) {
        val keys = resolveGuideKeys(channelTvgId, channelName, category)
        if (keys.isEmpty()) {
            return@withContext emptyList()
        }
        epgDao.getProgramsForChannelList(keys, startTime, endTime).distinctBy { it.startEpochMillis }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getProgramsForChannelFlow(
        channelTvgId: String?,
        channelName: String? = null,
        category: String? = null,
        startTime: Long,
        endTime: Long
    ): Flow<List<EpgProgramEntity>> =
        flow { emit(resolveGuideKeys(channelTvgId, channelName, category)) }
            .flowOn(Dispatchers.IO)
            .flatMapLatest { keys ->
                if (keys.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    epgDao.getProgramsForChannelFlow(keys, startTime, endTime).map { list ->
                        list.distinctBy { it.startEpochMillis }
                    }
                }
            }

    fun getProgramsForChannelFlow(
        channelTvgId: String?,
        startTime: Long,
        endTime: Long
    ): Flow<List<EpgProgramEntity>> = getProgramsForChannelFlow(channelTvgId, null, null, startTime, endTime)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun getUpcomingProgramsFlow(
        channelTvgId: String?,
        channelName: String? = null,
        category: String? = null,
        currentTime: Long = System.currentTimeMillis(),
        limit: Int = 6
    ): Flow<List<EpgProgramEntity>> =
        flow { emit(resolveGuideKeys(channelTvgId, channelName, category)) }
            .flowOn(Dispatchers.IO)
            .flatMapLatest { keys ->
                if (keys.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    epgDao.getUpcomingProgramsFlow(keys, currentTime, limit).map { list ->
                        list.distinctBy { it.startEpochMillis }
                    }
                }
            }

    suspend fun getProgramCount(): Int = withContext(Dispatchers.IO) {
        epgDao.getProgramCount()
    }

    /** Drops cached lookups and guide channel choices (call after the guide was cleared or replaced) */
    fun clearCache() {
        synchronized(programCache) { programCache.evictAll() }
        synchronized(guideChannelCache) { guideChannelCache.evictAll() }
        _guideVersion.update { it + 1 }
    }

    private companion object {
        // Re-pick the guide channel now and then: feeds come and go between syncs
        const val GUIDE_CHANNEL_TTL_MS = 30 * 60 * 1000L
    }
}
