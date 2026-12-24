package com.dual.iptvplayer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.CategorySummary
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.components.TvButton
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*

@Composable
fun HomeScreen(
    channelRepository: ChannelRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    onNavigateToPlaylists: () -> Unit,
    onNavigateToCategory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val favorites by remember(channelRepository) { channelRepository.getFavoritesFlow() }.collectAsState(initial = emptyList())
    val recents by remember(channelRepository) { channelRepository.getHistoryFlow() }.collectAsState(initial = emptyList())
    val categories by remember(channelRepository) { channelRepository.getCategoriesWithCountFlow() }.collectAsState(initial = emptyList())

    var lastChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        lastChannel = channelRepository.getLastOrFirstChannel()
        isLoading = false
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        // Hero Section / Quick Resume
        item {
            if (lastChannel != null) {
                HeroResumeCard(
                    channel = lastChannel!!,
                    onPlay = { onChannelSelected(lastChannel!!) }
                )
            } else if (!isLoading) {
                NoPlaylistsBanner(onAddPlaylist = onNavigateToPlaylists)
            }
        }

        // Favorites Row
        if (favorites.isNotEmpty()) {
            item {
                SectionHeader(title = "⭐ CANALES FAVORITOS")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(end = 32.dp)
                ) {
                    items(favorites, key = { it.id }) { ch ->
                        ChannelCard(channel = ch, onClick = { onChannelSelected(ch) })
                    }
                }
            }
        }

        // Recents Row
        if (recents.isNotEmpty()) {
            item {
                SectionHeader(title = "🕒 RECIENTES")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    contentPadding = PaddingValues(end = 32.dp)
                ) {
                    items(recents, key = { it.id }) { ch ->
                        ChannelCard(channel = ch, onClick = { onChannelSelected(ch) })
                    }
                }
            }
        }

        // Categories Row
        if (categories.isNotEmpty()) {
            item {
                SectionHeader(title = "📂 CATEGORÍAS")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(end = 32.dp)
                ) {
                    items(categories, key = { it.groupTitle }) { cat ->
                        CategoryCard(
                            category = cat,
                            onClick = { onNavigateToCategory(cat.groupTitle) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroResumeCard(
    channel: ChannelEntity,
    onPlay: () -> Unit
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        backgroundColor = TvGlassDark,
        borderColor = TvBorderNormal
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(TvSurfaceElevated, TvBlueAccent.copy(alpha = 0.25f))
                    )
                )
                .padding(28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelLogoImage(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    size = 90.dp,
                    cornerRadius = 16.dp
                )

                Spacer(modifier = Modifier.width(24.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "ÚLTIMO CANAL VISTO",
                        color = TvCyanAccent,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = channel.name,
                        color = TvTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Categoría: ${channel.groupTitle} • Canal #${channel.channelNumber}",
                        color = TvTextSecondary,
                        fontSize = 14.sp
                    )
                }

                TvButton(
                    text = "Ver Ahora",
                    icon = Icons.Default.PlayArrow,
                    onClick = onPlay,
                    isPrimary = true,
                    modifier = Modifier.padding(start = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun NoPlaylistsBanner(
    onAddPlaylist: () -> Unit
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        backgroundColor = TvGlassDark,
        borderColor = TvBorderNormal
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = null,
                tint = TvCyanAccent,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Bienvenido a TV Player Pro",
                color = TvTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Agrega tu primera lista M3U o M3U8 para comenzar a disfrutar de tus canales favoritos.",
                color = TvTextSecondary,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            TvButton(
                text = "Agregar Lista IPTV",
                icon = Icons.Default.Add,
                onClick = onAddPlaylist,
                isPrimary = true
            )
        }
    }
}

@Composable
private fun ChannelCard(
    channel: ChannelEntity,
    onClick: () -> Unit
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = Modifier.width(180.dp)
    ) { isFocused ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ChannelLogoImage(
                logoUrl = channel.logoUrl,
                channelName = channel.name,
                size = 64.dp,
                cornerRadius = 12.dp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = channel.name,
                color = TvTextPrimary,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = channel.groupTitle,
                color = TvTextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CategoryCard(
    category: CategorySummary,
    onClick: () -> Unit
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = Modifier.width(170.dp)
    ) { isFocused ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = category.groupTitle,
                color = if (isFocused) TvCyanAccent else TvTextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${category.channelCount} Canales",
                color = TvTextSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = TvCyanAccent,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        letterSpacing = 0.5.sp
    )
}
