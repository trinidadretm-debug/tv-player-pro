package com.dual.iptvplayer.playlist

import android.util.JsonReader
import android.util.JsonToken
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.model.VodItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.Reader
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Xtream Codes account; kept in the playlist's url as xtream://?server=…&username=…&password=… */
data class XtreamAccount(val server: String, val username: String, val password: String) {

    fun toPlaylistUrl() = "$SCHEME?server=${enc(server)}&username=${enc(username)}&password=${enc(password)}"

    companion object {
        const val SCHEME = "xtream://"

        fun isXtream(url: String) = url.startsWith(SCHEME, ignoreCase = true)

        fun from(url: String): XtreamAccount? {
            if (!isXtream(url)) return null
            val values = url.substringAfter('?', "").split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
            return XtreamAccount(
                values["server"]?.takeIf { it.isNotBlank() } ?: return null,
                values["username"].orEmpty(),
                values["password"].orEmpty()
            )
        }

        /** Accepts "servidor.com:8080", with or without http:// and with anything pasted after the port */
        fun normalizeServer(text: String): String? {
            val typed = text.trim()
            if (typed.isEmpty()) return null
            val url = (if ("://" in typed) typed else "http://$typed").toHttpUrlOrNull() ?: return null
            return url.newBuilder().encodedPath("/").query(null).fragment(null).build().toString().trimEnd('/')
        }

        private fun enc(text: String) = URLEncoder.encode(text, "UTF-8")
    }
}

/** What can be shown on screen of a playlist address: never the user's credentials */
fun PlaylistEntity.publicUrl(): String =
    XtreamAccount.from(url)?.let { "Cuenta Xtream • ${it.server}" } ?: hideCredentials(url)

fun hideCredentials(url: String): String =
    url.replace(Regex("((?:username|password|user|pass|token)=)[^&,\\s]*", RegexOption.IGNORE_CASE), "$1•••")

data class XtreamCategory(val id: String, val name: String)

data class XtreamSeries(val id: String, val name: String, val posterUrl: String?, val info: String)

