package com.dual.iptvplayer.playlist

import android.net.Uri
import androidx.room.withTransaction
import com.dual.iptvplayer.DualIptvApp
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.FavoriteEntity
import com.dual.iptvplayer.data.model.HistoryEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

sealed class SyncProgress {
    object Idle : SyncProgress()
    data class Connecting(val message: String) : SyncProgress()
    data class Parsing(val channelCount: Int) : SyncProgress()
    data class Completed(val totalChannels: Int) : SyncProgress()
    data class Error(val message: String) : SyncProgress()
}

class PlaylistSyncManager(
    private val database: AppDatabase,
    private val context: android.content.Context? = null,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val m3uParser = M3UParser()

    suspend fun syncPlaylist(
        playlistId: Long,
        onProgress: (SyncProgress) -> Unit = {}
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val playlist = database.playlistDao().getPlaylistById(playlistId)
                ?: throw IOException("Lista no encontrada")

            onProgress(SyncProgress.Connecting("Conectando con la fuente IPTV..."))

            val allDetectedEpgUrls = LinkedHashSet<String>()
            if (!playlist.epgUrl.isNullOrBlank()) {
                playlist.epgUrl.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                    allDetectedEpgUrls.add(it)
                }
            }

            XtreamAccount.from(playlist.url)?.let { account ->
                val client = XtreamClient(account)
                val channels = client.liveChannels(playlistId)
                if (channels.isEmpty()) throw IOException("La cuenta no tiene canales en directo. Se conservan los anteriores.")
                onProgress(SyncProgress.Parsing(channels.size))
                return@withContext finishSync(playlist, channels, allDetectedEpgUrls.ifEmpty { setOf(client.epgUrl) }, onProgress)
            }

            val reader = if (playlist.url.startsWith("http://", ignoreCase = true) ||
                playlist.url.startsWith("https://", ignoreCase = true)
            ) {
                val request = Request.Builder()
                    .url(playlist.url)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    val code = response.code
                    response.close()
                    throw IOException("El servidor respondió con error HTTP $code al descargar la lista")
                }
                val body = response.body
                    ?: throw IOException("Respuesta vacía del servidor")
                InputStreamReader(body.byteStream(), Charsets.UTF_8)
            } else if (playlist.url.startsWith("asset://", ignoreCase = true) && context != null) {
                val assetPath = playlist.url.removePrefix("asset://").removePrefix("/")
                val stream = context.assets.open(assetPath)
                InputStreamReader(stream, Charsets.UTF_8)
            } else if (playlist.url.startsWith("content://", ignoreCase = true) && context != null) {
                // Chosen with the system file picker
                val stream = context.contentResolver.openInputStream(Uri.parse(playlist.url))
                    ?: throw IOException("No se puede abrir el archivo elegido")
                InputStreamReader(stream, Charsets.UTF_8)
            } else {
                // Local file
                val file = File(playlist.url)
                if (!file.exists()) throw IOException("El archivo local no existe: ${playlist.url}")
                if (!file.canRead()) {
                    throw IOException("Android no permite leer esa ruta. Usa el botón \"Elegir archivo\".")
                }
                FileReader(file)
            }

            // Parse the whole list first: the old channels stay visible until the swap below
            val parsedChannels = ArrayList<ChannelEntity>()
            reader.use { r ->
                m3uParser.parseStreaming(
                    reader = r,
                    playlistId = playlistId,
                    onHeaderParsed = { header ->
                        header.allDetectedEpgUrls.forEach { u ->
                            if (u.isNotBlank()) allDetectedEpgUrls.add(u)
                        }
                    },
                    onEpgUrlsDetected = { urls ->
                        urls.forEach { u ->
                            if (u.isNotBlank()) allDetectedEpgUrls.add(u)
                        }
                    },
                    onBatchParsed = { batch ->
                        parsedChannels.addAll(batch)
                        onProgress(SyncProgress.Parsing(parsedChannels.size))
                    }
                )
            }

            // An error page or an expired account also answers "200 OK": never swap good channels for nothing
            if (parsedChannels.isEmpty()) {
                throw IOException("La fuente no contiene canales M3U válidos. Se conservan los canales anteriores.")
            }

            finishSync(playlist, parsedChannels, allDetectedEpgUrls, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onProgress(SyncProgress.Error(e.localizedMessage?.let(::hideCredentials) ?: "Error desconocido al procesar la lista"))
            Result.failure(e)
        }
    }

    private suspend fun finishSync(
        playlist: PlaylistEntity,
        channels: List<ChannelEntity>,
        allDetectedEpgUrls: Set<String>,
        onProgress: (SyncProgress) -> Unit
    ): Result<Int> {
        replaceChannelsKeepingUserData(playlist.id, channels)

        val updatedEpg = if (allDetectedEpgUrls.isNotEmpty()) {
            allDetectedEpgUrls.joinToString(",")
        } else {
            playlist.epgUrl
        }

        val updatedPlaylist = playlist.copy(
            channelCount = channels.size,
            epgUrl = updatedEpg,
            lastUpdated = System.currentTimeMillis()
        )
        database.playlistDao().updatePlaylist(updatedPlaylist)

        // Automatically sync the EPG guide from the playlist in background (non-blocking)
        if (!updatedEpg.isNullOrBlank()) {
            val scope = (context?.applicationContext as? DualIptvApp)?.applicationScope
                ?: CoroutineScope(Dispatchers.IO)
            scope.launch {
                try {
                    val epgManager = com.dual.iptvplayer.epg.EpgSyncManager(database, context?.applicationContext, okHttpClient)
                    epgManager.syncEpg(updatedEpg)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        onProgress(SyncProgress.Completed(channels.size))
        return Result.success(channels.size)
    }

    /**
     * Swaps the playlist channels in a single transaction (one UI refresh instead of one per batch).
     * Deleting channels cascades to favorites/history, so both are re-linked (see [ChannelRelinker]).
     */
    private suspend fun replaceChannelsKeepingUserData(playlistId: Long, channels: List<ChannelEntity>) {
        val channelDao = database.channelDao()
        database.withTransaction {
            val favorites = channelDao.getFavoriteChannelKeys(playlistId)
            val history = channelDao.getHistoryChannelKeys(playlistId)

            channelDao.deleteChannelsByPlaylist(playlistId)
            channels.chunked(500).forEach { channelDao.insertChannels(it) }

            if (favorites.isEmpty() && history.isEmpty()) return@withTransaction

            val relinker = ChannelRelinker(channelDao.getChannelKeys(playlistId))
            database.favoriteDao().addFavorites(
                favorites.mapNotNull { fav ->
                    relinker.findId(fav.streamUrl, fav.tvgId, fav.name)?.let { FavoriteEntity(channelId = it) }
                }
            )
            database.historyDao().recordHistories(
                history.mapNotNull { h ->
                    relinker.findId(h.streamUrl, h.tvgId, h.name)?.let {
                        HistoryEntity(channelId = it, lastPlayedEpochMillis = h.lastPlayedEpochMillis)
                    }
                }.distinctBy { it.channelId } // newest first: keep the latest play of each channel
            )
        }
    }
}
