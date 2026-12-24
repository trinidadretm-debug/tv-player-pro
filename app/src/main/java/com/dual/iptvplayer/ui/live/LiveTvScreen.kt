package com.dual.iptvplayer.ui.live

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.AspectRatioMode
import com.dual.iptvplayer.data.model.CategorySummary
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlayerStatus
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.player.KeyEventHandler
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.theme.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun LiveTvScreen(
    viewModel: PlayerViewModel,
    channelRepository: ChannelRepository,
    epgRepository: EpgRepository,
    playlistRepository: PlaylistRepository,
    database: AppDatabase,
    onOpenMenu: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val allChannels by remember(channelRepository) { channelRepository.getAllChannelsFlow() }.collectAsState(initial = emptyList())
    val allFavorites by remember(channelRepository) { channelRepository.getFavoritesFlow() }.collectAsState(initial = emptyList())
    val allCategories by remember(channelRepository) { channelRepository.getCategoriesWithCountFlow() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val rootFocusRequester = remember { FocusRequester() }
    val buttonsFocusRequester = remember { FocusRequester() }

    val keyHandler = remember(viewModel, onNavigateBack) {
        KeyEventHandler(
            viewModel = viewModel,
            onNavigateBack = onNavigateBack,
            onFocusOsdButtons = {
                try {
                    buttonsFocusRequester.requestFocus()
                } catch (_: Exception) {}
            },
            onDefocusOsdButtons = {
                try {
                    rootFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }
        )
    }

    LaunchedEffect(
        uiState.isQuickChannelListVisible,
        uiState.isQuickEpgVisible,
        uiState.isPlaylistManagerVisible,
        uiState.isOptionsVisible,
        uiState.isOsdVisible
    ) {
        if (!uiState.isQuickChannelListVisible && !uiState.isQuickEpgVisible &&
            !uiState.isPlaylistManagerVisible && !uiState.isOptionsVisible && !uiState.isOsdVisible) {
            rootFocusRequester.requestFocus()
        }
    }

    // ── Touch gesture: track swipe for channel change ──
    var swipeAccumulator by remember { mutableFloatStateOf(0f) }
    val swipeThreshold = 100f // pixels needed to trigger channel change

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvBackgroundDark)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                keyHandler.handleKeyEvent(keyEvent.nativeKeyEvent)
            }
            // ── Touch: Tap & Double-Tap (Single tap = OSD, Double tap = Canales) ──
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        val state = viewModel.uiState.value
                        if (state.isQuickChannelListVisible || state.isQuickEpgVisible ||
                            state.isPlaylistManagerVisible || state.isOptionsVisible) {
                            viewModel.closeOverlays()
                        } else {
                            viewModel.toggleOsd()
                        }
                    },
                    onDoubleTap = {
                        viewModel.hideOsd()
                        viewModel.toggleQuickChannelList()
                    },
                    onLongPress = {
                        viewModel.toggleQuickEpg()
                    }
                )
            }
    ) {
        // Modern Sky Blue EPG Overlay
        QuickEpgOverlay(
            isVisible = uiState.isQuickEpgVisible,
            channels = allChannels,
            currentChannel = uiState.currentChannel,
            epgRepository = epgRepository,
            database = database,
            favorites = allFavorites,
            onChannelSelected = { channel ->
                if (uiState.currentChannel?.id == channel.id) {
                    // Segundo OK en el canal activo: expandir a pantalla completa
                    viewModel.closeOverlays()
                } else {
                    // Primer OK: sintonizar en el mini-reproductor manteniendo la guía abierta
                    viewModel.playChannel(channel, keepOverlays = true)
                }
            },
            onClose = { viewModel.closeOverlays() },
            modifier = Modifier.fillMaxSize()
        )

        // Video Player Surface:
        // When EPG is open, placed on top of EPG in the reserved top-left box (310.dp x 174.dp)
        // 100% Natural, crisp and bright without any dark tint overlay!
        // When watching full screen, expands to fill the entire TV screen!
        val videoModifier = if (uiState.isQuickEpgVisible) {
            Modifier
                .padding(start = 36.dp, top = 24.dp)
                .size(width = 310.dp, height = 174.dp)
                .clip(RoundedCornerShape(10.dp))
                .border(1.5.dp, Color(0xFF38BDF8), RoundedCornerShape(10.dp))
        } else {
            Modifier.fillMaxSize()
        }

        VideoPlayerSurface(
            exoPlayerManager = viewModel.exoPlayerManager,
            aspectRatioMode = if (uiState.isQuickEpgVisible) AspectRatioMode.FILL else uiState.aspectRatio,
            is4to3 = uiState.is4to3,
            modifier = videoModifier
        )

        // Stream Error Dialog / Overlay
        if (uiState.status == PlayerStatus.ERROR) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(TvBackgroundDark.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center
            ) {
                GlassSurface(
                    shape = RoundedCornerShape(20.dp),
                    backgroundColor = TvGlassDark,
                    borderColor = TvStatusLive
                ) {
                    Column(
                        modifier = Modifier
                            .width(420.dp)
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = TvStatusLive,
                            modifier = Modifier.size(54.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Error al reproducir el canal",
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = uiState.errorMessage ?: "El stream no se encuentra disponible actualmente.",
                            color = TvTextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            TvButton(
                                text = "Reintentar (OK)",
                                icon = Icons.Default.Refresh,
                                onClick = { viewModel.retry() },
                                isPrimary = true
                            )
                            TvButton(
                                text = "Siguiente Canal (▲)",
                                icon = Icons.Default.SkipNext,
                                onClick = { viewModel.nextChannel() },
                                isPrimary = false
                            )
                        }
                    }
                }
            }
        }

        // Quick Channel Sidebar (left, sky blue semi-transparent)
        QuickChannelSidebar(
            isVisible = uiState.isQuickChannelListVisible,
            channels = allChannels,
            favorites = allFavorites,
            categories = allCategories,
            currentChannel = uiState.currentChannel,
            selectedCategory = uiState.selectedCategory,
            onCategorySelected = { cat -> viewModel.setSelectedCategory(cat) },
            channelRepository = channelRepository,
            onChannelSelected = { channel ->
                if (uiState.currentChannel?.id == channel.id) {
                    // Segundo clic en el canal activo: cerrar sidebar a pantalla completa
                    viewModel.closeOverlays()
                } else {
                    // Sintonizar nuevo canal manteniendo el sidebar abierto con el canal en el centro
                    viewModel.playChannel(channel, keepOverlays = true)
                }
            },
            onClose = { viewModel.closeOverlays() },
            modifier = Modifier.align(Alignment.CenterStart)
        )

        // Playlist Manager Overlay (Configuración y Gestión de Listas)
        PlaylistManagerOverlay(
            isVisible = uiState.isPlaylistManagerVisible,
            playlistRepository = playlistRepository,
            channelRepository = channelRepository,
            database = database,
            onPlaylistActivated = { playlistId ->
                scope.launch {
                    channelRepository.getFirstChannelOfPlaylist(playlistId)?.let { viewModel.playChannel(it) }
                }
            },
            onPlaylistDeleted = { playlistId ->
                // Only leave the channel being watched if it went away with its playlist
                if (viewModel.uiState.value.currentChannel?.playlistId == playlistId) {
                    scope.launch {
                        channelRepository.getAllChannelsFlow()
                            .first { list -> list.none { it.playlistId == playlistId } }
                            .firstOrNull()
                            ?.let { viewModel.playChannel(it) }
                    }
                }
            },
            onClose = { viewModel.closeOverlays() },
            modifier = Modifier.fillMaxSize()
        )

        // ── Invisible left edge touch gesture: drag right to open Channel List ──
        if (!uiState.isQuickChannelListVisible && !uiState.isQuickEpgVisible &&
            !uiState.isPlaylistManagerVisible && !uiState.isOptionsVisible) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(80.dp)
                    .align(Alignment.CenterStart)
                    .pointerInput(Unit) {
                        var dragSum = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { dragSum = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                dragSum += dragAmount
                                if (dragSum > 30f) {
                                    change.consume()
                                    viewModel.toggleQuickChannelList()
                                    dragSum = -9999f
                                }
                            }
                        )
                    }
            )
        }

        // Classic Broadcast OSD Overlay (bottom)
        ChannelOverlayOsd(
            uiState = uiState,
            viewModel = viewModel,
            buttonsFocusRequester = buttonsFocusRequester,
            onOpenMenu = onOpenMenu,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        PlayerOptionsPanel(
            uiState = uiState,
            viewModel = viewModel,
            library = channelRepository.library,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        TypedNumberAndNotice(uiState, Modifier.align(Alignment.TopEnd))
        ReminderBanner(uiState, Modifier.align(Alignment.TopCenter))
    }
}
