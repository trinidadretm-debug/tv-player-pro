package com.dual.iptvplayer.playlist

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.PlaylistEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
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
class XtreamTest {
    private val server = MockWebServer()
    private var auth = 1

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                if (url.encodedPath != "/player_api.php") return MockResponse().setResponseCode(404)
                return MockResponse().setBody(
                    when (url.queryParameter("action")) {
                        null -> """{"user_info":{"auth":$auth,"status":"Active","allowed_output_formats":["m3u8","ts"]},"server_info":{"port":"80"}}"""
                        "get_live_categories" -> """[{"category_id":"7","category_name":"Deportes","parent_id":0}]"""
                        "get_live_streams" -> """[{"num":5,"name":"Canal A","stream_id":10,"stream_icon":null,"epg_channel_id":"a.do","category_id":"7","category_ids":[7]},{"num":"6","name":"Canal B","stream_id":"11","category_id":null}]"""
                        "get_vod_streams" -> """[{"stream_id":3,"name":"Peli","rating":7.5,"container_extension":"mkv"}]"""
                        "get_series_info" -> """{"info":{},"episodes":{"2":[{"id":"21","episode_num":1,"season":2,"container_extension":"mp4","info":{}}],"1":[{"id":"12","episode_num":"2","title":"Dos","season":1},{"id":"11","episode_num":1,"season":1}]}}"""
                        else -> "[]"
                    }
                )
            }
        }
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private val account get() = XtreamAccount(server.url("/").toString().trimEnd('/'), "us&er", "pa ss")

    @Test
    fun `the account survives being stored as a playlist address`() {
        assertEquals(account, XtreamAccount.from(account.toPlaylistUrl()))
        assertEquals("http://servidor.com:8080", XtreamAccount.normalizeServer(" servidor.com:8080/get.php?username=x "))
        val shown = PlaylistEntity(name = "x", url = account.toPlaylistUrl()).publicUrl()
        assertFalse(shown.contains("pa"))
        assertEquals("http://a/xmltv.php?username=•••&password=•••", hideCredentials("http://a/xmltv.php?username=u&password=p"))
    }

    @Test
    fun `live channels, movies and episodes are read`() = runBlocking {
        val client = XtreamClient(account)
        val channels = client.liveChannels(9)
        assertEquals(listOf("Canal A", "Canal B"), channels.map { it.name })
        assertEquals(listOf("Deportes", "General"), channels.map { it.groupTitle })
        assertTrue(channels[0].streamUrl.endsWith("/live/us&er/pa%20ss/10.m3u8"))
        assertEquals("a.do", channels[0].tvgId)
        assertTrue(client.movies("1").single().url.endsWith("/movie/us&er/pa%20ss/3.mkv"))
        val episodes = client.episodes(XtreamSeries("1", "Serie", null, ""))
        assertEquals(listOf("T1 E1", "T1 E2 • Dos", "T2 E1"), episodes.map { it.subtitle })
        assertTrue(client.movieCategories().isEmpty())
    }

    @Test
    fun `a wrong password is explained and never reaches the message`() = runBlocking {
        auth = 0
        val error = runCatching { XtreamClient(account).login() }.exceptionOrNull()
        assertEquals("Usuario o contraseña incorrectos", error?.message)
    }

    @Test
    fun `syncing the playlist imports the live channels`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        val id = db.playlistDao().insertPlaylist(PlaylistEntity(name = "x", url = account.toPlaylistUrl()))
        assertEquals(2, PlaylistSyncManager(db).syncPlaylist(id).getOrThrow())
        assertEquals(2, db.channelDao().getAllChannelsFlow().first().size)
        assertTrue(db.playlistDao().getPlaylistById(id)!!.epgUrl!!.contains("xmltv.php"))
        Thread.sleep(300) // the guide download it starts ends in 404
        db.close()
    }
}
