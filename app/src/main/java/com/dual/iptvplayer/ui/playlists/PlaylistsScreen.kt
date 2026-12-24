package com.dual.iptvplayer.ui.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.epg.EpgSyncManager
import com.dual.iptvplayer.playlist.PlaylistSyncManager
import com.dual.iptvplayer.playlist.SyncProgress
import com.dual.iptvplayer.playlist.XtreamAccount
import com.dual.iptvplayer.playlist.XtreamClient
import com.dual.iptvplayer.playlist.hideCredentials
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.components.rememberPlaylistFilePicker
import com.dual.iptvplayer.ui.components.rememberStorageAccess
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen(
    playlistRepository: PlaylistRepository,
    database: AppDatabase,
    modifier: Modifier = Modifier
) {
    val playlists by remember(playlistRepository) { playlistRepository.getAllPlaylistsFlow() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val syncManager = remember(context) { PlaylistSyncManager(database, context = context) }
    val epgSyncManager = remember(context) { EpgSyncManager(database, context = context) }

    var showAddDialog by remember { mutableStateOf(false) }
    var showXtreamDialog by remember { mutableStateOf(false) }
    var editingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var deletingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }

    var syncStatusMessage by remember { mutableStateOf<String?>(null) }
    var isSyncing by remember { mutableStateOf(false) }
    val withStorageAccess = rememberStorageAccess()

    fun refreshPlaylist(playlist: PlaylistEntity) {
        if (isSyncing) return
        isSyncing = true
        scope.launch {
            syncManager.syncPlaylist(
                playlistId = playlist.id,
                onProgress = { progress ->
                    when (progress) {
                        is SyncProgress.Connecting -> syncStatusMessage = progress.message
                        is SyncProgress.Parsing -> syncStatusMessage = "Procesando: ${progress.channelCount} canales..."
                        is SyncProgress.Completed -> {
                            syncStatusMessage = "Completado: ${progress.totalChannels} canales importados con guía EPG."
                            isSyncing = false
                        }
                        is SyncProgress.Error -> {
                            syncStatusMessage = "Error: ${progress.message}"
                            isSyncing = false
                        }
                        else -> {}
                    }
                }
            )
            isSyncing = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "MIS LISTAS IPTV",
                        color = TvCyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = "Gestiona tus listas M3U/M3U8 y fuentes EPG autorizadas",
                        color = TvTextSecondary,
                        fontSize = 13.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = "Agregar Lista",
                        icon = Icons.Default.Add,
                        onClick = { showAddDialog = true },
                        isPrimary = true
                    )
                    TvButton(
                        text = "Cuenta Xtream",
                        icon = Icons.Default.AccountCircle,
                        onClick = { showXtreamDialog = true },
                        isPrimary = false
                    )
                }
            }

            // Sync Banner if running
            if (!syncStatusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = TvBlueAccent.copy(alpha = 0.2f),
                    borderColor = TvCyanAccent
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = TvCyanAccent,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                        }
                        Text(
                            text = syncStatusMessage ?: "",
                            color = TvTextPrimary,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isSyncing) {
                            TvButton(
                                text = "Ocultar",
                                onClick = { syncStatusMessage = null },
                                isPrimary = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Playlists List
            if (playlists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.PlaylistRemove,
                            contentDescription = null,
                            tint = TvTextMuted,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No tienes listas IPTV registradas",
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Presiona \"Agregar Lista\" para ingresar la URL de tu servicio.",
                            color = TvTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        PlaylistRowItem(
                            playlist = pl,
                            onRefresh = { refreshPlaylist(pl) },
                            onEdit = { editingPlaylist = pl },
                            onDelete = { deletingPlaylist = pl }
                        )
                    }
                }
            }
        }

        // Add Dialog
        if (showAddDialog) {
            AddEditPlaylistDialog(
                playlist = null,
                onDismiss = { showAddDialog = false },
                onSave = { name, url, epg, autoUpdate ->
                    showAddDialog = false // first: a second OK must not add it twice
                    withStorageAccess(url.startsWith("/")) { scope.launch {
                        val newId = playlistRepository.insertPlaylist(
                            PlaylistEntity(
                                name = name,
                                url = url,
                                epgUrl = epg.ifBlank { null },
                                autoUpdateHours = autoUpdate
                            )
                        )
                        val created = playlistRepository.getPlaylistById(newId)
                        if (created != null) {
                            refreshPlaylist(created)
                        }
                    } }
                }
            )
        }

        // Edit Dialog
        val editingAccount = editingPlaylist?.takeIf { XtreamAccount.isXtream(it.url) }
        if (showXtreamDialog || editingAccount != null) {
            XtreamDialog(
                playlist = editingAccount,
                onDismiss = { showXtreamDialog = false; editingPlaylist = null },
                onSave = { name, account ->
                    showXtreamDialog = false
                    editingPlaylist = null
                    scope.launch {
                        val saved = if (editingAccount != null) {
                            // The guide address carries the account too: rebuilt by the sync
                            editingAccount.copy(name = name, url = account.toPlaylistUrl(), epgUrl = null).also { playlistRepository.updatePlaylist(it) }
                        } else {
                            playlistRepository.getPlaylistById(
                                playlistRepository.insertPlaylist(PlaylistEntity(name = name, url = account.toPlaylistUrl()))
                            )
                        }
                        saved?.let { refreshPlaylist(it) }
                    }
                }
            )
        }

        editingPlaylist?.takeIf { editingAccount == null }?.let { editing ->
            AddEditPlaylistDialog(
                playlist = editing,
                onDismiss = { editingPlaylist = null },
                onSave = { name, url, epg, autoUpdate ->
                    editingPlaylist = null
                    withStorageAccess(url.startsWith("/")) { scope.launch {
                        val updated = editing.copy(
                            name = name,
                            url = url,
                            epgUrl = epg.ifBlank { null },
                            autoUpdateHours = autoUpdate
                        )
                        playlistRepository.updatePlaylist(updated)
                        if (updated.url != editing.url || updated.epgUrl != editing.epgUrl) refreshPlaylist(updated)
                    } }
                }
            )
        }

        // Delete Confirmation Dialog
        deletingPlaylist?.let { deleting ->
            AlertDialog(
                onDismissRequest = { deletingPlaylist = null },
                title = {
                    Text(
                        text = "Eliminar Lista",
                        color = TvTextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "¿Deseas eliminar permanentemente \"${deleting.name}\" y todos sus canales asociados?",
                        color = TvTextSecondary
                    )
                },
                confirmButton = {
                    TvButton(
                        text = "Eliminar",
                        onClick = {
                            deletingPlaylist = null
                            scope.launch { playlistRepository.deletePlaylist(deleting.id) }
                        },
                        isPrimary = false
                    )
                },
                dismissButton = {
                    TvButton(
                        text = "Cancelar",
                        onClick = { deletingPlaylist = null },
                        isPrimary = true
                    )
                },
                containerColor = TvSurfaceElevated
            )
        }
    }
}

