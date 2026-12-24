package com.dual.iptvplayer.ui.vod

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.PlayerStatus
import com.dual.iptvplayer.player.PlayerViewModel
import com.dual.iptvplayer.ui.live.PlayerOptionsPanel
import com.dual.iptvplayer.ui.live.VideoPlayerSurface
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay

/** Movie or episode in full screen: OK pauses, left/right move, up opens audio and subtitles, Back leaves */
@Composable
fun VodPlayerScreen(viewModel: PlayerViewModel, onExit: () -> Unit) {
    val state by viewModel.uiState.collectAsState()
    val focus = remember { FocusRequester() }
    var interaction by remember { mutableIntStateOf(0) }
    var areControlsVisible by remember { mutableStateOf(true) }
    var wasPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(state.isOptionsVisible) { if (!state.isOptionsVisible) runCatching { focus.requestFocus() } }
    LaunchedEffect(interaction, state.status) {
        areControlsVisible = true
        if (state.status == PlayerStatus.PLAYING) {
            wasPlaying = true
            delay(4_000)
            areControlsVisible = false
        }
    }
    // Played to the end
    LaunchedEffect(state.status, wasPlaying) {
        if (wasPlaying && state.status == PlayerStatus.IDLE) onExit()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focus)
            .focusable()
            .onKeyEvent { event ->
                val native = event.nativeKeyEvent
                val isBack = native.keyCode == KeyEvent.KEYCODE_BACK || native.keyCode == KeyEvent.KEYCODE_ESCAPE
                if (native.action != KeyEvent.ACTION_DOWN) return@onKeyEvent isBack // or the navigation would also go back
                if (state.isOptionsVisible) {
                    if (isBack) viewModel.toggleOptions()
                    return@onKeyEvent isBack
                }
                interaction++
                // Held down: bigger and bigger steps
                val step = if (native.repeatCount > 10) 60_000L else if (native.repeatCount > 0) 30_000L else 10_000L
                when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> viewModel.seekBy(-step)
                    KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> viewModel.seekBy(step)
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_SPACE,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE ->
                        if (native.repeatCount == 0) {
                            if (state.status == PlayerStatus.ERROR) viewModel.retry() else viewModel.exoPlayerManager.togglePlayPause()
                        }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MENU -> if (native.repeatCount == 0) viewModel.toggleOptions()
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> if (native.repeatCount == 0) onExit()
                    KeyEvent.KEYCODE_DPAD_DOWN -> Unit
                    else -> return@onKeyEvent false
                }
                true
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { interaction++ },
                    onDoubleTap = { viewModel.exoPlayerManager.togglePlayPause() },
                    onLongPress = { viewModel.toggleOptions() }
                )
            }
    ) {
        VideoPlayerSurface(
            exoPlayerManager = viewModel.exoPlayerManager,
            aspectRatioMode = state.aspectRatio,
            is4to3 = false, // movies keep their shape
            modifier = Modifier.fillMaxSize()
        )

        when (state.status) {
            PlayerStatus.CONNECTING, PlayerStatus.BUFFERING ->
                CircularProgressIndicator(color = TvCyanAccent, modifier = Modifier.align(Alignment.Center).size(48.dp))
            PlayerStatus.ERROR -> Column(
                Modifier.align(Alignment.Center).background(TvGlassDark, RoundedCornerShape(16.dp)).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No se puede reproducir", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Spacer(Modifier.height(6.dp))
                Text(state.errorMessage.orEmpty(), color = TvTextSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Text("OK para reintentar • Atrás para volver", color = TvCyanAccent, fontSize = 13.sp)
            }
            else -> Unit
        }

        if (areControlsVisible && state.vod != null) {
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE0062440))))
                    .padding(horizontal = 48.dp, vertical = 24.dp)
            ) {
                Text(state.vod?.title.orEmpty(), color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 24.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.vod?.subtitle.orEmpty(), color = TvTextSecondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                val progress = if (state.durationMs > 0) (state.playbackPositionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Color(0x40FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(TvCyanAccent))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Text(
                        (if (state.status == PlayerStatus.PAUSED) "Pausa • " else "") +
                            "${TimeUtils.formatDuration(state.playbackPositionMs)} / ${TimeUtils.formatDuration(state.durationMs)}",
                        color = TvTextPrimary, fontSize = 14.sp
                    )
                    Text("OK pausa   ◀ ▶ avanzar   ▲ audio y subtítulos", color = TvTextSecondary, fontSize = 13.sp)
                }
            }
        }

        PlayerOptionsPanel(state, viewModel, library = null, modifier = Modifier.align(Alignment.CenterEnd))
    }
}
