package com.dual.iptvplayer.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class HealthCheckState(
    val isRunning: Boolean = false,
    val checked: Int = 0,
    val total: Int = 0,
    val dead: Int = 0,
    val message: String? = null
)

/** Goes through the channels asking each server for real video, and hides the ones where every address is down */
class ChannelHealthChecker(
    private val context: Context,
    private val repository: ChannelRepository,
    private val scope: CoroutineScope,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
) {
    private val _state = MutableStateFlow(HealthCheckState())
    val state: StateFlow<HealthCheckState> = _state.asStateFlow()

    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            try {
                run()
            } finally {
                if (!isActive) _state.update { it.copy(isRunning = false, message = "Revisión detenida: ${it.dead} caídos de ${it.checked} revisados.") }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    private suspend fun run() {
        val library = repository.library ?: return
        val channels = repository.getEveryChannel()
        val sources = ChannelSources(context)
        _state.value = HealthCheckState(isRunning = true, total = channels.distinctBy { it.streamUrl }.size)
        var checked = 0
        var dead = 0
        val pending = channels.distinctBy { it.streamUrl }
        val results = Channel<Pair<String, Boolean>>(Channel.UNLIMITED)
        coroutineScope {
            val slots = Semaphore(PARALLEL)
            val hosts = ConcurrentHashMap<String, Semaphore>()
            // Each one on its own: a group of slow servers doesn't hold back the rest
            val checks = pending.map { channel ->
                launch {
                    val host = channel.streamUrl.substringAfter("://").substringBefore('/')
                    hosts.getOrPut(host) { Semaphore(PER_HOST) }.withPermit {
                        slots.withPermit { results.send(channel.streamUrl to isUp(channel, sources, channels)) }
                    }
                }
            }
            while (checked < pending.size) {
                val group = List(minOf(GROUP, pending.size - checked)) { results.receive() }
                val (up, down) = group.partition { it.second }
                // Everything failing at once is this device's connection, not the channels
                if (!hasInternet(context) || (group.size >= 20 && down.size > group.size * 0.95)) {
                    checks.forEach { it.cancel() }
                    _state.update { it.copy(isRunning = false, message = "Revisión detenida: comprueba la conexión a Internet.") }
                    return@coroutineScope
                }
                library.recordCheck(dead = down.map { it.first }, alive = up.map { it.first })
                checked += group.size
                dead += down.size
                _state.update { it.copy(checked = checked, dead = dead) }
            }
            _state.update { it.copy(isRunning = false, message = "Revisión terminada: $dead canales caídos de $checked.") }
        }
    }

    private suspend fun isUp(channel: ChannelEntity, sources: ChannelSources, all: List<ChannelEntity>): Boolean =
        sources.sourcesFor(channel, all).any { source ->
            currentCoroutineContext().ensureActive()
            // Slow or without connection: asked once more. A clear "it is not here" is not
            delivers(source) ?: delivers(source) ?: false
        }

    /** Follows the playlist down to the first bytes of a video segment; null when the server did not answer */
    fun delivers(channel: ChannelEntity): Boolean? {
        if (!channel.streamUrl.startsWith("http", ignoreCase = true)) return true // can't be checked this way
        return runCatching {
            var url = channel.streamUrl
            repeat(4) {
                val (finalUrl, body) = fetch(url, channel) ?: return false
                val text = String(body, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r')
                if (!text.startsWith("#EXTM3U")) return body.size >= 188 && !text.startsWith("<") && !text.startsWith("{")
                val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val next = lines.firstOrNull { !it.startsWith("#") } ?: return "#EXTINF" in text || "#EXT-X-PART" in text
                url = finalUrl.resolve(next)?.toString() ?: return false
            }
            true
        }.getOrNull()
    }

    private fun fetch(url: String, channel: ChannelEntity): Pair<HttpUrl, ByteArray>? {
        val request = Request.Builder().url(url)
            .header("User-Agent", channel.userAgent?.takeIf { it.isNotBlank() } ?: ExoPlayerManager.DEFAULT_USER_AGENT)
            .apply { channel.httpReferrer?.takeIf { it.isNotBlank() }?.let { header("Referer", it) } }
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code >= 500) throw IOException("HTTP ${response.code}")
            if (!response.isSuccessful) return null
            val source = response.body?.source() ?: return null
            source.request(MAX_BYTES)
            return response.request.url to source.buffer.readByteArray(minOf(source.buffer.size, MAX_BYTES))
        }
    }

    companion object {
        private const val GROUP = 60
        private const val PARALLEL = 32
        private const val PER_HOST = 4
        private const val MAX_BYTES = 64 * 1024L

        fun hasInternet(context: Context): Boolean {
            val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
            val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
            return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
    }
}
