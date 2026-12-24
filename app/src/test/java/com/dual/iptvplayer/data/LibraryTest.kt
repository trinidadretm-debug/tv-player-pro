package com.dual.iptvplayer.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.preferences.ProgramReminder
import com.dual.iptvplayer.data.repository.ChannelRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LibraryTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var db: AppDatabase
    private lateinit var library: LibraryStore
    private lateinit var repository: ChannelRepository

    private fun ch(id: Long, name: String, group: String) =
        ChannelEntity(id = id, playlistId = 1, streamUrl = "http://x/$id", name = name, groupTitle = group, channelNumber = id.toInt(), orderIndex = id.toInt())

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        library = LibraryStore(context)
        repository = ChannelRepository(db.channelDao(), db.favoriteDao(), db.historyDao(), library)
        db.playlistDao().insertPlaylist(PlaylistEntity(id = 1, name = "p", url = "u"))
        db.channelDao().insertChannels(listOf(ch(1, "Uno", "Cine"), ch(2, "Dos", "Cine"), ch(3, "Tres", "Adultos")))
    }

    @After
    fun tearDown() = runBlocking {
        repository.close()
        db.close()
    }

    private fun visible(expected: List<String>) = runBlocking {
        withTimeout(5_000) { repository.getAllChannelsFlow().first { list -> list.map { it.name } == expected } }
        Unit
    }

    @Test
    fun `a channel is hidden the second time it fails and comes back when it works`() {
        val now = 1_000_000_000L
        library.recordFailure("http://x/1", now)
        library.recordFailure("http://x/1", now + 1_000) // the same outage
        visible(listOf("Uno", "Dos", "Tres"))
        library.recordFailure("http://x/1", now + 3_600_000)
        visible(listOf("Dos", "Tres"))
        library.setHideDead(false)
        visible(listOf("Uno", "Dos", "Tres"))
        library.setHideDead(true)
        visible(listOf("Dos", "Tres"))
        library.recordSuccess("http://x/1")
        visible(listOf("Uno", "Dos", "Tres"))
    }

    @Test
    fun `locked categories disappear everywhere until the PIN is typed`() = runBlocking {
        db.favoriteDao().addFavorite(com.dual.iptvplayer.data.model.FavoriteEntity(3))
        library.setPin("1234")
        library.toggleCategoryLock("Adultos")
        library.lock()
        visible(listOf("Uno", "Dos"))
        assertTrue(repository.getFavoritesFlow().first().isEmpty())
        assertEquals(null, repository.getChannelById(3))
        assertEquals(listOf("Cine"), repository.getCategoriesWithCountFlow().first().map { it.groupTitle })
        library.removePin() // needs to be unlocked first
        assertTrue(library.parental.value.hasPin)
        assertFalse(library.unlock("0000"))
        // Survives a restart, locked
        assertFalse(LibraryStore(context).parental.value.isUnlocked)
        assertTrue(library.unlock("1234"))
        visible(listOf("Uno", "Dos", "Tres"))
    }

    @Test
    fun `too many wrong PINs block the right one for a minute`() {
        library.setPin("1234")
        library.lock()
        repeat(5) { assertFalse(library.unlock("9999", now = 1_000)) }
        assertFalse(library.unlock("1234", now = 2_000))
        assertTrue(library.unlock("1234", now = 62_000))
    }

    @Test
    fun `favorites keep the user's order and survive a backup`() = runBlocking {
        listOf(1L, 2L, 3L).forEach { repository.toggleFavorite(it) }
        val list = repository.getFavoritesFlow().first()
        repository.saveFavoriteOrder(listOf(list[2], list[0], list[1]))
        assertEquals(listOf("Tres", "Uno", "Dos"), repository.getFavoritesFlow().first().map { it.name })

        val file = repository.exportFavorites()
        listOf(1L, 2L, 3L).forEach { repository.toggleFavorite(it) }
        library.setFavoriteOrder(emptyList())
        assertEquals(3 to 3, repository.importFavorites(file))
        assertEquals(listOf("Tres", "Uno", "Dos"), repository.getFavoritesFlow().first().map { it.name })
        assertTrue(runCatching { repository.importFavorites("{\"otra\":1}") }.isFailure)
    }

    @Test
    fun `a reminder is set, kept and removed with the same button`() {
        val now = System.currentTimeMillis()
        val reminder = ProgramReminder("http://x/1", "Uno", "Noticias", now + 60_000, now + 120_000)
        assertTrue(library.toggleReminder(reminder))
        assertEquals(listOf(reminder), LibraryStore(context).reminders.value)
        assertFalse(library.toggleReminder(reminder))
        assertTrue(library.reminders.value.isEmpty())
    }

    @Test
    fun `the first channel is found right after the first import`() = runBlocking {
        db.channelDao().deleteChannelsByPlaylist(1)
        val watcher = launch(kotlinx.coroutines.Dispatchers.Default) { repository.getAllChannelsFlow().collect {} }
        visible(emptyList())
        db.channelDao().insertChannels(listOf(ch(1, "Uno", "Cine")))
        assertEquals("Uno", repository.getFirstChannel()?.name)
        watcher.cancel()
    }
}
