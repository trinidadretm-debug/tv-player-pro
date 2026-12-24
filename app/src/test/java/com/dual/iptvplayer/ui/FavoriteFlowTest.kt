package com.dual.iptvplayer.ui

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsDisplayed
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.live.QuickChannelSidebar
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the real composables and a real Room database with remote-control keys */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class FavoriteFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var repository: ChannelRepository
    private var channelId = 0L

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Application>(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        repository = ChannelRepository(database.channelDao(), database.favoriteDao(), database.historyDao())
        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(PlaylistEntity(name = "Test", url = "asset:///t.m3u"))
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(playlistId = playlistId, streamUrl = "http://t/1", name = "Canal Uno", groupTitle = "General", channelNumber = 1, orderIndex = 0),
                    ChannelEntity(playlistId = playlistId, streamUrl = "http://t/2", name = "Canal Dos", groupTitle = "General", channelNumber = 2, orderIndex = 1)
                )
            )
            channelId = database.channelDao().getChannelKeys(playlistId).first().id
        }
    }

    @After
    fun tearDown() {
        kotlinx.coroutines.runBlocking { repository.close() }
        database.close()
    }

    private fun isFavorite() = runBlocking { repository.isFavorite(channelId) }

    @Test
    fun `OK on a TvButton runs its action`() {
        val clicks = mutableIntStateOf(0)
        val focus = FocusRequester()
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            Box {
                TvButton(text = "Favorito", onClick = { clicks.intValue++ }, modifier = Modifier.focusRequester(focus))
            }
            LaunchedEffect(Unit) {
                inputMode.requestInputMode(InputMode.Keyboard)
                focus.requestFocus()
            }
        }
        compose.waitForIdle()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals(1, clicks.intValue)
    }

    @Test
    fun `holding OK on a channel then OK on the menu saves the favorite`() {
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            val channels by remember { repository.getAllChannelsFlow() }.collectAsState(initial = emptyList())
            val favorites by remember { repository.getFavoritesFlow() }.collectAsState(initial = emptyList())
            if (channels.isNotEmpty()) {
                QuickChannelSidebar(
                    isVisible = true,
                    channels = channels,
                    favorites = favorites,
                    categories = emptyList(),
                    currentChannel = channels.first(),
                    channelRepository = repository,
                    onChannelSelected = {},
                    onClose = {}
                )
            }
        }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Canal Uno").assertIsDisplayed() }.isSuccess }
        compose.mainClock.advanceTimeBy(1_000)

        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(700)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(600)

        compose.onNodeWithText("Agregar a Favoritos").assertIsDisplayed()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(100)
        // The menu closes right away, without waiting for the database
        assertEquals(0, compose.onAllNodesWithText("Agregar a Favoritos").fetchSemanticsNodes().size)
        compose.waitUntil(5_000) { isFavorite() }
        assertTrue(isFavorite())
    }
}
