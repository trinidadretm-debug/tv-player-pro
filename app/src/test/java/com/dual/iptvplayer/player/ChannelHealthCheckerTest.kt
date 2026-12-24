package com.dual.iptvplayer.player

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.repository.ChannelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class ChannelHealthCheckerTest {

    @Test
    fun `only the channels without real video are hidden`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val online = ShadowNetworkCapabilities.newInstance()
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        shadowOf(manager).setNetworkCapabilities(manager.activeNetwork, online)

        val slowOnce = java.util.concurrent.atomic.AtomicInteger()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/ok.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nlow/list.m3u8")
                "/low/list.m3u8" -> MockResponse().setBody("#EXTM3U\n#EXTINF:5,\nseg.ts")
                "/low/seg.ts" -> MockResponse().setBody("G".repeat(1000))
                "/busy.ts" -> if (slowOnce.getAndIncrement() == 0) MockResponse().setResponseCode(503) else MockResponse().setBody("G".repeat(1000))
                "/page.m3u8" -> MockResponse().setBody("<html>" + "x".repeat(1000))
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()

        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val library = LibraryStore(context)
        val repository = ChannelRepository(db.channelDao(), db.favoriteDao(), db.historyDao(), library)
        db.playlistDao().insertPlaylist(PlaylistEntity(id = 1, name = "p", url = "u"))
        db.channelDao().insertChannels(listOf("ok.m3u8", "busy.ts", "page.m3u8", "gone.m3u8").mapIndexed { i, path ->
            ChannelEntity(id = i + 1L, playlistId = 1, streamUrl = server.url("/$path").toString(), name = "Prueba $path", groupTitle = "g")
        })

        val scope = CoroutineScope(Dispatchers.IO)
        val checker = ChannelHealthChecker(context, repository, scope)
        checker.start()
        val end = withTimeout(20_000) { checker.state.first { it.message != null } }
        assertEquals("Revisión terminada: 2 canales caídos de 4.", end.message)
        assertEquals(setOf("page.m3u8", "gone.m3u8"), library.deadUrls.value.map { it.substringAfterLast('/') }.toSet())
        scope.cancel()
        server.shutdown()
        repository.close()
        db.close()
    }
}
