package com.dual.iptvplayer.ui.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.EpgProgramEntity
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun QuickEpgOverlay(
    isVisible: Boolean,
    channels: List<ChannelEntity>,
    currentChannel: ChannelEntity?,
    epgRepository: EpgRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    database: AppDatabase? = null,
    favorites: List<ChannelEntity> = emptyList()
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        var highlightedChannel by remember { mutableStateOf<ChannelEntity?>(currentChannel) }
        var highlightedProgram by remember { mutableStateOf<EpgProgramEntity?>(null) }
        val guideVersion by epgRepository.guideVersion.collectAsState()
        val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }

        // Trigger auto-sync if EPG data is not yet downloaded
        LaunchedEffect(isVisible) {
            if (isVisible && database != null) {
                // App scope: closing the overlay must not cancel a sync in progress
                val app = context.applicationContext as com.dual.iptvplayer.DualIptvApp
                app.applicationScope.launch {
                    try {
                        if (epgRepository.getProgramCount() == 0) {
                            val epgUrl = com.dual.iptvplayer.epg.EpgSyncManager.epgUrlForPlaylists(database.playlistDao().getAllPlaylists())
                            com.dual.iptvplayer.epg.EpgSyncManager(database, app).syncEpg(epgUrl)
                        }
                    } catch (_: Exception) {}
                }
            }
        }

        LaunchedEffect(currentChannel) {
            highlightedChannel = currentChannel
        }

        // Fetch current program for the highlighted channel
        LaunchedEffect(highlightedChannel, guideVersion) {
            val ch = highlightedChannel
            highlightedProgram = null // never show the previous channel's program meanwhile
            if (ch != null) {
                val (curr, _) = epgRepository.getCurrentAndNextProgram(ch.tvgId, ch.name, ch.groupTitle)
                highlightedProgram = curr
            }
        }

        var dateString by remember { mutableStateOf("") }
        LaunchedEffect(Unit) {
            val sdf = SimpleDateFormat("EEE, d MMM, hh:mm a", Locale.getDefault())
            dateString = sdf.format(Date())
            while (true) {
                delay(30000L)
                dateString = sdf.format(Date())
            }
        }

        val listState = rememberLazyListState()
        val initialFocusRequester = remember { FocusRequester() }

        LaunchedEffect(isVisible) {
            if (isVisible && channels.isNotEmpty()) {
                val idx = channels.indexOfFirst { it.id == currentChannel?.id }
                if (idx >= 0) {
                    listState.scrollToItem((idx - 1).coerceAtLeast(0))
                }
                delay(150)
                try {
                    initialFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }
        }

        // Fondo Azul Cielo translúcido y uniforme en toda la guía
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xEA072E50), // Azul cielo profundo translúcido
                            Color(0xF009406D),
                            Color(0xF60B528C)
                        )
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 36.dp, vertical = 24.dp)
            ) {
                // Top Section:
                // Left is reserved for the live video preview surface (width 310.dp, height 174.dp)
                // Right is the detailed program preview
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    // Spacer corresponding to video preview width
                    Spacer(modifier = Modifier.width(326.dp))

                    // Right info panel
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 16.dp, top = 2.dp)
                    ) {
                        // Title + Category + Star Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = highlightedProgram?.title ?: highlightedChannel?.name ?: "En directo",
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 26.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )

                            Spacer(modifier = Modifier.width(16.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "TV • ${highlightedChannel?.groupTitle ?: "GENERAL"}",
                                    color = Color(0xFFBAE6FD),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    letterSpacing = 0.5.sp
                                )
                                if (highlightedChannel?.id in favoriteIds) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Favorito",
                                        tint = TvCyanAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Time + Progress Line + Minutes left
                        if (highlightedProgram != null) {
                            val startMs = highlightedProgram!!.startEpochMillis
                            val endMs = highlightedProgram!!.endEpochMillis
                            val totalMin = ((endMs - startMs) / (1000 * 60)).coerceAtLeast(1)
                            val remainingMin = ((endMs - System.currentTimeMillis()) / (1000 * 60)).coerceAtLeast(0)
                            val progress = ((System.currentTimeMillis() - startMs).toFloat() / (endMs - startMs).toFloat()).coerceIn(0f, 1f)

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${TimeUtils.formatTime(startMs)} — ${TimeUtils.formatTime(endMs)}",
                                    color = Color(0xFFE0F2FE),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                // Slim progress line
                                Box(
                                    modifier = Modifier
                                        .width(100.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0x40FFFFFF))
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(progress)
                                            .background(Color(0xFF38BDF8))
                                    )
                                }

                                Text(
                                    text = "$remainingMin min restantes",
                                    color = Color(0xFF7DD3FC),
                                    fontSize = 12.sp
                                )
                            }
                        } else {
                            Text(
                                text = "Transmisión en directo continua",
                                color = Color(0xFFBAE6FD),
                                fontSize = 13.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Description / Synopsis
                        val desc = highlightedProgram?.description
                        Text(
                            text = if (!desc.isNullOrBlank()) desc else "Guía electrónica de programación sincronizada. Selecciona cualquier canal con el mando para reproducir en pantalla.",
                            color = Color(0xFFE0F2FE),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Timeline Header: Date on left, time slots on right
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x400284C7))
                        .border(1.dp, Color(0x3038BDF8), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateString,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.width(240.dp)
                    )

                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Each column is the channel's next program, which starts at its own time (shown in the cell)
                        listOf("AHORA • EN VIVO", "A CONTINUACIÓN", "DESPUÉS", "MÁS TARDE").forEachIndexed { idx, label ->
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = label,
                                    color = if (idx == 0) Color(0xFF38BDF8) else Color(0xFFBAE6FD),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // EPG Channel Rows Matrix
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(channels, key = { _, ch -> ch.id }) { index, ch ->
                        val isCurrentChannel = currentChannel?.id == ch.id
                        val isInitial = (index == 0 && currentChannel == null) || isCurrentChannel

                        EpgChannelRowItem(
                            channel = ch,
                            isCurrentChannel = isCurrentChannel,
                            epgRepository = epgRepository,
                            focusRequester = if (isInitial) initialFocusRequester else null,
                            onFocus = {
                                highlightedChannel = ch
                            },
                            onSelect = {
                                onChannelSelected(ch)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpgChannelRowItem(
    channel: ChannelEntity,
    isCurrentChannel: Boolean,
    epgRepository: EpgRepository,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onSelect: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    var programs by remember { mutableStateOf<List<EpgProgramEntity>>(emptyList()) }

    val guideVersion by epgRepository.guideVersion.collectAsState()
    LaunchedEffect(channel.id, guideVersion) {
        val now = System.currentTimeMillis()
        programs = epgRepository.getUpcomingProgramsList(channel.tvgId, channel.name, channel.groupTitle, now, 6)
    }

    LaunchedEffect(isFocused) {
        if (isFocused) {
            onFocus()
        }
    }

    val rowModifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(8.dp))
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .focusable(interactionSource = interactionSource)
        .clickable(interactionSource = interactionSource, indication = null, onClick = onSelect)
        .background(
            if (isFocused) Color(0x600284C7) else if (isCurrentChannel) Color(0x250369A1) else Color.Transparent
        )
        .border(
            width = if (isFocused) 1.5.dp else 0.dp,
            color = if (isFocused) Color(0xFF38BDF8) else Color.Transparent,
            shape = RoundedCornerShape(8.dp)
        )
        .padding(horizontal = 10.dp, vertical = 6.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Channel Column (left): Number, Logo, Name
        Row(
            modifier = Modifier.width(240.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${channel.channelNumber}",
                color = if (isFocused || isCurrentChannel) Color(0xFF38BDF8) else Color(0xFFBAE6FD),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.width(28.dp)
            )

            Spacer(modifier = Modifier.width(4.dp))

            ChannelLogoImage(
                logoUrl = channel.logoUrl,
                channelName = channel.name,
                size = 32.dp,
                cornerRadius = 4.dp
            )

            Spacer(modifier = Modifier.width(8.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    color = Color.White,
                    fontWeight = if (isFocused || isCurrentChannel) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isCurrentChannel) {
                    Text(
                        text = if (isFocused) "▶ 2º OK: Pantalla Completa" else "En pantalla",
                        color = Color(0xFF38BDF8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        // Program Timeline Chips - Exactly 4 chronological slots aligned with the header for all channels
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val now = System.currentTimeMillis()
            for (idx in 0 until 4) {
                val isFirst = idx == 0
                val prog = programs.getOrNull(idx)
                val isLive = isFirst && (prog != null && now in prog.startEpochMillis until prog.endEpochMillis)

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isFocused && isFirst) Color(0x800284C7)
                            else if (isFocused) Color(0x350284C7)
                            else if (isFirst) Color(0x250284C7)
                            else Color(0x120284C7)
                        )
                        .border(
                            width = if (isLive) 1.dp else 0.dp,
                            color = if (isLive) Color(0x8038BDF8) else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (prog != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isLive) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (!isFirst && prog.startEpochMillis > 0L) {
                                    "${TimeUtils.formatTime(prog.startEpochMillis)}  ${prog.title}"
                                } else {
                                    prog.title
                                },
                                color = if (isFocused && isFirst) Color.White else if (isFirst) Color(0xFFE0F2FE) else Color(0xFFBAE6FD),
                                fontWeight = if (isFirst) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isFirst) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8))
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = if (isFirst) "Emisión en directo" else "En vivo 24/7",
                                color = if (isFocused && isFirst) Color.White else if (isFirst) Color(0xFFE0F2FE) else Color(0x70BAE6FD),
                                fontWeight = if (isFirst) FontWeight.SemiBold else FontWeight.Normal,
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