@Composable
private fun PlaylistRowItem(
    playlist: PlaylistEntity,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    TvFocusableCard(
        onClick = onRefresh,
        modifier = Modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(TvBlueAccent.copy(alpha = 0.3f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = TvCyanAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(18.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = playlist.name,
                    color = TvTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${playlist.channelCount} Canales • Actualizado: ${TimeUtils.formatDateTime(playlist.lastUpdated)}",
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
                if (!playlist.epgUrl.isNullOrBlank()) {
                    Text(
                        text = "EPG: ${hideCredentials(playlist.epgUrl)}",
                        color = TvCyanAccent.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    text = "Actualizar",
                    icon = Icons.Default.Refresh,
                    onClick = onRefresh,
                    isPrimary = isFocused
                )
                TvButton(
                    text = "Editar",
                    icon = Icons.Default.Edit,
                    onClick = onEdit,
                    isPrimary = false
                )
                TvButton(
                    text = "Eliminar",
                    icon = Icons.Default.Delete,
                    onClick = onDelete,
                    isPrimary = false
                )
            }
        }
    }
}

@Composable
internal fun XtreamDialog(
    playlist: PlaylistEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, account: XtreamAccount) -> Unit
) {
    val current = remember(playlist) { playlist?.let { XtreamAccount.from(it.url) } }
    var name by remember { mutableStateOf(playlist?.name ?: "") }
    var server by remember { mutableStateOf(current?.server ?: "") }
    var user by remember { mutableStateOf(current?.username ?: "") }
    var password by remember { mutableStateOf(current?.password ?: "") }
    var message by remember { mutableStateOf<String?>(null) }
    var isChecking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    @Composable
    fun Field(value: String, label: String, isPassword: Boolean = false, onChange: (String) -> Unit) = OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Uri
        ),
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = TvCyanAccent,
            unfocusedBorderColor = TvBorderNormal,
            focusedTextColor = TvTextPrimary,
            unfocusedTextColor = TvTextPrimary
        )
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TvSurfaceElevated,
        title = { Text("Cuenta Xtream Codes", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(name, "Nombre (ej. Mi proveedor)") { name = it }
                Field(server, "Servidor (ej. http://servidor.com:8080)") { server = it }
                Field(user, "Usuario") { user = it }
                Field(password, "Contraseña", isPassword = true) { password = it }
                Text(message ?: "Los canales van a tus listas; el resto, a Películas y Series.", color = TvTextSecondary, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TvButton(
                text = if (isChecking) "Comprobando..." else "Guardar",
                onClick = {
                    val address = XtreamAccount.normalizeServer(server)
                    when {
                        isChecking -> Unit
                        address == null -> message = "Escribe la dirección del servidor"
                        user.isBlank() || password.isBlank() -> message = "Escribe el usuario y la contraseña"
                        else -> {
                            isChecking = true
                            message = "Comprobando la cuenta..."
                            scope.launch {
                                val account = XtreamAccount(address, user.trim(), password.trim())
                                try {
                                    XtreamClient(account).login()
                                    onSave(name.trim().ifEmpty { address.substringAfter("://") }, account)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = e.localizedMessage?.let(::hideCredentials) ?: "No se pudo conectar con el servidor"
                                }
                                isChecking = false
                            }
                        }
                    }
                }
            )
        },
        dismissButton = { TvButton(text = "Cancelar", onClick = onDismiss, isPrimary = false) }
    )
}

