package com.dual.iptvplayer.navigation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.dashboard.DashboardScreen
import com.dual.iptvplayer.ui.live.LiveTvScreen
import com.dual.iptvplayer.ui.live.SleepWarning
import com.dual.iptvplayer.ui.splash.SplashScreen
import com.dual.iptvplayer.ui.vod.VodPlayerScreen
import com.dual.iptvplayer.update.UpdateDialog
import com.dual.iptvplayer.update.UpdateManager

@Composable
fun AppNavHost(
    playerViewModel: PlayerViewModel,
    playlistRepository: PlaylistRepository,
    channelRepository: ChannelRepository,
    epgRepository: EpgRepository,
    settingsRepository: SettingsRepository,
    database: AppDatabase,
    updateManager: UpdateManager? = null,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val sleepState by playerViewModel.uiState.collectAsState()
    val currentActivity = LocalActivity.current
    LaunchedEffect(sleepState.isSleepDue) { if (sleepState.isSleepDue) currentActivity?.finishAffinity() }

    Box(
        // Any button answers "are you still there?", on whatever screen it shows up
        modifier = modifier.onPreviewKeyEvent { event ->
            if (!playerViewModel.uiState.value.isSleepWarningVisible) return@onPreviewKeyEvent false
            if (event.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) playerViewModel.setSleepTimer(0)
            true
        }
    ) {
        NavHost(
            navController = navController,
            startDestination = Screen.Splash.route
        ) {
            composable(Screen.Splash.route) {
                SplashScreen(
                    playlistRepository = playlistRepository,
                    channelRepository = channelRepository,
                    settingsRepository = settingsRepository,
                    onReadyToPlay = { channel ->
                        playerViewModel.playChannel(channel)
                        navController.navigate(Screen.LiveTv.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    },
                    onReadyToDashboard = {
                        navController.navigate(Screen.Dashboard.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Dashboard.route) {
                DashboardScreen(
                    playlistRepository = playlistRepository,
                    channelRepository = channelRepository,
                    epgRepository = epgRepository,
                    settingsRepository = settingsRepository,
                    database = database,
                    onChannelSelected = { channel ->
                        playerViewModel.playChannel(channel)
                        // Reuse the live screen the menu was opened from
                        if (!navController.popBackStack(Screen.LiveTv.route, inclusive = false)) {
                            navController.navigate(Screen.LiveTv.route) { launchSingleTop = true }
                        }
                    },
                    onPlayVod = { item ->
                        playerViewModel.playVod(item)
                        navController.navigate(Screen.Vod.route) { launchSingleTop = true }
                    }
                )
            }

            composable(Screen.Vod.route) {
                val exit = {
                    playerViewModel.stopVod()
                    navController.popBackStack(Screen.Dashboard.route, inclusive = false)
                    Unit
                }
                BackHandler { exit() }
                VodPlayerScreen(viewModel = playerViewModel, onExit = exit)
            }

            composable(Screen.LiveTv.route) {
                val activity = LocalActivity.current
                // Back from the main menu without choosing a channel
                LaunchedEffect(Unit) { playerViewModel.resumePlayback() }
                LiveTvScreen(
                    viewModel = playerViewModel,
                    channelRepository = channelRepository,
                    epgRepository = epgRepository,
                    playlistRepository = playlistRepository,
                    database = database,
                    onOpenMenu = {
                        playerViewModel.suspendPlayback()
                        navController.navigate(Screen.Dashboard.route) { launchSingleTop = true }
                    },
                    onNavigateBack = {
                        // Double-back exits the app completely
                        activity?.finishAffinity()
                    }
                )
            }
        }
        // Never over the loading screen nor in the middle of a movie
        val screen by navController.currentBackStackEntryAsState()
        val route = screen?.destination?.route
        if (updateManager != null && !sleepState.isSleepWarningVisible && (route == Screen.Dashboard.route || route == Screen.LiveTv.route)) {
            UpdateDialog(updateManager)
        }
        if (sleepState.isSleepWarningVisible) SleepWarning(Modifier.align(Alignment.Center))
    }
}
