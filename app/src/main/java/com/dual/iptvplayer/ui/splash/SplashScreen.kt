package com.dual.iptvplayer.ui.splash

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.dual.iptvplayer.DualIptvApp
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import com.dual.iptvplayer.playlist.PlaylistSyncManager
import com.dual.iptvplayer.playlist.SyncProgress
import com.dual.iptvplayer.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun SplashScreen(
    playlistRepository: PlaylistRepository,
    channelRepository: ChannelRepository,
    settingsRepository: SettingsRepository,
    onReadyToPlay: (ChannelEntity) -> Unit,
    onReadyToDashboard: () -> Unit
) {
    var loadingStatusText by remember { mutableStateOf("Iniciando TV...") }
    val context = LocalContext.current
    val app = context.applicationContext as DualIptvApp

    val infiniteTransition = rememberInfiniteTransition(label = "splashAnim")
    val scale by infiniteTransition.animateFloat(
        initialValue = 0.95f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scale"
    )

    LaunchedEffect(Unit) {
        delay(80)
        loadingStatusText = "Verificando canales..."
        var playlistCount = playlistRepository.getPlaylistCount()

        // Auto-import default bundled IPTV list (iptv_Global) on first launch or ensure it's active
        val prefs = context.getSharedPreferences("playlist_sync_prefs", android.content.Context.MODE_PRIVATE)
        val lastSyncedVersion = prefs.getInt("last_synced_version_code", 0)
        val currentVersion = com.dual.iptvplayer.BuildConfig.VERSION_CODE

        if (playlistCount == 0) {
            loadingStatusText = "Cargando lista iptv_Global..."
            try {
                val syncManager = PlaylistSyncManager(database = app.database, context = context)
                val globalEpgString = com.dual.iptvplayer.epg.EpgSyncManager.GLOBAL_IPTV_EPG_FEEDS.joinToString(",")
                val defaultPlaylist = PlaylistEntity(
                    name = "iptv_Global",
                    url = "asset:///iptv_Global.m3u",
                    epgUrl = globalEpgString,
                    channelCount = 0,
                    isActive = true
                )
                val newId = playlistRepository.insertPlaylist(defaultPlaylist)
                val result = syncManager.syncPlaylist(newId) { progress ->
                    if (progress is SyncProgress.Parsing) {
                        loadingStatusText = "Cargando iptv_Global: ${progress.channelCount} canales..."
                    }
                }
                if (result.isSuccess) prefs.edit().putInt("last_synced_version_code", currentVersion).apply()
                playlistCount = playlistRepository.getPlaylistCount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
            }
        } else {
            // If an asset default playlist already exists, ensure it is named, pointed to iptv_Global and has global EPG
            try {
                val playlists = playlistRepository.getAllPlaylists()
                val existingAsset = playlists.firstOrNull { it.url.startsWith("asset:///") }
                val globalEpgString = com.dual.iptvplayer.epg.EpgSyncManager.GLOBAL_IPTV_EPG_FEEDS.joinToString(",")
                val needsVersionResync = existingAsset != null && lastSyncedVersion < currentVersion
                val needsConfigUpdate = existingAsset != null && (existingAsset.name != "iptv_Global" || existingAsset.url != "asset:///iptv_Global.m3u" || existingAsset.epgUrl.isNullOrBlank() || existingAsset.epgUrl.contains("epg_dominicana"))

                if (existingAsset != null && (needsConfigUpdate || needsVersionResync)) {
                    val updated = existingAsset.copy(
                        name = "iptv_Global",
                        url = "asset:///iptv_Global.m3u",
                        epgUrl = if (existingAsset.epgUrl.isNullOrBlank() || existingAsset.epgUrl.contains("epg_dominicana")) globalEpgString else existingAsset.epgUrl,
                        isActive = true
                    )
                    playlistRepository.updatePlaylist(updated)
                    val syncManager = PlaylistSyncManager(database = app.database, context = context)
                    val result = syncManager.syncPlaylist(updated.id) { progress ->
                        if (progress is SyncProgress.Parsing) {
                            loadingStatusText = "Actualizando iptv_Global: ${progress.channelCount} canales..."
                        }
                    }
                    if (result.isSuccess) prefs.edit().putInt("last_synced_version_code", currentVersion).apply()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Background refresh of due playlists and every playlist's guide
        // (app scope: a LaunchedEffect child would be cancelled as soon as we navigate away)
        app.applicationScope.launch {
            try {
                app.refreshDueSources()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        loadingStatusText = "Sintonizando señal..."
        val settings = settingsRepository.settingsFlow.first()

        if (playlistCount > 0 && settings.autoPlayOnBoot) {
            val targetChannel = if (settings.resumeLastChannel) {
                // Channel ids change when a playlist is re-synced; history is re-linked, so use it as fallback
                settings.lastChannelId.takeIf { it > 0 }?.let { channelRepository.getChannelById(it) }
                    ?: channelRepository.getLastPlayedChannelId()?.let { channelRepository.getChannelById(it) }
                    ?: channelRepository.getFirstChannel()
            } else {
                channelRepository.getFirstChannel()
            }

            if (targetChannel != null) {
                onReadyToPlay(targetChannel)
                return@LaunchedEffect
            }
        }

        onReadyToDashboard()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvBackgroundDark),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .scale(scale)
                    .clip(RoundedCornerShape(22.dp))
                    .background(TvBlueAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = null,
                    tint = TvCyanAccent,
                    modifier = Modifier.size(52.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "TV PLAYER PRO",
                color = TvTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                letterSpacing = 2.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Reproductor Profesional para Android TV & Fire TV",
                color = TvTextSecondary,
                fontSize = 13.sp
            )

            Spacer(modifier = Modifier.height(32.dp))

            CircularProgressIndicator(
                color = TvCyanAccent,
                modifier = Modifier.size(32.dp),
                strokeWidth = 3.dp
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = loadingStatusText,
                color = TvCyanAccent,
                fontSize = 13.sp
            )
        }
    }
}
