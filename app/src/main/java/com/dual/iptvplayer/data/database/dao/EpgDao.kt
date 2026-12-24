package com.dual.iptvplayer.data.database.dao

import androidx.room.*
import com.dual.iptvplayer.data.model.EpgProgramEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface EpgDao {

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND :currentTime >= startEpochMillis 
          AND :currentTime < endEpochMillis 
        LIMIT 1
    """)
    suspend fun getCurrentProgram(
        keys: List<String>,
        currentTime: Long
    ): EpgProgramEntity?

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND startEpochMillis >= :currentTime 
        ORDER BY startEpochMillis ASC 
        LIMIT 1
    """)
    suspend fun getNextProgram(
        keys: List<String>,
        currentTime: Long
    ): EpgProgramEntity?

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND endEpochMillis > :startTime 
          AND startEpochMillis < :endTime 
        GROUP BY startEpochMillis, title
        ORDER BY startEpochMillis ASC
    """)
    fun getProgramsForChannelFlow(
        keys: List<String>,
        startTime: Long,
        endTime: Long
    ): Flow<List<EpgProgramEntity>>

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND endEpochMillis > :startTime 
          AND startEpochMillis < :endTime 
        GROUP BY startEpochMillis, title
        ORDER BY startEpochMillis ASC
    """)
    suspend fun getProgramsForChannelList(
        keys: List<String>,
        startTime: Long,
        endTime: Long
    ): List<EpgProgramEntity>

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND endEpochMillis > :currentTime 
        GROUP BY startEpochMillis, title
        ORDER BY startEpochMillis ASC 
        LIMIT :limit
    """)
    fun getUpcomingProgramsFlow(
        keys: List<String>,
        currentTime: Long,
        limit: Int
    ): Flow<List<EpgProgramEntity>>

    @Query("""
        SELECT * FROM epg_programs 
        WHERE channelTvgId IN (:keys)
          AND endEpochMillis > :currentTime 
        GROUP BY startEpochMillis, title
        ORDER BY startEpochMillis ASC 
        LIMIT :limit
    """)
    suspend fun getUpcomingProgramsList(
        keys: List<String>,
        currentTime: Long,
        limit: Int
    ): List<EpgProgramEntity>

    /** Guide channels among [keys] with programs left, flagging the ones airing something at [now] */
    @Query("""
        SELECT channelTvgId AS channelTvgId,
               MAX(CASE WHEN startEpochMillis <= :now THEN 1 ELSE 0 END) AS airingNow
        FROM epg_programs
        WHERE channelTvgId IN (:keys)
          AND endEpochMillis > :now
        GROUP BY channelTvgId
    """)
    suspend fun getGuideChannelCandidates(
        keys: List<String>,
        now: Long
    ): List<GuideChannelCandidate>

    @Query("SELECT COUNT(*) FROM epg_programs")
    suspend fun getProgramCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrograms(programs: List<EpgProgramEntity>)

    /** The start is there for its index: without it the whole table is read */
    @Query("DELETE FROM epg_programs WHERE startEpochMillis < :cutoffTime AND endEpochMillis < :cutoffTime")
    suspend fun deleteOldPrograms(cutoffTime: Long)

    @Query("DELETE FROM epg_programs WHERE channelTvgId = :channelTvgId")
    suspend fun deleteProgramsForChannel(channelTvgId: String)

    @Query("DELETE FROM epg_programs")
    suspend fun deleteAllPrograms()
}

data class GuideChannelCandidate(val channelTvgId: String, val airingNow: Boolean)

