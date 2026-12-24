package com.dual.iptvplayer.ui.epg

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.EpgProgramEntity
import androidx.compose.ui.platform.LocalContext
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.preferences.ProgramReminder
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
fun EpgGridScreen(
    channelRepository: ChannelRepository,
    epgRepository: EpgRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier,
    database: AppDatabase? = null
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        if (database != null) {
            // App scope: leaving the screen must not cancel a sync in progress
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

    val categories by remember(channelRepository) { channelRepository.getCategoriesWithCountFlow() }.collectAsState(initial = emptyList())
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    val channels by remember(selectedCategory) {
        if (selectedCategory.isNullOrBlank()) {
            channelRepository.getAllChannelsFlow()
        } else {
            channelRepository.getChannelsByCategoryFlow(selectedCategory!!)
        }
    }.collectAsState(initial = null)

    var selectedChannelId by remember { mutableStateOf<Long?>(null) }
    var selectedChannelName by remember { mutableStateOf<String?>(null) }

    val onChannelClicked = { channel: ChannelEntity ->
        if (selectedChannelId == channel.id) {
            onChannelSelected(channel)
        } else {
            selectedChannelId = channel.id
            selectedChannelName = channel.name
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "GUÍA DE PROGRAMACIÓN (EPG)",
                    color = TvCyanAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                    text = "Navega con el D-Pad • 2 veces OK abre el canal • OK en un programa futuro te avisa",
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (categories.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        val isAllSelected = selectedCategory == null
                        TvFocusableCard(
                            onClick = { selectedCategory = null },
                            unfocusedBackground = if (isAllSelected) TvGlassCardFocused else TvGlassCard,
                            focusedBackground = TvCyanAccent,
                            shape = RoundedCornerShape(20.dp)
                        ) { isFocused ->
                            Text(
                                text = "Todos los canales",
                                color = if (isFocused) TvBackgroundDark else if (isAllSelected) TvCyanAccent else TvTextPrimary,
                                fontWeight = if (isAllSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }

                    items(categories) { categoryItem ->
                        val isSelected = selectedCategory == categoryItem.groupTitle
                        TvFocusableCard(
                            onClick = { selectedCategory = categoryItem.groupTitle },
                            unfocusedBackground = if (isSelected) TvGlassCardFocused else TvGlassCard,
                            focusedBackground = TvCyanAccent,
                            shape = RoundedCornerShape(20.dp)
                        ) { isFocused ->
                            Text(
                                text = "${categoryItem.groupTitle} (${categoryItem.channelCount})",
                                color = if (isFocused) TvBackgroundDark else if (isSelected) TvCyanAccent else TvTextPrimary,
                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CANALES",
                    color = TvTextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.width(210.dp)
                )

                Spacer(modifier = Modifier.width(10.dp))

                // Programs have different lengths and each row scrolls on its own: the time is in every cell
                Text(
                    text = "AHORA Y PRÓXIMAS 10 HORAS",
                    color = TvTextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }

            val visibleChannels = channels
            if (visibleChannels == null) {
                Text(text = "Cargando canales...", color = TvTextMuted, fontSize = 16.sp)
            } else if (visibleChannels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No hay canales registrados para mostrar en la guía EPG",
                        color = TvTextMuted,
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(visibleChannels, key = { it.id }) { channel ->
                        EpgChannelRow(
                            channel = channel,
                            isSelected = selectedChannelId == channel.id,
                            epgRepository = epgRepository,
                            library = channelRepository.library,
                            onChannelSelected = { onChannelClicked(channel) }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedChannelId != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xF00B132B))
                    .border(1.5.dp, TvCyanAccent, RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = TvCyanAccent,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Canal: ",
                    color = TvTextSecondary,
                    fontSize = 13.sp
                )
                Text(
                    text = selectedChannelName ?: "",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.width(16.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvCyanAccent)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "PRESIONA OK DE NUEVO PARA PANTALLA COMPLETA",
                        color = TvBackgroundDark,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun EpgChannelRow(
    channel: ChannelEntity,
    isSelected: Boolean,
    epgRepository: EpgRepository,
    library: LibraryStore?,
    onChannelSelected: () -> Unit
) {
    val reminders by (library?.reminders ?: remember { MutableStateFlow(emptyList<ProgramReminder>()) }).collectAsState()
    var programs by remember { mutableStateOf<List<EpgProgramEntity>>(emptyList()) }

    val guideVersion by epgRepository.guideVersion.collectAsState()
    LaunchedEffect(channel.id, guideVersion) {
        val now = System.currentTimeMillis()
        val start = now - (30 * 60 * 1000L)
        val end = now + (10 * 3600 * 1000L)
        programs = epgRepository.getProgramsForChannelList(channel.tvgId, channel.name, channel.groupTitle, start, end)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TvFocusableCard(
            onClick = onChannelSelected,
            modifier = Modifier.width(210.dp),
            unfocusedBackground = if (isSelected) Color(0xFF0369A1) else TvGlassCard,
            focusedBackground = TvCyanAccent
        ) { isFocused ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelLogoImage(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    size = 40.dp,
                    cornerRadius = 8.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        color = if (isFocused) TvBackgroundDark else TvTextPrimary,
                        fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CH ${channel.channelNumber}",
                            color = if (isFocused) TvBackgroundDark.copy(alpha = 0.8f) else TvCyanAccent,
                            fontSize = 11.sp
                        )
                        if (isSelected) {
                            Text(
                                text = "▶ 2º OK",
                                color = if (isFocused) TvBackgroundDark else TvCyanAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        if (programs.isEmpty()) {
            GlassSurface(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp),
                shape = RoundedCornerShape(10.dp),
                backgroundColor = TvGlassCard.copy(alpha = 0.4f)
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = "Emisión en directo continuo • Sin detalles EPG",
                        color = TvTextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }
            }
        } else {
            val now = System.currentTimeMillis()
            LazyRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(programs, key = { it.id }) { prog ->
                    val isLive = now in prog.startEpochMillis until prog.endEpochMillis

                    val isUpcoming = prog.startEpochMillis > now
                    val hasReminder = isUpcoming &&
                        reminders.any { it.channelUrl == channel.streamUrl && it.startsAt == prog.startEpochMillis }

                    TvFocusableCard(
                        onClick = {
                            if (library != null && prog.startEpochMillis > System.currentTimeMillis()) {
                                library.toggleReminder(
                                    ProgramReminder(channel.streamUrl, channel.name, prog.title, prog.startEpochMillis, prog.endEpochMillis)
                                )
                            } else {
                                onChannelSelected()
                            }
                        },
                        modifier = Modifier.width(220.dp),
                        unfocusedBackground = if (isLive) TvGlassCardFocused else TvGlassCard
                    ) { isFocused ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${TimeUtils.formatTime(prog.startEpochMillis)} - ${TimeUtils.formatTime(prog.endEpochMillis)}",
                                    color = if (isLive) TvCyanAccent else TvTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (isLive) FontWeight.Bold else FontWeight.Normal
                                )

                                if (hasReminder || (isFocused && isUpcoming && library != null)) {
                                    Text(
                                        text = if (hasReminder) "🔔 Aviso puesto" else "OK: avisarme",
                                        color = TvCyanAccent,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                }

                                if (isLive) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(TvStatusLive)
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = "VIVO",
                                            color = TvTextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Text(
                                text = prog.title,
                                color = TvTextPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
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
