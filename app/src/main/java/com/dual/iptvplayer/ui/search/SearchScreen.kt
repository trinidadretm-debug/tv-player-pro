package com.dual.iptvplayer.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.GlassSurface
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*

@Composable
fun SearchScreen(
    channelRepository: ChannelRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    val searchResults by remember(searchQuery) { channelRepository.searchChannelsFlow(searchQuery) }
        .collectAsState(initial = emptyList())

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Column: TV Keyboard & Search Bar
            Column(
                modifier = Modifier
                    .width(360.dp)
                    .fillMaxHeight()
            ) {
                Text(
                    text = "BÚSQUEDA IPTV",
                    color = TvCyanAccent,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp
                )
                Spacer(modifier = Modifier.height(14.dp))

                // Search Query Display
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    backgroundColor = TvGlassCard,
                    borderColor = TvBorderFocused
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = TvCyanAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = searchQuery.ifEmpty { "Escribe para buscar canales..." },
                            color = if (searchQuery.isEmpty()) TvTextMuted else TvTextPrimary,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // TV Virtual Keyboard
                TvKeyboard(
                    onKeyPress = { char -> searchQuery += char },
                    onBackspace = {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = searchQuery.dropLast(1)
                        }
                    },
                    onClear = { searchQuery = "" }
                )
            }

            Spacer(modifier = Modifier.width(28.dp))

            // Right Column: Search Results Grid
            Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Text(
                    text = "RESULTADOS (${searchResults.size})",
                    color = TvTextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(14.dp))

                if (searchResults.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) "Utiliza el teclado virtual para buscar canales" else "No se encontraron canales para \"$searchQuery\"",
                            color = TvTextMuted,
                            fontSize = 15.sp
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 200.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(searchResults, key = { it.id }) { channel ->
                            TvFocusableCard(
                                onClick = { onChannelSelected(channel) },
                                modifier = Modifier.fillMaxWidth()
                            ) { isFocused ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ChannelLogoImage(
                                        logoUrl = channel.logoUrl,
                                        channelName = channel.name,
                                        size = 44.dp,
                                        cornerRadius = 8.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            color = TvTextPrimary,
                                            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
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
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvKeyboard(
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit
) {
    val rows = listOf(
        listOf("A", "B", "C", "D", "E", "1", "2"),
        listOf("F", "G", "H", "I", "J", "3", "4"),
        listOf("K", "L", "M", "N", "O", "5", "6"),
        listOf("P", "Q", "R", "S", "T", "7", "8"),
        listOf("U", "V", "W", "X", "Y", "9", "0"),
        listOf("Z", " ", "-", "_")
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { key ->
                    TvKeyButton(
                        label = if (key == " ") "ESPACIO" else key,
                        modifier = Modifier.weight(if (key == " ") 2f else 1f),
                        onClick = { onKeyPress(key) }
                    )
                }
            }
        }

        // Action Row: Backspace & Clear
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TvKeyButton(
                label = "BORRAR",
                modifier = Modifier.weight(1f),
                icon = Icons.AutoMirrored.Filled.Backspace,
                onClick = onBackspace
            )
            TvKeyButton(
                label = "LIMPIAR",
                modifier = Modifier.weight(1f),
                onClick = onClear
            )
        }
    }
}

@Composable
private fun TvKeyButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Box(
        modifier = modifier
            .height(42.dp)
            .scale(if (isFocused) 1.08f else 1.0f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isFocused) TvCyanAccent else TvGlassCard)
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) TvBorderFocused else TvBorderNormal,
                shape = RoundedCornerShape(8.dp)
            )
            .focusable(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (isFocused) TvBackgroundDark else TvTextPrimary,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Text(
                text = label,
                color = if (isFocused) TvBackgroundDark else TvTextPrimary,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                fontSize = if (label.length > 2) 11.sp else 15.sp
            )
        }
    }
}
