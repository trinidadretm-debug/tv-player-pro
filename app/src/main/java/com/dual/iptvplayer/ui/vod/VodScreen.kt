package com.dual.iptvplayer.ui.vod

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.PlaylistEntity
import com.dual.iptvplayer.data.model.VodItem
import com.dual.iptvplayer.data.preferences.LibraryStore
import com.dual.iptvplayer.data.repository.PlaylistRepository
import com.dual.iptvplayer.playlist.XtreamAccount
import com.dual.iptvplayer.playlist.XtreamCategory
import com.dual.iptvplayer.playlist.XtreamClient
import com.dual.iptvplayer.playlist.XtreamSeries
import com.dual.iptvplayer.playlist.hideCredentials
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*
import com.dual.iptvplayer.utils.TimeUtils
import kotlinx.coroutines.CancellationException

private sealed class Load<out T> {
    object Loading : Load<Nothing>()
    data class Ready<T>(val value: T) : Load<T>()
    data class Failed(val message: String) : Load<Nothing>()
}

/** Movies and series of the Xtream accounts among the playlists */
@Composable
fun VodScreen(
    playlistRepository: PlaylistRepository,
    library: LibraryStore?,
    onPlay: (VodItem) -> Unit,
    onAddAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by remember { playlistRepository.getAllPlaylistsFlow() }.collectAsState(initial = null)
    val accounts = playlists?.filter { XtreamAccount.isXtream(it.url) }

    var accountId by rememberSaveable { mutableLongStateOf(-1L) }
    var isSeries by rememberSaveable { mutableStateOf(false) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    // The open series, as plain values so it survives coming back from an episode
    var seriesId by rememberSaveable { mutableStateOf<String?>(null) }
    var seriesName by rememberSaveable { mutableStateOf("") }
    var seriesPoster by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = seriesId != null) { seriesId = null }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp)) {
        Text("PELÍCULAS Y SERIES", color = TvCyanAccent, fontWeight = FontWeight.Bold, fontSize = 24.sp)
        Text("Contenido a la carta de tus cuentas Xtream", color = TvTextSecondary, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))

        if (accounts == null) return@Column
        val playlist: PlaylistEntity? = accounts.firstOrNull { it.id == accountId } ?: accounts.firstOrNull()
        val account = playlist?.let { XtreamAccount.from(it.url) }
        if (account == null) {
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("Aún no tienes ninguna cuenta Xtream", color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Si tu proveedor te dio servidor, usuario y contraseña, añádela en Mis Listas.",
                    color = TvTextSecondary, fontSize = 13.sp
                )
                Spacer(Modifier.height(16.dp))
                TvButton(text = "Ir a Mis Listas", onClick = onAddAccount)
            }
            return@Column
        }

        val client = remember(account) { runCatching { XtreamClient(account) }.getOrNull() }
        if (client == null) {
            Text("La dirección del servidor no es válida: edita la cuenta en Mis Listas.", color = TvTextSecondary, fontSize = 14.sp)
            return@Column
        }

        val openSeries = seriesId
        if (openSeries != null) {
            val series = XtreamSeries(openSeries, seriesName, seriesPoster, "")
            Text(series.name, color = TvTextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(10.dp))
            Loaded(openSeries, load = { client.episodes(series) }) { episodes ->
                if (episodes.isEmpty()) EmptyText("Esta serie no tiene episodios")
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(episodes, key = { it.key }) { episode ->
                        TvFocusableCard(onClick = { onPlay(episode) }, modifier = Modifier.fillMaxWidth(), scaleOnFocus = 1f) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.SpaceBetween) {
                                Text(
                                    episode.subtitle, color = TvTextPrimary, fontSize = 14.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                                )
                                ResumeLabel(episode, library)
                            }
                        }
                    }
                }
            }
            return@Column
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(text = "Películas", onClick = { isSeries = false; categoryId = null }, isPrimary = !isSeries)
            TvButton(text = "Series", onClick = { isSeries = true; categoryId = null }, isPrimary = isSeries)
            if (accounts.size > 1) {
                TvButton(
                    text = "Cuenta: ${playlist.name}",
                    onClick = {
                        accountId = accounts[(accounts.indexOf(playlist) + 1) % accounts.size].id
                        categoryId = null
                    },
                    isPrimary = false
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        val key = "${playlist.id}/$isSeries"
        Loaded(key, load = { if (isSeries) client.seriesCategories() else client.movieCategories() }) { categories ->
            if (categories.isEmpty()) {
                EmptyText(if (isSeries) "Esta cuenta no incluye series" else "Esta cuenta no incluye películas")
                return@Loaded
            }
            val selected: XtreamCategory = categories.firstOrNull { it.id == categoryId } ?: categories.first()
            Column {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories, key = { it.id }) { category ->
                        TvButton(
                            text = category.name, onClick = { categoryId = category.id }, isPrimary = category == selected,
                            horizontalPadding = 12.dp, verticalPadding = 6.dp, fontSize = 12.sp
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                val listKey = "$key/${selected.id}"
                if (isSeries) {
                    Loaded(listKey, load = { client.series(selected.id) }) { list ->
                        PosterGrid(list, { it.id }, { it.name }, { it.info }, { it.posterUrl }) {
                            seriesName = it.name
                            seriesPoster = it.posterUrl
                            seriesId = it.id
                        }
                    }
                } else {
                    Loaded(listKey, load = { client.movies(selected.id) }) { list ->
                        PosterGrid(list, { it.key }, { it.title }, { it.subtitle }, { it.posterUrl }, onPlay)
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Loaded(key: String, load: suspend () -> T, content: @Composable (T) -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<Load<T>>(Load.Loading, key, attempt) {
        value = Load.Loading
        value = try {
            Load.Ready(load())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.localizedMessage?.let(::hideCredentials) ?: "No se pudo conectar con el servidor")
        }
    }
    when (val s = state) {
        is Load.Loading -> CircularProgressIndicator(color = TvCyanAccent, modifier = Modifier.padding(20.dp).size(32.dp))
        is Load.Failed -> Column {
            Text(s.message, color = TvTextSecondary, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            TvButton(text = "Reintentar", onClick = { attempt++ })
        }
        is Load.Ready -> content(s.value)
    }
}

@Composable
private fun EmptyText(text: String) = Text(text, color = TvTextSecondary, fontSize = 14.sp)

@Composable
private fun <T> PosterGrid(
    list: List<T>,
    key: (T) -> String,
    title: (T) -> String,
    info: (T) -> String,
    poster: (T) -> String?,
    onClick: (T) -> Unit
) {
    if (list.isEmpty()) EmptyText("No hay nada en esta categoría")
    val unique = remember(list) { list.distinctBy(key) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(140.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(unique, key = key) { item ->
            TvFocusableCard(onClick = { onClick(item) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ChannelLogoImage(logoUrl = poster(item), channelName = title(item), size = 110.dp, cornerRadius = 8.dp)
                    Spacer(Modifier.height(8.dp))
                    Text(title(item), color = TvTextPrimary, fontSize = 13.sp, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(info(item).ifEmpty { " " }, color = TvCyanAccent, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun ResumeLabel(item: VodItem, library: LibraryStore?) {
    val position = library?.vodPosition(item.key) ?: 0L
    if (position > 0) Text("Seguir en ${TimeUtils.formatDuration(position)}", color = TvCyanAccent, fontSize = 12.sp)
}
