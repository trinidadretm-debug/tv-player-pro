package com.dual.iptvplayer.update

import android.content.ActivityNotFoundException
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.dual.iptvplayer.BuildConfig
import com.dual.iptvplayer.MainActivity
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.theme.TvCyanAccent
import com.dual.iptvplayer.ui.theme.TvSurfaceElevated
import com.dual.iptvplayer.ui.theme.TvTextPrimary
import com.dual.iptvplayer.ui.theme.TvTextSecondary

@Composable
fun UpdateDialog(manager: UpdateManager) {
    val state by manager.state.collectAsState()
    val update = state.available ?: return
    if (!state.isPromptVisible) return
    val activity = LocalActivity.current
    val firstButton = remember { FocusRequester() }
    val percent = state.downloadPercent
    val apk = state.apk

    fun install() {
        val file = manager.state.value.apk ?: return
        (activity as? MainActivity)?.isPickingFile = true // the installer is on top: don't close the app
        try {
            activity?.startActivity(manager.installIntent(file))
        } catch (e: ActivityNotFoundException) {
            (activity as? MainActivity)?.isPickingFile = false
            manager.onInstallerMissing()
        }
    }

    // Straight to the installer as soon as the download ends
    LaunchedEffect(apk) { if (apk != null && manager.takeInstallRequest()) install() }

    AlertDialog(
        onDismissRequest = manager::snooze,
        // A stray click or touch outside must not count as "Más tarde"
        properties = DialogProperties(dismissOnClickOutside = false),
        containerColor = TvSurfaceElevated,
        title = { Text("Nueva versión ${update.version}", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        text = {
            Column {
                Text("Tienes la ${BuildConfig.VERSION_NAME}. Tus favoritos y listas se conservan.", color = TvTextSecondary, fontSize = 13.sp)
                if (percent != null) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(progress = { percent / 100f }, color = TvCyanAccent, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text("Descargando: $percent %", color = TvTextPrimary, fontSize = 14.sp)
                } else if (update.notes.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text(update.notes, color = TvTextPrimary, fontSize = 13.sp, maxLines = 10, overflow = TextOverflow.Ellipsis)
                }
                state.message?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = TvCyanAccent, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            if (percent == null) {
                TvButton(
                    text = if (apk != null) "Instalar" else "Actualizar ahora",
                    onClick = { if (apk != null) install() else manager.download() },
                    modifier = Modifier.focusRequester(firstButton)
                )
                LaunchedEffect(Unit) { runCatching { firstButton.requestFocus() } }
            }
        },
        dismissButton = {
            TvButton(text = if (percent != null) "Cancelar" else "Más tarde", onClick = manager::snooze, isPrimary = false)
        }
    )
}
