package com.dual.iptvplayer.ui.categories

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dual.iptvplayer.data.model.CategorySummary
import com.dual.iptvplayer.data.model.ChannelEntity
import com.dual.iptvplayer.data.repository.ChannelRepository
import com.dual.iptvplayer.ui.components.ChannelLogoImage
import com.dual.iptvplayer.ui.components.TvButton
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.dual.iptvplayer.ui.components.TvFocusableCard
import com.dual.iptvplayer.ui.theme.*

@Composable
fun CategoriesScreen(
    channelRepository: ChannelRepository,
    onChannelSelected: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier,
    initialCategory: String? = null
) {
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val categories by remember(channelRepository) { channelRepository.getCategoriesWithCountFlow() }.collectAsState(initial = emptyList())
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    BackHandler(enabled = selectedCategory != null) { selectedCategory = null }
    var searchQuery by remember { mutableStateOf("") }
    val searchResults by remember(searchQuery) { channelRepository.searchChannelsFlow(searchQuery) }.collectAsState(initial = emptyList())
    val firstItemFocusRequester = remember { FocusRequester() }

    // Leave the search field for the first result (or first category when the query is empty).
    // With no results the field keeps focus so the D-Pad never ends up on nothing.
    val goToSearchResults: () -> Unit = {
        keyboardController?.hide()
        val hasTarget = if (searchQuery.isBlank()) categories.isNotEmpty() else searchResults.isNotEmpty()
        if (hasTarget) {
            try {
                firstItemFocusRequester.requestFocus()
            } catch (_: Exception) {
                focusManager.moveFocus(FocusDirection.Down)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        if (selectedCategory == null) {
            // Categories Overview Grid with Global Channel Search
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "CATEGORÍAS IPTV",
                            color = TvCyanAccent,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        )
                        Text(
                            text = "Explora o busca canales entre todas las categorías disponibles",
                            color = TvTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Buscador de canales encima de todas las categorías
                var isSearchFocused by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(TvGlassCard)
                        .border(
                            width = if (isSearchFocused) 2.dp else 1.dp,
                            color = if (isSearchFocused) TvBorderFocused else TvBorderNormal,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Buscar",
                        tint = if (isSearchFocused) TvCyanAccent else TvTextMuted,
                        modifier = Modifier.size(20.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Buscar canal en todas las categorías (ej: ESPN, HBO, 1080...)",
                                color = TvTextMuted,
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = TvTextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(TvCyanAccent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { goToSearchResults() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isSearchFocused = it.isFocused }
                                .onPreviewKeyEvent { keyEvent ->
                                    val native = keyEvent.nativeKeyEvent
                                    if (native.action == KeyEvent.ACTION_DOWN) {
                                        when (native.keyCode) {
                                            // OK on the remote opens the on-screen keyboard to type
                                            KeyEvent.KEYCODE_DPAD_CENTER -> {
                                                keyboardController?.show()
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN,
                                            KeyEvent.KEYCODE_ENTER,
                                            KeyEvent.KEYCODE_NUMPAD_ENTER,
                                            KeyEvent.KEYCODE_BACK,
                                            KeyEvent.KEYCODE_ESCAPE -> {
                                                goToSearchResults()
                                                true
                                            }
                                            else -> false
                                        }
                                    } else false
                                }
                        )
                    }

                    if (searchQuery.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { searchQuery = "" }
                                .padding(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Limpiar",
                                tint = TvTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // If searching, show matching channels across all categories
                if (searchQuery.isNotBlank()) {
                    Text(
                        text = "RESULTADOS EN TODAS LAS CATEGORÍAS (${searchResults.size})",
                        color = TvTextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 0.5.sp
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (searchResults.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No se encontraron canales que coincidan con \"$searchQuery\"",
                                color = TvTextMuted,
                                fontSize = 15.sp
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 220.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(searchResults, key = { _, it -> it.id }) { index, channel ->
                                ChannelTile(
                                    channel = channel,
                                    onClick = { onChannelSelected(channel) },
                                    modifier = if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier,
                                    showGroup = true
                                )
                            }
                        }
                    }
                } else {
                    // Normal categories overview
                    if (categories.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No se encontraron categorías. Agrega una lista M3U para comenzar.",
                                color = TvTextMuted,
                                fontSize = 15.sp
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 200.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(categories, key = { _, it -> it.groupTitle }) { index, cat ->
                                CategoryTile(
                                    category = cat,
                                    onClick = { selectedCategory = cat.groupTitle },
                                    modifier = if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Channels in Selected Category
            val categoryChannels by remember(selectedCategory) { channelRepository.getChannelsByCategoryFlow(selectedCategory!!) }
                .collectAsState(initial = emptyList())

            // The category tile that had the focus is gone: put it on the first channel
            val hasChannels = categoryChannels.isNotEmpty()
            LaunchedEffect(selectedCategory, hasChannels) {
                if (hasChannels) {
                    withFrameNanos { } // let the grid lay out its first items
                    runCatching { firstItemFocusRequester.requestFocus() }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvButton(
                        text = "Volver",
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        onClick = { selectedCategory = null },
                        isPrimary = false
                    )

                    Spacer(modifier = Modifier.width(16.dp))

                    Column {
                        Text(
                            text = selectedCategory!!,
                            color = TvTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp
                        )
                        Text(
                            text = "${categoryChannels.size} Canales en esta sección",
                            color = TvTextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 220.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(categoryChannels, key = { _, it -> it.id }) { index, channel ->
                        ChannelTile(
                            channel = channel,
                            onClick = { onChannelSelected(channel) },
                            modifier = if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTile(
    category: CategorySummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
    ) { isFocused ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Category,
                contentDescription = null,
                tint = if (isFocused) TvCyanAccent else TvBlueAccent,
                modifier = Modifier.size(32.dp)
            )

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = category.groupTitle,
                    color = TvTextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${category.channelCount} Canales",
                    color = TvTextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun ChannelTile(
    channel: ChannelEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showGroup: Boolean = false
) {
    TvFocusableCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth()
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
                size = 46.dp,
                cornerRadius = 10.dp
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
                    text = if (showGroup) "CH ${channel.channelNumber} • ${channel.groupTitle}" else "CH ${channel.channelNumber}",
                    color = TvCyanAccent,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