class XtreamClient(
    private val account: XtreamAccount,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val base: HttpUrl = account.server.toHttpUrlOrNull() ?: throw IOException("La dirección del servidor no es válida")

    val epgUrl: String = base.newBuilder().addPathSegment("xmltv.php").credentials().build().toString()

    private fun HttpUrl.Builder.credentials() =
        addQueryParameter("username", account.username).addQueryParameter("password", account.password)

    private fun streamUrl(kind: String, file: String) = base.newBuilder()
        .addPathSegment(kind).addPathSegment(account.username).addPathSegment(account.password).addPathSegment(file)
        .build().toString()

    private suspend fun <T> call(action: String?, vararg params: Pair<String, String>, read: (JsonReader) -> T): T =
        withContext(Dispatchers.IO) {
            val url = base.newBuilder().addPathSegment("player_api.php").credentials()
                .apply { action?.let { addQueryParameter("action", it) }; params.forEach { addQueryParameter(it.first, it.second) } }
                .build()
            val request = Request.Builder().url(url).header("User-Agent", "TVPlayerPro").build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) throw IOException("Usuario o contraseña incorrectos")
                if (!response.isSuccessful) throw IOException("El servidor respondió con error HTTP ${response.code}")
                val reader: Reader = response.body?.charStream() ?: throw IOException("Respuesta vacía del servidor")
                try {
                    read(JsonReader(reader).apply { isLenient = true })
                } catch (e: IllegalStateException) {
                    throw IOException("El servidor no respondió como una cuenta Xtream")
                } catch (e: android.util.MalformedJsonException) {
                    throw IOException("El servidor no respondió como una cuenta Xtream")
                }
            }
        }

    /** Checks the account. Returns the extension its live channels use */
    suspend fun login(): String = call(null) { reader ->
        var user = emptyMap<String, String>()
        var formats = emptyList<String>()
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "user_info" && reader.peek() == JsonToken.BEGIN_OBJECT) {
                val fields = HashMap<String, String>()
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    if (name == "allowed_output_formats" && reader.peek() == JsonToken.BEGIN_ARRAY) {
                        formats = reader.readStrings()
                    } else {
                        reader.readValue()?.let { fields[name] = it }
                    }
                }
                reader.endObject()
                user = fields
            } else {
                reader.skipValue()
            }
        }
        if (user["auth"] == "0" || user.isEmpty()) throw IOException("Usuario o contraseña incorrectos")
        val status = user["status"].orEmpty()
        if (status.isNotEmpty() && !status.equals("Active", true) && !status.equals("Trial", true)) {
            throw IOException(if (status.equals("Expired", true)) "La cuenta está caducada" else "La cuenta no está activa ($status)")
        }
        if ("m3u8" in formats) "m3u8" else "ts"
    }

    suspend fun liveChannels(playlistId: Long): List<ChannelEntity> {
        val extension = login()
        val categories = categories("get_live_categories").associate { it.id to it.name }
        var order = 0
        return call("get_live_streams") { reader ->
            reader.readObjects { f ->
                val id = f["stream_id"] ?: return@readObjects null
                ChannelEntity(
                    playlistId = playlistId,
                    streamUrl = streamUrl("live", "$id.$extension"),
                    name = f["name"]?.trim()?.ifEmpty { null } ?: "Canal $id",
                    logoUrl = f["stream_icon"]?.ifBlank { null },
                    groupTitle = categories[f["category_id"]] ?: "General",
                    tvgId = f["epg_channel_id"]?.ifBlank { null },
                    channelNumber = f["num"]?.toIntOrNull() ?: (order + 1),
                    orderIndex = order++
                )
            }
        }
    }

    suspend fun movieCategories() = categories("get_vod_categories")
    suspend fun seriesCategories() = categories("get_series_categories")

    private suspend fun categories(action: String): List<XtreamCategory> = call(action) { reader ->
        reader.readObjects { f ->
            XtreamCategory(f["category_id"] ?: return@readObjects null, f["category_name"]?.trim()?.ifEmpty { null } ?: "Sin nombre")
        }
    }

    suspend fun movies(categoryId: String): List<VodItem> = call("get_vod_streams", "category_id" to categoryId) { reader ->
        reader.readObjects { f ->
            val id = f["stream_id"] ?: return@readObjects null
            VodItem(
                key = "${account.server}/movie/$id",
                title = f["name"]?.trim().orEmpty(),
                subtitle = rating(f["rating"]),
                url = streamUrl("movie", "$id.${f["container_extension"]?.ifBlank { null } ?: "mp4"}"),
                posterUrl = f["stream_icon"]?.ifBlank { null }
            )
        }
    }

    suspend fun series(categoryId: String): List<XtreamSeries> = call("get_series", "category_id" to categoryId) { reader ->
        reader.readObjects { f ->
            XtreamSeries(f["series_id"] ?: return@readObjects null, f["name"]?.trim().orEmpty(), f["cover"]?.ifBlank { null }, rating(f["rating"]))
        }
    }

    suspend fun episodes(series: XtreamSeries): List<VodItem> = call("get_series_info", "series_id" to series.id) { reader ->
        val list = ArrayList<Triple<Int, Int, VodItem>>()
        fun readSeason() = reader.readObjects { f ->
            val id = f["id"] ?: return@readObjects null
            val season = f["season"]?.toIntOrNull() ?: 1
            val number = f["episode_num"]?.toIntOrNull() ?: (list.size + 1)
            list.add(
                Triple(
                    season, number,
                    VodItem(
                        key = "${account.server}/series/$id",
                        title = series.name,
                        subtitle = "T$season E$number" + f["title"]?.trim()?.takeIf { it.isNotEmpty() }?.let { " • $it" }.orEmpty(),
                        url = streamUrl("series", "$id.${f["container_extension"]?.ifBlank { null } ?: "mp4"}"),
                        posterUrl = series.posterUrl
                    )
                )
            )
        }
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() != "episodes") {
                reader.skipValue()
            } else if (reader.peek() == JsonToken.BEGIN_OBJECT) { // {"1": [...], "2": [...]}
                reader.beginObject()
                while (reader.hasNext()) { reader.nextName(); readSeason() }
                reader.endObject()
            } else if (reader.peek() == JsonToken.BEGIN_ARRAY) { // some servers: [[...], [...]]
                reader.beginArray()
                while (reader.hasNext()) readSeason()
                reader.endArray()
            } else {
                reader.skipValue()
            }
        }
        list.sortedWith(compareBy({ it.first }, { it.second })).map { it.third }
    }

    private fun rating(text: String?): String =
        text?.toFloatOrNull()?.takeIf { it > 0f }?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) }.orEmpty()

    /** Reads [{…}, {…}] one object at a time (these lists can have tens of thousands), ignoring nested values */
    private fun <T : Any> JsonReader.readObjects(map: (Map<String, String>) -> T?): List<T> {
        if (peek() != JsonToken.BEGIN_ARRAY) { // {} or null instead of an empty list
            skipValue()
            return emptyList()
        }
        val list = ArrayList<T>()
        beginArray()
        while (hasNext()) {
            if (peek() != JsonToken.BEGIN_OBJECT) { skipValue(); continue }
            val fields = HashMap<String, String>()
            beginObject()
            while (hasNext()) {
                val name = nextName()
                readValue()?.let { fields[name] = it }
            }
            endObject()
            map(fields)?.let { list.add(it) }
        }
        endArray()
        return list
    }

    private fun JsonReader.readValue(): String? = when (peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> nextString()
        JsonToken.BOOLEAN -> nextBoolean().toString()
        else -> { skipValue(); null }
    }

    private fun JsonReader.readStrings(): List<String> {
        val list = ArrayList<String>()
        beginArray()
        while (hasNext()) readValue()?.let { list.add(it) }
        endArray()
        return list
    }
}
