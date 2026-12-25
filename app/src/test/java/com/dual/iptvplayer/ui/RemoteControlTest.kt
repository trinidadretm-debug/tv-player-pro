package com.dual.iptvplayer.ui

import android.app.Application
import android.view.KeyEvent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.preferences.UserPreferencesDataStore
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.player.KeyEventHandler
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.dashboard.NavDestination
import com.dual.iptvplayer.ui.dashboard.TvSideNavigationRail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.ThreadPoolExecutor

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land")
class RemoteControlTest {

    @get:Rule
    val compose = createComposeRule()

    private fun viewModel(): PlayerViewModel {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val queries = Executors.newFixedThreadPool(4) as ThreadPoolExecutor
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().setQueryExecutor(queries).build()
        val repository = ChannelRepository(database.channelDao(), database.favoriteDao(), database.historyDao())
        val viewModel = PlayerViewModel(
            context,
            repository,
            EpgRepository(database.epgDao()),
            SettingsRepository(UserPreferencesDataStore(context))
        )
        cleanUp += {
            androidx.lifecycle.ViewModelStore().apply { put("vm", viewModel) }.clear()
            kotlinx.coroutines.runBlocking { repository.close() }
            // Cancelling does not stop a query already running: closing under it fails in the next test
            val limit = System.currentTimeMillis() + 5_000
            var idleChecks = 0
            while (idleChecks < 3 && System.currentTimeMillis() < limit) {
                idleChecks = if (queries.activeCount == 0 && queries.queue.isEmpty()) idleChecks + 1 else 0
                Thread.sleep(10)
            }
            database.close()
        }
        return viewModel
    }

    private val cleanUp = mutableListOf<() -> Unit>()

    /** Queries left running would break the next test */
    @org.junit.After
    fun tearDown() = cleanUp.forEach { it() }

    private fun down(keyCode: Int, repeat: Int = 0) = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, repeat)

    @Test
    fun `the main menu can be walked down to Configuracion with the remote`() {
        val selected = mutableStateOf(NavDestination.HOME)
        compose.setContent {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard) }
            TvSideNavigationRail(currentDestination = selected.value, onDestinationSelected = { selected.value = it })
        }
        compose.waitForIdle()

        repeat(NavDestination.entries.size - 1) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
        }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()

        assertEquals(NavDestination.SETTINGS, selected.value)
    }

    @Test
    fun `holding BACK does not close the app but pressing it twice does`() {
        var exits = 0
        val handler = KeyEventHandler(viewModel(), onNavigateBack = { exits++ })
        for (repeat in 0..10) handler.handleKeyEvent(down(KeyEvent.KEYCODE_BACK, repeat))
        assertEquals(0, exits)
        handler.handleKeyEvent(down(KeyEvent.KEYCODE_BACK))
        assertEquals(1, exits)
    }

    @Test
    fun `after pressing Favorito the arrows still move between the OSD buttons`() {
        val vm = viewModel()
        vm.playChannel(ChannelEntity(id = 1, playlistId = 1, streamUrl = "http://127.0.0.1/1.m3u8", name = "Uno"))
        val handler = KeyEventHandler(vm, onNavigateBack = {})
        handler.handleKeyEvent(down(KeyEvent.KEYCODE_DPAD_DOWN)) // focus goes to the buttons
        vm.toggleFavorite()

        // Not consumed: Compose moves the focus to the next button
        assertFalse(handler.handleKeyEvent(down(KeyEvent.KEYCODE_DPAD_RIGHT)))
        assertFalse(vm.uiState.value.isQuickEpgVisible)
        assertTrue(vm.uiState.value.isOsdVisible)
    }

    @Test
    fun `the menu stops the video and coming back resumes it`() {
        val vm = viewModel()
        vm.playChannel(ChannelEntity(id = 1, playlistId = 1, streamUrl = "http://127.0.0.1/1.m3u8", name = "Uno"))
        vm.suspendPlayback()
        assertEquals(0, vm.exoPlayerManager.getPlayer().mediaItemCount)
        vm.resumePlayback()
        assertEquals(1, vm.exoPlayerManager.getPlayer().mediaItemCount)
    }

    @Test
    fun `typing a number shows it and OK does not open the channel list`() {
        val vm = viewModel()
        val handler = KeyEventHandler(vm, onNavigateBack = {})
        handler.handleKeyEvent(down(KeyEvent.KEYCODE_1))
        handler.handleKeyEvent(down(KeyEvent.KEYCODE_NUMPAD_5))
        assertEquals("15", vm.uiState.value.typedNumber)
        handler.handleKeyEvent(down(KeyEvent.KEYCODE_DPAD_CENTER))
        assertEquals("", vm.uiState.value.typedNumber)
        assertEquals("No hay ningún canal con el número 15", vm.uiState.value.notice)
        assertFalse(vm.uiState.value.isQuickChannelListVisible)
    }

    @Test
    fun `leaving a movie gives back the channel watched before`() {
        val vm = viewModel()
        vm.playChannel(ChannelEntity(id = 1, playlistId = 1, streamUrl = "http://127.0.0.1/1.m3u8", name = "Uno"))
        vm.suspendPlayback()
        vm.playVod(com.dual.iptvplayer.data.model.VodItem("k", "Peli", "", "http://127.0.0.1/p.mp4"))
        assertEquals("http://127.0.0.1/p.mp4", vm.exoPlayerManager.getPlayer().currentMediaItem?.localConfiguration?.uri.toString())
        vm.stopVod()
        vm.resumePlayback()
        assertEquals("Uno", vm.uiState.value.currentChannel?.name)
        assertEquals("http://127.0.0.1/1.m3u8", vm.exoPlayerManager.getPlayer().currentMediaItem?.localConfiguration?.uri.toString())
    }
}
