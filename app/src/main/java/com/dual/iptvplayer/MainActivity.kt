package com.dual.iptvplayer

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.dual.iptvplayer.navigation.AppNavHost
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.theme.DualIPTVPlayerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    // Registered through ViewModelProvider so onCleared() runs and releases ExoPlayer
    private val playerViewModel: PlayerViewModel by viewModels {
        val app = application as DualIptvApp
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PlayerViewModel(
                    context = app.applicationContext,
                    channelRepository = app.channelRepository,
                    epgRepository = app.epgRepository,
                    settingsRepository = app.settingsRepository
                ) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Keep TV screen awake during playback
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Hide system bars for complete fullscreen TV immersion
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())

        val app = application as DualIptvApp
        if (savedInstanceState == null) app.updateManager.onAppOpened()

        // TVs stay on for days: while visible, re-check hourly for playlists / guide feeds that are due.
        // The refresh itself runs in the app scope so leaving the app never cancels it halfway.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(REFRESH_CHECK_INTERVAL_MS)
                    app.applicationScope.launch {
                        try {
                            app.refreshDueSources()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            }
        }

        // Without connection yet (TV just turned on) it tries again soon, less and less often
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var retry = UPDATE_RETRY_MS
                while (true) {
                    app.updateManager.check()
                    app.updateManager.state.first { !it.isChecking }
                    if (app.updateManager.hasCheckFailed) {
                        delay(retry)
                        retry = (retry * 2).coerceAtMost(REFRESH_CHECK_INTERVAL_MS)
                    } else {
                        retry = UPDATE_RETRY_MS
                        delay(REFRESH_CHECK_INTERVAL_MS)
                    }
                }
            }
        }

        setContent {
            DualIPTVPlayerTheme {
                AppNavHost(
                    playerViewModel = playerViewModel,
                    playlistRepository = app.playlistRepository,
                    channelRepository = app.channelRepository,
                    epgRepository = app.epgRepository,
                    settingsRepository = app.settingsRepository,
                    database = app.database,
                    updateManager = app.updateManager
                )
            }
        }
    }

    /** The system file picker is on top: come back to the same screen instead of closing */
    var isPickingFile = false

    override fun onStart() {
        super.onStart()
        if (isPickingFile) {
            isPickingFile = false
            playerViewModel.resumeAfterFilePicker()
        }
    }

    override fun onResume() {
        super.onResume()
        isPickingFile = false // a dialog over the app (the installer) never stopped it
    }

    // No stop in onPause: transient overlays (Alexa / Google Assistant, notifications)
    // pause the activity without resuming playback afterwards, leaving a black screen.

    override fun onStop() {
        super.onStop()
        // Leaving the app (Home / another app): stop streaming and exit like a classic TV app.
        // Released in PlayerViewModel.onCleared() once the activity is destroyed.
        if (isChangingConfigurations) return // being recreated, not left
        playerViewModel.exoPlayerManager.stop()
        if (!isPickingFile) {
            (application as DualIptvApp).channelRepository.library?.lock() // the PIN is asked again next time
            finish()
        }
    }

    private companion object {
        const val UPDATE_RETRY_MS = 15 * 1000L
        const val REFRESH_CHECK_INTERVAL_MS = 60 * 60 * 1000L
    }
}
