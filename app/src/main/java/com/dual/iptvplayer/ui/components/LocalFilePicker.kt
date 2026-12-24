package com.dual.iptvplayer.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.dual.iptvplayer.MainActivity

/**
 * Opens the system file picker for a local .m3u; [onPicked] receives a content:// address the app may keep
 * reading later. It is the only way to read the user's files since Android 11.
 */
@Composable
fun rememberPlaylistFilePicker(onPicked: (String) -> Unit, onUnavailable: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val activity = LocalActivity.current as? MainActivity
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        activity?.isPickingFile = false
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onPicked(uri.toString())
        }
    }
    return {
        activity?.isPickingFile = true
        // Many TV boxes ship without a file picker
        if (runCatching { launcher.launch(arrayOf("*/*")) }.isFailure) {
            activity?.isPickingFile = false
            onUnavailable()
        }
    }
}

/** Runs an action after asking for storage access, only where a typed path needs it (Android 10 and older) */
@Composable
fun rememberStorageAccess(): (needed: Boolean, action: () -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Even when denied: the sync then explains that the file can't be read
        pending?.invoke()
        pending = null
    }
    return { needed, action ->
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        if (!needed || Build.VERSION.SDK_INT > Build.VERSION_CODES.Q || granted) {
            action()
        } else {
            pending = action
            launcher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
}
