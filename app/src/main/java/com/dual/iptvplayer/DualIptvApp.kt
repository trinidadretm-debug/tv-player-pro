package com.dual.iptvplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.decode.SvgDecoder
import coil.memory.MemoryCache
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.preferences.UserPreferencesDataStore
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.data.repository.EpgRepository
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.data.repository.SettingsRepository
import coil.imageLoader
import com.dual.iptvplayer.epg.EpgSyncManager
import com.dual.iptvplayer.player.ChannelHealthChecker
import com.dual.iptvplayer.playlist.PlaylistSyncManager
import com.dual.iptvplayer.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class DualIptvApp : Application(), ImageLoaderFactory {

    // App-wide scope for background syncs that must survive screen navigation
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database by lazy { AppDatabase.getInstance(this) }
    val preferencesDataStore by lazy { UserPreferencesDataStore(this) }

    val playlistRepository by lazy {
        PlaylistRepository(database.playlistDao(), database.channelDao())
    }

    val channelRepository by lazy {
        ChannelRepository(database.channelDao(), database.favoriteDao(), database.historyDao(), LibraryStore(this))
    }

    val epgRepository by lazy {
        EpgRepository(database.epgDao())
    }

    val settingsRepository by lazy {
        SettingsRepository(preferencesDataStore)
    }

    val healthChecker by lazy { ChannelHealthChecker(this, channelRepository, applicationScope) }

    val updateManager by lazy { UpdateManager(this, applicationScope) }

    private val refreshMutex = Mutex()

    /**
     * Re-syncs the playlists whose "auto update" interval elapsed, then the guide (throttled per feed by
     * the "Actualizar guía EPG" setting). Does nothing if a refresh is already running.
     */
    suspend fun refreshDueSources() {
        if (!refreshMutex.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            val playlistSync = PlaylistSyncManager(database, this)
            playlistRepository.getAllPlaylists()
                // Bundled lists only change with an app update (re-synced by the splash screen)
                .filter { !it.url.startsWith("asset://", ignoreCase = true) }
                .filter { it.autoUpdateHours > 0 && now - it.lastUpdated >= it.autoUpdateHours * 3600_000L }
                .forEach { playlistSync.syncPlaylist(it.id) }

            val epgUrl = EpgSyncManager.epgUrlForPlaylists(playlistRepository.getAllPlaylists())
            EpgSyncManager(database, this).syncEpg(epgUrl)
            epgRepository.clearCache()
        } finally {
            refreshMutex.unlock()
        }
    }

    /** Settings "Limpiar Caché": logos (memory + disk) and the EPG guide, which is then downloaded again */
    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    suspend fun clearCaches() {
        imageLoader.memoryCache?.clear()
        withContext(Dispatchers.IO) {
            imageLoader.diskCache?.clear()
            EpgSyncManager(database, this@DualIptvApp).clearGuide()
        }
        epgRepository.clearCache()
        applicationScope.launch { refreshDueSources() }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient {
                OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    // Wikimedia (host of most channel logos) answers 403 to OkHttp's default User-Agent
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .header("User-Agent", "TVPlayerPro/${BuildConfig.VERSION_NAME} (Android TV IPTV player)")
                                .build()
                        )
                    }
                    .build()
            }
            // Many playlists point tvg-logo straight at .svg files
            .components { add(SvgDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.20) // 20% memory cache
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("channel_logos"))
                    .maxSizeBytes(100L * 1024 * 1024) // 100 MB disk cache for logos
                    .build()
            }
            .respectCacheHeaders(false) // aggressively cache channel logos
            .crossfade(true)
            .build()
    }
}
