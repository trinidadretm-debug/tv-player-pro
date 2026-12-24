package com.dual.iptvplayer.epg

import android.content.Context
import androidx.room.withTransaction
import com.dual.iptvplayer.DualIptvApp
import com.dual.iptvplayer.data.database.AppDatabase
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.preferences.AppSettings
import com.dual.iptvplayer.data.preferences.UserPreferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

sealed class EpgSyncStatus {
    object Idle : EpgSyncStatus()
    data class Downloading(val url: String) : EpgSyncStatus()
    data class Processing(val count: Int) : EpgSyncStatus()
    data class Success(val totalPrograms: Int) : EpgSyncStatus()
    data class Error(val message: String) : EpgSyncStatus()
}

class EpgSyncManager(
    private val database: AppDatabase,
    private val context: Context? = null,
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    companion object {
        // Prioritized core feeds covering >95% of active Dominican, Spanish, US, and Latin American channels
        val GLOBAL_IPTV_EPG_FEEDS = listOf(
            "https://iptv-epg.org/files/epg-do.xml.gz",
            "https://iptv-epg.org/files/epg-es.xml.gz",
            "https://iptv-epg.org/files/epg-us.xml.gz",
            "https://iptv-epg.org/files/epg-mx.xml.gz",
            "https://iptv-epg.org/files/epg-co.xml.gz",
            "https://iptv-epg.org/files/epg-ar.xml.gz"
        )

        // Legacy bundled guide some old playlists still point to; replaced by the global feeds
        private const val LEGACY_ASSET_EPG = "asset:///epg_dominicana.xml.gz"

        private val BUNDLED_EPG_ASSETS = listOf("epg_dominicana.xml.gz", "epg_pluto_latam.xml.gz", "epg_pluto_us.xml.gz")

        // Each feed is re-downloaded at most once per "Actualizar guía EPG" interval; sync times are
        // persisted so cold starts don't re-download
        private const val PREFS_NAME = "epg_sync_prefs"

        // Used when no Context is available to persist the per-feed sync times
        private val memoryLastSync = ConcurrentHashMap<String, Long>()

        // One sync at a time app-wide; later callers then hit the per-feed throttle instead of re-downloading
        private val syncMutex = Mutex()

        /** EPG sources for a set of playlists: all their guide URLs, or the global feeds when none is set */
        fun epgUrlForPlaylists(playlists: List<PlaylistEntity>): String {
            val urls = LinkedHashSet<String>()
            playlists.forEach { playlist ->
                playlist.epgUrl?.split(",")
                    ?.map { it.trim() }
                    ?.filter { it.isNotEmpty() && !it.equals(LEGACY_ASSET_EPG, ignoreCase = true) }
                    ?.forEach { urls.add(it) }
            }
            return (if (urls.isEmpty()) GLOBAL_IPTV_EPG_FEEDS else urls).joinToString(",")
        }
    }

    private val xmltvParser = XMLTVParser()
    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Downloads the given feeds and merges them into the guide. Each feed replaces only the programs of
     * the channels it contains, so other playlists' guides are kept.
     */
    suspend fun syncEpg(
        epgUrl: String,
        forceSync: Boolean = false,
        onStatus: (EpgSyncStatus) -> Unit = {}
    ): Result<Int> = syncMutex.withLock { withContext(Dispatchers.IO) {
        try {
            val epgDao = database.epgDao()
            val now = System.currentTimeMillis()
            val urls = expandFeedUrls(epgUrl)

            // An empty guide (fresh install, cleared data) always syncs regardless of the throttle
            val guideIsEmpty = epgDao.getProgramCount() == 0
            val dueUrls = if (forceSync || guideIsEmpty) {
                urls
            } else {
                val refreshIntervalMs = feedRefreshIntervalMs()
                urls.filter { now - lastSyncOf(it) >= refreshIntervalMs }
            }

            if (dueUrls.isEmpty()) {
                val existingCount = epgDao.getProgramCount()
                onStatus(EpgSyncStatus.Success(existingCount))
                return@withContext Result.success(existingCount)
            }

            var totalAllUrls = 0
            for (url in dueUrls) {
                onStatus(EpgSyncStatus.Downloading(url))
                val inserted = try {
                    syncFeed(url) { count -> onStatus(EpgSyncStatus.Processing(totalAllUrls + count)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A broken feed must not stop the remaining ones
                    e.printStackTrace()
                    null
                }
                if (inserted != null) {
                    totalAllUrls += inserted
                    markSynced(url, now)
                    if (inserted > 0) notifyGuideChanged()
                }
            }

            // Bundled guides are a snapshot: only used when there is no guide at all
            if (totalAllUrls == 0 && context != null && epgDao.getProgramCount() == 0) {
                for (assetName in BUNDLED_EPG_ASSETS) {
                    try {
                        onStatus(EpgSyncStatus.Downloading("asset:///$assetName"))
                        totalAllUrls += importFeed({ context.assets.open(assetName) }, isGzip = true) { count ->
                            onStatus(EpgSyncStatus.Processing(totalAllUrls + count))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                if (totalAllUrls > 0) notifyGuideChanged()
            }

            epgDao.deleteOldPrograms(System.currentTimeMillis() - (6 * 60 * 60 * 1000L))
            giveBackUnusedSpace()

            onStatus(EpgSyncStatus.Success(totalAllUrls))
            Result.success(totalAllUrls)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onStatus(EpgSyncStatus.Error(e.localizedMessage ?: "Error al procesar guía EPG"))
            Result.failure(e)
        }
    } }

    /** Deleted rows leave their space inside the file: rebuilt when most of it is empty (updates from old versions) */
    private fun giveBackUnusedSpace() {
        runCatching {
            val db = database.openHelper.writableDatabase
            fun pragma(name: String) = db.query("PRAGMA $name").use { if (it.moveToFirst()) it.getLong(0) else 0L }
            val free = pragma("freelist_count")
            if (free * pragma("page_size") > 50L * 1024 * 1024 && free * 2 > pragma("page_count")) db.execSQL("VACUUM")
        }
    }

    /** "This channel has no guide" is cached for a while: forget it as soon as new programs arrive */
    private fun notifyGuideChanged() {
        (context?.applicationContext as? DualIptvApp)?.epgRepository?.clearCache()
    }

    /** Deletes the whole guide and forgets every feed's sync time, so the next sync downloads everything */
    suspend fun clearGuide() = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            database.epgDao().deleteAllPrograms()
            prefs?.edit()?.clear()?.apply()
            memoryLastSync.clear()
        }
    }

    private suspend fun feedRefreshIntervalMs(): Long {
        val hours = context?.let { UserPreferencesDataStore(it).settingsFlow.first().epgAutoRefreshHours }
            ?: AppSettings().epgAutoRefreshHours
        return hours.coerceAtLeast(1) * 3600 * 1000L
    }

    private fun expandFeedUrls(epgUrl: String): List<String> {
        val inputUrls = epgUrl.split(Regex("[,;\n\r]+")).map { it.trim() }.filter { it.isNotBlank() }
        if (inputUrls.isEmpty()) return GLOBAL_IPTV_EPG_FEEDS

        val urls = LinkedHashSet<String>()
        for (url in inputUrls) {
            when {
                // Expand iptv-epg.org domain to all Global country feeds
                url.contains("iptv-epg.org", ignoreCase = true) && !url.contains("/files/epg-", ignoreCase = true) -> {
                    urls.addAll(GLOBAL_IPTV_EPG_FEEDS)
                }
                // Expand epg.lat domain to active Latin American, Caribbean & Spanish feeds
                url.contains("epg.lat", ignoreCase = true) && !url.contains("/files/", ignoreCase = true) -> {
                    listOf("do", "es", "mx", "us", "co", "ar", "cl", "pe").forEach {
                        urls.add("https://epg.lat/files/$it.xml.gz")
                    }
                }
                // If playlist has deprecated dead epgshare01 or iptv-org URLs, substitute with live iptv-epg feeds
                url.contains("epgshare01.online", ignoreCase = true) ||
                url.contains("iptv-org.github.io", ignoreCase = true) -> {
                    urls.addAll(GLOBAL_IPTV_EPG_FEEDS)
                }
                else -> urls.add(url)
            }
        }
        return urls.toList()
    }

    /** Imports one feed; returns the programs inserted, or null when the source could not be opened */
    private suspend fun syncFeed(url: String, onProgress: (Int) -> Unit): Int? {
        val isGzip = url.endsWith(".gz", ignoreCase = true)
        val isRemote = url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

        if (isRemote) {
            // Downloaded first so the database transaction never waits on the network
            val file = download(url) ?: return null
            try {
                return importFeed({ FileInputStream(file) }, isGzip, onProgress)
            } finally {
                file.delete()
            }
        }

        if (url.startsWith("asset://", ignoreCase = true)) {
            val assetContext = context ?: return null
            val assetPath = url.removePrefix("asset://").removePrefix("/")
            return importFeed({ assetContext.assets.open(assetPath) }, isGzip, onProgress)
        }

        val file = File(url)
        if (!file.exists()) return null
        return importFeed({ FileInputStream(file) }, isGzip, onProgress)
    }

    private fun download(url: String): File? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            .header("Accept", "*/*")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val file = File.createTempFile("epg_", ".tmp", context?.cacheDir)
            try {
                body.byteStream().use { input -> file.outputStream().use { input.copyTo(it) } }
            } catch (e: Exception) {
                file.delete()
                throw e
            }
            return file
        }
    }

    /**
     * The first time a channel appears its previous programs are deleted, then the new ones inserted.
     * Channels absent from the feed keep their programs. One short transaction per batch: a single one
     * for the whole feed kept favorites, history and even the start of the app waiting until it ended.
     */
    private suspend fun importFeed(
        open: () -> InputStream,
        isGzip: Boolean,
        onProgress: (Int) -> Unit
    ): Int {
        val epgDao = database.epgDao()
        // A cut download fails here, before touching the current guide
        if (isGzip) open().use { it.requireCompleteGzip() }

        // channelTvgId is NOCASE in the database, so track replaced channels case-insensitively
        val replacedChannels = HashSet<String>()
        var inserted = 0
        open().use { stream ->
            xmltvParser.parse(
                inputStream = stream,
                isGzip = isGzip,
                onBatchParsed = { batch ->
                    database.withTransaction {
                        for (program in batch) {
                            if (replacedChannels.add(program.channelTvgId.lowercase(Locale.ROOT))) {
                                epgDao.deleteProgramsForChannel(program.channelTvgId)
                            }
                        }
                        epgDao.insertPrograms(batch)
                    }
                    inserted += batch.size
                    onProgress(inserted)
                }
            )
        }
        return inserted
    }

    /** Reads it to the end (which checks its length and checksum) unless it is not really gzip */
    private fun InputStream.requireCompleteGzip() {
        val input = buffered()
        input.mark(2)
        val isReallyGzip = input.read() == 0x1f && input.read() == 0x8b
        input.reset()
        if (!isReallyGzip) return
        val unpacked = GZIPInputStream(input, 16 * 1024)
        val buffer = ByteArray(64 * 1024)
        while (unpacked.read(buffer) >= 0) Unit
    }

    private fun lastSyncOf(url: String): Long =
        prefs?.getLong(url, 0L) ?: memoryLastSync[url] ?: 0L

    private fun markSynced(url: String, at: Long) {
        if (prefs != null) {
            prefs.edit().putLong(url, at).apply()
        } else {
            memoryLastSync[url] = at
        }
    }
}
