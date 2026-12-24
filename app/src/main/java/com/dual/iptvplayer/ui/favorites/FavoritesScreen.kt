package com.dual.iptvplayer.ui.favorites

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun FavoritesScreen(
    channelRepository: ChannelRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val savedFavorites by remember(channelRepository) { channelRepository.getFavoritesFlow() }.collectAsState(initial = emptyList())
    var movingId by remember { mutableStateOf<Long?>(null) }
    var movingOrder by remember { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var isDropping by remember { mutableStateOf(false) }
    val favorites = if (movingId != null) movingOrder else savedFavorites
    val gridState = rememberLazyGridState()

    fun move(step: Int) {
        val from = movingOrder.indexOfFirst { it.id == movingId }
        val to = (from + step).coerceIn(0, movingOrder.lastIndex)
        if (from >= 0 && to != from) movingOrder = movingOrder.toMutableList().apply { add(to, removeAt(from)) }
    }

    fun drop() {
        channelRepository.saveFavoriteOrder(movingOrder)
        movingId = null
        isDropping = false
    }

    BackHandler(enabled = movingId != null) { drop() }
    val firstItemFocusRequester = remember { FocusRequester() }

    LaunchedEffect(favorites.isNotEmpty()) {
        if (favorites.isNotEmpty()) {
            delay(150)
            try {
                firstItemFocusRequester.requestFocus()
            } catch (_: Exception) {}
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = TvCyanAccent,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "CANALES FAVORITOS",
                        color = TvCyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = if (movingId != null) "Mueve el canal con las flechas y pulsa OK para dejarlo" else "Mantén pulsado OK sobre un canal para cambiarlo de sitio",
                        color = TvTextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            if (favorites.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.StarBorder,
                            contentDescription = null,
                            tint = TvTextMuted,
                            modifier = Modifier.size(60.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No tienes canales favoritos aún",
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Presiona el botón de Estrella (⭐) en el reproductor para guardar tus canales.",
                            color = TvTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 220.dp),
                    state = gridState,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .onPreviewKeyEvent { event ->
                            if (movingId == null) return@onPreviewKeyEvent false
                            val native = event.nativeKeyEvent
                            val isDown = native.action == KeyEvent.ACTION_DOWN
                            val perRow = gridState.layoutInfo.visibleItemsInfo.count { it.row == gridState.layoutInfo.visibleItemsInfo.first().row }
                            when (native.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> { if (isDown) move(-1); true }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> { if (isDown) move(1); true }
                                KeyEvent.KEYCODE_DPAD_UP -> { if (isDown) move(-perRow); true }
                                KeyEvent.KEYCODE_DPAD_DOWN -> { if (isDown) move(perRow); true }
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> when {
                                    isDown && native.repeatCount == 0 -> { isDropping = true; true }
                                    !isDown && isDropping -> { drop(); true }
                                    else -> isDown // the release of the long press that started the move goes to the card
                                }
                                else -> false
                            }
                        }
                ) {
                    itemsIndexed(favorites, key = { _, ch -> ch.id }) { index, channel ->
                        val cardModifier = if (index == 0) {
                            Modifier.fillMaxWidth().focusRequester(firstItemFocusRequester)
                        } else {
                            Modifier.fillMaxWidth()
                        }
                        TvFocusableCard(
                            onClick = { onChannelSelected(channel) },
                            modifier = cardModifier,
                            onLongClick = {
                                movingOrder = savedFavorites
                                movingId = channel.id
                            },
                            focusedBorder = if (movingId == channel.id) TvStatusLive else TvBorderFocused
                        ) { isFocused ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ChannelLogoImage(
                                    logoUrl = channel.logoUrl,
                                    channelName = channel.name,
                                    size = 50.dp,
                                    cornerRadius = 10.dp
                                )

                                Spacer(modifier = Modifier.width(14.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = channel.name,
                                        color = TvTextPrimary,
                                        fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = if (movingId == channel.id) "◀ Moviendo ▶" else channel.groupTitle,
                                        color = TvTextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
