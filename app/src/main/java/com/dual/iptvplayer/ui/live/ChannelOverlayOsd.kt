package com.dual.iptvplayer.ui.live

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.PlayerStatus
import com.dual.iptvplayer.data.model.PlayerUiState
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.OsdProgressBar
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration

@Composable
fun ChannelOverlayOsd(
    uiState: PlayerUiState,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    buttonsFocusRequester: FocusRequester? = null,
    onOpenMenu: () -> Unit = {}
) {
    AnimatedVisibility(
        visible = uiState.isOsdVisible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier
    ) {
        val configuration = LocalConfiguration.current
        val screenHeightDp = configuration.screenHeightDp
        val screenWidthDp = configuration.screenWidthDp
        val isMobile = screenHeightDp < 520 || screenWidthDp < 600

        val channel = uiState.currentChannel
        var clockTime by remember { mutableStateOf("") }
        var clockAmPm by remember { mutableStateOf("") }

        LaunchedEffect(Unit) {
            val sdfTime = SimpleDateFormat("hh:mm", Locale.US)
            val sdfAmPm = SimpleDateFormat("a", Locale.US)
            while (true) {
                val now = Date()
                clockTime = sdfTime.format(now)
                clockAmPm = sdfAmPm.format(now).uppercase(Locale.US)
                delay(1000L)
            }
        }

        // Classic Broadcast TV Infobar docked at bottom (Azul cielo medio transparente)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color(0x9503182B),
                            Color(0xE0062440),
                            Color(0xFA041B33)
                        )
                    )
                )
                .padding(
                    horizontal = if (isMobile) 16.dp else 48.dp,
                    vertical = if (isMobile) 8.dp else 22.dp
                )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                // Top Row: Channel Number, Logo, Name, Category badge, Status & Clock
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Big Channel Number (Classic TV format)
                    Text(
                        text = (channel?.channelNumber ?: 1).toString().padStart(3, '0'),
                        color = TvCyanAccent,
                        fontWeight = FontWeight.Black,
                        fontSize = if (isMobile) 20.sp else 32.sp,
                        letterSpacing = 1.sp
                    )

                    Spacer(modifier = Modifier.width(if (isMobile) 10.dp else 16.dp))

                    // Channel Logo
                    ChannelLogoImage(
                        logoUrl = channel?.logoUrl,
                        channelName = channel?.name ?: "",
                        size = if (isMobile) 32.dp else 50.dp,
                        cornerRadius = if (isMobile) 6.dp else 8.dp
                    )

                    Spacer(modifier = Modifier.width(if (isMobile) 10.dp else 16.dp))

                    // Channel Name & Category
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = channel?.name ?: "Sin canal",
                                color = TvTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (isMobile) 16.sp else 24.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (uiState.isFavorite) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "⭐", fontSize = if (isMobile) 12.sp else 16.sp)
                            }
                        }

                        Spacer(modifier = Modifier.height(if (isMobile) 1.dp else 2.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Category Tag
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(TvSurfaceElevated)
                                    .padding(
                                        horizontal = if (isMobile) 5.dp else 8.dp,
                                        vertical = if (isMobile) 1.dp else 2.dp
                                    )
                            ) {
                                Text(
                                    text = channel?.groupTitle ?: "General",
                                    color = TvTextSecondary,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = if (isMobile) 9.sp else 11.sp
                                )
                            }

                            // Real picture quality, once the stream reports it
                            if (uiState.videoHeight > 0) Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0x33FFFFFF))
                                    .padding(
                                        horizontal = if (isMobile) 5.dp else 6.dp,
                                        vertical = if (isMobile) 1.dp else 2.dp
                                    )
                            ) {
                                Text(
                                    text = when {
                                        uiState.videoHeight >= 1440 -> "4K"
                                        uiState.videoHeight >= 1000 -> "FHD"
                                        uiState.videoHeight >= 700 -> "HD"
                                        else -> "SD"
                                    },
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (isMobile) 9.sp else 10.sp
                                )
                            }
                        }
                    }

                    // Playback Status Indicator
                    StatusBadge(status = uiState.status)

                    Spacer(modifier = Modifier.width(if (isMobile) 10.dp else 16.dp))

                    // Real-time Clock (Formato RD Latino con AM en azul y PM en amarillo pálido)
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = clockTime,
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isMobile) 16.sp else 24.sp
                        )
                        Spacer(modifier = Modifier.width(if (isMobile) 4.dp else 6.dp))
                        Text(
                            text = clockAmPm,
                            color = if (clockAmPm == "AM") Color(0xFF38BDF8) else Color(0xFFFEF08A),
                            fontWeight = FontWeight.Black,
                            fontSize = if (isMobile) 10.sp else 14.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isMobile) 5.dp else 14.dp))

                // Divider line
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0x20FFFFFF))
                )

                Spacer(modifier = Modifier.height(if (isMobile) 5.dp else 12.dp))

                // Middle Section: Program info & Progress
                val currentProg = uiState.currentProgram
                if (currentProg != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentProg.title,
                            color = TvTextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = if (isMobile) 13.sp else 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Text(
                            text = "${TimeUtils.formatTime(currentProg.startEpochMillis)} - ${TimeUtils.formatTime(currentProg.endEpochMillis)}",
                            color = TvCyanAccent,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isMobile) 11.sp else 14.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(if (isMobile) 3.dp else 8.dp))

                    // Progress Bar
                    OsdProgressBar(
                        startEpochMillis = currentProg.startEpochMillis,
                        endEpochMillis = currentProg.endEpochMillis,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Transmisión en directo",
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Medium,
                            fontSize = if (isMobile) 13.sp else 16.sp
                        )
                        Text(
                            text = "Guía no disponible",
                            color = TvTextMuted,
                            fontSize = if (isMobile) 11.sp else 13.sp
                        )
                    }
                }

                // Next Program Teaser
                val nextProg = uiState.nextProgram
                if (nextProg != null) {
                    Spacer(modifier = Modifier.height(if (isMobile) 3.dp else 10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "A continuación: ",
                            color = TvCyanAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isMobile) 11.sp else 13.sp
                        )
                        Text(
                            text = "${nextProg.title} (${TimeUtils.formatTime(nextProg.startEpochMillis)} - ${TimeUtils.formatTime(nextProg.endEpochMillis)})",
                            color = TvTextSecondary,
                            fontSize = if (isMobile) 11.sp else 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isMobile) 5.dp else 14.dp))

                // Action buttons and remote hints
                if (!isMobile) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick Remote Hints
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RemoteKeyHint(keyLabel = "▲▼", actionLabel = "CH ±")
                            RemoteKeyHint(keyLabel = "2×Atrás", actionLabel = "Salir")
                        }

                        // Interactive Action Buttons
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TvButton(
                                text = "Canales",
                                icon = Icons.AutoMirrored.Filled.List,
                                onClick = { viewModel.toggleQuickChannelList() },
                                isPrimary = false,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp,
                                modifier = if (buttonsFocusRequester != null) Modifier.focusRequester(buttonsFocusRequester) else Modifier
                            )
                            TvButton(
                                text = "Favorito",
                                icon = if (uiState.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                                onClick = { viewModel.toggleFavorite() },
                                isPrimary = uiState.isFavorite,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp
                            )
                            TvButton(
                                text = "Guía",
                                icon = Icons.Default.CalendarToday,
                                onClick = { viewModel.toggleQuickEpg() },
                                isPrimary = false,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp
                            )
                            if (uiState.sourceCount > 1) TvButton(
                                text = "Fuente ${uiState.sourceNumber}/${uiState.sourceCount}",
                                icon = Icons.Default.SwapHoriz,
                                onClick = { viewModel.cycleSource() },
                                isPrimary = false,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp
                            )
                            TvButton(
                                text = "Más",
                                icon = Icons.Default.Tune,
                                onClick = { viewModel.toggleOptions() },
                                isPrimary = false,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp
                            )
                            TvButton(
                                text = "Menú",
                                icon = Icons.Default.Settings,
                                onClick = onOpenMenu,
                                isPrimary = false,
                                horizontalPadding = 10.dp,
                                fontSize = 13.sp,
                                iconSize = 16.dp
                            )
                        }
                    }
                } else {
                    // Mobile compact action buttons row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvButton(
                            text = "Canales",
                            icon = Icons.AutoMirrored.Filled.List,
                            onClick = { viewModel.toggleQuickChannelList() },
                            isPrimary = false,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp,
                            modifier = if (buttonsFocusRequester != null) Modifier.focusRequester(buttonsFocusRequester) else Modifier
                        )
                        TvButton(
                            text = "Favorito",
                            icon = Icons.Default.Star,
                            onClick = { viewModel.toggleFavorite() },
                            isPrimary = uiState.isFavorite,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp
                        )
                        TvButton(
                            text = "Guía",
                            icon = Icons.Default.CalendarToday,
                            onClick = { viewModel.toggleQuickEpg() },
                            isPrimary = false,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp
                        )
                        if (uiState.sourceCount > 1) TvButton(
                            text = "Fuente ${uiState.sourceNumber}/${uiState.sourceCount}",
                            icon = Icons.Default.SwapHoriz,
                            onClick = { viewModel.cycleSource() },
                            isPrimary = false,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp
                        )
                        TvButton(
                            text = "Más",
                            icon = Icons.Default.Tune,
                            onClick = { viewModel.toggleOptions() },
                            isPrimary = false,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp
                        )
                        TvButton(
                            text = "Menú",
                            icon = Icons.Default.Settings,
                            onClick = onOpenMenu,
                            isPrimary = false,
                            horizontalPadding = 8.dp,
                            verticalPadding = 4.dp,
                            fontSize = 11.sp,
                            iconSize = 14.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoteKeyHint(keyLabel: String, actionLabel: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0x28FFFFFF))
                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = keyLabel,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
        Text(
            text = actionLabel,
            color = TvTextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun StatusBadge(status: PlayerStatus) {
    val (label, bgColor, textColor) = when (status) {
        PlayerStatus.PLAYING -> Triple("EN VIVO", TvStatusLive, Color.White)
        PlayerStatus.BUFFERING -> Triple("CARGANDO...", TvSurfaceElevated, Color.White)
        PlayerStatus.CONNECTING -> Triple("CONECTANDO...", TvSurfaceElevated, TvCyanAccent)
        PlayerStatus.PAUSED -> Triple("PAUSADO", TvSurfaceElevated, TvTextSecondary)
        PlayerStatus.ERROR -> Triple("ERROR", Color.Red, Color.White)
        PlayerStatus.IDLE -> Triple("EN ESPERA", TvSurfaceElevated, TvTextMuted)
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (status == PlayerStatus.BUFFERING || status == PlayerStatus.CONNECTING) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                color = textColor,
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.width(6.dp))
        } else {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(textColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = textColor,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
    }
}