@Composable
private fun AddEditPlaylistDialog(
    playlist: PlaylistEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, epg: String, autoUpdateHours: Int) -> Unit
) {
    var name by remember { mutableStateOf(playlist?.name ?: "") }
    var url by remember { mutableStateOf(playlist?.url ?: "") }
    var epgUrl by remember { mutableStateOf(playlist?.epgUrl ?: "") }
    var autoUpdateHours by remember { mutableIntStateOf(playlist?.autoUpdateHours ?: 24) }

    var pickerMessage by remember { mutableStateOf<String?>(null) }
    val pickFile = rememberPlaylistFilePicker(
        onPicked = { url = it; pickerMessage = null },
        onUnavailable = { pickerMessage = "Este dispositivo no tiene selector de archivos: usa una URL." }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (playlist == null) "Agregar Lista IPTV" else "Editar Lista",
                color = TvTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre de la lista (ej. Mi Proveedor)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvCyanAccent,
                        unfocusedBorderColor = TvBorderNormal,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL M3U / M3U8 o ruta de archivo local") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvCyanAccent,
                        unfocusedBorderColor = TvBorderNormal,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(
                        text = "Elegir archivo",
                        icon = Icons.Default.FolderOpen,
                        onClick = pickFile,
                        isPrimary = false
                    )
                    TvButton(
                        text = "Actualizar: " + when (autoUpdateHours) {
                            0 -> "manual"
                            in 1..23 -> "cada $autoUpdateHours h"
                            24 -> "cada día"
                            else -> "cada ${autoUpdateHours / 24} días"
                        },
                        icon = Icons.Default.Schedule,
                        onClick = {
                            val options = listOf(24, 72, 168, 0, 6, 12)
                            autoUpdateHours = options[(options.indexOf(autoUpdateHours) + 1) % options.size]
                        },
                        isPrimary = false
                    )
                }
                pickerMessage?.let { Text(text = it, color = TvTextSecondary, fontSize = 12.sp) }

                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("URL EPG XMLTV (Opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TvCyanAccent,
                        unfocusedBorderColor = TvBorderNormal,
                        focusedTextColor = TvTextPrimary,
                        unfocusedTextColor = TvTextPrimary
                    )
                )
            }
        },
        confirmButton = {
            TvButton(
                text = "Guardar",
                onClick = {
                    if (name.isNotBlank() && url.isNotBlank()) {
                        onSave(name.trim(), url.trim(), epgUrl.trim(), autoUpdateHours)
                    }
                },
                isPrimary = true
            )
        },
        dismissButton = {
            TvButton(
                text = "Cancelar",
                onClick = onDismiss,
                isPrimary = false
            )
        },
        containerColor = TvSurfaceElevated
    )
}
