package com.dual.iptvplayer.playlist

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.EpgProgramEntity
import com.dual.iptvplayer.data.model.FavoriteEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.repository.EpgRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlaylistSyncTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun `a source that answers an error page keeps the channels and favorites`() = runBlocking {
        val file = folder.newFile("lista.m3u")
        file.writeText("#EXTM3U\n#EXTINF:-1,Uno\nhttp://t/1\n#EXTINF:-1,Dos\nhttp://t/2\n")
        val id = database.playlistDao().insertPlaylist(PlaylistEntity(name = "L", url = file.path))
        val sync = PlaylistSyncManager(database)
        assertTrue(sync.syncPlaylist(id).isSuccess)
        val channel = database.channelDao().getFirstChannelOfPlaylist(id)!!
        database.favoriteDao().addFavorite(FavoriteEntity(channelId = channel.id))

        file.writeText("<html><body>Cuenta caducada</body></html>")
        var last: SyncProgress? = null
        assertTrue(sync.syncPlaylist(id) { last = it }.isFailure)

        assertTrue(last is SyncProgress.Error)
        assertEquals(2, database.channelDao().getTotalChannelCount())
        assertEquals(1, database.channelDao().getFavoriteChannelKeys(id).size)
        assertEquals(2, database.playlistDao().getPlaylistById(id)!!.channelCount)
    }

    @Test
    fun `every failure reaches the screen, or its spinner never stops`() = runBlocking {
        val id = database.playlistDao().insertPlaylist(PlaylistEntity(name = "L", url = "/no/existe.m3u"))
        var last: SyncProgress? = null
        PlaylistSyncManager(database).syncPlaylist(id) { last = it }
        assertTrue(last is SyncProgress.Error)
    }

    @Test
    fun `a channel looked up before the guide arrived shows it afterwards`() = runBlocking {
        val guide = EpgRepository(database.epgDao())
        assertNull(guide.getCurrentAndNextProgram("CanalPrueba.do", "Canal Prueba").first)

        val now = System.currentTimeMillis()
        database.epgDao().insertPrograms(
            listOf(EpgProgramEntity(channelTvgId = "CanalPrueba.do", title = "Noticiero", startEpochMillis = now - 60_000, endEpochMillis = now + 600_000))
        )
        val version = guide.guideVersion.value
        guide.clearCache()

        assertEquals(version + 1, guide.guideVersion.value)
        assertNotNull(guide.getCurrentAndNextProgram("CanalPrueba.do", "Canal Prueba").first)
    }

    @Test
    fun `a cut guide keeps the old one and a complete one replaces it`() = runBlocking {
        val now = System.currentTimeMillis()
        val dao = database.epgDao()
        dao.insertPrograms(listOf(EpgProgramEntity(channelTvgId = "a.do", title = "Viejo", startEpochMillis = now - 60_000, endEpochMillis = now + 600_000)))
        val format = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US)
        val xml = buildString {
            append("<tv>")
            repeat(2_500) { i ->
                val start = now - 60_000 + i * 600_000L
                append("<programme start=\"${format.format(start)}\" stop=\"${format.format(start + 600_000)}\" channel=\"a.do\"><title>Nuevo $i</title></programme>")
            }
            append("</tv>")
        }
        val bytes = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(xml.toByteArray()) } }.toByteArray()
        val cut = folder.newFile("cut.xml.gz").apply { writeBytes(bytes.copyOf(bytes.size / 2)) }
        val good = folder.newFile("good.xml.gz").apply { writeBytes(bytes) }
        val sync = com.dual.iptvplayer.epg.EpgSyncManager(database)

        sync.syncEpg(cut.absolutePath, forceSync = true)
        assertEquals("Viejo", EpgRepository(dao).getCurrentAndNextProgram("a.do", "A").first?.title)
        assertEquals(1, dao.getProgramCount())

        sync.syncEpg(good.absolutePath, forceSync = true)
        assertEquals("Nuevo 0", EpgRepository(dao).getCurrentAndNextProgram("a.do", "A").first?.title)
        assertTrue(dao.getProgramCount() in 300..400) // 60 hours ahead, not the 17 days of the file
    }
}
