package com.dual.iptvplayer.ui.live

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.playlist.PlaylistSyncManager
import com.dual.iptvplayer.playlist.XtreamAccount
import com.dual.iptvplayer.playlist.publicUrl
import com.dual.iptvplayer.ui.playlists.XtreamDialog
import com.dual.iptvplayer.playlist.SyncProgress
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.components.rememberPlaylistFilePicker
import com.dual.iptvplayer.ui.components.rememberStorageAccess
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun PlaylistManagerOverlay(
    isVisible: Boolean,
    playlistRepository: PlaylistRepository,
    channelRepository: ChannelRepository,
    database: AppDatabase,
    onPlaylistActivated: (playlistId: Long) -> Unit,
    onPlaylistDeleted: (playlistId: Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + slideInVertically { it / 3 },
        exit = fadeOut() + slideOutVertically { it / 3 },
        modifier = modifier
    ) {
        val playlists by remember(playlistRepository) { playlistRepository.getAllPlaylistsFlow() }.collectAsState(initial = emptyList())
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val syncManager = remember(context) { PlaylistSyncManager(database, context = context) }

        var showAddDialog by remember { mutableStateOf(false) }
        var editingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
        var deletingPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
        var syncStatusMessage by remember { mutableStateOf<String?>(null) }
        var isSyncing by remember { mutableStateOf(false) }

        val initialFocusRequester = remember { FocusRequester() }

        LaunchedEffect(isVisible) {
            if (isVisible) {
                delay(150)
                try {
                    initialFocusRequester.requestFocus()
                } catch (_: Exception) {}
            }
        }

        val withStorageAccess = rememberStorageAccess()

        fun refreshPlaylist(playlist: PlaylistEntity, playAfter: Boolean = false) {
            if (isSyncing) return
            isSyncing = true
            scope.launch {
                syncStatusMessage = "Sincronizando ${playlist.name}..."
                val result = syncManager.syncPlaylist(
                    playlistId = playlist.id,
                    onProgress = { progress ->
                        when (progress) {
                            is SyncProgress.Connecting -> syncStatusMessage = progress.message
                            is SyncProgress.Parsing -> syncStatusMessage = "Procesando: ${progress.channelCount} canales..."
                            is SyncProgress.Completed -> {
                                syncStatusMessage = "Completado: ${progress.totalChannels} canales importados."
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
                if (playAfter && result.isSuccess) onPlaylistActivated(playlist.id)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x9003182B)) // Sky blue dark glass medio transparente
                .padding(horizontal = 48.dp, vertical = 32.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0x95082038)) // Semi-transparent sky blue frame
                    .border(1.5.dp, Color(0x3538BDF8), RoundedCornerShape(20.dp))
                    .padding(28.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8), // Sky blue accent
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "GESTIÓN DE LISTAS IPTV",
                                    color = Color.White,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 22.sp
                                )
                                Text(
                                    text = "Escoge, agrega o edita tus listas remotas o locales (.m3u)",
                                    color = Color(0xFFBAE6FD),
                                    fontSize = 12.sp
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TvButton(
                                text = "Agregar Lista",
                                icon = Icons.Default.Add,
                                onClick = { showAddDialog = true },
                                isPrimary = true,
                                modifier = if (playlists.isEmpty()) Modifier.focusRequester(initialFocusRequester) else Modifier
                            )
                            TvButton(
                                text = "Volver a la TV",
                                icon = Icons.Default.Close,
                                onClick = onClose,
                                isPrimary = false
                            )
                        }
                    }

                    // Sync Status Notification Bar
                    if (!syncStatusMessage.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0x400284C7))
                                .border(1.dp, Color(0xFF38BDF8), RoundedCornerShape(10.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color(0xFF38BDF8),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                }
                                Text(
                                    text = syncStatusMessage ?: "",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!isSyncing) {
                                    TvButton(
                                        text = "Cerrar",
                                        onClick = { syncStatusMessage = null },
                                        isPrimary = false
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Playlists List
                    if (playlists.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.LiveTv,
                                    contentDescription = null,
                                    tint = Color(0xFF7DD3FC),
                                    modifier = Modifier.size(54.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No hay listas cargadas",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Pulsa \"Agregar Lista\" para ingresar una URL o seleccionar un archivo local .m3u",
                                    color = Color(0xFFBAE6FD),
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(playlists, key = { _, pl -> pl.id }) { index, pl ->
                                PlaylistItemRow(
                                    playlist = pl,
                                    onSelectAndPlay = {
                                        refreshPlaylist(pl, playAfter = true)
                                    },
                                    onRefresh = { refreshPlaylist(pl) },
                                    onEdit = { editingPlaylist = pl },
                                    onDelete = { deletingPlaylist = pl },
                                    firstButtonFocusRequester = if (index == 0) initialFocusRequester else null
                                )
                            }
                        }
                    }
                }
            }

            // Dialog for Add Playlist
            if (showAddDialog) {
                AddEditPlaylistOverlayDialog(
                    playlist = null,
                    onDismiss = { showAddDialog = false },
                    onSave = { name, url, epg ->
                        showAddDialog = false // first: a second OK must not add it twice
                        withStorageAccess(url.startsWith("/")) { scope.launch {
                            val newId = playlistRepository.insertPlaylist(
                                PlaylistEntity(
                                    name = name,
                                    url = url,
                                    epgUrl = epg.ifBlank { null }
                                )
                            )
                            val created = playlistRepository.getPlaylistById(newId)
                            if (created != null) {
                                refreshPlaylist(created, playAfter = true)
                            }
                        } }
                    }
                )
            }

            // Dialog for Edit Playlist
            val editingAccount = editingPlaylist?.takeIf { XtreamAccount.isXtream(it.url) }
            if (editingAccount != null) {
                XtreamDialog(
                    playlist = editingAccount,
                    onDismiss = { editingPlaylist = null },
                    onSave = { name, account ->
                        editingPlaylist = null
                        scope.launch {
                            val updated = editingAccount.copy(name = name, url = account.toPlaylistUrl(), epgUrl = null)
                            playlistRepository.updatePlaylist(updated)
                            refreshPlaylist(updated)
                        }
                    }
                )
            }

            editingPlaylist?.takeIf { editingAccount == null }?.let { editing ->
                AddEditPlaylistOverlayDialog(
                    playlist = editing,
                    onDismiss = { editingPlaylist = null },
                    onSave = { name, url, epg ->
                        editingPlaylist = null
                        withStorageAccess(url.startsWith("/")) { scope.launch {
                            val updated = editing.copy(
                                name = name,
                                url = url,
                                epgUrl = epg.ifBlank { null }
                            )
                            playlistRepository.updatePlaylist(updated)
                            refreshPlaylist(updated)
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
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "¿Deseas eliminar la lista \"${deleting.name}\" y todos sus canales asociados?",
                            color = Color(0xFFBAE6FD)
                        )
                    },
                    confirmButton = {
                        TvButton(
                            text = "Eliminar",
                            onClick = {
                                deletingPlaylist = null
                                scope.launch {
                                    playlistRepository.deletePlaylist(deleting.id)
                                    onPlaylistDeleted(deleting.id)
                                }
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
                    containerColor = Color(0xFF0F263F)
                )
            }
        }
    }
}

@Composable
private fun PlaylistItemRow(
    playlist: PlaylistEntity,
    onSelectAndPlay: () -> Unit,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    firstButtonFocusRequester: FocusRequester? = null
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x350A2644))
            .border(1.dp, Color(0x3538BDF8), RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x350284C7)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.LiveTv,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = playlist.name,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    val isLocal = playlist.url.startsWith("/") || playlist.url.startsWith("asset://") || playlist.url.startsWith("content://")
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (isLocal) Color(0x4010B981) else Color(0x4038BDF8))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (isLocal) "LOCAL" else "ONLINE",
                            color = if (isLocal) Color(0xFF34D399) else Color(0xFF7DD3FC),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "${playlist.channelCount} canales • ${playlist.publicUrl()}",
                    color = Color(0xFFBAE6FD),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(
                    text = "Cargar / Activar",
                    icon = Icons.Default.PlayArrow,
                    onClick = onSelectAndPlay,
                    isPrimary = true,
                    modifier = if (firstButtonFocusRequester != null) Modifier.focusRequester(firstButtonFocusRequester) else Modifier
                )
                TvButton(
                    text = "Actualizar",
                    icon = Icons.Default.Refresh,
                    onClick = onRefresh,
                    isPrimary = false
                )
                TvButton(
                    text = "Editar",
                    icon = Icons.Default.Edit,
                    onClick = onEdit,
                    isPrimary = false
                )
                TvButton(
                    text = "Borrar",
                    icon = Icons.Default.Delete,
                    onClick = onDelete,
                    isPrimary = false
                )
            }
        }
    }
}

