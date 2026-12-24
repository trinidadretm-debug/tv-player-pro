package com.dual.iptvplayer.ui.settings

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.MainActivity
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val BACKUP_NAME = "TV-Player-Pro-favoritos.json"

/** Save / recover favorites: with the system file picker or, on the boxes without one, in the Downloads folder */
class FavoritesBackup(val save: () -> Unit, val recover: () -> Unit)

@Composable
fun rememberFavoritesBackup(repository: ChannelRepository, onMessage: (String) -> Unit): FavoritesBackup {
    val context = LocalContext.current
    val activity = LocalActivity.current as? MainActivity
    val scope = rememberCoroutineScope()

    fun run(action: suspend () -> String) {
        scope.launch {
            onMessage(runCatching { action() }.getOrElse { it.localizedMessage ?: "No se pudo completar la copia" })
        }
    }

    suspend fun recoverFrom(uri: Uri): String {
        val text = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } ?: throw IOException("No se puede leer el archivo")
        val (found, total) = repository.importFavorites(text)
        return if (found == total) "$found favoritos recuperados." else "$found de $total favoritos recuperados: el resto ya no está en tus listas."
    }

    val creator = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        activity?.isPickingFile = false
        if (uri != null) run { writeTo(context, uri, repository.exportFavorites()); "Copia de favoritos guardada." }
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        activity?.isPickingFile = false
        if (uri != null) run { recoverFrom(uri) }
    }

    return FavoritesBackup(
        save = {
            activity?.isPickingFile = true
            if (runCatching { creator.launch(BACKUP_NAME) }.isFailure) {
                activity?.isPickingFile = false
                run {
                    val uri = downloadsFile(context, create = true) ?: throw IOException("Este dispositivo no permite guardar archivos")
                    writeTo(context, uri, repository.exportFavorites())
                    "Copia guardada en Descargas: $BACKUP_NAME"
                }
            }
        },
        recover = {
            activity?.isPickingFile = true
            if (runCatching { opener.launch(arrayOf("*/*")) }.isFailure) {
                activity?.isPickingFile = false
                run { recoverFrom(downloadsFile(context, create = false) ?: throw IOException("No hay ninguna copia en Descargas")) }
            }
        }
    )
}

private suspend fun writeTo(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
        ?: throw IOException("No se puede escribir en ese archivo")
}

private suspend fun downloadsFile(context: Context, create: Boolean): Uri? = withContext(Dispatchers.IO) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val existing = context.contentResolver.query(
        collection, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(BACKUP_NAME),
        "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
    )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(collection, it.getLong(0)) else null }
    if (existing != null || !create) return@withContext existing
    context.contentResolver.insert(
        collection,
        ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, BACKUP_NAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
    )
}

/** Categories that need the PIN; only reachable while unlocked */
@Composable
fun LockedCategoriesDialog(repository: ChannelRepository, library: LibraryStore, onDismiss: () -> Unit) {
    val categories by remember { repository.getEveryCategoryFlow() }.collectAsState(initial = emptyList())
    val parental by library.parental.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvSurfaceElevated,
        title = { Text("Categorías bloqueadas", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        text = {
            LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(categories, key = { it.groupTitle }) { category ->
                    val isLocked = category.groupTitle in parental.lockedCategories
                    TvButton(
                        text = (if (isLocked) "🔒  " else "") + "${category.groupTitle} (${category.channelCount})",
                        onClick = { library.toggleCategoryLock(category.groupTitle) },
                        isPrimary = isLocked
                    )
                }
            }
        },
        confirmButton = { TvButton(text = "Listo", onClick = onDismiss) }
    )
}
