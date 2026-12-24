package com.dual.iptvplayer.ui.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.VodItem
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.ui.categories.CategoriesScreen
import com.dual.iptvplayer.ui.epg.EpgGridScreen
import com.dual.iptvplayer.ui.favorites.FavoritesScreen
import com.dual.iptvplayer.ui.history.HistoryScreen
import com.dual.iptvplayer.ui.home.HomeScreen
import com.dual.iptvplayer.ui.playlists.PlaylistsScreen
import com.dual.iptvplayer.ui.search.SearchScreen
import com.dual.iptvplayer.ui.settings.SettingsScreen
import com.dual.iptvplayer.ui.theme.TvBackgroundDark
import com.dual.iptvplayer.ui.vod.VodScreen
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(
    playlistRepository: PlaylistRepository,
    channelRepository: ChannelRepository,
    epgRepository: EpgRepository,
    settingsRepository: SettingsRepository,
    database: AppDatabase,
    onChannelSelected: (ChannelEntity) -> Unit,
    onPlayVod: (VodItem) -> Unit = {},
    modifier: Modifier = Modifier,
    initialDestination: NavDestination = NavDestination.HOME
) {
    var currentDestination by rememberSaveable { mutableStateOf(initialDestination) }
    var categoryToOpen by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Back inside a section returns to the home section before leaving the menu
    BackHandler(enabled = currentDestination != NavDestination.HOME) {
        currentDestination = NavDestination.HOME
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(TvBackgroundDark)
    ) {
        // Collapsible / Focused Side Navigation Rail
        TvSideNavigationRail(
            currentDestination = currentDestination,
            onDestinationSelected = { dest ->
                if (dest == NavDestination.LIVE_TV) {
                    scope.launch {
                        val ch = channelRepository.getLastOrFirstChannel()
                        if (ch != null) {
                            onChannelSelected(ch)
                        } else {
                            currentDestination = NavDestination.PLAYLISTS
                        }
                    }
                } else {
                    categoryToOpen = null
                    currentDestination = dest
                }
            }
        )

        // Main Content Area
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            when (currentDestination) {
                NavDestination.HOME -> HomeScreen(
                    channelRepository = channelRepository,
                    onChannelSelected = onChannelSelected,
                    onNavigateToPlaylists = { currentDestination = NavDestination.PLAYLISTS },
                    onNavigateToCategory = { category ->
                        categoryToOpen = category
                        currentDestination = NavDestination.CATEGORIES
                    }
                )

                NavDestination.LIVE_TV -> {
                    // Handled above via onChannelSelected
                }

                NavDestination.FAVORITES -> FavoritesScreen(
                    channelRepository = channelRepository,
                    onChannelSelected = onChannelSelected
                )

                NavDestination.RECENTS -> HistoryScreen(
                    channelRepository = channelRepository,
                    onChannelSelected = onChannelSelected
                )

                NavDestination.EPG -> EpgGridScreen(
                    channelRepository = channelRepository,
                    epgRepository = epgRepository,
                    onChannelSelected = onChannelSelected,
                    database = database
                )

                NavDestination.PLAYLISTS -> PlaylistsScreen(
                    playlistRepository = playlistRepository,
                    database = database
                )

                NavDestination.VOD -> VodScreen(
                    playlistRepository = playlistRepository,
                    library = channelRepository.library,
                    onPlay = onPlayVod,
                    onAddAccount = { currentDestination = NavDestination.PLAYLISTS }
                )

                NavDestination.CATEGORIES -> CategoriesScreen(
                    channelRepository = channelRepository,
                    initialCategory = categoryToOpen,
                    onChannelSelected = onChannelSelected
                )

                NavDestination.SEARCH -> SearchScreen(
                    channelRepository = channelRepository,
                    onChannelSelected = onChannelSelected
                )

                NavDestination.SETTINGS -> SettingsScreen(
                    settingsRepository = settingsRepository,
                    channelRepository = channelRepository
                )
            }
        }
    }
}