@Composable
private fun AddEditPlaylistOverlayDialog(
    playlist: PlaylistEntity?,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, epg: String) -> Unit
) {
    var name by remember { mutableStateOf(playlist?.name ?: "") }
    var url by remember { mutableStateOf(playlist?.url ?: "") }
    var epgUrl by remember { mutableStateOf(playlist?.epgUrl ?: "") }
    var selectedTab by remember { mutableIntStateOf(if (url.isEmpty() || url.startsWith("http")) 0 else 1) }

    var pickerMessage by remember { mutableStateOf<String?>(null) }
    val pickFile = rememberPlaylistFilePicker(
        onPicked = { url = it; pickerMessage = null },
        onUnavailable = { pickerMessage = "Este dispositivo no tiene selector de archivos: escribe la ruta o usa una URL." }
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (playlist == null) "Nueva Lista IPTV" else "Editar Lista",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Name Input
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre de la lista") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0x4038BDF8),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )

                // Source Tabs: URL vs Local
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton(
                        text = "🌐 URL Remota",
                        onClick = { selectedTab = 0 },
                        isPrimary = (selectedTab == 0)
                    )
                    TvButton(
                        text = "📁 Archivo Local",
                        onClick = {
                            selectedTab = 1
                            if (url.startsWith("http")) url = ""
                        },
                        isPrimary = (selectedTab == 1)
                    )
                }

                // URL / Path Input
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = {
                        Text(if (selectedTab == 0) "URL HTTP/HTTPS (M3U o M3U8)" else "Ruta archivo local (ej. /sdcard/Download/lista.m3u)")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0x4038BDF8),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )

                // Quick Local File Suggestions
                if (selectedTab == 1) {
                    TvButton(
                        text = "Elegir archivo",
                        icon = Icons.Default.FolderOpen,
                        onClick = pickFile,
                        isPrimary = false
                    )
                    pickerMessage?.let { Text(text = it, color = Color(0xFFBAE6FD), fontSize = 11.sp) }
                }

                // EPG Input
                OutlinedTextField(
                    value = epgUrl,
                    onValueChange = { epgUrl = it },
                    label = { Text("URL Guía EPG XMLTV (Opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF38BDF8),
                        unfocusedBorderColor = Color(0x4038BDF8),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )
            }
        },
        confirmButton = {
            TvButton(
                text = "Guardar y Cargar",
                onClick = {
                    if (name.isNotBlank() && url.isNotBlank()) {
                        onSave(name.trim(), url.trim(), epgUrl.trim())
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
        containerColor = Color(0xFF0C243B)
    )
}
