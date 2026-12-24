package com.dual.iptvplayer.player

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlayerStatus
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.preferences.UserPreferencesDataStore
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ChannelSourcesTest {

    private fun ch(id: Long, name: String, tvgId: String?, url: String, group: String = "RD") =
        ChannelEntity(id = id, playlistId = 1, streamUrl = url, name = name, tvgId = tvgId, groupTitle = group)

    @Test
    fun `quality and feed do not make it another channel`() {
        assertEquals(
            ChannelSources.keyOf(ch(1, "Digital 15 HD", "Digital15.do@SD", "a")),
            ChannelSources.keyOf(ch(2, "Digital 15 (720p)", "Digital15.do", "b"))
        )
    }

    @Test
    fun `different channels are never mixed`() {
        // Same id, other channel
        assertNotEquals(ChannelSources.keyOf(ch(1, "RNN", "RNN.do", "a")), ChannelSources.keyOf(ch(2, "RNN Dos", "RNN.do", "b")))
        // Same name, other country
        assertNotEquals(ChannelSources.keyOf(ch(1, "Telemax", "Telemax.do", "a")), ChannelSources.keyOf(ch(2, "Telemax", "Telemax.ar", "b")))
        // Without guide id
        assertNotEquals(ChannelSources.keyOf(ch(1, "TV 5", null, "a", "Chile")), ChannelSources.keyOf(ch(2, "TV 5", null, "b", "Francia")))
    }

    @Test
    fun `the chosen address goes first and repeated ones are dropped`() {
        val main = ch(1, "Uno", "uno", "a")
        val merged = ChannelSources.merge(main, listOf(ch(3, "Uno", "uno", "c", "Otra"), main, ch(2, "Uno", "uno", "b")), listOf(ch(0, "Uno", "uno", "b"), ch(0, "Uno", "uno", "d")))
        assertEquals(listOf("a", "b", "c", "d"), merged.map { it.streamUrl })
    }

    @Test
    fun `when the address goes down the next one plays and the channel stays the same`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val list = listOf(
            ch(1, "Canal X", "canalx.zz", "http://127.0.0.1:9/1.m3u8"),
            ch(2, "Canal X HD", "canalx.zz", "http://127.0.0.1:9/2.m3u8")
        )
        runBlocking {
            db.playlistDao().insertPlaylist(PlaylistEntity(id = 1, name = "p", url = "u"))
            db.channelDao().insertChannels(list)
        }
        val vm = PlayerViewModel(
            context, ChannelRepository(db.channelDao(), db.favoriteDao(), db.historyDao()),
            EpgRepository(db.epgDao()), SettingsRepository(UserPreferencesDataStore(context))
        )
        fun waitFor(what: String, condition: () -> Boolean) {
            val limit = System.currentTimeMillis() + 15_000
            while (!condition()) {
                assertTrue("Sin respuesta: $what", System.currentTimeMillis() < limit)
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(20)
            }
        }
        waitFor("lista") { vm.uiState.value.let { true } && runBlocking { db.channelDao().getFirstChannelOfPlaylist(1) } != null }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        vm.playChannel(list[0])
        waitFor("fuentes") { vm.uiState.value.sourceCount == 2 }

        fun playing() = vm.exoPlayerManager.getPlayer().currentMediaItem?.localConfiguration?.uri.toString()
        vm.exoPlayerManager.onError?.invoke("HTTP 404", false)
        assertEquals("http://127.0.0.1:9/2.m3u8", playing())
        assertEquals(2, vm.uiState.value.sourceNumber)
        assertEquals(1L, vm.uiState.value.currentChannel?.id) // favorites, guide and number don't change

        // Nothing left to try: the error is shown instead of going around forever
        vm.exoPlayerManager.onError?.invoke("HTTP 404", false)
        assertEquals(PlayerStatus.ERROR, vm.uiState.value.status)
        db.close()
    }

    @Test
    fun `the bundled backups can be read`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val telemicro = ch(1, "Telemicro HD", "Telemicro.do", "http://caido/x.m3u8")
        val sources = ChannelSources(context).sourcesFor(telemicro, listOf(telemicro))
        assertEquals("http://caido/x.m3u8", sources.first().streamUrl)
        assertTrue(context.assets.open("iptv_Respaldo.m3u").bufferedReader().use { it.readLine() }.startsWith("#EXTM3U"))
    }
}
