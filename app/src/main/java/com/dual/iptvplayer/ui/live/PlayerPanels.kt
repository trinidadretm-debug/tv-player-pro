package com.dual.iptvplayer.ui.live

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.PlayerUiState
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.preferences.ProgramReminder
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay

/** "Más" panel: each OK moves the option to its next value */
@Composable
fun PlayerOptionsPanel(uiState: PlayerUiState, viewModel: PlayerViewModel, library: LibraryStore?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = uiState.isOptionsVisible,
        enter = fadeIn() + slideInHorizontally { it },
        exit = fadeOut() + slideOutHorizontally { it },
        modifier = modifier
    ) {
        val firstItem = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            delay(120)
            runCatching { firstItem.requestFocus() }
        }
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(380.dp)
                .background(Color(0xF2062440))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("MÁS OPCIONES", color = TvCyanAccent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            OptionRow(
                Icons.Default.AspectRatio, "Formato de imagen", uiState.aspectRatio.label,
                Modifier.focusRequester(firstItem)
            ) { viewModel.cycleAspectRatioQuietly() }
            OptionRow(
                Icons.Default.Audiotrack, "Audio",
                uiState.audioTracks.firstOrNull { it.isSelected }?.label ?: "Único"
            ) { viewModel.cycleAudio() }
            OptionRow(
                Icons.Default.Subtitles, "Subtítulos",
                if (uiState.textTracks.isEmpty()) "No hay"
                else uiState.textTracks.firstOrNull { it.isSelected }?.label ?: "Desactivados"
            ) { viewModel.cycleSubtitles() }
            if (uiState.vod == null) {
                val next = uiState.nextProgram
                val channel = uiState.currentChannel
                if (library != null && next != null && channel != null) {
                    val reminders by library.reminders.collectAsState()
                    val isSet = reminders.any { it.channelUrl == channel.streamUrl && it.startsAt == next.startEpochMillis }
                    OptionRow(
                        if (isSet) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                        "Avisarme: ${next.title}",
                        if (isSet) "Aviso puesto (${TimeUtils.formatTime(next.startEpochMillis)})" else "A las ${TimeUtils.formatTime(next.startEpochMillis)}"
                    ) {
                        library.toggleReminder(
                            ProgramReminder(channel.streamUrl, channel.name, next.title, next.startEpochMillis, next.endEpochMillis)
                        )
                    }
                }
            }
            OptionRow(
                Icons.Default.Bedtime, "Apagado automático",
                if (uiState.sleepMinutes == 0) "Desactivado" else "En ${uiState.sleepMinutes} minutos"
            ) { viewModel.cycleSleepTimer() }
            if (uiState.vod == null) {
                OptionRow(Icons.AutoMirrored.Filled.PlaylistPlay, "Mis listas", "Añadir, actualizar o cambiar") {
                    viewModel.togglePlaylistManager()
                }
            }
        }
    }
}

@Composable
private fun OptionRow(icon: ImageVector, title: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    TvFocusableCard(onClick = onClick, modifier = modifier.fillMaxWidth(), scaleOnFocus = 1f) {
        Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = TvCyanAccent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = TvTextPrimary, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(value, color = TvTextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Channel number being typed, and short messages */
@Composable
fun TypedNumberAndNotice(uiState: PlayerUiState, modifier: Modifier = Modifier) {
    val text = uiState.typedNumber.ifEmpty { uiState.notice } ?: return
    val isNumber = uiState.typedNumber.isNotEmpty()
    Box(
        modifier = modifier
            .padding(28.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xE6062440))
            .border(1.5.dp, TvCyanAccent, RoundedCornerShape(12.dp))
            .padding(horizontal = 22.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            color = if (isNumber) TvCyanAccent else TvTextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = if (isNumber) 40.sp else 16.sp
        )
    }
}

@Composable
fun ReminderBanner(uiState: PlayerUiState, modifier: Modifier = Modifier) {
    val reminder = uiState.reminder ?: return
    Row(
        modifier = modifier
            .padding(24.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF2062440))
            .border(1.5.dp, TvCyanAccent, RoundedCornerShape(14.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = TvCyanAccent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.widthIn(max = 460.dp)) {
            Text(reminder.title, color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${TimeUtils.formatTime(reminder.startsAt)} en ${reminder.channelName}  •  OK para verlo, Atrás para cerrar",
                color = TvTextSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SleepWarning(modifier: Modifier = Modifier) {
    val left = remember { mutableStateOf(60) }
    LaunchedEffect(Unit) {
        while (left.value > 0) {
            delay(1_000)
            left.value--
        }
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF2062440))
            .border(1.5.dp, TvCyanAccent, RoundedCornerShape(18.dp))
            .padding(horizontal = 36.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Bedtime, contentDescription = null, tint = TvCyanAccent, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text("La app se cerrará en ${left.value} segundos", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text("Pulsa cualquier botón para seguir viendo", color = TvTextSecondary, fontSize = 14.sp)
    }
}
