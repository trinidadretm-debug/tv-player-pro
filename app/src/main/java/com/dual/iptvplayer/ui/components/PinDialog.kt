package com.dual.iptvplayer.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.view.KeyEvent
import com.dual.iptvplayer.ui.theme.*

/** 4-digit PIN with on-screen keys (the remote's number keys work too). [onPin] returns an error to show, or null */
@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onPin: (String) -> String?) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }

    fun type(digit: String) {
        if (pin.length >= 4) return
        pin += digit
        error = null
        if (pin.length == 4) {
            error = onPin(pin)
            pin = ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvSurfaceElevated,
        modifier = Modifier.onPreviewKeyEvent { event ->
            val native = event.nativeKeyEvent
            val digit = when (native.keyCode) {
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> native.keyCode - KeyEvent.KEYCODE_0
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> native.keyCode - KeyEvent.KEYCODE_NUMPAD_0
                else -> return@onPreviewKeyEvent false
            }
            if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) type(digit.toString())
            true
        },
        title = { Text(title, color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = (0 until 4).joinToString("  ") { if (it < pin.length) "●" else "○" },
                    color = TvCyanAccent, fontSize = 26.sp
                )
                Text(text = error ?: " ", color = TvStatusLive, fontSize = 13.sp)
                listOf("123", "456", "789", " 0⌫").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                        row.forEach { key ->
                            if (key == ' ') {
                                Spacer(Modifier.width(64.dp))
                            } else {
                                TvButton(
                                    text = key.toString(),
                                    onClick = { if (key == '⌫') pin = pin.dropLast(1) else type(key.toString()) },
                                    isPrimary = false,
                                    verticalPadding = 7.dp,
                                    modifier = Modifier.width(64.dp).then(if (key == '1') Modifier.focusRequester(firstKey) else Modifier)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TvButton(text = "Cancelar", onClick = onDismiss, isPrimary = false) }
    )
}
